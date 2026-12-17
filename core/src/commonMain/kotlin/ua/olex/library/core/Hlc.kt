package ua.olex.library.core

/**
 * A hybrid logical clock reading: wall time in milliseconds, a counter for changes within the same
 * millisecond, and the device that made it. Readings from all devices form one total order, so every
 * device that has seen the same changes keeps the same value for each field.
 */
data class Hlc(val wall: Long, val counter: Int, val device: String) : Comparable<Hlc> {
    init {
        require(wall >= 0) { "Negative clock" }
        require(counter in 0..MAX_COUNTER) { "Counter out of range" }
        require(DEVICE.matches(device)) { "Bad device id" }
    }

    override fun compareTo(other: Hlc): Int =
        compareValuesBy(this, other, { it.wall }, { it.counter }, { it.device })

    companion object {
        const val MAX_COUNTER = 0xFFFF
        /** Plain ASCII, so SQLite and Kotlin sort device ids the same way. */
        val DEVICE = Regex("[A-Za-z0-9-]{1,64}")
    }
}

/**
 * Issues readings for one device. A reading is never behind the newest one this device has made or
 * received, even when the wall clock is behind or steps back.
 */
class HlcClock(private val device: String, private val now: () -> Long, newest: Hlc? = null) {
    private var last: Hlc = newest ?: Hlc(0, 0, device)

    init {
        require(Hlc.DEVICE.matches(device)) { "Bad device id" }
    }

    /** A reading for a change made here. */
    fun next(): Hlc {
        val time = now()
        last = if (time > last.wall) Hlc(time, 0, device) else after(last.wall, last.counter)
        return last
    }

    /** Moves past a reading that arrived from another device. */
    fun receive(remote: Hlc) {
        val time = now()
        val wall = maxOf(time, last.wall, remote.wall)
        last = when {
            wall == last.wall && wall == remote.wall -> after(wall, maxOf(last.counter, remote.counter))
            wall == last.wall -> after(wall, last.counter)
            wall == remote.wall -> after(wall, remote.counter)
            else -> Hlc(wall, 0, device)
        }
    }

    private fun after(wall: Long, counter: Int): Hlc =
        if (counter < Hlc.MAX_COUNTER) Hlc(wall, counter + 1, device) else Hlc(wall + 1, 0, device)
}
