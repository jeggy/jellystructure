package dev.jellystructure.jobs

import kotlinx.serialization.Serializable

/**
 * Phase 109 — op-specific args for one `media_job` row, JSON-encoded into its `params` column. Flat
 * and nullable-per-field (rather than a sealed hierarchy) so it round-trips through the same permissive
 * `Json { ignoreUnknownKeys = true }` used everywhere else in this codebase with no discriminator setup.
 */
@Serializable
data class MediaJobParams(
    val kind: String? = null,               // "audio" | "subtitle" — track kind for reorder/remove
    val order: List<String>? = null,         // reorder: target specifiers in the new order
    val specifier: String? = null,           // remove: which track specifier to drop
    val episodeFilename: String? = null,     // reorder/remove target: null = the item itself (movie),
                                              // non-null = one episode of a series
    val bulkScope: String? = null,           // bulk_reorder: "series" | "season-N"
    val bulkOptIn: List<String>? = null,     // bulk_reorder: partial-match episode filenames to include
    val bulkSetDefault: Boolean? = null,     // bulk_reorder: also flip disposition:default post-reorder

    // Phase 164 — segments_movie/segments_season/segments_episodes (the segments lane). mediaId (the
    // media_job row's own media_id column) is always the owning movie/series id; these carry the rest
    // of the work unit. segments_movie needs neither field. segments_episodes' keys are the same
    // "filename#episodeNumber" composite PipelineStepOps.detectIntroFingerprintsForSeason's own `key(ep)`
    // uses, so a job runner can match them straight back to Episode objects with no extra lookup shape.
    val segmentSeason: Int? = null,          // segments_season: which season (0 = specials)
    val segmentEpisodeKeys: List<String>? = null, // segments_episodes: "filename#episodeNumber" composite keys
    // false (routine scheduled pass, from the pipeline's own enqueue): re-derive only a still-empty,
    // unlocked kind. true (an operator's explicit "detect again" in the segment editor): re-derive even
    // over an existing unlocked value — PipelineStepOps' own per-kind lock check still applies either way.
    val segmentForce: Boolean = false,
    // Phase 178 §FR-178-2 / FR-262-1 — true: "this is background work". The claim skips such a row while a
    // TV is playing AND the household switch (`scan.defer_while_playing`) is on, read live at claim time, so
    // the pipeline's own detect_segments rows are always true. False (the default) for every OTHER enqueue
    // path — most importantly an operator's explicit "detect again" in the segment editor — which must never
    // be silently deferred.
    val deferWhilePlaying: Boolean = false,
    // Phase 261 (FR-261-1) — verify_file / check_track_lengths: the one file this row checks (media_id is
    // its title, so the row links to it).
    val filePath: String? = null,
    // Phase 314 — file_fix (the media lane): which kind runs on [filePath] (`a` stereo · `b` surround · `c` Dolby Vision).
    val fixKind: String? = null,

    // Phase 201 amendment (2026-09-13) — mkv_layout_repair (the media lane): every broken file's path,
    // repaired one at a time in this order so progress (filesDone/fileCount) means something. Unlike
    // reorder/remove this job type has no single [episodeFilename] target — it can span every episode of
    // a series in one enqueue.
    val repairPaths: List<String>? = null,

    // Phase 213 — prewarm_subtitles (the subtitles queue). How many times this item has already been
    // re-enqueued after a Jellyfin-side timeout (never for a playback-deferral requeue, which reuses the
    // same row in place — see MediaJobQueue.requeueOne). Capped at 3 attempts total: past that, a file
    // that still can't be extracted in 120s likely never will be, and the job fails outright instead of
    // retrying forever (open question 2 in the phase-213 spec).
    val subtitleRetryCount: Int = 0,

    // DEB-5535 (FR-3) — segments_season, set only on a row that stepped aside for playback: the units it has
    // finished (the heuristic tier's "filename#episodeNumber" keys, then "tier:heuristic", "pass:intro" as each
    // ends), so the resume does not repeat them. Empty on every row until it first yields.
    val segmentDone: List<String> = emptyList(),

    // DEB-2051 — container_convert (the media lane): the language the operator asked for on each track, carried by the
    // one conversion (FR-3). The file is the title's own, so no path is stored: the job reads it at run time.
    val convertLanguages: List<dev.jellystructure.media.ConversionRequested>? = null,

    // DEB-11744 (DEB-11476, FR-8.2) — segments_*: the run that queued the job, so its log lines are filed under that run and under Intro & credits
    // when a worker reads it later (a job outlives the run that queued it). Null for a job a person queued by hand, which belongs to no run.
    val runId: String? = null,

    // DEB-11781 (DEB-11779, FR-3) — av_shift (the media lane): the reading the shift was computed from and what the copy is
    // measured with. The file is the job's own `avShift.path`; a later amendment's Undo carries the same shape.
    val avShift: dev.jellystructure.media.AvShiftJob? = null,
)
