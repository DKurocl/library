package ua.olex.library.core

/** A calendar date with no time zone, written as yyyy-mm-dd. */
data class Day(val year: Int, val month: Int, val day: Int) : Comparable<Day> {
    init {
        require(year in 1..9999 && month in 1..12) { "Bad date" }
        require(day in 1..daysIn(year, month)) { "Bad date" }
    }

    override fun compareTo(other: Day): Int = compareValuesBy(this, other, { it.year }, { it.month }, { it.day })

    override fun toString(): String =
        "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    companion object {
        private val FORMAT = Regex("(\\d{4})-(\\d{2})-(\\d{2})")

        fun parse(text: String): Day {
            val (y, m, d) = requireNotNull(FORMAT.matchEntire(text)) { "Bad date: $text" }.destructured
            return Day(y.toInt(), m.toInt(), d.toInt())
        }

        private fun daysIn(year: Int, month: Int): Int = when (month) {
            2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
    }
}

/** How far along an item is: minutes played; pages, percent, chapters, issues or volumes read; episodes watched. */
data class Progress(val unit: ProgressUnit, val amount: Int) {
    init {
        require(amount >= 0) { "Progress cannot be negative" }
        require(unit != ProgressUnit.PERCENT || amount <= 100) { "Percent is at most 100" }
    }

    override fun toString(): String = "${unit.name.lowercase()}:$amount"

    companion object {
        fun parse(text: String): Progress {
            val unit = text.substringBefore(':', "")
            val amount = text.substringAfter(':', "").toIntOrNull()
            val known = ProgressUnit.entries.firstOrNull { it.name.lowercase() == unit }
            require(known != null && amount != null) { "Bad progress: $text" }
            return Progress(known, amount)
        }
    }
}

/** One completion, reading or viewing. A replay or a re-read is another finish. */
data class Finish(val id: String, val day: Day)

/** An item as the apps show it, built from the newest value of each of its fields. */
data class Item(
    val id: String,
    val kind: Kind,
    val title: String,
    val year: Int?,
    val creator: String?,
    /** SHA-256 of the cover image, in hex; covers travel between devices by this hash. */
    val cover: String?,
    val status: Status,
    val rating: Int?,
    val notes: String,
    val progress: Progress?,
    val started: Day?,
    /** Ids in other catalogues (steam, epic, gog, isbn, tmdb, anilist, comicvine, tv, books), to avoid duplicates and refresh covers. */
    val externalIds: Map<String, String>,
    /** Oldest first. */
    val finishes: List<Finish>,
    /** Wall time in milliseconds of the newest change to the item or its finishes. */
    val changed: Long,
    /** How long the whole thing is (pages, episodes, chapters), when known; never in percent or minutes played. */
    val length: Progress? = null,
)
