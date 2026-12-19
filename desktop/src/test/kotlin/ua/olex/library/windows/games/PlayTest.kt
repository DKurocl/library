package ua.olex.library.windows.games

import kotlin.test.Test
import kotlin.test.assertEquals
import ua.olex.library.LazyRecord
import ua.olex.library.core.Edit
import ua.olex.library.core.Kind
import ua.olex.library.core.Library
import ua.olex.library.core.Progress
import ua.olex.library.core.ProgressUnit
import ua.olex.library.core.Status
import ua.olex.library.core.memoryDriver

class PlayTest {
    @Test fun aSessionLastsWhileAnyProgramInTheFolderRuns() {
        var t = 0L
        var programs = listOf("C:\\Windows\\explorer.exe")
        val began = mutableListOf<Pair<String, List<String>>>()
        val sessions = mutableListOf<Session>()
        val w = PlayWatcher({ mapOf("steam:1" to "D:\\Games\\Cool", "steam:2" to "D:\\Games\\Cool Two") }, { programs }, { t },
            { k, p -> began += k to p }, { k, s, e -> sessions += Session(k, s, e) })
        w.tick()
        programs = programs + "D:\\Games\\Cool\\bin\\Launcher.exe"
        t = 60_000; w.tick()
        assertEquals(listOf("steam:1" to listOf("D:\\Games\\Cool\\bin\\Launcher.exe")), began)
        // The launcher hands over to the game: still one session. "Cool Two" is not inside "Cool".
        programs = listOf("D:/games/cool/bin/Game.exe", "D:\\Games\\Cool Twoish.exe")
        t = 120_000; w.tick()
        programs = emptyList()
        t = 3_660_000; w.tick()
        assertEquals(setOf("steam:1"), w.running)
        t = 3_664_000; w.tick()
        assertEquals(emptySet(), w.running)
        assertEquals(listOf(Session("steam:1", 60_000, 120_000)), sessions)
        assertEquals(1, sessions.single().minutes)
    }

    @Test fun stopAllEndsRunningSessions() {
        val sessions = mutableListOf<Session>()
        val w = PlayWatcher({ mapOf("pc:x" to "C:\\G") }, { listOf("C:\\G\\g.exe") }, { 1000L }, { _, _ -> }, { k, s, e -> sessions += Session(k, s, e) })
        w.tick()
        w.stopAll()
        assertEquals(1, sessions.size)
    }

    @Test fun playTimeAndFirstStartReachTheRecord() {
        val library = Library(memoryDriver(), "pc")
        val record = LazyRecord { library }
        val game = Installed(Store.GOG, "42", "Cyberpunk 2077", "D:\\G", Launch.Program("D:\\G\\c.exe"))
        val id = library.add(Kind.GAME, "Cyberpunk 2077", Edit.SetProgress(Progress(ProgressUnit.MINUTES, 100)))
        markStarted(record, game)
        assertEquals(Status.ACTIVE, library.item(id)!!.status)
        recordSession(record, game, Session(game.key, 0, 45 * 60_000))
        val item = library.item(id)!!
        assertEquals(145, item.progress!!.amount)
        // Matched by title the first time; now tied by store id.
        reconcile(library, listOf(game), 0) { null }
        assertEquals("42", library.item(id)!!.externalIds["gog"])
    }

    @Test fun reconcileAddsOnceAndTakesTheStoresLargerTime() {
        val library = Library(memoryDriver(), "pc")
        val now = 100L * 24 * 3600_000
        val played = Installed(Store.STEAM, "570", "Dota 2", "D:\\d", Launch.Link("steam://rungameid/570"), minutes = 600, lastPlayed = now - 3600_000)
        val old = Installed(Store.STEAM, "730", "Counter-Strike 2", "D:\\c", Launch.Link("steam://rungameid/730"), minutes = 50, lastPlayed = now - 60L * 24 * 3600_000)
        val never = Installed(Store.EPIC, "Hawk", "Outer Wilds", "D:\\o", Launch.Link("x"))
        assertEquals(3, reconcile(library, listOf(played, old, never), now) { if (it.id == "570") "a".repeat(64) else null })
        val byTitle = library.items().associateBy { it.title }
        assertEquals(Status.ACTIVE, byTitle.getValue("Dota 2").status)
        assertEquals("a".repeat(64), byTitle.getValue("Dota 2").cover)
        assertEquals(Status.WANT, byTitle.getValue("Counter-Strike 2").status)
        assertEquals(Status.WANT, byTitle.getValue("Outer Wilds").status)
        assertEquals(0, reconcile(library, listOf(played.copy(minutes = 500), old.copy(minutes = 80), never), now) { null })
        val again = library.items().associateBy { it.title }
        assertEquals(600, again.getValue("Dota 2").progress!!.amount)
        assertEquals(80, again.getValue("Counter-Strike 2").progress!!.amount)
    }

    @Test fun graphicsApiFromImports() {
        // Batman: Arkham Knight imports d3d9 (debug markers) and a DirectX 11 shader compiler.
        assertEquals(GraphicsApi.DXGI, GraphicsApi.of(listOf("d3d9.dll", "D3DCOMPILER_46.dll")))
        assertEquals(GraphicsApi.D3D9, GraphicsApi.of(listOf("KERNEL32.dll", "d3d9.dll", "d3dx9_43.dll")))
        assertEquals(GraphicsApi.OPENGL, GraphicsApi.of(listOf("OPENGL32.dll")))
        assertEquals(GraphicsApi.VULKAN, GraphicsApi.of(listOf("vulkan-1.dll")))
        assertEquals(GraphicsApi.DXGI, GraphicsApi.of(emptyList()))
        assertEquals(GraphicsApi.D3D9, GraphicsApi.ofDll("d3d9.dll"))
        assertEquals(GraphicsApi.DXGI, GraphicsApi.ofDll("d3d11.dll"))
    }

    @Test fun sameTitleIgnoresMarks() {
        assert(sameTitle("DOOM: The Dark Ages", "Doom The Dark Ages"))
        assert(sameTitle("Batman™: Arkham Knight", "Batman: Arkham Knight"))
        assert(!sameTitle("Hades", "Hades II"))
    }
}
