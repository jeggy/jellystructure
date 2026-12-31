package dev.jellystructure.media

import dev.jellystructure.model.fileDurationMs
import dev.jellystructure.arr.ArrRescanService
import dev.jellystructure.arr.SonarrEnrichService
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.FileCheckSteps
import dev.jellystructure.config.PipelineStep
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.config.processingSteps
import dev.jellystructure.imdb.ImdbClient
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.log.Logger
import dev.jellystructure.log.RunContext
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.needsRecommendationSignals
import dev.jellystructure.music.MusicStepProgress
import dev.jellystructure.nfo.NfoWriter
import dev.jellystructure.nowEpochSec
import dev.jellystructure.server.routes.fireWebhook
import dev.jellystructure.server.routes.runScan
import kotlin.concurrent.AtomicInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Phase 175 — what a [runPipeline] call is processing: the whole library (optionally scoped to one
 * Jellyfin library, optionally resuming a cancelled run), or exactly one already-scanned item (the
 * realtime/webhook ingest path — the caller has already done the equivalent of `scan_files`/`pull_tmdb`
 * for it via [Scanner.scanItem], so [runPipeline] only runs the steps after those two for it). The
 * freshness/cooldown filter only ever applies to [Library] — a [SingleItem] run exists specifically
 * because that one item just changed, so "is it due for a periodic recheck" doesn't apply (see
 * FreshnessFilter.kt).
 */
sealed interface RunTarget {
    data class Library(val libraryJellyfinId: String? = null, val resumeSkipIds: Set<String> = emptySet()) : RunTarget
    /** [known]: the title was already in the store before this run (DEB-5479, FR-6) — a run of it that writes nothing sends no closing refresh. */
    data class SingleItem(val item: MediaItem, val known: Boolean = false) : RunTarget
}

/** Bundles every collaborator [runPipeline] needs, replacing the long positional parameter list
 *  `executePipeline`/`runScan` used to carry individually. [arrRescan] is nullable — not every server
 *  wiring (e.g. a *arr-less install) has one configured. */
class PipelineDeps(
    val store: MediaStore,
    val scanner: Scanner,
    val broadcaster: WsBroadcaster,
    val configStore: ConfigStore,
    val jellyfinClient: JellyfinClient,
    val scanDispatcher: CoroutineDispatcher,
    val artworkDownloader: ArtworkDownloader,
    val arrRescan: ArrRescanService? = null,
    val sonarrEnrich: SonarrEnrichService? = null,
    val imdbClient: ImdbClient? = null,
    val mediaSegmentStore: MediaSegmentStore,
    val mediaJobQueue: MediaJobQueue,
    // Phase 181 — every RunTarget.Library run converges on Jellyfin's actual catalog (the set-difference
    // sweep, FR-181-1) before the (predictive) freshness filter runs, and retries anything a prior
    // ingest attempt gave up on (the persistent dirty-set, FR-181-5). Required, not defaulted, so a new
    // PipelineDeps construction site can't silently opt out of the backstop this phase exists to add.
    val realtimeIngest: RealtimeIngestService,
    val mediaHistory: MediaHistory,
    val dirtyItemStore: DirtyItemStore,
    // Phase 220 (FR-220-1) — after fetch_artwork writes an item's originals, produce the served
    // variants the TV will ask for (RaviloArtworkService.presize), so the request path is a file read.
    val artworkPresize: (suspend (MediaItem) -> Unit)? = null,
    // Phase 275 — the music library's steps; null where a site builds none (a single-item run never runs them).
    val music: MusicPipeline? = null,
    // DEB-1664 (FR-9) — when each feature last ran; null where a site keeps no such record (a single-item run).
    val processingRuns: ProcessingRuns? = null,
    // DEB-4074 (DEB-4032, FR-3) — re-read after a scan; null where a site keeps none.
    val jellyfinCollections: JellyfinCollections? = null,
)

/** Phase 275 — what the music steps need. Later music phases add their collaborators here. */
class MusicPipeline(
    val scanner: dev.jellystructure.music.MusicScanner,
    val store: dev.jellystructure.music.MusicStore,
    // Phase 276 — the MusicBrainz ladder and every admin action on a match.
    val matcher: dev.jellystructure.music.MusicMatchService,
    // Phase 277 — the files: covers, pictures, biographies, lyrics, NFOs.
    val media: dev.jellystructure.music.MusicMediaService,
    // Phase 280 — the audiobook libraries ride the music steps' run (never a single-item run, run with no film changed).
    val audiobooks: dev.jellystructure.audiobooks.AudiobooksScanner? = null,
    // Phase 292 — a song's version: the panel, the ticks, Metadata → Versions.
    val versions: dev.jellystructure.music.MusicVersionService = dev.jellystructure.music.MusicVersionService(store),
) {
    /** Phase 278 — *Convert…* (set in Main.kt once the seeding guard exists). */
    var convert: dev.jellystructure.music.MusicConvert? = null
    /** Phase 281 — the book editor, suggestions, cover and Save (set in Main.kt once the seeding guard exists). */
    var audiobooksMedia: dev.jellystructure.audiobooks.AudiobooksMediaService? = null
    /** Phase 284 — the one tag writer (set in Main.kt once the seeding guard exists). */
    var tags: dev.jellystructure.music.MusicTagWriter? = null
    /** Phase 305 — `compare_songs` (set in Main.kt: it needs the data directory and fpcalc). */
    var compare: dev.jellystructure.music.MusicCompareSongsStep? = null
}

/**
 * The one place every trigger resolves "what steps actually run" when Settings has no pipeline
 * configured (`cfg.scan.pipeline` empty/all-disabled) — reproduces today's plain-scan behavior
 * (`scan_files` + an unconditional inline TMDB match + gap-fill artwork when enabled), now expressed as
 * steps through the shared engine, so there's no capability regression for admins who never built a
 * pipeline in Settings.
 */
/**
 * Phase 178 §FR-178-4 — "Run anyway": a one-run, not-written-to-config override for a run currently
 * sitting in [awaitPlaybackClear] (matching Phase 154's established "pre-run choice, not a config
 * change" pattern, just applied to a run already waiting rather than one about to start). Deliberately
 * an in-memory set, not persisted — a jobId is only ever meaningful while its run is live.
 */
object PipelineDeferOverride {
    private val mutex = kotlinx.coroutines.sync.Mutex()
    private val forced = mutableSetOf<String>()

    suspend fun runAnyway(jobId: String) = mutex.withLock { forced.add(jobId) }

    /** Consumes the override (at most once per request) — called from [awaitPlaybackClear]'s poll loop. */
    suspend fun consume(jobId: String): Boolean = mutex.withLock { forced.remove(jobId) }
}

/**
 * Phase 178 §FR-178-2 — waits out an active playback before letting a deferrable step/run proceed,
 * broadcasting [JobEvent.Deferred] once when it starts waiting (not on every poll) and [JobEvent.Resumed]
 * once it clears, so the dashboard's ambient dock (FR-178-4) can show "Paused — TV is watching {name}"
 * instead of looking stalled. Governed by `[pipeline] defer_while_playing` (checked by the caller via
 * [deferEligible] — this function doesn't re-read config so a mid-wait config flip takes effect on the
 * NEXT deferral check, not by aborting one already in progress). A no-op (returns immediately) when
 * [deferEligible] is false or nothing is playing.
 * Phase 262 (FR-262-5/FR-262-1) — [stillDefers] is read on EVERY tick now: switching `[scan]
 * defer_while_playing` off releases a run already waiting, the same way it releases a queued job.
 */
