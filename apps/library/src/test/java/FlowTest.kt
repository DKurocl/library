package ua.olex.library

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ua.olex.family.FamilyTheme
import ua.olex.family.Load
import ua.olex.library.core.Progress
import ua.olex.library.core.ProgressUnit
import ua.olex.library.core.Status
import androidx.compose.runtime.CompositionLocalProvider
import org.junit.Assert.assertNotNull

/*
 * The owner's day with the record, through the screens: add, mark, finish twice, rate, search, filter and delete.
 * A 320 dp wide screen: wider than that, a text field in a dialog never goes idle under Robolectric (see GalleryTest).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h900dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var model: RecordModel

    private lateinit var covers: CoverStore

    private fun start(fill: Boolean = false, catalogues: Boolean = false, grid: Boolean = false) {
        covers = testCovers(compose.activity)
        model = testModel(compose.activity) { if (fill) sample(covers) }
        val finder = if (catalogues) testFinder() else null
        compose.setContent {
            FamilyTheme {
                CompositionLocalProvider(LocalCovers provides covers, LocalFinder provides finder) {
                    LibraryApp(model, messages(), TODAY, SETTINGS, startGrid = grid)
                }
            }
        }
    }

    private fun items() = (model.items as Load.Ready).value
    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    private fun tap(text: String) {
        val node = compose.onAllNodesWithText(text).onFirst()
        // Rows on a scrolling page are brought into view first; chips, menus and dialog buttons have no scroll parent.
        if (runCatching { node.assertIsDisplayed() }.isFailure) runCatching { node.performScrollTo() }
        compose.waitForIdle()
        try { node.performClick() } catch (e: AssertionError) { throw AssertionError(e.message + "\nScreen:\n" + texts(), e) }
    }

    private fun texts() = compose.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
        .joinToString("\n") { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString(" / ") }

    @Test fun addMarkFinishTwiceAndRate() {
        start()
        compose.onNodeWithText("Nothing here yet").assertExists()
        tap("Add")
        tap("Book")
        compose.onNode(hasSetTextAction()).performTextInput("Piranesi")
        compose.onAllNodesWithText("Add").filterToOne(hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        compose.onAllNodesWithText("Piranesi").onFirst().assertExists()
        assertEquals(listOf("Piranesi"), items().map { it.title })

        tap("Status")
        tap("Reading")
        back()
        compose.onNodeWithText("Reading").assertExists()
        assertEquals(Status.ACTIVE, items().single().status)

        tap("Add a finish")
        tap("OK")
        tap("Add a finish")
        tap("OK")
        assertEquals(2, items().single().finishes.size)
        assertEquals(Status.FINISHED, items().single().status)
        compose.onAllNodesWithText("17 Dec 2026").assertCountEquals(2)

        tap("Rating")
        tap("4 stars")
        back()
        compose.onNodeWithText("4 stars").assertExists()
        assertEquals(4, items().single().rating)

        back()
        compose.onNodeWithText("Recently finished").assertExists()
    }

    @Test fun searchAndFilter() {
        start(fill = true)
        tap("Library")
        compose.onNodeWithTag("search-entry").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("le guin")
        compose.onNodeWithText("The Left Hand of Darkness").assertExists()
        compose.onNodeWithText("Piranesi").assertDoesNotExist()
        compose.onNodeWithContentDescription("Close search").performClick()

        tap("Films")
        compose.onNodeWithText("Perfect Days").assertExists()
        compose.onNodeWithText("Piranesi").assertDoesNotExist()
        tap("All kinds")
        tap("In progress")
        compose.onNodeWithText("Piranesi").assertExists()
        compose.onNodeWithText("Frieren").assertExists()
        compose.onNodeWithText("Perfect Days").assertDoesNotExist()

        tap("Books")
        compose.onNodeWithText("Reading").assertExists()
        compose.onNodeWithText("Frieren").assertDoesNotExist()
    }

    @Test fun deleteAndUndo() {
        start(fill = true)
        tap("Library")
        tap("Saga")
        compose.onNodeWithContentDescription("More options").performClick()
        tap("Delete")
        compose.onNodeWithText("Search your library").assertExists()
        assertEquals(false, items().any { it.title == "Saga" })
        compose.onNodeWithText("Saga deleted").assertExists()
        tap("Undo")
        compose.waitUntil(5_000) { items().any { it.title == "Saga" } }
        compose.waitForIdle()
        check(compose.onAllNodesWithText("Saga").fetchSemanticsNodes().isNotEmpty()) { "Screen:\n" + texts() }
    }

    @Test fun addFromTheCatalogueKeepsItsWordsAndCover() {
        start(catalogues = true)
        tap("Add")
        tap("Book")
        compose.onNode(hasSetTextAction()).performTextInput("susanna")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Jonathan Strange & Mr Norrell").fetchSemanticsNodes().isNotEmpty() }
        tap("Piranesi")
        compose.onNodeWithText("From Open Library").assertExists()
        compose.onNodeWithTag("add-found").performClick()
        compose.waitUntil(5_000) { (model.items as? Load.Ready)?.value?.isNotEmpty() == true }
        val book = items().single()
        assertEquals("Piranesi", book.title)
        assertEquals("Susanna Clarke", book.creator)
        assertEquals(2020, book.year)
        assertEquals(Progress(ProgressUnit.PAGES, 272), book.length)
        assertEquals(mapOf("openlibrary" to "OL20893680W"), book.externalIds)
        assertNotNull(book.cover)
        compose.onNodeWithText("Status").assertExists()

        // The same match again opens the kept one instead of adding it twice.
        back()
        compose.onNodeWithText("Up next").assertExists()
        compose.onNodeWithContentDescription("Add").performClick()
        tap("Book")
        compose.onNode(hasSetTextAction()).performTextInput("piranesi")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("The Dark Brain of Piranesi").fetchSemanticsNodes().isNotEmpty() }
        tap("Piranesi")
        tap("Open in your library")
        assertEquals(1, items().size)
    }

    @Test fun theGridOpensAnItem() {
        start(fill = true, grid = true)
        tap("Library")
        compose.onNodeWithTag("library-grid").assertExists()
        compose.onNodeWithTag("library-grid").performScrollToKey(model.idOf("Frieren"))
        compose.onNodeWithTag("card-" + model.idOf("Frieren")).performClick()
        compose.onNodeWithText("Episode 12 of 28").assertExists()
    }

    @Test fun anEditSurvivesInTheRecord() {
        start(fill = true)
        tap("Library")
        tap("Frieren")
        tap("Progress")
        compose.onNode(hasSetTextAction()).performTextReplacement("24")
        compose.onAllNodesWithText("Save").filterToOne(hasClickAction()).performClick()
        compose.onAllNodesWithText("Episode 24 of 28", substring = true).onFirst().assertExists()
        assertEquals(24, items().first { it.title == "Frieren" }.progress?.amount)
    }
}
