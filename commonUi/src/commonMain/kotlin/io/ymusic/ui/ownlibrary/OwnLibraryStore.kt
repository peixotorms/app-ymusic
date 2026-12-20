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
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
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

/** Another account a playlist is shared with; [canEdit] false is read-only. */
data class OwnShare(val handle: String, val canEdit: Boolean)

/**
 * A playlist belongs to no mode: its [mode] is the one it was read for, and [otherCount] of its
 * [itemCount] items were added in the other mode. [sources] are the sources with at least one entry in the list. [owner] is the handle of the account
 * that shares this list with the user, null for the user's own; [shares] is who the user shares it with.
 */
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
    val owner: String? = null,
    val canEdit: Boolean = true,
    val shares: List<OwnShare> = emptyList(),
    val otherCount: Int = 0,
)

/** One list as the sync server holds it, whole. */
data class RemoteList(
    val id: String,
    val mode: String,
    val kind: String,
    val name: String,
    val source: String,
    val remoteId: String?,
    val hidden: Boolean,
    val sortKey: Long,
    val createdAt: Long,
    val owner: String?,
    val canEdit: Boolean,
    val shares: List<OwnShare>,
    val items: List<OwnItem>,
    val entries: List<RemoteEntry>,
    val removed: List<Pair<String, Long>>,
)

data class RemoteEntry(val itemId: String, val source: String, val position: Long, val addedAt: Long, val mode: String? = null)

/** A queued change: [seq] numbers this device's changes, [payload] is its JSON object without the number. */
data class PendingChange(val seq: Long, val payload: String)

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
 * The user's own likes and Kids lists, per [AppMode], and their playlists, which belong to no mode and
 * hold items of every mode. Every change is made here first; while
 * [linked] to a sync server it is also queued in `lib_change`, and what the server holds replaces the
 * local copy list by list.
 */
@OptIn(ExperimentalTime::class, ExperimentalUuidApi::class)
class OwnLibraryStore(private val driver: SqlDriver) {
    private val io = playHistoryDispatcher()
    private val tx = object : TransacterImpl(driver) {}

    /** Whether the library was ever linked to a sync server. Before that nothing is queued; linking sends everything. */
    @Volatile
    var linked: Boolean = false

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

