package dev.jellystructure.media

import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.FileCheckSteps
import dev.jellystructure.config.ProcessingFeature
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.config.featureOn
import dev.jellystructure.config.partOn
import dev.jellystructure.config.processingOrDerived
import dev.jellystructure.config.processingSteps
import dev.jellystructure.filefix.FileFixService
import dev.jellystructure.filefix.FixKind
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.jobs.MediaJobParams
import dev.jellystructure.log.Logger
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** DEB-2198 (DEB-1664, FR-10.1) — `GET /api/media/{id}/refresh`: the title's Refresh ▾ menu, every word the server's. */
@Serializable
data class RefreshMenuDto(
    val items: List<RefreshItemDto>,
    /** A series only: the seasons it can be narrowed to (the *Season n* half of the toggle). */
    val seasons: List<RefreshSeasonDto> = emptyList(),
    /** The one line under the menu: why Recommendations, Music and Audiobooks are not here. */
    val note: String,
)

@Serializable
data class RefreshItemDto(
    val feature: String,
    val name: String,
    /** The small line under the name, when the item has something to say (queues work; runs two of its three checks). */
    val hint: String? = null,
    /** FR-11 — false: shown, disabled, and [reason] says why. */
    val live: Boolean,
    val reason: String? = null,
    /** How many of its parts a run would leave out (the *skips 1* chip). */
    val skips: Int = 0,
)

@Serializable
data class RefreshSeasonDto(val season: Int, val name: String)

@Serializable
data class RefreshRequest(val season: Int? = null)

@Serializable
data class RefreshPartDto(val part: String, val name: String, val outcome: String, val detail: String? = null)

/** What a run did: [ran] each part with its outcome, [skipped] each part it left out with the reason, and [sentence] the toast. */
@Serializable
data class RefreshResultDto(
    val feature: String,
    val name: String,
    val ran: List<RefreshPartDto>,
    val skipped: List<RefreshPartDto>,
    val sentence: String,
    /** Work it only queued (Intro & credits, File health, Subtitles, Make files play directly): the card moves when that work finishes. */
    val queued: Boolean = false,
)

/** One part of a feature for one title: [skip] is why a run leaves it out, or null when it runs. */
internal data class PartPlan(val step: String, val name: String, val skip: String?)

/** A feature's parts for one title. [appliesNot] is why the feature is not offered at all for this title (FR-10.1), null when it is. */
internal class FeaturePlan(val feature: ProcessingFeature, val parts: List<PartPlan>, val appliesNot: String? = null) {
    val live: Boolean get() = appliesNot == null && parts.any { it.skip == null }
    val skipped: List<PartPlan> get() = parts.filter { it.skip != null }
}

/**
 * DEB-2198 (DEB-1664, FR-10) — a title's Refresh ▾: one feature, for this one title, through the engine's own step functions
 * ([PipelineStepOps]) and queues, so its side effects are the automatic run's. Each part writes `item_step_run` the way the
 * engine does ([StepRunStore]); a queued part writes it when its job finishes ([MediaJobQueue]).
 *
 * Which parts run is the automatic run's list for this title: a part off in Settings, behind a switch that is off, or with
 * nothing new to do is *left out and named* (FR-10.3), and a feature with no part left is shown disabled with a reason (FR-11).
 * A run **is** a single-title run: `write_nfo` also writes each episode's NFO, telling Jellyfin refreshes the title's own item,
 * and the freshness filter and a part's *missing only* scope do not apply to a title a person named.
 */
class TitleRefresh(private val deps: PipelineDeps) {
    private val store get() = deps.store
    private val queue get() = deps.mediaJobQueue

    // ── The plan ────────────────────────────────────────────────────────────────

