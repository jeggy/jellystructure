package dev.jellystructure.ravilo.ui.seams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-8504 (DEB-8494, FR-16) — the automatic delay `R − P − 20 ms`, for a speaker whose R is known. */
class SpeakerSoundDelayTest {
    private val speakers = mapOf("Test Speaker" to 210)
    private val tvs = mapOf("BRAVIA_4K_TEST" to 70, "Other TV" to 40)

    private fun auto(speaker: String?, tv: String?, fine: Int = 0, group: Boolean = false) =
        SpeakerSoundDelay.auto(speaker, tv, fine, group, speakers, tvs)

    @Test fun `a speaker with R 210 and a TV with P 70 get +120 ms`() {
        val a = auto("Test Speaker", "BRAVIA_4K_TEST")
        assertEquals(120, a.ms)
        assertEquals(120, SpeakerSoundDelay.applied(a))
        assertEquals("SOUND: delay auto 120 ms (R 210 ms from table, P 70 ms from table, bias 20, fine-tune 0)", a.line())
    }

    @Test fun `a speaker with no R gets 0, whatever P is`() {
        for (tv in listOf("BRAVIA_4K_TEST", "Other TV", "a TV nobody knows", null)) {
            val a = auto("A Speaker Nobody Measured", tv)
            assertEquals(0, a.ms, "P of $tv")
            assertEquals("SOUND: delay auto 0 ms (R unknown)", a.line())
        }
        assertEquals(0, auto(null, "BRAVIA_4K_TEST").ms, "a speaker whose record names no model")
    }

    @Test fun `a fine-tune adds on top of either`() {
        assertEquals(120 + 35, SpeakerSoundDelay.applied(auto("Test Speaker", "BRAVIA_4K_TEST", fine = 35)))
        assertEquals(120 - 50, SpeakerSoundDelay.applied(auto("Test Speaker", "BRAVIA_4K_TEST", fine = -50)))
        assertEquals(35, SpeakerSoundDelay.applied(auto("A Speaker Nobody Measured", "BRAVIA_4K_TEST", fine = 35)))
        assertEquals("SOUND: delay auto 120 ms (R 210 ms from table, P 70 ms from table, bias 20, fine-tune 35)", auto("Test Speaker", "BRAVIA_4K_TEST", fine = 35).line())
    }

    @Test fun `FR-17's correction goes on top of FR-16 and the viewer's value, for a speaker with R and for one without`() {
        val a = SpeakerSoundDelay.auto("Test Speaker", "BRAVIA_4K_TEST", 35, speakers = speakers, tvs = tvs, correctionMs = -25)
        assertEquals(120, a.ms, "FR-16's value alone")
        assertEquals(120 - 25 + 35, SpeakerSoundDelay.applied(a))
        assertEquals("SOUND: delay auto 120 ms (R 210 ms from table, P 70 ms from table, bias 20, fine-tune 35, correction -25)", a.line())
        val none = SpeakerSoundDelay.auto("A Speaker Nobody Measured", "BRAVIA_4K_TEST", 0, speakers = speakers, tvs = tvs, correctionMs = 40)
        assertEquals(0, none.ms)
        assertEquals(40, SpeakerSoundDelay.applied(none), "a speaker with no R is moved by what viewers taught alone")
        assertEquals("SOUND: delay auto 0 ms (R unknown, correction 40)", none.line())
    }

    @Test fun `a group takes no correction and an absent or wild one is none or the clamp`() {
        assertEquals(0, SpeakerSoundDelay.applied(SpeakerSoundDelay.auto("Test Speaker", "BRAVIA_4K_TEST", 0, group = true, speakers = speakers, tvs = tvs, correctionMs = 60)))
        assertEquals(0, SpeakerSoundDelay.correctionFrom(null))
        assertEquals(-35, SpeakerSoundDelay.correctionFrom(-35))
        assertEquals(150, SpeakerSoundDelay.correctionFrom(900))
        assertEquals(-150, SpeakerSoundDelay.correctionFrom(-900))
    }

    @Test fun `a TV with no entry takes 70 ms and says default`() {
        val a = auto("Test Speaker", "a TV nobody knows")
        assertEquals(210 - 70 - 20, a.ms)
        assertEquals("SOUND: delay auto 120 ms (R 210 ms from table, P 70 ms from default, bias 20, fine-tune 0)", a.line())
    }

    @Test fun `P follows the TV's own model, however the platform spells it`() {
        assertEquals(210 - 40 - 20, auto("test speaker", "OTHER  TV").ms)
        assertEquals(210 - 70 - 20, auto("Test Speaker", "BRAVIA 4K TEST").ms)
    }

    @Test fun `a group has no R until leg D gives it one, so its automatic delay is 0`() {
        assertEquals(0, auto("Test Speaker", "BRAVIA_4K_TEST", group = true).ms)
    }

    @Test fun `a speaker measured near 0 has R 0 and is moved by minus P and the aim`() {
        val a = SpeakerSoundDelay.auto("Heard Sample", "Other TV", 0, speakers = mapOf("Heard Sample" to 0), tvs = tvs)
        assertEquals(-60, a.ms)
    }

    @Test fun `the shipped table holds the Nest Wifi point from leg F prime, 245_5 plus 31`() {
        assertEquals(277, SpeakerSoundDelay.rFor("Nest Wifi point"))
        assertNull(SpeakerSoundDelay.rFor("Google Home"))
        assertEquals(SpeakerSoundDelay.DEFAULT_P_MS, SpeakerSoundDelay.pFor("BRAVIA_4K_VH21").first)
    }

    @Test fun `the rule from ten end gaps to R`() {
        val nest = listOf(244.4, 246.3, 246.8, 246.3, 246.0, 245.5, 245.3, 241.1, 245.5, 243.3)
        assertEquals(277, SpeakerSoundDelay.rFromGaps(nest))
        assertEquals(0, SpeakerSoundDelay.rFromGaps(List(10) { 12.0 + it }), "30 ms or less within the spread")
        assertEquals(0, SpeakerSoundDelay.rFromGaps(List(10) { -5.0 + it }), "it can be below 0")
        assertNull(SpeakerSoundDelay.rFromGaps(List(10) { 60.0 + it }), "between 30 and 100 is no entry")
        assertNull(SpeakerSoundDelay.rFromGaps(nest.dropLast(1) + 290.0), "one value past ±15 ms is not usable")
        assertNull(SpeakerSoundDelay.rFromGaps(nest.take(9)), "fewer than 10 is not usable")
    }
}
