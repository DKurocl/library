package ua.olex.library.windows.games

import java.io.File
import java.nio.file.Files

/** A throwaway folder tree for scanner and tool tests; [file] writes text and makes the folders on the way. */
class Fixture : AutoCloseable {
    val root: File = Files.createTempDirectory("library-games").toFile()

    fun file(path: String, text: String = ""): File = File(root, path).apply { parentFile.mkdirs(); writeText(text) }
    fun bytes(path: String, bytes: ByteArray): File = File(root, path).apply { parentFile.mkdirs(); writeBytes(bytes) }
    fun dir(path: String): File = File(root, path).apply { mkdirs() }
    fun path(path: String): String = File(root, path).path

    override fun close() { root.deleteRecursively() }
}

/** `reg query` output for [keys]: key path to its values, as reg.exe prints them. */
fun regDump(keys: Map<String, Map<String, String>>): RegDump = RegDump(buildString {
    for ((key, values) in keys) {
        append("\r\n").append(key).append("\r\n")
        for ((name, value) in values) append("    ").append(name).append("    REG_SZ    ").append(value).append("\r\n")
    }
})
