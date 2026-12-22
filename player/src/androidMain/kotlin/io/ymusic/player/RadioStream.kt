@file:androidx.annotation.OptIn(UnstableApi::class)

package io.ymusic.player

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import java.security.cert.CertificateException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Marks a stream address as an HLS playlist, whatever the server calls its content. */
internal const val HLS_PLAYLIST = ".m3u8"

internal val STATION_FIRST_WAIT = 500.milliseconds
internal val STATION_LONGEST_WAIT = 10.seconds
internal val STATION_GIVE_UP = 3.minutes

/** A stream heard for this long before it dropped starts its waits over. */
internal val STATION_STEADY = 20.seconds

/** Past this pause a station goes on with what is on air. */
internal val STATION_LONG_PAUSE = 5.seconds
internal const val STATION_REFUSALS = 3

/** The address answers, and not with a stream: waiting longer does not help. */
private val REFUSED_STREAM_ERRORS = setOf(
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
    PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
)

internal fun PlaybackException.isRefusal(): Boolean =
    errorCode in REFUSED_STREAM_ERRORS || generateSequence<Throwable>(this) { it.cause }.any { it is CertificateException }

/** A station has no length and nothing to seek to. */
internal val StationProgress = Progress(seekable = false, isLive = true)

/**
 * A live stream has no more to load than what is on air, so whatever is buffered when it starts is all the reserve it
 * will have against a weak connection: a station waits for more of it than a file.
 */
internal class StationLoadControl(private val onStation: () -> Boolean) : DefaultLoadControl() {
    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        if (!onStation()) return super.shouldStartPlayback(parameters)
        val wanted = if (parameters.rebuffering) REBUFFER_US else START_US
        val live = parameters.targetLiveOffsetUs
        val reachable = if (live == C.TIME_UNSET) wanted else minOf(wanted, live / 2)
        return Util.getPlayoutDurationForMediaDuration(parameters.bufferedDurationUs, parameters.playbackSpeed) >= reachable
    }

    private companion object {
        const val START_US = 3_000_000L
        const val REBUFFER_US = 5_000_000L
    }
}

/** [title] as a station sent it when it reads as a song; some send markup, their own name, or a number twice over. */
internal fun stationSong(title: String?, station: String): String? {
    val song = title?.trim()?.takeIf { it.length <= MAX_SONG_LENGTH && !it.startsWith('<') } ?: return null
    val parts = song.split(" - ").map { it.trim() }
    val repeated = parts.size > 1 && parts.distinct().size == 1
    return song.takeUnless { repeated || song.none { it.isLetter() } || song.equals(station, ignoreCase = true) }
}

private const val MAX_SONG_LENGTH = 120
