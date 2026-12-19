package ua.olex.library.windows.games

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

/** Which graphics API a game draws with decides the file name ReShade is installed under. */
enum class GraphicsApi(val label: String, val dll: String?) {
    D3D9("DirectX 9", "d3d9.dll"),
    DXGI("DirectX 10, 11 or 12", "dxgi.dll"),
    OPENGL("OpenGL", "opengl32.dll"),
    VULKAN("Vulkan", null);

    companion object {
        /**
         * From the program's imports. Many games load DirectX late, so a DirectX 10 to 12 shader compiler (d3dcompiler_4x)
         * counts for DXGI even beside a d3d9 import (kept for debug markers), and DXGI is the guess when nothing tells.
         */
        fun of(pe: Pe): GraphicsApi = of(pe.imports)

        fun of(names: List<String>): GraphicsApi {
            val imports = names.map { it.lowercase() }
            return when {
                imports.any { it == "d3d12.dll" || it == "d3d11.dll" || it == "dxgi.dll" || it == "d3d10.dll" || it == "d3d10_1.dll" } -> DXGI
                imports.any { it.startsWith("d3dcompiler_4") } -> DXGI
                "d3d9.dll" in imports -> D3D9
                "opengl32.dll" in imports -> OPENGL
                "vulkan-1.dll" in imports -> VULKAN
                else -> DXGI
            }
        }

        /** The API a ReShade already in the game was installed for. */
        fun ofDll(name: String): GraphicsApi? = entries.firstOrNull { it.dll.equals(name, true) } ?: if (name.startsWith("d3d1", true)) DXGI else null
    }
}

/** The program a game starts as: guessed from its folder (Unreal's Shipping build, the biggest program, a name like the folder's). */
fun mainExe(folder: File): File? {
    if (!folder.isDirectory) return null
    val skip = NOT_THE_GAME
    val folderName = folder.name.lowercase().filter { it.isLetterOrDigit() }
    return folder.walkTopDown().maxDepth(6).onEnter { !it.name.startsWith(".") && !it.name.equals("_CommonRedist", true) && !it.name.equals("Engine", true) }
        .filter { it.isFile && it.extension.equals("exe", true) && !skip.containsMatchIn(it.name) }
        .maxByOrNull { f ->
            val name = f.nameWithoutExtension.lowercase()
            var score = f.length() / (1024 * 1024)
            if ("shipping" in name) score += 2000
            if (f.parentFile.name.equals("Win64", true) && f.parentFile.parentFile?.name.equals("Binaries", true)) score += 500
            if (folderName.isNotEmpty() && (name.filter { it.isLetterOrDigit() }.let { it.isNotEmpty() && (folderName.startsWith(it) || it.startsWith(folderName)) })) score += 300
            if ("launcher" in name) score -= 400
            score
        }
}

/** Programs in a game's folder that are not the game: installers, crash reporters, consoles, editors, anti-cheat. */
val NOT_THE_GAME = Regex("unins|crash|report|setup|redist|dxsetup|easyanticheat|beservice|battleye|cefsharp|helper|updater|installer|dotnet|python|vc_?redist|ue4prereq|uninstall|touchup|cleanup|benchmark|server|vconsole|steamerror|overlay|dumper|editor|compiler|sdk|tool|launcherpatcher|errorreporter|webhelper|crs-", RegexOption.IGNORE_CASE)

/** ReShade in one game: the DLL it was put in as, its version, and whether Library put it there. */
data class ReShadeState(val dll: File, val version: String?, val ours: Boolean)

/** What Library wrote for ReShade in a game's program folder, so removing it takes only that. */
private const val MARKER = ".library-reshade"

/**
 * Installs, updates and removes ReShade in a game's program folder. ReShade itself comes from reshade.me: the setup
 * program carries ReShade32.dll and ReShade64.dll in a zip after its own code, from which the right one is taken (the
 * setup is never run). The standard shaders come from the reshade-shaders repository.
 */
object ReShade {
    const val HOME = "https://reshade.me/"
    const val SHADERS = "https://github.com/crosire/reshade-shaders/archive/refs/heads/slim.zip"
    private val SETUP = Regex("/downloads/ReShade_Setup_(\\d+(?:\\.\\d+)+)\\.exe")

    /** The newest version on reshade.me's page (the build without full add-on support, safe in online games). */
    fun newest(page: String): String? = SETUP.findAll(page).map { it.groupValues[1] }.maxWithOrNull(Versions)

    fun setupUrl(version: String) = "https://reshade.me/downloads/ReShade_Setup_$version.exe"

