package io.ymusic.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.YtSection
import io.ymusic.ui.ownlibrary.LibrarySource
import io.ymusic.ui.ownlibrary.OwnItem
import io.ymusic.ui.ownlibrary.OwnLibraryStore
import io.ymusic.ui.ownlibrary.OwnList
import io.ymusic.ui.ownlibrary.OwnListKind
import io.ymusic.ui.ownlibrary.toOwnItem
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.account_liked_videos
import io.ymusic.ui.resources.add_to_playlist_new
import io.ymusic.ui.resources.cd_add_to_playlist
import io.ymusic.ui.resources.dialog_cancel
import io.ymusic.ui.resources.library_tab_playlists
import io.ymusic.ui.resources.menu_delete_playlist
import io.ymusic.ui.resources.menu_rename
import io.ymusic.ui.resources.n_songs
import io.ymusic.ui.resources.n_videos
import io.ymusic.ui.resources.own_added_to
import io.ymusic.ui.resources.own_files_on_device
import io.ymusic.ui.resources.own_hidden_playlists
import io.ymusic.ui.resources.own_kids
import io.ymusic.ui.resources.own_library_error
import io.ymusic.ui.resources.own_liked_music
import io.ymusic.ui.resources.own_list_empty
import io.ymusic.ui.resources.own_list_empty_offline
import io.ymusic.ui.resources.own_move_to_playlist
import io.ymusic.ui.resources.own_removed_from
import io.ymusic.ui.resources.own_show_playlist
import io.ymusic.ui.resources.own_source_app
import io.ymusic.ui.resources.own_source_mixed
import io.ymusic.ui.resources.playlist_create_confirm
import io.ymusic.ui.resources.playlist_create_title
import io.ymusic.ui.resources.playlist_new
import io.ymusic.ui.resources.playlist_rename_confirm
import io.ymusic.ui.resources.playlist_rename_title
import io.ymusic.ui.resources.playlist_saved
import io.ymusic.ui.resources.section_youtube
import io.ymusic.ui.resources.section_yt_music
import kmpcommon.log.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import projectcommon.error.errorCode

/** Items waiting for the user to pick one of their playlists; [moveFrom] takes them out of that list once added. */
internal class AddToOwnPlaylist(val mode: AppMode, val items: List<OwnItem>, val moveFrom: String? = null)

/** The own library's entry points for menus, Now Playing and the mode screens. Main-thread only. */
internal class OwnLibraryUi(
    val store: OwnLibraryStore,
    private val scope: CoroutineScope,
    private val showSnackbar: (String) -> Unit,
    private val log: Logger?,
) {
    var addRequest by mutableStateOf<AddToOwnPlaylist?>(null)
        private set

    fun toggleLiked(mode: AppMode, item: YtFeedItem) = write {
        store.setLiked(mode, item.toOwnItem(), item.id !in store.likedIds(mode).value)
    }

    fun toggleKids(mode: AppMode, item: YtFeedItem) = write {
        val add = item.id !in store.kidsIds(mode).value
        store.setKids(mode, item.toOwnItem(), add)
        val kids = getString(Res.string.own_kids)
        showSnackbar(getString(if (add) Res.string.own_added_to else Res.string.own_removed_from, kids))
    }

    fun addToPlaylist(mode: AppMode, items: List<YtFeedItem>) {
        if (items.isNotEmpty()) addRequest = AddToOwnPlaylist(mode, items.map { it.toOwnItem() })
    }

    fun moveToPlaylist(mode: AppMode, fromListId: String, item: YtFeedItem) {
        addRequest = AddToOwnPlaylist(mode, listOf(item.toOwnItem()), moveFrom = fromListId)
    }

    fun dismissAdd() {
        addRequest = null
    }

    /** Copies a page's whole list into a new playlist named [name]: [loaded] plus every page [more] still has. */
    fun saveAsPlaylist(mode: AppMode, name: String, loaded: List<YtFeedItem>, continuation: String?, more: suspend (String) -> YtFeedPage) = write {
        val all = loaded.filter { it.kind == YtFeedItem.KIND_VIDEO }.toMutableList()
        var token = continuation
        while (token != null && all.size < OwnLibraryStore.SHUFFLE_LIMIT) {
            val page = more(token)
            all += page.sections.flatMap { it.items }.filter { it.kind == YtFeedItem.KIND_VIDEO }
            token = page.continuation
        }
        val listId = store.createPlaylist(mode, name.ifBlank { getString(Res.string.playlist_create_title) })
        store.addToList(listId, all.map { it.toOwnItem() })
        notify(getString(Res.string.playlist_saved))
    }

    fun notify(message: String) = showSnackbar(message)

    /** Runs a library change; a failure is reported with its code, never thrown at the caller. */
    fun write(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                log?.captureError(e, "own library change failed")
                showSnackbar(getString(Res.string.own_library_error, e.errorCode() ?: "E28010"))
            }
        }
    }
}

