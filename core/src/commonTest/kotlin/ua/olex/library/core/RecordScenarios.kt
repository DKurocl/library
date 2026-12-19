package ua.olex.library.core

import app.cash.sqldelight.db.SqlDriver
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The record on a real SQLite database; each platform's test runs these on its own driver. */
abstract class RecordScenarios {
    /** A new, empty database. */
    abstract fun driver(): SqlDriver

    private val hour = 3_600_000L
    private var nowA = 1_800_000_000_000L
    private var nowB = 1_800_000_000_000L

    private fun deviceA(driver: SqlDriver = driver()) = Library(driver, "a", { nowA })
    private fun deviceB(driver: SqlDriver = driver()) = Library(driver, "b", { nowB })

    private fun sync(x: Library, y: Library) {
        y.receive(x.changesSince(0).changes)
        x.receive(y.changesSince(0).changes)
    }

    private fun List<Item>.plain() = map { it.copy(changed = 0) }.sortedBy { it.id }

    private fun Library.sample(): String {
        val id = add(
            Kind.BOOK, "  The Left Hand of Darkness ",
            Edit.Year(1969), Edit.Creator("Ursula K. Le Guin"), Edit.SetStatus(Status.ACTIVE),
            Edit.SetProgress(Progress(ProgressUnit.PAGES, 120)), Edit.Length(Progress(ProgressUnit.PAGES, 304)), Edit.Started(Day(2026, 11, 2)),
            Edit.ExternalId("isbn", "9780441478125"), Edit.Notes("Winter."),
        )
        add(Kind.GAME, "Outer Wilds", Edit.SetProgress(Progress(ProgressUnit.MINUTES, 1500)), Edit.Rating(5), Edit.ExternalId("steam", "753640"))
        return id
    }

    @Test fun anAddedItemReadsBackAsWritten() {
        val a = deviceA()
        val id = a.sample()
        val book = a.item(id)!!
        assertEquals("The Left Hand of Darkness", book.title)
        assertEquals(Kind.BOOK, book.kind)
        assertEquals(1969, book.year)
        assertEquals("Ursula K. Le Guin", book.creator)
        assertEquals(Status.ACTIVE, book.status)
        assertEquals(Progress(ProgressUnit.PAGES, 120), book.progress)
        assertEquals(Progress(ProgressUnit.PAGES, 304), book.length)
        assertEquals(Day(2026, 11, 2), book.started)
        assertEquals(mapOf("isbn" to "9780441478125"), book.externalIds)
        assertEquals("Winter.", book.notes)
        assertNull(book.rating)
        assertEquals(2, a.items().size)
    }

    @Test fun editsThatDoNotFitTheKindAreRefusedAndStoreNothing() {
        val a = deviceA()
        val film = a.add(Kind.FILM, "Stalker")
        val show = a.add(Kind.SHOW, "Dark")
        val before = a.changesSince(0).upTo
        assertFailsWith<IllegalArgumentException> { a.edit(film, Edit.SetStatus(Status.ACTIVE)) }
        assertFailsWith<IllegalArgumentException> { a.edit(film, Edit.Rating(6)) }
        assertFailsWith<IllegalArgumentException> { a.edit(film, Edit.SetProgress(Progress(ProgressUnit.EPISODES, 1))) }
        assertFailsWith<IllegalArgumentException> { a.edit(film, Edit.Length(Progress(ProgressUnit.EPISODES, 1))) }
        assertFailsWith<IllegalArgumentException> { a.edit(show, Edit.Length(Progress(ProgressUnit.PERCENT, 100))) }
        assertFailsWith<IllegalArgumentException> { a.edit(film, Edit.Title("   ")) }
        assertFailsWith<IllegalArgumentException> { a.edit(film, Edit.Year(79)) }
        assertFailsWith<IllegalArgumentException> { a.edit(film, Edit.ExternalId("TMDB", "1398")) }
        assertFailsWith<IllegalArgumentException> { a.edit(film, Edit.Cover("not a hash")) }
        assertFailsWith<IllegalArgumentException> { a.edit("missing", Edit.Rating(3)) }
        assertFailsWith<IllegalArgumentException> { a.add(Kind.FILM, "Solaris", Edit.SetStatus(Status.DROPPED)) }
        assertEquals(before, a.changesSince(0).upTo)
        assertEquals(setOf("Stalker", "Dark"), a.items().map { it.title }.toSet())
    }

