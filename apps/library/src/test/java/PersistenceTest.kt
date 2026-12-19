package ua.olex.library

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real activity with its database file: what is added stays, and the open page survives being recreated. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PersistenceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) {
        runCatching { compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }.onFailure {
            val screen = compose.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
                .joinToString("\n") { n -> n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString(" / ") }
            throw AssertionError("No \"$text\" on screen:\n$screen", it)
        }
    }

    @Test fun anAddedItemSurvivesRecreation() {
        waitFor("Nothing here yet")
        compose.onAllNodesWithText("Add").onFirst().performClick()
        compose.onNodeWithText("Film").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Stalker")
        compose.onAllNodesWithText("Add").filterToOne(hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        waitFor("Status")
        compose.onAllNodesWithText("Stalker").onFirst().assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        waitFor("Status")
        compose.onAllNodesWithText("Stalker").onFirst().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onAllNodesWithText("Library").onLast().performClick()
        waitFor("Search your library")
        compose.onNodeWithContentDescription("Show as a list").performClick()
        compose.onNodeWithText("Stalker").assertIsDisplayed()
    }
}
