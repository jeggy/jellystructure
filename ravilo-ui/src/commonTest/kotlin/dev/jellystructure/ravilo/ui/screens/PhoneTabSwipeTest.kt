package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10872 (DEB-10830 FR-26, FR-25, FR-24) — the pure rules of the phone's sideways swipe: whether a released drag finishes or springs back, which tab lies
 * beside the open one, how far the content follows the finger and where the bar is; the phone's tab move (19 dp out, 48 dp in) and the poster width.
 */
class PhoneTabSwipeTest {
    private val tabs = listOf(TitleTab.EPISODES, TitleTab.DETAILS, TitleTab.CAST, TitleTab.RELATED)

    // ── the decision ────────────────────────────────────────────────────────────────────────────────

    @Test fun `a release at two fifths of the width with no fling springs back`() {
        assertFalse(swipeFinishes(0.4f, 0f, hasNeighbour = true))
        assertFalse(swipeFinishes(0.4f, 200f, hasNeighbour = true), "a slow finger is no fling")
    }

    @Test fun `a release at three fifths of the width finishes`() {
        assertTrue(swipeFinishes(0.6f, 0f, hasNeighbour = true))
    }

    @Test fun `half the width is not past half`() {
        assertFalse(swipeFinishes(0.5f, 0f, hasNeighbour = true))
        assertTrue(swipeFinishes(0.51f, 0f, hasNeighbour = true))
    }

    @Test fun `a fling finishes however short the drag`() {
        assertTrue(swipeFinishes(0.1f, SWIPE_FLING_DP_PER_S, hasNeighbour = true))
        assertTrue(swipeFinishes(0.1f, 2_500f, hasNeighbour = true))
        assertFalse(swipeFinishes(0.1f, SWIPE_FLING_DP_PER_S - 1f, hasNeighbour = true))
        assertFalse(swipeFinishes(0.1f, -2_500f, hasNeighbour = true), "a finger turning back is not a fling forward")
    }

    @Test fun `an edge tab never finishes outward`() {
        assertFalse(swipeFinishes(0.9f, 0f, hasNeighbour = false))
        assertFalse(swipeFinishes(0.9f, 5_000f, hasNeighbour = false))
        assertFalse(swipeFinishes(0.0f, 5_000f, hasNeighbour = true), "nothing moved, so nothing finishes")
    }

    // ── which tab lies beside, and where the finger has the content ─────────────────────────────────

    @Test fun `a drag to the left shows the next tab and a drag to the right the previous one`() {
        assertEquals(TitleTab.CAST, swipeNeighbour(tabs, TitleTab.DETAILS, -10f))
        assertEquals(TitleTab.EPISODES, swipeNeighbour(tabs, TitleTab.DETAILS, 10f))
        assertNull(swipeNeighbour(tabs, TitleTab.DETAILS, 0f), "no drag, no neighbour")
    }

    @Test fun `the first tab has nothing to its left and the last nothing to its right`() {
        assertNull(swipeNeighbour(tabs, TitleTab.EPISODES, 10f))
        assertEquals(TitleTab.DETAILS, swipeNeighbour(tabs, TitleTab.EPISODES, -10f))
        assertNull(swipeNeighbour(tabs, TitleTab.RELATED, -10f))
        assertEquals(TitleTab.CAST, swipeNeighbour(tabs, TitleTab.RELATED, 10f))
        assertNull(swipeNeighbour(listOf(TitleTab.DETAILS), TitleTab.DETAILS, -10f), "a film with one tab has nowhere to go")
    }

    @Test fun `the content follows the finger 1 to 1, and resists where there is no tab`() {
        assertEquals(-120f, swipeShown(-120f, hasNeighbour = true))
        assertEquals(-120f * SWIPE_EDGE_RESIST, swipeShown(-120f, hasNeighbour = false), 0.001f)
        assertTrue(SWIPE_EDGE_RESIST in 0.1f..0.6f)
    }

    @Test fun `the bar goes from one word to the next in step with the finger`() {
        assertEquals(1f, swipeBarIndex(1, 2, 0f))
        assertEquals(1.5f, swipeBarIndex(1, 2, 0.5f))
        assertEquals(2f, swipeBarIndex(1, 2, 1f))
        assertEquals(0.5f, swipeBarIndex(1, 0, 0.5f), "toward the previous tab")
        assertEquals(2f, swipeBarIndex(1, 2, 3f), "never past the neighbour")
    }

    // ── FR-25 on the phone: 19 dp out, 48 dp in ─────────────────────────────────────────────────────

    @Test fun `the phone's move is 19 dp out and 48 dp in, and lands 220 ms after the press`() {
        val m = TabMove.restart(null, tabs, TitleTab.DETAILS, TitleTab.CAST, nowMs = 0, shift = TabShift.Phone)
        val out = m.outgoingLayer(0)!!
        assertEquals(0f, out.offsetDp, 0.001f)
        val leaving = m.outgoingLayer(99)!!
        assertTrue(leaving.offsetDp < 0f && leaving.offsetDp > -19.001f, "toward its side, never past 19 dp: ${leaving.offsetDp}")
        val coming = m.incomingLayer(TAB_BUILD_AFTER_MS)!!
        assertEquals(48f, coming.offsetDp, 0.001f)
        assertEquals(TabLayer(TitleTab.CAST, 0f, 1f), m.incomingLayer(TAB_MOVE_MS))
        assertTrue(TabShift.Phone.inDp < TabShift.Wide.inDp && TabShift.Phone.outDp < TabShift.Wide.outDp)
    }

    // ── FR-24 on the phone: posters three across ────────────────────────────────────────────────────

    @Test fun `a poster is 116 dp at 412 dp and narrower only when three would not fit`() {
        assertEquals(116f, phonePosterWidth(412f - 40f), 0.001f)
        assertEquals(116f, phonePosterWidth(600f), 0.001f)
        val at360 = phonePosterWidth(360f - 40f)
        assertTrue(at360 < 116f && at360 * 3 + PHONE_POSTER_GAP * 2 <= 320.001f, "three across fit 320 dp: $at360")
    }
}
