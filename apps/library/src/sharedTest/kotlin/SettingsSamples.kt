package ua.olex.library

/*
 * Settings for the galleries. Kept apart from Samples.kt, whose record needs the platform: the gallery's screen list
 * is built before Robolectric starts, and it only reads these.
 */

/** Noon on [TODAY], for "last synced" lines. */
private const val NOON = 1_797_508_800_000L

/** The phone's Settings: paired with the PC, synced five minutes ago. */
val SETTINGS = SettingsActions({}, {}, {}, "42", SyncPanel(
    devices = listOf(PairedDevice("pc-1", "DESKTOP-OLEX", NOON - 5 * 60_000)), isHost = false,
    pairTitle = "Pair again", pairSummary = "Scan the code Library shows on your PC, in Settings, Pair a phone",
    onPair = {}, onUnpair = {}, onSyncNow = {}, status = "Synced with DESKTOP-OLEX", now = NOON,
))

/**
 * The PC's Settings with the pairing page open. The code is a fixed sample pattern in a QR code's shape (finder
 * squares and scattered modules), drawn only to show the page; the app draws the real code from its offer.
 */
val PC_SETTINGS = SettingsActions({}, {}, {}, "42", SyncPanel(
    devices = listOf(PairedDevice("phone-1", "Pixel 10 Pro XL", NOON - 2 * 3_600_000)), isHost = true,
    pairTitle = "Pair a phone", pairSummary = "Show a code to scan with Library on your phone",
    onPair = {}, onUnpair = {}, pairCode = sampleCode(), now = NOON,
))

private fun sampleCode(n: Int = 33): List<BooleanArray> {
    fun finder(x: Int, y: Int): Boolean? = listOf(0 to 0, n - 7 to 0, 0 to n - 7).firstNotNullOfOrNull { (fx, fy) ->
        val dx = x - fx; val dy = y - fy
        if (dx !in -1..7 || dy !in -1..7) null
        else if (dx == -1 || dy == -1 || dx == 7 || dy == 7) false
        else minOf(dx, 6 - dx, dy, 6 - dy) != 1
    }
    var seed = 7L
    return List(n) { y -> BooleanArray(n) { x ->
        seed = (seed * 6364136223846793005L + 1442695040888963407L)
        finder(x, y) ?: if (y == 6 || x == 6) (x + y) % 2 == 0 else (seed ushr 33) % 2 == 0L
    } }
}
