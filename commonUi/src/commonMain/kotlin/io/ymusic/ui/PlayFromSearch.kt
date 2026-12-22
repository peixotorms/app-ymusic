package io.ymusic.ui

import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.extractMusicBrowse
import io.ymusic.dynamicengine.yt.extractPlaylistDetail
import io.ymusic.dynamicengine.yt.musicSearch
import io.ymusic.dynamicengine.yt.search
import io.ymusic.player.QueueSource
import io.ymusic.ui.ownlibrary.OwnLibraryStore
import io.ymusic.ui.ownlibrary.OwnListKind
import kmpcommon.log.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import projectcommon.error.runSuspendCatching

/** The kind of thing a voice request names (Android's EXTRA_MEDIA_FOCUS); [Any] = unspecified. */
enum class SearchFocus { Any, Song, Artist, Album, Playlist }

/**
 * Play what a voice command asks for ("play Eminem on YMusic"): the user's own music and stations
 * ([playOwn]), else the music search's top result, or with a [focus] the first result of that kind,
 * else the first video YouTube finds. A song plays with its radio, an artist its top song
 * with radio, an album / playlist through its list. False when nothing playable matched.
 */
suspend fun PlaybackCoordinator.playFromSearch(query: String, focus: SearchFocus = SearchFocus.Any): Boolean {
    if (playOwn(query, focus)) return true
    val engines = graph.engines
    val log = graph.logger?.fork("play-from-search")
    val results = engines.musicSearch(query = query, logger = log).items()
    val wantedKind = when (focus) {
        SearchFocus.Song -> YtFeedItem.KIND_VIDEO
        SearchFocus.Artist -> YtFeedItem.KIND_CHANNEL
        SearchFocus.Album, SearchFocus.Playlist -> YtFeedItem.KIND_PLAYLIST
        SearchFocus.Any -> null
    }
    val pick = wantedKind?.let { kind -> results.firstOrNull { it.kind == kind } }
        ?: results.firstOrNull { it.kind in PLAYABLE_KINDS }
        ?: engines.search(query = query, logger = log).items().firstOrNull { it.kind == YtFeedItem.KIND_VIDEO }
        ?: return false
    val url = pick.url
    if (pick.kind == YtFeedItem.KIND_VIDEO || url == null) {
        val video = pick.takeIf { it.kind == YtFeedItem.KIND_VIDEO }
            ?: results.firstOrNull { it.kind == YtFeedItem.KIND_VIDEO }
            ?: return false
        playNow(video)
        return true
    }
    val page = musicList(url, log)
    val songs = page.songs()
    if (songs.isEmpty()) return false
    if (pick.kind == YtFeedItem.KIND_CHANNEL) {
        playNow(songs.first())
    } else {
        playAll(songs, source = listSource(url, page, log))
    }
    return true
}

/** Plays the YouTube list at [url] in its own order. False when it holds no songs. */
suspend fun PlaybackCoordinator.playMix(url: String): Boolean {
    val log = graph.logger?.fork("play-mix")
    val page = musicList(url, log)
    if (page.songs().isEmpty()) return false
    withContext(Dispatchers.Main) { playAll(page.songs(), shuffle = false, source = listSource(url, page, log)) }
    return true
}

/** Songs the user does not have yet, in a new order each time: Discover Mix and the style mixes without what is liked,
 *  in Kids or lately played. False when YouTube has no such mixes or nothing new in them. */
suspend fun PlaybackCoordinator.playSurprise(mixes: MusicMixes): Boolean {
    val log = graph.logger?.fork("play-surprise")
    val pool = coroutineScope {
        (listOfNotNull(mixes.discover) + mixes.styles).mapNotNull { it.url }.map { url ->
            async {
                runSuspendCatching { musicList(url, log).songs() }
                    .onFailure { log?.log(Logger.Level.WARN, "a mix did not load", it) }
                    .getOrDefault(emptyList())
            }
        }.awaitAll().flatten().distinctBy { it.id }
    }
    val library = graph.ownLibrary
    val known = library?.likedIds(AppMode.Music)?.value.orEmpty() + library?.kidsIds(AppMode.Music)?.value.orEmpty() +
        graph.playHistory?.youtubeRecent(AppMode.Music.key).orEmpty().map { it.id }
    val songs = pool.filter { it.id !in known }.shuffled()
    if (songs.isEmpty()) return false
    withContext(Dispatchers.Main) { playAll(songs, shuffle = false) }
    return true
}

/** The New Release Mix, the artists the user has liked songs of first. False when YouTube has no such mix. */
suspend fun PlaybackCoordinator.playNewReleases(mixes: MusicMixes): Boolean {
    val songs = musicList(mixes.newReleases?.url ?: return false, graph.logger?.fork("play-new")).songs()
    if (songs.isEmpty()) return false
    val liked = graph.ownLibrary?.items(OwnLibraryStore.fixedListId(AppMode.Music, OwnListKind.Liked)).orEmpty()
    val artists = liked.mapNotNull { it.artist }.map(::searchWords).toSet()
    val (known, others) = songs.partition { song -> song.channelTitle?.let(::searchWords) in artists }
    withContext(Dispatchers.Main) { playAll(known + others, shuffle = false) }
    return true
}

private suspend fun PlaybackCoordinator.musicList(url: String, log: Logger?): YtFeedPage = if (url.startsWith(MusicBrowsePrefix)) {
    graph.engines.extractMusicBrowse(url, logger = log)
} else {
    graph.engines.extractPlaylistDetail(url, logger = log)
}

private fun PlaybackCoordinator.listSource(url: String, page: YtFeedPage, log: Logger?): QueueSource? =
    PlaylistQueueSource.create(graph.engines, url, page.songs(), page.pageHeader?.itemCount, page.continuation, log?.fork("queue-source"))

private fun YtFeedPage.songs(): List<YtFeedItem> = items().filter { it.kind == YtFeedItem.KIND_VIDEO }

private val PLAYABLE_KINDS = setOf(YtFeedItem.KIND_VIDEO, YtFeedItem.KIND_CHANNEL, YtFeedItem.KIND_PLAYLIST)

private fun YtFeedPage.items(): List<YtFeedItem> = sections.flatMap { it.items }
