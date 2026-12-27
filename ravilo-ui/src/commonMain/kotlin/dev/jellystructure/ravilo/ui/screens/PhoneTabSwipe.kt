package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/*
 * DEB-10872 (DEB-10830 FR-26, FR-25) — the phone's sideways swipe between tabs. The finish-or-spring-back decision, which tab lies beside the open
 * one and where the bar is are pure functions here; the pager below draws them. The content follows the finger 1 : 1 with no fade, the neighbouring
 * tab's content comes in beside it, and the bar under the tab row moves between the two words in step.
 */

/** FR-26 — past this fraction of the content's width a released drag finishes into the neighbouring tab. */
internal const val SWIPE_FINISH_FRACTION = 0.5f

/** FR-26 — a release faster than this, along the drag, is a fling and finishes whatever the distance (dp per second). */
internal const val SWIPE_FLING_DP_PER_S = 600f

/** FR-26 — from the first tab rightwards or the last leftwards the content resists: it follows the finger at this fraction. */
internal const val SWIPE_EDGE_RESIST = 0.35f

/**
 * FR-26 — whether a released drag finishes into the neighbouring tab (true) or springs back (false). [draggedFraction] is how far the content
 * moved, as a fraction of its width, in the direction of the drag; [flingDpPerS] is the release's speed along that direction (negative when the
 * finger turned back). Past half, or a fling, finishes; **an edge tab never finishes outward** ([hasNeighbour] false).
 */
internal fun swipeFinishes(draggedFraction: Float, flingDpPerS: Float, hasNeighbour: Boolean): Boolean {
    if (!hasNeighbour || draggedFraction <= 0f) return false
    return draggedFraction > SWIPE_FINISH_FRACTION || flingDpPerS >= SWIPE_FLING_DP_PER_S
}

/** FR-26 — the tab that lies beside [open] on the side the content has been dragged away from: a drag to the left shows the next, to the right the previous. */
internal fun swipeNeighbour(tabs: List<TitleTab>, open: TitleTab, drag: Float): TitleTab? {
    if (drag == 0f) return null
    val i = tabs.indexOf(open)
    if (i < 0) return null
    return tabs.getOrNull(if (drag < 0f) i + 1 else i - 1)
}

/** FR-26 — the drawn offset of the open content for a finger that has travelled [raw] px: 1 : 1, or resisted when there is no tab on that side. */
internal fun swipeShown(raw: Float, hasNeighbour: Boolean): Float = if (hasNeighbour) raw else raw * SWIPE_EDGE_RESIST

/** FR-26 — the bar's place, as a (fractional) tab index, [fraction] of the way from tab [from] to tab [to]. */
internal fun swipeBarIndex(from: Int, to: Int, fraction: Float): Float = from + (to - from) * fraction.coerceIn(0f, 1f)

/** FR-25 — the ease-out both the finish and the bar use. */
private val EaseOutCubic = Easing { easeOut(it) }

/** The state of [PhoneTabPager]: the tab move a tap makes, the bar, and the swipe in progress. */
@Stable
internal class PhoneTabPagerState(first: TitleTab, firstIndex: Int) {
    val slide = TabSlide(first, TabShift.Phone)
    val bar = Animatable(firstIndex.toFloat())

    /** What the open content is drawn offset by, px (positive to the right). */
    var drag by mutableFloatStateOf(0f)
        internal set

    /** How far the finger has travelled, px, before resistance. */
    var raw = 0f
        internal set
    var widthPx by mutableFloatStateOf(0f)
        internal set
    internal var settling: Job? = null

    /** The bar's place at this instant: in step with the finger while a neighbour is coming in, else where the last move left it. */
    fun barPosition(tabs: List<TitleTab>, open: TitleTab): Float {
        val d = drag
        val w = widthPx
        if (d == 0f || w <= 0f) return bar.value
        val neighbour = swipeNeighbour(tabs, open, d) ?: return bar.value
        return swipeBarIndex(tabs.indexOf(open), tabs.indexOf(neighbour), abs(d) / w)
    }

    internal suspend fun springBack(reduced: Boolean) {
        if (!reduced && drag != 0f) animate(drag, 0f, animationSpec = spring(stiffness = 500f)) { v, _ -> drag = v }
        drag = 0f; raw = 0f
    }

