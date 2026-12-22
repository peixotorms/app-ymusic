package io.ymusic.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.YtSection
import io.ymusic.ui.ownlibrary.DeletedList
import io.ymusic.ui.ownlibrary.LibrarySource
import io.ymusic.ui.ownlibrary.OwnItem
import io.ymusic.ui.ownlibrary.OwnLibraryStore
import io.ymusic.ui.ownlibrary.OwnList
import io.ymusic.ui.ownlibrary.OwnListKind
import io.ymusic.ui.ownlibrary.TrashedItem
import io.ymusic.ui.ownlibrary.toOwnItem
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.account_liked_videos
import io.ymusic.ui.resources.account_sync_bad_address
import io.ymusic.ui.resources.account_sync_failed
import io.ymusic.ui.resources.account_sync_key_rejected
import io.ymusic.ui.resources.account_sync_unreachable
import io.ymusic.ui.resources.add_to_playlist_new
import io.ymusic.ui.resources.cd_add_to_playlist
import io.ymusic.ui.resources.cd_close
import io.ymusic.ui.resources.cd_share
import io.ymusic.ui.resources.dialog_cancel
import io.ymusic.ui.resources.dialog_undo
import io.ymusic.ui.resources.history_playlists_empty
import io.ymusic.ui.resources.history_removed_empty
import io.ymusic.ui.resources.library_tab_playlists
import io.ymusic.ui.resources.menu_hide
import io.ymusic.ui.resources.menu_remove
import io.ymusic.ui.resources.menu_rename
import io.ymusic.ui.resources.menu_show
import io.ymusic.ui.resources.n_songs
import io.ymusic.ui.resources.n_videos
import io.ymusic.ui.resources.own_added_to
import io.ymusic.ui.resources.own_files_on_device
import io.ymusic.ui.resources.own_hidden_playlists
import io.ymusic.ui.resources.own_kids_music
import io.ymusic.ui.resources.own_kids_videos
import io.ymusic.ui.resources.own_library_error
import io.ymusic.ui.resources.own_liked_music
import io.ymusic.ui.resources.own_list_empty
import io.ymusic.ui.resources.own_list_empty_offline
import io.ymusic.ui.resources.own_move_to_playlist
import io.ymusic.ui.resources.own_remove_confirm
import io.ymusic.ui.resources.own_removed_from
import io.ymusic.ui.resources.own_share_can_edit
import io.ymusic.ui.resources.own_share_handle
import io.ymusic.ui.resources.own_share_needs_sync
import io.ymusic.ui.resources.own_share_read_only
import io.ymusic.ui.resources.own_share_stop
import io.ymusic.ui.resources.own_share_title
import io.ymusic.ui.resources.own_share_unknown
import io.ymusic.ui.resources.own_source_app
import io.ymusic.ui.resources.own_source_mixed
import io.ymusic.ui.resources.playlist_create_confirm
import io.ymusic.ui.resources.playlist_create_title
import io.ymusic.ui.resources.playlist_new
import io.ymusic.ui.resources.playlist_rename_confirm
import io.ymusic.ui.resources.playlist_rename_title
import io.ymusic.ui.resources.playlist_restore_confirm
import io.ymusic.ui.resources.playlist_saved
import io.ymusic.ui.resources.section_youtube
import io.ymusic.ui.resources.section_yt_music
import io.ymusic.ui.resources.video_details_delete
import kmpcommon.log.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import projectcommon.error.errorCode

/** Items waiting for the user to pick one of their playlists; [moveFrom] takes them out of that list once added. */
internal class AddToOwnPlaylist(val mode: AppMode, val items: List<OwnItem>, val moveFrom: String? = null)

/** An item about to leave the [mode]'s Liked or Kids list, once the user confirms. */
internal class RemoveFromOwnList(val mode: AppMode, val kind: OwnListKind, val item: YtFeedItem)

internal fun fixedListName(mode: AppMode, kind: OwnListKind): StringResource = when {
    kind == OwnListKind.Liked -> if (mode == AppMode.Music) Res.string.own_liked_music else Res.string.account_liked_videos
    mode == AppMode.Music -> Res.string.own_kids_music
    else -> Res.string.own_kids_videos
}

