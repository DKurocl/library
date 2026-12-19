package ua.olex.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import ua.olex.family.ButtonKind
import ua.olex.family.ChoicePage
import ua.olex.family.ConnectedChoice
import ua.olex.family.CoverHeader
import ua.olex.family.FlatProgress
import ua.olex.family.FamilyButton
import ua.olex.family.FamilyDatePickerDialog
import ua.olex.family.FamilyDialog
import ua.olex.family.FamilyGroup
import ua.olex.family.FamilyMenu
import ua.olex.family.FamilyRow
import ua.olex.family.Messages
import ua.olex.family.PageScaffold
import ua.olex.family.RowPlace
import ua.olex.library.core.Day
import ua.olex.library.core.Edit
import ua.olex.library.core.Item
import ua.olex.library.core.Kind
import ua.olex.library.core.Library
import ua.olex.library.core.Progress
import ua.olex.library.core.ProgressUnit
import ua.olex.library.core.describe
import ua.olex.library.core.fraction
import ua.olex.library.core.lengthLabel
import ua.olex.library.core.progressLine
import ua.olex.library.core.display
import ua.olex.library.core.label
import ua.olex.library.core.statusLabel
import ua.olex.library.core.Status as ItemStatus

/** Runs a change and says so when it fails; [done] names what happened when that is worth a message. */
private fun RecordModel.act(messages: Messages, done: String? = null, change: Library.() -> Unit) =
    run(change) { result -> result.fold({ done?.let(messages::show) }, { messages.show(it.message ?: "Could not save that") }) }

private fun Day.epochDay(): Long = LocalDate.of(year, month, day).toEpochDay()
private fun dayOf(epochDay: Long): Day = LocalDate.ofEpochDay(epochDay).let { Day(it.year, it.monthValue, it.dayOfMonth) }

/** What the creator is called for each kind. */
private val Kind.creatorLabel: String get() = when (this) {
    Kind.GAME, Kind.ANIME -> "Studio"
    Kind.BOOK, Kind.MANGA, Kind.COMIC -> "Author"
    Kind.FILM -> "Director"
    Kind.SHOW -> "Creator"
}

@Composable
internal fun ItemPage(item: Item, today: Day, model: RecordModel, messages: Messages, back: () -> Unit, open: (String) -> Unit,
    leave: (text: String, action: String, onAction: () -> Unit) -> Unit) {
    var dialog by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    var finishMenu by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val finished = item.kind.label(ItemStatus.FINISHED)
    val desk = LocalGameDesk.current
    val game = item.kind == Kind.GAME && desk != null
    PageScaffold(item.kind.label, back, overflow = { menu = true }, wide = game, actions = {
        Box {
            FamilyMenu(menu, { menu = false }, listOf("Delete")) {
                menu = false
                val id = item.id
                model.run({ delete(id) }) { result ->
                    result.onSuccess { leave("${item.title} deleted", "Undo") { model.act(messages) { restore(id) } } }.onFailure { messages.show(it.message ?: "Could not delete that") }
                }
            }
        }
    }) {
        val art = cover(item.cover)
        val line = item.progressLine()
        // The record's own groups: under the header on a phone, beside the game's tools on the PC.
        val groups: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ItemGroups(item, open, finishMenu, { finishMenu = it }, { dialog = it }, { done, change -> model.act(messages, done, change) })
            }
        }
        if (game) desk!!.GameSection(item, open, groups)
        else CoverHeader(art.image, item.title, null, listOfNotNull(item.creator, item.year?.toString(), item.length?.lengthLabel()),
            pending = art.pending, below = if (line == null) null else {
                {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        item.fraction?.let { FlatProgress(it) }
                        Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            })
        if (!game) groups()
    }
    val close = { dialog = null }
    val shown = dialog
    when {
        shown == "title" -> TextDialog("Title", "Title", item.title, close, required = true) { model.act(messages) { edit(item.id, Edit.Title(it)) } }
        shown == "creator" -> TextDialog(item.kind.creatorLabel, item.kind.creatorLabel, item.creator.orEmpty(), close) {
            model.act(messages) { edit(item.id, Edit.Creator(it)) }
        }
        shown == "year" -> TextDialog("Year", "Year", item.year?.toString().orEmpty(), close, digits = true, valid = { it.isEmpty() || it.toIntOrNull() in 1000..9999 }) {
            model.act(messages) { edit(item.id, Edit.Year(it.toIntOrNull())) }
        }
        shown == "notes" -> TextDialog("Notes", "Notes", item.notes, close, multiline = true) { model.act(messages) { edit(item.id, Edit.Notes(it)) } }
        shown == "progress" -> ProgressDialog(item, close) { model.act(messages) { edit(item.id, Edit.SetProgress(it)) } }
        shown == "length" -> LengthDialog(item, close) { model.act(messages) { edit(item.id, Edit.Length(it)) } }
        shown == "started" -> FamilyDatePickerDialog((item.started ?: today).epochDay(), close, { epochDay ->
            close()
            model.act(messages) { edit(item.id, Edit.Started(dayOf(epochDay))) }
        }, title = "Started")
        shown == "finish" -> FamilyDatePickerDialog(today.epochDay(), close, { epochDay ->
            close()
            model.act(messages, "Counted as ${finished.lowercase()}") { finish(item.id, dayOf(epochDay)) }
        }, title = finished)
        shown != null && shown.startsWith("finish:") -> {
            val finish = item.finishes.firstOrNull { it.id == shown.removePrefix("finish:") }
            if (finish == null) LaunchedEffect(shown) { close() }
            else FamilyDatePickerDialog(finish.day.epochDay(), close, { epochDay ->
                close()
                model.act(messages) { moveFinish(finish.id, dayOf(epochDay)) }
            }, title = finished)
        }
    }
}