/** Null where the shell has no own library: the menus then offer none of its actions. */
internal val LocalOwnLibrary = staticCompositionLocalOf<OwnLibraryUi?> { null }

/** The mode on screen. */
internal val LocalAppMode = compositionLocalOf { AppMode.Music }

/** Set inside one of the user's own lists: its rows offer "Remove from playlist" and "Move to playlist". */
internal class OwnListRowActions(val remove: (YtFeedItem) -> Unit, val move: ((YtFeedItem) -> Unit)?)

internal val LocalOwnListRow = compositionLocalOf<OwnListRowActions?> { null }

@Composable
internal fun ownListName(list: OwnList): String = when (list.kind) {
    OwnListKind.Liked -> stringResource(if (list.mode == AppMode.Music) Res.string.own_liked_music else Res.string.account_liked_videos)
    OwnListKind.Kids -> stringResource(Res.string.own_kids)
    OwnListKind.Playlist -> list.name
}

@Composable
private fun ownListCount(list: OwnList): String =
    pluralStringResource(if (list.mode == AppMode.Music) Res.plurals.n_songs else Res.plurals.n_videos, list.itemCount, list.itemCount)

@Composable
private fun sourceLabel(sources: Set<String>): String? = when {
    sources.isEmpty() -> null
    sources.size > 1 -> stringResource(Res.string.own_source_mixed)
    sources.first() == LibrarySource.YT_MUSIC -> stringResource(Res.string.section_yt_music)
    sources.first() == LibrarySource.YOUTUBE -> stringResource(Res.string.section_youtube)
    sources.first() == LibrarySource.APP -> stringResource(Res.string.own_source_app)
    else -> sources.first()
}

/** The mode's lists, re-read on every library change; null while the first read runs. */
@Composable
internal fun rememberOwnLists(store: OwnLibraryStore, mode: AppMode): List<OwnList>? {
    val revision by store.revision.collectAsStateWithLifecycle()
    val lists by produceState<List<OwnList>?>(null, store, mode, revision) { value = store.lists(mode) }
    return lists
}

/** The picker behind "Add to playlist" and "Move to playlist". */
@Composable
internal fun OwnLibraryDialogs(ui: OwnLibraryUi) {
    val request = ui.addRequest ?: return
    val lists = rememberOwnLists(ui.store, request.mode)?.filter { it.kind == OwnListKind.Playlist && it.id != request.moveFrom }
    var creating by remember(request) { mutableStateOf(false) }
    suspend fun addTo(listId: String, name: String) {
        ui.store.addToList(listId, request.items)
        request.moveFrom?.let { from -> ui.store.removeFromList(from, request.items.map { it.videoId }) }
        ui.notify(getString(Res.string.own_added_to, name))
    }
    if (creating) {
        PlaylistNameDialog(
            title = stringResource(Res.string.playlist_create_title),
            confirmLabel = stringResource(Res.string.playlist_create_confirm),
            initial = "",
            existingNames = lists.orEmpty().map { it.name },
            onDismiss = ui::dismissAdd,
            onConfirm = { name -> addTo(ui.store.createPlaylist(request.mode, name), name) },
        )
        return
    }
    val listState = rememberLazyListState()
    ElevatedBarDialog(
        title = stringResource(if (request.moveFrom != null) Res.string.own_move_to_playlist else Res.string.cd_add_to_playlist),
        onDismiss = ui::dismissAdd,
        canScrollBackward = listState.canScrollBackward,
        canScrollForward = listState.canScrollForward,
        buttons = { DialogSecondaryButton(stringResource(Res.string.dialog_cancel), onClick = ui::dismissAdd) },
    ) {
        if (lists == null) {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = DesignColors.Accent)
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                item("new") {
                    PlaylistPickRow(Icons.Default.Add, stringResource(Res.string.add_to_playlist_new), DesignColors.Accent) { creating = true }
                }
                items(lists, key = { it.id }) { list ->
                    PlaylistPickRow(Icons.AutoMirrored.Filled.PlaylistPlay, list.name, DesignColors.Ink) {
                        ui.write { addTo(list.id, list.name) }
                        ui.dismissAdd()
                    }
                }
            }
        }
    }
}

