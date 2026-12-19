package ua.olex.library.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/** Runs a suspending test whose web answers at once (no library needed for that). */
private fun runTest(block: suspend () -> Unit) {
    var result: Result<Unit>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
    checkNotNull(result) { "The test suspended" }.getOrThrow()
}

/** The catalogue clients against responses recorded from the real services ([Recorded]). */
class CataloguesTest {
    private class Replay(private val answers: Map<String, String>) : Web {
        val asked = mutableListOf<String>()
        override suspend fun get(url: String): String = answer(url)
        override suspend fun postJson(url: String, body: String): String = answer("$url $body")
        private fun answer(request: String): String {
            asked += request
            return answers.entries.first { request.contains(it.key) }.value
        }
    }

    @Test fun steamFindsTheGameAndItsDeveloperAndYear() = runTest {
        val web = Replay(mapOf("storesearch" to Recorded.STEAM_SEARCH, "appdetails" to Recorded.STEAM_DETAILS))
        val store = SteamStore(web)
        val found = store.search("outer wilds")
        assertEquals("Outer Wilds", found.first().title)
        assertEquals("753640", found.first().id)
        assertEquals("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/753640/library_600x900.jpg", found.first().coverUrl)
        assertTrue(web.asked.first().contains("term=outer%20wilds"))
        val full = store.complete(found.first())
        assertEquals("Mobius Digital", full.creator)
        assertEquals(2020, full.year)
        assertEquals(listOf(Edit.Year(2020), Edit.Creator("Mobius Digital"), Edit.ExternalId("steam", "753640")), full.edits())
    }

    @Test fun openLibraryGivesAuthorYearPagesAndCover() = runTest {
        val found = OpenLibrary(Replay(mapOf("openlibrary.org" to Recorded.OPEN_LIBRARY))).search("piranesi").first()
        assertEquals(Found(Kind.BOOK, "Piranesi", 2020, "Susanna Clarke", "https://covers.openlibrary.org/b/id/10226290-L.jpg",
            "openlibrary", "OL20893680W", Progress(ProgressUnit.PAGES, 272)), found)
    }

    @Test fun aniListPrefersTheEnglishTitleAndCountsEpisodesOrChapters() = runTest {
        val anime = AniList(Replay(mapOf("anilist" to Recorded.ANILIST_ANIME)), Kind.ANIME).search("frieren")
        assertEquals("Frieren: Beyond Journey\u2019s End", anime.first().title)
        assertEquals("MADHOUSE", anime.first().creator)
        assertEquals(Progress(ProgressUnit.EPISODES, 28), anime.first().length)
        assertEquals(2023, anime.first().year)
        assertEquals("Sousou no Frieren 3rd Season", anime[1].title)
        assertEquals(null, anime[1].length)
        val manga = AniList(Replay(mapOf("anilist" to Recorded.ANILIST_MANGA)), Kind.MANGA).search("vinland").first()
        assertEquals("Vinland Saga", manga.title)
        assertEquals("Makoto Yukimura", manga.creator)
        assertEquals(Progress(ProgressUnit.CHAPTERS, 224), manga.length)
    }

    @Test fun aniListSendsOnlyTheWordsAndTheType() = runTest {
        val web = Replay(mapOf("anilist" to Recorded.ANILIST_MANGA))
        AniList(web, Kind.MANGA).search("  vinland ")
        assertTrue(web.asked.single().contains("\"variables\":{\"s\":\"vinland\",\"t\":\"MANGA\"}"))
    }

    @Test fun wordsAreEscapedForTheAddress() {
        assertEquals("caf%C3%A9%20%26%20co", Catalogues.encode(" café & co "))
    }

    @Test fun kindsWithoutAFreeCatalogueHaveNone() {
        val web = Replay(emptyMap())
        assertEquals(listOf(Kind.COMIC, Kind.FILM, Kind.SHOW), Kind.entries.filter { Catalogues.forKind(it, web) == null })
    }
}
