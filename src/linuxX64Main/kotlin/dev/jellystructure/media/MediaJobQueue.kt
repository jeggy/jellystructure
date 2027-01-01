package dev.jellystructure.media

import dev.jellystructure.arr.ArrRescanService
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.PipelineStep
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.Media_job
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.jobs.LaneSummary
import dev.jellystructure.jobs.MediaJobParams
import dev.jellystructure.jobs.MediaJobSnapshot
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.log.Logger
import dev.jellystructure.log.RunContext
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.TrackKind
import dev.jellystructure.resolver.LanguageResolver
import dev.jellystructure.resolver.primaryAudioLanguage
import dev.jellystructure.torrent.SeedingCheckResult
import dev.jellystructure.torrent.SeedingGuard
import kotlin.concurrent.Volatile
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import platform.posix.fgets
import platform.posix.pclose
import platform.posix.popen

/**
 * Phase 109 — a persistent job queue for heavy media edits (ffmpeg remuxes: track reorder/remove) and,
 * since Phase 164/213, background detection/pre-warm work that was previously inline in the pipeline.
 * Applying a track edit used to run ffmpeg *inline on the request thread*, occupying a Ktor CIO worker
 * for the whole remux (minutes for 4K) and starving the server under any concurrent traffic. Enqueue
 * returns immediately; a worker pool drains the queue so the request path, and the server's own
 * responsiveness, are never blocked by ffmpeg.
 *
 * Phase 213 — three named FIFO queues (`media`, `segments`, `subtitles`) share ONE configurable worker
 * pool (`behavior.job_workers`, 1–3) instead of each sizing its own concurrency independently. The rule
 * that keeps this safe: **a queue may never have more than one worker actively drawing from it at a
 * time.** That single rule reproduces exactly what the old, independently-dispatched media lane's FIFO-1
 * dispatcher guaranteed — no two `reorder`/`remove`/`mkv_layout_repair` jobs can ever race the same
 * file's shared temp path — without needing a dedicated dispatcher to get it. See [start]/[claimNext]
 * and the phase-213 spec's FR-213-1.
 *
 * The bulk-reorder wizard (Phase 96) already runs off-request via its own `appScope.launch`; rather
 * than re-architect its well-exercised per-episode logic into individual queue rows, it registers one
 * `media_job` row for visibility on the Jobs page and takes [acquireBulkSlot] before starting — occupying
 * the `media` queue for its duration, the same mutual-exclusion a single-file reorder/remove job gets, so
 * a bulk run and a single-file edit can never remux in parallel and double the disk I/O. It has never
 * blocked `segments`/`subtitles` and still doesn't.
 */
/** Phase 164 — [enqueueSegments]'s/[enqueueSubtitles]'s return: the snapshot plus whether this call
 *  actually inserted a new row or found an existing active one under the same dedupe key instead. Shared
 *  by both read-only queues (Phase 213 added the second use) since the shape is identical. */
data class SegmentEnqueueResult(val snapshot: MediaJobSnapshot, val deduped: Boolean)

/** Phase 213 (FR-213-7) — surfaced on `GET /api/health` as a `job_queues` block: the shared pool's own
 *  occupancy plus per-queue counts, so the state that mattered during the 2026-09-15 incident (ten
 *  extractions jellystructure's own gates reported as idle) is at least reportable. Not a claim to
 *  measure Jellyfin-side cost — only the count of outstanding requests jellystructure itself issued. */
data class JobQueueHealth(
    val configuredWorkers: Int,
    val activeWorkers: Int,
    val mediaQueued: Int,
    val segmentsQueued: Int,
    val subtitlesQueued: Int,
    val subtitlesDeferredByPlayback: Boolean,
    val subtitlesLastFailure: String?,
    // Phase 213's 2026-10-13 amendment (FR-213-8, as restated the same day) — per lane, when it last
    // finished anything and how long its running row has been held. Additive, like every other key in this
    // block: a reader that does not know the new fields is unaffected, which `/api/health` needs because
    // more than the admin reads it. No threshold and no `stalled` flag — what counts as too long differs by
    // three orders of magnitude between a `segments_season` (hours, legitimately) and an A/V sync
    // measurement (~8 s) — and the top-level `ok` is deliberately not flipped by any of these: that is
    // prod-visible and the owner's call.
    //
    // `*_completed_ago_s` is the primary one. It answers the sentence the amendment names as the
    // deliverable — "nothing has completed on this lane since 02:39" — in one request instead of a
    // hand-join against each check's result table, and it is honest under an in-place re-queue, because a
    // row that cycles completes nothing. Null = this lane has completed nothing within the 14 days
    // `pruneOld` keeps.
    val mediaCompletedAgoS: Int? = null,
    val segmentsCompletedAgoS: Int? = null,
    val subtitlesCompletedAgoS: Int? = null,
    val avsyncCompletedAgoS: Int? = null,
    // `*_running_for_s` is the secondary one: right for the case it reads right — one long job, a
    // `segments_season` legitimately running for hours — and near zero for a row that re-queues itself in
    // place, because `markRunning` re-stamps `started_at` on every claim. Both are kept; neither is enough
    // alone. Null where that lane has nothing running.
    val mediaRunningForS: Int? = null,
    val segmentsRunningForS: Int? = null,
    val subtitlesRunningForS: Int? = null,
    val avsyncRunningForS: Int? = null,
    // Phase 317 gave the queue a fourth lane and never gave it a count. "4 079 queued, nothing completed
    // for 4 h 34 min" is the whole of DEB-897 in one reading, and before this neither half of it was here.
    val avsyncQueued: Int = 0,
) {
    fun toJson(): String =
        """{"configured_workers":$configuredWorkers,"active_workers":$activeWorkers,""" +
            """"media_queued":$mediaQueued,"segments_queued":$segmentsQueued,"subtitles_queued":$subtitlesQueued,""" +
            """"subtitles_deferred_by_playback":$subtitlesDeferredByPlayback,""" +
            """"subtitles_last_failure":${subtitlesLastFailure?.let { "\"" + it.replace("\"", "'").replace("\n", " ") + "\"" } ?: "null"},""" +
            """"avsync_queued":$avsyncQueued,""" +
            """"media_completed_ago_s":${mediaCompletedAgoS ?: "null"},"segments_completed_ago_s":${segmentsCompletedAgoS ?: "null"},""" +
            """"subtitles_completed_ago_s":${subtitlesCompletedAgoS ?: "null"},"avsync_completed_ago_s":${avsyncCompletedAgoS ?: "null"},""" +
            """"media_running_for_s":${mediaRunningForS ?: "null"},"segments_running_for_s":${segmentsRunningForS ?: "null"},""" +
            """"subtitles_running_for_s":${subtitlesRunningForS ?: "null"},"avsync_running_for_s":${avsyncRunningForS ?: "null"}}"""
}

/** Phase 222 (FR-222-6) — one envelope byte per second of audio: 2 700 bytes for a 45-minute episode,
 *  fine enough for the ±60 s strip the operator judges a boundary on. */
private const val WAVEFORM_BUCKET_MS = 1_000L
/** DEB-3637 (FR-4) — the verify backfill puts files played within this many days first. */
private const val RECENT_PLAY_DAYS = 30L

/**
 * Phase 317's 2026-10-13 fourth amendment (FR-317-29) — when a lane that is answered `503` for ever stops
 * waiting and fails the row it is holding.
 *
 * Its own object, and pure, because the whole of DEB-897 was that this decision did not exist anywhere:
 * one row re-queued itself in place every ~21 s for four hours against a sidecar whose lock a hung decode
 * had latched, pinning the lane's one worker so none of the other 4 079 rows could be claimed — and
 * failing nothing, anywhere. The wait itself is right (FR-317-8: the lane *is* the queue, and waiting in
 * place is what busy should cost). What is added here is an end to it.
 */
internal object AvSyncBusyGiveUp {
    /** Consecutive busy answers for the same row before it fails — roughly ten minutes at the sidecar's
     *  own 20 s `retry_after_s`. A constant and not a config key: FR-317-29 settles that the new bounds
     *  are the sidecar's environment and the backend's cap is a number in the code. */
    const val AFTER = 30

    /** The sidecar's `AVSYNC_MEASURE_MAX_S` default (FR-317-27), mirrored: a `busy_for_s` past it cannot
     *  be a measurement still in progress, because the sidecar's own ceiling would have ended it. Mirrored
     *  rather than read, because `/health` reports how long it has been busy and not what its ceiling is.
     *  An operator who raises that env past this makes us give up on a run the sidecar would still have
     *  finished; one who lowers it only makes us more patient than we need to be. A measurement is ~8 s,
     *  so either way this is a backstop and never a schedule. */
    const val WEDGED_AFTER_S = 900

    /**
     * Why this row must fail now, or null to wait out another `retry_after_s`.
     *
     * [busyForS] is FR-317-28's `/health` field and **absent means unknown**, never zero: an older sidecar
     * image against a newer backend is the normal deployment order here, and then the count is all we
     * have. Where it is there and past [WEDGED_AFTER_S] the sidecar is wedged by definition, and the first
     * answer is enough — there is nothing a thirty-answer wait could still learn.
     */
    fun reason(consecutive: Int, waitedS: Long, busyForS: Int?): String? = when {
        busyForS != null && busyForS > WEDGED_AFTER_S ->
            "the sidecar never became free — it has been busy for ${busyForS / 60} min, past the " +
                "${WEDGED_AFTER_S / 60} min one measurement may take, so it is wedged rather than working"
        consecutive >= AFTER -> "the sidecar never became free (busy ${spell(waitedS)})"
        else -> null
    }

    /** Minutes once there are two of them; seconds below that, so a cap reached faster than the sidecar's
     *  own cadence (a test, or a `retry_after_s` of 1) still reads as the truth rather than as "0 min". */
    private fun spell(waitedS: Long): String = if (waitedS >= 120) "${(waitedS + 30) / 60} min" else "$waitedS s"
}

