package dev.jellystructure.server.routes

import dev.jellystructure.audiobooks.AudiobooksScanner
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.RecommendationsStep
import dev.jellystructure.config.SuggestionsStep
import dev.jellystructure.filefix.FileFixService
import dev.jellystructure.filefix.FixKind
import dev.jellystructure.media.MediaJobQueue
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.ScanAiInputs
import dev.jellystructure.media.ScanCounts
import dev.jellystructure.media.ScanDialogs
import dev.jellystructure.media.ScanScope
import dev.jellystructure.model.MediaKind
import io.ktor.http.HttpStatusCode
import dev.jellystructure.media.ProcessingInputs
import dev.jellystructure.media.ProcessingRuns
import dev.jellystructure.media.ProcessingView
import dev.jellystructure.media.ProcessingViews
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.music.MusicScanner
import dev.jellystructure.nowEpochSec
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.config.processingOrDerived
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.media.ActivityInputs
import dev.jellystructure.media.ActivityEntry
import dev.jellystructure.media.ActivityLog
import dev.jellystructure.media.ActivityText
import dev.jellystructure.media.FeatureDetailViews
import dev.jellystructure.media.TitleRefresh
import dev.jellystructure.media.nounOf
import dev.jellystructure.media.ActivityViews
import dev.jellystructure.media.RunInputs
import dev.jellystructure.media.RunSummary
import dev.jellystructure.media.SubtitleFixFacts
import dev.jellystructure.bazarr.SubtitleFixRuns
import dev.jellystructure.media.RunProgress
import dev.jellystructure.model.ActivityEmptied
import dev.jellystructure.model.ActivityRefusal
import dev.jellystructure.model.ActivityView
import dev.jellystructure.model.FeatureDetail
import dev.jellystructure.model.FeatureGroupCancelled
import dev.jellystructure.model.FeatureGroupRequest
import dev.jellystructure.model.FeatureLog
import dev.jellystructure.model.FeatureRetryRequest
import dev.jellystructure.model.FeatureWaiting
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/** Everything `GET /api/processing` and the Scan dialog read besides the configuration (FR-12.1: gathered here, so the views are pure functions). */
internal suspend fun processingInputs(configStore: ConfigStore, runs: ProcessingRuns?, mediaJobQueue: MediaJobQueue, scanTracker: ScanTracker): ProcessingInputs {
    val cfg = configStore.current
    val status = scanTracker.status()
    val fileFix = FileFixService.current
    return ProcessingInputs(
        nowSec = nowEpochSec(),
        lastRan = runs?.all() ?: emptyMap(),
        queuedByType = mediaJobQueue.queuedCounts(),
        directPlay = FixKind.entries.map { it.label to (fileFix?.enabled(it) == true) },
        lastBuilt = buildMap {
            dev.jellystructure.tv.RecommendationService.current?.lastBuiltAt()?.let { put(RecommendationsStep.STEP, it) }
            dev.jellystructure.suggestions.SuggestionService.current?.lastBuiltAt()?.let { put(SuggestionsStep.STEP, it) }
        },
        activeStep = status.activeStep,
        runActive = status.status == "RUNNING",
        deferred = status.deferred,
        musicLibraries = MusicScanner.musicLibraries(cfg).isNotEmpty(),
        audiobookLibraries = AudiobooksScanner.audiobookLibraries(cfg).isNotEmpty(),
        playingDevices = dev.jellystructure.tv.activePlaybackDeviceNames(),
    )
}

/**
 * DEB-2830 (DEB-2823, FR-4.1, FR-4.2) — what the Scan dialog's per-part lines and *and ask AI* ticks are built from, read at the moment of the ask:
 * the viewers a build covers and the ones the AI is switched on for, each whole-library part's next scheduled run, and what each AI step would cost.
 */
internal fun scanAiInputs(cfg: dev.jellystructure.config.AppConfig, inp: ProcessingInputs): ScanAiInputs {
    val recs = dev.jellystructure.tv.RecommendationService.current
    val jobs = dev.jellystructure.ai.AiJobs.current
    val p = cfg.processingOrDerived()
    val viewers = recs?.viewerCount() ?: 0
    val on = recs?.rerankViewerCount() ?: 0
    return ScanAiInputs(
        nowSec = inp.nowSec,
        zone = dev.jellystructure.cron.ScheduleZone.resolve(cfg.general.timezone),
        viewers = viewers, viewersOn = on,
        nextAt = listOf(RecommendationsStep.STEP, SuggestionsStep.STEP).associateWith { ProcessingViews.nextRun(p, it, cfg, inp.lastBuilt[it], inp.nowSec) } +
            listOf(ProcessingFeatures.MUSIC, ProcessingFeatures.AUDIOBOOKS).associateWith { ProcessingViews.nextRun(p, it, cfg, inp.lastRan[it], inp.nowSec) },
        rerank = jobs?.askCost(dev.jellystructure.ai.AiRequests.RERANK_JOB, on),
        clusters = jobs?.askCost(dev.jellystructure.ai.AiRequests.CLUSTERS_JOB, 1),
    )
}

