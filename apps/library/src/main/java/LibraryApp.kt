package ua.olex.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ua.olex.family.ChoicePage
import ua.olex.family.DirectorySearch
import ua.olex.family.EmptyState
import ua.olex.family.FamilyChip
import ua.olex.family.FamilyFab
import ua.olex.family.FamilyGroup
import ua.olex.family.FamilyNavBar
import ua.olex.family.FamilyRow
import ua.olex.family.Glyph
import ua.olex.family.GroupTitle
import ua.olex.family.HeaderAction
import ua.olex.family.Load
import ua.olex.family.LoadHost
import ua.olex.family.MessageBar
import ua.olex.family.MessageHost
import ua.olex.family.Messages
import ua.olex.family.NavItem
import ua.olex.family.PageHost
import ua.olex.family.PageScaffold
import ua.olex.family.RowPlace
import ua.olex.family.StatGrid
import ua.olex.family.Surfaces
import ua.olex.family.UiTokens
import ua.olex.family.rememberFabState
import ua.olex.library.core.Day
import ua.olex.library.core.Item
import ua.olex.library.core.Kind
import ua.olex.library.core.Sort
import ua.olex.library.core.Views
import ua.olex.library.core.describe
import ua.olex.library.core.display
import ua.olex.library.core.statusLabel
import ua.olex.library.core.Status as ItemStatus

/** What Settings needs from the activity: the file pickers and the version. */
data class SettingsActions(val exportJson: () -> Unit, val exportCsv: () -> Unit, val import: () -> Unit, val version: String)

internal enum class Tab(val nav: NavItem) {
    HOME(NavItem("Home", "home")), LIBRARY(NavItem("Library", "auto_stories")), YEAR(NavItem("Year", "bar_chart")), SETTINGS(NavItem("Settings", "settings"))
}

/*
 * Pages below the tabs, by route: "add", "sort", "item/<id>", and an item's own choice pages "item/<id>/status" and
 * "item/<id>/rating". Routes are plain strings, so they survive recreation.
 */
private fun depth(route: String?): Int = when {
    route == null -> 0
    route.count { it == '/' } >= 2 -> 2
    else -> 1
}

private fun parent(route: String?): String? = if (depth(route) == 2) route!!.substringBeforeLast('/') else null

/** Words for a status when no kind is chosen. */
private val anyStatus = mapOf(ItemStatus.WANT to "Want", ItemStatus.ACTIVE to "In progress", ItemStatus.FINISHED to "Finished", ItemStatus.DROPPED to "Dropped")

