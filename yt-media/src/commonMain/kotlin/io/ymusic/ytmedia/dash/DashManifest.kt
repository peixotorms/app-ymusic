package io.ymusic.ytmedia.dash

import io.ymusic.ytmedia.sabr.AdaptiveFormat
import okio.BufferedSource
import okio.IOException

/** One segment of a stream: its bytes `[start, end)` and its time. */
internal class DashSegment(val start: Long, val end: Long, val startMs: Long, val durationMs: Long)

/** The segments an ISO BMFF `sidx` box lists; the first one begins at [firstByte] plus the box's own offset. */
internal fun parseSidx(source: BufferedSource, firstByte: Long): List<DashSegment> {
    source.skip(4)
    if (source.readUtf8(4) != "sidx") throw IOException("the stream's index is no sidx box")
    val version = source.readInt() ushr 24
    source.skip(4)
    val timescale = source.readInt().toLong() and 0xFFFFFFFFL
    if (timescale == 0L) throw IOException("sidx without a timescale")
    var time = if (version == 0) source.readInt().toLong() and 0xFFFFFFFFL else source.readLong()
    var position = firstByte + if (version == 0) source.readInt().toLong() and 0xFFFFFFFFL else source.readLong()
    source.skip(2)
    return List(source.readShort().toInt() and 0xFFFF) {
        val size = source.readInt()
        if (size < 0) throw IOException("sidx of indexes")
        val duration = source.readInt().toLong() and 0xFFFFFFFFL
        source.skip(4)
        val startMs = time * 1000 / timescale
        time += duration
        DashSegment(position, position + size, startMs, time * 1000 / timescale - startMs).also { position += size }
    }
}

/** An on-demand manifest over two whole MP4 streams, one per adaptation set, indexed by their own `sidx`. */
internal fun dashManifest(video: AdaptiveFormat, audio: AdaptiveFormat, videoFile: String, audioFile: String): String {
    val durationMs = maxOf(video.approxDurationMs, audio.approxDurationMs)
    return """
        |<?xml version="1.0" encoding="UTF-8"?>
        |<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011" type="static" mediaPresentationDuration="PT${durationMs / 1000}.${(durationMs % 1000).toString().padStart(3, '0')}S" minBufferTime="PT2S">
        |<Period>
        |<AdaptationSet contentType="video" mimeType="video/mp4" subsegmentAlignment="true" subsegmentStartsWithSAP="1">
        |${representation("video", video, """ width="${video.width}" height="${video.height}"""", videoFile)}
        |</AdaptationSet>
        |<AdaptationSet contentType="audio" mimeType="audio/mp4" subsegmentAlignment="true" subsegmentStartsWithSAP="1">
        |${representation("audio", audio, "", audioFile)}
        |</AdaptationSet>
        |</Period>
        |</MPD>
    """.trimMargin()
}

private fun representation(id: String, format: AdaptiveFormat, size: String, file: String): String {
    val bandwidth = format.clen * 8000 / format.approxDurationMs.coerceAtLeast(1)
    return """<Representation id="$id" codecs="${format.codecs}" bandwidth="$bandwidth"$size><BaseURL>$file</BaseURL>""" +
        """<SegmentBase indexRange="${format.indexRangeStart}-${format.indexRangeEnd}">""" +
        """<Initialization range="0-${format.indexRangeStart - 1}"/></SegmentBase></Representation>"""
}

val AdaptiveFormat.codecs: String get() = mimeType.substringAfter("codecs=", "").trim('"', ' ')
