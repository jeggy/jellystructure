package dev.jellystructure.shared.tv

import kotlin.math.abs

/**
 * DEB-8494 (FR-19) — a speaker's queue, read where a stream ends. The speaker's reported position is what it has handed to its
 * mixer, and it tells the end only once the mixer's queue has run empty: so, on the speaker's own clock, the time the end is told
 * less the time the reports' line reached the stream's end is that queue.
 *
 * Fed every `pos` report of a run. Both times of a report are the receiver's (`rx` and the position), so the TV's clock and the
 * offset between the two are not in the reading at all.
 *
 * The line is FR-15's — the mean of the newest [CastSyncClock.FIT_WINDOW] reports, carried at the clock's rate — but kept here, of
 * the reports that *moved* only: [CastSyncClock] takes a report that stands still for a jump and drops its fit, and the end of a
 * stream is exactly where the reports stand still.
 *
 * Pure: no clock, no I/O. Not thread-safe; the engine guards it as it guards the clock.
 */
class EndGapReader {
    /** What a FINISHED report came to. */
    sealed interface End {
        /**
         * The stream played to its end and the queue was read. Times are the receiver's clock, ms; positions are ms into the stream.
         * [gapMs] is [endToldMs] − [positionAtEndMs], the time the line reached [heldMs].
         *
         * [heldMs] is the stream's own end, as the FINISHED report says it ([toStreamEnd]), whenever that is a place the stream can
         * have ended at: every stream has one, and it is the sample that leaves the queue when the end is told. Reports come 200 ms
         * apart and a queue is about that long, so the place the *reports* stood still at ([reportsHeldMs], seen in [heldReports] of
         * them) is seen in most plays and not in all, and is what the reading falls back on.
         */
        data class Gap(
            val gapMs: Double,
            val endToldMs: Double,
            val positionAtEndMs: Double,
            val heldMs: Double,
            val toStreamEnd: Boolean,
            val heldReports: Int,
            val reportsHeldMs: Double?,
            val finishedAtMs: Double,
        ) : End

        /** The stream ended and there is nothing to read; [why] is for the log. */
        data class None(val why: String) : End
    }

    private val rxs = ArrayDeque<Double>()
    private val poss = ArrayDeque<Double>()
    /** The receiver time of the first report of this unbroken run of moving reports. */
    private var runFromRx = 0.0
    /** FR-15's rate and lock as they were at the newest moving report: a report that stands still is no word on either. */
    private var rate = 1.0
    private var locked = false
    private var lastRx = 0.0
    private var lastPos = 0.0
    /** The newest report that moved. */
    private var movedPos = 0.0
    /** The reports standing behind the line since the newest one that moved, and where the first of them stood. */
    private var held = 0
    private var heldPos = 0.0

    /** A seek, a pause, a new stream: what was read so far says nothing about the reports to come. */
    fun reset() { rxs.clear(); poss.clear(); held = 0; locked = false; rate = 1.0 }

    /**
     * One report. [rate] and [locked] are the clock's as they stand with this report taken. Null for every report but a FINISHED one.
     */
    fun onPos(m: SyncMessage.Pos, rate: Double, locked: Boolean): End? = when (m.state) {
        SyncState.PLAYING -> { playing(m.rx, m.pos * 1000.0, rate, locked); null }
        SyncState.FINISHED -> finished(m.rx, m.pos * 1000.0).also { reset() }
        // A pause, a stall, a seek: the run is broken, and the next reports begin a new one.
        else -> { reset(); null }
    }

    private fun playing(rx: Double, pos: Double, rate: Double, locked: Boolean) {
        val step = pos - lastPos
        val dt = rx - lastRx
        val any = rxs.isNotEmpty()
        lastRx = rx; lastPos = pos
        if (held > 0) {
            when {
                abs(pos - heldPos) <= SAME_MS -> held++
                // One report behind the line and the next one on it again: a late report, not a stop.
                held == 1 && abs(pos - lineAt(rx)) <= BEHIND_MS -> { held = 0; add(rx, pos, rate, locked) }
                // It moves as the clock does again: that was a stall the speaker did not name, and a new run begins here.
                dt >= MIN_STEP_MS && step >= dt / 2 -> { reset(); add(rx, pos, rate, locked) }
                // A small step further inside the stop (the element settling on its duration): the place it first stood at stays.
                else -> held++
            }
            return
        }
        if (rxs.size < CastSyncClock.MIN_POS) {
            // Too few to say where the line is: a report belongs to the run when it moved as the receiver's clock did.
            if (any && abs(step - dt) > CastSyncClock.JUMP_MS) reset()
            add(rx, pos, rate, locked)
            return
        }
        val off = pos - lineAt(rx)
        when {
            // Ahead of the line, or back behind the last report: the speaker jumped (a seek it made), and a new run begins here.
            off > CastSyncClock.JUMP_MS || pos < movedPos - BEHIND_MS -> { reset(); add(rx, pos, rate, locked) }
            // Behind the line and not behind the last report: the position has stopped. Not added to the line.
            off < -BEHIND_MS -> { held = 1; heldPos = pos }
            else -> add(rx, pos, rate, locked)
        }
    }

    private fun add(rx: Double, pos: Double, rate: Double, locked: Boolean) {
        if (rxs.isEmpty()) runFromRx = rx
        rxs.addLast(rx); poss.addLast(pos)
        while (rxs.size > CastSyncClock.FIT_WINDOW) { rxs.removeFirst(); poss.removeFirst() }
        movedPos = pos
        this.rate = rate; this.locked = locked
    }

    /** The line's position at receiver time [rx]. */
    private fun lineAt(rx: Double): Double = poss.average() + rate * (rx - rxs.average())

    /** The receiver time at which the line is at [pos]. */
    private fun lineReaches(pos: Double): Double = rxs.average() + (pos - poss.average()) / rate

    private fun finished(told: Double, at: Double): End {
        if (!locked || rxs.size < CastSyncClock.MIN_POS) return End.None("no lock at the stream's end")
        val played = told - runFromRx
        if (played < PLAYED_MS) return End.None("the speaker's reports ran unbroken for ${played.toLong()} ms only (a seek, a pause or a stall in the last ${PLAYED_MS.toLong()} ms)")
        // FINISHED's own position is the stream's end when it is at or past where the reports got to, and not ahead of the line.
        val reached = if (held > 0) heldPos - SAME_MS else movedPos - BEHIND_MS
        val isEnd = at >= reached && at <= lineAt(told) + CastSyncClock.JUMP_MS
        val reportsHeld = heldPos.takeIf { held > 0 }
        val to = if (isEnd) at else reportsHeld ?: return End.None("no report stood still before FINISHED, and FINISHED's position ($at ms) is not where the reports ended")
        val t = lineReaches(to)
        return End.Gap(told - t, told, t, to, isEnd, held, reportsHeld, at)
    }

    companion object {
        /** A report this far behind the line is the position standing still. A report's own noise is ±10 ms. */
        const val BEHIND_MS = 20.0
        /** Two reports this close are the same place. */
        const val SAME_MS = 1.0
        /** A step between two reports this far apart or more can be told from play: half the clock's speed or more is play. */
        const val MIN_STEP_MS = 50.0
        /** FR-19 — the run of reports must have begun this long before the end was told: no seek in the stream's last 2 s. */
        const val PLAYED_MS = 2_000.0
    }
}
