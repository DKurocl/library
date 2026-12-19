package ua.olex.library

import kotlinx.coroutines.Dispatchers
import ua.olex.family.Messages
import ua.olex.library.core.Catalogue
import ua.olex.library.core.Day
import ua.olex.library.core.Edit
import ua.olex.library.core.Found
import ua.olex.library.core.Kind
import ua.olex.library.core.Library
import ua.olex.library.core.Progress
import ua.olex.library.core.ProgressUnit
import ua.olex.library.core.Status

/*
 * The record, catalogue and covers both apps' tests use. Each app's tests add fakeCover (its platform's drawing),
 * testCovers and testModel (its platform's storage).
 */

/** The day every test lives on, so renders and counts never change with the calendar. */
val TODAY = Day(2026, 12, 17)

private fun Library.withCover(covers: CoverStore?, title: String, top: Long, bottom: Long): Array<Edit> =
    if (covers == null) emptyArray() else arrayOf(Edit.Cover(covers.put(fakeCover(title, top.toInt(), bottom.toInt()))))

/** A lived-in record: something of every kind, things under way, finishes this year and before; covers on all but one. */
fun Library.sample(covers: CoverStore? = null) {
    val wilds = add(Kind.GAME, "Outer Wilds", Edit.Creator("Mobius Digital"), Edit.Year(2019), Edit.Rating(5),
        Edit.SetProgress(Progress(ProgressUnit.MINUTES, 1500)), *withCover(covers, "Outer Wilds", 0xFFE8833A, 0xFF1B2A4A))
    finish(wilds, Day(2026, 6, 1))
    add(Kind.BOOK, "Piranesi", Edit.Creator("Susanna Clarke"), Edit.Year(2020), Edit.SetStatus(Status.ACTIVE),
        Edit.SetProgress(Progress(ProgressUnit.PAGES, 120)), Edit.Length(Progress(ProgressUnit.PAGES, 272)), Edit.Started(Day(2026, 12, 2)),
        *withCover(covers, "Piranesi", 0xFF3C8D93, 0xFF14213D))
    add(Kind.ANIME, "Frieren", Edit.Creator("Madhouse"), Edit.Year(2023), Edit.SetStatus(Status.ACTIVE),
        Edit.SetProgress(Progress(ProgressUnit.EPISODES, 12)), Edit.Length(Progress(ProgressUnit.EPISODES, 28)),
        *withCover(covers, "Frieren", 0xFF8EC5E8, 0xFF5B4B8A))
    val days = add(Kind.FILM, "Perfect Days", Edit.Creator("Wim Wenders"), Edit.Year(2023), Edit.Rating(4),
        *withCover(covers, "Perfect Days", 0xFF6A994E, 0xFF1F2E1A))
    finish(days, Day(2026, 12, 1))
    add(Kind.MANGA, "Vinland Saga", Edit.Creator("Makoto Yukimura"), Edit.Length(Progress(ProgressUnit.CHAPTERS, 224)),
        *withCover(covers, "Vinland Saga", 0xFF9A8C7A, 0xFF5C1A1A))
    val saga = add(Kind.COMIC, "Saga", Edit.Creator("Brian K. Vaughan"), Edit.Rating(5), *withCover(covers, "Saga", 0xFFD1495B, 0xFF1A0E22))
    finish(saga, Day(2025, 8, 20))
    add(Kind.SHOW, "Severance", Edit.Year(2022), Edit.SetStatus(Status.DROPPED))
    val hand = add(Kind.BOOK, "The Left Hand of Darkness", Edit.Creator("Ursula K. Le Guin"), Edit.Year(1969), Edit.Rating(5),
        Edit.Notes("Winter, and the long walk across the ice."), *withCover(covers, "The Left Hand of Darkness", 0xFFCFE3EE, 0xFF3D5A80))
    finish(hand, Day(2019, 2, 3))
    finish(hand, Day(2026, 3, 10))
}

/** What the test catalogue finds for a book: matches with made-up covers behind test:// addresses. */
val FOUND_BOOKS = listOf(
    Found(Kind.BOOK, "Piranesi", 2020, "Susanna Clarke", "test://piranesi", "openlibrary", "OL20893680W", Progress(ProgressUnit.PAGES, 272)),
    Found(Kind.BOOK, "Jonathan Strange & Mr Norrell", 2004, "Susanna Clarke", "test://strange", "openlibrary", "OL45883W"),
    Found(Kind.BOOK, "The Ladies of Grace Adieu", 2006, "Susanna Clarke", "test://ladies", "openlibrary", "OL45884W"),
    Found(Kind.BOOK, "The Dark Brain of Piranesi", 1984, "Marguerite Yourcenar", null, "openlibrary", "OL15088155W"),
)

private val fakeArt = mapOf(
    "test://piranesi" to fakeCover("Piranesi", 0xFF3C8D93.toInt(), 0xFF14213D.toInt()),
    "test://strange" to fakeCover("Jonathan Strange & Mr Norrell", 0xFF2B2D42.toInt(), 0xFF8D99AE.toInt()),
    "test://ladies" to fakeCover("The Ladies of Grace Adieu", 0xFFB5838D.toInt(), 0xFF6D6875.toInt()),
)

/** Catalogues for books and games that answer from [FOUND_BOOKS] at once; the other kinds have none, as without keys. */
fun testFinder(): Finder {
    val books = object : Catalogue {
        override val name = "Open Library"
        override suspend fun search(query: String) = FOUND_BOOKS.filter { f -> query.trim().split(' ').all { f.title.contains(it, ignoreCase = true) || f.creator.orEmpty().contains(it, ignoreCase = true) } }
    }
    val games = object : Catalogue {
        override val name = "Steam"
        override suspend fun search(query: String) = emptyList<Found>()
    }
    return Finder({ kind -> when (kind) { Kind.BOOK -> books; Kind.GAME -> games; else -> null } },
        { url -> fakeArt[url] ?: error("No picture at $url") }, Dispatchers.Unconfined)
}

fun messages() = Messages()

/** The id of the item called [title]. */
fun RecordModel.idOf(title: String): String =
    ((items as ua.olex.family.Load.Ready).value).first { it.title == title }.id
