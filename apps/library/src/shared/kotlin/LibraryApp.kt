package ua.olex.library

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import ua.olex.family.CoverArt
import ua.olex.family.CoverCard
import ua.olex.family.CoverGrid
import ua.olex.family.Shelf
import ua.olex.family.ShelfTitle
import ua.olex.family.DirectorySearch
import ua.olex.family.EmptyState
import ua.olex.family.FamilyChip
import ua.olex.family.FamilyFab
import ua.olex.family.FamilyGroup
import ua.olex.family.FamilyBack
import ua.olex.family.FamilyNavBar
import ua.olex.family.FamilyNavRail
import ua.olex.family.FamilyRow
import ua.olex.family.Glyph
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
import ua.olex.family.CardGap
import ua.olex.family.COVER_RATIO
import ua.olex.family.CoverCorner
import ua.olex.family.UiTokens
import ua.olex.family.rememberFabState
import ua.olex.library.core.Day
import ua.olex.library.core.Item
import ua.olex.library.core.Kind
import ua.olex.library.core.Sort
import ua.olex.library.core.Views
import ua.olex.library.core.display
import ua.olex.library.core.fraction
import ua.olex.library.core.progressLine
import ua.olex.library.core.statusLabel
import ua.olex.library.core.Status as ItemStatus

/** What Settings needs from the activity: the file pickers and the version. */
data class SettingsActions(val exportJson: () -> Unit, val exportCsv: () -> Unit, val import: () -> Unit, val version: String, val sync: SyncPanel? = null)

internal enum class Tab(val nav: NavItem) {
    HOME(NavItem("Home", "home")), LIBRARY(NavItem("Library", "auto_stories")), YEAR(NavItem("Year", "bar_chart")), SETTINGS(NavItem("Settings", "settings"))
}

/*
 * Pages below the tabs, by route: "sort"; "item/<id>" and an item's own choice pages "item/<id>/status" and
 * "item/<id>/rating"; "add", a kind's catalogue search "add/<kind>" and the match picked there "add/<kind>/found".
 * Routes are plain strings, so they survive recreation.
 */
private fun parent(route: String?): String? = when {
    route == null || route == "add" || route == "sort" -> null
    route.startsWith("add/") -> route.substringBeforeLast('/')
    route.count { it == '/' } >= 2 -> route.substringBeforeLast('/')
    else -> null
}

private fun depth(route: String?): Int = if (route == null) 0 else 1 + depth(parent(route))

/** Words for a status when no kind is chosen. */
private val anyStatus = mapOf(ItemStatus.WANT to "Want", ItemStatus.ACTIVE to "In progress", ItemStatus.FINISHED to "Finished", ItemStatus.DROPPED to "Dropped")

