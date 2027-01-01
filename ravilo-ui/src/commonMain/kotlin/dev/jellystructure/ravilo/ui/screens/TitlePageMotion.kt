package dev.jellystructure.ravilo.ui.screens

import kotlin.math.abs

/*
 * DEB-10870 (DEB-10830 FR-24, FR-25) — the pure rules of the title page's two new behaviours: the move between tabs and the grids'
 * focus. Nothing here draws; the composables read these, and the desktop tests walk them without a screen.
 */

// ── FR-25 — the tabs move ───────────────────────────────────────────────────────────────────────────────────────────────

/** FR-25 — a move lands 220 ms after the last press. */
internal const val TAB_MOVE_MS = 220L

/** FR-25 — the outgoing content has faded out by 45 % of the move (100 ms). */
internal const val TAB_OUT_FADE_MS = 100L

/** FR-25 — the incoming content starts at 25 % of the move (55 ms)… */
internal const val TAB_IN_START_MS = 55L

/**
 * FR-25 — …but a tab that was the target for under 120 ms is never built, so the incoming content is built when 120 ms have passed with no
 * further press, and it comes in over what is left of the move (so a lone press still lands at 220 ms). The two numbers are the design's
 * (round 5, *Holding Right*); built-at-55 would build every tab a held key passes through.
 */
internal const val TAB_BUILD_AFTER_MS = 120L

/** FR-25 — the open tab's bar arrives at 80 % of the move (176 ms). */
internal const val TAB_BAR_MS = 176

/** FR-25 — the outgoing content moves 48 stage px (24 dp) toward the side it lies on; the incoming one comes in from 120 px (60 dp). */
internal const val TAB_OUT_SHIFT_DP = 24f
internal const val TAB_IN_SHIFT_DP = 60f

/** FR-25 — how far the outgoing content moves and how far out the incoming one starts; the phone's are 19 dp and 48 dp. */
internal data class TabShift(val outDp: Float, val inDp: Float) {
    companion object {
        val Wide = TabShift(TAB_OUT_SHIFT_DP, TAB_IN_SHIFT_DP)
        val Phone = TabShift(19f, 48f)
    }
}

/** One tab's content as it is drawn at an instant: [offsetDp] along x, [alpha] 0..1. */
internal data class TabLayer(val tab: TitleTab, val offsetDp: Float, val alpha: Float)

/** The ease-out both fades and both slides use: `1 − (1 − t)³`. */
internal fun easeOut(t: Float): Float {
    val x = (1f - t.coerceIn(0f, 1f))
    return 1f - x * x * x
}

/**
 * FR-25 — one move: the [outgoing] content (null when nothing was on screen), the [target] it comes to, and which side the target lies on
 * ([side] +1 to the right of what was open, −1 to its left). A move that interrupts another starts from where that one was drawn:
 * [outFromOffset] and [outFromAlpha] are the outgoing layer's state at [startMs], and a [target] that is already the layer drawn
 * ([inFromAlpha] > 0) continues from its drawn state and needs no build.
 */
