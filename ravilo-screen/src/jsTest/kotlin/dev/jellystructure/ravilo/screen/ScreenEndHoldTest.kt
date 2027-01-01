package dev.jellystructure.ravilo.screen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-11946 (FR-32, 2027-01-01 amendment) — a stream held at its end, with no `onstreamcompleted`, is the end. */
class ScreenEndHoldTest {
    private val duration = 126_035L

    /** One reading every 500 ms from [from] to [to] at [position]; the first time it is due, or -1. */
    private fun EndHold.firstDue(position: Long, from: Long, to: Long, playing: Boolean = true, dur: Long = duration): Long =
        (from..to step 500).firstOrNull { due(it, position, dur, playing) } ?: -1L

    @Test fun aPositionHeldInTheLastThreeSecondsIsDueAfterFour() {
        assertEquals(4_000L, EndHold().firstDue(125_708, 0, 10_000))
    }

    @Test fun itIsDueOnce() {
        val hold = EndHold()
        assertEquals(4_000L, hold.firstDue(125_708, 0, 4_000))
        assertFalse(hold.due(4_500, 125_708, duration, true))
        assertFalse(hold.due(60_000, 125_708, duration, true))
    }

    @Test fun aPositionThatMovesIsNotDue() {
        val hold = EndHold()
        assertEquals(-1L, (0L..20_000L step 500).firstOrNull { hold.due(it, 123_100 + it / 10, duration, true) } ?: -1L)
    }

    @Test fun aHoldTenSecondsFromTheEndIsNotTheEnd() {
        assertEquals(-1L, EndHold().firstDue(duration - 10_000, 0, 30_000))
    }

    @Test fun aPauseNeverEndsIt() {
        assertEquals(-1L, EndHold().firstDue(125_708, 0, 30_000, playing = false))
    }

    @Test fun aPauseRestartsTheCount() {
        val hold = EndHold()
        assertFalse(hold.due(0, 125_708, duration, true))
        assertFalse(hold.due(3_500, 125_708, duration, true))
        assertFalse(hold.due(4_000, 125_708, duration, false))
        assertFalse(hold.due(4_500, 125_708, duration, true))
        assertFalse(hold.due(8_000, 125_708, duration, true))
        assertTrue(hold.due(8_500, 125_708, duration, true))
    }

    @Test fun anUnknownDurationIsNeverTheEnd() {
        assertEquals(-1L, EndHold().firstDue(125_708, 0, 30_000, dur = 0))
    }

    @Test fun aNewPlayStartsFresh() {
        val hold = EndHold()
        assertEquals(4_000L, hold.firstDue(125_708, 0, 4_000))
        hold.reset()
        assertEquals(10_000L, hold.firstDue(125_708, 6_000, 20_000))
    }
}
