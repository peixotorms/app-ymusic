package io.ymusic.ui.ownlibrary

import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema

/**
 * The user's own library. An entry is one source's claim that an item belongs to a list, so a list can
 * mix sources and a re-import replaces only its own source's entries. [lib_removed] holds items the
 * user took out here while a read-only source still lists them. [lib_change] queues what a sync server
 * has not been told yet.
 */
object OwnLibrarySchema : SqlSchema<QueryResult.Value<Unit>> {
    override val version: Long get() = 1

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
                updated_at INTEGER NOT NULL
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
    ): QueryResult.Value<Unit> = QueryResult.Unit

    private fun SqlDriver.exec(sql: String) {
        execute(null, sql, 0)
    }
}
