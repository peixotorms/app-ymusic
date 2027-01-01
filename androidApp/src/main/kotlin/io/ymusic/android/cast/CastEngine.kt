package io.ymusic.android.cast

import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import io.ymusic.player.MediaEngine
import io.ymusic.player.PlayableItem
import io.ymusic.player.PlaybackConfig
import io.ymusic.player.PlaybackState
import io.ymusic.player.PlaybackStatus
import io.ymusic.player.PlayerError
import io.ymusic.player.Progress
import io.ymusic.player.VideoQualityOption
import io.ymusic.player.VideoQualityState
import kmpcommon.log.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import projectcommon.error.errorCode
import java.io.File
import java.net.DatagramSocket

/**
 * Plays an item on the connected Cast device: on a TV a YouTube video comes with its picture, a speaker gets the sound.
 * A TV that does not play the picture gets a stream every Chromecast decodes, and after that the sound alone.
 */
internal class CastEngine(
    private val scope: CoroutineScope,
    private val audioSource: CastAudioSource,
    private val videoSource: CastVideoSource,
    private val log: Logger,
) : MediaEngine<PlayableItem> {
    override val status = MutableStateFlow(PlaybackStatus(PlaybackState.Idle))
    override val progress = MutableStateFlow(Progress())
    val videoQuality = MutableStateFlow(SOUND_ONLY)
    private var session: CastSession? = null
    private var item: PlayableItem? = null
    private var server: CastMediaServer? = null
    private var audioFile: File? = null
    private var job: Job? = null
    private var streamJob: Job? = null
    private var wantedPlay = false
    private var pendingPosition = 0L
    private var loaded = false
    private var config = PlaybackConfig()

    /** The picture streams the TV did not play, of the current item. */
    private val refused = mutableSetOf<Int>()

    /** The picture stream at hand; null while only the sound plays. */
    private var video: CastVideo? = null
    private val callback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() = update()
    }

    fun attach(session: CastSession?) {
        this.session?.remoteMediaClient?.unregisterCallback(callback)
        this.session = session
        session?.remoteMediaClient?.registerCallback(callback)
        if (item == null) videoQuality.value = if (onTv()) tvQuality(actual = VideoQualityState.AUTO) else SOUND_ONLY
    }

    private fun onTv(): Boolean = session?.castDevice?.let {
        it.hasCapability(CastDevice.CAPABILITY_VIDEO_OUT) && !it.hasCapability(CastDevice.CAPABILITY_MULTIZONE_GROUP)
    } == true

    /** The size the viewer wants on the TV, with the pick's sequence number; null for the sound alone. */
    private fun wantedPicture(): Pair<String, Long>? = config.preferVideoQuality.takeUnless { config.castAudioOnly }

    private fun tvQuality(actual: String, options: List<VideoQualityOption> = videoQuality.value.options): VideoQualityState {
        val preferred = if (wantedPicture()?.first == VideoQualityState.AUTO && actual != VideoQualityState.AUDIO_ONLY) VideoQualityState.AUTO else actual
        return VideoQualityState(options, actual, preferred, onOtherScreen = true)
    }

    override fun init() {
        if (status.value.state is PlaybackState.Uninitialized) status.value = PlaybackStatus(PlaybackState.Idle)
    }

    override fun load(source: PlayableItem, startPositionMs: Long, playWhenReady: Boolean, config: PlaybackConfig) {
        stop()
        this.config = config
        item = source
        videoQuality.value = SOUND_ONLY
        wantedPlay = playWhenReady
        pendingPosition = startPositionMs
        progress.value = Progress(positionMs = startPositionMs, durationMs = source.durationMs ?: -1L)
        start(source)
    }

    /** Sends [source] to the device from [pendingPosition], in place of what it plays. */
    private fun start(source: PlayableItem) {
        retire()
        status.value = PlaybackStatus(PlaybackState.Prepared(wantedPlay, buffering = true, ended = false))
        val onTv = onTv() && source is PlayableItem.YtMedia && !source.live
        val pictured = onTv && wantedPicture() != null && NO_STREAM !in refused
        videoQuality.value = when {
            !onTv -> SOUND_ONLY
            pictured -> tvQuality(actual = VideoQualityState.AUTO)
            else -> tvQuality(actual = VideoQualityState.AUDIO_ONLY)
        }
        job = scope.launch {
            var failureCode = "E60078"
            try {
                val video = if (pictured) openVideo(source) else null
                this@CastEngine.video = video
                failureCode = if (video == null) "E60072" else "E60078"
                val prepared = if (video == null) {
                    val file = audioSource.newFile()
                    audioFile = file
                    audioSource.prepare(source, file)
                } else {
                    null
                }
                if (video == null) failureCode = "E60073"
                val cast = session ?: error("Cast session ended")
                val receiverAddress = checkNotNull(cast.castDevice).inetAddress
                val host = withContext(Dispatchers.IO) {
                    DatagramSocket().use {
                        it.connect(receiverAddress, 8009)
                        it.localAddress.hostAddress ?: error("no route to Cast device")
                    }
                }
                val server = if (video == null) {
                    checkNotNull(prepared).let { CastMediaServer.of(host, it.file, it.mimeType) }
                } else {
                    CastMediaServer.of(host, video.stream)
                }
                this@CastEngine.server = server
                withContext(Dispatchers.IO) {
                    try {
                        server.start()
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    } catch (error: Throwable) {
                        server.stop()
                        throw error
                    }
                }
                if (video != null) streamJob = launchStream(video)
                val mimeType = prepared?.mimeType ?: CastMediaServer.DASH_MIME_TYPE
                val media = MediaInfo.Builder(server.url)
                    .setContentType(mimeType)
                    .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
                    .setMetadata(metadata(source, video = video != null || onTv() && mimeType.startsWith("video/")))
                    .apply { source.durationMs?.let { setStreamDuration(it) } }
                    .build()
                val remote = cast.remoteMediaClient ?: error("Cast media client unavailable")
                if (video == null) failureCode = "E60074"
                val sentAt = System.nanoTime()
                val loadPosition = pendingPosition
                remote.load(
                    MediaLoadRequestData.Builder().setMediaInfo(media)
                        .setCurrentTime(loadPosition).setAutoplay(wantedPlay).build(),
                ).setResultCallback { result ->
                    if (this@CastEngine.server !== server) return@setResultCallback
                    if (!result.status.isSuccess) {
                        failed(IllegalStateException("Cast load failed: ${result.status.statusCode}"), failureCode)
                    } else {
                        loaded = true
                        applyConfig()
                        if (pendingPosition != loadPosition) seekTo(pendingPosition)
                        if (wantedPlay) remote.play() else remote.pause()
                        update()
                    }
                }
                while (true) {
                    delay(500)
                    if (!loaded && System.nanoTime() - sentAt > if (video == null) SOUND_TIMEOUT_NS else VIDEO_TIMEOUT_NS) {
                        failed(IllegalStateException("Cast load response timed out"), failureCode)
                        break
                    }
                    update()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                ensureActive()
                failed(error, failureCode)
            }
        }
    }

    /** Null when [source] has no picture a TV plays, or none that this TV did not refuse. */
    private suspend fun openVideo(source: PlayableItem): CastVideo? {
        val quality = config.preferVideoQuality.first
        val without = refused.toSet()
        val video = withContext(Dispatchers.IO) { videoSource.open(checkNotNull(source.videoId), quality, without) }
        videoQuality.value = when {
            video != null -> tvQuality(video.quality, video.options)
            without.isEmpty() -> NO_PICTURE
            else -> tvQuality(actual = VideoQualityState.AUDIO_ONLY)
        }
        return video
    }

    private fun launchStream(video: CastVideo): Job = scope.launch {
        try {
            withContext(Dispatchers.IO) { video.stream.run() }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            ensureActive()
            failed(error, "E60078")
        }
    }

    private fun metadata(source: PlayableItem, video: Boolean) =
        MediaMetadata(if (video) MediaMetadata.MEDIA_TYPE_MOVIE else MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            putString(MediaMetadata.KEY_TITLE, source.displayTitle)
            source.displaySubtitle?.let { putString(if (video) MediaMetadata.KEY_SUBTITLE else MediaMetadata.KEY_ARTIST, it) }
        }

    /** A failure of the picture goes on with the next best thing; one of the sound ends the item. */
    private fun failed(error: Throwable, failureCode: String) {
        val source = item
        if (failureCode != "E60078" || source == null || session == null) return fail(error, failureCode)
        log.log(Logger.Level.WARN, "Cast picture failed ($failureCode) itag=${video?.itag} ${served()}", error)
        // No stream at hand: the video's streams could not be had at all.
        refused += video?.itag ?: NO_STREAM
        pendingPosition = progress.value.positionMs
        start(source)
    }

    private fun fail(error: Throwable, failureCode: String) {
        val savedProgress = progress.value
        val play = wantedPlay
        log.log(Logger.Level.WARN, "Cast playback failed ($failureCode) ${served()}", error)
        stop()
        progress.value = savedProgress
        status.value = PlaybackStatus(PlaybackState.Error(PlayerError(error.errorCode() ?: failureCode, cause = error)), playWhenReady = play)
    }

    private fun served() = "requests=${server?.requestCount ?: 0} bytes=${server?.bytesRead ?: 0}"

    private fun update() {
        if (!loaded) return
        val remote = session?.remoteMediaClient ?: return
        if (remote.mediaInfo?.contentId != server?.url) return
        val mediaStatus = remote.mediaStatus ?: return
        if (mediaStatus.playerState == MediaStatus.PLAYER_STATE_IDLE && mediaStatus.idleReason == MediaStatus.IDLE_REASON_ERROR) {
            failed(IllegalStateException("Cast receiver could not play the item"), if (video == null) "E60075" else "E60078")
            return
        }
        val ended = mediaStatus.playerState == MediaStatus.PLAYER_STATE_IDLE && mediaStatus.idleReason == MediaStatus.IDLE_REASON_FINISHED
        wantedPlay = remote.isPlaying || remote.isBuffering || ended
        status.value = PlaybackStatus(PlaybackState.Prepared(wantedPlay, remote.isBuffering, ended))
        progress.value = Progress.of(remote.approximateStreamPosition, remote.streamDuration)
    }

    override fun play() {
        wantedPlay = true
        status.value = status.value.copy(
            state = (status.value.state as? PlaybackState.Prepared)?.copy(playWhenReady = true) ?: status.value.state,
            playWhenReady = true,
        )
        if (loaded) session?.remoteMediaClient?.play()
    }

    override fun pause() {
        wantedPlay = false
        status.value = status.value.copy(
            state = (status.value.state as? PlaybackState.Prepared)?.copy(playWhenReady = false) ?: status.value.state,
            playWhenReady = false,
        )
        if (loaded) session?.remoteMediaClient?.pause()
    }

    override fun seekTo(positionMs: Long) {
        pendingPosition = positionMs.coerceAtLeast(0L)
        if (loaded) session?.remoteMediaClient?.seek(MediaSeekOptions.Builder().setPosition(pendingPosition).build())
        else progress.value = progress.value.copy(positionMs = pendingPosition)
    }

    /** Drops what is served now, without a word to the device. */
    private fun retire() {
        job?.cancel()
        job = null
        streamJob?.cancel()
        streamJob = null
        loaded = false
        video = null
        val oldServer = server
        val oldFile = audioFile
        server = null
        audioFile = null
        if (oldServer == null && oldFile == null) return
        scope.launch(Dispatchers.IO) {
            oldServer?.stop()
            oldFile?.delete()
        }
    }

    override fun stop() {
        if (loaded) session?.remoteMediaClient?.stop()
        retire()
        item = null
        refused.clear()
        status.value = PlaybackStatus(PlaybackState.Idle)
        progress.value = Progress()
    }

    override fun reset() = stop()
    override fun release() {
        stop()
        attach(null)
    }

    override fun setConfig(config: PlaybackConfig) {
        val before = wantedPicture()
        this.config = config
        val source = item
        if (source is PlayableItem.YtMedia && onTv() && wantedPicture() != before) {
            refused.clear()
            pendingPosition = progress.value.positionMs
            start(source)
        } else {
            applyConfig()
        }
    }

    private fun applyConfig() {
        if (!loaded) return
        session?.remoteMediaClient?.setStreamVolume(config.volume.toDouble())
        session?.remoteMediaClient?.setPlaybackRate(config.speed.toDouble().coerceIn(0.5, 2.0))
    }

    private companion object {
        /** What a speaker plays, and a local file wherever it plays. */
        val SOUND_ONLY = VideoQualityState(emptyList(), VideoQualityState.AUDIO_ONLY, VideoQualityState.AUDIO_ONLY)

        /** A TV has the item, and the item has no picture for it. */
        val NO_PICTURE = SOUND_ONLY.copy(hasVideo = false, onOtherScreen = true)
        const val NO_STREAM = 0
        const val SOUND_TIMEOUT_NS = 15_000_000_000L
        const val VIDEO_TIMEOUT_NS = 30_000_000_000L
    }
}
