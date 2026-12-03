package dev.jellystructure.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-2518 FR-2 — the music access line on Users & devices (`musicAccessLabel`), which sits in
 * `commonMain` so it can be tested here: the admin frontend has no test target of its own.
 */
class MusicAccessTextTest {
    // ── FR-2 — the four cases ────────────────────────────────────────────────────────────────────────

    @Test fun musicAccessLabelReturnsTheCorrectChipForEveryCase() {
        // music = "yes" + no allowed list → "Music: yes"
        assertEquals("Music: yes", musicAccessLabel("yes", emptyList()))

        // DEB-7166 (FR-6) — music = "yes" + non-empty allowedTags → "Music: tagged only" (it read "Music: no")
        assertEquals("Music: tagged only", musicAccessLabel("yes", listOf("household")))
        assertEquals("Music: tagged only", musicAccessLabel("yes", listOf("damkjær-streaming", "kids")))

        // music = "no_access" → "Music: no library access" (FR-275-7), whatever the lists say
        assertEquals("Music: no library access", musicAccessLabel("no_access", emptyList()))
        assertEquals("Music: no library access", musicAccessLabel("no_access", listOf("household")))

        // null or any other string → nothing (null)
        assertNull(musicAccessLabel(null, emptyList()))
        assertNull(musicAccessLabel(null, listOf("household")))
        assertNull(musicAccessLabel("other", emptyList()))
        assertNull(musicAccessLabel("other", listOf("household")))
    }
}
