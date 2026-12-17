package ua.olex.library.core

/** Where an item stands. Each kind shows these in its own words and may not offer all of them. */
enum class Status { WANT, ACTIVE, FINISHED, DROPPED }

/** How progress is counted. A game counts minutes played and shows them as hours. */
enum class ProgressUnit { MINUTES, PAGES, PERCENT, CHAPTERS, ISSUES, VOLUMES, EPISODES }

/** What an item is, the statuses it can have in the words the apps show, and how its progress counts (SPEC.md, "Items"). */
enum class Kind(val label: String, val plural: String, private val words: Map<Status, String>, val progressUnits: Set<ProgressUnit>) {
    GAME(
        "Game", "Games",
        mapOf(Status.WANT to "Want to play", Status.ACTIVE to "Playing", Status.FINISHED to "Completed", Status.DROPPED to "Dropped"),
        setOf(ProgressUnit.MINUTES),
    ),
    BOOK(
        "Book", "Books",
        mapOf(Status.WANT to "Want to read", Status.ACTIVE to "Reading", Status.FINISHED to "Read", Status.DROPPED to "Dropped"),
        setOf(ProgressUnit.PAGES, ProgressUnit.PERCENT),
    ),
    MANGA(
        "Manga", "Manga",
        mapOf(Status.WANT to "Want to read", Status.ACTIVE to "Reading", Status.FINISHED to "Read", Status.DROPPED to "Dropped"),
        setOf(ProgressUnit.CHAPTERS, ProgressUnit.VOLUMES),
    ),
    COMIC(
        "Comic", "Comics",
        mapOf(Status.WANT to "Want to read", Status.ACTIVE to "Reading", Status.FINISHED to "Read", Status.DROPPED to "Dropped"),
        setOf(ProgressUnit.ISSUES, ProgressUnit.VOLUMES),
    ),
    FILM("Film", "Films", mapOf(Status.WANT to "Want to watch", Status.FINISHED to "Watched"), emptySet()),
    SHOW(
        "Show", "Shows",
        mapOf(Status.WANT to "Want to watch", Status.ACTIVE to "Watching", Status.FINISHED to "Watched", Status.DROPPED to "Dropped"),
        setOf(ProgressUnit.EPISODES),
    ),
    ANIME(
        "Anime", "Anime",
        mapOf(Status.WANT to "Want to watch", Status.ACTIVE to "Watching", Status.FINISHED to "Watched", Status.DROPPED to "Dropped"),
        setOf(ProgressUnit.EPISODES),
    );

    /** The statuses this kind offers, in the order the apps list them. */
    val statuses: List<Status> = Status.entries.filter { it in words }

    fun label(status: Status): String = requireNotNull(words[status]) { "$label has no status $status" }

    init {
        require(Status.WANT in words && Status.FINISHED in words)
    }
}
