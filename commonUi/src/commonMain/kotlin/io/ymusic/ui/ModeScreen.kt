package io.ymusic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.ymusic.download.DownloadKind
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.YtSection
import io.ymusic.dynamicengine.yt.extractChannelDetail
import io.ymusic.dynamicengine.yt.extractHomeFeed
import io.ymusic.dynamicengine.yt.extractMusicExplore
import io.ymusic.dynamicengine.yt.extractMusicHome
import io.ymusic.dynamicengine.yt.extractMusicNewReleases
import io.ymusic.dynamicengine.yt.extractTrendingMusicFeed
import io.ymusic.dynamicengine.yt.getRecommendedFeed
import io.ymusic.ui.ownlibrary.OwnList
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.a11y_now_playing
import io.ymusic.ui.resources.account_subscriptions
import io.ymusic.ui.resources.bar_continue
import io.ymusic.ui.resources.cd_search
import io.ymusic.ui.resources.cd_shuffle
import io.ymusic.ui.resources.discover_no_anonymous_home
import io.ymusic.ui.resources.feed_empty
import io.ymusic.ui.resources.history_empty
import io.ymusic.ui.resources.history_most_played
import io.ymusic.ui.resources.history_recent
import io.ymusic.ui.resources.history_removed
import io.ymusic.ui.resources.library_tab_playlists
import io.ymusic.ui.resources.mode_tab_downloads
import io.ymusic.ui.resources.mode_tab_history
import io.ymusic.ui.resources.mode_tab_new
import io.ymusic.ui.resources.mode_tab_shorts
import io.ymusic.ui.resources.offline_message
import io.ymusic.ui.resources.offline_open_downloads
import io.ymusic.ui.resources.offline_title
import io.ymusic.ui.resources.shorts_empty
import io.ymusic.ui.resources.tab_home
import io.ymusic.ui.resources.ytmusic_explore_empty
import io.ymusic.ui.resources.ytmusic_home_empty
import io.ymusic.ui.resources.ytmusic_tab_explore
import io.ymusic.ui.resources.ytmusic_tab_library
import kmpcommon.log.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** A mode's tabs. [key] is what a restart resumes by. [online] tabs need a connection. */
enum class ModeTab(val key: String, val label: StringResource, val online: Boolean = false) {
    Home("home", Res.string.tab_home),
    Explore("explore", Res.string.ytmusic_tab_explore, online = true),
    New("new", Res.string.mode_tab_new, online = true),
    Shorts("shorts", Res.string.mode_tab_shorts, online = true),
    Subscriptions("subscriptions", Res.string.account_subscriptions, online = true),
    Downloads("downloads", Res.string.mode_tab_downloads),
    History("history", Res.string.mode_tab_history),
    Library("library", Res.string.ytmusic_tab_library),
    ;

    companion object {
        fun of(mode: AppMode): List<ModeTab> = when (mode) {
            AppMode.Music -> listOf(Home, Explore, New, Downloads, History, Library)
            AppMode.Video -> listOf(Home, Explore, Shorts, Subscriptions, Downloads, History, Library)
        }
    }
}

private const val ExploreMore = "ymusic-explore:"

