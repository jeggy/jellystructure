package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-10680 (three-small-tv-things-cut-or-misplaced, FR-1) — the Audio & Subtitles popup stands on the transport band, not over its buttons. */
class PlayerPickerBottomInsetTest {
    @Test fun `the popup stands a gap above the transport band's top`() =
        assertEquals(122.dp, pickerBottomInset(110.dp))

    @Test fun `with no band measured the popup keeps its old place`() =
        assertEquals(36.dp, pickerBottomInset(0.dp))
}
