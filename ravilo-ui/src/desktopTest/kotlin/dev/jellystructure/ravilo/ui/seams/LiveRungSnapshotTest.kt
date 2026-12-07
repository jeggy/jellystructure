package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.ui.desktop.MacPlayer
import dev.jellystructure.ravilo.ui.desktop.MacPlayerState
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-7931 (FR-5.1) — the desktop player reports the live rung, so the heartbeat carries `variant_bandwidth_bps` and `height`. */
class LiveRungSnapshotTest {
    private fun raw(vararg pairs: Pair<Int, Long>) = LongArray(MacPlayer.STATE_FIELDS).also { a -> pairs.forEach { (i, v) -> a[i] = v } }

    @Test
    fun `mpv reports the rung the stepper chose and the picture's own height`() {
        val s = MacPlayerState.of(raw(4 to 1, 7 to 1920, 8 to 1080, 12 to 3_000_000))
        assertEquals(7_700_000L to 1080, liveRung(isMpv = true, stepperRung = 7_700_000, s = s))
    }

    @Test
    fun `AVPlayer reports its access log's indicated bitrate and the presentation height`() {
        val s = MacPlayerState.of(raw(4 to 1, 7 to 1920, 8 to 1080, 12 to 3_000_000, 14 to 7_700_000))
        assertEquals(7_700_000L to 1080, liveRung(isMpv = false, stepperRung = null, s = s))
    }

    @Test
    fun `an engine that cannot say reports nothing rather than zero`() {
        assertEquals(null to null, liveRung(isMpv = false, stepperRung = null, s = MacPlayerState.of(raw(4 to 1))))
        assertEquals(null to null, liveRung(isMpv = true, stepperRung = 0, s = MacPlayerState.EMPTY))
        assertEquals(null to 720, liveRung(isMpv = false, stepperRung = null, s = MacPlayerState.of(raw(8 to 720))), "height alone is still reported")
    }

    @Test
    fun `a library older than the field leaves the bitrate unknown`() {
        val s = MacPlayerState.of(LongArray(14).also { it[8] = 1080L })
        assertEquals(0, s.variantBitrate)
    }
}
