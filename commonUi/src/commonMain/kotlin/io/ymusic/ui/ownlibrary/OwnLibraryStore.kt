package io.ymusic.ui.ownlibrary

import app.cash.sqldelight.TransacterImpl
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import io.ymusic.dynamicengine.yt.YtFeedItem
import io.ymusic.dynamicengine.yt.YtThumb
import io.ymusic.ui.AppMode
import io.ymusic.ui.playhistory.playHistoryDispatcher
import io.ymusic.ui.youtubeThumbUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Who says an item belongs to a list. Only [APP] entries are written by this app. */
object LibrarySource {
    const val APP = "app"
    const val YT_MUSIC = "ytmusic"
    const val YOUTUBE = "youtube"
    const val JELLYFIN = "jellyfin"
}

enum class OwnListKind(val key: String) {
    Liked("liked"),
    Kids("kids"),
    Playlist("playlist"),
}

/** [sources] are the sources with at least one entry in the list. */
data class OwnList(
    val id: String,
    val mode: AppMode,
    val kind: OwnListKind,
    val name: String,
    val source: String,
    val remoteId: String?,
    val hidden: Boolean,
    val itemCount: Int,
    val sources: Set<String>,
    val thumbnailUrl: String?,
)

/** One library item; [videoId] is a YouTube video id. */
data class OwnItem(
    val videoId: String,
    val title: String,
    val artist: String? = null,
    val channelUrl: String? = null,
    val thumbnailUrl: String? = null,
    val duration: String? = null,
    val durationMs: Long? = null,
    val unavailable: Boolean = false,
) {
    val id: String get() = YT_PREFIX + videoId

    fun toFeedItem() = YtFeedItem(
        kind = YtFeedItem.KIND_VIDEO,
        id = videoId,
        title = title,
        subtitleLine1 = artist,
        channelTitle = artist,
        channelUrl = channelUrl,
        thumbs = listOf(YtThumb(thumbnailUrl ?: youtubeThumbUrl(videoId))),
        duration = duration,
        durationMs = durationMs,
    )

    companion object {
        internal const val YT_PREFIX = "yt:"
    }
}

fun YtFeedItem.toOwnItem() = OwnItem(
    videoId = id,
    title = title.ifEmpty { id },
    artist = channelTitle ?: subtitleLine1,
    channelUrl = channelUrl,
    thumbnailUrl = thumbs.firstOrNull()?.url,
    duration = duration,
    durationMs = durationMs,
)

/**
 * The user's own likes, Kids lists and playlists, per [AppMode]. Everything is local first; every
 * change this app makes is also queued in `lib_change` for a sync server.
 */
@OptIn(ExperimentalTime::class, ExperimentalUuidApi::class)
class OwnLibraryStore(private val driver: SqlDriver) {
    private val io = playHistoryDispatcher()
    private val tx = object : TransacterImpl(driver) {}

    private val mutableRevision = MutableStateFlow(0L)

    /** Bumped after every write; screens re-read on it. */
    val revision: StateFlow<Long> = mutableRevision.asStateFlow()

    private val liked = AppMode.entries.associateWith { MutableStateFlow<Set<String>>(emptySet()) }
    private val kids = AppMode.entries.associateWith { MutableStateFlow<Set<String>>(emptySet()) }

    /** Video ids in the mode's Liked list. Empty until [load] ran. */
    fun likedIds(mode: AppMode): StateFlow<Set<String>> = liked.getValue(mode)

    /** Video ids in the mode's Kids list. Empty until [load] ran. */
    fun kidsIds(mode: AppMode): StateFlow<Set<String>> = kids.getValue(mode)

    suspend fun load() = withContext(io) {
        ensureFixedLists()
        refreshMembership()
    }

