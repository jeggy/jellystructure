package dev.jellystructure.tv

import dev.jellystructure.shared.tv.CardPlayState

/**
 * DEB-11899 (a-title-shows-its-extras FR-10, amended 2027-01-01) — what this server knows about an extra's play state
 * that Jellyfin does not say yet.
 *
 * Jellyfin marks an extra *played* the moment its play starts (an extra keeps no resume point from progress reports), and
 * only our stop's user-data write (phase 310) turns that into the place the viewer stopped at, about a second after the
 * stop. A title page read in that window painted the card *Watched* with no bar, and the bar appeared only on the next
 * visit.
 *
 * A hold is set when the extra's play starts (the state the viewer had), moved at the stop (what the stop writes), and
 * released once that write has landed. While it stands, the extra's `progress` and `played` on the title's detail are the
 * hold's. It is the server's own decision, as [StartOverHolds] is; it expires after [TTL_MS] without an update so a lost
 * stop cannot pin a state.
 */
object ExtraHolds {
    data class Hold(val played: Boolean, val positionMs: Long, val durationMs: Long, val touchedAtMs: Long)

    internal const val TTL_MS = 10L * 60_000L

    // userId → extra id → hold. Replaced whole on every write (the same immutable-map pattern as StartOverHolds).
    private var holds: Map<String, Map<String, Hold>> = emptyMap()

    fun hold(userId: String, extraId: String, played: Boolean, positionMs: Long, durationMs: Long, nowMs: Long = clockMs()) {
        val h = Hold(played, if (played) 0L else positionMs.coerceAtLeast(0L), durationMs, nowMs)
        holds = holds + (userId to (holds[userId].orEmpty() + (extraId to h)))
    }

    fun get(userId: String, extraId: String, nowMs: Long = clockMs()): Hold? =
        holds[userId]?.get(extraId)?.takeIf { nowMs - it.touchedAtMs < TTL_MS }

    fun release(userId: String, extraId: String) {
        val mine = holds[userId] ?: return
        if (extraId !in mine) return
        val rest = mine - extraId
        holds = if (rest.isEmpty()) holds - userId else holds + (userId to rest)
    }

    /** [states] with each held extra of [ids] laid over: a held id that Jellyfin has no state for is answered too. */
    fun overlay(userId: String, states: Map<String, CardPlayState>, ids: Collection<String>, nowMs: Long = clockMs()): Map<String, CardPlayState> {
        var out = states
        for (id in ids) {
            val h = get(userId, id, nowMs) ?: continue
            val pct = if (!h.played && h.durationMs > 0) (h.positionMs.toFloat() / h.durationMs).coerceIn(0f, 1f) else 0f
            out = out + (id to (states[id] ?: CardPlayState()).copy(played = h.played, resumeMs = h.positionMs, playedPct = pct))
        }
        return out
    }

    internal fun clearForTest() { holds = emptyMap() }

    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    internal fun clockMs(): Long = platform.posix.time(null) * 1000L
}
