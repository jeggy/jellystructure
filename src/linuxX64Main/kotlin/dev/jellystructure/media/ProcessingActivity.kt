package dev.jellystructure.media

import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.jobs.MediaJobSnapshot
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.model.ActivityFeature
import dev.jellystructure.model.ActivityHistory
import dev.jellystructure.model.ActivityHistoryEntry
import dev.jellystructure.model.ActivityLogLine
import dev.jellystructure.model.ActivityRun
import dev.jellystructure.model.ActivityRunLine
import dev.jellystructure.model.ActivityRunLog
import dev.jellystructure.model.ActivityView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.concurrent.AtomicReference

// DEB-2197 (DEB-1664, FR-7, FR-8, FR-12) — what Activity ▸ Now · Schedule · History shows, built here so the admin composes nothing (FR-12.1):
// the per-feature summary (what is running, how many wait, holding or not), the run card's one line per feature, and History's entries.
// Everything below the publisher is a pure function of its inputs, so the sentences are tested rather than eyeballed.

/** FR-7.3 / FR-8.3 — the queue features' own noun for what they hold, for the *Empty* confirmation. */
internal fun nounOf(featureId: String, n: Int): String = when (featureId) {
    ProcessingFeatures.HEALTH, ProcessingFeatures.DIRECT_PLAY -> if (n == 1) "file" else "files"
    else -> if (n == 1) "job" else "jobs"
}

/** One thousands group per space, so *9 600* reads as the picture drew it. */
internal fun spaced(n: Int): String = n.toString().reversed().chunked(3).joinToString(" ").reversed()

object ActivityText {
    fun ago(thenSec: Long, nowSec: Long): String {
        val d = (nowSec - thenSec).coerceAtLeast(0)
        return when {
            d < 90 -> "just now"
            d < 90 * 60 -> "${(d + 30) / 60} min ago"
            d < 36 * 3600 -> "${(d + 1800) / 3600} h ago"
            else -> "${(d + 43200) / 86400} days ago"
        }
    }

    /** *4 min 31 s*, *2 h 5 min*: how long a run took. */
    fun took(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        return when {
            s < 60 -> "$s s"
            s < 3600 -> "${s / 60} min ${s % 60} s"
            else -> "${s / 3600} h ${(s % 3600) / 60} min"
        }
    }

    /** *Living room is playing*, *Living room and Study are playing* — the short form the run card and Queued work use (FR-4.2 has the long one). */
    fun playing(devices: List<String>): String = when (devices.size) {
        0 -> ""
        1 -> "${devices[0]} is playing"
        2 -> "${devices[0]} and ${devices[1]} are playing"
        else -> devices.dropLast(1).joinToString(", ") + " and ${devices.last()} are playing"
    }

    fun startedBy(trigger: String?): String = when (trigger) {
        "manual" -> "Started by hand"
        "scheduled" -> "Started on its schedule"
        "startup" -> "Started when the server did"
        "ingest" -> "Started by a new or changed title"
        "admin" -> "Started from the admin"
        else -> "Started"
    }
}

// ── the run card follows the steps ───────────────────────────────────────────────────────────────────────────────────

/**
 * What each pipeline step of the runs it has seen did, read off the event stream the engine already broadcasts (`step_started`, `step_finished`),
 * so the run card needs no change to the engine and the admin needs no sentence of its own. In memory only, the last few runs.
 */
class RunProgress {
    /** DEB-11744 (FR-5.1) — [current] of [total] and the [item] last finished, as the pooled parts report them; 0 / 0 / null for a part that sends only its opening and closing. */
    class StepState(val running: Boolean, val summary: String?, val current: Int = 0, val total: Int = 0, val item: String? = null)

    private val byJob = AtomicReference<Map<String, Map<String, StepState>>>(emptyMap())

    fun observe(e: JobEvent) {
        when (e) {
            is JobEvent.PipelinePlan -> update(e.jobId) { it }
            is JobEvent.StepStarted -> update(e.jobId) { it + (e.step to StepState(true, null, 0, e.total)) }
            is JobEvent.StepProgress -> update(e.jobId) { it + (e.step to StepState(true, null, e.current, e.total, e.item)) }
            is JobEvent.StepFinished -> update(e.jobId) { it + (e.step to StepState(false, e.summary)) }
            else -> {}
        }
    }

