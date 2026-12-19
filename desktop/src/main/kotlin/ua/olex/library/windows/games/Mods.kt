package ua.olex.library.windows.games

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One mod for one game: its files are kept apart in Library's folder and copied into the game only while it is on. */
@Serializable
data class Mod(
    val id: String,
    val name: String,
    val on: Boolean = false,
    /** Where in the game its files go, relative to the game's folder; "" is the game's folder itself. */
    val target: String = "",
    val added: Long = 0,
)

/** A game file put in place by a mod: which mod, and whether a game file was kept aside for it. */
@Serializable
data class Placed(val mod: String, val keptOriginal: Boolean)

@Serializable
private data class ModsFile(val mods: List<Mod> = emptyList(), val placed: Map<String, Placed> = emptyMap())

/**
 * A game's mods, kept in [home] (Library's folder for this game) and placed into [game]. Turning mods on and off takes
 * everything out and puts the mods that are on back in their order, so a later mod wins over an earlier one for the same
 * file and the game's own files are always put back as they were.
 */
class Mods(private val home: File, private val game: File) {
    private val file = File(home, "mods.json")
    private val originals = File(home, "originals")
    private val json = Json { ignoreUnknownKeys = true }

    private fun read(): ModsFile = if (file.isFile) runCatching { json.decodeFromString(ModsFile.serializer(), file.readText()) }.getOrDefault(ModsFile()) else ModsFile()
    private fun write(v: ModsFile) {
        home.mkdirs()
        val part = File(home, "mods.json.part")
        part.writeText(json.encodeToString(ModsFile.serializer(), v))
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    /** In order: later ones win. */
    val list: List<Mod> @Synchronized get() = read().mods

    /** The files of [mod], relative to its target. */
    fun files(mod: Mod): List<String> {
        val dir = filesOf(mod.id)
        return dir.walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).path }.sorted().toList()
    }

    private fun filesOf(id: String) = File(home, "mods\\$id")

    /** Adds a mod from an archive or a folder (copied, so the source can go); it starts off. */
    @Synchronized
    fun add(source: File, name: String = source.nameWithoutExtension, now: Long = System.currentTimeMillis()): Mod {
        val id = UUID.randomUUID().toString().take(8)
        val staging = File(home, "incoming\\$id")
        try {
            if (source.isDirectory) source.copyRecursively(staging, overwrite = true)
            else if (source.extension.lowercase() in ARCHIVES) unpack(source, staging)
            else throw IOException("Pick a folder or a zip, 7z or rar archive")
            val gameTop = game.listFiles().orEmpty().filter { it.isDirectory }.map { it.name }.toSet()
            val root = contentRoot(staging, gameTop)
            if (root.walkTopDown().none { it.isFile }) throw IOException("That holds no files")
            val dest = filesOf(id)
            dest.parentFile.mkdirs()
            if (!root.renameTo(dest)) { root.copyRecursively(dest, overwrite = true) }
        } finally {
            staging.deleteRecursively()
            File(home, "incoming").takeIf { it.list()?.isEmpty() == true }?.delete()
        }
        val mod = Mod(id, name.ifBlank { "Mod" }, on = false, target = guessTarget(filesOf(id)), added = now)
        val v = read()
        write(v.copy(mods = v.mods + mod))
        return mod
    }

    /** Where a mod most likely goes: where its top folder or files already exist in the game, else the game's folder. */
    private fun guessTarget(dir: File): String {
        val tops = dir.listFiles().orEmpty().map { it.name }
        if (tops.any { t -> File(game, t).exists() }) return ""
        // A mod made of loose files that the game keeps one level down (Data\, Binaries\Win64\...).
        val candidates = game.walkTopDown().maxDepth(3).filter { it.isDirectory && it != game }.toList()
        return candidates.firstOrNull { c -> tops.any { File(c, it).exists() } }?.relativeTo(game)?.path ?: ""
    }

    @Synchronized fun setOn(id: String, on: Boolean) = change { mods -> mods.map { if (it.id == id) it.copy(on = on) else it } }
    @Synchronized fun setTarget(id: String, target: String) = change { mods -> mods.map { if (it.id == id) it.copy(target = target.trim('\\', '/')) else it } }
    @Synchronized fun rename(id: String, name: String) = change { mods -> mods.map { if (it.id == id) it.copy(name = name) else it } }
    @Synchronized fun move(id: String, by: Int) = change { mods ->
        val i = mods.indexOfFirst { it.id == id }
        val j = (i + by).coerceIn(0, mods.lastIndex)
        if (i < 0 || i == j) mods else mods.toMutableList().apply { add(j, removeAt(i)) }
    }

    @Synchronized
    fun remove(id: String) {
        change { mods -> mods.filter { it.id != id } }
        filesOf(id).deleteRecursively()
    }

    /** Takes every mod out of the game (the game as it was). */
    @Synchronized fun takeAllOut() { val v = read(); write(v.copy(placed = unplace(v.placed))) }

    private fun change(edit: (List<Mod>) -> List<Mod>) {
        val v = read()
        val mods = edit(v.mods)
        val placed = place(mods, unplace(v.placed))
        write(ModsFile(mods, placed))
    }

    /** Removes placed files and puts the game's own back; what cannot be removed (in use) stops it, leaving the rest listed. */
    private fun unplace(placed: Map<String, Placed>): Map<String, Placed> {
        val left = placed.toMutableMap()
        for ((rel, p) in placed) {
            val target = File(game, rel)
            if (target.exists() && !target.delete()) {
                write(read().copy(placed = left))
                throw IOException("${target.name} is in use. Close the game and try again.")
            }
            if (p.keptOriginal) {
                val kept = File(originals, rel)
                if (kept.isFile) { target.parentFile.mkdirs(); Files.move(kept.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING) }
            }
            left.remove(rel)
        }
        originals.takeIf { it.isDirectory }?.walkBottomUp()?.filter { it.isDirectory && it.list()?.isEmpty() == true }?.forEach { it.delete() }
        return left
    }

    private fun place(mods: List<Mod>, already: Map<String, Placed>): Map<String, Placed> {
        val placed = already.toMutableMap()
        for (mod in mods.filter { it.on }) {
            val dir = filesOf(mod.id)
            for (rel in files(mod)) {
                val gameRel = if (mod.target.isEmpty()) rel else "${mod.target}\\$rel"
                val target = File(game, gameRel)
                if (!target.canonicalPath.startsWith(game.canonicalPath)) continue
                val before = placed[gameRel.lowercase()]
                var kept = before?.keptOriginal ?: false
                if (before == null && target.exists()) {
                    val keep = File(originals, gameRel)
                    keep.parentFile.mkdirs()
                    Files.move(target.toPath(), keep.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    kept = true
                }
                target.parentFile.mkdirs()
                Files.copy(File(dir, rel).toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                placed[gameRel.lowercase()] = Placed(mod.id, kept)
            }
            write(ModsFile(mods, placed))
        }
        return placed
    }

    /** Which mod's file each game file is now, for showing conflicts: game file to the mods that have it, in order. */
    fun conflicts(): Map<String, List<String>> {
        val owners = linkedMapOf<String, MutableList<String>>()
        for (mod in list.filter { it.on }) for (rel in files(mod)) {
            val key = (if (mod.target.isEmpty()) rel else "${mod.target}\\$rel").lowercase()
            owners.getOrPut(key) { mutableListOf() } += mod.name
        }
        return owners.filterValues { it.size > 1 }
    }
}
