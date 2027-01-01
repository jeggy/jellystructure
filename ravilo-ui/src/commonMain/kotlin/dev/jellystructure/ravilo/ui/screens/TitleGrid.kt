package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.jellystructure.ravilo.ui.components.CastCircle
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.components.posterTileSize
import dev.jellystructure.ravilo.ui.focus.GROW_PICTURE
import dev.jellystructure.ravilo.ui.focus.PICTURE_EDGE_WIDTH
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.focus.tryRequestFocus
import dev.jellystructure.ravilo.ui.isWebPlatform
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Person

/*
 * DEB-10870 (DEB-10830 FR-24) — More Like This and Cast & Crew as grids that run downwards. They replace FR-10's two rows; what an item shows
 * and what OK on it does are unchanged. Every item is composed (a tab holds a few dozen), so a focus move never aims at a tile that is not there.
 */

/** FR-24 — the cell a grid lays out: [width] wide, [columns] across, [column] its place in its row. */
internal class GridCell(val index: Int, val width: Dp, val pad: Dp, val column: Int, val columns: Int) {
    /** What the tile inside the face has: the cell less the face's padding on both sides. */
    val inner: Dp get() = width - pad * 2
}

/**
 * FR-24 — the grid. On the TV it is the DEB-10668 window ([window] tall: from under the tab row to the screen's foot) and scrolls inside it only as
 * far as the focused row needs; on Ravilo Web and the desktop ([window] null) it is as many across as the page's column holds, and the page
 * scrolls. Focus keeps to [gridStep]'s rules; Up from the first row calls [onUp].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TitleGrid(
    count: Int,
    requesters: List<FocusRequester>,
    tileWidth: Dp,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
    window: Dp? = null,
    /** DEB-11543 (DEB-11329 FR-7) — false for a grid of pictures with no face of their own to turn white (a cast face): the cell draws no white card and no 4 % growth, and the picture grows and draws its own line. */
    drawsFace: Boolean = true,
    cellTag: (Int) -> String,
    cell: @Composable (GridCell) -> Unit,
) {
    val tenFoot = titlePageIsTenFoot(LocalLayoutFamily.current, isWebPlatform)
    val density = LocalDensity.current
    val gutter = raviloHPad
    BoxWithConstraints(modifier.fillMaxWidth().testTag(TitleTabsTags.GRID)) {
        val available = maxWidth - gutter * 2
        val columns: Int
        val slot: Dp
        val gap: Dp
        if (tenFoot) {
            columns = TITLE_GRID_TV_COLUMNS
            slot = minOf(tileWidth, (available - 4.dp * (columns - 1)) / columns)
            gap = ((available - slot * columns) / (columns - 1)).coerceAtLeast(4.dp)
        } else {
            gap = 12.dp
            slot = tileWidth
            columns = with(density) { gridColumnsFor(available.toPx(), slot.toPx(), gap.toPx()) }
        }
        val pad = if (tenFoot) 5.dp else 2.dp
        val move: (Int, GridKey) -> Boolean = { index, key ->
            when (val step = gridStep(index, count, columns, key)) {
                is GridStep.To -> requesters.getOrNull(step.index)?.tryRequestFocus()
                GridStep.Stay -> Unit
                GridStep.LeaveUp -> onUp()
            }
            true
        }
        val body: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (rowStart in 0 until count step columns) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (i in rowStart until minOf(rowStart + columns, count)) {
                            val column = i - rowStart
                            GridFace(
                                width = slot, pad = pad, growsFrom = gridGrowthOriginX(column, columns), grows = tenFoot, drawsFace = drawsFace,
                                modifier = Modifier.testTag(cellTag(i)), onKey = { key -> move(i, key) },
                            ) { cell(GridCell(i, slot, pad, column, columns)) }
                        }
                    }
                }
            }
        }
        if (window == null) body()
        else {
            val clearPx = with(density) { TITLE_GRID_FOOT_CLEAR_DP.dp.toPx() }
            val headClearPx = with(density) { TITLE_GRID_HEAD_CLEAR_DP.dp.toPx() }
            val spec = remember(clearPx, headClearPx) {
                object : BringIntoViewSpec {
                    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                        gridWindowScrollDistance(offset, size, containerSize, clearPx, headClearPx)
                }
            }
            CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
                Box(Modifier.heightIn(max = window).verticalScroll(rememberScrollState())) { body() }
            }
        }
    }
}

/**
 * FR-24 — one item's white face: the page's focus look (a white face, dark ink, no ring), growing 4 % from the edge nearest the gutter
 * (the first of a row from its left edge, the last from its right) so nothing focused leaves `raviloHPad`. Arrow keys the tile does not take reach
 * [onKey], which always consumes them: a grid never lets a key fall to the native search.
 */