    private fun update(jobId: String, change: (Map<String, StepState>) -> Map<String, StepState>) {
        while (true) {
            val cur = byJob.value
            val next = (cur + (jobId to change(cur[jobId].orEmpty()))).let { m -> if (m.size > KEEP) m.entries.drop(m.size - KEEP).associate { it.key to it.value } else m }
            if (byJob.compareAndSet(cur, next)) return
        }
    }

    fun stepsOf(jobId: String?): Map<String, StepState> = if (jobId == null) emptyMap() else byJob.value[jobId].orEmpty()

    private companion object { const val KEEP = 6 }
}

/** DEB-6732 (FR-4) — what a Subtitle fix run on History says of itself: the button's words and how far it got. */
class SubtitleFixFacts(val action: String, val total: Int, val done: Int, val notDone: Int)

/** What the run card reads of the scan tracker, gathered by the caller so [ActivityViews.run] stays pure. */
class RunInputs(
    val nowSec: Long,
    /** `IDLE` | `RUNNING` | `CANCELLED` | `COMPLETE` (the tracker's own). */
    val status: String = "IDLE",
    val jobId: String? = null,
    val startedAt: Long? = null,
    val endedAt: Long? = null,
    val trigger: String? = null,
    /** A run of whole-library features alone, started by the scheduler: no Find new & changed in it. */
    val featuresOnly: Boolean = false,
    val plan: List<String> = emptyList(),
    val activeStep: String? = null,
    val steps: Map<String, RunProgress.StepState> = emptyMap(),
    /** Feature id → *Queued 37 episodes*, from what this run put on a queue. */
    val queued: Map<String, String> = emptyMap(),
    val deferred: Boolean = false,
    val deferredDevices: List<String> = emptyList(),
    val skipped: List<String> = emptyList(),
    val processed: Int = 0,
    val canResume: Boolean = false,
    val resumeReason: String? = null,
)

/** What the per-feature summary reads besides the nine features' own view. */
class ActivityInputs(
    val nowSec: Long,
    val playingDevices: List<String> = emptyList(),
    val deferWhilePlaying: Boolean = false,
    /** The job being read right now, by feature (only the four that queue work). */
    val runningByFeature: Map<String, MediaJobSnapshot> = emptyMap(),
    /** A scan is going and is not waiting for a TV: a second one would be refused, so *Run now* says so. */
    val scanBusy: Boolean = false,
    val run: RunInputs,
)

object ActivityViews {
    private const val OFF_RUN = "Off in Settings — nothing would run. Switch it on there and it runs by itself."
    private const val BUSY_RUN = "A scan is running. Wait for it, or cancel it on Now."
    private const val NOTHING_WAITING = "Nothing is waiting for it."

    fun build(view: ProcessingView, inp: ActivityInputs): ActivityView {
        val features = features(view, inp)
        return ActivityView(features, run(inp.run, features), view.holdingText)
    }

    /** DEB-6732 (FR-3) — one entry per group being fixed through Bazarr, in the Subtitles page's order; nothing running is an empty list. */
    fun subtitleFixes(runs: List<dev.jellystructure.bazarr.BazarrSteering.FitRun>): List<dev.jellystructure.model.ActivitySubtitleFix> =
        dev.jellystructure.subtitles.FitGroup.entries.mapNotNull { g ->
            runs.firstOrNull { it.group == g.id && !it.finished }?.let {
                dev.jellystructure.model.ActivitySubtitleFix(g.id, g.label, g.action, it.total, it.done, it.notDone)
            }
        }

