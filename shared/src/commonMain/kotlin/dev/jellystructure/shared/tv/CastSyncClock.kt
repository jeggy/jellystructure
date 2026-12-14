package dev.jellystructure.shared.tv

/**
 * DEB-8494 (FR-5) — the TV's estimate of a speaker's clock, from [CAST_SYNC_NAMESPACE]'s pings and `pos` reports. Pure: the
 * caller stamps every call with its own monotonic clock ([tvNowMs]), so nothing in here reads a clock.
 *
 * - **Offset** (receiver clock − TV clock): the lowest-round-trip pongs of a sliding window, averaged; a slow reply is the one
 *   that carries a one-way delay the midpoint cannot see.
 * - **Rate and drift**: a least-squares line of `pos` against TV time over the last [FIT_WINDOW] reports.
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
        samples.addLast(s)
        while (samples.size > FIT_WINDOW) samples.removeFirst()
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

    /** The speaker's rate against the TV's clock, media seconds per second (1.0 is none); NaN until a fit. */
    val rate: Double get() = if (samples.size >= 2) fitB else Double.NaN

    /** [rate] − 1, in parts per million. */
    val driftPpm: Double get() = (rate - 1.0) * 1e6

    fun isLocked(tvNowMs: Double): Boolean = locked && tvNowMs - lastPongAt <= HOLD_MS

    /** Where the speaker's sound is at [tvNowMs], ms into the media (uncalibrated: FR-9's delay is the caller's); null unless [isLocked]. */
    fun positionMsAt(tvNowMs: Double): Double? = if (isLocked(tvNowMs)) fitPositionAt(tvNowMs) else null

    /** A start, a seek or a play: the lock is taken again from fresh `pos` reports (FR-6); the clock offset from the pongs is kept. */
    fun relock() = drop()

    /** Forget everything: a new stream, a new speaker. */
    fun reset() { pongs.clear(); drop(); lastPongAt = Double.NEGATIVE_INFINITY }

    private fun drop() { samples.clear(); locked = false; fitB = 1.0 }

    private fun fitPositionAt(tv: Double): Double = fitA + fitB * (tv - fitT)

    /** Least squares of position against TV time, centred on the window's mean time for numeric stability. */
    private fun refit() {
        val n = samples.size
        if (n == 0) return
        val mt = samples.sumOf { it.tv } / n
        val mp = samples.sumOf { it.posMs } / n
        var sxx = 0.0; var sxy = 0.0
        for (s in samples) { val dt = s.tv - mt; sxx += dt * dt; sxy += dt * (s.posMs - mp) }
        // Fewer than a second of spread: a rate would be noise, so the line is the media's own speed through the mean.
        fitB = if (n >= 2 && sxx > 1e6) sxy / sxx else 1.0
        fitA = mp; fitT = mt
    }

    companion object {
        const val PONG_WINDOW = 40
        const val BEST_PONGS = 5
        const val FIT_WINDOW = 150     // 30 s of 200 ms reports
        const val MIN_POS = 8          // 1.6 s of PLAYING
        const val MIN_PONGS = 3
        const val JUMP_MS = 100.0
        const val HOLD_MS = 30_000.0
    }
}
