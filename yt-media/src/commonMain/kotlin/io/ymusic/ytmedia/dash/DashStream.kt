package io.ymusic.ytmedia.dash

import io.ymusic.ytmedia.cache.MediaCache
import io.ymusic.ytmedia.cache.PinnedSource
import io.ymusic.ytmedia.cache.SegmentIndex
import io.ymusic.ytmedia.sabr.AdaptiveFormat
import io.ymusic.ytmedia.sabr.DownloadFile
import io.ymusic.ytmedia.sabr.MediaHeader
import io.ymusic.ytmedia.sabr.SabrSession
import io.ymusic.ytmedia.sabr.SabrStreamSpec
import io.ymusic.ytmedia.sabr.SabrTrack
import kmpcommon.WorkerThread
import kmpcommon.log.Logger
import kmphttp.KmpHttpClient
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okio.Buffer
import okio.BufferedSink
import okio.IOException
import okio.Sink
import okio.Timeout
import okio.buffer
import okio.use
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * One video as an on-demand DASH presentation for a player that reads byte ranges over HTTP: [manifest] names the
 * two MP4 streams, and each [DashTrack] answers any byte of its stream, in any order. [run] fetches from googlevideo
 * into [cache] what the player reads and a stretch ahead of it, restarting where the player jumps to.
 *
 * A stream's bytes are its progressive file: `ftyp`/`moov`, then the `sidx` at the format's index range, then the
 * segments that `sidx` lists, which are SABR's segments 1, 2, ….
 */
class DashStream(
    private val spec: SabrStreamSpec,
    videoFormat: AdaptiveFormat,
    audioFormat: AdaptiveFormat,
    private val cache: MediaCache,
    private val client: KmpHttpClient,
    private val userAgent: String,
    /** The same video resolved again, after googlevideo refused the session at hand; given the refusal. */
    private val refresh: suspend (IOException) -> SabrStreamSpec,
    private val logger: Logger? = null,
) {
    private val opened = Channel<Unit>(Channel.CONFLATED)
    val video = DashTrack(videoFormat, cache, opened)
    val audio = DashTrack(audioFormat, cache, opened)
    private val tracks = listOf(video, audio)

    val manifest: String = dashManifest(videoFormat, audioFormat, VIDEO_FILE, AUDIO_FILE)

    /** Fetches until cancelled. Throws when the player has run dry and googlevideo still gives nothing. */
    suspend fun run() {
        var current = spec
        var failures = 0
        var failed: IOException? = null
        try {
            while (true) {
                if (tracks.all { it.hasAhead(AHEAD_LOW_MS) }) {
                    withTimeoutOrNull(IDLE) { opened.receive() }
                    continue
                }
                val before = tracks.sumOf { it.fetched }
                try {
                    failed?.let { error ->
                        current = refresh(error)
                        check(tracks.all { track -> current.formats.any { it.cacheKey == track.format.cacheKey } }) {
                            "the streams changed while they played"
                        }
                    }
                    failed = null
                    fetch(current)
                    failures = 0
                } catch (error: CancellationException) {
                    throw error
                } catch (error: IOException) {
                    if (tracks.sumOf { it.fetched } > before) failures = 0
                    if (++failures > MAX_FAILURES && tracks.any { it.isDry() }) throw error
                    logger?.log(Logger.Level.WARN, "stream session failed ($failures), resolving again", error)
                    failed = error
                    delay(1.seconds * minOf(failures, MAX_FAILURES))
                }
            }
        } catch (error: Throwable) {
            tracks.forEach { it.fail(error) }
            throw error
        }
    }

    /** One SABR session from where each track has its next gap, until enough is ahead or the player went elsewhere. */
    private suspend fun fetch(spec: SabrStreamSpec) = coroutineScope {
        tracks.forEach { it.startAtGap() }
        val finished = CompletableDeferred<Unit>()
        val session = launch {
            SabrSession(logger = logger).download(
                client = client,
                userAgent = spec.userAgent ?: userAgent,
                spec = spec,
                audio = SabrTrack(audio.format, audio),
                video = SabrTrack(video.format, video),
                mediaCache = cache,
                segmentIndex = Segments(tracks),
            )
            finished.complete(Unit)
        }
        var astray = 0
        while (!finished.isCompleted) {
            delay(POLL)
            tracks.forEach { it.readIndex() }
            if (hasPlenty() || tracks.any { it.isStuck() }) break
            astray = if (tracks.any { it.isAstray() }) astray + 1 else 0
            if (astray >= ASTRAY_POLLS) break
        }
        session.cancelAndJoin()
        check(tracks.none { it.isStuck(sessionDone = finished.isCompleted) }) { "fetched bytes did not stay in the player cache" }
    }

    /** A smaller cache than what is ahead would drop what plays next, so the bytes count too. */
    private fun hasPlenty(): Boolean = tracks.all { it.hasAhead(AHEAD_LOW_MS) } &&
        (tracks.all { it.hasAhead(AHEAD_HIGH_MS) } || tracks.any { it.aheadBytes() >= AHEAD_HIGH_BYTES })

    /** Lets [SabrSession] start at any segment: the one before a track's start counts as already downloaded. */
    private class Segments(private val tracks: List<DashTrack>) : SegmentIndex {
        private fun track(itag: Int, lmt: Long) = tracks.firstOrNull { it.format.itag == itag && it.format.lmt == lmt }

        override fun findByByteOffset(itag: Int, lmt: Long, byteIndex: Long): MediaHeader? =
            track(itag, lmt)?.lastSegmentWithin(byteIndex)

        override fun save(header: MediaHeader) = Unit
        override fun findByStartTime(itag: Int, lmt: Long, playerMs: Long): MediaHeader? = null
        override fun findBySegmentIndex(itag: Int, lmt: Long, seg: Int): MediaHeader? = null
        override fun delete(itag: Int, lmt: Long, seg: Int) = Unit
        override fun markDownloadTime(itag: Int, lmt: Long) = Unit
        override fun putFormatInit(itag: Int, lmt: Long, bytes: ByteArray) = Unit
        override fun formatInit(itag: Int, lmt: Long): ByteArray? = null
        override fun cleanup(keepKeys: Set<String>) = Unit
    }

    companion object {
        const val VIDEO_FILE = "video.mp4"
        const val AUDIO_FILE = "audio.m4a"

        /** Most songs are fetched in one go; a long video in stretches, so the cache keeps what is about to play. */
        private const val AHEAD_LOW_MS = 60_000L
        private const val AHEAD_HIGH_MS = 240_000L
        private const val AHEAD_HIGH_BYTES = 80L * 1024 * 1024
        private const val MAX_FAILURES = 3
        private val POLL = 50.milliseconds
        private val IDLE = 2.seconds
        private const val ASTRAY_POLLS = 6
    }
}

