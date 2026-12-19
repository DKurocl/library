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
import androidx.compose.runtime.CompositionLocalProvider
import ua.olex.family.FamilyTheme
import ua.olex.family.Load
import ua.olex.library.core.Kind
import java.io.File

private val variants = listOf("light", "dark", "light-200", "dark-200")

internal fun cases(list: List<Screen>): List<Array<Any>> = list.flatMap { s -> variants.map { arrayOf<Any>(s, it) } }

/** Renders [screen] in [variant] to build/reports/ui-previews. */
internal fun ComposeContentTestRule.render(activity: ComponentActivity, screen: Screen, variant: String) {
    RuntimeEnvironment.setFontScale(if (variant.endsWith("200")) 2f else 1f)
    val covers = testCovers(activity)
    val model = testModel(activity) { if (!screen.empty) sample(covers) }
    val route = screen.route?.invoke(model)
    val adding = AddSearch().also { screen.search?.invoke(it) }
    val finder = testFinder()
    setContent {
        FamilyTheme(dark = variant.startsWith("dark")) {
            CompositionLocalProvider(LocalCovers provides covers, LocalFinder provides finder) {
                LibraryApp(model, messages(), TODAY, screen.settings, startTab = screen.tab, startRoute = route, startGrid = screen.grid, adding = adding)
            }
        }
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
        fun cases(): List<Array<Any>> = cases(narrow)
    }

    @Test fun render() = compose.render(compose.activity, screen as Screen, variant)
}

/** The phone's own scanner page (the camera is not opened under Robolectric: the frame and the words show). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w448dp-h997dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScanGalleryTest(private val variant: String) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    companion object {
        @JvmStatic
        @Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = variants.map { arrayOf<Any>(it) } + listOf(arrayOf<Any>("refused-light"))
    }

    @Test fun render() {
        RuntimeEnvironment.setFontScale(if (variant.endsWith("200")) 2f else 1f)
        compose.setContent {
            FamilyTheme(dark = variant.startsWith("dark")) { ScanPage(camera = false, refused = variant.startsWith("refused"), back = {}, found = {}) }
        }
        compose.onAllNodesWithText(if (variant.startsWith("refused")) "Camera not allowed" else "fit its code", substring = true).onFirst().assertExists()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val name = if (variant.startsWith("refused")) "scan-refused-light" else "scan-$variant"
        File("build/reports/ui-previews").apply { mkdirs() }.resolve("$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
