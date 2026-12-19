package ua.olex.library.windows.games

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/** Archive types Library can unpack: zip by itself, 7z and rar through Windows' own tar (libarchive). */
val ARCHIVES = setOf("zip", "7z", "rar")

/** Unpacks [archive] into [to] (made if needed). Names that would escape [to] are refused. */
fun unpack(archive: File, to: File) {
    to.mkdirs()
    val root = to.canonicalFile
    if (archive.extension.equals("zip", true)) {
        ZipFile(archive).use { zip ->
            zip.entries().asSequence().forEach { e ->
                val out = File(to, e.name).canonicalFile
                if (!out.path.startsWith(root.path + File.separator) && out != root) throw IOException("The archive has a file outside its folder: ${e.name}")
                if (e.isDirectory) out.mkdirs() else {
                    out.parentFile.mkdirs()
                    zip.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
                }
            }
        }
        return
    }
    val tar = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\tar.exe")
    if (!tar.isFile) throw IOException("Windows' tar is missing, so ${archive.extension} archives cannot be opened")
    // bsdtar refuses absolute names and ".." by default.
    val p = ProcessBuilder(tar.path, "-xf", archive.absolutePath, "-C", to.absolutePath).redirectErrorStream(true).start()
    p.outputStream.close()
    val out = p.inputStream.bufferedReader().readText()
    if (!p.waitFor(10, TimeUnit.MINUTES)) { p.destroyForcibly(); throw IOException("Unpacking took too long") }
    if (p.exitValue() != 0) throw IOException("The archive could not be opened: ${out.lineSequence().firstOrNull { it.isNotBlank() } ?: "tar failed"}")
}

/**
 * The folder whose contents are the real top of [dir]: an archive that wraps everything in one folder ("ModName/...")
 * is opened one level down, unless that folder is one a game uses itself.
 */
fun contentRoot(dir: File, gameFolders: Set<String> = emptySet()): File {
    var at = dir
    repeat(3) {
        val children = at.listFiles().orEmpty().filter { !it.name.startsWith(".") && !it.name.equals("__MACOSX", true) }
        val only = children.singleOrNull()
        if (only == null || !only.isDirectory || gameFolders.any { it.equals(only.name, true) } || only.name.lowercase() in KNOWN) return at
        at = only
    }
    return at
}

/** Folder names that are part of where files go, never a wrapper. */
private val KNOWN = setOf("data", "binaries", "bin", "content", "mods", "bepinex", "plugins", "scripts", "x64", "win64", "paks", "game", "r6", "archive", "red4ext", "engine")
