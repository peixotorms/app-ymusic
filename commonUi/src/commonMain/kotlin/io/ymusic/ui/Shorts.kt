package io.ymusic.ui

import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.extractShortsFeed
import io.ymusic.player.QueueSource
import kmpcommon.log.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update

/** The Shorts tab's page, from YouTube's own Shorts feed. Each channel's picture is kept for the Shorts screen. */
internal suspend fun shortsFeed(graph: AppGraph, continuation: String?, log: Logger?): YtFeedPage {
    val page = graph.engines.extractShortsFeed(continuation, log)
    val avatars = HashMap<String, String>()
    for (short in page.sections.flatMap { it.items }) short.channelThumbs.largestThumbUrl()?.let { avatars[short.id] = it }
    graph.shortsAvatars.update { known -> if (continuation == null) avatars else known + avatars }
    return page
}

/** Goes on with the Shorts feed from [continuation] as the Shorts screen nears the end of what the tab had loaded. */
internal class ShortsQueueSource(
    private val graph: AppGraph,
    private var continuation: String?,
    queued: Collection<String>,
    private val log: Logger?,
) : QueueSource {
    override val totalCount: Int? = null
    private val seen = HashSet(queued)

    override suspend fun loadMore(): QueueSource.Page {
        val token = continuation ?: return QueueSource.Page(emptyList(), hasMore = false)
        val page = try {
            shortsFeed(graph, token, log)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            log?.log(Logger.Level.WARN, "shorts: next page failed", e)
            throw e
        }
        continuation = page.continuation
        val items = page.sections.flatMap { it.items }
            .filter { it.kind == YtFeedItem.KIND_VIDEO && seen.add(it.id) }
            .map { it.toYtMedia() }
        return QueueSource.Page(items, hasMore = continuation != null)
    }
}