    /** FR-12.2 — one summary per feature: what is running, how many wait, holding or not, and what its two controls may do (FR-11). */
    fun features(view: ProcessingView, inp: ActivityInputs): List<ActivityFeature> = view.features.map { pf ->
        val queues = pf.queuesWork
        val running = inp.runningByFeature[pf.id]
        val holding = queues && inp.deferWhilePlaying && inp.playingDevices.isNotEmpty() && pf.waiting > 0 && running == null
        val state = when {
            pf.state == "off" -> "off"
            pf.state == "unavailable" -> "unavailable"
            running != null || pf.state == "running" -> "running"
            holding || pf.state == "waiting" -> "holding"
            else -> "idle"
        }
        val off = pf.state == "off"
        val canRun = pf.canRun && !(inp.scanBusy && pf.id != ProcessingFeatures.DIRECT_PLAY)
        val runReason = when {
            off -> OFF_RUN
            !pf.canRun -> pf.reason
            !canRun -> BUSY_RUN
            else -> null
        }
        val canEmpty = queues && pf.waiting > 0
        val playing = if (holding) ActivityText.playing(inp.playingDevices) else null
        val waitingTail = if (pf.waiting > 0) "${spaced(pf.waiting)} waiting" else "nothing waiting"
        ActivityFeature(
            id = pf.id, name = pf.name, queuesWork = queues, state = state, locked = pf.locked, enabled = pf.enabled,
            line = when {
                !queues -> ""
                off -> "Off in Settings — nothing in it runs."
                state == "unavailable" -> pf.reason.orEmpty()
                running != null -> buildString {
                    append("running · ").append(running.label)
                    if (running.fileCount > 1) append(" · ${running.filesDone} of ${running.fileCount}")
                    append(" · ").append(waitingTail)
                }
                playing != null -> "$playing · $waitingTail"
                else -> "${pf.lastRan} · $waitingTail"
            },
            runningLabel = running?.label,
            pct = running?.takeIf { it.fileCount > 1 || it.pct > 0.0 }?.pct?.toInt()?.coerceIn(0, 100),
            holdingText = playing,
            every = pf.interval,
            everyNote = when {
                pf.locked -> "always on"
                else -> null
            },
            lastRan = if (off) "" else pf.lastRan,
            next = if (off) "" else pf.next,
            waiting = pf.waiting,
            waitingText = when {
                off -> ""
                !queues -> "—"
                else -> if (pf.waiting == 0) "0" else spaced(pf.waiting)
            },
            canRun = canRun, runReason = runReason,
            canEmpty = canEmpty,
            emptyReason = if (queues && !canEmpty) NOTHING_WAITING else null,
            emptyTitle = if (canEmpty) "Empty the ${pf.name} queue?" else null,
            emptyBody = if (canEmpty) "${spaced(pf.waiting)} waiting ${nounOf(pf.id, pf.waiting)} ${if (pf.waiting == 1) "is" else "are"} removed from the queue. " +
                "They are not done, and they go back in the queue the next time they are due." else null,
            emptyKeep = if (canEmpty) (if (running != null) "What is being read right now keeps going. This cannot be undone." else "This cannot be undone.") else null,
            settingsLink = off,
        )
    }

