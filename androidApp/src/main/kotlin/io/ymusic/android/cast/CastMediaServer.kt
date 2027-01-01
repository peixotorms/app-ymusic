package io.ymusic.android.cast

import fi.iki.elonen.NanoHTTPD
import io.ymusic.ytmedia.dash.DashReader
import io.ymusic.ytmedia.dash.DashStream
import io.ymusic.ytmedia.dash.DashTrack
import okio.Buffer
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Something a Cast receiver reads by byte range. */
internal class CastResource(val mimeType: String, val length: Long, val open: (start: Long, end: Long) -> InputStream)

/** Serves one item to a Cast receiver, under a path only the receiver is told. */
internal class CastMediaServer(
    host: String,
    private val entry: String,
    private val resources: Map<String, CastResource>,
) : NanoHTTPD(host, 0) {
    private val requests = AtomicInteger()
    private val bytes = AtomicLong()
    val requestCount: Int get() = requests.get()
    val bytesRead: Long get() = bytes.get()
    private val root = "/${UUID.randomUUID()}/"
    val url: String get() {
        val host = if (hostname.contains(':')) "[$hostname]" else hostname
        return "http://$host:$listeningPort$root$entry"
    }

    override fun serve(session: IHTTPSession): Response {
        val resource = session.uri.takeIf { it.startsWith(root) }?.let { resources[it.removePrefix(root)] }
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "")
        requests.incrementAndGet()
        if (session.method == Method.OPTIONS) return cors(newFixedLengthResponse(""))
        if (session.method != Method.GET && session.method != Method.HEAD) {
            return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "")
        }
        val length = resource.length
        val range = session.headers["range"]
        var start = 0L
        var end = length - 1
        if (range != null) {
            val match = Regex("bytes=(\\d*)-(\\d*)").matchEntire(range)
            val first = match?.groupValues?.get(1).orEmpty()
            val last = match?.groupValues?.get(2).orEmpty()
            if (match == null || first.isEmpty() && last.isEmpty()) return unsatisfiable(length)
            if (first.isEmpty()) {
                val suffix = last.toLongOrNull()?.takeIf { it > 0 } ?: return unsatisfiable(length)
                start = (length - suffix).coerceAtLeast(0)
            } else {
                start = first.toLongOrNull() ?: return unsatisfiable(length)
                end = if (last.isEmpty()) end else (last.toLongOrNull() ?: return unsatisfiable(length)).coerceAtMost(end)
            }
            if (start >= length || start > end) return unsatisfiable(length)
        }
        // NanoHTTPD 2.3.1 needs an empty stream to suppress a fixed-length HEAD body.
        val input = if (session.method == Method.HEAD) ByteArrayInputStream(ByteArray(0)) else resource.open(start, end + 1)
        val monitored = object : FilterInputStream(input) {
            override fun read(): Int = input.read().also { if (it >= 0) bytes.incrementAndGet() }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = input.read(buffer, offset, length).also {
                if (it > 0) bytes.addAndGet(it.toLong())
            }
        }
        return cors(
            newFixedLengthResponse(
                if (range == null) Response.Status.OK else Response.Status.PARTIAL_CONTENT,
                resource.mimeType,
                monitored,
                end - start + 1,
            ),
        ).apply {
            addHeader("Accept-Ranges", "bytes")
            if (range != null) addHeader("Content-Range", "bytes $start-$end/$length")
        }
    }

    private fun unsatisfiable(length: Long): Response = cors(
        newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, MIME_PLAINTEXT, ""),
    ).apply { addHeader("Content-Range", "bytes */$length") }

    private fun cors(response: Response): Response = response.apply {
        closeConnection(true)
        addHeader("Access-Control-Allow-Origin", "*")
        addHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        addHeader("Access-Control-Allow-Headers", "Range, Content-Type")
        addHeader("Access-Control-Expose-Headers", "Content-Length, Content-Range, Accept-Ranges")
    }

    companion object {
        const val DASH_MIME_TYPE = "application/dash+xml"
        private const val MANIFEST_FILE = "manifest.mpd"

        fun of(host: String, file: File, mimeType: String): CastMediaServer {
            val resource = CastResource(mimeType, file.length()) { start, _ ->
                FileInputStream(file).also { it.channel.position(start) }
            }
            return CastMediaServer(host, "audio.m4a", mapOf("audio.m4a" to resource))
        }

        fun of(host: String, stream: DashStream): CastMediaServer {
            val manifest = stream.manifest.encodeToByteArray()
            return CastMediaServer(
                host,
                MANIFEST_FILE,
                mapOf(
                    MANIFEST_FILE to CastResource(DASH_MIME_TYPE, manifest.size.toLong()) { start, end ->
                        ByteArrayInputStream(manifest, start.toInt(), (end - start).toInt())
                    },
                    DashStream.VIDEO_FILE to stream.video.resource("video/mp4"),
                    DashStream.AUDIO_FILE to stream.audio.resource("audio/mp4"),
                ),
            )
        }

        private fun DashTrack.resource(mimeType: String) =
            CastResource(mimeType, length) { start, end -> ArrivingStream(open(start, end)) }
    }
}

/** A [DashReader]'s bytes, waited for as they arrive. */
private class ArrivingStream(private val reader: DashReader) : InputStream() {
    private val buffer = Buffer()

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val deadline = System.nanoTime() + PATIENCE_NS
        while (true) {
            if (reader.available()) {
                val count = reader.read(buffer, length.toLong())
                if (count < 0) return -1
                if (count > 0) return buffer.read(target, offset, length)
            } else {
                if (System.nanoTime() > deadline) throw IOException("no bytes arrived in time")
                Thread.sleep(20)
            }
        }
    }

    override fun close() = reader.close()

    private companion object {
        /** Nothing tells a waiting response that its receiver hung up, so it ends by itself. */
        const val PATIENCE_NS = 30_000_000_000L
    }
}
