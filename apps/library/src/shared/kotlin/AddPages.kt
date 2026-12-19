package ua.olex.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.olex.family.ButtonKind
import ua.olex.family.CoverCard
import ua.olex.family.CoverGrid
import ua.olex.family.CoverHeader
import ua.olex.family.DirectorySearch
import ua.olex.family.EmptyState
import ua.olex.family.FamilyButton
import ua.olex.family.FamilyGroup
import ua.olex.family.FamilyRow
import ua.olex.family.Glyph
import ua.olex.family.Load
import ua.olex.family.LoadHost
import ua.olex.family.Messages
import ua.olex.family.PageScaffold
import ua.olex.family.RowPlace
import ua.olex.library.core.Catalogue
import ua.olex.library.core.Edit
import ua.olex.library.core.Found
import ua.olex.library.core.Item
import ua.olex.library.core.Kind
import ua.olex.library.core.lengthLabel

/**
 * The public catalogues as the Add pages use them: searches, and the pictures of what they find, read on [io]. A picture is
 * kept in memory while it is on screen; only the one of an added item is kept for good, in the [CoverStore].
 */
class Finder(val catalogue: (Kind) -> Catalogue?, private val fetch: suspend (String) -> ByteArray, private val io: CoroutineContext) {
    private val pictures = PictureCache(16 * 1024 * 1024)

    suspend fun search(catalogue: Catalogue, words: String): List<Found> = withContext(io) { catalogue.search(words) }

    fun cachedPicture(url: String): ImageBitmap? = pictures.get(url)

    /** The picture at [url], small enough for a card; null when it cannot be had. */
    suspend fun picture(url: String): ImageBitmap? = pictures.get(url) ?: withContext(io) {
        runCatching { readPicture(fetch(url), CARD_WIDTH) }.getOrNull()
    }?.also { pictures.put(url, it) }

    /** What adding [found] stores: the match with its missing words filled in, and its cover kept in [covers] when it can be had. */
    suspend fun keep(catalogue: Catalogue, found: Found, covers: CoverStore?): Pair<Found, String?> = withContext(io) {
        val full = runCatching { catalogue.complete(found) }.getOrDefault(found)
        val sha = if (covers == null) null else found.coverUrl?.let { url -> runCatching { covers.put(fetch(url)) }.getOrNull() }
        full to sha
    }
}

/** Search pictures are read about this wide: two to three times a card's width at the phone's density. */
private const val CARD_WIDTH = 300

/** The app's catalogues; none where the app is shown without a network (some previews). */
val LocalFinder = staticCompositionLocalOf<Finder?> { null }

/** A search on the Add pages: kept above the pages so Back from a result finds the results where they were. */
@Stable
internal class AddSearch {
    var kind by mutableStateOf<Kind?>(null)
    var words by mutableStateOf("")
    var results by mutableStateOf<Load<List<Found>>>(Load.Empty)
    var picked by mutableStateOf<Found?>(null)
    /** The words the results are for, so coming back to the results does not search again. */
    var searched by mutableStateOf<String?>(null)
    /** Bumped by Retry. */
    var tries by mutableStateOf(0)

    /** A new search for [to], as the Add page starts one each time. */
    fun reset(to: Kind) {
        kind = to
        words = ""
        results = Load.Empty
        picked = null
        searched = null
    }
}

private fun Kind.article() = (if (label.first().lowercaseChar() in "aeiou") "an " else "a ") + label.lowercase()

/** Add, first step: what it is. A kind with a catalogue opens its search; the others are added by hand. */
@Composable
internal fun AddPage(model: RecordModel, messages: Messages, back: () -> Unit, search: (Kind) -> Unit, added: (String) -> Unit) {
    val finder = LocalFinder.current
    var byHand by remember { mutableStateOf<Kind?>(null) }
    PageScaffold("Add", back) {
        FamilyGroup("What is it?", Kind.entries.map<_, @Composable (RowPlace) -> Unit> { kind ->
            val catalogue = finder?.catalogue?.invoke(kind)
            val row: @Composable (RowPlace) -> Unit = { place ->
                FamilyRow(place, kind.label, if (catalogue != null) "Search ${catalogue.name}" else "Add by hand") {
                    if (catalogue != null) search(kind) else byHand = kind
                }
            }
            row
        })
    }
    byHand?.let { kind -> AddByHand(kind, model, messages, { byHand = null }, added) }
}

/** The title dialog that adds an item with nothing but its title; its page opens to fill in the rest. */
@Composable
private fun AddByHand(kind: Kind, model: RecordModel, messages: Messages, close: () -> Unit, added: (String) -> Unit) {
    TextDialog("Add ${kind.article()}", "Title", "", close, required = true, confirm = "Add") { title ->
        model.run({ add(kind, title) }) { result ->
            result.onSuccess { id ->
                added(id)
                messages.show("Added")
            }.onFailure { messages.show(it.message ?: "Could not add that") }
        }
    }
}