    @Test fun finishingTwiceCountsTwice() {
        val a = deviceA()
        val game = a.add(Kind.GAME, "Celeste")
        val first = a.finish(game, Day(2025, 3, 1))
        val second = a.finish(game, Day(2026, 1, 9))
        assertEquals(Status.FINISHED, a.item(game)!!.status)
        assertEquals(listOf(first, second), a.item(game)!!.finishes.map { it.id })
        a.moveFinish(first, Day(2026, 6, 1))
        assertEquals(listOf(second, first), a.item(game)!!.finishes.map { it.id })
        a.removeFinish(second)
        assertEquals(listOf(Finish(first, Day(2026, 6, 1))), a.item(game)!!.finishes)
        assertFailsWith<IllegalArgumentException> { a.moveFinish(second, Day(2026, 1, 1)) }
    }

    @Test fun mergeOrderDoesNotMatter() {
        val a = deviceA()
        val b = deviceB()
        val book = a.sample()
        sync(a, b)
        nowA += 1_000; a.edit(book, Edit.Rating(4), Edit.Notes("Second read."))
        nowB += 2_000; b.edit(book, Edit.Rating(5)); b.finish(book, Day(2026, 12, 1))
        val changes = a.changesSince(0).changes + b.changesSince(0).changes

        val orders = listOf(changes, changes.reversed(), changes.shuffled(Random(7)), (changes + changes.shuffled(Random(8))).shuffled(Random(9)))
        val results = orders.map { order -> Library(driver(), "c", { 0 }).apply { receive(order) } }
        results.forEach { assertEquals(results[0].items().plain(), it.items().plain()) }
        assertEquals(5, results[0].item(book)!!.rating)
        assertEquals("Second read.", results[0].item(book)!!.notes)
        assertEquals(1, results[0].item(book)!!.finishes.size)
    }

    @Test fun concurrentEditsSettleOnTheSameValueOnBothDevices() {
        val a = deviceA()
        val b = deviceB()
        val id = a.add(Kind.SHOW, "Severance")
        sync(a, b)
        nowA += 5_000; a.edit(id, Edit.Title("Severance (2022)"))
        nowB += 9_000; b.edit(id, Edit.Title("Severance, season 2"))
        sync(a, b)
        assertEquals("Severance, season 2", a.item(id)!!.title)
        assertEquals(a.items().plain(), b.items().plain())

        // Same millisecond on both: the device id breaks the tie, the same way everywhere.
        nowA = 1_900_000_000_000L; nowB = nowA
        a.edit(id, Edit.Notes("from a"))
        b.edit(id, Edit.Notes("from b"))
        sync(a, b)
        assertEquals("from b", a.item(id)!!.notes)
        assertEquals(a.items().plain(), b.items().plain())
    }

    @Test fun aDeviceWithASlowClockStillWinsWithItsLaterEdit() {
        val a = deviceA()
        val b = deviceB()
        nowB = nowA - 6 * hour
        val id = a.add(Kind.FILM, "Arrival")
        a.edit(id, Edit.Rating(3))
        sync(a, b)
        nowB += 1_000
        b.edit(id, Edit.Rating(5))
        sync(a, b)
        assertEquals(5, a.item(id)!!.rating)
        assertEquals(5, b.item(id)!!.rating)
    }

    @Test fun theClockNeverGoesBackAfterARestart() {
        val driver = driver()
        val first = deviceA(driver)
        val id = first.add(Kind.BOOK, "Dune")
        first.edit(id, Edit.Rating(2))
        nowA -= 24 * hour
        val reopened = deviceA(driver)
        reopened.edit(id, Edit.Rating(4))
        assertEquals(4, reopened.item(id)!!.rating)
    }

