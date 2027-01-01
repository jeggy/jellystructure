package dev.jellystructure.ravilo.screen

/** DEB-11946 — how long a position inside [END_OF_STREAM_MS] must not move before the app closes the play itself. */
internal const val END_HOLD_MS = 4_000L

/**
 * DEB-11946 (FR-32) — the end of a stream that AVPlay never announced. A play that is not paused, inside [END_OF_STREAM_MS] of
 * its duration and unchanged for [END_HOLD_MS] has ended: [due] answers true once, and again only after the position has
 * moved. The clock is the caller's, one reading every 500 ms.
 */
internal class EndHold {
    private var positionMs = -1L
    private var sinceMs = -1L
    private var fired = false

    fun due(nowMs: Long, positionMs: Long, durationMs: Long, playing: Boolean): Boolean {
        if (!playing || durationMs <= 0 || positionMs < durationMs - END_OF_STREAM_MS) { reset(); return false }
        if (positionMs != this.positionMs) { this.positionMs = positionMs; sinceMs = nowMs; fired = false; return false }
        if (fired || nowMs - sinceMs < END_HOLD_MS) return false
        fired = true
        return true
    }

    fun reset() { positionMs = -1L; sinceMs = -1L; fired = false }
}