/** Add, second step: search the kind's catalogue, and pick a match from its covers; or add by hand when nothing fits. */
@Composable
internal fun SearchPage(kind: Kind, state: AddSearch, model: RecordModel, messages: Messages, back: () -> Unit, pick: () -> Unit, added: (String) -> Unit) {
    val finder = LocalFinder.current
    val catalogue = remember(kind, finder) { finder?.catalogue?.invoke(kind) }
    if (finder == null || catalogue == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    var byHand by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(true) }
    var keyboard by remember { mutableStateOf(state.words.isEmpty()) }
    // A search starts once the typing pauses, so each word typed does not ask the catalogue again.
    LaunchedEffect(state.words, state.tries) {
        val words = state.words.trim()
        if (words.isEmpty()) {
            state.results = Load.Empty
            state.searched = null
            return@LaunchedEffect
        }
        if (words == state.searched) return@LaunchedEffect
        delay(SEARCH_PAUSE_MS)
        state.results = Load.Loading
        state.results = runCatching { finder.search(catalogue, words) }.fold(
            { if (it.isEmpty()) Load.Empty else Load.Ready(it) },
            { Load.Failed("Could not reach ${catalogue.name}") { state.tries++ } },
        )
        state.searched = words.takeIf { state.results !is Load.Failed }
    }
    PageScaffold("Add ${kind.article()}", back, scroll = false) {
        DirectorySearch("Search ${catalogue.name}", state.words, editing, { state.words = it }, { editing = true; keyboard = true },
            { editing = false; state.words = "" }, Modifier.testTag("catalogue-search"), requestKeyboard = keyboard,
            onKeyboardRequested = { keyboard = false })
        val byHandRow: @Composable () -> Unit = {
            FamilyGroup(null, listOf({ place -> FamilyRow(place, "Add by hand", "When ${catalogue.name} does not have it") { byHand = true } }))
        }
        if (state.words.isBlank()) {
            EmptyState(Glyph.SEARCH, "Search ${catalogue.name}", "Type a title. Only the words you type are sent.")
            byHandRow()
        } else LoadHost(state.results, messages, Modifier.weight(1f).fillMaxWidth(), skeleton = {}, empty = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EmptyState(Glyph.SEARCH, "Nothing found", "Try other words, or add it by hand.")
                byHandRow()
            }
        }) { found ->
            CoverGrid(found, { it.source + it.id }, Modifier.fillMaxSize().testTag("catalogue-results"), contentPadding = PaddingValues(bottom = 24.dp),
                footer = { item(span = { GridItemSpan(maxLineSpan) }) { byHandRow() } }) { match ->
                val picture = picture(match.coverUrl)
                CoverCard(picture.image, match.title, listOfNotNull(match.year?.toString(), match.creator).joinToString(" · ").ifEmpty { null },
                    {
                        state.picked = match
                        pick()
                    }, caption = kind.label, pending = picture.pending)
            }
        }
    }
    if (byHand) AddByHand(kind, model, messages, { byHand = false }, added)
}

private const val SEARCH_PAUSE_MS = 400L

/** A picture from a catalogue, as a card draws it. */
@Composable
private fun picture(url: String?): Cover {
    val finder = LocalFinder.current
    if (url == null || finder == null) return Cover(null, false)
    val state by produceState(finder.cachedPicture(url)?.let { Cover(it, false) } ?: Cover(null, true), url) {
        if (value.image == null) value = Cover(finder.picture(url), false)
    }
    return state
}

/** Add, last step: the match as it will be added. Adding keeps its cover and opens its page; one already kept opens instead. */
@Composable
internal fun FoundPage(kind: Kind, state: AddSearch, items: List<Item>, model: RecordModel, messages: Messages, back: () -> Unit, open: (String) -> Unit) {
    val finder = LocalFinder.current
    val found = state.picked
    val catalogue = remember(kind, finder) { finder?.catalogue?.invoke(kind) }
    if (found == null || finder == null || catalogue == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    val covers = LocalCovers.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val kept = items.firstOrNull { it.kind == kind && it.externalIds[found.source] == found.id }
    PageScaffold(kind.label, back) {
        val picture = picture(found.coverUrl)
        CoverHeader(picture.image, found.title, "From ${catalogue.name}",
            listOfNotNull(found.creator, found.year?.toString(), found.length?.lengthLabel()), pending = picture.pending)
        if (kept != null) {
            FamilyButton("Open in your library", { open(kept.id) }, Modifier.fillMaxWidth(), kind = ButtonKind.TONAL, glyph = Glyph.BOOKMARK)
        } else FamilyButton("Add to library", {
            busy = true
            scope.launch {
                val (full, sha) = finder.keep(catalogue, found, covers)
                val edits = full.edits() + listOfNotNull(sha?.let { Edit.Cover(it) })
                model.run({ add(kind, full.title, *edits.toTypedArray()) }) { result ->
                    busy = false
                    result.onSuccess { id ->
                        open(id)
                        messages.show(if (sha == null && found.coverUrl != null) "Added without its cover" else "Added")
                    }.onFailure { messages.show(it.message ?: "Could not add that") }
                }
            }
        }, Modifier.fillMaxWidth().testTag("add-found"), kind = ButtonKind.PRIMARY, glyph = Glyph.ADD, busy = busy, enabled = !busy)
    }
}
