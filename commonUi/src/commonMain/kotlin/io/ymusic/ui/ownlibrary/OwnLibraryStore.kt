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
 * [sources] are the sources with at least one entry in the list. [owner] is the handle of the account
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

data class RemoteEntry(val itemId: String, val source: String, val position: Long, val addedAt: Long)

/** What left a Liked or Kids list lately, as the sync server holds it. */
data class RemoteTrash(val listId: String, val item: OwnItem, val removedAt: Long)

/** An item that left the Liked or Kids list [listId] at [removedAt] and can be put back. */
data class TrashedItem(val listId: String, val kind: OwnListKind, val item: OwnItem, val removedAt: Long)

/** A deleted playlist. One of a source stays known for good, so an import never brings it back. */
data class DeletedList(
    val id: String,
    val mode: String,
    val name: String,
    val source: String,
    val remoteId: String?,
    val deletedAt: Long,
    val itemCount: Int,
)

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
 * The user's own likes, Kids lists and playlists, per [AppMode]: each service has its own. Every change
 * is made here first; while [linked] to a sync server it is also queued in `lib_change`, and what the
 * server holds replaces the local copy list by list. This library overrules its sources: what was
 * removed, renamed or deleted here stays so, whatever YouTube still lists.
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

    /**
     * Liked and Kids show one of their items, another each time the app starts: their entries are ranked by
     * the item id read from this place on, which mixes them without the picture changing at every write.
     */
    private val previewFrom = (5..12).random()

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
                CASE l.kind WHEN 'playlist' THEN
                    (SELECT i.thumbnail_url FROM lib_entry e JOIN lib_item i ON i.id = e.item_id
                        WHERE e.list_id = l.id AND i.thumbnail_url IS NOT NULL AND NOT EXISTS (
                            SELECT 1 FROM lib_removed r WHERE r.list_id = e.list_id AND r.item_id = e.item_id)
                        ORDER BY e.sort_key, e.added_at LIMIT 1)
                ELSE
                    (SELECT i.thumbnail_url FROM lib_entry e JOIN lib_item i ON i.id = e.item_id
                        WHERE e.list_id = l.id AND i.thumbnail_url IS NOT NULL AND NOT EXISTS (
                            SELECT 1 FROM lib_removed r WHERE r.list_id = e.list_id AND r.item_id = e.item_id)
                        ORDER BY substr(e.item_id, $previewFrom), e.item_id LIMIT 1)
                END,
                l.owner, l.access, l.shares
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
                        owner = cursor.getString(10),
                        canEdit = cursor.getString(11) != ACCESS_READ_ONLY,
                        shares = decodeShares(cursor.getString(12).orEmpty()),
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

    /**
     * The list's items, without the ones removed here, in the order they were given. Items never placed tie:
     * the newest first in Liked and Kids, the oldest first in a playlist.
     */
    suspend fun items(listId: String): List<OwnItem> = withContext(io) {
        driver.executeQuery(
            null,
            """
            SELECT $ITEM_COLUMNS, MIN(e.sort_key) AS pos, MAX(e.added_at) AS added
            FROM lib_entry e JOIN lib_item i ON i.id = e.item_id JOIN lib_list l ON l.id = e.list_id
            WHERE e.list_id = ? AND NOT EXISTS (
                SELECT 1 FROM lib_removed r WHERE r.list_id = e.list_id AND r.item_id = e.item_id)
            GROUP BY e.item_id
            ORDER BY pos, CASE l.kind WHEN 'playlist' THEN added ELSE -added END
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
        insertList(id, mode, OwnListKind.Playlist, name, LibrarySource.APP, null, first = true)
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

    /**
     * Deletes a playlist. It stays in [deletedPlaylists], with its items, until restored; one of a source
     * is not brought back by an import. A playlist another account shares is only dropped from this library.
     */
    suspend fun deletePlaylist(listId: String) = withContext(io) {
        tx.transaction {
            val shared = driver.executeQuery(null, "SELECT owner IS NOT NULL FROM lib_list WHERE id = ? AND kind = 'playlist'", { c ->
                QueryResult.Value(if (c.next().value) c.getLong(0) == 1L else null)
            }, 1) { bindString(0, listId) }.value ?: return@transaction
            if (shared) {
                driver.execute(null, "DELETE FROM lib_entry WHERE list_id = ?", 1) { bindString(0, listId) }
                driver.execute(null, "DELETE FROM lib_removed WHERE list_id = ?", 1) { bindString(0, listId) }
            } else {
                driver.execute(
                    null,
                    """
                    INSERT OR REPLACE INTO lib_deleted(id, mode, name, source, remote_id, deleted_at, item_count)
                    SELECT l.id, l.mode, l.name, l.source, l.remote_id, ?,
                        (SELECT COUNT(DISTINCT e.item_id) FROM lib_entry e WHERE e.list_id = l.id)
                    FROM lib_list l WHERE l.id = ?
                    """.trimIndent(),
                    2,
                ) {
                    bindLong(0, now())
                    bindString(1, listId)
                }
            }
            driver.execute(null, "DELETE FROM lib_list WHERE id = ?", 1) { bindString(0, listId) }
        }
        queue("list_delete") { put("list", JsonPrimitive(listId)) }
        changed()
    }

    /** The [mode]'s playlists deleted in the last [KEEP_DAYS] days, newest first. */
    suspend fun deletedPlaylists(mode: AppMode): List<DeletedList> = withContext(io) {
        driver.executeQuery(
            null,
            "SELECT id, mode, name, source, remote_id, deleted_at, item_count FROM lib_deleted WHERE mode = ? AND deleted_at >= ? ORDER BY deleted_at DESC",
            { c ->
                val out = ArrayList<DeletedList>()
                while (c.next().value) {
                    out += DeletedList(c.getString(0)!!, c.getString(1)!!, c.getString(2)!!, c.getString(3)!!, c.getString(4), c.getLong(5) ?: 0L, c.getLong(6)?.toInt() ?: 0)
                }
                QueryResult.Value(out)
            },
            2,
        ) {
            bindString(0, mode.key)
            bindLong(1, keepSince())
        }.value
    }

    /** Brings a deleted playlist back, with the items this device still holds; the sync server returns the rest. */
    suspend fun restorePlaylist(listId: String) = withContext(io) {
        tx.transaction {
            driver.execute(
                null,
                """
                INSERT OR IGNORE INTO lib_list(id, mode, kind, name, source, remote_id, hidden, sort_key, created_at, updated_at)
                SELECT d.id, d.mode, 'playlist', d.name, d.source, d.remote_id, 0,
                    (SELECT COALESCE(MAX(sort_key), -1) + 1 FROM lib_list WHERE mode = d.mode), ?, ?
                FROM lib_deleted d WHERE d.id = ?
                """.trimIndent(),
                3,
            ) {
                bindLong(0, now())
                bindLong(1, now())
                bindString(2, listId)
            }
            driver.execute(null, "DELETE FROM lib_deleted WHERE id = ?", 1) { bindString(0, listId) }
        }
        queue("list_restore") { put("list", JsonPrimitive(listId)) }
        changed()
    }

    /** What left the [mode]'s Liked and Kids lists in the last [KEEP_DAYS] days and is still out, newest first. */
    suspend fun trash(mode: AppMode): List<TrashedItem> = withContext(io) {
        driver.executeQuery(
            null,
            """
            SELECT $ITEM_COLUMNS, t.list_id, t.removed_at FROM lib_trash t JOIN lib_item i ON i.id = t.item_id
            WHERE t.list_id IN (?, ?) AND t.removed_at >= ? ORDER BY t.removed_at DESC
            """.trimIndent(),
            { c ->
                val out = ArrayList<TrashedItem>()
                while (c.next().value) {
                    val listId = c.getString(8)!!
                    val kind = if (listId == fixedListId(mode, OwnListKind.Liked)) OwnListKind.Liked else OwnListKind.Kids
                    out += TrashedItem(listId, kind, readItem(c), c.getLong(9) ?: 0L)
                }
                QueryResult.Value(out)
            },
            3,
        ) {
            bindString(0, fixedListId(mode, OwnListKind.Liked))
            bindString(1, fixedListId(mode, OwnListKind.Kids))
            bindLong(2, keepSince())
        }.value
    }

    /** Puts an item of [trash] back into the list it left. */
    suspend fun restoreItem(listId: String, videoId: String) = withContext(io) {
        val itemId = OwnItem.YT_PREFIX + videoId
        tx.transaction {
            val listed = driver.executeQuery(null, "SELECT 1 FROM lib_entry WHERE list_id = ? AND item_id = ? LIMIT 1", { c ->
                QueryResult.Value(c.next().value)
            }, 2) {
                bindString(0, listId)
                bindString(1, itemId)
            }.value
            if (!listed) insertAppEntry(listId, itemId, now())
            forgetRemoval(listId, itemId)
        }
        queue("entry_restore") {
            put("list", JsonPrimitive(listId))
            put("item", JsonPrimitive(itemId))
        }
        refreshMembership()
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

    /** Rewrites a list's order to [videoIds]. */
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
     * source drops it, that removal is forgotten. A playlist deleted here is left deleted, and one renamed
     * here keeps its name. Songs liked in YT Music are left out of YouTube's liked videos, which lists them too.
     *
     * [remoteId] null targets the mode's Liked list; otherwise the playlist the source knows by that id.
     */
    suspend fun replaceSourceSnapshot(
        mode: AppMode,
        source: String,
        remoteId: String?,
        name: String,
        items: List<OwnItem>,
    ) = withContext(io) {
        ensureFixedLists()
        var announce = false
        val listId = if (remoteId == null) {
            fixedListId(mode, OwnListKind.Liked)
        } else if (isDeleted(sourceListId(mode, source, remoteId))) {
            return@withContext
        } else {
            sourceListId(mode, source, remoteId).also { id ->
                val known = driver.executeQuery(null, "SELECT name, source_name FROM lib_list WHERE id = ?", { c ->
                    QueryResult.Value(if (c.next().value) c.getString(0)!! to c.getString(1) else null)
                }, 1) { bindString(0, id) }.value
                if (known == null) {
                    insertList(id, mode, OwnListKind.Playlist, name, source, remoteId)
                    announce = true
                } else if (known.second != name) {
                    val renamedHere = known.second != null && known.first != known.second
                    driver.execute(null, "UPDATE lib_list SET name = ?, source = ?, remote_id = ?, updated_at = ? WHERE id = ?", 5) {
                        bindString(0, if (renamedHere) known.first else name)
                        bindString(1, source)
                        bindString(2, remoteId)
                        bindLong(3, now())
                        bindString(4, id)
                    }
                    announce = true
                }
                driver.execute(null, "UPDATE lib_list SET source_name = ? WHERE id = ?", 2) {
                    bindString(0, name)
                    bindString(1, id)
                }
            }
        }
        val likedVideos = fixedListId(AppMode.Video, OwnListKind.Liked)
        val likedMusic = fixedListId(AppMode.Music, OwnListKind.Liked)
        val songs = if (listId == likedVideos && source == LibrarySource.YOUTUBE) sourceItemIds(likedMusic, LibrarySource.YT_MUSIC).toSet() else emptySet()
        val ts = now()
        val incoming = LinkedHashMap<String, OwnItem>()
        items.forEach { if (it.id !in songs) incoming.getOrPut(it.id) { it } }
        // A playlist follows its source's order. Liked keeps the order given here: what the source adds goes on top.
        val keepsOrder = remoteId == null
        tx.transaction {
            val known = sourceItemIds(listId, source)
            val knownIds = known.toSet()
            val unchanged = if (keepsOrder) knownIds == incoming.keys else known == incoming.keys.toList()
            if (announce || !unchanged) {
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
            val added = ArrayList<Pair<OwnItem, Long>>()
            incoming.values.forEach { item ->
                upsertItem(item, ts)
                val position = index
                if (item.id !in knownIds) {
                    added += item to position
                } else if (!keepsOrder) {
                    driver.execute(null, "UPDATE lib_entry SET sort_key = ? WHERE list_id = ? AND item_id = ? AND source = ?", 4) {
                        bindLong(0, position)
                        bindString(1, listId)
                        bindString(2, item.id)
                        bindString(3, source)
                    }
                }
                index++
            }
            // The source lists its newest first: earlier positions get later times, and are placed last to end on top.
            added.asReversed().forEach { (item, position) ->
                val place = if (keepsOrder) newPlace(listId, item.id) else position
                driver.execute(null, "INSERT INTO lib_entry(list_id, item_id, source, sort_key, added_at, mode) VALUES (?, ?, ?, ?, ?, ?)", 6) {
                    bindString(0, listId)
                    bindString(1, item.id)
                    bindString(2, source)
                    bindLong(3, place)
                    bindLong(4, ts - position)
                    bindString(5, mode.key)
                }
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
            if (listId == likedMusic && source == LibrarySource.YT_MUSIC) {
                driver.execute(
                    null,
                    "DELETE FROM lib_entry WHERE list_id = ? AND source = ? AND item_id IN (SELECT item_id FROM lib_entry WHERE list_id = ? AND source = ?)",
                    4,
                ) {
                    bindString(0, likedVideos)
                    bindString(1, LibrarySource.YOUTUBE)
                    bindString(2, likedMusic)
                    bindString(3, LibrarySource.YT_MUSIC)
                }
            }
        }
        refreshMembership()
        changed()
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
        val buried = mutableListOf<String>()
        driver.executeQuery(null, "SELECT id, remote_id FROM lib_deleted WHERE mode = ? AND source = ? AND remote_id IS NOT NULL", { c ->
            while (c.next().value) if (c.getString(1) !in keepRemoteIds) buried += c.getString(0)!!
            QueryResult.Unit
        }, 2) {
            bindString(0, mode.key)
            bindString(1, source)
        }
        if (stale.isEmpty() && buried.isEmpty()) return@withContext
        queue("source_lists") {
            put("mode", JsonPrimitive(mode.key))
            put("source", JsonPrimitive(source))
            put("keep", buildJsonArray { keepRemoteIds.forEach { add(JsonPrimitive(it)) } })
        }
        tx.transaction {
            buried.forEach { listId ->
                driver.execute(null, "DELETE FROM lib_entry WHERE list_id = ?", 1) { bindString(0, listId) }
                driver.execute(null, "DELETE FROM lib_removed WHERE list_id = ?", 1) { bindString(0, listId) }
                driver.execute(null, "DELETE FROM lib_deleted WHERE id = ?", 1) { bindString(0, listId) }
            }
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
                    driver.execute(null, "UPDATE lib_list SET source = ?, remote_id = NULL, source_name = NULL WHERE id = ?", 2) {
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
            data class Row(
                val id: String,
                val mode: String,
                val kind: String,
                val name: String,
                val source: String,
                val remoteId: String?,
                val hidden: Boolean,
                val deletedAt: Long? = null,
            )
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
            driver.executeQuery(null, "SELECT id, mode, name, source, remote_id, deleted_at FROM lib_deleted", { c ->
                while (c.next().value) {
                    rows += Row(c.getString(0)!!, c.getString(1)!!, OwnListKind.Playlist.key, c.getString(2)!!, c.getString(3)!!, c.getString(4), false, c.getLong(5))
                }
                QueryResult.Unit
            }, 0)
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
                val bySource = LinkedHashMap<String, MutableList<Pair<OwnItem, Long>>>()
                driver.executeQuery(
                    null,
                    "SELECT $ITEM_COLUMNS, e.source, e.added_at FROM lib_entry e JOIN lib_item i ON i.id = e.item_id WHERE e.list_id = ? ORDER BY e.sort_key",
                    { c ->
                        while (c.next().value) {
                            bySource.getOrPut(c.getString(8)!!) { ArrayList() } += readItem(c) to (c.getLong(9) ?: 0L)
                        }
                        QueryResult.Unit
                    },
                    1,
                ) { bindString(0, row.id) }
                bySource.forEach { (source, entries) ->
                    if (source == LibrarySource.APP) {
                        entries.forEach { (item, at) -> queueEntryAdd(row.id, item, at) }
                    } else if (row.kind == OwnListKind.Liked.key || row.remoteId != null) {
                        queue("source_snapshot") {
                            put("mode", JsonPrimitive(row.mode))
                            put("source", JsonPrimitive(source))
                            put("remote_id", if (row.kind == OwnListKind.Liked.key) JsonNull else JsonPrimitive(row.remoteId))
                            put("name", JsonPrimitive(row.name))
                            put("items", buildJsonArray { entries.forEach { add(itemJson(it.first)) } })
                            put("at", JsonPrimitive(entries.maxOf { it.second }))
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
                if (row.deletedAt != null) {
                    queue("list_delete") {
                        put("list", JsonPrimitive(row.id))
                        put("at", JsonPrimitive(row.deletedAt))
                    }
                }
            }
            // An item that left Liked or Kids with no source behind it: the server only learns of it from an add and a remove.
            data class Gone(val listId: String, val item: OwnItem, val at: Long)
            val gone = ArrayList<Gone>()
            driver.executeQuery(
                null,
                """
                SELECT $ITEM_COLUMNS, t.list_id, t.removed_at FROM lib_trash t JOIN lib_item i ON i.id = t.item_id
                WHERE NOT EXISTS (SELECT 1 FROM lib_removed r WHERE r.list_id = t.list_id AND r.item_id = t.item_id)
                """.trimIndent(),
                { c ->
                    while (c.next().value) gone += Gone(c.getString(8)!!, readItem(c), c.getLong(9) ?: 0L)
                    QueryResult.Unit
                },
                0,
            )
            gone.forEach { (listId, item, at) ->
                queueEntryAdd(listId, item, at)
                queue("entry_remove") {
                    put("list", JsonPrimitive(listId))
                    put("item", JsonPrimitive(item.id))
                    put("at", JsonPrimitive(at))
                }
            }
        }
        changed()
    }

    /** Empties the library: the account it was synced with is no longer the one in use. */
    suspend fun wipe() = withContext(io) {
        tx.transaction {
            listOf("lib_entry", "lib_removed", "lib_list", "lib_item", "lib_change", "lib_trash", "lib_deleted").forEach { driver.execute(null, "DELETE FROM $it", 0) }
        }
        fixedListsReady = false
        ensureFixedLists()
        refreshMembership()
        changed()
    }

    /**
     * Replaces each of [lists] with the server's copy, drops the [gone] ones, and takes the server's
     * [trash] and [deleted] playlists as they are. Does nothing and returns false while changes are still
     * queued: the server has not seen them, so its copy would undo them.
     */
    suspend fun applyRemote(
        lists: List<RemoteList>,
        gone: List<String>,
        trash: List<RemoteTrash>,
        deleted: List<DeletedList>,
    ): Boolean = withContext(io) {
        if (pendingCount() > 0) return@withContext false
        val ts = now()
        tx.transaction {
            driver.execute(null, "DELETE FROM lib_trash", 0)
            trash.forEach { entry ->
                upsertItem(entry.item, ts)
                driver.execute(null, "INSERT OR REPLACE INTO lib_trash(list_id, item_id, removed_at) VALUES (?, ?, ?)", 3) {
                    bindString(0, entry.listId)
                    bindString(1, entry.item.id)
                    bindLong(2, entry.removedAt)
                }
            }
            driver.execute(null, "DELETE FROM lib_deleted", 0)
            deleted.forEach { list ->
                driver.execute(
                    null,
                    "INSERT OR REPLACE INTO lib_deleted(id, mode, name, source, remote_id, deleted_at, item_count) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    7,
                ) {
                    bindString(0, list.id)
                    bindString(1, list.mode)
                    bindString(2, list.name)
                    bindString(3, list.source)
                    bindString(4, list.remoteId)
                    bindLong(5, list.deletedAt)
                    bindLong(6, list.itemCount.toLong())
                }
                driver.execute(null, "DELETE FROM lib_list WHERE id = ? AND kind = 'playlist'", 1) { bindString(0, list.id) }
            }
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
                        bindString(5, list.mode)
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

    private suspend fun setMember(listId: String, item: OwnItem, member: Boolean) = withContext(io) {
        ensureFixedLists()
        tx.transaction { if (member) addEntry(listId, item) else removeEntry(listId, item.id) }
        refreshMembership()
        changed()
    }

    private fun addEntry(listId: String, item: OwnItem) {
        val ts = now()
        upsertItem(item, ts)
        forgetRemoval(listId, item.id)
        insertAppEntry(listId, item.id, ts)
        queueEntryAdd(listId, item, ts)
    }

    private fun insertAppEntry(listId: String, itemId: String, ts: Long) {
        val place = newPlace(listId, itemId)
        driver.execute(
            null,
            """
            INSERT OR IGNORE INTO lib_entry(list_id, item_id, source, sort_key, added_at, mode)
            VALUES (?, ?, ?, ?, ?, COALESCE((SELECT mode FROM lib_list WHERE id = ?), 'music'))
            """.trimIndent(),
            6,
        ) {
            bindString(0, listId)
            bindString(1, itemId)
            bindString(2, LibrarySource.APP)
            bindLong(3, place)
            bindLong(4, ts)
            bindString(5, listId)
        }
    }

    /**
     * Where a new entry of [itemId] goes in [listId]: the place the item already has there from another source,
     * else the top of Liked or Kids, else the end of a playlist.
     */
    private fun newPlace(listId: String, itemId: String): Long {
        val fixed = listId.startsWith(OwnListKind.Liked.key + ":") || listId.startsWith(OwnListKind.Kids.key + ":")
        val edge = if (fixed) "COALESCE(MIN(sort_key), 1) - 1" else "COALESCE(MAX(sort_key), -1) + 1"
        return driver.executeQuery(
            null,
            "SELECT COALESCE((SELECT MIN(sort_key) FROM lib_entry WHERE list_id = ? AND item_id = ?), (SELECT $edge FROM lib_entry WHERE list_id = ?))",
            { c -> QueryResult.Value(if (c.next().value) c.getLong(0) ?: 0L else 0L) },
            3,
        ) {
            bindString(0, listId)
            bindString(1, itemId)
            bindString(2, listId)
        }.value
    }

    private fun forgetRemoval(listId: String, itemId: String) {
        listOf("lib_removed", "lib_trash").forEach { table ->
            driver.execute(null, "DELETE FROM $table WHERE list_id = ? AND item_id = ?", 2) {
                bindString(0, listId)
                bindString(1, itemId)
            }
        }
    }

    private fun isDeleted(listId: String): Boolean =
        driver.executeQuery(null, "SELECT 1 FROM lib_deleted WHERE id = ?", { c -> QueryResult.Value(c.next().value) }, 1) {
            bindString(0, listId)
        }.value

    private fun sourceItemIds(listId: String, source: String): List<String> {
        val ids = mutableListOf<String>()
        driver.executeQuery(null, "SELECT item_id FROM lib_entry WHERE list_id = ? AND source = ? ORDER BY sort_key", { c ->
            while (c.next().value) ids += c.getString(0)!!
            QueryResult.Unit
        }, 2) {
            bindString(0, listId)
            bindString(1, source)
        }
        return ids
    }

    /** Drops the app's own entry; where a read-only source still lists the item, records that it was removed here. */
    private fun removeEntry(listId: String, itemId: String) {
        val ts = now()
        // What leaves Liked or Kids can be put back from History.
        driver.execute(
            null,
            """
            INSERT OR REPLACE INTO lib_trash(list_id, item_id, removed_at)
            SELECT ?, ?, ? WHERE EXISTS (SELECT 1 FROM lib_list l WHERE l.id = ? AND l.kind != 'playlist')
                AND EXISTS (SELECT 1 FROM lib_entry e WHERE e.list_id = ? AND e.item_id = ?)
                AND NOT EXISTS (SELECT 1 FROM lib_removed r WHERE r.list_id = ? AND r.item_id = ?)
            """.trimIndent(),
            8,
        ) {
            bindString(0, listId)
            bindString(1, itemId)
            bindLong(2, ts)
            bindString(3, listId)
            bindString(4, listId)
            bindString(5, itemId)
            bindString(6, listId)
            bindString(7, itemId)
        }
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

    /** [first] lists it before the mode's other playlists, as a playlist just made is; else it goes after them. */
    private fun insertList(id: String, mode: AppMode, kind: OwnListKind, name: String, source: String, remoteId: String?, first: Boolean = false) {
        val ts = now()
        val place = if (first) "COALESCE(MIN(sort_key), 1) - 1" else "COALESCE(MAX(sort_key), -1) + 1"
        driver.execute(
            null,
            """
            INSERT OR IGNORE INTO lib_list(id, mode, kind, name, source, remote_id, hidden, sort_key, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, 0, (SELECT $place FROM lib_list WHERE mode = ?), ?, ?)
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

    private fun queueEntryAdd(listId: String, item: OwnItem, at: Long) = queue("entry_add") {
        put("list", JsonPrimitive(listId))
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

    private fun keepSince(): Long = now() - KEEP_DAYS * 24L * 60 * 60 * 1000

    companion object {
        const val SHUFFLE_LIMIT = 1000

        /** How long History offers a removed like or a deleted playlist back. */
        const val KEEP_DAYS = 30
        const val ACCESS_OWNER = "owner"
        const val ACCESS_READ_WRITE = "rw"
        const val ACCESS_READ_ONLY = "ro"

        /** The id an imported playlist has on every device and on the server: one per service. */
        fun sourceListId(mode: AppMode, source: String, remoteId: String): String = "src:${mode.key}:$source:$remoteId"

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
