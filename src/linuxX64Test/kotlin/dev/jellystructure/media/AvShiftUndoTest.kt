package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11782 (DEB-11779, FR-7) — the pure half of Undo: the tag read out of ffprobe's document, the command that moves the sound
 * back and leaves no tag, the words of the quiet line and of what an Undo cannot give back, and Undo's state.
 */
class AvShiftUndoTest {
    private fun t(spec: String, id: Int? = null) = AvSyncTrack(spec, spec, id)

    // ── the tag read in the check's probe ────────────────────────────────────────────────────────────────────

    @Test
    fun `the tag is read from the container's tags whichever case the muxer gave it`() {
        assertEquals(160L, AvShiftProof.tagOf("""{"format":{"tags":{"JELLYSTRUCTURE_AV_SHIFT":"160"}}}"""))
        assertEquals(-200L, AvShiftProof.tagOf("""{"format":{"tags":{"jellystructure_av_shift":"-200"}}}"""))
        assertEquals(320L, AvShiftProof.tagOf("""{"format":{"tags":{"JELLYSTRUCTURE_AV_SHIFT":"+320"}}}"""))
    }

    @Test
    fun `a file with no tag reads 0 and a document that is not JSON reads null — absent is not unreadable`() {
        assertEquals(0L, AvShiftProof.tagOf("""{"format":{"tags":{"encoder":"x"}}}"""))
        assertEquals(0L, AvShiftProof.tagOf("""{"format":{}}"""))
        assertEquals(0L, AvShiftProof.tagOf("""{}"""))
        assertEquals(0L, AvShiftProof.tagOf("""{"format":{"tags":{"JELLYSTRUCTURE_AV_SHIFT":"nonsense"}}}"""))
        assertNull(AvShiftProof.tagOf(""))
        assertNull(AvShiftProof.tagOf("ffprobe: no such file"))
    }

    @Test
    fun `the probe command reads the container tags of one quoted path and nothing else`() {
        val cmd = AvShiftProof.tagCommand("/m/it's/e01.mkv")
        assertTrue(cmd.startsWith("ffprobe -v error -print_format json -show_entries format_tags "), cmd)
        assertTrue(cmd.contains("'/m/it'\\''s/e01.mkv'"), cmd)
    }

    // ── the command ─────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `an Undo of an MKV moves the tracks back and clears the old tags and writes none`() {
        val cmd = AvSyncAdvice.writeCommand("/m/S/e01.mkv", -160, listOf(t("0:a:0", 2), t("0:a:1", 3)), setOf("0:a:0", "0:a:1"), tagTotal = 0, retag = true, removeTag = true)!!
        assertTrue(cmd.contains("--sync 2:-160") && cmd.contains("--sync 3:-160"), cmd)
        assertTrue(cmd.contains("--no-global-tags") && !cmd.contains("--global-tags") && !cmd.contains("<Tags>"), cmd)
    }

    @Test
    fun `an Undo of an MP4 writes an empty tag value that drops it`() {
        val cmd = AvSyncAdvice.writeCommand("/m/S/e01.mp4", -160, listOf(t("0:a:0")), setOf("0:a:0"), tagTotal = 0, retag = true, removeTag = true)!!
        assertTrue(cmd.contains("-itsoffset -0.160") && cmd.contains("-metadata JELLYSTRUCTURE_AV_SHIFT= "), cmd)
        assertFalse(cmd.contains("JELLYSTRUCTURE_AV_SHIFT=0"), cmd)
    }

    // ── the words ───────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the quiet line names the milliseconds and the direction`() {
        assertEquals("Audio shifted 160 ms later by jellystructure", AvShiftText.shiftedLine(160))
        assertEquals("Audio shifted 200 ms earlier by jellystructure", AvShiftText.shiftedLine(-200))
    }

    @Test
    fun `only a shift earlier carries the sentence about what cannot come back`() {
        assertNull(AvShiftText.undoLoss(160))
        assertEquals("Undo puts the sound back where it was, except the first 200 ms, which the shift removed.", AvShiftText.undoLoss(-200))
    }

    // ── Undo's state ────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `Undo is available when nothing is in its way — whatever A-V sync is doing`() {
        val s = AvShiftEligibility.undo(160, unsupported = null, seeded = false, active = null)
        assertEquals(AvShiftState.AVAILABLE, s.state)
        assertEquals("Undo", s.label)
        assertNull(s.sentence)
    }

    @Test
    fun `a job on its way comes first and then no command and then a torrent`() {
        assertEquals(AvShiftState.RUNNING, AvShiftEligibility.undo(160, "no", true, AvShiftActive(true, "Swapping it in")).state)
        assertEquals("Swapping it in", AvShiftEligibility.undo(160, null, false, AvShiftActive(true, "Swapping it in")).step)
        assertEquals(AvShiftState.QUEUED, AvShiftEligibility.undo(160, null, false, AvShiftActive(false, "Waiting for its turn")).state)
        val unsupported = AvShiftEligibility.undo(160, AvShiftText.UNDO_NO_TRACK, true, null)
        assertEquals(AvShiftState.UNSUPPORTED, unsupported.state)
        assertEquals(AvShiftText.UNDO_NO_TRACK, unsupported.sentence)
        val seeded = AvShiftEligibility.undo(160, null, true, null)
        assertEquals(AvShiftState.SEEDED, seeded.state)
        assertEquals(AvShiftText.SEEDED, seeded.sentence)
    }
}
