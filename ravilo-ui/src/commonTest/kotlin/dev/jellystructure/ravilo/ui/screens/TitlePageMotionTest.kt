package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10870 (DEB-10830 FR-24, FR-25) — the pure rules of the title page's two new behaviours: the move between tabs (220 ms, restarts from where the
 * content is drawn, a tab passed through in under 120 ms is never built) and the grids' focus and window.
 */
class TitlePageMotionTest {
    private val tabs = listOf(TitleTab.EPISODES, TitleTab.DETAILS, TitleTab.CAST, TitleTab.RELATED)

    // ── FR-25 — the tabs move ──────────────────────────────────────────────────────────────────────

    @Test fun `a lone press moves 220 ms, the outgoing tab gone by 100 ms and the incoming tab built at 120 and landed at 220`() {
        val m = TabMove.restart(null, tabs, TitleTab.DETAILS, TitleTab.CAST, nowMs = 1_000)
        assertEquals(listOf(TitleTab.DETAILS), m.built(1_000))
        assertEquals(TabLayer(TitleTab.DETAILS, 0f, 1f), m.outgoingLayer(1_000))
        assertNull(m.incomingLayer(1_000 + 119), "not built before 120 ms")
        assertNull(m.outgoingLayer(1_000 + 100), "faded out by 45 % of the move")
        assertEquals(listOf(TitleTab.CAST), m.built(1_000 + 120))
        val atBuild = m.incomingLayer(1_000 + 120)!!
        assertEquals(TitleTab.CAST, atBuild.tab)
        assertTrue(atBuild.alpha < 0.05f, "it comes in from nothing")
        assertEquals(TabLayer(TitleTab.CAST, 0f, 1f), m.incomingLayer(1_000 + 220))
        assertTrue(m.settled(1_000 + 220))
        assertFalse(m.settled(1_000 + 219))
    }

    @Test fun `the outgoing content moves toward the side it lies on and the incoming one comes from the side it lies on`() {
        val right = TabMove.restart(null, tabs, TitleTab.DETAILS, TitleTab.CAST, nowMs = 0)
        assertTrue(right.outgoingLayer(60)!!.offsetDp < 0f, "Details lies to the left of Cast: it leaves to the left")
        assertTrue(right.incomingLayer(150)!!.offsetDp > 0f, "Cast comes in from the right")
        val left = TabMove.restart(null, tabs, TitleTab.CAST, TitleTab.DETAILS, nowMs = 0)
        assertTrue(left.outgoingLayer(60)!!.offsetDp > 0f, "mirrored")
        assertTrue(left.incomingLayer(150)!!.offsetDp < 0f)
    }

    @Test fun `the outgoing and incoming layers are never both at full strength`() {
        val m = TabMove.restart(null, tabs, TitleTab.DETAILS, TitleTab.CAST, nowMs = 0)
        for (t in 0L..220L step 4L) {
            val layers = m.layers(t)
            if (layers.size == 2) assertTrue(layers.sumOf { it.alpha.toDouble() } <= 1.2, "at $t ms: $layers")
        }
    }

    @Test fun `a press at 60 ms restarts the move from the drawn offset, and lands 220 ms after that press`() {
        val first = TabMove.restart(null, tabs, TitleTab.EPISODES, TitleTab.DETAILS, nowMs = 0)
        val drawn = first.outgoingLayer(60)!!
        val second = TabMove.restart(first, tabs, TitleTab.DETAILS, TitleTab.CAST, nowMs = 60)
        assertEquals(TitleTab.EPISODES, second.outgoing, "the layer drawn at 60 ms is the one that leaves")
        assertEquals(drawn.offsetDp, second.outFromOffset, 0.001f)
        assertEquals(drawn.alpha, second.outFromAlpha, 0.001f)
        assertTrue(sameDrawn(drawn, second.outgoingLayer(60)), "no jump at the press")
        assertFalse(second.settled(60 + 219))
        assertTrue(second.settled(60 + 220))
    }

    @Test fun `a tab passed through in 80 ms is never composed`() {
        val first = TabMove.restart(null, tabs, TitleTab.EPISODES, TitleTab.DETAILS, nowMs = 0)
        val second = TabMove.restart(first, tabs, TitleTab.DETAILS, TitleTab.CAST, nowMs = 80)
        for (t in 0L..400L) {
            assertFalse(TitleTab.DETAILS in first.built(t).takeIf { t < 80 }.orEmpty(), "Details at $t ms of the first move")
            if (t >= 80) assertFalse(TitleTab.DETAILS in second.built(t), "Details at $t ms")
        }
        assertEquals(listOf(TitleTab.CAST), second.built(80 + 120))
    }