    internal fun plan(item: MediaItem, featureId: String, season: Int?, cfg: AppConfig): FeaturePlan {
        val feature = ProcessingFeatures.feature(featureId) ?: return FeaturePlan(ProcessingFeature(featureId, featureId, false, emptyList()), emptyList(), "There is no such feature.")
        if (!applies(item, featureId)) return FeaturePlan(feature, emptyList(), "It does not apply to this title.")
        if (season != null && item.kind != MediaKind.TV_SHOW) return FeaturePlan(feature, emptyList(), "Only a series has seasons.")
        if (season != null && item.episodes.none { (it.seasonNumber ?: 0) == season }) return FeaturePlan(feature, emptyList(), "This series has no such season.")
        val parts = when (featureId) {
            ProcessingFeatures.FIND -> listOf(PartPlan("scan_files", feature.name, null))
            ProcessingFeatures.DIRECT_PLAY -> listOf(PartPlan("file_fix", feature.name, directPlaySkip(item, season)))
            else -> feature.parts.map { PartPlan(it.step, it.name, partSkip(item, it.step, featureId, season, cfg)) }
        }
        return FeaturePlan(feature, parts)
    }

    /** DEB-9433 (FR-3): the parts that look a title up, write what they found, or tell *arr about it. */
    private val MATCHING_STEPS = setOf("pull_tmdb", "fetch_artwork", "write_nfo", "sync_jellyfin", "rescan_arr", "sync_imdb_ratings", "detect_drift")

    /** DEB-9243 (FR-4): `detect_segments` skips a home video; the read-only file checks do not. */
private val HOME_VIDEO_SKIPPED_FEATURES = setOf(ProcessingFeatures.SEGMENTS)

    /** FR-10.1 — which features a title is offered. Music, Audiobooks and Recommendations & suggestions are not here at all. */
    private fun applies(item: MediaItem, featureId: String): Boolean = when (featureId) {
        ProcessingFeatures.FIND, ProcessingFeatures.METADATA -> true
        ProcessingFeatures.SEGMENTS, ProcessingFeatures.HEALTH, ProcessingFeatures.SUBTITLES, ProcessingFeatures.DIRECT_PLAY -> item.kind != MediaKind.MUSIC_VIDEO && !(item.kind == MediaKind.HOME_VIDEO && featureId in HOME_VIDEO_SKIPPED_FEATURES)
        else -> false
    }

    /** Why a run leaves this part out for this title, or null. */
    private fun partSkip(item: MediaItem, step: String, featureId: String, season: Int?, cfg: AppConfig): String? {
        // DEB-9433 (FR-3): a row the scan has not yet replaced by its home video is held back from everything that looks a title up.
        if (step in MATCHING_STEPS && LibraryMatching.awaitsReplacement(item, cfg)) return LibraryMatching.REASON
        val p = cfg.processingOrDerived()
        if (!p.featureOn(featureId)) return ProcessingViews.PART_OFF
        if (!p.partOn(step)) return ProcessingViews.PART_OFF
        ProcessingViews.blockerOf(cfg, p, step)?.let { return it }
        // A season is chosen: only what can be scoped to it runs; the series' own files and ratings are the whole series'.
        if (season != null && step in WHOLE_TITLE_ONLY) return "Runs for the whole series only."
        return when (step) {
            "pull_tmdb" -> if (item.tmdbMatchLocked) "Locked — use Find/fix match… to re-enable." else null
            "sync_imdb_ratings" -> when {
                item.imdbId.isNullOrBlank() -> "This title has no IMDb id."
                deps.imdbClient == null -> "IMDb is not set up."
                else -> null
            }
            "rescan_arr" -> if (deps.arrRescan == null) "No Radarr or Sonarr is connected." else null
            "detect_segments" -> if (item.kind == MediaKind.TV_SHOW && scoped(item, season).episodes.none { it.partCount == 1 }) "This series has no episode to read." else null
            FileCheckSteps.VERIFY, FileCheckSteps.LENGTHS, "prewarm_subtitles", FileCheckSteps.SUBTITLES ->
                if (FileCheckSchedule.units(scoped(item, season)).isEmpty()) "There is no file on disk to read." else null
            FileCheckSteps.AVSYNC -> when {
                FileCheckSchedule.units(scoped(item, season)).isEmpty() -> "There is no file on disk to read."
                else -> queue.avSyncRefreshBlock(scoped(item, season))
            }
            else -> null
        }
    }