/** A mode's root: its tab row over the selected tab's page. */
@Composable
internal fun ModeScreen(
    graph: AppGraph,
    coordinator: PlaybackCoordinator,
    mode: AppMode,
    tab: ModeTab,
    onTab: (ModeTab) -> Unit,
    sessions: MutableMap<String, FeedSession>,
    epoch: Int,
    scope: CoroutineScope,
    signedIn: Boolean,
    onLogin: () -> Unit,
    onOpen: (YtFeedItem) -> Unit,
    onDeeplink: (link: String, title: String?) -> Unit,
    onOpenList: (OwnList) -> Unit,
    onOpenDeviceFiles: (() -> Unit)?,
) {
    val tabs = remember(mode) { ModeTab.of(mode) }
    DisposableEffect(tabs) {
        val remove = GlobalShortcutActions.pushTabHandler { i -> tabs.getOrNull(i - 1)?.let { onTab(it); true } ?: false }
        onDispose { remove() }
    }
    var tabDrag by remember { mutableFloatStateOf(0f) }
    val openDrawer = LocalOpenNavDrawer.current
    val own = LocalOwnLibrary.current
    val offline = LocalOfflineState.current
    Column(Modifier.fillMaxSize()) {
        ElevatedBarColumn {
            UnderlineTabRow(tab, tabs, { tabDrag }, onTab) { t, active -> TabLabel(stringResource(t.label), active) }
            HorizontalDivider(color = DesignColors.Divider)
        }
        SwipeTabSwitcher(
            tab,
            tabs,
            onSelect = onTab,
            onDragProgress = { tabDrag = it },
            leadingEdgeReserve = NavDrawerEdgeReserve,
            onLeadingEdgeSwipe = openDrawer,
        ) { current ->
            when {
                current.online && offline.chosen -> OfflineNotice(stringResource(current.label)) { onTab(ModeTab.Downloads) }
                current == ModeTab.Home && own != null -> OwnHomeTab(own, mode, onOpenList)
                current == ModeTab.Library && own != null -> OwnLibraryTab(own, mode, onOpenList, onOpenDeviceFiles)
                current == ModeTab.Downloads ->
                    DownloadsScreen(graph, coordinator, kind = if (mode == AppMode.Music) DownloadKind.AUDIO else DownloadKind.VIDEO)
                current == ModeTab.History -> HistoryTab(graph, coordinator, mode)
                current == ModeTab.Subscriptions && !signedIn -> LoginPreface(onLogin)
                current.online -> {
                    val session = remember(mode, current, epoch) {
                        sessions.getOrPut(mode.key + ":" + current.key) { modeFeed(graph, scope, mode, current).also { it.pager.refresh() } }
                    }
                    FeedList(
                        session.pager,
                        coordinator,
                        emptyMessage = stringResource(
                            when {
                                current == ModeTab.Shorts -> Res.string.shorts_empty
                                current == ModeTab.Explore && mode == AppMode.Music -> Res.string.ytmusic_explore_empty
                                current == ModeTab.Explore -> Res.string.discover_no_anonymous_home
                                mode == AppMode.Music -> Res.string.ytmusic_home_empty
                                else -> Res.string.feed_empty
                            },
                        ),
                        onOpen = onOpen,
                        onPlayItem = if (current == ModeTab.Shorts) {
                            { tapped -> playShorts(graph, coordinator, session.pager, tapped) }
                        } else {
                            null
                        },
                        listState = session.listState,
                        onDeeplink = onDeeplink,
                        showFilters = false,
                    )
                }
                else -> CenteredBox { Text(stringResource(Res.string.feed_empty)) }
            }
        }
    }
}

/** A Short picked from the tab's list opens on the Shorts screen, with the rest of the list after and before it. */
private fun playShorts(graph: AppGraph, coordinator: PlaybackCoordinator, pager: Pager, tapped: YtFeedItem) {
    val shorts = (pager.state.value as? Pager.State.Ready)?.sections.orEmpty().flatMap { it.items }.filter { it.kind == YtFeedItem.KIND_VIDEO }
    graph.modes.pendingUntracked = true
    coordinator.playAll(shorts, startIndex = shorts.indexOfFirst { it.id == tapped.id }.coerceAtLeast(0))
    graph.pip.nowPlayingOpen.value = true
}

