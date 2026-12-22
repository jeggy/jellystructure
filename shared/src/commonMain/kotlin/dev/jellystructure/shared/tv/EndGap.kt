package dev.jellystructure.shared.tv

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * DEB-8494 (FR-19) — a speaker's queue, read where a stream ends. The speaker's reported position is what it has handed to its
 * mixer, and it tells the end only once the mixer's queue has run empty: so, on the speaker's own clock, the time the end is told
 * less the time the reports' line reached the stream's end is that queue.
 *
 * A speaker tells a stream's own end in two reports (leg F′, DEB-9881): PAUSED while its element still stands at the end, and
 * FINISHED 17–56 ms later with the media unloaded and a position of 0. So the end is read at the PAUSED report — its `rx` is the
 * end told, its position the stream's end — and FINISHED only says that the pause was the end's.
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
         * [gapMs] is [endToldMs] − [positionAtEndMs], the time the line reached [heldMs]. [endToldMs] is the `rx` of the end's PAUSED
         * report, and FINISHED came [finishedAfterMs] after it.
         *
         * [heldMs] is the stream's own end, as the end's PAUSED report says it ([toStreamEnd]; [pausedAtMs] is what it said), whenever
         * that is a place the stream can have ended at: every stream has one, and it is the sample that leaves the queue when the end
         * is told. Reports come 200 ms apart and a queue is about that long, so the place the *reports* stood still at
         * ([reportsHeldMs], seen in [heldReports] of them) is seen in most plays and not in all, and is what the reading falls back on.
         */
        data class Gap(
            val gapMs: Double,
            val endToldMs: Double,
            val positionAtEndMs: Double,
            val heldMs: Double,
            val toStreamEnd: Boolean,
            val heldReports: Int,
            val reportsHeldMs: Double?,
            val pausedAtMs: Double,
            val finishedAfterMs: Double,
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
    /** A PAUSED report the run is kept through until the next report says which it was: the end's, or a pause. */
    private var pauseRx: Double? = null
    private var pausePos = 0.0
    /** What broke the run last, for a `no end gap` line, and the receiver time it did; null when nothing the speaker reported did. */
    private var brokeBy: String? = null
    private var brokeRx = 0.0
    /** The report before this one. */
    private var prevState: SyncState? = null
    private var prevRx = 0.0

    /** The TV's own seek, pause or play, a new stream: what was read so far says nothing about the reports to come. */
    fun reset() { clear(); pauseRx = null; brokeBy = null; prevState = null }

    private fun clear() { rxs.clear(); poss.clear(); held = 0; locked = false; rate = 1.0 }

    /** The speaker broke the run at [rx], by [what]: the next reports begin a new one. */
    private fun broke(what: String, rx: Double) { clear(); brokeBy = what; brokeRx = rx }

    /**
     * One report. [rate] and [locked] are the clock's as they stand with this report taken. Null for every report but a FINISHED one.
     */
    fun onPos(m: SyncMessage.Pos, rate: Double, locked: Boolean): End? {
        val paused = pauseRx
        val before = prevState
        val beforeRx = prevRx
        pauseRx = null; prevState = m.state; prevRx = m.rx
        if (m.state == SyncState.FINISHED) return finished(m.rx, paused, before, beforeRx).also { reset() }
        // The report after a PAUSED one is not FINISHED: that was a pause, and the run it was kept through is broken there.
        if (paused != null) broke("a pause", paused)
        when (m.state) {
            SyncState.PLAYING -> playing(m.rx, m.pos * 1000.0, rate, locked)
            // The end of a stream comes as PAUSED and then FINISHED: the run stands until the next report.
            SyncState.PAUSED -> { pauseRx = m.rx; pausePos = m.pos * 1000.0 }
            SyncState.BUFFERING -> broke("a stall", m.rx)
            else -> broke("a seek", m.rx)
        }
        return null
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
                dt >= MIN_STEP_MS && step >= dt / 2 -> { broke("a stall the speaker did not name", rx); add(rx, pos, rate, locked) }
                // A small step further inside the stop (the element settling on its duration): the place it first stood at stays.
                else -> held++
            }
            return
        }
        if (rxs.size < CastSyncClock.MIN_POS) {
            // Too few to say where the line is: a report belongs to the run when it moved as the receiver's clock did.
            if (any && abs(step - dt) > CastSyncClock.JUMP_MS) broke("a jump", rx)
            add(rx, pos, rate, locked)
            return
        }
        val off = pos - lineAt(rx)
        when {
            // Ahead of the line, or back behind the last report: the speaker jumped (a seek it made), and a new run begins here.
            off > CastSyncClock.JUMP_MS || pos < movedPos - BEHIND_MS -> { broke("a jump", rx); add(rx, pos, rate, locked) }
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

    /**
     * FINISHED at [fin]. [paused] is the `rx` of a PAUSED report that came just before it, and that report is where the end is read:
     * FINISHED's own position is 0 on a speaker (the media is unloaded by then) and is never read.
     */
    private fun finished(fin: Double, paused: Double?, before: SyncState?, beforeRx: Double): End {
        if (paused == null) {
            val last = before?.let { "the last report was $it, ${(fin - beforeRx).roundToLong()} ms before" } ?: "no report before it"
            return End.None("no pause before FINISHED, as a stop has it ($last)")
        }
        val later = fin - paused
        if (later > END_PAUSE_MS) return End.None("a pause ${later.roundToLong()} ms before FINISHED, more than ${END_PAUSE_MS.toLong()}: not the stream's end")
        val told = paused
        val at = pausePos
        val by = brokeBy?.let { "$it ${(fin - brokeRx).roundToLong()} ms before FINISHED" }
        if (rxs.isEmpty()) return End.None("no report moved after ${by ?: "the sound's start, or the TV's own seek or play"}")
        val played = told - runFromRx
        if (played < PLAYED_MS) return End.None("the speaker's reports ran unbroken for ${played.roundToLong()} ms only: ${by ?: "they began there"}")
        if (rxs.size < CastSyncClock.MIN_POS) return End.None("${rxs.size} reports only before the stream's end")
        if (!locked) return End.None("no lock at the stream's end")
        // The pause's own position is the stream's end when it is at or past where the reports got to, and not ahead of the line.
        val reached = if (held > 0) heldPos - SAME_MS else movedPos - BEHIND_MS
        val isEnd = at >= reached && at <= lineAt(told) + CastSyncClock.JUMP_MS
        val reportsHeld = heldPos.takeIf { held > 0 }
        val to = if (isEnd) at else reportsHeld ?: return End.None("no report stood still before the end's pause, and its position ($at ms) is not where the reports ended")
        val t = lineReaches(to)
        return End.Gap(told - t, told, t, to, isEnd, held, reportsHeld, at, later)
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
        /** A PAUSED report is the end's when FINISHED follows it within this. Measured on speakers: 17 to 56 ms. */
        const val END_PAUSE_MS = 500.0
    }
}

/**
 * DEB-8494 (FR-19) — the last [KEEP] `pos` reports of a stream, for the `SOUND: end reports` line: what a speaker did at an end is
 * read from the log of a leg nobody stood at. Fed every report the engine hears, whatever the reader made of it.
 *
 * Pure, and not thread-safe.
 */
class EndReports {
    /** One report: its position, ms into the stream, and its `rx` against the FINISHED report's, ms (0 for FINISHED itself). */
    data class Report(val state: SyncState, val posMs: Double, val atMs: Double)

    private val last = ArrayDeque<SyncMessage.Pos>()

    fun reset() = last.clear()

    /** One report. At a FINISHED one, the newest [KEEP] reports up to and with it, oldest first; null for any other. */
    fun onPos(m: SyncMessage.Pos): List<Report>? {
        last.addLast(m)
        while (last.size > KEEP) last.removeFirst()
        if (m.state != SyncState.FINISHED) return null
        return last.map { Report(it.state, it.pos * 1000.0, it.rx - m.rx) }
    }

    companion object {
        const val KEEP = 8
    }
}
