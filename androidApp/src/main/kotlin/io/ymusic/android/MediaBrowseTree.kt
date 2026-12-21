package io.ymusic.android

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import io.ymusic.download.DownloadTask
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.extractMusicBrowse
import io.ymusic.dynamicengine.yt.extractMusicHome
import io.ymusic.dynamicengine.yt.extractMusicNewReleases
import io.ymusic.dynamicengine.yt.extractPlaylistDetail
import io.ymusic.dynamicengine.yt.musicSearch
import io.ymusic.mediastore.model.MediaStoreItem
import io.ymusic.player.PlayableItem
import io.ymusic.ui.AppGraph
import io.ymusic.ui.AppMode
import io.ymusic.ui.MusicBrowsePrefix
import io.ymusic.ui.localArtUrl
import io.ymusic.ui.ownlibrary.OwnList
import io.ymusic.ui.ownlibrary.OwnListKind
import io.ymusic.ui.playhistory.mediaItemsByPlayHistoryCodes
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.account_liked_videos
import io.ymusic.ui.resources.cd_shuffle
import io.ymusic.ui.resources.library_tab_playlists
import io.ymusic.ui.resources.library_tab_songs
import io.ymusic.ui.resources.mode_tab_downloads
import io.ymusic.ui.resources.mode_tab_history
import io.ymusic.ui.resources.mode_tab_new
import io.ymusic.ui.resources.own_files_on_device
import io.ymusic.ui.resources.own_kids_music
import io.ymusic.ui.resources.own_kids_videos
import io.ymusic.ui.resources.own_liked_music
import io.ymusic.ui.resources.playlist_recent_play
import io.ymusic.ui.resources.playlist_top_tracks
import io.ymusic.ui.resources.section_radio
import io.ymusic.ui.resources.section_yt_music
import io.ymusic.ui.resources.ytmusic_tab_explore
import io.ymusic.ui.toLocalMedia
import io.ymusic.ui.toYtMedia
import io.ymusic.ui.youtubeThumbUrl
import org.jetbrains.compose.resources.getString

/**
 * The Android Auto / media-browser tree. The car plays music only, so the root has two tabs:
 *
 *  - **YT Music** → Shuffle, its own lists (Liked, Kids, playlists), Explore, New, Downloads,
 *    History and the files on this device.
 *  - **Radio** → empty until that mode exists.
 *
 * Feed shelves flatten into ONE list per folder, each item tagged with its shelf title via the
 * group-title content style, so playable content sits one level down instead of two. Engine
 * playlist/album entries are browsable nodes whose mediaId carries the engine-composed app link
 * VERBATIM (the engine-url contract); their children come from [extractPlaylistDetail].
 *
 * Every yt item served is remembered in [ytItems] (bounded, insertion-evicting) so a later
 * play request can rebuild the full [YtFeedItem] — the controller round-trips only the mediaId.
 */
class MediaBrowseTree(private val context: Context, private val graph: AppGraph) {