    private fun directPlaySkip(item: MediaItem, season: Int?): String? {
        val svc = FileFixService.current ?: return "Making files play directly is not set up."
        if (season != null) return "Runs for the whole series only."
        val kinds = FixKind.entries.filter { svc.enabled(it) }
        if (kinds.isEmpty()) return ProcessingViews.PART_OFF
        val rows = svc.title(item.id).rows.filter { it.canAdd && it.kind in kinds.map { k -> k.id } }
        return if (rows.isEmpty()) "Nothing in this title's files needs it." else null
    }

    /** The title narrowed to one season's episodes, for the checks that read a title's files. */
    private fun scoped(item: MediaItem, season: Int?): MediaItem =
        if (season == null) item else item.copy(episodes = item.episodes.filter { (it.seasonNumber ?: 0) == season })

    // ── The menu ────────────────────────────────────────────────────────────────

    fun menu(item: MediaItem, season: Int?, cfg: AppConfig): RefreshMenuDto {
        val items = MENU_ORDER.mapNotNull { id ->
            val plan = plan(item, id, season, cfg)
            if (plan.appliesNot != null) return@mapNotNull null
            val skipped = plan.skipped
            val live = plan.live
            RefreshItemDto(
                feature = id, name = plan.feature.name, live = live,
                reason = if (live) null else plan.parts.firstOrNull()?.skip?.let { reasonOf(plan, it) },
                skips = if (live) skipped.size else 0,
                hint = hintOf(plan, live),
            )
        }
        val seasons = if (item.kind == MediaKind.TV_SHOW)
            item.episodes.map { it.seasonNumber ?: 0 }.distinct().sorted().map { RefreshSeasonDto(it, if (it == 0) "Specials" else "Season $it") }
        else emptyList()
        return RefreshMenuDto(items, seasons, MENU_NOTE)
    }

    private fun reasonOf(plan: FeaturePlan, first: String): String =
        if (plan.parts.size <= 1) first
        else plan.parts.mapNotNull { it.skip }.distinct().let { if (it.size == 1) it.first() else "Nothing in it can run for this title." }

    /** The line under an item's name: what it queues, or what it would leave out (FR-10.3). */
    private fun hintOf(plan: FeaturePlan, live: Boolean): String? {
        val feature = plan.feature
        if (!live) return null
        val skipped = plan.skipped
        if (skipped.isNotEmpty()) {
            val total = plan.parts.size
            val runs = total - skipped.size
            val words = listOf("", "one", "two", "three", "four", "five", "six")
            val noun = if (feature.id == ProcessingFeatures.HEALTH) "checks" else "parts"
            return "Runs ${words.getOrElse(runs) { runs.toString() }} of its ${words.getOrElse(total) { total.toString() }} $noun. " +
                skipped.joinToString(" ") { "${it.name}: ${it.skip}" }
        }
        return if (feature.queuesWork) "Queues it; the reading shows on Activity afterwards." else null
    }

    // ── The run ─────────────────────────────────────────────────────────────────

    /** The answer a refresh gives its route: done, or a refusal with the server's sentence (409). */
    sealed interface Outcome {
        data class Done(val result: RefreshResultDto) : Outcome
        data class Refused(val reason: String) : Outcome
        data class Failed(val reason: String) : Outcome
    }

    // DEB-8896 (FR-10.2) — two features run on one title at once (the menu fires them back to back) each wrote the whole item back:
    // Metadata & artwork read the title before Find new & changed wrote its re-read files, and its TMDB pull then put the old
    // `tracks`, size and `scannedAt` back over them. One run per title at a time, each reading the title after the one before it.
    // The lock is the process's, not the instance's: the routes and DEB-8897's language follow-through each build their own TitleRefresh.
    private val perTitle get() = PER_TITLE

