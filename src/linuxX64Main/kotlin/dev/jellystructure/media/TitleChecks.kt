package dev.jellystructure.media

import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.FileCheckSteps
import dev.jellystructure.config.PipelineStep
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.config.featureOn
import dev.jellystructure.config.partOn
import dev.jellystructure.config.processingOrDerived
import dev.jellystructure.config.processingSteps
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.needsRecommendationSignals
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Phase 261 (FR-261-11) — `GET /api/media/{id}/checks`: the title page's Checks card, one payload the page
 *  renders as is. Every date and state is decided here; the page computes none. */
@Serializable
data class TitleChecksDto(val steps: List<StepCheckDto>)

@Serializable
data class StepCheckDto(
    val step: String,
    val label: String,
    val enabled: Boolean,
    /** When it last ran for this title (epoch s), and the same as the card prints it — *not yet* when never. */
    @SerialName("last_at") val lastAt: Long? = null,
    val last: String,
    /** ok · changed · skipped · failed, or for the file steps clean · finding · partial; null before a first run. */
    val outcome: String? = null,
    val detail: String? = null,
    @SerialName("next_due_at") val nextDueAt: Long? = null,
    @SerialName("next_due") val nextDue: String,
    /** DEB-6347 (FR-10.4) — [nextDue] without its *next due* lead (*6 Dec*, *2027*, *due now*): what sits under the page's own *Next due* label. [nextDue] keeps its phrase for a page that still reads it. */
    @SerialName("next_due_value") val nextDueValue: String? = null,
    /** The existing per-title action this line's ↻ runs, or null — the card never invents one (FR-261-10). */
    val action: String? = null,
    /** FR-317-41 — the ↻ stays in its place but is disabled: every file it would re-measure already has a
     *  current reading, so a forced re-measure would read the same parts of the file and store the same
     *  answer. The page renders it, and [refreshBlockedWhy] on hover, focus or tap; it decides nothing. */
    @SerialName("refresh_blocked") val refreshBlocked: Boolean = false,
    @SerialName("refresh_blocked_why") val refreshBlockedWhy: String? = null,
    val files: List<FileCheckRowDto> = emptyList(),
    /** DEB-2198 (FR-10.4) — the feature this row is (or a sub-row belongs to): `find`, `metadata`, `segments`, `health`, `subtitles`, `direct_play`. */
    val feature: String? = null,
    /** DEB-2198 — set on File health's three sub-rows: the feature row they sit under. Null on every feature row. */
    val parent: String? = null,
)

@Serializable
data class FileCheckRowDto(
    val path: String,
    val name: String,
    val season: Int? = null,
    @SerialName("episode_tag") val episodeTag: String? = null,
    /** clean · finding · unchecked · cant_tell · skipped (the last two are the A/V sync step's, FR-317-41) */
    val state: String,
    @SerialName("checked_at") val checkedAt: Long? = null,
    val checked: String,
    @SerialName("next_due_at") val nextDueAt: Long? = null,
    @SerialName("next_due") val nextDue: String,
    val detail: String? = null,
    /** DEB-11782 (FR-7) — the A/V sync step's quiet *Audio shifted N ms later by jellystructure* line and its Undo, for a file that carries the tag. */
    val undo: AvUndoDto? = null,
)

/**
 * FR-261-9/10 — "what has this title been checked against, and when". `scan_files` reads the scan's own
 * `last_examined_at`; the steps that run over the scan's working set read [StepRunStore] and are next due
 * with the title's next scan; the two file steps are derived from their per-file tables (never a second
 * source, dev review item 7) and dated by [FileCheckSchedule], the rule the scheduler itself uses.
 */
