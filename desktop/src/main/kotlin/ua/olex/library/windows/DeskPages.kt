package ua.olex.library.windows

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import ua.olex.family.BannerHeader
import ua.olex.family.ShelfTitle
import ua.olex.family.Tile
import ua.olex.family.TileGrid
import ua.olex.library.cover
import ua.olex.library.core.ProgressUnit
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.io.File
import ua.olex.family.ButtonKind
import ua.olex.family.ChoicePage
import ua.olex.family.EmptyState
import ua.olex.family.EntryIcon
import ua.olex.family.FamilyButton
import ua.olex.family.FamilyDialog
import ua.olex.family.FamilyGroup
import ua.olex.family.FamilyRow
import ua.olex.family.FlatProgress
import ua.olex.family.Glyph
import ua.olex.family.HeroCard
import ua.olex.family.MainSwitchBar
import ua.olex.family.PageScaffold
import ua.olex.family.PixelSwitch
import ua.olex.family.RowPlace
import ua.olex.family.SwitchRow
import ua.olex.library.GameDesk
import ua.olex.library.ago
import ua.olex.library.core.Item
import ua.olex.library.core.statusLabel
import ua.olex.library.windows.games.GraphicsApi
import ua.olex.library.windows.games.Installed
import ua.olex.library.windows.games.OptiScaler
import ua.olex.library.windows.games.Store
import ua.olex.library.windows.games.Upscaler
import ua.olex.library.windows.games.UpscalerFile
import ua.olex.library.windows.games.Versions

private typealias Line = @Composable (RowPlace) -> Unit

/** A few words for a byte count. */
internal fun bytesText(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> "${b shr 20} MB"
    b > 0 -> "${maxOf(1, b shr 10)} KB"
    else -> "Nothing kept"
}

/** "1 file", "3 files". */
internal fun count(n: Int, one: String, many: String = one + "s") = if (n == 1) "1 $one" else "$n $many"

