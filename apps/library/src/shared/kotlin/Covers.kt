package ua.olex.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The covers on this device: one JPEG per picture in [dir], named by the SHA-256 of its bytes, which is the hash the record
 * keeps (and by which covers travel between the phone and the PC). Pictures are read on [io] and the newest few are kept in memory.
 */
class CoverStore(private val dir: File, private val io: CoroutineContext = Dispatchers.IO) {
    private val memory = PictureCache(MEMORY_BYTES)

    /**
     * Keeps [bytes] as a cover at most [maxWidth] px wide (a cover's 600 unless it is wide art for a banner) and returns its
     * hash. The same picture twice is kept once. Fails when the bytes are not a picture the platform can read.
     */
    fun put(bytes: ByteArray, maxWidth: Int = MAX_WIDTH): String {
        val (jpeg, fitted) = fitPicture(bytes, maxWidth, QUALITY)
        val sha = MessageDigest.getInstance("SHA-256").digest(jpeg).joinToString("") { "%02x".format(it) }
        val file = file(sha)
        if (!file.exists()) {
            dir.mkdirs()
            val part = File(dir, "$sha.part")
            part.writeBytes(jpeg)
            check(part.renameTo(file)) { "The cover could not be saved" }
        }
        memory.put(sha, fitted)
        return sha
    }

    /** The picture when it is already in memory, so a card scrolled back into view draws it in its first frame. */
    fun cached(sha: String): ImageBitmap? = memory.get(sha)

    /** The picture for [sha], or null when this device does not have it. */
    suspend fun load(sha: String): ImageBitmap? = memory.get(sha) ?: withContext(io) {
        file(sha).takeIf { it.exists() }?.let { readPicture(it.readBytes(), 0) }
    }?.also { memory.put(sha, it) }

    private fun file(sha: String) = File(dir, "$sha.jpg")

    private companion object {
        const val MAX_WIDTH = 600
        const val QUALITY = 88
        const val MEMORY_BYTES = 32 * 1024 * 1024
    }
}

/** The app's cover store; none in a preview of a screen that shows no covers. */
val LocalCovers = staticCompositionLocalOf<CoverStore?> { null }

/** A cover as a screen draws it: the picture, or none yet while it is still being read ([pending]). */
data class Cover(val image: ImageBitmap?, val pending: Boolean)

/** The cover with hash [sha] from [LocalCovers]. */
@Composable
fun cover(sha: String?): Cover {
    val store = LocalCovers.current
    if (sha == null || store == null) return Cover(null, false)
    val state by produceState(store.cached(sha)?.let { Cover(it, false) } ?: Cover(null, true), sha) {
        if (value.image == null) value = Cover(store.load(sha), false)
    }
    return state
}

/** The newest pictures up to [maxBytes] of pixels; the least recently used go first. */
class PictureCache(private val maxBytes: Int) {
    private val map = LinkedHashMap<String, ImageBitmap>(16, .75f, true)
    private var bytes = 0

    @Synchronized fun get(key: String): ImageBitmap? = map[key]

    @Synchronized fun put(key: String, value: ImageBitmap) {
        map.put(key, value)?.let { bytes -= it.byteCount }
        bytes += value.byteCount
        val oldest = map.entries.iterator()
        while (bytes > maxBytes && oldest.hasNext()) {
            val entry = oldest.next()
            if (entry.key == key) continue
            bytes -= entry.value.byteCount
            oldest.remove()
        }
    }

    private val ImageBitmap.byteCount get() = width * height * 4
}
