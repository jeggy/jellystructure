package dev.jellystructure.shared.tv

/**
 * DEB-8494 (FR-5) — the TV's estimate of a speaker's clock, from [CAST_SYNC_NAMESPACE]'s pings and `pos` reports. Pure: the
 * caller stamps every call with its own monotonic clock ([tvNowMs]), so nothing in here reads a clock.
 *
 * - **Offset** (receiver clock − TV clock): the lowest-round-trip pongs of a sliding window, averaged; a slow reply is the one
 *   that carries a one-way delay the midpoint cannot see.
 * - **Position**: the mean of the last [FIT_WINDOW] `pos` reports, every one of them, carried to now at the rate.
 * - **Rate** (FR-15): exactly 1.0 until [STEADY_MS] of unbroken PLAYING. After that, a least-squares slope of `pos` against TV
 *   time over up to [RATE_WINDOW] reports, clamped to ±[MAX_PPM]. A report from the first [SETTLE_MS] after PLAYING, the end of a
 *   stall or a seek is never in it: 1.6 s of reports just after a stall once fitted 6,587 ppm on a speaker that runs at 1 ppm.
 *   The slope is pulled toward 1.0 by [RATE_PRIOR], which weighs as much as the first minute of reports. Reports carry ±10 ms
 *   of noise, and 30 s of them alone give a slope that is ±54 ppm of noise; with the pull it is ±6 ppm then, and by 3 min the
 *   pull is under 5 % of a real drift.
 * - **Lock**: only after a `PLAYING` report and [MIN_POS] of them in a row (and [MIN_PONGS] pongs), never from the LOAD. Anything
 *   but PLAYING, and a report that jumps off the fit by more than [JUMP_MS], drops it and starts the count again.
 * - **A ping gap** keeps the last lock for [HOLD_MS]; after that [positionMsAt] is null (FR-7 applies).
 */
