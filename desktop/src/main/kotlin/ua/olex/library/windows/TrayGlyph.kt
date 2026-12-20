package ua.olex.library.windows

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import kotlin.math.floor
import kotlin.math.max

/**
 * Omni's tray icon: the app icon's four tools as one flat glyph, the way Windows 11 draws its own tray icons, white on a
 * dark taskbar and near black on a light one. Drawn at the tray's own pixel size and snapped to whole pixels, so it
 * stays sharp at 16 px (100 %) and at 32 px (200 %).
 */
internal class TrayGlyph(private val color: Color) : Painter() {
    override val intrinsicSize: Size = Size.Unspecified

    override fun DrawScope.onDraw() {
        val px = floor(minOf(size.width, size.height))
        val margin = max(1f, floor(px / 16f))
        val gap = max(2f, floor(px / 8f))
        val tile = floor((px - 2 * margin - gap) / 2)
        val start = floor((px - 2 * tile - gap) / 2)
        val far = start + tile + gap
        val r = CornerRadius(max(1f, floor(tile * 0.3f)))
        val s = Size(tile, tile)
        drawRoundRect(color, Offset(start, start), s, r)
        drawCircle(color, tile / 2, Offset(far + tile / 2, start + tile / 2))
        drawRoundRect(color, Offset(start, far), s, r)
        drawRoundRect(color, Offset(far, far), s, r)
    }

    companion object {
        /** The taskbar's theme as Windows keeps it; dark when it cannot be read, as Windows 11 ships. */
        fun forTaskbar(): TrayGlyph {
            val light = runCatching {
                val p = ProcessBuilder("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                    "/v", "SystemUsesLightTheme").redirectErrorStream(true).start()
                p.inputStream.bufferedReader().readText().trim().endsWith("0x1").also { p.waitFor() }
            }.getOrDefault(false)
            return TrayGlyph(if (light) Color(0xFF1C1C1C) else Color.White)
        }
    }
}
