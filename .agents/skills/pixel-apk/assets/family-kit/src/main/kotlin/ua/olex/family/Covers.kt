package ua.olex.family

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Corner of every cover, wherever it shows (FAMILY-STYLE section 1). */
val CoverCorner: Dp = 16.dp

/** A book, game or film cover stands 2 wide to 3 tall. */
const val COVER_RATIO: Float = 2f / 3f

/** Room between cards on a shelf and in a grid (FAMILY-STYLE section 7). */
val CardGap: Dp = 12.dp

/** The widest a [Shelf]'s card grows on a wide window. */
val ShelfCardMax: Dp = 184.dp

/**
 * A cover in its slot, cropped to fill it, in its own colours. Without art the slot is the control tone with the title set in it
 * (and [caption] above, such as the kind), so a shelf of things without covers still reads. While a known cover is still loading
 * ([pending]) the slot is the plain tone: the title never flashes up before the picture.
 */
@Composable
fun CoverArt(image: ImageBitmap?, title: String, modifier: Modifier = Modifier, caption: String? = null, pending: Boolean = false, ratio: Float = COVER_RATIO) {
    Box(modifier.aspectRatio(ratio).clip(RoundedCornerShape(CoverCorner)).background(Surfaces.control)) {
        when {
            image != null -> Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            !pending -> Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
                if (caption != null) Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Progress through something long (pages, episodes, hours): a flat bar with round ends on the control tone, as a file's progress
 * is drawn (FAMILY-STYLE section 8). [fraction] is 0 to 1.
 */
@Composable
fun FlatProgress(fraction: Float, modifier: Modifier = Modifier) {
    val f = fraction.coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Surfaces.control)) {
        if (f > 0f) Box(Modifier.fillMaxWidth(f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary))
    }
}

/**
 * A cover with its title and at most one grey line under it, for shelves and grids. It dips under the finger ([cardPress]) and
 * reads as one button. [progress], when given, is drawn under the cover.
 */
@Composable
fun CoverCard(image: ImageBitmap?, title: String, line: String?, onClick: () -> Unit, modifier: Modifier = Modifier,
    caption: String? = null, pending: Boolean = false, progress: Float? = null) {
    Column(modifier.cardPress().clip(RoundedCornerShape(CoverCorner)).clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CoverArt(image, title, Modifier.fillMaxWidth(), caption, pending)
        if (progress != null) FlatProgress(progress)
        Column(Modifier.padding(horizontal = 2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Lets a part inside the page's 16 dp gutters run to the screen's edges, as a shelf does. */
fun Modifier.bleed(gutter: Dp = UiTokens.pageGutter): Modifier = layout { measurable, constraints ->
    val extra = gutter.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra,
        maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth))
    layout(placeable.width - extra, placeable.height) { placeable.place(-gutter.roundToPx(), 0) }
}

/**
 * A titled row of cards that scrolls sideways (FAMILY-STYLE section 7): about 2.4 cards show, so the next one peeks, 12 dp apart.
 * The title has a chevron and opens the full list when [onMore] is given. Put it straight in a page: it runs to the screen's edges.
 */
@Composable
fun <T> Shelf(title: String, items: List<T>, key: (T) -> Any, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null,
    state: LazyListState = rememberLazyListState(), card: @Composable (T, Modifier) -> Unit) {
    if (items.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ShelfTitle(title, onMore)
        BoxWithConstraints(Modifier.fillMaxWidth().bleed()) {
            val gutter = UiTokens.pageGutter
            // About 2.4 cards on a phone; on a wide window the cards stop growing and more of them show.
            val width = ((maxWidth - gutter - CardGap) / 2.4f).coerceAtMost(ShelfCardMax)
            LazyRow(state = state, contentPadding = PaddingValues(horizontal = gutter), horizontalArrangement = Arrangement.spacedBy(CardGap)) {
                items(items, key = key) { card(it, Modifier.width(width)) }
            }
        }
    }
}

/** A section's title over a shelf or a grid: with [onMore] it carries a chevron and opens the full list. */
@Composable
fun ShelfTitle(title: String, onMore: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val row = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .let { if (onMore != null) it.clickable(role = Role.Button, onClick = onMore) else it }
        .padding(vertical = 8.dp).semantics(mergeDescendants = true) { heading() }
    Row(row, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (onMore != null) Symbol(Glyph.CHEVRON_RIGHT, size = 20.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Covers in columns that fill the width, each at least [minWidth], 12 dp apart, scrolling by itself; [header] and [footer] run
 * across the columns above and below the cards (filters, a title, a last row).
 * With larger text the columns widen with it (up to 1.6 times), so titles are not cut mid-word.
 */
@Composable
fun <T> CoverGrid(items: List<T>, key: (T) -> Any, modifier: Modifier = Modifier, minWidth: Dp = 104.dp,
    state: LazyGridState = rememberLazyGridState(), contentPadding: PaddingValues = PaddingValues(bottom = 96.dp),
    header: (LazyGridScope.() -> Unit)? = null, footer: (LazyGridScope.() -> Unit)? = null, card: @Composable (T) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(minWidth * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)), modifier, state, contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(CardGap)) {
        header?.invoke(this)
        gridItems(items, key, card)
        footer?.invoke(this)
    }
}

private fun <T> LazyGridScope.gridItems(list: List<T>, key: (T) -> Any, card: @Composable (T) -> Unit) =
    items(list.size, key = { key(list[it]) }) { card(list[it]) }

/**
 * The head of an item's page: its cover on the start side and, beside it, an [overline] (the kind), the title and a few grey
 * [lines] (creator, year). [below] runs under both, for a progress bar or a reading.
 */
@Composable
fun CoverHeader(image: ImageBitmap?, title: String, overline: String?, lines: List<String>, modifier: Modifier = Modifier,
    pending: Boolean = false, below: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
            CoverArt(image, title, Modifier.width(128.dp), pending = pending)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (overline != null) Text(overline, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        below?.invoke()
    }
}

/**
 * The head of a page about one thing on a wide window, as a launcher heads a game: [backdrop] (wide art) fills a card with the
 * 28 dp corner and darkens towards the bottom; with no backdrop the [cover] fills it, blurred. The cover, the [title] and a few
 * [lines] sit on it at the bottom in white, so they read the same in light and dark. With no picture at all it is the
 * control tone with the page's own ink. Its height follows its width: 0.3 of it, 200 to 440 dp, taller for large text.
 */
@Composable
fun BannerHeader(backdrop: ImageBitmap?, cover: ImageBitmap?, title: String, lines: List<String>, modifier: Modifier = Modifier,
    pending: Boolean = false) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val height = (maxWidth * 0.3f).coerceIn(200.dp, 440.dp)
        val art = backdrop ?: cover
        val ink = if (art != null) Color.White else MaterialTheme.colorScheme.onSurface
        val soft = if (art != null) Color.White.copy(alpha = .82f) else MaterialTheme.colorScheme.onSurfaceVariant
        // Large text makes it taller rather than cutting the lines off.
        Box(Modifier.fillMaxWidth().heightIn(min = height).clip(RoundedCornerShape(UiTokens.outerCorner)).background(Surfaces.control),
            contentAlignment = Alignment.BottomStart) {
            if (art != null) {
                Image(art, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize().then(if (backdrop == null) Modifier.blur(40.dp) else Modifier))
                // A scrim under the words: clear at the top, dark where the title sits.
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = if (backdrop == null) .25f else 0f),
                    .4f to Color.Black.copy(alpha = .2f), 1f to Color.Black.copy(alpha = .8f))))
            }
            Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.Bottom) {
                CoverArt(cover, title, Modifier.width((height * .45f).coerceAtMost(160.dp)), pending = pending)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = if (height >= 320.dp) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() })
                    lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}