/** The own library's entry points for menus, Now Playing and the mode screens. Main-thread only. */
internal class OwnLibraryUi(
    val store: OwnLibraryStore,
    private val scope: CoroutineScope,
    private val showSnackbar: (String) -> Unit,
    private val log: Logger?,
    /** Null where the library never syncs: playlists then cannot be shared. */
    val sync: LibrarySync? = null,
) {
    var addRequest by mutableStateOf<AddToOwnPlaylist?>(null)
        private set

    /** The id of the playlist whose Share dialog is open. */
    var shareRequest by mutableStateOf<String?>(null)
        private set

    fun share(list: OwnList) {
        shareRequest = list.id
    }

    fun dismissShare() {
        shareRequest = null
    }

    var removeRequest by mutableStateOf<RemoveFromOwnList?>(null)
        private set

    fun dismissRemove() {
        removeRequest = null
    }

    /** [confirmRemoval] asks before the item leaves the list. */
    fun toggleLiked(mode: AppMode, item: YtFeedItem, confirmRemoval: Boolean = false) {
        val liked = item.id in store.likedIds(mode).value
        if (liked && confirmRemoval) removeRequest = RemoveFromOwnList(mode, OwnListKind.Liked, item) else setIn(mode, OwnListKind.Liked, item, !liked, tell = false)
    }

    fun toggleKids(mode: AppMode, item: YtFeedItem, confirmRemoval: Boolean = false) {
        val inKids = item.id in store.kidsIds(mode).value
        if (inKids && confirmRemoval) removeRequest = RemoveFromOwnList(mode, OwnListKind.Kids, item) else setIn(mode, OwnListKind.Kids, item, !inKids)
    }

    /** Adds [item] to the Liked or Kids list of [mode], whichever mode is on screen. */
    fun addToFixed(mode: AppMode, kind: OwnListKind, item: YtFeedItem) = setIn(mode, kind, item, add = true)

    fun setIn(mode: AppMode, kind: OwnListKind, item: YtFeedItem, add: Boolean, tell: Boolean = true) = write {
        if (kind == OwnListKind.Liked) store.setLiked(mode, item.toOwnItem(), add) else store.setKids(mode, item.toOwnItem(), add)
        if (tell) showSnackbar(getString(if (add) Res.string.own_added_to else Res.string.own_removed_from, getString(fixedListName(mode, kind))))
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
internal fun ownListName(list: OwnList): String =
    if (list.kind == OwnListKind.Playlist) list.name else stringResource(fixedListName(list.mode, list.kind))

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

/** The picker behind "Add to playlist" and "Move to playlist": each service's playlists, the mode on screen first. */
@Composable
internal fun OwnLibraryDialogs(ui: OwnLibraryUi) {
    OwnShareDialog(ui)
    OwnRemoveDialog(ui)
    val request = ui.addRequest ?: return
    val modes = listOf(request.mode) + AppMode.entries.filter { it != request.mode }
    val lists = modes.map { mode ->
        mode to rememberOwnLists(ui.store, mode)?.filter { it.kind == OwnListKind.Playlist && it.id != request.moveFrom && it.canEdit }
    }
    var creating by remember(request) { mutableStateOf<AppMode?>(null) }
    suspend fun addTo(listId: String, name: String) {
        ui.store.addToList(listId, request.items)
        request.moveFrom?.let { from -> ui.store.removeFromList(from, request.items.map { it.videoId }) }
        ui.notify(getString(Res.string.own_added_to, name))
    }
    creating?.let { mode ->
        PlaylistNameDialog(
            title = stringResource(Res.string.playlist_create_title),
            confirmLabel = stringResource(Res.string.playlist_create_confirm),
            initial = "",
            existingNames = lists.first { it.first == mode }.second.orEmpty().map { it.name },
            onDismiss = ui::dismissAdd,
            onConfirm = { name -> addTo(ui.store.createPlaylist(mode, name), name) },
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
        if (lists.any { it.second == null }) {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = DesignColors.Accent)
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                lists.forEach { (mode, playlists) ->
                    item("title:${mode.key}") {
                        OwnSectionTitle(stringResource(if (mode == AppMode.Music) Res.string.section_yt_music else Res.string.section_youtube))
                    }
                    item("new:${mode.key}") {
                        PlaylistPickRow(Icons.Default.Add, stringResource(Res.string.add_to_playlist_new), DesignColors.Accent) { creating = mode }
                    }
                    items(playlists.orEmpty(), key = { it.id }) { list ->
                        PlaylistPickRow(Icons.AutoMirrored.Filled.PlaylistPlay, list.name, DesignColors.Ink) {
                            ui.write { addTo(list.id, list.name) }
                            ui.dismissAdd()
                        }
                    }
                }
            }
        }
    }
}

/** Asks before an item leaves a Liked or Kids list from Now Playing. */
@Composable
private fun OwnRemoveDialog(ui: OwnLibraryUi) {
    val request = ui.removeRequest ?: return
    ElevatedBarDialog(
        title = stringResource(Res.string.own_remove_confirm, stringResource(fixedListName(request.mode, request.kind))),
        onDismiss = ui::dismissRemove,
        canScrollBackward = false,
        canScrollForward = false,
        buttons = {
            DialogSecondaryButton(stringResource(Res.string.dialog_cancel), onClick = ui::dismissRemove)
            TextButton(
                onClick = {
                    ui.setIn(request.mode, request.kind, request.item, add = false, tell = request.kind == OwnListKind.Kids)
                    ui.dismissRemove()
                },
            ) { Text(stringResource(Res.string.menu_remove), color = DesignColors.Accent) }
        },
    ) {
        Text(
            request.item.title,
            Modifier.fillMaxWidth().padding(horizontal = DesignSpacing.Space24, vertical = DesignSpacing.Space16),
            style = TextStyle(fontSize = 14.sp, color = DesignColors.Ink, lineHeight = 20.sp),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** History's Removed view: what left the mode's Liked and Kids lists lately, each with an Undo. */
@Composable
internal fun OwnRemovedTab(ui: OwnLibraryUi, mode: AppMode) {
    val revision by ui.store.revision.collectAsStateWithLifecycle()
    val removed by produceState<List<TrashedItem>?>(null, ui.store, mode, revision) { value = ui.store.trash(mode) }
    val rows = removed
    when {
        rows == null -> CenteredBox { CircularProgressIndicator() }
        rows.isEmpty() -> HistoryEmpty(stringResource(Res.string.history_removed_empty))
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LocalMiniPlayerInset.current + 16.dp)) {
            items(rows, key = { it.listId + it.item.id }) { row ->
                HistoryRestoreRow(
                    art = row.item.thumbnailUrl,
                    icon = if (row.kind == OwnListKind.Liked) Icons.Default.Favorite else Icons.Outlined.ChildCare,
                    title = row.item.title,
                    detail = stringResource(Res.string.own_removed_from, stringResource(fixedListName(mode, row.kind))),
                    action = stringResource(Res.string.dialog_undo),
                ) { ui.write { ui.store.restoreItem(row.listId, row.item.videoId) } }
            }
        }
    }
}

/** History's Playlists view: the mode's playlists deleted lately, each with a Restore. */
@Composable
internal fun OwnDeletedPlaylistsTab(ui: OwnLibraryUi, mode: AppMode) {
    val revision by ui.store.revision.collectAsStateWithLifecycle()
    val deleted by produceState<List<DeletedList>?>(null, ui.store, mode, revision) { value = ui.store.deletedPlaylists(mode) }
    val rows = deleted
    when {
        rows == null -> CenteredBox { CircularProgressIndicator() }
        rows.isEmpty() -> HistoryEmpty(stringResource(Res.string.history_playlists_empty))
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LocalMiniPlayerInset.current + 16.dp)) {
            items(rows, key = { it.id }) { row ->
                HistoryRestoreRow(
                    art = null,
                    icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                    title = row.name,
                    detail = pluralStringResource(if (mode == AppMode.Music) Res.plurals.n_songs else Res.plurals.n_videos, row.itemCount, row.itemCount),
                    action = stringResource(Res.string.playlist_restore_confirm),
                ) { ui.write { ui.store.restorePlaylist(row.id) } }
            }
        }
    }
}