/** The whole app: four tabs and the pages below them. The same composable is the activity's content and the gallery's subject. */
@Composable
internal fun LibraryApp(
    model: RecordModel, messages: Messages, today: Day, settings: SettingsActions, modifier: Modifier = Modifier,
    startTab: Tab = Tab.HOME, startRoute: String? = null, startGrid: Boolean = true, adding: AddSearch = remember { AddSearch() },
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
    var grid by rememberSaveable { mutableStateOf(startGrid) }
    var onDesk by rememberSaveable { mutableStateOf(false) }
    val desk = LocalGameDesk.current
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
    FamilyBack(enabled = route == null && tab == Tab.LIBRARY && searching) { closeSearch() }
    FamilyBack(enabled = route == null && tab != Tab.HOME) { tab = Tab.HOME }

    // The tab's own page: title, the tab's content, the Add button; [nav] is the bar below it when the window is narrow.
    val tabPage: @Composable (Boolean) -> Unit = { narrow ->
        notice?.let { n ->
            LaunchedEffect(n) {
                messages.show(n.text, n.action, n.onAction)
                notice = null
            }
        }
        PageScaffold(
            tab.nav.label, null, scroll = false, fab = fab,
            actions = {
                if (tab == Tab.LIBRARY) {
                    HeaderAction(if (grid) Glyph.VIEW_LIST else Glyph.GRID_VIEW, if (grid) "Show as a list" else "Show as a grid", { grid = !grid })
                    HeaderAction(Glyph.SORT, "Sort", { route = "sort" })
                }
            },
            bottomBar = { MessageBar(messages) { if (narrow) FamilyNavBar(Tab.entries.map { it.nav }, tab.ordinal, { tab = Tab.entries[it] }) } },
            floatingActionButton = {
                // With nothing recorded the empty page carries the one Add.
                if (!items.isNullOrEmpty() && (tab == Tab.HOME || tab == Tab.LIBRARY)) FamilyFab("Add", Glyph.ADD, fab, { route = "add" })
            },
        ) {
            when (tab) {
                Tab.SETTINGS -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    desk?.SettingsGroups(open)
                    SettingsContent(settings) { route = "pair" }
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
                    if (desk != null) Chips("Anywhere", listOf(desk.filterLabel), if (onDesk) 0 else -1) { onDesk = it == 0 }
                    Records(model, messages, Modifier.weight(1f), grid) { all ->
                        val shown = Views.search(all, query, kind, status, sort).let { found -> if (desk != null && onDesk) found.filter(desk::passes) else found }
                        LibraryList(shown, all.isEmpty(), grid, open) {
                            query = ""
                            kind = null
                            status = null
                            onDesk = false
                        }
                    }
                }
                Tab.HOME -> Records(model, messages, Modifier.weight(1f), grid = true) { all ->
                    Scrolling {
                        HomeContent(all, today, open, inProgress = {
                            kind = null
                            status = ItemStatus.ACTIVE
                            tab = Tab.LIBRARY
                        }, finished = { tab = Tab.YEAR }, upNext = {
                            kind = null
                            status = ItemStatus.WANT
                            tab = Tab.LIBRARY
                        })
                    }
                }
                Tab.YEAR -> Records(model, messages, Modifier.weight(1f), grid = true) { all ->
                    Scrolling { YearContent(all, today, year, { year = it }, open) }
                }
            }
        }
    }
    // A page below the tabs, by its route.
    val routePage: @Composable (String) -> Unit = { shown ->
        when {
    shown == "add" -> AddPage(model, messages, back = { route = null }, search = { kind ->
        adding.reset(kind)
        route = "add/${kind.name.lowercase()}"
    }, added = { route = "item/$it" })
    shown.startsWith("add/") -> {
        val kind = Kind.entries.firstOrNull { it.name.lowercase() == shown.split('/')[1] }
        if (kind == null || adding.kind != kind) LaunchedEffect(shown) { route = "add" }
        else if (shown.endsWith("/found")) FoundPage(kind, adding, items.orEmpty(), model, messages, back = { route = parent(shown) },
            open = { route = "item/$it" })
        else SearchPage(kind, adding, model, messages, back = { route = "add" }, pick = { route = "$shown/found" }, added = { route = "item/$it" })
    }
    shown == "pair" -> settings.sync?.let { PairPage(it) { route = null } } ?: LaunchedEffect(shown) { route = null }
    desk != null && desk.ownsPage(shown) -> desk.Page(shown, back = { route = parent(shown) }, open = open)
    shown == "sort" -> ChoicePage("Sort by", Sort.entries.map { it.label }, sort.ordinal, { route = null }) { sort = Sort.entries[it] }
    else -> {
        val parts = shown.split('/')
        val item = items?.firstOrNull { it.id == parts.getOrNull(1) }
        if (item == null) LaunchedEffect(shown, items != null) { if (items != null) route = null }
        else when (parts.getOrNull(2)) {
            "status" -> StatusPage(item, today, model, messages) { route = "item/${item.id}" }
            "rating" -> RatingPage(item, model, messages) { route = "item/${item.id}" }
            null -> ItemPage(item, today, model, messages, back = { route = null }, open = open,
                leave = { text, action, onAction ->
                    route = null
                    notice = Notice(text, action, onAction)
                })
            else -> {
                val rest = parts.drop(2).joinToString("/")
                if (desk != null && desk.ownsItemPage(rest)) desk.ItemSubPage(item, rest, back = { route = parent(shown) }, open = open)
                else LaunchedEffect(shown) { route = "item/${item.id}" }
            }
        }
    }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = maxWidth
        if (width < TWO_PANES) {
            PageHost(route, ::parent, ::depth, { route = parent(route) }) { shown -> if (shown == null) tabPage(true) else routePage(shown) }
            if (route != null) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()) { MessageHost(messages) }
        } else Row(Modifier.fillMaxSize().background(Surfaces.page)) {
            // A wide window: the rail, the tab's page, and the page of what was opened beside it.
            FamilyNavRail(Tab.entries.map { it.nav }, tab.ordinal, { tab = Tab.entries[it] })
            val listWidth = ((width - RAIL) * .5f).coerceIn(LIST_MIN, LIST_MAX)
            Box(Modifier.width(listWidth).fillMaxHeight()) { tabPage(false) }
            Box(Modifier.weight(1f).fillMaxHeight().testTag("detail-pane")) {
                PageHost(route, ::parent, ::depth, { route = parent(route) }) { shown ->
                    if (shown == null) PageScaffold("", null) {
                        EmptyState(Glyph.BOOKMARK, "Nothing open", "Pick something on the left to see it here.")
                    } else routePage(shown)
                }
            }
        }
    }
}