/** The whole app: four tabs and the pages below them. The same composable is the activity's content and the gallery's subject. */
@Composable
internal fun LibraryApp(
    model: RecordModel, messages: Messages, today: Day, settings: SettingsActions, modifier: Modifier = Modifier,
    startTab: Tab = Tab.HOME, startRoute: String? = null,
) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var route by rememberSaveable { mutableStateOf(startRoute) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var requestKeyboard by remember { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf<Kind?>(null) }
    var status by rememberSaveable { mutableStateOf<ItemStatus?>(null) }
    var sort by rememberSaveable { mutableStateOf(Sort.RECENT) }
    var year by rememberSaveable { mutableIntStateOf(today.year) }
    val fab = rememberFabState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val items = (model.items as? Load.Ready)?.value
    val open: (String) -> Unit = { route = it }
    // A message that comes with leaving a page waits until the tab page and its message bar are back: the page's own
    // message host is leaving the composition and would take the message with it.
    var notice by remember { mutableStateOf<Notice?>(null) }

    fun closeSearch() {
        keyboard?.hide()
        focus.clearFocus()
        query = ""
        searching = false
        requestKeyboard = false
    }
    BackHandler(enabled = route == null && tab == Tab.LIBRARY && searching) { closeSearch() }
    BackHandler(enabled = route == null && tab != Tab.HOME) { tab = Tab.HOME }

    Box(modifier.fillMaxSize()) {
        PageHost(route, ::parent, ::depth, { route = parent(route) }) { shown ->
            when {
                shown == null -> {
                    notice?.let { n ->
                        LaunchedEffect(n) {
                            messages.show(n.text, n.action, n.onAction)
                            notice = null
                        }
                    }
                    PageScaffold(
                        tab.nav.label, null, scroll = false, fab = fab,
                        actions = { if (tab == Tab.LIBRARY) HeaderAction(Glyph.SORT, "Sort", { route = "sort" }) },
                        bottomBar = { MessageBar(messages) { FamilyNavBar(Tab.entries.map { it.nav }, tab.ordinal, { tab = Tab.entries[it] }) } },
                        floatingActionButton = {
                            // With nothing recorded the empty page carries the one Add.
                            if (!items.isNullOrEmpty() && (tab == Tab.HOME || tab == Tab.LIBRARY)) FamilyFab("Add", Glyph.ADD, fab, { route = "add" })
                        },
                    ) {
                        when (tab) {
                            Tab.SETTINGS -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SettingsContent(settings)
                            }
                            Tab.LIBRARY -> {
                                DirectorySearch("Search your library", query, searching, { query = it }, {
                                    searching = true
                                    requestKeyboard = true
                                }, ::closeSearch, Modifier.testTag("search-entry"), requestKeyboard = requestKeyboard,
                                    onKeyboardRequested = { requestKeyboard = false })
                                Chips("All kinds", Kind.entries.map { it.plural }, Kind.entries.indexOf(kind)) { i ->
                                    kind = Kind.entries.getOrNull(i)
                                    if (status != null && kind?.statuses?.contains(status) == false) status = null
                                }
                                val statuses = kind?.statuses ?: ItemStatus.entries
                                Chips("Any status", statuses.map { kind?.label(it) ?: anyStatus.getValue(it) }, statuses.indexOf(status)) { i ->
                                    status = statuses.getOrNull(i)
                                }
                                Records(model, messages, Modifier.weight(1f)) { all ->
                                    LibraryList(Views.search(all, query, kind, status, sort), all.isEmpty(), open) {
                                        query = ""
                                        kind = null
                                        status = null
                                    }
                                }
                            }
                            Tab.HOME -> Records(model, messages, Modifier.weight(1f)) { all ->
                                Scrolling { HomeContent(all, today, open) }
                            }
                            Tab.YEAR -> Records(model, messages, Modifier.weight(1f)) { all ->
                                Scrolling { YearContent(all, today, year, { year = it }, open) }
                            }
                        }
                    }
                }
                shown == "add" -> AddPage(model, messages, back = { route = null }, added = { route = "item/$it" })
                shown == "sort" -> ChoicePage("Sort by", Sort.entries.map { it.label }, sort.ordinal, { route = null }) { sort = Sort.entries[it] }
                else -> {
                    val parts = shown.split('/')
                    val item = items?.firstOrNull { it.id == parts.getOrNull(1) }
                    if (item == null) LaunchedEffect(shown, items != null) { if (items != null) route = null }
                    else when (parts.getOrNull(2)) {
                        "status" -> StatusPage(item, today, model, messages) { route = "item/${item.id}" }
                        "rating" -> RatingPage(item, model, messages) { route = "item/${item.id}" }
                        else -> ItemPage(item, today, model, messages, back = { route = null }, open = open,
                            leave = { text, action, onAction ->
                                route = null
                                notice = Notice(text, action, onAction)
                            })
                    }
                }
            }
        }
        if (route != null) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()) { MessageHost(messages) }
    }
}

private class Notice(val text: String, val action: String, val onAction: () -> Unit)

/** The record once it is loaded; until then still blocks where its rows will be. */
@Composable
private fun Records(model: RecordModel, messages: Messages, modifier: Modifier, content: @Composable (List<Item>) -> Unit) {
    LoadHost(model.items, messages, modifier.fillMaxWidth(), skeleton = {
        Column(verticalArrangement = Arrangement.spacedBy(UiTokens.rowGap)) {
            repeat(4) { Box(Modifier.fillMaxWidth().height(UiTokens.rowMinHeight).background(Surfaces.card, RoundedCornerShape(UiTokens.innerCorner))) }
        }
    }, empty = {}, content = content)
}

@Composable
private fun Scrolling(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** A row of chips that scrolls sideways, led by [all] when there is one: the chip that lets every choice through (index -1). */
@Composable
private fun Chips(all: String?, labels: List<String>, selected: Int, onClick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (all != null) FamilyChip(all, selected < 0, { onClick(-1) })
        labels.forEachIndexed { i, label -> FamilyChip(label, selected == i, { onClick(i) }) }
    }
}