    /** Finishes into [neighbour] (drawn [side] of the open one): the content lands over what is left of FR-25's move, then the page's open tab follows. */
    internal suspend fun finish(neighbour: TitleTab, neighbourIndex: Int, side: Int, reduced: Boolean, onOpen: (TitleTab) -> Unit) {
        val target = -side * widthPx
        if (!reduced && widthPx > 0f) {
            val left = (abs(target - drag) / widthPx).coerceIn(0f, 1f)
            animate(drag, target, animationSpec = tween((TAB_MOVE_MS * left).toInt().coerceAtLeast(60), easing = EaseOutCubic)) { v, _ -> drag = v }
        }
        bar.snapTo(neighbourIndex.toFloat())
        slide.snapTo(neighbour)
        onOpen(neighbour)
        drag = 0f; raw = 0f
    }
}

/**
 * FR-26, FR-25 — the open tab's content on the phone, and the moves between tabs. A tap on a word moves as FR-25 does (220 ms, 19 dp out and 48 dp
 * in, `transform` and `opacity` only, a cut under reduced motion); a drag that starts mostly sideways takes the content 1 : 1 with the neighbouring tab
 * beside it, and on release past half or on a fling it finishes, otherwise it springs back. A mostly vertical drag is the page's own scroll. [content]
 * is built for each tab on screen.
 */
@Composable
internal fun PhoneTabPager(
    state: PhoneTabPagerState,
    open: TitleTab,
    tabs: List<TitleTab>,
    onOpen: (TitleTab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (TitleTab) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val tabsNow by rememberUpdatedState(tabs)
    val openNow by rememberUpdatedState(open)
    val onOpenNow by rememberUpdatedState(onOpen)
    val reducedNow by rememberUpdatedState(reduced)
    LaunchedEffect(open, reduced) { state.slide.follow(open, { tabsNow }, reduced) }
    // FR-25 — the open tab's bar travels between the two words on an ease-out, arriving at 80 % of the move (176 ms).
    val openIndex = tabs.indexOf(open)
    LaunchedEffect(openIndex, reduced) {
        if (openIndex < 0) return@LaunchedEffect
        if (reduced) state.bar.snapTo(openIndex.toFloat())
        else state.bar.animateTo(openIndex.toFloat(), tween(TAB_BAR_MS, easing = EaseOutCubic))
    }
    // Which side the neighbour lies on: only a change of side recomposes, not every frame of the finger.
    val side by remember(state) { derivedStateOf { if (state.drag < 0f) 1 else if (state.drag > 0f) -1 else 0 } }
    val neighbour = if (side == 0) null else tabs.getOrNull(tabs.indexOf(open) + side)
    val shown = (state.slide.built + listOfNotNull(neighbour)).distinct()
    val dragState = rememberDraggableState { delta ->
        state.raw += delta
        state.drag = swipeShown(state.raw, swipeNeighbour(tabsNow, openNow, state.raw) != null)
    }
    Box(
        modifier.onSizeChanged { state.widthPx = it.width.toFloat() }.draggable(
            state = dragState, orientation = Orientation.Horizontal,
            onDragStarted = {
                state.settling?.cancel()
                state.slide.snapTo(openNow)   // a swipe takes the content as it rests; no tap's move runs under the finger
                state.raw = state.drag
            },
            onDragStopped = { velocityPxPerS ->
                val d = state.drag
                val w = state.widthPx
                val next = swipeNeighbour(tabsNow, openNow, d)
                val along = (if (d < 0f) -velocityPxPerS else velocityPxPerS) / density
                val finishes = w > 0f && swipeFinishes(abs(d) / w, along, next != null)
                state.settling = scope.launch {
                    if (finishes && next != null) state.finish(next, tabsNow.indexOf(next), if (d < 0f) 1 else -1, reducedNow, onOpenNow)
                    else state.springBack(reducedNow)
                }
            },
        ),
    ) {
        shown.forEach { tab ->
            androidx.compose.runtime.key(tab) {
                Box(
                    Modifier.graphicsLayer {
                        val layer = state.slide.layerOf(tab)
                        translationX = layer.offsetDp * density + state.drag + if (tab == neighbour) side * state.widthPx else 0f
                        alpha = if (tab == neighbour) 1f else layer.alpha   // the finger moves the content with no fade
                    },
                ) { content(tab) }
            }
        }
    }
}
