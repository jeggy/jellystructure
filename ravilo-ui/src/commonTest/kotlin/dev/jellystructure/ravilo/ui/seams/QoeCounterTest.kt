package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.ui.screens.shouldMoveToLadder
import dev.jellystructure.shared.tv.StallRule
import dev.jellystructure.shared.tv.isDeliveryStall
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R381 (FR-R381-6, tests 1–2) — the counter as a pure state machine, driven by event sequences. */
class QoeCounterTest {
    /** One item's normal life on a (possibly reused) engine: load → start wait → first frame → playing. */
    private fun QoeCounter.start(key: String, at: Long): QoeCounter {
        beginItem(key); load()
        buffering(at, 0, 0, null); ready(at + 900); firstFrame(at + 950)
        return this
    }

    @Test
    fun `one item with no stall reports nothing`() {
        val c = QoeCounter().start("ep1", 0)
        assertEquals(0, c.rebufferCount)
        assertEquals(mapOf("start" to 1), c.waitCounts())
    }

    @Test
    fun `a binge of three items on one engine reports zero each, and the next item's start is not a stall`() {
        val c = QoeCounter()
        for ((i, ep) in listOf("ep1", "ep2", "ep3").withIndex()) {
            c.start(ep, i * 1_000_000L)
            assertEquals(0, c.rebufferCount, "item $ep")
            assertTrue(c.stallEvents().isEmpty())
        }
        assertEquals(0, c.sessionRebufferCount)
    }

    @Test
    fun `a seek is not a stall`() {
        val c = QoeCounter().start("ep1", 0)
        c.seek(); c.buffering(60_000, 900_000, 0, null); c.ready(61_500)
        assertEquals(0, c.rebufferCount)
        assertEquals(1, c.waitCounts()["seek"])
    }

    @Test
    fun `a real mid-play stall counts once with its phase and position`() {
        val c = QoeCounter().start("ep1", 0)
        c.buffering(120_950, 120_000, 300, 8_000_000L); c.ready(122_450)
        assertEquals(1, c.rebufferCount)
        assertEquals(1_500L, c.rebufferMs)
        val s = c.stallEvents().single()
        assertEquals("mid", s.phase)
        assertEquals(120_000L, s.positionMs)
        assertEquals(300L, s.bufferedMs)
        assertEquals(120_000L, s.afterFirstFrameMs)
        assertEquals(8_000_000L, s.variantBps)
    }

    @Test
    fun `a stall in the first ten seconds is a start-phase stall`() {
        val c = QoeCounter().start("ep1", 0)
        c.buffering(4_950, 4_000, 0, null); c.ready(5_400)
        assertEquals("start", c.stallEvents().single().phase)
    }

    @Test
    fun `an engine rebuild, a recovery, a track switch and a variant switch are each named and none is a stall`() {
        val c = QoeCounter().start("ep1", 0)
        c.engineRebuilt(); c.buffering(30_000, 30_000, 0, null); c.ready(31_000); c.firstFrame(31_050)
        c.surfaceRecovery(); c.buffering(40_000, 39_000, 0, null); c.ready(40_500)
        c.trackSwitch(); c.buffering(50_000, 49_000, 0, null); c.ready(50_400)
        c.variantSwitched(60_000); c.buffering(61_000, 60_000, 0, null); c.ready(61_300)
        assertEquals(0, c.rebufferCount)
        assertEquals(mapOf("start" to 1, "rebuild" to 1, "recovery" to 1, "track_switch" to 1, "variant_switch" to 1), c.waitCounts())
    }

    @Test
    fun `a stall in item two of a binge does not show in item three`() {
        val c = QoeCounter()
        c.start("ep1", 0)
        c.start("ep2", 1_000_000)
        c.buffering(1_200_000, 199_000, 0, null); c.ready(1_200_600)
        assertEquals(1, c.rebufferCount)
        c.start("ep3", 2_000_000)
        assertEquals(0, c.rebufferCount)
        assertTrue(c.stallEvents().isEmpty())
        assertEquals(1, c.sessionRebufferCount)
        assertEquals(600L, c.sessionRebufferMs)
    }

