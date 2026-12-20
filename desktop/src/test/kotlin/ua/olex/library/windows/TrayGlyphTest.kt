package ua.olex.library.windows

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Density
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

class TrayGlyphTest {
    /** Each tray size Windows asks for (100 % to 200 %): four solid shapes with clear gaps, nothing touching the edge. */
    @Test
    fun sharpAtEveryTraySize() {
        val sheet = BufferedImage(120, 40, BufferedImage.TYPE_INT_ARGB)
        var x = 4
        for (px in listOf(16, 20, 24, 32)) {
            val scene = ImageComposeScene(px, px, Density(1f)) { Image(TrayGlyph(Color.White), null, Modifier.fillMaxSize()) }
            val awt = scene.render().toComposeImageBitmap().toAwtImage().also { scene.close() }
            fun alpha(x: Int, y: Int) = awt.getRGB(x, y) ushr 24
            assertEquals(0, alpha(0, 0), "corner at $px")
            assertEquals(0, alpha(px / 2, px / 2), "gap at $px")
            for ((cx, cy) in listOf(px / 4 to px / 4, 3 * px / 4 to px / 4, px / 4 to 3 * px / 4, 3 * px / 4 to 3 * px / 4))
                assertEquals(255, alpha(cx, cy), "tool at $cx,$cy of $px")
            sheet.createGraphics().apply { color = java.awt.Color(0x20, 0x20, 0x20); fillRect(x - 2, 2, px + 4, 36); drawImage(awt, x, 4, null); dispose() }
            x += px + 8
        }
        File("build/reports").mkdirs()
        ImageIO.write(sheet, "png", File("build/reports/tray-glyph.png"))
    }
}
