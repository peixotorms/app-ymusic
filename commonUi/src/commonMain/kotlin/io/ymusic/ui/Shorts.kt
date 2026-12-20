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
import projectcommon.error.TechnicalException
import projectcommon.error.errorCode

private const val ShortsChannels = 8

private class ChannelShorts(val shorts: List<YtFeedItem>, val avatar: String?)

/**
 * The Shorts tab's page: the newest Shorts of the channels the user follows or has saved videos from, one channel
 * after another. The engine reads Shorts only from a channel's Shorts tab. A channel that cannot be read is left
 * out; reading fails only when it leaves no Shorts at all. Each channel's picture is kept for the Shorts screen.
 */
internal suspend fun shortsFeed(graph: AppGraph, continuation: String?, log: Logger?): YtFeedPage = coroutineScope {
    if (continuation != null) return@coroutineScope YtFeedPage(sections = emptyList())
    val engines = graph.engines
    val channels = LinkedHashSet<String>()
    var failure: Exception? = null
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
            failure = e.coded("E28011", "the subscriptions could not be read")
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
                Result.failure(e.coded("E28012", "a channel's Shorts could not be read"))
            }
        }
    }.awaitAll()
    val read = results.mapNotNull { it.getOrNull() }.filter { it.shorts.isNotEmpty() }
    val longest = read.maxOfOrNull { it.shorts.size } ?: 0
    val mixed = (0 until longest).flatMap { i -> read.mapNotNull { it.shorts.getOrNull(i) } }.distinctBy { it.id }
    if (mixed.isEmpty()) (results.firstNotNullOfOrNull { it.exceptionOrNull() } ?: failure)?.let { throw it }
    val avatars = HashMap<String, String>()
    for (channel in read) channel.avatar?.let { avatar -> channel.shorts.forEach { avatars[it.id] = avatar } }
    graph.shortsAvatars.value = avatars
    YtFeedPage(sections = listOf(YtSection(layout = YtSection.LAYOUT_GRID, items = mixed)))
}

private fun Exception.coded(code: String, what: String): Exception = if (errorCode() != null) this else TechnicalException(code, what, cause = this)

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