    suspend fun lists(mode: AppMode): List<OwnList> = withContext(io) {
        ensureFixedLists()
        driver.executeQuery(
            null,
            """
            SELECT l.id, l.mode, l.kind, l.name, l.source, l.remote_id, l.hidden,
                (SELECT COUNT(DISTINCT e.item_id) FROM lib_entry e
                    WHERE e.list_id = l.id AND NOT EXISTS (
                        SELECT 1 FROM lib_removed r WHERE r.list_id = e.list_id AND r.item_id = e.item_id)),
                (SELECT GROUP_CONCAT(DISTINCT e.source) FROM lib_entry e WHERE e.list_id = l.id),
                (SELECT i.thumbnail_url FROM lib_entry e JOIN lib_item i ON i.id = e.item_id
                    WHERE e.list_id = l.id AND NOT EXISTS (
                        SELECT 1 FROM lib_removed r WHERE r.list_id = e.list_id AND r.item_id = e.item_id)
                    ORDER BY e.sort_key, e.added_at LIMIT 1)
            FROM lib_list l WHERE l.mode = ?
            ORDER BY l.hidden, CASE l.kind WHEN 'liked' THEN 0 WHEN 'kids' THEN 1 ELSE 2 END, l.sort_key, l.created_at
            """.trimIndent(),
            { cursor ->
                val out = mutableListOf<OwnList>()
                while (cursor.next().value) {
                    out += OwnList(
                        id = cursor.getString(0)!!,
                        mode = AppMode.of(cursor.getString(1)) ?: mode,
                        kind = OwnListKind.entries.firstOrNull { it.key == cursor.getString(2) } ?: OwnListKind.Playlist,
                        name = cursor.getString(3)!!,
                        source = cursor.getString(4)!!,
                        remoteId = cursor.getString(5),
                        hidden = cursor.getLong(6) == 1L,
                        itemCount = cursor.getLong(7)?.toInt() ?: 0,
                        sources = cursor.getString(8)?.split(',')?.toSet().orEmpty(),
                        thumbnailUrl = cursor.getString(9),
                    )
                }
                QueryResult.Value(out)
            },
            1,
        ) { bindString(0, mode.key) }.value
    }

    suspend fun list(listId: String): OwnList? = withContext(io) {
        val mode = driver.executeQuery(null, "SELECT mode FROM lib_list WHERE id = ?", { c ->
            QueryResult.Value(if (c.next().value) c.getString(0) else null)
        }, 1) { bindString(0, listId) }.value
        AppMode.of(mode)?.let { m -> lists(m).firstOrNull { it.id == listId } }
    }

    /** The list's items, without the ones removed here: newest first for Liked and Kids, list order for a playlist. */
    suspend fun items(listId: String): List<OwnItem> = withContext(io) {
        driver.executeQuery(
            null,
            """
            SELECT $ITEM_COLUMNS, MIN(e.sort_key) AS pos, MAX(e.added_at) AS added
            FROM lib_entry e JOIN lib_item i ON i.id = e.item_id JOIN lib_list l ON l.id = e.list_id
            WHERE e.list_id = ? AND NOT EXISTS (
                SELECT 1 FROM lib_removed r WHERE r.list_id = e.list_id AND r.item_id = e.item_id)
            GROUP BY e.item_id
            ORDER BY CASE l.kind WHEN 'playlist' THEN pos ELSE -added END, added
            """.trimIndent(),
            ::readItems,
            1,
        ) { bindString(0, listId) }.value
    }

