package dev.jellystructure.ravilo.ui

import dev.jellystructure.ravilo.ui.music.OwnMoveStop
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-8055 (FR-R372-2) — the Stop for the old place of this app's own move reaches the engine, never the cast link. */
class OwnMoveStopTest {
    private var now = 0L
    private val guard = OwnMoveStop { now }

    @Test fun theFirstStopAfterAnOwnMoveIsAbsorbedOnce() {
        guard.arm(); now += 1_100
        assertTrue(guard.absorbs())
        assertFalse(guard.absorbs())   // a later Stop (the viewer's own) still stops the cast
    }

    @Test fun aStopWithNoMoveIsNeverAbsorbed() {
        assertFalse(guard.absorbs())
    }

    @Test fun aStopLongAfterTheMoveIsNotTheFollowUp() {
        guard.arm(); now += OwnMoveStop.WINDOW_MS + 1
        assertFalse(guard.absorbs())
    }
}
