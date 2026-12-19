package ua.olex.library.windows.games

import java.io.File
import java.util.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Where a game came from. [key] is also its external id's source in the record ("steam" with the app id, and so on). */
enum class Store(val key: String, val label: String) {
    STEAM("steam", "Steam"),
    EPIC("epic", "Epic Games"),
    GOG("gog", "GOG"),
    RIOT("riot", "Riot"),
    BATTLENET("battlenet", "Battle.net"),
    EA("ea", "EA app"),
    UBISOFT("ubisoft", "Ubisoft Connect"),
    XBOX("xbox", "Xbox"),
    MANUAL("pc", "Added by hand");

    companion object {
        fun of(key: String): Store? = entries.firstOrNull { it.key == key }
    }
}

/** How a game is started: the store's own link, or a program with its arguments. */
@Serializable
sealed interface Launch {
    @Serializable @SerialName("link")
    data class Link(val uri: String) : Launch

    @Serializable @SerialName("program")
    data class Program(val exe: String, val args: List<String> = emptyList(), val dir: String? = null) : Launch
}

/** A game installed on this PC, as a store (or the owner) knows it. */
@Serializable
data class Installed(
    val store: Store,
    val id: String,
    val title: String,
    /** The install folder; time played is counted from programs running inside it. */
    val folder: String?,
    val launch: Launch,
    /** The store's own time played, when it keeps it on this PC (Steam). */
    val minutes: Int? = null,
    /** Wall time in milliseconds the store last saw it played. */
    val lastPlayed: Long? = null,
    /** A picture for its cover: a local file path or an https URL. */
    val art: String? = null,
    val uninstall: Launch? = null,
    /** Wide art for the head of its page, as [art]. */
    val hero: String? = null,
    val page: String? = null,
) {
    /** The id this game has across scans and in the record's external ids. */
    val key: String get() = "${store.key}:$id"
}

/** What scanners read: the registry, `C:\ProgramData`, the drives, and the Microsoft Store's package names. */
class Machine(
    val registry: Registry,
    val programData: File,
    val drives: List<File>,
    /** Package name to package family name, for Xbox games; read only when an Xbox game is found. */
    val packages: () -> Map<String, String> = { emptyMap() },
)

/** Finds one store's installed games. Each returns nothing, rather than failing, when its store is not installed. */
fun interface Scanner {
    fun scan(machine: Machine): List<Installed>
}

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

