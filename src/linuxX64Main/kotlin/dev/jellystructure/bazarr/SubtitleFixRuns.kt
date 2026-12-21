package dev.jellystructure.bazarr

import dev.jellystructure.media.ActivityLog

/** DEB-6732 (FR-5) — what happened to one subtitle of a fix press: done, or not done with a reason from [FixWords]. */
class FixOutcome private constructor(val done: Boolean, val words: String) {
    companion object {
        fun done(words: String) = FixOutcome(true, words)
        fun notDone(words: String) = FixOutcome(false, words)
    }
}

/**
 * DEB-6732 (FR-5) — the closed list of words a press may answer with. A `false` path that is not one of these is a defect;
 * `BazarrSteeringTest` checks every path against [isListed]. [WAITING_FOR_OK] and [WAITING_FOR_TV] belong to the automatic loop and can
 * never be answered to a press (a press is alone and is not held back by a TV); they are here so no path returns a bare word.
 */
object FixWords {
    const val SYNCED = "synced"
    const val SYNCED_SPEED = "synced, fixing the speed"
    const val SHIFTED = "moved into place"
    const val REPLACED_BLACKLISTED = "replaced: blacklisted, searching again"
    const val REPLACED_REMOVED = "replaced: removed, searching again"
    const val REPLACED_NEIGHBOUR = "replaced: another episode's candidate downloaded"
    fun moved(to: String) = "moved to $to"

    const val NO_SERIES = "Bazarr doesn't know this series"
    const val NO_EPISODE = "Bazarr doesn't know this episode"
    const val NO_FILM = "Bazarr doesn't know this film"
    const val NO_MATCH = "No other episode was matched"
    const val DEST_NOT_IN_BAZARR = "The episode it belongs to isn't in Bazarr"
    const val DEST_HAS_GOOD = "The episode it belongs to already has a good subtitle in this language"
    const val UNREADABLE = "The file couldn't be read"
    const val ALREADY_DONE = "Already done to this file"
    /** DEB-9626 (FR-302-9) — Bazarr answered, and the file is byte for byte what it was. */
    const val COULDNT_LINE_UP = "Bazarr couldn't line it up; the file is unchanged"
    const val WAIT_FOR_CHECK = "Waiting for the check after its sync; press again later"
    const val BUDGET = "The daily download budget is used; the rest continue on the next press"
    const val LEFT_GROUP = "Checked again since the press, and no longer in this group"
    const val NOT_CONNECTED = "Bazarr is not connected"
    const val GONE = "The title is no longer in the library"
    const val WAITING_FOR_OK = "Waiting for your OK"
    const val WAITING_FOR_TV = "Waiting for a TV to stop playing"
    private const val ERROR = "Bazarr answered an error: "

    /** The client reports only whether Bazarr accepted the call, so the message names the call that was refused. */
    fun refused(what: String) = "$ERROR$what was not accepted"
    fun failed(message: String?) = "$ERROR${message?.takeIf { it.isNotBlank() } ?: "something went wrong"}"

    val NOT_DONE = listOf(
        NO_SERIES, NO_EPISODE, NO_FILM, NO_MATCH, DEST_NOT_IN_BAZARR, DEST_HAS_GOOD, UNREADABLE, ALREADY_DONE, COULDNT_LINE_UP, WAIT_FOR_CHECK,
        BUDGET, LEFT_GROUP, NOT_CONNECTED, GONE, WAITING_FOR_OK, WAITING_FOR_TV,
    )

    fun isListed(o: FixOutcome): Boolean = o.words in NOT_DONE || o.words.startsWith(ERROR) ||
        (o.done && (o.words in setOf(SYNCED, SYNCED_SPEED, SHIFTED, REPLACED_BLACKLISTED, REPLACED_REMOVED, REPLACED_NEIGHBOUR) || o.words.startsWith("moved to ")))
}

/**
 * DEB-6732 (FR-4, FR-6) — a press is a run in the activity log with scope [SCOPE]; its id names the group, so the Subtitles page can find a
 * group's last run again. Each subtitle writes one line inside it, tagged by [STEP_DONE] or [STEP_NOT_DONE] on the run context's step; the
 * counts and the commonest reason are read back from those lines, so they last as long as the run's log does.
 */
object SubtitleFixRuns {
    const val SCOPE = "subtitle-fix"
    const val TRIGGER = "admin"
    const val STEP_DONE = "fix_done"
    const val STEP_NOT_DONE = "fix_not_done"
    private const val SEP = " — "

    fun runId(group: String, startedMs: Long) = "$SCOPE:$group:$startedMs"
    fun groupOf(runId: String): String? = runId.takeIf { it.startsWith("$SCOPE:") }?.split(':')?.getOrNull(1)

    fun line(title: String, episode: String?, language: String?, file: String, outcome: FixOutcome): String =
        listOfNotNull(title, episode, language ?: "no language", file).joinToString(" · ") + SEP + outcome.words

    data class Tally(val done: Int, val notDone: Int, val topReason: String?, val topReasonCount: Int)

    /** Counts a run's subtitle lines. [lines] are the run's log entries as (step, message). */
    fun tally(lines: List<Pair<String?, String>>): Tally {
        val notDone = lines.filter { it.first == STEP_NOT_DONE }
        val top = notDone.groupingBy { it.second.substringAfterLast(SEP) }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).firstOrNull()
        return Tally(lines.count { it.first == STEP_DONE }, notDone.size, top?.key, top?.value ?: 0)
    }

    data class Last(val runId: String, val finishedAt: Long, val tally: Tally)

    /** The last finished press of each of [groups], read from the activity log. */
    suspend fun last(log: ActivityLog?, groups: Collection<String>): Map<String, Last> {
        log ?: return emptyMap()
        val finished = log.runSummaries().filter { it.scope == SCOPE && it.finishedAt != null }   // newest first
        return groups.mapNotNull { g ->
            val run = finished.firstOrNull { groupOf(it.runId) == g } ?: return@mapNotNull null
            g to Last(run.runId, run.finishedAt!!, tally(log.list(1, 10_000, null, null, run.runId, null).entries.map { it.step to it.message }))
        }.toMap()
    }
}
