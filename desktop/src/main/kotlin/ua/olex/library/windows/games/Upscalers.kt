package ua.olex.library.windows.games

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject

/** An upscaler or frame generation library a game ships as its own DLL, which can be swapped for another version. */
enum class Upscaler(val key: String, val file: String, val label: String, val short: String, val signer: String, val note: String? = null) {
    DLSS("dlss", "nvngx_dlss.dll", "DLSS Super Resolution", "DLSS", "NVIDIA Corporation"),
    DLSS_FG("dlss_g", "nvngx_dlssg.dll", "DLSS Frame Generation", "DLSS FG", "NVIDIA Corporation",
        "Needs an RTX 40 or 50 series card; Multi Frame Generation needs RTX 50."),
    DLSS_RR("dlss_d", "nvngx_dlssd.dll", "DLSS Ray Reconstruction", "DLSS RR", "NVIDIA Corporation"),
    FSR_DX12("fsr_31_dx12", "amd_fidelityfx_dx12.dll", "FSR 3.1 (DirectX 12)", "FSR", "Advanced Micro Devices"),
    FSR_VK("fsr_31_vk", "amd_fidelityfx_vk.dll", "FSR 3.1 (Vulkan)", "FSR", "Advanced Micro Devices"),
    XESS("xess", "libxess.dll", "XeSS", "XeSS", "Intel Corporation"),
    XESS_DX11("xess_dx11", "libxess_dx11.dll", "XeSS (DirectX 11)", "XeSS", "Intel Corporation"),
    XESS_FG("xess_fg", "libxess_fg.dll", "XeSS Frame Generation", "XeSS FG", "Intel Corporation"),
    XELL("xell", "libxell.dll", "XeLL (low latency)", "XeLL", "Intel Corporation");

    companion object {
        fun byFile(name: String): Upscaler? = entries.firstOrNull { it.file.equals(name, ignoreCase = true) }
        fun byKey(key: String): Upscaler? = entries.firstOrNull { it.key == key }
    }
}

/** One published build of an upscaler DLL. */
@Serializable
data class Release(
    val version: String,
    @SerialName("md5_hash") val md5: String,
    @SerialName("zip_md5_hash") val zipMd5: String? = null,
    @SerialName("download_url") val url: String,
    @SerialName("file_size") val size: Long = 0,
    @SerialName("zip_file_size") val zipSize: Long = 0,
    @SerialName("is_dev_file") val dev: Boolean = false,
    @SerialName("is_signature_valid") val signed: Boolean = true,
    @SerialName("additional_label") val label: String = "",
    @SerialName("internal_name") val internal: String = "",
) {
    /** "310.9.16", with the build's own label when two builds share a version. */
    val shown: String get() = Versions.short(version) + if (label.isNotBlank() && label != Versions.short(version)) " ($label)" else ""
}

/**
 * The published versions of every upscaler, newest first: the list the DLSS Swapper project keeps (it lists NVIDIA's,
 * AMD's and Intel's DLLs as the vendors ship them in games and SDKs, with their MD5 hashes). Developer builds and files
 * without a valid signature are left out.
 */
class UpscalerCatalog(val releases: Map<Upscaler, List<Release>>, val checked: Long) {
    fun newest(kind: Upscaler): Release? = releases[kind]?.firstOrNull()

    companion object {
        const val URL = "https://raw.githubusercontent.com/beeradmoore/dlss-swapper-manifest-builder/main/manifest.json"
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String, checked: Long): UpscalerCatalog {
            val root = json.parseToJsonElement(text).jsonObject
            val releases = Upscaler.entries.associateWith { kind ->
                (root[kind.key] as? JsonArray).orEmpty().mapNotNull { e -> runCatching { json.decodeFromJsonElement(Release.serializer(), e) }.getOrNull() }
                    .filter { !it.dev && it.signed && it.url.startsWith("https://") && it.md5.length == 32 }
                    .sortedWith(compareByDescending<Release, String>(Versions) { it.version })
            }.filterValues { it.isNotEmpty() }
            return UpscalerCatalog(releases, checked)
        }
    }
}

/** An upscaler DLL found in a game's folder. */
data class UpscalerFile(val kind: Upscaler, val file: File, val version: String?, val original: File?) {
    /** The version the game shipped with, when this file was swapped by Library. */
    val originalVersion: String? get() = original?.let { Pe.read(it)?.version }
}

/** The DLL a swap keeps aside, so the game's own version can be put back. */
fun backupOf(file: File) = File(file.parentFile, file.name + ".library-original")

/** Finds upscaler DLLs in [folder] and below (not inside Library's own backups). */
fun findUpscalers(folder: File, depth: Int = 7): List<UpscalerFile> {
    if (!folder.isDirectory) return emptyList()
    return folder.walkTopDown().maxDepth(depth).onEnter { !it.name.startsWith(".") }
        .filter { it.isFile }
        .mapNotNull { f -> Upscaler.byFile(f.name)?.let { kind -> UpscalerFile(kind, f, Pe.read(f)?.version, backupOf(f).takeIf { it.isFile }) } }
        .sortedWith(compareBy({ it.kind.ordinal }, { it.file.path }))
        .toList()
}