@Composable
private fun HistoryEmpty(message: String) {
    CenteredBox { Text(message, style = TextStyle(fontSize = 14.sp, color = DesignColors.InkSecondary), modifier = Modifier.padding(32.dp)) }
}

@Composable
private fun HistoryRestoreRow(art: String?, icon: ImageVector, title: String, detail: String, action: String, onRestore: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            if (art != null) ArtImage(art, RoundedCornerShape(8.dp)) { ThumbPlaceholder(icon, 24.dp) } else ThumbPlaceholder(icon, 24.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.InkStrong), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = TextStyle(fontSize = 12.5.sp, color = DesignColors.InkSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = onRestore) { Text(action, color = DesignColors.Accent, fontWeight = FontWeight.SemiBold) }
    }
}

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
    OwnLibraryRefresh(ui) {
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
}

/**
 * Pull-down on the user's lists: re-reads YouTube and YT Music and syncs with the server, spinning
 * until the sync that the pull started is over.
 */
@Composable
private fun OwnLibraryRefresh(ui: OwnLibraryUi, content: @Composable () -> Unit) {
    val refresh = LocalNetworkRecheck.current
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(pulled) {
        if (pulled) {
            delay(REFRESH_MIN_SPIN_MS)
            ui.sync?.busy?.first { !it }
            pulled = false
        }
    }
    PullToRefreshFeed(
        refreshing = pulled,
        onRefresh = {
            pulled = true
            refresh()
        },
        content = content,
    )
}

