package dev.jellystructure.shared.tv

/**
 * DEB-11488 (FR-25, FR-26) — what the receiver does for a film's sound on a speaker when the server goes away: it buffers two minutes
 * ahead, retries for a minute before Shaka calls an error fatal, and on a fatal one reports a stall (never an end) and asks again.
 * These are the decisions; `Receiver` and `ReceiverSync` carry them out.
 */
object CastSoundRecovery {
    /** FR-25 — seconds of sound buffered ahead (Shaka's `streaming.bufferingGoal`): 192 kb/s stereo, under 3 MB. */
    const val BUFFERING_GOAL_SEC = 120

    /** FR-25 — seconds kept behind the place heard (`streaming.bufferBehind`). */
    const val BUFFER_BEHIND_SEC = 10

    /**
     * FR-25 — the request policy of a sound LOAD, for segments and for the playlist: 0.5, 1, 2, 4, 8, 16, 32 s between eight attempts
     * (63.5 s, no fuzz, so the minute is a floor and not an average), each request given up at 20 s.
     */
    val shakaRetryParameters = CastShakaRetryParameters(maxAttempts = 8, baseDelayMs = 500, backoffFactor = 2.0, fuzzFactor = 0.0, timeoutMs = 20_000)

    /** FR-25 — the time Shaka spends on retries between the first failure and calling it fatal, at the worst case its fuzz allows. */
    fun retryBudgetMs(p: CastShakaRetryParameters = shakaRetryParameters): Long {
        var delay = p.baseDelayMs.toDouble() * (1.0 - p.fuzzFactor)
        var sum = 0.0
        repeat(p.maxAttempts - 1) { sum += delay; delay *= p.backoffFactor }
        return sum.toLong()
    }

    /** FR-26 — the wait before the [attempt]th ask (1-based) for the sound again after a fatal error: 1 s, 2 s, then every 5 s. */
    fun askAgainDelayMs(attempt: Int): Long = when {
        attempt <= 1 -> 1_000L
        attempt == 2 -> 2_000L
        else -> 5_000L
    }

    /**
     * FR-26 — what CAF's `MEDIA_FINISHED` is on the sync channel for a sound for a TV. `ERROR` is a stall ([SyncState.BUFFERING]): the
     * TV holds the picture and the receiver asks again; [SyncState.FINISHED] is only the stream's own end or a stop; `INTERRUPTED`
     * (the finish of media a new LOAD took the player from) is nothing, as in [SyncState.ofCafFinished].
     */
    fun stateOfFinished(endedReason: String?): SyncState? = when (endedReason) {
        "INTERRUPTED" -> null
        "ERROR" -> SyncState.BUFFERING
        else -> SyncState.FINISHED
    }
}
