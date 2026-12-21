package dev.jellystructure.shared.tv

import kotlin.math.abs

/**
 * DEB-8494 (FR-18) — the TV's own check of its sync, for the stretch between two `SOUND: sync` lines. Pure, like
 * [CastSyncClock]: the caller stamps every call with its own clock, and guards the calls (the frames come from the player's
 * thread, the reports from the link's).
 *
 * - **Error**: for each frame the player released while the speaker's clock had a lock, how late the frame is shown against
 *   that clock; + is a late picture. A frame can only be shown on a refresh of the display, so the error spreads over one
 *   refresh period however good the clock is.
 * - **Hindsight**: the clock's estimate at each of those frames, against a line through all of the stretch's reports of the
 *   same unbroken run ([CastSyncClock.run]) — what the estimate would have been had the later reports been known; + is an
 *   estimate that ran ahead. The line's rate is found as the clock's is (pulled toward 1.0 by [CastSyncClock.RATE_PRIOR],
 *   clamped to ±[CastSyncClock.MAX_PPM]). A run with fewer than [MIN_REPORTS] reports in the stretch is not judged.
 * - **Unlocked**: the frames released with no lock. The player shows one still frame at a start and after a seek.
 */
class SyncSelfCheck(frameCap: Int = FRAME_CAP, reportCap: Int = REPORT_CAP) {
    /**
     * [frames] were released under a lock and [unlocked] without one. Of the error and the hindsight, `P50` is the signed
     * median, `P95` and `Max` are of the size. [judged] is how many frames the hindsight is of; the first [FRAME_CAP] frames
     * of a stretch are the ones measured.
     */
    class Summary(
        val frames: Int,
        val unlocked: Int,
        val errorP50: Double,
        val errorP95: Double,
        val errorMax: Double,
        val judged: Int,
        val hindsightP50: Double,
        val hindsightP95: Double,
        val hindsightMax: Double,
    )

    private val fRun = IntArray(frameCap)
    private val fTv = DoubleArray(frameCap)
    private val fUsed = DoubleArray(frameCap)
    private val fErr = DoubleArray(frameCap)
    private var stored = 0
    private var frames = 0
    private var unlocked = 0

    private val rRun = IntArray(reportCap)
    private val rTv = DoubleArray(reportCap)
    private val rPos = DoubleArray(reportCap)
    private var reports = 0

    /** A `pos` report the clock took into [run]: the speaker was at [posMs] at [tvMs] on the TV's clock. */
    fun report(run: Int, tvMs: Double, posMs: Double) {
        if (reports == rRun.size) return
        rRun[reports] = run; rTv[reports] = tvMs; rPos[reports] = posMs
        reports++
    }

    /** A frame shown at [tvMs], when the clock (in [run]) put the speaker at [usedMs]; the frame is [errorMs] late against it. */
    fun frame(run: Int, tvMs: Double, usedMs: Double, errorMs: Double) {
        frames++
        if (stored == fRun.size) return
        fRun[stored] = run; fTv[stored] = tvMs; fUsed[stored] = usedMs; fErr[stored] = errorMs
        stored++
    }

    /** A frame released while the clock had no lock. */
    fun unlockedFrame() { unlocked++ }

    /** Nothing was released since the last [take]. */
    val isEmpty: Boolean get() = frames == 0 && unlocked == 0

    /**
     * The stretch since the last call, which ends here. The reports of [keepRun] stay for the next one: a lock's own reports
     * come before its first frame.
     */
    fun take(keepRun: Int = NO_RUN): Summary {
        val hindsight = DoubleArray(stored)
        var judged = 0
        var i = 0
        while (i < stored) {   // frames come in the order of their runs
            val run = fRun[i]
            var j = i
            while (j < stored && fRun[j] == run) j++
            if (fitRun(run)) for (k in i until j) hindsight[judged++] = fUsed[k] - (lineA + lineB * (fTv[k] - lineT))
            i = j
        }
        val error = fErr.copyOf(stored)
        val judgedOnly = hindsight.copyOf(judged)
        val s = Summary(frames, unlocked, median(error), sizeAt(error, 0.95), sizeAt(error, 1.0), judged, median(judgedOnly), sizeAt(judgedOnly, 0.95), sizeAt(judgedOnly, 1.0))
        stored = 0; frames = 0; unlocked = 0
        var kept = 0
        for (r in 0 until reports) if (rRun[r] == keepRun) { rRun[kept] = rRun[r]; rTv[kept] = rTv[r]; rPos[kept] = rPos[r]; kept++ }
        reports = kept
        return s
    }

    private var lineA = 0.0
    private var lineB = 1.0
    private var lineT = 0.0

    /** The line through [run]'s reports, into `lineA`/`lineB`/`lineT`; false when there are too few to judge by. */
    private fun fitRun(run: Int): Boolean {
        var n = 0; var mt = 0.0; var mp = 0.0
        for (r in 0 until reports) if (rRun[r] == run) { n++; mt += rTv[r]; mp += rPos[r] }
        if (n < MIN_REPORTS) return false
        mt /= n; mp /= n
        var sxx = 0.0; var excess = 0.0
        for (r in 0 until reports) if (rRun[r] == run) { val dt = rTv[r] - mt; sxx += dt * dt; excess += dt * ((rPos[r] - mp) - dt) }
        lineT = mt; lineA = mp
        lineB = 1.0 + (excess / (sxx + CastSyncClock.RATE_PRIOR)).coerceIn(-CastSyncClock.MAX_PPM * 1e-6, CastSyncClock.MAX_PPM * 1e-6)
        return true
    }

    private fun median(v: DoubleArray): Double {
        if (v.isEmpty()) return 0.0
        val s = v.sortedArray()
        return s[(s.size - 1) / 2]
    }

    /** The size (sign dropped) that [share] of the values are within. */
    private fun sizeAt(v: DoubleArray, share: Double): Double {
        if (v.isEmpty()) return 0.0
        val s = DoubleArray(v.size) { abs(v[it]) }.also { it.sort() }
        return s[((s.size - 1) * share).toInt()]
    }

    companion object {
        const val NO_RUN = -1
        /** Two minutes of a 60 Hz picture. */
        const val FRAME_CAP = 8_192
        /** Over three minutes of 200 ms reports. */
        const val REPORT_CAP = 1_024
        const val MIN_REPORTS = 5
    }
}
