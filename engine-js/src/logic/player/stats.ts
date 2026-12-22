// base.js posts /api/stats/qoe every ~10 s while it plays, which keeps the radio awake. Answered here
// with YouTube's own empty 204. /api/stats/playback and /watchtime still go out: they write the watch
// history. For a video the host loads as unreported they are answered here as well, so YouTube never
// learns of the play.

import { addInterceptor } from "../../protocol/http/intercept";
import type { HttpChain } from "../../protocol/http/intercept";

const STATS_PATH = "/api/stats/";

/** The videos whose latest load asked for no reports; the last ping of one goes out after the next load. */
const unreported: Record<string, boolean> = {};

export function setPlayReported(videoId: string, reported: boolean): void {
  if (reported) delete unreported[videoId];
  else unreported[videoId] = true;
}

function queryValue(query: string, name: string): string {
  const parts = query.split("&");
  for (let i = 0; i < parts.length; i++) {
    const part = parts[i]!;
    if (part.slice(0, name.length + 1) === name + "=") {
      return decodeURIComponent(part.slice(name.length + 1));
    }
  }
  return "";
}

function isAnsweredHere(url: string): boolean {
  const q = url.indexOf("?");
  const path = q >= 0 ? url.slice(0, q) : url;
  const at = path.lastIndexOf(STATS_PATH);
  if (at < 0) return false;
  if (path.slice(at + STATS_PATH.length) === "qoe") return true;
  return q >= 0 && unreported[queryValue(url.slice(q + 1), "docid")] === true;
}

class NoContentResponse implements HttpResponse {
  readonly status = 204;
  readonly statusText = "No Content";
  readonly url: string;
  readonly ok = true;
  readonly headers = {
    entries: [] as HeaderEntry[],
    get: function (_name: string): string | null {
      return null;
    },
    has: function (_name: string): boolean {
      return false;
    },
  };

  constructor(url: string) {
    this.url = url;
  }

  text(): Promise<string> {
    return Promise.resolve("");
  }
  bytes(): Promise<Uint8Array> {
    return Promise.resolve(new Uint8Array(0));
  }
  jsonObject(): Promise<Record<string, unknown>> {
    return Promise.reject(new TypeError("response body is not a JSON object"));
  }
  jsonArray(): Promise<unknown[]> {
    return Promise.reject(new TypeError("response body is not a JSON array"));
  }
  stream(): HttpBodyStream {
    return {
      read: function () {
        return Promise.resolve(-1);
      },
    };
  }
  cancel(): void {}
  close(): void {}
}

function statsIntercept(chain: HttpChain): Promise<HttpResponse> {
  const url = chain.request.url;
  if (!isAnsweredHere(url)) return chain.proceed();
  return Promise.resolve(new NoContentResponse(url));
}

let installed = false;

export function installStatsBlock(): void {
  if (installed) return;
  installed = true;
  addInterceptor(statsIntercept);
}
