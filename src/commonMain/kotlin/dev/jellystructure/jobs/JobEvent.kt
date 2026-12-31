package dev.jellystructure.jobs

import dev.jellystructure.model.MediaItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed class JobEvent {
    @Serializable @SerialName("started")
    data class Started(val jobId: String, val total: Int) : JobEvent()

    @Serializable @SerialName("progress")
    data class FileProgress(val jobId: String, val file: String, val current: Int, val total: Int) : JobEvent()

    @Serializable @SerialName("file_done")
    data class FileDone(val jobId: String, val file: String, val ok: Boolean, val msg: String? = null) : JobEvent()

    @Serializable @SerialName("item_scanned")
    data class ItemScanned(val jobId: String, val item: MediaItem) : JobEvent()

    @Serializable @SerialName("finished")
    data class Finished(
        val jobId: String, val succeeded: Int, val failed: Int,
        /** DEB-1664 (FR-5.10) — what the run put on a queue, as sentences built on the server (*37 episodes queued for intro & credits*). An added field: an older reader ignores it. */
        val queued: List<String> = emptyList(),
    ) : JobEvent()

    @Serializable @SerialName("log_line")
    data class LogLine(val level: String, val category: String, val message: String, val mediaId: String? = null, val runId: String? = null, val step: String? = null) : JobEvent()

    // Phase 135 — step-aware pipeline progress. `scan_files` keeps broadcasting Started/ItemScanned/
    // FileProgress unchanged (its own battle-tested worker pool, untouched); every step from PipelinePlan
    // onward (including scan_files itself, listed first) gets these three so the Activity page can render
    // the whole pipeline and highlight the active phase, not just freeze after scan_files.
    @Serializable @SerialName("pipeline_plan")
    data class PipelinePlan(val jobId: String, val steps: List<String>) : JobEvent()

    @Serializable @SerialName("step_started")
    data class StepStarted(val jobId: String, val step: String, val total: Int) : JobEvent()

    @Serializable @SerialName("step_progress")
    data class StepProgress(val jobId: String, val step: String, val item: String, val current: Int, val total: Int) : JobEvent()

    @Serializable @SerialName("step_finished")
    data class StepFinished(val jobId: String, val step: String, val summary: String) : JobEvent()

    // Phase 109 — media worker (ffmpeg remux) job queue. `mediaJobId` is the media_job row id, distinct
    // from the scan-style `jobId` used by the events above. One MediaJobSnapshot per state change or
    // progress tick — the Jobs page just re-renders from the latest snapshot, no client-side diffing.
    @Serializable @SerialName("media_job")
    data class MediaJobUpdate(val job: MediaJobSnapshot) : JobEvent()

    // Phase 178 §FR-178-2/FR-178-4 — a scheduled/event-driven pipeline run is deferring its start (or a
    // step) because a TV is playing. [devices] names who (PlaybackTracker.activeDevices()) for the
    // dashboard's "Paused — TV is watching {name}" state; [Deferred] fires once when waiting begins,
    // [Resumed] once when it clears and the run actually proceeds — never on every poll tick.
    @Serializable @SerialName("pipeline_deferred")
    data class Deferred(val jobId: String, val devices: List<String>) : JobEvent()

    @Serializable @SerialName("pipeline_resumed")
    data class Resumed(val jobId: String) : JobEvent()

    /** 304 (dev review item 2) — every playback session, for the admin's *Playing now* (the whole list each time:
     *  it is a few rows). Pushed whenever R368 pushes to the apps; the page seeds from the GET and follows these. */
    @Serializable @SerialName("playback_sessions")
    data class PlaybackSessions(val list: dev.jellystructure.model.AdminSessionList) : JobEvent()

    /** 320 (FR-320-10) — a support ticket changed: its admin row (null once it is deleted) and the summary counts. The admin
     *  renders the pushed row and counts; it never accumulates any of its own. */
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @Serializable @SerialName("support_ticket")
    data class SupportTicketChanged(
        val number: Long,
        val ticket: dev.jellystructure.model.SupportAdminTicket? = null,
        @kotlinx.serialization.EncodeDefault val summary: dev.jellystructure.model.SupportSummary = dev.jellystructure.model.SupportSummary(),
        @kotlinx.serialization.EncodeDefault val deleted: Boolean = false,
    ) : JobEvent()

    /** DEB-5909 (DEB-5905, FR-9, FR-10) — a Samsung TV request was saved, withdrawn or decided, or a release reconcile moved a row. Carries only
     *  the count of rows in `REQUESTED` (the menu badge); an open requests page asks `GET /api/samsung-tv/requests` again. No DUID, name or account. */
    @Serializable @SerialName("samsung_tv_requests")
    data class SamsungTvRequestsChanged(val requested: Int) : JobEvent()

    /** DEB-2197 (DEB-1664, FR-12.2) — one feature's Activity summary changed (what is running, how many wait, holding or not). Sent at most once a second
     *  per feature and never while the summary is unchanged; Activity renders it and keeps no arithmetic of its own. A first `GET` seeds the page, a reconnect re-seeds it. */
    @Serializable @SerialName("processing_feature")
    data class ProcessingFeatureChanged(val feature: dev.jellystructure.model.ActivityFeature) : JobEvent()

    /** DEB-2197 (FR-7.2, FR-12.2) — the run card changed: the one line per feature, its state and what *Cancel run* may do. Same throttle. */
    @Serializable @SerialName("processing_run")
    data class ProcessingRunChanged(val run: dev.jellystructure.model.ActivityRun) : JobEvent()

    /** DEB-11744 (DEB-11476, FR-12.2) — one feature's page content changed: its Now, Parts, failed items, waiting groups and log, capped as the `GET` is. Sent at most
     *  once a second per feature, **only to a socket that subscribed to that feature** — never through [WsBroadcaster.broadcast]'s fan-out — so Activity ▸ Now never receives it. */
    @Serializable @SerialName("processing_feature_detail")
    data class ProcessingFeatureDetailChanged(val detail: dev.jellystructure.model.FeatureDetail) : JobEvent()

    /** DEB-2198 (DEB-1664, FR-10.5) — work a person started for one title has finished, or an inline refresh of it has: an open title page asks
     *  `GET /api/media/{id}/checks` again and moves its rows. Carries the title's id and nothing else. Never sent for the whole-library run's jobs (FR-12.2's rule). */
    @Serializable @SerialName("title_checks")
    data class TitleChecksChanged(val itemId: String) : JobEvent()

    /** DEB-6732 (FR-2) — a subtitle fix press moved: one subtitle was finished, or the run ended. The Subtitles page, the Dashboard and Activity ▸ Now
     *  read their server state again; the event carries only the group's id. Not throttled: a subtitle takes a call to Bazarr. */
    @Serializable @SerialName("subtitle_fix")
    data class SubtitleFixChanged(val group: String) : JobEvent()

    /** DEB-2498 (FR-285-18) — a Dashboard overview build landed; an open Dashboard asks `GET /api/dashboard` again. Carries no data. */
    @Serializable @SerialName("dashboard_updated")
    data class DashboardUpdated(val computedAt: Long = 0) : JobEvent()
}

