package ua.olex.library.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** The network as the catalogues need it; each app gives its own. Only the searched words or an id ever leave the device. */
interface Web {
    suspend fun get(url: String): String
    suspend fun postJson(url: String, body: String): String
}

/** A match in a public catalogue, ready to become an item: its words, where its cover is, and its id there. */
data class Found(
    val kind: Kind,
    val title: String,
    val year: Int?,
    val creator: String?,
    /** Where the cover picture can be fetched; the app keeps the picture itself, by its hash. */
    val coverUrl: String?,
    /** The catalogue and its id, kept as an external id ("steam" to "753640"). */
    val source: String,
    val id: String,
    val length: Progress? = null,
) {
    /** The edits that make a new item of this match; the cover is added once its picture is kept. */
    fun edits(): List<Edit> = listOfNotNull(
        year?.takeIf { it in 1000..9999 }?.let { Edit.Year(it) },
        creator?.let { Edit.Creator(it) },
        length?.let { Edit.Length(it) },
        Edit.ExternalId(source, id),
    )
}

/** A search over one public catalogue for one kind. */
interface Catalogue {
    /** The catalogue's name as the app shows it: "Steam", "Open Library", "AniList". */
    val name: String
    suspend fun search(query: String): List<Found>
    /** Fills in what a search result leaves out (a Steam game's developer and year); the result as it is when nothing is missing. */
    suspend fun complete(found: Found): Found = found
}

/** The catalogues that need no key, by kind. Comics (Comic Vine) and films and shows (TMDB) need the owner's key. */
object Catalogues {
    fun forKind(kind: Kind, web: Web): Catalogue? = when (kind) {
        Kind.GAME -> SteamStore(web)
        Kind.BOOK -> OpenLibrary(web)
        Kind.ANIME -> AniList(web, Kind.ANIME)
        Kind.MANGA -> AniList(web, Kind.MANGA)
        Kind.COMIC, Kind.FILM, Kind.SHOW -> null
    }

    internal val json = Json { ignoreUnknownKeys = true }
    internal fun encode(text: String): String = buildString {
        text.trim().encodeToByteArray().forEach { b ->
            val c = b.toInt() and 0xff
            if (c.toChar().isLetterOrDigit() && c < 128 || c.toChar() in "-_.~") append(c.toChar()) else append('%').append(HEX[c shr 4]).append(HEX[c and 15])
        }
    }
    private const val HEX = "0123456789ABCDEF"
}

private val JsonElement?.obj: JsonObject? get() = this as? JsonObject
private val JsonElement?.text: String? get() = (this as? JsonPrimitive)?.takeIf { this !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }
private val JsonElement?.int: Int? get() = (this as? JsonPrimitive)?.intOrNull
private val JsonElement?.list: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()

/** Steam's public store search; the portrait library art is the cover, and the app's details give the developer and year. */
class SteamStore(private val web: Web) : Catalogue {
    override val name = "Steam"

    override suspend fun search(query: String): List<Found> {
        if (query.isBlank()) return emptyList()
        val root = Catalogues.json.parseToJsonElement(web.get("$STORE/api/storesearch/?term=${Catalogues.encode(query)}&l=english&cc=US"))
        return root.obj?.get("items").list.mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            if (o["type"].text != "app") return@mapNotNull null
            val id = o["id"].int ?: return@mapNotNull null
            val title = o["name"].text ?: return@mapNotNull null
            Found(Kind.GAME, title, null, null, art(id), "steam", id.toString())
        }
    }

    override suspend fun complete(found: Found): Found {
        val root = Catalogues.json.parseToJsonElement(web.get("$STORE/api/appdetails?appids=${found.id}&l=english&cc=US"))
        val data = root.obj?.get(found.id).obj?.takeIf { it["success"] == JsonPrimitive(true) }?.get("data").obj ?: return found
        val developer = data["developers"].list.firstOrNull().text
        val year = data["release_date"].obj?.get("date").text?.let { YEAR.find(it)?.value?.toInt() }
        return found.copy(creator = developer ?: found.creator, year = year ?: found.year)
    }

    private companion object {
        const val STORE = "https://store.steampowered.com"
        val YEAR = Regex("\\b(1[0-9]|20)[0-9]{2}\\b")
        fun art(id: Int) = "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/$id/library_600x900.jpg"
    }
}

/** Open Library's search: the first edition year, the authors, the median page count and the large cover. */
class OpenLibrary(private val web: Web) : Catalogue {
    override val name = "Open Library"

    override suspend fun search(query: String): List<Found> {
        if (query.isBlank()) return emptyList()
        val url = "https://openlibrary.org/search.json?q=${Catalogues.encode(query)}" +
            "&fields=key,title,author_name,first_publish_year,cover_i,number_of_pages_median&limit=20"
        val root = Catalogues.json.parseToJsonElement(web.get(url))
        return root.obj?.get("docs").list.mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            val key = o["key"].text?.substringAfterLast('/') ?: return@mapNotNull null
            val title = o["title"].text ?: return@mapNotNull null
            Found(Kind.BOOK, title, o["first_publish_year"].int, o["author_name"].list.firstOrNull().text,
                o["cover_i"].int?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" }, "openlibrary", key,
                o["number_of_pages_median"].int?.takeIf { it > 0 }?.let { Progress(ProgressUnit.PAGES, it) })
        }
    }
}

/** AniList's GraphQL search for anime or manga: the English title when there is one, the main studio or the author, the length. */
class AniList(private val web: Web, private val kind: Kind) : Catalogue {
    init { require(kind == Kind.ANIME || kind == Kind.MANGA) { "AniList has anime and manga" } }
    override val name = "AniList"

    override suspend fun search(query: String): List<Found> {
        if (query.isBlank()) return emptyList()
        val body = buildJsonObject {
            put("query", QUERY)
            put("variables", buildJsonObject {
                put("s", query.trim())
                put("t", if (kind == Kind.ANIME) "ANIME" else "MANGA")
            })
        }
        val root = Catalogues.json.parseToJsonElement(web.postJson("https://graphql.anilist.co", body.toString()))
        return root.obj?.get("data").obj?.get("Page").obj?.get("media").list.mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            val id = o["id"].int ?: return@mapNotNull null
            val names = o["title"].obj
            val title = names?.get("english").text ?: names?.get("romaji").text ?: return@mapNotNull null
            val creator = if (kind == Kind.ANIME) o["studios"].obj?.get("nodes").list.firstOrNull().obj?.get("name").text
            else o["staff"].obj?.get("nodes").list.firstOrNull().obj?.get("name").obj?.get("full").text
            val length = if (kind == Kind.ANIME) o["episodes"].int?.let { Progress(ProgressUnit.EPISODES, it) }
            else o["chapters"].int?.let { Progress(ProgressUnit.CHAPTERS, it) } ?: o["volumes"].int?.let { Progress(ProgressUnit.VOLUMES, it) }
            Found(kind, title, o["startDate"].obj?.get("year").int, creator, o["coverImage"].obj?.get("extraLarge").text,
                "anilist", id.toString(), length?.takeIf { it.amount > 0 })
        }
    }

    private companion object {
        const val QUERY = "query(\$s:String,\$t:MediaType){Page(perPage:20){media(search:\$s,type:\$t,isAdult:false,sort:SEARCH_MATCH)" +
            "{id title{english romaji} startDate{year} coverImage{extraLarge} episodes chapters volumes format " +
            "studios(isMain:true){nodes{name}} staff(perPage:1,sort:RELEVANCE){nodes{name{full}}}}}}"
    }
}
