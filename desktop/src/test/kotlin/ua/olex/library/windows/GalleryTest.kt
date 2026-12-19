package ua.olex.library.windows

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import ua.olex.family.FamilyTheme
import ua.olex.family.LocalFamilySeed
import ua.olex.library.AddSearch
import ua.olex.library.LibraryApp
import ua.olex.library.LocalCovers
import ua.olex.library.LocalFinder
import ua.olex.library.Screen
import ua.olex.library.TODAY
import ua.olex.library.messages
import ua.olex.library.narrow
import ua.olex.library.sample
import ua.olex.library.screens
import ua.olex.library.testCovers
import ua.olex.library.testFinder
import ua.olex.library.testModel

/** The seed the gallery's colours grow from, so a render never depends on the machine's accent: Windows' default blue. */
private val SEED = androidx.compose.ui.graphics.Color(0xFF0078D4)

/**
 * Every PC screen, as the window shows it (1180 x 760 at 100 % scaling: the rail and two panes), light and dark, at 100 %
 * and 200 % text, into build/reports/ui-previews. They are the phone's screens, laid out for a window.
 */
class GalleryTest {
    @OptIn(ExperimentalTestApi::class)
    private fun shot(screen: Screen, variant: String, width: Int = 1180, height: Int = 760, name: String = screen.name) = runDesktopComposeUiTest(width, height) {
        val covers = testCovers()
        val model = testModel { if (!screen.empty) sample(covers) }
        val route = screen.route?.invoke(model)
        val adding = AddSearch().also { screen.search?.invoke(it) }
        val finder = testFinder()
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (variant.endsWith("200")) 2f else 1f),
                LocalFamilySeed provides SEED, LocalCovers provides covers, LocalFinder provides finder) {
                FamilyTheme(dark = variant.startsWith("dark")) {
                    LibraryApp(model, messages(), TODAY, screen.settings, startTab = screen.tab, startRoute = route, startGrid = screen.grid, adding = adding)
                }
            }
        }
        screen.tap?.let {
            val target = onAllNodesWithText(it).onFirst()
            // The window is shorter than the phone: the row may be below the fold.
            runCatching { target.performScrollTo() }
            target.performClick()
        }
        waitForIdle()
        onAllNodesWithText(screen.expect, substring = true).onFirst().assertExists()
        mainClock.autoAdvance = false
        val dialogs = onAllNodes(isDialog(), useUnmergedTree = true)
        // A menu is a root of its own on the PC; the window's root (the first) draws it too.
        val shot = (if (screen.tap != null && dialogs.fetchSemanticsNodes().isNotEmpty()) dialogs[0] else onAllNodes(isRoot())[0]).captureToImage()
        val png = Image.makeFromBitmap(shot.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes
        File("build/reports/ui-previews").apply { mkdirs() }.resolve("windows-$name-$variant.png").writeBytes(png)
    }

    private val variants = listOf("light", "dark", "light-200", "dark-200")

    @Test fun everyScreen() {
        val failures = mutableListOf<String>()
        for (screen in screens + narrow) for (variant in variants) {
            runCatching { shot(screen, variant) }.onFailure { failures += "${screen.name}-$variant: ${it.message?.lineSequence()?.firstOrNull()}" }
        }
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    /** A narrow window takes the phone's layout: the bar at the bottom, one page at a time. */
    @Test fun narrowWindow() {
        shot(screens.first { it.name == "home" }, "light", width = 520, height = 900, name = "narrow-home")
        shot(screens.first { it.name == "library" }, "dark", width = 520, height = 900, name = "narrow-library")
    }
}
