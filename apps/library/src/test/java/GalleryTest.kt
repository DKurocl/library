package ua.olex.library

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ua.olex.family.FamilyTheme
import java.io.File

// Every screen, light and dark, and at 200 % font. CI builds one contact sheet from these.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w448dp-h997dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GalleryTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun home(name: String, dark: Boolean, scale: Float = 1f) {
        RuntimeEnvironment.setFontScale(scale)
        compose.setContent { FamilyTheme(dark = dark) { LibraryHome("Library") } }
        compose.onNodeWithText("Nothing here yet").assertIsDisplayed()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val folder = File("build/reports/ui-previews").apply { mkdirs() }
        folder.resolve("$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun homeLight() = home("home-light", dark = false)
    @Test fun homeDark() = home("home-dark", dark = true)
    @Test fun homeLight200() = home("home-light-200", dark = false, scale = 2f)
    @Test fun homeDark200() = home("home-dark-200", dark = true, scale = 2f)
}
