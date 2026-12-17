package ua.olex.library

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PersistenceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun startsAndSurvivesRecreation() {
        compose.onNodeWithText("Library").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Nothing here yet").assertIsDisplayed()
    }
}
