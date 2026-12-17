package ua.olex.library.core

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import ua.olex.library.core.db.LibraryDb

/** The record's database on the phone, created or upgraded to the current schema; null [name] keeps it in memory. */
fun androidDriver(context: Context, name: String? = "library.db"): SqlDriver =
    AndroidSqliteDriver(LibraryDb.Schema, context, name)
