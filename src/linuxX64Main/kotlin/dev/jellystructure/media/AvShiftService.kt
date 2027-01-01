package dev.jellystructure.media

import dev.jellystructure.log.Logger
import dev.jellystructure.filefix.FileFixCommands
import dev.jellystructure.filefix.FileFixShell
import dev.jellystructure.filefix.FixOutcome
import dev.jellystructure.filefix.PosixFileFixShell
import dev.jellystructure.filefix.isoDateUtc
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.torrent.SeedingCheckResult
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * DEB-11781 (DEB-11779) — Shift audio: the `av_shift` job. It writes the phase-317 command's copy, proves the copy is the
 * same file with its sound moved, has the sidecar measure it, swaps it in and stores the copy's reading.
 *
 * What it reaches for the sidecar and the stored reading is [AvShiftPorts], so the job's rules are tested with a fake
 * shell and a fake sidecar (AvShiftJobTest) and the real one is [AvSyncShiftPorts].
 *
 * See specs/requirements/out-of-step-sound-is-shifted-from-the-title-page.md.
 */
interface AvShiftPorts {
    /** FR-1 — the file's current `offset` reading and its advice, or null for any other verdict (or none). */
    fun basis(item: MediaItem, path: String): AvSyncService.ShiftBasis?
    suspend fun runtimeOf(path: String): Double?
    suspend fun measure(path: String, job: AvShiftJob, runtimeS: Double, cancelled: () -> Boolean): Result<AvSyncMeasured>
    fun verdict(measured: AvSyncMeasured, runtimeS: Double): AvSyncReading
    suspend fun mkvIds(path: String): Map<String, Int>
    fun store(path: String, size: Long, mtime: Long, audio: String, measured: AvSyncMeasured, reading: AvSyncReading, mkvIds: Map<String, Int>, shiftTag: Long)
    /** FR-7 — the file's Undo basis (its stored tag, for these exact bytes), or null when it has none. */
    fun undoBasis(item: MediaItem, path: String): AvSyncService.UndoBasis?
}

/** The real ports: the service that holds the stored readings and speaks to the sidecar. */
class AvSyncShiftPorts(private val avSync: AvSyncService) : AvShiftPorts {
    override fun basis(item: MediaItem, path: String) = avSync.shiftBasis(item, path)
    override suspend fun runtimeOf(path: String) = avSync.runtimeOf(path)
    override suspend fun measure(path: String, job: AvShiftJob, runtimeS: Double, cancelled: () -> Boolean) = avSync.measureCopy(path, job, runtimeS, cancelled)
    override fun verdict(measured: AvSyncMeasured, runtimeS: Double) = avSync.verdictOf(measured, runtimeS)
    override suspend fun mkvIds(path: String) = avSync.readMkvAudioIds(path)
    override fun store(path: String, size: Long, mtime: Long, audio: String, measured: AvSyncMeasured, reading: AvSyncReading, mkvIds: Map<String, Int>, shiftTag: Long) =
        avSync.storeMeasuredCopy(path, size, mtime, audio, measured, reading, mkvIds, shiftTag)
    override fun undoBasis(item: MediaItem, path: String) = avSync.undoBasis(item, path)
}

