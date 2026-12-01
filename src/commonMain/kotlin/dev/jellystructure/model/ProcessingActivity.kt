package dev.jellystructure.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// DEB-2197 (DEB-1664, FR-7, FR-8, FR-12) — Activity ▸ Now · Schedule · History. One definition, read by the server that builds it and the admin
// that draws it, so a pushed summary and the first `GET` that seeds the page are the same type. Every name, count and sentence is built on the
// server (FR-12.1); the admin composes none of them. Defaults are the server's, because a default-valued field is left out of the body.

/**
 * One feature, as Activity shows it: the line on *Queued work* (Now), the row on Schedule, and what its *Run now* and *Empty* may do.
 * This is the "one per-feature summary" of FR-12.2 — what is running, how many wait, holding or not — never a per-file row.
 */
@Serializable
data class ActivityFeature(
    val id: String,
    val name: String,
    /** True for the four features that queue work (Intro & credits, File health, Subtitles, Make files play directly): only those are on *Queued work*. */
    val queuesWork: Boolean = false,
    /** `idle` | `running` | `holding` (waiting for a TV) | `off` | `unavailable`. Picks the dot. */
    val state: String = "idle",
    /** Find new & changed: shown, never switched off. */
    val locked: Boolean = false,
    val enabled: Boolean = true,
    // — Now ▸ Queued work
    /** The sentence under the name: *running · … · 37 waiting*, *2 h ago · 5 waiting*. */
    val line: String = "",
    /** What is being read right now, when something is. */
    val runningLabel: String? = null,
    /** 0–100 of [runningLabel]; null when it has no measurable progress. */
    val pct: Int? = null,
    /** *Living-room TV is playing* while this feature is holding for a TV. */
    val holdingText: String? = null,
    // — Schedule
    val every: String = "",
    /** The line under *every* (*unchanged ride the next look*), or the reason the feature is off. */
    val everyNote: String? = null,
    val lastRan: String = "",
    val next: String = "",
    val waiting: Int = 0,
    val waitingText: String = "",
    // — the two controls (FR-11: shown, disabled, with the reason)
    val canRun: Boolean = true,
    val runReason: String? = null,
    val canEmpty: Boolean = false,
    val emptyReason: String? = null,
    /** The one confirmation (FR-8.3): *Empty the File health queue?* / what goes / what stays. Null when there is nothing to empty. */
    val emptyTitle: String? = null,
    val emptyBody: String? = null,
    val emptyKeep: String? = null,
    /** True when the reason is *Off in Settings* and the admin links the row to that feature's place in Settings ▸ Processing. */
    val settingsLink: Boolean = false,
)

/** One feature's line on the run card: what it did, or what it queued (FR-7.2). */
@Serializable
data class ActivityRunLine(
    val featureId: String,
    val name: String,
    /** `done` | `queued` | `running` | `holding` | `pending`. */
    val state: String = "pending",
    val text: String = "",
    /** The small chip beside the text (*being read in the background*), or null. */
    val chip: String? = null,
)

/** The run card: what started it, how long ago, whether it is running, and a line per feature it ran. */
@Serializable
data class ActivityRun(
    /** `none` | `running` | `holding` | `cancelled` | `finished`. */
    val state: String = "none",
    val jobId: String? = null,
    val title: String = "",
    val sub: String = "",
    /** The badge beside the title (*Running*, *Holding*, *Cancelled*, *Finished*); empty for none. */
    val badge: String = "",
    val canCancel: Boolean = false,
    val canResume: Boolean = false,
    val resumeReason: String? = null,
    /** *Run anyway* (FR-178-4): a run that is waiting for a TV may be told not to. */
    val canRunAnyway: Boolean = false,
    val lines: List<ActivityRunLine> = emptyList(),
)

/** `GET /api/processing/activity`: the seed for Now and Schedule. A reconnect asks again (FR-12.2). */
@Serializable
data class ActivityView(
    val features: List<ActivityFeature> = emptyList(),
    val run: ActivityRun = ActivityRun(),
    /** The household switch holding the heavy work, as one sentence; null when nothing is held. */
    val holdingText: String? = null,
    /** DEB-6732 (FR-3) — one entry per subtitle group being fixed through Bazarr right now; empty (and so left out) when none is. */
    @SerialName("subtitle_fixes") val subtitleFixes: List<ActivitySubtitleFix> = emptyList(),
)

/** DEB-6732 (FR-3) — a group of subtitles being fixed: the card's line on Now. The admin links it to `/subtitles?fit=<group>`. */
@Serializable
data class ActivitySubtitleFix(
    val group: String,
    val label: String,
    /** The button's words (*Move them in Bazarr*). */
    val action: String,
    val total: Int = 0,
    val done: Int = 0,
    @SerialName("not_done") val notDone: Int = 0,
)

/** One line of History: a run, or an *Empty* (FR-8.3: one History entry). */
@Serializable
data class ActivityHistoryEntry(
    /** `run` | `emptied`. */
    val kind: String = "run",
    /** The run's id, which opens its log; null for an *Empty*. */
    val runId: String? = null,
    val at: Long = 0,
    val title: String = "",
    val line: String = "",
    /** `busy` (running) | `ok` | `bad`. Picks the dot. */
    val state: String = "ok",
    /** The parts the run skipped, by product name (FR-8.4). */
    val skipped: List<String> = emptyList(),
)

@Serializable
data class ActivityHistory(val entries: List<ActivityHistoryEntry> = emptyList())

/** One line of a run's log on History: the time, the feature it belongs to (a product name, never a step id), and what was said. */
@Serializable
data class ActivityLogLine(val ts: Long = 0, val level: String = "info", val who: String? = null, val text: String = "")

@Serializable
data class ActivityRunLog(val runId: String, val title: String = "", val lines: List<ActivityLogLine> = emptyList())

/** `POST /api/processing/{feature}/empty` — what it did, in the server's words, and the feature's new summary. */
@Serializable
data class ActivityEmptied(val removed: Int = 0, val text: String = "", val feature: ActivityFeature? = null)

/** `POST /api/processing/{feature}/run` — what starting it did. A feature that cannot run answers 409 with `reason`. */
@Serializable
data class ActivityRunStarted(val status: String = "started", val text: String = "", val jobId: String? = null)

@Serializable
data class ActivityRefusal(val error: String = "", val reason: String = "")
