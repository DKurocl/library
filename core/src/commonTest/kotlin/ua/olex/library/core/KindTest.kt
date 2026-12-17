package ua.olex.library.core

import kotlin.test.Test
import kotlin.test.assertEquals

class KindTest {
    @Test fun statusesMatchTheSpec() {
        assertEquals(listOf("Want to play", "Playing", "Completed", "Dropped"), Kind.GAME.statuses)
        assertEquals(listOf("Want to read", "Reading", "Read", "Dropped"), Kind.BOOK.statuses)
        assertEquals(listOf("Want to watch", "Watched"), Kind.FILM.statuses)
        assertEquals(listOf("Want to watch", "Watching", "Watched", "Dropped"), Kind.SHOW.statuses)
    }

    @Test fun everyKindHasOneFinishingStatus() {
        assertEquals(listOf("Completed", "Read", "Watched", "Watched"), Kind.entries.map { it.finished })
    }
}