/** A mode's Home tab: Liked, Kids, then the visible playlists. */
@Composable
internal fun OwnHomeTab(ui: OwnLibraryUi, mode: AppMode, onOpen: (OwnList) -> Unit) {
    val lists = rememberOwnLists(ui.store, mode)
    if (lists == null) {
        CenteredBox { CircularProgressIndicator() }
        return
    }
    val visible = lists.filter { !it.hidden }
    val listState = rememberLazyListState()
    TrackScroll { listState.canScrollBackward }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<OwnList?>(null) }
    OwnListNameDialogs(ui, mode, lists, creating, renaming, onDone = { creating = false; renaming = null })
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LocalMiniPlayerInset.current + 16.dp)) {
        items(visible.filter { it.kind != OwnListKind.Playlist }, key = { it.id }) { list ->
            OwnListRow(list, onClick = { onOpen(list) })
        }
        item("header") { OwnSectionTitle(stringResource(Res.string.library_tab_playlists)) }
        items(visible.filter { it.kind == OwnListKind.Playlist }, key = { it.id }) { list ->
            OwnListRow(list, onClick = { onOpen(list) }, menu = ownListMenu(ui, list) { renaming = list })
        }
        item("new") {
            Text(
                stringResource(Res.string.playlist_new),
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.Accent),
                modifier = Modifier.fillMaxWidth().clickable { creating = true }.padding(horizontal = 18.dp, vertical = 16.dp),
            )
        }
    }
}

/** A mode's Library tab: every playlist with a switch; switched off, it leaves Home and Shuffle. */
@Composable
internal fun OwnLibraryTab(ui: OwnLibraryUi, mode: AppMode, onOpen: (OwnList) -> Unit, onOpenDeviceFiles: (() -> Unit)?) {
    val lists = rememberOwnLists(ui.store, mode)
    if (lists == null) {
        CenteredBox { CircularProgressIndicator() }
        return
    }
    val playlists = lists.filter { it.kind == OwnListKind.Playlist }
    val listState = rememberLazyListState()
    TrackScroll { listState.canScrollBackward }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<OwnList?>(null) }
    OwnListNameDialogs(ui, mode, lists, creating, renaming, onDone = { creating = false; renaming = null })
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LocalMiniPlayerInset.current + 16.dp)) {
        items(playlists.filter { !it.hidden }, key = { it.id }) { list ->
            OwnListRow(list, onClick = { onOpen(list) }, menu = ownListMenu(ui, list) { renaming = list }, shown = true) {
                ui.write { ui.store.setHidden(list.id, true) }
            }
        }
        item("new") {
            Text(
                stringResource(Res.string.playlist_new),
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.Accent),
                modifier = Modifier.fillMaxWidth().clickable { creating = true }.padding(horizontal = 18.dp, vertical = 16.dp),
            )
        }
        if (playlists.any { it.hidden }) {
            item("hidden") { OwnSectionTitle(stringResource(Res.string.own_hidden_playlists)) }
            items(playlists.filter { it.hidden }, key = { it.id }) { list ->
                OwnListRow(list, onClick = { onOpen(list) }, menu = ownListMenu(ui, list) { renaming = list }, shown = false) {
                    ui.write { ui.store.setHidden(list.id, false) }
                }
            }
        }
        if (onOpenDeviceFiles != null) {
            item("device") {
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onOpenDeviceFiles).padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(Icons.Outlined.Folder, null, Modifier.size(24.dp), tint = DesignColors.InkMuted)
                    Text(stringResource(Res.string.own_files_on_device), style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = DesignColors.Ink))
                }
            }
        }
    }
}

@Composable
private fun OwnListNameDialogs(ui: OwnLibraryUi, mode: AppMode, lists: List<OwnList>, creating: Boolean, renaming: OwnList?, onDone: () -> Unit) {
    val names = lists.filter { it.kind == OwnListKind.Playlist }.map { it.name }
    if (creating) {
        PlaylistNameDialog(
            title = stringResource(Res.string.playlist_create_title),
            confirmLabel = stringResource(Res.string.playlist_create_confirm),
            initial = "",
            existingNames = names,
            onDismiss = onDone,
            onConfirm = { name -> ui.store.createPlaylist(mode, name) },
        )
    }
    renaming?.let { list ->
        PlaylistNameDialog(
            title = stringResource(Res.string.playlist_rename_title),
            confirmLabel = stringResource(Res.string.playlist_rename_confirm),
            initial = list.name,
            existingNames = names.filter { !it.equals(list.name, ignoreCase = true) },
            onDismiss = onDone,
            onConfirm = { name -> ui.store.renamePlaylist(list.id, name) },
        )
    }
}

@Composable
private fun ownListMenu(ui: OwnLibraryUi, list: OwnList, onRename: () -> Unit): ItemActions {
    val rename = stringResource(Res.string.menu_rename)
    val delete = stringResource(Res.string.menu_delete_playlist)
    return remember(list.id, rename, delete) {
        ItemActions(
            listOf(
                rename to onRename,
                delete to { ui.write { ui.store.deletePlaylist(list.id) } },
            ),
        )
    }
}

@Composable
private fun OwnSectionTitle(text: String) {
    Text(
        text,
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DesignColors.InkSecondary),
        modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp),
    )
}

