package io.ymusic.ui.ownlibrary

import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema

/**
 * The user's own library. An entry is one source's claim that an item belongs to a list, so a list can
 * mix sources and a re-import replaces only its own source's entries. An entry's `mode` is what the item
 * was added as; a playlist has no mode of its own and holds both kinds. [lib_removed] holds items the
 * user took out here while a read-only source still lists them. [lib_change] queues what the sync
 * server has not been told yet. A list another account shares has that account's handle in `owner`.
 */
object OwnLibrarySchema : SqlSchema<QueryResult.Value<Unit>> {
    override val version: Long get() = 3

    override fun create(driver: SqlDriver): QueryResult.Value<Unit> {
        driver.exec(
            """
            CREATE TABLE lib_item (
                id TEXT PRIMARY KEY NOT NULL,
                title TEXT NOT NULL,
                artist TEXT,
                channel_url TEXT,
                thumbnail_url TEXT,
                duration TEXT,
                duration_ms INTEGER,
                unavailable INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        driver.exec(
            """
            CREATE TABLE lib_list (
                id TEXT PRIMARY KEY NOT NULL,
                mode TEXT NOT NULL,
                kind TEXT NOT NULL,
                name TEXT NOT NULL,
                source TEXT NOT NULL,
                remote_id TEXT,
                hidden INTEGER NOT NULL DEFAULT 0,
                sort_key INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                owner TEXT,
                access TEXT NOT NULL DEFAULT 'owner',
                shares TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        driver.exec("CREATE INDEX lib_list_mode ON lib_list(mode, sort_key)")
        driver.exec(
            """
            CREATE TABLE lib_entry (
                list_id TEXT NOT NULL,
                item_id TEXT NOT NULL,
                source TEXT NOT NULL,
                sort_key INTEGER NOT NULL,
                added_at INTEGER NOT NULL,
                mode TEXT NOT NULL DEFAULT 'music',
                PRIMARY KEY (list_id, item_id, source)
            )
            """.trimIndent(),
        )
        driver.exec("CREATE INDEX lib_entry_item ON lib_entry(item_id)")
        driver.exec(
            """
            CREATE TABLE lib_removed (
                list_id TEXT NOT NULL,
                item_id TEXT NOT NULL,
                removed_at INTEGER NOT NULL,
                PRIMARY KEY (list_id, item_id)
            )
            """.trimIndent(),
        )
        driver.exec(
            """
            CREATE TABLE lib_change (
                seq INTEGER PRIMARY KEY AUTOINCREMENT,
                payload TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        return QueryResult.Unit
    }

    override fun migrate(
        driver: SqlDriver,
        oldVersion: Long,
        newVersion: Long,
        vararg callbacks: AfterVersion,
    ): QueryResult.Value<Unit> {
        if (oldVersion < 2) {
            driver.exec("ALTER TABLE lib_list ADD COLUMN owner TEXT")
            driver.exec("ALTER TABLE lib_list ADD COLUMN access TEXT NOT NULL DEFAULT 'owner'")
            driver.exec("ALTER TABLE lib_list ADD COLUMN shares TEXT NOT NULL DEFAULT ''")
            // An imported playlist gets the id every device and the server derive for it.
            val imported = "SELECT id FROM lib_list WHERE source != 'app' AND remote_id IS NOT NULL"
            val derived = "(SELECT 'src:' || l.mode || ':' || l.source || ':' || l.remote_id FROM lib_list l WHERE l.id = list_id)"
            driver.exec("UPDATE lib_entry SET list_id = $derived WHERE list_id IN ($imported)")
            driver.exec("UPDATE lib_removed SET list_id = $derived WHERE list_id IN ($imported)")
            driver.exec(
                "UPDATE lib_list SET id = 'src:' || mode || ':' || source || ':' || remote_id WHERE source != 'app' AND remote_id IS NOT NULL",
            )
            // Queued before there was a server to send to, under the old ids; linking sends the whole library.
            driver.exec("DELETE FROM lib_change")
        }
        if (oldVersion < 3) {
            driver.exec("ALTER TABLE lib_entry ADD COLUMN mode TEXT NOT NULL DEFAULT 'music'")
            driver.exec("UPDATE lib_entry SET mode = 'video' WHERE list_id IN (SELECT id FROM lib_list WHERE mode = 'video')")
            // YouTube and YT Music list the same playlists: one imported per mode becomes one list.
            val perMode = "source IN ('youtube', 'ytmusic') AND remote_id IS NOT NULL AND owner IS NULL AND id != 'src:yt:' || remote_id"
            val moved = "list_id IN (SELECT id FROM lib_list WHERE $perMode)"
            val merged = "(SELECT 'src:yt:' || l.remote_id FROM lib_list l WHERE l.id = list_id)"
            driver.exec("UPDATE OR IGNORE lib_entry SET list_id = $merged WHERE $moved")
            driver.exec("DELETE FROM lib_entry WHERE $moved")
            driver.exec("UPDATE OR IGNORE lib_removed SET list_id = $merged WHERE $moved")
            driver.exec("DELETE FROM lib_removed WHERE $moved")
            driver.exec(
                """
                INSERT OR IGNORE INTO lib_list(id, mode, kind, name, source, remote_id, hidden, sort_key, created_at, updated_at)
                SELECT 'src:yt:' || remote_id, '', 'playlist', name, MIN(source), remote_id, MIN(hidden), MIN(sort_key), MIN(created_at), MAX(updated_at)
                FROM lib_list WHERE $perMode GROUP BY remote_id
                """.trimIndent(),
            )
            driver.exec("DELETE FROM lib_list WHERE $perMode")
            driver.exec("UPDATE lib_list SET mode = '' WHERE kind = 'playlist' AND owner IS NULL")
        }
        return QueryResult.Unit
    }

    private fun SqlDriver.exec(sql: String) {
        execute(null, sql, 0)
    }
}
