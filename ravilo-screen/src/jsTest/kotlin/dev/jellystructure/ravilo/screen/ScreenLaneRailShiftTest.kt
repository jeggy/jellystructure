package dev.jellystructure.ravilo.screen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-10292 (the title page's FR-7 point 4) — where a rail rests when a card that is not a target ends (or leads) its row. */
class ScreenLaneRailShiftTest {
    private val width = 1920.0
    // Two 640 px cards 32 px apart, the first at the row's start (track x 0), then the 640 px Coming card.
    private val last = 672.0

    @Test fun aRowWithNoTrailingCardBehavesAsBefore() {
        // The last real card at 1344, resting at 1344 with the rail unmoved: its right edge 1984 is past 1824, so the rail slides 160 left.
        assertEquals(-160.0, ScreenLane.railShift(1344.0, 640.0, 1344.0, 1984.0, 0.0, width))
    }

    @Test fun theComingCardEndsTheRowInsideTheGutter() {
        // Last real card at 672, the Coming card 1344..1984. Rail slides until 1984 sits at 1824: -160.
        val shift = ScreenLane.railShift(last, 640.0, last, 1984.0, 0.0, width)
        assertEquals(-160.0, shift)
        assertTrue(1984.0 + shift <= width - ScreenLane.GUTTER_PX)
        assertTrue(last + shift >= ScreenLane.GUTTER_PX)
    }

    @Test fun theFocusedCardNeverLeavesTheStartGutterForTheComingCard() {
        // A row so wide that the card's far edge would push the focused card under the start gutter: the card wins.
        val shift = ScreenLane.railShift(300.0, 640.0, 300.0, 4000.0, 0.0, width)
        assertEquals(ScreenLane.GUTTER_PX - 300.0, shift)
    }

    @Test fun aLeadingCardIsReadWholeBesideTheFirstTarget() {
        // Coming card 0..640 leads, the first real card at 672; the rail is slid 600 left, so the leading card starts at -600.
        val shift = ScreenLane.railShift(672.0, 640.0, 0.0, 1312.0, -600.0, width)
        assertEquals(ScreenLane.GUTTER_PX, 0.0 + shift)
    }

    @Test fun aRailThatAlreadyShowsEverythingStays() {
        // The first card at the gutter already (x 96 on the rail), nothing past the end: no move.
        assertEquals(0.0, ScreenLane.railShift(96.0, 640.0, 96.0, 736.0, 0.0, width))
    }
}
