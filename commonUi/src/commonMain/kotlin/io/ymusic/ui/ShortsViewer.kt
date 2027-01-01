package io.ymusic.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.imageloader.AsyncImage
import io.ymusic.player.LoopMode
import io.ymusic.player.PlayableItem
import io.ymusic.player.Player
import io.ymusic.player.Progress
import io.ymusic.player.pickQuality
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.cd_back
import io.ymusic.ui.resources.cd_captions
import io.ymusic.ui.resources.cd_download
import io.ymusic.ui.resources.cd_more
import io.ymusic.ui.resources.cd_pause
import io.ymusic.ui.resources.cd_play
import io.ymusic.ui.resources.cd_search
import io.ymusic.ui.resources.cd_share
import io.ymusic.ui.resources.cd_shuffle
import io.ymusic.ui.resources.download_quality
import io.ymusic.ui.resources.menu_add_to_playlist
import io.ymusic.ui.resources.menu_details_comments
import io.ymusic.ui.resources.menu_speed_pitch
import io.ymusic.ui.resources.mode_tab_shorts
import io.ymusic.ui.resources.shorts_details
import io.ymusic.ui.resources.shorts_open_channel
import io.ymusic.ui.resources.shorts_save
import io.ymusic.ui.resources.tab_home
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private const val FrameFadeMs = 180

/** What a Short starts in: 480p. */
internal const val ShortsQuality = "large"

/** A Short's quality: 480p, else the next lower one down to 240p, else the next higher one up to 1080p. */
internal fun shortsQuality(available: List<String>): String? =
    listOf(ShortsQuality, "medium", "small", "hd720", "hd1080").firstOrNull { it in available }

/**
 * Which Short is on screen and how far the pages are pulled. The pages follow the finger; let go a quarter of the
 * way, or flung, they go on to the neighbour, else back.
 */
private class ShortsPages(start: Int, private val scope: CoroutineScope) {
    var shown by mutableIntStateOf(start)
    var offset by mutableFloatStateOf(0f)
    var height = 0
    private var settling: Job? = null

    fun drag(amount: Float, last: Int) {
        settling?.cancel()
        val free = if (offset + amount < 0f) shown < last else shown > 0
        offset += if (free) amount else amount / 3f
    }

    fun release(velocity: Float, fling: Float, last: Int, onShown: (Int) -> Unit) {
        val step = when {
            offset < 0f && (offset < -height / 4f || velocity < -fling) && shown < last -> 1
            offset > 0f && (offset > height / 4f || velocity > fling) && shown > 0 -> -1
            else -> 0
        }
        slide(step, velocity, onShown)
    }

    fun slide(step: Int, velocity: Float = 0f, onShown: (Int) -> Unit = {}) {
        settling?.cancel()
        settling = scope.launch {
            animate(offset, -step * height.toFloat(), velocity, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) { value, _ -> offset = value }
            if (step != 0) {
                shown += step
                offset = 0f
                onShown(shown)
            }
        }
    }

    fun jump(index: Int) {
        settling?.cancel()
        shown = index
        offset = 0f
    }
}

/**
 * Shorts on their own screen: the picture fills it, the next and the previous one slide in under the finger, and
 * what belongs to a Short (channel, title, its actions) moves with it. A Short repeats until it is swiped away, the
 * one after it is prepared while it plays, and leaving the screen ends it.
 */
