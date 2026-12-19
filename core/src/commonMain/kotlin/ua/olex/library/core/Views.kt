package ua.olex.library.core

/** How the Library list is ordered. */
enum class Sort(val label: String) { RECENT("Recent"), TITLE("Title"), RATING("Rating"), TIME_PLAYED("Time played") }

/** One finish together with its item. */
data class Finished(val item: Item, val finish: Finish)

/** What Home shows: what is under way, what was finished last, and this year's count per kind. */
data class Home(val now: List<Item>, val recentlyFinished: List<Finished>, val thisYear: List<Pair<Kind, Int>>, val upNext: List<Item> = emptyList())

/** What the Year page shows for one year. */
data class YearView(val year: Int, val counts: List<Pair<Kind, Int>>, val finished: List<Pair<Kind, List<Finished>>>) {
    val total: Int get() = counts.sumOf { it.second }
}

/** The lists the apps show, worked out from the items alone so both apps show the same thing. */
object Views {
    fun home(items: List<Item>, today: Day, recent: Int = 5): Home = Home(
        now = items.filter { it.status == Status.ACTIVE }.sortedByDescending { it.changed },
        recentlyFinished = finishes(items).sortedWith(compareByDescending<Finished> { it.finish.day }.thenByDescending { it.item.changed })
            .take(recent),
        thisYear = year(items, today.year).counts,
        upNext = items.filter { it.status == Status.WANT }.sortedByDescending { it.changed }.take(UP_NEXT),
    )

    private const val UP_NEXT = 12

    /**
     * The items matching every word of [query] (in the title, the creator or the year, ignoring case),
     * of [kind] and [status] when given, in [sort] order.
     */
    fun search(items: List<Item>, query: String, kind: Kind?, status: Status?, sort: Sort): List<Item> {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        val found = items.filter { item ->
            val text = listOfNotNull(item.title, item.creator, item.year?.toString()).joinToString(" ").lowercase()
            (kind == null || item.kind == kind) && (status == null || item.status == status) && words.all { it in text }
        }
        val byTitle = compareBy<Item> { it.title.lowercase() }.thenBy { it.id }
        return when (sort) {
            Sort.RECENT -> found.sortedWith(compareByDescending<Item> { it.changed }.then(byTitle))
            Sort.TITLE -> found.sortedWith(byTitle)
            Sort.RATING -> found.sortedWith(compareByDescending<Item> { it.rating ?: 0 }.then(byTitle))
            Sort.TIME_PLAYED -> found.sortedWith(compareByDescending<Item> { it.minutesPlayed() }.then(byTitle))
        }
    }

    /** Every year with a finish, newest first, and always [current]. */
    fun years(items: List<Item>, current: Int): List<Int> =
        (finishes(items).map { it.finish.day.year } + current).distinct().sortedDescending()

    fun year(items: List<Item>, year: Int): YearView {
        val finished = finishes(items).filter { it.finish.day.year == year }
            .sortedWith(compareByDescending<Finished> { it.finish.day }.thenBy { it.item.title.lowercase() })
        val byKind = Kind.entries.map { kind -> kind to finished.filter { it.item.kind == kind } }
        return YearView(year, byKind.map { (kind, list) -> kind to list.size }, byKind.filter { it.second.isNotEmpty() })
    }

    private fun finishes(items: List<Item>) = items.flatMap { item -> item.finishes.map { Finished(item, it) } }
}

/** Minutes played for a game, 0 for anything else. */
fun Item.minutesPlayed(): Int = progress?.takeIf { it.unit == ProgressUnit.MINUTES }?.amount ?: 0

/** The status in this item's own words. */
val Item.statusLabel: String get() = kind.label(status)

/** Progress as the apps say it: "25 h played", "Page 120", "45 %", "Episode 8". */
fun Progress.describe(): String = when (unit) {
    ProgressUnit.MINUTES -> if (amount < 60) "$amount min played" else "${amount / 60} h played"
    ProgressUnit.PAGES -> "Page $amount"
    ProgressUnit.PERCENT -> "$amount %"
    ProgressUnit.CHAPTERS -> "Chapter $amount"
    ProgressUnit.ISSUES -> "Issue $amount"
    ProgressUnit.VOLUMES -> "Volume $amount"
    ProgressUnit.EPISODES -> "Episode $amount"
}

/** How far through the item is, 0 to 1: progress as a share of its length, or of 100 %; null when either is unknown. */
val Item.fraction: Float? get() {
    val p = progress ?: return null
    if (p.unit == ProgressUnit.PERCENT) return (p.amount / 100f).coerceIn(0f, 1f)
    val whole = length?.takeIf { it.unit == p.unit } ?: return null
    return (p.amount.toFloat() / whole.amount).coerceIn(0f, 1f)
}

/** Progress with the length when known: "Episode 12 of 28", "Page 120 of 245", "25 h played". */
fun Item.progressLine(): String? = progress?.let { p ->
    val whole = length?.takeIf { it.unit == p.unit && p.unit != ProgressUnit.PERCENT }
    if (whole != null) "${p.describe()} of ${whole.amount}" else p.describe()
}

/** A length as the apps say it: "245 pages", "28 episodes", "1 volume". */
fun Progress.lengthLabel(): String {
    val word = when (unit) {
        ProgressUnit.MINUTES -> "minute"
        ProgressUnit.PAGES -> "page"
        ProgressUnit.PERCENT -> "percent"
        ProgressUnit.CHAPTERS -> "chapter"
        ProgressUnit.ISSUES -> "issue"
        ProgressUnit.VOLUMES -> "volume"
        ProgressUnit.EPISODES -> "episode"
    }
    return "$amount $word" + if (amount == 1 || unit == ProgressUnit.PERCENT) "" else "s"
}

/** The name of a progress unit on its own: "Hours played", "Pages", "Percent". */
val ProgressUnit.label: String get() = when (this) {
    ProgressUnit.MINUTES -> "Hours played"
    ProgressUnit.PAGES -> "Pages"
    ProgressUnit.PERCENT -> "Percent"
    ProgressUnit.CHAPTERS -> "Chapters"
    ProgressUnit.ISSUES -> "Issues"
    ProgressUnit.VOLUMES -> "Volumes"
    ProgressUnit.EPISODES -> "Episodes"
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** A date as the apps show it: "5 Dec 2026". */
fun Day.display(): String = "$day ${MONTHS[month - 1]} $year"

/** One line under an item's title: kind, year and creator. */
fun Item.byline(): String = listOfNotNull(kind.label, year?.toString(), creator).joinToString(" · ")
