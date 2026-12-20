package io.ymusic.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.ClosedCaptionOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.mediastore.model.MediaStoreItem
import io.ymusic.player.LoopMode
import io.ymusic.player.PlayableItem
import io.ymusic.player.PlaybackState
import io.ymusic.player.PlaybackStatus
import io.ymusic.player.Player
import io.ymusic.player.Progress
import io.ymusic.player.QueueMore
import io.ymusic.player.QueueState
import io.ymusic.player.VideoQualityOption
import io.ymusic.player.VideoQualityState
import io.ymusic.player.isEnded
import io.ymusic.player.isPlaying
import io.ymusic.settings.AppSettings
import io.ymusic.settings.SettingsStore
import io.ymusic.settings.flow
import io.ymusic.settings.put
import io.ymusic.ui.ownlibrary.OwnListKind
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.a11y_behind_live
import io.ymusic.ui.resources.a11y_downloaded
import io.ymusic.ui.resources.a11y_now_playing
import io.ymusic.ui.resources.a11y_playback_position
import io.ymusic.ui.resources.a11y_x_of_y
import io.ymusic.ui.resources.audio_only
import io.ymusic.ui.resources.badge_live
import io.ymusic.ui.resources.captions_auto_translate
import io.ymusic.ui.resources.captions_off
import io.ymusic.ui.resources.cd_captions
import io.ymusic.ui.resources.cd_close
import io.ymusic.ui.resources.cd_collapse
import io.ymusic.ui.resources.cd_download
import io.ymusic.ui.resources.cd_exit_fullscreen
import io.ymusic.ui.resources.cd_forward10
import io.ymusic.ui.resources.cd_fullscreen
import io.ymusic.ui.resources.cd_hide_queue
import io.ymusic.ui.resources.cd_more
import io.ymusic.ui.resources.cd_next
import io.ymusic.ui.resources.cd_pause
import io.ymusic.ui.resources.cd_play
import io.ymusic.ui.resources.cd_previous
import io.ymusic.ui.resources.cd_repeat_all
import io.ymusic.ui.resources.cd_repeat_off
import io.ymusic.ui.resources.cd_repeat_one
import io.ymusic.ui.resources.cd_rewind10
import io.ymusic.ui.resources.cd_screen_rotation
import io.ymusic.ui.resources.cd_search
import io.ymusic.ui.resources.cd_share
import io.ymusic.ui.resources.cd_show_queue
import io.ymusic.ui.resources.cd_shuffle
import io.ymusic.ui.resources.cd_sleep_timer
import io.ymusic.ui.resources.download_audio_track
import io.ymusic.ui.resources.download_quality
import io.ymusic.ui.resources.error_captcha
import io.ymusic.ui.resources.error_network
import io.ymusic.ui.resources.error_supervised_account
import io.ymusic.ui.resources.ic_sponsor_block
import io.ymusic.ui.resources.media_engine_unavailable
import io.ymusic.ui.resources.menu_add_to_playlist
import io.ymusic.ui.resources.menu_details_comments
import io.ymusic.ui.resources.menu_go_to_album
import io.ymusic.ui.resources.menu_go_to_artist
import io.ymusic.ui.resources.menu_reload_player
import io.ymusic.ui.resources.menu_speed_pitch
import io.ymusic.ui.resources.menu_start_radio
import io.ymusic.ui.resources.own_add_to
import io.ymusic.ui.resources.own_add_to_kids
import io.ymusic.ui.resources.play_again_track_of
import io.ymusic.ui.resources.playback_add_folder_again
import io.ymusic.ui.resources.playback_botguard_failed
import io.ymusic.ui.resources.playback_failed
import io.ymusic.ui.resources.playback_file_missing
import io.ymusic.ui.resources.playback_folder_access_lost
import io.ymusic.ui.resources.playback_retry_later
import io.ymusic.ui.resources.playback_sign_in_required
import io.ymusic.ui.resources.playback_unavailable
import io.ymusic.ui.resources.playback_video_unsupported
import io.ymusic.ui.resources.queue_end
import io.ymusic.ui.resources.queue_load_failed
import io.ymusic.ui.resources.queue_load_more
import io.ymusic.ui.resources.queue_loading_more
import io.ymusic.ui.resources.queue_next
import io.ymusic.ui.resources.remove_from_queue
import io.ymusic.ui.resources.retry
import io.ymusic.ui.resources.rotation_free
import io.ymusic.ui.resources.rotation_lock_landscape
import io.ymusic.ui.resources.rotation_lock_portrait
import io.ymusic.ui.resources.signin_button
import io.ymusic.ui.resources.sound_eq
import io.ymusic.ui.resources.sponsor_block_excluded
import io.ymusic.ui.resources.sponsor_block_included
import io.ymusic.ui.resources.tab_home
import io.ymusic.ui.resources.up_next
import io.ymusic.ui.resources.video_details
import io.ymusic.ui.resources.video_details_like
import io.ymusic.ui.resources.video_quality_auto
import io.ymusic.ui.sponsorblock.SponsorBlockState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import projectcommon.error.Playability
import projectcommon.error.errorCode
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal fun formatMillis(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) {
        "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    } else {
        "$m:${s.toString().padStart(2, '0')}"
    }
}

/** True when list item 0 is taller than the list itself: in a window this short the inline transport never shows whole. */
private fun inlineControlsClipped(listState: LazyListState): Boolean {
    val layoutInfo = listState.layoutInfo
    val item0 = layoutInfo.visibleItemsInfo.find { it.index == 0 } ?: return false
    return item0.size > layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
}

/**
 * The docked mini-player (design/final/library.html `.mini`): tap to expand to Now Playing.
 *
 * [surface] is the shared video container, kept mounted under the cover so playback goes on while Now Playing is
 * closed.
 */
@Composable
fun MiniPlayer(
    coordinator: PlaybackCoordinator,
    surface: (@Composable (Modifier) -> Unit)? = null,
    onExpand: () -> Unit,
    /** A swipe to the left: the strip goes, what plays goes on. */
    onPutAway: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val status by coordinator.player.status.collectAsStateWithLifecycle()
    val progress by coordinator.player.progress.collectAsStateWithLifecycle()
    val queue by coordinator.player.queue.collectAsStateWithLifecycle()
    val item = queue.currentItem ?: return
    val slide = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val putAway by rememberUpdatedState(onPutAway)

    SwipeDownDismissBox(
        onDismiss = {
            coordinator.player.stop()
            coordinator.player.clearQueue()
        },
        modifier = modifier.fillMaxWidth(),
        commitFractionOfHeight = 1f / 3f,
        restingShadow = true,
        enabled = platformUsesTouch && !desktopLayoutHole,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (platformUsesTouch && !desktopLayoutHole) {
                        Modifier.pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    scope.launch { slide.snapTo((slide.value + amount).coerceAtMost(0f)) }
                                },
                                onDragEnd = {
                                    scope.launch {
                                        if (slide.value < -size.width / 4f) {
                                            slide.animateTo(-size.width.toFloat())
                                            putAway()
                                        } else {
                                            slide.animateTo(0f)
                                        }
                                    }
                                },
                                onDragCancel = { scope.launch { slide.animateTo(0f) } },
                            )
                        }
                    } else {
                        Modifier
                    },
                )
                .graphicsLayer { translationX = slide.value }
                .then(if (desktopLayoutHole) Modifier else Modifier.background(DesignColors.SurfaceElevated))
                .clickable(onClick = onExpand),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniArtTile(coordinator, item, surface, onExpand, Modifier.size(64.dp), coverOnly = true)
            Column(
                Modifier.weight(1f)
                    .background(DesignColors.SurfaceElevated),
            ) {
                MiniProgress({ progress }, Modifier.fillMaxWidth().height(2.dp))
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.displayTitle,
                            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.Ink),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        artistText(item, status)?.let {
                            Text(
                                it,
                                style = TextStyle(fontSize = 12.sp, color = DesignColors.InkSecondary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        onClick = { coordinator.player.togglePlay() },
                        modifier = Modifier.a11yActionLabel(
                            stringResource(if (status.showsPause()) Res.string.cd_pause else Res.string.cd_play),
                        ),
                    ) {
                        Icon(
                            if (status.showsPause()) Icons.Default.Pause else Icons.Default.PlayArrow,
                            null,
                            tint = DesignColors.InkMuted,
                        )
                    }
                    IconButton(
                        onClick = { coordinator.player.skipNext() },
                        modifier = Modifier.a11yActionLabel(stringResource(Res.string.cd_next)),
                    ) {
                        Icon(Icons.Default.SkipNext, null, tint = DesignColors.InkMuted)
                    }
                }
            }
        }
    }
}

/** The mini player's picture: the shared video [surface] while one is passed, else the cover. */
@Composable
internal fun MiniArtTile(
    coordinator: PlaybackCoordinator,
    item: PlayableItem,
    surface: (@Composable (Modifier) -> Unit)?,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    /** Shows the cover over the [surface], which stays mounted so playback keeps going. */
    coverOnly: Boolean = false,
) {
    val status by coordinator.player.status.collectAsStateWithLifecycle()
    Box(
        modifier.then(if (desktopLayoutHole) Modifier else Modifier.background(Color.Black)),
        contentAlignment = Alignment.Center,
    ) {
        val audioOnly = showsAudioOnly(coordinator.player)
        if (surface != null) {
            VideoHole(coordinator.player, surface, Modifier.fillMaxSize())
        }
        if (coverOnly || audioOnly || surface == null) {
            AudioOnlyCover(item.displayThumbnailUrl, Modifier.fillMaxSize())
        }
        BufferingIndicator(status, size = 22.dp, strokeWidth = 2.dp)
        Box(
            Modifier.matchParentSize()
                .focusProperties { canFocus = false }
                .a11ySilent()
                .clickable(onClick = onExpand),
        )
    }
}

@Composable
internal fun MiniProgress(progress: () -> Progress, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = {
            val current = progress()
            if (current.durationMs > 0) current.positionMs.toFloat() / current.durationMs else 0f
        },
        modifier = modifier.a11ySilent(),
        color = DesignColors.Accent,
        trackColor = Color.Transparent,
        strokeCap = StrokeCap.Butt,
        drawStopIndicator = {},
        gapSize = 0.dp,
    )
}

private val LocalOpenChannel = staticCompositionLocalOf<(url: String, title: String) -> Unit> { { _, _ -> } }