class AvShiftService(
    private val ports: AvShiftPorts,
    /** The title a job belongs to (`MediaStore.resolve`). */
    private val resolve: suspend (String) -> MediaItem?,
    private val history: MediaHistory,
    /** 315's guard, asked as an in-place writer: a hard link counts as seeded (FR-1). */
    private val seeding: suspend (String) -> SeedingCheckResult,
    /** FR-5 — Jellyfin's refresh and the Radarr/Sonarr rescan nudge, as FileFix kinds A and B run them. */
    private val afterWrite: suspend (MediaItem, Boolean) -> Unit,
    /** FR-5 — the file's other per-file checks, made due and queued now. */
    private val queueChecks: (MediaItem, String) -> Unit,
    /** FR-7 — an Undo stores no reading: the file is made due and its A/V sync check is queued now at its normal priority. */
    private val queueMeasure: (MediaItem, String) -> Unit = { _, _ -> },
    private val shell: FileFixShell = PosixFileFixShell,
) {
    /** The job body (`MediaJobQueue.avShifter`). Every failure is one sentence; the original is untouched and the work
     *  files are gone on every path out. */
    suspend fun run(mediaId: String, job: AvShiftJob, stop: () -> Boolean, step: suspend (String) -> Unit): FixOutcome {
        val item = resolve(mediaId) ?: return FixOutcome.Failed("The title is no longer in the library.")
        return try {
            MediaFileLock.withLock(job.path) { body(item, job, stop, step) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException && !currentCoroutineContext().isActive) throw e
            FixOutcome.Failed(e.message ?: "Unexpected error.")
        } finally {
            cleanup(job.path)
        }
    }

    private suspend fun body(item: MediaItem, job: AvShiftJob, stop: () -> Boolean, step: suspend (String) -> Unit): FixOutcome {
        val path = job.path
        val stopped = FixOutcome.Stopped("stopped for playback")

        // FR-3 — the start-time refusals, each before anything is written.
        val at = shell.stat(path) ?: return FixOutcome.Failed("The file is no longer on disk.")
        if (at.first != job.size || at.second != job.mtime) return FixOutcome.Failed(AvShiftText.FILE_CHANGED)
        if (job.undo) {
            // FR-7 — an Undo is computed from the tag the check stored for these bytes, and is refused when that is no longer so.
            val undo = ports.undoBasis(item, path)
            if (undo == null || undo.row.size != job.size || undo.row.mtime != job.mtime || undo.totalMs != -job.delayMs) return FixOutcome.Failed(AvShiftText.UNDO_GONE)
        } else {
            val basis = ports.basis(item, path)
            if (basis == null || basis.row.size != job.size || basis.row.mtime != job.mtime || basis.reading.offsetMs != job.delayMs) {
                return FixOutcome.Failed(AvShiftText.READING_GONE)
            }
        }
        if (isSeeded(path)) return FixOutcome.Failed(AvShiftText.SEEDED)
        val dir = path.substringBeforeLast('/')
        val need = job.size + job.size / 20
        val free = shell.run(FileFixCommands.freeBytes(dir)).output.trim().lines().lastOrNull()?.trim()?.toLongOrNull()
        if (free != null && free < need) return FixOutcome.Failed(AvShiftText.notEnoughSpace(dir, need))
        if (stop()) return stopped

        // FR-4 step 1 — the copy, from the one builder the page's command text comes from. The tag holds the file's total.
        step(AvShiftText.STEP_WRITING)
        val before = probe(path) ?: return FixOutcome.Failed("The file could not be read to shift it.")
        val existing = before.tag
        // FR-7 — the file itself must still say what the Undo was computed from; the target tag of an Undo is none.
        if (job.undo && (existing ?: 0L) != -job.delayMs) return FixOutcome.Failed(AvShiftText.UNDO_GONE)
        val total = (existing ?: 0L) + job.delayMs
        val work = WorkFiles.pathFor(path, WorkFiles.Kind.AV_SHIFT)
        val command = AvSyncAdvice.writeCommand(
            path, job.delayMs, job.tracks.map { AvSyncTrack(it.specifier, it.specifier, it.mkvId) }, job.moved.toSet(),
            tagTotal = total, retag = existing != null, removeTag = job.undo,
        ) ?: return FixOutcome.Failed(AvSyncAdvice.noCommandReason(path, job.delayMs) ?: "There is no command for this file.")
        val wrote = shell.runStoppable(command, work, stop) ?: return stopped
        // mkvmerge exits 1 for warnings only; the proof below decides.
        val wroteOk = wrote.exit == 0 || (wrote.exit == 1 && AvSyncAdvice.isMatroska(path))
        if (!wroteOk || !shell.exists(work)) {
            return FixOutcome.Failed("Writing the shifted copy failed (${wrote.output.lines().lastOrNull { it.isNotBlank() }?.take(160) ?: "exit ${wrote.exit}"}), so the file was left as it was.")
        }
        if (stop()) return stopped

        // FR-4 step 2 — the proof, over every packet of both files.
        step(AvShiftText.STEP_CHECKING)
        val original = readPackets(path, before) ?: return FixOutcome.Failed("The file could not be read to check the copy against it.")
        val copyProbe = probe(work) ?: return FixOutcome.Failed("The shifted copy could not be read, so the file was left as it was.")
        val copy = readPackets(work, copyProbe) ?: return FixOutcome.Failed("The shifted copy could not be read, so the file was left as it was.")
        val moved = AvShiftProof.streamIndexesOf(original.streams, job.moved)
        AvShiftProof.check(original, copy, moved, job.delayMs, total)?.let { return FixOutcome.Failed(it) }
        if (stop()) return stopped

        // FR-4 step 3 — measured the way the stored reading was. In step or can't tell passes; a confident offset or drift refuses.
        // FR-7 — an Undo skips it: it puts back what was measured before, and a refusal would leave the owner unable to reverse his own click.
        var measuredCopy: Triple<AvSyncMeasured, AvSyncReading, Map<String, Int>>? = null
        if (!job.undo) {
            step(AvShiftText.STEP_MEASURING)
            val runtimeS = ports.runtimeOf(work) ?: return FixOutcome.Failed("The shifted copy's length could not be read, so the file was left as it was.")
            val measured = ports.measure(work, job, runtimeS, stop).getOrElse { e ->
                if (e is AvSyncService.AvSyncCancelled) return stopped
                return FixOutcome.Failed("The shifted copy could not be measured (${e.message ?: "no answer"}), so the file was left as it was.")
            }
            val reading = ports.verdict(measured, runtimeS)
            when (reading.state) {
                AvSyncState.OFFSET -> return FixOutcome.Failed(AvShiftText.refusedOffset(reading.offsetMs ?: 0L))
                AvSyncState.DRIFT -> return FixOutcome.Failed(AvShiftText.REFUSED_DRIFT)
                else -> {}
            }
            val ids = if (AvSyncAdvice.isMatroska(path)) ports.mkvIds(work) else emptyMap()
            measuredCopy = Triple(measured, reading, ids)
            if (stop()) return stopped
        }

        // FR-4 step 4 — the swap: seeding and the file's own stamp checked again at the last moment.
        step(AvShiftText.STEP_SWAPPING)
        if (isSeeded(path)) return FixOutcome.Failed(AvShiftText.SEEDED)
        val now = shell.stat(path)
        if (now == null || now.first != job.size || now.second != job.mtime) return FixOutcome.Failed(AvShiftText.FILE_CHANGED)
        if (!shell.run(FileFixCommands.moveIntoPlace(work, path, path)).ok) return FixOutcome.Failed("The swap failed, so the file was left as it was.")

        // FR-5 — the copy's reading is the reading of these bytes: stored under the swapped file's own stamp, so the page is right at once.
        val abs = if (job.delayMs < 0) -job.delayMs else job.delayMs
        val name = path.substringAfterLast('/')
        if (measuredCopy != null) {
            val after = shell.stat(path)
            if (after != null) ports.store(path, after.first, after.second, job.audio, measuredCopy.first, measuredCopy.second, measuredCopy.third, total)
            history.record(item.id, HISTORY_ACTION, "$name: audio shifted $abs ms ${if (job.delayMs > 0) "later" else "earlier"}")
            Logger.info("av shift: $path moved ${AvSyncVerdict.signedMs(job.delayMs)}; the copy read ${measuredCopy.second.state.name.lowercase()} (DEB-11781)", "jobs")
        } else {
            // FR-7 — nothing was measured, so nothing is stored: the swapped file is not the bytes any row describes, which makes it due, and its check is queued now.
            history.record(item.id, HISTORY_ACTION, "$name: audio shift undone, moved $abs ms ${if (job.delayMs > 0) "later" else "earlier"}")
            runCatching { queueMeasure(item, path) }
            Logger.info("av shift: $path put back ${AvSyncVerdict.signedMs(job.delayMs)}, the tag removed (DEB-11782)", "jobs")
        }
        runCatching { queueChecks(item, path) }
        runCatching { afterWrite(item, true) }
        return FixOutcome.Done
    }

    private suspend fun isSeeded(path: String): Boolean = when (seeding(path)) {
        is SeedingCheckResult.Blocked, is SeedingCheckResult.Unreachable -> true
        else -> false
    }

    private suspend fun probe(path: String): AvProbed? {
        val r = shell.run(AvShiftProof.probeCommand(path))
        if (!r.ok) return null
        val (streams, tag) = AvShiftProof.parseProbe(r.output) ?: return null
        return AvProbed(streams, emptyMap(), tag)
    }

    /** [probed] with the file's packets read once, start to end. */
    private suspend fun readPackets(path: String, probed: AvProbed): AvProbed? {
        val packets = HashMap<Int, AvPacketList>()
        val r = shell.runLines(AvShiftProof.packetsCommand(path)) { line -> AvShiftProof.addPacketLine(line, packets) }
        if (!r.ok) return null
        return AvProbed(probed.streams, packets, probed.tag)
    }

    /** FR-4 step 5 — the work files (`avshift_`, `avtags_`) are gone on every path out, and the work folder if it is empty. */
    private suspend fun cleanup(path: String) {
        shell.remove(WorkFiles.pathFor(path, WorkFiles.Kind.AV_SHIFT))
        shell.remove(WorkFiles.pathFor(path, WorkFiles.Kind.AV_TAGS))
        shell.run(WorkFiles.cleanupCommand(path))
    }

    companion object {
        /** FR-5 — the `media_history` action, for *Since your last visit*. */
        const val HISTORY_ACTION = "av_shifted"
    }
}

