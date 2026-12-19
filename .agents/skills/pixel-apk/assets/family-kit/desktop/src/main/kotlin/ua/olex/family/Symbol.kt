package ua.olex.family

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontVariation
import org.jetbrains.skia.Paint
import org.jetbrains.skia.TextLine
import org.jetbrains.skia.Typeface

/** Material Symbols from the kit's font file, one face per (fill, weight) step the symbols use. */
private object SymbolFont {
    private val base: Typeface by lazy {
        val bytes = requireNotNull(SymbolFont::class.java.classLoader.getResourceAsStream("material_symbols.ttf")) {
            "material_symbols.ttf is not on the class path"
        }.use { it.readBytes() }
        requireNotNull(FontMgr.default.makeFromData(Data.makeFromBytes(bytes))) { "material_symbols.ttf could not be read" }
    }
    private val faces = HashMap<Int, Typeface>()

    fun face(fill: Float, weight: Float): Typeface {
        val f = (fill.coerceIn(0f, 1f) * 32f).toInt()
        val w = weight.toInt()
        return faces.getOrPut(f * 10_000 + w) { base.makeClone(arrayOf(FontVariation("FILL", f / 32f), FontVariation("wght", w.toFloat()))) }
    }
}

/**
 * A Material Symbol on the font's own FILL and wght axes: [filled] grows the fill, [bold] thickens the stroke, [pressed] presses
 * the glyph in. Animates only when one of those changes (never idle), and snaps when the kit's decoration is off.
 */
@Composable
fun Symbol(
    glyph: Glyph, modifier: Modifier = Modifier, size: Dp = 24.dp, color: Color = LocalContentColor.current,
    filled: Boolean = false, bold: Boolean = false, pressed: Boolean = false,
) {
    val motion = MaterialTheme.motionScheme
    val still = decorationOff
    val fill by animateFloatAsState(if (filled) 1f else 0f, if (still) snap() else motion.defaultEffectsSpec(), label = "fill")
    val weight by animateFloatAsState(if (bold) 600f else 400f, if (still) snap() else motion.fastSpatialSpec(), label = "weight")
    val press by animateFloatAsState(if (pressed && !still) 0.92f else 1f, if (still) snap() else motion.fastSpatialSpec(), label = "press")
    Canvas(modifier.size(size).graphicsLayer { scaleX = press; scaleY = press }) {
        val em = this.size.minDimension
        val line = TextLine.make(glyph.text, Font(SymbolFont.face(fill, weight), em))
        val paint = Paint().apply { this.color = color.toArgb(); isAntiAlias = true }
        drawContext.canvas.nativeCanvas.drawTextLine(line, (this.size.width - line.width) / 2, (this.size.height + em) / 2, paint)
    }
}
