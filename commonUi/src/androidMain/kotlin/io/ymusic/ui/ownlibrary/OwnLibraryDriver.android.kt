package io.ymusic.ui.ownlibrary

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

/** Android [SqlDriver] for the user's own library. Null [name] = in-memory. */
fun ownLibraryAndroidDriver(context: Context, name: String? = "own-library.db"): SqlDriver =
    AndroidSqliteDriver(schema = OwnLibrarySchema, context = context, name = name)
