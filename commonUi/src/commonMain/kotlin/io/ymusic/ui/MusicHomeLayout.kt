package io.ymusic.ui

import io.ymusic.dynamicengine.DynamicEngineManager
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtFeedPage
import io.ymusic.dynamicengine.yt.YtSection
import io.ymusic.dynamicengine.yt.extractMusicExplore
import io.ymusic.dynamicengine.yt.extractMusicHome
import kmpcommon.log.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import projectcommon.error.errorCode
import projectcommon.error.runSuspendCatching

suspend fun expandedMusicHome(
    continuation: String? = null,
    logger: Logger? = null,
    fetch: suspend (String?) -> YtFeedPage,
): YtFeedPage {
    val first = fetch(continuation)
    val token = first.continuation ?: return first
    if (continuation != null) return first
    return try {
        val second = withTimeout(5_000) { fetch(token) }
        first.copy(
            sections = appendFeedSections(first.sections, second.sections),
            continuation = second.continuation,
            partialErrorCode = second.partialErrorCode ?: first.partialErrorCode,
        )
    } catch (error: Exception) {
        if (error is TimeoutCancellationException) currentCoroutineContext().ensureActive()
        else if (error is CancellationException) throw error
        logger?.log(Logger.Level.WARN, "Music Home expansion failed", error)
        first.copy(partialErrorCode = error.errorCode() ?: if (error is TimeoutCancellationException) Pager.TIMEOUT_CODE else "E20032")
    }
}

private const val ExploreMore = "ymusic-explore:"

/** A page of YT Music's Explore tab: the music home feed, then the Explore page's shelves once it runs out. */
internal suspend fun DynamicEngineManager.musicExplorePage(continuation: String?, refresh: Boolean = false, logger: Logger? = null): YtFeedPage {
    if (continuation != null && continuation.startsWith(ExploreMore)) {
        val page = extractMusicExplore(continuation.removePrefix(ExploreMore).ifEmpty { null }, logger)
        return page.copy(
            sections = page.sections.filter { it.layout != YtSection.LAYOUT_TAGS },
            chips = emptyList(),
            continuation = page.continuation?.let { ExploreMore + it },
        )
    }
    val page = expandedMusicHome(continuation, logger) { extractMusicHome(it, logger, refresh = refresh && it == null) }
    return page.copy(chips = emptyList(), continuation = page.continuation ?: ExploreMore)
}

/**
 * The Explore tab's shelves at once, arranged as the phone shows them, for a surface that cannot ask for more as it is
 * scrolled (the car). Pages that do not come within [EXPLORE_WAIT_MS] are left out; only the first is needed.
 */
suspend fun DynamicEngineManager.musicExploreShelves(logger: Logger? = null): List<YtSection> = coroutineScope {
    val explore = async {
        withTimeoutOrNull(EXPLORE_WAIT_MS) {
            runSuspendCatching { musicExplorePage(ExploreMore, logger = logger).sections }
                .onFailure { logger?.log(Logger.Level.WARN, "the Explore page did not load", it) }
                .getOrNull()
        }.orEmpty()
    }
    val first = musicExplorePage(null, logger = logger)
    var sections = first.sections
    withTimeoutOrNull(EXPLORE_WAIT_MS) {
        var next = first.continuation
        while (next != null && !next.startsWith(ExploreMore)) {
            val token = next
            val page = runSuspendCatching { musicExplorePage(token, logger = logger) }
                .onFailure { logger?.log(Logger.Level.WARN, "a page of the music home feed did not load", it) }
                .getOrNull() ?: break
            sections = appendFeedSections(sections, page.sections)
            next = page.continuation
        }
    }
    musicExploreSections(sections + explore.await())
}

private const val EXPLORE_WAIT_MS = 5_000L

private enum class MusicHomeGroup {
    Fresh,
    Mixes,
    Playlists,
    NewReleases,
    Covers,
    Videos,
    Albums,
    Featured,
    Community,
    Other,
    ListenAgain,
}

private fun homeWords(text: String?): String = text.orEmpty().lowercase()
    .replace("&", " and ").replace("favourites", "favorites")
    .replace(Regex("[^a-z0-9]+"), " ").trim()

private fun homeGroup(section: YtSection): MusicHomeGroup = when (homeWords(section.header?.title)) {
    "fresh finds and old favorites", "fresh finds old favorites", "fresh finds", "old favorites" -> MusicHomeGroup.Fresh
    "mixed for you", "made for you" -> MusicHomeGroup.Mixes
    "from your library", "your library", "playlists" -> MusicHomeGroup.Playlists
    "new releases", "new releases for you", "new albums and singles" -> MusicHomeGroup.NewReleases
    "covers and remixes", "covers remixes" -> MusicHomeGroup.Covers
    "music videos for you" -> MusicHomeGroup.Videos
    "albums for you" -> MusicHomeGroup.Albums
    "featured playlists for you", "featured playlists" -> MusicHomeGroup.Featured
    "from the community", "from your community" -> MusicHomeGroup.Community
    "listen again" -> MusicHomeGroup.ListenAgain
    else -> MusicHomeGroup.Other
}

