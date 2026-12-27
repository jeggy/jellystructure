package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MusicHostsTest {
    @Test fun aPhoneHostsTheSheets() = assertTrue(hostsMusicSheets(false, LayoutFamily.PHONE))
    @Test fun aDesktopHostsTheSheets() = assertTrue(hostsMusicSheets(false, LayoutFamily.DESKTOP))
    @Test fun aWideWebWindowHostsTheSheets() = assertTrue(hostsMusicSheets(false, LayoutFamily.TV))
    @Test fun aTvDoesNot() = assertFalse(hostsMusicSheets(true, LayoutFamily.TV))
}
