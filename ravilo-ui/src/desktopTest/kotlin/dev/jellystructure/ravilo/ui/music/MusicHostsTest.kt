package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicHostsTest {
    @Test fun aPhoneHostsTheSheets() = assertTrue(hostsMusicSheets(false, LayoutFamily.PHONE))
    @Test fun aDesktopHostsTheSheets() = assertTrue(hostsMusicSheets(false, LayoutFamily.DESKTOP))
    @Test fun aWideWebWindowHostsTheSheets() = assertTrue(hostsMusicSheets(false, LayoutFamily.TV))
    @Test fun aTvDoesNot() = assertFalse(hostsMusicSheets(true, LayoutFamily.TV))

    // DEB-11242 (FR-R322-11) — the browser's Back closes the topmost sheet first.
    @Test fun backClosesTheNameSheetFirst() = assertEquals(MusicSheet.NAME, musicSheetToCloseOnBack(nameUp = true, pickerUp = true, trackSheetUp = true))
    @Test fun thenThePicker() = assertEquals(MusicSheet.PICKER, musicSheetToCloseOnBack(nameUp = false, pickerUp = true, trackSheetUp = true))
    @Test fun thenTheSongsSheet() = assertEquals(MusicSheet.TRACK, musicSheetToCloseOnBack(nameUp = false, pickerUp = false, trackSheetUp = true))
    @Test fun withNoSheetUpBackLeavesThePage() = assertNull(musicSheetToCloseOnBack(nameUp = false, pickerUp = false, trackSheetUp = false))
}
