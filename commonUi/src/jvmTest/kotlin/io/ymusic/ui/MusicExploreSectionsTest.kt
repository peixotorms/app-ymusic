package io.ymusic.ui

import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtSection
import io.ymusic.dynamicengine.yt.YtSectionHeader
import kotlin.test.Test
import kotlin.test.assertEquals

class MusicExploreSectionsTest {
    private fun shelf(title: String, vararg items: YtFeedItem) = YtSection(header = YtSectionHeader(title = title), items = items.toList())

    private fun list(id: String) = YtFeedItem(kind = YtFeedItem.KIND_PLAYLIST, id = id, title = id)

    private fun artist(id: String) = YtFeedItem(kind = YtFeedItem.KIND_CHANNEL, id = id, title = id)

    @Test
    fun leavesOutAlbumsCommunityOwnPlaylistsAndArtists() {
        val shelves = musicExploreSections(
            listOf(
                shelf("From your library", list("own")),
                shelf("Albums for you", list("album")),
                shelf("From the community", list("community")),
                shelf("Similar to Queen", artist("a"), list("similar"), artist("b")),
                shelf("Artists you follow", artist("c")),
                shelf("New releases", list("new")),
                shelf("Mixed for you", list("mix")),
            ),
        )
        assertEquals(
            listOf("Mixed for you" to listOf("mix"), "New releases" to listOf("new"), "Similar to Queen" to listOf("similar")),
            shelves.map { it.header?.title to it.items.map { item -> item.id } },
        )
    }
}