class MediaJobQueue(
    private val db: JellystructureDb,
    private val store: MediaStore,
    private val broadcaster: WsBroadcaster,
    private val jellyfinClient: JellyfinClient,
    private val configStore: ConfigStore,
    private val mediaHistory: MediaHistory,
    private val seedingGuard: SeedingGuard,
    private val arrRescan: ArrRescanService?,
    private val appScope: CoroutineScope,
    // Phase 164 — the segments queue's own dependencies. Nullable so this class stays constructible
    // (and the media queue fully functional) in any test/bootstrap context that doesn't wire segments.
    private val segmentStore: MediaSegmentStore? = null,
    private val fingerprintService: FingerprintService? = null,
    // Phase 220 (FR-220-4) — the TV image cache the one-time backfill fills.
    private val artworkService: dev.jellystructure.tv.RaviloArtworkService? = null,
    // Phase 254 — deep checks (segments queue) and replace-from-source repairs (media queue).
    private val fileIntegrity: FileIntegrityService? = null,
    // Phase 255 — the coverage sweep and the title check's second half.
    private val trackCoverage: TrackCoverageService? = null,
    // Phase 273 (FR-273-8) — the third per-file check; null in tests and contexts that build no subtitle check.
    private val subtitleChecks: dev.jellystructure.subtitles.SubtitleCheckService? = null,
    // Phase 317 (FR-317-8) — the fourth, on its own lane and its own worker.
    private val avSync: AvSyncService? = null,
    // DEB-2205 (FR-6) — the embedded text subtitles' WebVTT cache the subtitles lane fills; null in tests that run no such job.
    private val embeddedSubtitles: dev.jellystructure.tv.EmbeddedSubtitleCache? = null,
    // Phase 261 (FR-261-9) — the enqueue-only steps' per-title record, written when their job finishes.
    val stepRuns: StepRunStore? = null,
    // DEB-5537 (FR-1) — failures that will repeat, so the scheduled pass stops asking for them every hour.
    private val knownFailures: KnownFailures = KnownFailures(db),
    // DEB-10765 (DEB-10754 FR-3) — the owner's audio edition labels; the editor's reorder, removal and language rewrites carry them to the tracks' new places.
    val audioEditions: AudioEditionStore? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Phase 278 (FR-278-7) — the music library's *Convert…* job body, set once music is wired (Main.kt). Takes the
     *  job's owner id, the files, a per-file progress callback and the cancel flag; returns null or why it failed. */
    var audioConverter: (suspend (String, List<String>, suspend (Int) -> Unit, () -> Boolean) -> String?)? = null

    /** Phase 314 — the file-fix job body (FileFixService.runJob), set once it is wired (Main.kt): path, kind, the
     *  cancel flag, a progress callback (percent). */
    var fileFixer: (suspend (String, String, () -> Boolean, (Double) -> Unit) -> dev.jellystructure.filefix.FixOutcome)? = null

    /** Phase 314 — is a file-fix job waiting or running (the service queues one at a time)? */
    fun fileFixJobActive(): Boolean =
        queries.listRunning().executeAsList().any { it.type == FILE_FIX_JOB } || queries.listQueued().executeAsList().any { it.type == FILE_FIX_JOB }

    /** Phase 314 — one file, one kind, on the media lane; waits while a TV plays (and the household defers). */
    suspend fun enqueueFileFix(mediaId: String, label: String, path: String, kind: String): MediaJobSnapshot =
        enqueue(FILE_FIX_JOB, mediaId, label, MediaJobParams(filePath = path, fixKind = kind, deferWhilePlaying = true))

    private suspend fun runFileFix(row: Media_job, params: MediaJobParams): Outcome {
        val fixer = fileFixer ?: return Failure("File fixing is not set up on this server")
        val path = params.filePath ?: return Failure("Missing file")
        val kind = params.fixKind ?: return Failure("Missing kind")
        return when (val r = fixer(path, kind, { cancelRunning }) { pct -> queries.updateProgress(pct, null, 0, null, row.id); kotlinx.coroutines.runBlocking { broadcastSnapshot(row.id) } }) {
            is dev.jellystructure.filefix.FixOutcome.Done -> { runCatching { trackReprobe?.pass(listOf(path)) }; Success }   // DEB-8897 (FR-1) — the fixed file's tracks and stamp
            is dev.jellystructure.filefix.FixOutcome.Skipped -> Success
            is dev.jellystructure.filefix.FixOutcome.Stopped -> Cancelled(r.reason)
            is dev.jellystructure.filefix.FixOutcome.Failed -> Failure(r.reason)
        }
    }

    /**
     * DEB-11781 (DEB-11779, FR-3) — the `av_shift` job body (AvShiftService.run), set once it is wired (Main.kt): the job's
     * title id, what it was computed from, the cancel-or-playback flag and a callback that says the step it has reached.
     */
    var avShifter: (suspend (String, AvShiftJob, () -> Boolean, suspend (String) -> Unit) -> dev.jellystructure.filefix.FixOutcome)? = null

    /** FR-3 — one file on the media lane, `avshift:<path>` the dedupe key, waits while a TV plays (and the household defers). */
    suspend fun enqueueAvShift(mediaId: String, label: String, job: AvShiftJob): SegmentEnqueueResult =
        enqueueDeduped(AV_SHIFT_JOB, mediaId, label, MediaJobParams(deferWhilePlaying = true, avShift = job), 1, avShiftKey(job.path), "media")

    /** FR-1 — the file's queued or running shift, with the step line the server says for it. */
    fun activeAvShift(path: String): AvShiftActive? {
        val row = queries.findByDedupeKeyActive(avShiftKey(path)).executeAsOneOrNull() ?: return null
        if (row.state == "running") return AvShiftActive(true, row.speed?.takeIf { it.isNotBlank() } ?: AvShiftText.STEP_WRITING)
        return AvShiftActive(false, if (row.defer_while_playing != 0L && deferNow()) AvShiftText.STEP_WAITING_PLAYBACK else AvShiftText.STEP_WAITING_TURN)
    }

    /** FR-6 — the newest finished shift of [path] made for this size and mtime, if its own measurement refused it: its
     *  finish time and the job's sentence. */
    fun refusedAvShift(path: String, size: Long, mtime: Long): Pair<Long, String>? {
        val row = queries.recentByDedupeKey(avShiftKey(path), 20L).executeAsList().firstOrNull { r ->
            val job = runCatching { json.decodeFromString(MediaJobParams.serializer(), r.params) }.getOrNull()?.avShift
            job != null && job.size == size && job.mtime == mtime
        } ?: return null
        return if (row.state == "failed" && AvShiftText.isMeasurementRefusal(row.error)) (row.finished_at ?: row.created_at) to row.error!! else null
    }

    /** FR-5 — a shifted file's other per-file checks, due now and queued now at their normal priority. */
    fun queueChecksAfterWrite(item: MediaItem, path: String) {
        val unit = FileCheckSchedule.units(item).firstOrNull { it.path == path } ?: return
        for (type in listOf(FileCheckSchedule.VERIFY_JOB, FileCheckSchedule.LENGTHS_JOB))
            enqueueFileCheck(type, unit, FileCheckSchedule.PRIORITY_NEW, defer = true)
    }

    /** DEB-11782 (FR-7) — an Undo stores no reading: the file's A/V sync check is queued now at its normal priority instead. */
    fun queueAvSyncAfterUndo(item: MediaItem, path: String) {
        val unit = FileCheckSchedule.units(item).firstOrNull { it.path == path } ?: return
        enqueueFileCheck(FileCheckSchedule.AVSYNC_JOB, unit, FileCheckSchedule.PRIORITY_NEW, defer = true)
    }

    private suspend fun runAvShift(row: Media_job, params: MediaJobParams): Outcome {
        val shifter = avShifter ?: return Failure("Shifting audio is not set up on this server")
        val job = params.avShift ?: return Failure("Missing shift")
        val stop = { cancelRunning || yieldsToPlayback(row) }
        return when (val r = shifter(row.media_id, job, stop) { step -> queries.updateProgress(0.0, step, 0, null, row.id); broadcastSnapshot(row.id) }) {
            is dev.jellystructure.filefix.FixOutcome.Done -> { runCatching { trackReprobe?.pass(listOf(job.path)) }; Success }
            is dev.jellystructure.filefix.FixOutcome.Skipped -> Success
            is dev.jellystructure.filefix.FixOutcome.Stopped ->
                if (cancelRunning) Cancelled(r.reason) else Requeue(inPlace = true, reason = r.reason)
            is dev.jellystructure.filefix.FixOutcome.Failed -> Failure(r.reason)
        }
    }

    /** DEB-8897 (FR-1) — the one function that reads a changed file's tracks again; set once it is wired (Main.kt). A job that rewrote a file has it read at once. */
    var trackReprobe: TrackReprobe? = null

    /** DEB-2051 — the AVI→MKV conversion's body and rules, set once it is wired (Main.kt); the routes read it too. */
    var containerConverter: ContainerConverter? = null

    /**
     * DEB-2051 (FR-6) — one `container_convert` job on the media lane for [mediaId]; waits while a TV plays. A job for
     * the title that is already queued or running is returned instead of a second one (a double press, a second tab).
     */
    suspend fun enqueueContainerConversion(mediaId: String, label: String, requested: List<ConversionRequested>): MediaJobSnapshot {
        queries.activeConvertForMedia(mediaId).executeAsOneOrNull()?.let { return toSnapshot(it) }
        return enqueue(ContainerConversion.JOB_TYPE, mediaId, label,
            MediaJobParams(deferWhilePlaying = true, convertLanguages = requested), fileCount = ContainerConversion.STEPS)
    }

    /** DEB-2051 (FR-9) — the title's latest conversion, from its newest job row; null when it never had one. */
    fun latestConversion(mediaId: String): ConversionLatest? = queries.latestConvertForMedia(mediaId).executeAsOneOrNull()?.let {
        val requested = runCatching { json.decodeFromString(MediaJobParams.serializer(), it.params).convertLanguages }.getOrNull().orEmpty()
        ContainerConversion.latestOf(it.id, it.state, it.files_done.toInt(), it.pct, it.speed, it.error, requested)
    }

    /** DEB-2051 (FR-4) — bytes per second of the last three finished remux-class jobs, newest first; the preview's time. */
    suspend fun recentRemuxThroughputs(): List<Double> = queries.recentDoneByTypes(REMUX_CLASS_TYPES, 3).executeAsList().mapNotNull { row ->
        val seconds = (row.finished_at ?: return@mapNotNull null) - (row.started_at ?: return@mapNotNull null)
        if (seconds <= 0L) return@mapNotNull null
        val item = store.resolve(row.media_id) ?: return@mapNotNull null
        val params = runCatching { json.decodeFromString(MediaJobParams.serializer(), row.params) }.getOrNull()
        val path = params?.episodeFilename?.let { f -> item.episodes.firstOrNull { it.filename == f }?.path } ?: item.path
        val bytes = SystemFileSystem.metadataOrNull(Path(path))?.size?.takeIf { it > 0L } ?: return@mapNotNull null
        bytes.toDouble() / seconds
    }

    private val queries get() = db.mediaJobQueries

    // Phase 213 — the shared worker pool. Replaces the old per-lane pair (media's fixed FIFO-1
    // dispatcher, segments' own independent supervisor) with one live-rescaled pool sized by
    // behavior.job_workers, matching runPipelineStepPool's/the old segments supervisor's own
    // live-rescale pattern: a Settings change takes effect on the next dispatch, not a restart.
    private val poolActiveWorkers = kotlin.concurrent.AtomicInt(0)
    private val poolTargetWorkers = kotlin.concurrent.AtomicInt(2)

    // Guards claim-then-mark-running AND occupiedQueues' own mutation — both must be atomic together,
    // or two workers could both observe a queue as free and both claim from it.
    private val claimMutex = kotlinx.coroutines.sync.Mutex()

    // A queue name is present here for exactly as long as one worker is actively running a job claimed
    // from it — THIS is the rule that keeps the merge safe (class doc, FR-213-1). Only ever mutated
    // under claimMutex.
    private val occupiedQueues = mutableSetOf<String>()

    // media queue — identifies the one job (if any) currently running from it, for pkill-based cancel
    // (see cancel()). At most one can ever be running (occupiedQueues' own guarantee), so a single field
    // is still correct — unchanged from the pre-213 media lane.
    @Volatile private var runningJobId: String? = null
    @Volatile private var cancelRunning = false
    @Volatile private var bulkRunning = false
    // Guards the check-then-set on bulkRunning below — two admins submitting a bulk reorder at the same
    // instant must not both observe bulkRunning=false and both start (a plain @Volatile flag alone races).
    private val bulkClaimMutex = kotlinx.coroutines.sync.Mutex()

    // segments/subtitles queues — cooperative cancel (FR-164-5, extended by Phase 213 to subtitles):
    // neither has a temp file to pkill (their ffmpeg calls only ever READ the source file), so
    // cancellation is a per-job-id flag the running worker's isCancelled callback polls between units of
    // work. @Volatile + whole-set replacement (never mutated in place) gives safe publication across
    // worker threads without a mutex on the hot read path.
    @Volatile private var cooperativeCancelledIds: Set<String> = emptySet()

    // Phase 295 (FR-295-2) — rows that stopped for playback wait here instead of being claimed again at once.
    private val parking = PlaybackParking(nowMs = { epochSeconds() * 1000L })

    /** Boots the worker pool: any row left `running` from a prior crash/restart is re-queued (a
     *  media-queue row's temp copy, if any, is simply overwritten or ignored on the retry — the original
     *  file was never touched; a segments/subtitles-queue row is idempotent to re-run outright). */
    fun start() {
        recoverAfterRestart()
        // Phase 182 (FR-182-6) — background work (ffmpeg remuxes, segment detection, subtitle pre-warm),
        // never request-serving; tags this coroutine and everything launched under it so
        // OutboundHttp/ProcessGate reserve interactive capacity it can never consume.
        appScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) { poolSupervisorLoop() }
        // Phase 317 (FR-317-8) — one worker of its own for the `avsync` lane, outside the shared pool.
        appScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) { avSyncWorkerLoop() }
    }

    /** A bulk reorder runs on its own code path, so a restart leaves nobody to run one that was `queued` or
     *  `running`: it is closed `failed` with a reason that says to run it again, never requeued (FR-213-1,
     *  DEB-1674). Everything else that was `running` goes back to `queued` as before. */
    internal fun recoverAfterRestart() {
        queries.failInterruptedBulk(epochSeconds(), BULK_RESTART_ERROR)
        queries.failInterruptedConvert(epochSeconds(), CONVERT_RESTART_ERROR)
        queries.requeueRunning()
    }

    /**
     * Phase 317 (FR-317-8, dev review item 2) — the `avsync` lane's own single worker.
     *
     * Why not the shared pool: its rows are ~8 s of a GPU and three 45 s reads of a spinning disk each,
     * and there are ~9 600 of them. On a shared worker that is one of three held for 22 hours, with
     * segment detection and the subtitle pre-warm behind it. Here it costs the backend one sleeping
     * coroutine and the card the owner set aside for it.
     *
     * It claims nothing unless the check is switched on AND the sidecar answers `/health` AND every
     * library root is visible to it (FR-317-13) — re-asked on a slow heartbeat, so switching the sidecar
     * off stops the sweep without a restart, and starting it resumes it.
     */
    private suspend fun avSyncWorkerLoop() {
        var readyUntilMs = 0L
        var ready = false
        val readinessLog = LaneReadinessLog { Logger.info(it, "jobs") }
        while (true) {
            val service = avSync
            if (service == null || !service.enabled()) { ready = false; readyUntilMs = 0L; readinessLog.note(AvSyncService.LANE_OFF_REASON); delay(10_000); continue }
            if (epochSeconds() * 1000L >= readyUntilMs) {
                // FR-317-16 — `ready()` records its answer in the service, so the Checks card reads the
                // same one THIS heartbeat took (it cannot ask for itself: `ready()` is suspend and `/stat`s
                // a file per library root, and the card renders on every title page).
                ready = service.ready(configStore.current)
                readyUntilMs = epochSeconds() * 1000L + if (ready) 60_000L else 30_000L
                readinessLog.note(service.lastHoldReason)
            }
            if (!ready) { delay(5_000); continue }
            val row = claimMutex.withLock { claimNext(listOf(FileCheckSchedule.AVSYNC_LANE)) }
            if (row == null) { delay(5_000); continue }
            runClaimed(row)
        }
    }

    fun isBusy(): Boolean = bulkRunning || occupiedQueues.isNotEmpty()

    // ── Enqueue / cancel / retry ──────────────────────────────────────────────

    suspend fun enqueue(type: String, mediaId: String, label: String, params: MediaJobParams, fileCount: Int = 1): MediaJobSnapshot {
        val id = "mj-${genId()}"
        queries.insert(id, type, mediaId, label, json.encodeToString(MediaJobParams.serializer(), params), "queued", "admin", epochSeconds(), fileCount.toLong(), "media", null, params.deferWhilePlaying.toLong(), 0L)
        val snap = snapshotOf(id)!!
        broadcaster.broadcast(JobEvent.MediaJobUpdate(snap))
        return snap
    }

    /** Phase 164 (FR-164-1/7) — the segments queue's own enqueue: dedup-aware via the partial unique
     *  index on `dedupe_key` (`media_job_dedupe_active`), not a check-then-insert (two concurrent
     *  enqueues — a pipeline run and an operator clicking "detect again" — must not both observe "not
     *  present" and both insert). A unique-constraint violation on the insert is not an error: it means
     *  this exact work unit is already queued or running, and [SegmentEnqueueResult.deduped] tells the
     *  caller so (the redetect endpoint uses it for "already queued" vs "queued" toast copy). */
    suspend fun enqueueSegments(type: String, mediaId: String, label: String, params: MediaJobParams, fileCount: Int, dedupeKey: String): SegmentEnqueueResult =
        enqueueDeduped(type, mediaId, label, params, fileCount, dedupeKey, "segments")

    /** Phase 213 (FR-213-2) — the subtitles queue's own enqueue: one job per item, always deduplicated
     *  on `(media_id)` via a deterministic `sub:<mediaId>` key so a re-run (another pipeline pass, a
     *  timed-out retry landing while the original is somehow still active) can never stack duplicates. */
    suspend fun enqueueSubtitles(mediaId: String, label: String, params: MediaJobParams): SegmentEnqueueResult =
        enqueueDeduped("prewarm_subtitles", mediaId, label, params, 1, "sub:$mediaId", "subtitles")

    private suspend fun enqueueDeduped(type: String, mediaId: String, label: String, requested: MediaJobParams, fileCount: Int, dedupeKey: String, lane: String): SegmentEnqueueResult {
        // DEB-11744 (FR-8.2) — an Intro & credits job remembers the run that queued it, so its lines are filed under that run when a worker reads it later.
        val params = if (type in SEGMENT_RUN_TYPES && requested.runId == null) requested.copy(runId = currentCoroutineContext()[RunContext]?.runId) else requested
        val id = "mj-${genId()}"
        val inserted = runCatching {
            queries.insert(id, type, mediaId, label, json.encodeToString(MediaJobParams.serializer(), params), "queued", "admin", epochSeconds(), fileCount.toLong(), lane, dedupeKey, params.deferWhilePlaying.toLong(), 0L)
        }.isSuccess
        if (inserted) {
            val snap = snapshotOf(id)!!
            broadcaster.broadcast(JobEvent.MediaJobUpdate(snap))
            return SegmentEnqueueResult(snap, deduped = false)
        }
        val existing = queries.findByDedupeKeyActive(dedupeKey).executeAsOneOrNull()?.let { toSnapshot(it) }
        // Vanishingly unlikely (the row that lost the race to us finished between our insert failing and
        // this lookup) but must not crash the request — fall back to a synthetic not-yet-persisted
        // snapshot so the caller still gets an honest "it's spoken for" answer.
        val snap = existing ?: MediaJobSnapshot(
            id = "", type = type, mediaId = mediaId, label = label, state = "queued", enqueuedBy = "admin",
            createdAt = epochSeconds(), fileCount = fileCount, lane = lane,
        )
        return SegmentEnqueueResult(snap, deduped = true)
    }

    /** Registers a job row for a bulk-reorder run that executes via its own existing code path — see
     *  the class doc. Caller is responsible for [acquireBulkSlot]/[markBulkFinished] around the run. */
    suspend fun registerBulkJob(mediaId: String, label: String, params: MediaJobParams, fileCount: Int): MediaJobSnapshot =
        enqueue(BULK_REORDER_TYPE, mediaId, label, params, fileCount)

    /** Blocks (politely) until no `media`-queue job is running and no other bulk run is in flight, then
     *  claims the slot. Mirrors the media queue's one-active-job guarantee for the bulk path without
     *  routing its per-episode logic through the generic worker loop. */
    suspend fun acquireBulkSlot(jobId: String) {
        bulkClaimMutex.lock()
        try {
            while ("media" in occupiedQueues || bulkRunning) delay(500)
            bulkRunning = true
        } finally {
            bulkClaimMutex.unlock()
        }
        queries.markRunning(epochSeconds(), jobId)
        broadcastSnapshot(jobId)
    }

    suspend fun markBulkFinished(jobId: String, ok: Boolean, error: String?, filesDone: Int) {
        queries.markFinished(if (ok) "done" else "failed", epochSeconds(), error, filesDone.toLong(), jobId)
        bulkRunning = false
        broadcastSnapshot(jobId)
    }

    /** Cancels a queued job outright, or best-effort stops a running one. The media queue kills its
     *  ffmpeg child by matching its unique temp output path in the process list (see class doc on why
     *  that's simpler/safer than tracking a PID through a nested shell/nice/ionice invocation). The
     *  segments/subtitles/avsync lanes have no such child to kill (their ffmpeg/fpcalc/HTTP calls only
     *  ever READ the source file) — cancellation there is cooperative (FR-164-5/Phase 213, FR-317-8):
     *  the job stops after the unit of work currently in flight, not instantly. Returns false if the job wasn't
     *  cancellable. */
    suspend fun cancel(jobId: String): Boolean {
        val row = queries.findById(jobId).executeAsOneOrNull() ?: return false
        return when (row.state) {
            "queued" -> {
                queries.markFinished("cancelled", epochSeconds(), "Cancelled before it started", row.files_done, jobId)
                broadcastSnapshot(jobId)
                true
            }
            "running" -> {
                // FR-164-5 / FR-317-8 — the media lane is the ONLY one whose running row has a temp output to
                // kill and a `cancelRunning` flag the next media job would inherit. An allow-list on `media`,
                // not a deny-list of the other lanes: a lane added later is cooperative by default and cannot
                // pkill a real remux or poison the next media edit (DEB-1673).
                if (row.lane != "media") {
                    cooperativeCancelledIds = cooperativeCancelledIds + jobId
                    return true
                }
                cancelRunning = true
                val tmp = tmpFileFor(row)
                // Security fix (2026-08-02 review, finding L1) — `tmp` is shell-quoted correctly, but
                // pkill -f matches its pattern as an EXTENDED REGEX against the whole process command
                // line, not a literal string. The path derives from a real media FILENAME (attacker/
                // user-influenceable — a torrent or download can be named anything), so a name
                // containing ERE metacharacters (e.g. ".*") widens the match far beyond this one temp
                // file and can kill unrelated processes, including the server itself. Escape the ERE
                // metacharacters first (adds literal backslashes, which pkill's regex engine then reads
                // correctly), THEN shell-quote the result for the single-quoted context.
                if (tmp != null) {
                    val ereEscaped = tmp.replace(Regex("""([.^$*+?()\[\]{}|\\])"""), """\\$1""")
                    shellFireAndForget("pkill -f '${ereEscaped.replace("'", "'\\''")}'")
                }
                true
            }
            else -> false
        }
    }

    suspend fun retry(jobId: String): MediaJobSnapshot? {
        val row = queries.findById(jobId).executeAsOneOrNull() ?: return null
        if (row.state != "failed" && row.state != "cancelled") return null
        // Phase 261 — the library sweeps and the whole-title check are retired; the pipeline queues their work per file.
        if (row.type in RETIRED_TYPES) return null
        // FR-213-1 (DEB-1674) — a bulk reorder has no worker to hand it to, and the request that carried its
        // episodes and options is gone: run it again from the title page.
        if (row.type == BULK_REORDER_TYPE) return null
        // DEB-11781 (FR-6) — a shift carries the reading it was computed from: the page offers it again when the file is measured again, and never by a retry of the old row.
        if (row.type == AV_SHIFT_JOB) return null
        val params = runCatching { json.decodeFromString(MediaJobParams.serializer(), row.params) }.getOrNull() ?: return null
        if (row.type in FileCheckSchedule.JOB_TYPES) {
            val path = params.filePath ?: return null
            val item = store.resolve(row.media_id) ?: return null
            val unit = FileCheckSchedule.units(item).firstOrNull { it.path == path } ?: FileUnit(item, path, null)
            enqueueFileCheck(row.type, unit, FileCheckSchedule.PRIORITY_OPERATOR, defer = false)
            return queries.findByDedupeKeyActive(FileCheckSchedule.dedupeKey(row.type, path)).executeAsOneOrNull()?.let { toSnapshot(it) }
        }
        return when (row.lane) {
            "segments" -> {
                // dedupe_key survives a retry unchanged — a retried job is still "this exact work unit",
                // and the same partial-unique-index guarantee must keep applying to it.
                val key = row.dedupe_key ?: "seg:retry:${row.id}"
                enqueueSegments(row.type, row.media_id, row.label, params, row.file_count.toInt(), key).snapshot
            }
            // Phase 213 — an operator's explicit retry starts a fresh attempt count: FR-213-4's 3-attempt
            // cap governs automatic Jellyfin-timeout backoff, not a deliberate manual "try again".
            "subtitles" -> enqueueSubtitles(row.media_id, row.label, params.copy(subtitleRetryCount = 0)).snapshot
            else -> enqueue(row.type, row.media_id, row.label, params, row.file_count.toInt())
        }
    }

    // ── Read model for the Jobs page ──────────────────────────────────────────

    /** Every currently-running job across all three queues — `media` has at most one, `segments` and
     *  `subtitles` can each have at most one too (FR-213-1's occupancy rule), so this is at most 3 rows. */
    fun running(): List<MediaJobSnapshot> = queries.listRunning().executeAsList().map { toSnapshot(it) }
    fun queued(): List<MediaJobSnapshot> = queries.listQueued().executeAsList().map { toSnapshot(it) }
    fun recent(limit: Int = 20): List<MediaJobSnapshot> = queries.listRecent(limit.toLong()).executeAsList().map { toSnapshot(it) }

    /** Phase 261 (FR-261-2, dev review item 1) — what `GET /api/jobs` lists row by row: everything but the
     *  per-file checks, which are one [groups] line each (Recent keeps a per-file row only when it failed). */
    fun queuedUngrouped(): List<MediaJobSnapshot> = queries.listQueuedExcept(FileCheckSchedule.JOB_TYPES).executeAsList().map { toSnapshot(it) }
    fun recentUngrouped(limit: Int = 20): List<MediaJobSnapshot> = queries.listRecentExcept(FileCheckSchedule.JOB_TYPES, limit.toLong()).executeAsList().map { toSnapshot(it) }

    /** FR-261-2 — *Verify files · 2,261 waiting · 41 done today · 1 finding*: one line per per-file type, the
     *  number of jobs being the status. Findings are read from the results, not the rows (a check succeeds
     *  whether or not the file is damaged). */
    fun groups(): List<JobGroup> {
        val since = midnightToday()
        val counts = queries.groupCounts(FileCheckSchedule.JOB_TYPES, since).executeAsList().associate { (it.type to it.state) to it.n.toInt() }
        return FileCheckSchedule.JOB_TYPES.map { type ->
            JobGroup(
                type = type,
                label = when (type) {
                    FileCheckSchedule.VERIFY_JOB -> "Verify files"
                    FileCheckSchedule.SUBTITLES_JOB -> "Check subtitles"
                    FileCheckSchedule.AVSYNC_JOB -> "Check A/V sync"
                    else -> "Check track lengths"
                },
                // FR-317-14 — the lane comes from the job type, as the enqueue does.
                lane = FileCheckSchedule.laneFor(type),
                waiting = counts[type to "queued"] ?: 0,
                running = queries.listByTypeRunning(type).executeAsList().map { toSnapshot(it) },
                doneToday = counts[type to "done"] ?: 0,
                failedToday = counts[type to "failed"] ?: 0,
                findingsToday = runCatching {
                    when (type) {
                        FileCheckSchedule.VERIFY_JOB -> db.fileIntegrityQueries.countFindingsSince(since).executeAsOne().toInt()
                        FileCheckSchedule.SUBTITLES_JOB -> db.subtitleCheckQueries.problemsSince(since).executeAsOne().toInt()
                        // Phase 317 — the verdict needs the library's zero, so it cannot be a SQL count: the
                        // rows checked today are read and asked.
                        FileCheckSchedule.AVSYNC_JOB -> avSync?.findingsSince(since) ?: 0
                        else -> db.fileTrackCoverageQueries.countFindingsSince(since).executeAsOne().toInt()
                    }
                }.getOrDefault(0),
            )
        }
    }

    /** FR-261-2 — the expanded group line: its running rows, the next waiting ones in claim order, the latest finished. */
    fun groupRows(type: String, limit: Int = 100): JobGroupRows? {
        if (type !in FileCheckSchedule.JOB_TYPES) return null
        return JobGroupRows(
            running = queries.listByTypeRunning(type).executeAsList().map { toSnapshot(it) },
            queued = queries.listByTypeQueued(type, limit.toLong()).executeAsList().map { toSnapshot(it) },
            recent = queries.listByTypeFinished(type, limit.toLong()).executeAsList().map { toSnapshot(it) },
        )
    }

    private fun midnightToday(): Long = epochSeconds() - (epochSeconds() % 86_400L)

    /** Phase 164 (FR-164-6), widened by Phase 213 to three queues — the worker-line summary chips:
     *  busy/running/queued/done-today, split by queue, so the Jobs page can show each queue's own state
     *  independently. `configuredWorkers` now reports the SHARED pool's target on every entry (Phase
     *  213 — it is one number, not sized per queue). */
    fun laneSummaries(): List<LaneSummary> {
        val midnightToday = epochSeconds() - (epochSeconds() % 86_400L)
        val counts = queries.countByLaneState().executeAsList().associate { (it.lane to it.state) to it.n.toInt() }
        val doneToday = queries.countDoneTodayByLane(midnightToday).executeAsList().associate { it.lane to it.n.toInt() }
        val shared = poolTargetWorkers.value
        fun summary(lane: String) = LaneSummary(
            lane = lane,
            runningCount = counts[lane to "running"] ?: 0,
            queuedCount = counts[lane to "queued"] ?: 0,
            doneToday = doneToday[lane] ?: 0,
            configuredWorkers = shared,
        )
        // Phase 317 — `avsync` reports ONE configured worker, not the shared pool's number: it has one of
        // its own, and showing the pool's 2–3 there would promise a parallelism that cannot happen.
        return listOf(summary("media"), summary("segments"), summary("subtitles")) +
            summary(FileCheckSchedule.AVSYNC_LANE).copy(configuredWorkers = 1)
    }

    /** Phase 213 (FR-213-7) — surfaced on `GET /api/health` as `job_queues`. */
    fun healthSnapshot(): JobQueueHealth {
        val counts = queries.countByLaneState().executeAsList().associate { (it.lane to it.state) to it.n.toInt() }
        // Phase 261 (dev review item 3) — two counts instead of reading and JSON-parsing every waiting row.
        val deferredByPlayback = (counts["subtitles" to "queued"] ?: 0) > 0 &&
            queries.countQueuedNotDeferredByLane("subtitles").executeAsOne() == 0L &&
            deferNow()
        val lastFailure = queries.lastFailure("subtitles").executeAsOneOrNull()?.error
        // FR-213-8 — two grouped reads, turned into ages per lane against one clock reading. A lane with
        // only queued rows is absent from both maps and so reports neither number, while its count stays
        // whatever it is: queued work is not a running row and must not read as one.
        val now = epochSeconds()
        val runningSince = queries.oldestRunningStartedAtByLane().executeAsList()
            .mapNotNull { r -> r.started_at?.let { r.lane to it } }.toMap()
        val completedAt = queries.lastCompletionByLane().executeAsList()
            .mapNotNull { r -> r.finished_at?.let { r.lane to it } }.toMap()
        fun ageOf(lane: String): Int? = runningSince[lane]?.let { (now - it).coerceAtLeast(0L).toInt() }
        fun completedAgoOf(lane: String): Int? = completedAt[lane]?.let { (now - it).coerceAtLeast(0L).toInt() }
        return JobQueueHealth(
            configuredWorkers = poolTargetWorkers.value,
            activeWorkers = poolActiveWorkers.value,
            mediaQueued = counts["media" to "queued"] ?: 0,
            segmentsQueued = counts["segments" to "queued"] ?: 0,
            subtitlesQueued = counts["subtitles" to "queued"] ?: 0,
            subtitlesDeferredByPlayback = deferredByPlayback,
            subtitlesLastFailure = lastFailure,
            mediaCompletedAgoS = completedAgoOf("media"),
            segmentsCompletedAgoS = completedAgoOf("segments"),
            subtitlesCompletedAgoS = completedAgoOf("subtitles"),
            avsyncCompletedAgoS = completedAgoOf(FileCheckSchedule.AVSYNC_LANE),
            mediaRunningForS = ageOf("media"),
            segmentsRunningForS = ageOf("segments"),
            subtitlesRunningForS = ageOf("subtitles"),
            avsyncRunningForS = ageOf(FileCheckSchedule.AVSYNC_LANE),
            avsyncQueued = counts[FileCheckSchedule.AVSYNC_LANE to "queued"] ?: 0,
        )
    }

    /** Phase 164 (FR-164-8) — `deleteOld` existed in the `.sq` from Phase 109 but was never called from
     *  anywhere; with a segments/subtitles-queue row added per unit of work, the table now grows fast
     *  enough that this needed wiring for real. Called from a daily sweep in Main.kt (same background-
     *  launcher family as the WAL checkpoint). */
    fun pruneOld(olderThanDays: Int = 14) {
        val cutoff = epochSeconds() - olderThanDays * 86_400L
        queries.deleteOld(cutoff)
    }

    // ── Shared worker pool (Phase 213) ──────────────────────────────────────────

    /** Supervises the shared pool's worker count, re-polled live every 500ms (matching
     *  `runPipelineStepPool`'s/the pre-213 segments supervisor's own live-rescale pattern) so a
     *  `behavior.job_workers` change in Settings takes effect on the next dispatch, not a restart.
     *  Workers launched here drain themselves (see [workerLoop]) when scaled down; new ones spin up
     *  live when scaled up. */
    private suspend fun poolSupervisorLoop() {
        poolTargetWorkers.value = currentJobWorkers()
        repeat(poolTargetWorkers.value) { launchWorker() }
        while (true) {
            delay(500)
            val newTarget = currentJobWorkers()
            if (newTarget != poolTargetWorkers.value) {
                Logger.info("job pool: workers ${poolTargetWorkers.value} → $newTarget", "jobs")
                poolTargetWorkers.value = newTarget
            }
            val active = poolActiveWorkers.value
            val target = poolTargetWorkers.value
            if (target > active) {
                repeat(target - active) { launchWorker() }
            }
        }
    }

    // Coerced 1..3: FR-213-1 — a 4th worker could never find a 4th queue to occupy (only three exist).
    private fun currentJobWorkers(): Int = configStore.current.behavior.jobWorkers.coerceIn(1, 3)

    private fun launchWorker() {
        poolActiveWorkers.incrementAndGet()
        // Phase 182 (FR-182-6) — explicit, not inherited: appScope is a stored field, so a plain
        // appScope.launch{} here does NOT pick up poolSupervisorLoop's own BACKGROUND tag (context
        // propagation only flows through the calling coroutine's OWN scope).
        appScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) { workerLoop() }
    }

    private suspend fun workerLoop() {
        try {
            while (true) {
                if (poolActiveWorkers.value > poolTargetWorkers.value) {
                    Logger.info("job pool: worker draining (scale-down)", "jobs")
                    return
                }
                val row = claimMutex.withLock { claimNext() }
                if (row == null) { delay(1000); continue }
                if (row.type !in FileCheckSchedule.JOB_TYPES) broadcastSnapshot(row.id)   // Phase 261: per-file rows broadcast nothing
                runClaimed(row)
            }
        } finally {
            poolActiveWorkers.decrementAndGet()
        }
    }

    /** Must run under [claimMutex]. Looks across the three queues that are not currently occupied
     *  (FR-213-1's rule — `media` also counts as occupied while [bulkRunning], since bulk holds it
     *  exclusively outside this claim path entirely), picks each candidate queue's own oldest ELIGIBLE
     *  row (a deferrable job still yields to the next non-deferrable one in its own queue while a TV
     *  plays — Phase 178's existing per-queue rule, unchanged), then claims the globally oldest of those
     *  candidates by `created_at` — comparing age honestly rather than iterating queues in a fixed order,
     *  so a queue with a steady trickle of new jobs can't starve one holding a single old job (open
     *  question 6 in the phase-213 spec). */
    internal suspend fun claimNext(lanes: List<String> = SHARED_POOL_LANES): Media_job? {
        val candidates = mutableListOf<Media_job>()
        // Phase 261 (FR-261-2, dev review item 3) — ONE candidate per lane, read through the claim index:
        // the lane's next row, or while a TV plays (and the household defers, 262) its next row that does
        // not wait. Was: every waiting row of every lane, each one's params JSON-parsed, on every claim.
        val holding = deferNow()
        for (lane in lanes) {
            if (lane in occupiedQueues) continue
            if (lane == "media" && bulkRunning) continue
            val next = if (holding) queries.nextQueuedNotDeferred(lane).executeAsOneOrNull() else queries.nextQueued(lane).executeAsOneOrNull()
            // Phase 295 (FR-295-2) — a row that just stopped for playback waits while playback goes on; its lane waits
            // with it (FIFO), and the worker sleeps instead of spinning.
            if (next != null && parking.holds(next.id, holding)) continue
            next?.let { candidates += it }
        }
        for (chosen in candidates.sortedBy { it.created_at }) {
            // Phase 260 (FR-260-2, dev review item 1) — the claim is conditional on `queued`: a row that
            // emptyQueues() cancelled between the read above and this write is NOT flipped back to
            // running; changes() == 0 means this worker lost that race and takes the next candidate.
            // In one transaction so `changes()` reads the SAME connection the UPDATE ran on — the native
            // driver pools connections, and a bare SELECT changes() after a bare UPDATE answers 0 from another.
            val won = queries.transactionWithResult { queries.markRunning(epochSeconds(), chosen.id); queries.changes().executeAsOne() > 0L }
            if (!won) continue
            if (parking.release(chosen.id)) Logger.info("job ${chosen.id} (${chosen.type}) resumes — playback ended or its wait ran out", "jobs")
            occupiedQueues += chosen.lane
            if (chosen.lane == "media") runningJobId = chosen.id
            return snapshotRowOf(chosen.id) ?: chosen
        }
        return null
    }

    /**
     * Phase 260 (FR-260-1/2/3/6) — empty the WAITING part of one or more queues, in one transaction, without
     * touching what runs: a running `segments_season` finishes its season (FR-260-3). Per emptied queue,
     * one `queue_emptied` record for the Recent list (FR-260-6); the cancelled rows themselves carry
     * `error = 'emptied'` and are filtered out of Recent. No undo (FR-260-5): a waiting job has touched no
     * file. Returns what was removed per queue and the running jobs that were left alone.
     */
    suspend fun emptyQueues(lanes: List<String>, by: String): EmptyQueuesResult {
        val wanted = lanes.filter { it in QUEUE_NAMES }.distinct()
        val now = epochSeconds()
        val removed = LinkedHashMap<String, Int>()
        val kept = ArrayList<MediaJobSnapshot>()
        queries.transaction {
            for (lane in wanted) {
                val running = queries.listRunningByLane(lane).executeAsList().map { toSnapshot(it) }
                queries.emptyLane(finished_at = now, lane = lane)
                val n = queries.changes().executeAsOne().toInt()
                removed[lane] = n
                kept += running
                if (n > 0) queries.insertRecord(
                    id = "mj-${genId()}", type = QUEUE_EMPTIED_TYPE, media_id = "", label = emptiedLabel(lane, n), params = "{}",
                    enqueued_by = by, created_at = now, started_at = now, finished_at = now, file_count = n.toLong(), lane = lane,
                    speed = running.firstOrNull()?.let { "kept the running job — ${it.label}" },
                )
            }
        }
        if (removed.values.any { it > 0 }) {
            Logger.info("jobs: $by emptied ${removed.filterValues { it > 0 }.entries.joinToString { "${it.key} (${it.value} waiting)" }}; ${kept.size} running job(s) untouched", "jobs")
        }
        return EmptyQueuesResult(removed, kept)
    }

    /** DEB-2197 (FR-12.2) — waiting jobs per job type, as counts: the per-feature summary never reads rows (9 600 waiting file checks are one number). */
    fun queuedCounts(): Map<String, Int> = queries.queuedCountsByType().executeAsList().associate { it.type to it.n.toInt() }

    /** DEB-2197 (FR-7.3) — what is running right now among [types], for the *running · X* line of one feature. */
    fun runningOfTypes(types: Collection<String>): List<MediaJobSnapshot> =
        if (types.isEmpty()) emptyList() else queries.listRunningByTypes(types).executeAsList().map { toSnapshot(it) }

    /** DEB-2197 (FR-8.4) — the Empty entries History lists beside the runs, newest first. */
    fun emptiedRecords(limit: Int = 20): List<MediaJobSnapshot> = queries.listEmptiedRecords(limit.toLong()).executeAsList().map { toSnapshot(it) }

    /**
     * DEB-2197 (DEB-1664, FR-8.3) — empty the WAITING jobs of one processing feature, by job type, not by lane. The file-checks lane holds
     * intro detection, waveforms and the file checks together, so emptying File health must leave Intro & credits' jobs where they are; a lane
     * cannot say that and a type can. What runs finishes (FR-260-3), nothing is undone on disk (a waiting job has touched no file), and one
     * `queue_emptied` record is the feature's History entry. [recordLane] is only the lane the record is filed under.
     */
    suspend fun emptyFeature(featureName: String, types: Set<String>, recordLane: String, by: String): EmptyFeatureResult {
        val now = epochSeconds()
        var removed = 0
        var kept: List<MediaJobSnapshot> = emptyList()
        val typeList = types.toList()
        queries.transaction {
            kept = queries.listRunningByTypes(typeList).executeAsList().map { toSnapshot(it) }
            queries.emptyTypes(finished_at = now, types = typeList)
            removed = queries.changes().executeAsOne().toInt()
            if (removed > 0) queries.insertRecord(
                id = "mj-${genId()}", type = QUEUE_EMPTIED_TYPE, media_id = "", label = featureEmptiedLabel(featureName, removed), params = "{}",
                enqueued_by = by, created_at = now, started_at = now, finished_at = now, file_count = removed.toLong(), lane = recordLane,
                speed = kept.firstOrNull()?.let { "kept the running job — ${it.label}" },
            )
        }
        if (removed > 0) Logger.info("jobs: $by emptied $featureName ($removed waiting); ${kept.size} running job(s) untouched", "jobs")
        return EmptyFeatureResult(removed, kept)
    }

    /** DEB-11744 (DEB-11476, FR-7.1) — a waiting job as the feature page groups it: four columns, in the order the queue claims them. */
    class QueuedRef(val id: String, val type: String, val mediaId: String, val label: String)

    /** The waiting jobs of [types], in claim order, up to [max] (the page groups them and draws the first twenty groups). */
    fun queuedRefs(types: Collection<String>, max: Int = QUEUED_REFS_MAX): List<QueuedRef> =
        if (types.isEmpty()) emptyList() else queries.listQueuedRefsByTypes(types, max.toLong()).executeAsList().map { QueuedRef(it.id, it.type, it.media_id, it.label) }

    /** DEB-11744 (FR-6.1) — a feature's failed jobs, newest first, minus those a later job for the same work replaced; with how many there are in all. */
    fun failedOfTypes(types: Collection<String>, max: Int): Pair<List<MediaJobSnapshot>, Int> =
        if (types.isEmpty()) emptyList<MediaJobSnapshot>() to 0
        else queries.listFailedByTypes(types, max.toLong()).executeAsList().map { toSnapshot(it) } to queries.countFailedByTypes(types).executeAsOne().toInt()

    /**
     * DEB-11744 (DEB-11476, FR-7.2) — cancel the WAITING jobs [ids] (one group on a feature's page). Only rows still waiting are touched: what runs finishes, jobs of other
     * features for the same titles are not in [ids] and stay, and nothing is reordered. One `queue_emptied` record is the History entry, as [emptyFeature] writes it.
     */
    suspend fun cancelWaiting(featureName: String, groupLabel: String, ids: List<String>, recordLane: String, by: String): Int {
        if (ids.isEmpty()) return 0
        val now = epochSeconds()
        var removed = 0
        queries.transaction {
            ids.chunked(CANCEL_CHUNK).forEach { chunk ->
                queries.cancelQueuedByIds(finished_at = now, ids = chunk)
                removed += queries.changes().executeAsOne().toInt()
            }
            if (removed > 0) queries.insertRecord(
                id = "mj-${genId()}", type = QUEUE_EMPTIED_TYPE, media_id = "", label = "Cancelled $groupLabel in $featureName · $removed waiting", params = "{}",
                enqueued_by = by, created_at = now, started_at = now, finished_at = now, file_count = removed.toLong(), lane = recordLane, speed = null,
            )
        }
        if (removed > 0) Logger.info("jobs: $by cancelled $groupLabel in $featureName ($removed waiting)", "jobs")
        return removed
    }

    private fun snapshotRowOf(id: String): Media_job? = queries.findById(id).executeAsOneOrNull()

    /** Phase 262 (FR-262-1) — should a job that asked to defer actually wait for playback right now? The
     *  row's own flag is the `defer_while_playing` column (Phase 261); this is the household half, read live:
     *  switching `scan.defer_while_playing` off releases everything waiting, with no re-enqueue. */
    private fun deferNow(): Boolean = waitsForPlayback(true, configStore.current.scan.deferWhilePlaying, dev.jellystructure.tv.isPlaybackActive())

    /** Phase 295 (FR-295-1) — does a RUNNING [row] stop for playback? The same rule the claim applies to a waiting one
     *  (FR-262-1: the row asked to, and the household switch is on), so a job never yields where the claim would not
     *  have held it. */
    private fun yieldsToPlayback(row: Media_job): Boolean =
        waitsForPlayback(row.defer_while_playing != 0L, configStore.current.scan.deferWhilePlaying, dev.jellystructure.tv.isPlaybackActive())

    /** Runs a claimed job (any of the three queues) and applies its [Outcome] generically: this is what
     *  replaces the old per-lane `runJob`/`runSegmentsJob`'s own duplicated markFinished/broadcast/
     *  cleanup tails. */
    private suspend fun runClaimed(row: Media_job) {
        val outcome = try {
            withContext(runContextOf(row)) {
                when (row.lane) {
                    "media" -> runMediaJob(row)
                    "segments" -> runSegmentsJobBody(row)
                    "subtitles" -> runSubtitlesJob(row)
                    // Phase 317 (FR-317-8) — its own lane, its own worker; the body is the same per-file check.
                    FileCheckSchedule.AVSYNC_LANE -> runFileCheck(row, isCancelled = { row.id in cooperativeCancelledIds })
                    else -> Failure("Unknown queue '${row.lane}'")
                }
            }
        } catch (e: Exception) {
            Logger.error("job ${row.id} threw: ${e.message}", "jobs")
            Failure(e.message ?: "unexpected error")
        }

        val filesDone = snapshotRowOf(row.id)?.files_done ?: row.files_done
        when (outcome) {
            is Success -> queries.markFinished("done", epochSeconds(), null, filesDone, row.id)
            is Cancelled -> queries.markFinished("cancelled", epochSeconds(), outcome.reason, filesDone, row.id)
            is Failure -> {
                queries.markFinished("failed", epochSeconds(), outcome.reason, filesDone, row.id)
                Logger.warn("job ${row.id} (${row.type} on ${row.media_id}) failed: ${outcome.reason}", "jobs")
            }
            is Requeue -> if (outcome.inPlace) {
                // FR-213-2/213-3 — same row, same id, `created_at` untouched: the job keeps its place in
                // FIFO order instead of jumping to the back on every playback-deferral.
                queries.requeueOne(row.id)
                outcome.nextParams?.let { queries.updateParams(json.encodeToString(MediaJobParams.serializer(), it), row.id) }
                parking.park(row.id)   // Phase 295 (FR-295-2) — waits; one line per deferral, not per spin
                Logger.info("job ${row.id} (${row.type}) re-queued — ${outcome.reason}", "jobs")
            } else {
                // FR-213-4 — a bounded backoff retry: this row ends terminal, a fresh one is enqueued
                // after the delay (dedupe is free the instant this row is no longer active).
                queries.markFinished("cancelled", epochSeconds(), outcome.reason, filesDone, row.id)
                Logger.info("job ${row.id} (${row.type}) will retry — ${outcome.reason}", "jobs")
                val mediaId = row.media_id; val label = row.label
                val nextParams = outcome.nextParams ?: MediaJobParams()
                appScope.launch(dev.jellystructure.ops.GateClass.BACKGROUND) {
                    delay(outcome.delayMs)
                    enqueueSubtitles(mediaId, label, nextParams)
                }
            }
        }

        recordStepRun(row, outcome)
        // DEB-2198 (FR-10.5) — a title page's Checks card moves when the work a PERSON started for it finishes. A background job (deferWhilePlaying) is the
        // whole-library run's, thousands of them, and sends nothing (FR-12.2); a requeue in place is not a finish.
        if (row.defer_while_playing == 0L && row.type in TITLE_CARD_JOB_TYPES && !(outcome is Requeue && outcome.inPlace))
            broadcaster.broadcast(JobEvent.TitleChecksChanged(row.media_id))
        // FR-317-29 — the busy run belongs to a row that is still going round; anything terminal (and a
        // cancel from outside this lane's own branch is one) ends it, so the count can never be inherited.
        if (!(outcome is Requeue && outcome.inPlace)) { avSyncBusyRun -= row.id; pace.forget(row.id) }
        if (row.lane == "media") { runningJobId = null; cancelRunning = false }
        cooperativeCancelledIds = cooperativeCancelledIds - row.id
        claimMutex.withLock { occupiedQueues -= row.lane }
        // Phase 261 (dev review item 1) — no page renders a per-file row's event; the Jobs view polls.
        if (row.type !in FileCheckSchedule.JOB_TYPES) broadcastSnapshot(row.id)
    }

    /**
     * DEB-11744 (DEB-11476, FR-8.2) — the run an Intro & credits job's log lines belong to: the run that queued it, under the part that read it, so History's log
     * and the feature's page find them. Every other job (and one queued by hand) has none, as before.
     */
    internal fun runContextOf(row: Media_job): kotlin.coroutines.CoroutineContext {
        if (row.type !in SEGMENT_RUN_TYPES) return kotlin.coroutines.EmptyCoroutineContext
        val runId = runCatching { json.decodeFromString(MediaJobParams.serializer(), row.params) }.getOrNull()?.runId
            ?: return kotlin.coroutines.EmptyCoroutineContext
        return RunContext(runId, SEGMENTS_STEP)
    }

    /** Phase 261 (FR-261-9, dev review item 7) — the enqueue-only pipeline steps' per-title record, written
     *  when the work itself finishes (a requeue for playback is not a run). */
    private fun recordStepRun(row: Media_job, outcome: Outcome) {
        val runs = stepRuns ?: return
        val step = when (row.type) {
            "segments_movie", "segments_season", "segments_episodes" -> "detect_segments"
            "prewarm_subtitles" -> "prewarm_subtitles"
            else -> return
        }
        when (outcome) {
            is Success -> runs.record(row.media_id, step, StepRunStore.OK, row.label)
            is Failure -> runs.record(row.media_id, step, StepRunStore.FAILED, outcome.reason)
            is Cancelled -> runs.record(row.media_id, step, StepRunStore.SKIPPED, outcome.reason ?: "cancelled")
            is Requeue -> if (!outcome.inPlace) runs.record(row.media_id, step, StepRunStore.FAILED, outcome.reason)
        }
    }

    private sealed class Outcome
    private object Success : Outcome()
    private data class Cancelled(val reason: String? = "Cancelled") : Outcome()
    private data class Failure(val reason: String) : Outcome()
    /** Phase 213 — a job that stopped cleanly mid-way and should run again, either immediately in its
     *  existing queue position ([inPlace], a playback deferral) or as a fresh row after [delayMs] with
     *  [nextParams] carrying an incremented retry count (a Jellyfin-side timeout, FR-213-4). An in-place requeue may also carry
     *  [nextParams], written onto the same row (DEB-5535: a season job's finished units). Produced by the subtitles
     *  queue and `segments_season`. */
    private data class Requeue(val inPlace: Boolean, val reason: String, val delayMs: Long = 0, val nextParams: MediaJobParams? = null) : Outcome()

    // ── media queue: reorder / remove / mkv_layout_repair ───────────────────────

    private suspend fun runMediaJob(row: Media_job): Outcome {
        val params = runCatching { json.decodeFromString(MediaJobParams.serializer(), row.params) }.getOrNull()
            ?: return Failure("Corrupt job parameters")
        return when (row.type) {
            "reorder" -> runReorder(row, params)
            "remove" -> runRemove(row, params)
            "mkv_layout_repair" -> runMkvLayoutRepair(row, params)
            "file_replace_from_source", "file_lossy_repair" -> runFileDamageRepair(row, params)
            "presize_artwork" -> runPresizeArtwork(row)
            "convert_audio" -> runConvertAudio(row, params)
            "write_tags" -> runWriteTags(row)   // Phase 284
            FILE_FIX_JOB -> runFileFix(row, params)   // Phase 314
            AV_SHIFT_JOB -> runAvShift(row, params)   // DEB-11781
            ContainerConversion.JOB_TYPE -> runContainerConvert(row, params)   // DEB-2051
            else -> Failure("Unknown job type '${row.type}'")
        }
    }

    private suspend fun runReorder(row: Media_job, params: MediaJobParams): Outcome {
        val item = store.resolve(row.media_id) ?: return Failure("Media item no longer exists")
        val kind = when (params.kind) { "audio" -> TrackKind.AUDIO; "subtitle" -> TrackKind.SUBTITLE; else -> null }
            ?: return Failure("Missing/invalid track kind")
        val order = params.order ?: return Failure("Missing target order")

        val targetPath: String
        val tracks: List<dev.jellystructure.model.Track>
        if (params.episodeFilename != null) {
            val ep = item.episodes.firstOrNull { it.filename == params.episodeFilename } ?: return Failure("Episode not found")
            targetPath = ep.path; tracks = ep.tracks
        } else {
            targetPath = item.path; tracks = item.tracks
        }

        guard(targetPath)?.let { return it }

        val orderedTracks = order.mapNotNull { spec -> tracks.firstOrNull { it.specifier == spec } }
        if (orderedTracks.size != order.size) return Failure("One or more track specifiers no longer exist")
        val orderedIndices = orderedTracks.map { it.streamIndex }

        if (!preflightDiskSpace(targetPath)) return Failure("disk_space")

        val cmd = TrackCommandBuilder.ffmpegReorder(targetPath, orderedIndices, kind == TrackKind.AUDIO)
        val duration = FfmpegRunner.probeDurationSeconds(targetPath)
        val ok = FfmpegRunner.runRemuxTracked(targetPath, cmd, duration) { pct, speed, etaSeconds -> onProgress(row.id, pct, speed, etaSeconds) }
        if (cancelRunning) return Cancelled()
        if (!ok) return Failure("ffmpeg remux failed")

        val probeStamp = FileProbe.stampBefore(targetPath)   // DEB-8897 (FR-1)
        val newTracks = FfprobeRunner.probe(targetPath)
        val newIssue = newTracks.count { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }
        val fresh = store.resolve(row.media_id) ?: item
        if (params.episodeFilename != null) {
            val epIdx = fresh.episodes.indexOfFirst { it.filename == params.episodeFilename }
            if (epIdx >= 0) {
                val ep = fresh.episodes[epIdx]
                val epResolved = if (kind == TrackKind.AUDIO) primaryAudioLanguage(configStore.current, targetPath, newTracks) else ep.resolvedLanguage
                val updated = fresh.episodes.toMutableList()
                updated[epIdx] = ep.copy(tracks = newTracks, issueCount = newIssue, resolvedLanguage = epResolved, probeStamp = probeStamp)
                val seriesResolved = if (kind == TrackKind.AUDIO) reVoteSeriesLanguage(updated) ?: fresh.resolvedLanguage else fresh.resolvedLanguage
                store.updateOne(fresh.copy(episodes = updated, resolvedLanguage = seriesResolved))
            }
        } else {
            val newResolved = if (kind == TrackKind.AUDIO) primaryAudioLanguage(configStore.current, targetPath, newTracks) else fresh.resolvedLanguage
            store.updateOne(fresh.copy(tracks = newTracks, issueCount = newIssue, resolvedLanguage = newResolved, probeStamp = probeStamp))
        }
        // DEB-10765 (FR-3) — an audio reorder's list is the file's new audio order; any other kind leaves the audio where it was.
        audioEditions?.rewrite(row.media_id, params.episodeFilename.orEmpty(), if (kind == TrackKind.AUDIO) orderedIndices else AudioEditionStore.audioOrderOf(tracks), newTracks)
        mediaHistory.record(row.media_id, "reorder_tracks", "${params.episodeFilename?.let { "ep=$it " } ?: ""}kind=${params.kind} order=${order.joinToString(",")}")
        postWriteSync(fresh)
        return Success
    }

    /**
     * DEB-2051 (FR-7/8) — one AVI→MKV conversion. [ContainerConverter] does the three steps; this maps its outcome to
     * the row: `files_done` is the step reached and `speed` the machine detail a finished row keeps (so the admin's
     * *failed-unverified* is never mistaken for a tool failure), `error` the sentence.
     */
    private suspend fun runContainerConvert(row: Media_job, params: MediaJobParams): Outcome {
        val converter = containerConverter ?: return Failure("Conversion isn't set up on this server")
        val item = store.resolve(row.media_id) ?: return Failure("Media item no longer exists")
        fun mark(step: Int, pct: Double, detail: String?) { queries.updateProgress(pct, detail, step.toLong(), null, row.id) }
        mark(1, 0.0, null)
        val outcome = converter.run(
            item, params.convertLanguages.orEmpty(),
            onStep = { step -> mark(step, 0.0, null); kotlinx.coroutines.runBlocking { broadcastSnapshot(row.id) } },
            onProgress = { pct, speed, eta -> queries.updateProgress(pct, speed, 1L, eta, row.id); kotlinx.coroutines.runBlocking { broadcastSnapshot(row.id) } },
            isCancelled = { cancelRunning },
        )
        return when (outcome) {
            is ConvertOutcome.Done -> {
                // The path is already the `.mkv` (the identity move wrote it); read what the new file carries.
                val fresh = store.resolve(row.media_id) ?: item
                val probeStamp = FileProbe.stampBefore(fresh.path)   // DEB-8897 (FR-1)
                val newTracks = FfprobeRunner.probe(fresh.path)
                val newIssue = newTracks.count { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }
                val resolved = primaryAudioLanguage(configStore.current, fresh.path, newTracks)
                store.updateOne(fresh.copy(tracks = newTracks, issueCount = newIssue, resolvedLanguage = resolved, probeStamp = probeStamp))
                mediaHistory.record(row.media_id, "container_convert", "AVI → MKV verified; the original is kept in ${WorkFiles.DIR}/ beside it")
                mark(ContainerConversion.STEPS, 100.0, ContainerConversion.JobDetail.verified(!outcome.identity.jellyfinFound, outcome.identity.radarrTaken == false))
                Success
            }
            is ConvertOutcome.Failed -> {
                mark(outcome.step, 0.0, outcome.code)
                mediaHistory.record(row.media_id, "container_convert", "FAILED at step ${outcome.step}: ${outcome.message}")
                Failure(outcome.message)
            }
            is ConvertOutcome.Blocked -> {
                mark(outcome.step, 0.0, ContainerConversion.JobDetail.blocked(outcome.block.reason))
                mediaHistory.record(row.media_id, "container_convert", "BLOCKED at step ${outcome.step}: ${outcome.block.message}")
                Failure(outcome.block.message)
            }
            is ConvertOutcome.Cancelled -> { mark(outcome.step, 0.0, ContainerConversion.JobDetail.CANCELLED); Cancelled() }
        }
    }

    private suspend fun runRemove(row: Media_job, params: MediaJobParams): Outcome {
        val item = store.resolve(row.media_id) ?: return Failure("Media item no longer exists")
        val specifier = params.specifier ?: return Failure("Missing target specifier")

        // Phase 144: episode-aware, mirroring runReorder — a series' cover-art-as-video track lives on
        // the individual episode file, not the series-level item.path.
        val targetPath: String
        val tracks: List<dev.jellystructure.model.Track>
        if (params.episodeFilename != null) {
            val ep = item.episodes.firstOrNull { it.filename == params.episodeFilename } ?: return Failure("Episode not found")
            targetPath = ep.path; tracks = ep.tracks
        } else {
            targetPath = item.path; tracks = item.tracks
        }
        val target = tracks.firstOrNull { it.specifier == specifier } ?: return Failure("Track not found")

        guard(targetPath)?.let { return it }

        if (!preflightDiskSpace(targetPath)) return Failure("disk_space")

        val escaped = targetPath.replace("'", "'\\''")
        val escapedTmp = FfmpegRunner.tmpPath(targetPath).replace("'", "'\\''")
        // Phase 311 — the work file goes in `<dir>/.jellystructure/`, made first (WorkFiles).
        // DEB-11734 (FR-1) — an MP4-family file also drops its data streams (the chapter track the muxer cannot write).
        val noData = if (TrackCommandBuilder.isMp4Family(targetPath)) " -map -0:d" else ""
        val cmd = "${WorkFiles.prepareCommand(targetPath)} && ffmpeg -y -i '$escaped' -map 0 -map -0:${target.streamIndex}$noData -c copy '$escapedTmp' 2>&1 && mv '$escapedTmp' '$escaped'"
        val duration = FfmpegRunner.probeDurationSeconds(targetPath)
        val ok = FfmpegRunner.runRemuxTracked(targetPath, cmd, duration) { pct, speed, etaSeconds -> onProgress(row.id, pct, speed, etaSeconds) }
        if (cancelRunning) return Cancelled()
        if (!ok) return Failure("ffmpeg remux failed")

        val probeStamp = FileProbe.stampBefore(targetPath)   // DEB-8897 (FR-1)
        val newTracks = FfprobeRunner.probe(targetPath)
        val newIssue = newTracks.count { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }
        val fresh = store.resolve(row.media_id) ?: item
        if (params.episodeFilename != null) {
            val epIdx = fresh.episodes.indexOfFirst { it.filename == params.episodeFilename }
            if (epIdx >= 0) {
                val updated = fresh.episodes.toMutableList()
                updated[epIdx] = updated[epIdx].copy(tracks = newTracks, issueCount = newIssue, probeStamp = probeStamp)
                store.updateOne(fresh.copy(episodes = updated))
            }
        } else {
            store.updateOne(fresh.copy(tracks = newTracks, issueCount = newIssue, probeStamp = probeStamp))
        }
        // DEB-10765 (FR-3) — the removed track loses its label; the audio tracks after it are one place earlier.
        audioEditions?.rewrite(row.media_id, params.episodeFilename.orEmpty(), AudioEditionStore.audioOrderOf(tracks).filter { it != target.streamIndex }, newTracks)
        mediaHistory.record(row.media_id, "remove_track", "${params.episodeFilename?.let { "ep=$it " } ?: ""}specifier=$specifier")
        postWriteSync(fresh)
        return Success
    }

    /** Phase 201 amendment (2026-09-13) — repairs [MediaJobParams.repairPaths] one file at a time,
     *  reporting `filesDone`/`pct` after each so a many-episode repair shows real progress on the Jobs
     *  page instead of sitting at "running" with no feedback for minutes (the gap that led an operator
     *  to re-click/reload and fire the same repair concurrently — see [MkvLayoutAudit.repair]'s doc).
     *  Running through the `media` queue is itself the fix for that race: no other media-queue job (this
     *  type or otherwise) can be remuxing anything while this one runs. */
    private suspend fun runMkvLayoutRepair(row: Media_job, params: MediaJobParams): Outcome {
        val paths = params.repairPaths?.takeIf { it.isNotEmpty() } ?: return Failure("Missing paths")
        val fixed = mutableSetOf<String>()
        for ((index, path) in paths.withIndex()) {
            if (cancelRunning) return Cancelled()
            if (MkvLayoutAudit.repair(listOf(path))[path] == true) fixed += path
            val done = index + 1
            queries.updateProgress(done.toDouble() / paths.size * 100.0, null, done.toLong(), null, row.id)
            broadcastSnapshot(row.id)
        }
        MkvHealthCache.markRepaired(fixed)
        val failed = paths.size - fixed.size
        mediaHistory.record(row.media_id, "mkv_layout_repair", "fixed=${fixed.size} failed=$failed of ${paths.size}")
        return if (failed == 0) Success else Failure("$failed of ${paths.size} file(s) could not be repaired")
    }

    // ── Phase 254: a file damaged past its first Cluster ────────────────────────────────────────

    /** Phase 261 (FR-261-1) — one file, one check: `verify_file` is 254's whole-file demux pass,
     *  `check_track_lengths` 255's tail probe. Each result is persisted by its service under the size+mtime
     *  rule; a file rewritten while it was read stays without a current result and is due again next pass. */
    private suspend fun runFileCheck(row: Media_job, isCancelled: () -> Boolean): Outcome {
        if (isCancelled()) return Cancelled()
        val path = runCatching { json.decodeFromString(MediaJobParams.serializer(), row.params) }.getOrNull()?.filePath
            ?: return Failure("Corrupt job parameters")
        if (FileIntegrityService.stampOf(path) == null) return Cancelled("the file is no longer on disk")
        when (row.type) {
            FileCheckSchedule.VERIFY_JOB -> {
                val service = fileIntegrity ?: return Failure("File integrity service not available")
                service.check(path) ?: return unreadableFile(row.type, path, "ffmpeg could not read the file")
            }
            FileCheckSchedule.SUBTITLES_JOB -> {
                val service = subtitleChecks ?: return Failure("Subtitle check not available")
                service.runJob(row.media_id, path) ?: return Failure("Media item no longer exists")
            }
            // Phase 317 (FR-317-8) — the measurement is a sidecar call: a 503 is "it is busy", which is a
            // requeue in place and not a failure, so the row keeps its FIFO position and its history stays clean.
            FileCheckSchedule.AVSYNC_JOB -> {
                val service = avSync ?: return Failure("A/V sync service not available")
                val item = store.resolve(row.media_id) ?: return Failure("Media item no longer exists")
                val result = service.check(item, path, isCancelled)
                result.exceptionOrNull()?.let { e ->
                    // FR-164-5 — cooperative: the request in flight finished, nothing was stored, the row ends here.
                    if (e is AvSyncService.AvSyncCancelled) return Cancelled()
                    if (e is AvSyncService.AvSyncBusy) return avSyncBusyAnswer(row, service, e, isCancelled)
                    return Failure(e.message ?: "the A/V sync measurement failed")
                }
            }
            else -> {
                val service = trackCoverage ?: return Failure("Track coverage service not available")
                service.check(path) ?: return unreadableFile(row.type, path, "ffprobe could not read the file")
            }
        }
        if (row.type == FileCheckSchedule.VERIFY_JOB || row.type == FileCheckSchedule.LENGTHS_JOB) knownFailures.forget(row.type, path)
        queries.updateProgress(100.0, null, 1L, null, row.id)
        return Success
    }

    /** DEB-5537 (FR-1, FR-4) — a file the tools cannot read will not become readable by being asked again: remember it
     *  against its size and mtime, and say so once, here, when the record is made. */
    private suspend fun unreadableFile(jobType: String, path: String, reason: String): Outcome {
        val stamp = FileIntegrityService.stampOf(path)
        if (stamp != null && knownFailures.record(jobType, path, stamp.size, stamp.mtime, reason)) {
            Logger.warn("$jobType: $reason — $path; the scheduled pass leaves it until the file changes or 7 days pass", "jobs")
        }
        return Failure(reason)
    }

    /**
     * FR-317-29 — one busy answer from the sidecar: wait out another `retry_after_s` in place, or give up
     * on this row.
     *
     * The give-up is a [Failure] and not a [Cancelled] on purpose: the row lands in the job history and in
     * the Dashboard's existing failure surface, which is the whole repair — four hours of this stored
     * nothing anywhere. It stores no reading either, so FR-317-8's `NO_RESULT` rule makes the file due
     * again on a later sweep; it may well wedge the sidecar a second time, which is FR-317-27's job to
     * bound and not this one's. **The lane is not turned off**: the next row is claimed, meets the same
     * wedged sidecar and fails too — quickly and legibly. A rule that stops the lane after *n* give-ups is
     * deliberately not built (FR-317-29): a lane that switches itself off is a second silent state, and
     * this amendment exists to remove one.
     */
    private suspend fun avSyncBusyAnswer(row: Media_job, service: AvSyncService, busy: AvSyncService.AvSyncBusy, isCancelled: () -> Boolean): Outcome {
        val now = epochSeconds()
        val (previous, since) = avSyncBusyRun[row.id] ?: (0 to now)
        val consecutive = previous + 1
        // FR-317-28 — asked on the busy answer itself, the only moment it can decide anything: one cheap
        // GET per 20 s wait, to a sidecar that has just refused a measurement and so is answering fast.
        val busyForS = service.busyForS()
        AvSyncBusyGiveUp.reason(consecutive, now - since, busyForS)?.let { reason ->
            Logger.warn("av sync: giving up on ${row.id} after $consecutive busy answer(s)${busyForS?.let { " (busy_for_s=$it)" } ?: ""} — $reason", "jobs")
            return Failure(reason)
        }
        avSyncBusyRun[row.id] = consecutive to since
        // Nothing else on this lane may run meanwhile — it is one worker and one GPU — so waiting here,
        // rather than spinning through a requeue, is what "busy" should cost.
        delay(busy.retryAfterS.coerceIn(1, 120) * 1000L)
        // A cancel that arrived during the wait: [runClaimed] drops the id on every outcome, so a requeue here
        // would lose it and the row would be measured after all.
        if (isCancelled()) return Cancelled()
        return Requeue(inPlace = true, reason = "the sidecar was measuring another file ($consecutive/${AvSyncBusyGiveUp.AFTER})")
    }

    /** FR-317-29 — per `avsync` row: how many busy answers in a row, and when the first of that run came.
     *  Reached only from [avSyncWorkerLoop]'s single coroutine (that lane has one worker, and only an
     *  `avsync` row reaches the branch that writes this), so a plain map is enough; [runClaimed] drops the
     *  entry on every terminal outcome, which is the only way a row leaves this state. In memory and not a
     *  column: a restart has freed the lane anyway, and the count means nothing across one. */
    private val avSyncBusyRun = mutableMapOf<String, Pair<Int, Long>>()

    /** What each check has stored, per path, in [StoredFileCheck]'s terms — null when the check's service
     *  is not wired (a test/bootstrap context). */
    private fun storedChecks(jobType: String): Map<String, StoredFileCheck>? = when (jobType) {
        // DEB-3637 (DEB-3633 FR-4) — the step is due when EITHER table lacks a current row: a file with a deep-check
        // row and no timeline row for the same size+mtime is left out of the map, which `due` reads as "no result".
        FileCheckSchedule.VERIFY_JOB -> fileIntegrity?.let { svc ->
            val timelines = svc.timeline.rowsByPath()
            svc.rowsByPath().mapNotNull { (path, r) ->
                val t = timelines[path]?.takeIf { it.size == r.size && it.mtime == r.mtime } ?: return@mapNotNull null
                path to StoredFileCheck(r.size, r.mtime, r.checked_at, r.damage_count > 0 || t.hole_count > 0)
            }.toMap()
        }
        FileCheckSchedule.LENGTHS_JOB -> trackCoverage?.rowsByPath()?.mapValues { (_, r) -> StoredFileCheck(r.size, r.mtime, r.checked_at, r.findings != "[]") }
        // Phase 273 — due-ness is the subtitle check's own (a new sidecar is due though the video is not changed).
        FileCheckSchedule.SUBTITLES_JOB -> subtitleChecks?.let { emptyMap() }
        // Phase 317 — `hasFinding` is deliberately false for every row: with `recheckUnchanged = false`
        // the cadence never reaches a current result anyway, and a row that stored a reason or a reading
        // is equally "done" (FR-317-8).
        FileCheckSchedule.AVSYNC_JOB -> avSync?.rowsCurrentByPath()?.mapValues { (_, r) -> StoredFileCheck(r.size, r.mtime, r.checked_at, false) }
        else -> null
    }

    /** Phase 261 — the outcome of queuing one per-file row. */
    enum class FileEnqueue { INSERTED, PROMOTED, ALREADY_QUEUED }

    /** FR-261-1 — one row per file on the segments lane, deduped per path by the partial unique index (a
     *  duplicate insert is a no-op, not a check-then-insert). No snapshot, no broadcast: nothing renders one
     *  (dev review item 1). An operator's request that meets a waiting row raises it (dev review item 2). */
    fun enqueueFileCheck(jobType: String, unit: FileUnit, priority: Long, defer: Boolean, keepDeferral: Boolean = false): FileEnqueue {
        val key = FileCheckSchedule.dedupeKey(jobType, unit.path)
        val params = json.encodeToString(MediaJobParams.serializer(), MediaJobParams(filePath = unit.path, deferWhilePlaying = defer))
        val inserted = runCatching {
            queries.insert(
                "mj-${genId()}", jobType, unit.item.id, FileCheckSchedule.label(jobType, unit), params, "queued",
                if (priority >= FileCheckSchedule.PRIORITY_OPERATOR) "admin" else "pipeline", epochSeconds(), 1L,
                // Phase 317 (dev review item 3) — the lane comes from the job type: this was hard-coded
                // `"segments"`, which would have put the sweep on the shared pool it must stay off.
                FileCheckSchedule.laneFor(jobType), key, defer.toLong(), priority,
            )
        }.isSuccess
        if (inserted) return FileEnqueue.INSERTED
        if (priority < FileCheckSchedule.PRIORITY_OPERATOR) return FileEnqueue.ALREADY_QUEUED
        val raised = queries.transactionWithResult {
            // DEB-3642 (FR-5) — [keepDeferral]: raise the waiting row to the head but leave it deferred while a play is on.
            if (keepDeferral) queries.raiseQueued(priority, key) else queries.promoteQueued(priority, key)
            queries.changes().executeAsOne() > 0L
        }
        return if (raised) FileEnqueue.PROMOTED else FileEnqueue.ALREADY_QUEUED
    }

    /**
     * DEB-3642 (FR-5) — [path]'s `verify_files` job at the head of the queue: a start the bounds had to rescue has no current
     * deep check, and the next start of the file should get the plan the check makes possible. Still deferred while a play is
     * on (the row asks to wait) and the check itself is niced, so it never competes with the play it is rescuing.
     */
    fun verifyFirst(item: MediaItem, path: String): FileEnqueue? {
        val unit = FileCheckSchedule.units(item).firstOrNull { it.path == path } ?: return null
        return enqueueFileCheck(FileCheckSchedule.VERIFY_JOB, unit, FileCheckSchedule.PRIORITY_RESCUE, defer = true, keepDeferral = true)
    }

    /** Phase 261 (FR-261-8) — what one pass of a file step queued. */
    data class FileCheckPass(val newOrChanged: Int, val byCadence: Int, val alreadyQueued: Int, val stoppedEarly: Boolean) {
        val queued get() = newOrChanged + byCadence
    }

    /**
     * FR-261-3/7/8 — a step's pass is an enqueue, not a job: every due file of [items], new or changed files
     * first (priority 0, with segment work), then cadence re-checks (priority −1, behind everything), each
     * group most recently modified first (254's rule). Rows ask to wait while a TV plays (FR-261-1).
     */
    suspend fun enqueueDueFileChecks(step: PipelineStep, items: List<MediaItem>, shouldStop: () -> Boolean = { false }): FileCheckPass {
        val jobType = FileCheckSchedule.jobTypeFor(step.step) ?: return FileCheckPass(0, 0, 0, false)
        // Phase 317 (FR-317-13) — off means ABSENT: no rows at all, not even the skip rows, so a pipeline
        // run with the sidecar switched off leaves the table exactly as it was.
        if (jobType == FileCheckSchedule.AVSYNC_JOB && avSync?.enabled() != true) return FileCheckPass(0, 0, 0, false)
        val stored = storedChecks(jobType) ?: return FileCheckPass(0, 0, 0, false)
        if (jobType == FileCheckSchedule.SUBTITLES_JOB) return enqueueDueSubtitleChecks(items, shouldStop)
        val nowMs = store.nowMs()
        val currentYear = yearFromEpochMs(nowMs)
        val due = ArrayList<Triple<FileUnit, FileCheckDue, Long>>()
        val skipped = knownFailures.pass(jobType, "unreadable files")
        for (item in items) for (unit in FileCheckSchedule.units(item)) {
            val stamp = FileIntegrityService.stampOf(unit.path) ?: continue
            val why = FileCheckSchedule.due(stored[unit.path], stamp.size, stamp.mtime, nowMs, item.year, currentYear, step) ?: continue
            // DEB-5537 (FR-1) — a file this check could not read, unchanged since: not asked again by the scheduled pass.
            if (knownFailures.skip(jobType, unit.path, stamp.size, stamp.mtime, skipped)) continue
            due += Triple(unit, why, stamp.mtime)
        }
        skipped.log()
        // DEB-3637 (FR-4) — the verify backfill answers the files a device played in the last 30 days first, newest
        // play first, so what a viewer is watching is checked before the rest of the library; then 254's order.
        val playedAt = if (jobType == FileCheckSchedule.VERIFY_JOB) recentPlays(items, nowMs / 1000) else emptyMap()
        due.sortWith(compareBy<Triple<FileUnit, FileCheckDue, Long>> { it.second.ordinal }.thenByDescending { playedAt[it.first.path] ?: 0L }.thenByDescending { it.third })
        var fresh = 0; var cadence = 0; var already = 0
        for ((unit, why, _) in due) {
            if (shouldStop()) return FileCheckPass(fresh, cadence, already, true)
            // Phase 317 (FR-317-8) — animation, a file under two minutes, a file with no original-language
            // track among several: written straight to the table with its reason, in this pass, with no
            // request. The GPU never sees them and they are never counted as clean either.
            if (jobType == FileCheckSchedule.AVSYNC_JOB) {
                val service = avSync
                if (service != null) {
                    val reason = service.skipReason(unit.item, unit.path, service.knownRuntimeS(unit.item, unit.path))
                    if (reason != null) { service.storeSkip(unit.path, reason); already++; continue }
                }
            }
            val priority = if (why == FileCheckDue.NO_RESULT) FileCheckSchedule.PRIORITY_NEW else FileCheckSchedule.PRIORITY_CADENCE
            when (enqueueFileCheck(jobType, unit, priority, defer = true)) {
                FileEnqueue.INSERTED -> if (why == FileCheckDue.NO_RESULT) fresh++ else cadence++
                else -> already++
            }
        }
        return FileCheckPass(fresh, cadence, already, false)
    }

    /** DEB-3637 (FR-4) — path → when a device last played that file (epoch s), for the files played since 30 days ago. */
    private fun recentPlays(items: List<MediaItem>, nowSec: Long): Map<String, Long> {
        val plays = fileIntegrity?.timeline?.lastPlayedByJellyfinId(nowSec - RECENT_PLAY_DAYS * 86_400L)?.takeIf { it.isNotEmpty() } ?: return emptyMap()
        val out = HashMap<String, Long>()
        for (item in items) for (unit in FileCheckSchedule.units(item)) {
            val id = item.episodes.firstOrNull { it.path == unit.path }?.jellyfinId ?: item.jellyfinId
            plays[id]?.let { out[unit.path] = it }
        }
        return out
    }

    /** Phase 273 (FR-273-8) — every video with a sidecar that has no current verdict, or an unsettled one a reference
     *  could now settle, queued as a new file (priority 0, waits while a TV plays). */
    private suspend fun enqueueDueSubtitleChecks(items: List<MediaItem>, shouldStop: () -> Boolean): FileCheckPass {
        val service = subtitleChecks ?: return FileCheckPass(0, 0, 0, false)
        var fresh = 0; var already = 0
        var gone = 0
        for (item in items) for (unit in FileCheckSchedule.units(item)) {
            if (shouldStop()) return FileCheckPass(fresh, 0, already, true)
            // DEB-5537 (FR-3) — a file that is gone is not a job: its stored rows end here and nothing is queued.
            if (FileIntegrityService.stampOf(unit.path) == null) {
                if (service.reconcileGone(unit.path)) gone++
                knownFailures.forgetAllFor(unit.path)
                continue
            }
            if (!service.isDue(unit.path)) continue
            when (enqueueFileCheck(FileCheckSchedule.SUBTITLES_JOB, unit, FileCheckSchedule.PRIORITY_NEW, defer = true)) {
                FileEnqueue.INSERTED -> fresh++
                else -> already++
            }
        }
        if (gone > 0) Logger.info("check_subtitles: $gone video(s) are no longer on disk — their subtitle rows were dropped, nothing queued", "jobs")
        return FileCheckPass(fresh, 0, already, false)
    }

    /** Phase 273 (FR-273-9) — the hook found a sidecar whose reference must be fetched or decoded first: queue that
     *  video's check, waiting while a TV plays. */
    fun enqueueSubtitleCheck(item: MediaItem, videoPath: String): FileEnqueue {
        val unit = FileCheckSchedule.units(item).firstOrNull { it.path == videoPath } ?: FileUnit(item, videoPath, null)
        // DEB-5537 (FR-3) — the hook can name a video that has since gone; there is nothing to check.
        if (FileIntegrityService.stampOf(videoPath) == null) return FileEnqueue.ALREADY_QUEUED
        return enqueueFileCheck(FileCheckSchedule.SUBTITLES_JOB, unit, FileCheckSchedule.PRIORITY_NEW, defer = true)
    }

    /** Phase 261 (FR-261-10) — the title page's Checks card, from this queue's own collaborators. */
    fun titleChecks(item: MediaItem, config: dev.jellystructure.config.AppConfig): TitleChecksDto =
        TitleChecks(db, store, stepRuns, fileIntegrity, trackCoverage, subtitleChecks, avSync).forItem(item, config)

    /**
     * FR-317-41 — why a forced A/V sync re-measure of this title would change nothing, or null when it can.
     * The same rule the Checks card's disabled ↻ is drawn from ([dev.jellystructure.media.TitleChecks.avSyncRefreshBlock]),
     * so the route answers 409 to exactly what the page shows blocked.
     */
    fun avSyncRefreshBlock(item: MediaItem): String? {
        val service = avSync?.takeIf { it.enabled() } ?: return null
        val rows = service.rowsByPath()
        val readings = FileCheckSchedule.units(item).map { service.readingFor(it.path, rows, runtimeS = service.knownRuntimeS(item, it.path)) }
        return dev.jellystructure.media.TitleChecks.avSyncRefreshBlock(readings)
    }

    /** Phase 261 — Check now's answer: how many files it looked at, rows it queued, waiting rows it raised. */
    @kotlinx.serialization.Serializable
    data class TitleChecks(
        val files: Int, val queued: Int, val promoted: Int,
        /** DEB-6347 (FR-10.3) — each job type's own queued + raised count, so a part's line says what it queued and not the whole run's. Not on the wire. */
        @kotlinx.serialization.Transient val byType: Map<String, Int> = emptyMap(),
    )

    /** FR-254-6 / FR-255-6 via FR-261-1 — an operator's Check now: the same per-file rows, first in the lane,
     *  never deferred. Without [force], each check takes only the files it has no current result for. */
    fun enqueueTitleChecks(item: MediaItem, force: Boolean, jobTypes: List<String> = FileCheckSchedule.JOB_TYPES): TitleChecks {
        val units = FileCheckSchedule.units(item)
        var queued = 0; var promoted = 0
        val touched = mutableSetOf<String>()
        val byType = mutableMapOf<String, Int>()
        for (jobType in jobTypes) {
            val stored = storedChecks(jobType) ?: continue
            for (unit in units) {
                if (jobType == FileCheckSchedule.SUBTITLES_JOB) {
                    if (!subtitleChecks!!.isDue(unit.path, force)) continue
                } else if (!force) {
                    val stamp = FileIntegrityService.stampOf(unit.path) ?: continue
                    val row = stored[unit.path]
                    if (row != null && row.size == stamp.size && row.mtime == stamp.mtime) continue
                }
                when (enqueueFileCheck(jobType, unit, FileCheckSchedule.PRIORITY_OPERATOR, defer = false)) {
                    FileEnqueue.INSERTED -> { queued++; byType[jobType] = (byType[jobType] ?: 0) + 1; touched += unit.path }
                    FileEnqueue.PROMOTED -> { promoted++; byType[jobType] = (byType[jobType] ?: 0) + 1; touched += unit.path }
                    FileEnqueue.ALREADY_QUEUED -> touched += unit.path
                }
            }
        }
        return TitleChecks(touched.size, queued, promoted, byType)
    }

    /** FR-254-10/11 — replace each damaged file from its clean copy, or (only where the operator chose
     *  it, for a file with no source) the lossy remux. One writer per file via [MediaFileLock]. */
    private suspend fun runFileDamageRepair(row: Media_job, params: MediaJobParams): Outcome {
        val service = fileIntegrity ?: return Failure("File integrity service not available")
        val paths = params.repairPaths?.takeIf { it.isNotEmpty() } ?: return Failure("Missing paths")
        val lossy = row.type == "file_lossy_repair"
        val refusals = mutableListOf<String>()
        for ((index, path) in paths.withIndex()) {
            if (cancelRunning) return Cancelled()
            val refusal = if (lossy) {
                if (FfmpegRunner.repairTracksLayout(path)) { service.check(path); null } else "ffmpeg couldn't remux it"
            } else service.replaceFromSource(path, configStore.current)
            if (refusal != null) refusals += "${path.substringAfterLast('/')}: $refusal"
            val done = index + 1
            queries.updateProgress(done.toDouble() / paths.size * 100.0, null, done.toLong(), null, row.id)
            broadcastSnapshot(row.id)
        }
        val fixed = paths.size - refusals.size
        mediaHistory.record(
            row.media_id, row.type,
            (if (lossy) "LOSSY remux (damaged moments discarded)" else "replaced from the clean copy in qBittorrent; damaged originals kept in .js-quarantine") +
                " — fixed=$fixed failed=${refusals.size} of ${paths.size}" + refusals.joinToString("") { " · $it" },
        )
        if (fixed > 0) store.resolve(row.media_id)?.let { runCatching { postWriteSync(it) } }
        // Phase 268 (FR-268-1) — a replaced file's size is recorded now, not at the next pass.
        // DEB-8897 (FR-1) — and its tracks and stamp, through the same function as the hourly pass.
        if (fixed > 0) runCatching { trackReprobe?.pass(paths) ?: store.refreshFileSizes(paths) }
        return if (refusals.isEmpty()) Success else Failure(refusals.joinToString(" · "))
    }

    suspend fun enqueueFileDamageRepair(item: dev.jellystructure.model.MediaItem, paths: List<String>, lossy: Boolean): MediaJobSnapshot =
        enqueue(
            if (lossy) "file_lossy_repair" else "file_replace_from_source", item.id,
            (if (lossy) "Make playable (lossy)" else "Replace from clean copy") + ": ${paths.size} file${if (paths.size != 1) "s" else ""}",
            MediaJobParams(repairPaths = paths), fileCount = paths.size,
        )

    /**
     * Phase 220 (FR-220-4) — the one-time backfill: every served variant for every item in the library,
     * on the media lane (BACKGROUND gate, like every job here), resumable because [RaviloArtworkService.presize]
     * skips entries that are already fresh, reported on Activity like any other job. Enqueued by
     * [enqueuePresizeBackfill] at boot until its marker exists.
     */
    /** Phase 278 (FR-278-7) — music's *Convert…*, one file at a time on the media lane. */
    /** Phase 284 — one album's files through the tag writer (moments B and D); the album id is the job's owner. */
    var tagWriter: (suspend (String, suspend (Int) -> Unit, () -> Boolean) -> String?)? = null

    private suspend fun runWriteTags(row: Media_job): Outcome {
        val write = tagWriter ?: return Failure("Music is not set up on this server")
        val reason = write(row.media_id, { done -> queries.updateProgress(0.0, null, done.toLong(), null, row.id); broadcastSnapshot(row.id) }, { cancelRunning })
        if (cancelRunning) return Cancelled()
        return if (reason == null) Success else Failure(reason)
    }

    private suspend fun runConvertAudio(row: Media_job, params: MediaJobParams): Outcome {
        val convert = audioConverter ?: return Failure("Music is not set up on this server")
        val paths = params.repairPaths.orEmpty().ifEmpty { return Failure("Nothing to convert") }
        val reason = convert(row.media_id, paths, { done ->
            queries.updateProgress(done.toDouble() / paths.size * 100.0, null, done.toLong(), null, row.id)
            broadcastSnapshot(row.id)
        }, { cancelRunning })
        if (cancelRunning) return Cancelled()
        return if (reason == null) Success else Failure(reason)
    }

    private suspend fun runPresizeArtwork(row: Media_job): Outcome {
        val svc = artworkService ?: return Failure("Image cache not available")
        val items = store.allItems()
        var produced = 0
        for ((index, item) in items.withIndex()) {
            if (cancelRunning) return Cancelled()
            produced += runCatching { svc.presize(item) }.getOrElse { e ->
                Logger.warn("presize_artwork: ${item.id} failed — ${e.message}", "tv-image"); 0
            }
            val done = index + 1
            queries.updateProgress(done.toDouble() / items.size.coerceAtLeast(1) * 100.0, null, done.toLong(), null, row.id)
            if (done % 25 == 0) broadcastSnapshot(row.id)
        }
        svc.markBackfillDone()
        Logger.info("presize_artwork: $produced image variant(s) produced for ${items.size} item(s)", "tv-image")
        return Success
    }

    /** Phase 220 (FR-220-4) — idempotent: one active backfill at a time, none once the marker exists. */
    suspend fun enqueuePresizeBackfill(): MediaJobSnapshot? {
        val svc = artworkService ?: return null
        if (svc.backfillDone()) return null
        val count = store.allItems().size
        if (count == 0) return null
        val r = enqueueDeduped("presize_artwork", "library", "Pre-size TV artwork for the whole library", MediaJobParams(), count, "presize:library", "media")
        return if (r.deduped) null else r.snapshot
    }

    // ── segments queue: N-concurrent-by-config work, Phase 164, worker count now shared (Phase 213) ────

    private suspend fun runSegmentsJobBody(row: Media_job): Outcome {
        fun isCancelled() = row.id in cooperativeCancelledIds
        // Phase 254/255, per file since Phase 261 — read-only file checks ride this queue; they need no segment store.
        if (row.type in FileCheckSchedule.JOB_TYPES) return runFileCheck(row, isCancelled = ::isCancelled)
        val segStore = segmentStore ?: return Failure("Segments store not available")
        // Phase 222 — the library-wide envelope backfill has no single item (media_id = "library").
        if (row.type == "waveform_backfill") return runWaveformBackfill(row, segStore, isCancelled = ::isCancelled)
        val item = store.resolve(row.media_id) ?: return Failure("Media item no longer exists")
        val params = runCatching { json.decodeFromString(MediaJobParams.serializer(), row.params) }.getOrNull() ?: return Failure("Corrupt job parameters")
        if (isCancelled()) return Cancelled()
        return when (row.type) {
            "segments_movie" -> runSegmentsMovie(row, item, params, segStore, isCancelled = ::isCancelled)
            "segments_season" -> runSegmentsSeason(row, item, params, segStore, isCancelled = ::isCancelled)
            "segments_episodes" -> runSegmentsEpisodes(row, item, params, segStore, isCancelled = ::isCancelled)
            "waveform_unit" -> runWaveformUnit(row, item, params, segStore, isCancelled = ::isCancelled)
            else -> Failure("Unknown segments job type '${row.type}'")
        }
    }

    // ── Phase 222 (FR-222-6): the stored waveform envelope, computed once per file on this lane ─────

    /** Every unit of [item] the editor can open, as (path, episodeKey, episodeNumber). */
    private fun waveformUnits(item: dev.jellystructure.model.MediaItem): List<Triple<String, String, Int>> =
        if (item.kind == dev.jellystructure.model.MediaKind.TV_SHOW) DuplicateEpisodes.deduped(item.episodes).map { Triple(it.path, it.filename, it.episodeNumber ?: 0) }
        else listOf(Triple(item.path, "", 0))

    /** Computes and stores one unit's envelope. A decode failure is stored too (bucket_ms = 0) so the
     *  backfill never re-reads a file it already knows it cannot decode. */
    private suspend fun computeAndStoreEnvelope(segStore: MediaSegmentStore, itemId: String, path: String, key: String, n: Int): Boolean {
        val peaks = FfmpegRunner.computeEnvelope(path, WAVEFORM_BUCKET_MS)
        if (peaks == null) {
            segStore.putWaveform(itemId, key, n, 0L, ByteArray(0))
            return false
        }
        segStore.putWaveform(itemId, key, n, WAVEFORM_BUCKET_MS, peaks)
        return true
    }

    private suspend fun runWaveformBackfill(row: Media_job, segStore: MediaSegmentStore, isCancelled: () -> Boolean): Outcome {
        val units = store.allItems().flatMap { item -> waveformUnits(item).map { item.id to it } }
            .filterNot { (id, u) -> segStore.hasWaveform(id, u.second, u.third) }
        var stored = 0
        var unavailable = 0
        for ((i, pair) in units.withIndex()) {
            if (isCancelled()) return Cancelled()
            val (id, u) = pair
            if (computeAndStoreEnvelope(segStore, id, u.first, u.second, u.third)) stored++ else unavailable++
            if ((i + 1) % 5 == 0 || i + 1 == units.size) segmentsProgress(row.id, i + 1, units.size)
        }
        Logger.info("waveform_backfill: $stored envelope(s) stored, $unavailable file(s) without decodable audio, ${units.size} examined", "pipeline")
        return Success
    }

    private suspend fun runWaveformUnit(row: Media_job, item: dev.jellystructure.model.MediaItem, params: MediaJobParams, segStore: MediaSegmentStore, isCancelled: () -> Boolean): Outcome {
        val target = params.segmentEpisodeKeys?.firstOrNull()
        val unit = waveformUnits(item).firstOrNull { u -> if (target == null) u.second == "" else target == "${u.second}#${u.third}" }
            ?: return Failure("Episode not found")
        if (isCancelled()) return Cancelled()
        return if (computeAndStoreEnvelope(segStore, item.id, unit.first, unit.second, unit.third)) Success
        else Failure("Couldn't decode this file's audio")
    }

    /** Phase 222 (FR-222-6) — idempotent: one active backfill at a time, none when every unit already has
     *  an envelope (or a recorded failure). Called once at boot, in the background. */
    suspend fun enqueueWaveformBackfill(): MediaJobSnapshot? {
        val segStore = segmentStore ?: return null
        val missing = store.allItems().sumOf { item -> waveformUnits(item).count { !segStore.hasWaveform(item.id, it.second, it.third) } }
        if (missing == 0) return null
        val r = enqueueSegments("waveform_backfill", "library", "Waveforms for the intro & credits editor ($missing file(s) to read)", MediaJobParams(), missing, "wave:library")
        return if (r.deduped) null else r.snapshot
    }

    /** Phase 222 (FR-222-6) — the trim view opened a unit with no envelope yet: queue exactly that one,
     *  deduped, so the operator gets it minutes later without the request path ever spawning ffmpeg. */
    suspend fun enqueueWaveformUnit(item: dev.jellystructure.model.MediaItem, episodeKey: String, episodeNumber: Int, label: String): SegmentEnqueueResult =
        enqueueSegments(
            "waveform_unit", item.id, "Waveform · $label",
            MediaJobParams(segmentEpisodeKeys = if (episodeKey.isEmpty()) null else listOf("$episodeKey#$episodeNumber")),
            1, "wave:${item.id}:$episodeKey:$episodeNumber",
        )

    private fun segmentPipelineSettings(): Pair<List<String>, Boolean> {
        val step = configStore.current.scan.pipeline.firstOrNull { it.step == "detect_segments" }
        return (step?.chapterKeywords ?: emptyList()) to (step?.detectFingerprint ?: false)
    }

    /** DEB-11744 (FR-12.6) — Intro & credits' measured pace, per running job: episodes finished over the time since the phase began. */
    private val pace = RateMeter()
    private fun nowMs(): Long = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()

    private suspend fun segmentsProgress(jobId: String, done: Int, total: Int) {
        val pct = if (total > 0) (done.toDouble() / total * 100.0) else 100.0
        val eta = pace.note(jobId, done, total, nowMs())
        queries.updateProgress(pct, null, done.toLong(), eta, jobId)
        broadcastSnapshot(jobId)
    }

    private suspend fun segmentsDetail(jobId: String, filesDone: Int, detail: String?) {
        // The fingerprint passes name the episode they are on as *(3/10)*; that is the episode count the pace is measured over. A line with no count
        // (*correlating …*) keeps the last pace rather than blanking it.
        val eta = SegmentDetail.position(detail)?.let { (i, n) -> pace.note(jobId, i - 1, n, nowMs()) } ?: pace.etaSeconds(jobId)
        queries.updateProgress(100.0, detail, filesDone.toLong(), eta, jobId)
        broadcastSnapshot(jobId)
    }

    /** DEB-11744 (FR-4.2) — seconds one episode has taken on this running job, or null while none has finished since the phase began. */
    fun paceSeconds(jobId: String): Long? = pace.secondsPerUnit(jobId)

    private suspend fun runSegmentsMovie(row: Media_job, item: dev.jellystructure.model.MediaItem, params: MediaJobParams, segmentStore: MediaSegmentStore, isCancelled: () -> Boolean): Outcome {
        val (chapterKeywords, _) = segmentPipelineSettings()
        // A movie's only detection tier is chapter/heuristic — detectSegments' fingerprint tier is
        // gated on MediaKind.TV_SHOW and would be a no-op here anyway; calling this directly (instead
        // of detectSegments) is what gives this job real progress/cancel granularity.
        PipelineStepOps.detectChapterAndHeuristic(item, segmentStore, chapterKeywords, force = params.segmentForce, isCancelled = isCancelled, mediaHistory = mediaHistory) { done, total ->
            segmentsProgress(row.id, done, total)
        }
        return if (isCancelled()) Cancelled() else Success
    }

    private suspend fun runSegmentsSeason(row: Media_job, item: dev.jellystructure.model.MediaItem, params: MediaJobParams, segmentStore: MediaSegmentStore, isCancelled: () -> Boolean): Outcome {
        val season = params.segmentSeason ?: return Failure("Missing season")
        val seasonEpisodes = item.episodes.filter { (it.seasonNumber ?: 0) == season && it.partCount == 1 }
        if (seasonEpisodes.isEmpty()) return Failure("No eligible episodes in this season")
        val (chapterKeywords, detectFingerprint) = segmentPipelineSettings()
        val force = params.segmentForce
        // DEB-5535 (FR-3) — a deferrable season job steps aside at each unit boundary while a play runs (the claim's own
        // rule, FR-295-1); a title's own Detect segments is not deferrable and never does.
        val yieldNow = { yieldsToPlayback(row) }
        val fingerprintSeason = detectFingerprint && fingerprintService != null && seasonEpisodes.size >= 2

        var openBefore = 0
        val outcome = PipelineStepOps.runSeasonSegments(
            done = params.segmentDone,
            runFingerprint = fingerprintSeason,
            isCancelled = isCancelled,
            heuristic = { skip, onKeyDone ->
                PipelineStepOps.detectChapterAndHeuristic(
                    item.copy(episodes = seasonEpisodes), segmentStore, chapterKeywords, force = force, isCancelled = isCancelled, mediaHistory = mediaHistory,
                    onEpisodeDone = { done, total -> segmentsProgress(row.id, done, total) },
                    yieldToPlayback = yieldNow, skipEpisodeKeys = skip, onEpisodeKeyDone = onKeyDone,
                )
            },
            intro = {
                PipelineStepOps.detectIntroFingerprintsForSeason(
                    item, segmentStore, fingerprintService!!, seasonEpisodes, force = force,
                    reportDetail = { detail -> segmentsDetail(row.id, seasonEpisodes.size, detail) },
                    isCancelled = isCancelled, mediaHistory = mediaHistory, yieldToPlayback = yieldNow,
                )
            },
            // Phase 159 (FR-159-3) — outro/credits counterpart, same season-scoped shape.
            outro = {
                openBefore = PipelineStepOps.openHeuristicCreditsCount(item.id, seasonEpisodes, segmentStore)
                PipelineStepOps.detectOutroFingerprintsForSeason(
                    item, segmentStore, fingerprintService!!, seasonEpisodes, force = force,
                    reportDetail = { detail -> segmentsDetail(row.id, seasonEpisodes.size, detail) },
                    isCancelled = isCancelled, mediaHistory = mediaHistory, yieldToPlayback = yieldNow,
                )
            },
        )
        // DEB-11089 (159 FR-SEG2-3b) — the season's visit record: rows that stopped being open heuristic are the ones upgraded.
        stepRuns?.let { runs ->
            PipelineStepOps.recordOutroVisit(outcome, fingerprintSeason, openBefore - PipelineStepOps.openHeuristicCreditsCount(item.id, seasonEpisodes, segmentStore).coerceAtMost(openBefore)) {
                runs.record(item.id, PipelineStepOps.outroVisitStep(season), StepRunStore.OK, it)
            }
        }
        return when (outcome) {
            PipelineStepOps.SeasonRunOutcome.Finished -> Success
            PipelineStepOps.SeasonRunOutcome.Cancelled -> Cancelled()
            is PipelineStepOps.SeasonRunOutcome.Yielded ->
                Requeue(inPlace = true, reason = "waiting for playback to end (${outcome.done.size} unit(s) already done)", nextParams = params.copy(segmentDone = outcome.done))
        }
    }

    /** Episodes redetect deliberately skips the fingerprint tier — it's a pairwise, whole-season
     *  consensus algorithm; dropping the unselected siblings from comparison would degrade the
     *  consensus for everyone, not just narrow the work (matches `SegmentRoutes.kt`'s existing
     *  `redetectEpisodes` behavior, which this job type replaces the direct-launch version of). */
    private suspend fun runSegmentsEpisodes(row: Media_job, item: dev.jellystructure.model.MediaItem, params: MediaJobParams, segmentStore: MediaSegmentStore, isCancelled: () -> Boolean): Outcome {
        val keys = params.segmentEpisodeKeys?.toSet() ?: return Failure("Missing episode selection")
        val selected = item.episodes.filter { it.partCount == 1 && "${it.filename}#${it.episodeNumber}" in keys }
        if (selected.isEmpty()) return Failure("No matching episodes")
        val (chapterKeywords, _) = segmentPipelineSettings()

        PipelineStepOps.detectChapterAndHeuristic(item.copy(episodes = selected), segmentStore, chapterKeywords, force = params.segmentForce, isCancelled = isCancelled, mediaHistory = mediaHistory) { done, total ->
            segmentsProgress(row.id, done, total)
        }
        return if (isCancelled()) Cancelled() else Success
    }

    // ── subtitles queue: prewarm_subtitles, Phase 213 ───────────────────────────

    /** One job = one movie/series' embedded text subtitles extracted to WebVTT (DEB-2205 FR-6). See
     *  [PipelineStepOps.prewarmSubtitles] for the per-file playback/cancel checks — this function only translates
     *  its outcome into a queue [Outcome]. */
    private suspend fun runSubtitlesJob(row: Media_job): Outcome {
        fun isCancelled() = row.id in cooperativeCancelledIds
        val item = store.resolve(row.media_id) ?: return Failure("Media item no longer exists")
        if (isCancelled()) return Cancelled()
        val cache = embeddedSubtitles ?: return Failure("Subtitle extraction is not set up on this server")

        var extracted = 0
        val outcome = PipelineStepOps.prewarmSubtitles(
            item, cache,
            onFileExtracted = { extracted++ },
            isCancelled = ::isCancelled,
            references = subtitleChecks?.references,
            yieldToPlayback = { yieldsToPlayback(row) },   // Phase 295 (FR-295-1)
        )
        return when (outcome) {
            is PipelineStepOps.PrewarmOutcome.Warmed -> {
                Logger.info("prewarm_subtitles: ${outcome.count} file(s) with embedded text subtitles extracted for '${item.title}'", "jobs")
                Success
            }
            PipelineStepOps.PrewarmOutcome.Skipped -> Success
            PipelineStepOps.PrewarmOutcome.Cancelled -> Cancelled()
            is PipelineStepOps.PrewarmOutcome.Deferred ->
                Requeue(inPlace = true, reason = "waiting for playback to end (${outcome.warmedSoFar} already extracted)")
            is PipelineStepOps.PrewarmOutcome.Failed -> {
                val params = runCatching { json.decodeFromString(MediaJobParams.serializer(), row.params) }.getOrNull() ?: return Failure("Corrupt job parameters")
                val attempt = params.subtitleRetryCount + 1
                if (attempt > 3) {
                    Failure("ffmpeg could not extract subtitles from ${outcome.files} file(s) after 3 attempts — giving up")
                } else {
                    val backoffMinutes = attempt * 5
                    Requeue(
                        inPlace = false,
                        reason = "ffmpeg could not extract subtitles from ${outcome.files} file(s) — retrying in $backoffMinutes min (attempt $attempt/3)",
                        delayMs = backoffMinutes * 60_000L,
                        nextParams = params.copy(subtitleRetryCount = attempt),
                    )
                }
            }
        }
    }

    // ── shared helpers ───────────────────────────────────────────────────────

    private suspend fun postWriteSync(item: dev.jellystructure.model.MediaItem) {
        val cfg = configStore.current
        if (!item.jellyfinId.isNullOrBlank() && cfg.apiKeys.jellyfinUrl.isNotBlank()) {
            // Bug fix (live report, 2026-08-16) — this ran after a reorder/remove job had just physically
            // remuxed the file (its actual stream layout on disk changed), but used the default
            // ValidationOnly mode, which "skips the re-read if the item was recently refreshed"
            // (JellyfinClient.refreshItem's own doc). A remux is exactly the case that must force a
            // real re-read regardless of recency — otherwise Jellyfin's cached MediaStreams can stay
            // stale relative to the new on-disk layout until some unrelated later full sync catches up.
            jellyfinClient.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, item.jellyfinId, full = true)
        }
        arrRescan?.nudge(item)
    }

    private fun reVoteSeriesLanguage(episodes: List<dev.jellystructure.model.Episode>): String? {
        val votes = mutableMapOf<String, Int>()
        for (e in episodes) {
            e.tracks.firstOrNull { it.kind == TrackKind.AUDIO }?.language
                ?.let { LanguageResolver.normalize(it) }
                ?.let { votes[it] = (votes[it] ?: 0) + 1 }
        }
        return votes.maxByOrNull { it.value }?.key
    }

    /** Null = the seeding guard passed; non-null = the [Failure] to short-circuit the job with. */
    private suspend fun guard(path: String): Outcome? = when (val g = seedingGuard.check(path, configStore.current, inPlace = false)) {  // a remux renames a new file in (315)
        is SeedingCheckResult.Blocked -> Failure(g.message)
        is SeedingCheckResult.Unreachable -> Failure("qBittorrent unreachable: ${g.reason}")
        else -> null
    }

    private fun onProgress(jobId: String, pct: Double, speed: String?, etaSeconds: Long?) {
        queries.updateProgress(pct, speed, 0, etaSeconds, jobId)
        kotlinx.coroutines.runBlocking { broadcastSnapshot(jobId) }
    }

    /** Preflight (FR B.3): refuse to start unless free space on the target filesystem ≥ source size +
     *  10% — the temp copy is a second full-size file living alongside the original during the remux. */
    private suspend fun preflightDiskSpace(filePath: String): Boolean {
        val dir = filePath.substringBeforeLast('/', ".")
        val sourceBytes = fileSizeBytes(filePath) ?: return true  // can't stat the source — don't block on it
        val escapedDir = dir.replace("'", "'\\''")
        val out = shellCapture("df -B1 --output=avail '$escapedDir' 2>/dev/null | tail -n1")
        val availBytes = out?.trim()?.toLongOrNull() ?: return true  // df unavailable/unparseable — don't block
        val required = ContainerConversion.requiredFreeBytes(sourceBytes)
        if (availBytes < required) {
            Logger.warn("disk preflight failed for '$filePath': need ~${required / 1_048_576}MB, have ${availBytes / 1_048_576}MB free", "jobs")
            return false
        }
        return true
    }

    private fun fileSizeBytes(filePath: String): Long? {
        val escaped = filePath.replace("'", "'\\''")
        val out = shellCapture("stat -c '%s' '$escaped' 2>/dev/null")
        return out?.trim()?.toLongOrNull()
    }

    private suspend fun tmpFileFor(row: Media_job): String? {
        val item = store.resolve(row.media_id) ?: return null
        if (row.type == ContainerConversion.JOB_TYPE) return ContainerConversion.workPathOf(item.path)   // DEB-2051
        val params = runCatching { json.decodeFromString(MediaJobParams.serializer(), row.params) }.getOrNull() ?: return null
        if (row.type == AV_SHIFT_JOB) return params.avShift?.let { WorkFiles.pathFor(it.path, WorkFiles.Kind.AV_SHIFT) }   // DEB-11781
        val path = if (params.episodeFilename != null)
            item.episodes.firstOrNull { it.filename == params.episodeFilename }?.path
        else item.path
        return path?.let { FfmpegRunner.tmpPath(it) }
    }

    private fun snapshotOf(id: String): MediaJobSnapshot? = queries.findById(id).executeAsOneOrNull()?.let { toSnapshot(it) }

    private suspend fun broadcastSnapshot(id: String) {
        snapshotOf(id)?.let { broadcaster.broadcast(JobEvent.MediaJobUpdate(it)) }
    }

    private fun toSnapshot(row: Media_job): MediaJobSnapshot = MediaJobSnapshot(
        id = row.id, type = row.type, mediaId = row.media_id, label = row.label, state = row.state,
        enqueuedBy = row.enqueued_by, createdAt = row.created_at, startedAt = row.started_at,
        finishedAt = row.finished_at, error = row.error, fileCount = row.file_count.toInt(),
        filesDone = row.files_done.toInt(), pct = row.pct, speed = row.speed, etaSeconds = row.eta_seconds,
        lane = row.lane,
    )

    /** Test seam (DEB-1673): the one place [cancel] reaches a shell, so a test can prove which lanes never do. */
    internal var shellFireAndForget: (String) -> Unit = { fireAndForget(it) }

    /** Test seam (DEB-1673): is a media-lane cancel pending for the NEXT media job to trip over? */
    internal fun mediaCancelPending(): Boolean = cancelRunning

    @OptIn(ExperimentalForeignApi::class)
    private fun fireAndForget(cmd: String) {
        val pipe = popen("$cmd >/dev/null 2>&1 &", "r") ?: return
        pclose(pipe)
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun shellCapture(cmd: String): String? = memScoped {
        val pipe = popen(cmd, "r") ?: return null
        val sb = StringBuilder()
        val buf = allocArray<ByteVar>(4096)
        while (fgets(buf, 4096, pipe) != null) sb.append(buf.toKString())
        pclose(pipe)
        sb.toString()
    }

    private fun epochSeconds(): Long = dev.jellystructure.nowEpochSec()

    companion object {
        /** Phase 262 (FR-262-1) — one rule: a row waits for playback only if it asked to AND the household
         *  switch (`scan.defer_while_playing`) is on. */
        fun deferDecision(rowDefers: Boolean, householdDefers: Boolean): Boolean = rowDefers && householdDefers

        /** Phase 295 (FR-295-1) — the one playback rule, for a waiting row (the claim, with the row's flag applied by
         *  `nextQueuedNotDeferred`) and for a running one (the pre-warm walk between streams) alike. */
        fun waitsForPlayback(rowDefers: Boolean, householdDefers: Boolean, playing: Boolean): Boolean =
            deferDecision(rowDefers, householdDefers) && playing

        /** Every queue name — Phase 260's route validates against THIS list, not a copy.
         *
         *  Phase 317 (dev review item 2) added `avsync`, which is NOT one of [SHARED_POOL_LANES]: it has a
         *  worker of its own ([avSyncWorkerLoop]). The shared pool must never claim from it, or a 22-hour
         *  sweep would hold one of three shared workers for the whole sweep and starve segment detection. */
        val QUEUE_NAMES = listOf("media", "segments", "subtitles", FileCheckSchedule.AVSYNC_LANE)
        /** The lanes the shared worker pool (213) draws from. */
        val SHARED_POOL_LANES = listOf("media", "segments", "subtitles")
        /** Phase 261 (FR-261-1) — job types migration 53 cancelled; kept in Recent until pruned, never retried. */
        val RETIRED_TYPES = setOf("file_integrity_sweep", "track_coverage_sweep", "file_integrity_title")
        /** FR-213-1 — the media queue's bulk run; executed by its caller, never by the pool. */
        const val BULK_REORDER_TYPE = "bulk_reorder"
        const val BULK_RESTART_ERROR = "Interrupted by a restart — run the bulk reorder again"

        /** DEB-2051 (FR-7) — a restart counts as a failure at the step it reached; the original is as it was. */
        const val CONVERT_RESTART_ERROR = "Interrupted by a restart — the original was not changed; start the migration again"

        /** DEB-2051 (FR-4) — the finished jobs whose size over time says how long a whole-file copy takes. */
        val REMUX_CLASS_TYPES = listOf("reorder", "remove", ContainerConversion.JOB_TYPE)
        /** Phase 260 (FR-260-6) — the synthetic Recent record's type. */
        const val QUEUE_EMPTIED_TYPE = "queue_emptied"
        /** Phase 314 — a file every device can play directly: one file, one kind (FileFixService). */
        const val FILE_FIX_JOB = "file_fix"

        /** DEB-11781 (FR-3) — Shift audio: one file's sound moved by its measured offset, on the media lane. */
        const val AV_SHIFT_JOB = "av_shift"
        fun avShiftKey(path: String) = "avshift:$path"

        /** DEB-11744 (FR-8.2) — the Intro & credits job types whose lines are filed under the run that queued them, and the part that reads them. */
        val SEGMENT_RUN_TYPES: Set<String> = setOf("segments_movie", "segments_season", "segments_episodes")
        const val SEGMENTS_STEP = "detect_segments"

        /** DEB-11744 — how many waiting rows a feature page reads to group (a library's file checks are thousands), and how many ids one UPDATE carries. */
        const val QUEUED_REFS_MAX = 50_000
        private const val CANCEL_CHUNK = 500

        /** DEB-2198 (FR-10.5) — the job types a title's Checks card shows a row for; one of them finishing for a person's click moves that card. */
        val TITLE_CARD_JOB_TYPES: Set<String> = FileCheckSchedule.JOB_TYPES.toSet() +
            setOf("segments_movie", "segments_season", "segments_episodes", "prewarm_subtitles", FILE_FIX_JOB)
    }
}