    suspend fun run(requested: MediaItem, featureId: String, season: Int?, cfg: AppConfig, keep: KeepEdits? = null): Outcome =
        perTitle.withLock(requested.id) { runLocked(store.get(requested.id) ?: requested, featureId, season, cfg, keep) }

    /** DEB-8897 (FR-4.5) — why this title's TMDB part will not run (Settings ▸ Processing, a locked match), or null when it will. */
    fun pullSkip(item: MediaItem, season: Int?, cfg: AppConfig): String? {
        val plan = plan(item, ProcessingFeatures.METADATA, season, cfg)
        plan.appliesNot?.let { return it }
        return plan.parts.firstOrNull { it.step == "pull_tmdb" }?.skip
    }

    private suspend fun runLocked(item: MediaItem, featureId: String, season: Int?, cfg: AppConfig, keep: KeepEdits?): Outcome {
        val plan = plan(item, featureId, season, cfg)
        plan.appliesNot?.let { return Outcome.Refused(it) }
        if (!plan.live) return Outcome.Refused(reasonOf(plan, plan.parts.firstOrNull()?.skip ?: "It cannot run for this title."))
        val done = mutableListOf<RefreshPartDto>()
        val failure = when (featureId) {
            ProcessingFeatures.FIND -> runFind(item, season, done)
            ProcessingFeatures.METADATA -> runMetadata(item, plan, season, cfg, done, keep)
            ProcessingFeatures.SEGMENTS -> runSegments(item, plan, season, done)
            ProcessingFeatures.HEALTH -> runChecks(item, plan, season, done)
            ProcessingFeatures.SUBTITLES -> runSubtitles(item, plan, season, done)
            ProcessingFeatures.DIRECT_PLAY -> runDirectPlay(item, plan, done)
            else -> "It does not apply to this title."
        }
        if (failure != null) return Outcome.Failed(failure)
        val skipped = plan.skipped.map { RefreshPartDto(it.step, it.name, StepRunStore.SKIPPED, it.skip) }
        val queued = plan.feature.queuesWork
        val sentence = sentenceOf(plan.feature, skipped, queued)
        deps.broadcaster.broadcast(JobEvent.TitleChecksChanged(item.id))
        return Outcome.Done(RefreshResultDto(featureId, plan.feature.name, done, skipped, sentence, queued))
    }

    private fun sentenceOf(feature: ProcessingFeature, skipped: List<RefreshPartDto>, queued: Boolean): String {
        val head = if (queued) "Queued ${feature.name}." else "Refreshed ${feature.name}."
        if (skipped.isEmpty()) return head
        return "$head Left out: " + skipped.joinToString("; ") { "${it.name} (${it.detail})" } + "."
    }

    private fun ran(item: MediaItem, step: String, outcome: String = StepRunStore.OK, detail: String? = null) {
        queue.stepRuns?.record(item.id, step, outcome, detail)
    }

    /** Find new & changed for one title: its files re-read and the metadata a re-read needs; nothing written to the NFO, nothing told to Jellyfin (FR-10.2). */
    private suspend fun runFind(item: MediaItem, season: Int?, out: MutableList<RefreshPartDto>): String? {
        if (LibraryMatching.awaitsReplacement(item, deps.configStore.current)) return LibraryMatching.REASON   // DEB-9433 (FR-3)
        val scanner = deps.scanner
        val updated = when (item.kind) {
            MediaKind.MOVIE -> scanner.syncMovie(item)
            MediaKind.TV_SHOW -> if (season != null) { findSeason(item, season); out += RefreshPartDto("scan_files", ProcessingFeatures.feature(ProcessingFeatures.FIND)!!.name, StepRunStore.OK); return null } else scanner.syncSeriesEpisodes(item)
            // A music video has no per-file re-probe (Phase 171): the re-read is its metadata.
            MediaKind.MUSIC_VIDEO -> scanner.rescanMetadata(item)
            // DEB-9243 (FR-4): the re-read is Jellyfin's item and the file's tracks — never TMDB.
            MediaKind.HOME_VIDEO -> scanner.rescanFromJellyfin(item)
        }?.let { deps.artworkDownloader.stampHasStill(it) } ?: return "File not found, or no TMDB match."
        val enriched = deps.sonarrEnrich?.enrichOne(updated) ?: updated
        store.updateOne(enriched, examined = item.kind != MediaKind.MUSIC_VIDEO)   // FR-196-2 — only a run that read files moves the date
        deps.broadcaster.broadcast(JobEvent.ItemScanned("refresh-find-${item.id}", store.get(item.id) ?: enriched))   // DEB-8901 (FR-1.3): as stored, hand-edited fields kept
        deps.mediaHistory.record(item.id, "sync", "kind=${item.kind.name.lowercase()} season=${season ?: "all"} (Refresh ▾)")
        out += RefreshPartDto("scan_files", ProcessingFeatures.feature(ProcessingFeatures.FIND)!!.name, StepRunStore.OK)
        return null
    }

