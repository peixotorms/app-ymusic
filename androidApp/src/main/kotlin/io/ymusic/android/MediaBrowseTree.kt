package io.ymusic.android

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import io.ymusic.download.DownloadTask
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.YtSection
import io.ymusic.dynamicengine.yt.extractMusicBrowse
import io.ymusic.dynamicengine.yt.extractPlaylistDetail
import io.ymusic.dynamicengine.yt.musicSearch
import io.ymusic.dynamicengine.yt.search
import io.ymusic.player.PlayableItem
import io.ymusic.ui.AppGraph
import io.ymusic.ui.AppMode
import io.ymusic.ui.MusicBrowsePrefix
import io.ymusic.ui.RadioStation
import io.ymusic.ui.musicExploreShelves
import io.ymusic.ui.ownlibrary.OwnList
import io.ymusic.ui.ownlibrary.OwnListKind
import io.ymusic.ui.playhistory.PlayAgainSession
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.account_liked_videos
import io.ymusic.ui.resources.car_continue
import io.ymusic.ui.resources.car_more
import io.ymusic.ui.resources.car_your_library
import io.ymusic.ui.resources.car_your_playlists
import io.ymusic.ui.resources.cd_shuffle
import io.ymusic.ui.resources.mode_tab_downloads
import io.ymusic.ui.resources.mode_tab_history
import io.ymusic.ui.resources.own_kids_music
import io.ymusic.ui.resources.own_kids_videos
import io.ymusic.ui.resources.own_liked_music
import io.ymusic.ui.resources.section_radio
import io.ymusic.ui.resources.section_youtube
import io.ymusic.ui.resources.section_yt_music
import io.ymusic.ui.resources.ytmusic_tab_explore
import io.ymusic.ui.searchOwn
import io.ymusic.ui.toYtMedia
import io.ymusic.ui.youtubeThumbUrl
import kmpcommon.log.Logger
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jetbrains.compose.resources.getString
import projectcommon.error.runSuspendCatching
import kotlin.time.Duration.Companion.hours
import kotlin.time.TimeSource

/**
 * The Android Auto / media-browser tree. Its four tabs are grids of square tiles:
 *
 *  - **YT Music** → Liked and Kids, Continue when something was interrupted, the playlists, and More (Downloads and
 *    History). A list opens: Shuffle, then its songs, each playing the list from there.
 *  - **Explore** → the shelves of the phone's Explore tab, each under its title; a tap plays at once.
 *  - **YouTube** → the same as YT Music, of the YouTube mode's own lists.
 *  - **Radio** → the stations of the sync server under their country; a tap plays.
 *
 * Search results are grouped by the group-title content style: the user's own songs, playlists and stations, then
 * YT Music's shelves, then YouTube. Engine playlist/album entries are browsable nodes whose mediaId carries the
 * engine-composed app link VERBATIM (the engine-url contract); their children come from [extractPlaylistDetail].
 *
 * Every yt item served is remembered in [ytItems] (bounded, insertion-evicting) so a later
 * play request can rebuild the full [YtFeedItem] — the controller round-trips only the mediaId.
 */
class MediaBrowseTree(private val context: Context, private val graph: AppGraph) {

