package ua.olex.library

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ua.olex.family.FamilyTheme
import java.io.File

/** One screen of the gallery: where it opens, what must be on it, and an optional tap that opens a dialog. */
internal class Screen(
    val name: String, val tab: Tab, val route: ((RecordModel) -> String)? = null, val empty: Boolean = false,
    val expect: String, val tap: String? = null,
) {
    override fun toString() = name
}

private val screens = listOf(
    Screen("home-empty", Tab.HOME, empty = true, expect = "Nothing here yet"),
    Screen("home", Tab.HOME, expect = "Recently finished"),
    Screen("library", Tab.LIBRARY, expect = "The Left Hand of Darkness"),
    Screen("library-empty", Tab.LIBRARY, empty = true, expect = "Nothing here yet"),
    Screen("sort", Tab.LIBRARY, { "sort" }, expect = "Time played"),
    Screen("item", Tab.LIBRARY, { "item/" + it.idOf("The Left Hand of Darkness") }, expect = "Finishes"),
    Screen("item-game", Tab.LIBRARY, { "item/" + it.idOf("Outer Wilds") }, expect = "25 h played"),
    Screen("status", Tab.LIBRARY, { "item/" + it.idOf("Piranesi") + "/status" }, expect = "Want to read"),
    Screen("rating", Tab.LIBRARY, { "item/" + it.idOf("Piranesi") + "/rating" }, expect = "Not rated"),
    Screen("finish-menu", Tab.LIBRARY, { "item/" + it.idOf("The Left Hand of Darkness") }, expect = "Change date", tap = "10 Mar 2026"),
    Screen("date", Tab.LIBRARY, { "item/" + it.idOf("Piranesi") }, expect = "Cancel", tap = "Add a finish"),
    Screen("add", Tab.HOME, { "add" }, expect = "What is it?"),
    Screen("year", Tab.YEAR, expect = "Perfect Days"),
    Screen("year-empty", Tab.YEAR, empty = true, expect = "Nothing finished in 2026"),
    Screen("settings", Tab.SETTINGS, expect = "Export as JSON"),
)

/*
 * Dialogs with a text field. Under Robolectric a text field in a dialog window never goes idle on a screen wider than
 * 320 dp (seen 2026-12-17 with a bare Material AlertDialog and OutlinedTextField: 320 dp passes at any height, 360, 400
 * and 448 dp hang, so not the app's code). These render 320 dp wide at the phone's density; the gallery shows the
 * dialog's own window.
 */
private val fieldDialogs = listOf(
    Screen("progress", Tab.LIBRARY, { "item/" + it.idOf("Piranesi") }, expect = "Percent", tap = "Page 120"),
    Screen("add-title", Tab.HOME, { "add" }, expect = "Add a manga", tap = "Manga"),
)

private val variants = listOf("light", "dark", "light-200", "dark-200")

internal fun cases(list: List<Screen>): List<Array<Any>> = list.flatMap { s -> variants.map { arrayOf<Any>(s, it) } }

/** Renders [screen] in [variant] to build/reports/ui-previews. */
internal fun ComposeContentTestRule.render(activity: ComponentActivity, screen: Screen, variant: String) {
    RuntimeEnvironment.setFontScale(if (variant.endsWith("200")) 2f else 1f)
    val model = testModel(activity) { if (!screen.empty) sample() }
    val route = screen.route?.invoke(model)
    setContent {
        FamilyTheme(dark = variant.startsWith("dark")) { LibraryApp(model, messages(), TODAY, SETTINGS, startTab = screen.tab, startRoute = route) }
    }
    screen.tap?.let { onAllNodesWithText(it).onFirst().performClick() }
    onAllNodesWithText(screen.expect, substring = true).onFirst().assertExists()
    // A focused field blinks its cursor for ever: stop the clock once the screen is there, as the kit's window films do.
    mainClock.autoAdvance = false
    // With a dialog open, the gallery shows the dialog's own window, as the kit's window films do.
    val dialogs = onAllNodes(isDialog(), useUnmergedTree = true)
    val image = (if (screen.tap != null && dialogs.fetchSemanticsNodes().isNotEmpty()) dialogs[0] else onRoot()).captureToImage().asAndroidBitmap()
    val folder = File("build/reports/ui-previews").apply { mkdirs() }
    folder.resolve("${screen.name}-$variant.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
}

// Every screen, light and dark, and at 200 % font. CI builds one contact sheet from these.
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w448dp-h997dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GalleryTest(private val screen: Any, private val variant: String) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    companion object {
        @JvmStatic
        @Parameters(name = "{0}-{1}")
        fun cases(): List<Array<Any>> = cases(screens)
    }

    @Test fun render() = compose.render(compose.activity, screen as Screen, variant)
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h900dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DialogGalleryTest(private val screen: Any, private val variant: String) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    companion object {
        @JvmStatic
        @Parameters(name = "{0}-{1}")
        fun cases(): List<Array<Any>> = cases(fieldDialogs)
    }

    @Test fun render() = compose.render(compose.activity, screen as Screen, variant)
}
