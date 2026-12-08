package dev.jellystructure.ravilo.ui.music

import kotlin.time.TimeSource

/**
 * DEB-8055 (FR-R372-2) — a move onto a speaker from this app's own playing: the new place plays, and the server then stops the old
 * place, which is this phone. That Stop is for the phone's engine. [MusicRemotePlayer] reads a Stop as *Stop casting* once the link is up,
 * and the link is exactly what the move just made, so the speaker was released a second after it connected and the song came back paused
 * on the phone. The mover arms this when it sends its LOAD; the first Stop within [WINDOW_MS] is that follow-up and reaches the engine only.
 */
class OwnMoveStop(private val nowMs: () -> Long = { Clock.elapsedMs() }) {
    private var armedAt: Long? = null

    fun arm() { armedAt = nowMs() }

    /** True once for the Stop that follows an armed move; false for every other Stop. */
    fun absorbs(): Boolean {
        val at = armedAt ?: return false
        armedAt = null
        return nowMs() - at <= WINDOW_MS
    }

    private object Clock {
        private val origin = TimeSource.Monotonic.markNow()
        fun elapsedMs(): Long = origin.elapsedNow().inWholeMilliseconds
    }

    companion object {
        const val WINDOW_MS = 30_000L
        /** The one this app's move path and its remote's Stop share. */
        val current = OwnMoveStop()
    }
}