private suspend fun awaitPlaybackClear(stillDefers: () -> Boolean, jobId: String, broadcaster: WsBroadcaster, scanTracker: ScanTracker) {
    if (!stillDefers()) return
    if (!dev.jellystructure.tv.isPlaybackActive()) return
    var announced = false
    while (dev.jellystructure.tv.isPlaybackActive()) {
        if (PipelineDeferOverride.consume(jobId)) break  // FR-178-4 "Run anyway"
        if (!stillDefers()) break                        // Phase 262 — the switch was turned off mid-wait
        if (!announced) {
            val devices = dev.jellystructure.tv.activePlaybackDeviceNames()
            Logger.info("Pipeline deferred — TV playing (${devices.joinToString(", ")})", "pipeline")
            broadcaster.broadcast(JobEvent.Deferred(jobId, devices))
            // Bug fix (2026-09-05) — JobEvent.Deferred fires once, live, over the WS. A client that
            // loads/reconnects after this moment (the common case, per phase-178's live incident: this
            // household's kids-show marathons hold a TV "playing" for hours) polled GET /scan/status and
            // saw only a generic RUNNING/0-items state forever, with no way to discover it was waiting on
            // a TV or that "Run anyway" existed. Persisted here so status() can reconstruct it.
            scanTracker.setDeferred(devices)
            announced = true
        }
        delay(2_000L)  // short enough that "Run anyway" feels immediate
    }
    if (announced) {
        scanTracker.clearDeferred()
        broadcaster.broadcast(JobEvent.Resumed(jobId))
    }
}

/** FR-262-1/FR-262-2 — the params of a detect_segments row the pipeline enqueues: the row only says "this is
 *  background work" (`deferWhilePlaying = true`, like the sweeps and the pre-warm); whether it waits is the claim's
 *  decision, reading `scan.defer_while_playing` live. Never the switch's value at run start. */
internal fun segmentJobParams(season: Int? = null): dev.jellystructure.jobs.MediaJobParams =
    dev.jellystructure.jobs.MediaJobParams(segmentSeason = season, deferWhilePlaying = true)

/**
 * DEB-1664 (FR-1, FR-3) — the steps one run executes, taken from the features' switches: every part that is on, in the
 * one dependency order of [dev.jellystructure.config.ProcessingFeatures.ORDER], each with its options. Discovery
 * (`scan_files`) is always the first. There is no built-in list any more: an install with no saved pipeline carries over to
 * the fresh-install features (FR-2.3). A part that depends on a switch elsewhere stays out of a run while that switch is off.
 */
fun effectivePipeline(cfg: AppConfig): List<PipelineStep> =
    cfg.processingSteps().filter { it.enabled }
        .filter { !(it.step == dev.jellystructure.config.MusicSteps.LYRICS && !cfg.music.fetchLyrics) }  // Phase 277 (FR-277-8)
        // Phase 274 (FR-274-1) — no Seerr, no step: absent from runs and from the pre-run dialog, never greyed.
        .filter { it.step != dev.jellystructure.config.SuggestionsStep.STEP || cfg.seerr?.let { s -> s.enabled && s.url.isNotBlank() } == true }

/**
 * Phase 175 — the single execution engine, replacing the old `executePipeline` (Main.kt),
 * `runScan`'s standalone route-level use, and `RealtimeIngestService.runConfiguredSteps` (three
 * independently hand-written step dispatchers). Every trigger — the manual "Scan library"/"Run pipeline"
 * buttons, scan resume, `SCAN_ON_START`, the scheduler, and realtime webhook ingest — now funnels through
 * this one function and one step loop, so a step's behavior can never silently diverge between a bulk
 * run and a single-item run again, and the freshness/cooldown filter (§ FreshnessFilter.kt) is honored
 * uniformly by every [RunTarget.Library] trigger instead of only a configured pipeline run.
 *
 * For [RunTarget.Library], `scan_files` runs (via the existing [runScan] worker-pool implementation,
 * unchanged) to discover/match items, then every other step in [pipeline] runs over the resulting
 * working set through [runPipelineStepPool]. For [RunTarget.SingleItem], the caller ([RealtimeIngestService])
 * has already done the `scan_files`+TMDB-match equivalent via [Scanner.scanItem] — `scan_files` and
 * `pull_tmdb` are always skipped here for that target (re-running `pull_tmdb` would be a wasted second
 * TMDB fetch for the same item in the same run), and `wait`/`notify` are skipped too — a per-webhook
 * 5-minute wait or a notify firing on every single realtime ingest would be actively wrong, not just
 * unimplemented, so this is an explicit rule, not a silent fallthrough.
 */
