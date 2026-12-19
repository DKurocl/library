package ua.olex.library.windows

import java.io.File
import ua.olex.family.Load
import ua.olex.library.CoverStore
import ua.olex.library.RecordModel
import ua.olex.library.core.Edit
import ua.olex.library.core.Kind
import ua.olex.library.core.Library
import ua.olex.library.core.Progress
import ua.olex.library.core.ProgressUnit
import ua.olex.library.core.Status
import ua.olex.library.fakeCover
import ua.olex.library.windows.games.GraphicsApi
import ua.olex.library.windows.games.Installed
import ua.olex.library.windows.games.Launch
import ua.olex.library.windows.games.Mod
import ua.olex.library.windows.games.OptiRelease
import ua.olex.library.windows.games.OptiState
import ua.olex.library.windows.games.Release
import ua.olex.library.windows.games.ReShadeState
import ua.olex.library.windows.games.Session
import ua.olex.library.windows.games.Store
import ua.olex.library.windows.games.Upscaler
import ua.olex.library.windows.games.UpscalerCatalog
import ua.olex.library.windows.games.UpscalerFile

/** The gallery's clock: 17 December 2026, noon UTC. */
const val GALLERY_NOW = 1_797_508_800_000L

/** Games for the Windows gallery, beside the shared sample record. */
fun Library.sampleGames(covers: CoverStore?) {
    fun art(title: String, top: Long, bottom: Long) = if (covers == null) emptyArray() else arrayOf(Edit.Cover(covers.put(fakeCover(title, top.toInt(), bottom.toInt()))))
    add(Kind.GAME, "Cyberpunk 2077", Edit.Creator("CD PROJEKT RED"), Edit.Year(2020), Edit.SetStatus(Status.ACTIVE), Edit.ExternalId("gog", "1423049311"),
        Edit.SetProgress(Progress(ProgressUnit.MINUTES, 6200)), *art("Cyberpunk 2077", 0xFFFCEE0A, 0xFF1A1A2E))
    add(Kind.GAME, "Dota 2", Edit.Creator("Valve"), Edit.Year(2013), Edit.SetStatus(Status.ACTIVE), Edit.ExternalId("steam", "570"),
        Edit.SetProgress(Progress(ProgressUnit.MINUTES, 68584)), *art("Dota 2", 0xFFB22222, 0xFF101010))
    add(Kind.GAME, "Hades II", Edit.Creator("Supergiant Games"), Edit.Year(2025), Edit.ExternalId("steam", "1145350"), *art("Hades II", 0xFF7A3E9D, 0xFF1C0F2B))
}

private fun release(v: String, label: String = "") = Release(v, "0".repeat(32), null, "https://example.test/$v.zip", label = label)

/** Fixed answers for every Windows page: three games on this PC, one running, tools found in Cyberpunk. */
/** Made-up wide art: a sunset gradient with a skyline of blocks, 1920 x 620 like Steam's library hero. */
fun fakeHero(): ByteArray {
    val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(1920, 620)
    val canvas = surface.canvas
    val paint = org.jetbrains.skia.Paint()
    for (y in 0 until 620) {
        val t = y / 619f
        fun mix(a: Int, b: Int) = (a * (1 - t) + b * t).toInt()
        paint.color = (0xFF shl 24) or (mix(0xFF, 0x2A) shl 16) or (mix(0x3D, 0x10) shl 8) or mix(0x7F, 0x4A)
        canvas.drawRect(org.jetbrains.skia.Rect.makeXYWH(0f, y.toFloat(), 1920f, 1f), paint)
    }
    canvas.drawCircle(1400f, 260f, 150f, org.jetbrains.skia.Paint().apply { color = 0x66FFE14D; isAntiAlias = true })
    val block = org.jetbrains.skia.Paint().apply { color = 0xFF120A1F.toInt() }
    var x = 0f
    var i = 0
    while (x < 1920f) {
        val w = 60f + (i * 37 % 90)
        val h = 140f + (i * 53 % 260)
        canvas.drawRect(org.jetbrains.skia.Rect.makeXYWH(x, 620f - h, w - 8f, h), block)
        x += w; i++
    }
    return surface.makeImageSnapshot().encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 90)!!.bytes
}