    /**
     * What Shuffle plays: the mode's liked items, or with none liked, items of its visible playlists and
     * Kids list. Never an item twice, never an unavailable one, at most [limit], in random order.
     */
    suspend fun shufflePool(mode: AppMode, limit: Int = SHUFFLE_LIMIT): List<OwnItem> = withContext(io) {
        ensureFixedLists()
        fun pool(listFilter: String) = driver.executeQuery(
            null,
            """
            SELECT $ITEM_COLUMNS
            FROM lib_item i WHERE i.unavailable = 0 AND i.id IN (
                SELECT e.item_id FROM lib_entry e JOIN lib_list l ON l.id = e.list_id
                WHERE l.mode = ? AND l.hidden = 0 AND $listFilter AND NOT EXISTS (
                    SELECT 1 FROM lib_removed r WHERE r.list_id = e.list_id AND r.item_id = e.item_id))
            ORDER BY RANDOM() LIMIT ?
            """.trimIndent(),
            ::readItems,
            2,
        ) {
            bindString(0, mode.key)
            bindLong(1, limit.toLong())
        }.value
        pool("l.kind = 'liked'").ifEmpty { pool("l.kind != 'liked'") }
    }

    /** The channels behind the [mode]'s saved items, in no particular order. */
    suspend fun channelUrls(mode: AppMode, limit: Int = 24): List<String> = withContext(io) {
        driver.executeQuery(
            null,
            """
            SELECT DISTINCT i.channel_url FROM lib_item i
            JOIN lib_entry e ON e.item_id = i.id JOIN lib_list l ON l.id = e.list_id
            WHERE l.mode = ? AND i.channel_url IS NOT NULL AND i.channel_url != '' ORDER BY RANDOM() LIMIT ?
            """.trimIndent(),
            { cursor ->
                val urls = ArrayList<String>()
                while (cursor.next().value) cursor.getString(0)?.let(urls::add)
                QueryResult.Value(urls)
            },
            2,
        ) {
            bindString(0, mode.key)
            bindLong(1, limit.toLong())
        }.value
    }

    /** Like or unlike [item] in [mode]. */
    suspend fun setLiked(mode: AppMode, item: OwnItem, liked: Boolean) = setMember(fixedListId(mode, OwnListKind.Liked), item, liked)

    /** Add [item] to, or take it out of, the [mode]'s Kids list. */
    suspend fun setKids(mode: AppMode, item: OwnItem, member: Boolean) = setMember(fixedListId(mode, OwnListKind.Kids), item, member)

    suspend fun createPlaylist(mode: AppMode, name: String): String = withContext(io) {
        val id = Uuid.random().toString()
        insertList(id, mode, OwnListKind.Playlist, name, LibrarySource.APP, null)
        queue("list_create") {
            put("list", JsonPrimitive(id))
            put("mode", JsonPrimitive(mode.key))
            put("name", JsonPrimitive(name))
        }
        changed()
        id
    }

    suspend fun renamePlaylist(listId: String, name: String) = withContext(io) {
        driver.execute(null, "UPDATE lib_list SET name = ?, updated_at = ? WHERE id = ? AND kind = 'playlist'", 3) {
            bindString(0, name)
            bindLong(1, now())
            bindString(2, listId)
        }
        queue("list_rename") {
            put("list", JsonPrimitive(listId))
            put("name", JsonPrimitive(name))
        }
        changed()
    }

    /** Deletes a playlist with all its entries. An imported one comes back on the next import unless it is hidden instead. */
    suspend fun deletePlaylist(listId: String) = withContext(io) {
        tx.transaction {
            driver.execute(null, "DELETE FROM lib_entry WHERE list_id = ?", 1) { bindString(0, listId) }
            driver.execute(null, "DELETE FROM lib_removed WHERE list_id = ?", 1) { bindString(0, listId) }
            driver.execute(null, "DELETE FROM lib_list WHERE id = ? AND kind = 'playlist'", 1) { bindString(0, listId) }
        }
        queue("list_delete") { put("list", JsonPrimitive(listId)) }
        changed()
    }

    /** A hidden playlist leaves Home and Shuffle; its items still play through any visible list that has them. */
    suspend fun setHidden(listId: String, hidden: Boolean) = withContext(io) {
        driver.execute(null, "UPDATE lib_list SET hidden = ?, updated_at = ? WHERE id = ? AND kind = 'playlist'", 3) {
            bindLong(0, if (hidden) 1 else 0)
            bindLong(1, now())
            bindString(2, listId)
        }
        queue("list_hide") {
            put("list", JsonPrimitive(listId))
            put("hidden", JsonPrimitive(hidden))
        }
        changed()
    }

