package ua.olex.library.windows

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.olex.family.Messages
import ua.olex.library.CoverStore
import ua.olex.library.RecordModel
import ua.olex.library.core.Catalogues
import ua.olex.library.core.HttpWeb
import ua.olex.library.core.Item
import ua.olex.library.core.Kind
import ua.olex.library.core.RecordAccess
import ua.olex.library.windows.games.CatalogSource
import ua.olex.library.windows.games.Custom
import ua.olex.library.windows.games.Downloader
import ua.olex.library.windows.games.GamesFile
import ua.olex.library.windows.games.GamesFiles
import ua.olex.library.windows.games.GraphicsApi
import ua.olex.library.windows.games.HttpDownloader
import ua.olex.library.windows.games.Installed
import ua.olex.library.windows.games.Launch
import ua.olex.library.windows.games.Machine
import ua.olex.library.windows.games.Mods
import ua.olex.library.windows.games.OptiRelease
import ua.olex.library.windows.games.OptiScaler
import ua.olex.library.windows.games.Pe
import ua.olex.library.windows.games.PlayWatcher
import ua.olex.library.windows.games.ReShade
import ua.olex.library.windows.games.Release
import ua.olex.library.windows.games.Session
import ua.olex.library.windows.games.SignatureCheck
import ua.olex.library.windows.games.Store
import ua.olex.library.windows.games.Upscaler
import ua.olex.library.windows.games.UpscalerCatalog
import ua.olex.library.windows.games.UpscalerFile
import ua.olex.library.windows.games.UpscalerSwap
import ua.olex.library.windows.games.Versions
import ua.olex.library.windows.games.WindowsRegistry
import ua.olex.library.windows.games.WindowsSignatures
import ua.olex.library.windows.games.antiCheat
import ua.olex.library.windows.games.digest
import ua.olex.library.windows.games.findUpscalers
import ua.olex.library.windows.games.mainExe
import ua.olex.library.windows.games.markStarted
import ua.olex.library.windows.games.matchItem
import ua.olex.library.windows.games.reconcile
import ua.olex.library.windows.games.recordSession
import ua.olex.library.windows.games.runningPrograms
import ua.olex.library.windows.games.sameTitle
import ua.olex.library.windows.games.scanAll
import ua.olex.library.windows.games.start

/**
 * The games on this PC for the Windows pages: scans the stores, starts games and counts time played, and runs the
 * tools. Long work runs on [io] and reports in [work]; results and failures are said through [messages].
 */
/** Wide art is kept this wide: sharp across a banner on a large window. */
private const val HERO_WIDTH = 1920