class SampleDesk(private val model: RecordModel, private val heroes: Map<String, String> = emptyMap()) : DeskModel {
    override fun hero(key: String): String? = heroes[key]
    private val games = mapOf(
        "Cyberpunk 2077" to Installed(Store.GOG, "1423049311", "Cyberpunk 2077", "D:\\GOG Games\\Cyberpunk 2077",
            Launch.Program("D:\\GOG Games\\Cyberpunk 2077\\bin\\x64\\Cyberpunk2077.exe"), page = "https://www.gog.com/game/cyberpunk_2077"),
        "Dota 2" to Installed(Store.STEAM, "570", "Dota 2", "D:\\Steam\\steamapps\\common\\dota 2 beta", Launch.Link("steam://rungameid/570"),
            minutes = 68584, uninstall = Launch.Link("steam://uninstall/570"), page = "https://store.steampowered.com/app/570"),
        "Outer Wilds" to Installed(Store.EPIC, "Hawk", "Outer Wilds", "D:\\Epic\\OuterWilds", Launch.Link("com.epicgames.launcher://apps/x%3Ay%3AHawk?action=launch")),
    )
    private val cyber = "D:\\GOG Games\\Cyberpunk 2077\\bin\\x64"

    override val installed: Map<String, Installed>
        get() = (model.items as? Load.Ready)?.value.orEmpty().mapNotNull { item -> games[item.title]?.let { item.id to it } }.toMap()
    override val running: Set<String> = setOf("steam:570")
    override val scan = ScanStatus(false, GALLERY_NOW - 25 * 60_000, mapOf(Store.STEAM to 41, Store.EPIC to 12, Store.GOG to 6, Store.RIOT to 1))
    override val catalog = UpscalerCatalog(mapOf(
        Upscaler.DLSS to listOf(release("310.9.16.0"), release("310.9.1.0"), release("310.4.0.0"), release("3.8.10.0"), release("3.7.20.0"), release("3.5.10.0"), release("2.5.1.0")),
        Upscaler.DLSS_FG to listOf(release("310.9.16.0"), release("3.8.1.0")),
        Upscaler.DLSS_RR to listOf(release("310.9.16.0"), release("3.7.20.0")),
        Upscaler.FSR_DX12 to listOf(release("1.0.2.38022", "3.1.2")),
        Upscaler.XESS to listOf(release("2.0.2.68")),
    ), GALLERY_NOW)
    override val reshadeNewest = "6.9.0"
    override val optiNewest = OptiRelease("0.9.5", "https://example.test/o.7z", 70_418_897, null, "https://github.com/optiscaler/OptiScaler")
    override val work: Map<String, Work> = emptyMap()
    override val startSetsPlaying = true
    override val everyUpscaler = listOf(
        GameUpscalers("gog:1423049311", null, "Cyberpunk 2077", files(), null),
        GameUpscalers("steam:1", null, "Elden Ring", listOf(UpscalerFile(Upscaler.FSR_DX12, File("x"), "1.0.0.36208", null)), "Easy Anti-Cheat"),
        GameUpscalers("steam:2", null, "Hogwarts Legacy", listOf(UpscalerFile(Upscaler.DLSS, File("y"), "3.1.13.0", null), UpscalerFile(Upscaler.XESS, File("z"), "1.1.0.0", null)), null),
    )
    override val cacheBytes = 154L * 1024 * 1024

    private fun files() = listOf(
        UpscalerFile(Upscaler.DLSS, File("$cyber\\nvngx_dlss.dll"), "3.7.20.0", File("$cyber\\nvngx_dlss.dll.library-original")),
        UpscalerFile(Upscaler.DLSS_FG, File("$cyber\\nvngx_dlssg.dll"), "3.8.1.0", null),
        UpscalerFile(Upscaler.DLSS_RR, File("$cyber\\nvngx_dlssd.dll"), "310.9.16.0", null),
        UpscalerFile(Upscaler.FSR_DX12, File("$cyber\\amd_fidelityfx_dx12.dll"), "1.0.2.38022", null),
    )