/** One byte stream of a [DashStream]. As a [DownloadFile] it only counts: the bytes go to the cache. */
class DashTrack internal constructor(
    val format: AdaptiveFormat,
    private val cache: MediaCache,
    private val opened: SendChannel<Unit>,
) : DownloadFile {
    private class Read(var position: Long) {
        /** The player asked for bytes far from here since: it jumped away, and this request may be a dead one. */
        var left = false
    }

    private val lock = SynchronizedObject()
    private val reads = LinkedHashSet<Read>()
    private var lastRead = 0L
    private var startGap = 0L

    @Volatile private var segments: List<DashSegment> = emptyList()

    @Volatile private var head = 0L

    @Volatile private var failure: Throwable? = null

    internal var fetched = 0L
        private set

    val length: Long get() = format.clen

    /** A blocking reader of `[position, end)`. Close it when the player hangs up. */
    fun open(position: Long, end: Long): DashReader {
        val read = Read(position)
        synchronized(lock) {
            reads.forEach { if (position - it.position !in -NEIGHBOUR..NEIGHBOUR) it.left = true }
            reads += read
            lastRead = position
        }
        opened.trySend(Unit)
        return object : DashReader {
            private var source: PinnedSource? = null
            private var sourceEnd = position

            @WorkerThread
            override fun available(): Boolean {
                if (source != null || read.position >= end) return true
                failure?.let { throw IOException("the stream failed: ${it.message}", it) }
                val cached = cache.blobs.cachedLength(format.cacheKey, read.position, end - read.position)
                if (cached <= 0) return false
                source = cache.blobs.read(format.cacheKey, read.position, cached) ?: return false
                sourceEnd = read.position + cached
                return true
            }

            @WorkerThread
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (read.position >= end) return -1
                val from = source ?: return 0
                val count = from.read(sink, byteCount)
                if (count > 0) {
                    synchronized(lock) {
                        read.position += count
                        if (!read.left) lastRead = read.position
                    }
                }
                if (count < 0 || read.position >= sourceEnd) {
                    from.close()
                    source = null
                }
                return count.coerceAtLeast(0)
            }

            override fun close() {
                synchronized(lock) { reads -= read }
                source?.close()
                source = null
            }
        }
    }

    internal fun fail(error: Throwable) {
        failure = error
    }

    /** Where the player reads now: its earliest request still open, or where the last one ended. */
    private fun wanted(): Long = synchronized(lock) { reads.filter { !it.left }.minOfOrNull { it.position } ?: lastRead }

    /** The first byte missing from where the player reads, or the stream's length. */
    private fun gap(): Long {
        val from = wanted()
        if (from >= length) return length
        return from + cache.blobs.cachedLength(format.cacheKey, from, length - from).coerceAtLeast(0)
    }

    internal fun aheadBytes(): Long = gap() - wanted()

    /** At least [ms] of the stream after where the player reads is here, or all the rest of it. */
    internal fun hasAhead(ms: Long): Boolean {
        val gap = gap()
        if (gap >= length) return true
        val segments = segments.ifEmpty { return false }
        val from = wanted()
        return (segments.lastOrNull { it.start <= gap }?.startMs ?: 0) - (segments.lastOrNull { it.start <= from }?.startMs ?: 0) >= ms
    }

    /** The player waits for a byte that is not here. */
    internal fun isDry(): Boolean = synchronized(lock) { reads.any { !it.left } } && gap().let { it < length && it == wanted() }

    internal fun readIndex() {
        if (segments.isNotEmpty()) return
        val size = format.indexRangeEnd - format.indexRangeStart + 1
        val source = cache.blobs.read(format.cacheKey, format.indexRangeStart, size) ?: return
        segments = source.buffer().use { parseSidx(it, format.indexRangeEnd + 1) }
    }

    internal fun startAtGap() {
        readIndex()
        val gap = gap()
        startGap = gap
        head = when {
            gap >= length -> length
            else -> segments.lastOrNull { it.start <= gap }?.start ?: 0L
        }
    }

    /** The session will not come to the gap soon: it lies behind, or far ahead. */
    internal fun isAstray(): Boolean {
        val segments = segments.ifEmpty { return false }
        val gap = gap()
        if (gap >= length) return false
        val now = segments.indexOfLast { it.start <= head }
        val wanted = segments.indexOfLast { it.start <= gap }
        return wanted < now - 1 || wanted > now && segments[wanted].startMs - segments[now.coerceAtLeast(0)].startMs > JUMP_MS
    }

    /** The session passed the gap it started at, and the gap is still there: the cache did not take the bytes. */
    internal fun isStuck(sessionDone: Boolean = false): Boolean {
        readIndex()
        val gap = gap()
        // A segment is in the cache once the next one begins; the last one, once the session is done.
        val end = if (segments.isEmpty()) format.indexRangeEnd + 1 else segments.lastOrNull { it.start <= gap }?.end ?: return false
        return gap < length && (segments.isEmpty() || gap == startGap) && (head > end || sessionDone && head >= end)
    }

    internal fun lastSegmentWithin(byteIndex: Long): MediaHeader? {
        val at = segments.indexOfLast { it.end - 1 <= byteIndex }
        if (at >= 0) return segments[at].let { header(at + 1, it.start, it.end - it.start, it.startMs, it.durationMs) }
        if (segments.isEmpty() || format.indexRangeEnd > byteIndex) return null
        return header(0, 0, format.indexRangeEnd + 1, null, null)
    }

    private fun header(segment: Int, start: Long, size: Long, startMs: Long?, durationMs: Long?) = MediaHeader(
        headerId = 0, videoId = "", itag = format.itag, lmt = format.lmt, xtag = format.xtag, startRange = start,
        isInitSegment = segment == 0, segmentIndex = segment, startMs = startMs, durationMs = durationMs, contentLength = size,
    )

    override fun length(): Long = head

    override fun appendSink(): BufferedSink = object : Sink {
        override fun write(source: Buffer, byteCount: Long) {
            source.skip(byteCount)
            head += byteCount
            fetched += byteCount
        }

        override fun flush() = Unit
        override fun timeout(): Timeout = Timeout.NONE
        override fun close() = Unit
    }.buffer()

    override fun close() = Unit

    private companion object {
        const val NEIGHBOUR = 16L * 1024 * 1024
        const val JUMP_MS = 20_000L
    }
}

/** Bytes of a [DashTrack] as they arrive. Not thread-safe; [close] from the reading thread. */
interface DashReader {
    /** Whether [read] has bytes now, or the range is done. Throws once the stream failed for good. */
    fun available(): Boolean

    /** Up to [byteCount] bytes; 0 when none are there yet, -1 at the end of the range. */
    fun read(sink: Buffer, byteCount: Long): Long

    fun close()
}