private val LocalOpenLogin = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
fun NowPlayingScreen(
    graph: AppGraph,
    coordinator: PlaybackCoordinator,
    onClose: () -> Unit,
    onPeek: (Float) -> Unit = {},
    onOpenChannel: (url: String, title: String) -> Unit = { _, _ -> },
    onLogin: () -> Unit = {},
    onHome: () -> Unit = {},
    onSearch: () -> Unit = {},
) {
    val queue by coordinator.player.queue.collectAsStateWithLifecycle()
    val shorts = graph.modes.isUntracked(queue.queueId)
    val videoId = (queue.currentItem as? PlayableItem.YtMedia)?.videoId
    val scope = rememberCoroutineScope()
    val videoDetails = remember(graph, videoId) {
        videoId?.let { VideoDetailsState(graph, scope, it, graph.logger) }
    }
    LaunchedEffect(videoDetails) { videoDetails?.load(includeComments = false) }
    // A TV, or a play request that asks for it, opens straight into the full-screen video.
    var fullscreen by rememberSaveable { mutableStateOf(graph.pip.fullscreenRequested.value) }
    val fullscreenRequested by graph.pip.fullscreenRequested.collectAsStateWithLifecycle()
    LaunchedEffect(fullscreenRequested) {
        if (!fullscreenRequested) return@LaunchedEffect
        fullscreen = true
        graph.pip.fullscreenRequested.value = false
    }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    // Leaving a Short ends it, as leaving the viewer does in the apps Shorts come from.
    val leaveFullscreen = {
        if (shorts) {
            coordinator.player.pause()
            onClose()
        } else {
            fullscreen = false
        }
    }
    PlatformBackHandler(queueOpen || fullscreen) {
        if (queueOpen) queueOpen = false else leaveFullscreen()
    }
    if (fullscreen) SyncImmersiveSystemBars(immersive = true)
    DisposableEffect(fullscreen) {
        graph.pip.videoFullscreen.value = fullscreen
        onDispose {
            graph.pip.videoFullscreen.value = false
        }
    }
    val status by coordinator.player.status.collectAsStateWithLifecycle()
    val showsPause = status.showsPause()
    val audioOnly = showsAudioOnly(coordinator.player)
    KeepScreenOn(status.state.isPlaying() && !status.state.isEnded() && !audioOnly)
    val armed = VideoOverlayNative.armed
    val overlayVisible = VideoOverlayNative.visible
    val showGen = VideoOverlayNative.showGen
    val scrubbing = VideoOverlayNative.scrubbing
    val menusOpen = VideoOverlayNative.menusOpen
    val inlinePlaying = (status.state as? PlaybackState.Prepared)?.let { it.playWhenReady && !it.buffering && !it.ended } == true
    val canAutoHide = fullscreen || inlinePlaying
    LaunchedEffect(showsPause, armed, overlayVisible, showGen, scrubbing, menusOpen, canAutoHide) {
        if (armed && overlayVisible && showsPause && canAutoHide && !scrubbing && menusOpen == 0) {
            delay(OVERLAY_HIDE_DELAY_MS)
            VideoOverlayNative.visible = false
        }
    }
    DisposableEffect(Unit) {
        onDispose { VideoOverlayNative.armed = false }
    }
    CompositionLocalProvider(
        LocalOpenChannel provides onOpenChannel,
        LocalOpenLogin provides onLogin,
        LocalNowPlayingDetails provides videoDetails,
        LocalPlayerNavigation provides PlayerNavigation(onHome, onSearch),
    ) {
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && (queueOpen || fullscreen)) {
                if (queueOpen) queueOpen = false else leaveFullscreen()
                true
            } else {
                if (event.type == KeyEventType.KeyDown && VideoOverlayNative.armed) VideoOverlayNative.show()
                false
            }
        }) {
            // Without touch (TV remote, keyboard) focus must not fall out of Now Playing.
            val shell = @Composable {
                if (queueOpen) {
                    YMusicTheme(PlayerControlColors) {
                        CompositionLocalProvider(LocalActionIndication provides false) {
                            SwipeDownDismissBox(onDismiss = { queueOpen = false }, modifier = Modifier.fillMaxSize(), enabled = platformUsesTouch) {
                                QueuePanel(coordinator, onClose = { queueOpen = false })
                            }
                        }
                    }
                } else {
                    SwipeDownDismissBox(
                        onDismiss = onClose,
                        onSwipeUp = if (fullscreen) null else { { queueOpen = true } },
                        modifier = Modifier.fillMaxSize(),
                        onPeek = onPeek,
                        enabled = !desktopLayoutHole && !fullscreen,
                    ) {
                        ArtworkTheme(queue.currentItem?.displayThumbnailUrl, paintBackground = !fullscreen, nativeVideoCutout = desktopLayoutHole) {
                            CompositionLocalProvider(LocalDesignColors provides if (fullscreen) DesignColors else PlayerControlColors, LocalActionIndication provides !fullscreen) {
                                BoxWithConstraints(Modifier.fillMaxSize()) {
                                    when {
                                        fullscreen -> VideoOnlyNowPlaying(
                                            graph,
                                            coordinator,
                                            fullscreen = true,
                                            onToggleFullscreen = { fullscreen = false },
                                            onShowQueue = null,
                                            onClose = null,
                                            shorts = shorts,
                                        )
                                        maxWidth >= 600.dp && maxWidth > maxHeight -> LandscapeNowPlaying(graph, coordinator, onQueue = { queueOpen = true }, onFullscreen = { fullscreen = true })
                                        else -> PortraitNowPlaying(graph, coordinator, onQueue = { queueOpen = true }, onFullscreen = { fullscreen = true })
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (platformUsesTouch) shell() else FocusCatcher { shell() }
        }
    }
}

private val PlayerControlColors = DarkDesignColors.copy(
    Accent = DefaultAccent,
    InkStrong = Color(0xFFF5F5F5),
    Ink = Color(0xFFEDEDED),
    InkMuted = Color(0xFFEDEDED),
    InkSoft = Color(0xFFEDEDED),
    InkSecondary = Color(0xFFD0D0D0),
    OutlineSoft = Color.White.copy(alpha = 0.24f),
)

private val LocalNowPlayingDetails = staticCompositionLocalOf<VideoDetailsState?> { null }

/** Where Now Playing's bottom bar leads out of the player. */
private class PlayerNavigation(val home: () -> Unit, val search: () -> Unit)

private val LocalPlayerNavigation = staticCompositionLocalOf { PlayerNavigation({}, {}) }

/**
 * True once the picture on the shared surface belongs to [current]: it was seen playing here. Until then
 * the surface holds nothing, or the last frame of the item before, in the new item's shape.
 */
@Composable
private fun rememberPictureReady(player: Player, current: PlayableItem?, audioOnly: Boolean): Boolean {
    val status by player.status.collectAsState()
    val progress by player.progress.collectAsState()
    val openedOn = remember { current }
    // An item that became current while this was on screen still reports the old one's position for a moment.
    var fresh by remember(current, audioOnly) { mutableStateOf(current == openedOn) }
    LaunchedEffect(current, audioOnly) {
        delay(STALE_PICTURE_MS)
        fresh = true
    }
    if (!fresh && (progress.positionMs == 0L || status.isBufferingOrLoading())) SideEffect { fresh = true }
    val prepared = status.state as? PlaybackState.Prepared
    val playing = fresh && !audioOnly && prepared != null && prepared.playWhenReady && !prepared.buffering && progress.positionMs > 0
    var ready by remember(current, audioOnly) { mutableStateOf(playing) }
    if (playing && !ready) SideEffect { ready = true }
    return ready || playing
}

private const val STALE_PICTURE_MS = 4_000L

/** The item's own image over the surface, whole and undistorted, while its picture is not there yet. */
@Composable
private fun PictureCover(url: String?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Color.Black)) { ArtImage(url, RectangleShape, fit = true) }
}

/** Shorts move as their own apps do: swipe up for the next one, down for the one before. */
private fun Modifier.shortsSwipe(player: Player): Modifier = pointerInput(player) {
    val threshold = 72.dp.toPx()
    var dragged = 0f
    detectVerticalDragGestures(
        onDragStart = { dragged = 0f },
        onDragEnd = {
            if (dragged <= -threshold) player.skipNext() else if (dragged >= threshold) player.skipPrev()
        },
        onVerticalDrag = { change, amount ->
            change.consume()
            dragged += amount
        },
    )
}

/** The current item's heart and Kids buttons: the Liked and Kids lists of the mode it plays in. Taking it out asks first. */
@Composable
private fun NowPlayingRating(coordinator: PlaybackCoordinator) {
    val own = LocalOwnLibrary.current ?: return
    val queue = coordinator.player.queue.collectAsStateWithLifecycle().value
    val mode = coordinator.graph.modes.ofQueue(queue.queueId)
    val item = coordinator.downloadable(queue.currentItem) ?: return
    val liked = own.store.likedIds(mode).collectAsStateWithLifecycle().value.contains(item.id)
    val inKids = own.store.kidsIds(mode).collectAsStateWithLifecycle().value.contains(item.id)
    ToggleActionIcon(
        Icons.Outlined.ChildCare,
        stringResource(Res.string.own_add_to_kids),
        checked = inKids,
        tint = if (inKids) DesignColors.Accent else DesignColors.InkSoft,
        hitSize = 48.dp,
        onCheckedChange = { own.toggleKids(mode, item, confirmRemoval = true) },
    )
    ToggleActionIcon(
        if (liked) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
        stringResource(Res.string.video_details_like),
        checked = liked,
        tint = if (liked) DesignColors.Accent else DesignColors.InkSoft,
        hitSize = 48.dp,
        onCheckedChange = { own.toggleLiked(mode, item, confirmRemoval = true) },
    )
}

/**
 * Without touch, focus must never fall out of Now Playing: when the focused control goes away (Full screen swaps the
 * layout, auto-hidden controls leave composition), a catcher takes focus so keys cannot reach anything else composed.
 * It can take focus only while armed, so it is never a D-pad target otherwise; any key on it brings the controls back
 * and moves focus to the first one, or to the seek bar for Left/Right.
 */
/** The overlay control a [FocusCatcher] hands focus to: play/pause. */
private val LocalOverlayEntryFocus = staticCompositionLocalOf<FocusRequester?> { null }

/** The video overlay's seek bar, where a [FocusCatcher] sends Left/Right. */
private val LocalOverlaySeekFocus = staticCompositionLocalOf<FocusRequester?> { null }

@Composable
private fun FocusCatcher(content: @Composable () -> Unit) {
    val catcher = remember { FocusRequester() }
    val entry = remember { FocusRequester() }
    val seekBar = remember { FocusRequester() }
    var enterSeekBar by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var armed by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    var rootHasFocus by remember { mutableStateOf(false) }
    var enterControls by remember { mutableStateOf(0) }
    LaunchedEffect(enterControls) {
        if (enterControls == 0) return@LaunchedEffect
        // The controls compose a frame or two after show(); hand focus over once play/pause exists.
        repeat(ENTRY_FOCUS_FRAMES) {
            withFrameNanos { }
            if (enterSeekBar && seekBar.requestFocus(FocusDirection.Enter)) return@LaunchedEffect
            if (entry.requestFocus(FocusDirection.Enter)) return@LaunchedEffect
        }
    }
    Box(
        Modifier.fillMaxSize()
            .onFocusChanged { state ->
                rootHasFocus = state.hasFocus
                if (state.hasFocus) return@onFocusChanged
                // A frame later, in case focus was only moving between controls.
                scope.launch {
                    withFrameNanos { }
                    if (rootHasFocus) return@launch
                    armed = true
                    withFrameNanos { }
                    catcher.requestFocus(FocusDirection.Enter)
                }
            }
            .focusGroup(),
    ) {
        Box(
            Modifier.size(1.dp)
                .focusProperties { canFocus = armed }
                .focusRequester(catcher)
                .onFocusChanged { state ->
                    if (state.isFocused) {
                        held = true
                    } else if (held) {
                        held = false
                        armed = false
                    }
                }
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        VideoOverlayNative.show()
                        enterSeekBar = event.key == Key.DirectionLeft || event.key == Key.DirectionRight
                        enterControls++
                    }
                    true
                }
                .focusable(),
        )
        CompositionLocalProvider(LocalOverlayEntryFocus provides entry, LocalOverlaySeekFocus provides seekBar) { content() }
    }
}

private const val ENTRY_FOCUS_FRAMES = 10

/** The item's artist, or for a YouTube video queued without one, the channel its player response names. */
internal fun artistText(current: PlayableItem?, status: PlaybackStatus): String? =
    current?.displaySubtitle ?: currentDetails(current as? PlayableItem.YtMedia, status)?.channelTitle

private fun currentDetails(video: PlayableItem.YtMedia?, status: PlaybackStatus) =
    status.details?.takeIf { video != null && it.videoId == video.videoId }

/** The current item's artist line. A YouTube video's opens its channel — from the queue item, or
 *  once the player response names it. */
@Composable
private fun ArtistLine(current: PlayableItem?, status: PlaybackStatus, style: TextStyle, modifier: Modifier, maxLines: Int = 1, minLines: Int = 1) {
    val text = artistText(current, status).orEmpty()
    val video = current as? PlayableItem.YtMedia
    val url = video?.channelUrl ?: currentDetails(video, status)?.channelUrl
    val openChannel = LocalOpenChannel.current
    Text(
        text,
        style = style,
        maxLines = maxLines,
        minLines = minLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.then(if (url != null) Modifier.clickable { openChannel(url, text) } else Modifier),
    )
}

/**
 * The video alone, edge to edge, with the auto-hiding overlay: landscape with the queue hidden, and full screen in
 * portrait. [onShowQueue] null leaves out the queue toggle, [onClose] null the close button.
 */
@Composable
private fun VideoOnlyNowPlaying(
    graph: AppGraph,
    coordinator: PlaybackCoordinator,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onShowQueue: (() -> Unit)?,
    onClose: (() -> Unit)?,
    shorts: Boolean = false,
) {
    val player = coordinator.player
    val status by player.status.collectAsStateWithLifecycle()
    val progress by player.progress.collectAsStateWithLifecycle()
    val queue by player.queue.collectAsStateWithLifecycle()
    val current = queue.currentItem
    val audioOnly = showsAudioOnly(player)
    val pictureReady = rememberPictureReady(player, current, audioOnly)
    if (shorts) {
        DisposableEffect(Unit) {
            val before = graph.videoRotation.value
            graph.videoRotation.value = VideoRotation.Portrait
            onDispose { graph.videoRotation.value = before }
        }
    }

    SideEffect { VideoOverlayNative.armed = true }
    LaunchedEffect(Unit) { VideoOverlayNative.show() }
    val rotation by graph.videoRotation
    var controlsStrip by remember { mutableStateOf<Dp?>(null) }
    // Out here: the overlay leaves composition while hidden, and a reload on every show pops the button in late.
    val sponsorBlock = rememberSponsorBlockState(coordinator)
    Box(Modifier.fillMaxSize().then(if (shorts) Modifier.shortsSwipe(player) else Modifier)) {
        PlayerSurfaceHole(
            player,
            graph.playerSurface,
            current?.displayThumbnailUrl,
            Modifier.fillMaxSize(),
            settings = graph.settings,
        )
        if (!audioOnly && !pictureReady) PictureCover(current?.displayThumbnailUrl)
        VideoOverlayHost(
            Modifier.fillMaxSize().then(if (fullscreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.navigationBars)),
        ) {
            BufferingIndicator(status)
            AutoHidingOverlay {
                VideoOnlyControls(
                    coordinator, status, { progress }, current,
                    sponsorBlock = sponsorBlock,
                    fullscreen = fullscreen,
                    shorts = shorts,
                    rotation = rotation,
                    onSelectRotation = if (fullscreen && rotationLockSupported && !shorts) {
                        { graph.videoRotation.value = it }
                    } else {
                        null
                    },
                    onToggleFullscreen = onToggleFullscreen,
                    onShowQueue = onShowQueue,
                    onClose = onClose,
                    onStripHeight = { controlsStrip = it },
                )
            }
            status.error?.let { PlaybackErrorText(graph, it, VideoOverlayNative.showing, controlsStrip) }
            PlayerCaptionOverlay(graph, graph.player, VideoOverlayNative.showing, controlsStrip = controlsStrip)
        }
    }
}

@Composable
private fun PortraitNowPlaying(
    graph: AppGraph,
    coordinator: PlaybackCoordinator,
    onQueue: () -> Unit,
    onFullscreen: () -> Unit,
) {
    val player = coordinator.player
    val audioOnly = showsAudioOnly(player)
    val status by player.status.collectAsState()
    val progress by player.progress.collectAsState()
    SideEffect { VideoOverlayNative.armed = !audioOnly }
    OverPlayerFooter(coordinator, onQueue) { page ->
        BoxWithConstraints(page.padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.TopCenter) {
            val fontScale = LocalDensity.current.fontScale
            val controlReserve = 194.dp + (130f * fontScale).dp
            val artHeight = (maxHeight - controlReserve).coerceAtLeast(0.dp)
            val contentWidth = minOf(maxWidth, 520.dp)
            val artWidth = minOf(contentWidth, artHeight)
            Column(Modifier.width(contentWidth).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                PlayerArtwork(graph, coordinator, onFullscreen, Modifier.width(artWidth))
                PlayerTrackInfo(coordinator)
                Spacer(Modifier.weight(1f))
                SeekBar(player, progress)
                TransportRow(coordinator, status.showsPause(), playBackground = if (status.showsPause()) DesignColors.Accent else DesignColors.InkStrong, playForeground = Color.Black, playSize = 76.dp, simple = true)
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** A Now Playing page over its bottom bar, which runs edge to edge as the mode's own bar does. */
@Composable
private fun OverPlayerFooter(coordinator: PlaybackCoordinator, onQueue: () -> Unit, page: @Composable (Modifier) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        page(Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)))
        PlayerFooter(coordinator, onQueue)
    }
}

/** A bottom bar of Now Playing: a line above, its own ground, five places. */
@Composable
private fun PlayerBar(content: @Composable RowScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(DesignColors.Surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
    ) {
        HorizontalDivider(color = DesignColors.Divider)
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/**
 * Now Playing's bottom bar: out to the mode's Home or its search, the queue, the equalizer in YT Music or
 * the video's details and comments in YouTube (greyed out for an item that has none), and Cast.
 */
@Composable
private fun PlayerFooter(coordinator: PlaybackCoordinator, onQueue: () -> Unit) {
    val navigation = LocalPlayerNavigation.current
    val mode by coordinator.graph.modes.current.collectAsStateWithLifecycle()
    val queue by coordinator.player.queue.collectAsStateWithLifecycle()
    val videoId = (queue.currentItem as? PlayableItem.YtMedia)?.videoId
    PlayerBar {
        ActionIcon(Icons.Outlined.Home, stringResource(Res.string.tab_home), hitSize = 48.dp, tint = DesignColors.Ink, onClick = navigation.home)
        ActionIcon(Icons.Outlined.Search, stringResource(Res.string.cd_search), hitSize = 48.dp, tint = DesignColors.Ink, onClick = navigation.search)
        ActionIcon(Icons.AutoMirrored.Outlined.QueueMusic, stringResource(Res.string.up_next), hitSize = 48.dp, tint = DesignColors.Ink, onClick = onQueue)
        if (mode == AppMode.Video) {
            var detailsOpen by remember(videoId) { mutableStateOf(false) }
            ActionIcon(
                Icons.Outlined.Info,
                stringResource(Res.string.video_details),
                hitSize = 48.dp,
                enabled = videoId != null,
                tint = if (videoId != null) DesignColors.Ink else DesignColors.Ink.copy(alpha = 0.3f),
                onClick = { detailsOpen = true },
            )
            if (detailsOpen && videoId != null) {
                val openChannel = LocalOpenChannel.current
                VideoDetailsDialog(
                    coordinator.graph,
                    videoId,
                    onOpenChannel = { url, title -> detailsOpen = false; openChannel(url, title) },
                    onDismiss = { detailsOpen = false },
                    sharedState = LocalNowPlayingDetails.current,
                )
            }
        } else {
            EqualizerAction(coordinator, DesignColors.Ink, 24.dp, 48.dp)
        }
        coordinator.graph.castButton?.invoke(Modifier.size(48.dp))
    }
}

/** The queue's bottom bar: out to the mode's Home or its search, back to the player, repeat, and a fresh shuffle on every tap. */
@Composable
private fun QueueFooter(coordinator: PlaybackCoordinator, onPlayer: () -> Unit) {
    val player = coordinator.player
    val navigation = LocalPlayerNavigation.current
    val queue by player.queue.collectAsState()
    val status by player.status.collectAsState()
    PlayerBar {
        ActionIcon(Icons.Outlined.Home, stringResource(Res.string.tab_home), hitSize = 48.dp, tint = DesignColors.Ink, onClick = navigation.home)
        ActionIcon(Icons.Outlined.Search, stringResource(Res.string.cd_search), hitSize = 48.dp, tint = DesignColors.Ink, onClick = navigation.search)
        BarPlayButton(
            when {
                status.showsPause() -> BarPlayState.Playing
                queue.currentItem != null -> BarPlayState.Waiting
                else -> BarPlayState.Nothing
            },
            onClick = {
                if (!status.showsPause()) player.play()
                onPlayer()
            },
        )
        RepeatButton(player)
        ActionIcon(
            Icons.Default.Shuffle,
            stringResource(Res.string.cd_shuffle),
            hitSize = 48.dp,
            tint = if (queue.shuffle) DesignColors.Accent else DesignColors.InkSoft,
            onClick = {
                player.setShuffle(false)
                player.setShuffle(true)
            },
        )
    }
}

@Composable
private fun QueuePanel(coordinator: PlaybackCoordinator, onClose: () -> Unit) {
    val player = coordinator.player
    val queue by player.queue.collectAsState()
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = queue.currentIndex.coerceAtLeast(0))
    val dragState = rememberReorderDragState(listState, indexOffset = 0) { from, to -> player.move(from, to) }
    val locateCurrent = rememberLocateCurrent(listState, queue.currentIndex, indexOffset = 0)
    FollowCurrentQueueItem(listState, queue.currentIndex, indexOffset = 0)
    SideEffect { VideoOverlayNative.armed = false }
    // Loading more keeps keyboard and screen-reader focus in place.
    val queueMoreFocus = remember { LoadMoreFocus() }
    QueueMoreSettle(queueMoreFocus, queue)
    Column(Modifier.fillMaxSize().background(DesignColors.Surface)) {
        Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            QueueHeader(queue.currentIndex, queue.displayTotal, locateCurrent, onClose, coordinator.graph.castButton)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).listKeyboardNavigation(),
            overscrollEffect = null,
        ) {
            itemsIndexed(queue.items) { index, item -> QueueRow(coordinator, index, item, index == queue.currentIndex, dragState, large = true, modifier = queueMoreFocus.item(index)) }
            queue.more?.let { more -> item { QueueMoreRow(player, more, queue.items.size, queueMoreFocus) } }
        }
        QueueFooter(coordinator, onPlayer = onClose)
    }
}

@Composable
private fun PlayerTrackInfo(coordinator: PlaybackCoordinator, modifier: Modifier = Modifier) {
    val player = coordinator.player
    val queue by player.queue.collectAsState()
    val status by player.status.collectAsState()
    Row(
        modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val metadataHeight = with(LocalDensity.current) { 98.sp.toDp() } + 6.dp
        Column(Modifier.weight(1f).heightIn(min = metadataHeight)) {
            Text(queue.currentItem?.displayTitle.orEmpty(), style = TextStyle(fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, color = DesignColors.InkStrong), maxLines = 2, overflow = TextOverflow.Ellipsis)
            ArtistLine(queue.currentItem, status, TextStyle(fontSize = 15.sp, lineHeight = 20.sp, color = DesignColors.InkSecondary), Modifier.padding(top = 6.dp), maxLines = 2)
        }
        CompositionLocalProvider(LocalActionGlyphOffset provides 6.dp) { NowPlayingRating(coordinator) }
        PlayerMoreMenu(coordinator, iconOffset = (-6).dp)
    }
}

@Composable
private fun PlayerArtwork(graph: AppGraph, coordinator: PlaybackCoordinator, onFullscreen: () -> Unit, modifier: Modifier = Modifier) {
    val player = coordinator.player
    val queue by player.queue.collectAsState()
    val status by player.status.collectAsState()
    val audioOnly = showsAudioOnly(player)
    val progress by player.progress.collectAsState()
    val current = queue.currentItem
    LaunchedEffect(current, audioOnly) { if (!audioOnly) VideoOverlayNative.show() }
    val pictureReady = rememberPictureReady(player, current, audioOnly)
    val cutout = LocalArtworkCutout.current
    DisposableEffect(cutout) { onDispose { cutout?.invoke(null) } }
    Box(modifier.aspectRatio(1f).onGloballyPositioned { cutout?.invoke(it.boundsInWindow()) }.clip(RoundedCornerShape(22.dp))) {
        PlayerSurfaceHole(player, graph.playerSurface, current?.displayThumbnailUrl, Modifier.fillMaxSize(), wave = false, settings = graph.settings)
        if (!audioOnly && !pictureReady) PictureCover(current?.displayThumbnailUrl)
        VideoOverlayHost(Modifier.fillMaxSize()) {
            if (audioOnly) BufferingIndicator(status)
            PlayerCaptionOverlay(graph, player, !audioOnly && VideoOverlayNative.showing)
            if (!audioOnly) {
                AutoHidingOverlay {
                    Row(Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(16.dp))) {
                        if (rotationLockSupported) ActionIcon(Icons.Default.ScreenRotation, stringResource(Res.string.cd_screen_rotation), hitSize = 48.dp, tint = Color.White, onClick = { graph.videoRotation.value = VideoRotation.Free; onFullscreen() })
                        ActionIcon(Icons.Default.Fullscreen, stringResource(Res.string.cd_fullscreen), hitSize = 48.dp, tint = Color.White, onClick = onFullscreen)
                    }
                }
                if (status.isBufferingOrLoading()) {
                    Box(Modifier.align(Alignment.Center).size(72.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.fillMaxSize(), color = Color.White, strokeWidth = 3.dp)
                        ActionIcon(if (status.showsPause()) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (status.showsPause()) Res.string.cd_pause else Res.string.cd_play), hitSize = 58.dp, iconSize = 32.dp, tint = Color.White, onClick = player::togglePlay)
                    }
                }
            }
            status.error?.let { PlaybackErrorText(graph, it, true) }
        }
    }
}

