package dev.jellystructure.shared.tv

import kotlin.math.roundToLong
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8494 FR-19 — the end gap, on synthetic ends of a stream with a known queue. An end is told as a speaker tells it (leg F′,
 * DEB-9881): a PAUSED report at the stream's end, then FINISHED at position 0, 17 to 56 ms later.
 */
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

        /**
         * [ms] of play up to a stream that ends at [END]: the reports stand at [holdAt] once there, and the end is told [queue] ms after the
         * position reached [holdAt] — by a PAUSED report at [pausedAt], and FINISHED at 0 [finishedAfter] ms after that.
         */
        fun playOut(ms: Double = 30_000.0, holdAt: Double = END, queue: Double = 200.0, pausedAt: Double = END, finishedAfter: Double = 17.0): EndGapReader.End? {
            val told = timeOf(holdAt) + queue
            play(told - queue - ms - rnd.nextDouble() * 200.0, told, holdAt)
            return end(told, pausedAt, finishedAfter)
        }

        /** The two reports of an end told at [told]. */
        fun end(told: Double, pausedAt: Double = END, finishedAfter: Double = 17.0, locked: Boolean = true): EndGapReader.End? {
            assertNull(report(told, pausedAt, SyncState.PAUSED, locked))
            return report(told + finishedAfter, 0.0, SyncState.FINISHED, locked)
        }
    }

    private companion object {
        const val END = 61_440.0
        /** One buffer of sound at 48 kHz. */
        const val BUFFER = 21.3
        /** FINISHED after the end's PAUSED report, as measured on speakers: the two ends of 39 streams. */
        val FINISHED_AFTER = listOf(17.0, 56.0)
        const val NO_LOCK = "no lock at the stream's end"
    }

    private fun none(r: EndGapReader.End?, what: String = "") = assertIs<EndGapReader.End.None>(r, what).why

    @Test
    fun `an end told 200 ms after the position reached it reads 200 ms within 5 - whenever FINISHED follows the pause`() {
        for (after in FINISHED_AFTER) for (seed in 1..60) {
            val s = Speaker(seed)
            val r = assertIs<EndGapReader.End.Gap>(s.playOut(finishedAfter = after), "seed $seed")
            assertEquals(200.0, r.gapMs, 5.0, "seed $seed, FINISHED $after ms later")
            assertEquals(END, r.heldMs, 1e-6)
            assertEquals(END, r.pausedAtMs, 1e-6)
            assertTrue(r.toStreamEnd)
            assertEquals(r.endToldMs - r.positionAtEndMs, r.gapMs, 1e-9)
            // The end told is the PAUSED report's time: FINISHED's own is 17 to 56 ms later and is in the line as that only.
            assertEquals(s.timeOf(END) + 200.0, r.endToldMs, 1e-6)
            assertEquals(after, r.finishedAfterMs, 1e-6)
        }
    }

    @Test
    fun `an end told as the position reaches it reads 0 ms within 5`() {
        for (after in FINISHED_AFTER) for (seed in 1..60) {
            val s = Speaker(seed)
            val r = assertIs<EndGapReader.End.Gap>(s.playOut(queue = 0.0, finishedAfter = after), "seed $seed")
            assertEquals(0.0, r.gapMs, 5.0, "seed $seed, FINISHED $after ms later")
            assertEquals(0, r.heldReports, "no report stood still: the held position is the PAUSED report's own")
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
    fun `an end's pause that says no end is read from where the reports stood still - and not at all when none did`() {
        var read = 0
        for (seed in 1..60) {
            val s = Speaker(seed)
            when (val r = s.playOut(holdAt = END - BUFFER, pausedAt = 0.0)) {
                is EndGapReader.End.Gap -> {
                    read++
                    assertFalse(r.toStreamEnd)
                    assertEquals(END - BUFFER, r.heldMs, 1e-6)
                    assertEquals(200.0, r.gapMs, 5.0, "seed $seed")
                    assertEquals(0.0, r.pausedAtMs)
                }
                else -> assertTrue("no report stood still before the end's pause" in none(r, "seed $seed"))
            }
        }
        assertTrue(read in 31..59, "$read of 60 plays had a report in the stop")
    }

    @Test
    fun `FINISHED's own position is never read`() {
        for (finishedAt in listOf(0.0, END, END + 50.0, 12_345.0)) {
            val s = Speaker(seed = 9)
            val told = s.timeOf(END) + 200.0
            s.play(told - 30_000.0, told, END)
            assertNull(s.report(told, END, SyncState.PAUSED))
            val r = assertIs<EndGapReader.End.Gap>(s.report(told + 30.0, finishedAt, SyncState.FINISHED))
            assertEquals(200.0, r.gapMs, 5.0)
            assertEquals(END, r.heldMs, 1e-6)
        }
    }

    @Test
    fun `the position at the end is the line's - at the clock's rate`() {
        val s = Speaker(seed = 4, rate = 1.0002)
        val r = assertIs<EndGapReader.End.Gap>(s.playOut(queue = 180.0))
        assertEquals(180.0, r.gapMs, 5.0)
        assertEquals(s.timeOf(END), r.positionAtEndMs, 5.0)
    }

    @Test
    fun `there is nothing to read with no lock - and only then do the words say no lock`() {
        val s = Speaker(seed = 2)
        val told = s.timeOf(END) + 200.0
        s.play(told - 30_000.0, told, END, locked = false)
        assertEquals(NO_LOCK, none(s.end(told, locked = false)))
    }

    @Test
    fun `FINISHED with no pause before it is a stop - nothing is read and the words say so`() {
        // Stopped mid-stream, and at the stream's very end with the position FINISHED used to be trusted for.
        for ((stopAt, finishedAt) in listOf(40_000.0 to 0.0, END to END)) {
            val s = Speaker(seed = 11)
            val told = s.timeOf(stopAt) + 200.0
            val next = s.play(told - 30_000.0, told, stopAt)
            val why = none(s.report(told, finishedAt, SyncState.FINISHED))
            assertEquals("no pause before FINISHED, as a stop has it (the last report was PLAYING, ${(told - (next - 200.0)).roundToLong()} ms before)", why)
        }
        // And with nothing before it at all.
        assertEquals("no pause before FINISHED, as a stop has it (no report before it)", none(Speaker(seed = 12).report(1_000.0, 0.0, SyncState.FINISHED)))
    }

    @Test
    fun `a pause is the end's when FINISHED follows within 500 ms - later than that it was a pause`() {
        for ((after, reads) in listOf(499.0 to true, 502.0 to false, 3_000.0 to false)) {
            val s = Speaker(seed = 13)
            val r = s.playOut(finishedAfter = after)
            if (reads) assertEquals(200.0, assertIs<EndGapReader.End.Gap>(r).gapMs, 5.0)
            else assertEquals("a pause ${after.toLong()} ms before FINISHED, more than 500: not the stream's end", none(r))
        }
    }

    @Test
    fun `a pause with any report between it and FINISHED was a pause - nothing is read`() {
        for (between in listOf(SyncState.PLAYING, SyncState.PAUSED, SyncState.BUFFERING, SyncState.SEEKED)) {
            val s = Speaker(seed = 14)
            val told = s.timeOf(END) + 200.0
            s.play(told - 30_000.0, told, END)
            assertNull(s.report(told, END, SyncState.PAUSED))
            assertNull(s.report(told + 20.0, END, between))
            val why = none(s.report(told + 40.0, 0.0, SyncState.FINISHED), "$between between")
            // A second PAUSED is a pause with FINISHED right behind it, over a run the first one broke.
            if (between == SyncState.PAUSED) assertEquals("no report moved after a pause 40 ms before FINISHED", why)
            else assertEquals("no pause before FINISHED, as a stop has it (the last report was $between, 20 ms before)", why)
        }
    }

    @Test
    fun `a seek or a pause or a stall in the stream's last 2 s leaves nothing to read and is named - and one before that does not matter`() {
        for ((state, name) in listOf(SyncState.SEEKED to "a seek", SyncState.PAUSED to "a pause", SyncState.BUFFERING to "a stall")) {
            for ((before, reads) in listOf(1_500.0 to false, 4_000.0 to true)) {
                val s = Speaker(seed = 3)
                val told = s.timeOf(END) + 200.0
                val next = s.play(told - 30_000.0, told - before)
                assertNull(s.report(next - 100.0, s.truth(next - 100.0), state))
                s.play(next, told, END)
                val r = s.end(told)
                if (reads) assertEquals(200.0, assertIs<EndGapReader.End.Gap>(r, "$state $before ms before the end").gapMs, 15.0)
                else assertEquals(
                    "the speaker's reports ran unbroken for ${(told - next).roundToLong()} ms only: $name ${(told + 17.0 - (next - 100.0)).roundToLong()} ms before FINISHED",
                    none(r, "$state $before ms before the end"),
                )
            }
        }
    }

    @Test
    fun `a break with no report moving after it is named too`() {
        for ((state, name) in listOf(SyncState.SEEKED to "a seek", SyncState.BUFFERING to "a stall")) {
            val s = Speaker(seed = 15)
            val told = s.timeOf(END) + 200.0
            s.play(told - 30_000.0, told - 300.0)
            assertNull(s.report(told - 150.0, END, state))
            assertEquals("no report moved after $name 167 ms before FINISHED", none(s.end(told)))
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
        val why = none(s.end(told))
        assertTrue(why.endsWith(" ms only: a jump ${(told + 17.0 - next).roundToLong()} ms before FINISHED"), why)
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
            val r = s.end(next + playsOn + 200.0, pausedAt = end)
            if (reads) assertEquals(200.0, assertIs<EndGapReader.End.Gap>(r).gapMs, 5.0)
            else assertTrue(" ms only: a stall the speaker did not name ${(playsOn + 217.0).toLong()} ms before FINISHED" in none(r, "it ended $playsOn ms after the stall"))
        }
    }

    @Test
    fun `one report behind the line with the next one on it again is a late report - not a stop`() {
        val s = Speaker(seed = 7)
        val told = s.timeOf(END) + 200.0
        val next = s.play(told - 30_000.0, told - 1_000.0)
        assertNull(s.report(next, s.truth(next) - 45.0))
        s.play(next + 200.0, told, END)
        val r = assertIs<EndGapReader.End.Gap>(s.end(told))
        assertEquals(200.0, r.gapMs, 5.0)
    }

    @Test
    fun `a reading is made once - a second FINISHED has nothing behind it`() {
        val s = Speaker(seed = 8)
        assertIs<EndGapReader.End.Gap>(s.playOut())
        assertIs<EndGapReader.End.None>(s.report(s.timeOf(END) + 400.0, END, SyncState.FINISHED))
    }

    @Test
    fun `a run that begins less than 2 s before the end says so - when nothing the speaker reported began it`() {
        val s = Speaker(seed = 16)
        val told = s.timeOf(END) + 200.0
        val from = told - 1_500.0
        s.play(from, told, END)
        assertEquals("the speaker's reports ran unbroken for 1500 ms only: they began there", none(s.end(told)))
    }

    // Leg F′ (DEB-9881): 13 locked plays said `no lock`. Whatever a locked play ends in, it is not those words.
    @Test
    fun `a play that was locked never says no lock`() {
        val ends = listOf<(Speaker, Double) -> EndGapReader.End?>(
            { s, told -> s.end(told) },
            { s, told -> s.report(told, 0.0, SyncState.FINISHED) },
            { s, told -> s.end(told, finishedAfter = 900.0) },
            { s, told -> s.report(told, END, SyncState.PAUSED); s.report(told + 10.0, END, SyncState.PAUSED); s.report(told + 30.0, 0.0, SyncState.FINISHED) },
            { s, told -> s.report(told, END, SyncState.BUFFERING); s.end(told + 20.0) },
            { s, told -> s.report(told - 20.0, END, SyncState.SEEKED); s.end(told) },
            { s, told -> s.end(told, pausedAt = 0.0) },
            { s, told -> s.end(told, pausedAt = END + 5_000.0) },
        )
        for ((i, end) in ends.withIndex()) for (ms in listOf(600.0, 1_500.0, 30_000.0)) for (seed in 1..10) {
            val s = Speaker(seed)
            val told = s.timeOf(END) + 200.0
            s.play(told - ms, told, END)
            (end(s, told) as? EndGapReader.End.None)?.let { assertFalse(NO_LOCK in it.why, "end $i after $ms ms, seed $seed: ${it.why}") }
        }
    }

    // ── the `SOUND: end reports` line's reports ──

    @Test
    fun `the end's reports are the last 8 up to and with FINISHED - each timed against FINISHED`() {
        val reports = EndReports()
        var seq = 0
        fun at(rx: Double, pos: Double, state: SyncState = SyncState.PLAYING) = reports.onPos(SyncMessage.Pos(seq++, pos / 1000.0, rx, state))
        for (i in 0 until 20) assertNull(at(1_000.0 + i * 200.0, 50_000.0 + i * 200.0))
        assertNull(at(4_931.0, 53_900.0, SyncState.PAUSED))
        val got = at(4_962.0, 0.0, SyncState.FINISHED)!!
        assertEquals(8, got.size)
        assertEquals(listOf(SyncState.PLAYING, SyncState.PAUSED, SyncState.FINISHED), got.takeLast(3).map { it.state })
        assertEquals(listOf(-162.0, -31.0, 0.0), got.takeLast(3).map { it.atMs })
        assertEquals(listOf(53_800.0, 53_900.0, 0.0), got.takeLast(3).map { it.posMs })
        assertEquals(-1_162.0, got.first().atMs, 1e-9)
        // A new stream begins with none of the last one's.
        reports.reset()
        assertEquals(listOf(EndReports.Report(SyncState.FINISHED, 0.0, 0.0)), at(9_000.0, 0.0, SyncState.FINISHED))
    }

    @Test
    fun `fewer than 8 reports are all of them`() {
        val reports = EndReports()
        assertNull(reports.onPos(SyncMessage.Pos(0, 1.0, 100.0, SyncState.PLAYING)))
        assertEquals(
            listOf(EndReports.Report(SyncState.PLAYING, 1_000.0, -50.0), EndReports.Report(SyncState.FINISHED, 0.0, 0.0)),
            reports.onPos(SyncMessage.Pos(1, 0.0, 150.0, SyncState.FINISHED)),
        )
    }
}