/** Minutes as the pages say them. */
internal fun playedText(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 || minutes >= 6000 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

@Composable
private fun Lead(glyph: Glyph) = EntryIcon(glyph)

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** The Windows pages: games on this PC, Play, and each game's tools, over [model]. [now] is the clock for "2 h ago". */
class Desk(private val model: DeskModel, private val now: () -> Long = System::currentTimeMillis) : GameDesk {

    override val filterLabel = "On this PC"
    override fun passes(item: Item): Boolean = item.id in model.installed

    override fun line(item: Item): String? {
        val game = model.installed[item.id] ?: return null
        return if (game.key in model.running) "Running now" else "${item.statusLabel} · ${game.store.label}"
    }

    // Pages under a game: "upscalers", "upscalers/<n>", "reshade", "reshade/api", "optiscaler", "optiscaler/proxy",
    // "mods", "mods/<id>", "mods/<id>/target", "sessions".
    override fun ownsItemPage(rest: String): Boolean =
        rest.substringBefore('/') in setOf("upscalers", "reshade", "optiscaler", "mods", "sessions")

    override fun ownsPage(route: String): Boolean = route == "games/upscalers" || route == "games/stores"

    /** A small grey label over a value, as a launcher lists a game's facts beside Play. */
    @Composable
    private fun Fact(label: String, value: String) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }

    /**
     * The body under the banner: [main] (tools, this PC) and [side] (the record's groups) side by side on a wide window, as a
     * launcher keeps a game's details in a column on the right; one under the other when narrow.
     */
    @Composable
    private fun Columns(main: @Composable () -> Unit, side: @Composable () -> Unit) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth
            if (width >= 960.dp) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { main() }
                Column(Modifier.width((width * .34f).coerceIn(340.dp, 460.dp)), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShelfTitle("In your record")
                    side()
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { main(); side() }
        }
    }

    /** The main button and the facts beside it; they wrap under it in a narrow pane. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun PlayBar(button: @Composable () -> Unit, facts: List<Pair<String, String>>) {
        FlowRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            button()
            facts.forEach { (label, value) -> Fact(label, value) }
        }
    }

    @Composable
    override fun GameSection(item: Item, open: (String) -> Unit, record: @Composable () -> Unit) {
        val game = model.installed[item.id]
        val art = cover(item.cover)
        val backdrop = cover(game?.let { model.hero(it.key) })
        BannerHeader(backdrop.image, art.image, item.title, listOfNotNull(item.creator, item.year?.toString()),
            Modifier.testTag("banner"), pending = art.pending)
        val minutes = item.progress?.takeIf { it.unit == ProgressUnit.MINUTES }?.amount
        val played = minutes?.takeIf { it > 0 }?.let(::playedText) ?: "None yet"
        if (game == null) {
            val steam = item.externalIds[Store.STEAM.key]
            PlayBar({
                if (steam != null) FamilyButton("Install from Steam", { model.installFromStore(Store.STEAM, steam) }, Modifier.widthIn(min = 176.dp),
                    kind = ButtonKind.PRIMARY, glyph = Glyph.DOWNLOAD)
                else FamilyButton("Start it from this PC", { model.addByHand(item.id) }, Modifier.widthIn(min = 176.dp),
                    kind = ButtonKind.PRIMARY, glyph = Glyph.FOLDER_OPEN)
            }, listOf("Time played" to played, "On this PC" to "Not installed"))
            Columns({
                if (steam != null) FamilyGroup(null, listOf<Line>(
                    { p -> FamilyRow(p, "Start it from this PC", "Pick the game's program", leading = { Lead(Glyph.FOLDER_OPEN) }) { model.addByHand(item.id) } },
                ))
            }, record)
            return
        }
        LaunchedEffect(game.key) { model.loadTools(game.key) }
        val playing = game.key in model.running
        val last = model.lastPlayed(game.key)
        PlayBar({
            FamilyButton(if (playing) "Running now" else "Play", { model.play(game) }, Modifier.widthIn(min = 176.dp).testTag("play"),
                kind = ButtonKind.PRIMARY, glyph = Glyph.PLAY_ARROW, enabled = !playing)
        }, listOf("Time played" to played, "Last played" to (last?.let { ago(it, now()) } ?: "Never"), "Store" to game.store.label))
        WorkCard(model.work[game.key])
        val tools = model.tools(game.key)
        val base = "item/${item.id}"
        var confirm by rememberSaveable(game.key) { mutableStateOf(false) }
        val manual = game.store == Store.MANUAL
        Columns({
        ShelfTitle("Tools")
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            TileGrid(listOf(
                Tile(Glyph.AUTO_AWESOME, "Upscalers", upscalerSummary(tools), highlighted = tools?.upscalers?.any(::isOld) == true) { open("$base/upscalers") },
                Tile(Glyph.SPEED, "Frame generation", tools?.opti?.let { "OptiScaler ${it.version}" } ?: "Add it with OptiScaler") { open("$base/optiscaler") },
                Tile(Glyph.PALETTE, "ReShade", tools?.reshade?.let { r -> listOfNotNull("ReShade", r.version?.let(Versions::short)).joinToString(" ") } ?: "Not in this game",
                    highlighted = tools?.reshade?.version?.let { v -> model.reshadeNewest?.let { Versions.compare(v, it) < 0 } } == true) { open("$base/reshade") },
                Tile(Glyph.WIDGETS, "Mods", tools?.mods?.let { m -> if (m.isEmpty()) "None yet" else "${m.count { it.on }} of ${m.size} on" } ?: "None yet") { open("$base/mods") },
            ), columns = if (maxWidth >= 600.dp) 4 else 2)
        }
        FamilyGroup("On this PC", listOfNotNull<Line>(
            game.folder?.let { f -> { p -> FamilyRow(p, "Folder", f, leading = { Lead(Glyph.FOLDER) }) { model.openFolder(f) } } },
            { p -> FamilyRow(p, "Program", tools?.exe?.let { (if (tools.exeGuessed) "Found: " else "") + it.name } ?: "Pick it", leading = { Lead(Glyph.DESCRIPTION) }) { model.pickExe(game) } },
            { p -> FamilyRow(p, "Sessions", model.sessions(game.key).let { s -> if (s.isEmpty()) "None counted here yet" else "${count(s.size, "session")}, ${playedText(s.sumOf { it.minutes })} here" }, leading = { Lead(Glyph.HISTORY) }) { open("$base/sessions") } },
            game.page?.let { { p -> FamilyRow(p, "Store page", game.store.label, leading = { Lead(Glyph.APPS) }) { model.openPage(game) } } },
            if (game.uninstall != null || manual) { p ->
                FamilyRow(p, if (manual) "Stop starting it from this PC" else "Uninstall", if (manual) null else "Opens ${game.store.label}",
                    danger = true, leading = { Lead(Glyph.DELETE) }) { confirm = true }
            } else null,
        ))
        }, record)
        if (confirm) FamilyDialog(if (manual) "Stop starting ${game.title} here?" else "Uninstall ${game.title}?", { confirm = false },
            confirmButton = { FamilyButton(if (manual) "Stop" else "Uninstall", { confirm = false; model.uninstall(game) }, kind = ButtonKind.TEXT) },
            dismissButton = { FamilyButton("Cancel", { confirm = false }, kind = ButtonKind.TEXT) }) {
            Text(if (manual) "The game stays in your record." else "${game.store.label} removes it. The game stays in your record with its time played.")
        }
    }

    private fun upscalerSummary(tools: GameTools?): String {
        val files = tools?.upscalers ?: return "Looking"
        if (files.isEmpty()) return "None in this game"
        val kinds = files.distinctBy { it.kind }
        val first = kinds.first().let { f -> "${f.kind.short} ${f.version?.let(Versions::short) ?: "?"}" }
        return first + (if (kinds.size > 1) " and ${kinds.size - 1} more" else "") + if (files.any(::isOld)) ". Newer out" else ""
    }

    private fun isOld(f: UpscalerFile): Boolean {
        val newest = model.catalog?.newest(f.kind) ?: return false
        return f.version != null && Versions.compare(f.version, newest.version) < 0
    }

    @Composable
    override fun ItemSubPage(item: Item, rest: String, back: () -> Unit, open: (String) -> Unit) {
        val game = model.installed[item.id]
        if (game == null) { LaunchedEffect(rest) { back() }; return }
        LaunchedEffect(game.key) { if (model.tools(game.key) == null) model.loadTools(game.key) }
        val parts = rest.split('/')
        val base = "item/${item.id}"
        when (parts[0]) {
            "upscalers" -> if (parts.size > 1) VersionPage(game, parts[1].toIntOrNull() ?: 0, back) else UpscalersPage(game, back) { open("$base/upscalers/$it") }
            "reshade" -> if (parts.size > 1) ApiPage(game, back) else ReShadePage(game, back) { open("$base/reshade/api") }
            "optiscaler" -> if (parts.size > 1) ProxyPage(game, back) else OptiPage(game, back) { open("$base/optiscaler/proxy") }
            "mods" -> when (parts.size) {
                1 -> ModsPage(game, back) { open("$base/mods/$it") }
                2 -> ModPage(game, parts[1], back) { open("$base/mods/${parts[1]}/target") }
                else -> TargetPage(game, parts[1], back)
            }
            "sessions" -> SessionsPage(game, back)
        }
    }

    @Composable
    private fun WorkCard(work: Work?) {
        if (work == null) return
        HeroCard(Modifier.fillMaxWidth().testTag("work")) {
            Text(work.text, style = MaterialTheme.typography.titleMedium)
            FlatProgress(work.fraction ?: 0f)
        }
    }

    @Composable
    private fun Note(text: String, warning: Boolean = false) {
        HeroCard(Modifier.fillMaxWidth(), container = if (warning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = if (warning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface)
        }
    }

    @Composable
    private fun UpscalersPage(game: Installed, back: () -> Unit, version: (Int) -> Unit) {
        val tools = model.tools(game.key)
        PageScaffold("Upscalers", back) {
            WorkCard(model.work[game.key])
            when {
                tools == null -> EmptyState(Glyph.SEARCH, "Looking", "Reading ${game.title}'s folder.")
                tools.upscalers.isEmpty() -> EmptyState(Glyph.AUTO_AWESOME, "No DLSS, FSR or XeSS here",
                    "${game.title} ships none of their DLLs, so there is nothing to swap. Some games build them in.")
                else -> {
                    tools.antiCheat?.let { Note("${game.title} uses $it. Swapping DLLs in an online game with anti-cheat can get the account flagged; keep the game's own versions there.", warning = true) }
                    tools.upscalers.forEachIndexed { i, f ->
                        val newest = model.catalog?.newest(f.kind)
                        FamilyGroup(f.kind.label, listOfNotNull<Line>(
                            { p -> FamilyRow(p, "In the game", (f.version?.let(Versions::short) ?: "Unknown version") + if (f.original != null) ", changed by Library" else "") },
                            { p -> FamilyRow(p, "Change version", newest?.let { "Newest is ${it.shown}" } ?: "The version list is not here yet", enabled = newest != null, leading = { Lead(Glyph.TUNE) }) { version(i) } },
                            if (newest != null && isOld(f)) { p ->
                                FamilyRow(p, "Update to ${newest.shown}", "Checked against ${f.kind.signer}'s signature before use", leading = { Lead(Glyph.UPDATE) }) { model.swap(game, f, newest) }
                            } else null,
                            if (f.original != null) { p ->
                                FamilyRow(p, "Put the game's own back", f.originalVersion?.let { "Version ${Versions.short(it)}" }, leading = { Lead(Glyph.RESTORE) }) { model.restore(game, f) }
                            } else null,
                        ))
                        f.kind.note?.let { Small(it) }
                    }
                    Small("A game update, or a file check in its store, puts the game's own DLLs back. Update them here again after that.")
                }
            }
        }
    }

    @Composable
    private fun VersionPage(game: Installed, index: Int, back: () -> Unit) {
        val f = model.tools(game.key)?.upscalers?.getOrNull(index)
        val releases = f?.let { model.catalog?.releases?.get(it.kind) }
        if (f == null || releases.isNullOrEmpty()) { LaunchedEffect(index) { back() }; return }
        val current = releases.indexOfFirst { f.version != null && Versions.compare(it.version, f.version) == 0 }
        ChoicePage(f.kind.label, releases.mapIndexed { i, r -> r.shown + if (i == 0) " (newest)" else "" }, current, back,
            footer = "Each DLL is downloaded once and used only when its hash matches the published list and ${f.kind.signer} signed it.") { i ->
            if (i != current) model.swap(game, f, releases[i])
        }
    }

    @Composable
    private fun ReShadePage(game: Installed, back: () -> Unit, api: () -> Unit) {
        val tools = model.tools(game.key)
        var shaders by rememberSaveable { mutableStateOf(true) }
        PageScaffold("ReShade", back) {
            WorkCard(model.work[game.key])
            val state = tools?.reshade
            val newest = model.reshadeNewest
            val chosen = tools?.api ?: GraphicsApi.DXGI
            tools?.antiCheat?.let { Note("${game.title} uses $it. Library installs ReShade's build for online games, but some anti-cheat still refuses it.", warning = true) }
            FamilyGroup(null, listOfNotNull<Line>(
                { p -> FamilyRow(p, "In the game", state?.let { s -> listOfNotNull("ReShade", s.version?.let(Versions::short)).joinToString(" ") + if (!s.ours) ", put there by its own setup" else "" } ?: "Not installed") },
                { p -> FamilyRow(p, "Newest", newest ?: "Asking reshade.me") },
                { p -> FamilyRow(p, "Graphics", chosen.label + (tools?.exe?.let { ", read from ${it.name}" } ?: ""), leading = { Lead(Glyph.TUNE) }, onClick = api) },
                if (state == null) { p -> SwitchRow(p, "Standard shaders", "SMAA, LUT and other basics from ReShade's own collection", shaders) { shaders = it } } else null,
            ))
            if (chosen == GraphicsApi.VULKAN) Note("This game draws with Vulkan. ReShade hooks Vulkan through a layer for the whole PC, which its own setup installs; Library does not change the whole PC.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val old = state?.version != null && newest != null && Versions.compare(state.version, newest) < 0
                if (state == null) FamilyButton("Install ReShade", { model.reshadeInstall(game, chosen, shaders) }, kind = ButtonKind.PRIMARY, glyph = Glyph.DOWNLOAD,
                    enabled = tools?.exe != null && chosen != GraphicsApi.VULKAN && model.work[game.key] == null)
                else {
                    if (old) FamilyButton("Update to $newest", { model.reshadeInstall(game, chosen, false) }, kind = ButtonKind.PRIMARY, glyph = Glyph.UPDATE)
                    FamilyButton("Remove", { model.reshadeRemove(game) }, kind = ButtonKind.OUTLINED, glyph = Glyph.DELETE)
                }
            }
            Small("In the game, Home opens ReShade's menu. Presets you make stay when ReShade is removed.")
        }
    }

    @Composable
    private fun ApiPage(game: Installed, back: () -> Unit) {
        val tools = model.tools(game.key)
        val current = GraphicsApi.entries.indexOf(tools?.api ?: GraphicsApi.DXGI)
        ChoicePage("Graphics", GraphicsApi.entries.map { it.label }, current, back,
            footer = "Library reads it from the game's program. Pick another when ReShade does not show up in the game.") { i ->
            model.reshadeInstall(game, GraphicsApi.entries[i], shaders = tools?.reshade == null)
        }
    }

    @Composable
    private fun OptiPage(game: Installed, back: () -> Unit, proxy: () -> Unit) {
        val tools = model.tools(game.key)
        PageScaffold("Frame generation", back) {
            WorkCard(model.work[game.key])
            val state = tools?.opti
            val newest = model.optiNewest
            tools?.antiCheat?.let { Note("${game.title} uses $it. OptiScaler is for single-player games: anti-cheat treats it as a cheat. Do not use it online.", warning = true) }
            Note("OptiScaler lets a game with DLSS, FSR 2 or 3, or XeSS use any of them, and adds FSR frame generation, also on RTX 20 and 30 series cards that have no DLSS Frame Generation. In the game, Insert opens its menu, where the upscaler and frame generation are chosen.")
            FamilyGroup(null, listOf<Line>(
                { p -> FamilyRow(p, "In the game", state?.let { "OptiScaler ${it.version}, loads as ${it.proxy}" } ?: "Not installed") },
                { p -> FamilyRow(p, "Newest", newest?.let { "${it.version}, ${bytesText(it.size)}" } ?: "Asking GitHub") },
                { p -> FamilyRow(p, "Loads as", state?.proxy ?: tools?.optiProxy ?: "Every name is taken", leading = { Lead(Glyph.TUNE) }, enabled = state == null, onClick = proxy) },
            ))
            if (tools != null && tools.upscalers.isEmpty()) Small("No DLSS, FSR or XeSS DLL was found in this game. OptiScaler needs a game with one of them; some games build it in, which also works.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state == null) FamilyButton("Install OptiScaler", { tools?.optiProxy?.let { model.optiInstall(game, it) } }, kind = ButtonKind.PRIMARY, glyph = Glyph.DOWNLOAD,
                    enabled = tools?.exe != null && tools.optiProxy != null && model.work[game.key] == null)
                else {
                    if (newest != null && Versions.compare(state.version, newest.version) < 0) FamilyButton("Update to ${newest.version}", { model.optiInstall(game, state.proxy) }, kind = ButtonKind.PRIMARY, glyph = Glyph.UPDATE)
                    FamilyButton("Remove", { model.optiRemove(game) }, kind = ButtonKind.OUTLINED, glyph = Glyph.DELETE)
                }
            }
        }
    }

    @Composable
    private fun ProxyPage(game: Installed, back: () -> Unit) {
        val tools = model.tools(game.key)
        val dir = tools?.exe?.parentFile
        val free = OptiScaler.PROXIES.filter { name -> dir == null || !File(dir, name).exists() }
        ChoicePage("Loads as", free, free.indexOf(tools?.optiProxy), back,
            footer = "The file name the game loads OptiScaler by. dxgi.dll suits most DirectX 11 and 12 games; try another when its menu does not show up.") { i ->
            model.optiInstall(game, free[i])
        }
    }

    @Composable
    private fun ModsPage(game: Installed, back: () -> Unit, mod: (String) -> Unit) {
        val tools = model.tools(game.key)
        PageScaffold("Mods", back) {
            WorkCard(model.work[game.key])
            val mods = tools?.mods.orEmpty()
            if (mods.isEmpty()) EmptyState(Glyph.WIDGETS, "No mods yet", "Add a mod from an archive or a folder. It is kept apart and copied into the game only while it is on, so turning it off puts the game's files back.")
            else FamilyGroup("In order, later ones win", mods.map<_, Line> { m ->
                { p ->
                    FamilyRow(p, m.name, listOfNotNull(m.target.ifEmpty { "Game folder" }, tools?.modFiles?.get(m.id)?.let { count(it, "file") }).joinToString(" · "),
                        trailing = { PixelSwitch(m.on, onCheckedChange = { on -> model.setModOn(game, m.id, on) }) }) { mod(m.id) }
                }
            })
            tools?.conflicts?.takeIf { it.isNotEmpty() }?.let { c -> Note("${count(c.size, "file")} ${if (c.size == 1) "comes" else "come"} from more than one mod; the one lower in the list wins.") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FamilyButton("Add from an archive", { model.addMod(game, fromFolder = false) }, kind = ButtonKind.PRIMARY, glyph = Glyph.FOLDER_ZIP)
                FamilyButton("Add a folder", { model.addMod(game, fromFolder = true) }, kind = ButtonKind.TONAL, glyph = Glyph.CREATE_NEW_FOLDER)
            }
            FamilyGroup(null, listOf<Line>({ p -> FamilyRow(p, "Where mods are kept", model.modsFolder(game).path, leading = { Lead(Glyph.FOLDER) }) { model.openFolder(model.modsFolder(game).path) } }))
        }
    }

    @Composable
    private fun ModPage(game: Installed, id: String, back: () -> Unit, target: () -> Unit) {
        val tools = model.tools(game.key)
        val mods = tools?.mods.orEmpty()
        val m = mods.firstOrNull { it.id == id }
        if (tools != null && m == null) { LaunchedEffect(id) { back() }; return }
        var confirm by rememberSaveable { mutableStateOf(false) }
        PageScaffold(m?.name ?: "Mod", back) {
            if (m == null) return@PageScaffold
            WorkCard(model.work[game.key])
            MainSwitchBar("Use this mod", m.on) { model.setModOn(game, m.id, it) }
            val i = mods.indexOf(m)
            FamilyGroup(null, listOfNotNull<Line>(
                { p -> FamilyRow(p, "Goes into", m.target.ifEmpty { "The game's folder" }, leading = { Lead(Glyph.DRIVE_FILE_MOVE) }, onClick = target) },
                { p -> FamilyRow(p, "Files", "${tools?.modFiles?.get(m.id) ?: 0}") },
                if (i > 0) { p -> FamilyRow(p, "Move up", "Loads earlier; mods below win over it", leading = { Lead(Glyph.ARROW_UPWARD) }) { model.moveMod(game, m.id, -1) } } else null,
                if (i < mods.lastIndex) { p -> FamilyRow(p, "Move down", "Loads later; wins over mods above", leading = { Lead(Glyph.ARROW_DOWNWARD) }) { model.moveMod(game, m.id, 1) } } else null,
                { p -> FamilyRow(p, "Remove", "Takes it out of the game and forgets it", danger = true, leading = { Lead(Glyph.DELETE) }) { confirm = true } },
            ))
            val mine = tools?.conflicts?.filterValues { m.name in it }.orEmpty()
            if (mine.isNotEmpty()) Note("Shares ${count(mine.size, "file")} with ${mine.values.flatten().filter { it != m.name }.distinct().joinToString(", ")}.")
        }
        if (confirm && m != null) FamilyDialog("Remove ${m.name}?", { confirm = false },
            confirmButton = { FamilyButton("Remove", { confirm = false; model.removeMod(game, m.id); back() }, kind = ButtonKind.TEXT) },
            dismissButton = { FamilyButton("Cancel", { confirm = false }, kind = ButtonKind.TEXT) }) { Text("Its files leave the game and Library's folder.") }
    }

    @Composable
    private fun TargetPage(game: Installed, id: String, back: () -> Unit) {
        val m = model.tools(game.key)?.mods?.firstOrNull { it.id == id }
        val folders = model.gameFolders(game)
        if (m == null || folders.isEmpty()) { LaunchedEffect(id) { back() }; return }
        ChoicePage("Goes into", folders.map { it.ifEmpty { "The game's folder" } }, folders.indexOf(m.target), back,
            footer = "The mod's files are copied here, keeping their own folders.") { i -> model.setModTarget(game, id, folders[i]) }
    }

    @Composable
    private fun SessionsPage(game: Installed, back: () -> Unit) {
        val list = model.sessions(game.key).reversed()
        PageScaffold("Sessions", back) {
            if (list.isEmpty()) EmptyState(Glyph.HISTORY, "No sessions yet", "Each time ${game.title} runs on this PC, its time is counted here and added to time played.")
            else {
                Small("${count(list.size, "session")}, ${playedText(list.sumOf { it.minutes })} on this PC")
                FamilyGroup(null, list.take(200).map<_, Line> { s -> { p -> FamilyRow(p, ago(s.end, now()).replaceFirstChar { it.uppercase() }, playedText(s.minutes)) } })
            }
        }
    }

    @Composable
    override fun SettingsGroups(open: (String) -> Unit) {
        val scan = model.scan
        val total = scan.counts.values.sum()
        FamilyGroup("Games on this PC", listOf<Line>(
            { p ->
                FamilyRow(p, "Find games now", if (scan.busy) "Looking in your stores" else listOfNotNull(
                    if (total == 0) "No games found yet" else count(total, "game") + ": " + scan.counts.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key.label} ${it.value}" },
                    scan.scanned?.let { "checked ${ago(it, now())}" },
                ).joinToString(", "), leading = { Lead(Glyph.REFRESH) }, enabled = !scan.busy) { model.scanNow() }
            },
            { p -> FamilyRow(p, "Stores", if (scan.problems.isEmpty()) "Steam, Epic, GOG, Riot, Battle.net, EA, Ubisoft, Xbox" else "${scan.problems.size} could not be read", leading = { Lead(Glyph.APPS) }) { open("games/stores") } },
            { p -> FamilyRow(p, "Add a game by hand", "Any program or shortcut", leading = { Lead(Glyph.ADD) }) { model.addByHand(null) } },
            { p -> SwitchRow(p, "Starting a game sets it to Playing", "Only a game still marked Want to play", model.startSetsPlaying) { model.setStartSetsPlaying(it) } },
        ))
        FamilyGroup("Game tools", listOf<Line>(
            { p ->
                FamilyRow(p, "Upscalers in your games", model.catalog?.newest(Upscaler.DLSS)?.let { "Newest DLSS ${it.shown}; update every game at once" } ?: "DLSS, FSR and XeSS versions across your games",
                    leading = { Lead(Glyph.AUTO_AWESOME) }) { open("games/upscalers") }
            },
            { p -> FamilyRow(p, "Downloaded tools", bytesText(model.cacheBytes) + if (model.cacheBytes > 0) ". Click to clear" else "", leading = { Lead(Glyph.STORAGE) }, enabled = model.cacheBytes > 0) { model.clearCache() } },
        ))
    }

    @Composable
    override fun Page(route: String, back: () -> Unit, open: (String) -> Unit) {
        when (route) {
            "games/upscalers" -> EveryUpscalerPage(back, open)
            "games/stores" -> StoresPage(back)
        }
    }

    @Composable
    private fun EveryUpscalerPage(back: () -> Unit, open: (String) -> Unit) {
        LaunchedEffect(Unit) { if (model.everyUpscaler == null) model.readEveryUpscaler() }
        val list = model.everyUpscaler
        PageScaffold("Upscalers in your games", back) {
            WorkCard(model.work[ALL])
            model.catalog?.let { cat ->
                Small("Newest: " + listOf(Upscaler.DLSS, Upscaler.DLSS_FG, Upscaler.DLSS_RR, Upscaler.FSR_DX12, Upscaler.XESS)
                    .mapNotNull { k -> cat.newest(k)?.let { "${k.short} ${it.shown}" } }.joinToString(", "))
            }
            when {
                list == null -> if (model.work[ALL] == null) EmptyState(Glyph.SEARCH, "Looking", "Reading your games' folders.")
                list.isEmpty() -> EmptyState(Glyph.AUTO_AWESOME, "None found", "No installed game ships DLSS, FSR or XeSS DLLs.")
                else -> {
                    val old = list.filter { g -> g.antiCheat == null && g.files.any(::isOld) }
                    if (old.isNotEmpty()) FamilyButton(if (old.size == 1) "Update 1 game to the newest DLSS" else "Update ${old.size} games to the newest DLSS",
                        { model.updateEverything(setOf(Upscaler.DLSS, Upscaler.DLSS_RR, Upscaler.DLSS_FG)) },
                        Modifier.fillMaxWidth(), kind = ButtonKind.PRIMARY, glyph = Glyph.UPDATE, enabled = model.work[ALL] == null)
                    FamilyGroup(null, list.map<_, Line> { g ->
                        { p ->
                            FamilyRow(p, g.title, g.files.distinctBy { it.kind }.joinToString(", ") { f -> "${f.kind.short} ${f.version?.let(Versions::short) ?: "?"}" + if (isOld(f)) ", old" else "" } +
                                (g.antiCheat?.let { ". $it: left alone" } ?: ""),
                                onClick = g.itemId?.let { id -> { open("item/$id/upscalers") } })
                        }
                    })
                    Small("Games with anti-cheat are left as they are; change them one by one if you are sure.")
                }
            }
        }
    }

    @Composable
    private fun StoresPage(back: () -> Unit) {
        val scan = model.scan
        PageScaffold("Stores", back) {
            FamilyGroup(null, Store.entries.map<_, Line> { s ->
                { p -> FamilyRow(p, s.label, scan.problems[s.label]?.let { "Could not be read: $it" } ?: scan.counts[s]?.let { count(it, "game") } ?: "None installed") }
            })
            Small("Library reads each store's own files on this PC and starts games through the store, so its overlay, cloud saves and friends keep working.")
            FamilyButton("Find games now", { model.scanNow() }, kind = ButtonKind.PRIMARY, glyph = Glyph.REFRESH, enabled = !scan.busy)
        }
    }
}
