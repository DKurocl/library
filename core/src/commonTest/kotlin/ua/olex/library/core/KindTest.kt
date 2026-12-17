package ua.olex.library.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KindTest {
    private fun words(kind: Kind) = kind.statuses.map(kind::label)

    @Test fun statusesMatchTheSpec() {
        assertEquals(listOf("Want to play", "Playing", "Completed", "Dropped"), words(Kind.GAME))
        assertEquals(listOf("Want to read", "Reading", "Read", "Dropped"), words(Kind.BOOK))
        assertEquals(listOf("Want to read", "Reading", "Read", "Dropped"), words(Kind.MANGA))
        assertEquals(listOf("Want to read", "Reading", "Read", "Dropped"), words(Kind.COMIC))
        assertEquals(listOf("Want to watch", "Watched"), words(Kind.FILM))
        assertEquals(listOf("Want to watch", "Watching", "Watched", "Dropped"), words(Kind.SHOW))
        assertEquals(listOf("Want to watch", "Watching", "Watched", "Dropped"), words(Kind.ANIME))
    }

    @Test fun everyKindHasOneFinishingStatus() {
        assertEquals(listOf("Completed", "Read", "Read", "Read", "Watched", "Watched", "Watched"), Kind.entries.map { it.label(Status.FINISHED) })
    }

    @Test fun progressMatchesTheSpec() {
        assertEquals(setOf(ProgressUnit.MINUTES), Kind.GAME.progressUnits)
        assertEquals(setOf(ProgressUnit.PAGES, ProgressUnit.PERCENT), Kind.BOOK.progressUnits)
        assertEquals(setOf(ProgressUnit.CHAPTERS, ProgressUnit.VOLUMES), Kind.MANGA.progressUnits)
        assertEquals(setOf(ProgressUnit.ISSUES, ProgressUnit.VOLUMES), Kind.COMIC.progressUnits)
        assertEquals(emptySet(), Kind.FILM.progressUnits)
        assertEquals(setOf(ProgressUnit.EPISODES), Kind.SHOW.progressUnits)
        assertEquals(setOf(ProgressUnit.EPISODES), Kind.ANIME.progressUnits)
    }

    @Test fun aFilmIsNeverInProgress() {
        assertFailsWith<IllegalArgumentException> { Kind.FILM.label(Status.ACTIVE) }
    }
}
