package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-11791 (DEB-11787 FR-7) — the seek measure: landed seeks, the time to their picture summed and the longest. */
class SeekMeterTest {
    @Test
    fun `three landed seeks count three with the sum and the longest`() {
        val m = SeekMeter()
        m.called(1_000); m.pictureMoved(1_400)
        m.called(5_000); m.pictureMoved(5_900)
        m.called(9_000); m.pictureMoved(9_250)
        assertEquals(3, m.seeks)
        assertEquals(400L + 900L + 250L, m.sumMs)
        assertEquals(900L, m.maxMs)
    }

    @Test
    fun `a seek superseded before its picture moved counts once as the later one`() {
        val m = SeekMeter()
        m.called(1_000, target = 60_000)
        m.called(1_300, target = 90_000)
        assertEquals(90_000L, m.pendingTargetMs)
        m.pictureMoved(1_800)
        assertEquals(1, m.seeks)
        assertEquals(500L, m.sumMs)   // from the later call, not the first
        assertEquals(500L, m.maxMs)
    }

    @Test
    fun `a picture with no seek waiting counts nothing and one seek lands once`() {
        val m = SeekMeter()
        m.pictureMoved(500)
        assertEquals(0, m.seeks)
        m.called(1_000); m.pictureMoved(1_200); m.pictureMoved(1_300)
        assertEquals(1, m.seeks)
        assertEquals(200L, m.sumMs)
    }

    @Test
    fun `a cancelled seek counts nothing and a new item starts over`() {
        val m = SeekMeter()
        m.called(1_000); m.cancel(); m.pictureMoved(1_500)
        assertEquals(0, m.seeks)
        assertFalse(m.pending)
        m.called(2_000); m.pictureMoved(2_100)
        assertTrue(m.seeks == 1 && m.sumMs == 100L)
        m.called(3_000); m.reset()
        assertEquals(0, m.seeks); assertEquals(0L, m.sumMs); assertEquals(0L, m.maxMs); assertFalse(m.pending)
    }

    @Test
    fun `a clock that steps back never records a negative time`() {
        val m = SeekMeter()
        m.called(2_000); m.pictureMoved(1_000)
        assertEquals(1, m.seeks); assertEquals(0L, m.sumMs)
    }

    @Test
    fun `AVPlay seek lands on the first advance after its completion and a paused one on the completion`() {
        val m = AvPlaySeekMeter()
        m.asked(1_000, 90_000)
        m.playTime(1_100, 60_000)   // before the completion: the old position still being read
        m.completed(1_400, paused = false)
        m.playTime(1_500, 90_000)   // the new position: not yet moving
        assertEquals(0, m.seeks)
        m.playTime(2_000, 90_500)
        assertEquals(1, m.seeks); assertEquals(1_000L, m.sumMs); assertEquals(1_000L, m.maxMs)
        m.playTime(2_500, 91_000)   // nothing is waiting: counts nothing more
        assertEquals(1, m.seeks)

        m.asked(5_000, 10_000); m.completed(5_300, paused = true)
        assertEquals(2, m.seeks); assertEquals(1_300L, m.sumMs); assertEquals(1_000L, m.maxMs)
    }

    @Test
    fun `AVPlay seek superseded before its completion counts once and a restream counts nothing`() {
        val m = AvPlaySeekMeter()
        m.asked(1_000, 30_000); m.asked(1_200, 60_000)
        m.completed(1_500, paused = false); m.playTime(1_600, 60_000); m.playTime(1_900, 60_400)
        assertEquals(1, m.seeks); assertEquals(700L, m.sumMs)
        m.asked(3_000, 10_000); m.cancel(); m.completed(3_100, paused = true)
        assertEquals(1, m.seeks)
    }
}
