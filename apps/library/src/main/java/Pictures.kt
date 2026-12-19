package ua.olex.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream

/*
 * Pictures on the phone: Android's own decoder and JPEG encoder. The PC has the same two functions on Skia.
 */

/** [bytes] decoded at about [width] px wide or more (halving while it stays so; 0 for full size); null when not a picture. */
internal fun readPicture(bytes: ByteArray, width: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    if (width > 0) while (bounds.outWidth / (sample * 2) >= width) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

/** [bytes] at most [maxWidth] px wide as a JPEG of [quality], and the picture itself. Fails when not a picture. */
internal fun fitPicture(bytes: ByteArray, maxWidth: Int, quality: Int): Pair<ByteArray, ImageBitmap> {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "That is not a picture" }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
    val decoded = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })) {
        "That picture could not be read"
    }
    val fitted = if (decoded.width > maxWidth) decoded.scale(maxWidth, decoded.height * maxWidth / decoded.width) else decoded
    val jpeg = ByteArrayOutputStream().also { fitted.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    return jpeg to fitted.asImageBitmap()
}