    suspend fun addToList(listId: String, items: List<OwnItem>) = withContext(io) {
        if (items.isEmpty()) return@withContext
        tx.transaction { items.forEach { addEntry(listId, it) } }
        refreshMembership()
        changed()
    }

    suspend fun removeFromList(listId: String, videoIds: List<String>) = withContext(io) {
        if (videoIds.isEmpty()) return@withContext
        tx.transaction { videoIds.forEach { removeEntry(listId, OwnItem.YT_PREFIX + it) } }
        refreshMembership()
        changed()
    }

    /** Moves [videoIds] from one list to another. */
    suspend fun moveToList(fromListId: String, toListId: String, videoIds: List<String>) = withContext(io) {
        if (videoIds.isEmpty() || fromListId == toListId) return@withContext
        val moving = items(fromListId).filter { it.videoId in videoIds }
        tx.transaction {
            moving.forEach {
                addEntry(toListId, it)
                removeEntry(fromListId, it.id)
            }
        }
        refreshMembership()
        changed()
    }

    /** Rewrites a playlist's order to [videoIds]. */
    suspend fun reorder(listId: String, videoIds: List<String>) = withContext(io) {
        tx.transaction {
            videoIds.forEachIndexed { index, videoId ->
                driver.execute(null, "UPDATE lib_entry SET sort_key = ? WHERE list_id = ? AND item_id = ?", 3) {
                    bindLong(0, index.toLong())
                    bindString(1, listId)
                    bindString(2, OwnItem.YT_PREFIX + videoId)
                }
            }
        }
        queue("list_order") {
            put("list", JsonPrimitive(listId))
            put("items", JsonPrimitive(videoIds.joinToString(",")))
        }
        changed()
    }

    /**
     * Replaces what [source] says about one of its lists with [items], in the source's order. Entries of
     * other sources stay. An item removed here stays removed while the source still lists it; once the
     * source drops it, that removal is forgotten. Returns the list's id.
     *
     * [remoteId] null targets the mode's Liked list; otherwise the playlist the source knows by that id.
     */
    suspend fun replaceSourceSnapshot(
        mode: AppMode,
        source: String,
        remoteId: String?,
        name: String,
        items: List<OwnItem>,
    ): String = withContext(io) {
        ensureFixedLists()
        val listId = if (remoteId == null) {
            fixedListId(mode, OwnListKind.Liked)
        } else {
            findRemoteList(mode, source, remoteId)?.also { id ->
                driver.execute(null, "UPDATE lib_list SET name = ?, updated_at = ? WHERE id = ?", 3) {
                    bindString(0, name)
                    bindLong(1, now())
                    bindString(2, id)
                }
            } ?: Uuid.random().toString().also { insertList(it, mode, OwnListKind.Playlist, name, source, remoteId) }
        }
        val ts = now()
        tx.transaction {
            val known = mutableSetOf<String>()
            driver.executeQuery(null, "SELECT item_id FROM lib_entry WHERE list_id = ? AND source = ?", { c ->
                while (c.next().value) known += c.getString(0)!!
                QueryResult.Unit
            }, 2) {
                bindString(0, listId)
                bindString(1, source)
            }
            val incoming = LinkedHashMap<String, OwnItem>()
            items.forEach { incoming.getOrPut(it.id) { it } }
            var index = 0L
            incoming.values.forEach { item ->
                upsertItem(item, ts)
                if (item.id in known) {
                    driver.execute(null, "UPDATE lib_entry SET sort_key = ? WHERE list_id = ? AND item_id = ? AND source = ?", 4) {
                        bindLong(0, index)
                        bindString(1, listId)
                        bindString(2, item.id)
                        bindString(3, source)
                    }
                } else {
                    val position = index
                    driver.execute(null, "INSERT INTO lib_entry(list_id, item_id, source, sort_key, added_at) VALUES (?, ?, ?, ?, ?)", 5) {
                        bindString(0, listId)
                        bindString(1, item.id)
                        bindString(2, source)
                        bindLong(3, position)
                        // The source lists its newest first: earlier positions get later times.
                        bindLong(4, ts - position)
                    }
                }
                index++
            }
            (known - incoming.keys).forEach { gone ->
                driver.execute(null, "DELETE FROM lib_entry WHERE list_id = ? AND item_id = ? AND source = ?", 3) {
                    bindString(0, listId)
                    bindString(1, gone)
                    bindString(2, source)
                }
                driver.execute(
                    null,
                    """
                    DELETE FROM lib_removed WHERE list_id = ? AND item_id = ?
                        AND NOT EXISTS (SELECT 1 FROM lib_entry e WHERE e.list_id = ? AND e.item_id = ?)
                    """.trimIndent(),
                    4,
                ) {
                    bindString(0, listId)
                    bindString(1, gone)
                    bindString(2, listId)
                    bindString(3, gone)
                }
            }
        }
        refreshMembership()
        changed()
        listId
    }