@Composable
private fun LandscapeNowPlaying(
    graph: AppGraph,
    coordinator: PlaybackCoordinator,
    onQueue: () -> Unit,
    onFullscreen: () -> Unit,
) {
    val player = coordinator.player
    val status by player.status.collectAsState()
    val progress by player.progress.collectAsState()
    val audioOnly = showsAudioOnly(player)
    SideEffect { VideoOverlayNative.armed = !audioOnly }
    OverPlayerFooter(coordinator, onQueue) { page ->
        Row(page.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                PlayerArtwork(graph, coordinator, onFullscreen, Modifier.width(minOf(maxWidth, maxHeight)))
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                PlayerTrackInfo(coordinator)
                SeekBar(player, progress)
                TransportRow(coordinator, status.showsPause(), playBackground = if (status.showsPause()) DesignColors.Accent else DesignColors.InkStrong, playForeground = Color.Black, playSize = 72.dp, simple = true)
            }
        }
    }
}

@Composable
private fun FollowCurrentQueueItem(listState: LazyListState, currentIndex: Int, indexOffset: Int) {
    var lastUserScroll by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    var following by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling && !following) lastUserScroll = TimeSource.Monotonic.markNow()
        }
    }
    var previous by remember { mutableIntStateOf(-1) }
    LaunchedEffect(currentIndex) {
        val before = previous
        previous = currentIndex
        if (currentIndex < 0 || before < 0 || before == currentIndex) return@LaunchedEffect
        if ((lastUserScroll?.elapsedNow() ?: Duration.INFINITE) < 5.seconds) return@LaunchedEffect
        if (listState.firstVisibleItemIndex < indexOffset) return@LaunchedEffect
        val target = currentIndex + indexOffset
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) return@LaunchedEffect
        val first = visible.first().index
        val last = visible.last().index
        if (target >= last || target < first || target >= (first + last) / 2 + 3) {
            following = true
            try {
                listState.animateScrollToItem(maxOf(target - (last - first) / 2, indexOffset))
            } finally {
                following = false
            }
        }
    }
}

/**
 * Scrolls the playing row (list index [indexOffset] + [currentIndex]) to the middle of [listState];
 * null while any part of that row is on screen.
 */
@Composable
private fun rememberLocateCurrent(listState: LazyListState, currentIndex: Int, indexOffset: Int): (() -> Unit)? {
    val target = indexOffset + currentIndex
    val onScreen by remember(listState, target) {
        derivedStateOf { currentIndex < 0 || listState.layoutInfo.visibleItemsInfo.any { it.index == target } }
    }
    val scope = rememberCoroutineScope()
    if (onScreen) return null
    return {
        scope.launch {
            val rows = listState.layoutInfo.visibleItemsInfo.size
            listState.animateScrollToItem(maxOf(target - rows / 2, 0))
        }
    }
}

private val QueuePaneMinWidth = 320.dp