class TitleChecks(
    private val db: JellystructureDb,
    private val store: MediaStore,
    private val stepRuns: StepRunStore?,
    private val integrity: FileIntegrityService?,
    private val coverage: TrackCoverageService?,
    private val subtitles: dev.jellystructure.subtitles.SubtitleCheckService? = null,
    private val avSync: AvSyncService? = null,
) {
    fun forItem(item: MediaItem, config: AppConfig): TitleChecksDto {
        val nowMs = store.nowMs()
        val currentYear = yearFromEpochMs(nowMs)
        // DEB-2198 (FR-10.4) — one row per feature that applies to this title (FR-303), every step with its switch read from Settings ▸ Processing.
        val processing = config.processingOrDerived()
        val optionsOf = config.processingSteps().associateBy { it.step }
        fun opts(step: String) = optionsOf[step] ?: PipelineStep(step = step, enabled = false)
        val scanStep = opts("scan_files")
        val runs = stepRuns?.forItem(item.id) ?: emptyMap()
        val active = db.mediaJobQueries.activeFileChecksForItem(item.id, FileCheckSchedule.JOB_TYPES).executeAsList()
            .mapNotNull { it.dedupe_key }.toSet()

        // The title's next scan — what every working-set step waits for (dev review item 6).
        val lastScanMs = store.lastExaminedAt(item.id)
        val nextScanMs: Long? = when {
            !scanStep.recheckUnchanged || lastScanMs == null || item.year == null -> null
            else -> nextDueMs(lastScanMs, item.year, currentYear, scanStep, isActivelyAiring(item, nowMs))
        }
        val nextScanText = when {
            !scanStep.recheckUnchanged || lastScanMs == null || item.year == null -> "every run"
            nextScanMs == null -> "never"
            else -> dueLine(nextScanMs, nowMs)
        }

        val rows = mutableListOf<StepCheckDto>()
        val names = ProcessingFeatures.ALL.associate { it.id to it.name }
        // Find new & changed — `scan_files` reads the scan's own `last_examined_at`.
        rows += StepCheckDto(
            step = "scan_files", label = names.getValue(ProcessingFeatures.FIND), enabled = true,
            lastAt = lastScanMs?.div(1000), last = lastScanMs?.let { dayText(it, nowMs) } ?: "not yet",
            outcome = lastScanMs?.let { StepRunStore.OK }, nextDueAt = nextScanMs?.div(1000), nextDue = nextScanText,
            action = ProcessingFeatures.FIND, feature = ProcessingFeatures.FIND,
        )
        rows += metadataRow(item, processing, runs, nextScanMs, nextScanText, nowMs, names.getValue(ProcessingFeatures.METADATA))
        if (item.kind != dev.jellystructure.model.MediaKind.MUSIC_VIDEO) {
            rows += segmentsRow(item, opts("detect_segments"), processing.segments.enabled, runs["detect_segments"], nextScanMs, nextScanText, nowMs, names.getValue(ProcessingFeatures.SEGMENTS))
            val verify = fileStep(item, opts(FileCheckSteps.VERIFY), "Read files end to end", active, nowMs, currentYear).copy(parent = ProcessingFeatures.HEALTH, feature = ProcessingFeatures.HEALTH, enabled = processing.partOn(FileCheckSteps.VERIFY))
            val lengths = fileStep(item, opts(FileCheckSteps.LENGTHS), "Track lengths", active, nowMs, currentYear).copy(parent = ProcessingFeatures.HEALTH, feature = ProcessingFeatures.HEALTH, enabled = processing.partOn(FileCheckSteps.LENGTHS))
            val avSync = avSyncStep(item, opts(FileCheckSteps.AVSYNC), STEP_LABELS.getValue(FileCheckSteps.AVSYNC), active, nowMs).copy(parent = ProcessingFeatures.HEALTH, feature = ProcessingFeatures.HEALTH)
            rows += healthRow(listOf(verify, lengths, avSync), processing.health.enabled, names.getValue(ProcessingFeatures.HEALTH))
            rows += verify; rows += lengths; rows += avSync
            rows += subtitlesRow(item, opts(FileCheckSteps.SUBTITLES), processing.subtitles.enabled, runs["prewarm_subtitles"], active, nowMs, names.getValue(ProcessingFeatures.SUBTITLES))
            directPlayRow(item, names.getValue(ProcessingFeatures.DIRECT_PLAY), nowMs)?.let { rows += it }
        }
        return TitleChecksDto(rows.map { it.copy(nextDueValue = dueValue(it.nextDue)) })
    }

    /** Metadata & artwork — one row for its parts and telling Jellyfin: the latest *last ran*, the worst outcome, and what changed (FR-10.4). */
    private fun metadataRow(
        item: MediaItem, p: dev.jellystructure.config.ProcessingConfig, runs: Map<String, dev.jellystructure.db.Item_step_run>,
        nextScanMs: Long?, nextScanText: String, nowMs: Long, label: String,
    ): StepCheckDto {
        val steps = ProcessingFeatures.feature(ProcessingFeatures.METADATA)!!.parts.map { it.step } + ProcessingFeatures.TELL_JELLYFIN
        val mine = steps.mapNotNull { runs[it] }
        val on = p.featureOn(ProcessingFeatures.METADATA)
        val lastSec = mine.maxOfOrNull { it.ran_at }
        val outcome = when {
            mine.isEmpty() -> null
            mine.any { it.outcome == StepRunStore.FAILED } -> StepRunStore.FAILED
            mine.any { it.outcome == StepRunStore.CHANGED } -> StepRunStore.CHANGED
            mine.all { it.outcome == StepRunStore.SKIPPED } -> StepRunStore.SKIPPED
            else -> StepRunStore.OK
        }
        val detail = mine.filter { it.outcome == StepRunStore.CHANGED || it.outcome == StepRunStore.FAILED || it.outcome == StepRunStore.SKIPPED }
            .joinToString(" · ") { "${ProcessingFeatures.partName(it.step) ?: STEP_LABELS[it.step] ?: it.step}: ${it.detail ?: it.outcome}" }.ifEmpty { null }
        return StepCheckDto(
            step = ProcessingFeatures.METADATA, label = label, enabled = on,
            lastAt = lastSec, last = lastSec?.let { dayText(it * 1000, nowMs) } ?: "not yet",
            outcome = outcome, detail = detail,
            nextDueAt = if (on) nextScanMs?.div(1000) else null,
            nextDue = when {
                !on -> "off"
                nextScanText == "every run" || nextScanText == "never" -> nextScanText
                else -> "$nextScanText, with the next scan"
            },
            action = ProcessingFeatures.METADATA, feature = ProcessingFeatures.METADATA,
        )
    }

    private fun segmentsRow(
        item: MediaItem, step: PipelineStep, on: Boolean, run: dev.jellystructure.db.Item_step_run?,
        nextScanMs: Long?, nextScanText: String, nowMs: Long, label: String,
    ) = StepCheckDto(
        step = "detect_segments", label = label, enabled = on,
        lastAt = run?.ran_at, last = run?.ran_at?.let { dayText(it * 1000, nowMs) } ?: "not yet",
        outcome = run?.outcome, detail = run?.detail,
        nextDueAt = if (on && step.scope == "all") nextScanMs?.div(1000) else null,
        nextDue = when {
            !on -> "off"
            step.scope != "all" -> "when a marker is missing"
            nextScanText == "every run" || nextScanText == "never" -> nextScanText
            else -> "$nextScanText, with the next scan"
        },
        action = ProcessingFeatures.SEGMENTS, feature = ProcessingFeatures.SEGMENTS,
    )

    /** File health's own row: the latest of its three parts, the worst of their states; the parts are the sub-rows under it. */
    private fun healthRow(parts: List<StepCheckDto>, on: Boolean, label: String): StepCheckDto {
        val live = parts.filter { it.enabled }
        val lastAt = parts.mapNotNull { it.lastAt }.maxOrNull()
        val outcome = when {
            live.any { it.outcome == "finding" } -> "finding"
            live.any { it.outcome == "partial" } -> "partial"
            live.any { it.outcome == "clean" } -> "clean"
            else -> null
        }
        val soonest = live.mapNotNull { it.nextDueAt }.minOrNull()
        return StepCheckDto(
            step = ProcessingFeatures.HEALTH, label = label, enabled = on && live.isNotEmpty(),
            lastAt = lastAt, last = parts.firstOrNull { it.lastAt == lastAt && lastAt != null }?.last ?: "not yet",
            outcome = outcome, nextDueAt = soonest,
            nextDue = when {
                !on || live.isEmpty() -> "off"
                live.any { it.nextDue == "queued" } -> "queued"
                else -> live.firstOrNull { it.nextDueAt == soonest && soonest != null }?.nextDue ?: live.first().nextDue
            },
            action = ProcessingFeatures.HEALTH, feature = ProcessingFeatures.HEALTH,
        )
    }

    /** Subtitles: the check's per-file line, with the pre-warm's own last run folded into what it says. */
    private fun subtitlesRow(
        item: MediaItem, step: PipelineStep, on: Boolean, prewarm: dev.jellystructure.db.Item_step_run?, active: Set<String>, nowMs: Long, label: String,
    ): StepCheckDto {
        val check = subtitleStep(item, step, label, active, nowMs)
        val warmed = prewarm?.let { "pre-warmed ${dayText(it.ran_at * 1000, nowMs)}" }
        return check.copy(
            enabled = on, feature = ProcessingFeatures.SUBTITLES, action = ProcessingFeatures.SUBTITLES,
            detail = listOfNotNull(warmed, check.detail).joinToString(" · ").ifEmpty { null },
            lastAt = listOfNotNull(check.lastAt, prewarm?.ran_at).maxOrNull(),
            last = listOfNotNull(check.lastAt, prewarm?.ran_at).maxOrNull()?.let { dayText(it * 1000, nowMs) } ?: "not yet",
        )
    }

    /** Make files play directly — a row only for a title whose files have a repair to offer or a record of one (FR-303). */
    private fun directPlayRow(item: MediaItem, label: String, nowMs: Long): StepCheckDto? {
        val service = dev.jellystructure.filefix.FileFixService.current ?: return null
        val rows = service.title(item.id).rows
        if (rows.isEmpty()) return null
        val waiting = rows.count { it.canAdd }
        val on = dev.jellystructure.filefix.FixKind.entries.any { service.enabled(it) }
        return StepCheckDto(
            step = ProcessingFeatures.DIRECT_PLAY, label = label, enabled = on,
            last = "not yet",
            outcome = if (rows.any { it.state == "failed" }) StepRunStore.FAILED else if (rows.any { it.canRemove }) StepRunStore.OK else null,
            detail = if (waiting > 0) "$waiting repair${if (waiting == 1) "" else "s"} waiting for you" else null,
            nextDue = if (on) "every minute" else "off",
            action = ProcessingFeatures.DIRECT_PLAY, feature = ProcessingFeatures.DIRECT_PLAY,
        )
    }

    /** FR-261-10 — a file step's line (its latest check, its worst state, its earliest next due) and its files. */
    private fun fileStep(item: MediaItem, step: PipelineStep, label: String, active: Set<String>, nowMs: Long, currentYear: Int): StepCheckDto {
        val jobType = FileCheckSchedule.jobTypeFor(step.step)!!
        val rows: List<FileCheckRowDto> = FileCheckSchedule.units(item).map { unit ->
            val stamp = FileIntegrityService.stampOf(unit.path)
            val queued = FileCheckSchedule.dedupeKey(jobType, unit.path) in active
            val (stored, detail) = storedFor(jobType, unit.path)
            val current = stored != null && stamp != null && stored.size == stamp.size && stored.mtime == stamp.mtime
            val state = when {
                !current -> "unchecked"
                stored!!.hasFinding -> "finding"
                else -> "clean"
            }
            val nextMs = if (current && step.enabled) FileCheckSchedule.nextCadenceDueMs(stored!!, item.year, currentYear, step) else null
            FileCheckRowDto(
                path = unit.path, name = unit.path.substringAfterLast('/'), season = unit.season, episodeTag = unit.episodeTag,
                state = state, checkedAt = stored?.checkedAtSec?.takeIf { current }, checked = if (current) dayText(stored!!.checkedAtSec * 1000, nowMs) else "not yet",
                nextDueAt = nextMs?.div(1000),
                nextDue = when {
                    queued -> "queued"
                    !step.enabled -> "off"
                    stamp == null -> "file missing"
                    !current -> "next run"
                    state == "finding" -> "until the file changes"
                    nextMs == null -> if (!step.recheckUnchanged) "when the file changes" else "never"
                    else -> dueLine(nextMs, nowMs)
                },
                detail = if (current && state == "finding") detail else null,
            )
        }
        val checked = rows.mapNotNull { it.checkedAt }
        val outcome = when {
            rows.isEmpty() || checked.isEmpty() -> null
            rows.any { it.state == "finding" } -> "finding"
            rows.any { it.state == "unchecked" } -> "partial"
            else -> "clean"
        }
        val findings = rows.count { it.state == "finding" }
        val unchecked = rows.count { it.state == "unchecked" }
        val soonest = rows.mapNotNull { it.nextDueAt }.minOrNull()
        return StepCheckDto(
            step = step.step, label = label, enabled = step.enabled,
            lastAt = checked.maxOrNull(), last = checked.maxOrNull()?.let { dayText(it * 1000, nowMs) } ?: "not yet",
            outcome = outcome,
            detail = listOfNotNull(
                findings.takeIf { it > 0 }?.let { "$it with a finding" },
                unchecked.takeIf { it > 0 }?.let { "$it not yet checked" },
            ).joinToString(" · ").ifEmpty { null },
            nextDueAt = soonest,
            nextDue = when {
                !step.enabled -> "off"
                rows.any { it.nextDue == "queued" } -> "queued"
                unchecked > 0 -> "next run"
                soonest != null -> dueLine(soonest * 1000, nowMs)
                !step.recheckUnchanged -> "when a file changes"
                else -> "never"
            },
            action = if (step.step == FileCheckSteps.VERIFY) "check_verify" else "check_lengths",
            files = rows,
        )
    }

    /** Phase 273 — the subtitle check's line: only videos that have a sidecar, each with its verdicts in words. */
    private fun subtitleStep(item: MediaItem, step: PipelineStep, label: String, active: Set<String>, nowMs: Long): StepCheckDto {
        val service = subtitles
        val checks = service?.checksForItem(item.id)?.groupBy { it.video_path } ?: emptyMap()
        val rows = FileCheckSchedule.units(item).mapNotNull { unit ->
            val sidecars = service?.sidecarsOf(unit.path) ?: return@mapNotNull null
            if (sidecars.isEmpty()) return@mapNotNull null
            val rs = checks[unit.path].orEmpty()
            val queued = FileCheckSchedule.dedupeKey(FileCheckSchedule.SUBTITLES_JOB, unit.path) in active
            val unchecked = service.isDue(unit.path)
            val problems = rs.filter { it.verdict !in setOf("in_sync", "cant_tell") }
            val state = when {
                unchecked -> "unchecked"
                problems.isNotEmpty() -> "finding"
                else -> "clean"
            }
            val checkedAt = rs.maxOfOrNull { it.checked_at }
            FileCheckRowDto(
                path = unit.path, name = unit.path.substringAfterLast('/'), season = unit.season, episodeTag = unit.episodeTag,
                state = state, checkedAt = checkedAt, checked = checkedAt?.let { dayText(it * 1000, nowMs) } ?: "not yet",
                nextDue = when {
                    queued -> "queued"
                    !step.enabled -> "off"
                    unchecked -> "next run"
                    else -> "when a subtitle changes"
                },
                detail = rs.joinToString(" · ") { "${it.language ?: "?"}: ${service.verdictWords(it)}" }
                    .ifEmpty { null },
            )
        }
        val checked = rows.mapNotNull { it.checkedAt }
        val findings = rows.count { it.state == "finding" }
        val unchecked = rows.count { it.state == "unchecked" }
        return StepCheckDto(
            step = step.step, label = label, enabled = step.enabled,
            lastAt = checked.maxOrNull(), last = checked.maxOrNull()?.let { dayText(it * 1000, nowMs) } ?: "not yet",
            outcome = when {
                rows.isEmpty() || checked.isEmpty() -> null
                findings > 0 -> "finding"
                unchecked > 0 -> "partial"
                else -> "clean"
            },
            detail = listOfNotNull(
                findings.takeIf { it > 0 }?.let { "$it with a subtitle that does not fit" },
                unchecked.takeIf { it > 0 }?.let { "$it not yet checked" },
            ).joinToString(" · ").ifEmpty { if (rows.isEmpty()) "no subtitle files beside the video" else null },
            nextDue = when {
                !step.enabled -> "off"
                rows.any { it.nextDue == "queued" } -> "queued"
                unchecked > 0 -> "next run"
                else -> "when a subtitle changes"
            },
            action = "check_subtitles",
            files = rows,
        )
    }

    /**
     * Phase 317 (FR-317-10) — the A/V sync line. Its own method rather than [fileStep]'s because the state
     * is not a stored boolean: the verdict is computed on read from the library's zero, `unknown` is a
     * state of its own (never counted as clean, FR-317-7), and the whole line reads *off* while the sidecar
     * is not reachable (FR-317-13) instead of pretending every file is unchecked.
     */
    private fun avSyncStep(item: MediaItem, step: PipelineStep, label: String, active: Set<String>, nowMs: Long): StepCheckDto {
        val service = avSync
        // FR-317-16 (amendment 2026-10-12) — *off* wherever the check cannot run, which is the switch AND
        // the sidecar answering AND every library root visible to it: the condition the lane's own worker
        // claims on. Read from [AvSyncService.readyNow] — the cached answer — so this stays non-suspending
        // and costs no `/health` and no `/stat` per library root on a title page. Before, `enabled()` alone
        // left a stopped sidecar reading *not yet · next run · 3 not measured*: an invitation to wait for a
        // check that cannot happen.
        val on = step.enabled && service != null && service.enabled() && service.readyNow()
        val rowsByPath = service?.rowsByPath().orEmpty()
        val measured = FileCheckSchedule.units(item).map { unit ->
            val row = rowsByPath[unit.path]
            val stamp = FileIntegrityService.stampOf(unit.path)
            // FR-317-18 — *current* is FR-317-7's rule, not the stamp alone: same size and mtime, same
            // pipeline version, same model, and not an `unknown` from a shorter plan (FR-317-42). A row
            // that is not current reads *not yet*, with nothing of the old reading beside it.
            val reading = service?.readingFor(unit.path, rowsByPath, runtimeS = service.knownRuntimeS(item, unit.path))
            val current = reading != null
            val queued = FileCheckSchedule.dedupeKey(FileCheckSchedule.AVSYNC_JOB, unit.path) in active
            reading to FileCheckRowDto(
                path = unit.path, name = unit.path.substringAfterLast('/'), season = unit.season, episodeTag = unit.episodeTag,
                state = when {
                    reading == null -> "unchecked"
                    reading.isFinding -> "finding"
                    // FR-317-41 — measured, settled and unreadable: *can't tell*. Never "clean" (nothing was
                    // read, FR-317-20) and no longer "unchecked", which means a file with no current row.
                    reading.state == AvSyncState.UNKNOWN -> if (isSkip(reading)) "skipped" else "cant_tell"
                    else -> "clean"
                },
                checkedAt = row?.checked_at?.takeIf { current },
                checked = if (current) dayText(row!!.checked_at * 1000, nowMs) else "not yet",
                nextDue = when {
                    queued -> "queued"
                    !on -> "off"
                    stamp == null -> "file missing"
                    reading == null -> "next run"
                    else -> "when the file changes"
                },
                detail = if (current) service?.findingSummary(row!!) else null,
                undo = service?.undoDto(item, unit.path, rowsByPath),
            )
        }
        val rows = measured.map { it.second }
        val checked = rows.mapNotNull { it.checkedAt }
        val findings = rows.count { it.state == "finding" }
        // A *can't tell* or skipped file is settled but not clean: the title is still *partial* (FR-317-7).
        val unchecked = rows.count { it.state == "unchecked" || it.state == "cant_tell" || it.state == "skipped" }
        val block = avSyncRefreshBlock(measured.map { it.first })
        // FR-317-20 (amendment 2026-10-13) — the step's own two lines come from the readings, not from the
        // rows' `state`: `unchecked` covers a file with no current result AND a file that WAS measured and
        // came out `unknown`, and only the first is waiting for a run. `outcome` keeps counting both, so an
        // unreadable file still leaves the title *partial* and never *clean* (FR-317-7).
        val line = avSyncStepLine(measured.map { it.first }, on = on, queued = rows.any { it.nextDue == "queued" })
        return StepCheckDto(
            step = step.step, label = label, enabled = on,
            lastAt = checked.maxOrNull(), last = checked.maxOrNull()?.let { dayText(it * 1000, nowMs) } ?: "not yet",
            outcome = when {
                rows.isEmpty() || checked.isEmpty() -> null
                findings > 0 -> "finding"
                unchecked > 0 -> "partial"
                else -> "clean"
            },
            detail = line.detail,
            nextDue = line.nextDue,
            action = "check_avsync",
            refreshBlocked = block != null, refreshBlockedWhy = block,
            files = rows,
        )
    }

    private fun storedFor(jobType: String, path: String): Pair<StoredFileCheck?, String?> = when (jobType) {
        // DEB-3637 (DEB-3633 FR-6) — the Verify line is the worst state across BOTH tables: a file with a deep-check row
        // and no timeline row for the same size+mtime is not yet checked, and a file with holes is a finding.
        FileCheckSchedule.VERIFY_JOB -> {
            val r = integrity?.rowsFor(path)
            val t = integrity?.timeline?.rowFor(path)?.takeIf { row -> r != null && row.size == r.size && row.mtime == r.mtime }
            val stored = if (r == null || t == null) null else StoredFileCheck(r.size, r.mtime, r.checked_at, r.damage_count > 0 || t.hole_count > 0)
            val detail = listOfNotNull(
                r?.takeIf { it.damage_count > 0 }?.let { row ->
                    "${row.damage_count} damage line${if (row.damage_count == 1L) "" else "s"}" + (row.first_damage?.let { " — $it" } ?: "")
                },
                t?.takeIf { it.hole_count > 0 }?.let { integrity?.timeline?.summaryOf(it) },
            ).joinToString(" · ").ifEmpty { null }
            stored to detail
        }
        else -> {
            val r = coverage?.rowFor(path)
            (r?.let { StoredFileCheck(it.size, it.mtime, it.checked_at, it.findings != "[]") }) to r?.let { coverage.findingsSummary(it) }
        }
    }

    /** FR-317-20 — the A/V sync step line's own two strings, as [avSyncStepLine] decides them. */
    data class AvSyncStepLine(val detail: String?, val nextDue: String)

    companion object {
        /** FR-317-41 — the two popover sentences, verbatim from the spec. */
        const val AVSYNC_MEASURED_ALREADY =
            "Measured already — measuring again would read the same parts of the file. This unlocks when a file changes."
        const val AVSYNC_CANT_TELL_ALL =
            "Couldn't tell from the parts measured — measuring again would read the same parts. This unlocks when the file changes."

        /** FR-317-41 — a reading that is `unknown` because the backend decided to skip the file. */
        private fun isSkip(reading: AvSyncReading): Boolean = reading.reason in AvSyncReason.SKIPS

        /**
         * FR-317-41 — the sentence that blocks the step's ↻, or null when it is live. Blocked when every file
         * the step would re-measure (all of the title's, since ↻ is forced) already has a current reading —
         * whether clean, a finding, *can't tell* or skipped — because a forced re-measure reads the same
         * windows and stores the same answer. [readings] in card order, null = no current result.
         *
         * Pure, and one function for both callers: the card's DTO and the `check_avsync` route's 409 must
         * never disagree, or a stale page could run what the fresh one refuses.
         */
        fun avSyncRefreshBlock(readings: List<AvSyncReading?>): String? {
            if (readings.isEmpty() || readings.any { it == null }) return null
            val all = readings.filterNotNull()
            val unreadable = all.all { it.state == AvSyncState.UNKNOWN && !isSkip(it) }
            return if (unreadable) AVSYNC_CANT_TELL_ALL else AVSYNC_MEASURED_ALREADY
        }

        /**
         * FR-317-20 (amendment 2026-10-13) — the A/V sync STEP's `detail` and `next_due`, from the
         * per-file readings in card order (null = this file has no current result).
         *
         * The rule it fixes: *next run* counts only files with no current result. A file that was
         * measured is settled however it came out — a finding, clean, skipped (FR-317-5) or nothing
         * readable (`unknown` with no reason, which a real film does produce) — because the step's
         * `recheck_unchanged` is false, so no run touches it again until the file or the model changes.
         * Counting a measured `unknown` under *next run* left the step line promising a check that
         * cannot happen while the file's own row already read *when the file changes*: two lines on one
         * card disagreeing, the same defect FR-317-16 fixed for a stopped sidecar by a second door.
         *
         * The detail splits the same two apart, and invents no wording: *N not measured yet* for the
         * files with no result, and for a settled `unknown` the sentence the verdict already carries
         * ([AvSyncReading.why] — *"no window read clearly enough to measure"*, or [AvSyncReason.label]'s
         * *"skipped — …"*), which FR-317-10 already prints on the file's own line. Distinct, so ten
         * skipped episodes say it once.
         *
         * Pure and its own function so the rule is testable without a sidecar, a database or a file on
         * disk — none of which the thing under test is about.
         */
        fun avSyncStepLine(readings: List<AvSyncReading?>, on: Boolean = true, queued: Boolean = false): AvSyncStepLine {
            val findings = readings.count { it?.isFinding == true }
            val unmeasured = readings.count { it == null }
            val settled = readings.filterNotNull()
                .filter { it.state == AvSyncState.UNKNOWN }
                .mapNotNull { it.why }
                .distinct()
            return AvSyncStepLine(
                detail = (
                    listOfNotNull(
                        findings.takeIf { it > 0 }?.let { "$it out of step with the picture" },
                        unmeasured.takeIf { it > 0 }?.let { "$it not measured yet" },
                    ) + settled
                    ).joinToString(" · ").ifEmpty { null },
                nextDue = when {
                    !on -> "off"
                    queued -> "queued"
                    unmeasured > 0 -> "next run"
                    else -> "when a file changes"
                },
            )
        }

        /** Phase 303 (FR-303-1/2) — the steps a title's Checks card lists: `scan_files` first, then every step done TO a
         *  title, in pipeline order. Whole-library steps ([dev.jellystructure.config.WholeLibrarySteps]: the music steps,
         *  recommendations, suggestions) and the control steps `wait`/`notify` are never listed, on or off. */
        fun cardSteps(pipeline: List<PipelineStep>): List<PipelineStep> =
            (listOf(pipeline.firstOrNull { it.step == "scan_files" } ?: PipelineStep(step = "scan_files")) +
                pipeline.filter { isTitleStep(it.step) })
                .distinctBy { it.step }

        /** Done to individual films, series or music videos (and not `scan_files`, which [cardSteps] puts first). */
        fun isTitleStep(step: String): Boolean =
            step != "scan_files" && step != "wait" && step != "notify" && !dev.jellystructure.config.WholeLibrarySteps.contains(step)

        val STEP_LABELS = mapOf(
            "scan_files" to "Scan files", "pull_tmdb" to "TMDB metadata", "fetch_artwork" to "Artwork",
            "detect_segments" to "Intro & credits", "write_nfo" to "NFO files", "sync_jellyfin" to "Jellyfin sync",
            "rescan_arr" to "Radarr / Sonarr rescan", "detect_drift" to "Drift", "sync_imdb_ratings" to "IMDb rating",
            "prewarm_subtitles" to "Subtitle pre-warm", FileCheckSteps.VERIFY to "Verify files", FileCheckSteps.LENGTHS to "Track lengths",
            FileCheckSteps.SUBTITLES to "Subtitles fit the video",
            FileCheckSteps.AVSYNC to "Sound in step with the picture",
        )

        /** FR-261-10 — only actions a title already has; the page maps each key to the call it already makes. */
        private val ACTIONS = mapOf(
            "pull_tmdb" to "sync_metadata", "fetch_artwork" to "fetch_artwork", "write_nfo" to "write_nfo",
            "sync_jellyfin" to "jellyfin_refresh", "sync_imdb_ratings" to "sync_imdb",
        )

        private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

        /** UTC civil date for [epochMs] — the same algorithm as FreshnessFilter's date string. */
        internal fun civil(epochMs: Long): Triple<Int, Int, Int> {
            var d = (epochMs / 86_400_000L).toInt()
            var y = 1970
            while (true) {
                val diy = if (y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)) 366 else 365
                if (d < diy) break
                d -= diy; y++
            }
            val leap = y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)
            val monthDays = intArrayOf(31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
            var m = 0
            while (m < 11 && d >= monthDays[m]) { d -= monthDays[m]; m++ }
            return Triple(y, m, d + 1)
        }

        /** *3 Aug* this year, *3 Aug 2025* otherwise. */
        internal fun dayText(epochMs: Long, nowMs: Long): String {
            val (y, m, d) = civil(epochMs)
            return "$d ${MONTHS[m]}" + if (y != civil(nowMs).first) " $y" else ""
        }

        /** The card's whole phrase: *due now*, or *next due 3 Oct* / *next due 2031*. */
        internal fun dueLine(dueMs: Long, nowMs: Long): String = dueText(dueMs, nowMs).let { if (it == "due now") it else "next due $it" }

        /**
         * The phrase's value alone — *next due 3 Oct* is *3 Oct*. A phrase that leads with *next* too (*next run*) is *with the next run*, so the
         * phone's *… · next <value>* and the desktop's *Next due* column never repeat the word; the rest (*due now*, *queued*, *off*) are their own value.
         */
        internal fun dueValue(phrase: String): String = if (phrase == "next run") "with the next run" else phrase.removePrefix("next due ")

        /** *due now* when it has passed; *3 Oct* this year; a later year alone (*2031*) — the card's "next due 2031". */
        internal fun dueText(dueMs: Long, nowMs: Long): String {
            if (dueMs <= nowMs) return "due now"
            val (y, m, d) = civil(dueMs)
            return if (y == civil(nowMs).first) "$d ${MONTHS[m]}" else "$y"
        }
    }
}