@Composable
internal fun ShortsViewer(graph: AppGraph, coordinator: PlaybackCoordinator, onClose: () -> Unit) {
    val player = coordinator.player
    val queue by player.queue.collectAsStateWithLifecycle()
    val status by player.status.collectAsStateWithLifecycle()
    val navigation = LocalPlayerNavigation.current
    val openChannel = LocalOpenChannel.current
    val scope = rememberCoroutineScope()
    val pages = remember { ShortsPages(queue.currentIndex.coerceAtLeast(0), scope) }
    val items by rememberUpdatedState(queue.items)
    var pickedQuality by rememberSaveable { mutableStateOf<String?>(null) }
    val loopBefore = remember { player.queue.value.loopMode }
    val leave: (then: () -> Unit) -> Unit = { then ->
        then()
        player.setLoopMode(loopBefore)
        player.stop()
        player.clearQueue()
    }
    val show: (Int) -> Unit = { index ->
        if (pickedQuality == null && player.config.value.preferVideoQuality.first != ShortsQuality) player.selectVideoQuality(ShortsQuality)
        player.playAt(index)
    }
    SideEffect { VideoOverlayNative.armed = false }
    PlatformBackHandler(true) { leave(onClose) }
    DisposableEffect(player) {
        val rotation = graph.videoRotation.value
        player.setLoopMode(LoopMode.One)
        player.setPreloadAhead(true)
        graph.videoRotation.value = VideoRotation.Portrait
        onDispose {
            player.setPreloadAhead(false)
            player.setLoopMode(loopBefore)
            graph.videoRotation.value = rotation
        }
    }
    val quality by player.videoQuality.collectAsStateWithLifecycle()
    LaunchedEffect(quality.options, pickedQuality) {
        if (pickedQuality != null) return@LaunchedEffect
        val wanted = shortsQuality(quality.options.map { it.quality }) ?: return@LaunchedEffect
        if (wanted != player.config.value.preferVideoQuality.first) player.selectVideoQuality(wanted)
    }
    // The queue moved without a swipe (Shuffle, a media key): the pages go where it is.
    LaunchedEffect(queue.currentIndex) {
        val step = queue.currentIndex - pages.shown
        when {
            queue.currentIndex < 0 || step == 0 -> Unit
            step == 1 || step == -1 -> pages.slide(step)
            else -> pages.jump(queue.currentIndex)
        }
    }
    val current = queue.currentItem
    val pictureReady = rememberPictureReady(player, current, showsAudioOnly(player))
    val avatars by graph.shortsAvatars.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionDown, Key.PageDown -> {
                    if (pages.shown < items.lastIndex) pages.slide(1, onShown = show)
                    true
                }
                Key.DirectionUp, Key.PageUp -> {
                    if (pages.shown > 0) pages.slide(-1, onShown = show)
                    true
                }
                else -> false
            }
        },
    ) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds()
                .onSizeChanged { pages.height = it.height }
                .pointerInput(Unit) { detectTapGestures { player.togglePlay() } }
                .pointerInput(Unit) {
                    val fling = 600.dp.toPx()
                    val tracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = { tracker.resetTracking() },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            pages.drag(amount, items.lastIndex)
                        },
                        onDragEnd = { pages.release(tracker.calculateVelocity().y, fling, items.lastIndex, show) },
                        onDragCancel = { pages.release(0f, fling, items.lastIndex, show) },
                    )
                },
        ) {
            PlayerSurfaceHole(
                player,
                graph.playerSurface,
                current?.displayThumbnailUrl,
                Modifier.fillMaxSize().graphicsLayer { translationY = (queue.currentIndex - pages.shown) * size.height + pages.offset },
                wave = false,
                settings = graph.settings,
                cover = true,
            )
            for (index in pages.shown - 1..pages.shown + 1) {
                val item = queue.items.getOrNull(index) ?: continue
                key(index) {
                    ShortPage(
                        coordinator,
                        item,
                        avatar = avatars[item.videoId],
                        picture = index == queue.currentIndex && pictureReady,
                        onOpenChannel = { url, title -> leave { openChannel(url, title) } },
                        onQuality = { pickedQuality = it },
                        modifier = Modifier.fillMaxSize().graphicsLayer { translationY = (index - pages.shown) * size.height + pages.offset },
                    )
                }
            }
            BufferingIndicator(status)
            if (!status.showsPause() && !status.isBufferingOrLoading() && status.error == null) PausedMark()
            status.error?.let { PlaybackErrorText(graph, it, overlayVisible = false, controlsStrip = 96.dp) }
            PlayerCaptionOverlay(graph, player, overlayVisible = false, controlsStrip = 160.dp)
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionIcon(Icons.AutoMirrored.Default.ArrowBack, stringResource(Res.string.cd_back), hitSize = 48.dp, tint = Color.White, onClick = { leave(onClose) })
                Text(
                    stringResource(Res.string.mode_tab_shorts),
                    style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White),
                    modifier = Modifier.padding(start = 4.dp).semantics { heading() },
                )
            }
            ShortsProgress(player, Modifier.align(Alignment.BottomCenter))
        }
        Column(
            Modifier.fillMaxWidth().background(DesignColors.Surface)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
        ) {
            HorizontalDivider(color = DesignColors.Divider)
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
                BottomBarItem(Icons.Outlined.Home, stringResource(Res.string.tab_home), false) { leave(navigation.home) }
                BottomBarItem(Icons.Outlined.Search, stringResource(Res.string.cd_search), false) { leave(navigation.search) }
                BarPlayButton(
                    if (status.showsPause()) BarPlayState.Playing else BarPlayState.Waiting,
                    label = stringResource(if (status.showsPause()) Res.string.cd_pause else Res.string.cd_play),
                    onClick = { player.togglePlay() },
                )
                BottomBarItem(Icons.Outlined.Shuffle, stringResource(Res.string.cd_shuffle), false) {
                    val others = items.indices.filter { it != pages.shown }
                    if (others.isNotEmpty()) show(others.random())
                }
                graph.castButton?.invoke(Modifier.size(48.dp))
            }
        }
    }
}

