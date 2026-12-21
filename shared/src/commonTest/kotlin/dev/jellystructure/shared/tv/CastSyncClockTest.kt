package dev.jellystructure.shared.tv

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-8494 FR-5 — the clock estimate, on synthetic series with a known truth. */
class CastSyncClockTest {
    /** A speaker whose clock is [offset] ahead of the TV's and whose media runs at [rate] of it, started at media 0 at TV time [startTv]. */
    private class Sim(val offset: Double, val rate: Double = 1.0, val startTv: Double = 0.0, seed: Int = 1, val noise: Double = 4.0) {
        val rnd = Random(seed)
        private var seq = 0
        /** One-way delays 20 ms + U(0, noise): a round trip is 40 ms + up to 2 × noise, asymmetric by up to ±noise. */
        fun pong(clock: CastSyncClock, tvSend: Double) {
            val up = 20.0 + rnd.nextDouble() * noise
            val down = 20.0 + rnd.nextDouble() * noise
            val t2 = tvSend + up + offset
            val t3 = t2 + 0.3
            clock.onPong(SyncMessage.Pong(seq++, tvSend, t2, t3), tvSend + up + 0.3 + down)
        }
        fun mediaMs(tv: Double) = (tv - startTv) * rate
        fun pos(clock: CastSyncClock, tv: Double, state: SyncState = SyncState.PLAYING, jitter: Double = 0.0): Boolean {
            val ms = mediaMs(tv) + (rnd.nextDouble() - 0.5) * 2 * jitter
            return clock.onPos(SyncMessage.Pos(seq++, ms / 1000.0, tv + offset, state))
        }
    }

    @Test
    fun `the offset is recovered within 1 ms under plus or minus 4 ms of round-trip noise`() {
        for (seed in 1..20) {
            val sim = Sim(offset = 48_271.4, seed = seed)
            val clock = CastSyncClock()
            for (i in 0 until 60) sim.pong(clock, i * 200.0)
            val err = abs(clock.offsetMs!! - sim.offset)
            assertTrue(err < 1.0, "seed $seed: offset off by $err ms")
        }
    }

    @Test
    fun `a known 40 ppm drift is recovered from five minutes of reports`() {
        val sim = Sim(offset = 5_000.0, rate = 1.0 + 40e-6, seed = 3)
        val clock = CastSyncClock()
        for (i in 0 until 40) sim.pong(clock, i * 200.0)
        var tv = 8_000.0
        repeat(CastSyncClock.RATE_WINDOW) { sim.pos(clock, tv, jitter = 1.0); tv += 200.0 }
        assertEquals(40.0, clock.driftPpm, 3.0)
        // …and the position it reports is the truth at a TV time beyond the fit.
        val now = tv + 1_000.0
        sim.pong(clock, tv)
        assertTrue(abs(clock.positionMsAt(now - 0.0)!! - sim.mediaMs(now)) < 3.0)
    }

    /** Ten minutes of 200 ms reports with a ping a second, from a lock; [each] sees the ms since the run began and the error of the position. */
    private fun play(sim: Sim, clock: CastSyncClock, from: Double, ms: Double = 600_000.0, each: (Double, Double) -> Unit) {
        var tv = from
        while (tv - from <= ms) {
            if ((tv - from).toLong() % 1_000L == 0L) sim.pong(clock, tv - 50.0)
            sim.pos(clock, tv, jitter = 10.0)
            if (clock.isLocked(tv)) each(tv - from, clock.positionMsAt(tv + 100.0)!! - sim.mediaMs(tv + 100.0))
            tv += 200.0
        }
    }