private fun JsonObject.str(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull

private const val UNINSTALL = "Microsoft\\Windows\\CurrentVersion\\Uninstall"

/** Every program in Windows' uninstall lists (machine, 32-bit and user), by its key name. */
internal fun uninstallEntries(r: Registry): List<Pair<String, Map<String, String>>> =
    listOf("HKLM\\SOFTWARE\\$UNINSTALL", "HKLM\\SOFTWARE\\WOW6432Node\\$UNINSTALL", "HKCU\\SOFTWARE\\$UNINSTALL").flatMap { root ->
        r.children(root).mapNotNull { name -> r.values("$root\\$name")?.let { name to it } }
    }

private fun File.orNull(): File? = takeIf { it.exists() }

private fun cleanPath(p: String): String = p.trim().trim('"').replace('/', '\\').trimEnd('\\')

/** Steam: every library in `libraryfolders.vdf`, each `appmanifest_*.acf`, and time played from the owner's `localconfig.vdf`. */
object SteamScanner : Scanner {
    /** Steam's own tools and runtimes, which are not games. */
    private val NOT_GAMES = setOf("228980", "1070560", "1391110", "1628350", "1493710", "250820", "1826330")

    override fun scan(machine: Machine): List<Installed> {
        val root = steamRoot(machine) ?: return emptyList()
        val libraries = linkedSetOf(root)
        File(root, "steamapps\\libraryfolders.vdf").orNull()?.let { file ->
            val vdf = Vdf.parse(file.readText())
            val top = vdf.block("libraryfolders") ?: vdf.block("LibraryFolders")
            top?.blocks?.forEach { (_, lib) -> lib.text("path")?.let { libraries += File(cleanPath(it)) } }
            // Older files list paths as plain values.
            top?.keys?.filter { it.toIntOrNull() != null }?.forEach { k -> top.text(k)?.let { libraries += File(cleanPath(it)) } }
        }
        val manifests = libraries.flatMap { lib ->
            File(lib, "steamapps").listFiles { f -> f.name.startsWith("appmanifest_") && f.name.endsWith(".acf") }.orEmpty()
                .mapNotNull { f -> runCatching { Vdf.parse(f.readText()).block("AppState")?.let { lib to it } }.getOrNull() }
        }
        val owner = manifests.firstNotNullOfOrNull { it.second.text("LastOwner")?.toLongOrNull() }
        val played = playtime(root, owner)
        return manifests.mapNotNull { (lib, app) ->
            val id = app.text("appid") ?: return@mapNotNull null
            val name = app.text("name") ?: return@mapNotNull null
            if (id in NOT_GAMES || name.startsWith("Steamworks") || name.startsWith("Proton") || name.startsWith("Steam Linux Runtime")) return@mapNotNull null
            // StateFlags 4 is "fully installed"; an update in progress keeps it set.
            val flags = app.text("StateFlags")?.toIntOrNull() ?: 0
            if (flags and 4 == 0) return@mapNotNull null
            val folder = app.text("installdir")?.let { File(lib, "steamapps\\common\\$it") }
            val time = played[id]
            Installed(
                Store.STEAM, id, name.replace("™", "").replace("®", "").trim(), folder?.path,
                Launch.Link("steam://rungameid/$id"),
                minutes = time?.first,
                lastPlayed = (time?.second ?: app.text("LastPlayed")?.toLongOrNull()?.takeIf { it > 0 })?.times(1000),
                art = art(root, id),
                hero = art(root, id, "library_hero.jpg"),
                uninstall = Launch.Link("steam://uninstall/$id"),
                page = "https://store.steampowered.com/app/$id",
            )
        }
    }

    fun steamRoot(machine: Machine): File? =
        (machine.registry.values("HKCU\\Software\\Valve\\Steam")?.get("SteamPath")
            ?: machine.registry.values("HKLM\\SOFTWARE\\WOW6432Node\\Valve\\Steam")?.get("InstallPath"))
            ?.let { File(cleanPath(it)) }?.takeIf { it.isDirectory }

    /**
     * A picture Steam keeps for its own library ([name]: the 600x900 cover, or the wide library_hero.jpg), in the old flat
     * layout or the newer per-app folders, else Steam's public copy.
     */
    private fun art(root: File, id: String, name: String = "library_600x900.jpg"): String {
        val cache = File(root, "appcache\\librarycache")
        File(cache, "${id}_$name").orNull()?.let { return it.path }
        File(cache, id).takeIf { it.isDirectory }?.walkTopDown()?.maxDepth(2)?.firstOrNull { it.name == name }?.let { return it.path }
        return "https://shared.cloudflare.steamstatic.com/store_item_assets/steam/apps/$id/$name"
    }

    /** Minutes played and last played (seconds) per app id, from the account that owns the installed games. */
    private fun playtime(root: File, owner: Long?): Map<String, Pair<Int?, Long?>> {
        val users = File(root, "userdata").listFiles { f -> f.isDirectory && f.name.toLongOrNull() != null }.orEmpty()
        // A Steam id 64 minus this base is the account id that names the user's folder.
        val account = owner?.minus(76561197960265728L)?.toString()
        val user = users.firstOrNull { it.name == account } ?: users.maxByOrNull { File(it, "config\\localconfig.vdf").lastModified() } ?: return emptyMap()
        val file = File(user, "config\\localconfig.vdf").orNull() ?: return emptyMap()
        val apps = runCatching { Vdf.parse(file.readText()).path("UserLocalConfigStore", "Software", "Valve", "Steam") }.getOrNull()
            ?.let { it.block("apps") ?: it.block("Apps") } ?: return emptyMap()
        return apps.blocks.associate { (id, app) -> id to (app.text("Playtime")?.toIntOrNull() to app.text("LastPlayed")?.toLongOrNull()) }
    }
}

/** Epic Games: the launcher's `.item` manifests, with covers from its catalogue cache. */
object EpicScanner : Scanner {
    override fun scan(machine: Machine): List<Installed> {
        val data = File(machine.programData, "Epic\\EpicGamesLauncher\\Data")
        val manifests = File(data, "Manifests").listFiles { f -> f.name.endsWith(".item") }.orEmpty()
        if (manifests.isEmpty()) return emptyList()
        val art = covers(File(data, "Catalog\\catcache.bin"))
        val wide = covers(File(data, "Catalog\\catcache.bin"), WIDE)
        return manifests.mapNotNull { file ->
            val m = runCatching { json.parseToJsonElement(file.readText()).jsonObject }.getOrNull() ?: return@mapNotNull null
            if ((m["bIsIncompleteInstall"]?.jsonPrimitive?.booleanOrNull) == true) return@mapNotNull null
            val categories = (m["AppCategories"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }
            if (categories != null && "games" !in categories) return@mapNotNull null
            val app = m.str("AppName") ?: return@mapNotNull null
            val ns = m.str("CatalogNamespace") ?: m.str("MainGameCatalogNamespace") ?: ""
            val item = m.str("CatalogItemId") ?: m.str("MainGameCatalogItemId") ?: ""
            // An add-on installed into a game shares the game's folder; only the main game is listed.
            if (m.str("MainGameAppName")?.let { it != app } == true) return@mapNotNull null
            val folder = m.str("InstallLocation")?.let(::cleanPath)
            Installed(
                Store.EPIC, app, m.str("DisplayName") ?: app, folder,
                Launch.Link("com.epicgames.launcher://apps/$ns%3A$item%3A$app?action=launch&silent=true"),
                art = art[item],
                hero = wide[item],
                uninstall = Launch.Link("com.epicgames.launcher://apps/$ns%3A$item%3A$app?action=uninstall"),
                page = "com.epicgames.launcher://store/p/$app",
            )
        }
    }

    private val TALL = listOf("DieselGameBoxTall", "OfferImageTall", "DieselGameBox", "Thumbnail")
    private val WIDE = listOf("DieselGameBox", "OfferImageWide", "DieselStoreFrontWide")

    /** Catalogue item id to the URL of its first picture of [types] (tall covers by default). The cache is base64 JSON. */
    internal fun covers(file: File, types: List<String> = TALL): Map<String, String> = runCatching {
        val text = String(Base64.getMimeDecoder().decode(file.readBytes()), Charsets.UTF_8)
        json.parseToJsonElement(text).jsonArray.mapNotNull { e ->
            val o = e.jsonObject
            val id = o.str("id") ?: return@mapNotNull null
            val images = (o["keyImages"] as? JsonArray)?.map { it.jsonObject }.orEmpty()
            val url = types.firstNotNullOfOrNull { type ->
                images.firstOrNull { it.str("type") == type }?.str("url")
            } ?: return@mapNotNull null
            id to url
        }.toMap()
    }.getOrDefault(emptyMap())
}

/** GOG: Galaxy and offline installers both write a registry key per game. */
object GogScanner : Scanner {
    private const val ROOT = "HKLM\\SOFTWARE\\WOW6432Node\\GOG.com\\Games"

    override fun scan(machine: Machine): List<Installed> = machine.registry.children(ROOT).mapNotNull { id ->
        val v = machine.registry.values("$ROOT\\$id") ?: return@mapNotNull null
        // DLCs depend on their game and share its folder.
        if (!v["dependsOn"].isNullOrBlank()) return@mapNotNull null
        val folder = v["path"]?.let(::cleanPath) ?: return@mapNotNull null
        val exe = v["exe"]?.let(::cleanPath) ?: v["launchCommand"]?.let(::cleanPath)
        val gameId = v["gameID"] ?: id
        Installed(
            Store.GOG, gameId, v["gameName"] ?: v["GAMENAME"] ?: File(folder).name, folder,
            if (exe != null) Launch.Program(exe, v["launchParam"]?.takeIf { it.isNotBlank() }?.let(::splitArgs).orEmpty(), v["workingDir"]?.let(::cleanPath) ?: File(exe).parent)
            else Launch.Link("goggalaxy://openGameView/$gameId"),
            page = "https://www.gog.com/game/$gameId",
        )
    }
}

/** Riot: the Riot Client's product settings per game and patch line. */
object RiotScanner : Scanner {
    private val TITLES = mapOf("valorant" to "VALORANT", "league_of_legends" to "League of Legends", "bacon" to "Legends of Runeterra", "lion" to "2XKO")

    override fun scan(machine: Machine): List<Installed> {
        val riot = File(machine.programData, "Riot Games")
        val client = File(riot, "RiotClientInstalls.json").orNull()?.let { f ->
            runCatching { json.parseToJsonElement(f.readText()).jsonObject.str("rc_default") }.getOrNull()
        }?.let(::cleanPath) ?: return emptyList()
        return File(riot, "Metadata").listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { dir ->
            val product = dir.name.substringBefore('.')
            val patchline = dir.name.substringAfter('.', "live")
            if (product == "riot_client" || product == "Riot Client") return@mapNotNull null
            val settings = File(dir, "${dir.name}.product_settings.yaml").orNull() ?: return@mapNotNull null
            val folder = settings.readLines().firstNotNullOfOrNull { line ->
                line.trim().takeIf { it.startsWith("product_install_full_path:") }?.substringAfter(':')?.trim()?.trim('"')
            }?.let(::cleanPath) ?: return@mapNotNull null
            if (!File(folder).isDirectory) return@mapNotNull null
            Installed(
                Store.RIOT, dir.name, TITLES[product] ?: product.replace('_', ' ').replaceFirstChar { it.uppercase() }, folder,
                Launch.Program(client, listOf("--launch-product=$product", "--launch-patchline=$patchline")),
            )
        }
    }
}

/** Battle.net: its games' uninstall entries carry the product's uid, which names the launch code. */
object BattleNetScanner : Scanner {
    private val CODES = mapOf(
        "wow" to "WoW", "wow_classic" to "WoWC", "wow_classic_era" to "WoWC", "diablo3" to "D3", "fenris" to "Fen",
        "prometheus" to "Pro", "hs_beta" to "WTCG", "s2" to "S2", "s1" to "S1", "heroes" to "Hero", "w3" to "W3",
        "osi" to "OSI", "zeus" to "ZEUS", "viper" to "VIPR", "odin" to "ODIN", "lazarus" to "LAZR", "fore" to "FORE",
        "auks" to "AUKS", "anbs" to "ANBS", "rtro" to "RTRO", "wlby" to "WLBY", "gryphon" to "GRY",
    )

    /** A language suffix some uids carry ("diablo3_enus"); "hs_beta" keeps its own. */
    private val LOCALE = Regex("_(enus|engb|dede|eses|esmx|frfr|itit|kokr|plpl|ptbr|ptpt|ruru|zhcn|zhtw|jajp|thth|trtr|arsa)$")

    override fun scan(machine: Machine): List<Installed> {
        val entries = uninstallEntries(machine.registry)
        val app = entries.firstOrNull { it.second["DisplayName"] == "Battle.net" }?.second?.get("InstallLocation")?.let(::cleanPath)
            ?.let { File(it, "Battle.net.exe").path } ?: "C:\\Program Files (x86)\\Battle.net\\Battle.net.exe"
        return entries.mapNotNull { (_, v) ->
            val publisher = v["Publisher"].orEmpty()
            val uninstall = v["UninstallString"].orEmpty()
            if (!publisher.contains("Blizzard") || !uninstall.contains("--uid=")) return@mapNotNull null
            val uid = uninstall.substringAfter("--uid=").substringBefore(' ').trim('"')
            val product = uid.replace(LOCALE, "")
            if (product == "battle.net" || product == "bna") return@mapNotNull null
            val folder = v["InstallLocation"]?.let(::cleanPath)
            val code = CODES[product]
            Installed(
                Store.BATTLENET, product, v["DisplayName"] ?: product, folder,
                Launch.Program(app, if (code != null) listOf("--exec=launch $code") else emptyList()),
                uninstall = Launch.Program(app, listOf("--exec=uninstall $uid")),
            )
        }
    }
}

/** EA app: games' uninstall entries, with the offer id from the installer data in the game's folder. */
object EaScanner : Scanner {
    private val CONTENT_ID = Regex("<contentID>\\s*([^<\\s]+)\\s*</contentID>", RegexOption.IGNORE_CASE)

    override fun scan(machine: Machine): List<Installed> = uninstallEntries(machine.registry).mapNotNull { (name, v) ->
        if (v["Publisher"]?.contains("Electronic Arts") != true) return@mapNotNull null
        val folder = v["InstallLocation"]?.let(::cleanPath)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val data = File(folder, "__Installer\\installerdata.xml").orNull() ?: return@mapNotNull null
        val offer = CONTENT_ID.find(data.readText())?.groupValues?.get(1)
        Installed(
            Store.EA, offer ?: name, v["DisplayName"] ?: File(folder).name, folder,
            Launch.Link(if (offer != null) "origin2://game/launch?offerIds=$offer&autoDownload=1" else "origin2://library/open"),
        )
    }
}

/** Ubisoft Connect: one registry key per installed game; names from its uninstall entries. */
object UbisoftScanner : Scanner {
    private const val ROOT = "HKLM\\SOFTWARE\\WOW6432Node\\Ubisoft\\Launcher\\Installs"

    override fun scan(machine: Machine): List<Installed> {
        val ids = machine.registry.children(ROOT)
        if (ids.isEmpty()) return emptyList()
        val names = uninstallEntries(machine.registry).associate { (key, v) -> key to v["DisplayName"] }
        return ids.mapNotNull { id ->
            val folder = machine.registry.values("$ROOT\\$id")?.get("InstallDir")?.let(::cleanPath)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Installed(
                Store.UBISOFT, id, names["Uplay Install $id"] ?: File(folder).name, folder,
                Launch.Link("uplay://launch/$id/0"),
                uninstall = Launch.Link("uplay://uninstall/$id"),
            )
        }
    }
}

/** Xbox app and Microsoft Store games: each drive's Xbox games folder, and each game's `MicrosoftGame.config`. */
object XboxScanner : Scanner {
    private fun attr(tag: String, name: String): String? = Regex("\\b$name\\s*=\\s*\"([^\"]*)\"").find(tag)?.groupValues?.get(1)

    override fun scan(machine: Machine): List<Installed> {
        val configs = machine.drives.flatMap { drive -> gamingRoots(drive) }.flatMap { root ->
            root.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { dir -> File(dir, "Content\\MicrosoftGame.config").orNull()?.let { dir to it } }
        }
        if (configs.isEmpty()) return emptyList()
        val families by lazy { machine.packages() }
        return configs.mapNotNull { (dir, config) ->
            val text = config.readText()
            val identity = Regex("<Identity\\b[^>]*>").find(text)?.value ?: return@mapNotNull null
            val name = attr(identity, "Name") ?: return@mapNotNull null
            val shell = Regex("<ShellVisuals\\b[^>]*>").find(text)?.value
            val title = shell?.let { attr(it, "DefaultDisplayName") }?.takeIf { !it.startsWith("ms-resource:") } ?: dir.name
            val app = Regex("<Executable\\b[^>]*>").find(text)?.value?.let { attr(it, "Id") } ?: "Game"
            val family = families[name]
            val exe = Regex("<Executable\\b[^>]*>").find(text)?.value?.let { attr(it, "Name") }
            Installed(
                Store.XBOX, name, title, File(dir, "Content").path,
                if (family != null) Launch.Program("explorer.exe", listOf("shell:AppsFolder\\$family!$app"))
                else Launch.Program(File(File(dir, "Content"), exe ?: "gamelaunchhelper.exe").path),
            )
        }
    }

    /** `.GamingRoot` names the folder (UTF-16, after an 8-byte header); `XboxGames` is the default. */
    private fun gamingRoots(drive: File): List<File> {
        val named = File(drive, ".GamingRoot").orNull()?.let { f ->
            runCatching {
                val b = f.readBytes()
                String(b, 8, b.size - 8, Charsets.UTF_16LE).split('\u0000').filter { it.isNotBlank() }.map { File(drive, it.trim('\\')) }
            }.getOrNull()
        }.orEmpty()
        return (named + File(drive, "XboxGames")).distinctBy { it.path.lowercase() }.filter { it.isDirectory }
    }
}

/** Splits a command line into arguments, keeping quoted parts whole. */
fun splitArgs(text: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var quoted = false
    var any = false
    for (c in text) {
        when {
            c == '"' -> { quoted = !quoted; any = true }
            c.isWhitespace() && !quoted -> { if (any || cur.isNotEmpty()) out += cur.toString(); cur.clear(); any = false }
            else -> cur.append(c)
        }
    }
    if (any || cur.isNotEmpty()) out += cur.toString()
    return out
}

/** Every store this app reads, in the order they are shown. */
val SCANNERS: Map<Store, Scanner> = linkedMapOf(
    Store.STEAM to SteamScanner, Store.EPIC to EpicScanner, Store.GOG to GogScanner, Store.RIOT to RiotScanner,
    Store.BATTLENET to BattleNetScanner, Store.EA to EaScanner, Store.UBISOFT to UbisoftScanner, Store.XBOX to XboxScanner,
)