@Composable
private fun ColumnScope.HomeContent(items: List<Item>, today: Day, open: (String) -> Unit) {
    if (items.isEmpty()) {
        EmptyState(Glyph.BOOKMARK, "Nothing here yet", "Everything you play, read and watch will appear here.",
            action = "Add", onAction = { open("add") })
        return
    }
    val home = Views.home(items, today)
    FamilyGroup("Now", home.now.map { item ->
        { place: RowPlace -> FamilyRow(place, item.title, listOfNotNull(item.statusLabel, item.progress?.describe()).joinToString(" · ")) { open("item/${item.id}") } }
    })
    FamilyGroup("Recently finished", home.recentlyFinished.map { done ->
        { place: RowPlace ->
            FamilyRow(place, done.item.title, "${done.item.kind.label(ItemStatus.FINISHED)} ${done.finish.day.display()}") { open("item/${done.item.id}") }
        }
    })
    GroupTitle("This year")
    val counts = home.thisYear.filter { it.second > 0 }
    StatGrid(if (counts.isEmpty()) listOf("Finished in ${today.year}" to "0") else counts.map { (kind, n) -> kind.plural to n.toString() })
}

@Composable
private fun ColumnScope.YearContent(items: List<Item>, today: Day, year: Int, pick: (Int) -> Unit, open: (String) -> Unit) {
    val years = Views.years(items, today.year)
    Chips(null, years.map { it.toString() }, years.indexOf(year)) { pick(years[it]) }
    val view = Views.year(items, year)
    if (view.total == 0) {
        EmptyState(Glyph.INSIGHTS, "Nothing finished in $year", "Mark something finished and it counts here.")
        return
    }
    StatGrid(listOf("Finished" to view.total.toString()) + view.counts.filter { it.second > 0 }.map { (kind, n) -> kind.plural to n.toString() })
    view.finished.forEach { (kind, list) ->
        FamilyGroup(kind.plural, list.map { done ->
            { place: RowPlace -> FamilyRow(place, done.item.title, done.finish.day.display()) { open("item/${done.item.id}") } }
        })
    }
}

@Composable
private fun LibraryList(shown: List<Item>, nothingYet: Boolean, open: (String) -> Unit, clear: () -> Unit) {
    when {
        nothingYet -> EmptyState(Glyph.BOOKMARK, "Nothing here yet", "Everything you play, read and watch will appear here.",
            action = "Add", onAction = { open("add") })
        shown.isEmpty() -> EmptyState(Glyph.SEARCH, "No matches", "Try another word or filter.", action = "Clear filters", onAction = clear)
        else -> {
            val state = rememberLazyListState()
            // A row that arrives above the top one (an undone delete, a fresh edit under Recent) stays in view when the
            // list was at the top; the list keeps its place by key otherwise and the new row would sit just out of sight.
            val first = shown.first().id
            var top by remember { mutableStateOf(first) }
            LaunchedEffect(first) {
                if (first != top && state.firstVisibleItemIndex <= 1 && shown.getOrNull(1)?.id == top) state.scrollToItem(0)
                top = first
            }
            LazyColumn(Modifier.fillMaxSize().testTag("library-list"), state, verticalArrangement = Arrangement.spacedBy(UiTokens.rowGap)) {
                itemsIndexed(shown, key = { _, item -> item.id }) { i, item ->
                    FamilyRow(RowPlace(i == 0, i == shown.lastIndex), item.title,
                        listOfNotNull(item.statusLabel, item.kind.label, item.year?.toString()).joinToString(" · ")) { open("item/${item.id}") }
                }
            }
        }
    }
}

@Composable
private fun SettingsContent(settings: SettingsActions) {
    FamilyGroup("Your record", listOf(
        { place -> FamilyRow(place, "Export as JSON", "Everything, ready to import again", onClick = settings.exportJson) },
        { place -> FamilyRow(place, "Export as CSV", "One row per item, for a spreadsheet", onClick = settings.exportCsv) },
        { place -> FamilyRow(place, "Import", "Adds and updates items from a JSON export", onClick = settings.import) },
    ))
    FamilyGroup("About", listOf({ place -> FamilyRow(place, "Version", settings.version) }))
}