    /** FR-7.2 — what started the run, how long ago, whether it is running, and one line per feature it ran. */
    fun run(r: RunInputs, features: List<ActivityFeature>): ActivityRun {
        if (r.jobId == null || r.status == "IDLE" || r.status.isBlank()) return ActivityRun()
        val started = r.startedAt
        val word = if (r.featuresOnly) "Run" else "Scan"
        val ago = started?.let { ActivityText.ago(it, r.nowSec) }
        val waitingOf = { id: String -> features.firstOrNull { it.id == id }?.waiting ?: 0 }
        val lines = runLines(r, waitingOf)
        val hasQueue = lines.any { l -> features.firstOrNull { it.id == l.featureId }?.queuesWork == true }
        val skipped = if (r.skipped.isEmpty()) "" else " with ${r.skipped.joinToString(", ")} unticked"
        return when (r.status) {
            "RUNNING" -> if (r.deferred) ActivityRun(
                state = "holding", jobId = r.jobId, title = "$word · started ${ago.orEmpty()}".trim(), badge = "Holding",
                sub = "${ActivityText.startedBy(r.trigger)}$skipped. Waiting for a TV: ${ActivityText.playing(r.deferredDevices).ifBlank { "something is playing" }}. It starts by itself when playback stops.",
                canCancel = true, canRunAnyway = true, lines = lines,
            ) else ActivityRun(
                state = "running", jobId = r.jobId, title = "$word · started ${ago.orEmpty()}".trim(), badge = "Running",
                sub = "${ActivityText.startedBy(r.trigger)}$skipped." + if (hasQueue) " What it queued is being read in the card below — the run did not wait for that." else "",
                canCancel = true, lines = lines,
            )
            "CANCELLED" -> ActivityRun(
                state = "cancelled", jobId = r.jobId, title = "$word cancelled ${r.endedAt?.let { ActivityText.ago(it, r.nowSec) }.orEmpty()}".trim(), badge = "Cancelled",
                sub = "${r.processed} ${if (r.processed == 1) "title was" else "titles were"} looked at. What was already queued is still being read — that is the one thing a cancel does not undo.",
                canResume = r.canResume, resumeReason = if (r.canResume) null else r.resumeReason, lines = lines,
            )
            else -> ActivityRun(
                state = "finished", jobId = r.jobId, title = "$word finished ${r.endedAt?.let { ActivityText.ago(it, r.nowSec) }.orEmpty()}".trim(), badge = "Finished",
                sub = (if (started != null && r.endedAt != null) "${ActivityText.startedBy(r.trigger)}$skipped. Took ${ActivityText.took(r.endedAt - started)}." else "${ActivityText.startedBy(r.trigger)}$skipped.") +
                    if (hasQueue) " What it queued is read in the background." else "",
                lines = lines,
            )
        }
    }

    private fun runLines(r: RunInputs, waitingOf: (String) -> Int): List<ActivityRunLine> {
        val plan = r.plan.toSet()
        val running = r.status == "RUNNING"
        val activeFeature = r.activeStep?.let { ProcessingFeatures.featureOfStep(it) }
        return ProcessingFeatures.ALL.mapNotNull { f ->
            val steps = buildList {
                if (f.id == ProcessingFeatures.FIND) add("scan_files")
                addAll(f.partIds)
                if (f.id == ProcessingFeatures.METADATA) add(ProcessingFeatures.TELL_JELLYFIN)
            }.filter { it in plan }
            val queuedLine = r.queued[f.id]
            if (steps.isEmpty() && queuedLine == null) return@mapNotNull null
            val states = steps.map { r.steps[it] }
            val anyRunning = states.any { it?.running == true } || (running && f.id == activeFeature)
            val allDone = steps.isNotEmpty() && states.all { it != null && !it.running }
            val summaries = states.mapNotNull { it?.summary?.takeIf { s -> s.isNotBlank() } }
            when {
                running && r.deferred && f.id == activeFeature ->
                    ActivityRunLine(f.id, f.name, "holding", ActivityText.playing(r.deferredDevices).ifBlank { "Waiting for a TV" }, chip = "Holding")
                anyRunning -> ActivityRunLine(f.id, f.name, "running", "Running" + (r.activeStep?.let { ProcessingFeatures.partName(it) }?.let { " · $it" } ?: ""))
                queuedLine != null && (allDone || steps.isEmpty()) ->
                    ActivityRunLine(f.id, f.name, "queued", queuedLine, chip = if (waitingOf(f.id) > 0) "being read in the background" else null)
                allDone -> ActivityRunLine(f.id, f.name, "done", if (f.queuesWork && summaries.isEmpty()) "Nothing was due" else summaries.joinToString(" · ").ifBlank { "Done" })
                running -> ActivityRunLine(f.id, f.name, "pending", "Waiting its turn")
                else -> ActivityRunLine(f.id, f.name, "pending", "Did not run")
            }
        }
    }

    // ── History ──────────────────────────────────────────────────────────────────────────────────────────────────────

