package ua.olex.library.windows

import java.io.File
import ua.olex.library.windows.games.GraphicsApi
import ua.olex.library.windows.games.Installed
import ua.olex.library.windows.games.Mod
import ua.olex.library.windows.games.OptiRelease
import ua.olex.library.windows.games.OptiState
import ua.olex.library.windows.games.ReShadeState
import ua.olex.library.windows.games.Release
import ua.olex.library.windows.games.Session
import ua.olex.library.windows.games.Store
import ua.olex.library.windows.games.Upscaler
import ua.olex.library.windows.games.UpscalerCatalog
import ua.olex.library.windows.games.UpscalerFile

/** A game's tools as they are on disk now. */
data class GameTools(
    val folder: File?,
    /** The game's program, and whether Library guessed it (the owner can pick another). */
    val exe: File?,
    val exeGuessed: Boolean,
    val api: GraphicsApi?,
    val is64: Boolean,
    val upscalers: List<UpscalerFile>,
    val reshade: ReShadeState?,
    val opti: OptiState?,
    /** The loader name OptiScaler would take now. */
    val optiProxy: String?,
    val mods: List<Mod>,
    val modFiles: Map<String, Int>,
    val conflicts: Map<String, List<String>>,
    val antiCheat: String?,
)

/** Something long running for one game (or for all, under [ALL]): what it is doing and how far, when known. */
data class Work(val text: String, val fraction: Float? = null)

const val ALL = "*"

/** The last scan of the stores. */
data class ScanStatus(val busy: Boolean = false, val scanned: Long? = null, val counts: Map<Store, Int> = emptyMap(), val problems: Map<String, String> = emptyMap())

/** One installed game's upscalers, for the page that updates them across every game. */
data class GameUpscalers(val key: String, val itemId: String?, val title: String, val files: List<UpscalerFile>, val antiCheat: String?)

/** What the Windows pages show and do. The app's [WindowsDesk] reads the PC; the gallery uses fixed samples. */
interface DeskModel {
    /** Installed games by the record item they belong to. */
    val installed: Map<String, Installed>
    /** The cover store's hash of a game's wide art, when there is some. */
    fun hero(key: String): String?
    val running: Set<String>
    val scan: ScanStatus
    val catalog: UpscalerCatalog?
    val reshadeNewest: String?
    val optiNewest: OptiRelease?
    val work: Map<String, Work>
    val startSetsPlaying: Boolean
    /** Upscalers across every installed game, once read (null while reading or before). */
    val everyUpscaler: List<GameUpscalers>?
    val cacheBytes: Long

    fun sessions(key: String): List<Session>
    fun lastPlayed(key: String): Long?
    fun tools(key: String): GameTools?
    fun loadTools(key: String)

    fun play(game: Installed)
    fun scanNow()
    fun addByHand(itemId: String?)
    fun setStartSetsPlaying(on: Boolean)
    fun openFolder(path: String)
    fun openPage(game: Installed)
    fun installFromStore(store: Store, id: String)
    fun uninstall(game: Installed)
    fun pickExe(game: Installed)

    fun swap(game: Installed, file: UpscalerFile, release: Release)
    fun restore(game: Installed, file: UpscalerFile)
    fun readEveryUpscaler()
    fun updateEverything(kinds: Set<Upscaler>)
    fun clearCache()

    fun reshadeInstall(game: Installed, api: GraphicsApi, shaders: Boolean)
    fun reshadeRemove(game: Installed)
    fun optiInstall(game: Installed, proxy: String)
    fun optiRemove(game: Installed)

    fun addMod(game: Installed, fromFolder: Boolean)
    fun setModOn(game: Installed, id: String, on: Boolean)
    fun moveMod(game: Installed, id: String, by: Int)
    fun setModTarget(game: Installed, id: String, target: String)
    fun removeMod(game: Installed, id: String)
    fun modsFolder(game: Installed): File
    fun gameFolders(game: Installed): List<String>
}