private fun stars(n: Int) = if (n == 1) "1 star" else "$n stars"

@Composable
internal fun StatusPage(item: Item, today: Day, model: RecordModel, messages: Messages, back: () -> Unit) {
    val statuses = item.kind.statuses
    ChoicePage("Status", statuses.map(item.kind::label), statuses.indexOf(item.status), back) { i ->
        val status = statuses[i]
        // Finished with no finish yet counts today, so the year sees it; a later date is one tap on the finish.
        if (status == ItemStatus.FINISHED && item.finishes.isEmpty()) model.act(messages, "Counted today") { finish(item.id, today) }
        else model.act(messages) { edit(item.id, Edit.SetStatus(status)) }
    }
}

@Composable
internal fun RatingPage(item: Item, model: RecordModel, messages: Messages, back: () -> Unit) {
    ChoicePage("Rating", listOf("Not rated") + (1..5).map(::stars), item.rating ?: 0, back) { i ->
        model.act(messages) { edit(item.id, Edit.Rating(i.takeIf { it > 0 })) }
    }
}

/** One text value in the family dialog. Saving closes it; [valid] guards what may be saved. */
@Composable
internal fun TextDialog(
    title: String, label: String, initial: String, onDismiss: () -> Unit, required: Boolean = false, digits: Boolean = false,
    multiline: Boolean = false, confirm: String = "Save", valid: (String) -> Boolean = { true }, onSave: (String) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(initial) }
    val requester = remember { FocusRequester() }
    val text = draft.trim()
    FamilyDialog(title = title, onDismiss = onDismiss,
        content = {
            OutlinedTextField(draft, { draft = if (digits) it.filter(Char::isDigit).take(4) else it },
                Modifier.fillMaxWidth().focusRequester(requester), label = { Text(label) }, singleLine = !multiline,
                minLines = if (multiline) 3 else 1,
                keyboardOptions = KeyboardOptions(
                    capitalization = if (digits) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
                    keyboardType = if (digits) KeyboardType.Number else KeyboardType.Text,
                ))
        },
        confirmButton = {
            FamilyButton(confirm, {
                onDismiss()
                onSave(text)
            }, enabled = (!required || text.isNotEmpty()) && valid(text) && text != initial.trim())
        },
        dismissButton = { FamilyButton("Cancel", onDismiss, kind = ButtonKind.TEXT) })
    LaunchedEffect(Unit) { requester.requestFocus() }
}

/** Progress in one of the kind's units; a game is entered in hours and kept in minutes. Empty clears it. */
@Composable
private fun ProgressDialog(item: Item, onDismiss: () -> Unit, onSave: (Progress?) -> Unit) {
    val units = item.kind.progressUnits.toList()
    var unit by rememberSaveable { mutableIntStateOf(item.progress?.let { units.indexOf(it.unit) }?.coerceAtLeast(0) ?: 0) }
    var draft by rememberSaveable {
        mutableStateOf(item.progress?.let { if (it.unit == ProgressUnit.MINUTES) hours(it.amount) else it.amount.toString() }.orEmpty())
    }
    val requester = remember { FocusRequester() }
    val chosen = units[unit]
    val value: Progress? = draft.trim().takeIf { it.isNotEmpty() }?.let { text ->
        val amount = if (chosen == ProgressUnit.MINUTES) text.replace(',', '.').toDoubleOrNull()?.let { (it * 60).toInt() } else text.toIntOrNull()
        amount?.let { runCatching { Progress(chosen, it) }.getOrNull() }
    }
    val ok = draft.isBlank() || value != null
    FamilyDialog(title = "Progress", onDismiss = onDismiss,
        content = {
            Column {
                if (units.size > 1) ConnectedChoice(units.map { it.label }, unit, { unit = it })
                OutlinedTextField(draft, { draft = it.filter { c -> c.isDigit() || (chosen == ProgressUnit.MINUTES && (c == '.' || c == ',')) }.take(7) },
                    Modifier.fillMaxWidth().focusRequester(requester), label = { Text(chosen.label) }, singleLine = true,
                    isError = !ok, keyboardOptions = KeyboardOptions(keyboardType = if (chosen == ProgressUnit.MINUTES) KeyboardType.Decimal else KeyboardType.Number))
            }
        },
        confirmButton = {
            FamilyButton("Save", {
                onDismiss()
                onSave(value)
            }, enabled = ok && value != item.progress)
        },
        dismissButton = { FamilyButton("Cancel", onDismiss, kind = ButtonKind.TEXT) })
    LaunchedEffect(Unit) { requester.requestFocus() }
}

