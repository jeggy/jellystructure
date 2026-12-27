package dev.jellystructure.tv

import dev.jellystructure.shared.tv.SoundReport

/**
 * DEB-10906 (DEB-8494 FR-21) — what the server writes for a TV's report of a start of a film's sound on a Cast speaker: one `SOUND:` line per report, so
 * the next failed try is read from the prod log with no repro. The TV's own `SOUND:` lines stay on the TV; these are the ones that reach us.
 */
object SoundReports {
    /** The kinds a TV may report; anything else is not a report (a later build's word is refused, never guessed at). */
    val KINDS = setOf("unavailable", "dropped", "to_tv", "locked")

    private const val MAX_FIELD = 200

    /** One line, no line breaks and at most [MAX_FIELD] characters per field: a TV's text is data, never a way to write a second log line. */
    private fun clean(s: String?): String? = s?.replace(Regex("[\\r\\n\\t]+"), " ")?.trim()?.take(MAX_FIELD)?.ifBlank { null }

    /** The log line for [r] from device [deviceId]; null when [r] is not a report this server knows ([KINDS]). */
    fun line(deviceId: String, r: SoundReport): String? {
        if (r.kind !in KINDS) return null
        val model = clean(r.speakerModel)?.let { " [$it]" }.orEmpty()
        val speaker = clean(r.speaker) ?: "?"
        val steps = buildString {
            append("launch 0")
            r.loadMs?.let { append(", load $it") }
            r.pongMs?.let { append(", pong $it") }
            r.playingMs?.let { append(", playing $it") }
            r.lockMs?.let { append(", lock $it") }
        }
        val tail = "app ${clean(r.build) ?: "?"}, TV ${clean(r.tvModel) ?: "?"}, device $deviceId"
        if (r.kind == "locked") return "SOUND: locked on $speaker$model — $steps ms; $tail"
        val at = clean(r.step) ?: "?"
        val after = r.launchToStepMs?.let { " after $it ms" }.orEmpty()
        val detail = clean(r.detail)?.let { "; $it" }.orEmpty()
        return "SOUND: failed ${r.kind} on $speaker$model: ${clean(r.cause) ?: "?"} at $at$after ($steps ms), $tail$detail"
    }
}
