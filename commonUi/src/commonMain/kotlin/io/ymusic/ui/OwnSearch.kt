package io.ymusic.ui

import io.ymusic.ui.ownlibrary.OwnItem
import io.ymusic.ui.ownlibrary.OwnLibraryStore
import io.ymusic.ui.ownlibrary.OwnList
import io.ymusic.ui.ownlibrary.OwnListKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A song of the user's own, and the first of the lists it is in: Liked, then Kids, then the playlists. */
class OwnSong(val item: OwnItem, val list: OwnList)

/** What the user's own music and radio stations hold for a search, each in the order its list has. */
class OwnMatches(val songs: List<OwnSong>, val lists: List<OwnList>, val stations: List<RadioStation>)

/** The music among the user's own lists, and the stations, that carry every word of [query]. */
suspend fun AppGraph.searchOwn(query: String): OwnMatches {
    val words = searchWords(query)
    if (words.isEmpty()) return OwnMatches(emptyList(), emptyList(), emptyList())
    fun matches(text: String): Boolean = searchWords(text).let { had -> words.all { word -> had.any { it.startsWith(word) } } }
    return OwnMatches(
        songs = ownSongs().filter { matches(it.item.title + " " + it.item.artist.orEmpty()) }.take(MAX_OWN_SONGS),
        lists = ownMusicLists().filter { it.kind == OwnListKind.Playlist && matches(it.name) },
        stations = radio.value.flatMap { it.stations }.filter { matches(it.name) },
    )
}

private suspend fun AppGraph.ownMusicLists(): List<OwnList> =
    ownLibrary?.lists(AppMode.Music).orEmpty().filter { !it.hidden }.sortedBy { it.kind.ordinal }

private suspend fun AppGraph.ownSongs(): List<OwnSong> {
    val store = ownLibrary ?: return emptyList()
    return ownMusicLists().flatMap { list -> store.items(list.id).map { OwnSong(it, list) } }.distinctBy { it.item.videoId }
}

/**
 * Plays what the user already has for a spoken [query]: "my liked music" and "kids music", then a song or an artist
 * of theirs, a playlist by its name, a radio station by its name. A query that names a radio looks at the stations
 * first. False when nothing of theirs is called that.
 */
suspend fun PlaybackCoordinator.playOwn(query: String, focus: SearchFocus = SearchFocus.Any): Boolean {
    val words = searchWords(query).dropWhile { it in LEADING_WORDS }
    if (words.isEmpty()) return false
    val asked = words.joinToString(" ")
    if (asked in LIKED_PHRASES) return playOwnList(OwnLibraryStore.fixedListId(AppMode.Music, OwnListKind.Liked))
    if (asked in KIDS_PHRASES) return playOwnList(OwnLibraryStore.fixedListId(AppMode.Music, OwnListKind.Kids))
    if (words.any { it in STATION_WORDS } && playNamedStation(words)) return true
    if (focus != SearchFocus.Album && focus != SearchFocus.Playlist && playOwnSong(asked, focus)) return true
    val listName = words.filterNot { it == PLAYLIST_WORD }.joinToString(" ")
    val list = graph.ownMusicLists().firstOrNull { it.kind == OwnListKind.Playlist && searchWords(it.name).joinToString(" ") in setOf(asked, listName) }
    if (list != null && playOwnList(list.id)) return true
    return playNamedStation(words)
}

/** Plays the own list [listId] from [startVideoId], or its first song, or [shuffle]d. False when it holds nothing to play. */
suspend fun PlaybackCoordinator.playOwnList(listId: String, startVideoId: String? = null, shuffle: Boolean = false): Boolean {
    val offline = graph.offline.value.chosen
    val downloaded = if (offline) graph.mediaStore?.youtubeVideoIds().orEmpty() else emptySet()
    val videos = graph.ownLibrary?.items(listId).orEmpty().filter { !offline || it.videoId in downloaded }.map { it.toFeedItem() }
    if (videos.isEmpty()) return false
    val start = if (shuffle) videos.indices.random() else videos.indexOfFirst { it.id == startVideoId }.coerceAtLeast(0)
    withContext(Dispatchers.Main) {
        if (offline) playOffline(videos, start, shuffle) else playAll(videos, start, shuffle, reported = !isKidsList(listId))
    }
    return true
}

