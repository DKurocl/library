package ua.olex.library.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The record as a JSON file anyone can read: kinds and statuses as lowercase words, dates as yyyy-mm-dd,
 * progress as unit:amount (minutes, pages, percent, chapters, issues, volumes, episodes), absent fields left out.
 */
object Export {
    const val FORMAT = "ua.olex.library"
    const val VERSION = 1

    private val json = Json {
        prettyPrint = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun write(items: List<Item>): String =
        json.encodeToString(File.serializer(), File(FORMAT, VERSION, items.sortedBy { it.id }.map { it.toEntry() }))

    /**
     * The record as CSV for a spreadsheet: one row per item, finishes as dates joined by semicolons.
     * Fields with commas, quotes or line breaks are quoted (RFC 4180); lines end with CRLF.
     */
    fun csv(items: List<Item>): String {
        val header = listOf("id", "kind", "title", "year", "creator", "status", "rating", "progress", "started", "finishes", "notes")
        val rows = items.sortedWith(compareBy({ it.kind }, { it.title.lowercase() }, { it.id })).map { item ->
            listOf(
                item.id, item.kind.label, item.title, item.year?.toString().orEmpty(), item.creator.orEmpty(), item.statusLabel,
                item.rating?.toString().orEmpty(), item.progress?.describe().orEmpty(), item.started?.toString().orEmpty(),
                item.finishes.joinToString(";") { it.day.toString() }, item.notes,
            )
        }
        return (listOf(header) + rows).joinToString("") { row -> row.joinToString(",") { cell(it) } + "\r\n" }
    }

    private fun cell(text: String): String =
        if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + text.replace("\"", "\"\"") + "\"" else text

    /** Reads and checks a whole file; any bad item fails the read with its title or id in the message. */
    fun read(text: String): List<Item> {
        val file = runCatching { json.decodeFromString(File.serializer(), text) }
            .getOrElse { throw IllegalArgumentException("Not a Library export: ${it.message}") }
        require(file.format == FORMAT) { "Not a Library export" }
        require(file.version <= VERSION) { "This export is from a newer app; update the app first" }
        val items = file.items.map { entry -> runCatching { entry.toItem() }.getOrElse { throw IllegalArgumentException("${entry.title.ifBlank { entry.id }}: ${it.message}") } }
        require(items.map { it.id }.toSet().size == items.size) { "An item appears twice" }
        require(items.flatMap { it.finishes }.map { it.id }.toSet().size == items.sumOf { it.finishes.size }) { "A finish appears twice" }
        return items
    }

    @Serializable
    private class File(val format: String, val version: Int, val items: List<Entry>)

    @Serializable
    private class Entry(
        val id: String,
        val kind: String,
        val title: String,
        val status: String,
        val year: Int? = null,
        val creator: String? = null,
        val cover: String? = null,
        val rating: Int? = null,
        val notes: String = "",
        val progress: String? = null,
        val length: String? = null,
        val started: String? = null,
        @SerialName("external_ids") val externalIds: Map<String, String> = emptyMap(),
        val finishes: List<FinishEntry> = emptyList(),
    )

    @Serializable
    private class FinishEntry(val id: String, val day: String)

    private fun Item.toEntry() = Entry(
        id = id,
        kind = kind.name.lowercase(),
        title = title,
        status = status.name.lowercase(),
        year = year,
        creator = creator,
        cover = cover,
        rating = rating,
        notes = notes,
        progress = progress?.toString(),
        length = length?.toString(),
        started = started?.toString(),
        externalIds = externalIds.entries.sortedBy { it.key }.associate { it.key to it.value },
        finishes = finishes.map { FinishEntry(it.id, it.day.toString()) },
    )

    private fun Entry.toItem(): Item {
        require(ID.matches(id)) { "Bad id" }
        val kind = requireNotNull(Kind.entries.firstOrNull { it.name.lowercase() == kind }) { "Unknown kind $kind" }
        val status = requireNotNull(Status.entries.firstOrNull { it.name.lowercase() == status }) { "Unknown status $status" }
        finishes.forEach { require(ID.matches(it.id)) { "Bad finish id" } }
        return Item(
            id = id,
            kind = kind,
            title = title,
            year = year,
            creator = creator,
            cover = cover,
            status = status,
            rating = rating,
            notes = notes,
            progress = progress?.let(Progress::parse),
            length = length?.let(Progress::parse),
            started = started?.let(Day::parse),
            externalIds = externalIds,
            finishes = finishes.map { Finish(it.id, Day.parse(it.day)) },
            changed = 0,
        )
    }

    private val ID = Regex("[A-Za-z0-9-]{1,64}")
}

/** The edits that give an item every value it has; the kind is set separately and never changes. */
internal fun Item.edits(): List<Edit> = listOf(
    Edit.Title(title),
    Edit.SetStatus(status),
    Edit.Year(year),
    Edit.Creator(creator),
    Edit.Cover(cover),
    Edit.Rating(rating),
    Edit.Notes(notes),
    Edit.SetProgress(progress),
    Edit.Length(length),
    Edit.Started(started),
) + externalIds.map { (source, id) -> Edit.ExternalId(source, id) }