/** The whole of an upright picture's place is filled and its sides are lost; any other picture shows whole. */
private val CoverUpright = object : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor =
        (if (srcSize.width < srcSize.height) ContentScale.Crop else ContentScale.Fit).computeScaleFactor(srcSize, dstSize)
}

/** A Short's first frame, laid out as its video will be, on black while it loads or when there is none. */
@Composable
private fun FirstFrame(videoId: String?, modifier: Modifier) {
    val loader = LocalImageLoader.current
    Box(modifier.background(Color.Black)) {
        if (loader != null && videoId != null) {
            AsyncImage(loader, "https://i.ytimg.com/vi/$videoId/frame0.jpg", null, Modifier.fillMaxSize(), contentScale = CoverUpright)
        }
    }
}

/** One Short's page: its first frame until the video shows, then what belongs to it over the video. */
@Composable
private fun ShortPage(
    coordinator: PlaybackCoordinator,
    item: PlayableItem,
    avatar: String?,
    picture: Boolean,
    onOpenChannel: (url: String, title: String) -> Unit,
    onQuality: (String) -> Unit,
    modifier: Modifier,
) {
    val own = LocalOwnLibrary.current
    val share = LocalShareYoutube.current
    val feedItem = coordinator.downloadable(item)
    val channelUrl = (item as? PlayableItem.YtMedia)?.channelUrl
    var detailsOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        val frame by animateFloatAsState(if (picture) 0f else 1f, if (picture) tween(FrameFadeMs) else snap())
        if (frame > 0f) FirstFrame(item.videoId, Modifier.fillMaxSize().graphicsLayer { alpha = frame })
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.4f).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))))
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 76.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item.displaySubtitle?.takeIf { it.isNotBlank() }?.let { channel ->
                Row(
                    Modifier.then(if (channelUrl != null) Modifier.clickable { onOpenChannel(channelUrl, channel) } else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.24f)), contentAlignment = Alignment.Center) {
                        ArtImage(avatar, CircleShape) {
                            Text(channel.take(1).uppercase(), style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White))
                        }
                    }
                    Text(channel, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(item.displayTitle, style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = Color.White), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (feedItem != null) {
                RailButton(Icons.Outlined.Info, stringResource(Res.string.shorts_details), stringResource(Res.string.menu_details_comments)) { detailsOpen = true }
                if (own != null) {
                    RailButton(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(Res.string.shorts_save), stringResource(Res.string.menu_add_to_playlist)) {
                        own.addToPlaylist(AppMode.Video, listOf(feedItem))
                    }
                }
                if (share != null) {
                    RailButton(Icons.Outlined.Share, stringResource(Res.string.cd_share), stringResource(Res.string.cd_share)) { share(YtFeedItem.KIND_VIDEO, feedItem.id) }
                }
            }
            ShortsMore(coordinator, feedItem, channelUrl?.let { url -> { onOpenChannel(url, item.displaySubtitle.orEmpty()) } }, onQuality)
        }
    }
    if (detailsOpen && feedItem != null) {
        VideoDetailsDialog(
            coordinator.graph,
            feedItem.id,
            onOpenChannel = { url, title -> detailsOpen = false; onOpenChannel(url, title) },
            onDismiss = { detailsOpen = false },
        )
    }
}

/** One of a Short's actions at its right edge: the icon over its name. */
@Composable
private fun RailButton(icon: ImageVector, name: String, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ActionIcon(icon, label, iconSize = 28.dp, hitSize = 48.dp, tint = Color.White, onClick = onClick)
        Text(name, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White), modifier = Modifier.a11ySilent())
    }
}

