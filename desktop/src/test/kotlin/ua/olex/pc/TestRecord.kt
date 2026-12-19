package ua.olex.library

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Surface
import org.jetbrains.skia.TextLine
import ua.olex.library.core.Library
import ua.olex.library.core.memoryDriver

/** A record in memory whose changes run at once on the calling thread. Ids are item-1, item-2, ... in order of creation. */
fun testModel(fill: Library.() -> Unit = {}): RecordModel {
    var clock = 1_800_000_000_000L
    var next = 0
    val library = Library(memoryDriver(), "test", { clock++ }, { "item-${++next}" })
    library.fill()
    return RecordModel(LazyRecord { library }, Dispatchers.Unconfined, CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }
}

/** A cover store in a fresh folder that reads pictures on the calling thread. */
fun testCovers(): CoverStore = CoverStore(Files.createTempDirectory("covers").toFile().also(File::deleteOnExit), Dispatchers.Unconfined)

/**
 * A made-up cover for the tests, drawn as the phone's tests draw theirs: a gradient, two discs and the title. It is not the
 * work's real art (the gallery has no network and keeps no one's artwork).
 */
fun fakeCover(title: String, top: Int, bottom: Int): ByteArray {
    val surface = Surface.makeRasterN32Premul(400, 600)
    val canvas = surface.canvas
    // The gradient one row at a time, from [top] to [bottom].
    val band = Paint()
    for (y in 0 until 600) {
        val t = y / 599f
        fun mix(shift: Int) = (((top shr shift) and 0xFF) * (1 - t) + ((bottom shr shift) and 0xFF) * t).toInt()
        band.color = (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        canvas.drawRect(org.jetbrains.skia.Rect.makeXYWH(0f, y.toFloat(), 400f, 1f), band)
    }
    canvas.drawCircle(290f, 190f, 140f, Paint().apply { color = 0x38FFFFFF; isAntiAlias = true })
    canvas.drawCircle(70f, 430f, 210f, Paint().apply { color = 0x2A000000; isAntiAlias = true })
    val face = FontMgr.default.matchFamilyStyle("Georgia", FontStyle.BOLD) ?: FontMgr.default.matchFamilyStyle(null, FontStyle.BOLD)
    val font = Font(face, 46f)
    val ink = Paint().apply { color = Color.WHITE; isAntiAlias = true }
    val lines = mutableListOf<String>()
    title.split(' ').forEach { word ->
        val last = lines.lastOrNull()
        if (last != null && TextLine.make("$last $word", font).width < 340f) lines[lines.lastIndex] = "$last $word" else lines += word
    }
    lines.reversed().forEachIndexed { i, line -> canvas.drawTextLine(TextLine.make(line, font), 30f, 560f - i * 54f, ink) }
    return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 90)!!.bytes
}