@Composable
internal fun GridFace(
    width: Dp,
    pad: Dp,
    growsFrom: Float,
    grows: Boolean,
    drawsFace: Boolean,
    modifier: Modifier,
    onKey: (GridKey) -> Boolean,
    content: @Composable () -> Unit,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val scale by animateFloatAsState(if (focused && grows && drawsFace) 1.04f else 1f, if (LocalReducedMotion.current) snap() else tween(150), label = "gridFace")
    Box(
        modifier.width(width)
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(growsFrom, 0.5f) }
            .then(
                // A cell with no face of its own paints nothing and must not clip either: its picture grows past the cell toward the middle of the grid
                // (first and last column) and draws its line there (DEB-12049, FR-7 of one-focus-look-on-the-tv-white-face-no-ring).
                if (drawsFace) Modifier.clip(RoundedCornerShape(12.dp)).background(if (focused) colors.text else androidx.compose.ui.graphics.Color.Transparent)
                else Modifier,
            )
            .onFocusChanged { focused = it.hasFocus }
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> onKey(GridKey.LEFT)
                    Key.DirectionRight -> onKey(GridKey.RIGHT)
                    Key.DirectionUp -> onKey(GridKey.UP)
                    Key.DirectionDown -> onKey(GridKey.DOWN)
                    else -> false
                }
            }
            .padding(pad),
    ) { content() }
}

/** FR-24 — the tile a grid of titles lays out, in this layout: 278 stage px wide on the TV, the computer's own poster size elsewhere. */
@Composable
internal fun titleGridTileWidth(): Dp =
    if (titlePageIsTenFoot(LocalLayoutFamily.current, isWebPlatform)) TITLE_GRID_TILE_DP.dp else posterTileSize().width + 4.dp

/**
 * DEB-11809 (DEB-11329 FR-7) — the space a poster grid leaves between a poster's resting foot and its title on the TV. FR-7 grows the poster
 * [GROW_PICTURE] about its vertical centre, which lowers its foot by half the growth, and draws a [PICTURE_EDGE_WIDTH] line: the title starts below both, so
 * a focused poster never covers the top of its own label. Never less than the row's own 8 dp.
 */
internal fun posterTitleGap(posterHeight: Dp): Dp = maxOf(8.dp, posterHeight * ((GROW_PICTURE - 1f) / 2f) + PICTURE_EDGE_WIDTH)

/**
 * DEB-12064 — stands in for a card or person the caller's requester map has no entry for (a reload of the same title brought a new one). The grid
 * draws it without a requester rather than throwing on the main thread; the page re-keys its map on the ids, so the next composition has the real one.
 */
private val unattachedRequester = FocusRequester()

/** FR-24 — *More Like This*: a poster with its title under it at 26 stage px, cut with an ellipsis. */
@Composable
internal fun RelatedGrid(
    related: List<MediaCard>,
    requesters: Map<String, FocusRequester>,
    onUp: () -> Unit,
    window: Dp?,
    onFocused: (MediaCard) -> Unit,
    onSelect: (MediaCard) -> Unit,
) {
    val tenFoot = titlePageIsTenFoot(LocalLayoutFamily.current, isWebPlatform)
    val fallbackSize = posterTileSize()
    TitleGrid(
        count = related.size, requesters = related.map { requesters[it.id] ?: unattachedRequester }, tileWidth = titleGridTileWidth(), onUp = onUp, window = window,
        drawsFace = !tenFoot,
        cellTag = { TitleTabsTags.related(related[it].id) },
    ) { cell ->
        val card = related[cell.index]
        val poster = if (tenFoot) cell.inner.let { DpSize(it, it * 1.5f) } else fallbackSize   // a poster is 2 : 3
        Tile(
            title = card.title, posterUrl = card.posterUrl, watched = card.watched, upcomingLabel = card.upcomingEpisode,
            upcomingAirUtc = card.upcomingAirUtc, qualityBadge = card.qualityBadge, focusRequester = requesters[card.id],
            posterSize = poster, titleSp = 13.sp, onFace = !tenFoot,
            growOriginX = gridGrowthOriginX(cell.column, cell.columns),
            titleGap = if (tenFoot) posterTitleGap(poster.height) else 8.dp,
            onFocused = { onFocused(card) }, onSelect = { onSelect(card) },
        )
    }
}

/** FR-24 — *Cast & Crew*: an 80 dp face (160 stage px), the name at 26 px and the role at 22 px, both cut with an ellipsis. */
@Composable
internal fun CastGrid(
    people: List<Person>,
    requesters: Map<String, FocusRequester>,
    onUp: () -> Unit,
    window: Dp?,
    onFocused: (Person) -> Unit,
    onSelect: ((Person) -> Unit)?,
) {
    // DEB-11543 (DEB-11329 FR-7) — on the TV a cast face is a picture: it grows 1.10 and draws its own 3 dp line, so the cell paints no white card under it.
    val tenFoot = titlePageIsTenFoot(LocalLayoutFamily.current, isWebPlatform)
    TitleGrid(
        count = people.size, requesters = people.map { requesters[it.id] ?: unattachedRequester }, tileWidth = titleGridTileWidth(), onUp = onUp, window = window,
        drawsFace = !tenFoot,
        cellTag = { TitleTabsTags.cast(people[it].id) },
    ) { cell ->
        val person = people[cell.index]
        CastCircle(
            person = person, focusRequester = requesters[person.id], faceSize = TITLE_GRID_FACE_DP.dp, width = cell.inner, onFace = !tenFoot,
            growOriginX = gridGrowthOriginX(cell.column, cell.columns),
            onFocused = { onFocused(person) }, onSelect = onSelect?.let { cb -> { cb(person) } },
        )
    }
}
