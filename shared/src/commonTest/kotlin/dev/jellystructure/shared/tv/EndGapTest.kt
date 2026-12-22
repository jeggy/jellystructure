package dev.jellystructure.shared.tv

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-8494 FR-19 — the end gap, on synthetic ends of a stream with a known queue. */
class EndGapTest {
    /**
     * A speaker on its own clock: the stream is at 0 at [t0], runs at [rate], and each PLAYING report is its position within ±[noise] ms.
     * The reports come every 200 ms, at a phase of the seed's choosing against the stream's end.
     */
    private class Speaker(seed: Int, val noise: Double = 10.0, val rate: Double = 1.0) {
        val rnd = Random(seed)
        val reader = EndGapReader()
        val t0 = 7_300_000.0 + rnd.nextDouble() * 1_000.0
        private var seq = 0

        fun timeOf(pos: Double) = t0 + pos / rate
        fun truth(rx: Double) = (rx - t0) * rate

        fun report(rx: Double, pos: Double, state: SyncState = SyncState.PLAYING, locked: Boolean = true) =
            reader.onPos(SyncMessage.Pos(seq++, pos / 1000.0, rx, state), rate, locked)

        /** Reports from [from] until [until]: the position with its noise, standing at [holdAt] from the moment it gets there. Returns the next report's time. */
        fun play(from: Double, until: Double, holdAt: Double = Double.MAX_VALUE, locked: Boolean = true): Double {
            var t = from
            while (t < until) {
                val p = truth(t)
                assertNull(report(t, if (p >= holdAt) holdAt else minOf(p + (rnd.nextDouble() - 0.5) * 2 * noise, holdAt), locked = locked))
                t += 200.0
            }
            return t
        }

        /** [ms] of play up to a stream that ends at [END]: the reports stand at [holdAt] once there, and the end is told [queue] ms after the position reached [holdAt]. */
        fun playOut(ms: Double = 30_000.0, holdAt: Double = END, queue: Double = 200.0, finishedAt: Double = END): EndGapReader.End? {
            val told = timeOf(holdAt) + queue
            play(told - queue - ms - rnd.nextDouble() * 200.0, told, holdAt)
            return report(told, finishedAt, SyncState.FINISHED)
        }
    }

    private companion object {
        const val END = 61_440.0
        /** One buffer of sound at 48 kHz. */
        const val BUFFER = 21.3
    }

    @Test
    fun `an end told 200 ms after the position reached it reads 200 ms within 5`() {
        for (seed in 1..60) {
            val s = Speaker(seed)
            val r = assertIs<EndGapReader.End.Gap>(s.playOut(), "seed $seed")
            assertEquals(200.0, r.gapMs, 5.0, "seed $seed")
            assertEquals(END, r.heldMs, 1e-6)
            assertTrue(r.toStreamEnd)
            assertEquals(r.endToldMs - r.positionAtEndMs, r.gapMs, 1e-9)
            assertEquals(s.timeOf(END) + 200.0, r.endToldMs, 1e-6)
        }
    }

    @Test
    fun `an end told as the position reaches it reads 0 ms within 5`() {
        for (seed in 1..60) {
            val s = Speaker(seed)
            val r = assertIs<EndGapReader.End.Gap>(s.playOut(queue = 0.0), "seed $seed")
            assertEquals(0.0, r.gapMs, 5.0, "seed $seed")
            assertEquals(0, r.heldReports, "no report stood still: the held position is the FINISHED report's own")
            assertNull(r.reportsHeldMs)
        }
    }

    // The reports are 200 ms apart and a queue is about that long: the place they stand still at is in one report, or in none.
    @Test
    fun `reports that stop one buffer short of the stream's end read the same in every play - whether a report showed the stop or not`() {
        var shown = 0
        var notShown = 0
        for (seed in 1..60) {
            val s = Speaker(seed)
            val r = assertIs<EndGapReader.End.Gap>(s.playOut(holdAt = END - BUFFER), "seed $seed")
            // The end is told 200 ms after the position reached the last buffer's start: that is 200 − 21.3 ms after the line reached the end.
            assertEquals(200.0 - BUFFER, r.gapMs, 5.0, "seed $seed, ${r.heldReports} held")
            assertTrue(r.toStreamEnd)
            if (r.heldReports > 0) { shown++; assertEquals(END - BUFFER, r.reportsHeldMs!!, 1e-6) } else notShown++
        }
        assertTrue(shown > 30 && notShown > 0, "$shown plays showed the stop and $notShown did not")
    }

