package io.ymusic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.ymusic.download.DownloadFormat
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtLinkTarget
import io.ymusic.dynamicengine.yt.extractMusicBrowse
import io.ymusic.player.PlayableItem
import io.ymusic.player.isEnded
import io.ymusic.player.isPlaying
import io.ymusic.player.showsVideo
import io.ymusic.settings.AppSettings
import io.ymusic.settings.flow
import io.ymusic.settings.put
import io.ymusic.ui.playhistory.PlayAgainSession
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.captcha_verify
import io.ymusic.ui.resources.coming_soon
import io.ymusic.ui.resources.error_generic
import io.ymusic.ui.resources.link_open_failed
import io.ymusic.ui.resources.link_queued_last
import io.ymusic.ui.resources.link_queued_next
import io.ymusic.ui.resources.link_unsupported
import io.ymusic.ui.resources.network_unavailable
import io.ymusic.ui.resources.own_files_on_device
import io.ymusic.ui.resources.own_library_error
import io.ymusic.ui.resources.own_shuffle_empty
import io.ymusic.ui.resources.section_account
import io.ymusic.ui.resources.section_catalogue
import io.ymusic.ui.resources.section_jellyfin
import io.ymusic.ui.resources.section_radio
import io.ymusic.ui.resources.section_settings
import io.ymusic.ui.resources.section_youtube
import io.ymusic.ui.resources.section_yt_music
import io.ymusic.ui.resources.signin_button
import kmpcommon.log.Logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import projectcommon.error.errorCode
import kotlin.math.roundToInt

/**
 * App-level sections. [group] 0 is the drawer's Modes, 1 its App group, -1 is not listed.
 * [key] is what a restart resumes by: fixed, never renamed. Sections that are not [available] show greyed out.
 */
enum class AppSection(
    val key: String,
    val label: StringResource,
    val icon: ImageVector,
    val group: Int,
    val mode: AppMode? = null,
    val available: Boolean = true,
) {
    YtMusic("ytmusic", Res.string.section_yt_music, Icons.Default.PlayCircleOutline, 0, AppMode.Music),
    YouTube("discover", Res.string.section_youtube, Icons.Outlined.OndemandVideo, 0, AppMode.Video),
    Jellyfin("jellyfin", Res.string.section_jellyfin, Icons.Outlined.Dns, 0, available = false),
    Radio("radio", Res.string.section_radio, Icons.Outlined.Radio, 0),
    Account("account", Res.string.section_account, Icons.Outlined.Person, 1),
    Settings("settings", Res.string.section_settings, Icons.Outlined.Settings, 1),
    Catalogue("catalogue", Res.string.section_catalogue, Icons.Outlined.Palette, 1),

    /** The files on this device, opened from YT Music's Library tab. */
    Library("library", Res.string.own_files_on_device, Icons.Outlined.LibraryMusic, -1),
    ;

    companion object {
        fun of(mode: AppMode): AppSection = if (mode == AppMode.Music) YtMusic else YouTube
    }
}

/** Switch the top-level section from within a screen (e.g. Downloads → "Reveal in Library"); no-op
 *  outside the app shell. */
val LocalNavigateToSection = androidx.compose.runtime.compositionLocalOf<(AppSection) -> Unit> { {} }

/** A pending "open this folder in the Library" request (a bucket id), stashed by one screen and
 *  consumed by the Library once it composes — so Downloads' "Reveal in Library" lands on the file's
 *  actual folder, not wherever the Library was left. Null host outside the shell. */
val LocalLibraryFolderReveal =
    androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.MutableState<Long?>?> { null }

/**
 * The app root: drawer navigation + the persistent mini-player + the Now Playing overlay. The shell
 * calls this with a ready [AppGraph] (engines started, player built, surface injected).
 *
 * The UI-language setting is applied here: the default locale is overridden and the whole tree is
 * rebuilt under `key(tag)` so every `stringResource` re-resolves, with the layout direction derived
 * from the effective locale (RTL scripts flip the UI). [section] lives above the `key` so a
 * language switch doesn't navigate away from Settings.
 */
@Composable
fun App(graph: AppGraph, catalogue: (@Composable () -> Unit)? = null) {
    App(graph, rememberStartSection(graph), catalogue)
}

private val QueueActions = setOf(LinkAction.QUEUE_NEXT, LinkAction.QUEUE_LAST)

private val DownloadActions = setOf(LinkAction.DOWNLOAD, LinkAction.DOWNLOAD_M4A, LinkAction.DOWNLOAD_MP3)

/** The sections a restart resumes: the modes and Radio. Anything else resumes the last mode. */
private val ResumableSections = setOf(AppSection.YtMusic, AppSection.YouTube, AppSection.Radio)

/** A fresh launch opens YT Music; saveable state still preserves an activity recreation. */
@Composable
fun rememberStartSection(graph: AppGraph): androidx.compose.runtime.MutableState<AppSection> = rememberSaveable {
    val saved = graph.settings.flow(AppSettings.lastSection).value
    mutableStateOf(ResumableSections.firstOrNull { it.key == saved } ?: AppSection.YtMusic)
}

/** Asks the shell to show [tab] of the mode on screen, e.g. from a download notification. */
class ModeTabRequests {
    internal val pending = kotlinx.coroutines.flow.MutableStateFlow<ModeTab?>(null)

    fun open(tab: ModeTab) {
        pending.value = tab
    }
}

/** [sectionState] hoisted for tests and for shells that deep-link from platform surfaces (a
 *  download notification tap lands on Downloads): flipping it is exactly what a drawer selection
 *  does (on touch platforms the drawer edge-swipes open over ANY screen, which a headless jvm rig
 *  can't drive). [catalogue] is the dev "UI catalogue" screen; shells pass it only in debug builds
 *  so a release binary never references [CatalogueScreen] and the shrinker drops it. */
@Composable
fun App(
    graph: AppGraph,
    sectionState: androidx.compose.runtime.MutableState<AppSection>,
    catalogue: (@Composable () -> Unit)? = null,
) {
    val fullscreen by graph.pip.videoFullscreen.collectAsStateWithLifecycle()
    SyncAppOrientation(graph.videoRotation.value.takeIf { fullscreen })
    val themePref by remember(graph) { graph.settings.flow(AppSettings.theme) }.collectAsStateWithLifecycle()
    val accentPref by remember(graph) { graph.settings.flow(AppSettings.themeAccent) }.collectAsStateWithLifecycle()
    val palette = designPaletteFor(themePref, androidx.compose.foundation.isSystemInDarkTheme(), accentPref)
    var section by sectionState
    LaunchedEffect(graph.settings) {
        snapshotFlow { sectionState.value }
            .filter { it in ResumableSections }
            .collect { graph.settings.put(AppSettings.lastSection, it.key) }
    }
    // English only: left to right, whatever the device's language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        YMusicTheme(palette) {
            val platformUriHandler = LocalUriHandler.current
            val uriHandler = remember(platformUriHandler) { SafeUriHandler(platformUriHandler, graph.logger?.fork("uri-handler")) }
            CompositionLocalProvider(
                LocalImageLoader provides graph.imageLoader,
                LocalRefreshRequests provides graph.refreshRequests,
                LocalUriHandler provides uriHandler,
            ) {
                AppRoot(graph, section, catalogue, uriFailures = uriHandler.failures, onSection = { section = it })
            }
        }
    }
}

/** App-wide reload requests (desktop F5/Cmd+R) — the composed feed surface collects and refetches.
 *  Null outside the app shell. */
internal val LocalRefreshRequests = compositionLocalOf<kotlinx.coroutines.flow.Flow<Unit>?> { null }

/** Show a transient message in the app's snackbar. No-op outside the app shell (tests, standalone). */
internal val LocalSnackbar = compositionLocalOf<(String) -> Unit> { {} }

/** The action that clears YouTube's "captcha" bot challenge: [label] names it, [resolve] runs it and
 *  calls its `retry` once the session is refreshed. */
internal class CaptchaResolver(val label: StringResource, val resolve: (retry: () -> Unit) -> Unit)

/** Null outside the app shell: a captcha error then shows its message with no action. */
internal val LocalCaptchaResolver = compositionLocalOf<CaptchaResolver?> { null }

/** Opens the YouTube sign-in; [signIn]'s `onSignedIn` runs once the gate passed and the session is
 *  re-scraped, never when the user backs out of the browser. */
internal class SignInResolver(val signedIn: Boolean, val signIn: (onSignedIn: () -> Unit) -> Unit)

/** Null outside the app shell: a sign-in-required failure then offers no sign-in action. */
internal val LocalSignInResolver = compositionLocalOf<SignInResolver?> { null }

