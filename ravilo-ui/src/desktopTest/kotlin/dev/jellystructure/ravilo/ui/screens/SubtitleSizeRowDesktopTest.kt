package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-7956 (FR-R329-5, A4) — the Mac's track picker carries the Subtitle size row; the TV's does not. */
@OptIn(ExperimentalTestApi::class)
class SubtitleSizeRowDesktopTest {
    @Test fun `the row sits at the foot of the Subtitles list on a desktop and a handset`() {
        assertTrue(subtitleSizeRowShown(pickerTab = 1, pickerLevel = 0, handset = false, desktop = true))
        assertTrue(subtitleSizeRowShown(pickerTab = 1, pickerLevel = 0, handset = true, desktop = false))
    }

    @Test fun `the TV picker and the other tabs and levels do not get it`() {
        assertFalse(subtitleSizeRowShown(pickerTab = 1, pickerLevel = 0, handset = false, desktop = false))
        assertFalse(subtitleSizeRowShown(pickerTab = 0, pickerLevel = 0, handset = false, desktop = true))
        assertFalse(subtitleSizeRowShown(pickerTab = 2, pickerLevel = 0, handset = false, desktop = true))
        assertFalse(subtitleSizeRowShown(pickerTab = 1, pickerLevel = 1, handset = false, desktop = true))
    }

    @Test fun `the size is applied to the player on a desktop and a handset only`() {
        assertTrue(subtitleSizeApplies(handset = false, desktop = true))
        assertTrue(subtitleSizeApplies(handset = true, desktop = false))
        assertFalse(subtitleSizeApplies(handset = false, desktop = false))
    }

    @Test fun `S M and L each pick their own size`() = runComposeUiTest {
        val picked = mutableListOf<Char>()
        setContent { SubtitleSizeRow(DaylightColors, 'M', "note") { picked += it } }
        val buttons = onAllNodes(hasClickAction())
        buttons[0].performClick(); buttons[1].performClick(); buttons[2].performClick()
        assertEquals(listOf('S', 'M', 'L'), picked)
    }
}