    /** FR-8.4 — past runs with their trigger, skipped parts and outcome, and each *Empty* as one entry, newest first. */
    fun history(
        runs: List<RunSummary>, emptied: List<MediaJobSnapshot>, currentJobId: String?, running: Boolean, nowSec: Long,
        fixes: Map<String, SubtitleFixFacts> = emptyMap(),
    ): ActivityHistory {
        val entries = runs.map { r ->
            // DEB-6396 — a run left open is *Interrupted by a restart* only when this server did not start it: a realtime ingest running now is [RunSummary.open].
            val live = r.finishedAt == null && (r.open || (running && r.runId == currentJobId))
            val state = when {
                live -> "busy"
                r.finishedAt == null -> "bad"
                r.outcome == "failed" || r.errors > 0 -> "bad"
                else -> "ok"
            }
            val took = r.finishedAt?.let { ActivityText.took(it - r.startedAt) }
            val head = when {
                live -> "Running"
                r.finishedAt == null -> "Interrupted by a restart"
                r.outcome == "cancelled" -> "Cancelled after $took"
                r.outcome == "failed" -> "Failed after $took"
                else -> "Finished in $took"
            }
            val tail = buildList {
                add(if (r.scope == "autofetch") "fetched on its own" else ActivityText.startedBy(r.trigger).replaceFirstChar { it.lowercase() })
                // DEB-6396 (FR-8.4) — a scope narrower than every library is named; a run over every library adds nothing.
                if (r.singleTitle) add("one title") else r.library?.let { add("only $it") }
                if (r.errors > 0) add("${r.errors} ${if (r.errors == 1) "problem" else "problems"}")
                if (r.skipped.isNotEmpty()) add("skipped ${r.skipped.joinToString(", ")}")
            }
            val fix = fixes[r.runId]
            if (r.scope == "subtitle-fix") ActivityHistoryEntry(
                kind = "run", runId = r.runId, at = r.startedAt, state = state,
                title = "Subtitle fix · ${ActivityText.ago(r.startedAt, nowSec)}",
                line = fixLine(r, fix, live),
            ) else ActivityHistoryEntry(
                kind = "run", runId = r.runId, at = r.startedAt, state = state, skipped = r.skipped,
                title = "${if (r.scope == "autofetch") "Fetch" else "Scan"} · ${ActivityText.ago(r.startedAt, nowSec)}",
                line = "$head · ${tail.joinToString(" · ")}",
            )
        } + emptied.map { e ->
            val at = e.finishedAt ?: e.createdAt
            ActivityHistoryEntry(
                kind = "emptied", at = at, state = "ok", title = "Emptied · ${ActivityText.ago(at, nowSec)}",
                line = e.label + (e.speed?.let { " · ${it.replaceFirstChar { c -> c.uppercase() }}" } ?: ""),
            )
        }
        return ActivityHistory(entries.sortedByDescending { it.at }.take(HISTORY_MAX))
    }

    /** DEB-6732 (FR-4) — *Move them in Bazarr · 9 subtitles · 6 done · 3 not done · started from the admin*; *Running ·* in front while it goes. */
    private fun fixLine(r: RunSummary, fix: SubtitleFixFacts?, live: Boolean): String = buildList {
        when {
            live -> add("Running")
            r.finishedAt == null -> add("Interrupted by a restart")
            r.outcome == "failed" -> add("Failed")
        }
        fix?.let {
            add(it.action)
            add("${it.total} ${if (it.total == 1) "subtitle" else "subtitles"}")
            add("${it.done} done")
            add("${it.notDone} not done")
        }
        add(ActivityText.startedBy(r.trigger).replaceFirstChar { c -> c.lowercase() })
    }.joinToString(" · ")

    /** FR-8.4 — a run's log, with each line filed under the product name of the feature it belongs to (never a step id). */
    fun runLog(runId: String, run: RunSummary?, entries: List<ActivityEntry>, nowSec: Long): ActivityRunLog = ActivityRunLog(
        runId = runId,
        title = run?.let { "Log · the run ${ActivityText.ago(it.startedAt, nowSec)}" } ?: "Log",
        lines = entries.sortedBy { it.id }.map { e ->
            ActivityLogLine(ts = e.ts, level = e.level.lowercase(), who = e.step?.let { ProcessingFeatures.featureOfStep(it) }?.let { ProcessingFeatures.feature(it)?.name }, text = e.message)
        },
    )

    private const val HISTORY_MAX = 40
}

// ── FR-12.2: pushed on change, at most once a second per feature ────────────────────────────────────────────────────────