    @Test
    fun `a restream of the same item keeps its stall and its own start is not a stall`() {
        val c = QoeCounter().start("ep1", 0)
        c.buffering(100_000, 99_000, 0, null); c.ready(100_800)
        assertEquals(1, c.rebufferCount)
        // A subtitle switch restreams the same item: a new load, the same key.
        assertEquals(false, c.beginItem("ep1"))
        c.load(); c.buffering(200_000, 99_500, 0, null); c.ready(203_000); c.firstFrame(203_050)
        assertEquals(1, c.rebufferCount)
        assertEquals(2, c.waitCounts()["start"])
    }

    @Test
    fun `a pause while waiting drops the wait`() {
        val c = QoeCounter().start("ep1", 0)
        c.buffering(50_000, 49_000, 0, null); c.interrupted(); c.ready(400_000)
        assertEquals(0, c.rebufferCount)
    }

    @Test
    fun `at most twenty stalls are kept, the newest`() {
        val c = QoeCounter().start("ep1", 0)
        repeat(25) { i -> val t = 100_000L + i * 10_000; c.buffering(t, t, 0, null); c.ready(t + 100) }
        assertEquals(25, c.rebufferCount)
        assertEquals(20, c.stallEvents().size)
        assertEquals(150_000L, c.stallEvents().first().positionMs)
    }

    @Test
    fun `the item's time to its first frame is its first load's (309)`() {
        val c = QoeCounter()
        c.beginItem("film"); c.load(10_000)
        kotlin.test.assertNull(c.firstFrameMs())
        c.firstFrame(11_200)
        assertEquals(1_200L, c.firstFrameMs())
        c.load(50_000); c.firstFrame(50_400)   // a restream of the same item keeps the first one
        assertEquals(1_200L, c.firstFrameMs())
        c.beginItem("next"); c.load(); c.firstFrame(60_000)   // untimed load: nothing reported
        kotlin.test.assertNull(c.firstFrameMs())
    }

    @Test
    fun `a stall entry carries its cause, the buffer ahead, the rung and the pending subtitle loads (DEB-2205 FR-8)`() {
        val c = QoeCounter().start("ep1", 0)
        c.buffering(120_950, 120_000, 300, 8_000_000L, variantHeight = 1080, pendingSubtitleLoads = 2); c.ready(122_450)
        val s = c.stallEvents().single()
        assertEquals("buffer_empty", s.cause)
        assertEquals(300L, s.bufferAheadMs)
        assertEquals(1080, s.rungHeight)
        assertEquals(8_000_000L, s.rungBps)
        assertEquals(2, s.pendingSubtitleLoads)
    }

    @Test
    fun `a stall the player could not describe leaves the optional fields null and the old ones unchanged`() {
        val c = QoeCounter().start("ep1", 0)
        c.buffering(120_950, 120_000, 300, null); c.ready(122_450)
        val s = c.stallEvents().single()
        assertEquals("buffer_empty", s.cause)
        kotlin.test.assertNull(s.rungHeight)
        kotlin.test.assertNull(s.rungBps)
        kotlin.test.assertNull(s.pendingSubtitleLoads)
        assertEquals(300L, s.bufferedMs)
    }

    // ── DEB-2205 (FR-5.1) — the player's 3 s timer asks the counter whether the wait it started on is a stall ──
    @Test
    fun `a buffer empty wait mid play says it is a stall and is one until it ends`() {
        val c = QoeCounter().start("ep1", 0)
        assertEquals(true, c.buffering(120_000, 120_000, 300, 8_000_000L))
        assertEquals(true, c.inStall())
        c.ready(123_500)
        assertEquals(false, c.inStall())
    }

    @Test
    fun `a seek or the start or an interrupted wait is not a stall to cap on`() {
        val c = QoeCounter()
        c.beginItem("ep1"); c.load()
        assertEquals(false, c.buffering(0, 0, 0, null), "the start")
        c.ready(900); c.firstFrame(950)
        c.seek()
        assertEquals(false, c.buffering(60_000, 900_000, 0, null), "a seek")
        assertEquals(false, c.inStall())
        c.ready(61_000)
        assertEquals(true, c.buffering(100_000, 99_000, 0, null))
        c.interrupted()
        assertEquals(false, c.inStall(), "a pause ends it")
    }