/** The units a kind's whole length is counted in: never minutes played or percent. */
private fun lengthUnits(kind: Kind) = kind.progressUnits.filter { it != ProgressUnit.MINUTES && it != ProgressUnit.PERCENT }

/** How long the whole thing is, in one of the kind's countable units. Empty clears it. */
@Composable
private fun LengthDialog(item: Item, onDismiss: () -> Unit, onSave: (Progress?) -> Unit) {
    val units = lengthUnits(item.kind)
    var unit by rememberSaveable { mutableIntStateOf(item.length?.let { units.indexOf(it.unit) }?.coerceAtLeast(0) ?: 0) }
    var draft by rememberSaveable { mutableStateOf(item.length?.amount?.toString().orEmpty()) }
    val requester = remember { FocusRequester() }
    val chosen = units[unit]
    val value = draft.trim().toIntOrNull()?.takeIf { it in 1..1_000_000 }?.let { Progress(chosen, it) }
    val ok = draft.isBlank() || value != null
    FamilyDialog(title = "Length", onDismiss = onDismiss,
        content = {
            Column {
                if (units.size > 1) ConnectedChoice(units.map { it.label }, unit, { unit = it })
                OutlinedTextField(draft, { draft = it.filter(Char::isDigit).take(7) }, Modifier.fillMaxWidth().focusRequester(requester),
                    label = { Text(chosen.label) }, singleLine = true, isError = !ok, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        },
        confirmButton = {
            FamilyButton("Save", {
                onDismiss()
                onSave(value)
            }, enabled = ok && value != item.length)
        },
        dismissButton = { FamilyButton("Cancel", onDismiss, kind = ButtonKind.TEXT) })
    LaunchedEffect(Unit) { requester.requestFocus() }
}

private fun hours(minutes: Int): String = if (minutes % 60 == 0) (minutes / 60).toString() else "%.1f".format(java.util.Locale.ROOT, minutes / 60.0)

/** The record's groups of an item's page: status and rating, finishes, details. Dialogs open through [setDialog]. */
@Composable
private fun ItemGroups(item: Item, open: (String) -> Unit, finishMenu: String?, setFinishMenu: (String?) -> Unit, setDialog: (String) -> Unit,
    act: (String?, Library.() -> Unit) -> Unit) {
    val finished = item.kind.label(ItemStatus.FINISHED)
    FamilyGroup(null, listOfNotNull<@Composable (RowPlace) -> Unit>(
        { place -> FamilyRow(place, "Status", item.statusLabel) { open("item/${item.id}/status") } },
        { place -> FamilyRow(place, "Rating", item.rating?.let { stars(it) } ?: "Not rated") { open("item/${item.id}/rating") } },
        if (item.kind.progressUnits.isEmpty()) null
        else { place -> FamilyRow(place, "Progress", item.progress?.describe() ?: "Not set") { setDialog("progress") } },
        { place -> FamilyRow(place, "Started", item.started?.display() ?: "Not set") { setDialog("started") } },
    ))
    FamilyGroup("Finishes", item.finishes.reversed().map<_, @Composable (RowPlace) -> Unit> { finish ->
        { place ->
            Box {
                FamilyRow(place, finish.day.display(), null) { setFinishMenu(finish.id) }
                FamilyMenu(finishMenu == finish.id, { setFinishMenu(null) }, listOf("Change date", "Remove")) { choice ->
                    setFinishMenu(null)
                    if (choice == 0) setDialog("finish:${finish.id}")
                    else act("Finish removed") { removeFinish(finish.id) }
                }
            }
        }
    } + { place ->
        FamilyRow(place, "Add a finish", if (item.finishes.isEmpty()) "Mark it ${finished.lowercase()}" else "Count it again") { setDialog("finish") }
    })
    FamilyGroup("Details", listOfNotNull<@Composable (RowPlace) -> Unit>(
        { place -> FamilyRow(place, "Title", item.title) { setDialog("title") } },
        { place -> FamilyRow(place, item.kind.creatorLabel, item.creator ?: "Not set") { setDialog("creator") } },
        { place -> FamilyRow(place, "Year", item.year?.toString() ?: "Not set") { setDialog("year") } },
        if (lengthUnits(item.kind).isEmpty()) null
        else { place -> FamilyRow(place, "Length", item.length?.lengthLabel() ?: "Not set") { setDialog("length") } },
        { place -> FamilyRow(place, "Notes", item.notes.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() } ?: "None") { setDialog("notes") } },
    ))
}