class WindowsDesk(
    private val folder: File,
    private val record: RecordAccess,
    private val model: RecordModel,
    private val covers: CoverStore,
    private val messages: Messages,
    private val scope: CoroutineScope,
    private val downloader: Downloader = HttpDownloader,
    private val signatures: SignatureCheck = WindowsSignatures,
    private val now: () -> Long = System::currentTimeMillis,
) : DeskModel {
    private val io = Dispatchers.IO
    private val files = GamesFiles(folder)
    private var file by mutableStateOf(files.read())
    private var items by mutableStateOf<List<Item>>(emptyList())
    private val web = HttpWeb()
    private val toolsDir = File(folder, "tools")
    private val swapper = UpscalerSwap(File(toolsDir, "upscalers"), downloader, signatures)
    private val catalogs = CatalogSource(File(toolsDir, "upscalers.json"), { fetchText(UpscalerCatalog.URL) }, now)
    private val watcher = PlayWatcher({ folders() }, ::runningPrograms, now, ::started, ::ended)
    private val toolsCache = mutableStateMapOf<String, GameTools>()
    private val workMap = mutableStateMapOf<String, Work>()

    override var running by mutableStateOf<Set<String>>(emptySet()); private set
    override var scan by mutableStateOf(ScanStatus(scanned = file.scanned, counts = counts(file.installed), problems = file.problems)); private set
    override var catalog by mutableStateOf(catalogs.cached()); private set
    override var reshadeNewest by mutableStateOf<String?>(null); private set
    override var optiNewest by mutableStateOf<OptiRelease?>(null); private set
    override var everyUpscaler by mutableStateOf<List<GameUpscalers>?>(null); private set
    override var cacheBytes by mutableStateOf(0L); private set
    override val work: Map<String, Work> get() = workMap
    override val startSetsPlaying: Boolean get() = file.startSetsPlaying

    private fun all(f: GamesFile = file) = f.installed + f.manual

    override val installed: Map<String, Installed>
        get() = all().mapNotNull { game -> matchItem(items, game)?.let { it.id to game } }.toMap()

    /** Follows the record as the screens see it. */
    fun itemsChanged(list: List<Item>) { items = list }

    private fun counts(list: List<Installed>) = list.groupingBy { it.store }.eachCount()

    private fun folders(): Map<String, String> = all().mapNotNull { g -> g.folder?.let { g.key to it } }.toMap()

    private fun edit(change: (GamesFile) -> GamesFile) { file = files.update(change) }

    /** Starts the background work: the play watcher, the first scan, and the tools' version lists. */
    fun start() {
        scope.launch(io) {
            while (true) {
                runCatching { watcher.tick() }
                val now = watcher.running
                if (now != running) withContext(Dispatchers.Main) { running = now }
                delay(4_000)
            }
        }
        scanNow()
        scope.launch(io) {
            while (true) {
                refreshVersions(force = false)
                delay(6 * 3600_000L)
            }
        }
        scope.launch(io) { cacheBytes = swapper.cacheSize() }
    }

    /** Ends running sessions so their time is kept, when the app quits. */
    fun stop() = runCatching { watcher.stopAll() }

    private fun fetchText(url: String): String = File.createTempFile("library", ".txt").let { tmp ->
        try { downloader.download(url, tmp) { _, _ -> }; tmp.readText() } finally { tmp.delete() }
    }

    private fun refreshVersions(force: Boolean) {
        val before = catalog?.newest(Upscaler.DLSS)?.version
        runCatching { catalogs.get(force) }.onSuccess { fresh ->
            catalog = fresh
            val after = fresh?.newest(Upscaler.DLSS)?.version
            if (before != null && after != null && Versions.compare(after, before) > 0) {
                messages.show("DLSS ${Versions.short(after)} is out. Settings, Upscalers in your games, updates them.")
            }
        }
        runCatching { ReShade.newest(fetchText(ReShade.HOME)) }.onSuccess { reshadeNewest = it }
        runCatching { OptiScaler.parseLatest(fetchText(OptiScaler.LATEST)) }.onSuccess { optiNewest = it }
    }

    private fun job(key: String, text: String, block: suspend ((Work) -> Unit) -> String?) {
        if (workMap.containsKey(key)) return
        workMap[key] = Work(text)
        scope.launch {
            val result = withContext(io) { runCatching { block { w -> workMap[key] = w } } }
            workMap.remove(key)
            result.fold({ it?.let(messages::show) }, { messages.show(it.message ?: "That did not work") })
            if (key != ALL) loadTools(key)
            model.refresh()
        }
    }

    override fun scanNow() {
        if (scan.busy) return
        scan = scan.copy(busy = true)
        scope.launch {
            val result = withContext(io) {
                runCatching {
                    val machine = Machine(WindowsRegistry(), File(System.getenv("ProgramData") ?: "C:\\ProgramData"), File.listRoots().toList(), ::xboxPackages)
                    val (found, problems) = scanAll(machine)
                    val known = record.use { items() }
                    val art = HashMap<String, String>()
                    for (game in found) {
                        val item = matchItem(known, game)
                        if (item?.cover != null) continue
                        coverFor(game)?.let { art[game.key] = it }
                    }
                    val added = record.use { reconcile(this, found + file.manual, now()) { art[it.key] } }
                    // Wide art, once per game, kept wider than a cover.
                    val heroes = found.filter { it.key !in file.heroes && it.hero != null }.mapNotNull { g ->
                        picture(g.hero!!)?.let { bytes -> runCatching { covers.put(bytes, HERO_WIDTH) }.getOrNull()?.let { g.key to it } }
                    }.toMap()
                    edit { it.copy(installed = found, scanned = now(), problems = problems, heroes = it.heroes + heroes) }
                    Triple(found, problems, added)
                }
            }
            result.onSuccess { (found, problems, added) ->
                scan = ScanStatus(false, now(), counts(found + file.manual), problems)
                if (added > 0) messages.show(if (added == 1) "1 new game found" else "$added new games found")
            }.onFailure {
                scan = scan.copy(busy = false)
                messages.show(it.message ?: "The stores could not be read")
            }
            model.refresh()
        }
    }

    /** The cover for a game: the store's own art, else Steam's for the same title. Null when none can be had. */
    private suspend fun picture(at: String): ByteArray? = runCatching {
        if (at.startsWith("https://")) web.bytes(at) else File(at).takeIf { it.isFile }?.readBytes()
    }.getOrNull()

    private suspend fun coverFor(game: Installed): String? {
        val bytes = game.art?.let { picture(it) } ?: runCatching {
            Catalogues.forKind(Kind.GAME, web)?.search(game.title)?.firstOrNull { sameTitle(it.title, game.title) }?.coverUrl?.let { web.bytes(it) }
        }.getOrNull() ?: return null
        return runCatching { covers.put(bytes) }.getOrNull()
    }

    /** Microsoft Store package names to family names, for starting Xbox games. */
    private fun xboxPackages(): Map<String, String> = runCatching {
        val text = ua.olex.library.windows.games.windowsPowerShell("Get-AppxPackage | ForEach-Object { \$_.Name + '|' + \$_.PackageFamilyName }")
        text.lineSequence().mapNotNull { l -> l.trim().split('|').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    }.getOrDefault(emptyMap())

    private fun started(key: String, programs: List<String>) {
        val game = all().firstOrNull { it.key == key } ?: return
        // The game's own program: not a launcher or helper, the biggest of the rest.
        programs.map(::File).filter { it.isFile && !ua.olex.library.windows.games.NOT_THE_GAME.containsMatchIn(it.name) && !it.name.contains("launcher", true) }
            .maxByOrNull { it.length() }?.let { exe ->
                if (file.custom[key]?.seenExe != exe.path) edit { it.copy(custom = it.custom + (key to (it.custom[key] ?: Custom()).copy(seenExe = exe.path))) }
            }
        if (file.startSetsPlaying) runCatching { markStarted(record, game) }
        model.refresh()
    }

    private fun ended(key: String, start: Long, end: Long) {
        val game = all().firstOrNull { it.key == key } ?: return
        val session = Session(key, start, end)
        edit { it.copy(sessions = it.sessions + session) }
        runCatching { recordSession(record, game, session) }
        model.refresh()
    }

    override fun hero(key: String): String? = file.heroes[key]

    override fun sessions(key: String): List<Session> = file.sessions.filter { it.key == key }
    override fun lastPlayed(key: String): Long? =
        listOfNotNull(file.sessions.lastOrNull { it.key == key }?.end, all().firstOrNull { it.key == key }?.lastPlayed).maxOrNull()

    override fun play(game: Installed) {
        val launch = file.custom[game.key]?.launch ?: game.launch
        runCatching { start(launch) }.onFailure { messages.show("${game.title} could not be started: ${it.message}") }
            .onSuccess { messages.show("Starting ${game.title}") }
    }

    override fun setStartSetsPlaying(on: Boolean) = edit { it.copy(startSetsPlaying = on) }

    override fun openFolder(path: String) { runCatching { ProcessBuilder("explorer.exe", path).start() } }

    override fun openPage(game: Installed) { game.page?.let { runCatching { start(Launch.Link(it)) } } }

    override fun installFromStore(store: Store, id: String) {
        val link = when (store) {
            Store.STEAM -> "steam://install/$id"
            Store.EPIC -> "com.epicgames.launcher://apps/$id?action=install"
            Store.UBISOFT -> "uplay://install/$id"
            Store.GOG -> "goggalaxy://openGameView/$id"
            else -> null
        } ?: return
        runCatching { start(Launch.Link(link)) }
    }

    override fun uninstall(game: Installed) {
        val launch = game.uninstall
        if (launch != null) runCatching { start(launch) } else if (game.store == Store.MANUAL) {
            edit { it.copy(manual = it.manual.filter { m -> m.key != game.key }) }
            messages.show("${game.title} is no longer started from this PC")
        }
    }

    private fun pick(title: String, extensions: List<String>): File? {
        var chosen: File? = null
        SwingUtilities.invokeAndWait {
            val d = FileDialog(null as Frame?, title, FileDialog.LOAD)
            d.setFilenameFilter { _, name -> extensions.any { name.endsWith(".$it", true) } }
            d.file = extensions.joinToString(";") { "*.$it" }
            d.isVisible = true
            chosen = d.file?.let { File(d.directory, it) }
        }
        return chosen
    }

    private fun pickFolder(title: String): File? {
        var chosen: File? = null
        SwingUtilities.invokeAndWait {
            val c = JFileChooser().apply { dialogTitle = title; fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
            if (c.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chosen = c.selectedFile
        }
        return chosen
    }

    override fun addByHand(itemId: String?) {
        scope.launch(io) {
            val exe = pick("Pick the game's program", listOf("exe", "lnk", "bat", "url")) ?: return@launch
            val title = itemId?.let { id -> items.firstOrNull { it.id == id }?.title } ?: exe.nameWithoutExtension
            val id = itemId ?: java.util.UUID.randomUUID().toString()
            val game = Installed(Store.MANUAL, id, title, exe.parent, Launch.Program(exe.path))
            edit { it.copy(manual = it.manual.filter { m -> m.key != game.key } + game) }
            if (itemId != null) record.use { edit(itemId, ua.olex.library.core.Edit.ExternalId(Store.MANUAL.key, id)) }
            else record.use { reconcile(this, listOf(game), now()) { null } }
            withContext(Dispatchers.Main) { messages.show("$title added"); model.refresh() }
        }
    }

    override fun pickExe(game: Installed) {
        scope.launch(io) {
            val exe = pick("Pick ${game.title}'s program", listOf("exe")) ?: return@launch
            edit { it.copy(custom = it.custom + (game.key to (it.custom[game.key] ?: Custom()).copy(exe = exe.path))) }
            withContext(Dispatchers.Main) { loadTools(game.key) }
        }
    }

    override fun tools(key: String): GameTools? = toolsCache[key]

    override fun loadTools(key: String) {
        val game = all().firstOrNull { it.key == key } ?: return
        scope.launch {
            val tools = withContext(io) { runCatching { readTools(game) }.getOrNull() } ?: return@launch
            toolsCache[key] = tools
        }
    }

    private fun readTools(game: Installed): GameTools {
        val dir = game.folder?.let(::File)?.takeIf { it.isDirectory }
        val chosen = file.custom[game.key]?.exe?.let(::File)?.takeIf { it.isFile }
        val exe = chosen ?: file.custom[game.key]?.seenExe?.let(::File)?.takeIf { it.isFile } ?: (game.launch as? Launch.Program)?.exe?.let(::File)?.takeIf { it.isFile && it.extension.equals("exe", true) && dir != null && it.path.startsWith(dir.path, true) }
            ?: dir?.let(::mainExe)
        val pe = exe?.let(Pe::read)
        val exeDir = exe?.parentFile
        val reshade = exeDir?.let(ReShade::state)
        val mods = dir?.let { Mods(modsHome(game), it) }
        val list = mods?.list.orEmpty()
        return GameTools(
            folder = dir, exe = exe, exeGuessed = chosen == null, api = reshade?.let { GraphicsApi.ofDll(it.dll.name) } ?: pe?.let(GraphicsApi::of), is64 = pe?.is64 ?: true,
            upscalers = dir?.let(::findUpscalers).orEmpty(),
            reshade = reshade, opti = exeDir?.let(OptiScaler::state), optiProxy = exeDir?.let(OptiScaler::freeProxy),
            mods = list, modFiles = list.associate { it.id to mods!!.files(it).size }, conflicts = mods?.conflicts().orEmpty(),
            antiCheat = dir?.let(::antiCheat),
        )
    }

    private fun modsHome(game: Installed) = File(folder, "mods\\${game.key.replace(':', '_').replace(Regex("[^A-Za-z0-9_.-]"), "_")}")
    override fun modsFolder(game: Installed): File = modsHome(game)

    override fun gameFolders(game: Installed): List<String> {
        val dir = game.folder?.let(::File)?.takeIf { it.isDirectory } ?: return emptyList()
        return listOf("") + dir.walkTopDown().maxDepth(3).filter { it.isDirectory && it != dir && !it.name.startsWith(".") }
            .map { it.relativeTo(dir).path }.sorted().take(300).toList()
    }

    private fun progress(text: String, report: (Work) -> Unit): (Long, Long?) -> Unit = { done, total ->
        report(Work(text, total?.let { (done.toFloat() / it).coerceIn(0f, 1f) }))
    }

    override fun swap(game: Installed, file: UpscalerFile, release: Release) = job(game.key, "Getting ${file.kind.short} ${release.shown}") { report ->
        if (game.key in watcher.running) error("Close ${game.title} first")
        val dll = swapper.get(file.kind, release, progress("Downloading ${file.kind.short} ${release.shown}", report))
        report(Work("Checking and putting it in place"))
        swapper.install(dll, file.file)
        cacheBytes = swapper.cacheSize()
        "${file.kind.label} is now ${release.shown}"
    }

    override fun restore(game: Installed, file: UpscalerFile) = job(game.key, "Putting the game's own back") {
        swapper.restore(file.file)
        "${game.title} has its own ${file.kind.short} again"
    }

    override fun readEveryUpscaler() {
        if (workMap.containsKey(ALL)) return
        everyUpscaler = null
        scope.launch {
            workMap[ALL] = Work("Looking through your games")
            val list = withContext(io) {
                all().filter { it.folder != null }.map { g ->
                    val dir = File(g.folder!!)
                    GameUpscalers(g.key, matchItem(items, g)?.id, g.title, findUpscalers(dir), antiCheat(dir))
                }.filter { it.files.isNotEmpty() }.sortedBy { it.title.lowercase() }
            }
            workMap.remove(ALL)
            everyUpscaler = list
        }
    }

    override fun updateEverything(kinds: Set<Upscaler>) {
        val list = everyUpscaler ?: return
        val cat = catalog ?: run { messages.show("The version list is not here yet"); return }
        job(ALL, "Updating") { report ->
            var done = 0
            val skipped = mutableListOf<String>()
            for (g in list) {
                if (g.antiCheat != null) { skipped += g.title; continue }
                if (g.key in watcher.running) { skipped += g.title; continue }
                for (f in g.files.filter { it.kind in kinds }) {
                    val newest = cat.newest(f.kind) ?: continue
                    if (f.version != null && Versions.compare(f.version, newest.version) >= 0) continue
                    report(Work("${g.title}: ${f.kind.short} ${newest.shown}"))
                    val dll = swapper.get(f.kind, newest, progress("${g.title}: downloading ${f.kind.short}", report))
                    runCatching { swapper.install(dll, f.file) }.onSuccess { done++ }.onFailure { skipped += g.title }
                }
            }
            cacheBytes = swapper.cacheSize()
            withContext(Dispatchers.Main) { readEveryUpscaler() }
            buildString {
                append(if (done == 0) "Everything was up to date" else "$done files updated")
                if (skipped.isNotEmpty()) append(". Left as they were: ${skipped.distinct().joinToString(", ")} (anti-cheat, running or in use)")
            }
        }
    }

    override fun clearCache() {
        scope.launch(io) { swapper.clearCache(); File(toolsDir, "reshade").deleteRecursively(); File(toolsDir, "optiscaler").deleteRecursively(); cacheBytes = swapper.cacheSize() }
    }

    override fun reshadeInstall(game: Installed, api: GraphicsApi, shaders: Boolean) = job(game.key, "Getting ReShade") { report ->
        val tools = readTools(game)
        val exe = tools.exe ?: error("Library could not find ${game.title}'s program. Pick it on the game's page.")
        if (game.key in watcher.running) error("Close ${game.title} first")
        val version = reshadeNewest ?: ReShade.newest(fetchText(ReShade.HOME)) ?: error("reshade.me did not say which version is newest")
        val dir = File(toolsDir, "reshade")
        val setup = File(dir, "ReShade_Setup_$version.exe")
        if (!setup.isFile) downloader.download(ReShade.setupUrl(version), setup, progress("Downloading ReShade $version", report))
        val dll = File(dir, "$version\\" + if (tools.is64) "ReShade64.dll" else "ReShade32.dll")
        if (!dll.isFile) ReShade.extract(setup, tools.is64, dll)
        val zip = if (shaders) File(dir, "shaders.zip").also { z ->
            if (!z.isFile || now() - z.lastModified() > 7 * 24 * 3600_000L) downloader.download(ReShade.SHADERS, z, progress("Downloading the standard shaders", report))
        } else null
        ReShade.install(exe.parentFile, api, dll, zip)
        "ReShade $version is in ${game.title}. Press Home in the game to open it."
    }

    override fun reshadeRemove(game: Installed) = job(game.key, "Removing ReShade") {
        val exe = readTools(game).exe ?: error("No program found")
        ReShade.remove(exe.parentFile)
        "ReShade is out of ${game.title}"
    }

    override fun optiInstall(game: Installed, proxy: String) = job(game.key, "Getting OptiScaler") { report ->
        val exe = readTools(game).exe ?: error("Library could not find ${game.title}'s program. Pick it on the game's page.")
        if (game.key in watcher.running) error("Close ${game.title} first")
        val release = optiNewest ?: OptiScaler.parseLatest(fetchText(OptiScaler.LATEST)) ?: error("GitHub did not list an OptiScaler release")
        val archive = File(toolsDir, "optiscaler\\${release.url.substringAfterLast('/')}")
        if (!archive.isFile) {
            downloader.download(release.url, archive, progress("Downloading OptiScaler ${release.version}", report))
            release.sha256?.let { want -> if (!archive.digest("SHA-256").equals(want, true)) { archive.delete(); error("The OptiScaler download is damaged") } }
        }
        report(Work("Putting OptiScaler in place"))
        OptiScaler.install(exe.parentFile, archive, release.version, proxy)
        "OptiScaler ${release.version} is in ${game.title}. Press Insert in the game for its menu."
    }

    override fun optiRemove(game: Installed) = job(game.key, "Removing OptiScaler") {
        val exe = readTools(game).exe ?: error("No program found")
        OptiScaler.remove(exe.parentFile)
        "OptiScaler is out of ${game.title}"
    }

    private fun mods(game: Installed): Mods = Mods(modsHome(game), File(game.folder ?: error("${game.title} has no folder on this PC")))

    override fun addMod(game: Installed, fromFolder: Boolean) {
        scope.launch(io) {
            val source = (if (fromFolder) pickFolder("Pick the mod's folder") else pick("Pick the mod's archive", listOf("zip", "7z", "rar"))) ?: return@launch
            withContext(Dispatchers.Main) {
                job(game.key, "Adding ${source.nameWithoutExtension}") { mods(game).add(source).let { "${it.name} added. Turn it on when you want it." } }
            }
        }
    }

    override fun setModOn(game: Installed, id: String, on: Boolean) = job(game.key, if (on) "Turning the mod on" else "Turning the mod off") {
        if (game.key in watcher.running) error("Close ${game.title} first")
        mods(game).setOn(id, on); null
    }

    override fun moveMod(game: Installed, id: String, by: Int) = job(game.key, "Changing the order") {
        if (game.key in watcher.running) error("Close ${game.title} first")
        mods(game).move(id, by); null
    }

    override fun setModTarget(game: Installed, id: String, target: String) = job(game.key, "Moving the mod") {
        if (game.key in watcher.running) error("Close ${game.title} first")
        mods(game).setTarget(id, target); null
    }

    override fun removeMod(game: Installed, id: String) = job(game.key, "Removing the mod") {
        if (game.key in watcher.running) error("Close ${game.title} first")
        mods(game).remove(id); "Mod removed"
    }
}