/** The rest of what a Short can do: download it, its quality, captions, speed, and its channel. */
@Composable
private fun ShortsMore(coordinator: PlaybackCoordinator, feedItem: YtFeedItem?, onOpenChannel: (() -> Unit)?, onQuality: (String) -> Unit) {
    val player = coordinator.player
    val downloads = LocalDownloadLauncher.current
    var open by remember { mutableStateOf(false) }
    var qualityOpen by remember { mutableStateOf(false) }
    var captionsOpen by remember { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    val choices = qualityChoices(player)
    val captions by player.captions.collectAsStateWithLifecycle()
    val config by player.config.collectAsStateWithLifecycle()
    Box {
        RailButton(Icons.Default.MoreVert, stringResource(Res.string.cd_more), stringResource(Res.string.cd_more)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.width(MoreMenuWidth)) {
            if (downloads != null && feedItem != null) {
                MoreMenuItem(Icons.Outlined.FileDownload, stringResource(Res.string.cd_download)) { open = false; downloads.launch(feedItem) }
            }
            if (choices != null) {
                MoreMenuItem(Icons.Outlined.HighQuality, stringResource(Res.string.download_quality), value = choices.label, submenu = true) { open = false; qualityOpen = true }
            }
            if (captions.offersCaptions(config.captionVisible)) {
                MoreMenuItem(Icons.Default.ClosedCaption, stringResource(Res.string.cd_captions)) { open = false; captionsOpen = true }
            }
            MoreMenuItem(Icons.Outlined.Speed, stringResource(Res.string.menu_speed_pitch)) { open = false; speedOpen = true }
            if (onOpenChannel != null) {
                MoreMenuItem(Icons.Outlined.AccountCircle, stringResource(Res.string.shorts_open_channel)) { open = false; onOpenChannel() }
            }
        }
        if (choices != null) {
            QualityMenu(
                qualityOpen,
                choices.options,
                choices.selectedId,
                onSelect = { id -> qualityOpen = false; onQuality(id); player.pickQuality(id) },
                onDismiss = { qualityOpen = false },
            )
        }
    }
    if (captionsOpen) CaptionToggle(player, coordinator.graph.settings, Color.White, menuOnly = true, onDismiss = { captionsOpen = false })
    if (speedOpen) PlaybackFxSheet(player, onDismiss = { speedOpen = false })
}

@Composable
private fun BoxScope.PausedMark() {
    Box(Modifier.align(Alignment.Center).size(84.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).a11ySilent(), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.PlayArrow, null, Modifier.size(44.dp), tint = Color.White)
    }
}

/**
 * How far the Short has played, as a line along the bottom edge. A finger on it makes it thicker and moves the
 * position, with the time above it.
 */
@Composable
private fun ShortsProgress(player: Player, modifier: Modifier) {
    val progress by player.progress.collectAsStateWithLifecycle()
    var scrub by remember { mutableStateOf<Float?>(null) }
    val duration by rememberUpdatedState(progress.durationMs)
    Box(
        modifier.fillMaxWidth().height(28.dp).pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { start -> scrub = (start.x / size.width).coerceIn(0f, 1f) },
                onHorizontalDrag = { change, _ ->
                    change.consume()
                    scrub = (change.position.x / size.width).coerceIn(0f, 1f)
                },
                onDragEnd = {
                    scrub?.let { if (duration > 0) player.seekTo((it * duration).toLong()) }
                    scrub = null
                },
                onDragCancel = { scrub = null },
            )
        }.a11ySilent(),
        contentAlignment = Alignment.BottomStart,
    ) {
        val at = scrub
        val fraction = at ?: if (progress.durationMs > 0) (progress.positionMs.toFloat() / progress.durationMs).coerceIn(0f, 1f) else 0f
        val thickness = if (at != null) 6.dp else 3.dp
        if (at != null) {
            Text(
                scrubLabel(progress, at),
                style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White),
                modifier = Modifier.align(Alignment.TopCenter).graphicsLayer { translationY = -28.dp.toPx() },
            )
        }
        Box(Modifier.fillMaxWidth().height(thickness).background(Color.White.copy(alpha = 0.28f)))
        Box(Modifier.fillMaxWidth(fraction).height(thickness).background(DesignColors.Accent))
    }
}

private fun scrubLabel(progress: Progress, fraction: Float): String {
    val at = progress.copy(positionMs = (fraction * progress.durationMs).toLong())
    return listOfNotNull(at.progressLabel, at.durationLabel).joinToString(" / ")
}
