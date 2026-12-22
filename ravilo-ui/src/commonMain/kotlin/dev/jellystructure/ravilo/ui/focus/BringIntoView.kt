package dev.jellystructure.ravilo.ui.focus

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import kotlinx.coroutines.launch

/**
 * Edge-based bring-into-view for **vertical** scroll containers (R45): scroll only enough to reveal
 * content that is genuinely clipped, and return 0 for content already fully in view. Compose's focus
 * machinery requests bring-into-view whenever a focusable gains focus; the default behaviour can pull
 * an already-visible target (e.g. the detail Play button sitting in the lower third of a full-bleed
 * hero) toward the viewport, scrolling the hero out of frame on entry. This makes that a no-op while
 * still revealing off-screen targets (used together with the explicit snap-to-top on the actions row).
 *
 * Use [rememberEdgeBringIntoViewSpec] in screens where a [peekDp] peek-ahead on the bottom is needed
 * (e.g. the home screen showing a glimpse of the next row when a row gains focus).
 */
@OptIn(ExperimentalFoundationApi::class)
val EdgeBringIntoViewSpec: BringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < 0f -> offset                                   // clipped at the top → reveal
        offset + size > containerSize -> offset + size - containerSize  // clipped at the bottom → reveal
        else -> 0f                                              // fully visible → don't move
    }
}

/**
 * R367 (FR-R367-1/3) — the one framing rule every vertical page uses, as a pure distance (beside R250's
 * [gutterBringIntoViewDistance]): `offset`/`size` are the target's top and height in the list, `containerSize` the
 * list's height; [topPx] is the inset a target's top is never pushed above, [centerPx] the focus band's lower edge
 * (`> 0` = the band is on, R140), [peekPx] how much of the next row a bottom reveal shows when the band is off.
 *
 * Every target, whatever its size, has a non-empty set of offsets where the distance is 0, and one step reaches it.
 * The body it replaces had none for a target taller than `container − top` with the band on: its bottom branch was not
 * gated on the band, so it pushed the target down by the overflow **plus the peek**, the top branch pulled it back,
 * and Compose's bring-into-view re-aimed every frame — Discover's rows bouncing (a 357 dp row in a 338 dp list).
 */
fun edgeBandScrollDistance(offset: Float, size: Float, containerSize: Float, topPx: Float, centerPx: Float, peekPx: Float): Float {
        if (centerPx > 0f) {
            // Band on: a target that fits rests with its top in [topPx, centerPx] and its bottom on screen; one that
            // does not fit rests with its top exactly at the inset, and the peek is what gives way (FR-R367-2).
            val maxTop = maxOf(topPx, minOf(centerPx, containerSize - size))
            return when {
                offset < topPx -> offset - topPx
                offset > maxTop -> offset - maxTop
                else -> 0f
            }
        }
        // Band off (the detail pages): reveal a clipped bottom with the peek, but never push the top above the inset.
        return when {
            offset < topPx -> offset - topPx
            offset + size > containerSize -> minOf(offset + size - containerSize + peekPx, offset - topPx)
            else -> 0f
        }
}

/**
 * R367 (FR-R367-3) — every caller's framing numbers in one place (dp, and the band as a fraction of the list's
 * height), so the convergence test covers each of them: **a new caller adds its band to [EDGE_BANDS]**.
 */
data class EdgeBand(val topInsetDp: Float, val centerLineFraction: Float, val peekDp: Float) {
    companion object {
        /** Home (R140): the heading clears the overlay app bar (60) + its own 64 dp band; next row peeking. */
        val HOME = EdgeBand(124f, 0.3f, 150f)
        /** A channel / collection page: as Home. */
        val CHANNEL = EdgeBand(124f, 0.3f, 150f)
        /** Discover → Request (R367 Fix 2): the list starts below the tab strip and nothing overlays it — inset 0. */
        val DISCOVER_REQUEST = EdgeBand(0f, 0.3f, 150f)
        /** Discover → Coming Soon (DEB-6651): the same region as Request — inset 0, band, peek — so its row and tile requests share one resting place. */
        val DISCOVER_COMING_SOON = EdgeBand(0f, 0.3f, 150f)
        /** Discover → the walls (R367 Fix 2): inset 0, as Request. */
        val DISCOVER_WALLS = EdgeBand(0f, 0.3f, 120f)
        /** Movie and series detail: app bar + 24, no band, a small peek. */
        val DETAIL = EdgeBand(84f, 0f, 60f)
    }
}

