package ua.olex.library.core

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.util.Properties
import ua.olex.library.core.db.LibraryDb

/** The record's database file on the PC, created or upgraded to the current schema. */
fun fileDriver(path: String): SqlDriver = JdbcSqliteDriver("jdbc:sqlite:$path", Properties(), LibraryDb.Schema)

/** A database that lives only in memory. */
fun memoryDriver(): SqlDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), LibraryDb.Schema)