private fun Boolean.toLong(): Long = if (this) 1L else 0L

/** Phase 261 (FR-261-2) — one line of the Jobs view per per-file check type; the number of jobs is the status. */
@kotlinx.serialization.Serializable
data class JobGroup(
    val type: String,
    val label: String,
    /** Phase 317 (FR-317-14) — the lane this group's rows ride, from [FileCheckSchedule.laneFor]. Added so
     *  the group row badges itself instead of saying `segments` for every type; the Running card beside it
     *  reads the row's own lane and the two disagreed on screen for the `avsync` group. */
    val lane: String = "segments",
    val waiting: Int,
    val running: List<MediaJobSnapshot>,
    @kotlinx.serialization.SerialName("done_today") val doneToday: Int,
    @kotlinx.serialization.SerialName("failed_today") val failedToday: Int,
    @kotlinx.serialization.SerialName("findings_today") val findingsToday: Int,
)

/** Phase 261 — `GET /api/jobs/groups/{type}`: the expanded group line. */
@kotlinx.serialization.Serializable
data class JobGroupRows(val running: List<MediaJobSnapshot>, val queued: List<MediaJobSnapshot>, val recent: List<MediaJobSnapshot>)

/** Phase 260 (FR-260-1) — `POST /api/jobs/empty`'s answer: removed per queue, and the running jobs left alone. */
@kotlinx.serialization.Serializable
data class EmptyQueuesResult(
    val removed: Map<String, Int>,
    @kotlinx.serialization.SerialName("kept_running") val keptRunning: List<MediaJobSnapshot>,
)

