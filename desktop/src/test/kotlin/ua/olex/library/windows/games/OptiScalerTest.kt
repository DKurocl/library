package ua.olex.library.windows.games

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OptiScalerTest {
    private fun zip(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    @Test fun readsTheRecordedRelease() {
        val r = assertNotNull(OptiScaler.parseLatest(javaClass.getResource("/net/optiscaler-latest.json")!!.readText()))
        assertEquals("0.9.5", r.version)
        assertTrue(r.url.endsWith(".7z"))
        assertEquals(64, r.sha256?.length)
        assertEquals(70418897, r.size)
    }

    @Test fun installsBesideTheGameAndRemovesOnlyItsFiles(): Unit = Fixture().use { f ->
        val exe = f.dir("Game/bin")
        f.file("Game/bin/game.exe", "exe")
        f.file("Game/bin/libxess.dll", "the game's own")
        f.file("Game/bin/dxgi.dll", "ReShade")
        val archive = f.bytes("Opti.zip", zip(
            "OptiScaler.dll" to "opti", "OptiScaler.ini" to "[Upscalers]", "libxess.dll" to "newer", "setup_windows.bat" to "x",
            "D3D12_Optiscaler/D3D12Core.dll" to "core", "Licenses/a.txt" to "l",
        ))
        OptiScaler.install(exe, archive, "0.9.5")
        val state = assertNotNull(OptiScaler.state(exe))
        assertEquals("winmm.dll", state.proxy)
        assertEquals("0.9.5", state.version)
        assertEquals("opti", File(exe, "winmm.dll").readText())
        assertEquals("the game's own", File(exe, "libxess.dll").readText())
        assertTrue(File(exe, "D3D12_Optiscaler/D3D12Core.dll").isFile)
        assertFalse(File(exe, "setup_windows.bat").exists())
        assertFalse(File(exe, "Licenses").exists())
        OptiScaler.remove(exe)
        assertNull(OptiScaler.state(exe))
        assertEquals(setOf("game.exe", "libxess.dll", "dxgi.dll"), exe.list()!!.toSet())
    }
}
