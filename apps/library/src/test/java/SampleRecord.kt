package ua.olex.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ua.olex.library.core.Library
import ua.olex.library.core.androidDriver

/** A record in memory whose changes run at once on the calling thread. Ids are item-1, item-2, ... in order of creation. */
fun testModel(context: Context, fill: Library.() -> Unit = {}): RecordModel {
    var clock = 1_800_000_000_000L
    var next = 0
    val library = Library(androidDriver(context, null), "test", { clock++ }, { "item-${++next}" })
    library.fill()
    return RecordModel(LazyRecord { library }, Dispatchers.Unconfined, CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }
}

/** A cover store in a fresh folder that reads pictures on the calling thread. */
fun testCovers(context: Context): CoverStore =
    CoverStore(File(context.cacheDir, "covers-" + System.nanoTime()), Dispatchers.Unconfined)

/**
 * A made-up cover for the tests, so screens with covers can be looked at: a gradient, two discs and the title. It is not the
 * work's real art (the gallery has no network and keeps no one's artwork).
 */
fun fakeCover(title: String, top: Int, bottom: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, 600f, top, bottom, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, 400f, 600f, paint)
    paint.shader = null
    paint.color = 0x38FFFFFF
    canvas.drawCircle(290f, 190f, 140f, paint)
    paint.color = 0x2A000000
    canvas.drawCircle(70f, 430f, 210f, paint)
    paint.color = 0xFFFFFFFF.toInt()
    paint.textSize = 46f
    paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    val lines = mutableListOf<String>()
    title.split(' ').forEach { word ->
        val last = lines.lastOrNull()
        if (last != null && paint.measureText("$last $word") < 340f) lines[lines.lastIndex] = "$last $word" else lines += word
    }
    lines.reversed().forEachIndexed { i, line -> canvas.drawText(line, 30f, 560f - i * 54f, paint) }
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}