    private val ytItems = object : LinkedHashMap<String, YtFeedItem>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YtFeedItem>?) = size > YT_CACHE_MAX
    }

    /** The last engine playlist page served — play context for [ytListContext]. */
    private var lastYtList: Pair<String, YtFeedPage>? = null

    /** The last own list or history served — play context for [ownContext]. */
    private var lastOwn: Pair<String, List<YtFeedItem>>? = null

    /** The last downloads list served — play context for [downloadsContext]. */
    private var lastDownloads: Pair<AppMode, List<DownloadTask>>? = null

    /** Explore as last read, for the account that was signed in or for none. */
    private var lastExplore: Explore? = null

    private class Explore(val shelves: List<YtSection>, val signedIn: Boolean, val readAt: TimeSource.Monotonic.ValueTimeMark)

    fun rootItem(): MediaItem = ROOT_ITEM

    /** The remembered feed item behind a "yt:" playable id, for queue building. */
    @Synchronized
    fun ytItem(videoId: String): YtFeedItem? = ytItems[videoId]

    /** The engine playlist page [url] last served (or re-fetched), for context queueing. */
    suspend fun ytListContext(url: String): YtFeedPage {
        lastYtList?.let { (listUrl, page) -> if (listUrl == url) return page }
        return ytList(url)
    }

    /** The videos of the own list or history [containerId] last served (or re-read), for context queueing. */
    suspend fun ownContext(containerId: String): List<YtFeedItem> {
        lastOwn?.let { (id, videos) -> if (id == containerId) return videos }
        return ownVideos(containerId)
    }

    /** The [mode]'s finished downloads last served (or re-read), for context queueing. */
    suspend fun downloadsContext(mode: AppMode): List<DownloadTask> {
        lastDownloads?.let { (served, tasks) -> if (served == mode) return tasks }
        return graph.playback.downloads(mode)
    }

    private suspend fun ytList(url: String): YtFeedPage = if (url.startsWith(MusicBrowsePrefix)) {
        graph.engines.extractMusicBrowse(url)
    } else {
        graph.engines.extractPlaylistDetail(url)
    }

    suspend fun children(parentId: String, page: Int, pageSize: Int): List<MediaItem> {
        val all = when {
            parentId == ROOT -> listOf(
                tab(TAB_MUSIC, getString(Res.string.section_yt_music), R.drawable.ic_car_music),
                tab(TAB_EXPLORE, getString(Res.string.ytmusic_tab_explore), R.drawable.ic_car_explore),
                tab(TAB_YOUTUBE, getString(Res.string.section_youtube), R.drawable.ic_car_youtube),
                tab(TAB_RADIO, getString(Res.string.section_radio), R.drawable.ic_car_radio),
            )
            parentId == TAB_MUSIC -> libraryChildren(AppMode.Music)
            parentId == TAB_YOUTUBE -> libraryChildren(AppMode.Video)
            parentId == TAB_EXPLORE -> if (graph.offline.value.chosen) emptyList() else exploreChildren()
            parentId == TAB_RADIO -> if (graph.offline.value.chosen) emptyList() else radioChildren()
            parentId.startsWith(EXPLORE_SHELF_PREFIX) -> {
                val title = parentId.removePrefix(EXPLORE_SHELF_PREFIX)
                explore().firstOrNull { it.header?.title == title }?.let { shelfTiles(it, group = null) }.orEmpty()
            }
            parentId.startsWith(MORE_PREFIX) -> {
                val mode = parentId.removePrefix(MORE_PREFIX)
                listOf(
                    browsable(DOWNLOADS_PREFIX + mode, getString(Res.string.mode_tab_downloads), art = CarTile.Downloads.target),
                    browsable(HISTORY_PREFIX + mode, getString(Res.string.mode_tab_history), art = CarTile.History.target),
                )
            }
            parentId.startsWith(OWN_LIST_PREFIX) || parentId.startsWith(HISTORY_PREFIX) ->
                ownVideos(parentId).also { lastOwn = parentId to it }.map { video ->
                    remember(video)
                    video.toMediaItem(groupTitle = null, container = parentId)
                }.let { songs ->
                    if (songs.isEmpty() || !parentId.startsWith(OWN_LIST_PREFIX)) songs else listOf(shuffleRow(parentId)) + songs
                }
            parentId.startsWith(DOWNLOADS_PREFIX) -> {
                val listed = AppMode.of(parentId.removePrefix(DOWNLOADS_PREFIX)) ?: return emptyList()
                graph.playback.downloads(listed).also { lastDownloads = listed to it }.map { it.toMediaItem(listed) }
            }
            parentId.startsWith(YT_LIST_PREFIX) -> {
                val url = parentId.removePrefix(YT_LIST_PREFIX)
                feedChildren(ytList(url).also { lastYtList = url to it }, listUrl = url)
            }
            else -> emptyList()
        }
        if (pageSize <= 0 || page < 0) return all
        return all.drop(page * pageSize).take(pageSize)
    }

    /** What the user has in [mode]. */
    private suspend fun libraryChildren(mode: AppMode): List<MediaItem> {
        val store = graph.ownLibrary
        val lists = store?.lists(mode).orEmpty().filter { !it.hidden }
        suspend fun tile(list: OwnList, group: String? = null) = browsable(
            OWN_LIST_PREFIX + list.id,
            ownListName(list),
            art = ownListArt(list, store?.items(list.id).orEmpty().map { it.videoId }),
            group = group,
        )
        val (playlists, fixed) = lists.partition { it.kind == OwnListKind.Playlist }
        val group = getString(Res.string.car_your_playlists)
        return buildList {
            fixed.sortedBy { it.kind.ordinal }.forEach { add(tile(it)) }
            continueTile(mode)?.let(::add)
            playlists.forEach { add(tile(it, group)) }
            add(browsable(MORE_PREFIX + mode.key, getString(Res.string.car_more), art = CarTile.More.target, grid = true))
        }
    }

    /** What stopped before its end in [mode]: the paused queue, or the last one from an earlier run. Null while something plays. */
    private suspend fun continueTile(mode: AppMode): MediaItem? {
        val queue = graph.player.queue.value
        val held = queue.currentItem
        val status = graph.player.status.value
        if (held != null) {
            if ((status.playWhenReady && status.error == null) || graph.modes.ofQueue(queue.queueId) != mode) return null
            return tile(CONTINUE_PREFIX + mode.key, getString(Res.string.car_continue), held.displayThumbnailUrl ?: CarTile.Songs.target, held.displayTitle)
        }
        val last = graph.playHistory?.playAgain?.sessions()?.firstOrNull() ?: return null
        val finished = last.durationMs > 0 && last.queueIndex >= last.queueSize - 1 && last.durationMs - last.positionMs < NEARLY_OVER_MS
        if (finished || modeOf(last) != mode) return null
        return tile(CONTINUE_PREFIX + mode.key, getString(Res.string.car_continue), last.thumbnailUrl ?: CarTile.Songs.target, last.title)
    }

    /** The service whose history has what [session] stopped at; YT Music for anything else, a station say. */
    private suspend fun modeOf(session: PlayAgainSession): AppMode {
        val history = graph.playHistory ?: return AppMode.Music
        val stoppedAt = history.playAgain.load(session.queueId)?.let { (saved, items) -> items.getOrNull(saved.queueIndex) }
        val videoId = (stoppedAt as? PlayableItem.YtMedia)?.videoId ?: return AppMode.Music
        suspend fun heardIn(mode: AppMode) = history.youtubeRecent(mode.key).any { it.id == videoId }
        return if (heardIn(AppMode.Video) && !heardIn(AppMode.Music)) AppMode.Video else AppMode.Music
    }

    /** The service an own list, history or download list belongs to; what plays from it counts there. */
    suspend fun modeOfContainer(containerId: String): AppMode {
        if (containerId.startsWith(HISTORY_PREFIX)) return AppMode.of(containerId.removePrefix(HISTORY_PREFIX)) ?: AppMode.Music
        val listId = containerId.removePrefix(OWN_LIST_PREFIX)
        return if (graph.ownLibrary?.lists(AppMode.Video).orEmpty().any { it.id == listId }) AppMode.Video else AppMode.Music
    }

    /** The phone's Explore, a shelf under its title; one with more than fits ends in a tile that opens all of it. */
    private suspend fun exploreChildren(): List<MediaItem> = explore().flatMap { shelf ->
        val title = shelf.header?.title
        val tiles = shelfTiles(shelf, title)
        if (title == null || tiles.size <= MAX_SHELF_TILES) {
            tiles.take(MAX_SHELF_TILES)
        } else {
            tiles.take(MAX_SHELF_TILES - 1) +
                browsable(EXPLORE_SHELF_PREFIX + title, getString(Res.string.car_more), art = CarTile.More.target, group = title, grid = true)
        }
    }

    private suspend fun explore(): List<YtSection> {
        val signedIn = graph.signedIn.value
        lastExplore?.let { if (it.signedIn == signedIn && it.readAt.elapsedNow() < EXPLORE_KEPT) return it.shelves }
        val shelves = graph.engines.musicExploreShelves(graph.logger?.fork("car-explore"))
        lastExplore = Explore(shelves, signedIn, TimeSource.Monotonic.markNow()).takeIf { shelves.isNotEmpty() }
        return shelves
    }

    /** Lists and songs as tiles that play at a tap. */
    private fun shelfTiles(shelf: YtSection, group: String?): List<MediaItem> = shelf.items.mapNotNull { item ->
        when (item.kind) {
            YtFeedItem.KIND_VIDEO -> {
                remember(item)
                item.toMediaItem(group)
            }
            YtFeedItem.KIND_PLAYLIST -> item.url?.let { tile(MIX_PREFIX + it, item.title, item.art(), item.subtitleLine1, group) }
            else -> null
        }
    }.take(MAX_WHOLE_SHELF)

    /** The item's cover, or a glyph when the car may not be given it: a refused picture leaves a hole. */
    private fun YtFeedItem.art(): String {
        val cover = thumbs.lastOrNull()?.url ?: return CarTile.Playlist.target
        if (isAllowedArtworkTarget(cover)) return cover
        graph.logger?.fork("car-art", mapOf("host" to Uri.parse(cover).host.orEmpty()))?.log(Logger.Level.WARN, "cover from a host the car is not given")
        return CarTile.Playlist.target
    }

    private fun radioChildren(): List<MediaItem> = graph.radio.value.flatMap { country ->
        val group = listOf(country.flag, country.name).filter { it.isNotEmpty() }.joinToString("  ")
        country.stations.map { stationTile(it, group) }
    }

    private fun stationTile(station: RadioStation, group: String?): MediaItem =
        tile(STATION_PREFIX + station.id, station.name, station.logo ?: CarTile.Radio.target, group = group)

    fun station(mediaId: String): RadioStation? {
        val id = mediaId.removePrefix(STATION_PREFIX)
        return graph.radio.value.flatMap { it.stations }.firstOrNull { it.id == id }
    }

    /** Four covers in a grid, the one cover of a shorter list, or the glyph of an empty one. */
    private fun ownListArt(list: OwnList, videoIds: List<String>): String = when {
        videoIds.isNotEmpty() -> carGridTarget(videoIds)
        list.kind == OwnListKind.Liked -> CarTile.Liked.target
        list.kind == OwnListKind.Kids -> CarTile.Kids.target
        else -> CarTile.Playlist.target
    }

    private suspend fun ownListName(list: OwnList): String = when (list.kind) {
        OwnListKind.Liked -> getString(if (list.mode == AppMode.Music) Res.string.own_liked_music else Res.string.account_liked_videos)
        OwnListKind.Kids -> getString(if (list.mode == AppMode.Music) Res.string.own_kids_music else Res.string.own_kids_videos)
        OwnListKind.Playlist -> list.name
    }

    private suspend fun shuffleRow(containerId: String): MediaItem =
        tile(OWN_SHUFFLE_PREFIX + containerId, getString(Res.string.cd_shuffle), CarTile.Shuffle.target)

    /** The videos of an own list ("ownlist:<id>") or a mode's history ("history:<mode>"); offline by choice, only the downloaded ones. */
    private suspend fun ownVideos(containerId: String): List<YtFeedItem> {
        val videos = if (containerId.startsWith(HISTORY_PREFIX)) {
            val listed = AppMode.of(containerId.removePrefix(HISTORY_PREFIX)) ?: return emptyList()
            graph.playHistory?.youtubeRecent(listed.key).orEmpty()
        } else {
            val store = graph.ownLibrary ?: return emptyList()
            val listId = containerId.removePrefix(OWN_LIST_PREFIX)
            store.items(listId).map { it.toFeedItem() }
        }
        if (!graph.offline.value.chosen) return videos
        val downloaded = graph.mediaStore?.youtubeVideoIds().orEmpty()
        return videos.filter { it.id in downloaded }
    }

    private fun DownloadTask.toMediaItem(listed: AppMode): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setIsBrowsable(false)
            .setIsPlayable(true)
        metadata.setArtworkUri(artworkContentUri(context, youtubeThumbUrl(videoId)))
        return MediaItem.Builder()
            .setMediaId("$DOWNLOAD_SONG_PREFIX$id/${listed.key}")
            .setMediaMetadata(metadata.build())
            .build()
    }

    suspend fun item(mediaId: String): MediaItem? = when {
        mediaId == ROOT -> rootItem()
        mediaId.startsWith(OWN_SHUFFLE_PREFIX) -> shuffleRow(mediaId.removePrefix(OWN_SHUFFLE_PREFIX))
        mediaId.startsWith(STATION_PREFIX) -> station(mediaId)?.let { stationTile(it, group = null) }
        mediaId.startsWith(OWN_SONG_PREFIX) -> {
            val (videoId, containerId) = parseContextSongId(mediaId, OWN_SONG_PREFIX) ?: return null
            ytItem(videoId)?.toMediaItem(groupTitle = null, container = containerId)
        }
        mediaId.startsWith(DOWNLOAD_SONG_PREFIX) -> {
            val (taskId, modeKey) = parseContextSongId(mediaId, DOWNLOAD_SONG_PREFIX) ?: return null
            val listed = AppMode.of(modeKey) ?: return null
            downloadsContext(listed).firstOrNull { it.id == taskId }?.toMediaItem(listed)
        }
        mediaId.startsWith(YT_SONG_PREFIX) -> {
            val videoId = mediaId.removePrefix(YT_SONG_PREFIX)
            ytItem(videoId)?.toMediaItem(groupTitle = null)
        }
        mediaId.startsWith(YT_VIDEO_PREFIX) -> {
            val videoId = mediaId.removePrefix(YT_VIDEO_PREFIX)
            ytItem(videoId)?.toMediaItem(groupTitle = null, prefix = YT_VIDEO_PREFIX)
        }
        mediaId.startsWith(YT_LIST_SONG_PREFIX) -> {
            val (videoId, listUrl) = parseYtListSongId(mediaId) ?: return null
            ytItem(videoId)?.toMediaItem(groupTitle = null, listUrl = listUrl)
        }
        else -> null
    }

    /** The Auto search surface: what the user has, then YT Music, then YouTube, each shelf under its title. */
    suspend fun searchItems(query: String): List<MediaItem> = coroutineScope {
        val own = graph.searchOwn(query)
        val online = !graph.offline.value.chosen
        val music = async { if (online) results("yt music") { graph.engines.musicSearch(query = query) } else null }
        val youtube = async { if (online) results("youtube") { graph.engines.search(query = query) } else null }
        val library = getString(Res.string.car_your_library)
        val radio = getString(Res.string.section_radio)
        buildList {
            own.songs.forEach { song ->
                val video = song.item.toFeedItem().also(::remember)
                add(video.toMediaItem(library, container = OWN_LIST_PREFIX + song.list.id))
            }
            own.lists.forEach { list ->
                val covers = graph.ownLibrary?.items(list.id).orEmpty().map { it.videoId }
                add(browsable(OWN_LIST_PREFIX + list.id, list.name, art = ownListArt(list, covers), group = library))
            }
            if (online) own.stations.forEach { add(stationTile(it, radio)) }
            music.await()?.let { addAll(feedChildren(it)) }
            youtube.await()?.let { page ->
                val videos = page.sections.flatMap { it.items }.filter { it.kind == YtFeedItem.KIND_VIDEO }.take(MAX_YOUTUBE_RESULTS)
                val group = getString(Res.string.section_youtube)
                videos.forEach { video ->
                    remember(video)
                    add(video.toMediaItem(group, prefix = YT_VIDEO_PREFIX))
                }
            }
        }
    }

    /** One source of a search; the others still answer when it fails. */
    private suspend fun results(source: String, search: suspend () -> YtFeedPage): YtFeedPage? = runSuspendCatching { search() }
        .onFailure { graph.logger?.fork("car-search", mapOf("source" to source))?.log(Logger.Level.WARN, "search failed", it) }
        .getOrNull()

    /** A controller-supplied [MediaItem] (one this tree built — mediaIds round-trip) back as a
     *  facade queue item; null for ids that aren't playable rows. The yt path prefers the
     *  remembered feed item and falls back to the metadata the MediaItem itself carries (the
     *  artworkUri is our wrapped content:// form — unwrap it back to the raw url). */
    suspend fun toPlayableItem(mediaItem: MediaItem): PlayableItem? {
        val id = mediaItem.mediaId
        val ytVideoId = when {
            id.startsWith(YT_SONG_PREFIX) -> id.removePrefix(YT_SONG_PREFIX)
            id.startsWith(YT_VIDEO_PREFIX) -> id.removePrefix(YT_VIDEO_PREFIX)
            id.startsWith(YT_LIST_SONG_PREFIX) -> parseYtListSongId(id)?.first
            id.startsWith(OWN_SONG_PREFIX) -> parseContextSongId(id, OWN_SONG_PREFIX)?.first
            else -> null
        } ?: return null
        return ytItem(ytVideoId)?.toYtMedia() ?: PlayableItem.YtMedia(
            videoId = ytVideoId,
            title = mediaItem.mediaMetadata.title?.toString(),
            artist = mediaItem.mediaMetadata.artist?.toString(),
            thumbnailUrl = mediaItem.mediaMetadata.artworkUri?.let(::artworkSourceOf),
        )
    }

    /** "ytlistsong:<videoId>/<list app link>" → videoId + link; the list is the play context. */
    fun parseYtListSongId(mediaId: String): Pair<String, String>? {
        val body = mediaId.removePrefix(YT_LIST_SONG_PREFIX)
        val slash = body.indexOf('/')
        if (slash <= 0) return null
        return body.substring(0, slash) to body.substring(slash + 1)
    }

    /** "<prefix><id>/<container>" → id + container; the container is the play context. */
    fun parseContextSongId(mediaId: String, prefix: String): Pair<String, String>? {
        val body = mediaId.removePrefix(prefix)
        val slash = body.indexOf('/')
        if (slash <= 0) return null
        return body.substring(0, slash) to body.substring(slash + 1)
    }

    // ---- engine feeds ----

    /** Shelves flattened into one list: videos playable, playlists/albums browsable, each tagged
     *  with its shelf title as a group heading; channels and nav tags have no Auto surface. */
    private fun feedChildren(feed: YtFeedPage, listUrl: String? = null): List<MediaItem> = feed.sections.flatMap { section ->
        val group = section.header?.title
        section.items.mapNotNull { item ->
            when (item.kind) {
                YtFeedItem.KIND_VIDEO -> {
                    remember(item)
                    item.toMediaItem(group, listUrl)
                }
                YtFeedItem.KIND_PLAYLIST -> item.url?.let { url ->
                    browsable(
                        YT_LIST_PREFIX + url,
                        item.title,
                        subtitle = item.subtitleLine1,
                        art = item.art(),
                        group = group,
                    )
                }
                else -> null
            }
        }
    }

    @Synchronized
    private fun remember(item: YtFeedItem) {
        ytItems[item.id] = item
    }

    private fun YtFeedItem.toMediaItem(
        groupTitle: String?,
        listUrl: String? = null,
        container: String? = null,
        prefix: String = YT_SONG_PREFIX,
    ): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(channelTitle)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(styleExtras(groupTitle))
        // The stable mqdefault url derived from the video id, NOT a feed thumb url — those carry
        // rotating signature params and expire inside long-lived browse/session uris.
        metadata.setArtworkUri(artworkContentUri(context, youtubeThumbUrl(id)))
        return MediaItem.Builder()
            .setMediaId(
                when {
                    container != null -> "$OWN_SONG_PREFIX$id/$container"
                    listUrl != null -> "$YT_LIST_SONG_PREFIX$id/$listUrl"
                    else -> prefix + id
                },
            )
            .setMediaMetadata(metadata.build())
            .build()
    }

    // ---- item builders ----

    /** A tab of the root, whose items are grid tiles. The car draws [icon] in one colour of its own. */
    private fun tab(id: String, title: String, icon: Int): MediaItem {
        val name = context.resources.getResourceEntryName(icon)
        val uri = Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE).authority(context.packageName)
            .appendPath("drawable").appendPath(name).build()
        return folder(id, title, null, uri, styleExtras(group = null, inside = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM))
    }

    private fun browsable(
        id: String,
        title: String,
        subtitle: String? = null,
        art: String? = null,
        group: String? = null,
        grid: Boolean = false,
    ): MediaItem {
        val inside = if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        return folder(id, title, subtitle, art?.let { artworkContentUri(context, it) }, styleExtras(group, inside))
    }

    private fun folder(id: String, title: String, subtitle: String?, art: Uri?, extras: Bundle): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(subtitle)
                .setArtworkUri(art)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setExtras(extras)
                .build(),
        )
        .build()

    /** Something that plays at a tap: a station, a mix, Continue, Shuffle. */
    private fun tile(id: String, title: String, art: String, subtitle: String? = null, group: String? = null): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(subtitle)
                .setArtworkUri(artworkContentUri(context, art))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setExtras(styleExtras(group))
                .build(),
        )
        .build()

    /** [group] is the heading an item stands under; [inside], how the car draws what a folder holds. */
    private fun styleExtras(group: String?, inside: Int? = null): Bundle = Bundle().apply {
        group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
        if (inside != null) {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, inside)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, inside)
        }
    }

    companion object {
        const val ROOT = "root"

        /** Built without the graph: the root query is answered before the graph exists. */
        val ROOT_ITEM: MediaItem = MediaItem.Builder()
            .setMediaId(ROOT)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("YMusic")
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setExtras(Bundle())
                    .build(),
            )
            .build()

        const val TAB_MUSIC = "tab_music"
        const val TAB_EXPLORE = "tab_explore"
        const val TAB_YOUTUBE = "tab_youtube"
        const val TAB_RADIO = "tab_radio"

        /** A library tab's last tile, Downloads and History: "more:<mode>". */
        const val MORE_PREFIX = "more:"

        /** Goes on with what was interrupted, playable: "continue:<mode>". */
        const val CONTINUE_PREFIX = "continue:"

        /** All of an Explore shelf too long for the tab: "shelf:<its title>". */
        const val EXPLORE_SHELF_PREFIX = "shelf:"

        /** A radio station: "station:<station id>", playable. */
        const val STATION_PREFIX = "station:"

        /** A YouTube list that plays at a tap: "mix:<list app link>". */
        const val MIX_PREFIX = "mix:"

        /** An own list in a random order: "ownshuffle:<container id>", playable. */
        const val OWN_SHUFFLE_PREFIX = "ownshuffle:"

        /** One of the user's own lists: "ownlist:<list id>". */
        const val OWN_LIST_PREFIX = "ownlist:"

        /** A mode's play history: "history:<mode>". */
        const val HISTORY_PREFIX = "history:"

        /** A mode's finished downloads: "downloads:<mode>". */
        const val DOWNLOADS_PREFIX = "downloads:"

        /** A video of an own list or history: "ownsong:<videoId>/<container id>". */
        const val OWN_SONG_PREFIX = "ownsong:"

        /** A downloaded file: "dlsong:<task id>/<mode>". */
        const val DOWNLOAD_SONG_PREFIX = "dlsong:"

        /** Playable YouTube video, played as YT Music's: `yt:<videoId>`. */
        const val YT_SONG_PREFIX = "yt:"

        /** Playable YouTube video, played as YouTube's: `ytvideo:<videoId>`. */
        const val YT_VIDEO_PREFIX = "ytvideo:"

        /** Playable YouTube video inside an engine playlist: `ytlistsong:<videoId>/<list app link>` —
         *  the list is the play context. */
        const val YT_LIST_SONG_PREFIX = "ytlistsong:"

        /** Browsable engine playlist/album: `ytlist:<engine app link, verbatim>`. */
        const val YT_LIST_PREFIX = "ytlist:"

        private const val YT_CACHE_MAX = 1000
        private const val NEARLY_OVER_MS = 10_000L
        private const val MAX_YOUTUBE_RESULTS = 15
        private val EXPLORE_KEPT = 1.hours

        /** Tiles of one shelf in Explore, its More tile among them. */
        private const val MAX_SHELF_TILES = 8

        /** Media3 cuts a list the car reads at 256 KB, and with it whole shelves from the end. */
        private const val MAX_WHOLE_SHELF = 50
    }
}
