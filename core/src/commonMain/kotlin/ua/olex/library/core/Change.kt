package ua.olex.library.core

/** What a change is about: an item, or one finish of an item. */
enum class Entity { ITEM, FINISH }

/** One field of one item or finish set to a value (null clears it) at a clock reading. */
data class Change(val entity: Entity, val id: String, val field: String, val value: String?, val hlc: Hlc) {
    /** Whether this change replaces [current]: the newest reading wins, whatever order changes arrive in. */
    fun supersedes(current: Change?): Boolean = current == null || hlc > current.hlc
}

/** Field names in the change log. Each external id is its own field, so two catalogues never overwrite each other. */
object Field {
    const val KIND = "kind"
    const val TITLE = "title"
    const val YEAR = "year"
    const val CREATOR = "creator"
    const val COVER = "cover"
    const val STATUS = "status"
    const val RATING = "rating"
    const val NOTES = "notes"
    const val PROGRESS = "progress"
    /** How long the whole thing is, in a progress unit ("episodes:28"), so progress reads as a share of it. */
    const val LENGTH = "length"
    const val STARTED = "started"
    /** "true" is a tombstone; "false" brings the item or finish back with every other field as it was. */
    const val DELETED = "deleted"
    private const val EXTERNAL = "ext."

    /** On a finish: the item it belongs to, and its date. */
    const val ITEM = "item"
    const val DAY = "day"

    fun external(source: String): String = EXTERNAL + source
    fun externalSource(field: String): String? = if (field.startsWith(EXTERNAL)) field.removePrefix(EXTERNAL) else null
}

/**
 * Builds the items from the newest change of each field. A field written by a newer app version and not
 * understood here is ignored, so an older app never fails on a newer record.
 */
object Record {
    fun items(latest: Collection<Change>): List<Item> {
        val items = latest.filter { it.entity == Entity.ITEM }.groupBy { it.id }
        val finishes = latest.filter { it.entity == Entity.FINISH }.groupBy { it.id }
            .mapNotNull { (id, fields) -> finish(id, fields) }
            .groupBy({ it.first }, { it.second })
        return items.mapNotNull { (id, fields) -> item(id, fields, finishes[id].orEmpty()) }
    }

    private fun finish(id: String, fields: List<Change>): Pair<String, Pair<Finish, Long>>? {
        val values = fields.associate { it.field to it.value }
        if (values[Field.DELETED] == "true") return null
        val item = values[Field.ITEM] ?: return null
        val day = values[Field.DAY]?.let { runCatching { Day.parse(it) }.getOrNull() } ?: return null
        return item to (Finish(id, day) to fields.maxOf { it.hlc.wall })
    }

    private fun item(id: String, fields: List<Change>, finishes: List<Pair<Finish, Long>>): Item? {
        val values = fields.associate { it.field to it.value }
        if (values[Field.DELETED] == "true") return null
        val kind = Kind.entries.firstOrNull { it.name.lowercase() == values[Field.KIND] } ?: return null
        val title = values[Field.TITLE]?.takeIf { it.isNotBlank() } ?: return null
        val status = Status.entries.firstOrNull { it.name.lowercase() == values[Field.STATUS] }
            ?.takeIf { it in kind.statuses } ?: Status.WANT
        return Item(
            id = id,
            kind = kind,
            title = title,
            year = values[Field.YEAR]?.toIntOrNull(),
            creator = values[Field.CREATOR],
            cover = values[Field.COVER],
            status = status,
            rating = values[Field.RATING]?.toIntOrNull()?.takeIf { it in 1..5 },
            notes = values[Field.NOTES].orEmpty(),
            progress = values[Field.PROGRESS]?.let { runCatching { Progress.parse(it) }.getOrNull() }
                ?.takeIf { it.unit in kind.progressUnits },
            length = values[Field.LENGTH]?.let { runCatching { Progress.parse(it) }.getOrNull() }
                ?.takeIf { it.unit in kind.progressUnits && it.unit != ProgressUnit.PERCENT && it.amount > 0 },
            started = values[Field.STARTED]?.let { runCatching { Day.parse(it) }.getOrNull() },
            externalIds = fields.mapNotNull { change ->
                val source = Field.externalSource(change.field) ?: return@mapNotNull null
                change.value?.let { source to it }
            }.toMap(),
            finishes = finishes.map { it.first }.sortedWith(compareBy({ it.day }, { it.id })),
            changed = maxOf(fields.maxOf { it.hlc.wall }, finishes.maxOfOrNull { it.second } ?: 0L),
        )
    }
}