private fun modeFeed(graph: AppGraph, scope: CoroutineScope, mode: AppMode, tab: ModeTab): FeedSession {
    val log = graph.logger?.fork("Mode" + mode.name + tab.name)
    val engines = graph.engines
    return when {
        mode == AppMode.Music && tab == ModeTab.Explore -> {
            // The music home feed, then the Explore page's shelves once it runs out.
            val fetch: suspend (String?, Boolean) -> YtFeedPage = { continuation, refresh ->
                if (continuation != null && continuation.startsWith(ExploreMore)) {
                    val page = engines.extractMusicExplore(continuation.removePrefix(ExploreMore).ifEmpty { null }, log)
                    page.copy(
                        sections = page.sections.filter { it.layout != YtSection.LAYOUT_TAGS },
                        chips = emptyList(),
                        continuation = page.continuation?.let { ExploreMore + it },
                    )
                } else {
                    val page = expandedMusicHome(continuation, log) { engines.extractMusicHome(it, log, refresh = refresh && it == null) }
                    page.copy(chips = emptyList(), continuation = page.continuation ?: ExploreMore)
                }
            }
            FeedSession(
                scope,
                log,
                reloadFetch = { fetch(it, true) },
                arrangeSections = { sections -> musicExploreSections(sections) },
            ) { fetch(it, false) }
        }
        mode == AppMode.Music -> FeedSession(scope, log) { engines.extractMusicNewReleases(it, log) }
        tab == ModeTab.Subscriptions -> FeedSession(scope, log) { engines.extractChannelDetail("/feed/subscriptions", continuation = it, logger = log) }
        tab == ModeTab.Shorts -> FeedSession(scope, log) { shortsFeed(graph, it, log) }
        else -> {
            val fetch: suspend (String?, Boolean) -> YtFeedPage = { continuation, refresh ->
                val page = engines.extractHomeFeed(continuation = continuation, logger = log, refresh = refresh)
                if (continuation == null && page.isEmpty()) emptyHomeFallback(graph, page, refresh, log) else page
            }
            FeedSession(scope, log, reloadFetch = { fetch(it, true) }) { fetch(it, false) }
        }
    }
}

private fun YtFeedPage.isEmpty(): Boolean = sections.all { it.items.isEmpty() }

/**
 * Signed out, YouTube serves no home feed: what the app can recommend from local play, else the
 * charts. With neither, [home] itself, which carries YouTube's own explanation. A source that fails
 * is logged and skipped: the page it stands in for is already an empty one.
 */
private suspend fun emptyHomeFallback(graph: AppGraph, home: YtFeedPage, refresh: Boolean, log: Logger?): YtFeedPage {
    suspend fun source(name: String, load: suspend () -> YtFeedPage): YtFeedPage? = try {
        load().takeUnless { it.isEmpty() }
    } catch (c: CancellationException) {
        throw c
    } catch (e: Exception) {
        log?.log(Logger.Level.WARN, "explore: $name unavailable", e)
        null
    }
    return source("local recommendations") { graph.engines.getRecommendedFeed(log) }
        ?: source("charts") { graph.engines.extractTrendingMusicFeed(logger = log, refresh = refresh) }
        ?: home
}

/** "You are offline" for a tab that needs a connection while the user chose to be offline. */
@Composable
internal fun OfflineNotice(what: String, onOpenDownloads: () -> Unit) {
    CenteredBox {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.CloudOff, null, Modifier.size(56.dp).padding(bottom = 4.dp), tint = DesignColors.InkFaint)
            Text(stringResource(Res.string.offline_title), style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DesignColors.InkStrong))
            Text(
                stringResource(Res.string.offline_message, what),
                style = TextStyle(fontSize = 14.sp, color = DesignColors.InkSecondary, textAlign = TextAlign.Center),
            )
            Text(
                stringResource(Res.string.offline_open_downloads),
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.Accent),
                modifier = Modifier.clickable(onClick = onOpenDownloads).padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}

private enum class HistoryView(val label: StringResource) {
    Recent(Res.string.history_recent),
    MostPlayed(Res.string.history_most_played),
    Removed(Res.string.history_removed),
    Playlists(Res.string.library_tab_playlists),
}

