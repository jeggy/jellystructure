package dev.jellystructure.ravilo.screen

import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-11438 (DEB-9839, FR-9; R325) — a Details language is named in the viewer's language, under Node. */
class ScreenDetailLanguageNameTest {
    @Test fun aDanishViewerReadsEnglishAudioAsEngelsk() {
        assertEquals("Engelsk", detailsLanguageName("en", "da"))
        assertEquals("Engelsk", detailsLanguageName("eng", "da"))
        assertEquals("Dansk", detailsLanguageName("dan", "da"))
    }

    @Test fun anEnglishViewerStillReadsEnglish() {
        assertEquals("English", detailsLanguageName("en", "en"))
        assertEquals("Danish", detailsLanguageName("da", "en"))
    }

    @Test fun aCodeWithNoNameIsListedAsItself() {
        assertEquals("XX", detailsLanguageName("xx", "da"))
    }
}