class CastSyncClock(
    private val minPos: Int = MIN_POS,
    private val minPongs: Int = MIN_PONGS,
) {
    private class Pong(val rtt: Double, val offset: Double, val at: Double)
    private class Sample(val tv: Double, val posMs: Double)

    private val pongs = ArrayDeque<Pong>()
    private val samples = ArrayDeque<Sample>()
    private var locked = false
    private var lastPongAt = Double.NEGATIVE_INFINITY
    private var fitA = 0.0   // position (ms) at [fitT]
    private var fitB = 1.0   // media ms per TV ms
    private var fitT = 0.0
    private var runStart = 0.0

    /** Counts every break in the reports (a pause, a stall, a seek, a jump): the reports of one number are one unbroken run. */
    var run = 0
        private set

    /** A pong that answered a ping stamped `t1` (TV clock) arrived at [tvRecvMs]. */
    fun onPong(pong: SyncMessage.Pong, tvRecvMs: Double) {
        val rtt = (tvRecvMs - pong.t1) - (pong.t3 - pong.t2)
        if (rtt < 0.0) return
        val offset = ((pong.t2 - pong.t1) + (pong.t3 - tvRecvMs)) / 2.0
        pongs.addLast(Pong(rtt, offset, tvRecvMs))
        while (pongs.size > PONG_WINDOW) pongs.removeFirst()
        lastPongAt = tvRecvMs
    }

    /** A `pos` report. Returns true when it took the lock. */
    fun onPos(pos: SyncMessage.Pos): Boolean {
        if (pos.state != SyncState.PLAYING) { drop(); return false }
        val off = offsetMs
        if (off == null) { drop(); return false }   // no clock yet: the report cannot be placed on the TV's time
        val s = Sample(pos.rx - off, pos.pos * 1000.0)
        if (samples.size >= 2 && kotlin.math.abs(fitPositionAt(s.tv) - s.posMs) > JUMP_MS) drop()
        if (samples.isEmpty()) runStart = s.tv
        samples.addLast(s)
        while (samples.size > RATE_WINDOW) samples.removeFirst()
        refit()
        val was = locked
        if (!locked && samples.size >= minPos && pongs.size >= minPongs) locked = true
        return locked && !was
    }

    /** The receiver's clock minus the TV's, ms; null before any pong. */
    val offsetMs: Double? get() {
        if (pongs.isEmpty()) return null
        val best = pongs.sortedBy { it.rtt }.take(BEST_PONGS)
        return best.sumOf { it.offset } / best.size
    }

    /** The lowest round trip in the window, ms; null before any pong. */
    val bestRttMs: Double? get() = pongs.minOfOrNull { it.rtt }

    /** The speaker's rate against the TV's clock, media seconds per second: exactly 1.0 until [STEADY_MS] of unbroken PLAYING. */
    val rate: Double get() = fitB

    /** [rate] − 1, in parts per million. */
    val driftPpm: Double get() = (rate - 1.0) * 1e6

    fun isLocked(tvNowMs: Double): Boolean = locked && tvNowMs - lastPongAt <= HOLD_MS

    /** Where the speaker's sound is at [tvNowMs], ms into the media (uncalibrated: FR-9's delay is the caller's); null unless [isLocked]. */
    fun positionMsAt(tvNowMs: Double): Double? = if (isLocked(tvNowMs)) fitPositionAt(tvNowMs) else null

    /** A start, a seek or a play: the lock is taken again from fresh `pos` reports (FR-6); the clock offset from the pongs is kept. */
    fun relock() = drop()

    /** Forget everything: a new stream, a new speaker. */
    fun reset() { pongs.clear(); drop(); lastPongAt = Double.NEGATIVE_INFINITY }

    private fun drop() { samples.clear(); locked = false; fitB = 1.0; run++ }

    private fun fitPositionAt(tv: Double): Double = fitA + fitB * (tv - fitT)

    private fun refit() {
        val n = samples.size
        if (n == 0) return
        fitB = steadyRate()
        // Every report counts for the position, the settling ones too: the mean of the newest ones, on a line of that rate.
        val from = maxOf(0, n - FIT_WINDOW)
        var mt = 0.0; var mp = 0.0
        for (i in from until n) { mt += samples[i].tv; mp += samples[i].posMs }
        fitT = mt / (n - from); fitA = mp / (n - from)
    }

    /** FR-15 — 1.0 until the run is [STEADY_MS] long, then the settled reports' slope, pulled toward 1.0 and clamped. */
    private fun steadyRate(): Double {
        if (samples.last().tv - runStart < STEADY_MS) return 1.0
        var n = 0; var mt = 0.0; var mp = 0.0
        for (s in samples) if (s.tv - runStart >= SETTLE_MS) { n++; mt += s.tv; mp += s.posMs }
        if (n < 2) return 1.0
        mt /= n; mp /= n
        var sxx = 0.0; var excess = 0.0   // excess: how far the reports ran ahead of a rate of 1.0, weighted like the slope
        for (s in samples) if (s.tv - runStart >= SETTLE_MS) { val dt = s.tv - mt; sxx += dt * dt; excess += dt * ((s.posMs - mp) - dt) }
        return 1.0 + (excess / (sxx + RATE_PRIOR)).coerceIn(-MAX_PPM * 1e-6, MAX_PPM * 1e-6)
    }

    companion object {
        const val PONG_WINDOW = 40
        const val BEST_PONGS = 5
        const val FIT_WINDOW = 150     // 30 s of 200 ms reports: the position
        const val RATE_WINDOW = 1_500  // 5 min of them: the rate
        const val STEADY_MS = 30_000.0
        const val SETTLE_MS = 500.0
        const val MAX_PPM = 200.0
        /** ms²: what the first minute of 200 ms reports adds to the slope's denominator. */
        const val RATE_PRIOR = 1e11
        const val MIN_POS = 8          // 1.6 s of PLAYING
        const val MIN_PONGS = 3
        const val JUMP_MS = 100.0
        const val HOLD_MS = 30_000.0
    }
}