    @Test fun `holding the key through three tabs builds only the last, and only one move is on screen`() {
        var move = TabMove.restart(null, tabs, TitleTab.EPISODES, TitleTab.DETAILS, nowMs = 0)
        move = TabMove.restart(move, tabs, TitleTab.DETAILS, TitleTab.CAST, nowMs = 50)
        move = TabMove.restart(move, tabs, TitleTab.CAST, TitleTab.RELATED, nowMs = 100)
        for (t in 100L..400L) {
            val built = move.built(t)
            assertTrue(built.size <= 2)
            assertFalse(TitleTab.DETAILS in built)
            assertFalse(TitleTab.CAST in built)
        }
        assertEquals(listOf(TitleTab.RELATED), move.built(100 + 220))
        assertTrue(move.settled(100 + 220))
    }

    @Test fun `pressing back to the tab that is still drawn continues from its drawn state with no build`() {
        val first = TabMove.restart(null, tabs, TitleTab.EPISODES, TitleTab.DETAILS, nowMs = 0)
        val drawn = first.outgoingLayer(40)!!
        val back = TabMove.restart(first, tabs, TitleTab.DETAILS, TitleTab.EPISODES, nowMs = 40)
        assertNull(back.outgoing)
        assertEquals(listOf(TitleTab.EPISODES), back.built(40))
        assertTrue(sameDrawn(drawn, back.incomingLayer(40)), "no jump")
        assertEquals(TabLayer(TitleTab.EPISODES, 0f, 1f), back.incomingLayer(40 + 220))
    }

    @Test fun `a press when nothing is on screen yet draws nothing until the target is built`() {
        val first = TabMove.restart(null, tabs, TitleTab.EPISODES, TitleTab.DETAILS, nowMs = 0)
        val second = TabMove.restart(first, tabs, TitleTab.DETAILS, TitleTab.CAST, nowMs = 110)   // Episodes has faded out; Details is not built
        assertNull(second.outgoing)
        assertTrue(second.layers(110).isEmpty())
        assertNotNull(second.incomingLayer(110 + 120))
    }

    // ── FR-24 — the grids ──────────────────────────────────────────────────────────────────────────

    private fun step(index: Int, count: Int, key: GridKey, columns: Int = 6) = gridStep(index, count, columns, key)

    @Test fun `Left from the first of a row and Right from the last stay put, and nothing wraps`() {
        assertEquals(GridStep.Stay, step(0, 20, GridKey.LEFT))
        assertEquals(GridStep.Stay, step(6, 20, GridKey.LEFT))
        assertEquals(GridStep.Stay, step(5, 20, GridKey.RIGHT))
        assertEquals(GridStep.Stay, step(19, 20, GridKey.RIGHT))
        assertEquals(GridStep.To(1), step(0, 20, GridKey.RIGHT))
        assertEquals(GridStep.To(4), step(5, 20, GridKey.LEFT))
    }

    @Test fun `Down and Up keep the column, Down into a shorter row goes to its last item, and Down from the last row does nothing`() {
        assertEquals(GridStep.To(7), step(1, 20, GridKey.DOWN))
        assertEquals(GridStep.To(13), step(7, 20, GridKey.DOWN))
        assertEquals(GridStep.To(19), step(15, 20, GridKey.DOWN), "the last row has two items (18, 19): column 3 of it does not exist, so the last item")
        assertEquals(GridStep.To(19), step(13, 20, GridKey.DOWN), "column 1 of the last row is 19")
        assertEquals(GridStep.To(18), step(12, 20, GridKey.DOWN))
        assertEquals(GridStep.Stay, step(19, 20, GridKey.DOWN))
        assertEquals(GridStep.To(1), step(7, 20, GridKey.UP))
    }

    @Test fun `the seven faces - Right along to the sixth stays there, Down is the seventh, and Down again stays`() {
        assertEquals(GridStep.Stay, step(5, 7, GridKey.RIGHT))
        assertEquals(GridStep.To(6), step(5, 7, GridKey.DOWN))
        assertEquals(GridStep.Stay, step(6, 7, GridKey.DOWN))
        assertEquals(GridStep.Stay, step(6, 7, GridKey.RIGHT))
    }

    @Test fun `Up from the first row leaves for the tab`() {
        for (i in 0..5) assertEquals(GridStep.LeaveUp, step(i, 20, GridKey.UP))
        assertEquals(GridStep.LeaveUp, step(0, 1, GridKey.UP))
    }

