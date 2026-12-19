package ua.olex.library

import ua.olex.family.Load
import ua.olex.library.core.Kind

/** One screen of the gallery: where it opens, what must be on it, and an optional tap that opens a dialog. */
internal class Screen(
    val name: String, val tab: Tab, val route: ((RecordModel) -> String)? = null, val empty: Boolean = false,
    val expect: String, val tap: String? = null, val grid: Boolean = true, val search: (AddSearch.() -> Unit)? = null,
    val settings: SettingsActions = SETTINGS,
) {
    override fun toString() = name
}

internal val screens = listOf(
    Screen("home-empty", Tab.HOME, empty = true, expect = "Nothing here yet"),
    Screen("home", Tab.HOME, expect = "Recently finished"),
    Screen("library", Tab.LIBRARY, expect = "The Left Hand of Darkness"),
    Screen("library-list", Tab.LIBRARY, expect = "The Left Hand of Darkness", grid = false),
    Screen("library-empty", Tab.LIBRARY, empty = true, expect = "Nothing here yet"),
    Screen("sort", Tab.LIBRARY, { "sort" }, expect = "Time played"),
    Screen("item", Tab.LIBRARY, { "item/" + it.idOf("The Left Hand of Darkness") }, expect = "Finishes"),
    Screen("item-game", Tab.LIBRARY, { "item/" + it.idOf("Outer Wilds") }, expect = "25 h played"),
    Screen("item-book", Tab.LIBRARY, { "item/" + it.idOf("Piranesi") }, expect = "Page 120 of 272"),
    Screen("item-no-cover", Tab.LIBRARY, { "item/" + it.idOf("Severance") }, expect = "Dropped"),
    Screen("status", Tab.LIBRARY, { "item/" + it.idOf("Piranesi") + "/status" }, expect = "Want to read"),
    Screen("rating", Tab.LIBRARY, { "item/" + it.idOf("Piranesi") + "/rating" }, expect = "Not rated"),
    Screen("finish-menu", Tab.LIBRARY, { "item/" + it.idOf("The Left Hand of Darkness") }, expect = "Change date", tap = "10 Mar 2026"),
    Screen("date", Tab.LIBRARY, { "item/" + it.idOf("Piranesi") }, expect = "Cancel", tap = "Add a finish"),
    Screen("add", Tab.HOME, { "add" }, expect = "Search Open Library"),
    Screen("found", Tab.HOME, { "add/book/found" }, expect = "Add to library", search = {
        reset(Kind.BOOK)
        picked = FOUND_BOOKS.first()
    }),
    Screen("year", Tab.YEAR, expect = "Perfect Days"),
    Screen("year-empty", Tab.YEAR, empty = true, expect = "Nothing finished in 2026"),
    Screen("settings", Tab.SETTINGS, expect = "Export as JSON"),
    Screen("settings-unpair", Tab.SETTINGS, tap = "DESKTOP-OLEX", expect = "Unpair DESKTOP-OLEX?"),
    Screen("settings-pc", Tab.SETTINGS, expect = "Pixel 10 Pro XL", settings = PC_SETTINGS),
    Screen("pair", Tab.SETTINGS, route = { "pair" }, expect = "Pair a phone", settings = PC_SETTINGS),
)

/*
 * Screens with an open text field. Under Robolectric a text field never goes idle on a screen wider than 320 dp (seen
 * 2026-12-17 with a bare Material AlertDialog and OutlinedTextField: 320 dp passes at any height, 360, 400 and 448 dp hang,
 * so not the app's code). These render 320 dp wide at the phone's density; for a dialog the gallery shows its own window.
 */
internal val narrow = listOf(
    Screen("search", Tab.HOME, { "add/book" }, expect = "Jonathan Strange", search = {
        reset(Kind.BOOK)
        words = "susanna clarke"
        searched = "susanna clarke"
        results = Load.Ready(FOUND_BOOKS.take(3))
    }),
    Screen("search-start", Tab.HOME, { "add/book" }, expect = "Only the words you type are sent", search = { reset(Kind.BOOK) }),
    Screen("progress", Tab.LIBRARY, { "item/" + it.idOf("Piranesi") }, expect = "Percent", tap = "Page 120"),
    Screen("add-title", Tab.HOME, { "add" }, expect = "Add a manga", tap = "Manga"),
)

