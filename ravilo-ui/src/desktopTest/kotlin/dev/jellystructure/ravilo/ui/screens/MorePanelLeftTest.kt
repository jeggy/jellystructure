package dev.jellystructure.ravilo.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-10680 (three-small-tv-things-cut-or-misplaced, FR-2) — the TV's *More* panel starts on More's left edge, inside the right gutter. */
class MorePanelLeftTest {
    @Test fun `a panel wider than the button starts on the button's left edge`() =
        assertEquals(730f, morePanelLeft(controlLeft = 730f, panelWidth = 400f, pageWidth = 1280f, gutter = 64f))

    @Test fun `More as the last button of a narrow page moves the panel left only until its right edge is a gutter inside`() =
        assertEquals(1280f - 64f - 400f, morePanelLeft(controlLeft = 1000f, panelWidth = 400f, pageWidth = 1280f, gutter = 64f))

    @Test fun `a panel wider than the page stops at the left edge`() =
        assertEquals(0f, morePanelLeft(controlLeft = 100f, panelWidth = 1400f, pageWidth = 1280f, gutter = 64f))
}