/** Below this the queue pane would out-size the video, as on a phone's split-screen half, so video and
 *  queue stack. A full-screen 360×640dp phone in landscape still fits side by side. */
private val SideBySideMinWidth = QueuePaneMinWidth * 2

/** Most of a wider-than-tall window's height the stacked video may take, so the list below stays usable. */
private const val WideStackedVideoShare = 0.6f

/**
 * Hosts video-overlay [content] with player-style auto-hide: it fades out after a few seconds of
 * playback, and a tap/click on the video toggles it. Dragging the seek bar or keyboard focus inside
 * holds it visible. While paused nothing auto-hides.
 */
@Composable
private fun BoxScope.AutoHidingOverlay(
    content: @Composable BoxScope.() -> Unit,
) {
    val armed = VideoOverlayNative.armed
    val visible = VideoOverlayNative.visible
    val show = armed && visible
    if (armed) {
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    detectTapGestures { VideoOverlayNative.poke() }
                },
        )
    }
    // Focus inside does not hold the controls: every key restarts the hide timer, and once they hide the
    // FocusCatcher keeps focus in Now Playing until the next key brings them back.
    if (show) {
        Box(Modifier.fillMaxSize(), content = content)
    }
}

private const val OVERLAY_HIDE_DELAY_MS = 3_000L

private fun PlaybackStatus.isBufferingOrLoading(): Boolean = when (val s = state) {
    is PlaybackState.Prepared -> s.buffering
    is PlaybackState.Uninitialized -> s.isInitializing
    PlaybackState.Idle -> playWhenReady
    is PlaybackState.Error -> false
}

/** Stays on the video while overlay chrome auto-hides; transport play/pause stays tappable. */
@Composable
private fun BoxScope.BufferingIndicator(
    status: PlaybackStatus,
    size: Dp = 72.dp,
    strokeWidth: Dp = 3.dp,
) {
    if (!status.isBufferingOrLoading()) return
    CircularProgressIndicator(
        Modifier.align(Alignment.Center).size(size),
        color = Color.White,
        strokeWidth = strokeWidth,
    )
}

/**
 * The controls drawn over the video: landscape beside the queue, portrait once the inline controls scroll away or
 * can't fit. [onHideQueue] adds the queue toggle, shown on.
 */
@Composable
private fun BoxScope.VideoOverlayControls(
    coordinator: PlaybackCoordinator,
    status: PlaybackStatus,
    progress: () -> Progress,
    current: PlayableItem?,
    onToggleFullscreen: () -> Unit,
    fullscreen: Boolean = false,
    onHideQueue: (() -> Unit)? = null,
) {
    val player = coordinator.player
    val scale = LocalVideoOverlayScale.current
    val iconSize = 24.dp * scale
    val hitSize = 40.dp * scale
    VideoOverlayChrome(coordinator, status, current, isFullscreen = fullscreen)

    var scrubMs by remember { mutableStateOf<Long?>(null) }
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 11.dp * scale, end = 11.dp * scale, bottom = 8.dp * scale),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DesignSpacing.Space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OverlayTimeLabel(player, progress, { scrubMs })
            Box(Modifier.weight(1f))
            CaptionToggle(player, coordinator.graph.settings, offTint = OverlayInk, iconSize = iconSize, hitSize = hitSize)
            if (onHideQueue != null) QueueToggle(shown = true, iconSize, hitSize, onHideQueue)
            FullscreenToggle(fullscreen, iconSize, hitSize, onToggleFullscreen)
        }
        OverlaySeekSlider(player, progress, onScrubMs = { scrubMs = it })
    }
}

/**
 * The video-only controls: the shared chrome over three bottom rows — time with the picture controls, the
 * full-width seek bar, then the player actions, scrolling sideways when a narrow screen can't fit them.
 * [onStripHeight] reports how far the rows reach up from the bottom edge, for captions and errors.
 */
@Composable
private fun BoxScope.VideoOnlyControls(
    coordinator: PlaybackCoordinator,
    status: PlaybackStatus,
    progress: () -> Progress,
    current: PlayableItem?,
    sponsorBlock: SponsorBlockState,
    fullscreen: Boolean,
    shorts: Boolean,
    rotation: VideoRotation,
    onSelectRotation: ((VideoRotation) -> Unit)?,
    onToggleFullscreen: () -> Unit,
    onShowQueue: (() -> Unit)?,
    onClose: (() -> Unit)?,
    onStripHeight: (Dp) -> Unit,
) {
    val player = coordinator.player
    val scale = LocalVideoOverlayScale.current
    val iconSize = 24.dp * scale
    val hitSize = 40.dp * scale
    val density = LocalDensity.current
    VideoOverlayChrome(coordinator, status, current, isFullscreen = fullscreen, onClose = onClose, transport = !shorts)

    var scrubMs by remember { mutableStateOf<Long?>(null) }
    Column(
        Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth()
            .onSizeChanged { onStripHeight(with(density) { it.height.toDp() }) }
            .fullscreenSidePadding()
            .padding(start = DesignSpacing.Space8 * scale, end = DesignSpacing.Space8 * scale, bottom = DesignSpacing.Space8),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OverlayTimeLabel(player, progress, { scrubMs }, Modifier.weight(1f).padding(start = DesignSpacing.Space8 * scale))
            qualityChoices(player)?.let { choices ->
                QualityChip(
                    choices.label,
                    choices.options,
                    choices.selectedId,
                    ink = OverlayInk,
                    outline = OverlayInk.copy(alpha = 0.6f),
                    scale = scale,
                ) { player.selectVideoQuality(it) }
                Spacer(Modifier.width(DesignSpacing.Space4 * scale))
            }
            CaptionToggle(player, coordinator.graph.settings, offTint = OverlayInk, iconSize = iconSize, hitSize = hitSize)
            if (onSelectRotation != null) RotationMenuButton(rotation, onSelectRotation, iconSize, hitSize)
            if (onShowQueue != null) QueueToggle(shown = false, iconSize, hitSize, onShowQueue)
            FullscreenToggle(fullscreen, iconSize, hitSize, onToggleFullscreen)
        }
        OverlaySeekSlider(
            player,
            progress,
            onScrubMs = { scrubMs = it },
            modifier = Modifier.padding(horizontal = DesignSpacing.Space8 * scale),
        )
        if (shorts) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TransportRow(
                        coordinator,
                        status.showsPause(),
                        iconTint = Color.White,
                        playBackground = Color.Black.copy(alpha = 0.42f),
                        playForeground = Color.White,
                        playSize = 48.dp * scale,
                        scale = scale,
                    )
                }
                ShareAction(current, OverlayInk, iconSize, hitSize)
            }
        }
        // With touch these all sit in Now Playing's menu; a remote has no other way to them.
        if (!shorts && !platformUsesTouch) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VideoDetailsAction(coordinator, current, OverlayInk, iconSize, hitSize)
            SpeedAction(player, OverlayInk, iconSize, hitSize, scale)
            EqualizerAction(coordinator, OverlayInk, iconSize, hitSize)
            SponsorBlockToggle(coordinator, sponsorBlock, offTint = OverlayInk, iconSize = iconSize, hitSize = hitSize)
            DownloadAction(coordinator, tint = OverlayInk, iconSize = iconSize, hitSize = hitSize)
            PlayerSleepTimerButton(coordinator, offTint = OverlayInk, iconSize = iconSize, hitSize = hitSize)
            ShareAction(current, OverlayInk, iconSize, hitSize)
        }
    }
}

/** Scrim, title and artist, and the [transport] in the middle: what every video overlay layout shares. [onClose]
 *  puts a close button before the title, for a layout without the top bar. */
@Composable
private fun BoxScope.VideoOverlayChrome(
    coordinator: PlaybackCoordinator,
    status: PlaybackStatus,
    current: PlayableItem?,
    isFullscreen: Boolean,
    onClose: (() -> Unit)? = null,
    transport: Boolean = true,
) {
    val scale = LocalVideoOverlayScale.current
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.24f)))

    Row(
        Modifier.align(Alignment.TopStart)
            .then(if (isFullscreen) Modifier.keepBelowStatusBar() else Modifier)
            .padding(start = if (onClose != null) 4.dp * scale else 16.dp * scale, end = 16.dp * scale, top = 11.dp * scale),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onClose != null) {
            ActionIcon(
                Icons.Default.KeyboardArrowDown,
                stringResource(Res.string.cd_close),
                iconSize = 24.dp * scale,
                hitSize = 40.dp * scale,
                tint = Color.White,
                onClick = onClose,
            )
        }
        Column {
            Text(
                current?.displayTitle.orEmpty(),
                style = TextStyle(fontSize = 13.5.sp * scale, fontWeight = FontWeight.Bold, color = Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ArtistLine(
                current,
                status,
                TextStyle(fontSize = 11.sp * scale, color = Color(0xFFDADADA)),
                Modifier.padding(top = 3.dp * scale),
            )
        }
    }

    if (transport) {
        Box(Modifier.align(Alignment.Center)) {
            TransportRow(
                coordinator,
                status.showsPause(),
                iconTint = Color.White,
                playBackground = Color.Black.copy(alpha = 0.42f),
                playForeground = Color.White,
                playSize = 58.dp * scale,
                scale = scale,
            )
        }
    }
}

@Composable
private fun QueueToggle(shown: Boolean, iconSize: Dp, hitSize: Dp, onClick: () -> Unit) {
    ActionIcon(
        Icons.AutoMirrored.Outlined.QueueMusic,
        stringResource(if (shown) Res.string.cd_hide_queue else Res.string.cd_show_queue),
        iconSize = iconSize,
        hitSize = hitSize,
        tint = if (shown) DesignColors.Accent else OverlayInk,
        onClick = onClick,
    )
}

@Composable
private fun FullscreenToggle(fullscreen: Boolean, iconSize: Dp, hitSize: Dp, onClick: () -> Unit) {
    ActionIcon(
        if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
        stringResource(if (fullscreen) Res.string.cd_exit_fullscreen else Res.string.cd_fullscreen),
        iconSize = iconSize,
        hitSize = hitSize,
        tint = OverlayInk,
        onClick = onClick,
    )
}

/** Opens a menu holding the video in landscape or portrait, or letting it rotate freely; its glyph shows the mode. */
@Composable
private fun RotationMenuButton(rotation: VideoRotation, onSelect: (VideoRotation) -> Unit, iconSize: Dp, hitSize: Dp) {
    var menuOpen by remember { mutableStateOf(false) }
    HoldVideoOverlay(menuOpen)
    Box {
        ActionIcon(
            rotation.icon,
            "${stringResource(Res.string.cd_screen_rotation)}, ${stringResource(rotation.label)}",
            iconSize = iconSize,
            hitSize = hitSize,
            tint = OverlayInk,
            onClick = { menuOpen = true },
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            listOf(VideoRotation.Landscape, VideoRotation.Portrait, VideoRotation.Free).forEach { option ->
                val selected = option == rotation
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(option.label),
                            color = if (selected) DesignColors.Accent else DesignColors.Ink,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    leadingIcon = { Icon(option.icon, contentDescription = null, Modifier.size(20.dp), tint = DesignColors.InkMuted) },
                    trailingIcon = selectedCheck(selected),
                    onClick = {
                        onSelect(option)
                        menuOpen = false
                    },
                    modifier = Modifier.menuChoice(selected),
                )
            }
        }
    }
}

private val VideoRotation.icon: ImageVector
    get() = when (this) {
        VideoRotation.Free -> Icons.Default.ScreenRotation
        VideoRotation.Landscape -> Icons.Default.StayCurrentLandscape
        VideoRotation.Portrait -> Icons.Default.StayCurrentPortrait
    }

private val VideoRotation.label: StringResource
    get() = when (this) {
        VideoRotation.Free -> Res.string.rotation_free
        VideoRotation.Landscape -> Res.string.rotation_lock_landscape
        VideoRotation.Portrait -> Res.string.rotation_lock_portrait
    }

/** Glyphs and labels over the video. */
private val OverlayInk = Color(0xFFEEEEEE)

/** "position / duration" over the video; [scrubMs] stands in for the position while the seek bar is dragged. Both are
 *  read here, the leaf: they change several times a second. */
@Composable
private fun OverlayTimeLabel(
    player: io.ymusic.player.Player,
    progress: () -> Progress,
    scrubMs: () -> Long?,
    modifier: Modifier = Modifier,
) {
    val scale = LocalVideoOverlayScale.current
    val current = progress()
    val labelProgress = scrubMs()?.let { current.copy(positionMs = it) } ?: current
    val overlayStyle = TextStyle(fontSize = 10.sp * scale, fontWeight = FontWeight.Bold, color = OverlayInk)
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(DesignSpacing.Space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labelProgress.progressLabel?.let {
            Text(it, style = overlayStyle, maxLines = 1, modifier = Modifier.a11ySilent())
            Text(" / ", style = overlayStyle, maxLines = 1, modifier = Modifier.a11ySilent())
        }
        DurationLabel(player, current, overlayStyle)
    }
}

@Composable
private fun OverlaySeekSlider(
    player: io.ymusic.player.Player,
    progress: () -> Progress,
    onScrubMs: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    SeekSlider(
        player,
        progress(),
        trackColor = Color.White.copy(alpha = 0.32f),
        bufferedColor = Color.White.copy(alpha = 0.55f),
        onScrubMs = onScrubMs,
        modifier = modifier.then(LocalOverlaySeekFocus.current?.let { Modifier.focusRequester(it) } ?: Modifier),
    )
}