    /** ReShade in [exeDir], whether Library or ReShade's own setup put it there. */
    fun state(exeDir: File): ReShadeState? {
        val marker = File(exeDir, MARKER).takeIf { it.isFile }?.readLines().orEmpty()
        val ours = marker.firstOrNull()?.let { File(exeDir, it) }?.takeIf { it.isFile }
        if (ours != null) return ReShadeState(ours, Pe.read(ours)?.version, ours = true)
        return GraphicsApi.entries.mapNotNull { it.dll }.plus("d3d11.dll").plus("d3d12.dll").map { File(exeDir, it) }
            .firstOrNull { f -> f.isFile && Pe.read(f)?.productName?.contains("ReShade", ignoreCase = true) == true }
            ?.let { ReShadeState(it, Pe.read(it)?.version, ours = false) }
    }

    /** Takes ReShade64.dll or ReShade32.dll out of the setup program [setup] into [to]. */
    fun extract(setup: File, is64: Boolean, to: File) {
        val name = if (is64) "ReShade64.dll" else "ReShade32.dll"
        // ZipFile reads an archive that follows other bytes, as the setup's does.
        ZipFile(setup).use { zip ->
            val entry = zip.entries().asSequence().firstOrNull { !it.isDirectory && it.name.substringAfterLast('/').equals(name, true) }
                ?: throw IOException("The ReShade download holds no $name")
            to.parentFile.mkdirs()
            val part = File(to.path + ".part")
            zip.getInputStream(entry).use { input -> part.outputStream().use { input.copyTo(it) } }
            Files.move(part.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /**
     * Puts [dll] (the right ReShade build) into [exeDir] under [api]'s name, with a ReShade.ini pointing at the shaders
     * (unless the game has one already) and the shaders from [shadersZip] when given. Refuses when another mod owns
     * that file name, and for Vulkan (which ReShade hooks through a system-wide layer, not a file in the game).
     */
    fun install(exeDir: File, api: GraphicsApi, dll: File, shadersZip: File?) {
        val name = api.dll ?: throw IOException("Vulkan games need ReShade's own setup: it registers a Vulkan layer for the whole PC")
        val current = state(exeDir)
        if (current != null && !current.dll.name.equals(name, true)) remove(exeDir)
        val target = File(exeDir, name)
        if (target.isFile && state(exeDir)?.dll?.name?.equals(name, true) != true) {
            val owner = Pe.read(target)?.let { it.productName ?: it.description } ?: "another mod"
            throw IOException("$name in this game belongs to $owner. Remove that first, or pick another graphics API.")
        }
        val made = mutableListOf(name)
        Files.copy(dll.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        val ini = File(exeDir, "ReShade.ini")
        if (!ini.exists()) {
            ini.writeText(
                "[GENERAL]\r\nEffectSearchPaths=.\\reshade-shaders\\Shaders\\**\r\nTextureSearchPaths=.\\reshade-shaders\\Textures\\**\r\n" +
                    "PresetPath=.\\ReShadePreset.ini\r\n\r\n[INPUT]\r\nKeyOverlay=36,0,0,0\r\n",
            )
            made += ini.name
        }
        if (shadersZip != null) {
            val dir = File(exeDir, "reshade-shaders")
            if (!dir.exists()) made += dir.name
            ZipFile(shadersZip).use { zip ->
                zip.entries().asSequence().filter { !it.isDirectory }.forEach { e ->
                    // reshade-shaders-slim/Shaders/... and .../Textures/...
                    val rel = e.name.substringAfter('/')
                    if (!(rel.startsWith("Shaders/") || rel.startsWith("Textures/")) || rel.contains("..")) return@forEach
                    val out = File(dir, rel)
                    out.parentFile.mkdirs()
                    zip.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
                }
            }
        }
        val old = File(exeDir, MARKER).takeIf { it.isFile }?.readLines().orEmpty().drop(1)
        File(exeDir, MARKER).writeText((listOf(name) + (old + made.drop(1)).distinct()).joinToString("\n"))
    }

    /** Takes out what Library installed (the DLL, and the ini and shaders when Library made them); presets stay. */
    fun remove(exeDir: File) {
        val marker = File(exeDir, MARKER)
        val lines = marker.takeIf { it.isFile }?.readLines().orEmpty()
        if (lines.isEmpty()) {
            val own = state(exeDir) ?: return
            if (!own.dll.delete()) throw IOException("${own.dll.name} is in use. Close the game and try again.")
            return
        }
        val dll = File(exeDir, lines.first())
        if (dll.exists() && !dll.delete()) throw IOException("${dll.name} is in use. Close the game and try again.")
        lines.drop(1).forEach { File(exeDir, it).deleteRecursively() }
        File(exeDir, "ReShade.log").delete()
        marker.delete()
    }
}
