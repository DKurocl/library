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
import ua.olex.library.LocalGameDesk
import ua.olex.library.Tab
import ua.olex.library.idOf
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
    private fun shot(screen: Screen, variant: String, width: Int = 1180, height: Int = 760, name: String = screen.name, desk: Boolean = false) = runDesktopComposeUiTest(width, height) {
        val covers = testCovers()
        val model = testModel { if (!screen.empty) { sample(covers); if (desk) sampleGames(covers) } }
        val pages = if (desk) Desk(SampleDesk(model, mapOf("gog:1423049311" to covers.put(fakeHero(), 1920)))) { GALLERY_NOW } else null
        val route = screen.route?.invoke(model)
        val adding = AddSearch().also { screen.search?.invoke(it) }
        val finder = testFinder()
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (variant.endsWith("200")) 2f else 1f),
                LocalFamilySeed provides SEED, LocalCovers provides covers, LocalFinder provides finder, LocalGameDesk provides pages) {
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

    /** The pages only Library for Windows has: games on this PC, Play, and each game's tools. */
    private val deskScreens = listOf(
        Screen("desk-library", Tab.LIBRARY, expect = "On this PC"),
        Screen("desk-game", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") }, expect = "Frame generation"),
        Screen("desk-game-running", Tab.LIBRARY, { "item/" + it.idOf("Dota 2") }, expect = "Running now"),
        Screen("desk-game-not-here", Tab.LIBRARY, { "item/" + it.idOf("Hades II") }, expect = "Install from Steam"),
        Screen("desk-upscalers", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") + "/upscalers" }, expect = "Put the game's own back"),
        Screen("desk-upscalers-none", Tab.LIBRARY, { "item/" + it.idOf("Dota 2") + "/upscalers" }, expect = "No DLSS, FSR or XeSS here"),
        Screen("desk-dlss-versions", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") + "/upscalers/0" }, expect = "310.9.16 (newest)"),
        Screen("desk-reshade", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") + "/reshade" }, expect = "Update to 6.9.0"),
        Screen("desk-reshade-api", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") + "/reshade/api" }, expect = "OpenGL"),
        Screen("desk-optiscaler", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") + "/optiscaler" }, expect = "Install OptiScaler"),
        Screen("desk-optiscaler-anticheat", Tab.LIBRARY, { "item/" + it.idOf("Outer Wilds") + "/optiscaler" }, expect = "Update to 0.9.5"),
        Screen("desk-mods", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") + "/mods" }, expect = "Cyber Engine Tweaks"),
        Screen("desk-mods-empty", Tab.LIBRARY, { "item/" + it.idOf("Dota 2") + "/mods" }, expect = "No mods yet"),
        Screen("desk-mod", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") + "/mods/b2" }, expect = "Use this mod"),
        Screen("desk-mod-target", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") + "/mods/b2/target" }, expect = "archive\\pc\\mod"),
        Screen("desk-sessions", Tab.LIBRARY, { "item/" + it.idOf("Cyberpunk 2077") + "/sessions" }, expect = "3 sessions, 4 h 43 min on this PC"),
        Screen("desk-settings", Tab.SETTINGS, expect = "Find games now"),
        Screen("desk-every-upscaler", Tab.SETTINGS, { "games/upscalers" }, expect = "Hogwarts Legacy"),
        Screen("desk-stores", Tab.SETTINGS, { "games/stores" }, expect = "Battle.net"),
        Screen("desk-uninstall", Tab.LIBRARY, { "item/" + it.idOf("Dota 2") }, expect = "Uninstall Dota 2?", tap = "Uninstall"),
    )

    /** A maximised window on a large screen, as the owner uses it. */
    @Test fun largeWindow() {
        val failures = mutableListOf<String>()
        for ((screen, variant) in listOf("desk-game" to "dark", "desk-game-running" to "light", "desk-library" to "dark", "desk-game-not-here" to "dark")) {
            runCatching { shot(deskScreens.first { it.name == screen }, variant, width = 1720, height = 1040, name = "large-$screen", desk = true) }
                .onFailure { failures += "$screen: ${it.message?.lineSequence()?.firstOrNull()}" }
        }
        shot(screens.first { it.name == "home" }, "dark", width = 1720, height = 1040, name = "large-home")
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    @Test fun everyWindowsPage() {
        val failures = mutableListOf<String>()
        for (screen in deskScreens) for (variant in variants) {
            runCatching { shot(screen, variant, desk = true) }.onFailure { failures += "${screen.name}-$variant: ${it.message?.lineSequence()?.firstOrNull()}" }
        }
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    /** A narrow window takes the phone's layout: the bar at the bottom, one page at a time. */
    @Test fun narrowWindow() {
        shot(screens.first { it.name == "home" }, "light", width = 520, height = 900, name = "narrow-home")
        shot(screens.first { it.name == "library" }, "dark", width = 520, height = 900, name = "narrow-library")
    }
}