    // ── DEB-10543 (DEB-8494 FR-6, FR-7) — a wait for a Cast speaker's clock is never a stall of the path ──
    @Test
    fun `the lock after the viewer's play with the sound on a speaker is that play's wait, three times over`() {
        val c = QoeCounter().start("film", 0)
        // The finding's play: OK pauses, OK plays, and the picture holds 1.3 s for the speaker's lock with 50 s buffered ahead.
        for (i in 0 until 3) {
            val at = 300_000L + i * 20_000L
            assertFalse(c.buffering(at, at, 50_000, 40_000_000L, speakerHold = QoeCounter.SpeakerHold.LOCK), "play $i: not a stall of the path")
            assertFalse(c.inStall(), "play $i: nothing for the in-place cap's timer to find")
            c.ready(at + 1_300)
        }
        assertEquals(0, c.rebufferCount)
        assertEquals(0L, c.rebufferMs)
        assertTrue(c.stallEvents().isEmpty(), "no stalls_json entry")
        assertEquals(3, c.waitCounts()["speaker_lock"])
        assertFalse(shouldMoveToLadder(directPlay = true, alreadyMoved = false, stalls = c.stallEvents()))
    }

    @Test
    fun `the same waits on a counter that is not told of the speaker are what the finding measured`() {
        val c = QoeCounter().start("film", 0)
        for (i in 0 until 3) { val at = 300_000L + i * 20_000L; c.buffering(at, at, 50_000, 40_000_000L); c.ready(at + 1_300) }
        assertEquals(listOf("buffer_empty", "buffer_empty", "buffer_empty"), c.stallEvents().map { it.cause })
        assertTrue(shouldMoveToLadder(directPlay = true, alreadyMoved = false, stalls = c.stallEvents()), "two within 60 s moved the direct play to the ladder")
    }

    @Test
    fun `a hold the speaker made by itself is a stop with its own cause that no delivery rule reads`() {
        val c = QoeCounter().start("film", 0)
        assertFalse(c.buffering(300_000, 299_000, 48_000, 40_000_000L, 2160, 0, QoeCounter.SpeakerHold.STALL), "the in-place cap is not armed")
        assertFalse(c.inStall())
        c.ready(301_500)
        c.buffering(330_000, 329_000, 47_000, 40_000_000L, speakerHold = QoeCounter.SpeakerHold.STALL); c.ready(332_500)
        assertEquals(2, c.rebufferCount, "the viewer saw the picture stand twice: the badge fires")
        assertEquals(4_000L, c.rebufferMs)
        val stops = c.stallEvents()
        assertEquals(listOf("speaker", "speaker"), stops.map { it.cause })
        assertEquals(299_000L, stops[0].positionMs)
        assertEquals(48_000L, stops[0].bufferAheadMs)
        assertEquals(2160, stops[0].rungHeight)
        assertTrue(stops.none { it.isDeliveryStall })
        assertTrue(StallRule.counting(stops).isEmpty(), "one of 2.5 s and two within a minute: either would count if it were the path's")
        assertFalse(shouldMoveToLadder(directPlay = true, alreadyMoved = false, stalls = stops))
    }

    @Test
    fun `on a speaker a wait with a name keeps it and a buffer that runs dry under a held lock is still the path's`() {
        val c = QoeCounter().start("film", 0)
        c.seek(); c.buffering(60_000, 900_000, 0, null, speakerHold = QoeCounter.SpeakerHold.LOCK); c.ready(61_500)
        assertEquals(1, c.waitCounts()["seek"])
        assertNull(c.waitCounts()["speaker_lock"])
        // The lock is held and the speaker plays: the clock does not hold the picture, so the player tells no hold.
        assertTrue(c.buffering(120_000, 950_000, 200, null, speakerHold = null))
        assertTrue(c.inStall())
        c.ready(123_000)
        assertEquals("buffer_empty", c.stallEvents().single().cause)
        assertTrue(StallRule.anyCounts(c.stallEvents()))
    }

    @Test
    fun `a speaker's stall just after a variant switch is the speaker's, and a stall after it is the path's again`() {
        val c = QoeCounter().start("film", 0)
        c.variantSwitched(100_000)
        c.buffering(101_000, 100_500, 30_000, null, speakerHold = QoeCounter.SpeakerHold.STALL); c.ready(102_200)
        assertNull(c.waitCounts()["variant_switch"])
        assertTrue(c.buffering(200_000, 199_000, 0, null), "the cause is the wait's own, not the last one's")
        c.ready(200_800)
        assertEquals(listOf("speaker", "buffer_empty"), c.stallEvents().map { it.cause })
    }
}