/** From this width the app shows two panes: a rail, the tab's page and what was opened. */
private val TWO_PANES = 840.dp
private val RAIL = 96.dp
private val LIST_MIN = 360.dp
private val LIST_MAX = 560.dp

private class Notice(val text: String, val action: String, val onAction: () -> Unit)

/** The record once it is loaded; until then still blocks where its rows will be. */
@Composable
private fun Records(model: RecordModel, messages: Messages, modifier: Modifier, grid: Boolean, content: @Composable (List<Item>) -> Unit) {
    LoadHost(model.items, messages, modifier.fillMaxWidth(), skeleton = {
        if (grid) Row(horizontalArrangement = Arrangement.spacedBy(CardGap)) {
            repeat(3) { Box(Modifier.weight(1f).aspectRatio(COVER_RATIO).background(Surfaces.control, RoundedCornerShape(CoverCorner))) }
        } else Column(verticalArrangement = Arrangement.spacedBy(UiTokens.rowGap)) {
            repeat(4) { Box(Modifier.fillMaxWidth().height(UiTokens.rowMinHeight).background(Surfaces.card, RoundedCornerShape(UiTokens.innerCorner))) }
        }
    }, empty = {}, content = content)
}

/** An item as a cover card, opening its page. */
@Composable
private fun ItemCard(item: Item, line: String?, open: (String) -> Unit, modifier: Modifier = Modifier, progress: Float? = null) {
    val art = cover(item.cover)
    CoverCard(art.image, item.title, line, { open("item/${item.id}") }, modifier.testTag("card-${item.id}"),
        caption = item.kind.label, pending = art.pending, progress = progress)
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
private fun ColumnScope.HomeContent(items: List<Item>, today: Day, open: (String) -> Unit, inProgress: () -> Unit, finished: () -> Unit,
    upNext: () -> Unit) {
    if (items.isEmpty()) {
        EmptyState(Glyph.BOOKMARK, "Nothing here yet", "Everything you play, read and watch will appear here.",
            action = "Add", onAction = { open("add") })
        return
    }
    val home = Views.home(items, today)
    Shelf("Now", home.now, { it.id }, onMore = inProgress) { item, m ->
        ItemCard(item, item.progressLine() ?: item.statusLabel, open, m, progress = item.fraction)
    }
    Shelf("Recently finished", home.recentlyFinished, { it.finish.id }, onMore = finished) { done, m ->
        ItemCard(done.item, "${done.item.kind.label(ItemStatus.FINISHED)} ${done.finish.day.display()}", open, m)
    }
    Shelf("Up next", home.upNext, { it.id }, onMore = upNext) { item, m ->
        ItemCard(item, listOfNotNull(item.creator, item.year?.toString()).firstOrNull() ?: item.kind.label, open, m)
    }
    ShelfTitle("This year")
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
        Shelf(kind.plural, list, { it.finish.id }) { done, m -> ItemCard(done.item, done.finish.day.display(), open, m) }
    }
}