/** Height of the inline video controls' bottom strip at 1× overlay scale; captions and errors stay above it while it shows.
 *  Full screen measures its own taller strip instead. */
private val VideoControlsStrip = 72.dp

/** How much the video overlay chrome scales: 1× up to a 400dp short side, growing with the video area to 1.3×. */
private val LocalVideoOverlayScale = compositionLocalOf { 1f }

/** The box over the video picture: sets [LocalVideoOverlayScale] from its own size for the overlay, captions and errors. */
@Composable
private fun VideoOverlayHost(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(modifier) {
        val scale = (minOf(maxWidth, maxHeight) / 400.dp).coerceIn(1f, 1.3f)
        CompositionLocalProvider(LocalVideoOverlayScale provides scale) { content() }
    }
}

/**
 * Captions centered on the picture (the video's contain-fit rect, as [VideoHole] lays it out): in the bar
 * below it when that bar fits two rows clear of the controls strip, otherwise over the picture's bottom.
 */
@Composable
private fun BoxScope.PlayerCaptionOverlay(
    graph: AppGraph,
    player: io.ymusic.player.Player,
    overlayVisible: Boolean,
    fill: Boolean = false,
    controlsStrip: Dp? = null,
) {
    val lines by player.captionLines.collectAsStateWithLifecycle()
    if (lines.isEmpty()) return
    val queue by player.queue.collectAsState()
    val captions by player.captions.collectAsState()
    key(queue.queueId, queue.currentIndex, queue.currentItem, captions.selectedLanguage) {
        val status by player.status.collectAsState()
        val audioOnly = showsAudioOnly(player)
        val strip = controlsStrip ?: (VideoControlsStrip * LocalVideoOverlayScale.current)
        val controlsInset by animateDpAsState(if (overlayVisible) strip else 12.dp)
        val look = rememberCaptionLook(graph)
        val twoRows = captionTwoRowHeight(look.scale)
        BoxWithConstraints(Modifier.matchParentSize()) {
            val ratio = status.videoSize?.aspectRatio?.takeIf { it > 0f } ?: (16f / 9f)
            val pictureWidth: Dp
            val pictureHeight: Dp
            if (fill || audioOnly || maxWidth / maxHeight <= ratio) {
                pictureWidth = maxWidth
                pictureHeight = if (fill || audioOnly) maxHeight else maxWidth / ratio
            } else {
                pictureWidth = maxHeight * ratio
                pictureHeight = maxHeight
            }
            val bar = (maxHeight - pictureHeight) / 2
            if (bar >= twoRows + strip + DesignSpacing.Space8) {
                CaptionOverlay(
                    lines,
                    look,
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = bar + pictureHeight + DesignSpacing.Space8)
                        .width(pictureWidth),
                )
            } else {
                CaptionOverlay(
                    lines,
                    look,
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = maxOf(bar + 12.dp, controlsInset))
                        .width(pictureWidth),
                )
            }
        }
    }
}

/**
 * The video CC control: hidden when the source has no caption tracks. Tapping opens a menu of
 * Off + every available language (checkmark on the active one); the glyph is accent-filled while
 * captions are on. Picking a language turns captions on and selects it; Off hides them.
 */
@Composable
private fun CaptionToggle(
    player: io.ymusic.player.Player,
    settings: SettingsStore,
    offTint: Color,
    iconSize: Dp = 24.dp,
    hitSize: Dp = 40.dp,
    menuOnly: Boolean = false,
    onDismiss: () -> Unit = {},
) {
    val captions by player.captions.collectAsStateWithLifecycle()
    val config by player.config.collectAsStateWithLifecycle()
    val recentLanguages = rememberRecentCaptionLanguages(settings)
    val scope = rememberCoroutineScope()
    if (captions.tracks.isEmpty()) return
    var open by remember { mutableStateOf(menuOnly) }
    var translateOpen by remember { mutableStateOf(false) }
    HoldVideoOverlay(open || translateOpen)
    val (translations, tracks) = captions.tracks.partition { it.kind == AUTO_TRANSLATE_KIND }
    fun isOn(track: io.ymusic.player.CaptionTrack) = config.captionVisible &&
        (track.id == captions.selectedLanguage || track.languageCode == captions.selectedLanguage)
    fun pick(track: io.ymusic.player.CaptionTrack) {
        player.selectCaption(track.id)
        player.setCaptionVisible(true)
        open = false
        translateOpen = false
        scope.launch { settings.recordRecentCaptionLanguage(track.languageCode) }
        onDismiss()
    }
    val onTrack = tracks.firstOrNull { isOn(it) } ?: translations.firstOrNull { isOn(it) }
    val captionState = onTrack?.displayName ?: stringResource(Res.string.captions_off)
    Box {
        if (!menuOnly) ActionIcon(
            if (config.captionVisible) Icons.Default.ClosedCaption else Icons.Outlined.ClosedCaptionOff,
            "${stringResource(Res.string.cd_captions)}, $captionState",
            iconSize = iconSize,
            hitSize = hitSize,
            tint = if (config.captionVisible) DesignColors.Accent else offTint,
            onClick = { open = true },
        )
        if (open) {
            DropdownMenu(expanded = true, onDismissRequest = { open = false; onDismiss() }) {
                val off = !config.captionVisible
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.captions_off)) },
                    onClick = { player.setCaptionVisible(false); open = false; onDismiss() },
                    modifier = Modifier.menuChoice(off),
                    trailingIcon = selectedCheck(off),
                )
                tracks.forEach { track ->
                    DropdownMenuItem(
                        text = { Text(track.displayName) },
                        onClick = { pick(track) },
                        modifier = Modifier.menuChoice(isOn(track)),
                        trailingIcon = selectedCheck(isOn(track)),
                    )
                }
                if (translations.isNotEmpty()) {
                    val label = stringResource(Res.string.captions_auto_translate)
                    val current = translations.firstOrNull { isOn(it) }
                    DropdownMenuItem(
                        text = { Text(if (current != null) "$label · ${current.displayName}" else "$label ›") },
                        onClick = {
                            open = false
                            translateOpen = true
                        },
                        modifier = Modifier.menuChoice(current != null),
                        trailingIcon = selectedCheck(current != null),
                    )
                }
            }
        }
        // ~150 languages: a lazy list, so opening it does not compose every row.
        if (translateOpen) {
            DropdownMenu(expanded = true, onDismissRequest = { translateOpen = false; onDismiss() }) {
                val recent = translations.inRecentCaptionLanguages(recentLanguages) { it.languageCode }
                LazyColumn(Modifier.size(width = 240.dp, height = 360.dp)) {
                    if (recent.isNotEmpty()) {
                        items(recent, key = { "recent-${it.id}" }) { track ->
                            DropdownMenuItem(
                                text = { Text(track.displayName) },
                                onClick = { pick(track) },
                                modifier = Modifier.menuChoice(isOn(track)),
                                trailingIcon = selectedCheck(isOn(track)),
                            )
                        }
                        item(key = "recent-divider") { MoreMenuDivider() }
                    }
                    items(translations, key = { it.id }) { track ->
                        DropdownMenuItem(
                            text = { Text(track.displayName) },
                            onClick = { pick(track) },
                            modifier = Modifier.menuChoice(isOn(track)),
                            trailingIcon = selectedCheck(isOn(track)),
                        )
                    }
                }
            }
        }
    }
}

/** Engine track kind for YouTube auto-translate languages (clones of a source track, one per language). */
private const val AUTO_TRANSLATE_KIND = "asrt"

/** A playback failure for the user: a known category, the text the source gave for it (YouTube's own words
 *  for a playability verdict), else our message for the verdict, else "Playback failed (code)". */
internal fun playerErrorText(error: io.ymusic.player.PlayerError): UiText = when {
    error.code == CAPTCHA_CODE -> UiText.Resource(Res.string.error_captcha)
    error.code == "network" -> UiText.Resource(Res.string.error_network)
    error.code == SUPERVISED_ACCOUNT_CODE -> UiText.Resource(Res.string.error_supervised_account)
    error.code == io.ymusic.player.PlayerError.FILE_MISSING -> UiText.Resource(Res.string.playback_file_missing)
    error.code == io.ymusic.player.PlayerError.FOLDER_ACCESS_LOST -> UiText.Resource(Res.string.playback_folder_access_lost)
    error.code == io.ymusic.player.PlayerError.PLAYBACK_UNAVAILABLE -> UiText.Resource(Res.string.media_engine_unavailable)
    error.code == io.ymusic.player.PlayerError.VIDEO_DECODER_FAILED -> UiText.Resource(Res.string.playback_video_unsupported)
    error.code == io.ymusic.player.PlayerError.PO_TOKEN_REJECTED -> UiText.Resource(Res.string.playback_botguard_failed)
    else -> error.userMessage?.let(UiText::Plain) ?: when (error.playability()) {
        Playability.SignInRequired -> UiText.Resource(Res.string.playback_sign_in_required)
        Playability.Unavailable -> UiText.Resource(Res.string.playback_unavailable)
        Playability.RetryLater -> UiText.Resource(Res.string.playback_retry_later)
        null -> UiText.Resource(Res.string.playback_failed, error.code)
    }
}

/** [playerErrorText] resolved off composition, for surfaces outside the app UI (Android Auto). */
suspend fun playerErrorMessage(error: io.ymusic.player.PlayerError): String = playerErrorText(error).load()

/**
 * The playback error on a dark panel at the bottom of the picture, above the overlay chrome so its actions
 * stay tappable, and lifted over the controls strip while that shows: up to two lines of message (a playability verdict, captcha or decoder verdict, else
 * "Failed (code)"), then its actions as text.
 */