internal data class TabMove(
    val outgoing: TitleTab?,
    val outFromOffset: Float,
    val outFromAlpha: Float,
    val target: TitleTab,
    val side: Int,
    val startMs: Long,
    val inFromOffset: Float,
    val inFromAlpha: Float,
    val shift: TabShift = TabShift.Wide,
) {
    /** Milliseconds from the start at which the target is built: at once when it is already on screen, else [TAB_BUILD_AFTER_MS]. */
    val buildAtMs: Long get() = if (inFromAlpha > 0f) 0L else TAB_BUILD_AFTER_MS

    fun settled(nowMs: Long): Boolean = nowMs - startMs >= TAB_MOVE_MS

    /** The outgoing layer at [nowMs], or null once it has faded out. */
    fun outgoingLayer(nowMs: Long): TabLayer? {
        val tab = outgoing ?: return null
        val elapsed = (nowMs - startMs).coerceAtLeast(0L)
        if (elapsed >= TAB_OUT_FADE_MS || outFromAlpha <= 0f) return null
        val eased = easeOut(elapsed.toFloat() / TAB_MOVE_MS)
        val rest = -side * shift.outDp
        return TabLayer(tab, outFromOffset + (rest - outFromOffset) * eased, outFromAlpha * (1f - elapsed.toFloat() / TAB_OUT_FADE_MS))
    }

    /** The incoming layer at [nowMs], or null while the target is not built yet. */
    fun incomingLayer(nowMs: Long): TabLayer? {
        val elapsed = (nowMs - startMs).coerceAtLeast(0L)
        if (elapsed < buildAtMs) return null
        if (elapsed >= TAB_MOVE_MS) return TabLayer(target, 0f, 1f)
        val begin = maxOf(TAB_IN_START_MS, buildAtMs)
        val p = easeOut((elapsed - begin).coerceAtLeast(0L).toFloat() / (TAB_MOVE_MS - begin))
        val fromOffset = if (inFromAlpha > 0f) inFromOffset else side * shift.inDp
        return TabLayer(target, fromOffset * (1f - p), inFromAlpha + (1f - inFromAlpha) * p)
    }

    /** What is drawn at [nowMs]: at most the outgoing layer and the incoming one, outgoing first. */
    fun layers(nowMs: Long): List<TabLayer> = listOfNotNull(outgoingLayer(nowMs), incomingLayer(nowMs))

    /**
     * The tabs that are built (composed) at [nowMs]: the outgoing one until the incoming is built (so the content's height does not collapse
     * between the two), then the target. A tab passed through in under [TAB_BUILD_AFTER_MS] is never in this list.
     */
    fun built(nowMs: Long): List<TitleTab> {
        if (settled(nowMs)) return listOf(target)
        val elapsed = (nowMs - startMs).coerceAtLeast(0L)
        val out = outgoing?.takeIf { it != target }
        return buildList {
            if (out != null && (elapsed < buildAtMs || outgoingLayer(nowMs) != null)) add(out)
            if (elapsed >= buildAtMs) add(target)
        }
    }

    companion object {
        /**
         * FR-25 — the move a press at [nowMs] starts: from [shown] (the tab the last move was heading for) to [to], on the order [tabs] are
         * drawn in. When [previous] is still moving, the layer drawn most strongly at [nowMs] becomes the outgoing one from its drawn offset
         * and alpha, so only one move is ever on screen; a layer that was never built is not drawn.
         */
        fun restart(previous: TabMove?, tabs: List<TitleTab>, shown: TitleTab, to: TitleTab, nowMs: Long, shift: TabShift = TabShift.Wide): TabMove {
            val side = if (tabs.indexOf(to) >= tabs.indexOf(shown)) 1 else -1
            val moving = previous?.takeIf { !it.settled(nowMs) }
            val drawn = moving?.layers(nowMs)?.filter { it.alpha > 0f }?.maxByOrNull { it.alpha }
            return when {
                moving == null -> TabMove(shown, 0f, 1f, to, side, nowMs, 0f, 0f, shift)   // nothing was moving: the shown tab is on screen, whole
                drawn == null -> TabMove(null, 0f, 0f, to, side, nowMs, 0f, 0f, shift)     // a move with nothing on screen yet: a tab never built is not drawn
                drawn.tab == to -> TabMove(null, 0f, 0f, to, side, nowMs, drawn.offsetDp, drawn.alpha, shift)
                else -> TabMove(drawn.tab, drawn.offsetDp, drawn.alpha, to, side, nowMs, 0f, 0f, shift)
            }
        }
    }
}

// ── FR-24 — the grids ───────────────────────────────────────────────────────────────────────────────────────────────────

/** FR-24 — six across on the TV (and the Samsung app). */
internal const val TITLE_GRID_TV_COLUMNS = 6

/** FR-24 — the TV's grid tile: 278 stage px (139 dp) wide, a 258 × 387 poster (129 × 193.5 dp) or a 160 px (80 dp) face inside it. */
internal const val TITLE_GRID_TILE_DP = 139f
internal const val TITLE_GRID_TILE_PAD_DP = 5f
internal const val TITLE_GRID_FACE_DP = 80f

