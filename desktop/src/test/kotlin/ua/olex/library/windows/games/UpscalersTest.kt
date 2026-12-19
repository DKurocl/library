package ua.olex.library.windows.games

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpscalersTest {
    private val system = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32")
    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).joinToString("") { "%02X".format(it) }
    private fun zip(name: String, bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() }
    }.toByteArray()

    @Test fun catalogReadsTheRecordedListNewestFirst() {
        val text = javaClass.getResource("/net/dlss-swapper-manifest.json")!!.readText()
        val catalog = UpscalerCatalog.parse(text, 1L)
        val dlss = assertNotNull(catalog.releases[Upscaler.DLSS])
        assertEquals("310.9.16.0", dlss.first().version)
        assertEquals("310.9.16", dlss.first().shown)
        assertTrue(dlss.zipWithNext().all { (a, b) -> Versions.compare(a.version, b.version) >= 0 })
        assertEquals("310.9.16.0", catalog.newest(Upscaler.DLSS_FG)?.version)
        assertEquals("310.9.16.0", catalog.newest(Upscaler.DLSS_RR)?.version)
        assertEquals("2.0.2.68", catalog.newest(Upscaler.XESS)?.version)
        assertTrue(catalog.newest(Upscaler.FSR_DX12)!!.shown.startsWith("1.0.2.38022"))
        assertNull(catalog.releases[Upscaler.XELL])
    }

    @Test fun findsDllsWithTheirVersionsAndAntiCheat(): Unit = Fixture().use { f ->
        val game = f.dir("Game")
        File(system, "d3d11.dll").copyTo(File(game, "Binaries/Win64/nvngx_dlss.dll"))
        f.bytes("Game/Binaries/Win64/NVNGX_DLSSG.dll", byteArrayOf(1, 2))
        f.bytes("Game/Binaries/Win64/nvngx_dlss.dll.library-original", byteArrayOf(3))
        f.bytes("Game/EasyAntiCheat/EasyAntiCheat_EOS_Setup.exe", byteArrayOf(0))
        val found = findUpscalers(game)
        assertEquals(listOf(Upscaler.DLSS, Upscaler.DLSS_FG), found.map { it.kind })
        assertNotNull(found[0].version)
        assertNotNull(found[0].original)
        assertNull(found[1].version)
        assertEquals("Easy Anti-Cheat", antiCheat(game))
        assertNull(antiCheat(f.dir("Clean")))
    }

    @Test fun swapChecksHashAndSignerThenRestores(): Unit = Fixture().use { f ->
        val newDll = byteArrayOf(9, 9, 9, 9)
        val zipBytes = zip("nvngx_dlss.dll", newDll)
        val release = Release("310.9.16.0", md5(newDll), md5(zipBytes), "https://example.test/dlss.zip")
        var downloads = 0
        val downloader = Downloader { _, to, progress -> downloads++; to.parentFile.mkdirs(); to.writeBytes(zipBytes); progress(4, 4) }
        val swap = UpscalerSwap(f.dir("cache"), downloader) { "CN=NVIDIA Corporation, O=NVIDIA Corporation, L=Santa Clara" }
        val target = f.bytes("Game/nvngx_dlss.dll", byteArrayOf(1, 1))
        val dll = swap.get(Upscaler.DLSS, release)
        swap.install(dll, target)
        assertContentEquals(newDll, target.readBytes())
        assertContentEquals(byteArrayOf(1, 1), backupOf(target).readBytes())
        // A second swap keeps the first backup: the game's own file.
        swap.install(swap.get(Upscaler.DLSS, release), target)
        assertEquals(1, downloads)
        assertContentEquals(byteArrayOf(1, 1), backupOf(target).readBytes())
        swap.restore(target)
        assertContentEquals(byteArrayOf(1, 1), target.readBytes())
        assertFalse(backupOf(target).exists())
    }

    @Test fun swapRefusesWrongHashOrSigner(): Unit = Fixture().use { f ->
        val dllBytes = byteArrayOf(5, 5)
        val zipBytes = zip("bin/nvngx_dlssg.dll", dllBytes)
        val downloader = Downloader { _, to, _ -> to.parentFile.mkdirs(); to.writeBytes(zipBytes) }
        val bad = UpscalerSwap(f.dir("a"), downloader) { "CN=Somebody Else" }
        val e = assertFailsWith<IOException> { bad.get(Upscaler.DLSS_FG, Release("1.0", md5(dllBytes), md5(zipBytes), "https://x/y.zip")) }
        assertTrue(e.message!!.contains("NVIDIA"))
        val unsigned = UpscalerSwap(f.dir("b"), downloader) { null }
        assertFailsWith<IOException> { unsigned.get(Upscaler.DLSS_FG, Release("1.0", md5(dllBytes), md5(zipBytes), "https://x/y.zip")) }
        val good = UpscalerSwap(f.dir("c"), downloader) { "CN=NVIDIA Corporation" }
        assertFailsWith<IOException> { good.get(Upscaler.DLSS_FG, Release("1.0", md5(byteArrayOf(0)), md5(zipBytes), "https://x/y.zip")) }
        assertFailsWith<IOException> { good.get(Upscaler.DLSS_FG, Release("1.0", md5(dllBytes), md5(byteArrayOf(0)), "https://x/y.zip")) }
        assertTrue(File(f.root, "c/dlss_g").listFiles().orEmpty().isEmpty())
    }

    @Test fun catalogSourceKeepsTheLastGoodList(): Unit = Fixture().use { f ->
        val text = javaClass.getResource("/net/dlss-swapper-manifest.json")!!.readText()
        var now = 1_000_000_000L
        var fails = false
        var asked = 0
        val source = CatalogSource(File(f.root, "manifest.json"), { asked++; if (fails) throw IOException("offline") else text }, { now })
        assertNotNull(source.get())
        assertEquals(1, asked)
        source.get()
        assertEquals(1, asked)
        now += 7 * 3600_000L
        fails = true
        assertEquals("310.9.16.0", source.get()?.newest(Upscaler.DLSS)?.version)
        assertEquals(2, asked)
    }

    @Test fun windowsSignatureCheckReadsRealSigners() {
        // A file Microsoft signed (inside the file or in a Windows catalog), and one that is not signed at all.
        val signed = listOf(File(system, "kernel32.dll"), File(system, "notepad.exe"), File(system, "WindowsPowerShell\\v1.0\\powershell.exe"),
            File(System.getenv("ProgramFiles(x86)") ?: "C:\\Program Files (x86)", "Microsoft\\Edge\\Application\\msedge.exe")).filter { it.isFile }
        assertTrue(signed.any { WindowsSignatures.signer(it)?.contains("Microsoft") == true },
            signed.joinToString("; ") { "${it.name}: ${runCatching { WindowsSignatures.ask(it) }.getOrElse { e -> e.toString() }}" })
        Fixture().use { f -> assertNull(WindowsSignatures.signer(f.bytes("x.dll", byteArrayOf(1, 2, 3)))) }
    }
}
