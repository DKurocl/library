package ua.olex.library

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/*
 * Pictures on the PC: Skia's decoder, scaler and JPEG encoder. The phone has the same two functions on Android's.
 */

/** [bytes] decoded at about [width] px wide or more (halving while it stays so; 0 for full size); null when not a picture. */
internal fun readPicture(bytes: ByteArray, width: Int): ImageBitmap? {
    val image = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return null
    if (image.width <= 0 || image.height <= 0) return null
    var target = image.width
    if (width > 0) while (target / 2 >= width) target /= 2
    return (if (target < image.width) scaled(image, target) else image).toComposeImageBitmap()
}

/** [bytes] at most [maxWidth] px wide as a JPEG of [quality], and the picture itself. Fails when not a picture. */
internal fun fitPicture(bytes: ByteArray, maxWidth: Int, quality: Int): Pair<ByteArray, ImageBitmap> {
    val image = requireNotNull(runCatching { Image.makeFromEncoded(bytes) }.getOrNull()?.takeIf { it.width > 0 && it.height > 0 }) {
        "That is not a picture"
    }
    val fitted = if (image.width > maxWidth) scaled(image, maxWidth) else image
    val jpeg = requireNotNull(fitted.encodeToData(EncodedImageFormat.JPEG, quality)) { "That picture could not be saved" }.bytes
    return jpeg to fitted.toComposeImageBitmap()
}

private fun scaled(image: Image, width: Int): Image {
    val height = (image.height.toLong() * width / image.width).toInt().coerceAtLeast(1)
    val surface = Surface.makeRasterN32Premul(width, height)
    surface.canvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeWH(width.toFloat(), height.toFloat()), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
    return surface.makeImageSnapshot()
}