    /** One season of a series re-read, its files and metadata. Answers how many episodes it synced; it moves the title's *last examined* date (FR-196-2). The season's metadata alone is [seasonMetadata]. */
    suspend fun findSeason(item: MediaItem, season: Int): Int {
        val (synced, n) = deps.scanner.syncSeason(item, season, probeFiles = true)
        val updated = deps.artworkDownloader.stampHasStill(synced)
        store.updateOne(updated, examined = true)
        deps.broadcaster.broadcast(JobEvent.ItemScanned("sync-${item.id}-s$season", updated))
        deps.mediaHistory.record(item.id, "season_sync", "season=$season probe=true synced=$n (Refresh ▾)")
        deps.broadcaster.broadcast(JobEvent.TitleChecksChanged(item.id))
        return n
    }

    /** Metadata & artwork: the parts that are on, in the engine's order, then telling Jellyfin if the NFO changed (FR-1.3). */
    private suspend fun runMetadata(item: MediaItem, plan: FeaturePlan, season: Int?, cfg: AppConfig, out: MutableList<RefreshPartDto>, keep: KeepEdits? = null): String? {
        var current = store.get(item.id) ?: item
        for (part in plan.parts.filter { it.skip == null }) {
            metadataPart(current, part.step, part.name, season, cfg, out)
            // DEB-8897 (FR-5) — put what the operator wrote back before the next part (the NFO) reads it.
            if (part.step == "pull_tmdb" && keep != null && !keep.isEmpty) store.get(item.id)?.let { fetched -> keep.apply(fetched).takeIf { it != fetched }?.let { store.updateOne(it) } }
            current = store.get(item.id) ?: current
        }
        // FR-1.3 — telling Jellyfin is not a part and has no switch: it runs when the NFO files changed something it has not read yet.
        val wroteNfo = plan.parts.any { it.step == "write_nfo" && it.skip == null }
        if (wroteNfo && season == null) tellJellyfin(current, cfg, force = false, out)
        return null
    }

