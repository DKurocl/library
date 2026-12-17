package ua.olex.library.core

/** What an item is, and the statuses it can have, in the words the apps show (SPEC.md, "Items"). */
enum class Kind(val label: String, val statuses: List<String>, val finished: String) {
    GAME("Game", listOf("Want to play", "Playing", "Completed", "Dropped"), "Completed"),
    BOOK("Book", listOf("Want to read", "Reading", "Read", "Dropped"), "Read"),
    FILM("Film", listOf("Want to watch", "Watched"), "Watched"),
    SHOW("Show", listOf("Want to watch", "Watching", "Watched", "Dropped"), "Watched");

    init {
        require(finished in statuses)
    }
}
