package dev.jellystructure.ravilo.ui.theme

import dev.jellystructure.ravilo.ui.components.desktopToolbarHeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-9791 (R337, FR-R337-5, acceptance 1–4) — the Linux chrome's family is GNOME's, then KDE's, only when installed;
 * nothing found is null (Sora), never fontconfig's generic sans-serif. The portal's text is what `g_variant_print` gives.
 */
class ChromeFontTest {
    private val everything: (String) -> Boolean = { true }
    private fun installed(vararg names: String): (String) -> Boolean = { it in names }

    @Test fun gnomeValueDropsItsSize() {
        assertEquals("Cantarell", chromeFontFamily("<<'Cantarell 11'>>", null, "GNOME", everything))
        assertEquals("Adwaita Sans", chromeFontFamily("<<'Adwaita Sans 11'>>", null, "GNOME", everything))
    }

    @Test fun kdeQt5ValueIsItsFirstField() {
        assertEquals("Noto Sans", chromeFontFamily(null, "<<'Noto Sans,10,-1,5,50,0,0,0,0,0'>>", "KDE", everything))
    }

    @Test fun kdeQt6ValueIsItsFirstField() {
        assertEquals("Inter Display", chromeFontFamily(null, "<<'Inter Display,10,-1,5,400,0,0,0,0,0,0,0,0,0,0,1,Regular'>>", "KDE", everything))
    }

    @Test fun plasmaWithNoKeyIsNotoSans() {
        assertEquals("Noto Sans", chromeFontFamily(null, null, "KDE", everything))
        assertEquals("Noto Sans", chromeFontFamily(null, null, "ubuntu:KDE", everything))
    }

    @Test fun anotherDesktopWithNoKeyNamesNothing() {
        assertNull(chromeFontFamily(null, null, "GNOME", everything))
        assertNull(chromeFontFamily(null, null, null, everything))
    }

    @Test fun aNameThatIsNotInstalledIsNeverUsed() {
        assertNull(chromeFontFamily(null, "<<'Fancy Sans,10,-1,5,400,0'>>", "KDE", installed()))
        assertNull(chromeFontFamily(null, null, "KDE", installed("DejaVu Sans")))
        assertNull(chromeFontFamily("<<'Cantarell 11'>>", null, "GNOME", installed("DejaVu Sans")))
    }

    @Test fun gnomeComesFirstAndAnUninstalledOneFallsToKde() {
        assertEquals("Cantarell", chromeFontFamily("<<'Cantarell 11'>>", "<<'Noto Sans,10'>>", "KDE", everything))
        assertEquals("Noto Sans", chromeFontFamily("<<'Cantarell 11'>>", "<<'Noto Sans,10'>>", "KDE", installed("Noto Sans")))
    }

    @Test fun anEmptyValueNamesNothing() {
        assertNull(chromeFontFamily("<<''>>", "<<''>>", null, everything))
    }

    @Test fun theToolbarIs46OnLinuxAnd52OnTheMac() {
        assertEquals(46f, desktopToolbarHeight(mac = false).value)
        assertEquals(52f, desktopToolbarHeight(mac = true).value)
    }
}