    /**
     * One of Metadata & artwork's parts for one title, through the engine's step function, recorded in `item_step_run` with the
     * engine's own outcome words. No switch is read here: [run] decides which parts run, and the old per-title buttons (Re-pull,
     * the IMDb re-sync, the trailer re-fetch) have always worked with the part's switch off.
     */
    private suspend fun metadataPart(current: MediaItem, step: String, name: String, season: Int?, cfg: AppConfig, out: MutableList<RefreshPartDto>): Int {
        val item = current
        val opts = cfg.processingSteps().firstOrNull { it.step == step }
        var episodes = 0
        when (step) {
            "pull_tmdb" -> {
                if (season != null) {
                    val (synced, n) = deps.scanner.syncSeason(current, season, probeFiles = false)
                    episodes = n
                    store.updateOne(deps.artworkDownloader.stampHasStill(synced))
                } else PipelineStepOps.pullTmdb(current, deps.scanner, store, deps.dirtyItemStore)
                if (store.get(item.id)?.tmdbId == null) { ran(item, step, StepRunStore.SKIPPED, "no TMDB match"); out += RefreshPartDto(step, name, StepRunStore.SKIPPED, "no TMDB match") }
                else { ran(item, step); out += RefreshPartDto(step, name, StepRunStore.OK) }
            }
            "fetch_artwork" -> {
                PipelineStepOps.fetchArtwork(current, store, deps.artworkDownloader)
                ran(item, step)
                deps.artworkPresize?.let { presize -> runCatching { presize(store.get(item.id) ?: current) }.onFailure { Logger.warn("refresh: presize failed for ${item.id}: ${it.message}", "tv-image") } }
                out += RefreshPartDto(step, name, StepRunStore.OK)
            }
            "sync_imdb_ratings" -> {
                if (PipelineStepOps.syncImdb(current, store, deps.imdbClient)) { ran(item, step, StepRunStore.CHANGED, "rating updated"); out += RefreshPartDto(step, name, StepRunStore.CHANGED, "rating updated") }
                else { ran(item, step); out += RefreshPartDto(step, name, StepRunStore.OK, "no rating returned") }
            }
            "write_nfo" -> {
                val result = PipelineStepOps.writeNfo(
                    current, store, cfg.metadata.ageRatingCascade,
                    allowForeign = (opts?.overwrite ?: false) || cfg.behavior.overwriteNfo, includeEpisodes = true,   // a single-title run, as the webhook's
                )
                when (result) {
                    PipelineStepOps.NfoResult.WRITTEN -> { ran(item, step, StepRunStore.CHANGED, "NFO written"); out += RefreshPartDto(step, name, StepRunStore.CHANGED, "NFO written") }
                    PipelineStepOps.NfoResult.UNCHANGED -> { ran(item, step); out += RefreshPartDto(step, name, StepRunStore.OK) }
                    PipelineStepOps.NfoResult.FOREIGN_SKIPPED -> {
                        val why = "another tool's NFO is there (overwrite is off)"
                        ran(item, step, StepRunStore.SKIPPED, why); out += RefreshPartDto(step, name, StepRunStore.SKIPPED, why)
                    }
                }
            }
            "detect_drift" -> {
                val detail = when (PipelineStepOps.detectDrift(current, store, deps.jellyfinClient, cfg, opts?.autoReassert ?: false)) {
                    PipelineStepOps.DriftOutcome.NFO_STALE -> "NFO stale"
                    PipelineStepOps.DriftOutcome.JELLYFIN_BEHIND -> "Jellyfin behind"
                    PipelineStepOps.DriftOutcome.EXTERNAL_DRIFT -> "changed outside jellystructure"
                    PipelineStepOps.DriftOutcome.CONVERGED -> "in step"
                }
                ran(item, step, detail = detail); out += RefreshPartDto(step, name, StepRunStore.OK, detail)
            }
            "rescan_arr" -> { deps.arrRescan?.let { PipelineStepOps.rescanArr(current, it) }; ran(item, step); out += RefreshPartDto(step, name, StepRunStore.OK) }
        }
        return episodes
    }

    /**
     * *Season sync ▸ Season metadata only* (DEB-6347, FR-10.2, FR-10.5): Metadata & artwork's TMDB part for one season, the run
     * [metadataPart] does for *Refresh ▾ ▸ Metadata & artwork ▸ One season*, so `item_step_run` `pull_tmdb` moves with it. It works
     * with the part's switch off, as the old button did. Answers how many episodes it synced.
     */
    suspend fun seasonMetadata(item: MediaItem, season: Int, cfg: AppConfig): Int {
        val out = mutableListOf<RefreshPartDto>()
        val n = metadataPart(store.get(item.id) ?: item, "pull_tmdb", ProcessingFeatures.partName("pull_tmdb") ?: "pull_tmdb", season, cfg, out)
        store.get(item.id)?.let { deps.broadcaster.broadcast(JobEvent.ItemScanned("sync-${item.id}-s$season", it)) }
        deps.mediaHistory.record(item.id, "season_sync", "season=$season probe=false synced=$n (Refresh ▾)")
        deps.broadcaster.broadcast(JobEvent.TitleChecksChanged(item.id))
        return n
    }