private fun isKidsList(listId: String): Boolean = AppMode.entries.any { OwnLibraryStore.fixedListId(it, OwnListKind.Kids) == listId }

private suspend fun PlaybackCoordinator.playOwnSong(asked: String, focus: SearchFocus): Boolean {
    fun text(value: String?) = searchWords(value.orEmpty()).joinToString(" ")
    val songs = graph.ownSongs()
    val byArtist = songs.filter { text(it.item.artist) == asked }
    val picked = when {
        focus == SearchFocus.Artist -> byArtist
        else -> {
            val named = songs.firstOrNull { song ->
                val title = text(song.item.title)
                val artist = text(song.item.artist)
                asked == title || asked == "$title $artist" || asked == "$title by $artist" || asked == "$artist $title"
            }
            named?.let(::listOf) ?: byArtist
        }
    }
    if (picked.isEmpty()) return false
    val reported = picked.none { isKidsList(it.list.id) }
    val videos = picked.map { it.item.toFeedItem() }
    withContext(Dispatchers.Main) {
        when {
            graph.offline.value.chosen -> playOffline(videos)
            // One song goes on with music like it, which for a Kids song would tell YouTube about it.
            videos.size == 1 && reported -> playNow(videos.single())
            else -> playAll(videos, shuffle = false, reported = reported)
        }
    }
    return true
}

private suspend fun PlaybackCoordinator.playNamedStation(words: List<String>): Boolean {
    if (graph.offline.value.chosen) return false
    fun name(from: List<String>) = from.joinToString("")
    fun core(from: List<String>) = name(from.filterNot { it in STATION_WORDS || it in STATION_PLACES })
    val stations = graph.radio.value.flatMap { it.stations }.map { it to searchWords(it.name) }
    val station = stations.firstOrNull { (_, had) -> name(had) == name(words) }
        ?: stations.firstOrNull { (_, had) -> core(words).isNotEmpty() && core(had) == core(words) }
        ?: return false
    withContext(Dispatchers.Main) { playStation(station.first) }
    return true
}

/** The words of [text] as they are compared: no case, accents or punctuation, spoken digits as digits. */
internal fun searchWords(text: String): List<String> = buildString {
    text.lowercase().forEach { char ->
        val plain = PLAIN_LETTERS[char]
        when {
            plain != null -> append(plain)
            char in COMBINING_MARKS || char == '\'' || char == '’' -> Unit
            char.isLetterOrDigit() -> append(char)
            else -> append(' ')
        }
    }
}.split(' ').filter { it.isNotEmpty() }.map { SPOKEN_DIGITS[it] ?: it }

private val PLAIN_LETTERS: Map<Char, String> = buildMap {
    fun plain(letters: String, to: String) = letters.forEach { put(it, to) }
    plain("àáâãäåāă", "a")
    plain("çćč", "c")
    plain("èéêëēě", "e")
    plain("ğ", "g")
    plain("ıìíîïī", "i")
    plain("ñń", "n")
    plain("òóôõöøō", "o")
    plain("şšś", "s")
    plain("ùúûüūů", "u")
    plain("ýÿ", "y")
    plain("žźż", "z")
    plain("ß", "ss")
    plain("æ", "ae")
    plain("œ", "oe")
}
private val COMBINING_MARKS = '\u0300'..'\u036f'
private val SPOKEN_DIGITS = mapOf("one" to "1", "two" to "2", "three" to "3", "seven" to "7")
private val LEADING_WORDS = setOf("play", "my", "the", "some")
private const val PLAYLIST_WORD = "playlist"
private val STATION_WORDS = setOf("radio", "radyo", "fm", "station")
private val STATION_PLACES = setOf("uk", "turkiye", "turkey")
private val LIKED_PHRASES = setOf(
    "liked music", "liked songs", "liked", "likes", "favorites", "favourites", "favorite songs", "favourite songs",
    "favorite music", "favourite music", "music i like", "songs i like", "liked music playlist",
)
private val KIDS_PHRASES = setOf("kids music", "kids songs", "kids", "kids playlist", "kids music playlist", "childrens music", "childrens songs")

private const val MAX_OWN_SONGS = 30