/** FR-5.6 — the library a scoped scan was opened for, or null when [id] names none. */
internal fun scanScopeOf(cfg: dev.jellystructure.config.AppConfig, id: String): ScanScope? =
    cfg.libraries.firstOrNull { it.jellyfinId == id }?.let { ScanScope(id, it.name.ifBlank { "this library" }, it.collectionType) }

/**
 * DEB-2197 (DEB-1664, FR-7, FR-8, FR-12) — everything Activity shows, built from the same inputs `GET /api/processing` reads plus the run the tracker holds.
 * One instance serves the seed (`GET /api/processing/activity`), History and the publisher that pushes a feature's summary when it changes.
 */
class ProcessingActivityService(
    private val configStore: ConfigStore,
    private val runs: ProcessingRuns?,
    private val mediaJobQueue: MediaJobQueue,
    private val scanTracker: ScanTracker,
    private val activityLog: ActivityLog,
    broadcaster: WsBroadcaster,
    /** DEB-11744 (FR-7.1) — names the titles a feature's waiting jobs belong to; null leaves each group named by its job's own label. */
    private val store: MediaStore? = null,
    /** DEB-6732 (FR-3, FR-4) — the subtitle fix runs going now (the Now card, and the live count of a History entry). */
    private val subtitleFixes: () -> List<dev.jellystructure.bazarr.BazarrSteering.FitRun> = { emptyList() },
) {
    val progress = RunProgress()

    init { broadcaster.observe(progress::observe) }

    private val allTypes = ProcessingViews.JOB_TYPES.values.flatten().toSet()

    suspend fun view(): ActivityView = snapshot().activity

    /** One read of the configuration, the queue and the tracker, as every surface builds from it: the page's detail and Activity's summary agree because they share it. */
    private class Snapshot(val inputs: ProcessingInputs, val processing: ProcessingView, val activity: ActivityView, val run: RunInputs)

    private suspend fun snapshot(): Snapshot {
        val cfg = configStore.current
        val inputs = processingInputs(configStore, runs, mediaJobQueue, scanTracker)
        val view = ProcessingViews.build(cfg, inputs)
        val st = scanTracker.status()
        val started = scanTracker.startedRun?.takeIf { it.jobId == st.jobId }
        val running = mediaJobQueue.runningOfTypes(allTypes).let { rows ->
            ProcessingViews.JOB_TYPES.mapNotNull { (feature, types) -> rows.firstOrNull { it.type in types }?.let { feature to it } }.toMap()
        }
        val run = RunInputs(
            nowSec = inputs.nowSec, status = st.status, jobId = st.jobId, startedAt = st.startedAt, endedAt = scanTracker.endedAtSec,
            trigger = st.trigger, featuresOnly = started?.featuresOnly == true, plan = st.stepPlan, activeStep = st.activeStep,
            steps = progress.stepsOf(st.jobId),
            queued = ProcessingFeatures.ALL.mapNotNull { f -> scanTracker.queuedFor(f.id)?.let { f.id to it } }.toMap(),
            deferred = st.deferred, deferredDevices = st.deferredDevices, skipped = started?.skippedNames.orEmpty(),
            processed = st.processedCount, canResume = st.canResume, resumeReason = st.resumeReason,
        )
        val activity = ActivityViews.build(
            view,
            ActivityInputs(
                nowSec = inputs.nowSec, playingDevices = inputs.playingDevices, deferWhilePlaying = cfg.scan.deferWhilePlaying,
                runningByFeature = running, scanBusy = st.status == "RUNNING" && !st.deferred, run = run,
            ),
        ).copy(subtitleFixes = ActivityViews.subtitleFixes(subtitleFixes()))
        return Snapshot(inputs, view, activity, run)
    }

    /**
     * DEB-11744 (DEB-11476, FR-12.1) — everything one feature's page shows: the state and header controls, Now, Parts, the failed items, the waiting groups and the
     * feature's own log lines, each capped. Null for an id that is no feature. The same function seeds the page and feeds the push, so the two are one shape.
     */
    suspend fun detail(featureId: String): FeatureDetail? {
        val feature = ProcessingFeatures.feature(featureId) ?: return null
        val snap = snapshot()
        val af = snap.activity.features.firstOrNull { it.id == featureId } ?: return null
        val pv = snap.processing.features.first { it.id == featureId }
        val types = ProcessingViews.JOB_TYPES[featureId]
        val st = scanTracker.status()
        val runActive = st.status == "RUNNING"
        val steps = progress.stepsOf(st.jobId)
        val running = types?.let { mediaJobQueue.runningOfTypes(it) }.orEmpty()
        val activeStep = st.activeStep?.takeIf { runActive && ProcessingFeatures.featureOfStep(it) == featureId }
        val lines = featureLines(featureId)
        val failed = if (types != null) mediaJobQueue.failedOfTypes(types, FeatureDetailViews.FAILED_MAX).let { (jobs, total) -> FeatureDetailViews.failedJobs(jobs, total) }
        else FeatureDetailViews.failedLines(featureId, lines.entries)
        val waiting = if (types != null) {
            val refs = mediaJobQueue.queuedRefs(types)
            FeatureDetailViews.waiting(featureId, refs, kindsOf(refs), af.waiting, canCancel = true)
        } else FeatureWaiting()
        val off = af.state == "off"
        return FeatureDetail(
            id = featureId, name = feature.name, state = FeatureDetailViews.state(af, snap.activity.run), about = FeatureDetailViews.about(featureId),
            controls = FeatureDetailViews.controls(af, snap.activity.run),
            now = FeatureDetailViews.now(
                feature, running, mediaJobQueue::paceSeconds, activeStep?.let { steps[it] },
                if (activeStep != null) scanTracker.activeItemsSnapshot().map { it.label } else emptyList(),
            ),
            holdingText = FeatureDetailViews.holdingText(af, snap.activity.run),
            parts = FeatureDetailViews.parts(feature, pv, steps, st.stepPlan.toSet(), runActive, snap.inputs.queuedByType),
            failed = if (off) FeatureDetailViews.failedOff(failed) else failed, waiting = if (off) FeatureDetailViews.waitingOff(waiting) else waiting, log = lines.log,
            lastRan = af.lastRan, next = af.next,
        )
    }

    private class FeatureLines(val log: FeatureLog, val entries: List<ActivityEntry>)

    /** FR-8.1, FR-8.3 — the run's lines for [featureId]: this run's while it goes, otherwise the newest run that has any (its date says which). */
    private suspend fun featureLines(featureId: String): FeatureLines {
        val all = activityLog.list(1, 10_000, null, null, null, null).entries
        val mine = all.filter { e -> e.runId != null && e.step?.let { ProcessingFeatures.featureOfStep(it) } == featureId }
        val st = scanTracker.status()
        val current = st.jobId?.takeIf { st.status == "RUNNING" }
        val runId = mine.firstOrNull { it.runId == current }?.runId ?: mine.maxByOrNull { it.id }?.runId
            ?: return FeatureLines(FeatureLog(), emptyList())
        val entries = mine.filter { it.runId == runId }
        val summary = activityLog.runSummaries().firstOrNull { it.runId == runId }
        val title = when {
            runId == current -> "Log · this run"
            summary != null -> "Log · the run ${ActivityText.ago(summary.finishedAt ?: summary.startedAt, nowEpochSec())}"
            else -> "Log"
        }
        return FeatureLines(FeatureDetailViews.log(title, entries), entries.sortedByDescending { it.id })
    }

    private fun kindsOf(refs: List<MediaJobQueue.QueuedRef>) = store?.kindAndTitleOf(refs.map { it.mediaId }).orEmpty()

    /** What *Cancel* on one waiting group did, or null when the id names no feature that queues work. */
    suspend fun cancelWaiting(featureId: String, group: String, by: String): FeatureGroupCancelled? {
        val feature = ProcessingFeatures.feature(featureId) ?: return null
        val types = ProcessingViews.JOB_TYPES[featureId] ?: return null
        val refs = mediaJobQueue.queuedRefs(types)
        val kinds = kindsOf(refs)
        val mine = refs.filter { FeatureDetailViews.groupOf(featureId, it, kinds).first == group }
        val label = mine.firstOrNull()?.let { FeatureDetailViews.groupOf(featureId, it, kinds).second } ?: group
        val removed = mediaJobQueue.cancelWaiting(feature.name, label, mine.map { it.id }, recordLane(featureId), by)
        val text = if (removed == 0) "Nothing in that group was waiting." else "$removed waiting ${nounOf(featureId, removed)} cancelled for $label. What was being read keeps going."
        return FeatureGroupCancelled(removed, text, detail(featureId))
    }

    suspend fun history(): dev.jellystructure.model.ActivityHistory {
        val summaries = activityLog.runSummaries()
        return ActivityViews.history(summaries, mediaJobQueue.emptiedRecords(), scanTracker.status().jobId, scanTracker.running, nowEpochSec(), fixFacts(summaries))
    }

    /** DEB-6732 (FR-4) — each Subtitle fix run's counts, read from the lines it wrote; a run still going reports the total it began with. */
    private suspend fun fixFacts(summaries: List<RunSummary>): Map<String, SubtitleFixFacts> {
        val going = subtitleFixes().associateBy { it.group }
        return summaries.filter { it.scope == SubtitleFixRuns.SCOPE }.mapNotNull { r ->
            val group = SubtitleFixRuns.groupOf(r.runId)?.let { dev.jellystructure.subtitles.FitGroup.byId(it) } ?: return@mapNotNull null
            val t = SubtitleFixRuns.tally(activityLog.list(1, 10_000, null, null, r.runId, null).entries.map { it.step to it.message })
            val total = going[group.id]?.takeIf { r.finishedAt == null && r.open }?.total ?: (t.done + t.notDone)
            r.runId to SubtitleFixFacts(group.action, total, t.done, t.notDone)
        }.toMap()
    }

    suspend fun runLog(runId: String) = ActivityViews.runLog(
        runId, activityLog.runSummaries().firstOrNull { it.runId == runId }, activityLog.list(1, 500, null, null, runId, null).entries, nowEpochSec(),
    )

    /** The lane a feature's *Empty* record is filed under in Recent; only a label, the removal is by type. */
    fun recordLane(featureId: String) = when (featureId) {
        ProcessingFeatures.SUBTITLES -> "subtitles"
        ProcessingFeatures.DIRECT_PLAY -> "media"
        else -> "segments"
    }
}