    /** The old per-title buttons that were one part (*Re-pull ▸ From TMDB*'s metadata, the IMDb re-sync, the trailer re-fetch): that part's step function, nothing around it. */
    suspend fun runPart(item: MediaItem, step: String, cfg: AppConfig): RefreshPartDto? {
        val out = mutableListOf<RefreshPartDto>()
        val name = ProcessingFeatures.partName(step) ?: step
        metadataPart(store.get(item.id) ?: item, step, name, season = null, cfg, out)
        deps.broadcaster.broadcast(JobEvent.TitleChecksChanged(item.id))
        return out.firstOrNull()
    }

    /** *Re-pull ▸ From TMDB* — "re-fetch metadata & artwork": Metadata & artwork for this title; when its switches leave nothing to run, the TMDB part alone, as the button always did. */
    suspend fun repull(item: MediaItem, cfg: AppConfig): Boolean {
        val plan = plan(item, ProcessingFeatures.METADATA, null, cfg)
        if (plan.live) return run(item, ProcessingFeatures.METADATA, null, cfg) is Outcome.Done
        runPart(item, "pull_tmdb", cfg)
        return store.get(item.id)?.tmdbId != null
    }

    /** `sync_jellyfin` for one title. [force]: the Checks card's own ↻ and *Sync Jellyfin*, which tell it whether or not the NFO changed. */
    private suspend fun tellJellyfin(item: MediaItem, cfg: AppConfig, force: Boolean, out: MutableList<RefreshPartDto>): Boolean {
        val name = "Jellyfin sync"
        if (item.jellyfinId.isNullOrBlank() || cfg.apiKeys.jellyfinUrl.isBlank() || cfg.apiKeys.jellyfinToken.isBlank()) {
            if (force) { ran(item, "sync_jellyfin", StepRunStore.SKIPPED, "Jellyfin is not set up for this title"); out += RefreshPartDto("sync_jellyfin", name, StepRunStore.SKIPPED, "Jellyfin is not set up for this title") }
            return false
        }
        if (!force && (item.nfoWrittenAt ?: 0L) <= (item.jfSyncedAt ?: 0L)) return false
        val ok = PipelineStepOps.syncJellyfin(item, store, deps.jellyfinClient, cfg, force = force, recursive = item.kind == MediaKind.TV_SHOW)
        if (ok) { ran(item, "sync_jellyfin"); out += RefreshPartDto("sync_jellyfin", name, StepRunStore.OK) }
        else { ran(item, "sync_jellyfin", StepRunStore.FAILED, "Jellyfin did not answer"); out += RefreshPartDto("sync_jellyfin", name, StepRunStore.FAILED, "Jellyfin did not answer") }
        return ok
    }

    /** The Checks card's Jellyfin ↻ and the *Sync Jellyfin* button: `sync_jellyfin` forced for the title, through the one function. */
    suspend fun syncJellyfin(item: MediaItem, cfg: AppConfig): Boolean {
        val out = mutableListOf<RefreshPartDto>()
        val ok = tellJellyfin(store.get(item.id) ?: item, cfg, force = true, out)
        deps.broadcaster.broadcast(JobEvent.TitleChecksChanged(item.id))
        return ok
    }

    /** Intro & credits: the engine's own enqueue, for this title (a series: every season, or the one chosen), never waiting for a TV. */
    private suspend fun runSegments(item: MediaItem, plan: FeaturePlan, season: Int?, out: MutableList<RefreshPartDto>): String? {
        val part = plan.parts.first()
        var enqueued = 0; var deduped = 0
        val params = MediaJobParams(deferWhilePlaying = false)
        when (item.kind) {
            MediaKind.MOVIE -> {
                val r = queue.enqueueSegments("segments_movie", item.id, item.title, params, 1, "seg:movie:${item.id}")
                if (r.deduped) deduped++ else enqueued++
            }
            MediaKind.TV_SHOW -> for ((s, eps) in scoped(item, season).episodes.filter { it.partCount == 1 }.groupBy { it.seasonNumber ?: 0 }) {
                val r = queue.enqueueSegments("segments_season", item.id, "${item.title} S${s.toString().padStart(2, '0')}", params.copy(segmentSeason = s), eps.size, "seg:season:${item.id}:$s")
                if (r.deduped) deduped++ else enqueued++
            }
            MediaKind.MUSIC_VIDEO, MediaKind.HOME_VIDEO -> {}
        }
        out += RefreshPartDto(part.step, part.name, StepRunStore.OK, queuedWords(enqueued, deduped))
        return null
    }

