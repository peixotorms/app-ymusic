// The Shorts feed: YouTube's own recommendations, the viewer's when signed in (verified live
// 2026-12-25). A seedless reel_item_watch names the first Short and the sequence that follows it;
// reel_watch_sequence then pages through that sequence for as long as it is asked.

import { onAccept } from "../../transport";
import { JsEngineErrorImpl, commandHandler } from "../../protocol/command";
import { hostLogger } from "../../protocol/logger";
import type { JsLogger } from "../../protocol/logger";
import { innertubeJson } from "./innertube";
import { channelUrl } from "./parse";
import { asString, get, isObj, textOf, thumbVariants, thumbsOf, walk } from "./scan";
import type { WireFeedItem, WireFeedPage } from "./wire";

/** The first value under [name] in the parts of a reel_item_watch answer that describe the Short. */
function findIn(watch: Record<string, unknown>, name: string): unknown {
  let found: unknown;
  walk([watch["overlay"], watch["engagementPanels"]], (key, value) => {
    if (found !== undefined) return true;
    if (key !== name) return;
    found = value;
    return true;
  });
  return found;
}

/** [endpoint] is the feed's reelWatchEndpoint, [watch] the Short's own reel_item_watch answer. */
function shortOf(
  id: string,
  endpoint: Record<string, unknown>,
  watch: Record<string, unknown>,
): WireFeedItem | null {
  const about = findIn(watch, "videoDescriptionHeaderRenderer");
  const bar = findIn(watch, "reelChannelBarViewModel");
  const title =
    textOf(get(about, "title")) ??
    textOf(get(findIn(watch, "shortsVideoTitleViewModel"), "text")) ??
    asString(get(endpoint, "unserializedPrefetchData", "playerResponse", "videoDetails", "title"));
  if (title === undefined) return null;
  const item: WireFeedItem = { "kind": "video", "id": id, "title": title };
  const channel = textOf(get(about, "channel")) ?? textOf(get(bar, "channelName"));
  if (channel !== undefined) item["channelTitle"] = channel;
  const thumbs = thumbsOf(endpoint["thumbnail"]);
  if (thumbs !== undefined) item["thumbs"] = thumbs;
  const picture = get(bar, "decoratedAvatarViewModel", "decoratedAvatarViewModel");
  const channelId = asString(
    get(
      picture,
      "rendererContext",
      "commandContext",
      "onTap",
      "innertubeCommand",
      "browseEndpoint",
      "browseId",
    ),
  );
  if (channelId !== undefined) {
    item["channelId"] = channelId;
    item["channelUrl"] = channelUrl(channelId);
  }
  const channelThumbs = thumbVariants(
    get(picture, "avatar", "avatarViewModel", "image", "sources"),
  );
  if (channelThumbs !== undefined) {
    // Listed at 48 px only; the server serves any `=sN` size of the same picture.
    for (const t of channelThumbs) t["url"] = t["url"].replace(/=s\d+-/, "=s176-");
    item["channelThumbs"] = channelThumbs;
  }
  return item;
}

async function watchOf(
  id: string,
  endpoint: Record<string, unknown>,
  log?: JsLogger,
): Promise<Record<string, unknown>> {
  const sent = get(endpoint, "unserializedPrefetchData", "reelItemWatchResponse");
  if (isObj(sent)) return sent;
  return innertubeJson(
    "reel/reel_item_watch",
    { "playerRequest": { "videoId": id }, "disablePlayerResponse": true },
    log,
  );
}

// {"continuation"?} — absent starts a new sequence. The feed itself names most Shorts by id and
// picture alone, so each of the others is asked for its title and channel. A Short that cannot be
// read is left out; the page fails only when none can.
onAccept(
  "yt/shorts",
  commandHandler(async (src, out) => {
    const args = await src.readJsonObject();
    const log = hostLogger(args, "yt/shorts");
    const ids: string[] = [];
    const endpoints: Record<string, Record<string, unknown>> = {};
    const watches: Record<string, Record<string, unknown>> = {};
    const add = (endpoint: unknown): string | undefined => {
      const id = asString(get(endpoint, "videoId"));
      if (id === undefined || !isObj(endpoint)) return undefined;
      if (get(endpoint, "adClientParams", "isAd") === true) return undefined;
      if (endpoints[id] === undefined) ids.push(id);
      endpoints[id] = endpoint;
      return id;
    };

    let token = asString(args["continuation"]);
    if (token === undefined) {
      const seed = await innertubeJson(
        "reel/reel_item_watch",
        {
          "inputType": "REEL_WATCH_INPUT_TYPE_SEEDLESS",
          "params": "CA8%3D",
          "disablePlayerResponse": true,
        },
        log,
      );
      const id = add(get(seed, "replacementEndpoint", "reelWatchEndpoint"));
      if (id !== undefined) watches[id] = seed;
      token = asString(seed["sequenceContinuation"]);
      if (token === undefined) throw JsEngineErrorImpl.parse("yt/shorts: no sequence to follow");
    }
    const sequence = await innertubeJson(
      "reel/reel_watch_sequence",
      { "sequenceParams": token },
      log,
    );
    const entries = sequence["entries"];
    if (Array.isArray(entries)) {
      for (const entry of entries) add(get(entry, "command", "reelWatchEndpoint"));
    }

    let failure: unknown;
    const read = await Promise.all(
      ids.map(async (id) => {
        const endpoint = endpoints[id]!;
        try {
          return shortOf(id, endpoint, watches[id] ?? (await watchOf(id, endpoint, log)));
        } catch (e) {
          console.warn("yt/shorts: " + id + " could not be read:", e);
          failure = e;
          return null;
        }
      }),
    );
    const items = read.filter((item): item is WireFeedItem => item !== null);
    if (items.length === 0 && failure !== undefined) throw failure;

    const page: WireFeedPage = {
      "sections": items.length > 0 ? [{ "layout": "grid", "items": items }] : [],
    };
    const next = asString(get(sequence, "continuationEndpoint", "continuationCommand", "token"));
    if (next !== undefined) page["continuation"] = next;
    const p = out.writeObjectAsJson(page);
    if (p) await p;
  }),
);