suspend fun runPipeline(
    target: RunTarget,
    pipeline: List<PipelineStep>,
    jobId: String,
    scanTracker: ScanTracker,
    deps: PipelineDeps,
    fullRun: Boolean = false,
    // Phase 178 §FR-178-2 — true for a scheduled or event-driven (realtime ingest) run; false for an
    // operator-initiated one (a manual click, SCAN_ON_START), which per the phase's invariant is never
    // silently deferred. Gates scan_files' probe-heavy work (the whole run start, for RunTarget.Library)
    // and the fetch_artwork step; detect_segments defers separately at its own queue (see
    // MediaJobParams.deferWhilePlaying / MediaJobQueue.segmentsWorkerLoop).
    deferEligible: Boolean = false,
    // Phase 272 (FR-272-7) — a run someone started (the pre-run dialog, *Run pipeline*): the whole-library
    // recommendations step then builds whatever its cadence says. Scheduled and startup runs keep the cadence.
    byHand: Boolean = false,
    // DEB-2826 (DEB-2823, FR-4.5) — the parts whose AI step a run started by hand asked for (`build_recommendations`, `build_suggestions`).
    // A scheduled run ignores it: the schedule is the ask. A manual run with none asks no AI.
    askAi: Set<String> = emptySet(),
    // DEB-1664 (FR-3.3) — false for a run of whole-library features alone (Music, Audiobooks, Recommendations & suggestions on their
    // own interval): no discovery, no freshness filter, no working set — only the whole-library steps in [pipeline].
    discover: Boolean = true,
): List<MediaItem> {
    val store = deps.store
    val scanner = deps.scanner
    val broadcaster = deps.broadcaster
    val configStore = deps.configStore
    val jellyfinClient = deps.jellyfinClient
    val scanDispatcher = deps.scanDispatcher
    val artworkDownloader = deps.artworkDownloader
    val arrRescan = deps.arrRescan
    val sonarrEnrich = deps.sonarrEnrich
    val imdbClient = deps.imdbClient
    val mediaSegmentStore = deps.mediaSegmentStore
    val mediaJobQueue = deps.mediaJobQueue
    val realtimeIngest = deps.realtimeIngest
    val mediaHistory = deps.mediaHistory
    val dirtyItemStore = deps.dirtyItemStore

    val scanStep = pipeline.firstOrNull { it.step == "scan_files" } ?: PipelineStep(step = "scan_files")
    val runStartSec = nowEpochSec()

    Logger.info("Pipeline starting: ${pipeline.joinToString(" → ") { it.step }}${if (fullRun) " (full — no freshness filter)" else ""}")

    // Bug fix (2026-07-03, preserved verbatim from executePipeline): runScan's own completion
    // (scanTracker.complete(), which resets activeWorkers to 0 and flips running=false) must NOT fire
    // after just the scan_files sub-step — it previously did, so a second click could race to a false
    // "already running" 409 and the Activity page's worker count froze at 0/N for the rest of the run
    // while later steps were still actually going. This function signals completion itself, once, after
    // every step has truly finished (or on the early "nothing to do" return right below).
    // DEB-5709 (FR-2) — set by runScan when a full scan could not read Jellyfin: the run ends as failed and Find is not recorded.
    var scanReadFailed = false
    suspend fun signalPipelineComplete(items: List<MediaItem>) {
        // FR-145-7 — a single-title run signals only its own title (refreshTriggeredTitle below): no
        // whole-library /Library/Refresh, no Finished, no scan_complete, no no-match notification.
        if (target is RunTarget.SingleItem) return
        if (scanTracker.cancelRequested) {
            broadcastCancelledFinished(scanTracker, jobId, items.size) { broadcaster.broadcast(it) }
            return
        }
        scanTracker.complete()
        broadcaster.broadcast(JobEvent.Finished(jobId, items.size, if (scanReadFailed) 1 else 0, scanTracker.queuedSentences()))
        // DEB-5709 (FR-2) — a scan that read nothing found nothing: no Find record (its last run keeps its value and a boot catch-up stays due), no library refresh, no scan_complete.
        if (scanReadFailed) return
        // FR-3.3 — a run of whole-library features alone looked at nothing: no Scan finished, no library refresh (the music steps tell Jellyfin themselves).
        if (!discover) return
        deps.processingRuns?.record(ProcessingFeatures.FIND)
        // DEB-11529 (a-title-shows-its-extras FR-11) — the Library run finds the videos that look like extras; read-only, and a failure never fails the run.
        if (target is RunTarget.Library) ExtrasArrangeService.current?.let { svc -> if (svc.beginScan()) runCatching { svc.scan() } }
        val cfg = configStore.current
        if (cfg.apiKeys.jellyfinUrl.isNotBlank() && cfg.apiKeys.jellyfinToken.isNotBlank()) {
            jellyfinClient.triggerLibraryRefresh(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken)
        }
        if (cfg.behavior.notifyOnScanDone)
            fireWebhook(cfg, """{"event":"scan_complete","jobId":"$jobId","items":${items.size}}""")
        if (cfg.behavior.notifyOnNoMatch) {
            val unmatched = items.count { it.tmdbId == null && it.kind != dev.jellystructure.model.MediaKind.MUSIC_VIDEO && it.kind != dev.jellystructure.model.MediaKind.HOME_VIDEO }
            // FR-275-6 — `unmatched` and the reason to fire stay film/series-only; music rides along as its own count.
            val musicUnmatched = deps.music?.store?.health()?.unmatched ?: 0
            if (unmatched > 0)
                fireWebhook(cfg, """{"event":"no_tmdb_match","jobId":"$jobId","unmatched":$unmatched,"music_unmatched":$musicUnmatched}""")
        }
    }

    // FR-145-7 — the end of a RunTarget.SingleItem run: ONE POST /Items/{id}/Refresh for the triggered title
    // (a series recursively, so its children and rollup are recomputed), unless sync_jellyfin already
    // refreshed that title in this run. Never a /Library/Refresh.
    val syncedByStep = mutableSetOf<String>()
    // DEB-5479 (FR-6): set when a step put a file on disk that Jellyfin has to read (NFO, episode NFO, artwork).
    val wroteFiles = AtomicInt(0)
    val syncedByStepLock = kotlinx.coroutines.sync.Mutex()
    suspend fun refreshTriggeredTitle() {
        if (target !is RunTarget.SingleItem || scanTracker.cancelRequested) return
        if (syncedByStepLock.withLock { syncedByStep.contains(target.item.id) }) return
        if (target.known && wroteFiles.value == 0) return
        val cfg = configStore.current
        if (cfg.apiKeys.jellyfinUrl.isBlank() || cfg.apiKeys.jellyfinToken.isBlank()) return
        val item = store.get(target.item.id) ?: target.item
        val jid = item.jellyfinId?.takeIf { it.isNotBlank() } ?: return
        jellyfinClient.refreshItem(
            cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, jid,
            full = true, recursive = item.kind == dev.jellystructure.model.MediaKind.TV_SHOW,
        )
    }

    val orderedSteps = (if (discover) planOrder(pipeline) else pipeline).map { it.step }   // Phase 265 — the same order GET /api/pipeline/plan answers
    scanTracker.setStepPlan(orderedSteps)
    broadcaster.broadcast(JobEvent.PipelinePlan(jobId, orderedSteps))
    scanTracker.setActiveStep(if (discover) "scan_files" else orderedSteps.firstOrNull())

    // Phase 178 §FR-178-2 — defer the whole run's start (covers scan_files' probe-heavy work, which
    // isn't itself a skippable step — see RunTarget.Library below) rather than starting it only to have
    // it compete with a TV for disk I/O the moment it begins.
    awaitPlaybackClear({ deferEligible && configStore.current.scan.deferWhilePlaying }, jobId, broadcaster, scanTracker)

    val workingSet: List<MediaItem> = when (target) {
        is RunTarget.Library -> if (!discover) emptyList() else {
            // Phase 181 (FR-181-1/FR-181-1a/FR-181-5) — converge on Jellyfin's actual catalog before the
            // (predictive) freshness filter runs, so a title stuck in a slow recheck tier can never fully
            // hide a file Jellyfin already has (the Fjollerne incident this phase exists for). Cheap enough
            // (~0.5s / ~7MB for this library's ~8k items) to run on every Library trigger uniformly,
            // rather than trying to give it its own, separately-reasoned-about cadence.
            runCatching {
                val sweep = sweepJellyfinLibrary(configStore, jellyfinClient, store)
                if (sweep != null) {
                    if (sweep.missingIds.isNotEmpty() || sweep.staleTopLevelIds.isNotEmpty()) {
                        Logger.info(
                            "Library sweep: ${sweep.scannedCount} Jellyfin items scanned, " +
                                "${sweep.missingIds.size} missing, ${sweep.staleTopLevelIds.size} stale",
                            "ingest",
                        )
                    }
                    // DEB-5536 (FR-195-4) — an id backing off is the drain's to retry when due, not the sweep's.
                    val sweepNow = store.nowMs()
                    sweep.missingIds.filterNot { dirtyItemStore.isBackingOff(it, sweepNow) }
                        .forEach { realtimeIngest.enqueue(it) }
                    // FR-181-1a — surfaced for review on the item's own History tab, never auto-removed
                    // (Phase 95's non-destructive invariant).
                    for (staleId in sweep.staleTopLevelIds) {
                        store.resolveByJellyfinId(staleId)?.let { item ->
                            mediaHistory.record(
                                item.id, "jellyfin_missing",
                                "Jellyfin no longer reports this item (jellyfinId=$staleId) — check for a removal or re-import",
                            )
                        }
                    }
                }
                // FR-181-5 — anything a prior ingest attempt exhausted its retries on gets one more try
                // every Library cycle, instead of being forgotten the moment the in-memory retry gave up.
                //
                // Phase 195 (FR-195-1/FR-195-5) — bounded, and deliberately AFTER the sweep's own
                // enqueues above so a genuinely new episode never queues behind the backlog. This used
                // to be `dirtyItemStore.all().forEach { enqueue(it) }`: 117 ids dispatched at once, each
                // fanning out one ffprobe waiter per episode file, into a gate with 12 background
                // permits and a 30 s deadline. Nothing completed, everything was re-marked dirty, and
                // the next cycle did it again — the set had not drained in 12 hours.
                val drainLimit = configStore.current.behavior.scanWorkers.coerceIn(1, 100) * 2
                val now = store.nowMs()
                val dueCount = dirtyItemStore.countDue(now)
                val batch = dirtyItemStore.due(now, drainLimit)
                if (batch.isNotEmpty()) {
                    // No silent caps (Phase 183's own rule): say what was attempted AND what was left,
                    // or a capped pass reads as "we tried everything" when it did not.
                    Logger.info(
                        "Retrying ${batch.size} of $dueCount due previously-failed ingest(s) " +
                            "(${dirtyItemStore.count()} outstanding in total)",
                        "ingest",
                    )
                    batch.forEach { realtimeIngest.enqueue(it) }
                }
            }.onFailure { Logger.warn("Library sweep failed: ${it.message}", "ingest") }
            // Phase 311 (FR-311-3) — leftover work files from a crashed or stopped remux, every Library cycle.
            runCatching { WorkFileSweep.run(configStore.current, store.nowMs() / 1000) }
                .onFailure { Logger.warn("work-file sweep failed: ${it.message}", "jobs") }

            val freshnessFilter = computeFreshnessFilter(scanStep, store, fullRun, target)
            val result = withContext(RunContext(jobId, "scan_files")) {
                runScan(
                    jobId, target.resumeSkipIds, store, scanner, scanTracker, broadcaster,
                    configStore, jellyfinClient, scanDispatcher, target.libraryJellyfinId,
                    freshnessFilter = freshnessFilter, artworkDownloader = null, signalCompletion = false,
                    onReadFailed = { scanReadFailed = true },
                )
            }
            // DEB-11755 (a-title-shows-its-extras FR-2) — a title the freshness filter left out was never read for extras; read the unread ones now.
            if (!scanReadFailed) runCatching { ExtrasBackfill.run(store, scanner, target.libraryJellyfinId) { scanTracker.cancelRequested } }
                .onFailure { if (it is kotlinx.coroutines.CancellationException && !currentCoroutineContext().isActive) throw it; Logger.warn("extras backfill failed: ${it.message}", "scan") }
            sonarrEnrich?.enrichAll()
            result
        }
        // scan_files/pull_tmdb equivalent already done by the caller's Scanner.scanItem() call.
        is RunTarget.SingleItem -> listOf(target.item)
    }

    // Phase 275 — the music steps are whole-library: nothing changing among films is no reason to skip them. DEB-1664 (FR-3.3) — nor the
    // recommendations and suggestions, which have their own interval; the music ones still need the music collaborators.
    // DEB-11301 (159 FR-SEG2-3b) — detect_segments rides along: its outro visit reads every TV item, not the freshness-filtered set.
    val musicSteps = if (target is RunTarget.Library) pipeline.filter {
        it.step == "detect_segments" ||
            dev.jellystructure.config.WholeLibrarySteps.contains(it.step) && (!dev.jellystructure.config.MusicSteps.isMusic(it.step) || deps.music != null)
    } else emptyList()
    if (workingSet.isEmpty() && musicSteps.isEmpty()) {
        Logger.info("Pipeline scan_files: no items in working set, skipping action steps")
        signalPipelineComplete(workingSet)
        return workingSet
    }
    // Only the music steps run when no film/series item is in the working set.
    val stepsToRun = if (workingSet.isEmpty()) musicSteps else pipeline

    Logger.info("Pipeline scan_files complete: ${workingSet.size} items in working set")
    // DEB-9243 (FR-4): pull_tmdb, fetch_artwork, write_nfo, sync_jellyfin, rescan_arr and detect_drift never see a home video.
    // DEB-9433 (FR-3): nor a row of a library kept out of matching that the scan has not yet replaced by its home video.
    val tmdbWorkingSet = workingSet.filter { it.kind != dev.jellystructure.model.MediaKind.HOME_VIDEO && !LibraryMatching.keptOut(it, configStore.current) }

    // Phase 201, 2026-09-13 amendment — the operator asked for MKV structure corruption to be found by
    // the scan that already walks every file, not discovered by a viewer hitting play. Deliberately
    // `store.allItems()`, not `workingSet` — an incremental/freshness-filtered run's working set can be
    // a small subset of the library, and MkvHealthCache.refresh *replaces* its cached map wholesale, so
    // refreshing against only the items just scanned would wipe cache entries for every broken file this
    // run didn't touch. The full-library sweep is the same one the on-demand routes already run and is
    // cheap (FR-201-6: well under a minute for the whole production library). Same
    // runCatching-swallow-and-log posture as sonarrEnrich above it — this must never fail the scan.
    if (discover) runCatching { MkvHealthCache.refresh(store.allItems()) }
        .onFailure { Logger.warn("MKV structure sweep failed: ${it.message}", "scan") }

    val cfg = configStore.current
    // Phase 261 (FR-261-9, dev review item 7) — every pooled step records, per title, that it ran and what came
    // of it; a per-item failure (thrown or timed out) records why. The enqueue-only steps record from the queue.
    val stepRuns = mediaJobQueue.stepRuns   // one store, shared with the queue (every PipelineDeps site gets it)
    fun ran(item: MediaItem, step: String, outcome: String = StepRunStore.OK, detail: String? = null) { stepRuns?.record(item.id, step, outcome, detail) }
    // DEB-11746 (FR-5.2) — a Music part's live count: its real total and the album or artist it is on, at most once a second.
    fun musicProgress(step: String) = MusicStepProgress(
        started = { total -> broadcaster.broadcast(JobEvent.StepStarted(jobId, step, total)) },
        progress = { item, current, total -> broadcaster.broadcast(JobEvent.StepProgress(jobId, step, item, current, total)) },
    )
    fun failedRun(step: String): (MediaItem, Throwable) -> Unit = { item, e -> stepRuns?.record(item.id, step, StepRunStore.FAILED, e.message ?: "failed") }
    try {
    for (step in stepsToRun) {
        if (step.step == "scan_files") continue
        // Phase 275 — a single item's run (a webhook for one film) never touches the music library.
        if (dev.jellystructure.config.MusicSteps.isMusic(step.step) && step !in musicSteps) continue
        // A realtime single-item run already matched TMDB via scanItem() — running pull_tmdb again
        // would be a wasted second fetch for the same item in the same run.
        if (target is RunTarget.SingleItem && step.step == "pull_tmdb") continue
        // Phase 269/274, one list since 303 — a whole-library step; one new download is no reason to rebuild every
        // viewer (the music steps are already skipped above for anything but a Library run with music deps).
        if (target is RunTarget.SingleItem && dev.jellystructure.config.WholeLibrarySteps.contains(step.step)) continue
        // Phase 214 (FR-214-2) — a per-step stop requested for a PREVIOUS step must never leak into this
        // one: reset right before each step starts, not once at the run's own start.
        scanTracker.resetStepStop()
        withContext(RunContext(jobId, step.step)) {
        Logger.info("Pipeline step: ${step.step}")
        // DEB-1664 (FR-9) — the feature this step belongs to ran now, whatever the step goes on to say. A cancelled run records nothing.
        // A whole-library step is measured from when the run began, so an hourly Music is due again at the next hourly look.
        if (!scanTracker.cancelRequested) ProcessingFeatures.featureOfStep(step.step)?.let {
            deps.processingRuns?.record(it, if (dev.jellystructure.config.isWholeLibraryStep(step.step)) runStartSec else nowEpochSec())
        }
        when (step.step) {
            dev.jellystructure.config.MusicSteps.SCAN -> {
                // Phase 275 (FR-275-2) — three paged Jellyfin reads per music library, no file probing.
                val music = deps.music ?: return@withContext
                scanTracker.setActiveStep(step.step)
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, 1))
                val libraryFilter = (target as? RunTarget.Library)?.libraryJellyfinId
                val scanned = runCatching { music.scanner.scan(libraryFilter, musicProgress(step.step)) }
                    .onFailure { Logger.warn("scan_music failed: ${it.message}", "music") }
                    .getOrNull()?.sentence() ?: "failed — see the log"
                // Phase 284 (FR-284-13) — macOS leftovers are removed by every scan.
                val swept = runCatching { dev.jellystructure.music.MacLeftovers.sweep(dev.jellystructure.music.MusicScanner.musicLibraries(configStore.current).map { it.localPath }) }.getOrDefault(0)
                val summary = if (swept > 0) "$scanned · removed $swept macOS leftover file${if (swept == 1) "" else "s"}" else scanned
                Logger.info("scan_music: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            dev.jellystructure.config.MusicSteps.AUDIOBOOKS -> {
                // Phase 280 (FR-280-2) — one paged Jellyfin read per audiobook library, grouped into books by folder.
                val books = deps.music?.audiobooks ?: return@withContext
                scanTracker.setActiveStep(step.step)
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, 1))
                val libraryFilter = (target as? RunTarget.Library)?.libraryJellyfinId
                val scanned = runCatching { books.scan(libraryFilter) }
                    .onFailure { Logger.warn("scan_audiobooks failed: ${it.message}", "audiobooks") }
                    .getOrNull()?.sentence() ?: "failed — see the log"
                // Phase 284 (FR-284-13) — the audiobook folders too.
                val swept = runCatching { dev.jellystructure.music.MacLeftovers.sweep(dev.jellystructure.audiobooks.AudiobooksScanner.audiobookLibraries(configStore.current).map { it.localPath }) }.getOrDefault(0)
                val summary = if (swept > 0) "$scanned · removed $swept macOS leftover file${if (swept == 1) "" else "s"}" else scanned
                Logger.info("scan_audiobooks: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            dev.jellystructure.config.MusicSteps.MATCH -> {
                // Phase 276 (FR-276-3) — one album at a time at MusicBrainz's one request a second; `missing`
                // (the default) retries unmatched albums once a day, `all` refreshes matched ones from their ids.
                val music = deps.music ?: return@withContext
                scanTracker.setActiveStep(step.step)
                val cfgNow = configStore.current
                val summary = if (!cfgNow.musicbrainz.enabled) "MusicBrainz is off in Settings"
                    else if (dev.jellystructure.music.MusicScanner.musicLibraries(cfgNow).isEmpty()) "no music library mapped"
                    else {
                        broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, music.store.health().albums))
                        runCatching { music.matcher.matchAlbums(null, scopeAll = step.scope == "all", progress = musicProgress(step.step)).sentence() }
                            .onFailure { Logger.warn("match_musicbrainz failed: ${it.message}", "music") }
                            .getOrDefault("failed — see the log")
                    }
                Logger.info("match_musicbrainz: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            dev.jellystructure.config.MusicSteps.COMPARE -> {
                // Phase 305 (dev review 5/6/7) — fingerprints of same-titled songs, compared; no network, background
                // process class. A second run only touches new or changed files.
                val music = deps.music ?: return@withContext
                scanTracker.setActiveStep(step.step)
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, 1))
                val cmp = music.compare
                val summary = when {
                    dev.jellystructure.music.MusicScanner.musicLibraries(configStore.current).isEmpty() -> "no music library mapped"
                    cmp == null -> "fpcalc is not available"
                    else -> runCatching { cmp.run(musicProgress(step.step)).sentence() }.onFailure { Logger.warn("compare_songs failed: ${it.message}", "music") }.getOrDefault("failed — see the log")
                }
                Logger.info("compare_songs: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            dev.jellystructure.config.MusicSteps.TAGS -> {
                // Phase 284 (FR-284-2 moment A, FR-284-11) — only while the switch is on, only albums matched since
                // their files were last written; a scan never rewrites what it already wrote.
                val music = deps.music ?: return@withContext
                scanTracker.setActiveStep(step.step)
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, 1))
                val cfgNow = configStore.current
                val writer = music.tags
                val summary = when {
                    dev.jellystructure.music.MusicScanner.musicLibraries(cfgNow).isEmpty() -> "no music library mapped"
                    !cfgNow.music.writeTags -> "tag writing is off in Settings"
                    writer == null || !writer.available() -> "this server has no tagger"
                    else -> runCatching {
                        val due = music.store.snapshot().albums.values.filter { it.missingSince == null && it.matchState == dev.jellystructure.model.MusicMatch.MATCHED && (it.matchedAt ?: 0) > (it.tagsWrittenAt ?: 0) }
                        if (due.isEmpty()) "nothing new to write" else writer.writeDue(due, musicProgress(step.step)).sentence()
                    }.onFailure { Logger.warn("write_tags failed: ${it.message}", "music") }.getOrDefault("failed — see the log")
                }
                Logger.info("write_tags: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            dev.jellystructure.config.MusicSteps.ARTWORK, dev.jellystructure.config.MusicSteps.LYRICS, dev.jellystructure.config.MusicSteps.NFO -> {
                // Phase 277 — covers/pictures/biographies, lyrics sidecars, then the NFOs; each tells Jellyfin
                // about the albums and artists it changed.
                val music = deps.music ?: return@withContext
                scanTracker.setActiveStep(step.step)
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, 1))
                val cfgNow = configStore.current
                val summary = when {
                    dev.jellystructure.music.MusicScanner.musicLibraries(cfgNow).isEmpty() -> "no music library mapped"
                    step.step == dev.jellystructure.config.MusicSteps.LYRICS && !cfgNow.music.fetchLyrics -> "lyrics are off in Settings"
                    else -> runCatching {
                        when (step.step) {
                            dev.jellystructure.config.MusicSteps.ARTWORK -> music.media.fetchArtwork(scopeAll = step.scope == "all", scheduled = true, progress = musicProgress(step.step))
                            dev.jellystructure.config.MusicSteps.LYRICS -> music.media.fetchLyrics(scopeAll = step.scope == "all", progress = musicProgress(step.step))
                            else -> music.media.writeNfos(musicProgress(step.step))
                        }.sentence()
                    }.onFailure { Logger.warn("${step.step} failed: ${it.message}", "music") }.getOrDefault("failed — see the log")
                }
                Logger.info("${step.step}: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            "pull_tmdb" -> {
                // Phase 269 (dev review item 3) — "missing" also means "recommendation signals never
                // fetched" (`keywords == null`; `[]` is TMDB having none), for one pass per title.
                var toProcess = if (step.scope == "all") tmdbWorkingSet
                    else tmdbWorkingSet.filter { it.tmdbId == null || it.needsRecommendationSignals() }
                // Phase 269 (FR-269-3a) — plus a bounded batch of titles the freshness filter kept out that
                // still lack signals, on a whole-library run, so the backfill is not months long. Either scope:
                // `all` re-pulls the whole WORKING SET, which is still only what the freshness filter let in.
                if (target is RunTarget.Library && target.libraryJellyfinId == null) {
                    val extra = SignalsBackfill.pick(store.allItems().filter { !LibraryMatching.keptOut(it, configStore.current) }, tmdbWorkingSet)   // DEB-9433 (FR-3)
                    if (extra.items.isNotEmpty()) {
                        Logger.info("pull_tmdb: +${extra.items.size} for recommendation signals (${extra.remaining} still to fetch)")
                        toProcess = toProcess + extra.items
                    }
                }
                Logger.info("pull_tmdb: ${toProcess.size} items (scope=${step.scope})")
                runPipelineStepPool(
                    jobId, step.step, toProcess, { pipelineStepConcurrency(step.step, configStore.current.behavior.scanWorkers) },
                    scanTracker, broadcaster, labelOf = { it.title }, onItemFailure = failedRun(step.step),
                ) { item, _ -> PipelineStepOps.pullTmdb(item, scanner, store, dirtyItemStore); ran(item, step.step) }
            }
            "fetch_artwork" -> {
                // Phase 178 §FR-178-2 — re-checked here (not just at the run's start above): playback
                // may have started after this run began but before its turn came.
                awaitPlaybackClear({ deferEligible && configStore.current.scan.deferWhilePlaying }, jobId, broadcaster, scanTracker)
                val toProcess = if (step.scope == "all") tmdbWorkingSet
                    else tmdbWorkingSet.filter { artworkDownloader.isArtworkIncomplete(it) }
                Logger.info("fetch_artwork: ${toProcess.size} items (scope=${step.scope})")
                runPipelineStepPool(
                    jobId, step.step, toProcess, { pipelineStepConcurrency(step.step, configStore.current.behavior.scanWorkers) },
                    scanTracker, broadcaster, labelOf = { it.title }, onItemFailure = failedRun(step.step),
                ) { item, _ ->
                    if (PipelineStepOps.fetchArtwork(item, store, artworkDownloader)) wroteFiles.value = 1
                    ran(item, step.step)
                    // Phase 220 (FR-220-1) — pre-size in the same step, on the same (background) gate.
                    deps.artworkPresize?.let { presize -> runCatching { presize(store.get(item.id) ?: item) }.onFailure { Logger.warn("fetch_artwork: presize failed for ${item.id}: ${it.message}", "tv-image") } }
                }
            }
            "prewarm_subtitles" -> {
                // Phase 213 — enqueue-only, same shape as detect_segments below: the actual extraction
                // runs on MediaJobQueue's subtitles queue, off this run's critical path. No
                // awaitPlaybackClear here (removed, not kept) — with the queue's own per-stream playback
                // check (PipelineStepOps.prewarmSubtitles) the deferral is continuous and per-unit, so a
                // one-shot gate in front of the enqueue would only delay the enqueue while implying a
                // protection the queue now provides properly.
                scanTracker.setActiveStep(step.step)
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, tmdbWorkingSet.size))
                var enqueued = 0
                var deduped = 0
                for (item in tmdbWorkingSet) {
                    // Phase 214 (FR-214-2) — see the identical check in detect_segments above.
                    if (scanTracker.stepStopRequested) break
                    if (item.kind == dev.jellystructure.model.MediaKind.MUSIC_VIDEO || item.kind == dev.jellystructure.model.MediaKind.HOME_VIDEO) continue
                    // DEB-2205 (FR-6) — the extraction reads the file on this server's disk; it no longer needs Jellyfin.
                    // deferWhilePlaying = true regardless of trigger kind (FR-213-2) — pre-warming is
                    // never urgent enough to be worth stalling a live film for; an operator who genuinely
                    // wants it now still has "Run anyway" (FR-178-4).
                    val result = mediaJobQueue.enqueueSubtitles(item.id, item.title, dev.jellystructure.jobs.MediaJobParams(deferWhilePlaying = true))
                    if (result.deduped) deduped++ else { enqueued++; scanTracker.noteQueued(ProcessingFeatures.SUBTITLES, "title", "titles", 1) }
                }
                val summary = "enqueued $enqueued subtitle pre-warm job${if (enqueued == 1) "" else "s"}" +
                    (if (deduped > 0) " ($deduped already queued)" else "") +
                    (if (scanTracker.stepStopRequested) " — stopped early" else "")
                Logger.info("prewarm_subtitles: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            "write_nfo" -> {
                val written = AtomicInt(0)
                val unchanged = AtomicInt(0)
                val foreignSkipped = AtomicInt(0)
                // A realtime single-item run also (re)writes each of a fresh series' episode NFOs —
                // matches the write-through pushToJellyfin path so an event-ingested series' new
                // episodes get theirs. The bulk run leaves this false (series-only, plus its own
                // unresolved-episode repair pass inside writeNfo), preserving its existing behavior.
                val includeEpisodes = target is RunTarget.SingleItem
                runPipelineStepPool(
                    jobId, step.step, tmdbWorkingSet, { pipelineStepConcurrency(step.step, configStore.current.behavior.scanWorkers) },
                    scanTracker, broadcaster, labelOf = { it.title }, onItemFailure = failedRun(step.step),
                ) { item, _ ->
                    when (PipelineStepOps.writeNfo(
                        item, store, cfg.metadata.ageRatingCascade,
                        allowForeign = step.overwrite || cfg.behavior.overwriteNfo,
                        includeEpisodes = includeEpisodes,
                    )) {
                        PipelineStepOps.NfoResult.WRITTEN -> { written.incrementAndGet(); wroteFiles.value = 1; ran(item, step.step, StepRunStore.CHANGED, "NFO written") }
                        PipelineStepOps.NfoResult.UNCHANGED -> { unchanged.incrementAndGet(); ran(item, step.step) }
                        PipelineStepOps.NfoResult.FOREIGN_SKIPPED -> { foreignSkipped.incrementAndGet(); ran(item, step.step, StepRunStore.SKIPPED, "another tool's NFO is there (overwrite is off)") }
                    }
                }
                Logger.info("write_nfo: ${written.value} written, ${unchanged.value} unchanged" +
                    if (foreignSkipped.value > 0) ", ${foreignSkipped.value} foreign NFO(s) skipped (set overwrite to replace)" else "")
            }
            "sync_jellyfin" -> {
                // Phase 193 (FR-193-2) — was scoped to tmdbWorkingSet ∩ unsynced, but tmdbWorkingSet is the
                // freshness-filtered scan_files output (bounding the EXPENSIVE work: probing files,
                // calling TMDB). An item this pipeline already wrote an NFO for and never synced isn't
                // speculative extra work — it's the completion of work already begun, and shouldn't wait
                // up to 6 months for a freshness window that has nothing to do with it. Bounded by
                // construction: this set can only contain items a previous run's write_nfo already
                // touched, and each item leaves it the moment its refresh succeeds.
                val toSync = store.allItems().filter { it.kind != dev.jellystructure.model.MediaKind.HOME_VIDEO && !LibraryMatching.keptOut(it, configStore.current) && (it.nfoWrittenAt ?: 0L) > (it.jfSyncedAt ?: 0L) && !it.jellyfinId.isNullOrBlank() }
                val jellyfinReady = cfg.apiKeys.jellyfinUrl.isNotBlank() && cfg.apiKeys.jellyfinToken.isNotBlank()
                Logger.info("sync_jellyfin: ${toSync.size} item(s) have unsynced NFO changes (library-wide, not just this run's working set)")
                runPipelineStepPool(
                    jobId, step.step, if (jellyfinReady) toSync else emptyList(),
                    { pipelineStepConcurrency(step.step, configStore.current.behavior.scanWorkers) }, scanTracker, broadcaster, labelOf = { it.title },
                    onItemFailure = failedRun(step.step),
                ) { item, _ -> if (PipelineStepOps.syncJellyfin(item, store, jellyfinClient, cfg)) syncedByStepLock.withLock { syncedByStep.add(item.id) }; ran(item, step.step) }
            }
            "rescan_arr" -> {
                Logger.info("rescan_arr: ${tmdbWorkingSet.size} items")
                if (arrRescan != null) {
                    runPipelineStepPool(
                        jobId, step.step, tmdbWorkingSet, { pipelineStepConcurrency(step.step, configStore.current.behavior.scanWorkers) },
                        scanTracker, broadcaster, labelOf = { it.title }, onItemFailure = failedRun(step.step),
                    ) { item, _ -> arrRescan.nudge(item); ran(item, step.step) }
                } else {
                    scanTracker.setActiveStep(step.step)
                    broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, 0))
                    broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, "no arr configured"))
                }
            }
            "detect_drift" -> {
                val converged = AtomicInt(0); val nfoStale = AtomicInt(0)
                val jfBehind = AtomicInt(0); val external = AtomicInt(0)
                runPipelineStepPool(
                    jobId, step.step, tmdbWorkingSet, { pipelineStepConcurrency(step.step, configStore.current.behavior.scanWorkers) },
                    scanTracker, broadcaster, labelOf = { it.title }, onItemFailure = failedRun(step.step),
                ) { item, _ ->
                    when (PipelineStepOps.detectDrift(item, store, jellyfinClient, cfg, step.autoReassert)) {
                        PipelineStepOps.DriftOutcome.NFO_STALE -> { nfoStale.incrementAndGet(); ran(item, step.step, detail = "NFO stale") }
                        PipelineStepOps.DriftOutcome.JELLYFIN_BEHIND -> { jfBehind.incrementAndGet(); ran(item, step.step, detail = "Jellyfin behind") }
                        PipelineStepOps.DriftOutcome.EXTERNAL_DRIFT -> { external.incrementAndGet(); ran(item, step.step, detail = "changed outside jellystructure") }
                        PipelineStepOps.DriftOutcome.CONVERGED -> { converged.incrementAndGet(); ran(item, step.step, detail = "in step") }
                    }
                }
                Logger.info("detect_drift: ${converged.value} converged, ${nfoStale.value} NFO stale, ${jfBehind.value} Jellyfin behind" +
                    (if (step.autoReassert) " (auto-reassert attempted)" else "") + ", ${external.value} external drift")
                if (external.value > 0 && cfg.behavior.notifyOnDrift) {
                    runCatching { fireWebhook(cfg, """{"event":"drift_detected","pipeline":true,"items":${external.value}}""") }
                        .onFailure { Logger.warn("detect_drift notify webhook failed: ${it.message}") }
                }
            }
            "detect_segments" -> {
                // Phase 150 → 163 → 164: enqueue-only — detection itself runs on the segments lane
                // (MediaJobQueue), off this run's critical path.
                fun missing(itemId: String, episodeKey: String, episodeNumber: Int) =
                    mediaSegmentStore.getSegment(itemId, episodeKey, episodeNumber, SegmentKind.INTRO) == null ||
                    mediaSegmentStore.getSegment(itemId, episodeKey, episodeNumber, SegmentKind.CREDITS) == null
                // Phase 233 (FR-233-5) — an automatic marker on the wrong side of its file counts as
                // work too, so the scheduled pass repairs the rows earlier detection got wrong. No I/O:
                // stored durations plus the credits-inside-intro test.
                fun implausible(itemId: String, episodeKey: String, episodeNumber: Int, durationMs: Long?, runtimeMinutes: Int?) =
                    PipelineStepOps.holdsImplausible(itemId, episodeKey, episodeNumber, durationMs, mediaSegmentStore, runtimeMinutes)
                // DEB-11089 (159 FR-SEG2-3b) — a season holding an untouched heuristic credits row, with no visit record yet.
                fun outroVisitDue(item: MediaItem, season: Int, eps: List<dev.jellystructure.model.Episode>): Boolean =
                    stepRuns != null && PipelineStepOps.seasonNeedsOutroVisit(item.id, season, eps, mediaSegmentStore, stepRuns.forItem(item.id))
                fun needsDetection(item: MediaItem): Boolean = when (item.kind) {
                    dev.jellystructure.model.MediaKind.MOVIE -> missing(item.id, "", 0) || implausible(item.id, "", 0, item.tracks.fileDurationMs(), item.runtime)
                    dev.jellystructure.model.MediaKind.TV_SHOW -> item.episodes.any {
                        it.partCount == 1 && (missing(item.id, it.filename, it.episodeNumber ?: 0) ||
                            implausible(item.id, it.filename, it.episodeNumber ?: 0, it.tracks.fileDurationMs(), it.runtime ?: item.runtime))
                    } ||
                        item.episodes.filter { it.partCount == 1 }.groupBy { it.seasonNumber ?: 0 }.any { (season, eps) -> outroVisitDue(item, season, eps) }
                    dev.jellystructure.model.MediaKind.MUSIC_VIDEO, dev.jellystructure.model.MediaKind.HOME_VIDEO -> false
                }
                val toProcess = if (step.scope == "all") workingSet else workingSet.filter { needsDetection(it) }
                // DEB-11301 (159 FR-SEG2-3b) — on a Library run the outro visit is offered to every qualifying season
                // in the store, not only those of series the freshness filter let into the working set.
                val workingIds = workingSet.mapTo(HashSet()) { it.id }
                val outroOnly = if (target is RunTarget.Library && stepRuns != null)
                    PipelineStepOps.outroVisitCandidates(store.allItems().filter { it.id !in workingIds }, mediaSegmentStore) { stepRuns.forItem(it) }
                else emptyList()
                scanTracker.setActiveStep(step.step)
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, toProcess.size))

                var enqueued = 0
                var deduped = 0
                for (item in toProcess) {
                    // Phase 214 (FR-214-2) — an enqueue-only step has no worker pool for
                    // runPipelineStepPool's own check to guard, so it needs its own: stop ADDING more
                    // enqueue work once a per-step stop is requested. Rows already enqueued stand — the
                    // subtitles/segments queue's own per-job cancel (Jobs & workers) is how those stop.
                    if (scanTracker.stepStopRequested) break
                    when (item.kind) {
                        dev.jellystructure.model.MediaKind.MOVIE -> {
                            // FR-262-1 — the row says "this is background work"; the claim reads the household
                            // switch live. (The segment editor's "detect again" never goes through this path.)
                            val result = mediaJobQueue.enqueueSegments(
                                "segments_movie", item.id, item.title,
                                segmentJobParams(), 1, "seg:movie:${item.id}",
                            )
                            if (result.deduped) deduped++ else { enqueued++; scanTracker.noteQueued(ProcessingFeatures.SEGMENTS, "film", "films", 1) }
                        }
                        dev.jellystructure.model.MediaKind.TV_SHOW -> {
                            val seasons = item.episodes.filter { it.partCount == 1 }.groupBy { it.seasonNumber ?: 0 }
                            for ((season, eps) in seasons) {
                                if (step.scope != "all" && eps.none {
                                        missing(item.id, it.filename, it.episodeNumber ?: 0) ||
                                            implausible(item.id, it.filename, it.episodeNumber ?: 0, it.tracks.fileDurationMs(), it.runtime ?: item.runtime)
                                    } && !outroVisitDue(item, season, eps)) continue
                                val result = mediaJobQueue.enqueueSegments(
                                    "segments_season", item.id, "${item.title} S${season.toString().padStart(2, '0')}",
                                    segmentJobParams(season), eps.size,
                                    "seg:season:${item.id}:$season",
                                )
                                if (result.deduped) deduped++ else { enqueued++; scanTracker.noteQueued(ProcessingFeatures.SEGMENTS, "episode", "episodes", eps.size) }
                            }
                        }
                        dev.jellystructure.model.MediaKind.MUSIC_VIDEO, dev.jellystructure.model.MediaKind.HOME_VIDEO -> {}
                    }
                }
                for (c in outroOnly) {
                    if (scanTracker.stepStopRequested) break
                    val result = mediaJobQueue.enqueueSegments(
                        "segments_season", c.item.id, "${c.item.title} S${c.season.toString().padStart(2, '0')}",
                        segmentJobParams(c.season), c.episodes.size,
                        "seg:season:${c.item.id}:${c.season}",
                    )
                    if (result.deduped) deduped++ else { enqueued++; scanTracker.noteQueued(ProcessingFeatures.SEGMENTS, "episode", "episodes", c.episodes.size) }
                }
                val summary = "enqueued $enqueued detection job${if (enqueued == 1) "" else "s"}" +
                    (if (deduped > 0) " ($deduped already queued)" else "") +
                    (if (scanTracker.stepStopRequested) " — stopped early" else "")
                Logger.info("detect_segments: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            "sync_imdb_ratings" -> {
                val toSync = workingSet.filter { !it.imdbId.isNullOrBlank() && !LibraryMatching.keptOut(it, configStore.current) }   // DEB-9433 (FR-3)
                Logger.info("sync_imdb_ratings: ${toSync.size} of ${workingSet.size} items have an IMDb id")
                val updated = AtomicInt(0)
                runPipelineStepPool(
                    jobId, step.step, toSync, { pipelineStepConcurrency(step.step, configStore.current.behavior.scanWorkers) },
                    scanTracker, broadcaster, labelOf = { it.title }, onItemFailure = failedRun(step.step),
                ) { item, _ ->
                    if (PipelineStepOps.syncImdb(item, store, imdbClient)) { updated.incrementAndGet(); ran(item, step.step, StepRunStore.CHANGED, "rating updated") }
                    else ran(item, step.step)
                    delay(250)
                }
                Logger.info("sync_imdb_ratings: ${updated.value} of ${toSync.size} ratings updated")
            }
            FileCheckSteps.VERIFY, FileCheckSteps.LENGTHS, FileCheckSteps.SUBTITLES, FileCheckSteps.AVSYNC -> {
                // Phase 261 (FR-261-3/8, dev review item 5) — enqueue-only, like detect_segments: one row per due
                // file on the segments queue. A Library run reads the WHOLE library, not the scan's freshness-
                // filtered working set (a file's cadence is its own); a SingleItem run — realtime ingest of a
                // new download — is the "checked the moment it is ingested" path, the file having no result yet.
                scanTracker.setActiveStep(step.step)
                val items = if (target is RunTarget.SingleItem) workingSet else store.allItems()
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, items.size))
                val pass = mediaJobQueue.enqueueDueFileChecks(step, items) { scanTracker.stepStopRequested }
                scanTracker.noteQueued(if (step.step == FileCheckSteps.SUBTITLES) ProcessingFeatures.SUBTITLES else ProcessingFeatures.HEALTH, "file", "files", pass.queued)
                val noun = when (step.step) {
                    FileCheckSteps.VERIFY -> "verification"
                    FileCheckSteps.SUBTITLES -> "a subtitle check"
                    FileCheckSteps.AVSYNC -> "an A/V sync check"
                    else -> "a track-length check"
                }
                val summary = "${pass.queued} file${if (pass.queued == 1) "" else "s"} queued for $noun" +
                    (if (pass.queued > 0) " (${pass.newOrChanged} new or changed, ${pass.byCadence} due by cadence)" else "") +
                    (if (pass.alreadyQueued > 0) " · ${pass.alreadyQueued} already queued" else "") +
                    (if (pass.stoppedEarly) " — stopped early" else "")
                Logger.info("${step.step}: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            dev.jellystructure.config.RecommendationsStep.STEP -> {
                // Phase 269 (FR-269-8 (1), dev review item 6) — once per run, at most once per cadence. The
                // last build is the newest `starter_list.built_at`, which every full build writes.
                scanTracker.setActiveStep(step.step)
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, 1))
                val service = dev.jellystructure.tv.RecommendationService.current
                val last = service?.lastBuiltAt()
                val now = dev.jellystructure.tv.RecommendationService.nowSec()
                // DEB-4387 (FR-2.3, FR-5) — due by the part's own schedule, the one rule every setting uses.
                val summary = when {
                    service == null -> "not available"
                    !ProcessingSchedule.partDue(configStore.current, step.step, last, now, byHand) -> "not due — built ${(now - (last ?: now)) / 3600} h ago, next by schedule"
                    byHand -> runCatching { "rebuilt (started by hand): " + service.buildAll(dev.jellystructure.tv.RecommendationService.REASON_RUN_BY_HAND, askAi = step.step in askAi, ignoreQuiet = step.step in askAi) }
                        .getOrElse { Logger.warn("build_recommendations failed: ${it.message}", "pipeline"); "failed: ${it.message}" }
                    else -> runCatching { "rebuilt: " + service.buildAll() }
                        .getOrElse { Logger.warn("build_recommendations failed: ${it.message}", "pipeline"); "failed: ${it.message}" }
                }
                Logger.info("build_recommendations: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
            dev.jellystructure.config.SuggestionsStep.STEP -> {
                // Phase 274 (FR-274-7) — once per run, at most once per cadence; a run started by hand builds.
                scanTracker.setActiveStep(step.step)
                broadcaster.broadcast(JobEvent.StepStarted(jobId, step.step, 1))
                val service = dev.jellystructure.suggestions.SuggestionService.current
                val last = service?.lastBuiltAt()
                val now = dev.jellystructure.suggestions.SuggestionService.nowSec()
                val summary = when {
                    service == null -> "not available"
                    !ProcessingSchedule.partDue(configStore.current, step.step, last, now, byHand) -> "not due — built ${(now - (last ?: now)) / 3600} h ago, next by schedule"
                    else -> runCatching { "built: " + service.build(if (byHand) dev.jellystructure.tv.RecommendationService.REASON_RUN_BY_HAND else dev.jellystructure.suggestions.SuggestionService.REASON_WEEKLY, askAi = !byHand || step.step in askAi, ignoreQuiet = byHand && step.step in askAi) }
                        .getOrElse { Logger.warn("build_suggestions failed: ${it.message}", "pipeline"); "failed: ${it.message}" }
                }
                Logger.info("build_suggestions: $summary", "pipeline")
                broadcaster.broadcast(JobEvent.StepFinished(jobId, step.step, summary))
            }
        }
        }
    }
    Logger.info("Pipeline complete — ${workingSet.size} items processed")
    } finally {
        signalPipelineComplete(workingSet)
        refreshTriggeredTitle()
    }
    return workingSet
}
