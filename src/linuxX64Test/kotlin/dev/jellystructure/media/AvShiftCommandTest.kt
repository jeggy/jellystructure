package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-11781 (FR-4 step 1) — the copy-paste command and the job's write are one function's output, so the page can never say
 * one thing and the job do another; and the tag holds the file's total, with the old tags cleared when the file has one.
 */
class AvShiftCommandTest {
    private val offset160 = AvSyncReading(AvSyncState.OFFSET, offsetMs = 160, medianFrames = 4, confidentWindows = 3)
    private fun t(spec: String, id: Int? = null, lag: Int? = null, corr: Double = 0.0) = AvSyncTrack(spec, spec, id, lag, corr)

    @Test
    fun `MKV — the page's command is the job's write followed by the hand route's rename`() {
        val path = "/m/S/e01.mkv"
        val fix = AvSyncAdvice.advise(offset160, path, t("0:a:0", 2), listOf(t("0:a:1", 3, 0, 0.9), t("0:a:2", 4, 20, 0.1)))
        val write = AvSyncAdvice.writeCommand(path, fix.delayMs, fix.allAudio, fix.shiftedSpecifiers)!!
        assertEquals(160L, fix.delayMs)
        assertEquals(setOf("0:a:0", "0:a:1"), fix.shiftedSpecifiers)
        val work = WorkFiles.pathFor(path, WorkFiles.Kind.AV_SHIFT)
        val tags = WorkFiles.pathFor(path, WorkFiles.Kind.AV_TAGS)
        assertEquals("$write && mv '$work' '$path' && rm '$tags'", fix.command)
        assertFalse(write.contains(" mv "), "the job's write does not rename: it proves the copy first")
    }

    @Test
    fun `MP4 — the same`() {
        val path = "/m/S/e01.mp4"
        val fix = AvSyncAdvice.advise(offset160, path, t("0:a:0"), listOf(t("0:a:1", null, 0, 0.9)))
        val write = AvSyncAdvice.writeCommand(path, fix.delayMs, fix.allAudio, fix.shiftedSpecifiers)!!
        assertEquals("$write && mv '${WorkFiles.pathFor(path, WorkFiles.Kind.AV_SHIFT)}' '$path'", fix.command)
    }

    @Test
    fun `a file already shifted 160 is written with a tag of 320 its old tags cleared`() {
        val path = "/m/S/e01.mkv"
        val all = listOf(t("0:a:0", 2))
        val first = AvSyncAdvice.writeCommand(path, 160, all, setOf("0:a:0"))!!
        val second = AvSyncAdvice.writeCommand(path, 160, all, setOf("0:a:0"), tagTotal = 320, retag = true)!!
        assertTrue(first.contains("<String>160</String>") && !first.contains("--no-global-tags"), first)
        assertTrue(second.contains("<String>320</String>") && second.contains("--no-global-tags --global-tags"), second)
        assertTrue(second.contains("--sync 2:160"), "the shift itself is this shift, not the total: $second")
        val mp4 = AvSyncAdvice.writeCommand("/m/S/e01.mp4", 160, listOf(t("0:a:0")), setOf("0:a:0"), tagTotal = 320, retag = true)!!
        assertTrue(mp4.contains("-itsoffset 0.160") && mp4.contains("-metadata JELLYSTRUCTURE_AV_SHIFT=320"), mp4)
    }

    @Test
    fun `no ids no command — and no zero shift`() {
        assertEquals(null, AvSyncAdvice.writeCommand("/m/a.mkv", 160, listOf(t("0:a:0", null)), setOf("0:a:0")))
        assertEquals(null, AvSyncAdvice.writeCommand("/m/a.mkv", 0, listOf(t("0:a:0", 1)), setOf("0:a:0")))
        assertEquals(null, AvSyncAdvice.writeCommand("/m/a.avi", 160, listOf(t("0:a:0", 1)), setOf("0:a:0")))
    }
}