/** FR-24 — the row the focused item comes wholly into the window with 24 stage px (12 dp) clear of the foot. */
internal const val TITLE_GRID_FOOT_CLEAR_DP = 12f

/**
 * DEB-12063 (DEB-11329 FR-7) — the room a focused poster keeps above its resting top going up: its 1.10 growth about the centre lifts a 193.5 dp poster 9.7 dp, and the
 * 3 dp line sits outside that, so 12.7 dp; 14 dp clears both. A grid at rest already has 15 dp there (10 dp of padding, the cell's 5 dp), so the first row rests at the top.
 */
internal const val TITLE_GRID_HEAD_CLEAR_DP = 14f

internal enum class GridKey { LEFT, RIGHT, UP, DOWN }

/** What a key does in a grid: move to an item, stay put (the key is consumed), or leave upward for the tab row. */
internal sealed interface GridStep {
    data class To(val index: Int) : GridStep
    data object Stay : GridStep
    data object LeaveUp : GridStep
}

/**
 * FR-24 — where [key] takes focus from item [index] of [count] laid [columns] across. Left from the first of a row and Right from the last
 * stay put (nothing wraps); Down and Up keep the column, and when the row below is shorter focus goes to its last item; Down from the last
 * row does nothing; Up from the first row returns to the tab.
 */
internal fun gridStep(index: Int, count: Int, columns: Int, key: GridKey): GridStep {
    if (count <= 0 || columns <= 0 || index !in 0 until count) return GridStep.Stay
    val row = index / columns
    val lastRow = (count - 1) / columns
    return when (key) {
        GridKey.LEFT -> if (index % columns == 0) GridStep.Stay else GridStep.To(index - 1)
        GridKey.RIGHT -> if (index % columns == columns - 1 || index == count - 1) GridStep.Stay else GridStep.To(index + 1)
        GridKey.UP -> if (row == 0) GridStep.LeaveUp else GridStep.To(index - columns)
        GridKey.DOWN -> when {
            row == lastRow -> GridStep.Stay
            index + columns >= count -> GridStep.To(count - 1)
            else -> GridStep.To(index + columns)
        }
    }
}

/**
 * FR-24 — how many tiles of [tilePx] with [gapPx] between them fit across [availablePx] (the page's column on Ravilo Web and the desktop: nine at
 * 1440 × 900); at least one.
 */
internal fun gridColumnsFor(availablePx: Float, tilePx: Float, gapPx: Float): Int =
    if (tilePx <= 0f) 1 else ((availablePx + gapPx) / (tilePx + gapPx)).toInt().coerceAtLeast(1)

/**
 * FR-24 — the window's scroll for the item at [offset] (its top in the window, in px) and [size] tall: none while it is wholly inside, going
 * down just far enough that its foot is [clearPx] above the window's foot, going up just far enough that its top is [headClearPx] below the window's top (room for the growth and the line of a focused picture; the scroll stops at 0, so the first row rests at the top). Positive scrolls
 * the content up. An item taller than the window rests with its top at the window's.
 */
internal fun gridWindowScrollDistance(offset: Float, size: Float, containerSize: Float, clearPx: Float, headClearPx: Float = 0f): Float = when {
    offset < headClearPx -> offset - headClearPx
    size + clearPx > containerSize -> offset
    offset + size > containerSize - clearPx -> offset + size - (containerSize - clearPx)
    else -> 0f
}

/** The focus growth's anchor of the item in [column] of [columns]: the first of a row from its left edge (0), the last from its right (1), else its centre. */
internal fun gridGrowthOriginX(column: Int, columns: Int): Float = when {
    columns <= 1 -> 0.5f
    column == 0 -> 0f
    column == columns - 1 -> 1f
    else -> 0.5f
}

/** True when [a] and [b] are the same drawn state to a pixel: for the tests of a move restarting from where the content is drawn. */
internal fun sameDrawn(a: TabLayer?, b: TabLayer?): Boolean =
    a != null && b != null && a.tab == b.tab && abs(a.offsetDp - b.offsetDp) < 0.01f && abs(a.alpha - b.alpha) < 0.001f
