package dev.jellystructure.ravilo.ui.focus

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-9979 (seven-small-tv-papercuts FR-11; R250 FR-R250-4, FR-R250-5) — [focusDetailRowOpenDistance], the distance
 * the row reads on every frame while a tile opens. The numbers are the lab TV's: 1920 px wide at density 2, 96 px
 * gutters, a 32 px item gap, and a poster at tile scale 0.82 — 254 px at rest, 363.14 px grown, beside a panel of
 * 1332.86 px, so tile, gap and panel fill the room between the gutters exactly.
 */
class FocusDetailRowOpenDistanceTest {
    private val gap = 32f
    private val endGutter = 1920f - 96f - 96f      // the end gutter in the row's content space
    private val grown = 363.14f
    private val panel = endGutter - grown - gap

    private fun distance(offset: Float, grownPx: Float = grown, panelPx: Float = panel) =
        focusDetailRowOpenDistance(offset, grownPx, gap, panelPx, endGutter)

    @Test fun aTileRightOfItsPlaceIsBroughtToTheContentStart() {
        assertEquals(194f, distance(194f))
        assertEquals(1f, distance(1f))
    }

    @Test fun aTileAtTheContentStartStaysThere() {
        assertEquals(0f, distance(0f))
    }

    /** The defect: the row gave up width after the delta was measured and the tile went past the start gutter. The
     *  old form answered 0 here — it never scrolled back — so the tile stayed 29 px, or 1346 px, left of its place. */
    @Test fun aTileLeftOfTheContentStartIsBroughtBackToIt() {
        assertEquals(-125f, distance(-125f))
        assertEquals(-1f, distance(-1f))
        assertEquals(0f, focusDetailRowOpenTargetScrollDelta(-125f, 254f, 300f / 210f, gap, panel, endGutter))
    }

    /** 254 px × the scale is 362.86 px, 0.28 px short of the grown width: the place is still the content start, a
     *  whole pixel, not 0.28 px right of it — the fraction that added up to the row resting 1 px right. */
    @Test fun aFractionOfAPixelOfRoomIsNotAPlaceToRest() {
        val fromBase = 254f * (300f / 210f)
        assertEquals(194f, distance(194f, grownPx = fromBase))
        assertEquals(1f, distance(1f, grownPx = fromBase))
        assertEquals(0f, distance(0f, grownPx = fromBase))
    }

    /** A panel at its narrowest leaves room: the tile rests anywhere from the content start up to where the panel's
     *  end meets the end gutter, and is moved only as far as that. */
    @Test fun aTileWithRoomToSpareIsMovedOnlyAsFarAsItsPanelNeeds() {
        val narrow = 560f
        val restAt = endGutter - grown - gap - narrow      // 772.86 → 772
        assertEquals(0f, distance(500f, panelPx = narrow))
        assertEquals(0f, distance(772f, panelPx = narrow))
        assertEquals(1000f - 772f, distance(1000f, panelPx = narrow))
        assertEquals(-40f, distance(-40f, panelPx = narrow))
        assertEquals(772f, kotlin.math.floor(restAt))
    }

    /** A panel wider than the room (a window narrower than any TV): the tile still never goes left of the content start. */
    @Test fun aPanelTooWideForTheRowLeavesTheTileAtTheContentStart() {
        assertEquals(300f, distance(300f, panelPx = 4000f))
        assertEquals(0f, distance(0f, panelPx = 4000f))
    }
}