/** R367 — every caller's band (see [EdgeBand]). */
val EDGE_BANDS: List<EdgeBand> = listOf(EdgeBand.HOME, EdgeBand.CHANNEL, EdgeBand.DISCOVER_REQUEST, EdgeBand.DISCOVER_COMING_SOON, EdgeBand.DISCOVER_WALLS, EdgeBand.DETAIL)

/**
 * The density-aware spec for a vertical list (R45/R65/R140): see [edgeBandScrollDistance] for the rule.
 * - [peekDp] > 0: scroll [peekDp] further past a bottom clip so the next row is partly visible (band off).
 * - [topInsetDp] > 0 (R65): a top-clipped target is revealed at the inset (an overlay app bar), not at y = 0.
 * - [centerLineFraction] > 0 (R140): a focus band for downward navigation, as a fraction of the list's height.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberEdgeBringIntoViewSpec(peekDp: Dp = 0.dp, topInsetDp: Dp = 0.dp, centerLineFraction: Float = 0f): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density, peekDp, topInsetDp, centerLineFraction) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                edgeBandScrollDistance(
                    offset, size, containerSize,
                    topPx = with(density) { topInsetDp.toPx() },
                    centerPx = containerSize * centerLineFraction,   // fraction of viewport → density-independent
                    peekPx = with(density) { peekDp.toPx() },
                )
        }
    }
}

/** R367 — [rememberEdgeBringIntoViewSpec] for one of [EDGE_BANDS]. */
@Composable
fun rememberEdgeBringIntoViewSpec(band: EdgeBand): BringIntoViewSpec =
    rememberEdgeBringIntoViewSpec(peekDp = band.peekDp.dp, topInsetDp = band.topInsetDp.dp, centerLineFraction = band.centerLineFraction)

/**
 * R250 (FR-R250-6) — pure distance for [rememberGutterBringIntoViewSpec]: a focused item is never
 * closer than [gutterPx] to either edge of the container. A merely *focused* season pill used to be
 * brought to the viewport edge (the lazy row's default), inside the content padding — Season 17 sat
 * 25 px from the screen edge on the stue TV. Selection-driven `scrollToItem` (R201) is unaffected.
 *
 * DEB-9894 (R187 FR-RV-BROWSE1-4a) — an item wider than the space between the gutters rests with its start on the
 * start gutter. Without that branch it had no resting place: the end rule pushed it past the start gutter, the start
 * rule pulled it back, and Compose re-aimed every frame (the bounce R367 removed from [edgeBandScrollDistance]).
 */
fun gutterBringIntoViewDistance(offset: Float, size: Float, containerSize: Float, gutterPx: Float): Float = when {
    offset < gutterPx -> offset - gutterPx                                            // clipped / inside the start gutter → reveal at the gutter
    size > containerSize - 2 * gutterPx -> offset - gutterPx                          // too wide for both gutters → the start one wins
    offset + size > containerSize - gutterPx -> offset + size - (containerSize - gutterPx)  // inside the end gutter → reveal at the gutter
    else -> 0f
}

/** R250 (FR-R250-6) — a horizontal bring-into-view spec whose margin on both sides is [gutter]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberGutterBringIntoViewSpec(gutter: Dp): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density, gutter) {
        val gutterPx = with(density) { gutter.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                gutterBringIntoViewDistance(offset, size, containerSize, gutterPx)
        }
    }
}

/**
 * DEB-10024 (R187 FR-RV-BROWSE1-4a) — an item whose size changes while it has focus asks for its place again. Focus asks
 * once, with the size the item has at that moment; a chip whose label goes semi-bold with focus is a few px wider one
 * frame later, and one that already rested on the end gutter was left that far inside it (Left from Sort onto the last
 * filter chip: 3.5 dp on the lab TV). [focused] is read only when the size has changed.
 */
fun Modifier.keepsItsPlaceWhenResized(focused: () -> Boolean): Modifier = this then ResizedWithFocusElement(focused)

private data class ResizedWithFocusElement(val focused: () -> Boolean) : ModifierNodeElement<ResizedWithFocusNode>() {
    override fun create() = ResizedWithFocusNode(focused)
    override fun update(node: ResizedWithFocusNode) { node.focused = focused }
}

private class ResizedWithFocusNode(var focused: () -> Boolean) : Modifier.Node(), LayoutAwareModifierNode {
    private var size: IntSize? = null

    override fun onRemeasured(size: IntSize) {
        val was = this.size
        this.size = size
        // The first size is the item being laid out, not a change; the request is the item's own bounds, read every frame.
        if (was != null && was != size && focused()) coroutineScope.launch { bringIntoView() }
    }
}

