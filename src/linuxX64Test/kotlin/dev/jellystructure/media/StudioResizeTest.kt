package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-11283 — FR-6.7 of the-admin-makes-a-poster-or-backdrop-from-the-video.md. */
class StudioResizeTest {
    @Test fun `the keyboard opening with a field focused and the same width does not redraw`() =
        assertFalse(StudioResize.shouldRedraw(fieldFocused = true, lastWidth = 426, width = 426))

    @Test fun `a changed width redraws even while a field has focus`() =
        assertTrue(StudioResize.shouldRedraw(fieldFocused = true, lastWidth = 426, width = 915))

    @Test fun `a resize with nothing focused redraws`() {
        assertTrue(StudioResize.shouldRedraw(fieldFocused = false, lastWidth = 426, width = 426))
        assertTrue(StudioResize.shouldRedraw(fieldFocused = false, lastWidth = 426, width = 800))
    }
}
