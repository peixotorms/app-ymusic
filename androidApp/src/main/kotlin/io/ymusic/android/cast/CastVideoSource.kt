package io.ymusic.android.cast

import io.ymusic.download.SabrSpecResolver
import io.ymusic.download.SpecRemint
import io.ymusic.player.VideoQualityOption
import io.ymusic.ytmedia.cache.MediaCache
import io.ymusic.ytmedia.dash.DashStream
import io.ymusic.ytmedia.sabr.SabrAttestationPending
import io.ymusic.ytmedia.sabr.SabrPoTokenInvalid
import io.ymusic.ytmedia.sabr.SabrStreamSpec
import kmpcommon.log.Logger
import kmphttp.KmpHttpClient
import kotlinx.coroutines.CancellationException
import java.io.IOException

/** A YouTube video for a TV: [stream] carries it at [quality], and [options] is what the quality menu offers. */
internal class CastVideo(val stream: DashStream, val quality: String, val options: List<VideoQualityOption>) {
    val itag: Int get() = stream.video.format.itag
}

internal class CastVideoSource(
    private val resolver: SabrSpecResolver,
    private val client: KmpHttpClient,
    private val userAgent: String,
    private val cache: MediaCache,
    private val logger: Logger,
) {
    @Volatile private var resolved: SabrStreamSpec? = null

    /** [videoId] at [quality], without the streams the TV [refused]; null when it has none a TV plays. */
    suspend fun open(videoId: String, quality: String, refused: Set<Int>): CastVideo? {
        val spec = resolved?.takeIf { it.videoId == videoId } ?: resolver.resolve(videoId).spec.also { resolved = it }
        val videos = castVideoFormats(spec.formats)
        val video = castVideoFormat(videos, quality, refused) ?: return null
        val audio = castAudioFormat(spec.formats)?.takeIf { it.indexRangeEnd > 0 } ?: return null
        logger.log(Logger.Level.INFO, "Cast video itag=${video.itag} ${video.width}x${video.height} codec=${video.mimeType} audio=${audio.itag}")
        val stream = DashStream(spec, video, audio, cache, client, userAgent, { renew(videoId, it) }, logger)
        return CastVideo(stream, video.castQuality.quality, castQualityOptions(videos))
    }

    /** The video's streams again, on a new token when [refusal] was about the token. */
    private suspend fun renew(videoId: String, refusal: IOException): SabrStreamSpec = try {
        val minted = if (refusal is SabrPoTokenInvalid || refusal is SabrAttestationPending) resolver.remint(videoId) as? SpecRemint.Minted else null
        (minted?.video ?: resolver.resolve(videoId)).spec.also { resolved = it }
    } catch (error: CancellationException) {
        throw error
    } catch (error: IOException) {
        throw error
    } catch (error: Exception) {
        throw IOException("resolving the video again failed", error)
    }
}
