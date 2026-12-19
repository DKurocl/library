package ua.olex.library.windows.games

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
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

class ReShadeTest {
    private val system = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32")

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    @Test fun newestVersionFromTheRecordedPage() {
        assertEquals("6.9.0", ReShade.newest(javaClass.getResource("/net/reshade-home.html")!!.readText()))
        assertEquals("https://reshade.me/downloads/ReShade_Setup_6.9.0.exe", ReShade.setupUrl("6.9.0"))
    }

    @Test fun extractsTheDllFromASetupProgram(): Unit = Fixture().use { f ->
        // The setup is a program with a zip after it.
        val setup = f.bytes("setup.exe", ByteArray(5000) { 7 } + zip("ReShade32.dll" to byteArrayOf(32), "ReShade64.dll" to byteArrayOf(64)))
        ReShade.extract(setup, is64 = true, File(f.root, "out64.dll"))
        ReShade.extract(setup, is64 = false, File(f.root, "out32.dll"))
        assertContentEquals(byteArrayOf(64), File(f.root, "out64.dll").readBytes())
        assertContentEquals(byteArrayOf(32), File(f.root, "out32.dll").readBytes())
    }

    @Test fun installsWithShadersAndRemovesOnlyItsOwnFiles(): Unit = Fixture().use { f ->
        val exeDir = f.dir("Game/bin")
        val dll = f.bytes("ReShade64.dll", byteArrayOf(1, 2, 3))
        val shaders = f.bytes("slim.zip", zip("reshade-shaders-slim/Shaders/SMAA.fx" to byteArrayOf(1), "reshade-shaders-slim/Textures/a.png" to byteArrayOf(2),
            "reshade-shaders-slim/README.md" to byteArrayOf(3)))
        ReShade.install(exeDir, GraphicsApi.DXGI, dll, shaders)
        assertContentEquals(byteArrayOf(1, 2, 3), File(exeDir, "dxgi.dll").readBytes())
        assertTrue(File(exeDir, "reshade-shaders/Shaders/SMAA.fx").isFile)
        assertTrue(File(exeDir, "reshade-shaders/Textures/a.png").isFile)
        assertFalse(File(exeDir, "reshade-shaders/README.md").exists())
        assertTrue(File(exeDir, "ReShade.ini").readText().contains("EffectSearchPaths"))
        val state = assertNotNull(ReShade.state(exeDir))
        assertTrue(state.ours)
        assertEquals("dxgi.dll", state.dll.name)
        File(exeDir, "ReShadePreset.ini").writeText("mine")
        ReShade.remove(exeDir)
        assertFalse(File(exeDir, "dxgi.dll").exists())
        assertFalse(File(exeDir, "reshade-shaders").exists())
        assertFalse(File(exeDir, "ReShade.ini").exists())
        assertTrue(File(exeDir, "ReShadePreset.ini").isFile)
        assertNull(ReShade.state(exeDir))
    }

    @Test fun keepsTheGamesOwnIniAndRefusesAnotherModsDll(): Unit = Fixture().use { f ->
        val exeDir = f.dir("Game")
        f.file("Game/ReShade.ini", "[GENERAL]\nmine=1\n")
        // Another mod's dxgi.dll: a real Windows DLL stands in for it.
        File(system, "dxgi.dll").copyTo(File(exeDir, "dxgi.dll"))
        val dll = f.bytes("ReShade64.dll", byteArrayOf(1))
        val e = assertFailsWith<IOException> { ReShade.install(exeDir, GraphicsApi.DXGI, dll, null) }
        assertTrue(e.message!!.contains("belongs to"))
        ReShade.install(exeDir, GraphicsApi.D3D9, dll, null)
        assertEquals("[GENERAL]\nmine=1\n", File(exeDir, "ReShade.ini").readText())
        ReShade.remove(exeDir)
        assertTrue(File(exeDir, "ReShade.ini").isFile)
        assertTrue(File(exeDir, "dxgi.dll").isFile)
        assertFalse(File(exeDir, "d3d9.dll").exists())
        assertFailsWith<IOException> { ReShade.install(exeDir, GraphicsApi.VULKAN, dll, null) }
    }

    @Test fun apiAndMainProgramGuesses(): Unit = Fixture().use { f ->
        assertEquals(GraphicsApi.DXGI, GraphicsApi.of(Pe.read(File(system, "notepad.exe"))!!))
        val game = f.dir("Cool Game")
        f.bytes("Cool Game/CoolGame.exe", ByteArray(10))
        f.bytes("Cool Game/CoolGame/Binaries/Win64/CoolGame-Win64-Shipping.exe", ByteArray(10))
        f.bytes("Cool Game/unins000.exe", ByteArray(10_000))
        f.bytes("Cool Game/_CommonRedist/vcredist.exe", ByteArray(10_000))
        assertEquals("CoolGame-Win64-Shipping.exe", mainExe(game)?.name)
        val other = f.dir("Other")
        f.bytes("Other/OtherLauncher.exe", ByteArray(10))
        f.bytes("Other/Other.exe", ByteArray(10))
        assertEquals("Other.exe", mainExe(other)?.name)
    }
}