private fun musicItemKey(item: YtFeedItem): String = item.kind + ":" +
    if (item.kind == YtFeedItem.KIND_PLAYLIST) item.id.removePrefix("VL") else item.id

private fun likedMusic(item: YtFeedItem): Boolean = item.kind == YtFeedItem.KIND_PLAYLIST &&
    (item.id.removePrefix("VL") == "LM" || homeWords(item.title) in setOf("liked music", "your likes"))

private fun supermix(item: YtFeedItem): Boolean = homeWords(item.title) in setOf("my supermix", "your supermix", "supermix")

private fun freshRank(item: YtFeedItem): Int = when {
    likedMusic(item) -> 0
    homeWords(item.title) in setOf("new release mix", "new releases mix") -> 1
    homeWords(item.title) == "discover mix" -> 2
    homeWords(item.title) == "replay mix" -> 3
    else -> 4
}

private fun mixRank(item: YtFeedItem): Int = when {
    supermix(item) -> 0
    else -> Regex("my mix ([0-9]+)").matchEntire(homeWords(item.title))?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
}

/** Personalized items stay server-owned; unknown or renamed shelves retain their relative order. */
fun musicHomeSections(sections: List<YtSection>, playlistsTitle: String): List<YtSection> {
    val groups = sections.groupBy(::homeGroup)
    val fresh = groups[MusicHomeGroup.Fresh].orEmpty()
    val mixes = groups[MusicHomeGroup.Mixes].orEmpty()
    val listen = groups[MusicHomeGroup.ListenAgain].orEmpty()
    fun merged(source: List<YtSection>, items: List<YtFeedItem> = source.flatMap { it.items }): YtSection? {
        val first = source.firstOrNull() ?: return null
        val unique = items.distinctBy(::musicItemKey)
        if (unique.isEmpty()) return null
        return first.copy(items = unique, collapsible = source.any { it.collapsible } || unique.size > 12)
    }
    val mixItems = (mixes.flatMap { it.items } + listen.flatMap { it.items }.filter(::supermix)).sortedBy(::mixRank)
    val freshItems = (fresh.flatMap { it.items } + listen.flatMap { it.items }.filter(::likedMusic)).sortedBy(::freshRank)
    val supermixIds = mixItems.filter(::supermix).map(::musicItemKey).toSet()
    return buildList {
        merged(fresh + mixes, freshItems + mixItems)?.let { section ->
            add(section.copy(header = section.header?.copy(ctaText = null, ctaToken = null, ctaDeeplink = null, ctaAction = null)))
        }
        val library = groups[MusicHomeGroup.Playlists].orEmpty()
        merged(library, library.flatMap { it.items }.filter { it.kind == YtFeedItem.KIND_PLAYLIST && !it.album })?.let { section ->
            add(section.copy(header = section.header?.copy(title = playlistsTitle, titleKey = null, ctaText = null, ctaToken = null, ctaDeeplink = null, ctaAction = null)))
        }
        for (group in listOf(MusicHomeGroup.NewReleases, MusicHomeGroup.Covers, MusicHomeGroup.Videos, MusicHomeGroup.Albums, MusicHomeGroup.Featured, MusicHomeGroup.Community)) {
            merged(groups[group].orEmpty())?.let(::add)
        }
        addAll(groups[MusicHomeGroup.Other].orEmpty())
        val hasMixSection = fresh.isNotEmpty() || mixes.isNotEmpty()
        merged(listen, listen.flatMap { it.items }.filterNot { hasMixSection && (likedMusic(it) || supermix(it) || musicItemKey(it) in supermixIds) })?.let(::add)
    }
}

/** The shelves Explore leaves out: the account's own playlists, which the Home tab lists, and what the user does not want there. */
private val NOT_IN_EXPLORE = setOf(MusicHomeGroup.Playlists, MusicHomeGroup.Albums, MusicHomeGroup.Community)

/** Explore's arrangement: the home shelves without those [NOT_IN_EXPLORE], and without artists. */
fun musicExploreSections(sections: List<YtSection>): List<YtSection> = musicHomeSections(
    sections.filter { homeGroup(it) !in NOT_IN_EXPLORE }
        .map { section -> section.copy(items = section.items.filter { it.kind != YtFeedItem.KIND_CHANNEL }) }
        .filter { it.items.isNotEmpty() },
    "",
)