    // FR-15 — DEB-8501's lock fitted 6,587 ppm from the 1.6 s of reports that followed a stall.
    @Test
    fun `a lock taken just after a stall has a rate of exactly 1 and holds it for 30 s of playing`() {
        for (seed in 1..10) {
            val sim = Sim(offset = -24_028_565.2, seed = seed)
            val clock = CastSyncClock()
            for (i in 0 until 10) sim.pong(clock, i * 200.0)
            assertFalse(sim.pos(clock, 2_000.0, SyncState.BUFFERING))
            // The speaker comes out of the stall 12 ms behind and catches up over its first half second, under ±10 ms of noise.
            var tv = 2_400.0
            var took = false
            val late = Sim(offset = sim.offset, startTv = 12.0, seed = seed + 100)
            repeat(3) { late.pos(clock, tv, jitter = 10.0); tv += 200.0 }
            while (!took) { took = sim.pos(clock, tv, jitter = 10.0); tv += 200.0 }
            assertEquals(1.0, clock.rate, "seed $seed: the rate at the lock")
            while (tv - 2_400.0 < CastSyncClock.STEADY_MS) {
                sim.pos(clock, tv, jitter = 10.0)
                assertEquals(1.0, clock.rate, "seed $seed: the rate ${tv - 2_400.0} ms into the run")
                tv += 200.0
            }
        }
    }

    // ±10 ms of noise is 5.8 ms a report: 30 s of them place the speaker to 0.5 ms, so ±2 ms is four of those and is met all but once in a thousand.
    @Test
    fun `under 10 ms of report noise the position is within 2 ms from 30 s of playing on for ten minutes`() {
        var readings = 0
        var beyond = 0
        for (seed in 1..10) {
            val sim = Sim(offset = 48_271.4, seed = seed)
            val clock = CastSyncClock()
            for (i in 0 until 10) sim.pong(clock, i * 200.0)
            var worstEarly = 0.0
            var worst = 0.0
            play(sim, clock, from = 2_000.0) { at, err ->
                if (at < CastSyncClock.STEADY_MS) worstEarly = maxOf(worstEarly, abs(err))
                else { worst = maxOf(worst, abs(err)); readings++; if (abs(err) >= 2.0) beyond++ }
            }
            // Before that the position is the mean of the few reports there are, so it is as good as they are and no better.
            assertTrue(worstEarly < 10.0, "seed $seed: $worstEarly ms off in the first 30 s")
            assertTrue(worst < 2.5, "seed $seed: $worst ms off after 30 s")
            assertTrue(abs(clock.driftPpm) < 5.0, "seed $seed: a steady speaker reads ${clock.driftPpm} ppm after ten minutes")
        }
        assertTrue(beyond * 1_000 <= readings, "$beyond of $readings readings were 2 ms off or more")
    }

    @Test
    fun `a real 50 ppm drift is followed after 30 s`() {
        for (seed in 1..10) {
            val sim = Sim(offset = 48_271.4, rate = 1.0 + 50e-6, seed = seed)
            val clock = CastSyncClock()
            for (i in 0 until 10) sim.pong(clock, i * 200.0)
            var worst = 0.0
            var at3min = Double.NaN
            play(sim, clock, from = 2_000.0) { at, err ->
                if (at < CastSyncClock.STEADY_MS) assertEquals(1.0, clock.rate, "seed $seed: the rate $at ms into the run")
                else worst = maxOf(worst, abs(err))
                if (at == 180_000.0) at3min = clock.driftPpm
            }
            assertEquals(50.0, at3min, 12.0, "seed $seed: the drift read after 3 min")
            assertEquals(50.0, clock.driftPpm, 5.0, "seed $seed: the drift read after ten minutes")
            assertTrue(worst < 2.5, "seed $seed: $worst ms off after 30 s")
        }
    }

    @Test
    fun `the rate never leaves plus or minus 200 ppm`() {
        val sim = Sim(offset = 100.0, rate = 1.0 + 900e-6)
        val clock = CastSyncClock()
        for (i in 0 until 10) sim.pong(clock, i * 200.0)
        var tv = 2_000.0
        repeat(600) { sim.pos(clock, tv); tv += 200.0 }
        assertEquals(CastSyncClock.MAX_PPM, clock.driftPpm, 1e-6)
    }

