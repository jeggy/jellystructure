package dev.jellystructure.ravilo.ui.focus

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-6771 (DEB-5839, FR-1) — one physical Back pops once, whichever of the TV's two entrances it reaches first.
 */
class BackPressGateTest {
    private var now = 1_000L
    private val gate = BackPressGate(expiryMs = 1_500, nowMs = { now })

    @Test fun `the first Back pops`() {
        assertTrue(gate.accept("key"))
    }

    @Test fun `the dispatcher's Back for the press the key already popped does not pop again`() {
        assertTrue(gate.accept("key"))
        now += 40
        assertFalse(gate.accept("dispatcher"))
    }

    @Test fun `the key's Back after the dispatcher already popped does not pop again`() {
        assertTrue(gate.accept("dispatcher"))
        now += 5
        assertFalse(gate.accept("key"))
    }

    @Test fun `an echo is spent once`() {
        assertTrue(gate.accept("key"))
        now += 200
        assertFalse(gate.accept("dispatcher"))
        now += 150
        assertTrue(gate.accept("key"))
    }

    // DEB-6901 — a page that composes slowly delivers the dispatcher's echo late; a clock would have let it pop again.
    @Test fun `a late echo of the press that already popped does not pop again`() {
        assertTrue(gate.accept("key"))
        now += 900
        assertFalse(gate.accept("dispatcher"))
    }

    @Test fun `two quick presses of one entrance both pop`() {
        assertTrue(gate.accept("key"))
        now += 100
        assertTrue(gate.accept("key"))
        now += 100
        assertFalse(gate.accept("dispatcher"))
        assertFalse(gate.accept("dispatcher"))
    }

    @Test fun `a press only one entrance saw does not cost the next press`() {
        assertTrue(gate.accept("key"))
        now += 1_500
        assertTrue(gate.accept("dispatcher"))
    }
}
