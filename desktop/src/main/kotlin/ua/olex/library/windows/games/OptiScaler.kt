package ua.olex.library.windows.games

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A published OptiScaler build: its version, archive and the archive's SHA-256 as GitHub reports it. */
data class OptiRelease(val version: String, val url: String, val size: Long, val sha256: String?, val page: String)

/** OptiScaler in one game: the file name it loads as and its version. */
data class OptiState(val proxy: String, val version: String)

/**
 * OptiScaler (github.com/optiscaler/OptiScaler): lets a game that has DLSS, FSR 2/3 or XeSS use any of them, and adds
 * frame generation (FSR frame generation, also on cards without DLSS Frame Generation such as RTX 20 and 30). Installed
 * into the game's program folder under a DLL name the game loads; Library writes down every file it added, never
 * replaces a file the game already has, and takes exactly those out again. Upscaler and frame generation are chosen
 * in OptiScaler's own menu in the game (Insert).
 */
object OptiScaler {
    const val LATEST = "https://api.github.com/repos/optiscaler/OptiScaler/releases/latest"
    private const val MARKER = ".library-optiscaler"
    /** File names OptiScaler can load as, in the order Library tries them. */
    val PROXIES = listOf("dxgi.dll", "winmm.dll", "version.dll", "dbghelp.dll", "wininet.dll", "winhttp.dll")
    private val json = Json { ignoreUnknownKeys = true }

    fun parseLatest(text: String): OptiRelease? {
        val o = json.parseToJsonElement(text).jsonObject
        val tag = o["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val asset = (o["assets"] as? JsonArray)?.map { it.jsonObject }?.firstOrNull { a ->
            a["name"]?.jsonPrimitive?.contentOrNull?.let { it.endsWith(".7z") || it.endsWith(".zip") } == true
        } ?: return null
        return OptiRelease(
            tag.removePrefix("v"),
            asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null,
            asset["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0,
            asset["digest"]?.jsonPrimitive?.contentOrNull?.removePrefix("sha256:"),
            o["html_url"]?.jsonPrimitive?.contentOrNull ?: "https://github.com/optiscaler/OptiScaler/releases",
        )
    }

    fun state(exeDir: File): OptiState? {
        val lines = File(exeDir, MARKER).takeIf { it.isFile }?.readLines() ?: return null
        val proxy = lines.getOrNull(0) ?: return null
        if (!File(exeDir, proxy).isFile) return null
        return OptiState(proxy, lines.getOrNull(1).orEmpty())
    }

    /** The first loader name not taken in [exeDir]. */
    fun freeProxy(exeDir: File): String? = PROXIES.firstOrNull { !File(exeDir, it).exists() }

    /**
     * Unpacks [archive] (the release) and copies OptiScaler into [exeDir], with OptiScaler.dll named [proxy]. Files the
     * game already has are left as they are.
     */
    fun install(exeDir: File, archive: File, version: String, proxy: String = freeProxy(exeDir) ?: throw IOException("Every file name OptiScaler can load as is taken in this game")) {
        if (state(exeDir) != null) remove(exeDir)
        require(proxy in PROXIES) { "Not a loader name OptiScaler supports" }
        if (File(exeDir, proxy).exists()) throw IOException("$proxy is already used in this game; pick another name")
        val temp = Files.createTempDirectory("optiscaler").toFile()
        try {
            unpack(archive, temp)
            val root = contentRoot(temp)
            val dll = root.walkTopDown().maxDepth(2).firstOrNull { it.isFile && it.name.equals("OptiScaler.dll", true) }
                ?: throw IOException("The download holds no OptiScaler.dll")
            val base = dll.parentFile
            val added = mutableListOf<String>()
            base.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(base).path
                if (rel.endsWith(".bat", true) || rel.endsWith(".sh", true) || rel.startsWith("Licenses", true)) return@forEach
                val destRel = if (rel.equals("OptiScaler.dll", true)) proxy else rel
                val dest = File(exeDir, destRel)
                if (dest.exists()) return@forEach
                dest.parentFile.mkdirs()
                Files.copy(f.toPath(), dest.toPath(), StandardCopyOption.COPY_ATTRIBUTES)
                added += destRel
            }
            File(exeDir, MARKER).writeText((listOf(proxy, version) + added.filter { it != proxy }).joinToString("\n"))
        } finally {
            temp.deleteRecursively()
        }
    }

    /** Takes out what Library added; OptiScaler's log and the folders it made go too. */
    fun remove(exeDir: File) {
        val marker = File(exeDir, MARKER)
        val lines = marker.takeIf { it.isFile }?.readLines() ?: return
        val proxy = File(exeDir, lines[0])
        if (proxy.exists() && !proxy.delete()) throw IOException("${proxy.name} is in use. Close the game and try again.")
        lines.drop(2).forEach { rel -> File(exeDir, rel).delete() }
        // Empty folders left by the added files.
        lines.drop(2).mapNotNull { File(exeDir, it).parentFile }.distinct().sortedByDescending { it.path.length }.forEach { d ->
            if (d != exeDir && d.isDirectory && d.list()?.isEmpty() == true) d.delete()
        }
        File(exeDir, "OptiScaler.log").delete()
        marker.delete()
    }
}