/** DEB-2197 (FR-8.3) — what emptying one feature did: how many waiting jobs it removed, and the running ones it left alone. */
data class EmptyFeatureResult(val removed: Int, val keptRunning: List<MediaJobSnapshot>)

/** DEB-2197 (FR-8.4) — the feature's History entry: *Emptied File health · 9600 waiting removed*. Pure, so the wording is tested. */
internal fun featureEmptiedLabel(featureName: String, removed: Int): String = "Emptied $featureName · $removed waiting removed"

/** Phase 260 (FR-260-6) — the Recent record's own sentence: *Emptied the segments queue · 6 waiting intro &
 *  credits detections removed*. Pure, so the wording is tested rather than eyeballed. */
internal fun emptiedLabel(lane: String, removed: Int): String {
    val what = when (lane) {
        // Phase 261 — the segments queue holds the per-file checks too; the sentence names both.
        "segments" -> if (removed == 1) "file check or intro & credits detection" else "file checks and intro & credits detections"
        "subtitles" -> if (removed == 1) "subtitle pre-warm" else "subtitle pre-warms"
        else -> if (removed == 1) "job" else "jobs"
    }
    return "Emptied the $lane queue · $removed waiting $what removed"
}

// Concurrent HTTP handlers can call enqueue() at the same time — AtomicInt (not a plain var) keeps the
// id suffix collision-free under real concurrency, matching the AtomicInt usage in the scan worker pool.
private val jobSeq = kotlin.concurrent.AtomicInt(0)
private fun genId(): String = "${dev.jellystructure.nowEpochSec()}-${jobSeq.incrementAndGet()}"
