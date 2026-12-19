package ua.olex.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import ua.olex.library.core.Item

/**
 * What Library for Windows adds to the shared screens: the games installed on this PC, starting them, their tools, and
 * pages of its own. The phone has none, so every screen works without it.
 */
interface GameDesk {
    /**
     * A game's whole page in place of the usual header: its art, Play, time played, its tools, and [record] (status, rating,
     * finishes, details) placed where the desk lays it out.
     */
    @Composable
    fun GameSection(item: Item, open: (String) -> Unit, record: @Composable () -> Unit)

    /** Whether "item/<id>/[rest]" is one of this desk's pages (a game's tools). */
    fun ownsItemPage(rest: String): Boolean

    @Composable
    fun ItemSubPage(item: Item, rest: String, back: () -> Unit, open: (String) -> Unit)

    /** Whether [route] (starting with "games/") is one of this desk's own pages. */
    fun ownsPage(route: String): Boolean

    @Composable
    fun Page(route: String, back: () -> Unit, open: (String) -> Unit)

    /** Groups shown first in Settings. */
    @Composable
    fun SettingsGroups(open: (String) -> Unit)

    /** The Library filter this desk offers ("On this PC") and whether [item] passes it. */
    val filterLabel: String
    fun passes(item: Item): Boolean

    /** The line under a game's cover in the library, when this desk knows better ("Steam, 12 h"); null keeps the usual. */
    fun line(item: Item): String?
}

/** The desk of the app running; none on the phone. */
val LocalGameDesk = staticCompositionLocalOf<GameDesk?> { null }
