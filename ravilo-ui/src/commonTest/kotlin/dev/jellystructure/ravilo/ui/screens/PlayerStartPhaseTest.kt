package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** R290 (FR-R290-1/2/4) — what is on screen during a start is one derived phase, and the latch opens once. */
class PlayerStartPhaseTest {
    @Test
    fun `black under 400 ms then the start screen then playing once latched`() {
        assertEquals(StartPhase.BLACK, startPhase(latched = false, startScreenDue = false))
        assertEquals(StartPhase.START, startPhase(latched = false, startScreenDue = true))
        assertEquals(StartPhase.PLAYING, startPhase(latched = true, startScreenDue = true))
        assertEquals(StartPhase.PLAYING, startPhase(latched = true, startScreenDue = false), "a fast direct play is playing before the start screen was ever due")
    }

    @Test
    fun `the latch needs a ready session with a rendered frame and a settled resolver`() {
        assertTrue(startLatchOpens(sessionReady = true, renderedFirstFrame = true, resolverSettled = true, restreamPending = false, renderedForMs = 0))
        assertFalse(startLatchOpens(sessionReady = false, renderedFirstFrame = true, resolverSettled = true, restreamPending = false, renderedForMs = 0), "negotiating")
        assertFalse(startLatchOpens(sessionReady = true, renderedFirstFrame = false, resolverSettled = true, restreamPending = false, renderedForMs = 0), "no frame yet")
        assertFalse(startLatchOpens(sessionReady = true, renderedFirstFrame = true, resolverSettled = false, restreamPending = false, renderedForMs = 100), "tracks not resolved yet")
    }

    @Test
    fun `a stream the resolver sent back for a restream never opens the latch`() {
        // FR-R290-4 — the discarded stream rendered a frame and its resolver ran; it asked for another stream.
        assertFalse(startLatchOpens(sessionReady = true, renderedFirstFrame = true, resolverSettled = true, restreamPending = true, renderedForMs = 5_000))
    }

    @Test
    fun `a silent stream opens the latch after the grace period`() {
        assertFalse(startLatchOpens(sessionReady = true, renderedFirstFrame = true, resolverSettled = false, restreamPending = false, renderedForMs = RESOLVER_GRACE_MS - 1))
        assertTrue(startLatchOpens(sessionReady = true, renderedFirstFrame = true, resolverSettled = false, restreamPending = false, renderedForMs = RESOLVER_GRACE_MS))
    }

    // DEB-10048 (FR-R237-8) — R237's card stands alone: no start screen behind it and no controls with it.
    @Test
    fun `the start screen is up from the press to the latch and for a cold moment after it`() {
        assertFalse(startScreenShown(StartPhase.BLACK, cold = false, errorCard = false))
        assertTrue(startScreenShown(StartPhase.START, cold = false, errorCard = false))
        assertFalse(startScreenShown(StartPhase.PLAYING, cold = false, errorCard = false))
        assertTrue(startScreenShown(StartPhase.PLAYING, cold = true, errorCard = false))
    }

    @Test
    fun `the start screen is not drawn behind the error card`() {
        assertFalse(startScreenShown(StartPhase.START, cold = false, errorCard = true), "a start that failed")
        assertFalse(startScreenShown(StartPhase.PLAYING, cold = true, errorCard = true), "a play that ended on an error in a cold moment")
    }

    @Test
    fun `the controls are drawn after the latch when raised and never with the error card`() {
        assertTrue(playerChromeShown(StartPhase.PLAYING, raised = true, cold = false, lockedHandset = false, errorCard = false))
        assertFalse(playerChromeShown(StartPhase.START, raised = true, cold = false, lockedHandset = false, errorCard = false))
        assertFalse(playerChromeShown(StartPhase.PLAYING, raised = false, cold = false, lockedHandset = false, errorCard = false))
        assertFalse(playerChromeShown(StartPhase.PLAYING, raised = true, cold = true, lockedHandset = false, errorCard = false))
        assertFalse(playerChromeShown(StartPhase.PLAYING, raised = true, cold = false, lockedHandset = true, errorCard = false))
        assertFalse(playerChromeShown(StartPhase.PLAYING, raised = true, cold = false, lockedHandset = false, errorCard = true), "a play that ended on an error with the controls up")
    }
}