    @Test
    fun `there is no lock before PLAYING nor from a LOAD`() {
        val sim = Sim(offset = 100.0)
        val clock = CastSyncClock()
        for (i in 0 until 10) sim.pong(clock, i * 200.0)
        // plenty of pongs, a report that says BUFFERING: still nothing to lock to
        for (i in 0 until 20) assertFalse(sim.pos(clock, 2_000.0 + i * 200.0, SyncState.BUFFERING))
        assertFalse(clock.isLocked(6_000.0))
        assertNull(clock.positionMsAt(6_000.0))
        // the first PLAYING report is not a lock; the lock comes only after enough of them
        var tv = 6_000.0
        var took = -1
        for (i in 0 until 20) { if (sim.pos(clock, tv)) { took = i; break }; tv += 200.0 }
        assertEquals(CastSyncClock.MIN_POS - 1, took)
        assertTrue(clock.isLocked(tv))
    }

    @Test
    fun `no lock without pongs even after PLAYING reports`() {
        val sim = Sim(offset = 100.0)
        val clock = CastSyncClock()
        for (i in 0 until 30) assertFalse(sim.pos(clock, i * 200.0))
        assertFalse(clock.isLocked(6_000.0))
    }

    private fun lockedClock(sim: Sim): Pair<CastSyncClock, Double> {
        val clock = CastSyncClock()
        for (i in 0 until 10) sim.pong(clock, i * 200.0)
        var tv = 2_000.0
        repeat(20) { sim.pos(clock, tv); tv += 200.0 }
        assertTrue(clock.isLocked(tv))
        return clock to tv
    }

    @Test
    fun `a 30 s gap in the pings holds the lock and a longer one ends it`() {
        val sim = Sim(offset = 777.0)
        val (clock, tv) = lockedClock(sim)
        val lastPong = 9 * 200.0 + 50.0
        assertTrue(clock.isLocked(lastPong + 29_000.0))
        val held = clock.positionMsAt(lastPong + 29_000.0)
        assertNotNull(held)
        assertTrue(abs(held - sim.mediaMs(lastPong + 29_000.0)) < 3.0)
        assertFalse(clock.isLocked(lastPong + 31_000.0))
        assertNull(clock.positionMsAt(lastPong + 31_000.0))
        // a pong brings it back with no new samples needed
        sim.pong(clock, lastPong + 31_000.0)
        assertTrue(clock.isLocked(lastPong + 31_500.0))
        assertTrue(tv > 0)
    }

    @Test
    fun `a position jump re-locks`() {
        val sim = Sim(offset = 321.0)
        val (clock, tv0) = lockedClock(sim)
        var tv = tv0
        // the speaker seeks 60 s ahead while still reporting PLAYING
        val seeked = Sim(offset = 321.0, startTv = sim.startTv - 60_000.0, seed = 9)
        assertFalse(seeked.pos(clock, tv))
        assertFalse(clock.isLocked(tv))
        assertNull(clock.positionMsAt(tv))
        tv += 200.0
        var relocked = false
        repeat(CastSyncClock.MIN_POS + 2) { if (seeked.pos(clock, tv)) relocked = true; tv += 200.0 }
        assertTrue(relocked)
        assertTrue(abs(clock.positionMsAt(tv)!! - seeked.mediaMs(tv)) < 3.0)
    }

    @Test
    fun `a pause or a buffering drops the lock and the next PLAYING reports must earn it again`() {
        val sim = Sim(offset = 50.0)
        val (clock, tv0) = lockedClock(sim)
        assertFalse(sim.pos(clock, tv0, SyncState.PAUSED))
        assertFalse(clock.isLocked(tv0))
        var tv = tv0 + 5_000.0
        var n = 0
        while (!sim.pos(clock, tv)) { tv += 200.0; n++ }
        assertEquals(CastSyncClock.MIN_POS - 1, n)
    }

    @Test
    fun `relock keeps the clock offset but wants a fresh fit before the position is given again`() {
        val sim = Sim(offset = 50.0)
        val (clock, tv0) = lockedClock(sim)
        val offset = clock.offsetMs
        clock.relock()
        assertFalse(clock.isLocked(tv0))
        assertEquals(offset, clock.offsetMs)
        var tv = tv0 + 1_000.0
        var n = 0
        while (!sim.pos(clock, tv)) { tv += 200.0; n++ }
        assertEquals(CastSyncClock.MIN_POS - 1, n)
    }
}