/** Anti-cheat a game ships with; swapping DLLs in such a game can upset it. */
fun antiCheat(folder: File): String? {
    if (!folder.isDirectory) return null
    val names = folder.walkTopDown().maxDepth(4).map { it.name.lowercase() }.toList()
    return when {
        names.any { it.startsWith("easyanticheat") } -> "Easy Anti-Cheat"
        names.any { it == "battleye" || it.startsWith("beservice") || it.startsWith("beclient") } -> "BattlEye"
        names.any { it.startsWith("vgc") || it == "vanguard" } -> "Vanguard"
        names.any { it.startsWith("faceit") } -> "FACEIT"
        else -> null
    }
}

/**
 * Gets, checks and puts upscaler DLLs in place. Every DLL is kept once in [cache] by version and hash. Before a DLL is
 * used it must match the list's MD5 and carry a valid Authenticode signature from its vendor; anything else is refused.
 */
class UpscalerSwap(private val cache: File, private val downloader: Downloader, private val signatures: SignatureCheck) {

    /** The checked DLL for [release], downloaded and verified on first use. */
    fun get(kind: Upscaler, release: Release, progress: (Long, Long?) -> Unit = { _, _ -> }): File {
        val dir = File(cache, kind.key)
        val dll = File(dir, "${release.version}_${release.md5.lowercase()}.dll")
        if (dll.isFile && dll.digest("MD5").equals(release.md5, ignoreCase = true)) return dll
        dir.mkdirs()
        val zip = File(dir, "${release.version}_${release.md5.lowercase()}.zip")
        try {
            downloader.download(release.url, zip, progress)
            release.zipMd5?.takeIf { it.length == 32 }?.let { want ->
                if (!zip.digest("MD5").equals(want, ignoreCase = true)) throw IOException("The download is damaged (its hash does not match)")
            }
            val part = File(dir, dll.name + ".part")
            ZipFile(zip).use { z ->
                val entry = z.entries().asSequence().filter { !it.isDirectory }.let { all ->
                    all.firstOrNull { it.name.substringAfterLast('/').equals(kind.file, ignoreCase = true) }
                        ?: z.entries().asSequence().filter { !it.isDirectory && it.name.endsWith(".dll", ignoreCase = true) }.singleOrNull()
                } ?: throw IOException("The download holds no ${kind.file}")
                z.getInputStream(entry).use { input -> part.outputStream().use { input.copyTo(it) } }
            }
            if (!part.digest("MD5").equals(release.md5, ignoreCase = true)) { part.delete(); throw IOException("The DLL does not match its published hash") }
            val signer = signatures.signer(part)
            if (signer == null || !signer.contains(kind.signer, ignoreCase = true)) {
                part.delete()
                throw IOException("The DLL is not signed by ${kind.signer}")
            }
            dll.delete()
            if (!part.renameTo(dll)) throw IOException("The DLL could not be kept")
            return dll
        } finally {
            zip.delete()
        }
    }

    /**
     * Puts [dll] in place of [target], keeping the game's own file aside the first time. Fails, changing nothing, when
     * the game is running (Windows keeps its DLLs locked).
     */
    fun install(dll: File, target: File) {
        val backup = backupOf(target)
        if (!backup.exists()) Files.copy(target.toPath(), backup.toPath(), StandardCopyOption.COPY_ATTRIBUTES)
        val part = File(target.parentFile, target.name + ".library-new")
        Files.copy(dll.toPath(), part.toPath(), StandardCopyOption.REPLACE_EXISTING)
        try {
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: IOException) {
            part.delete()
            throw IOException("${target.name} is in use. Close the game and try again.", e)
        }
    }

    /** Puts the game's own file back and forgets the backup. */
    fun restore(target: File) {
        val backup = backupOf(target)
        if (!backup.isFile) return
        try {
            Files.move(backup.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: IOException) {
            throw IOException("${target.name} is in use. Close the game and try again.", e)
        }
    }

    /** The DLLs kept in the cache and the bytes they take. */
    fun cacheSize(): Long = cache.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun clearCache() { cache.listFiles().orEmpty().filter { it.isDirectory }.forEach { it.deleteRecursively() } }
}

/** Keeps the version list in [file] and asks for a fresh one at most every [maxAge] milliseconds. */
class CatalogSource(private val file: File, private val fetch: () -> String, private val now: () -> Long, private val maxAge: Long = 6 * 3600_000L) {
    /** The cached list, without asking the network. */
    fun cached(): UpscalerCatalog? = file.takeIf { it.isFile }?.let { f -> runCatching { UpscalerCatalog.parse(f.readText(), f.lastModified()) }.getOrNull() }

    /** A fresh list when the cached one is old or [force]; the cached one when the network fails. */
    fun get(force: Boolean = false): UpscalerCatalog? {
        val cached = cached()
        if (!force && cached != null && now() - cached.checked < maxAge) return cached
        return runCatching {
            val text = fetch()
            val parsed = UpscalerCatalog.parse(text, now())
            check(parsed.releases.isNotEmpty()) { "The version list is empty" }
            file.parentFile.mkdirs()
            val part = File(file.path + ".part")
            part.writeText(text)
            file.delete(); part.renameTo(file)
            file.setLastModified(now())
            parsed
        }.getOrElse { cached ?: throw it }
    }
}