@Composable
private fun BoxScope.PlaybackErrorText(
    graph: AppGraph,
    error: io.ymusic.player.PlayerError,
    overlayVisible: Boolean,
    controlsStrip: Dp? = null,
) {
    val player = graph.player
    val strip = controlsStrip ?: (VideoControlsStrip * LocalVideoOverlayScale.current)
    val controlsInset by animateDpAsState(if (overlayVisible) strip else 44.dp)
    val captcha = error.code == CAPTCHA_CODE
    val signIn = error.playability() == Playability.SignInRequired
    val resolver = LocalCaptchaResolver.current
    val openLogin = LocalOpenLogin.current
    val scanController = LocalScanController.current
    val scanFolder = graph.scanLibraryFolder
    val actions = buildList<Pair<String, () -> Unit>> {
        if (signIn) add(stringResource(Res.string.signin_button) to openLogin)
        if (error.code == io.ymusic.player.PlayerError.FOLDER_ACCESS_LOST && scanController != null && scanFolder != null) {
            add(stringResource(Res.string.playback_add_folder_again) to { scanController.start(scanFolder) })
        }
        if (captcha && resolver != null) add(stringResource(resolver.label) to { resolver.resolve { player.play() } })
        // play() reloads the current item after a retryable error. A stream the device cannot decode
        // would fail again, so that retry plays audio only; picking a quality turns video back on.
        if (error.canRetry) {
            add(
                stringResource(Res.string.retry) to {
                    if (error.code == io.ymusic.player.PlayerError.VIDEO_DECODER_FAILED) player.setAudioOnly(true)
                    player.play()
                },
            )
        }
    }
    Column(
        Modifier.align(Alignment.BottomCenter)
            .padding(start = 16.dp, end = 16.dp, bottom = controlsInset)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.8f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            playerErrorText(error).resolve(),
            color = Color.White,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (actions.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                actions.forEachIndexed { index, (label, onClick) ->
                    if (index > 0) Text("·", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    Text(
                        label,
                        color = DesignColors.Accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onClick)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerQuality(player: Player) {
    val quality by player.videoQuality.collectAsState()
    val audioOnlyLabel = stringResource(Res.string.audio_only)
    val autoQualityLabel = stringResource(Res.string.video_quality_auto)
    fun label(id: String): String = when (id) {
        VideoQualityState.AUDIO_ONLY -> audioOnlyLabel
        VideoQualityState.AUTO -> autoQualityLabel
        else -> quality.options.firstOrNull { it.quality == id }?.label ?: id
    }
    val audioOnly = showsAudioOnly(player)
    val enabled = !(audioOnly && quality.hasVideo == false)
    QualityChip(
        if (audioOnly) audioOnlyLabel else label(quality.actualQuality),
        quality.options.ifEmpty { VideoQualityState.LOCAL_BASE_OPTIONS }.map { it.quality to label(it.quality) },
        quality.preferredQuality,
        enabled = enabled,
        onSelect = player::selectVideoQuality,
    )
}

/** Only for a downloadable item (a non-live YouTube video) where there is a download service. */
@Composable
private fun DownloadAction(
    coordinator: PlaybackCoordinator,
    tint: Color = DesignColors.InkMuted,
    iconSize: Dp = 24.dp,
    hitSize: Dp = 40.dp,
) {
    val queue by coordinator.player.queue.collectAsStateWithLifecycle()
    val downloadLauncher = LocalDownloadLauncher.current ?: return
    val downloadable = coordinator.downloadable(queue.currentItem) ?: return
    ActionIcon(
        Icons.Outlined.FileDownload,
        stringResource(Res.string.cd_download),
        iconSize = iconSize,
        hitSize = hitSize,
        tint = tint,
        onClick = { downloadLauncher.launch(downloadable) },
    )
}

/** The current video's SponsorBlock state, reloaded when the video, its whitelist or the setting changes. */
@Composable
private fun rememberSponsorBlockState(coordinator: PlaybackCoordinator): SponsorBlockState {
    val queue by coordinator.player.queue.collectAsStateWithLifecycle()
    val videoId = queue.currentItem?.videoId
    val sponsorBlock = coordinator.graph.sponsorBlock
    val sbChanges by sponsorBlock.changes.collectAsStateWithLifecycle()
    val sbEnabled by remember(coordinator.graph) {
        coordinator.graph.settings.flow(AppSettings.sponsorBlockEnabled)
    }.collectAsStateWithLifecycle()
    var sbState by remember { mutableStateOf(SponsorBlockState.Unavailable) }
    LaunchedEffect(videoId, sbChanges, sbEnabled) {
        sbState = videoId?.let { sponsorBlock.load(it).state } ?: SponsorBlockState.Unavailable
    }
    return sbState
}

/** Skips the current video's sponsor segments while accent; hidden while the video has none or SponsorBlock is off. */
@Composable
private fun SponsorBlockToggle(
    coordinator: PlaybackCoordinator,
    sbState: SponsorBlockState,
    offTint: Color = DesignColors.InkMuted,
    iconSize: Dp = 24.dp,
    hitSize: Dp = 40.dp,
) {
    val queue by coordinator.player.queue.collectAsStateWithLifecycle()
    val videoId = queue.currentItem?.videoId
    val sponsorBlock = coordinator.graph.sponsorBlock
    val scope = rememberCoroutineScope()
    val showSnackbar = LocalSnackbar.current
    val includedMsg = stringResource(Res.string.sponsor_block_included)
    val excludedMsg = stringResource(Res.string.sponsor_block_excluded)
    if (sbState == SponsorBlockState.Unavailable) return
    val included = sbState == SponsorBlockState.Available
    ActionIcon(
        painterResource(Res.drawable.ic_sponsor_block),
        if (included) includedMsg else excludedMsg,
        iconSize = iconSize,
        hitSize = hitSize,
        tint = if (included) DesignColors.Accent else offTint,
        onClick = {
            val id = videoId ?: return@ActionIcon
            showSnackbar(if (included) excludedMsg else includedMsg)
            scope.launch {
                if (included) sponsorBlock.addToWhitelist(id) else sponsorBlock.removeFromWhitelist(id)
            }
        },
    )
}

/** [SleepTimerButton] driving the player, remembering the last minutes chosen. It reads the remaining time itself:
 *  that ticks every second while a timer runs. */
@Composable
internal fun PlayerSleepTimerButton(
    coordinator: PlaybackCoordinator,
    offTint: Color = DesignColors.InkMuted,
    iconSize: Dp = 24.dp,
    hitSize: Dp = 40.dp,
) {
    val player = coordinator.player
    val sleepMs by player.sleepTimerMs.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val sleepAfterCurrent by player.sleepAfterCurrent.collectAsStateWithLifecycle()
    val settings = coordinator.graph.settings
    val lastSleepMinutes by remember(settings) { settings.flow(AppSettings.sleepTimerMinutes) }.collectAsStateWithLifecycle()
    SleepTimerButton(
        sleepMs = sleepMs,
        afterCurrent = sleepAfterCurrent,
        lastMinutes = lastSleepMinutes,
        offTint = offTint,
        iconSize = iconSize,
        hitSize = hitSize,
    ) { choice ->
        when (choice) {
            is SleepChoice.Timer -> {
                player.setSleepTimer(choice.minutes * 60_000L)
                scope.launch { settings.put(AppSettings.sleepTimerMinutes, choice.minutes) }
            }
            SleepChoice.EndOfTrack -> player.setSleepAfterCurrent(true)
            SleepChoice.Off -> player.setSleepTimer(null)
        }
    }
}

@Composable
internal fun QualityChip(
    label: String,
    options: List<Pair<String, String>>,
    selectedId: String? = null,
    enabled: Boolean = true,
    ink: Color? = null,
    @Suppress("UNUSED_PARAMETER") outline: Color = DesignColors.OutlineSoft,
    scale: Float = 1f,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    HoldVideoOverlay(open)
    val qualityDescription = stringResource(Res.string.download_quality)
    Box {
        Row(
            Modifier.heightIn(min = 48.dp * scale).clip(RoundedCornerShape(16.dp))
                .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null) { open = true }.a11yActionLabel("$qualityDescription, $label")
                .semantics { role = Role.DropdownList; if (!enabled) disabled() }.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val tint = ink ?: if (enabled) DesignColors.Ink else DesignColors.InkFaint
            Text(label, style = TextStyle(fontSize = 12.sp * scale, fontWeight = FontWeight.Medium, color = tint), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ExpandMore, null, Modifier.size(16.dp * scale), tint = tint)
        }
        QualityMenu(open && enabled, options, selectedId, onSelect = { onSelect(it); open = false }, onDismiss = { open = false })
    }
}

/** The current quality's label, the choices, and the preferred one; null while the item offers no choice. */
private class QualityChoices(val label: String, val options: List<Pair<String, String>>, val selectedId: String?)

@Composable
private fun qualityChoices(player: io.ymusic.player.Player): QualityChoices? {
    val quality by player.videoQuality.collectAsStateWithLifecycle()
    val audioOnlyLabel = stringResource(Res.string.audio_only)
    val autoQualityLabel = stringResource(Res.string.video_quality_auto)
    fun qualityLabel(option: VideoQualityOption): String = when (option.quality) {
        VideoQualityState.AUDIO_ONLY -> audioOnlyLabel
        VideoQualityState.AUTO -> autoQualityLabel
        else -> option.label
    }
    if (quality.options.isEmpty()) return null
    val label = quality.options.firstOrNull { it.quality == quality.actualQuality }?.let(::qualityLabel)
        ?: when (quality.actualQuality) {
            VideoQualityState.AUTO -> autoQualityLabel
            VideoQualityState.AUDIO_ONLY -> audioOnlyLabel
            else -> quality.actualQuality
        }
    return QualityChoices(label, quality.options.map { it.quality to qualityLabel(it) }, quality.preferredQuality)
}

@Composable
private fun QualityMenu(
    expanded: Boolean,
    options: List<Pair<String, String>>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        options.forEach { (id, text) ->
            val selected = id == selectedId
            DropdownMenuItem(
                text = {
                    Text(
                        text,
                        color = if (selected) DesignColors.Accent else DesignColors.Ink,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                },
                trailingIcon = selectedCheck(selected),
                onClick = { onSelect(id) },
                modifier = Modifier.menuChoice(selected),
            )
        }
    }
}

/** Opens the current YouTube video's details and comments, as the ⋮ menu does; hidden for any other item. */
@Composable
private fun VideoDetailsAction(coordinator: PlaybackCoordinator, current: PlayableItem?, tint: Color, iconSize: Dp, hitSize: Dp) {
    val video = current as? PlayableItem.YtMedia ?: return
    var detailsOpen by remember { mutableStateOf(false) }
    HoldVideoOverlay(detailsOpen)
    ActionIcon(
        Icons.Outlined.Info,
        stringResource(Res.string.menu_details_comments),
        iconSize = iconSize,
        hitSize = hitSize,
        tint = tint,
        onClick = { detailsOpen = true },
    )
    if (detailsOpen) VideoDetails(coordinator, video.videoId) { detailsOpen = false }
}

/** Opens the speed and pitch sheet, as the ⋮ menu does; a speed other than 1× shows beside it. */
@Composable
private fun SpeedAction(player: io.ymusic.player.Player, tint: Color, iconSize: Dp, hitSize: Dp, scale: Float) {
    var speedOpen by remember { mutableStateOf(false) }
    HoldVideoOverlay(speedOpen)
    val speed = player.config.collectAsStateWithLifecycle().value.speed
    val speedValue = if (speed != 1f) "${trimFloat(speed)}×" else null
    ActionIcon(
        Icons.Outlined.Speed,
        listOfNotNull(stringResource(Res.string.menu_speed_pitch), speedValue).joinToString(", "),
        iconSize = iconSize,
        hitSize = hitSize,
        tint = tint,
        onClick = { speedOpen = true },
    )
    speedValue?.let {
        Text(
            it,
            style = TextStyle(fontSize = 10.sp * scale, fontWeight = FontWeight.Bold, color = tint),
            modifier = Modifier.a11ySilent().padding(end = DesignSpacing.Space4 * scale),
        )
    }
    if (speedOpen) PlaybackFxSheet(player, onDismiss = { speedOpen = false })
}

/** Opens the equalizer sheet, as the ⋮ menu does. */
@Composable
private fun EqualizerAction(coordinator: PlaybackCoordinator, tint: Color, iconSize: Dp, hitSize: Dp) {
    var eqOpen by remember { mutableStateOf(false) }
    HoldVideoOverlay(eqOpen)
    val config by coordinator.player.config.collectAsStateWithLifecycle()
    val preset = if (config.inAppAudioFx) stringResource(eqPresetLabel(config.eqBands)) else null
    ActionIcon(
        Icons.Outlined.Equalizer,
        listOfNotNull(stringResource(Res.string.sound_eq), preset).joinToString(", "),
        iconSize = iconSize,
        hitSize = hitSize,
        tint = tint,
        onClick = { eqOpen = true },
    )
    if (eqOpen) EqualizerFxSheet(coordinator.graph, onDismiss = { eqOpen = false })
}

/** Shares the current video's link, as the ⋮ menu does; hidden for an item with no video id. */
@Composable
private fun ShareAction(current: PlayableItem?, tint: Color, iconSize: Dp, hitSize: Dp) {
    val shareYoutube = LocalShareYoutube.current ?: return
    val videoId = current?.videoId ?: return
    ActionIcon(
        Icons.Outlined.Share,
        stringResource(Res.string.cd_share),
        iconSize = iconSize,
        hitSize = hitSize,
        tint = tint,
        onClick = { shareYoutube(YtFeedItem.KIND_VIDEO, videoId) },
    )
}

@Composable
private fun VideoDetails(coordinator: PlaybackCoordinator, videoId: String, onDismiss: () -> Unit) {
    val openChannel = LocalOpenChannel.current
    VideoDetailsDialog(
        coordinator.graph,
        videoId,
        onOpenChannel = { url, title -> onDismiss(); openChannel(url, title) },
        onDismiss = onDismiss,
    )
}

private fun Modifier.menuChoice(selected: Boolean) = semantics {
    this.selected = selected
    role = Role.RadioButton
}

private fun selectedCheck(selected: Boolean): (@Composable () -> Unit)? = if (selected) {
    { Icon(Icons.Default.Check, contentDescription = null, tint = DesignColors.Accent) }
} else {
    null
}

/** Material's menu-item width cap; fixed so labels wrap instead of setting the menu's width. */
private val MoreMenuWidth = 280.dp

@Composable
private fun MoreMenuItem(
    icon: ImageVector,
    text: String,
    value: String? = null,
    submenu: Boolean = false,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = DesignColors.InkMuted) },
        trailingIcon = if (value == null && !submenu) {
            null
        } else {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (value != null) {
                        Text(
                            value,
                            style = TextStyle(fontSize = 13.sp, color = DesignColors.InkSecondary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 96.dp),
                        )
                    }
                    if (submenu) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            Modifier.size(18.dp),
                            tint = DesignColors.InkSecondary,
                        )
                    }
                }
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun MoreMenuDivider() {
    HorizontalDivider(Modifier.padding(vertical = DesignSpacing.Space4), color = DesignColors.StackNear)
}

/** The ⋮ menu, grouped: this video + queue · sound · player. Captions live on the video CC control;
 *  audio-only is a quality-chip option, not a toggle here. */
@Composable
private fun PlayerMoreMenu(coordinator: PlaybackCoordinator, iconOffset: Dp = 0.dp) {
    val player = coordinator.player
    val audioTracks by player.audioTracks.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    var playbackOpen by remember { mutableStateOf(false) }
    var eqOpen by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }
    val current = player.queue.collectAsStateWithLifecycle().value.currentItem
    val video = current as? PlayableItem.YtMedia
    val shareVideoId = current?.videoId
    val own = LocalOwnLibrary.current
    val mode = coordinator.graph.modes.ofQueue(player.queue.collectAsStateWithLifecycle().value.queueId)
    val shareYoutube = LocalShareYoutube.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var tracksOpen by remember { mutableStateOf(false) }
    var captionsOpen by remember { mutableStateOf(false) }
    val captions by player.captions.collectAsState()
    val config by player.config.collectAsState()
    var sleepOpen by remember { mutableStateOf(false) }
    val sleepMs by player.sleepTimerMs.collectAsState()
    val afterCurrent by player.sleepAfterCurrent.collectAsState()
    val settings = coordinator.graph.settings
    val lastMinutes by remember(settings) { settings.flow(AppSettings.sleepTimerMinutes) }.collectAsState()
    val downloadLauncher = LocalDownloadLauncher.current
    val downloadable = coordinator.downloadable(current)
    val sponsorBlock = coordinator.graph.sponsorBlock
    val sbChanges by sponsorBlock.changes.collectAsState()
    val sbEnabled by remember(settings) { settings.flow(AppSettings.sponsorBlockEnabled) }.collectAsState()
    var sbState by remember(video?.videoId) { mutableStateOf(SponsorBlockState.Unavailable) }
    LaunchedEffect(video?.videoId, sbChanges, sbEnabled) {
        sbState = video?.videoId?.let { sponsorBlock.load(it).state } ?: SponsorBlockState.Unavailable
    }
    val includedMsg = stringResource(Res.string.sponsor_block_included)
    val excludedMsg = stringResource(Res.string.sponsor_block_excluded)
    HoldVideoOverlay(open || tracksOpen || playbackOpen || eqOpen || detailsOpen || sleepOpen)

    Box {
        CompositionLocalProvider(LocalActionGlyphOffset provides iconOffset) {
            ActionIcon(Icons.Default.MoreVert, stringResource(Res.string.cd_more), hitSize = 48.dp, onClick = { open = true })
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.width(MoreMenuWidth)) {
            if (downloadLauncher != null && downloadable != null) {
                MoreMenuItem(Icons.Outlined.FileDownload, stringResource(Res.string.cd_download)) { open = false; downloadLauncher.launch(downloadable) }
            }
            MoreMenuItem(Icons.Outlined.Bedtime, stringResource(Res.string.cd_sleep_timer), value = sleepMs?.let { spokenDuration(it) }) { open = false; sleepOpen = true }
            if (sbState != SponsorBlockState.Unavailable && video != null) {
                val included = sbState == SponsorBlockState.Available
                MoreMenuItem(Icons.Outlined.Shield, if (included) includedMsg else excludedMsg) {
                    open = false
                    snackbar(if (included) excludedMsg else includedMsg)
                    scope.launch { if (included) sponsorBlock.addToWhitelist(video.videoId) else sponsorBlock.removeFromWhitelist(video.videoId) }
                }
            }
            MoreMenuDivider()
            if (video != null) {
                MoreMenuItem(Icons.Outlined.Info, stringResource(Res.string.menu_details_comments)) {
                    detailsOpen = true
                    open = false
                }
                val saveable = coordinator.downloadable(video)
                if (own != null && saveable != null) {
                    MoreMenuItem(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(Res.string.menu_add_to_playlist)) {
                        own.addToPlaylist(mode, listOf(saveable))
                        open = false
                    }
                    // The heart and Kids buttons keep to the mode on screen; these reach the other one too.
                    listOf(OwnListKind.Liked, OwnListKind.Kids).forEach { kind ->
                        AppMode.entries.forEach { target ->
                            MoreMenuItem(
                                if (kind == OwnListKind.Liked) Icons.Outlined.FavoriteBorder else Icons.Outlined.ChildCare,
                                stringResource(Res.string.own_add_to, stringResource(fixedListName(target, kind))),
                            ) {
                                own.addToFixed(target, kind, saveable)
                                open = false
                            }
                        }
                    }
                }
            }
            val shareId = shareVideoId
            if (shareYoutube != null && shareId != null) {
                MoreMenuItem(Icons.Outlined.Share, stringResource(Res.string.cd_share)) {
                    shareYoutube(YtFeedItem.KIND_VIDEO, shareId)
                    open = false
                }
            }
            if (video != null || shareId != null) MoreMenuDivider()
            MoreMenuItem(
                Icons.Outlined.Speed,
                stringResource(Res.string.menu_speed_pitch),
                value = "${trimFloat(config.speed)}×",
            ) {
                playbackOpen = true
                open = false
            }
            MoreMenuItem(
                Icons.Outlined.Equalizer,
                stringResource(Res.string.sound_eq),
                value = if (config.inAppAudioFx) stringResource(eqPresetLabel(config.eqBands)) else null,
            ) {
                eqOpen = true
                open = false
            }
            if (captions.tracks.isNotEmpty()) MoreMenuItem(Icons.Default.ClosedCaption, stringResource(Res.string.cd_captions)) { captionsOpen = true; open = false }
            if (audioTracks.tracks.size > 1) {
                MoreMenuItem(
                    Icons.Outlined.GraphicEq,
                    stringResource(Res.string.download_audio_track),
                    value = audioTracks.tracks.firstOrNull { it.id == audioTracks.selectedId }?.displayName,
                    submenu = true,
                ) {
                    tracksOpen = true
                    open = false
                }
            }
            MoreMenuDivider()
            MoreMenuItem(Icons.Outlined.Refresh, stringResource(Res.string.menu_reload_player)) {
                player.reload()
                open = false
            }
        }
        DropdownMenu(expanded = tracksOpen, onDismissRequest = { tracksOpen = false }, modifier = Modifier.width(MoreMenuWidth)) {
            audioTracks.tracks.forEach { track ->
                val selected = track.id == audioTracks.selectedId
                DropdownMenuItem(
                    text = {
                        Text(
                            track.displayName,
                            color = if (selected) DesignColors.Accent else DesignColors.Ink,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    trailingIcon = selectedCheck(selected),
                    onClick = { player.selectAudioTrack(track.id); tracksOpen = false },
                    modifier = Modifier.menuChoice(selected),
                )
            }
        }
    }
    if (captionsOpen) CaptionToggle(player, coordinator.graph.settings, DesignColors.Ink, menuOnly = true, onDismiss = { captionsOpen = false })
    if (sleepOpen) {
        SleepTimerDialog(sleepMs, afterCurrent, lastMinutes, onDismiss = { sleepOpen = false }) { choice ->
            sleepOpen = false
            when (choice) {
                is SleepChoice.Timer -> { player.setSleepTimer(choice.minutes * 60_000L); scope.launch { settings.put(AppSettings.sleepTimerMinutes, choice.minutes) } }
                SleepChoice.EndOfTrack -> player.setSleepAfterCurrent(true)
                SleepChoice.Off -> player.setSleepTimer(null)
            }
        }
    }
    if (playbackOpen) {
        PlaybackFxSheet(player, onDismiss = { playbackOpen = false })
    }
    if (detailsOpen && video != null) {
        val openChannel = LocalOpenChannel.current
        VideoDetailsDialog(
            coordinator.graph,
            video.videoId,
            onOpenChannel = { url, title -> detailsOpen = false; openChannel(url, title) },
            onDismiss = { detailsOpen = false },
            sharedState = LocalNowPlayingDetails.current,
        )
    }
    if (eqOpen) {
        EqualizerFxSheet(coordinator.graph, onDismiss = { eqOpen = false })
    }
}

@Composable
private fun SeekBar(player: io.ymusic.player.Player, progress: Progress, modifier: Modifier = Modifier) {
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    val labelProgress = scrubMs?.let { progress.copy(positionMs = it) } ?: progress
    Column(modifier.fillMaxWidth()) {
        val status by player.status.collectAsState()
        SeekSlider(player, progress, trackColor = DesignColors.OutlineSoft, onScrubMs = { scrubMs = it }, wave = true, playing = status.state.isPlaying())
        MediaLtr {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 4.dp), contentAlignment = Alignment.Center) {
                val timeStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = DesignColors.InkSecondary)
                Text(labelProgress.progressLabel?.takeIf { it.isNotBlank() } ?: "00:00", style = timeStyle, modifier = Modifier.align(Alignment.CenterStart).a11ySilent())
                Box(Modifier.align(Alignment.Center).fillMaxWidth(0.50f), contentAlignment = Alignment.Center) { PlayerQuality(player) }
                Box(Modifier.align(Alignment.CenterEnd)) { DurationLabel(player, progress, timeStyle) }
            }
        }
    }
}