    @Test fun aDeletionWinsOverAnOlderEditAndTakesTheFinishesAlong() {
        val a = deviceA()
        val b = deviceB()
        val id = a.add(Kind.GAME, "Hades")
        a.finish(id, Day(2026, 2, 2))
        sync(a, b)
        nowB += 1_000; b.edit(id, Edit.Notes("Heat 16."))
        nowA += 2_000; a.delete(id)
        sync(a, b)
        assertTrue(a.items().isEmpty())
        assertTrue(b.items().isEmpty())
        assertFailsWith<IllegalArgumentException> { b.edit(id, Edit.Rating(5)) }
    }

    @Test fun aRestoredItemComesBackWithEverythingItHad() {
        val a = deviceA()
        val b = deviceB()
        val id = a.add(Kind.GAME, "Hades", Edit.Rating(5))
        a.finish(id, Day(2026, 2, 2))
        sync(a, b)
        nowB += 1_000; b.edit(id, Edit.Notes("Heat 16."))
        nowA += 2_000; a.delete(id)
        sync(a, b)
        nowB += 5_000; b.restore(id)
        sync(a, b)
        val back = a.item(id)!!
        assertEquals(5, back.rating)
        assertEquals("Heat 16.", back.notes)
        assertEquals(1, back.finishes.size)
        assertEquals(a.items().plain(), b.items().plain())
    }

    @Test fun onlyNewChangesAreSentAgain() {
        val a = deviceA()
        val id = a.add(Kind.FILM, "Heat")
        val first = a.changesSince(0)
        a.edit(id, Edit.Rating(4))
        val next = a.changesSince(first.upTo)
        assertEquals(listOf(Field.RATING), next.changes.map { it.field })
        assertTrue(a.changesSince(next.upTo).changes.isEmpty())
        assertEquals(0, a.receive(first.changes))
    }

    @Test fun exportThenImportGivesTheSameRecord() {
        val a = deviceA()
        val book = a.sample()
        a.finish(book, Day(2026, 12, 5))
        a.edit(book, Edit.Cover("a".repeat(64)), Edit.Rating(4))
        val film = a.add(Kind.FILM, "Perfect Days")
        a.finish(film, Day(2024, 1, 1))
        a.delete(a.add(Kind.SHOW, "Deleted show"))
        val file = a.exportJson()

        val b = deviceB()
        assertTrue(b.importJson(file) > 0)
        assertEquals(a.items().plain(), b.items().plain())
        assertEquals(file, b.exportJson())
        assertEquals(0, b.importJson(file))
        assertEquals(0, a.importJson(file))
    }

    @Test fun importUpdatesMatchingItemsAndKeepsTheRest() {
        val a = deviceA()
        val book = a.sample()
        val kept = a.add(Kind.FILM, "Kept")
        val file = a.exportJson()
            .replace("The Left Hand of Darkness", "The Dispossessed")
            .replace("\"isbn\": \"9780441478125\"", "\"isbn\": \"9780061054884\"")
        a.add(Kind.FILM, "Added after the export")
        a.delete(book)
        a.importJson(file)
        val back = a.item(book)!!
        assertEquals("The Dispossessed", back.title)
        assertEquals(mapOf("isbn" to "9780061054884"), back.externalIds)
        assertEquals("Kept", a.item(kept)!!.title)
        assertEquals(4, a.items().size)
    }

    @Test fun aBadFileIsRefusedWholeAndStoresNothing() {
        val good = deviceA().apply { sample() }.exportJson()
        val b = deviceB()
        val bad = good.replace("\"status\": \"active\"", "\"status\": \"paused\"")
        assertFailsWith<IllegalArgumentException> { b.importJson(bad) }
        assertFailsWith<IllegalArgumentException> { b.importJson(good.replace("\"kind\": \"book\"", "\"kind\": \"film\"")) }
        assertFailsWith<IllegalArgumentException> { b.importJson("{\"format\": \"something else\", \"version\": 1, \"items\": []}") }
        assertFailsWith<IllegalArgumentException> { b.importJson(good.replace("\"version\": 1", "\"version\": 2")) }
        assertFailsWith<IllegalArgumentException> { b.importJson("not json") }
        assertTrue(b.items().isEmpty())
        assertEquals(0, b.changesSince(0).changes.size)
    }
}