/** Phase 109 — everything the Activity ▸ Jobs page needs to render one row, in one shape shared by the
 *  REST list endpoint and the WS push so the FE has a single render path for both. */
@Serializable
data class MediaJobSnapshot(
    val id: String,
    val type: String,           // reorder | remove | bulk_reorder | segments_movie | segments_season | segments_episodes
    val mediaId: String,
    val label: String,
    val state: String,          // queued | running | done | failed | cancelled
    val enqueuedBy: String,
    val createdAt: Long,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val error: String? = null,
    val fileCount: Int = 1,
    val filesDone: Int = 0,
    val pct: Double = 0.0,
    val speed: String? = null,
    val etaSeconds: Long? = null,
    val lane: String = "media",  // Phase 164/213 — "media" | "segments" | "subtitles"
)

/** Phase 164 (FR-164-6), widened by Phase 213 to three queues — one worker-line summary chip's worth of
 *  data for the Jobs & workers page: busy/running/queued/done-today, per queue. `configuredWorkers`
 *  reports the ONE shared pool's target on every entry since Phase 213 (queues no longer size
 *  independently). Shared shape (not duplicated frontend/backend) like [MediaJobSnapshot] above. */
@Serializable
data class LaneSummary(
    val lane: String,
    val runningCount: Int,
    val queuedCount: Int,
    val doneToday: Int,
    val configuredWorkers: Int,
)
