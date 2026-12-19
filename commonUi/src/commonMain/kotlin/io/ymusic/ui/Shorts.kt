package io.ymusic.ui

import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.YtSection
import io.ymusic.dynamicengine.yt.extractChannelDetail
import kmpcommon.log.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import projectcommon.error.errorCode

private const val ShortsChannels = 8

/**
 * The Shorts tab's page: the newest Shorts of the channels the user follows or has saved videos
 * from, one channel after another. The engine reads Shorts only from a channel's Shorts tab.
 */
internal suspend fun shortsFeed(graph: AppGraph, continuation: String?, log: Logger?): YtFeedPage = coroutineScope {
    if (continuation != null) return@coroutineScope YtFeedPage(sections = emptyList())
    val engines = graph.engines
    val channels = LinkedHashSet<String>()
    var partial: String? = null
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
            partial = e.errorCode() ?: "E28011"
        }
    }
    channels += graph.ownLibrary?.channelUrls(AppMode.Video).orEmpty()
    val picked = channels.shuffled().take(ShortsChannels)
    val results = picked.map { url ->
        async {
            try {
                Result.success(channelShorts(graph, url, log))
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                log?.log(Logger.Level.WARN, "shorts: channel failed", e)
                Result.failure(e)
            }
        }
    }.awaitAll()
    val failure = results.firstNotNullOfOrNull { it.exceptionOrNull() }
    val lists = results.mapNotNull { it.getOrNull() }.filter { it.isNotEmpty() }
    if (lists.isEmpty() && failure != null) throw failure
    val longest = lists.maxOfOrNull { it.size } ?: 0
    val mixed = (0 until longest).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }.distinctBy { it.id }
    YtFeedPage(
        sections = listOf(YtSection(layout = YtSection.LAYOUT_GRID, items = mixed)),
        partialErrorCode = failure?.let { it.errorCode() ?: "E28012" } ?: partial,
    )
}

private suspend fun channelShorts(graph: AppGraph, channelUrl: String, log: Logger?): List<YtFeedItem> {
    val channel = graph.engines.extractChannelDetail(channelUrl, logger = log)
    val tab = channel.pageTabs.firstNotNullOfOrNull { tab -> tab.url?.takeIf { it.substringBefore('?').endsWith("/shorts") } } ?: return emptyList()
    return graph.engines.extractChannelDetail(tab, logger = log).sections.flatMap { it.items }.filter { it.kind == YtFeedItem.KIND_VIDEO }
}
