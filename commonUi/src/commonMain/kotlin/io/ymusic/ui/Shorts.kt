package io.ymusic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.extractChannelDetail
import io.ymusic.ui.resources.Res
import io.ymusic.ui.resources.shorts_empty
import kmpcommon.log.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import projectcommon.error.errorCode

private const val ShortsChannels = 8

/** A mix of Shorts, each channel's picture by the id of its Shorts, and why there are none if reading failed. */
internal class ShortsFeed(val shorts: List<YtFeedItem>, val avatars: Map<String, String>, val errorCode: String?)

private class ChannelShorts(val shorts: List<YtFeedItem>, val avatar: String?)

/**
 * The newest Shorts of the channels the user follows or has saved videos from, one channel after another. The
 * engine reads Shorts only from a channel's Shorts tab. A channel that cannot be read is left out; reading counts
 * as failed only when it leaves no Shorts at all.
 */
internal suspend fun shortsFeed(graph: AppGraph, log: Logger?): ShortsFeed = coroutineScope {
    val engines = graph.engines
    val channels = LinkedHashSet<String>()
    var failure: String? = null
    if (graph.account.signedIn.value) {
        try {
            engines.extractChannelDetail("/feed/subscriptions", logger = log).sections
                .flatMap { it.items }
                .filter { it.kind == YtFeedItem.KIND_CHANNEL }
                .mapNotNullTo(channels) { it.url }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            log?.log(Logger.Level.WARN, "shorts: subscriptions failed", e)
            failure = e.errorCode() ?: "E28011"
        }
    }
    channels += graph.ownLibrary?.channelUrls(AppMode.Video).orEmpty()
    val results = channels.shuffled().take(ShortsChannels).map { url ->
        async {
            try {
                Result.success(channelShorts(graph, url, log))
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                log?.log(Logger.Level.WARN, "shorts: channel failed: $url", e)
                Result.failure(e)
            }
        }
    }.awaitAll()
    results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { failure = it.errorCode() ?: "E28012" }
    val read = results.mapNotNull { it.getOrNull() }.filter { it.shorts.isNotEmpty() }
    val longest = read.maxOfOrNull { it.shorts.size } ?: 0
    val mixed = (0 until longest).flatMap { i -> read.mapNotNull { it.shorts.getOrNull(i) } }.distinctBy { it.id }
    val avatars = HashMap<String, String>()
    for (channel in read) channel.avatar?.let { avatar -> channel.shorts.forEach { avatars[it.id] = avatar } }
    ShortsFeed(mixed, avatars, failure.takeIf { mixed.isEmpty() })
}

private suspend fun channelShorts(graph: AppGraph, channelUrl: String, log: Logger?): ChannelShorts {
    val channel = graph.engines.extractChannelDetail(channelUrl, logger = log)
    val tab = channel.pageTabs.firstNotNullOfOrNull { tab -> tab.url?.takeIf { it.substringBefore('?').endsWith("/shorts") } }
        ?: return ChannelShorts(emptyList(), null)
    val name = channel.pageHeader?.title
    val shorts = graph.engines.extractChannelDetail(tab, logger = log).sections.flatMap { it.items }
        .filter { it.kind == YtFeedItem.KIND_VIDEO }
        .map { it.copy(channelTitle = it.channelTitle ?: name, channelUrl = it.channelUrl ?: channelUrl) }
    return ChannelShorts(shorts, channel.pageHeader?.thumbs?.largestThumbUrl())
}

/**
 * The Shorts tab: it reads a fresh mix and starts the first Short at once on the Shorts screen; there is no list to
 * pick from. [onLeave] runs when that screen is left, so the tab does not start over under it.
 */
@Composable
internal fun ShortsTab(graph: AppGraph, coordinator: PlaybackCoordinator, onLeave: () -> Unit) {
    val log = remember { graph.logger?.fork("ModeVideoShorts") }
    var started by rememberSaveable {
        mutableStateOf(graph.pip.nowPlayingOpen.value && graph.modes.isUntracked(coordinator.player.queue.value.queueId))
    }
    var attempt by remember { mutableIntStateOf(0) }
    var unread by remember { mutableStateOf<ShortsFeed?>(null) }
    LaunchedEffect(attempt) {
        if (started) return@LaunchedEffect
        unread = null
        val feed = shortsFeed(graph, log)
        if (feed.shorts.isEmpty()) {
            unread = feed
            return@LaunchedEffect
        }
        graph.shortsAvatars.value = feed.avatars
        graph.modes.pendingUntracked = true
        coordinator.playAll(feed.shorts)
        graph.pip.nowPlayingOpen.value = true
        started = true
    }
    LaunchedEffect(started) {
        if (!started) return@LaunchedEffect
        graph.pip.nowPlayingOpen.first { !it }
        onLeave()
    }
    val feed = unread
    val code = feed?.errorCode
    when {
        feed == null -> Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        code != null -> ErrorState(code) { attempt++ }
        else -> EmptyState(stringResource(Res.string.shorts_empty), onReload = { attempt++ })
    }
}