/**
 * Whether a value should be pushed now: it differs from what was last pushed under its key, and that push is at least [minGapMs] old. A change held back
 * by the gap is not lost — the next look finds the key still different and sends the newest value then, so a burst of changes is one push. Pure, with the
 * clock passed in, so the throttle is tested rather than hoped for.
 */
class SummaryThrottle(private val minGapMs: Long = 1_000L) {
    private val lastAt = HashMap<String, Long>()
    private val lastSent = HashMap<String, Any>()

    fun admit(key: String, value: Any, nowMs: Long): Boolean {
        if (lastSent[key] == value) return false
        val at = lastAt[key]
        if (at != null && nowMs - at < minGapMs) return false
        lastAt[key] = nowMs
        lastSent[key] = value
        return true
    }
}

/**
 * Looks at the Activity summary a couple of times a second and pushes only what changed, per feature, through the [SummaryThrottle]. It builds
 * nothing while no admin is connected ([listening]), so an idle server pays nothing for it. `GET /api/processing/activity` seeds a page and a
 * reconnect asks again.
 */
class ActivityPublisher(
    private val listening: suspend () -> Boolean,
    private val build: suspend () -> ActivityView,
    private val push: suspend (JobEvent) -> Unit,
    private val clockMs: () -> Long,
    private val tickMs: Long = 500L,
    private val throttle: SummaryThrottle = SummaryThrottle(),
) {
    suspend fun tick() {
        if (!listening()) return
        val view = build()
        val now = clockMs()
        for (f in view.features) if (throttle.admit("feature:${f.id}", f, now)) push(JobEvent.ProcessingFeatureChanged(f))
        if (throttle.admit("run", view.run, now)) push(JobEvent.ProcessingRunChanged(view.run))
    }

    fun start(scope: CoroutineScope): Job = scope.launch {
        while (isActive) {
            runCatching { tick() }.onFailure { if (it is kotlinx.coroutines.CancellationException && !currentCoroutineContext().isActive) throw it }
            delay(tickMs)
        }
    }

    companion object {
        fun over(broadcaster: WsBroadcaster, build: suspend () -> ActivityView, clockMs: () -> Long) =
            ActivityPublisher({ broadcaster.hasSubscribers() }, build, { broadcaster.broadcast(it) }, clockMs)
    }
}

// ── DEB-11744 (DEB-11476, FR-12.2): one feature's page, pushed only to a socket that has it open ──────────────────────────

/**
 * Looks, a couple of times a second, at the features some socket has open and pushes each one's detail when it changed, through the same [SummaryThrottle] (at most
 * once a second per feature). A feature nobody has open is not built, so an idle server pays nothing, and the event goes to those sockets only
 * ([WsBroadcaster.broadcastFeatureDetail]); Activity ▸ Now never receives it. A page seeds from `GET /api/processing/{feature}/detail` and a reconnect asks again.
 */
class FeatureDetailPublisher(
    private val open: suspend () -> Set<String>,
    private val build: suspend (String) -> dev.jellystructure.model.FeatureDetail?,
    private val push: suspend (String, JobEvent) -> Unit,
    private val clockMs: () -> Long,
    private val tickMs: Long = 500L,
    private val throttle: SummaryThrottle = SummaryThrottle(),
) {
    suspend fun tick() {
        val features = open()
        if (features.isEmpty()) return
        val now = clockMs()
        for (id in features) {
            val detail = build(id) ?: continue
            if (throttle.admit("detail:$id", detail, now)) push(id, JobEvent.ProcessingFeatureDetailChanged(detail))
        }
    }

    fun start(scope: CoroutineScope): Job = scope.launch {
        while (isActive) {
            runCatching { tick() }.onFailure { if (it is kotlinx.coroutines.CancellationException && !currentCoroutineContext().isActive) throw it }
            delay(tickMs)
        }
    }

    companion object {
        fun over(broadcaster: WsBroadcaster, build: suspend (String) -> dev.jellystructure.model.FeatureDetail?, clockMs: () -> Long) =
            FeatureDetailPublisher({ broadcaster.subscribedFeatures() }, build, { id, e -> broadcaster.broadcastFeatureDetail(id, e) }, clockMs)
    }
}
