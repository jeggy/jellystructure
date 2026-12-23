package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.SoundDelayVote

/**
 * DEB-9814 (DEB-8494 FR-17) — when a viewer's Audio delay on a speaker has *settled*, and the vote it then is.
 *
 * A fine-tune counts once the viewer has watched [SETTLE_MS] with the sound on that speaker without changing it again. Only play counts: a paused film, a
 * film waiting on a stall, a sound that is back on the TV and a gap in the ticks (the app was suspended) add nothing. A change of the delay, of the speaker or of
 * the TV's model starts the count again, and so does the end of the sitting on that speaker ([tick] with no [Reading]).
 *
 * The vote is held for as long as it holds: [vote] is null before it settles and after the next change, and the host puts it on the session report, where the
 * server keeps the newest per device and pair of models.
 */
internal class SoundDelaySettle(private val settleMs: Long = SETTLE_MS) {
    /** What the host reads at a tick: the pair of models the delay is for, and FR-16's value and the viewer's whole distance from it (correction included). */
    data class Reading(val tvModel: String, val speakerModel: String, val autoMs: Int, val fineTuneMs: Int, val playing: Boolean)

    private var key: Triple<String, String, Int>? = null
    private var playedMs = 0L
    private var lastAtMs: Long? = null
    private var held: SoundDelayVote? = null

    /** The settled vote, or null. */
    val vote: SoundDelayVote? get() = held

    /** Play counted toward [settleMs] since the delay last changed. */
    val settledForMs: Long get() = playedMs

    /** One look at the sitting at [nowMs] (a monotonic clock): [reading] is null when the sound is not on one speaker (the TV's own, or a group). Returns [vote]. */
    fun tick(nowMs: Long, reading: Reading?): SoundDelayVote? {
        if (reading == null || reading.tvModel.isBlank() || reading.speakerModel.isBlank()) { reset(); return null }
        val k = Triple(reading.tvModel, reading.speakerModel, reading.fineTuneMs)
        if (k != key) { reset(); key = k }   // the delay moved, or it is another speaker: a new count
        val last = lastAtMs
        lastAtMs = nowMs
        // A gap longer than a few ticks is not play the viewer watched: the count carries on from the next tick, not from the one before the gap.
        if (last != null && reading.playing && nowMs - last in 0..MAX_STEP_MS) playedMs += nowMs - last
        if (held == null && playedMs >= settleMs) held = SoundDelayVote(reading.tvModel, reading.speakerModel, reading.autoMs, reading.fineTuneMs)
        return held
    }

    private fun reset() { key = null; playedMs = 0L; lastAtMs = null; held = null }

    companion object {
        /** FR-17 — 20 min of play on the speaker with no further change. */
        const val SETTLE_MS = 20L * 60_000L
        /** The longest step one tick adds: the host ticks every few seconds, so a longer one is a pause of the app. */
        const val MAX_STEP_MS = 15_000L
        /** How often the host looks. */
        const val TICK_MS = 5_000L
    }
}