/** What the mode played, most recent first or most played, and what can be brought back: removed likes and deleted playlists. */
@Composable
private fun HistoryTab(graph: AppGraph, coordinator: PlaybackCoordinator, mode: AppMode) {
    var view by rememberSaveable { mutableStateOf(HistoryView.Recent) }
    val own = LocalOwnLibrary.current
    val views = remember(own) { HistoryView.entries.filter { own != null || (it != HistoryView.Removed && it != HistoryView.Playlists) } }
    val offline = LocalOfflineState.current.chosen
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            views.forEach { v -> LibraryChip(stringResource(v.label), selected = v == view) { view = v } }
        }
        if (own != null && view == HistoryView.Removed) {
            OwnRemovedTab(own, mode)
            return@Column
        }
        if (own != null && view == HistoryView.Playlists) {
            OwnDeletedPlaylistsTab(own, mode)
            return@Column
        }
        val localScope = rememberCoroutineScope()
        val session = remember(mode, view, offline) {
            FeedSession(localScope, graph.logger?.fork("History" + view.name)) {
                val history = graph.playHistory
                val played = when {
                    history == null -> emptyList()
                    view == HistoryView.MostPlayed -> history.youtubeMostPlayed(mode.key)
                    else -> history.youtubeRecent(mode.key)
                }
                val downloaded = if (offline) graph.mediaStore?.youtubeVideoIds().orEmpty() else null
                YtFeedPage(sections = listOf(YtSection(items = played.filter { downloaded == null || it.id in downloaded })))
            }.also { it.pager.refresh() }
        }
        val remove: (YtFeedItem) -> Unit = { item ->
            localScope.launch {
                graph.playHistory?.deleteYoutube(item.id)
                session.pager.reload()
            }
        }
        CompositionLocalProvider(LocalRemoveFromTopTracks provides remove, LocalCompactMusicRows provides (mode == AppMode.Music)) {
            Box(Modifier.fillMaxSize()) {
                FeedList(
                    session.pager,
                    coordinator,
                    emptyMessage = stringResource(Res.string.history_empty),
                    onPlayItem = { tapped ->
                        val videos = (session.pager.state.value as? Pager.State.Ready)?.sections.orEmpty().flatMap { it.items }
                        val index = videos.indexOfFirst { it.id == tapped.id }.coerceAtLeast(0)
                        if (offline) coordinator.playOffline(videos, index) else coordinator.playAll(videos, startIndex = index)
                    },
                    listState = session.listState,
                    showFilters = false,
                )
            }
        }
    }
}

/** What the bars' play button stands for. */
internal enum class BarPlayState { Nothing, Waiting, Playing }

/**
 * The bars' play button: grey with nothing to play, a green Play while something waits, a Pause in the
 * accent colour while it plays.
 */
@Composable
internal fun BarPlayButton(
    state: BarPlayState,
    label: String = stringResource(if (state == BarPlayState.Playing) Res.string.a11y_now_playing else Res.string.bar_continue),
    onClick: () -> Unit,
) {
    ActionIcon(
        if (state == BarPlayState.Playing) Icons.Default.Pause else Icons.Default.PlayArrow,
        label,
        iconSize = 28.dp,
        hitSize = 48.dp,
        enabled = state != BarPlayState.Nothing,
        tint = when (state) {
            BarPlayState.Nothing -> DesignColors.Ink.copy(alpha = 0.3f)
            BarPlayState.Waiting -> DesignColors.BrandGreen
            BarPlayState.Playing -> DesignColors.Accent
        },
        onClick = onClick,
    )
}

/** The bar under the mini player: the mode's Home, Search, what plays, Shuffle and History. */
@Composable
internal fun ModeBottomBar(
    homeSelected: Boolean,
    historySelected: Boolean,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    play: BarPlayState,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onHistory: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(DesignColors.Surface)) {
        HorizontalDivider(color = DesignColors.Divider)
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            BottomBarItem(Icons.Outlined.Home, stringResource(Res.string.tab_home), homeSelected, onHome)
            BottomBarItem(Icons.Outlined.Search, stringResource(Res.string.cd_search), false, onSearch)
            BarPlayButton(play, onClick = onPlay)
            BottomBarItem(Icons.Outlined.Shuffle, stringResource(Res.string.cd_shuffle), false, onShuffle)
            BottomBarItem(Icons.Outlined.History, stringResource(Res.string.mode_tab_history), historySelected, onHistory)
        }
    }
}

@Composable
internal fun BottomBarItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    ActionIcon(icon, label, hitSize = 48.dp, tint = if (selected) DesignColors.Accent else DesignColors.Ink, onClick = onClick)
}
