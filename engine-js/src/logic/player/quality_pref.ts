// The user's pick is a preference that outlives the video: base.js gets it as its sticky preference
// before a load, and as a locked range, on the nearest size there is, once the sizes are known.

// setPlaybackQualityRange saves it only while the formats of a video are loaded.
const QUALITY_PREF_KEY = "yt-player-quality";
const QUALITY_PREF_TTL_MS = 31104e6;

/** A quality's height, 0 for Auto and anything else that is no size. */
function qualityHeight(quality: string): number {
  const heights: Record<string, number> = {
    "small": 240,
    "medium": 360,
    "large": 480,
    "hd720": 720,
    "hd1080": 1080,
    "hd1440": 1440,
    "hd2160": 2160,
    "hd2880": 2880,
    "highres": 4320,
  };
  return Object.prototype.hasOwnProperty.call(heights, quality) ? heights[quality]! : 0;
}

/** [picked] if it is among [available], else the next size under it, else the next one above. */
export function nearestQuality(picked: string, available: string[]): string {
  const want = qualityHeight(picked);
  if (want === 0) return picked;
  let under = "";
  let above = "";
  for (let i = 0; i < available.length; i++) {
    const q = available[i]!;
    const height = qualityHeight(q);
    if (height === 0) continue;
    if (height <= want) {
      if (under === "" || height > qualityHeight(under)) under = q;
    } else if (above === "" || height < qualityHeight(above)) above = q;
  }
  return under || above || picked;
}

/** Puts [quality] in storage, in base.js's own expiring-storage encoding, for the next load to read. */
export function writeQualityPref(quality: string): void {
  const ls = (globalThis as unknown as Record<string, unknown>)["localStorage"] as Record<
    string,
    unknown
  >;
  const now = Date.now();
  (ls["setItem"] as (k: string, v: string) => void)(
    QUALITY_PREF_KEY,
    JSON.stringify({
      "data": JSON.stringify({ "quality": qualityHeight(quality), "previousQuality": 0 }),
      "expiration": now + QUALITY_PREF_TTL_MS,
      "creation": now,
    }),
  );
}
