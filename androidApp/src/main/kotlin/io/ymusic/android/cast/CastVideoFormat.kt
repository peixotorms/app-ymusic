package io.ymusic.android.cast

import io.ymusic.player.VideoQualityOption
import io.ymusic.player.VideoQualityState
import io.ymusic.ytmedia.dash.codecs
import io.ymusic.ytmedia.sabr.AdaptiveFormat

/** H.264 levels are ten times their number: 4.1 is the highest every Chromecast with a picture decodes. */
private const val EVERY_CHROMECAST_LEVEL = 41
private const val MAX_LINES = 1080

/** The streams of [formats] a TV may play, the best first: H.264 up to 1080p, in MP4 with its index. */
internal fun castVideoFormats(formats: List<AdaptiveFormat>): List<AdaptiveFormat> = formats
    .filter { it.mimeTypeWithoutCodec == "video/mp4" && it.h264Level != null && it.clen > 0 && it.indexRangeEnd > 0 && it.lines in 1..MAX_LINES }
    .sortedWith(compareBy({ -it.lines }, { -it.clen }))

/** What the quality menu offers for [videos], in the order the phone's own player lists it. */
internal fun castQualityOptions(videos: List<AdaptiveFormat>): List<VideoQualityOption> =
    if (videos.isEmpty()) {
        emptyList()
    } else {
        VideoQualityState.LOCAL_BASE_OPTIONS + videos.map { it.castQuality }.distinct()
    }

/**
 * The stream of [videos] for [quality]: that size or the next smaller one, else the smallest. Auto, and the second
 * try after a TV [refused] a stream, take the best one every Chromecast plays; null once it refused such a one.
 */
internal fun castVideoFormat(videos: List<AdaptiveFormat>, quality: String, refused: Set<Int>): AdaptiveFormat? {
    val common = videos.filter { checkNotNull(it.h264Level) <= EVERY_CHROMECAST_LEVEL }
    if (refused.isNotEmpty()) return common.firstOrNull().takeIf { common.none { it.itag in refused } }
    val lines = VideoQualityState.heightForQuality(quality) ?: return common.firstOrNull() ?: videos.lastOrNull()
    return videos.firstOrNull { it.lines <= lines } ?: videos.lastOrNull()
}

internal val AdaptiveFormat.castQuality: VideoQualityOption get() = VideoQualityState.optionForHeight(lines)

/** The number that names a size: 1080 for 1920×1080, for a 1920×804 film and for a portrait 1080×1920. */
private val AdaptiveFormat.lines: Int
    get() = maxOf(minOf(width ?: 0, height ?: 0), maxOf(width ?: 0, height ?: 0) * 9 / 16)

/** `avc1.PPCCLL`: the level is the last byte. */
private val AdaptiveFormat.h264Level: Int?
    get() = codecs.takeIf { it.startsWith("avc1.") && it.length == "avc1.PPCCLL".length }?.takeLast(2)?.toIntOrNull(16)
