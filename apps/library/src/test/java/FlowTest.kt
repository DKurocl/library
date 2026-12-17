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
import ua.olex.library.core.Status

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

    private fun start(fill: Boolean = false) {
        model = testModel(compose.activity) { if (fill) sample() }
        compose.setContent { FamilyTheme { LibraryApp(model, messages(), TODAY, SETTINGS) } }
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

    @Test fun anEditSurvivesInTheRecord() {
        start(fill = true)
        tap("Library")
        tap("Frieren")
        tap("Progress")
        compose.onNode(hasSetTextAction()).performTextReplacement("24")
        compose.onAllNodesWithText("Save").filterToOne(hasClickAction()).performClick()
        compose.onNodeWithText("Episode 24").assertExists()
        assertEquals(24, items().first { it.title == "Frieren" }.progress?.amount)
    }
}
