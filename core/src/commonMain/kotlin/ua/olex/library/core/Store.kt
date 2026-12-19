package ua.olex.library.core

import app.cash.sqldelight.db.SqlDriver
import ua.olex.library.core.db.Field_change
import ua.olex.library.core.db.LibraryDb

/** Changes this device has stored after [after], and the sequence number to ask from next time. */
data class Batch(val changes: List<Change>, val upTo: Long)

/** The change log in SQLite: the newest change of every field, numbered in the order this device stored them. */
class Store(driver: SqlDriver) {
    private val queries = LibraryDb(driver).fieldChangeQueries

    /** Stores the changes that are newer than what is here, in one transaction, and returns them. */
    fun apply(changes: List<Change>): List<Change> = queries.transactionWithResult {
        var seq = queries.lastSeq().executeAsOne()
        changes.filter { change ->
            val current = queries.current(change.entity.name, change.id, change.field).executeAsOneOrNull()
            if (!change.supersedes(current?.toChange())) return@filter false
            seq += 1
            queries.put(
                change.entity.name, change.id, change.field, change.value,
                change.hlc.wall, change.hlc.counter.toLong(), change.hlc.device, seq,
            )
            true
        }
    }

    fun everything(): List<Change> = queries.everything().executeAsList().map { it.toChange() }

    fun forId(entity: Entity, id: String): List<Change> =
        queries.forId(entity.name, id).executeAsList().map { it.toChange() }

    /** The ids of every finish that names [itemId], deleted ones included. */
    fun finishesOf(itemId: String): List<String> = queries.finishesOf(itemId).executeAsList()

    /** Changes stored after [after]; at most [limit] of them when given, so a large record goes over in pages. */
    fun since(after: Long, limit: Long? = null): Batch {
        val rows = (if (limit == null) queries.since(after) else queries.sincePage(after, limit)).executeAsList()
        return Batch(rows.map { it.toChange() }, rows.lastOrNull()?.seq ?: after)
    }

    /** The newest clock reading in the log, so the clock never goes back after a restart. */
    fun newest(): Hlc? = queries.newest().executeAsOneOrNull()?.let { Hlc(it.wall, it.counter.toInt(), it.device) }

    private fun Field_change.toChange() =
        Change(Entity.valueOf(entity), id, field_, value_, Hlc(wall, counter.toInt(), device))
}
