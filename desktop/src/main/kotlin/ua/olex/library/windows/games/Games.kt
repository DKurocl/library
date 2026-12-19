package ua.olex.library.windows.games

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ua.olex.library.core.Edit
import ua.olex.library.core.Item
import ua.olex.library.core.Kind
import ua.olex.library.core.Library
import ua.olex.library.core.Progress
import ua.olex.library.core.ProgressUnit
import ua.olex.library.core.RecordAccess
import ua.olex.library.core.Status

/** One stretch of play, kept on this PC (the record keeps the total). */
@Serializable
data class Session(val key: String, val start: Long, val end: Long) {
    val minutes: Int get() = ((end - start + 30_000) / 60_000).toInt()
}

/** What the owner set for one game on this PC. */
@Serializable
data class Custom(
    /** Starts the game instead of the store's own link. */
    val launch: Launch? = null,
    /** The game's main program, for the tools (ReShade needs it), as the owner picked it. */
    val exe: String? = null,
    /** The program Library saw running the last time the game was played; used when the owner has not picked one. */
    val seenExe: String? = null,
)

/** Everything about games that stays on this PC, in `games.json`. */
@Serializable
data class GamesFile(
    val installed: List<Installed> = emptyList(),
    val manual: List<Installed> = emptyList(),
    val custom: Map<String, Custom> = emptyMap(),
    val sessions: List<Session> = emptyList(),
    val scanned: Long? = null,
    /** Store label to what went wrong in the last scan. */
    val problems: Map<String, String> = emptyMap(),
    /** Starting a game sets it to Playing (SPEC.md); the owner can turn it off. */
    val startSetsPlaying: Boolean = true,
    /** Added games to Steam as shortcuts, by key, with the shortcut's app id. */
    val inSteam: Map<String, Long> = emptyMap(),
    /** Wide art for each game's page, by key: the hash in the cover store. */
    val heroes: Map<String, String> = emptyMap(),
)

/** What a scan did. */
data class ScanReport(val found: Int, val added: Int, val byStore: Map<Store, Int>, val problems: Map<String, String>)

/** Reads and writes `games.json` in [folder]; a damaged file is kept aside and replaced by an empty one. */
class GamesFiles(private val folder: File) {
    private val file = File(folder, "games.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; prettyPrint = false }

    @Synchronized
    fun read(): GamesFile = if (!file.isFile) GamesFile() else runCatching { json.decodeFromString(GamesFile.serializer(), file.readText()) }
        .getOrElse {
            file.renameTo(File(folder, "games-damaged-${System.currentTimeMillis()}.json"))
            GamesFile()
        }

    @Synchronized
    fun write(value: GamesFile) {
        folder.mkdirs()
        val part = File(folder, "games.json.part")
        part.writeText(json.encodeToString(GamesFile.serializer(), value))
        if (!part.renameTo(file)) { file.delete(); check(part.renameTo(file)) { "games.json could not be saved" } }
    }

    @Synchronized
    fun update(change: (GamesFile) -> GamesFile): GamesFile = change(read()).also(::write)
}

/** Titles compared as people mean them: case, marks and punctuation ignored ("DOOM: The Dark Ages" is "Doom The Dark Ages"). */
fun sameTitle(a: String, b: String): Boolean = plain(a) == plain(b)

private fun plain(t: String) = t.lowercase().replace("™", "").replace("®", "").replace("©", "").filter { it.isLetterOrDigit() }

/** The record's game for [installed]: by its store id, else by title among games not yet tied to that store. */
fun matchItem(items: List<Item>, installed: Installed): Item? {
    val games = items.filter { it.kind == Kind.GAME }
    return games.firstOrNull { it.externalIds[installed.store.key] == installed.id }
        ?: games.firstOrNull { it.externalIds[installed.store.key] == null && sameTitle(it.title, installed.title) }
}

/**
 * Brings the record up to date with what is installed: a game not in the record yet is added (Playing when played in the
 * last 30 days, else Want to play) with its store id, the store's time played and its cover; a known game gets the store
 * id it lacked, and the store's time played when that is more than the record has. Nothing is ever removed: an
 * uninstalled game stays in the record. [cover] turns an art path or URL into a cover hash, or null.
 */
fun reconcile(library: Library, installed: List<Installed>, now: Long, cover: (Installed) -> String?): Int {
    var added = 0
    for (game in installed) {
        val items = library.items()
        val item = matchItem(items, game)
        val minutes = game.minutes?.takeIf { it > 0 }
        if (item == null) {
            val recent = game.lastPlayed?.let { now - it < 30L * 24 * 3600 * 1000 } == true
            val edits = buildList {
                add(Edit.ExternalId(game.store.key, game.id))
                add(Edit.SetStatus(if (recent) Status.ACTIVE else Status.WANT))
                minutes?.let { add(Edit.SetProgress(Progress(ProgressUnit.MINUTES, it))) }
                cover(game)?.let { add(Edit.Cover(it)) }
            }
            library.add(Kind.GAME, game.title, *edits.toTypedArray())
            added++
        } else {
            val edits = buildList {
                if (item.externalIds[game.store.key] != game.id) add(Edit.ExternalId(game.store.key, game.id))
                val have = item.progress?.takeIf { it.unit == ProgressUnit.MINUTES }?.amount ?: 0
                if (minutes != null && minutes > have) add(Edit.SetProgress(Progress(ProgressUnit.MINUTES, minutes)))
                if (item.cover == null) cover(game)?.let { add(Edit.Cover(it)) }
            }
            if (edits.isNotEmpty()) library.edit(item.id, *edits.toTypedArray())
        }
    }
    return added
}

/** Scans every store in [scanners], each on its own so one broken store does not hide the others. */
fun scanAll(machine: Machine, scanners: Map<Store, Scanner> = SCANNERS): Pair<List<Installed>, Map<String, String>> {
    val problems = linkedMapOf<String, String>()
    val all = scanners.flatMap { (store, scanner) ->
        runCatching { scanner.scan(machine) }.getOrElse { problems[store.label] = it.message ?: it.javaClass.simpleName; emptyList() }
    }
    // A game found twice (two Steam libraries listing one manifest) is listed once.
    return all.distinctBy { it.key } to problems
}

/** Records a finished session: adds its minutes to the game's time played. */
fun recordSession(record: RecordAccess, game: Installed, session: Session) = record.use {
    val item = matchItem(items(), game) ?: return@use
    if (session.minutes <= 0) return@use
    val have = item.progress?.takeIf { it.unit == ProgressUnit.MINUTES }?.amount ?: 0
    edit(item.id, Edit.SetProgress(Progress(ProgressUnit.MINUTES, have + session.minutes)))
}

/** Sets a game to Playing as it starts (the first start), when the owner wants that. */
fun markStarted(record: RecordAccess, game: Installed) = record.use {
    val item = matchItem(items(), game) ?: return@use
    if (item.status == Status.WANT) edit(item.id, Edit.SetStatus(Status.ACTIVE))
}
