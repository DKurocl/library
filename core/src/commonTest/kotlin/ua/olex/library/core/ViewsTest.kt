package ua.olex.library.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ViewsTest {
    private fun item(
        id: String, kind: Kind, title: String, status: Status = Status.WANT, changed: Long = 0, rating: Int? = null,
        creator: String? = null, year: Int? = null, progress: Progress? = null, finishes: List<Finish> = emptyList(),
    ) = Item(id, kind, title, year, creator, null, status, rating, "", progress, null, emptyMap(), finishes, changed)

    private val today = Day(2026, 12, 17)
    private val items = listOf(
        item("1", Kind.GAME, "Outer Wilds", Status.FINISHED, changed = 5, rating = 5, creator = "Mobius Digital", year = 2019,
            progress = Progress(ProgressUnit.MINUTES, 1500), finishes = listOf(Finish("f1", Day(2025, 3, 1)), Finish("f2", Day(2026, 6, 1)))),
        item("2", Kind.BOOK, "Piranesi", Status.ACTIVE, changed = 9, creator = "Susanna Clarke", progress = Progress(ProgressUnit.PAGES, 80)),
        item("3", Kind.ANIME, "Frieren", Status.ACTIVE, changed = 3, rating = 4),
        item("4", Kind.FILM, "Perfect Days", Status.FINISHED, changed = 1, rating = 4, finishes = listOf(Finish("f3", Day(2026, 12, 1)))),
        item("5", Kind.MANGA, "Vinland Saga", changed = 7, creator = "Makoto Yukimura"),
    )

    @Test fun homeShowsWhatIsUnderWayAndTheNewestFinishes() {
        val home = Views.home(items, today)
        assertEquals(listOf("Piranesi", "Frieren"), home.now.map { it.title })
        assertEquals(listOf("Vinland Saga"), home.upNext.map { it.title })
        assertEquals(listOf("f3", "f2", "f1"), home.recentlyFinished.map { it.finish.id })
        assertEquals(1, home.thisYear.toMap()[Kind.GAME])
        assertEquals(1, home.thisYear.toMap()[Kind.FILM])
        assertEquals(0, home.thisYear.toMap()[Kind.BOOK])
        assertEquals(Kind.entries, home.thisYear.map { it.first })
    }

    @Test fun searchMatchesEveryWordInTitleCreatorOrYear() {
        assertEquals(listOf("Piranesi"), Views.search(items, "clarke", null, null, Sort.TITLE).map { it.title })
        assertEquals(listOf("Outer Wilds"), Views.search(items, "wilds 2019", null, null, Sort.TITLE).map { it.title })
        assertEquals(emptyList(), Views.search(items, "wilds 2020", null, null, Sort.TITLE))
        assertEquals(5, Views.search(items, "  ", null, null, Sort.TITLE).size)
    }

    @Test fun filtersCombine() {
        assertEquals(listOf("Frieren", "Piranesi"), Views.search(items, "", null, Status.ACTIVE, Sort.TITLE).map { it.title })
        assertEquals(listOf("Frieren"), Views.search(items, "", Kind.ANIME, Status.ACTIVE, Sort.TITLE).map { it.title })
        assertEquals(emptyList(), Views.search(items, "", Kind.FILM, Status.ACTIVE, Sort.TITLE))
    }

    @Test fun everySortHasAStableOrder() {
        assertEquals(listOf("2", "5", "1", "3", "4"), Views.search(items, "", null, null, Sort.RECENT).map { it.id })
        assertEquals(listOf("Frieren", "Outer Wilds", "Perfect Days", "Piranesi", "Vinland Saga"), Views.search(items, "", null, null, Sort.TITLE).map { it.title })
        assertEquals(listOf("Outer Wilds", "Frieren", "Perfect Days", "Piranesi", "Vinland Saga"), Views.search(items, "", null, null, Sort.RATING).map { it.title })
        assertEquals("Outer Wilds", Views.search(items, "", null, null, Sort.TIME_PLAYED).first().title)
    }

    @Test fun aYearCountsEachFinishOnce() {
        assertEquals(listOf(2026, 2025), Views.years(items, 2026))
        assertEquals(listOf(2027, 2026, 2025), Views.years(items, 2027))
        val year = Views.year(items, 2026)
        assertEquals(2, year.total)
        assertEquals(listOf(Kind.GAME, Kind.FILM), year.finished.map { it.first })
        assertEquals(0, Views.year(items, 2024).total)
    }

    @Test fun wordsForProgressAndDates() {
        assertEquals("25 h played", Progress(ProgressUnit.MINUTES, 1500).describe())
        assertEquals("40 min played", Progress(ProgressUnit.MINUTES, 40).describe())
        assertEquals("Chapter 30", Progress(ProgressUnit.CHAPTERS, 30).describe())
        assertEquals("5 Dec 2026", Day(2026, 12, 5).display())
        assertEquals("Game · 2019 · Mobius Digital", items[0].byline())
        assertEquals("Completed", items[0].statusLabel)
    }

    @Test fun csvQuotesWhatNeedsIt() {
        val csv = Export.csv(listOf(item("9", Kind.BOOK, "Dune, Part \"One\"", creator = "Frank Herbert", finishes = listOf(Finish("a", Day(2020, 1, 2)), Finish("b", Day(2024, 5, 6))))))
        val lines = csv.split("\r\n")
        assertEquals("id,kind,title,year,creator,status,rating,progress,started,finishes,notes", lines[0])
        assertEquals("9,Book,\"Dune, Part \"\"One\"\"\",,Frank Herbert,Want to read,,,,2020-01-02;2024-05-06,", lines[1])
        assertEquals("", lines[2])
    }

    @Test fun progressReadsAsAShareOfTheLength() {
        val show = item("s", Kind.SHOW, "Severance").copy(progress = Progress(ProgressUnit.EPISODES, 12), length = Progress(ProgressUnit.EPISODES, 48))
        assertEquals(.25f, show.fraction)
        assertEquals("Episode 12 of 48", show.progressLine())
        val book = item("b", Kind.BOOK, "Piranesi").copy(progress = Progress(ProgressUnit.PERCENT, 40), length = Progress(ProgressUnit.PAGES, 300))
        assertEquals(.4f, book.fraction)
        assertEquals("40 %", book.progressLine())
        val other = item("b", Kind.BOOK, "Piranesi").copy(progress = Progress(ProgressUnit.PAGES, 30), length = Progress(ProgressUnit.CHAPTERS, 10))
        assertEquals(null, other.fraction)
        assertEquals("Page 30", other.progressLine())
        assertEquals("1 volume", Progress(ProgressUnit.VOLUMES, 1).lengthLabel())
        assertEquals("245 pages", Progress(ProgressUnit.PAGES, 245).lengthLabel())
    }
}