/** Height of the mini player overlaid on the screens' bottom edge (0 when hidden or docked below them):
 *  scrolling content adds it as bottom padding so its last rows can scroll clear of the bar. */
internal val LocalMiniPlayerInset = compositionLocalOf { 0.dp }

/**
 * One pushed navigation layer. Each layer OWNS its screen state (loaded feed, scroll position,
 * query…) so lower layers survive intact under pushed ones — back always lands where the user
 * left, e.g. search results stay loaded while a result's detail page is open above them.
 */
private sealed interface AppLayer {
    class Search(val session: SearchSession) : AppLayer

    class LibrarySearch(val session: LibrarySearchSession) : AppLayer

    class Playlist(val session: PlaylistSession) : AppLayer

    class Channel(val session: ChannelSession) : AppLayer

    /** A generic "/feed/…" page (account history / all playlists) — plain feed, no detail chrome. */
    class Feed(val session: FeedDetailSession) : AppLayer

    class MusicBrowse(val session: MusicBrowseSession) : AppLayer

    /** One of the user's own lists. */
    class OwnList(val session: OwnListSession) : AppLayer

    /** Download a playlist's videos — shares the playlist page's pager, so it owns nothing to close. */
    class PlaylistDownload(val session: PlaylistDownloadSession) : AppLayer

    /** The YouTube sign-in browser. Holds its [LoginWebViewState] so the back gesture can walk the
     *  page's own history (canGoBack) before popping the layer. */
    /** [switchAccount]: the browser opens YouTube's channel switcher instead of sign-in — no cookie
     *  polling; CLOSING the layer is the completion signal (popLayer refreshes session+account). */
    class Login(val state: LoginWebViewState, val switchAccount: Boolean = false) : AppLayer

    /** The in-app browser on YouTube where the user clears a "captcha" bot challenge. No cookie gate:
     *  closing it is completion — popLayer refreshes the session, then runs every caller's [retries]. */
    class Verify(val state: LoginWebViewState, val retries: MutableList<() -> Unit>) : AppLayer
}

/** The layer's scope logger, the parent for anything opened on top of it (null = the root). */
private val AppLayer.log: kmpcommon.log.Logger?
    get() = when (this) {
        is AppLayer.Search -> session.log
        is AppLayer.Playlist -> session.log
        is AppLayer.Channel -> session.log
        is AppLayer.Feed -> session.log
        is AppLayer.MusicBrowse -> session.log
        is AppLayer.OwnList -> session.log
        is AppLayer.LibrarySearch, is AppLayer.Login, is AppLayer.Verify, is AppLayer.PlaylistDownload -> null
    }

/** Tells the player whether the picture is on screen. */
@Composable
private fun PictureHidden(graph: AppGraph, hidden: Boolean) {
    SideEffect { graph.pip.pictureHidden.value = hidden }
}