// ── the page's half: FR-1's states and FR-2's request ────────────────────────────────────────────────────────────

@Serializable
data class AvShiftRequest(val paths: List<String> = emptyList(), val all: Boolean = false, val undo: Boolean = false)

@Serializable
data class AvShiftQueuedDto(val path: String, @SerialName("job_id") val jobId: String)

@Serializable
data class AvShiftRefusedDto(val path: String, val sentence: String)

/** FR-2 — what `POST …/health/avsync/shift` answers: the files queued and, per file refused, its sentence. */
@Serializable
data class AvShiftAnswer(val queued: List<AvShiftQueuedDto>, val refused: List<AvShiftRefusedDto> = emptyList())

/** The route's holder, as [AvSyncFlags] is. */
object AvShiftFlags {
    var page: AvShiftPage? = null
}

/**
 * FR-1 and FR-2 — the A/V sync status with each file's `shift` object, and the request that queues the jobs. The state
 * of every file is computed here on each read from the stored reading, the seeding guard and the queue; nothing is kept.
 */
class AvShiftPage(
    private val avSync: AvSyncService,
    private val queue: MediaJobQueue,
    private val seeding: suspend (String) -> SeedingCheckResult,
) {
    private class Entry(val path: String, val status: AvShiftStatus, val basis: AvSyncService.ShiftBasis?)

    private suspend fun entries(item: MediaItem, paths: List<String>): List<Entry> {
        val rows = avSync.rowsByPath()
        val zero = avSync.zeroFrames()
        val ready = avSync.readyNow()
        return paths.map { path ->
            val basis = avSync.shiftBasis(item, path, rows, zero)
            val status = if (basis == null) AvShiftStatus(AvShiftState.NONE) else AvShiftEligibility.of(
                AvShiftFacts(
                    offsetMs = basis.reading.offsetMs,
                    command = basis.fix.command,
                    noCommandReason = basis.fix.noCommandReason,
                    avSyncOn = avSync.enabled(),
                    sidecarReady = ready,
                    seeded = when (seeding(path)) { is SeedingCheckResult.Blocked, is SeedingCheckResult.Unreachable -> true; else -> false },
                    active = queue.activeAvShift(path),
                    refusal = queue.refusedAvShift(path, basis.row.size, basis.row.mtime)?.let { (at, why) -> AvShiftRefusal(isoDateUtc(at), why) },
                ),
            )
            Entry(path, status, basis)
        }
    }

    /** `GET …/health/avsync` — the status as [AvSyncService.statusFor] has it, each file with its `shift`, and the header's *Shift all*. */
    suspend fun status(item: MediaItem): AvSyncStatusDto {
        val base = avSync.statusFor(item)
        val entries = entries(item, base.files.map { it.path }).associateBy { it.path }
        val files = base.files.map { f ->
            val shifted = entries[f.path]?.status?.let { s -> f.copy(shift = AvShiftDto(s.state, s.label, s.sentence, s.step)) } ?: f
            // FR-7 — the Undo beside the file's quiet line: the queue and the seeding guard laid over what the stored row says.
            shifted.copy(undo = shifted.undo?.let { undoState(it, f.path) })
        }
        val statuses = entries.values.map { it.status }
        val available = statuses.count { it.state == AvShiftState.AVAILABLE }
        val shiftAll = if (available >= 2) AvShiftAllDto(available, "Shift all ($available)", AvShiftEligibility.skippedLine(statuses)) else null
        return base.copy(files = files, shiftAll = shiftAll)
    }

    private suspend fun undoState(u: AvUndoDto, path: String): AvUndoDto {
        val st = AvShiftEligibility.undo(
            u.ms, unsupported = if (u.state == AvShiftState.UNSUPPORTED) u.sentence else null,
            seeded = when (seeding(path)) { is SeedingCheckResult.Blocked, is SeedingCheckResult.Unreachable -> true; else -> false },
            active = queue.activeAvShift(path),
        )
        return u.copy(state = st.state, label = st.label ?: u.label, sentence = st.sentence, step = st.step)
    }

    /** FR-7 — `{paths, undo: true}`: the Undo of each file named, FR-1's seeding rule and the queue checked again, each refusal with its sentence. */
    private suspend fun requestUndo(item: MediaItem, paths: List<String>): AvShiftAnswer {
        val queued = ArrayList<AvShiftQueuedDto>()
        val refused = ArrayList<AvShiftRefusedDto>()
        val rows = avSync.rowsByPath()
        for (path in paths.distinct()) {
            val basis = avSync.undoBasis(item, path, rows)
            val dto = avSync.undoDto(item, path, rows)
            if (basis == null || dto == null) { refused += AvShiftRefusedDto(path, AvShiftText.UNDO_GONE); continue }
            val st = undoState(dto, path)
            val job = if (st.state == AvShiftState.AVAILABLE) avSync.undoJobOf(basis) else null
            if (job == null) {
                val why = if (st.state == AvShiftState.QUEUED || st.state == AvShiftState.RUNNING) "Already on its way — ${st.step ?: st.state}." else st.sentence ?: AvShiftText.UNDO_GONE
                refused += AvShiftRefusedDto(path, why)
                continue
            }
            val r = queue.enqueueAvShift(item.id, "Undo shift · ${path.substringAfterLast('/')}", job)
            if (r.deduped) refused += AvShiftRefusedDto(path, "Already queued.") else queued += AvShiftQueuedDto(path, r.snapshot.id)
        }
        return AvShiftAnswer(queued, refused)
    }

    /**
     * `POST …/health/avsync/shift` — re-checks FR-1 for each path, queues the shiftable ones (a whole title in season and
     * episode order) and says, per path it refused, why. An answer with nothing queued is the route's 409.
     */
    suspend fun request(item: MediaItem, request: AvShiftRequest): AvShiftAnswer {
        if (request.undo) return requestUndo(item, request.paths)
        val flagged = avSync.statusFor(item).files.map { it.path }
        val wanted = if (request.all) flagged else request.paths.distinct()
        val entries = entries(item, wanted)
        val ordered = entries.sortedWith(compareBy({ e -> item.episodes.firstOrNull { it.path == e.path }?.seasonNumber ?: -1 }, { e -> item.episodes.firstOrNull { it.path == e.path }?.episodeNumber ?: 0 }, { it.path }))
        val queued = ArrayList<AvShiftQueuedDto>()
        val refused = ArrayList<AvShiftRefusedDto>()
        for (e in ordered) {
            val job = if (e.status.state == AvShiftState.AVAILABLE) e.basis?.let { avSync.shiftJobOf(it) } else null
            if (job == null) {
                // A whole-title request says nothing about files that are not flagged or are already on their way.
                val quiet = request.all && (e.status.state == AvShiftState.NONE || e.status.state == AvShiftState.QUEUED || e.status.state == AvShiftState.RUNNING)
                if (!quiet) refused += AvShiftRefusedDto(e.path, describe(e.status))
                continue
            }
            val label = "Shift audio ${AvSyncVerdict.signedMs(job.delayMs)} · ${e.path.substringAfterLast('/')}"
            val r = queue.enqueueAvShift(item.id, label, job)
            if (r.deduped) refused += AvShiftRefusedDto(e.path, "Already queued.") else queued += AvShiftQueuedDto(e.path, r.snapshot.id)
        }
        if (request.all && item.kind != MediaKind.TV_SHOW && queued.isEmpty() && refused.isEmpty()) refused += AvShiftRefusedDto(item.path, AvShiftText.NOTHING_TO_SHIFT)
        return AvShiftAnswer(queued, refused)
    }

    private fun describe(s: AvShiftStatus): String = when (s.state) {
        AvShiftState.NONE -> AvShiftText.NOTHING_TO_SHIFT
        AvShiftState.QUEUED, AvShiftState.RUNNING -> "Already on its way — ${s.step ?: s.state}."
        else -> s.sentence ?: AvShiftText.NOTHING_TO_SHIFT
    }
}