/** One list: art, name, count and where it comes from; [onToggle] adds the show/hide switch. */
@Composable
private fun OwnListRow(
    list: OwnList,
    onClick: () -> Unit,
    menu: ItemActions? = null,
    shown: Boolean = true,
    onToggle: (() -> Unit)? = null,
) {
    val name = ownListName(list)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
            .alpha(if (shown) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            val icon: ImageVector = when (list.kind) {
                OwnListKind.Liked -> Icons.Default.Favorite
                OwnListKind.Kids -> Icons.Outlined.ChildCare
                OwnListKind.Playlist -> Icons.AutoMirrored.Filled.PlaylistPlay
            }
            if (list.kind == OwnListKind.Playlist && list.thumbnailUrl != null) {
                ArtImage(list.thumbnailUrl, RoundedCornerShape(8.dp)) { ThumbPlaceholder(icon, 24.dp) }
            } else {
                ThumbPlaceholder(icon, 24.dp)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.InkStrong), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val source = if (list.kind == OwnListKind.Playlist) sourceLabel(list.sources.ifEmpty { setOf(list.source) }) else null
            Text(
                listOfNotNull(ownListCount(list), source).joinToString(" · "),
                style = TextStyle(fontSize = 12.5.sp, color = DesignColors.InkSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onToggle != null) {
            val label = stringResource(Res.string.own_show_playlist)
            Switch(
                checked = shown,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(checkedTrackColor = DesignColors.Accent),
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
        if (menu != null) MoreMenu(menu) else Box(Modifier.size(8.dp))
    }
}

/** One of the user's lists, opened as a page. */
internal class OwnListSession(
    val graph: AppGraph,
    scope: CoroutineScope,
    val listId: String,
    parentLog: Logger?,
) {
    internal val log = parentLog?.fork("OwnList", mapOf("list" to listId))
    val store: OwnLibraryStore = checkNotNull(graph.ownLibrary)
    var list by mutableStateOf<OwnList?>(null)
        private set

    val feed = FeedSession(scope, log, invalidations = store.revision) { _ ->
        list = store.list(listId)
        val items = store.items(listId)
        val offline = graph.offline.value.chosen
        val downloaded = if (offline) graph.mediaStore?.youtubeVideoIds().orEmpty() else emptySet()
        YtFeedPage(sections = listOf(YtSection(items = items.filter { !offline || it.videoId in downloaded }.map { it.toFeedItem() })))
    }

    init {
        feed.pager.refresh()
    }

    fun close() {
        feed.close()
    }
}

@Composable
internal fun OwnListScreen(coordinator: PlaybackCoordinator, session: OwnListSession, ui: OwnLibraryUi, onBack: () -> Unit, onSearch: () -> Unit) {
    val state by session.feed.pager.state.collectAsStateWithLifecycle()
    val ready = state as? Pager.State.Ready
    val videos = ready?.sections.orEmpty().flatMap { it.items }
    val list = session.list
    val offline = LocalOfflineState.current.chosen
    LaunchedEffect(offline) { if (ready != null) session.feed.pager.reload() }
    val art = videos.firstOrNull()?.thumbs?.largestThumbUrl()
    val play: (startIndex: Int, shuffle: Boolean?) -> Unit = { startIndex, shuffle ->
        if (offline) coordinator.playOffline(videos, startIndex, shuffle) else coordinator.playAll(videos, startIndex = startIndex, shuffle = shuffle)
    }
    val rowActions = remember(session, list?.kind) {
        OwnListRowActions(
            remove = { item -> ui.write { session.store.removeFromList(session.listId, listOf(item.id)) } },
            move = if (list?.kind == OwnListKind.Playlist) {
                { item -> ui.moveToPlaylist(list.mode, session.listId, item) }
            } else {
                null
            },
        )
    }
    ArtworkTheme(art, gradient = false) {
        CompositionLocalProvider(LocalOwnListRow provides rowActions, LocalCompactMusicRows provides true) {
            FeedList(
                session.feed.pager,
                coordinator,
                showFilters = false,
                emptyMessage = stringResource(if (offline) Res.string.own_list_empty_offline else Res.string.own_list_empty),
                onPlayItem = { tapped -> play(videos.indexOfFirst { it.id == tapped.id }.coerceAtLeast(0), null) },
                topContent = {
                    PlaylistHeader(
                        player = coordinator.player,
                        artUrl = art,
                        onBack = onBack,
                        onSearch = onSearch,
                        castButton = coordinator.graph.castButton,
                        onPlay = if (videos.isEmpty()) null else { { play(0, false) } },
                        title = list?.let { ownListName(it) }.orEmpty(),
                        meta = list?.let { ownListCount(it.copy(itemCount = videos.size)) },
                        onShuffle = if (videos.isEmpty()) null else { { play(videos.indices.random(), true) } },
                    )
                },
                listState = session.feed.listState,
            )
        }
    }
}
