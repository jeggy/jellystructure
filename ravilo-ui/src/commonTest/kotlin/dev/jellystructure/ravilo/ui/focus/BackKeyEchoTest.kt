package dev.jellystructure.ravilo.ui.focus

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-6821 (DEB-6411, FR-R260-1) — one Back key press on the phone is one step, whatever order its two entrances run in. */
class BackKeyEchoTest {
    private var now = 1_000L
    private val echo = BackKeyEcho(windowMs = 400, nowMs = { now })

    @Test fun `a gesture or nav-bar Back with no key before it acts`() {
        assertTrue(echo.dispatcherMayAct())
    }

    @Test fun `the callback after the key's down and up strokes is the same press`() {
        echo.keyStroke()          // KeyDown
        now += 80
        echo.keyStroke()          // KeyUp — Compose sees it before the platform runs the callback
        now += 2
        assertFalse(echo.dispatcherMayAct())
    }

    @Test fun `a gesture after the window acts again`() {
        echo.keyStroke()
        now += 400
        assertTrue(echo.dispatcherMayAct())
    }

    @Test fun `a key press whose callback never came does not swallow a later gesture`() {
        echo.keyStroke()
        now += 5_000
        assertTrue(echo.dispatcherMayAct())
    }
}
