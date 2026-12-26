package dev.jellystructure.ravilo.ui.components

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-10675 (FR-RV-PPL1-1) — the focused `→` replaces the initial of a face without a photo; it never overlays it. */
class CastCircleGlyphTest {
    @Test fun focusedActivatableFaceHidesTheInitial() = assertFalse(castFaceShowsInitial(focused = true, activatable = true))
    @Test fun unfocusedFaceShowsTheInitial() = assertTrue(castFaceShowsInitial(focused = false, activatable = true))
    @Test fun focusedFaceWithNothingToOpenKeepsTheInitial() = assertTrue(castFaceShowsInitial(focused = true, activatable = false))
}