@Composable
internal fun DurationLabel(
    player: io.ymusic.player.Player,
    progress: Progress,
    style: TextStyle,
) {
    val text = if (progress.durationIsLive) {
        stringResource(Res.string.badge_live)
    } else {
        progress.durationLabel ?: "--:--"
    }
    Text(
        text,
        style = if (progress.highlightDuration) style.copy(color = DesignColors.Accent) else style,
        modifier = if (progress.durationIsLive && progress.seekable) {
            Modifier.clickable(role = Role.Button) { player.seekTo(progress.durationMs.coerceAtLeast(0L)) }
        } else {
            Modifier.a11ySilent()
        },
    )
}

@Composable
internal fun SeekSlider(
    player: io.ymusic.player.Player,
    progress: Progress,
    trackColor: Color,
    bufferedColor: Color = DesignColors.Accent.copy(alpha = 0.35f),
    onScrubMs: ((Long?) -> Unit)? = null,
    wave: Boolean = false,
    playing: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val durationMs = progress.durationMs
    val skipSegments by player.skipSegments.collectAsStateWithLifecycle()
    val queue by player.queue.collectAsStateWithLifecycle()
    val streamed = queue.currentItem !is PlayableItem.LocalMedia
    val skipFractions = remember(skipSegments, durationMs) { skipSegmentFractions(skipSegments, durationMs) }
    MediaLtr {
        SlimSeekBar(
            fraction = if (durationMs > 0) progress.positionMs.toFloat() / durationMs else 0f,
            bufferedFraction = if (streamed && durationMs > 0) progress.bufferedPositionMs.toFloat() / durationMs else 0f,
            bufferedColor = bufferedColor,
            enabled = progress.seekable && durationMs > 0,
            onSeek = { f -> player.seekTo((f * durationMs).toLong()) },
            onScrub = { f -> onScrubMs?.invoke(if (f == null || durationMs <= 0) null else (f * durationMs).toLong()) },
            trackColor = trackColor,
            skipFractions = skipFractions,
            modifier = modifier.fillMaxWidth(),
            a11y = seekBarA11y(progress),
            wave = wave,
            playing = playing,
            barHeight = if (wave) 40.dp else 20.dp,
        )
    }
}

/** The seek bar for screen readers: "Playback position, 1 minute 5 seconds of 3 minutes 45 seconds";
 *  the arrow keys step it 5 seconds. */
@Composable
fun seekBarA11y(progress: Progress): SliderA11y {
    val durationMs = progress.durationMs
    val value = when {
        progress.isLive && progress.atLiveHead() -> stringResource(Res.string.badge_live)
        progress.isLive -> stringResource(Res.string.a11y_behind_live, spokenDuration(durationMs - progress.positionMs))
        durationMs > 0 -> stringResource(Res.string.a11y_x_of_y, spokenDuration(progress.positionMs), spokenDuration(durationMs))
        else -> spokenDuration(progress.positionMs)
    }
    val keyStep = if (durationMs > 0) SEEK_KEY_STEP_MS.toFloat() / durationMs else 0f
    return SliderA11y(stringResource(Res.string.a11y_playback_position), value, keyStep)
}

private const val SEEK_KEY_STEP_MS = 5_000L

/** rewind · prev · [play circle] · next · forward. Dark-on-white by default; the video overlay
 *  passes white glyphs on a translucent play circle. */
@Composable
private fun TransportRow(
    coordinator: PlaybackCoordinator,
    playing: Boolean,
    iconTint: Color = DesignColors.InkStrong,
    playBackground: Color = DesignColors.InkStrong,
    playForeground: Color = DesignColors.OnInk,
    playSize: Dp = 64.dp,
    scale: Float = 1f,
    simple: Boolean = false,
) {
    val player = coordinator.player
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        MediaLtr { TransportButtons(player, playing, iconTint, playBackground, playForeground, playSize, scale, simple) }
    }
}

/** [this] at an even pixel count, so nested centred boxes split their difference exactly — an odd
 *  difference rounds half a pixel down at every level. */
@Composable
private fun Dp.evenPx(): Dp {
    val density = LocalDensity.current.density
    return ((value * density / 2).roundToInt() * 2 / density).dp
}

/** Media controls and the seek bar stay left-to-right in RTL locales: time runs left to right. */
@Composable
internal fun MediaLtr(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}

@Composable
private fun TransportButtons(
    player: Player,
    playing: Boolean,
    iconTint: Color,
    playBackground: Color,
    playForeground: Color,
    playSize: Dp,
    scale: Float,
    simple: Boolean = false,
) {
    val iconSize = ((if (simple) 32.dp else 24.dp) * scale).evenPx()
    val hitSize = (48.dp * scale).evenPx()
    val circle = playSize.evenPx()
    Row(
        // SpaceEvenly inside a capped width: the gaps grow with the window (≈ the mockup's 26dp
        // at phone width) up to the cap, instead of a fixed cluster.
        Modifier
            .widthIn(max = 480.dp * scale)
            .fillMaxWidth()
            .padding(horizontal = if (simple) 0.dp else 20.dp, vertical = 14.dp),
        horizontalArrangement = if (simple) Arrangement.SpaceBetween else Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (simple) RepeatButton(player)
        if (!simple) ActionIcon(
            Icons.Default.FastRewind,
            stringResource(Res.string.cd_rewind10),
            iconSize = iconSize,
            hitSize = hitSize,
            tint = iconTint,
            onClick = { player.seekTo((player.progress.value.positionMs - 10_000).coerceAtLeast(0)) },
        )
        ActionIcon(
            if (simple) PlayerPreviousIcon else Icons.Default.SkipPrevious,
            stringResource(Res.string.cd_previous),
            iconSize = iconSize,
            hitSize = hitSize,
            tint = iconTint,
            onClick = { player.skipPrev() },
        )
        Box(
            Modifier.size(circle).clip(CircleShape).background(playBackground)
                .then(LocalOverlayEntryFocus.current?.let { Modifier.focusRequester(it) } ?: Modifier)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = if (LocalActionIndication.current) LocalIndication.current else null, role = Role.Button) { player.togglePlay() }
                .a11yActionLabel(stringResource(if (playing) Res.string.cd_pause else Res.string.cd_play)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                null,
                Modifier.size(((if (simple) 38.dp else 26.dp) * scale).evenPx()),
                tint = playForeground,
            )
        }
        ActionIcon(
            if (simple) PlayerNextIcon else Icons.Default.SkipNext,
            stringResource(Res.string.cd_next),
            iconSize = iconSize,
            hitSize = hitSize,
            tint = iconTint,
            onClick = { player.skipNext() },
        )
        if (simple) ShuffleButton(player)
        if (!simple) ActionIcon(
            Icons.Default.FastForward,
            stringResource(Res.string.cd_forward10),
            iconSize = iconSize,
            hitSize = hitSize,
            tint = iconTint,
            onClick = { player.seekTo(player.progress.value.positionMs + 10_000) },
        )
    }
}

