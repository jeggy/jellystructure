package dev.jellystructure.tv

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.log.Logger
import dev.jellystructure.shared.tv.SoundDelayVote
import kotlin.math.roundToInt
import kotlin.time.Clock

/**
 * DEB-9814 (DEB-8494 FR-17) — what viewers' settled Audio delay fine-tunes teach the default of a film's sound on a Cast speaker.
 *
 * A TV reports a vote once the viewer has watched 20 min on a speaker without changing the delay. The server keeps **one vote per TV device** for
 * each pair of models (TV model, speaker model); the newest replaces the earlier. Once [MIN_VOTES] or more TVs have voted, [correction] is their
 * median, clamped to ±[MAX_CORRECTION_MS], and the sound stream's answer carries it to the next start of any TV of that pair, which adds it to FR-16's
 * automatic delay.
 *
 * A vote's fine-tune is counted from FR-16's value alone (the correction the TV used is inside it), so the median is the whole distance from the table's
 * value and a correction that is already applied is not counted twice. A vote made against another automatic delay than the newest one (the table was
 * changed since) is not counted: it was measured from a value that no longer applies.
 */
class SoundDelayVotes(
    private val db: JellystructureDb,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val queries get() = db.soundDelayVoteQueries

    /** Keeps [vote] as [deviceId]'s for its pair of models. False when it is not a vote (no model, or out of range) or changes nothing. */
    fun record(deviceId: String, vote: SoundDelayVote): Boolean {
        val tv = modelKey(vote.tvModel).takeIf { it.isNotEmpty() && it.length <= MAX_MODEL_LEN } ?: return false
        val speaker = modelKey(vote.speakerModel).takeIf { it.isNotEmpty() && it.length <= MAX_MODEL_LEN } ?: return false
        if (deviceId.isEmpty() || vote.fineTuneMs !in -MAX_VOTE_MS..MAX_VOTE_MS || vote.autoMs !in -MAX_VOTE_MS..MAX_VOTE_MS) return false
        return runCatching {
            val old = queries.get(deviceId, tv, speaker).executeAsOneOrNull()
            // The TV re-sends an unchanged vote with its report (every 30 s): not a write.
            if (old != null && old.auto_ms == vote.autoMs.toLong() && old.fine_tune_ms == vote.fineTuneMs.toLong()) return@runCatching false
            queries.put(deviceId, tv, speaker, vote.autoMs.toLong(), vote.fineTuneMs.toLong(), clock())
            // The models and the numbers, never the device (DEB-9814 FR-17): what a QA leg reads to see a vote land.
            Logger.infoNow("SOUND: delay vote kept — $tv on $speaker, auto ${vote.autoMs} ms, fine-tune ${vote.fineTuneMs} ms (${if (old == null) "new" else "replaces ${old.fine_tune_ms} ms"}); correction now ${correction(tv, speaker) ?: "not served"}", "tv", inActivity = false)
            true
        }.onFailure { Logger.warnNow("sound delay vote not stored: ${it.message}", "tv") }.getOrDefault(false)
    }

    /** The correction in ms for a TV of [tvModel] starting its sound on a speaker of [speakerModel], or null while fewer than [MIN_VOTES] TVs have voted. */
    fun correction(tvModel: String?, speakerModel: String?): Int? {
        val tv = modelKey(tvModel ?: return null).takeIf { it.isNotEmpty() } ?: return null
        val speaker = modelKey(speakerModel ?: return null).takeIf { it.isNotEmpty() } ?: return null
        val rows = runCatching { queries.forModels(tv, speaker).executeAsList() }.getOrDefault(emptyList())
        return correctionOf(rows.map { Counted(it.auto_ms.toInt(), it.fine_tune_ms.toInt(), it.voted_at) })
    }

    /** One stored vote as the median reads it. */
    internal data class Counted(val autoMs: Int, val fineTuneMs: Int, val votedAt: Long)

    companion object {
        /** FR-17 — a correction is served once this many TVs have voted. */
        const val MIN_VOTES = 3
        /** FR-17 — the correction's clamp. */
        const val MAX_CORRECTION_MS = 150
        /** A vote beyond the panel's ±300 ms plus the correction it can hold is not a vote. */
        const val MAX_VOTE_MS = 450
        private const val MAX_MODEL_LEN = 80

        /** A model as the votes key it: case, outer space and `_` for a space (`BRAVIA_4K_VH21`) do not matter — as the TV's own tables key it. */
        fun modelKey(model: String): String = model.trim().replace('_', ' ').replace(Regex("\\s+"), " ").lowercase()

        /** The median of [values] (an even count takes the middle two's mean). */
        fun median(values: List<Int>): Int {
            val s = values.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else ((s[s.size / 2 - 1] + s[s.size / 2]) / 2.0).roundToInt()
        }

        /** FR-17's rule over one pair's votes (one per device): those made against the newest one's automatic delay, [MIN_VOTES] of them or null, their median clamped. */
        internal fun correctionOf(votes: List<Counted>): Int? {
            val newestAuto = votes.maxByOrNull { it.votedAt }?.autoMs ?: return null
            val counted = votes.filter { it.autoMs == newestAuto }
            if (counted.size < MIN_VOTES) return null
            return median(counted.map { it.fineTuneMs }).coerceIn(-MAX_CORRECTION_MS, MAX_CORRECTION_MS)
        }
    }
}
