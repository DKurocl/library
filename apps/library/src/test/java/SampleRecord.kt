package ua.olex.library

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ua.olex.family.Messages
import ua.olex.library.core.Day
import ua.olex.library.core.Edit
import ua.olex.library.core.Kind
import ua.olex.library.core.Library
import ua.olex.library.core.Progress
import ua.olex.library.core.ProgressUnit
import ua.olex.library.core.Status
import ua.olex.library.core.androidDriver

/** The day every test lives on, so renders and counts never change with the calendar. */
val TODAY = Day(2026, 12, 17)

val SETTINGS = SettingsActions({}, {}, {}, "42")

/** A record in memory whose changes run at once on the calling thread. Ids are item-1, item-2, ... in order of creation. */
fun testModel(context: Context, fill: Library.() -> Unit = {}): RecordModel {
    var clock = 1_800_000_000_000L
    var next = 0
    val library = Library(androidDriver(context, null), "test", { clock++ }, { "item-${++next}" })
    library.fill()
    return RecordModel({ library }, Dispatchers.Unconfined, CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }
}

/** A lived-in record: something of every kind, things under way, finishes this year and before. */
fun Library.sample() {
    val wilds = add(Kind.GAME, "Outer Wilds", Edit.Creator("Mobius Digital"), Edit.Year(2019), Edit.Rating(5),
        Edit.SetProgress(Progress(ProgressUnit.MINUTES, 1500)))
    finish(wilds, Day(2026, 6, 1))
    add(Kind.BOOK, "Piranesi", Edit.Creator("Susanna Clarke"), Edit.Year(2020), Edit.SetStatus(Status.ACTIVE),
        Edit.SetProgress(Progress(ProgressUnit.PAGES, 120)), Edit.Started(Day(2026, 12, 2)))
    add(Kind.ANIME, "Frieren", Edit.Creator("Madhouse"), Edit.Year(2023), Edit.SetStatus(Status.ACTIVE),
        Edit.SetProgress(Progress(ProgressUnit.EPISODES, 12)))
    val days = add(Kind.FILM, "Perfect Days", Edit.Creator("Wim Wenders"), Edit.Year(2023), Edit.Rating(4))
    finish(days, Day(2026, 12, 1))
    add(Kind.MANGA, "Vinland Saga", Edit.Creator("Makoto Yukimura"))
    val saga = add(Kind.COMIC, "Saga", Edit.Creator("Brian K. Vaughan"), Edit.Rating(5))
    finish(saga, Day(2025, 8, 20))
    add(Kind.SHOW, "Severance", Edit.Year(2022), Edit.SetStatus(Status.DROPPED))
    val hand = add(Kind.BOOK, "The Left Hand of Darkness", Edit.Creator("Ursula K. Le Guin"), Edit.Year(1969), Edit.Rating(5),
        Edit.Notes("Winter, and the long walk across the ice."))
    finish(hand, Day(2019, 2, 3))
    finish(hand, Day(2026, 3, 10))
}

fun messages() = Messages()

/** The id of the item called [title]. */
fun RecordModel.idOf(title: String): String =
    ((items as ua.olex.family.Load.Ready).value).first { it.title == title }.id