@Composable
private fun AppRoot(
    graph: AppGraph,
    section: AppSection,
    catalogue: (@Composable () -> Unit)?,
    uriFailures: Flow<String>,
    onSection: (AppSection) -> Unit,
) {
    // Set here, not by the branches below: one branch handing over to the other must not flash a hidden picture.
    DisposableEffect(graph) {
        onDispose { graph.pip.pictureHidden.value = true }
    }
    run {
        val scope = rememberCoroutineScope()
        val coordinator = graph.playback
        val inPip by graph.pip.inPip.collectAsStateWithLifecycle()
        if (inPip) {
            val pipStatus by graph.player.status.collectAsStateWithLifecycle()
            KeepScreenOn(pipStatus.state.isPlaying() && !pipStatus.state.isEnded() && !showsAudioOnly(graph.player))
            PictureHidden(graph, hidden = false)
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                VideoHole(graph.player, graph.playerSurface, Modifier.fillMaxSize())
            }
            return@run
        }
        // A folder-reveal target (bucket id) set by Downloads' "Reveal in Library" and consumed by the
        // Library once it composes. Lives here so it survives the section switch.
        val libraryReveal = remember { androidx.compose.runtime.mutableStateOf<Long?>(null) }
        val libraryGroupReveal = remember { androidx.compose.runtime.mutableStateOf<LibraryGroupReveal?>(null) }
        // Signed-in state, derived from the engine's cookie gate. Bumps loginEpoch on sign-in/out.
        val accountController = graph.account
        val signedIn by accountController.signedIn.collectAsStateWithLifecycle()
        val account by accountController.account.collectAsStateWithLifecycle()
        val profileReady by accountController.profileReady.collectAsStateWithLifecycle()
        val loginEpoch by accountController.loginEpoch.collectAsStateWithLifecycle()
        // App-level so a scan started in Library keeps running (and still notifies) across sections.
        val scanController = graph.scans
        val drawer = rememberDrawerState(DrawerValue.Closed)
        var railToggled by rememberSaveable {
            mutableStateOf(graph.settings.flow(AppSettings.railExpanded).value.toBooleanStrictOrNull())
        }
        var usesRail by remember { mutableStateOf(false) }
        // Held above the shell: a TV drops the shell under Now Playing, and Back must find the rail as it was left.
        val tvRailFocused = remember { mutableStateOf(false) }
        // The mode the shell acts for: the section's own, else the one left for Account or Settings.
        var mode by rememberSaveable { mutableStateOf(section.mode ?: graph.modes.current.value) }
        section.mode?.let { if (it != mode) mode = it }
        LaunchedEffect(mode) { graph.modes.current.value = mode }
        if (catalogue == null) {
            LaunchedEffect(section) {
                if (section == AppSection.Catalogue) onSection(AppSection.of(mode))
            }
        }
        var musicTab by rememberSaveable { mutableStateOf(savedModeTab(graph, AppMode.Music)) }
        var videoTab by rememberSaveable { mutableStateOf(savedModeTab(graph, AppMode.Video)) }
        LaunchedEffect(musicTab) { graph.settings.put(AppSettings.lastYtMusicTab, musicTab.key) }
        LaunchedEffect(videoTab) { graph.settings.put(AppSettings.lastDiscoverTab, videoTab.key) }
        val modeTab = if (mode == AppMode.Music) musicTab else videoTab
        val setModeTab: (ModeTab) -> Unit = { tab ->
            if (tab in ModeTab.of(mode)) {
                if (mode == AppMode.Music) musicTab = tab else videoTab = tab
            }
        }
        val offline by graph.offline.collectAsStateWithLifecycle()
        val nowPlayingOpen by graph.pip.nowPlayingOpen.collectAsStateWithLifecycle()
        var nowPlayingPeeking by remember { mutableStateOf(false) }
        val snackbarHostState = remember { SnackbarHostState() }
        // Snackbars sit above the mini player, which is drawn deep in the shell.
        var miniHeightPx by remember { mutableIntStateOf(0) }
        val showSnackbar: (String) -> Unit = { message ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
        }
        DisposableEffect(snackbarHostState) {
            GlobalShortcutActions.showMessage = showSnackbar
            onDispose { GlobalShortcutActions.showMessage = {} }
        }
        LaunchedEffect(uriFailures) {
            uriFailures.collect { uri -> showSnackbar(getString(Res.string.link_open_failed, uri)) }
        }
        // Download entry points (any video menu, Now Playing) set these; the hosts below show the options
        // dialog / run a Quick download. Hoisted to the root so Now Playing — drawn over the shell — has
        // them too. Null launcher when there is no download service.
        var pendingDownload by remember { mutableStateOf<io.ymusic.dynamicengine.yt.YtFeedItem?>(null) }
        var pendingQuickDownload by remember { mutableStateOf<io.ymusic.dynamicengine.yt.YtFeedItem?>(null) }
        // A shared link's "M4A/MP3 download": a Quick download in that format.
        var pendingFormatDownload by remember { mutableStateOf<Pair<io.ymusic.dynamicengine.yt.YtFeedItem, DownloadFormat>?>(null) }
        val downloadLauncher = remember(graph) {
            graph.downloads?.let {
                object : DownloadLauncher {
                    override fun launch(video: io.ymusic.dynamicengine.yt.YtFeedItem) {
                        pendingDownload = video
                    }

                    override val quickPreset = graph.quickDownload

                    override fun quickLaunch(video: io.ymusic.dynamicengine.yt.YtFeedItem) {
                        pendingQuickDownload = video
                    }
                }
            }
        }
        val availableOffline = rememberAvailableOffline(graph)
        // On sign-in and every hour after; the importer itself skips a run that is not due yet.
        LaunchedEffect(graph, signedIn, offline == OfflineState.Online) {
            val importer = graph.libraryImport
            while (importer != null && signedIn) {
                importer.start()
                kotlinx.coroutines.delay(60 * 60 * 1000L)
            }
        }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
            graph.libraryImport?.start()
            graph.librarySync?.request()
        }
        val ownUi = remember(graph) {
            graph.ownLibrary?.let { OwnLibraryUi(it, scope, showSnackbar, graph.logger?.fork("own-library"), graph.librarySync) }
        }
        // Scan results are notification-class: shown on whatever screen is open — collected at the root,
        // since the shell (and anything inside it) is torn down while desktop Now Playing covers it.
        LaunchedEffect(scanController) {
            scanController.summaries.collect { showSnackbar(it) }
        }
        LaunchedEffect(coordinator) {
            coordinator.player.queue.collect {
                if (it.items.isEmpty()) {
                    graph.pip.nowPlayingOpen.value = false
                    nowPlayingPeeking = false
                }
            }
        }
        // A mode's web feeds cache per tab: switching tab or navigating away and back shows the
        // already-loaded feed at its old scroll position, not a reload.
        val modeSessions = remember { mutableMapOf<String, FeedSession>() }
        // The content locale decides what every feed CONTAINS and the language of its
        // server-composed text — but it lives in the ENGINE, so the app only hears "it changed"
        // ([AppGraph.localeEpoch], bumped by the Settings pickers) and throws the cached pages
        // away. It lives here, not in DiscoverFeed: that composable is disposed while a search or
        // detail layer is open, and a remember there would re-clear the cache on every return.
        val localeEpoch by graph.localeEpoch.collectAsStateWithLifecycle()
        // A sign-in/out changes what every feed CONTAINS (personalized vs anonymous), same as a
        // locale change — so it clears the caches too, and the feeds refetch under the new identity.
        remember(localeEpoch, loginEpoch) {
            modeSessions.values.forEach { it.close() }
            modeSessions.clear()
        }
        // Each section retains its OWN layer stack: the drawer switches sections laterally — no
        // push, no clear — so Discover's search/results/detail pages survive a trip through
        // Library and are exactly where the user left them on return. The stacks never mix:
        // AppLayer.Search is YouTube search and only ever lives in Discover's stack (Library's
        // future search is a different, local-files flow).
        val sectionLayers = remember { mutableMapOf<AppSection, androidx.compose.runtime.snapshots.SnapshotStateList<AppLayer>>() }
        val layers = sectionLayers.getOrPut(section) { mutableStateListOf() }
        val sectionStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        // Navigation is url-driven: every openable target carries an engine-composed app link
        // (item.url / tab.url / a shelf CTA's deeplink) that the app routes on and round-trips
        // verbatim — the tapped item itself only seeds the header while the page loads.
        // The parent trail for a newly opened layer: the layer it was opened FROM, else the root.
        // Resolved per open (the stack top changes between opens), never captured once.
        fun parentLog() = layers.lastOrNull()?.log ?: graph.logger
        val openItem: (io.ymusic.dynamicengine.yt.YtFeedItem) -> Unit = { item ->
            val url = item.url
            if (url != null) {
                // Music album/artist/playlist cards carry an engine-composed "/ytmusic/browse?…" link
                // served by the WEB_REMIX music client — a different surface from the WEB
                // playlist/channel pages, so it routes to its own detail layer.
                if (url.startsWith(MusicBrowsePrefix)) {
                    // A music artist reuses the YouTube channel screen (no tab row — a music browse
                    // returns no pageTabs), fetching via ytmusic/browse; albums/playlists get the
                    // playlist-style music detail.
                    if (item.kind == io.ymusic.dynamicengine.yt.YtFeedItem.KIND_CHANNEL) {
                        layers.add(
                            AppLayer.Channel(
                                ChannelSession(graph, scope, item, initialUrl = url, parentLog = parentLog()) { u, c, l ->
                                    graph.engines.extractMusicBrowse(u, c, logger = l)
                                },
                            ),
                        )
                    } else {
                        layers.add(AppLayer.MusicBrowse(MusicBrowseSession(graph, scope, url, item, parentLog())))
                    }
                } else {
                    when (item.kind) {
                        io.ymusic.dynamicengine.yt.YtFeedItem.KIND_PLAYLIST ->
                            layers.add(AppLayer.Playlist(PlaylistSession(graph, scope, url, item, parentLog())))
                        io.ymusic.dynamicengine.yt.YtFeedItem.KIND_CHANNEL ->
                            layers.add(AppLayer.Channel(ChannelSession(graph, scope, item, initialUrl = url, parentLog = parentLog())))
                    }
                }
            }
        }
        // Engine-composed deeplinks (a shelf's "View all"): the link decides the surface, the
        // header title seeds the page while it loads.
        fun openDeeplinkIn(stack: MutableList<AppLayer>, link: String, title: String?) {
            val seed = { kind: String ->
                io.ymusic.dynamicengine.yt.YtFeedItem(kind = kind, id = link, title = title.orEmpty(), url = link)
            }
            if (link.startsWith(MusicBrowsePrefix)) {
                stack.add(
                    AppLayer.MusicBrowse(
                        MusicBrowseSession(graph, scope, link, seed(io.ymusic.dynamicengine.yt.YtFeedItem.KIND_PLAYLIST), parentLog()),
                    ),
                )
            } else when (val target = parseDeeplink(link)) {
                is Deeplink.Playlist -> stack.add(
                    AppLayer.Playlist(
                        PlaylistSession(graph, scope, target.url, seed(io.ymusic.dynamicengine.yt.YtFeedItem.KIND_PLAYLIST), parentLog()),
                    ),
                )
                is Deeplink.Channel -> stack.add(
                    AppLayer.Channel(
                        ChannelSession(
                            graph,
                            scope,
                            seed(io.ymusic.dynamicengine.yt.YtFeedItem.KIND_CHANNEL),
                            initialUrl = target.url,
                            parentLog = parentLog(),
                        ),
                    ),
                )
                is Deeplink.Feed -> stack.add(
                    AppLayer.Feed(FeedDetailSession(graph, scope, target.url, title, parentLog())),
                )
                null -> Unit // an older app meeting a newer bundle's scheme — the CTA is inert
            }
        }
        val openDeeplink: (String, String?) -> Unit = { link, title -> openDeeplinkIn(layers, link, title) }
        // Search is single-instance (Android's SINGLE_TOP + BRING_TO_FRONT): reopening search from
        // anywhere raises the existing layer — with its query, results and scroll — to the top
        // instead of stacking a fresh one.
        val openSearch: () -> Unit = {
            val existing = layers.indexOfFirst { it is AppLayer.Search }
            when {
                existing >= 0 && existing == layers.lastIndex -> Unit // already on top
                existing >= 0 -> layers.add(layers.removeAt(existing))
                else -> layers.add(AppLayer.Search(SearchSession.youtube(graph, scope)))
            }
        }
        DisposableEffect(drawer, scope) {
            GlobalShortcutActions.toggleNavDrawer = {
                scope.launch { if (drawer.isOpen) drawer.close() else drawer.open() }
            }
            GlobalShortcutActions.closeNavDrawerIfOpen = {
                if (drawer.isOpen) { scope.launch { drawer.close() }; true } else false
            }
            onDispose {
                GlobalShortcutActions.toggleNavDrawer = {}
                GlobalShortcutActions.closeNavDrawerIfOpen = { false }
            }
        }
        // YT Music's search (its own stack): a music SearchSession over ytmusic/search, single-instance
        // the same way.
        val openMusicSearch: () -> Unit = {
            val existing = layers.indexOfFirst { it is AppLayer.Search }
            when {
                existing >= 0 && existing == layers.lastIndex -> Unit
                existing >= 0 -> layers.add(layers.removeAt(existing))
                else -> layers.add(AppLayer.Search(SearchSession.music(graph, scope)))
            }
        }
        // A playlist's download page, over its pager; null where there is no download service.
        val openPlaylistDownload: ((title: String, pager: Pager) -> Unit)? = graph.downloads?.let {
            { title, pager -> layers.add(AppLayer.PlaylistDownload(PlaylistDownloadSession(title, pager, graph.quickDownload.value))) }
        }
        // What a SignInResolver caller resumes after the sign-in browser's gate passes.
        var afterSignIn by remember { mutableStateOf<(() -> Unit)?>(null) }
        val popLayer: () -> Unit = popLayer@{
            val top = layers.removeLastOrNull() ?: return@popLayer
            when (top) {
                is AppLayer.Search -> top.session.close()
                is AppLayer.Playlist -> top.session.close()
                is AppLayer.Channel -> top.session.close()
                is AppLayer.Feed -> top.session.close()
                is AppLayer.MusicBrowse -> top.session.close()
                is AppLayer.OwnList -> top.session.close()
                is AppLayer.LibrarySearch, is AppLayer.Login, is AppLayer.Verify, is AppLayer.PlaylistDownload -> Unit
            }
            if (top is AppLayer.Login) afterSignIn = null
            // Closing the account-switcher browser IS its completion (no cookie gate flips while
            // switching): refresh session + account + feeds under whatever identity was picked.
            if (top is AppLayer.Login && top.switchAccount) accountController.onLoginComplete()
            if (top is AppLayer.Verify) {
                val retries = top.retries.toList()
                accountController.onCaptchaVerified { retries.forEach { it() } }
            }
        }
        // The YouTube sign-in browser — single-instance like search: reopening (from the Account tab
        // preface or a future gated action like Subscribe) raises the existing layer.
        val openLogin: () -> Unit = {
            val existing = layers.indexOfFirst { it is AppLayer.Login }
            when {
                existing >= 0 && existing == layers.lastIndex -> Unit
                existing >= 0 -> layers.add(layers.removeAt(existing))
                else -> layers.add(AppLayer.Login(LoginWebViewState()))
            }
        }
        // The account switcher — same single Login slot (login and switcher never stack).
        val openSwitchAccount: () -> Unit = {
            val existing = layers.indexOfFirst { it is AppLayer.Login }
            when {
                existing >= 0 && existing == layers.lastIndex -> Unit
                existing >= 0 -> layers.add(layers.removeAt(existing))
                else -> layers.add(AppLayer.Login(LoginWebViewState(), switchAccount = true))
            }
        }
        val signInResolver = SignInResolver(signedIn) { onSignedIn ->
            graph.pip.nowPlayingOpen.value = false
            nowPlayingPeeking = false
            afterSignIn = onSignedIn
            openLogin()
        }
        // A "captcha" failure's action: the in-app browser where a shell has one, else sign-in (the
        // desktop has no WebView; onLoginComplete refreshes the session and retries what failed).
        val captchaResolver = if (graph.loginBrowser != null) {
            CaptchaResolver(Res.string.captcha_verify) { retry ->
                graph.pip.nowPlayingOpen.value = false
                nowPlayingPeeking = false
                val existing = layers.indexOfFirst { it is AppLayer.Verify }
                when {
                    existing >= 0 -> {
                        (layers[existing] as AppLayer.Verify).retries += retry
                        if (existing != layers.lastIndex) layers.add(layers.removeAt(existing))
                    }
                    else -> layers.add(AppLayer.Verify(LoginWebViewState(), mutableListOf(retry)))
                }
            }
        } else {
            CaptchaResolver(Res.string.signin_button) { _ ->
                graph.pip.nowPlayingOpen.value = false
                nowPlayingPeeking = false
                openLogin()
            }
        }
        // Library's own search flow (local files, filter-as-you-type) — a different surface from
        // YouTube search, single-instance within Library's stack the same way.
        val openLibrarySearch: () -> Unit = {
            val store = graph.mediaStore
            if (store != null) {
                val existing = layers.indexOfFirst { it is AppLayer.LibrarySearch }
                when {
                    existing >= 0 && existing == layers.lastIndex -> Unit
                    existing >= 0 -> layers.add(layers.removeAt(existing))
                    else -> layers.add(AppLayer.LibrarySearch(LibrarySearchSession(store)))
                }
            }
        }
        // The bottom bar's Search: the mode's search on its own stack, ready to type. Offline by
        // choice, the search over what is on the device.
        fun openModeSearch(stack: MutableList<AppLayer>, searchMode: AppMode, local: Boolean) {
            val store = graph.mediaStore
            val existing = stack.indexOfFirst { if (local) it is AppLayer.LibrarySearch else it is AppLayer.Search }
            when {
                existing >= 0 && existing == stack.lastIndex -> Unit
                existing >= 0 -> stack.add(stack.removeAt(existing))
                local -> if (store != null) stack.add(AppLayer.LibrarySearch(LibrarySearchSession(store)))
                searchMode == AppMode.Music -> stack.add(AppLayer.Search(SearchSession.music(graph, scope)))
                else -> stack.add(AppLayer.Search(SearchSession.youtube(graph, scope)))
            }
            (stack.lastOrNull() as? AppLayer.Search)?.session?.editing = true
        }
        // Each section's own search flow, for the app bar's search icon, the bottom bar and the
        // Ctrl/Cmd+F hotkey alike. Offline by choice, a mode searches what is on the device.
        val localSearch = openLibrarySearch.takeIf { graph.mediaStore != null }
        val sectionSearch: (() -> Unit)? = when {
            section.mode != null && offline.chosen -> localSearch
            section == AppSection.YouTube -> openSearch
            section == AppSection.YtMusic -> openMusicSearch
            section == AppSection.Library -> localSearch
            else -> null
        }
        // The hotkey lands in the input even over submitted results (the results bar takes no typing).
        val hotkeySearch: () -> Unit = {
            if (sectionSearch != null) {
                graph.pip.nowPlayingOpen.value = false
                nowPlayingPeeking = false
                sectionSearch()
                (layers.lastOrNull() as? AppLayer.Search)?.session?.editing = true
            }
        }
        // Voice searches the current mode.
        val voiceSearch: () -> Unit = {
            graph.pip.nowPlayingOpen.value = false
            nowPlayingPeeking = false
            val target = AppSection.of(mode)
            onSection(target)
            val stack = sectionLayers.getOrPut(target) { mutableStateListOf() }
            val existing = stack.indexOfFirst { it is AppLayer.Search }
            val layer = if (existing >= 0) {
                stack.removeAt(existing) as AppLayer.Search
            } else if (target == AppSection.YtMusic) {
                AppLayer.Search(SearchSession.music(graph, scope))
            } else {
                AppLayer.Search(SearchSession.youtube(graph, scope))
            }
            layer.session.editing = true
            layer.session.voicePending = true
            stack.add(layer)
        }
        val latestHotkeySearch by rememberUpdatedState(hotkeySearch)
        val latestVoiceSearch by rememberUpdatedState(voiceSearch)
        DisposableEffect(Unit) {
            GlobalShortcutActions.openSearch = { latestHotkeySearch() }
            GlobalShortcutActions.voiceSearch = { latestVoiceSearch() }
            onDispose {
                GlobalShortcutActions.openSearch = {}
                GlobalShortcutActions.voiceSearch = {}
            }
        }
        // The "Search "q" online" hand-off: run q as the current mode's search, reusing that
        // mode's single search layer.
        val searchOnline: (String) -> Unit = { q ->
            val target = AppSection.of(mode)
            onSection(target)
            val discover = sectionLayers.getOrPut(target) { mutableStateListOf() }
            val existing = discover.indexOfFirst { it is AppLayer.Search }
            val layer = if (existing >= 0) {
                discover.removeAt(existing) as AppLayer.Search
            } else if (mode == AppMode.Music) {
                AppLayer.Search(SearchSession.music(graph, scope))
            } else {
                AppLayer.Search(SearchSession.youtube(graph, scope))
            }
            layer.session.apply {
                field = androidx.compose.ui.text.input.TextFieldValue(q)
                submitted = q
                editing = false
                filterParams = null
                pager.refresh()
            }
            discover.add(layer)
        }
        // Outside links (youtube.com / youtu.be / the app's own scheme): the engine says what each
        // opens; pages land on their mode's stack, a video starts playing in Now Playing.
        val linkUnsupported = stringResource(Res.string.link_unsupported)
        val linkQueuedNext = stringResource(Res.string.link_queued_next)
        val linkQueuedLast = stringResource(Res.string.link_queued_last)
        val latestOnSection by androidx.compose.runtime.rememberUpdatedState(onSection)
        fun openPage(link: String, target: AppSection = AppSection.YouTube) {
            graph.pip.nowPlayingOpen.value = false
            latestOnSection(target)
            openDeeplinkIn(sectionLayers.getOrPut(target) { mutableStateListOf() }, link, null)
        }
        LaunchedEffect(graph, coordinator) {
            IncomingLinks.links.collect { (url, action) ->
                val log = graph.logger?.fork("IncomingLink", mapOf("action" to action.name))
                val target = when (val resolved = resolveIncomingLink(graph, url, log)) {
                    is LinkResolution.Failed -> {
                        showSnackbar(linkFailureMessage(resolved.code))
                        return@collect
                    }
                    is LinkResolution.Resolved -> resolved.target
                }
                when (target) {
                    is YtLinkTarget.Video -> {
                        val video = target.item
                        val queueEmpty = coordinator.player.queue.value.items.isEmpty()
                        val downloads = graph.downloads
                        val quickFormat = downloads?.let { action.quickDownloadFormat(it) }
                        when {
                            action == LinkAction.PLAY_SINGLE || (queueEmpty && action in QueueActions) ->
                                coordinator.player.setQueue(
                                    listOf(video.toYtMedia()),
                                    startPositionMs = target.startMs ?: 0L,
                                    origin = io.ymusic.player.QueueOrigin.Link,
                                )
                            action == LinkAction.QUEUE_NEXT -> {
                                coordinator.playNext(video)
                                showSnackbar(linkQueuedNext)
                            }
                            action == LinkAction.QUEUE_LAST -> {
                                coordinator.playLater(video)
                                showSnackbar(linkQueuedLast)
                            }
                            quickFormat != null -> pendingFormatDownload = video to quickFormat
                            action in DownloadActions && downloads != null -> pendingDownload = video
                            else -> {
                                val playlist = target.playlistUrl
                                coordinator.player.setQueue(
                                    listOf(video.toYtMedia()),
                                    startPositionMs = target.startMs ?: 0L,
                                    source = if (playlist != null) {
                                        NextQueueSource.playlist(graph.engines, playlist, listOf(video), null, log?.fork("queue-source"))
                                    } else {
                                        NextQueueSource.radio(graph.engines, video.id, log?.fork("queue-source"))
                                    },
                                    origin = io.ymusic.player.QueueOrigin.Link,
                                )
                                graph.pip.nowPlayingOpen.value = true
                            }
                        }
                    }
                    is YtLinkTarget.Search -> {
                        graph.pip.nowPlayingOpen.value = false
                        searchOnline(target.query)
                    }
                    is YtLinkTarget.Playlist -> openPage(target.url)
                    is YtLinkTarget.Channel -> openPage(target.url)
                    is YtLinkTarget.MusicBrowse -> openPage(target.url, AppSection.YtMusic)
                    null -> showSnackbar(linkUnsupported)
                }
            }
        }

        // "Check for update" from the drawer; a found update bumps [updateRecheck] so the prompt
        // shows it even after an earlier "Ask later".
        val uriHandler = LocalUriHandler.current
        val config by remember(graph) { graph.remoteConfig ?: emptyFlow() }.collectAsStateWithLifecycle(initialValue = null)
        var checkingUpdate by remember { mutableStateOf(false) }
        fun openSection(target: AppSection) = onSection(target)
        // The song menus' cross-screen jumps land on the Library's root, over Now Playing and any search layer.
        fun openLibraryRoot() {
            graph.pip.nowPlayingOpen.value = false
            nowPlayingPeeking = false
            sectionLayers[AppSection.Library]?.clear()
            openSection(AppSection.Library)
        }
        val songActions = rememberSongActions(
            graph,
            showSnackbar,
            reveal = { song ->
                libraryReveal.value = song.bucketId
                openLibraryRoot()
            },
            goToGroup = { kind, song ->
                val name = when (kind) {
                    LibraryGroupKind.Artist -> song.artist
                    LibraryGroupKind.Album -> song.album
                }
                libraryGroupReveal.value = LibraryGroupReveal(kind, name.orEmpty())
                openLibraryRoot()
            },
        )
        val closeLayers: (AppSection) -> Unit = { target ->
            sectionLayers[target]?.let { stack ->
                stack.forEach { layer ->
                    when (layer) {
                        is AppLayer.Search -> layer.session.close()
                        is AppLayer.Playlist -> layer.session.close()
                        is AppLayer.Channel -> layer.session.close()
                        is AppLayer.Feed -> layer.session.close()
                        is AppLayer.MusicBrowse -> layer.session.close()
                        is AppLayer.OwnList -> layer.session.close()
                        is AppLayer.LibrarySearch, is AppLayer.Login, is AppLayer.Verify, is AppLayer.PlaylistDownload -> Unit
                    }
                }
                stack.clear()
            }
        }
        // The bottom bar's Home and History, and a notification's Downloads: the mode's root on that tab.
        val openModeTab: (ModeTab) -> Unit = { tab ->
            graph.pip.nowPlayingOpen.value = false
            nowPlayingPeeking = false
            val target = AppSection.of(mode)
            closeLayers(target)
            openSection(target)
            setModeTab(tab)
        }
        val latestOpenModeTab by rememberUpdatedState(openModeTab)
        LaunchedEffect(graph) {
            graph.modeTabRequests.pending.collect { tab ->
                if (tab != null) {
                    latestOpenModeTab(tab)
                    graph.modeTabRequests.pending.value = null
                }
            }
        }
        val shuffleEmpty = stringResource(Res.string.own_shuffle_empty)
        // Shuffle: the mode's liked items, else anything in its visible playlists. Offline, its downloads.
        val shuffleMode: () -> Unit = {
            val current = mode
            val offlineNow = offline != OfflineState.Online
            scope.launch {
                val started = try {
                    coordinator.shuffle(current, offlineNow)
                } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                } catch (e: Exception) {
                    graph.logger?.fork("shuffle")?.captureError(e, "shuffle failed")
                    showSnackbar(getString(Res.string.own_library_error, e.errorCode() ?: "E28013"))
                    true
                }
                if (!started) showSnackbar(shuffleEmpty)
            }
        }
        val barHome: () -> Unit = { openModeTab(ModeTab.Home) }
        val barSearch: () -> Unit = {
            graph.pip.nowPlayingOpen.value = false
            nowPlayingPeeking = false
            if (section.mode == null) openSection(AppSection.of(mode))
            val stack = sectionLayers.getOrPut(AppSection.of(mode)) { mutableStateListOf() }
            openModeSearch(stack, mode, offline.chosen)
        }
        val playerStatus by coordinator.player.status.collectAsStateWithLifecycle()
        val playing = playerStatus.showsPause()
        val queued = coordinator.player.queue.collectAsStateWithLifecycle().value.currentItem != null
        val miniPutAway by graph.pip.miniPutAway.collectAsStateWithLifecycle()
        LaunchedEffect(nowPlayingOpen) { if (nowPlayingOpen) graph.pip.miniPutAway.value = false }
        val lastQueue by produceState<PlayAgainSession?>(null, graph) {
            val store = graph.playHistory?.playAgain ?: return@produceState
            store.changes.onStart { emit(Unit) }.collect {
                value = try {
                    store.sessions().firstOrNull()
                } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                } catch (e: Exception) {
                    graph.logger?.fork("continue")?.log(Logger.Level.WARN, "last queue could not be read", e)
                    null
                }
            }
        }
        val continueFailed = stringResource(Res.string.error_generic, "E28020")
        val barPlay = when {
            playing -> BarPlayState.Playing
            queued || lastQueue != null -> BarPlayState.Waiting
            else -> BarPlayState.Nothing
        }
        // The bar's play button: into what is playing, on with what was paused, or the last queue from where it stopped.
        val continuePlaying: (() -> Unit)? = when {
            queued -> {
                {
                    if (!playing) coordinator.player.play()
                    graph.pip.nowPlayingOpen.value = true
                }
            }
            lastQueue != null -> {
                {
                    val session = lastQueue
                    scope.launch {
                        try {
                            if (session != null && coordinator.playAgain(session, whereItStopped = true)) graph.pip.nowPlayingOpen.value = true
                        } catch (c: kotlinx.coroutines.CancellationException) {
                            throw c
                        } catch (e: Exception) {
                            graph.logger?.fork("continue")?.captureError(e, "continuing the last queue failed")
                            showSnackbar(e.errorCode()?.let { getString(Res.string.error_generic, it) } ?: continueFailed)
                        }
                    }
                }
            }
            else -> null
        }
        val openOwnList: (io.ymusic.ui.ownlibrary.OwnList) -> Unit = { list ->
            layers.add(AppLayer.OwnList(OwnListSession(graph, scope, list.id, parentLog())))
        }
        var updateRecheck by remember { mutableStateOf(0) }
        // The system back gesture/button walks the same path as the in-app back arrows: overlays
        // close first (drawer, Now Playing); the search input steps back to its results; then one
        // layer of the CURRENT section's stack pops; then the section's own drill-down (a Library
        // folder, playlist or album) steps up one level. A section that is not a mode steps back to the
        // mode it was opened from, which restores its own retained stack; only from a mode's root is
        // back left to the OS to exit the app.
        val nestedBack = remember { NestedBackStack() }
        val backEnabled = drawer.isOpen || nowPlayingOpen || layers.isNotEmpty() || nestedBack.active ||
            section.mode == null
        val onBack: () -> Unit = {
            val top = layers.lastOrNull()
            when {
                drawer.isOpen -> scope.launch { drawer.close() }
                nowPlayingOpen -> graph.pip.nowPlayingOpen.value = false
                top is AppLayer.Search && top.session.editing && top.session.submitted != null ->
                    top.session.editing = false
                top is AppLayer.LibrarySearch && top.session.drill != null -> top.session.drill = null
                // In the sign-in browser, back walks the page's own history first, then leaves.
                top is AppLayer.Login && top.state.canGoBack -> top.state.goBack()
                top is AppLayer.Verify && top.state.canGoBack -> top.state.goBack()
                layers.isNotEmpty() -> popLayer()
                nestedBack.active -> nestedBack.back()
                else -> onSection(AppSection.of(mode))
            }
        }
        PlatformBackHandler(enabled = backEnabled, onBack = onBack)
        val latestBack by rememberUpdatedState(onBack.takeIf { backEnabled })
        DisposableEffect(Unit) {
            GlobalShortcutActions.back = { latestBack?.let { it(); true } ?: false }
            onDispose { GlobalShortcutActions.back = { false } }
        }

        // Keep the shared video surface hosted while a YouTube item or a pictured local item is
        // current. Now Playing hosts it while open; otherwise the mini player's art tile does, so
        // playback keeps going (the same single container re-parents, which the engines tolerate).
        val queue by graph.player.queue.collectAsStateWithLifecycle()
        val playbackConfig by graph.player.config.collectAsStateWithLifecycle()
        val quality by graph.player.videoQuality.collectAsStateWithLifecycle()
        val needsSurface = queue.currentItem is PlayableItem.YtMedia ||
            (queue.currentItem != null && showsVideo(playbackConfig, quality))
        // Every mini player shows the cover over the hosted surface: only Now Playing (or PiP, above) shows the picture.
        PictureHidden(graph, hidden = !nowPlayingOpen)

        val topLayer = layers.lastOrNull()
        val artworkPage = topLayer is AppLayer.Playlist || topLayer is AppLayer.OwnList || (topLayer is AppLayer.MusicBrowse && !topLayer.session.url.contains("id=FEmusic"))
        // Without touch, nothing peeks at the shell under Now Playing: drop it so focus can't land behind.
        val shellHidden = nowPlayingOpen && (desktopLayoutHole || !platformUsesTouch)
        // The shell owns app-bar elevation: content reports its scroll via TrackScroll into this host, and the
        // bar, the rail and the status-bar strip read it. (Content never touches them directly.)
        val scrollHost = remember { ScrollHost() }
        val appBarSlot = remember { AppBarSlot() }
        Box(
            Modifier.fillMaxSize()
                .then(if (desktopLayoutHole) Modifier else Modifier.background(DesignColors.Surface))
                // Every screen that shows the drawer's Menu button (nothing pushed) takes the edge swipe.
                .drawerEdgeGestureExclusion(!usesRail && !drawer.isOpen && !nowPlayingOpen && layers.isEmpty()),
        ) {
            // The strip under the status bar is chrome too: it lifts with the app bar and rail beneath it.
            if (!desktopLayoutHole) {
                Box(
                    Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.safeDrawing)
                        .background(chromeTone(scrollHost.scrolled)),
                )
            }
            BoxWithConstraints(
                Modifier.fillMaxSize().then(if (artworkPage) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)) else Modifier.safeDrawingPadding()),
            ) {
                // The keyboard must not switch the layout: that re-composes the content and drops its state.
                val layoutHeight = maxHeight + keyboardOverlap()
                val railWindow = windowUsesRail(maxWidth, layoutHeight)
                // Without the rail, desktop keeps the phone's mini player.
                val playerBar = desktopLayoutHole && railWindow
                val railStartsOpen = windowStartsRailOpen(maxWidth)
                val railExpanded = railToggled ?: railStartsOpen
                SideEffect { usesRail = railWindow }
                var railStartsOpenSeen by remember { mutableStateOf(railStartsOpen) }
                LaunchedEffect(railStartsOpen) {
                    if (railStartsOpen != railStartsOpenSeen) {
                        railStartsOpenSeen = railStartsOpen
                        railToggled = null
                    }
                }
                // design/final/home.html: landscape (or any window this wide) puts the tab row inline in the app bar.
                val shellWidth = if (railWindow) maxWidth - DesignSpacing.RailExpandedWidth else maxWidth
                val wide = shellWidth > layoutHeight && shellWidth >= 600.dp || shellWidth >= 650.dp
                // Fully covering Now Playing is opaque: skip drawing the feed/mini-player under it
                // (4× GPU overdraw). Draw them again as soon as the sheet peeks so dismiss reveals.
                val drawShell = !nowPlayingOpen || nowPlayingPeeking
                Box(
                    Modifier.fillMaxSize()
                        .drawWithContent { if (drawShell) drawContent() }
                        // Not with the hole open (the box is empty then): desktop's a11y point
                        // hit-test returns the first child containing the point, so even an empty
                        // cleared node here would shadow Now Playing.
                        .then(if (nowPlayingOpen && !shellHidden) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    val selectSection: (AppSection) -> Unit = { selected ->
                        if (selected.available) {
                            // Changing to the other mode always lands on its Home.
                            val entered = selected.mode
                            if (entered != null && entered != mode) {
                                closeLayers(selected)
                                if (entered == AppMode.Music) musicTab = ModeTab.Home else videoTab = ModeTab.Home
                            }
                            openSection(selected)
                            scope.launch { drawer.close() }
                        }
                    }
                    val offlineToggle = OfflineLibraryToggle(offline == OfflineState.OfflineLibrary) { on ->
                        scope.launch { graph.settings.put(AppSettings.offlineLibrary, on) }
                    }
                    val onCheckUpdate: (() -> Unit)? = graph.updates?.let {
                        {
                            checkingUpdate = true
                            scope.launch { drawer.close() }
                        }
                    }
                    val navFrame: @Composable (@Composable () -> Unit) -> Unit = if (railWindow) {
                        { shell ->
                            AppRail(
                                rail = RailContent(
                                    section = section,
                                    sections = listedSections(catalogue != null),
                                    appVersion = graph.appVersion,
                                    updateWaiting = graph.updates?.status?.collectAsStateWithLifecycle()?.value is AppUpdateStatus.Offered,
                                    onCheckUpdate = onCheckUpdate,
                                    websiteUrl = AppLinks(config).website,
                                    onSelect = selectSection,
                                    offlineLibrary = offlineToggle,
                                ),
                                expanded = railExpanded,
                                tvRailFocused = tvRailFocused,
                                onToggle = {
                                    val expanded = !railExpanded
                                    railToggled = expanded
                                    scope.launch { graph.settings.put(AppSettings.railExpanded, expanded.toString()) }
                                },
                                coordinator = coordinator,
                                surface = if (needsSurface && !nowPlayingOpen) graph.playerSurface else null,
                                onExpandPlayer = {
                                    graph.pip.nowPlayingOpen.value = true
                                },
                                chromeElevated = scrollHost.scrolled,
                                content = shell,
                            )
                        }
                    } else {
                        { shell ->
                            AppNavigationDrawer(
                                drawerState = drawer,
                                drawerContent = {
                                    AppDrawer(
                                        section = section,
                                        appVersion = graph.appVersion,
                                        showCatalogue = catalogue != null,
                                        offlineLibrary = offlineToggle,
                                        onSelect = selectSection,
                                        websiteUrl = AppLinks(config).website,
                                        updates = graph.updates,
                                        onCheckUpdate = onCheckUpdate,
                                        open = drawer.isOpen,
                                        startInset = WindowInsets.safeDrawing.asPaddingValues()
                                            .calculateStartPadding(LocalLayoutDirection.current),
                                    )
                                },
                                content = shell,
                            )
                        }
                    }
                    // Desktop docks the player as a bar under the rail and the content, on the rail's plane.
                    val shellFrame: @Composable (@Composable () -> Unit) -> Unit = if (playerBar) {
                        { shell ->
                            Column(Modifier.fillMaxSize()) {
                                Box(Modifier.weight(1f).fillMaxWidth()) { navFrame(shell) }
                                if (queue.currentItem != null) {
                                    DisposableEffect(Unit) { onDispose { miniHeightPx = 0 } }
                                    DesktopPlayerBar(
                                        coordinator,
                                        surface = if (needsSurface && !nowPlayingOpen) graph.playerSurface else null,
                                        background = chromeTone(scrollHost.scrolled),
                                        onExpand = { graph.pip.nowPlayingOpen.value = true },
                                        modifier = Modifier.onSizeChanged { miniHeightPx = it.height },
                                    )
                                }
                            }
                        }
                    } else {
                        navFrame
                    }
                    val shellContent: @Composable () -> Unit = {
                        // Touch platforms scroll the toolbar row away (enter-always) while the tab row
                        // stays pinned; with the tabs inline (wide) the bar carries them, so it stays put.
                        // Only the tabbed sections collapse: without a tab row below, a vanishing toolbar
                        // reads as lost context, not gained space.
                        val collapsible = platformUsesTouch && !wide &&
                            (section.mode != null || section == AppSection.Library)
                        var toolbarHeightPx by remember { mutableStateOf(0) }
                        var toolbarOffsetPx by remember { mutableStateOf(0f) }
                        LaunchedEffect(section, modeTab, layers.isEmpty(), collapsible) {
                            toolbarOffsetPx = 0f
                        }
                        val collapseConnection = remember(collapsible) {
                            object : NestedScrollConnection {
                                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                                    if (!collapsible) return Offset.Zero
                                    val previous = toolbarOffsetPx
                                    toolbarOffsetPx = (previous + available.y).coerceIn(-toolbarHeightPx.toFloat(), 0f)
                                    return Offset(0f, toolbarOffsetPx - previous)
                                }
                            }
                        }
                        CompositionLocalProvider(
                            LocalScrollHost provides scrollHost,
                            LocalAppBarSlot provides appBarSlot,
                            LocalSnackbar provides showSnackbar,
                            LocalScanController provides scanController,
                            LocalOpenNavDrawer provides if (railWindow) null else { { scope.launch { drawer.open() } } },
                            LocalDownloadLauncher provides downloadLauncher,
                            LocalAppMode provides mode,
                            LocalOwnLibrary provides ownUi,
                            LocalOfflineState provides offline,
                            LocalReconnected provides graph.reconnected,
                            LocalNetworkRecheck provides {
                                graph.network?.recheck?.invoke()
                                graph.refreshLibrary()
                            },
                            LocalAvailableOffline provides availableOffline,
                            LocalNavigateToSection provides { openSection(it) },
                            LocalLibraryFolderReveal provides libraryReveal,
                            LocalLibraryGroupReveal provides libraryGroupReveal,
                            *songActions.provided(),
                            LocalCaptchaResolver provides captchaResolver,
                            LocalSignInResolver provides signInResolver,
                        ) {
                            DefaultDownloadLocationPrompt(graph)
                            Scaffold(
                                modifier = Modifier.nestedScroll(collapseConnection),
                                containerColor = Color.Transparent,
                                // The shell box above already pads safeDrawing; the Scaffold adds no insets.
                                contentWindowInsets = WindowInsets(0),
                                topBar = {
                                    // Search and the detail pages carry their own app bars.
                                    val replacementBar = appBarSlot.replacement
                                    if (layers.isEmpty() && replacementBar != null) {
                                        ElevatedBarColumn { replacementBar() }
                                    } else if (layers.isEmpty()) {
                                        // Library's tab row lives in its own body (it needs the loaded state),
                                        // so the shell bar drops its shadow there and lets that row cast it —
                                        // keeping bar + tabs one continuous elevated surface.
                                        ElevatedBarColumn(bottomShadow = section != AppSection.Library && section.mode == null) {
                                            Box(
                                                Modifier.clipToBounds().layout { measurable, constraints ->
                                                    val placeable = measurable.measure(constraints)
                                                    toolbarHeightPx = placeable.height
                                                    val height = (placeable.height + toolbarOffsetPx).roundToInt().coerceAtLeast(0)
                                                    layout(placeable.width, height) {
                                                        placeable.place(0, toolbarOffsetPx.roundToInt())
                                                    }
                                                },
                                            ) {
                                                DesignAppBar(
                                                    title = stringResource(section.label),
                                                    onMenu = if (railWindow) null else { { scope.launch { drawer.open() } } },
                                                    onSearch = sectionSearch,
                                                    // The rail has no bottom bar to carry Shuffle.
                                                    onShuffle = shuffleMode.takeIf { railWindow && section.mode != null },
                                                )
                                            }
                                        }
                                    }
                                },
                            ) { padding ->
                                val screens = @Composable {
                                    when (val top = layers.lastOrNull()) {
                                        is AppLayer.Search -> key(top) {
                                            SearchScreen(
                                                graph,
                                                coordinator,
                                                onBack = popLayer,
                                                onOpen = openItem,
                                                session = top.session,
                                                onDeeplink = openDeeplink,
                                            )
                                        }
                                        is AppLayer.LibrarySearch -> key(top) {
                                            LibrarySearchScreen(
                                                top.session,
                                                coordinator,
                                                onBack = popLayer,
                                                onSearchOnline = searchOnline,
                                            )
                                        }
                                        is AppLayer.Playlist -> key(top) {
                                            PlaylistDetailScreen(
                                                coordinator,
                                                top.session,
                                                onBack = popLayer,
                                                onSearch = openSearch,
                                                onDownload = openPlaylistDownload,
                                            )
                                        }
                                        is AppLayer.PlaylistDownload -> key(top) {
                                            PlaylistDownloadScreen(graph, top.session, onBack = popLayer)
                                        }
                                        is AppLayer.Channel -> key(top) {
                                            ChannelDetailScreen(
                                                coordinator,
                                                top.session,
                                                onBack = popLayer,
                                                // A music artist page's search is music search, not YouTube.
                                                onSearch = if (top.session.url.startsWith(MusicBrowsePrefix)) openMusicSearch else openSearch,
                                                onOpen = openItem,
                                                onDeeplink = openDeeplink,
                                            )
                                        }
                                        is AppLayer.Feed -> key(top) {
                                            FeedDetailScreen(
                                                coordinator,
                                                top.session,
                                                onBack = popLayer,
                                                onSearch = openSearch,
                                                onOpen = openItem,
                                                onDeeplink = openDeeplink,
                                            )
                                        }
                                        is AppLayer.OwnList -> key(top) {
                                            ownUi?.let { OwnListScreen(coordinator, top.session, it, onBack = popLayer, onSearch = sectionSearch ?: {}) }
                                        }
                                        is AppLayer.MusicBrowse -> key(top) {
                                            MusicDetailScreen(
                                                coordinator,
                                                top.session,
                                                onBack = popLayer,
                                                onSearch = openMusicSearch,
                                                onOpen = openItem,
                                                onDeeplink = openDeeplink,
                                                onDownload = openPlaylistDownload,
                                            )
                                        }
                                        is AppLayer.Login -> key(top) {
                                            YtLoginScreen(
                                                graph,
                                                top.state,
                                                onBack = popLayer,
                                                // Gate passed: drop the browser, then let the controller pull
                                                // the account card, reload feeds, and stale the player page.
                                                // (The switcher never fires this — popLayer is its signal.)
                                                onComplete = {
                                                    val resume = afterSignIn
                                                    popLayer()
                                                    accountController.onLoginComplete(resume)
                                                },
                                                switchAccount = top.switchAccount,
                                            )
                                        }
                                        is AppLayer.Verify -> key(top) {
                                            YtVerifyScreen(graph, top.state, onDone = popLayer)
                                        }
                                        // Saveable state (tab picks, folder crumbs, scroll positions) is
                                        // kept per section while its content is out of composition —
                                        // Library must come back on the tab and folder it was left on.
                                        null -> sectionStateHolder.SaveableStateProvider(section.name) {
                                            when (section) {
                                                AppSection.YtMusic, AppSection.YouTube -> ModeScreen(
                                                    graph,
                                                    coordinator,
                                                    mode,
                                                    modeTab,
                                                    setModeTab,
                                                    modeSessions,
                                                    localeEpoch + loginEpoch,
                                                    scope,
                                                    signedIn = signedIn,
                                                    onLogin = openLogin,
                                                    onOpen = openItem,
                                                    onDeeplink = openDeeplink,
                                                    onOpenList = openOwnList,
                                                    onOpenDeviceFiles = if (mode == AppMode.Music && graph.mediaStore != null) {
                                                        { openSection(AppSection.Library) }
                                                    } else {
                                                        null
                                                    },
                                                )
                                                AppSection.Library -> LibraryScreen(graph, coordinator)
                                                AppSection.Radio -> RadioScreen(
                                                    graph,
                                                    coordinator,
                                                    onOpenAccount = { openSection(AppSection.Account) },
                                                    onOpenDownloads = { openModeTab(ModeTab.Downloads) },
                                                )
                                                AppSection.Account -> AccountScreen(
                                                    graph,
                                                    signedIn = signedIn,
                                                    profileReady = profileReady,
                                                    account = account,
                                                    onLogin = openLogin,
                                                    onSignOut = { accountController.signOut() },
                                                    onSwitchAccount = openSwitchAccount,
                                                )
                                                AppSection.Settings -> SettingsScreen(
                                                    graph,
                                                    signedIn = signedIn,
                                                    onLogin = openLogin,
                                                )
                                                AppSection.Catalogue ->
                                                    if (catalogue != null) catalogue() else ComingSoon(section)
                                                else -> ComingSoon(section)
                                            }
                                        }
                                    }
                                }
                                val browser = layers.lastOrNull().let { it is AppLayer.Login || it is AppLayer.Verify }
                                val bottomBar = !browser && keyboardOverlap() == 0.dp
                                val mini: @Composable (Modifier) -> Unit = { mod ->
                                    DisposableEffect(Unit) { onDispose { miniHeightPx = 0 } }
                                    Column(mod.onSizeChanged { miniHeightPx = it.height }) {
                                        if (!miniPutAway) {
                                            MiniPlayer(
                                                coordinator,
                                                surface = if (needsSurface && !nowPlayingOpen) graph.playerSurface else null,
                                                onExpand = { graph.pip.nowPlayingOpen.value = true },
                                                onPutAway = { graph.pip.miniPutAway.value = true },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                        if (bottomBar) {
                                            ModeBottomBar(
                                                homeSelected = section.mode != null && layers.isEmpty() && modeTab == ModeTab.Home,
                                                historySelected = section.mode != null && layers.isEmpty() && modeTab == ModeTab.History,
                                                onHome = barHome,
                                                onSearch = barSearch,
                                                play = barPlay,
                                                onPlay = { continuePlaying?.invoke() },
                                                onShuffle = shuffleMode,
                                                onHistory = { openModeTab(ModeTab.History) },
                                            )
                                        }
                                    }
                                }
                                // Account and Settings are pages of their own: no player strip, no mode buttons.
                                val miniVisible = !railWindow && section != AppSection.Account && section != AppSection.Settings
                                if (desktopLayoutHole) {
                                    Column(Modifier.fillMaxSize()) {
                                        Column(
                                            Modifier.weight(1f).fillMaxWidth().padding(padding)
                                                .background(DesignColors.Surface),
                                        ) { CompositionLocalProvider(LocalNestedBack provides nestedBack) { screens() } }
                                        if (miniVisible) mini(Modifier.fillMaxWidth())
                                    }
                                } else {
                                    val miniInset = if (miniVisible) with(LocalDensity.current) { miniHeightPx.toDp() } else 0.dp
                                    // A screen reader takes a row painted over by the bar as visible, focusing it without
                                    // scrolling and skipping its ⋮; with one on, the content ends above the bar instead.
                                    val contentEndsAboveMini = rememberTouchExplorationEnabled()
                                    Box(Modifier.fillMaxSize()) {
                                        Column(
                                            Modifier.fillMaxSize().padding(padding)
                                                .padding(bottom = if (contentEndsAboveMini) miniInset else 0.dp),
                                        ) {
                                            CompositionLocalProvider(
                                                LocalMiniPlayerInset provides if (contentEndsAboveMini) 0.dp else miniInset,
                                                LocalNestedBack provides nestedBack,
                                            ) { screens() }
                                        }
                                        if (miniVisible) mini(
                                            Modifier.align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .navigationBarsPadding(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // The rail and the drawer host the content at different tree positions: movable content
                    // carries its remembered state across a switch instead of re-creating it.
                    val latestShellContent by rememberUpdatedState(shellContent)
                    val movableShell = remember { movableContentOf { latestShellContent() } }
                    if (!shellHidden) shellFrame(movableShell)
                }
                UpdateDialog(graph, recheck = updateRecheck)
                UpgradeSnackbar(graph, snackbarHostState)
                if (checkingUpdate) {
                    CheckUpdateDialog(graph) { found ->
                        checkingUpdate = false
                        if (found) updateRecheck++
                    }
                }
            }
            CompositionLocalProvider(
                LocalSnackbar provides showSnackbar,
                LocalScanController provides scanController,
                LocalDownloadLauncher provides downloadLauncher,
                LocalAvailableOffline provides availableOffline,
                LocalAppMode provides graph.modes.ofQueue(queue.queueId),
                LocalOwnLibrary provides ownUi,
                LocalOfflineState provides offline,
                LocalCaptchaResolver provides captchaResolver,
                LocalSignInResolver provides signInResolver,
                *songActions.provided(),
            ) {
                if (nowPlayingOpen) {
                    NowPlayingScreen(
                        graph,
                        coordinator,
                        onClose = {
                            graph.pip.nowPlayingOpen.value = false
                            nowPlayingPeeking = false
                        },
                        onPeek = { nowPlayingPeeking = it > 0.5f },
                        onHome = barHome,
                        onSearch = barSearch,
                        onLogin = {
                            graph.pip.nowPlayingOpen.value = false
                            nowPlayingPeeking = false
                            openLogin()
                        },
                        onOpenChannel = { url, title ->
                            graph.pip.nowPlayingOpen.value = false
                            nowPlayingPeeking = false
                            openItem(
                                io.ymusic.dynamicengine.yt.YtFeedItem(
                                    kind = io.ymusic.dynamicengine.yt.YtFeedItem.KIND_CHANNEL,
                                    id = url,
                                    title = title,
                                    channelId = url,
                                    url = url,
                                ),
                            )
                        },
                    )
                }
                songActions.Dialogs()
                DownloadDialogHost(graph, pendingDownload) { pendingDownload = null }
                QuickDownloadHost(graph, pendingQuickDownload) { pendingQuickDownload = null }
                QuickDownloadHost(graph, pendingFormatDownload?.first, pendingFormatDownload?.second) { pendingFormatDownload = null }
                ownUi?.let { OwnLibraryDialogs(it) }
            }
            // Last, so messages land over everything — the shell, Now Playing — whichever screen is up.
            Box(Modifier.fillMaxSize()) {
                val barLift = if (nowPlayingOpen) 0.dp else with(LocalDensity.current) { miniHeightPx.toDp() }
                val noNetwork = offline == OfflineState.NoNetwork
                // Stays up for as long as the connection is gone; over Now Playing it sits at the top, clear of the controls.
                if (noNetwork) {
                    NetworkNotice(
                        if (nowPlayingOpen) {
                            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
                        } else {
                            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = barLift + 8.dp)
                        },
                    )
                }
                val snackbarLift = barLift + if (noNetwork && !nowPlayingOpen) NetworkNoticeHeight else 0.dp
                SnackbarHost(
                    snackbarHostState,
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = snackbarLift),
                ) { data -> SwipeableSnackbar(data) }
            }
        }
    }
}

/** A snackbar the user can swipe away, either direction. */
@Composable
private fun SwipeableSnackbar(data: SnackbarData) {
    key(data) {
        val swipeState = rememberSwipeToDismissBoxState()
        LaunchedEffect(swipeState.currentValue) {
            if (swipeState.currentValue != SwipeToDismissBoxValue.Settled) data.dismiss()
        }
        SwipeToDismissBox(swipeState, backgroundContent = {}) { Snackbar(data) }
    }
}

private fun savedModeTab(graph: AppGraph, mode: AppMode): ModeTab {
    val saved = graph.settings.flow(if (mode == AppMode.Music) AppSettings.lastYtMusicTab else AppSettings.lastDiscoverTab).value
    return ModeTab.of(mode).firstOrNull { it.key == saved } ?: ModeTab.Home
}

private val NetworkNoticeHeight = 44.dp

@Composable
private fun NetworkNotice(modifier: Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(DesignColors.InkStrong)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.CloudOff, null, Modifier.size(16.dp), tint = DesignColors.Surface)
        Text(stringResource(Res.string.network_unavailable), style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.Surface))
    }
}

@Composable
private fun ComingSoon(section: AppSection) {
    CenteredBox {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(section.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(Res.string.coming_soon, stringResource(section.label)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The part of [WindowInsets.safeDrawing]'s bottom that only the keyboard takes. */
@Composable
private fun keyboardOverlap(): Dp {
    val density = LocalDensity.current
    val withKeyboard = WindowInsets.safeDrawing.getBottom(density)
    val withoutKeyboard = WindowInsets.systemBars.union(WindowInsets.displayCutout).getBottom(density)
    return with(density) { (withKeyboard - withoutKeyboard).coerceAtLeast(0).toDp() }
}