    private val ytItems = object : LinkedHashMap<String, YtFeedItem>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YtFeedItem>?) = size > YT_CACHE_MAX
    }

    /** The last full list served for a local container — play context for [localContext]. */
    private var lastLocal: Pair<String, List<MediaStoreItem>>? = null

    /** The last engine playlist page served — play context for [ytListContext]. */
    private var lastYtList: Pair<String, YtFeedPage>? = null

    /** The last own list or history served — play context for [ownContext]. */
    private var lastOwn: Pair<String, List<YtFeedItem>>? = null

    /** The last downloads list served — play context for [downloadsContext]. */
    private var lastDownloads: Pair<AppMode, List<DownloadTask>>? = null

    fun rootItem(): MediaItem = ROOT_ITEM

    /** The remembered feed item behind a "yt:" playable id, for queue building. */
    @Synchronized
    fun ytItem(videoId: String): YtFeedItem? = ytItems[videoId]

    /** The local songs list [containerId] last served (or re-queried), for context queueing. */
    suspend fun localContext(containerId: String): List<MediaStoreItem> {
        lastLocal?.let { (id, songs) -> if (id == containerId) return songs }
        return localSongs(containerId)
    }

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
                browsable(TAB_YTMUSIC, getString(Res.string.section_yt_music)),
                browsable(TAB_RADIO, getString(Res.string.section_radio)),
            )
            parentId == TAB_YTMUSIC -> musicChildren()
            parentId == TAB_LIBRARY -> listOf(
                browsable(LIB_SONGS, getString(Res.string.library_tab_songs), art = CarTile.Songs.target),
                browsable(LIB_PLAYLISTS, getString(Res.string.library_tab_playlists), art = CarTile.Playlist.target),
            )
            parentId.startsWith(OWN_LIST_PREFIX) || parentId.startsWith(HISTORY_PREFIX) ->
                ownVideos(parentId).also { lastOwn = parentId to it }.map { video ->
                    remember(video)
                    video.toMediaItem(groupTitle = null, container = parentId)
                }
            parentId.startsWith(DOWNLOADS_PREFIX) -> {
                val listed = AppMode.of(parentId.removePrefix(DOWNLOADS_PREFIX)) ?: return emptyList()
                graph.playback.downloads(listed).also { lastDownloads = listed to it }.map { it.toMediaItem(listed) }
            }
            parentId == LIB_PLAYLISTS -> localPlaylists()
            parentId == LIB_SONGS || parentId.startsWith(LOCAL_LIST_PREFIX) ->
                localSongs(parentId).also { lastLocal = parentId to it }
                    .map { song -> song.toMediaItem(parentId) }
            parentId == YTM_EXPLORE -> {
                val page = io.ymusic.ui.expandedMusicHome { graph.engines.extractMusicHome(it) }
                feedChildren(page.copy(sections = io.ymusic.ui.musicExploreSections(page.sections)))
            }
            parentId == YTM_NEW -> feedChildren(graph.engines.extractMusicNewReleases())
            parentId.startsWith(YT_LIST_PREFIX) -> {
                val url = parentId.removePrefix(YT_LIST_PREFIX)
                feedChildren(ytList(url).also { lastYtList = url to it }, listUrl = url)
            }
            else -> emptyList()
        }
        if (pageSize <= 0 || page < 0) return all
        return all.drop(page * pageSize).take(pageSize)
    }

    /** The YT Music tab: Shuffle, its own lists, Explore and New, Downloads, History and the files on this device. */
    private suspend fun musicChildren(): List<MediaItem> = buildList {
        val listed = AppMode.Music
        add(shuffleItem(listed))
        graph.ownLibrary?.let { store ->
            store.lists(listed).filter { !it.hidden }.forEach { list ->
                add(browsable(OWN_LIST_PREFIX + list.id, ownListName(list), art = ownListArt(list, store.items(list.id).map { it.videoId })))
            }
        }
        if (!graph.offline.value.chosen) {
            add(browsable(YTM_EXPLORE, getString(Res.string.ytmusic_tab_explore), art = CarTile.Explore.target))
            add(browsable(YTM_NEW, getString(Res.string.mode_tab_new), art = CarTile.New.target))
        }
        add(browsable(DOWNLOADS_PREFIX + listed.key, getString(Res.string.mode_tab_downloads), art = CarTile.Downloads.target))
        add(browsable(HISTORY_PREFIX + listed.key, getString(Res.string.mode_tab_history), art = CarTile.History.target))
        if (graph.mediaStore != null) {
            add(browsable(TAB_LIBRARY, getString(Res.string.own_files_on_device), art = CarTile.Files.target))
        }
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

    private suspend fun shuffleItem(listed: AppMode): MediaItem = MediaItem.Builder()
        .setMediaId(SHUFFLE_PREFIX + listed.key)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(getString(Res.string.cd_shuffle))
                .setArtworkUri(artworkContentUri(context, CarTile.Shuffle.target))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build(),
        )
        .build()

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
        mediaId.startsWith(SHUFFLE_PREFIX) -> AppMode.of(mediaId.removePrefix(SHUFFLE_PREFIX))?.let { shuffleItem(it) }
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
        mediaId.startsWith(YT_LIST_SONG_PREFIX) -> {
            val (videoId, listUrl) = parseYtListSongId(mediaId) ?: return null
            ytItem(videoId)?.toMediaItem(groupTitle = null, listUrl = listUrl)
        }
        mediaId.startsWith(LOCAL_SONG_PREFIX) -> {
            val (containerId, rowId) = parseLocalSongId(mediaId) ?: return null
            graph.mediaStore?.findItem(rowId)?.toMediaItem(containerId)
        }
        else -> null
    }

    /** YT Music's search, for the Auto search surface: shelf titles as groups. */
    suspend fun searchItems(query: String): List<MediaItem> = feedChildren(graph.engines.musicSearch(query = query))

    /** A controller-supplied [MediaItem] (one this tree built — mediaIds round-trip) back as a
     *  facade queue item; null for ids that aren't playable rows. The yt path prefers the
     *  remembered feed item and falls back to the metadata the MediaItem itself carries (the
     *  artworkUri is our wrapped content:// form — unwrap it back to the raw url). */
    suspend fun toPlayableItem(mediaItem: MediaItem): PlayableItem? {
        val id = mediaItem.mediaId
        val ytVideoId = when {
            id.startsWith(YT_SONG_PREFIX) -> id.removePrefix(YT_SONG_PREFIX)
            id.startsWith(YT_LIST_SONG_PREFIX) -> parseYtListSongId(id)?.first
            id.startsWith(OWN_SONG_PREFIX) -> parseContextSongId(id, OWN_SONG_PREFIX)?.first
            else -> null
        }
        return when {
            ytVideoId != null -> {
                val videoId = ytVideoId
                ytItem(videoId)?.toYtMedia() ?: PlayableItem.YtMedia(
                    videoId = videoId,
                    title = mediaItem.mediaMetadata.title?.toString(),
                    artist = mediaItem.mediaMetadata.artist?.toString(),
                    thumbnailUrl = mediaItem.mediaMetadata.artworkUri?.let(::artworkSourceOf),
                )
            }
            id.startsWith(LOCAL_SONG_PREFIX) -> {
                val (_, rowId) = parseLocalSongId(id) ?: return null
                graph.mediaStore?.findItem(rowId)?.toLocalMedia()
            }
            else -> null
        }
    }

    // ---- local ----

    private suspend fun localPlaylists(): List<MediaItem> {
        val store = graph.mediaStore ?: return emptyList()
        val computed = listOf(
            browsable(
                LOCAL_LIST_PREFIX + LIST_RECENT,
                getString(Res.string.playlist_recent_play),
                art = CarTile.History.target,
                group = getString(Res.string.library_tab_playlists),
            ),
            browsable(
                LOCAL_LIST_PREFIX + LIST_TOP,
                getString(Res.string.playlist_top_tracks),
                art = CarTile.Playlist.target,
                group = getString(Res.string.library_tab_playlists),
            ),
        )
        val user = store.playlists().map { pl ->
            browsable(LOCAL_LIST_PREFIX + pl.id, pl.name, art = CarTile.Playlist.target, group = getString(Res.string.library_tab_playlists))
        }
        return computed + user
    }

    private suspend fun localSongs(containerId: String): List<MediaStoreItem> {
        val store = graph.mediaStore ?: return emptyList()
        return when (val list = containerId.removePrefix(LOCAL_LIST_PREFIX)) {
            LIB_SONGS -> store.allItems()
            LIST_RECENT, LIST_TOP -> {
                val history = graph.playHistory ?: return emptyList()
                val codes = if (list == LIST_RECENT) history.localRecent() else history.localTopChart()
                mediaItemsByPlayHistoryCodes(store.allItems(), codes)
            }
            else -> list.toLongOrNull()?.let { id -> store.playlistItemDetails(id).map { it.mediaItem } }.orEmpty()
        }
    }

    private fun MediaStoreItem.toMediaItem(containerId: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(listOfNotNull(artist, album).joinToString(" · ").ifEmpty { null })
            .setIsBrowsable(false)
            .setIsPlayable(true)
        metadata.setArtworkUri(artworkContentUri(context, localArtUrl(this)))
        return MediaItem.Builder()
            .setMediaId("$LOCAL_SONG_PREFIX$containerId/$id")
            .setMediaMetadata(metadata.build())
            .build()
    }

    /** "song:<containerId>/<rowId>" → containerId + rowId; the container is the play context. */
    fun parseLocalSongId(mediaId: String): Pair<String, Long>? {
        val body = mediaId.removePrefix(LOCAL_SONG_PREFIX)
        val rowId = body.substringAfterLast('/').toLongOrNull() ?: return null
        return body.substringBeforeLast('/') to rowId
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
                        art = item.thumbs.lastOrNull()?.url ?: CarTile.Playlist.target,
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

    private fun YtFeedItem.toMediaItem(groupTitle: String?, listUrl: String? = null, container: String? = null): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(channelTitle)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(styleExtras(groupTitle, folder = false))
        // The stable mqdefault url derived from the video id, NOT a feed thumb url — those carry
        // rotating signature params and expire inside long-lived browse/session uris.
        metadata.setArtworkUri(artworkContentUri(context, youtubeThumbUrl(id)))
        return MediaItem.Builder()
            .setMediaId(
                when {
                    container != null -> "$OWN_SONG_PREFIX$id/$container"
                    listUrl != null -> "$YT_LIST_SONG_PREFIX$id/$listUrl"
                    else -> YT_SONG_PREFIX + id
                },
            )
            .setMediaMetadata(metadata.build())
            .build()
    }

    // ---- item builders ----

    private fun browsable(
        id: String,
        title: String,
        subtitle: String? = null,
        art: String? = null,
        group: String? = null,
    ): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(subtitle)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setExtras(styleExtras(group, folder = true))
        art?.let { metadata.setArtworkUri(artworkContentUri(context, it)) }
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metadata.build())
            .build()
    }

    /** A folder asks for plain list rows inside it, folders and songs alike: the pictures of all the car's screens are one size. */
    private fun styleExtras(group: String?, folder: Boolean): Bundle = Bundle().apply {
        group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
        if (folder) {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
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

        const val TAB_YTMUSIC = "tab_ytmusic"
        const val TAB_RADIO = "tab_radio"

        /** The files on this device, under YT Music. */
        const val TAB_LIBRARY = "tab_library"
        const val LIB_SONGS = "lib_songs"
        const val LIB_PLAYLISTS = "lib_playlists"
        const val YTM_EXPLORE = "ytm_explore"
        const val YTM_NEW = "ytm_new"

        /** A mode's Shuffle: "shuffle:<mode>", playable. */
        const val SHUFFLE_PREFIX = "shuffle:"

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

        /** Playable YouTube video: `yt:<videoId>`. */
        const val YT_SONG_PREFIX = "yt:"

        /** Playable YouTube video inside an engine playlist: `ytlistsong:<videoId>/<list app link>` —
         *  the list is the play context. */
        const val YT_LIST_SONG_PREFIX = "ytlistsong:"

        /** Browsable engine playlist/album: `ytlist:<engine app link, verbatim>`. */
        const val YT_LIST_PREFIX = "ytlist:"

        /** Playable local song: `song:<containerId>/<rowId>` — the container is the play context. */
        const val LOCAL_SONG_PREFIX = "song:"

        /** Browsable local list: `list:<playlistId | recent | top>`. */
        const val LOCAL_LIST_PREFIX = "list:"

        const val LIST_RECENT = "recent"
        const val LIST_TOP = "top"

        private const val YT_CACHE_MAX = 1000
    }
}