    /**
     * Drops [source]'s playlists of [mode] that it no longer has ([keepRemoteIds] are the ones it still
     * has). One the user added items to becomes an app playlist instead of disappearing.
     */
    suspend fun dropMissingSourceLists(mode: AppMode, source: String, keepRemoteIds: Set<String>) = withContext(io) {
        val stale = mutableListOf<String>()
        driver.executeQuery(
            null,
            "SELECT id, remote_id FROM lib_list WHERE mode = ? AND source = ? AND kind = 'playlist'",
            { c ->
                while (c.next().value) if (c.getString(1) !in keepRemoteIds) stale += c.getString(0)!!
                QueryResult.Unit
            },
            2,
        ) {
            bindString(0, mode.key)
            bindString(1, source)
        }
        if (stale.isEmpty()) return@withContext
        tx.transaction {
            stale.forEach { listId ->
                driver.execute(null, "DELETE FROM lib_entry WHERE list_id = ? AND source = ?", 2) {
                    bindString(0, listId)
                    bindString(1, source)
                }
                val kept = driver.executeQuery(null, "SELECT COUNT(*) FROM lib_entry WHERE list_id = ?", { c ->
                    QueryResult.Value(if (c.next().value) c.getLong(0) ?: 0L else 0L)
                }, 1) { bindString(0, listId) }.value
                if (kept == 0L) {
                    driver.execute(null, "DELETE FROM lib_removed WHERE list_id = ?", 1) { bindString(0, listId) }
                    driver.execute(null, "DELETE FROM lib_list WHERE id = ?", 1) { bindString(0, listId) }
                } else {
                    driver.execute(null, "UPDATE lib_list SET source = ?, remote_id = NULL WHERE id = ?", 2) {
                        bindString(0, LibrarySource.APP)
                        bindString(1, listId)
                    }
                }
            }
        }
        changed()
    }

    /** Marks items a source reports as gone; they stay listed and Shuffle skips them. */
    suspend fun setUnavailable(videoIds: Collection<String>, unavailable: Boolean) = withContext(io) {
        if (videoIds.isEmpty()) return@withContext
        tx.transaction {
            videoIds.forEach { videoId ->
                driver.execute(null, "UPDATE lib_item SET unavailable = ? WHERE id = ?", 2) {
                    bindLong(0, if (unavailable) 1 else 0)
                    bindString(1, OwnItem.YT_PREFIX + videoId)
                }
            }
        }
        changed()
    }

    /** How many changes wait for a sync server. */
    suspend fun pendingChanges(): Long = withContext(io) {
        driver.executeQuery(null, "SELECT COUNT(*) FROM lib_change", { c ->
            QueryResult.Value(if (c.next().value) c.getLong(0) ?: 0L else 0L)
        }, 0).value
    }