    /** File health's parts that can run, queued first in their lane and never deferred (FR-13.4). */
    private suspend fun runChecks(item: MediaItem, plan: FeaturePlan, season: Int?, out: MutableList<RefreshPartDto>): String? {
        val types = plan.parts.filter { it.skip == null }.mapNotNull { FileCheckSchedule.jobTypeFor(it.step) }
        val r = queue.enqueueTitleChecks(scoped(item, season), force = true, jobTypes = types)
        // FR-10.3 — each line counts its own jobs; the run's total is on no line.
        for (part in plan.parts.filter { it.skip == null }) out += RefreshPartDto(part.step, part.name, StepRunStore.OK, queuedWords(r.byType[FileCheckSchedule.jobTypeFor(part.step)] ?: 0, 0))
        return null
    }

    private suspend fun runSubtitles(item: MediaItem, plan: FeaturePlan, season: Int?, out: MutableList<RefreshPartDto>): String? {
        for (part in plan.parts.filter { it.skip == null }) when (part.step) {
            "prewarm_subtitles" -> {
                val r = queue.enqueueSubtitles(item.id, item.title, MediaJobParams(deferWhilePlaying = false))
                out += RefreshPartDto(part.step, part.name, StepRunStore.OK, queuedWords(if (r.deduped) 0 else 1, if (r.deduped) 1 else 0))
            }
            FileCheckSteps.SUBTITLES -> {
                val r = queue.enqueueTitleChecks(scoped(item, season), force = true, jobTypes = listOf(FileCheckSchedule.SUBTITLES_JOB))
                out += RefreshPartDto(part.step, part.name, StepRunStore.OK, queuedWords(r.queued + r.promoted, 0))
            }
        }
        return null
    }

    /** Make files play directly: this title's repairs the switches allow go pending; the one-minute tick queues them. */
    private fun runDirectPlay(item: MediaItem, plan: FeaturePlan, out: MutableList<RefreshPartDto>): String? {
        val svc = FileFixService.current ?: return "Making files play directly is not set up."
        var n = 0
        for (kind in FixKind.entries.filter { svc.enabled(it) }) n += svc.applyTitle(kind, item.id)
        out += RefreshPartDto("file_fix", plan.parts.first().name, StepRunStore.OK, "$n file${if (n == 1) "" else "s"} waiting for the next repair")
        return null
    }

    private fun queuedWords(queued: Int, already: Int): String =
        "queued $queued job${if (queued == 1) "" else "s"}" + if (already > 0) " ($already already queued)" else ""

    companion object {
        private val PER_TITLE = KeyedMutex()

        /** FR-10.1 — the order of the menu and the card. */
        val MENU_ORDER = listOf(
            ProcessingFeatures.FIND, ProcessingFeatures.METADATA, ProcessingFeatures.SEGMENTS,
            ProcessingFeatures.HEALTH, ProcessingFeatures.SUBTITLES, ProcessingFeatures.DIRECT_PLAY,
        )

        /** The parts whose files and records are the whole title's: with a season chosen they are left out and named. */
        private val WHOLE_TITLE_ONLY = setOf("fetch_artwork", "sync_imdb_ratings", "write_nfo", "detect_drift", "rescan_arr", "prewarm_subtitles")

        const val MENU_NOTE = "Each one runs exactly what the automatic run runs. Recommendations are built for the whole library, so they are not here."
    }
}
