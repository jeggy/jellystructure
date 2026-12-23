package dev.jellystructure.ravilo.ui.seams

import kotlin.math.roundToInt

/**
 * DEB-8494 (FR-16, amendments 2026-12-21 and 2026-12-22) — the two tables behind the automatic delay of a film's sound on a Cast speaker.
 *
 * **R**, per speaker model (the record's TXT `md`): how long after its reported position the sound leaves the speaker. It is measured, never
 * assumed: a model with no entry has no R, and its automatic delay is 0. An entry is leg F′'s median end gap by the amendment's rule:
 * 100 ms or more and usable → the median + 31 ms (the constant for a line that says `held is the stream's end from the end's pause`);
 * 30 ms or less and usable → 0; anything else → no entry, and the numbers go to a row for the spec's owner.
 *
 * **P**, per TV model (`Build.MODEL`): how long the TV's own picture processing holds a frame, outside Game mode. Seeded from a model's
 * published picture-latency measurements; a model with no entry takes [DEFAULT_P_MS].
 */
internal object SpeakerSoundDelay {
    /** FR-16 — the aim: 20 ms late on purpose (viewers notice early sound from about 45 ms and late sound from about 125 ms). */
    const val BIAS_MS = 20
    /** FR-16 — P for a TV with no entry. */
    const val DEFAULT_P_MS = 70

    /**
     * R by speaker model, ms. `Nest Wifi point`: 10 end gaps on the Gæsteværelse speaker (DEB-9937, build 1.83-165-g1cbabbfc7), all `held is the
     * stream's end from the end's pause`, median 245.5 ms, the furthest 4.4 ms from it → 245.5 + 31 = 276.5, kept as 277.
     */
    val speakerR: Map<String, Int> = mapOf(
        "Nest Wifi point" to 277,
    )

    /**
     * P by TV model, ms. Empty: no model has a published picture-latency figure outside Game mode that was found and checked, so every TV is on
     * [DEFAULT_P_MS] until one is. A model goes in under its [tvKey].
     */
    val tvP: Map<String, Int> = emptyMap()

    /** A model name as the tables key it: case and the separators a platform puts between words (`BRAVIA_4K_VH21`, `BRAVIA 4K VH21`) do not matter. */
    fun tvKey(model: String): String = model.trim().replace('_', ' ').replace(Regex("\\s+"), " ").lowercase()

    private fun speakerKey(model: String): String = model.trim().replace(Regex("\\s+"), " ").lowercase()

    /** R of [speakerModel], or null when it is not known. */
    fun rFor(speakerModel: String?, table: Map<String, Int> = speakerR): Int? {
        val k = speakerKey(speakerModel ?: return null)
        return table.entries.firstOrNull { speakerKey(it.key) == k }?.value
    }

    /** P of [tvModel] and where it came from (`table` or `default`). */
    fun pFor(tvModel: String?, table: Map<String, Int> = tvP): Pair<Int, String> {
        val k = tvKey(tvModel ?: return DEFAULT_P_MS to "default")
        val hit = table.entries.firstOrNull { tvKey(it.key) == k }?.value
        return if (hit != null) hit to "table" else DEFAULT_P_MS to "default"
    }

    /**
     * What the automatic delay is and what it was made of. [ms] is FR-16's value alone, 0 whenever [rMs] is null; [correctionMs] is what viewers' settled
     * fine-tunes have taught for this pair of models (FR-17, 0 when none is served) and goes on top of it, as the viewer's own [fineTuneMs] does.
     */
    data class Auto(val ms: Int, val rMs: Int?, val pMs: Int, val pFrom: String, val fineTuneMs: Int, val correctionMs: Int = 0) {
        /** FR-18's start line. The correction is named only when there is one, so a start with none reads as it did. */
        fun line(): String {
            val c = if (correctionMs != 0) ", correction $correctionMs" else ""
            return if (rMs == null) "SOUND: delay auto 0 ms (R unknown$c)"
            else "SOUND: delay auto $ms ms (R $rMs ms from table, P $pMs ms from $pFrom, bias $BIAS_MS, fine-tune $fineTuneMs$c)"
        }
    }

    /**
     * FR-16 — `R − P − 20 ms`, for a speaker whose R is known; 0 for any other. A group is its own R entry (leg D, DEB-8502): until
     * there is one, [group] puts its automatic delay at 0 and takes no correction (a vote is for one speaker model, never a group's). The viewer's Audio delay
     * ([fineTuneMs], FR-9) is not in [Auto.ms]: the engine adds it on top. DEB-9814 (FR-17) — nor is [correctionMs], which the server served with the sound.
     */
    fun auto(
        speakerModel: String?,
        tvModel: String?,
        fineTuneMs: Int,
        group: Boolean = false,
        speakers: Map<String, Int> = speakerR,
        tvs: Map<String, Int> = tvP,
        correctionMs: Int = 0,
    ): Auto {
        val (p, from) = pFor(tvModel, tvs)
        val r = if (group) null else rFor(speakerModel, speakers)
        return Auto(if (r == null) 0 else r - p - BIAS_MS, r, p, from, fineTuneMs, if (group) 0 else correctionMs)
    }

    /** The delay the picture's clock is moved by: the automatic delay and FR-17's correction, with the viewer's Audio delay added on top. */
    fun applied(auto: Auto): Int = auto.ms + auto.correctionMs + auto.fineTuneMs

    /** FR-17 — a correction as the server serves it: absent is none, and whatever is served stays inside the ±150 ms the server clamps to. */
    fun correctionFrom(served: Int?): Int = (served ?: 0).coerceIn(-MAX_CORRECTION_MS, MAX_CORRECTION_MS)

    /** FR-17 — the clamp of the correction. */
    const val MAX_CORRECTION_MS = 150

    /** FR-16's median rule, for whoever fills the table from leg F′: the entry for [gapsMs], or null (no entry). */
    fun rFromGaps(gapsMs: List<Double>): Int? {
        if (gapsMs.isEmpty()) return null
        val s = gapsMs.sorted()
        val median = if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        val usable = s.size >= 10 && gapsMs.all { kotlin.math.abs(it - median) <= 15.0 }
        return when {
            !usable -> null
            median >= 100.0 -> (median + 31.0).roundToInt()
            median <= 30.0 -> 0
            else -> null
        }
    }
}
