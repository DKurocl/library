package ua.olex.library.core

import app.cash.sqldelight.db.SqlDriver
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** One change to an item the owner can make. Each is checked against the item's kind before it is stored. */
sealed interface Edit {
    data class Title(val title: String) : Edit
    data class Year(val year: Int?) : Edit
    data class Creator(val creator: String?) : Edit
    data class Cover(val sha256: String?) : Edit
    data class SetStatus(val status: Status) : Edit
    data class Rating(val stars: Int?) : Edit
    data class Notes(val notes: String) : Edit
    data class SetProgress(val progress: Progress?) : Edit
    data class Length(val length: Progress?) : Edit
    data class Started(val day: Day?) : Edit
    data class ExternalId(val source: String, val id: String?) : Edit
}

/**
 * The owner's record on this device. Every edit becomes changes in the log, stamped by this device's
 * clock; changes from the other device merge in with [receive]. Use it from one thread at a time.
 */
class Library(
    driver: SqlDriver,
    device: String,
    now: () -> Long = ::systemMillis,
    private val newId: () -> String = ::randomId,
) {
    private val store = Store(driver)
    private val clock = HlcClock(device, now, store.newest())

    fun items(): List<Item> = Record.items(store.everything())

    fun item(id: String): Item? {
        val fields = store.forId(Entity.ITEM, id)
        if (fields.isEmpty()) return null
        return Record.items(fields + store.finishesOf(id).flatMap { store.forId(Entity.FINISH, it) }).singleOrNull()
    }

    /** Adds an item and returns its id. */
    fun add(kind: Kind, title: String, vararg edits: Edit): String {
        val id = newId()
        val values = linkedMapOf<String, String?>(Field.KIND to kind.name.lowercase(), Field.STATUS to Status.WANT.name.lowercase())
        values += encode(kind, listOf(Edit.Title(title)) + edits)
        write(Entity.ITEM, id, values)
        return id
    }

    fun edit(id: String, vararg edits: Edit) {
        write(Entity.ITEM, id, encode(existing(id).kind, edits.toList()))
    }

    fun delete(id: String) {
        existing(id)
        write(Entity.ITEM, id, mapOf(Field.DELETED to "true"))
    }

    /** Brings back a deleted item with everything it had. */
    fun restore(id: String) {
        require(store.forId(Entity.ITEM, id).isNotEmpty()) { "No such item" }
        write(Entity.ITEM, id, mapOf(Field.DELETED to "false"))
    }

    /** Records a completion, reading or viewing on [day], marks the item finished, and returns the finish id. */
    fun finish(id: String, day: Day): String {
        val item = existing(id)
        val finish = newId()
        val status = if (item.status == Status.FINISHED) emptyMap() else mapOf(Field.STATUS to Status.FINISHED.name.lowercase())
        store.apply(changes(Entity.FINISH, finish, mapOf(Field.ITEM to id, Field.DAY to day.toString())) + changes(Entity.ITEM, id, status))
        return finish
    }

    fun moveFinish(finishId: String, day: Day) {
        existingFinish(finishId)
        write(Entity.FINISH, finishId, mapOf(Field.DAY to day.toString()))
    }

    fun removeFinish(finishId: String) {
        existingFinish(finishId)
        write(Entity.FINISH, finishId, mapOf(Field.DELETED to "true"))
    }

    /** Changes stored here after [after], for the other device. */
    fun changesSince(after: Long, limit: Long? = null): Batch = store.since(after, limit)

    /** The covers the record's items show (deleted items left out), by hash. */
    fun coversInUse(): Set<String> = items().mapNotNullTo(mutableSetOf()) { it.cover }

    /** Merges changes from the other device and returns how many were newer than what was here. */
    fun receive(changes: List<Change>): Int {
        changes.maxOfOrNull { it.hlc }?.let(clock::receive)
        return store.apply(changes).size
    }

    /** The whole record as JSON (see [Export]); deleted items are left out. */
    fun exportJson(): String = Export.write(items())

    /**
     * Brings in a JSON export. Items and finishes are matched by id; only fields that differ are written,
     * so importing the same file twice changes nothing. Items missing from the file are kept.
     * The file is checked in full before anything is stored. Returns how many fields changed.
     */
    fun importJson(text: String): Int {
        val incoming = Export.read(text)
        val writes = incoming.flatMap { item ->
            val values = linkedMapOf<String, String?>(Field.KIND to item.kind.name.lowercase(), Field.DELETED to "false")
            values += encode(item.kind, item.edits())
            val current = store.forId(Entity.ITEM, item.id).associate { it.field to it.value }
            require(current[Field.KIND] == null || current[Field.KIND] == values[Field.KIND]) { "${item.title}: kind differs from the record" }
            current.keys.mapNotNull(Field::externalSource).filter { it !in item.externalIds }
                .forEach { values[Field.external(it)] = null }
            val finishes = item.finishes.map { finish ->
                val now = store.forId(Entity.FINISH, finish.id).associate { it.field to it.value }
                require(now[Field.ITEM] == null || now[Field.ITEM] == item.id) { "${item.title}: a finish belongs to another item" }
                Triple(Entity.FINISH, finish.id, changed(now, mapOf(Field.ITEM to item.id, Field.DAY to finish.day.toString(), Field.DELETED to "false")))
            }
            listOf(Triple(Entity.ITEM, item.id, changed(current, values))) + finishes
        }
        return store.apply(writes.flatMap { (entity, id, values) -> changes(entity, id, values) }).size
    }

    private fun changed(current: Map<String, String?>, wanted: Map<String, String?>): Map<String, String?> =
        wanted.filter { (field, value) -> if (value == null) current[field] != null else current[field] != value }
            .filterNot { (field, value) -> field == Field.DELETED && value == "false" && current[field] == null }

    private fun existing(id: String): Item = requireNotNull(item(id)) { "No such item" }

    private fun existingFinish(finishId: String) {
        val values = store.forId(Entity.FINISH, finishId).associate { it.field to it.value }
        require(values.isNotEmpty() && values[Field.DELETED] != "true") { "No such finish" }
    }

    private fun changes(entity: Entity, id: String, values: Map<String, String?>): List<Change> =
        values.map { (field, value) -> Change(entity, id, field, value, clock.next()) }

    private fun write(entity: Entity, id: String, values: Map<String, String?>): Int = store.apply(changes(entity, id, values)).size

    private fun encode(kind: Kind, edits: List<Edit>): Map<String, String?> = edits.associate { edit ->
        when (edit) {
            is Edit.Title -> {
                val title = edit.title.trim()
                require(title.isNotEmpty() && title.length <= 500) { "A title is 1 to 500 characters" }
                Field.TITLE to title
            }
            is Edit.Year -> {
                require(edit.year == null || edit.year in 1000..9999) { "A year has four digits" }
                Field.YEAR to edit.year?.toString()
            }
            is Edit.Creator -> Field.CREATOR to edit.creator?.trim()?.takeIf { it.isNotEmpty() }?.also {
                require(it.length <= 500) { "A creator is at most 500 characters" }
            }
            is Edit.Cover -> {
                require(edit.sha256 == null || SHA256.matches(edit.sha256)) { "A cover is a SHA-256 in lowercase hex" }
                Field.COVER to edit.sha256
            }
            is Edit.SetStatus -> {
                require(edit.status in kind.statuses) { "${kind.label} has no status ${edit.status}" }
                Field.STATUS to edit.status.name.lowercase()
            }
            is Edit.Rating -> {
                require(edit.stars == null || edit.stars in 1..5) { "A rating is one to five stars" }
                Field.RATING to edit.stars?.toString()
            }
            is Edit.Notes -> {
                require(edit.notes.length <= 100_000) { "Notes are at most 100000 characters" }
                Field.NOTES to edit.notes.takeIf { it.isNotEmpty() }
            }
            is Edit.SetProgress -> {
                require(edit.progress == null || edit.progress.unit in kind.progressUnits) { "${kind.label} has no progress in ${edit.progress?.unit}" }
                Field.PROGRESS to edit.progress?.toString()
            }
            is Edit.Length -> {
                val length = edit.length
                require(length == null || length.unit in kind.progressUnits && length.unit != ProgressUnit.PERCENT &&
                    length.unit != ProgressUnit.MINUTES) { "${kind.label} has no length in ${length?.unit}" }
                require(length == null || length.amount in 1..1_000_000) { "A length is 1 to 1000000" }
                Field.LENGTH to length?.toString()
            }
            is Edit.Started -> Field.STARTED to edit.day?.toString()
            is Edit.ExternalId -> {
                require(SOURCE.matches(edit.source)) { "A source is 1 to 32 lowercase letters or digits" }
                require(edit.id == null || edit.id.isNotBlank() && edit.id.length <= 200) { "An external id is 1 to 200 characters" }
                Field.external(edit.source) to edit.id
            }
        }
    }

    private companion object {
        val SHA256 = Regex("[0-9a-f]{64}")
        val SOURCE = Regex("[a-z0-9]{1,32}")
    }
}

@OptIn(ExperimentalTime::class)
private fun systemMillis(): Long = Clock.System.now().toEpochMilliseconds()

@OptIn(ExperimentalUuidApi::class)
private fun randomId(): String = Uuid.random().toString()
