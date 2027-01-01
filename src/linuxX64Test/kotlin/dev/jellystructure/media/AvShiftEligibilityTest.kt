package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11781 (FR-1, FR-6, acceptance 5, 7 and 9) — who can be shifted and what the page says about the ones that cannot.
 * Pure: the states and their sentences are decided here and shown as they arrive.
 */
class AvShiftEligibilityTest {
    private fun facts(
        offset: Long? = 160, command: String? = "mkvmerge …", reason: String? = null, on: Boolean = true, ready: Boolean = true,
        seeded: Boolean = false, active: AvShiftActive? = null, refusal: AvShiftRefusal? = null,
    ) = AvShiftFacts(offset, command, reason, on, ready, seeded, active, refusal)

    @Test
    fun `a current offset with a command unseeded on and ready is available — with the page's label`() {
        val s = AvShiftEligibility.of(facts())
        assertEquals(AvShiftState.AVAILABLE, s.state)
        assertEquals("Shift audio 160 ms later", s.label)
        assertNull(s.sentence)
        assertEquals("Shift audio 200 ms earlier", AvShiftEligibility.of(facts(offset = -200)).label)
    }

    @Test
    fun `in step can't tell drift and unchecked are none — no button and no sentence`() {
        val s = AvShiftEligibility.of(facts(offset = null))
        assertEquals(AvShiftState.NONE, s.state)
        assertNull(s.label); assertNull(s.sentence)
    }

    @Test
    fun `a seeded file says so in the spec's words and keeps the button's label`() {
        val s = AvShiftEligibility.of(facts(seeded = true))
        assertEquals(AvShiftState.SEEDED, s.state)
        assertEquals("Seeded — a torrent shares this file, so it is not changed while one holds it. The button comes back when none does.", s.sentence)
        assertEquals("Shift audio 160 ms later", s.label)
    }

    @Test
    fun `with A-V sync off no file is available — each says the off sentence acceptance 9`() {
        val s = AvShiftEligibility.of(facts(on = false))
        assertEquals(AvShiftState.OFF, s.state)
        assertEquals("A/V sync is off, so the shifted copy can't be measured. Turn it on in Settings → Advanced.", s.sentence)
        assertEquals(AvShiftState.OFF, AvShiftEligibility.of(facts(on = false, seeded = true, command = null)).state)
    }

    @Test
    fun `a sidecar that is not ready is off with its own sentence`() {
        val s = AvShiftEligibility.of(facts(ready = false))
        assertEquals(AvShiftState.OFF, s.state)
        assertEquals(AvShiftText.NOT_READY, s.sentence)
    }

    @Test
    fun `no command is unsupported with the phase 317 sentence`() {
        val s = AvShiftEligibility.of(facts(command = null, reason = AvSyncAdvice.NO_COMMAND_CONTAINER))
        assertEquals(AvShiftState.UNSUPPORTED, s.state)
        assertEquals(AvSyncAdvice.NO_COMMAND_CONTAINER, s.sentence)
    }

    @Test
    fun `a queued or running shift shows its step and nothing else`() {
        val q = AvShiftEligibility.of(facts(active = AvShiftActive(false, AvShiftText.STEP_WAITING_PLAYBACK), seeded = true))
        assertEquals(AvShiftState.QUEUED, q.state)
        assertEquals("Waiting — something is playing", q.step)
        val r = AvShiftEligibility.of(facts(active = AvShiftActive(true, AvShiftText.STEP_MEASURING)))
        assertEquals(AvShiftState.RUNNING, r.state)
        assertEquals("Measuring the copy", r.step)
    }

    @Test
    fun `a refused copy locks the button with FR-6's popover built from the job's own sentence`() {
        val why = AvShiftText.refusedOffset(80)
        assertEquals("The shifted copy still measured 80 ms early, so the file was left as it was.", why)
        val s = AvShiftEligibility.of(facts(refusal = AvShiftRefusal("2027-01-01", why)))
        assertEquals(AvShiftState.REFUSED, s.state)
        assertEquals(
            "Tried on 2027-01-01: the shifted copy still measured 80 ms early, so the file was left as it was. " +
                "Shifting again would do the same. This unlocks when the file changes.",
            s.sentence,
        )
        assertEquals("The shifted copy still measured 80 ms late, so the file was left as it was.", AvShiftText.refusedOffset(-80))
    }

    @Test
    fun `only a measurement refusal locks — a full disk or a changed file does not`() {
        assertTrue(AvShiftText.isMeasurementRefusal(AvShiftText.refusedOffset(80)))
        assertTrue(AvShiftText.isMeasurementRefusal(AvShiftText.REFUSED_DRIFT))
        assertTrue(!AvShiftText.isMeasurementRefusal(AvShiftText.FILE_CHANGED))
        assertTrue(!AvShiftText.isMeasurementRefusal(AvShiftText.notEnoughSpace("/m", 5_000_000_000)))
        assertTrue(!AvShiftText.isMeasurementRefusal(null))
        assertEquals("Not enough free space on /m for the shifted copy (5.0 GB needed).", AvShiftText.notEnoughSpace("/m", 5_000_000_000))
    }

    @Test
    fun `Shift all's line counts what it leaves out by reason — 1 seeded · 1 MKV and MP4 only acceptance 7`() {
        val ok = AvShiftStatus(AvShiftState.AVAILABLE)
        val statuses = listOf(
            ok, ok, ok,
            AvShiftEligibility.of(facts(seeded = true)),
            AvShiftEligibility.of(facts(command = null, reason = AvSyncAdvice.NO_COMMAND_CONTAINER)),
        )
        assertEquals("1 seeded · 1 MKV and MP4 only", AvShiftEligibility.skippedLine(statuses))
        assertNull(AvShiftEligibility.skippedLine(listOf(ok, ok)))
        assertEquals("2 seeded", AvShiftEligibility.skippedLine(listOf(ok, AvShiftStatus(AvShiftState.SEEDED), AvShiftStatus(AvShiftState.SEEDED))))
    }
}
