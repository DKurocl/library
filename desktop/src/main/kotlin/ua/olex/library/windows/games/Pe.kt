package ua.olex.library.windows.games

import java.io.File
import java.io.RandomAccessFile

/**
 * What Library needs from a Windows program or DLL file: whether it is 32 or 64 bit, which DLLs it imports (to tell
 * DirectX 9, 11, 12, OpenGL and Vulkan games apart), and its version resource (file version and product name). Only
 * the headers, the import table and the version resource are read, so a 70 MB DLL costs a few kilobytes.
 */
class Pe private constructor(val is64: Boolean, val imports: List<String>, val version: String?, val strings: Map<String, String>) {
    val productName: String? get() = strings["ProductName"]
    val description: String? get() = strings["FileDescription"]

    companion object {
        /** Null when [file] is not a readable PE file. */
        fun read(file: File): Pe? = runCatching { RandomAccessFile(file, "r").use { parse(it) } }.getOrNull()

        private fun parse(f: RandomAccessFile): Pe? {
            if (f.length() < 64 || f.u16(0) != 0x5A4D) return null
            val pe = f.u32(0x3C)
            if (pe <= 0 || pe + 24 > f.length() || f.u32(pe) != 0x00004550L) return null
            val sections = f.u16(pe + 6)
            val optSize = f.u16(pe + 20)
            val opt = pe + 24
            val is64 = when (f.u16(opt)) { 0x20B -> true; 0x10B -> false; else -> return null }
            val dirs = opt + if (is64) 112 else 96
            val table = opt + optSize
            val secs = (0 until sections).map { i ->
                val s = table + i * 40L
                Section(f.u32(s + 12).toLong(), maxOf(f.u32(s + 8), f.u32(s + 16)).toLong(), f.u32(s + 20).toLong())
            }
            fun offset(rva: Long): Long? = secs.firstOrNull { rva >= it.va && rva < it.va + it.size }?.let { rva - it.va + it.raw }
            val imports = mutableListOf<String>()
            offset(f.u32(dirs + 8).toLong())?.let { start ->
                var d = start
                // One descriptor per DLL, ended by an empty one; capped against broken files.
                while (imports.size < 512) {
                    val nameRva = f.u32(d + 12).toLong()
                    if (nameRva == 0L) break
                    offset(nameRva)?.let { imports += f.ascii(it) }
                    d += 20
                }
            }
            var version: String? = null
            var strings = emptyMap<String, String>()
            val rsrcRva = f.u32(dirs + 16).toLong()
            offset(rsrcRva)?.let { root ->
                versionBlock(f, root)?.let { (rva, size) ->
                    offset(rva)?.let { at ->
                        val bytes = ByteArray(minOf(size, 64 * 1024).toInt())
                        f.seek(at); f.readFully(bytes)
                        version = fixedVersion(bytes)
                        strings = stringTable(bytes)
                    }
                }
            }
            return Pe(is64, imports, version, strings)
        }

        /** RT_VERSION (16) in the resource tree: type, then the first name, then the first language. */
        private fun versionBlock(f: RandomAccessFile, root: Long): Pair<Long, Long>? {
            fun entries(dir: Long): List<Pair<Long, Long>> {
                val count = f.u16(dir + 12) + f.u16(dir + 14)
                return (0 until minOf(count, 4096)).map { i -> f.u32(dir + 16 + i * 8L).toLong() to f.u32(dir + 20 + i * 8L).toLong() }
            }
            val type = entries(root).firstOrNull { it.first == 16L } ?: return null
            if (type.second and 0x80000000 == 0L) return null
            val names = root + (type.second and 0x7FFFFFFF)
            val name = entries(names).firstOrNull() ?: return null
            var leaf = name.second
            if (leaf and 0x80000000 != 0L) leaf = entries(root + (leaf and 0x7FFFFFFF)).firstOrNull()?.second ?: return null
            if (leaf and 0x80000000 != 0L) return null
            val data = root + leaf
            return f.u32(data).toLong() to f.u32(data + 4).toLong()
        }

        /** VS_FIXEDFILEINFO's file version, found by its signature. */
        internal fun fixedVersion(b: ByteArray): String? {
            for (i in 0..b.size - 16 step 4) {
                if (le32(b, i) == 0xFEEF04BD.toInt()) {
                    val ms = le32(b, i + 8); val ls = le32(b, i + 12)
                    return "${ms ushr 16}.${ms and 0xFFFF}.${ls ushr 16}.${ls and 0xFFFF}"
                }
            }
            return null
        }

        /** The StringFileInfo values that matter here, read by their UTF-16 names. */
        internal fun stringTable(b: ByteArray): Map<String, String> = listOf("ProductName", "FileDescription", "CompanyName", "ProductVersion")
            .mapNotNull { key ->
                val needle = (key + "\u0000").toByteArray(Charsets.UTF_16LE)
                val at = indexOf(b, needle).takeIf { it >= 0 } ?: return@mapNotNull null
                var v = at + needle.size
                while (v % 4 != 0) v++
                val out = StringBuilder()
                while (v + 1 < b.size) {
                    val c = ((b[v].toInt() and 0xFF) or ((b[v + 1].toInt() and 0xFF) shl 8)).toChar()
                    if (c == '\u0000') break
                    out.append(c); v += 2
                }
                out.toString().trim().takeIf { it.isNotEmpty() }?.let { key to it }
            }.toMap()

        private fun indexOf(b: ByteArray, n: ByteArray): Int {
            outer@ for (i in 0..b.size - n.size) {
                for (j in n.indices) if (b[i + j] != n[j]) continue@outer
                return i
            }
            return -1
        }

        private fun le32(b: ByteArray, i: Int): Int =
            (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8) or ((b[i + 2].toInt() and 0xFF) shl 16) or ((b[i + 3].toInt() and 0xFF) shl 24)

        private fun RandomAccessFile.u16(at: Long): Int { seek(at); return read() or (read() shl 8) }
        private fun RandomAccessFile.u32(at: Long): Long { seek(at); return (read().toLong() or (read().toLong() shl 8) or (read().toLong() shl 16) or (read().toLong() shl 24)) and 0xFFFFFFFFL }
        private fun RandomAccessFile.ascii(at: Long): String {
            seek(at)
            val out = StringBuilder()
            while (out.length < 260) { val c = read(); if (c <= 0) break; out.append(c.toChar()) }
            return out.toString()
        }
    }

    private class Section(val va: Long, val size: Long, val raw: Long)
}

/** Compares dotted versions number by number ("310.9.16.0" is newer than "3.10.0.0"). */
object Versions : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        val x = a.split('.', ',').map { it.trim().toLongOrNull() ?: 0 }
        val y = b.split('.', ',').map { it.trim().toLongOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    /** "310.9.16.0" shown as "310.9.16"; trailing zero parts dropped, at least two kept. */
    fun short(v: String): String {
        val parts = v.split('.').toMutableList()
        while (parts.size > 2 && parts.last() == "0") parts.removeAt(parts.lastIndex)
        return parts.joinToString(".")
    }
}