    /** The [mode]'s Liked and Kids lists, then every playlist. */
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
                    ORDER BY e.sort_key, e.added_at LIMIT 1),
                l.owner, l.access, l.shares,
                (SELECT COUNT(DISTINCT e.item_id) FROM lib_entry e
                    WHERE e.list_id = l.id AND NOT EXISTS (
                        SELECT 1 FROM lib_removed r WHERE r.list_id = e.list_id AND r.item_id = e.item_id)
                    AND NOT EXISTS (
                        SELECT 1 FROM lib_entry m WHERE m.list_id = e.list_id AND m.item_id = e.item_id AND m.mode = ?))
            FROM lib_list l WHERE l.mode = ? OR l.kind = 'playlist'
            ORDER BY l.hidden, CASE l.kind WHEN 'liked' THEN 0 WHEN 'kids' THEN 1 ELSE 2 END, l.sort_key, l.created_at
            """.trimIndent(),
            { cursor ->
                val out = mutableListOf<OwnList>()
                while (cursor.next().value) {
                    val kind = OwnListKind.entries.firstOrNull { it.key == cursor.getString(2) } ?: OwnListKind.Playlist
                    out += OwnList(
                        id = cursor.getString(0)!!,
                        mode = mode,
                        kind = kind,
                        name = cursor.getString(3)!!,
                        source = cursor.getString(4)!!,
                        remoteId = cursor.getString(5),
                        hidden = cursor.getLong(6) == 1L,
                        itemCount = cursor.getLong(7)?.toInt() ?: 0,
                        sources = cursor.getString(8)?.split(',')?.toSet().orEmpty(),
                        thumbnailUrl = cursor.getString(9),
                        owner = cursor.getString(10),
                        canEdit = cursor.getString(11) != ACCESS_READ_ONLY,
                        shares = decodeShares(cursor.getString(12).orEmpty()),
                        otherCount = if (kind == OwnListKind.Playlist) cursor.getLong(13)?.toInt() ?: 0 else 0,
                    )
                }
                QueryResult.Value(out)
            },
            2,
        ) {
            bindString(0, mode.key)
            bindString(1, mode.key)
        }.value
    }

    /** One list; a playlist as read for [mode], Liked and Kids in their own. */
    suspend fun list(listId: String, mode: AppMode = AppMode.Music): OwnList? = withContext(io) {
        lists(fixedMode(listId) ?: mode).firstOrNull { it.id == listId }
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
     * What Shuffle plays: the mode's liked items, or with none liked, what was added in that mode to
     * the visible playlists and the Kids list. Never an item twice, never an unavailable one, at most [limit], in random order.
     */
    suspend fun shufflePool(mode: AppMode, limit: Int = SHUFFLE_LIMIT): List<OwnItem> = withContext(io) {
        ensureFixedLists()
        fun pool(listFilter: String) = driver.executeQuery(
            null,
            """
            SELECT $ITEM_COLUMNS
            FROM lib_item i WHERE i.unavailable = 0 AND i.id IN (
                SELECT e.item_id FROM lib_entry e JOIN lib_list l ON l.id = e.list_id
                WHERE e.mode = ? AND l.hidden = 0 AND $listFilter AND NOT EXISTS (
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
            SELECT DISTINCT i.channel_url FROM lib_item i JOIN lib_entry e ON e.item_id = i.id
            WHERE e.mode = ? AND i.channel_url IS NOT NULL AND i.channel_url != '' ORDER BY RANDOM() LIMIT ?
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
    suspend fun setLiked(mode: AppMode, item: OwnItem, liked: Boolean) = setMember(fixedListId(mode, OwnListKind.Liked), mode, item, liked)

    /** Add [item] to, or take it out of, the [mode]'s Kids list. */
    suspend fun setKids(mode: AppMode, item: OwnItem, member: Boolean) = setMember(fixedListId(mode, OwnListKind.Kids), mode, item, member)

    suspend fun createPlaylist(name: String): String = withContext(io) {
        val id = Uuid.random().toString()
        insertList(id, NO_MODE, OwnListKind.Playlist, name, LibrarySource.APP, null)
        queue("list_create") {
            put("list", JsonPrimitive(id))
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

    /** Adds [items] to a list as items of [mode]. */
    suspend fun addToList(listId: String, items: List<OwnItem>, mode: AppMode) = withContext(io) {
        if (items.isEmpty()) return@withContext
        tx.transaction { items.forEach { addEntry(listId, it, mode) } }
        refreshMembership()
        changed()
    }

    suspend fun removeFromList(listId: String, videoIds: List<String>) = withContext(io) {
        if (videoIds.isEmpty()) return@withContext
        tx.transaction { videoIds.forEach { removeEntry(listId, OwnItem.YT_PREFIX + it) } }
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
            put("ids", buildJsonArray { videoIds.forEach { add(JsonPrimitive(OwnItem.YT_PREFIX + it)) } })
        }
        changed()
    }

    /**
     * Replaces what [source] says about one of its lists with [items], in the source's order. Entries of
     * other sources stay. An item removed here stays removed while the source still lists it; once the
     * source drops it, that removal is forgotten. Returns the list's id.
     *
     * [remoteId] null targets the mode's Liked list; otherwise the playlist the source knows by that id,
     * which YouTube and YT Music share. The entries are items of [mode].
     */
    suspend fun replaceSourceSnapshot(
        mode: AppMode,
        source: String,
        remoteId: String?,
        name: String,
        items: List<OwnItem>,
    ): String = withContext(io) {
        ensureFixedLists()
        var announce = false
        val listId = if (remoteId == null) {
            fixedListId(mode, OwnListKind.Liked)
        } else {
            sourceListId(source, remoteId).also { id ->
                val known = driver.executeQuery(null, "SELECT name, remote_id FROM lib_list WHERE id = ?", { c ->
                    QueryResult.Value(if (c.next().value) c.getString(0) to c.getString(1) else null)
                }, 1) { bindString(0, id) }.value
                if (known == null) {
                    insertList(id, NO_MODE, OwnListKind.Playlist, name, source, remoteId)
                    announce = true
                } else if (known != name to remoteId) {
                    // Renamed at the source, or the user kept this list after every source dropped it and one has it again.
                    driver.execute(
                        null,
                        "UPDATE lib_list SET name = ?, remote_id = ?, source = CASE source WHEN 'app' THEN ? ELSE source END, updated_at = ? WHERE id = ?",
                        5,
                    ) {
                        bindString(0, name)
                        bindString(1, remoteId)
                        bindString(2, source)
                        bindLong(3, now())
                        bindString(4, id)
                    }
                    announce = true
                }
            }
        }
        val ts = now()
        val incoming = LinkedHashMap<String, OwnItem>()
        items.forEach { incoming.getOrPut(it.id) { it } }
        tx.transaction {
            val known = mutableListOf<String>()
            driver.executeQuery(null, "SELECT item_id FROM lib_entry WHERE list_id = ? AND source = ? ORDER BY sort_key", { c ->
                while (c.next().value) known += c.getString(0)!!
                QueryResult.Unit
            }, 2) {
                bindString(0, listId)
                bindString(1, source)
            }
            if (announce || known != incoming.keys.toList()) {
                queue("source_snapshot") {
                    put("mode", JsonPrimitive(mode.key))
                    put("source", JsonPrimitive(source))
                    put("remote_id", JsonPrimitive(remoteId))
                    put("name", JsonPrimitive(name))
                    put("items", buildJsonArray { incoming.values.forEach { add(itemJson(it)) } })
                    put("at", JsonPrimitive(ts))
                }
            }
            var index = 0L
            incoming.values.forEach { item ->
                upsertItem(item, ts)
                if (item.id in known) {
                    driver.execute(null, "UPDATE lib_entry SET sort_key = ?, mode = ? WHERE list_id = ? AND item_id = ? AND source = ?", 5) {
                        bindLong(0, index)
                        bindString(1, mode.key)
                        bindString(2, listId)
                        bindString(3, item.id)
                        bindString(4, source)
                    }
                } else {
                    val position = index
                    driver.execute(null, "INSERT INTO lib_entry(list_id, item_id, source, sort_key, added_at, mode) VALUES (?, ?, ?, ?, ?, ?)", 6) {
                        bindString(0, listId)
                        bindString(1, item.id)
                        bindString(2, source)
                        bindLong(3, position)
                        // The source lists its newest first: earlier positions get later times.
                        bindLong(4, ts - position)
                        bindString(5, mode.key)
                    }
                }
                index++
            }
            (known.toSet() - incoming.keys).forEach { gone ->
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
     * Drops what [source] said about the playlists it no longer has ([keepRemoteIds] are the ones it still
     * has). A playlist another source still lists stays that source's; one the user added items to
     * becomes an app playlist instead of disappearing.
     */
    suspend fun dropMissingSourceLists(source: String, keepRemoteIds: Set<String>) = withContext(io) {
        val stale = mutableListOf<String>()
        driver.executeQuery(
            null,
            """
            SELECT l.id, l.remote_id FROM lib_list l
            WHERE l.kind = 'playlist' AND l.owner IS NULL AND l.remote_id IS NOT NULL
                AND (l.source = ? OR EXISTS (SELECT 1 FROM lib_entry e WHERE e.list_id = l.id AND e.source = ?))
            """.trimIndent(),
            { c ->
                while (c.next().value) if (c.getString(1) !in keepRemoteIds) stale += c.getString(0)!!
                QueryResult.Unit
            },
            2,
        ) {
            bindString(0, source)
            bindString(1, source)
        }
        if (stale.isEmpty()) return@withContext
        queue("source_lists") {
            put("source", JsonPrimitive(source))
            put("keep", buildJsonArray { keepRemoteIds.forEach { add(JsonPrimitive(it)) } })
        }
        tx.transaction {
            stale.forEach { listId ->
                driver.execute(null, "DELETE FROM lib_entry WHERE list_id = ? AND source = ?", 2) {
                    bindString(0, listId)
                    bindString(1, source)
                }
                val other = driver.executeQuery(null, "SELECT source FROM lib_entry WHERE list_id = ? AND source != ? LIMIT 1", { c ->
                    QueryResult.Value(if (c.next().value) c.getString(0) else null)
                }, 2) {
                    bindString(0, listId)
                    bindString(1, LibrarySource.APP)
                }.value
                val kept = driver.executeQuery(null, "SELECT COUNT(*) FROM lib_entry WHERE list_id = ?", { c ->
                    QueryResult.Value(if (c.next().value) c.getLong(0) ?: 0L else 0L)
                }, 1) { bindString(0, listId) }.value
                when {
                    other != null -> driver.execute(null, "UPDATE lib_list SET source = ? WHERE id = ?", 2) {
                        bindString(0, other)
                        bindString(1, listId)
                    }
                    kept == 0L -> {
                        driver.execute(null, "DELETE FROM lib_removed WHERE list_id = ?", 1) { bindString(0, listId) }
                        driver.execute(null, "DELETE FROM lib_list WHERE id = ?", 1) { bindString(0, listId) }
                    }
                    else -> driver.execute(null, "UPDATE lib_list SET source = ?, remote_id = NULL WHERE id = ?", 2) {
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
    suspend fun pendingChanges(): Long = withContext(io) { pendingCount() }

    /** The oldest queued changes, in order, until their payloads pass [maxBytes]; always at least one. */
    suspend fun pendingBatch(maxBytes: Int): List<PendingChange> = withContext(io) {
        val batch = ArrayList<PendingChange>()
        var bytes = 0
        driver.executeQuery(null, "SELECT seq, payload FROM lib_change ORDER BY seq LIMIT 500", { c ->
            while (c.next().value) {
                val payload = c.getString(1)!!
                if (batch.isNotEmpty() && bytes + payload.length > maxBytes) break
                batch += PendingChange(c.getLong(0)!!, payload)
                bytes += payload.length
            }
            QueryResult.Unit
        }, 0)
        batch
    }

    /** Forgets the queued changes the server has taken, up to [seq]. */
    suspend fun acknowledge(seq: Long) = withContext(io) {
        driver.execute(null, "DELETE FROM lib_change WHERE seq <= ?", 1) { bindLong(0, seq) }
        changed()
    }

    /** Starts queueing, with the whole library queued first so the server merges it into the account. */
    suspend fun linkAndQueueEverything() = withContext(io) {
        ensureFixedLists()
        linked = true
        tx.transaction {
            driver.execute(null, "DELETE FROM lib_change", 0)
            data class Row(val id: String, val mode: String, val kind: String, val name: String, val source: String, val remoteId: String?, val hidden: Boolean)
            val rows = ArrayList<Row>()
            driver.executeQuery(
                null,
                "SELECT id, mode, kind, name, source, remote_id, hidden FROM lib_list WHERE owner IS NULL ORDER BY sort_key",
                { c ->
                    while (c.next().value) {
                        rows += Row(c.getString(0)!!, c.getString(1)!!, c.getString(2)!!, c.getString(3)!!, c.getString(4)!!, c.getString(5), c.getLong(6) == 1L)
                    }
                    QueryResult.Unit
                },
                0,
            )
            for (row in rows) {
                if (row.kind == OwnListKind.Playlist.key) {
                    queue("list_put") {
                        put("list", JsonPrimitive(row.id))
                        put("mode", JsonPrimitive(row.mode))
                        put("name", JsonPrimitive(row.name))
                        put("source", JsonPrimitive(row.source))
                        put("remote_id", JsonPrimitive(row.remoteId))
                        put("hidden", JsonPrimitive(row.hidden))
                    }
                }
                data class Entry(val item: OwnItem, val at: Long, val mode: String)
                val bySource = LinkedHashMap<String, MutableList<Entry>>()
                driver.executeQuery(
                    null,
                    "SELECT $ITEM_COLUMNS, e.source, e.added_at, e.mode FROM lib_entry e JOIN lib_item i ON i.id = e.item_id WHERE e.list_id = ? ORDER BY e.sort_key",
                    { c ->
                        while (c.next().value) {
                            bySource.getOrPut(c.getString(8)!!) { ArrayList() } += Entry(readItem(c), c.getLong(9) ?: 0L, c.getString(10)!!)
                        }
                        QueryResult.Unit
                    },
                    1,
                ) { bindString(0, row.id) }
                bySource.forEach { (source, entries) ->
                    if (source == LibrarySource.APP) {
                        entries.forEach { queueEntryAdd(row.id, it.item, it.at, it.mode) }
                    } else if (row.kind == OwnListKind.Liked.key || row.remoteId != null) {
                        queue("source_snapshot") {
                            put("mode", JsonPrimitive(entries.first().mode))
                            put("source", JsonPrimitive(source))
                            put("remote_id", if (row.kind == OwnListKind.Liked.key) JsonNull else JsonPrimitive(row.remoteId))
                            put("name", JsonPrimitive(row.name))
                            put("items", buildJsonArray { entries.forEach { add(itemJson(it.item)) } })
                            put("at", JsonPrimitive(entries.maxOf { it.at }))
                        }
                    }
                }
                driver.executeQuery(null, "SELECT item_id, removed_at FROM lib_removed WHERE list_id = ?", { c ->
                    while (c.next().value) {
                        val itemId = c.getString(0)!!
                        val at = c.getLong(1) ?: 0L
                        queue("entry_remove") {
                            put("list", JsonPrimitive(row.id))
                            put("item", JsonPrimitive(itemId))
                            put("at", JsonPrimitive(at))
                        }
                    }
                    QueryResult.Unit
                }, 1) { bindString(0, row.id) }
            }
        }
        changed()
    }

    /** Empties the library: the account it was synced with is no longer the one in use. */
    suspend fun wipe() = withContext(io) {
        tx.transaction {
            listOf("lib_entry", "lib_removed", "lib_list", "lib_item", "lib_change").forEach { driver.execute(null, "DELETE FROM $it", 0) }
        }
        fixedListsReady = false
        ensureFixedLists()
        refreshMembership()
        changed()
    }

    /**
     * Replaces each of [lists] with the server's copy and drops the [gone] ones. Does nothing and returns
     * false while changes are still queued: the server has not seen them, so its copy would undo them.
     */
    suspend fun applyRemote(lists: List<RemoteList>, gone: List<String>): Boolean = withContext(io) {
        if (pendingCount() > 0) return@withContext false
        if (lists.isEmpty() && gone.isEmpty()) return@withContext true
        val ts = now()
        tx.transaction {
            (gone + lists.map { it.id }).forEach { listId ->
                driver.execute(null, "DELETE FROM lib_entry WHERE list_id = ?", 1) { bindString(0, listId) }
                driver.execute(null, "DELETE FROM lib_removed WHERE list_id = ?", 1) { bindString(0, listId) }
            }
            gone.forEach { listId -> driver.execute(null, "DELETE FROM lib_list WHERE id = ?", 1) { bindString(0, listId) } }
            for (list in lists) {
                driver.execute(
                    null,
                    """
                    INSERT OR REPLACE INTO lib_list(id, mode, kind, name, source, remote_id, hidden, sort_key, created_at, updated_at, owner, access, shares)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    13,
                ) {
                    bindString(0, list.id)
                    bindString(1, list.mode)
                    bindString(2, list.kind)
                    bindString(3, list.name)
                    bindString(4, list.source)
                    bindString(5, list.remoteId)
                    bindLong(6, if (list.hidden) 1 else 0)
                    bindLong(7, list.sortKey)
                    bindLong(8, list.createdAt)
                    bindLong(9, ts)
                    bindString(10, list.owner)
                    bindString(11, if (list.owner == null) ACCESS_OWNER else if (list.canEdit) ACCESS_READ_WRITE else ACCESS_READ_ONLY)
                    bindString(12, encodeShares(list.shares))
                }
                list.items.forEach { item ->
                    upsertItem(item, ts)
                    if (item.unavailable) {
                        driver.execute(null, "UPDATE lib_item SET unavailable = 1 WHERE id = ?", 1) { bindString(0, item.id) }
                    }
                }
                val listMode = list.mode.ifEmpty { AppMode.Music.key }
                list.entries.forEach { entry ->
                    driver.execute(
                        null,
                        "INSERT OR REPLACE INTO lib_entry(list_id, item_id, source, sort_key, added_at, mode) VALUES (?, ?, ?, ?, ?, ?)",
                        6,
                    ) {
                        bindString(0, list.id)
                        bindString(1, entry.itemId)
                        bindString(2, entry.source)
                        bindLong(3, entry.position)
                        bindLong(4, entry.addedAt)
                        bindString(5, entry.mode?.takeIf { list.kind == OwnListKind.Playlist.key && AppMode.of(it) != null } ?: listMode)
                    }
                }
                list.removed.forEach { (itemId, at) ->
                    driver.execute(null, "INSERT OR REPLACE INTO lib_removed(list_id, item_id, removed_at) VALUES (?, ?, ?)", 3) {
                        bindString(0, list.id)
                        bindString(1, itemId)
                        bindLong(2, at)
                    }
                }
            }
        }
        ensureFixedLists()
        refreshMembership()
        changed()
        true
    }

    private fun pendingCount(): Long =
        driver.executeQuery(null, "SELECT COUNT(*) FROM lib_change", { c ->
            QueryResult.Value(if (c.next().value) c.getLong(0) ?: 0L else 0L)
        }, 0).value

    private suspend fun setMember(listId: String, mode: AppMode, item: OwnItem, member: Boolean) = withContext(io) {
        ensureFixedLists()
        tx.transaction { if (member) addEntry(listId, item, mode) else removeEntry(listId, item.id) }
        refreshMembership()
        changed()
    }

    private fun addEntry(listId: String, item: OwnItem, addedIn: AppMode) {
        val ts = now()
        val mode = (fixedMode(listId) ?: addedIn).key
        upsertItem(item, ts)
        driver.execute(null, "DELETE FROM lib_removed WHERE list_id = ? AND item_id = ?", 2) {
            bindString(0, listId)
            bindString(1, item.id)
        }
        driver.execute(
            null,
            """
            INSERT OR IGNORE INTO lib_entry(list_id, item_id, source, sort_key, added_at, mode)
            VALUES (?, ?, ?, (SELECT COALESCE(MAX(sort_key), -1) + 1 FROM lib_entry WHERE list_id = ?), ?, ?)
            """.trimIndent(),
            6,
        ) {
            bindString(0, listId)
            bindString(1, item.id)
            bindString(2, LibrarySource.APP)
            bindString(3, listId)
            bindLong(4, ts)
            bindString(5, mode)
        }
        queueEntryAdd(listId, item, ts, mode)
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

    private fun insertList(id: String, mode: String, kind: OwnListKind, name: String, source: String, remoteId: String?) {
        val ts = now()
        driver.execute(
            null,
            """
            INSERT OR IGNORE INTO lib_list(id, mode, kind, name, source, remote_id, hidden, sort_key, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, 0, (SELECT COALESCE(MAX(sort_key), -1) + 1 FROM lib_list), ?, ?)
            """.trimIndent(),
            8,
        ) {
            bindString(0, id)
            bindString(1, mode)
            bindString(2, kind.key)
            bindString(3, name)
            bindString(4, source)
            bindString(5, remoteId)
            bindLong(6, ts)
            bindLong(7, ts)
        }
    }

    private var fixedListsReady = false

    private fun ensureFixedLists() {
        if (fixedListsReady) return
        AppMode.entries.forEach { mode ->
            insertList(fixedListId(mode, OwnListKind.Liked), mode.key, OwnListKind.Liked, "", LibrarySource.APP, null)
            insertList(fixedListId(mode, OwnListKind.Kids), mode.key, OwnListKind.Kids, "", LibrarySource.APP, null)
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
        while (cursor.next().value) out += readItem(cursor)
        return QueryResult.Value(out)
    }

    private fun readItem(cursor: SqlCursor) = OwnItem(
        videoId = cursor.getString(0)!!.removePrefix(OwnItem.YT_PREFIX),
        title = cursor.getString(1)!!,
        artist = cursor.getString(2),
        channelUrl = cursor.getString(3),
        thumbnailUrl = cursor.getString(4),
        duration = cursor.getString(5),
        durationMs = cursor.getLong(6),
        unavailable = cursor.getLong(7) == 1L,
    )

    private fun queueEntryAdd(listId: String, item: OwnItem, at: Long, mode: String) = queue("entry_add") {
        put("list", JsonPrimitive(listId))
        put("mode", JsonPrimitive(mode))
        put("item", JsonPrimitive(item.id))
        put("title", JsonPrimitive(item.title))
        put("artist", JsonPrimitive(item.artist))
        put("channel_url", JsonPrimitive(item.channelUrl))
        put("thumbnail_url", JsonPrimitive(item.thumbnailUrl))
        put("duration", JsonPrimitive(item.duration))
        put("duration_ms", JsonPrimitive(item.durationMs))
        put("at", JsonPrimitive(at))
    }

    private fun itemJson(item: OwnItem): JsonObject = buildJsonObject {
        put("id", JsonPrimitive(item.id))
        put("title", JsonPrimitive(item.title))
        put("artist", JsonPrimitive(item.artist))
        put("channel_url", JsonPrimitive(item.channelUrl))
        put("thumbnail_url", JsonPrimitive(item.thumbnailUrl))
        put("duration", JsonPrimitive(item.duration))
        put("duration_ms", JsonPrimitive(item.durationMs))
    }

    private inline fun queue(op: String, fields: JsonObjectBuilder.() -> Unit) {
        if (!linked) return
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
        const val ACCESS_OWNER = "owner"
        const val ACCESS_READ_WRITE = "rw"
        const val ACCESS_READ_ONLY = "ro"

        private const val NO_MODE = ""

        /**
         * The id an imported playlist has on every device and on the server. YouTube and YT Music list the
         * same playlists of one account under the same ids, so both name one list.
         */
        fun sourceListId(source: String, remoteId: String): String {
            val family = if (source == LibrarySource.YT_MUSIC || source == LibrarySource.YOUTUBE) "yt" else source
            return "src:$family:$remoteId"
        }

        /** The mode of a Liked or Kids list, null for a playlist's id. */
        private fun fixedMode(listId: String): AppMode? = AppMode.entries.firstOrNull { mode ->
            listId == fixedListId(mode, OwnListKind.Liked) || listId == fixedListId(mode, OwnListKind.Kids)
        }

        private fun encodeShares(shares: List<OwnShare>): String =
            shares.joinToString(",") { it.handle + ":" + if (it.canEdit) ACCESS_READ_WRITE else ACCESS_READ_ONLY }

        private fun decodeShares(text: String): List<OwnShare> = text.split(',').mapNotNull { part ->
            val (handle, access) = part.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            OwnShare(handle, access == ACCESS_READ_WRITE)
        }

        private const val ITEM_COLUMNS =
            "i.id, i.title, i.artist, i.channel_url, i.thumbnail_url, i.duration, i.duration_ms, i.unavailable"

        fun fixedListId(mode: AppMode, kind: OwnListKind): String = "${kind.key}:${mode.key}"
    }
}
