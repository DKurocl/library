package ua.olex.library.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HlcTest {
    @Test fun readingsAlwaysMoveForwardWhenTheWallClockStands() {
        val clock = HlcClock("a", { 1_000 })
        val readings = List(5) { clock.next() }
        assertEquals(readings, readings.sorted())
        assertEquals(5, readings.toSet().size)
    }

    @Test fun readingsMoveForwardWhenTheWallClockStepsBack() {
        var now = 5_000L
        val clock = HlcClock("a", { now })
        val before = clock.next()
        now = 1_000
        assertTrue(clock.next() > before)
    }

    @Test fun aClockBehindMovesPastWhatItReceives() {
        val fast = HlcClock("fast", { 1_000_000 })
        val slow = HlcClock("slow", { 10 })
        val remote = fast.next()
        slow.receive(remote)
        assertTrue(slow.next() > remote)
    }

    @Test fun counterOverflowSpillsIntoTheNextMillisecond() {
        val clock = HlcClock("a", { 7 }, Hlc(7, Hlc.MAX_COUNTER, "a"))
        assertEquals(Hlc(8, 0, "a"), clock.next())
    }

    @Test fun theDeviceBreaksTies() {
        assertTrue(Hlc(1, 0, "b") > Hlc(1, 0, "a"))
        assertTrue(Hlc(1, 1, "a") > Hlc(1, 0, "b"))
        assertTrue(Hlc(2, 0, "a") > Hlc(1, 9, "b"))
    }
}