/**
 * DEB-1664 (FR-9) — the processing features and their state, and the Scan dialog's model. Saving goes through `PUT /api/config`
 * (`[processing]` round-trips there); a scan is started by `POST /api/processing/scan` (in the media routes, beside the scan it
 * shares its run with), and the old scan routes stay where they were, mapped onto the features.
 */
fun Route.processingRoutes(
    configStore: ConfigStore, runs: ProcessingRuns?, mediaJobQueue: MediaJobQueue, scanTracker: ScanTracker, store: MediaStore, activity: ProcessingActivityService? = null,
    /** DEB-11744 (FR-6.2) — run one feature's parts for one title again, as a single-title run does (features spec FR-10.2); null when the title is unknown. */
    retryItem: (suspend (itemId: String, featureId: String) -> TitleRefresh.Outcome?)? = null,
) {
    get("/processing") {
        call.respond(ProcessingViews.build(configStore.current, processingInputs(configStore, runs, mediaJobQueue, scanTracker)))
    }

    // FR-5 — the two-pane dialog: every sentence, reason and marker, for everything or for one library (`?library=<jellyfin id>`).
    get("/processing/scan") {
        val cfg = configStore.current
        val libraryId = call.request.queryParameters["library"]?.takeIf { it.isNotBlank() }
        val scope = libraryId?.let { scanScopeOf(cfg, it) ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "no such library")) }
        val counts = if (scope == null) ScanCounts(store.movieCount(), store.tvShowCount(), store.tvEpisodeCount())
        else store.allItems().filter { it.libraryId == scope.libraryId }.let { items ->
            ScanCounts(items.count { it.kind == MediaKind.MOVIE }, items.count { it.kind == MediaKind.TV_SHOW }, items.sumOf { it.episodes.size })
        }
        val inp = processingInputs(configStore, runs, mediaJobQueue, scanTracker)
        call.respond(ScanDialogs.model(cfg, ProcessingViews.build(cfg, inp), scope, counts, scanAiInputs(cfg, inp)))
    }

    if (activity == null) return

    // FR-7, FR-8, FR-12.2 — the seed for Now and Schedule. A first GET seeds the page; a reconnect asks again; after that the server pushes.
    get("/processing/activity") { call.respond(activity.view()) }

    // FR-8.4 — past runs with trigger, scope, skipped parts and outcome, and each Empty as one entry; and a run's log under the feature names.
    get("/processing/history") { call.respond(activity.history()) }
    get("/processing/history/{runId}") {
        val runId = call.parameters["runId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        call.respond(activity.runLog(runId))
    }

    // FR-8.3 — Empty by FEATURE, through job types: emptying File health leaves Intro & credits' waiting jobs where they are. `POST /api/jobs/empty` (by lane) stays.
    post("/processing/{feature}/empty") {
        val id = call.parameters["feature"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        val feature = ProcessingFeatures.feature(id)
        val types = ProcessingViews.JOB_TYPES[id]
        // 404 for an id that is no feature (the server's own not-found body replaces it); 409 with the reason for a feature that queues no work.
        if (feature == null) return@post call.respond(HttpStatusCode.NotFound, ActivityRefusal("no such feature", "There is no such feature."))
        if (types == null) return@post call.respond(HttpStatusCode.Conflict, ActivityRefusal("no queue", "That feature queues no work, so there is nothing to empty."))
        val by = runCatching { call.attributes[SessionKey] }.getOrNull()?.jellyfinUsername
            ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Not logged in"))
        val result = mediaJobQueue.emptyFeature(feature.name, types, activity.recordLane(id), by)
        val after = activity.view().features.firstOrNull { it.id == id }
        val text = when {
            result.removed == 0 -> "Nothing was waiting for ${feature.name}."
            result.keptRunning.isNotEmpty() -> "${result.removed} waiting removed from ${feature.name}. What was being read keeps going."
            else -> "${result.removed} waiting removed from ${feature.name}."
        }
        call.respond(ActivityEmptied(result.removed, text, after))
    }

    // DEB-11744 (DEB-11476, FR-12.1) — one feature's page: state, controls, Now, Parts, failed items, waiting groups and its log, all built here. The same
    // shape follows as `processing_feature_detail`, pushed only to a socket that subscribed to this feature (FR-12.2).
    get("/processing/{feature}/detail") {
        val id = call.parameters["feature"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        val detail = activity.detail(id) ?: return@get call.respond(HttpStatusCode.NotFound, ActivityRefusal("no such feature", "There is no such feature."))
        call.respond(detail)
    }

    // FR-6.2 — Retry on a failure that is not a job: that feature's parts run again for that one title, as the title page's refresh does. A job's Retry stays `POST /api/jobs/{id}/retry`.
    post("/processing/{feature}/retry") {
        val id = call.parameters["feature"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        if (ProcessingFeatures.feature(id) == null) return@post call.respond(HttpStatusCode.NotFound, ActivityRefusal("no such feature", "There is no such feature."))
        val item = runCatching { call.receive<FeatureRetryRequest>() }.getOrNull()?.item?.takeIf { it.isNotBlank() }
            ?: return@post call.respond(HttpStatusCode.BadRequest, ActivityRefusal("no item", "Say which title to run it for."))
        if (id !in TitleRefresh.MENU_ORDER || retryItem == null) {
            return@post call.respond(HttpStatusCode.Conflict, ActivityRefusal("whole library", "That feature runs for the whole library, so it cannot be run for one item. Run it again with Run now."))
        }
        when (val r = retryItem(item, id)) {
            null -> call.respond(HttpStatusCode.NotFound, ActivityRefusal("no such title", "That title is no longer in the library."))
            is TitleRefresh.Outcome.Done -> call.respond(if (r.result.queued) HttpStatusCode.Accepted else HttpStatusCode.OK, r.result)
            is TitleRefresh.Outcome.Refused -> call.respond(HttpStatusCode.Conflict, ActivityRefusal("refused", r.reason))
            is TitleRefresh.Outcome.Failed -> call.respond(HttpStatusCode.InternalServerError, ActivityRefusal("failed", r.reason))
        }
    }

    // FR-7.2 — Cancel on one waiting group: that group's WAITING jobs of this feature's types only. Running work, other features' jobs for the same titles and the queue's order are untouched;
    // one History entry, as Empty writes (FR-8.3 of the features spec).
    post("/processing/{feature}/waiting/cancel") {
        val id = call.parameters["feature"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        if (ProcessingFeatures.feature(id) == null) return@post call.respond(HttpStatusCode.NotFound, ActivityRefusal("no such feature", "There is no such feature."))
        if (ProcessingViews.JOB_TYPES[id] == null) return@post call.respond(HttpStatusCode.Conflict, ActivityRefusal("no queue", "That feature queues no work, so there is nothing to cancel."))
        val group = runCatching { call.receive<FeatureGroupRequest>() }.getOrNull()?.group?.takeIf { it.isNotBlank() }
            ?: return@post call.respond(HttpStatusCode.BadRequest, ActivityRefusal("no group", "Say which group to cancel."))
        val by = runCatching { call.attributes[SessionKey] }.getOrNull()?.jellyfinUsername
            ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Not logged in"))
        call.respond(activity.cancelWaiting(id, group, by) ?: return@post call.respond(HttpStatusCode.NotFound))
    }
}
