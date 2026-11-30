package dev.jellystructure.ravilo.ui.music

import kotlin.math.abs

/**
 * DEB-3400 (FR-1) — a song that stops moving. Fed one [Sample] per monitor tick; answers with how long the position has
 * stood still once it has stood still for [windowMs] while the viewer wants the song to play, and null otherwise.
 *
 * A position that moved [moveMs] or more starts the count again, and so does any tick that came more than [gapMs] after
 * the one before (the Mac asleep, the process suspended): only time the monitor actually ran counts, so waking the Mac
 * is never a freeze. [Sample.nowMs] is wall-clock time for that reason — a monotonic clock stops during sleep.
 *
 * DEB-5538 (FR-7) — until the position has first moved [moveMs] past where the song was loaded, the song has not started
 * and the count is [startWindowMs], not [windowMs]: a hi-res file on a thin line spends its first seconds loading. A
 * verdict reached in that state has [neverStarted] true.
 */
internal class FreezeWatch(
    private val windowMs: Long = 8_000L,
    private val startWindowMs: Long = 30_000L,
    private val moveMs: Long = 1_000L,
    private val gapMs: Long = 2_000L,
) {
    data class Sample(
        val nowMs: Long,
        val positionMs: Long,
        val wantsPlay: Boolean,
        val seeking: Boolean,
        val ended: Boolean,
        val failed: Boolean,
    )

    private var anchorAt = -1L
    private var anchorPos = 0L
    private var lastAt = -1L
    private var loadedPos = -1L
    private var started = false

    /** FR-7 — the position has moved [moveMs] past where this load began. */
    val hasStarted: Boolean get() = started

    /** True when the verdict [feed] last gave came before the song had moved [moveMs] past where it was loaded (FR-7). */
    var neverStarted = false
        private set

    /** Milliseconds the position has stood still (≥ [windowMs]) when this tick finds the song frozen; null when it is not. */
    fun feed(s: Sample): Long? {
        val gap = lastAt >= 0 && s.nowMs - lastAt > gapMs
        lastAt = s.nowMs
        if (loadedPos < 0) loadedPos = s.positionMs
        if (!started && abs(s.positionMs - loadedPos) >= moveMs) started = true
        if (!(s.wantsPlay && !s.seeking && !s.ended && !s.failed)) { anchorAt = -1L; return null }
        if (anchorAt < 0 || gap || abs(s.positionMs - anchorPos) >= moveMs) { anchorAt = s.nowMs; anchorPos = s.positionMs; return null }
        val still = s.nowMs - anchorAt
        if (still < (if (started) windowMs else startWindowMs)) return null
        neverStarted = !started
        anchorAt = -1L   // found: the verdict is the engine's, and the next count starts from nothing
        return still
    }

    fun reset() { anchorAt = -1L; lastAt = -1L; loadedPos = -1L; started = false; neverStarted = false }
}

/** What [StartReask.feed] tells the engine to do on one tick. */
internal enum class ReaskVerdict { NONE, ASK, NO_FIGURE }

/**
 * DEB-5531 / DEB-6454 (a-song-that-stops-moving-picks-itself-up.md, FR-9, FR-10, FR-11) — a song that has waited for data
 * [afterMs] in all, on this load, asks the server for the song once more, because the line figure its `waiting` report
 * carried may make the server answer with the lighter copy. Started or not: a song that plays a burst and then stalls is
 * a song that waits. Free of any player: the engine feeds one tick per monitor pass.
 *
 * Only time the monitor ran counts: the span between two ticks is added when the earlier tick was waiting and the later
 * one came no more than [gapMs] after it, so waking the Mac is never a wait. Waits add up across the load (2 s and 4 s
 * make 6 s). A song asks once: [newSong] (not a restart of ours) is the only thing that lets it ask again.
 */
