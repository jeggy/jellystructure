package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.i18n.t
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** DEB-10906 (DEB-8494 FR-20, FR-23) — every cause has one viewer line, and that line exists in en, da and fo. */
class SoundFailureCauseTest {
    @Test fun `the five groups are five lines and every cause is in one of them`() {
        assertEquals(5, SoundFailureGroup.entries.size)
        assertEquals(SoundFailureGroup.entries.toSet(), SoundFailureCause.entries.map { it.group }.toSet(), "no group is empty")
        assertEquals(SoundFailureGroup.entries.size, SoundFailureGroup.entries.map { it.key }.toSet().size)
    }

    @Test fun `a cause's word is what the report carries, unique and in snake case`() {
        val words = SoundFailureCause.entries.map { it.word }
        assertEquals(words.size, words.toSet().size)
        assertTrue(words.all { w -> w.isNotEmpty() && w.all { it in 'a'..'z' || it == '_' } }, words.toString())
    }

    @Test fun `each line is worded in all three languages and names the speaker`() {
        for (g in SoundFailureGroup.entries) {
            val en = t(g.key, "en")
            assertTrue("{speaker}" in en, "${g.key} names the speaker in en")
            for (lang in listOf("da", "fo")) {
                val text = t(g.key, lang)
                assertNotEquals(g.key, text, "${g.key} exists in $lang")
                assertNotEquals(en, text, "${g.key} is translated in $lang, not the English fallback")
                assertTrue("{speaker}" in text, "${g.key} names the speaker in $lang")
            }
        }
        for (lang in listOf("en", "da", "fo")) assertNotEquals("sound.the_speaker", t("sound.the_speaker", lang))
        assertNotEquals(t("sound.the_speaker", "en"), t("sound.the_speaker", "fo"))
    }

    @Test fun `the shipped line stays for an older caller and is never retyped`() {
        assertEquals("sound.speaker_unavailable", SpeakerNotice("Stue").key)
        assertTrue("{speaker}" in t("sound.speaker_unavailable", "en"))
    }
}