    @Test fun `a one-item grid and a bad index never move`() {
        assertEquals(GridStep.Stay, step(0, 1, GridKey.DOWN))
        assertEquals(GridStep.Stay, step(0, 1, GridKey.RIGHT))
        assertEquals(GridStep.Stay, step(0, 1, GridKey.LEFT))
        assertEquals(GridStep.Stay, step(3, 0, GridKey.DOWN))
        assertEquals(GridStep.Stay, step(9, 4, GridKey.RIGHT))
    }

    @Test fun `a column on Ravilo Web and the desktop is as many tiles as the page holds - nine at 1440 by 900`() {
        // 1440 dp window, 28 dp gutters, the desktop's 138 dp poster in a 142 dp face, 12 dp apart.
        assertEquals(9, gridColumnsFor(availablePx = 1440f - 56f, tilePx = 142f, gapPx = 12f))
        assertEquals(1, gridColumnsFor(availablePx = 100f, tilePx = 142f, gapPx = 12f))
    }

    @Test fun `the window scrolls only as far as the focused row needs, and keeps 24 stage px clear of the foot`() {
        val clear = 12f
        // wholly inside: no move
        assertEquals(0f, gridWindowScrollDistance(offset = 100f, size = 250f, containerSize = 540f, clearPx = clear))
        // going down: the row's foot comes to 12 above the window's foot
        assertEquals(300f + 250f - (540f - clear), gridWindowScrollDistance(offset = 300f, size = 250f, containerSize = 540f, clearPx = clear), 0.001f)
        // going up: the row's top comes to the window's top
        assertEquals(-30f, gridWindowScrollDistance(offset = -30f, size = 250f, containerSize = 540f, clearPx = clear), 0.001f)
        // a row that fits with its clearance exactly stays
        assertEquals(0f, gridWindowScrollDistance(offset = 540f - clear - 250f, size = 250f, containerSize = 540f, clearPx = clear), 0.001f)
        // DEB-12063: going up with room for a focused picture's growth and line: the top comes to headClear below the window's top
        assertEquals(-30f - 14f, gridWindowScrollDistance(offset = -30f, size = 250f, containerSize = 540f, clearPx = clear, headClearPx = 14f), 0.001f)
        assertEquals(-4f, gridWindowScrollDistance(offset = 10f, size = 250f, containerSize = 540f, clearPx = clear, headClearPx = 14f), 0.001f)
        assertEquals(0f, gridWindowScrollDistance(offset = 15f, size = 250f, containerSize = 540f, clearPx = clear, headClearPx = 14f), 0.001f)
        // a row taller than the window rests with its top at the window's
        assertEquals(40f, gridWindowScrollDistance(offset = 40f, size = 600f, containerSize = 540f, clearPx = clear), 0.001f)
    }

    @Test fun `going back up to the first row leaves room for the poster's growth and its line`() {
        // DEB-12063 — a 193.5 dp poster grows 1.10 about its centre (9.7 dp above its resting top) and draws a 3 dp line outside that.
        val needDp = 193.5f * (dev.jellystructure.ravilo.ui.focus.GROW_PICTURE - 1f) / 2f + dev.jellystructure.ravilo.ui.focus.PICTURE_EDGE_WIDTH.value
        val headClear = TITLE_GRID_HEAD_CLEAR_DP
        assertTrue(headClear >= needDp, "the head clearance $headClear dp covers the growth and the line, $needDp dp")
        // Scrolled 200 dp down, the first row's poster rests 15 dp below the content's top (10 dp padding, the cell's 5 dp): coming back it ends headClear below the window's top.
        val offset = 15f - 200f
        val after = offset - gridWindowScrollDistance(offset, 193.5f + 10f, 300f, 12f, headClear)
        assertEquals(headClear, after, 0.001f)
        // At rest (scroll 0) the poster is 15 dp down: no scroll is asked for.
        assertEquals(0f, gridWindowScrollDistance(15f, 203.5f, 300f, 12f, headClear))
    }

    @Test fun `the first of a row grows from its left edge, the last from its right, the rest from the middle`() {
        assertEquals(0f, gridGrowthOriginX(0, 6))
        assertEquals(1f, gridGrowthOriginX(5, 6))
        assertEquals(0.5f, gridGrowthOriginX(2, 6))
        assertEquals(0.5f, gridGrowthOriginX(0, 1))
    }
}