    private suspend fun setMember(listId: String, item: OwnItem, member: Boolean) = withContext(io) {
        ensureFixedLists()
        tx.transaction { if (member) addEntry(listId, item) else removeEntry(listId, item.id) }
        refreshMembership()
        changed()
    }

    private fun addEntry(listId: String, item: OwnItem) {
        val ts = now()
        upsertItem(item, ts)
        driver.execute(null, "DELETE FROM lib_removed WHERE list_id = ? AND item_id = ?", 2) {
            bindString(0, listId)
            bindString(1, item.id)
        }
        driver.execute(
            null,
            """
            INSERT OR IGNORE INTO lib_entry(list_id, item_id, source, sort_key, added_at)
            VALUES (?, ?, ?, (SELECT COALESCE(MAX(sort_key), -1) + 1 FROM lib_entry WHERE list_id = ?), ?)
            """.trimIndent(),
            5,
        ) {
            bindString(0, listId)
            bindString(1, item.id)
            bindString(2, LibrarySource.APP)
            bindString(3, listId)
            bindLong(4, ts)
        }
        queue("entry_add") {
            put("list", JsonPrimitive(listId))
            put("item", JsonPrimitive(item.id))
            put("title", JsonPrimitive(item.title))
            put("artist", JsonPrimitive(item.artist))
            put("at", JsonPrimitive(ts))
        }
    }

    /** Drops the app's own entry; where a read-only source still lists the item, records that it was removed here. */
    private fun removeEntry(listId: String, itemId: String) {
        val ts = now()
        driver.execute(null, "DELETE FROM lib_entry WHERE list_id = ? AND item_id = ? AND source = ?", 3) {
            bindString(0, listId)
            bindString(1, itemId)
            bindString(2, LibrarySource.APP)
        }
        driver.execute(
            null,
            """
            INSERT OR REPLACE INTO lib_removed(list_id, item_id, removed_at)
            SELECT ?, ?, ? WHERE EXISTS (SELECT 1 FROM lib_entry e WHERE e.list_id = ? AND e.item_id = ?)
            """.trimIndent(),
            5,
        ) {
            bindString(0, listId)
            bindString(1, itemId)
            bindLong(2, ts)
            bindString(3, listId)
            bindString(4, itemId)
        }
        queue("entry_remove") {
            put("list", JsonPrimitive(listId))
            put("item", JsonPrimitive(itemId))
            put("at", JsonPrimitive(ts))
        }
    }