private const val REFRESH_MIN_SPIN_MS = 700L

/** A mode's Library tab: every playlist, the hidden ones last; a hidden one is left out of Home and Shuffle. */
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
    OwnLibraryRefresh(ui) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LocalMiniPlayerInset.current + 16.dp)) {
            items(playlists.filter { !it.hidden }, key = { it.id }) { list ->
                OwnListRow(list, onClick = { onOpen(list) }, menu = ownListMenu(ui, list) { renaming = list })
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
                    OwnListRow(list, onClick = { onOpen(list) }, menu = ownListMenu(ui, list) { renaming = list }, shown = false)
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

/** A playlist's menu. One another account shares can only be removed from this account's library. */
@Composable
private fun ownListMenu(ui: OwnLibraryUi, list: OwnList, onRename: () -> Unit): ItemActions {
    val rename = stringResource(Res.string.menu_rename)
    val share = stringResource(Res.string.cd_share)
    val delete = stringResource(Res.string.video_details_delete)
    val remove = stringResource(Res.string.menu_remove)
    val hide = stringResource(if (list.hidden) Res.string.menu_show else Res.string.menu_hide)
    return remember(list.id, list.owner, list.hidden, rename, share, delete, remove, hide) {
        val drop = { ui.write { ui.store.deletePlaylist(list.id) } }
        val toggle = hide to { ui.write { ui.store.setHidden(list.id, !list.hidden) } }
        ItemActions(
            if (list.owner != null) {
                listOf(toggle, remove to drop)
            } else {
                listOfNotNull(rename to onRename, (share to { ui.share(list) }).takeIf { ui.sync != null }, toggle, delete to drop)
            },
        )
    }
}

/** How a sync failure reads to the user. */
@Composable
internal fun syncFailureText(failure: SyncFailure): String = when (failure) {
    SyncFailure.Network -> stringResource(Res.string.account_sync_unreachable)
    SyncFailure.KeyRejected -> stringResource(Res.string.account_sync_key_rejected)
    SyncFailure.BadAddress -> stringResource(Res.string.account_sync_bad_address)
    SyncFailure.UnknownHandle -> stringResource(Res.string.own_share_unknown)
    is SyncFailure.Coded -> stringResource(Res.string.account_sync_failed, failure.code)
}

/** Shares a playlist with another account by its handle, and lists who already has it. */
@Composable
private fun OwnShareDialog(ui: OwnLibraryUi) {
    val listId = ui.shareRequest ?: return
    val sync = ui.sync ?: return
    val scope = rememberCoroutineScope()
    val revision by ui.store.revision.collectAsStateWithLifecycle()
    val list by produceState<OwnList?>(null, listId, revision) { value = ui.store.list(listId) }
    val linked by sync.linked.collectAsStateWithLifecycle()
    var handle by remember(listId) { mutableStateOf("") }
    var canEdit by remember(listId) { mutableStateOf(false) }
    var busy by remember(listId) { mutableStateOf(false) }
    var failure by remember(listId) { mutableStateOf<SyncFailure?>(null) }
    val run: (suspend () -> Unit) -> Unit = { change ->
        busy = true
        failure = null
        scope.launch {
            try {
                change()
            } catch (e: SyncException) {
                failure = e.failure
            } finally {
                busy = false
            }
        }
    }
    val canSubmit = linked && !busy && handle.isNotBlank()
    val submit = {
        if (canSubmit) {
            run {
                sync.share(listId, handle, canEdit)
                handle = ""
            }
        }
    }
    val scroll = rememberScrollState()
    ElevatedBarDialog(
        title = stringResource(Res.string.own_share_title),
        onDismiss = ui::dismissShare,
        canScrollBackward = scroll.canScrollBackward,
        canScrollForward = scroll.canScrollForward,
        buttons = {
            DialogSecondaryButton(stringResource(Res.string.cd_close), onClick = ui::dismissShare)
            TextButton(enabled = canSubmit, onClick = submit) { Text(stringResource(Res.string.cd_share), color = DesignColors.Accent) }
        },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 24.dp, vertical = 8.dp)) {
            if (!linked) {
                Text(stringResource(Res.string.own_share_needs_sync), style = TextStyle(fontSize = 14.sp, color = DesignColors.InkSecondary))
                return@Column
            }
            AppTextField(
                value = handle,
                onValueChange = {
                    handle = it
                    failure = null
                },
                label = stringResource(Res.string.own_share_handle),
                autoFocus = true,
                isError = failure != null,
                supportingText = failure?.let { syncFailureText(it) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val label = stringResource(Res.string.own_share_can_edit)
                Text(label, style = TextStyle(fontSize = 14.sp, color = DesignColors.Ink), modifier = Modifier.weight(1f))
                Switch(
                    checked = canEdit,
                    onCheckedChange = { canEdit = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = DesignColors.Accent),
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
            list?.shares.orEmpty().forEach { share ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("@" + share.handle, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.Ink))
                        Text(
                            stringResource(if (share.canEdit) Res.string.own_share_can_edit else Res.string.own_share_read_only),
                            style = TextStyle(fontSize = 12.sp, color = DesignColors.InkSecondary),
                        )
                    }
                    IconButton(enabled = !busy, onClick = { run { sync.unshare(listId, share.handle) } }) {
                        Icon(Icons.Default.Close, stringResource(Res.string.own_share_stop), tint = DesignColors.InkMuted)
                    }
                }
            }
        }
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

private val LikedHeart = Color(0xFFE53935)

/** One list: art, name, count and where it comes from; dimmed unless [shown]. */
@Composable
private fun OwnListRow(
    list: OwnList,
    onClick: () -> Unit,
    menu: ItemActions? = null,
    shown: Boolean = true,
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
            when {
                list.kind == OwnListKind.Playlist && list.thumbnailUrl != null ->
                    ArtImage(list.thumbnailUrl, RoundedCornerShape(8.dp)) { ThumbPlaceholder(icon, 24.dp) }
                list.kind == OwnListKind.Playlist -> ThumbPlaceholder(icon, 24.dp)
                else -> {
                    // Liked and Kids: one of their items behind a shade, so the mark reads on any picture.
                    Box(Modifier.matchParentSize().background(DesignColors.Placeholder))
                    if (list.thumbnailUrl != null) {
                        ArtImage(list.thumbnailUrl, RoundedCornerShape(8.dp)) {}
                        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f)))
                    }
                    Icon(icon, null, Modifier.size(24.dp), tint = if (list.kind == OwnListKind.Liked) LikedHeart else Color.White)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.InkStrong), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val source = if (list.kind == OwnListKind.Playlist) sourceLabel(list.sources.ifEmpty { setOf(list.source) }) else null
            Text(
                listOfNotNull(ownListCount(list), source, list.owner?.let { "@$it" }).joinToString(" · "),
                style = TextStyle(fontSize = 12.5.sp, color = DesignColors.InkSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
        if (offline) {
            coordinator.playOffline(videos, startIndex, shuffle)
        } else {
            coordinator.playAll(videos, startIndex = startIndex, shuffle = shuffle, reported = list?.kind != OwnListKind.Kids)
        }
    }
    val rowActions = remember(session, list?.kind, list?.canEdit) {
        if (list?.canEdit == false) return@remember null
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
        CompositionLocalProvider(LocalOwnListRow provides rowActions, LocalCompactMusicRows provides true, LocalRowPlayer provides coordinator.player) {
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
