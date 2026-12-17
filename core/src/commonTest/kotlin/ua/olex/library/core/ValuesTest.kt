package ua.olex.library.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ValuesTest {
    @Test fun daysRoundTripAndRejectImpossibleDates() {
        assertEquals("2024-02-29", Day.parse("2024-02-29").toString())
        assertEquals(Day(987, 1, 5), Day.parse("0987-01-05"))
        for (bad in listOf("2023-02-29", "1900-02-29", "2026-04-31", "2026-13-01", "2026-1-01", "26-01-01")) {
            assertFailsWith<IllegalArgumentException>(bad) { Day.parse(bad) }
        }
    }

    @Test fun progressRoundTripsAndRejectsNonsense() {
        assertEquals(Progress(ProgressUnit.PAGES, 120), Progress.parse("pages:120"))
        assertEquals("minutes:600", Progress(ProgressUnit.MINUTES, 600).toString())
        for (bad in listOf("pages", "pages:", "hours:3", "pages:-1", "percent:101")) {
            assertFailsWith<IllegalArgumentException>(bad) { Progress.parse(bad) }
        }
    }
}