/** The playlist's length while its queue is still loading, else the queue's own size. */
private val QueueState.displayTotal: Int
    get() = more?.totalCount?.coerceAtLeast(items.size) ?: items.size

@Composable
private fun QueueMoreSettle(focus: LoadMoreFocus, queue: QueueState) {
    val more = queue.more
    focus.Settle(more?.loading == true, queue.items.size, controlShown = more != null && (more.error != null || more.hasMore))
}

/** The end of a growing queue: Load more, its progress, a failure with Retry, or the list's end. */
@Composable
private fun QueueMoreRow(player: Player, more: QueueMore, count: Int, focus: LoadMoreFocus) {
    val loadMore = {
        focus.start(count)
        player.loadMore()
    }
    Box(
        Modifier.fillMaxWidth().padding(horizontal = DesignSpacing.Space16, vertical = DesignSpacing.Space16),
        contentAlignment = Alignment.Center,
    ) {
        val noteStyle = TextStyle(fontSize = 13.sp, color = DesignColors.InkSecondary)
        val error = more.error
        when {
            more.loading -> LoadingMoreIndicator(focus, label = stringResource(Res.string.queue_loading_more)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(DesignSpacing.Space8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(Res.string.queue_loading_more), style = noteStyle, modifier = Modifier.a11ySilent())
                }
            }
            error != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(DesignSpacing.Space4),
            ) {
                Text(stringResource(Res.string.queue_load_failed), style = noteStyle)
                Text(
                    errorMessage(error.errorCode() ?: "E60063"),
                    style = TextStyle(fontSize = 12.sp, color = DesignColors.InkFaint),
                    textAlign = TextAlign.Center,
                )
                Box(Modifier.padding(top = DesignSpacing.Space4)) {
                    PlayPill(Icons.Default.Refresh, stringResource(Res.string.retry), filled = false, modifier = focus.control, onClick = loadMore)
                }
            }
            more.hasMore -> PlayPill(
                Icons.Default.ExpandMore,
                stringResource(Res.string.queue_load_more),
                filled = false,
                modifier = focus.control,
                onClick = loadMore,
            )
            else -> Text(stringResource(Res.string.queue_end), style = noteStyle)
        }
    }
}

@Composable
internal fun RepeatButton(player: Player) {
    val queue by player.queue.collectAsState()
    val mode = queue.loopMode
    ActionIcon(
        if (mode == LoopMode.One) Icons.Default.RepeatOne else Icons.Default.Repeat,
        stringResource(when (mode) { LoopMode.None -> Res.string.cd_repeat_off; LoopMode.All -> Res.string.cd_repeat_all; LoopMode.One -> Res.string.cd_repeat_one }),
        hitSize = 48.dp,
        tint = if (mode == LoopMode.None) DesignColors.InkSoft else DesignColors.Accent,
        onClick = { player.setLoopMode(when (mode) { LoopMode.None -> LoopMode.All; LoopMode.All -> LoopMode.One; LoopMode.One -> LoopMode.None }) },
    )
}

@Composable
private fun ShuffleButton(player: Player) {
    val queue by player.queue.collectAsState()
    ToggleActionIcon(Icons.Default.Shuffle, stringResource(Res.string.cd_shuffle), queue.shuffle, hitSize = 48.dp,
        tint = if (queue.shuffle) DesignColors.Accent else DesignColors.InkSoft, onCheckedChange = player::setShuffle)
}

@Composable
private fun QueueHeader(
    currentIndex: Int,
    total: Int,
    onLocateCurrent: (() -> Unit)?,
    onClose: () -> Unit,
    castButton: (@Composable (Modifier) -> Unit)?,
) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(Icons.Default.ExpandMore, stringResource(Res.string.cd_collapse), hitSize = 48.dp, onClick = onClose)
        Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable(enabled = onLocateCurrent != null, onClick = { onLocateCurrent?.invoke() }).padding(vertical = 4.dp)) {
            Text(stringResource(Res.string.up_next), style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DesignColors.Ink), modifier = Modifier.semantics { heading() })
            Text("${currentIndex + 1} / $total", style = TextStyle(fontSize = 12.sp, color = DesignColors.InkSecondary), modifier = Modifier.spokenAs(stringResource(Res.string.play_again_track_of, currentIndex + 1, total)))
        }
        castButton?.invoke(Modifier.size(48.dp))
    }
}

internal fun LoopMode.label(): StringResource = when (this) {
    LoopMode.None -> Res.string.cd_repeat_off
    LoopMode.All -> Res.string.cd_repeat_all
    LoopMode.One -> Res.string.cd_repeat_one
}

internal fun LoopMode.cycled(): LoopMode = when (this) {
    LoopMode.None -> LoopMode.All
    LoopMode.All -> LoopMode.One
    LoopMode.One -> LoopMode.None
}

@Composable
private fun QueueRow(
    coordinator: PlaybackCoordinator,
    index: Int,
    item: io.ymusic.player.PlayableItem,
    current: Boolean,
    dragState: ReorderDragState,
    large: Boolean = false,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    val dragging = dragState.draggingIndex == index
    val swipeState = rememberSwipeToDismissBoxState()
    val currentIndex by rememberUpdatedState(index)
    // Rows are keyed by position: once the swiped row is gone its slot shows the next item, so the
    // state must be back at Settled in the same frame.
    LaunchedEffect(swipeState.currentValue) {
        if (swipeState.currentValue != SwipeToDismissBoxValue.Settled) {
            coordinator.player.removeAt(currentIndex)
            swipeState.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }
    SwipeToDismissBox(
        swipeState,
        backgroundContent = {
            if (swipeState.dismissDirection != SwipeToDismissBoxValue.Settled) {
                Box(
                    Modifier.fillMaxSize().background(DesignColors.SurfaceDim).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Icon(Icons.Outlined.Delete, null, Modifier.size(20.dp), tint = DesignColors.InkSecondary)
                }
            }
        },
        modifier = Modifier
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = if (dragging) dragState.dragOffset else 0f },
        enableDismissFromEndToStart = false,
        gesturesEnabled = dragState.draggingIndex == null,
    ) {
        val swiping = swipeState.dismissDirection != SwipeToDismissBoxValue.Settled
        QueueRowContent(coordinator, index, item, current, dragState, large, dragging, swiping, focusRequester, modifier)
    }
}

@Composable
private fun QueueRowContent(
    coordinator: PlaybackCoordinator,
    index: Int,
    item: io.ymusic.player.PlayableItem,
    current: Boolean,
    dragState: ReorderDragState,
    large: Boolean,
    dragging: Boolean,
    swiping: Boolean,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val sub = item.displaySubtitle.orEmpty()
    val playLabel = stringResource(Res.string.cd_play)
    val videoId = (item as? PlayableItem.YtMedia)?.videoId
    val offline = videoId != null && videoId in LocalAvailableOffline.current
    val label = listOfNotNull(
        if (current) stringResource(Res.string.a11y_now_playing) else null,
        item.displayTitle,
        item.displayDuration?.let { spokenLength(item.durationMs, it) },
        item.displaySubtitle,
        if (offline) stringResource(Res.string.a11y_downloaded) else null,
    ).joinToString(", ")
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                when {
                    dragging -> Modifier.shadow(4.dp).background(DesignColors.SurfaceElevated)
                    swiping -> Modifier.background(DesignColors.Surface)
                    else -> Modifier
                },
            )
            .then(if (current) Modifier.background(DesignColors.SurfaceElevated) else Modifier)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .then(modifier)
            .clickable(role = Role.Button, onClickLabel = playLabel) { coordinator.player.playAt(index) }
            .a11yRowLabel(label)
            .padding(end = 8.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier
            .align(Alignment.CenterVertically)
            .size(width = 48.dp, height = 56.dp)
            .pointerInput(dragState, index) {
                detectDragGestures(
                    onDragStart = { dragState.start(index) },
                    onDragEnd = dragState::end,
                    onDragCancel = dragState::end,
                ) { change, amount ->
                    change.consume()
                    dragState.drag(amount.y)
                }
            },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.DragHandle, null, Modifier.size(26.dp), tint = DesignColors.InkSoft) }
        Box(
            Modifier.size(if (large) 56.dp else 48.dp).clip(RoundedCornerShape(6.dp)).a11ySilent(),
            contentAlignment = Alignment.Center,
        ) {
            ArtImage(item.displayThumbnailUrl, RoundedCornerShape(6.dp)) {
                ThumbPlaceholder(Icons.Outlined.Image, 18.dp)
            }
            if (offline) AvailableOfflineMark(Modifier.align(Alignment.TopStart))
        }
        Column(Modifier.weight(1f).a11ySilent()) {
            Text(
                item.displayTitle,
                style = TextStyle(
                    fontSize = if (large) 15.sp else 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DesignColors.Ink,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (sub.isNotEmpty()) {
                Text(
                    sub,
                    style = TextStyle(fontSize = if (large) 13.sp else 11.sp, color = DesignColors.InkSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = if (large) 4.dp else 2.dp),
                )
            }
        }
        item.displayDuration?.let { Text(it, color = DesignColors.InkSecondary, fontSize = 12.sp, modifier = Modifier.a11ySilent()) }
        Box {
            ActionIcon(
                Icons.Default.MoreVert,
                stringResource(Res.string.cd_more),
                hitSize = 48.dp,
                tint = DesignColors.IconDots,
                onClick = { menuOpen = true },
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                queueItemActions(coordinator, index, item, current).entries.forEach { (label, action) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            menuOpen = false
                            action()
                        },
                    )
                }
            }
        }
    }
}

/** A queue row's menu (the legacy app's queue item menu): a local file gets the song actions, a YouTube
 *  video the video ones; both can jump next in line or leave the queue. */
@Composable
private fun queueItemActions(coordinator: PlaybackCoordinator, index: Int, item: PlayableItem, current: Boolean): ItemActions {
    val player = coordinator.player
    val playNext = stringResource(Res.string.queue_next)
    val removeFromQueue = stringResource(Res.string.remove_from_queue)
    val addToPlaylistLabel = stringResource(Res.string.menu_add_to_playlist)
    val shareLabel = stringResource(Res.string.cd_share)
    val song by produceState<MediaStoreItem?>(null, item) {
        val mediaId = (item as? PlayableItem.LocalMedia)?.mediaId ?: return@produceState
        value = coordinator.graph.mediaStore?.findItem(mediaId)
    }
    val addSongToPlaylist = LocalAddToPlaylist.current
    val goToGroup = LocalGoToLibraryGroup.current
    val goToArtist = stringResource(Res.string.menu_go_to_artist)
    val goToAlbum = stringResource(Res.string.menu_go_to_album)
    val shareYoutube = LocalShareYoutube.current
    val own = LocalOwnLibrary.current
    val mode = LocalAppMode.current
    val downloadLauncher = LocalDownloadLauncher.current
    val startRadio = stringResource(Res.string.menu_start_radio)
    val download = stringResource(Res.string.cd_download)
    return ItemActions(
        buildList {
            val video = coordinator.downloadable(item)
            if (video != null) add(startRadio to { coordinator.playNow(video) })
            if (!current) {
                add(
                    playNext to { player.moveToPlayNext(index) },
                )
            }
            when (item) {
                is PlayableItem.LocalMedia -> song?.let { local ->
                    if (addSongToPlaylist != null) add(addToPlaylistLabel to { addSongToPlaylist(local) })
                    if (goToGroup != null) {
                        add(goToArtist to { goToGroup(LibraryGroupKind.Artist, local) })
                        add(goToAlbum to { goToGroup(LibraryGroupKind.Album, local) })
                    }
                }
                is PlayableItem.YtMedia -> {
                    if (own != null && video != null) add(addToPlaylistLabel to { own.addToPlaylist(mode, listOf(video)) })
                    if (video != null && downloadLauncher != null) add(download to { downloadLauncher.launch(video) })
                    if (shareYoutube != null) add(shareLabel to { shareYoutube(YtFeedItem.KIND_VIDEO, item.videoId) })
                }
            }
            add(removeFromQueue to { player.removeAt(index) })
        },
    )
}

/** The play button shows Pause while playback is wanted, but not once the track has ended. */
fun PlaybackStatus.showsPause(): Boolean = playWhenReady && !state.isEnded()
