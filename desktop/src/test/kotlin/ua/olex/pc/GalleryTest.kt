package ua.olex.pc

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

// Every PC screen rendered light and dark into build/reports/ui-previews, to look at before a release.
class GalleryTest {
    private fun shot(name: String, dark: Boolean) {
        val image = ImageComposeScene(1100 * 2, 720 * 2, Density(2f)) { PcTheme(dark) { PcHome() } }.use { it.render() }
        val png = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        val folder = File("build/reports/ui-previews").apply { mkdirs() }
        folder.resolve("$name.png").writeBytes(png)
        assertTrue(png.size > 1000)
    }

    @Test fun homeLight() = shot("pc-home-light", dark = false)
    @Test fun homeDark() = shot("pc-home-dark", dark = true)
}