@Composable
private fun LibraryList(shown: List<Item>, nothingYet: Boolean, grid: Boolean, open: (String) -> Unit, clear: () -> Unit) {
    val desk = LocalGameDesk.current
    when {
        nothingYet -> EmptyState(Glyph.BOOKMARK, "Nothing here yet", "Everything you play, read and watch will appear here.",
            action = "Add", onAction = { open("add") })
        shown.isEmpty() -> EmptyState(Glyph.SEARCH, "No matches", "Try another word or filter.", action = "Clear filters", onAction = clear)
        grid -> {
            val state = rememberLazyGridState()
            KeepNewTopInView(shown, { state.firstVisibleItemIndex }) { state.scrollToItem(0) }
            CoverGrid(shown, { it.id }, Modifier.fillMaxSize().testTag("library-grid"), state = state) { item ->
                ItemCard(item, desk?.line(item)?.let { "${item.statusLabel} · $it" } ?: listOfNotNull(item.statusLabel, item.year?.toString()).joinToString(" · "), open)
            }
        }
        else -> {
            val state = rememberLazyListState()
            KeepNewTopInView(shown, { state.firstVisibleItemIndex }) { state.scrollToItem(0) }
            LazyColumn(Modifier.fillMaxSize().testTag("library-list"), state, verticalArrangement = Arrangement.spacedBy(UiTokens.rowGap)) {
                itemsIndexed(shown, key = { _, item -> item.id }) { i, item ->
                    val art = cover(item.cover)
                    FamilyRow(RowPlace(i == 0, i == shown.lastIndex), item.title,
                        desk?.line(item)?.let { "${item.statusLabel} · $it" } ?: listOfNotNull(item.statusLabel, item.kind.label, item.year?.toString()).joinToString(" · "),
                        leading = { CoverArt(art.image, "", Modifier.width(40.dp), pending = true) }) { open("item/${item.id}") }
                }
            }
        }
    }
}

/**
 * A card that arrives above the top one (an undone delete, a fresh edit under Recent) stays in view when the list was at the top;
 * a lazy list keeps its place by key otherwise and the new card would sit just out of sight.
 */
@Composable
private fun KeepNewTopInView(shown: List<Item>, firstVisible: () -> Int, toTop: suspend () -> Unit) {
    val first = shown.first().id
    var top by remember { mutableStateOf(first) }
    LaunchedEffect(first) {
        if (first != top && firstVisible() <= 1 && shown.getOrNull(1)?.id == top) toTop()
        top = first
    }
}

@Composable
private fun SettingsContent(settings: SettingsActions, openPair: () -> Unit) {
    settings.sync?.let { SyncGroup(it, openPair) }
    FamilyGroup("Your record", listOf(
        { place -> FamilyRow(place, "Export as JSON", "Everything, ready to import again", onClick = settings.exportJson) },
        { place -> FamilyRow(place, "Export as CSV", "One row per item, for a spreadsheet", onClick = settings.exportCsv) },
        { place -> FamilyRow(place, "Import", "Adds and updates items from a JSON export", onClick = settings.import) },
    ))
    FamilyGroup("About", listOf({ place -> FamilyRow(place, "Version", settings.version) }))
}
