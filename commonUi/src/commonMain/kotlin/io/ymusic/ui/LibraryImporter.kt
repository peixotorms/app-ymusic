package io.ymusic.ui

import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.extractChannelDetail
import io.ymusic.dynamicengine.yt.extractMusicBrowse
import io.ymusic.dynamicengine.yt.extractMusicLibrary
import io.ymusic.dynamicengine.yt.extractPlaylistDetail
import io.ymusic.settings.AppSettings
import io.ymusic.settings.flow
import io.ymusic.settings.put
import io.ymusic.ui.ownlibrary.LibrarySource
import io.ymusic.ui.ownlibrary.OwnLibraryStore
import io.ymusic.ui.ownlibrary.toOwnItem
import kmpcommon.log.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import projectcommon.error.errorCode
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Copies the signed-in account's likes and playlists from YT Music and YouTube into the own
 * library. Both are only read: what the user removed there disappears here, what they added
 * appears, and nothing this app does is written back.
 */
@OptIn(ExperimentalTime::class)
class LibraryImporter(private val graph: AppGraph, private val store: OwnLibraryStore, private val scope: CoroutineScope) {
    private val log = graph.logger?.fork("library-import")
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    /** The code of the last run's first failure; null when it finished clean. */
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /** Starts an import unless one runs, the user is signed out or offline, or the last one is younger than [minAgeMs]. */
    fun start(minAgeMs: Long = MIN_INTERVAL_MS) {
        if (_running.value || !graph.account.signedIn.value || graph.offline.value != OfflineState.Online) return
        val last = graph.settings.flow(AppSettings.lastImportAt).value.toLongOrNull() ?: 0L
        val now = Clock.System.now().toEpochMilliseconds()
        if (now - last < minAgeMs) return
        _running.value = true
        scope.launch {
            try {
                val failures = ArrayList<String>()
                importMusic(failures)
                importVideo(failures)
                _lastError.value = failures.firstOrNull()
                graph.settings.put(AppSettings.lastImportAt, Clock.System.now().toEpochMilliseconds().toString())
            } finally {
                _running.value = false
            }
        }
    }

    private suspend fun importMusic(failures: MutableList<String>) {
        val mode = AppMode.Music
        val source = LibrarySource.YT_MUSIC
        attempt(failures, "liked music") {
            store.replaceSourceSnapshot(mode, source, null, "", videos { engines.extractMusicBrowse("$MusicBrowsePrefix?id=VLLM", it, log) })
        }
        val playlists = attempt(failures, "music playlists") {
            everyPage { engines.extractMusicLibrary(it, log) }.filter { it.kind == YtFeedItem.KIND_PLAYLIST && !it.album && it.url != null }
        } ?: return
        val kept = HashSet<String>()
        var complete = true
        for (playlist in playlists) {
            val url = playlist.url ?: continue
            val remoteId = playlist.id.removePrefix("VL")
            if (remoteId in AutoLists || remoteId.startsWith("RD")) continue
            kept += remoteId
            val done = attempt(failures, "music playlist") {
                store.replaceSourceSnapshot(mode, source, remoteId, playlist.title, videos { engines.extractMusicBrowse(url, it, log) })
            }
            if (done == null) complete = false
        }
        if (complete) store.dropMissingSourceLists(mode, source, kept)
    }

    private suspend fun importVideo(failures: MutableList<String>) {
        val mode = AppMode.Video
        val source = LibrarySource.YOUTUBE
        attempt(failures, "liked videos") {
            store.replaceSourceSnapshot(mode, source, null, "", videos { engines.extractPlaylistDetail("/playlist?list=LL", it, log) })
        }
        val playlists = attempt(failures, "playlists") {
            everyPage { engines.extractChannelDetail("/feed/playlists", it, log) }.filter { it.kind == YtFeedItem.KIND_PLAYLIST && it.url != null }
        } ?: return
        val kept = HashSet<String>()
        var complete = true
        for (playlist in playlists) {
            val url = playlist.url ?: continue
            val remoteId = url.substringAfter("list=", "").substringBefore('&').ifEmpty { playlist.id }.removePrefix("VL")
            if (remoteId == "LL" || remoteId == "LM" || remoteId.startsWith("RD") || !kept.add(remoteId)) continue
            val done = attempt(failures, "playlist") {
                store.replaceSourceSnapshot(mode, source, remoteId, playlist.title, videos { engines.extractPlaylistDetail(url, it, log) })
            }
            if (done == null) complete = false
        }
        if (complete) store.dropMissingSourceLists(mode, source, kept)
    }

    private val engines get() = graph.engines

    private suspend fun videos(fetch: suspend (String?) -> YtFeedPage) =
        everyPage(fetch).filter { it.kind == YtFeedItem.KIND_VIDEO }.distinctBy { it.id }.map { it.toOwnItem() }

    private suspend fun everyPage(fetch: suspend (String?) -> YtFeedPage): List<YtFeedItem> {
        val all = ArrayList<YtFeedItem>()
        var token: String? = null
        var pages = 0
        do {
            val page = fetch(token)
            // A page that could not be read whole is no snapshot: importing it would drop what it is missing.
            page.partialErrorCode?.let { throw PartialImportException(it) }
            all += page.sections.flatMap { it.items }
            token = page.continuation
            pages++
        } while (token != null && pages < MAX_PAGES && all.size < MAX_ITEMS)
        return all
    }

    /** Runs one step; a failure is recorded and the import moves on. Null = failed. */
    private suspend fun <T> attempt(failures: MutableList<String>, what: String, block: suspend () -> T): T? = try {
        block()
    } catch (c: CancellationException) {
        throw c
    } catch (e: Exception) {
        log?.log(Logger.Level.WARN, "import failed: $what", e)
        failures += (e as? PartialImportException)?.code ?: e.errorCode() ?: "E28014"
        null
    }

    private class PartialImportException(val code: String) : Exception("page incomplete: $code")

    companion object {
        const val MIN_INTERVAL_MS = 60 * 60 * 1000L

        /** A pull-down asks for an import now; this keeps repeated pulls from re-reading YouTube each time. */
        const val PULL_DOWN_MIN_AGE_MS = 2 * 60 * 1000L
        private const val MAX_PAGES = 100
        private const val MAX_ITEMS = 5000

        /** YT Music's built-in lists: Liked music is imported as likes, Episodes for later is not music. */
        private val AutoLists = setOf("LM", "SE")
    }
}
