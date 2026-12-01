package dev.jellystructure.ravilo.ui.focus

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-6771 (DEB-5839, FR-1) — one physical Back pops once, whichever of the TV's two entrances it reaches first.
 */
class BackPressGateTest {
    private var now = 1_000L
    private val gate = BackPressGate(windowMs = 300, nowMs = { now })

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

    @Test fun `a swallowed Back does not extend the window`() {
        assertTrue(gate.accept("key"))
        now += 200
        assertFalse(gate.accept("dispatcher"))
        now += 150   // 350 ms after the pop
        assertTrue(gate.accept("key"))
    }

    @Test fun `a second press after the window pops`() {
        assertTrue(gate.accept("key"))
        now += 300
        assertTrue(gate.accept("key"))
    }
}