    private fun upsertItem(item: OwnItem, ts: Long) {
        driver.execute(
            null,
            """
            INSERT OR IGNORE INTO lib_item(id, title, artist, channel_url, thumbnail_url, duration, duration_ms, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            8,
        ) {
            bindString(0, item.id)
            bindString(1, item.title)
            bindString(2, item.artist)
            bindString(3, item.channelUrl)
            bindString(4, item.thumbnailUrl)
            bindString(5, item.duration)
            bindLong(6, item.durationMs)
            bindLong(7, ts)
        }
        driver.execute(
            null,
            """
            UPDATE lib_item SET title = ?, artist = COALESCE(?, artist), channel_url = COALESCE(?, channel_url),
                thumbnail_url = COALESCE(?, thumbnail_url), duration = COALESCE(?, duration),
                duration_ms = COALESCE(?, duration_ms), unavailable = 0, updated_at = ?
            WHERE id = ?
            """.trimIndent(),
            8,
        ) {
            bindString(0, item.title)
            bindString(1, item.artist)
            bindString(2, item.channelUrl)
            bindString(3, item.thumbnailUrl)
            bindString(4, item.duration)
            bindLong(5, item.durationMs)
            bindLong(6, ts)
            bindString(7, item.id)
        }
    }

    private fun insertList(id: String, mode: AppMode, kind: OwnListKind, name: String, source: String, remoteId: String?) {
        val ts = now()
        driver.execute(
            null,
            """
            INSERT OR IGNORE INTO lib_list(id, mode, kind, name, source, remote_id, hidden, sort_key, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, 0, (SELECT COALESCE(MAX(sort_key), -1) + 1 FROM lib_list WHERE mode = ?), ?, ?)
            """.trimIndent(),
            9,
        ) {
            bindString(0, id)
            bindString(1, mode.key)
            bindString(2, kind.key)
            bindString(3, name)
            bindString(4, source)
            bindString(5, remoteId)
            bindString(6, mode.key)
            bindLong(7, ts)
            bindLong(8, ts)
        }
    }

    private fun findRemoteList(mode: AppMode, source: String, remoteId: String): String? =
        driver.executeQuery(
            null,
            "SELECT id FROM lib_list WHERE mode = ? AND source = ? AND remote_id = ? LIMIT 1",
            { c -> QueryResult.Value(if (c.next().value) c.getString(0) else null) },
            3,
        ) {
            bindString(0, mode.key)
            bindString(1, source)
            bindString(2, remoteId)
        }.value

    private var fixedListsReady = false

    private fun ensureFixedLists() {
        if (fixedListsReady) return
        AppMode.entries.forEach { mode ->
            insertList(fixedListId(mode, OwnListKind.Liked), mode, OwnListKind.Liked, "", LibrarySource.APP, null)
            insertList(fixedListId(mode, OwnListKind.Kids), mode, OwnListKind.Kids, "", LibrarySource.APP, null)
        }
        fixedListsReady = true
    }

    private fun refreshMembership() {
        AppMode.entries.forEach { mode ->
            liked.getValue(mode).value = memberIds(fixedListId(mode, OwnListKind.Liked))
            kids.getValue(mode).value = memberIds(fixedListId(mode, OwnListKind.Kids))
        }
    }

    private fun memberIds(listId: String): Set<String> =
        driver.executeQuery(
            null,
            """
            SELECT DISTINCT e.item_id FROM lib_entry e WHERE e.list_id = ? AND NOT EXISTS (
                SELECT 1 FROM lib_removed r WHERE r.list_id = e.list_id AND r.item_id = e.item_id)
            """.trimIndent(),
            { c ->
                val out = HashSet<String>()
                while (c.next().value) out += c.getString(0)!!.removePrefix(OwnItem.YT_PREFIX)
                QueryResult.Value(out)
            },
            1,
        ) { bindString(0, listId) }.value

    private fun readItems(cursor: SqlCursor): QueryResult.Value<List<OwnItem>> {
        val out = mutableListOf<OwnItem>()
        while (cursor.next().value) {
            out += OwnItem(
                videoId = cursor.getString(0)!!.removePrefix(OwnItem.YT_PREFIX),
                title = cursor.getString(1)!!,
                artist = cursor.getString(2),
                channelUrl = cursor.getString(3),
                thumbnailUrl = cursor.getString(4),
                duration = cursor.getString(5),
                durationMs = cursor.getLong(6),
                unavailable = cursor.getLong(7) == 1L,
            )
        }
        return QueryResult.Value(out)
    }

    private inline fun queue(op: String, fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) {
        val payload = buildJsonObject {
            put("op", JsonPrimitive(op))
            fields()
        }.toString()
        driver.execute(null, "INSERT INTO lib_change(payload, created_at) VALUES (?, ?)", 2) {
            bindString(0, payload)
            bindLong(1, now())
        }
    }

    private fun changed() {
        mutableRevision.value++
    }

    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    companion object {
        const val SHUFFLE_LIMIT = 1000

        private const val ITEM_COLUMNS =
            "i.id, i.title, i.artist, i.channel_url, i.thumbnail_url, i.duration, i.duration_ms, i.unavailable"

        fun fixedListId(mode: AppMode, kind: OwnListKind): String = "${kind.key}:${mode.key}"
    }
}
