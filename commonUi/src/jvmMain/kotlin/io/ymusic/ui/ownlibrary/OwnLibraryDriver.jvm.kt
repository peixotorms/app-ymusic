package io.ymusic.ui.ownlibrary

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.util.Properties

/** JVM (JDBC) [SqlDriver] for the user's own library. Pass a filesystem path, or ":memory:". */
fun ownLibraryJdbcDriver(path: String): SqlDriver {
    val url = if (path == ":memory:") JdbcSqliteDriver.IN_MEMORY else "jdbc:sqlite:$path"
    return JdbcSqliteDriver(url, Properties(), OwnLibrarySchema)
}
