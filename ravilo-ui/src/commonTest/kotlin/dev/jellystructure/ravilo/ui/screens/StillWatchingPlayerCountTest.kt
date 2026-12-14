package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-8666 (FR-4) — the app player asks with the viewer's own count: the tracker's `decide` takes it from the config. */
class StillWatchingPlayerCountTest {
    private fun advances(episodes: Int, upTo: Int): List<Boolean> {
        val t = StillWatchingTracker(tvClass = false)
        return List(upTo) { t.decide(episodes) }
    }

    @Test fun `FR-4 a count of 3 starts two by themselves and asks at the third advance`() {
        assertEquals(listOf(false, false, true), advances(episodes = 3, upTo = 3))
    }

    @Test fun `FR-4 a count of 0 never asks however many advance`() {
        assertTrue(advances(episodes = 0, upTo = 30).none { it })
    }

    @Test fun `FR-4 no count passed is the built-in ten`() {
        val t = StillWatchingTracker(tvClass = false)
        val asked = List(10) { t.decide() }
        assertEquals(List(9) { false } + true, asked)
    }

    @Test fun `FR-4 a change between two countdowns applies at the next one`() {
        val t = StillWatchingTracker(tvClass = false)
        assertFalse(t.decide(10))   // 1st advance, count 10
        assertFalse(t.decide(10))   // 2nd
        assertTrue(t.decide(3))     // the viewer picked 3: this would be the 3rd, so it asks
        t.onInput()
        assertFalse(t.decide(0))
        assertEquals(1, t.unattended)
    }
}