internal class StartReask(
    private val afterMs: Long = 6_000L,
    private val gapMs: Long = 2_000L,
) {
    private var waitedMs = 0L
    private var lastAt = -1L
    private var lastWaiting = false
    private var asked = false
    private var noFigureLogged = false

    /** Milliseconds this load has waited, for the log line. */
    val waited: Long get() = waitedMs

    /** A song or part started from scratch (not by a restart of ours). */
    fun newSong() { asked = false; newLoad() }

    /** A load began (a start, a restart, the lighter copy): its wait counts from nothing. */
    fun newLoad() { waitedMs = 0L; lastAt = -1L; lastWaiting = false; noFigureLogged = false }

    /**
     * One tick. [waiting] is the player buffering while the viewer wants the song and it is not seeking; [applies] is a
     * song on a direct load (FR-10: never a book part, the lighter copy or a transcode); [figureSent] is an `observed`
     * figure the server has answered a report for (FR-12). [ReaskVerdict.ASK] once per song; [ReaskVerdict.NO_FIGURE] once
     * per load, at 6 s of waiting with no figure — the ask itself still comes later, if the figure does.
     */
    fun feed(nowMs: Long, waiting: Boolean, applies: Boolean, figureSent: Boolean): ReaskVerdict {
        val gap = lastAt >= 0 && nowMs - lastAt > gapMs
        if (lastAt >= 0 && !gap && lastWaiting) waitedMs += nowMs - lastAt
        lastAt = nowMs; lastWaiting = waiting
        if (asked || !applies || waitedMs < afterMs) return ReaskVerdict.NONE
        if (figureSent) { asked = true; return ReaskVerdict.ASK }
        if (noFigureLogged) return ReaskVerdict.NONE
        noFigureLogged = true
        return ReaskVerdict.NO_FIGURE
    }

    companion object {
        /** FR-9 — the server's answer is loaded only when it is a lighter copy than the direct load; the same direct copy is left alone. */
        fun loadsAnswer(currentDirect: Boolean, answerDirect: Boolean): Boolean = currentDirect && !answerDirect
    }
}

/**
 * DEB-6454 (FR-13) — a reload by the engine (FR-3's restart, FR-5's restart, FR-9's lighter copy) replaces a load without
 * sending a stop for it: Jellyfin counts a play at every start, and the server joins the live session. The stop is
 * [held] instead, and goes out only when nothing took the load's place — the new start failed, or the viewer moved to
 * another song first. A viewer's own Play, Previous and repeat-one, a skip and an end are not reloads and stop at once.
 */
internal class HeldStop {
    data class Stop(val id: String, val positionMs: Long, val bookId: String? = null, val part: Int = 0)

    private var held: Stop? = null

    /** A song closes: the stop to send now, or null when a reload holds it. */
    fun close(stop: Stop, reload: Boolean): Stop? {
        held = if (reload) stop else null
        return stop.takeIf { !reload }
    }

    /** Something closes while no song is open: a held stop has nobody to join, so it goes now. */
    fun flush(): Stop? = held.also { held = null }

    /** The reload's start succeeded for [id]: the held stop is dropped when it joined the same song, returned when it did not. */
    fun resolved(id: String): Stop? = held.also { held = null }?.takeIf { it.id != id }
}

/** What the engine does about a frozen song or a failure (FR-2 to FR-5). */
internal enum class FreezeVerdict(val label: String) {
    /** FR-2 — near its end: the song has ended, R322's next-song rule runs. */
    ENDED("ended"),
    /** FR-3 / FR-5 — load it again at the frozen position, without a word. */
    RESTART("restarted"),
    /** FR-4's lean — the restart did not help: the next song. */
    SKIP("skipped"),
    /** R322's failure sheet. */
    SHEET("sheet"),
}

/**
 * DEB-3400 (FR-2 to FR-5) — the rules for one song or book part, free of any player. A freeze point gets one restart; the
 * restart has failed when the song stops again before it has played [recoverMs] past that point (a position below it,
 * as a loading player reports, counts). A stop further on is a new freeze point with a restart of its own.
 */
internal class FreezeRecovery(
    private val nearEndMs: Long = 5_000L,
    private val recoverMs: Long = 30_000L,
) {
    private var restartedFrom: Long? = null

    /** A song or part started from scratch (not by a restart of ours). */
    fun newSong() { restartedFrom = null }

    /** The viewer moved the playhead: the old freeze point says nothing about the new place. */
    fun moved() { restartedFrom = null }

    /** DEB-5538 (FR-7) — [neverStarted] is a load that did not start: a reload at the same place only starts the download again, so there is no restart. */
    fun onFreeze(positionMs: Long, durationMs: Long, book: Boolean, neverStarted: Boolean = false): FreezeVerdict {
        if (durationMs > 0 && positionMs >= durationMs - nearEndMs) return FreezeVerdict.ENDED
        if (neverStarted) return if (book) FreezeVerdict.SHEET else FreezeVerdict.SKIP
        if (restartDone(positionMs)) return if (book) FreezeVerdict.SHEET else FreezeVerdict.SKIP   // skipping a part loses some of the book
        restartedFrom = positionMs
        return FreezeVerdict.RESTART
    }

    /** FR-5 — a player failure: a network one gets the same single restart, anything else goes straight to the sheet (R237). */
    fun onFailure(positionMs: Long, network: Boolean): FreezeVerdict {
        if (!network || restartDone(positionMs)) return FreezeVerdict.SHEET
        restartedFrom = positionMs
        return FreezeVerdict.RESTART
    }

    private fun restartDone(positionMs: Long): Boolean = restartedFrom?.let { positionMs < it + recoverMs } ?: false
}