    override fun sessions(key: String) = if (key != "gog:1423049311") emptyList() else listOf(
        Session(key, GALLERY_NOW - 3 * 86_400_000L, GALLERY_NOW - 3 * 86_400_000L + 95 * 60_000),
        Session(key, GALLERY_NOW - 26 * 3600_000L, GALLERY_NOW - 26 * 3600_000L + 140 * 60_000),
        Session(key, GALLERY_NOW - 5 * 3600_000L, GALLERY_NOW - 5 * 3600_000L + 48 * 60_000),
    )
    override fun lastPlayed(key: String): Long? = sessions(key).lastOrNull()?.end ?: if (key == "steam:570") GALLERY_NOW - 10 * 60_000 else null

    override fun tools(key: String): GameTools? = when (key) {
        "gog:1423049311" -> GameTools(
            File("D:\\GOG Games\\Cyberpunk 2077"), File("$cyber\\Cyberpunk2077.exe"), true, GraphicsApi.DXGI, true, files(),
            ReShadeState(File("$cyber\\dxgi.dll"), "6.8.1.0", ours = true), null, "winmm.dll",
            listOf(Mod("a1", "Cyber Engine Tweaks", on = true), Mod("b2", "HD Reworked Project", on = true, target = "archive\\pc\\mod"), Mod("c3", "Better Vehicle Handling")),
            mapOf("a1" to 214, "b2" to 1830, "c3" to 3), mapOf("archive\\pc\\mod\\basegame_vehicles.archive" to listOf("HD Reworked Project", "Better Vehicle Handling")), null,
        )
        "steam:570" -> GameTools(File("D:\\Steam\\steamapps\\common\\dota 2 beta"), File("D:\\Steam\\steamapps\\common\\dota 2 beta\\game\\bin\\win64\\dota2.exe"), true,
            GraphicsApi.DXGI, true, emptyList(), null, null, "dxgi.dll", emptyList(), emptyMap(), emptyMap(), null)
        else -> GameTools(File("D:\\Epic\\OuterWilds"), File("D:\\Epic\\OuterWilds\\OuterWilds.exe"), true, GraphicsApi.DXGI, true, emptyList(), null,
            OptiState("winmm.dll", "0.9.4"), null, emptyList(), emptyMap(), emptyMap(), "Easy Anti-Cheat")
    }

    override fun loadTools(key: String) {}
    override fun play(game: Installed) {}
    override fun scanNow() {}
    override fun addByHand(itemId: String?) {}
    override fun setStartSetsPlaying(on: Boolean) {}
    override fun openFolder(path: String) {}
    override fun openPage(game: Installed) {}
    override fun installFromStore(store: Store, id: String) {}
    override fun uninstall(game: Installed) {}
    override fun pickExe(game: Installed) {}
    override fun swap(game: Installed, file: UpscalerFile, release: Release) {}
    override fun restore(game: Installed, file: UpscalerFile) {}
    override fun readEveryUpscaler() {}
    override fun updateEverything(kinds: Set<Upscaler>) {}
    override fun clearCache() {}
    override fun reshadeInstall(game: Installed, api: GraphicsApi, shaders: Boolean) {}
    override fun reshadeRemove(game: Installed) {}
    override fun optiInstall(game: Installed, proxy: String) {}
    override fun optiRemove(game: Installed) {}
    override fun addMod(game: Installed, fromFolder: Boolean) {}
    override fun setModOn(game: Installed, id: String, on: Boolean) {}
    override fun moveMod(game: Installed, id: String, by: Int) {}
    override fun setModTarget(game: Installed, id: String, target: String) {}
    override fun removeMod(game: Installed, id: String) {}
    override fun modsFolder(game: Installed) = File("C:\\Users\\Olex\\AppData\\Roaming\\Library\\mods\\gog_1423049311")
    override fun gameFolders(game: Installed) = listOf("", "archive", "archive\\pc", "archive\\pc\\mod", "bin", "bin\\x64", "r6")
}