    @Test
    fun `a FINISHED that says no end is read from where the reports stood still - and not at all when none did`() {
        var read = 0
        for (seed in 1..60) {
            val s = Speaker(seed)
            when (val r = s.playOut(holdAt = END - BUFFER, finishedAt = 0.0)) {
                is EndGapReader.End.Gap -> {
                    read++
                    assertFalse(r.toStreamEnd)
                    assertEquals(END - BUFFER, r.heldMs, 1e-6)
                    assertEquals(200.0, r.gapMs, 5.0, "seed $seed")
                    assertEquals(0.0, r.finishedAtMs)
                }
                else -> assertIs<EndGapReader.End.None>(r, "seed $seed")
            }
        }
        assertTrue(read in 31..59, "$read of 60 plays had a report in the stop")
    }

    @Test
    fun `the position at the end is the line's - at the clock's rate`() {
        val s = Speaker(seed = 4, rate = 1.0002)
        val r = assertIs<EndGapReader.End.Gap>(s.playOut(queue = 180.0))
        assertEquals(180.0, r.gapMs, 5.0)
        assertEquals(s.timeOf(END), r.positionAtEndMs, 5.0)
    }

    @Test
    fun `there is nothing to read with no lock`() {
        val s = Speaker(seed = 2)
        val told = s.timeOf(END) + 200.0
        s.play(told - 30_000.0, told, END, locked = false)
        assertIs<EndGapReader.End.None>(s.report(told, END, SyncState.FINISHED))
    }

    @Test
    fun `a seek or a pause or a stall in the stream's last 2 s leaves nothing to read - and one before that does not matter`() {
        for (state in listOf(SyncState.SEEKED, SyncState.PAUSED, SyncState.BUFFERING)) {
            for ((before, reads) in listOf(1_500.0 to false, 4_000.0 to true)) {
                val s = Speaker(seed = 3)
                val told = s.timeOf(END) + 200.0
                val next = s.play(told - 30_000.0, told - before)
                assertNull(s.report(next - 100.0, s.truth(next - 100.0), state))
                s.play(next, told, END)
                val r = s.report(told, END, SyncState.FINISHED)
                if (reads) assertEquals(200.0, assertIs<EndGapReader.End.Gap>(r, "$state $before ms before the end").gapMs, 15.0)
                else assertIs<EndGapReader.End.None>(r, "$state $before ms before the end")
            }
        }
    }

    @Test
    fun `a jump the speaker made by itself in the last 2 s leaves nothing to read`() {
        val s = Speaker(seed = 5)
        // The same stream 40 s further on: its end comes 40 s sooner on the receiver's clock.
        val told = s.timeOf(END) - 40_000.0 + 200.0
        val next = s.play(told - 30_000.0, told - 1_200.0)
        var t = next
        while (t < told) { assertNull(s.report(t, minOf(s.truth(t) + 40_000.0, END))); t += 200.0 }
        assertIs<EndGapReader.End.None>(s.report(told, END, SyncState.FINISHED))
    }

    @Test
    fun `a stall the speaker did not name is not the end - the run begins again when the position moves on`() {
        for ((playsOn, reads) in listOf(1_400.0 to false, 4_000.0 to true)) {
            val s = Speaker(seed = 6)
            val stallAt = 40_000.0
            // The position stands for a second with every report still saying PLAYING, then moves on from where it stood.
            val next = s.play(s.timeOf(stallAt) - 20_000.0, s.timeOf(stallAt) + 1_000.0, holdAt = stallAt)
            fun pos(t: Double) = stallAt + 150.0 + (t - next)
            val end = pos(next + playsOn)
            var t = next
            while (t < next + playsOn + 200.0) { assertNull(s.report(t, minOf(pos(t), end))); t += 200.0 }
            val r = s.report(next + playsOn + 200.0, end, SyncState.FINISHED)
            if (reads) assertEquals(200.0, assertIs<EndGapReader.End.Gap>(r).gapMs, 5.0)
            else assertIs<EndGapReader.End.None>(r, "it ended $playsOn ms after the stall")
        }
    }

    @Test
    fun `one report behind the line with the next one on it again is a late report - not a stop`() {
        val s = Speaker(seed = 7)
        val told = s.timeOf(END) + 200.0
        val next = s.play(told - 30_000.0, told - 1_000.0)
        assertNull(s.report(next, s.truth(next) - 45.0))
        s.play(next + 200.0, told, END)
        val r = assertIs<EndGapReader.End.Gap>(s.report(told, END, SyncState.FINISHED))
        assertEquals(200.0, r.gapMs, 5.0)
    }

    @Test
    fun `a reading is made once - a second FINISHED has nothing behind it`() {
        val s = Speaker(seed = 8)
        assertIs<EndGapReader.End.Gap>(s.playOut())
        assertIs<EndGapReader.End.None>(s.report(s.timeOf(END) + 400.0, END, SyncState.FINISHED))
    }
}
