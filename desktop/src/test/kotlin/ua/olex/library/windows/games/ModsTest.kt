package ua.olex.library.windows.games

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ModsTest {
    private fun zip(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    @Test fun modsGoInAndComeOutLeavingTheGameAsItWas(): Unit = Fixture().use { f ->
        val game = f.dir("Game")
        f.file("Game/Data/textures.pak", "original")
        f.file("Game/game.exe", "exe")
        val mods = Mods(f.dir("home"), game)
        // A zip wrapping everything in one folder, which is opened one level down.
        val hd = mods.add(f.bytes("HD Textures.zip", zip("HD Textures/Data/textures.pak" to "hd", "HD Textures/Data/extra.pak" to "extra")))
        assertEquals("HD Textures", hd.name)
        assertEquals(listOf("Data\\extra.pak", "Data\\textures.pak"), mods.files(hd))
        val fix = mods.add(f.dir("Fix").also { File(it, "Data").mkdirs(); File(it, "Data/textures.pak").writeText("fix") }, "Fix")

        mods.setOn(hd.id, true)
        assertEquals("hd", File(game, "Data/textures.pak").readText())
        assertEquals("extra", File(game, "Data/extra.pak").readText())
        mods.setOn(fix.id, true)
        assertEquals("fix", File(game, "Data/textures.pak").readText())
        assertEquals(mapOf("data\\textures.pak" to listOf("HD Textures", "Fix")), mods.conflicts())
        // Fix first, HD wins.
        mods.move(hd.id, 1)
        assertEquals("hd", File(game, "Data/textures.pak").readText())
        mods.setOn(hd.id, false)
        assertEquals("fix", File(game, "Data/textures.pak").readText())
        assertFalse(File(game, "Data/extra.pak").exists())
        mods.setOn(fix.id, false)
        assertEquals("original", File(game, "Data/textures.pak").readText())
        assertEquals(setOf("Data", "game.exe"), game.list()!!.toSet())
        assertEquals(setOf("textures.pak"), File(game, "Data").list()!!.toSet())
        mods.remove(fix.id)
        assertEquals(listOf(hd.id), mods.list.map { it.id })
    }

    @Test fun looseFilesFindWhereTheyGo(): Unit = Fixture().use { f ->
        val game = f.dir("Game")
        f.file("Game/bin/x64/game.exe", "exe")
        f.file("Game/bin/x64/version.dll", "game's")
        val mods = Mods(f.dir("home"), game)
        val loader = mods.add(f.bytes("loader.zip", zip("version.dll" to "loader", "loader.ini" to "x")))
        assertEquals("bin\\x64", loader.target)
        mods.setOn(loader.id, true)
        assertEquals("loader", File(game, "bin/x64/version.dll").readText())
        assertTrue(File(game, "bin/x64/loader.ini").isFile)
        mods.takeAllOut()
        assertEquals("game's", File(game, "bin/x64/version.dll").readText())
        assertFalse(File(game, "bin/x64/loader.ini").exists())
    }

    @Test fun archivesThroughWindowsTar(): Unit = Fixture().use { f ->
        // tar.exe makes a zip-format archive here; the same path opens 7z and rar.
        f.file("src/a/b.txt", "b")
        val out = File(f.root, "x.7z")
        val p = ProcessBuilder("tar.exe", "-a", "-cf", out.path, "-C", File(f.root, "src").path, "a").redirectErrorStream(true).start()
        p.inputStream.readAllBytes(); p.waitFor()
        unpack(out, File(f.root, "dest"))
        assertEquals("b", File(f.root, "dest/a/b.txt").readText())
    }
}