/**
 * DEB-9828 (FR-9) — pure distance for [rememberBelowBarBringIntoViewSpec]: [pageDistance] is what the page's own rule
 * scrolls by for a target whose top is at [offset]. Where that would rest the target with its top above [topPx] — under
 * an overlay bar — the target rests at the inset instead; any other target moves exactly as the page's rule moves it.
 */
fun belowBarScrollDistance(offset: Float, pageDistance: Float, topPx: Float): Float =
    if (offset - pageDistance < topPx) offset - topPx else pageDistance

/**
 * DEB-9828 (FR-9) — [page]'s rule for a page that gained an overlay bar and keeps its own scrolling: a focused control
 * never rests under the bar ([topInset], the detail pages' app bar + 24), and nothing else about the page's scroll changes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberBelowBarBringIntoViewSpec(page: BringIntoViewSpec, topInset: Dp = EdgeBand.DETAIL.topInsetDp.dp): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(page, density, topInset) {
        val topPx = with(density) { topInset.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                belowBarScrollDistance(offset, page.calculateScrollDistance(offset, size, containerSize), topPx)
        }
    }
}

/** DEB-9891 (R367, FR-R367-4) — the TV's bottom edge: what a title page's row keeps clear under its last line. */
val TvBottomEdge: Dp = 48.dp

/**
 * DEB-9891 (R367, FR-R367-4) — the rect a title page's row asks for when something in it takes focus, as a pure rect
 * (beside [edgeBandScrollDistance]): [target] is the focused tile or chip in the row's coordinates, [rowHeight] the
 * row's height, [padBelowPx] the track padding under its last line. The rect keeps the target's top and sides and ends
 * [edgePx] under the row's last line, so a card and the chip under it ask for the same place.
 */
fun rowRequestAboveBottomEdge(target: Rect, rowHeight: Float, padBelowPx: Float, edgePx: Float): Rect =
    Rect(target.left, target.top, target.right, maxOf(target.bottom, rowHeight - padBelowPx) + edgePx)

/**
 * DEB-9891 (R367, FR-R367-4) — on a row of a title page, in the TV layout: the row's last line (the chips under the
 * episode cards, a cast member's role, a poster's caption) rests [TvBottomEdge] above the list's bottom while anything
 * in the row has focus. The detail band has no bottom edge of its own — a target that is wholly on screen never moves —
 * so the focused tile's request is stretched down instead ([rowRequestAboveBottomEdge]). It stays **one** request per
 * focus move (R367): nothing is added beside it. [padBelow] is the row's bottom content padding. Phone and desktop: no-op.
 */
@Composable
fun Modifier.restsAboveTvBottomEdge(padBelow: Dp): Modifier =
    if (LocalLayoutFamily.current == LayoutFamily.TV) this then RowAboveBottomEdgeElement(padBelow, TvBottomEdge) else this

private data class RowAboveBottomEdgeElement(val padBelow: Dp, val edge: Dp) : ModifierNodeElement<RowAboveBottomEdgeNode>() {
    override fun create() = RowAboveBottomEdgeNode(padBelow, edge)
    override fun update(node: RowAboveBottomEdgeNode) { node.padBelow = padBelow; node.edge = edge }
}

private class RowAboveBottomEdgeNode(var padBelow: Dp, var edge: Dp) : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        // Hand the request on to the page's list, stretched; read every frame, as the list reads it.
        bringIntoView {
            val target = boundsProvider()
            if (target == null || !isAttached || !childCoordinates.isAttached) return@bringIntoView null
            val row = requireLayoutCoordinates()
            val density = requireDensity()
            rowRequestAboveBottomEdge(
                target.translate(row.localPositionOf(childCoordinates, Offset.Zero)), row.size.height.toFloat(),
                padBelowPx = with(density) { padBelow.toPx() }, edgePx = with(density) { edge.toPx() },
            )
        }
    }
}

/**
 * R72 (requirement 3) — a title page back to how it opened when its buttons take focus: the list at its start, the hero
 * (item 0) whole on screen. `scroll(UserInput)`, so it wins over the focused button's own bring-into-view.
 *
 * DEB-9981 — the distance used to be the first visible item's offset, which reaches the start only while the hero is
 * that item. On a film with an About section the cast row rests with the hero off screen: Up then moved the page by
 * About's offset, took the scroll from the button's bring-into-view, and left Play under the top bar or above the screen.
 * Each step is now the first item's offset plus, while the hero is not that item, one screen — until the list is at its start.
 */
suspend fun LazyListState.reframeFromItsStart() = scroll(MutatePriority.UserInput) {
    while (firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0) {
        val step = firstVisibleItemScrollOffset + if (firstVisibleItemIndex > 0) layoutInfo.viewportSize.height else 0
        if (scrollBy(-step.toFloat()) == 0f) break
    }
}
