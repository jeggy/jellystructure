package dev.jellystructure.media

import dev.jellystructure.io.FileIo
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.jobs.WsBroadcaster
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private const val MAX_ENTRIES = 10_000
private const val MAX_RUNS = 200
// Bug fix: log() used to fire an unthrottled scope.launch { persistSnapshot() } on every single call —
// a full JSON-encode + file-write + rename of up to MAX_ENTRIES entries. Dozens of concurrent scan
// workers each logging ("Scanning series: X", per-episode fingerprint progress, etc.) turned this into
// potentially hundreds of full log-file rewrites per second, saturating disk/CPU and making the whole
// site (not just the Activity page) sluggish for the entire scan's duration. Debounce to at most one
// persist per this interval, however many log() calls arrive in between — this is a crash-recovery
// snapshot only, live reads (list()/runSummaries()) always serve straight from the in-memory deque, so
// batching writes has no correctness cost, only a bounded (and acceptable) window of log history that
// could be lost on an actual crash.
private const val PERSIST_DEBOUNCE_MS = 1_000L

@Serializable
data class ActivityEntry(
    val id: Int,
    val ts: Long,
    val level: String,
    val category: String,
    val message: String,
    val mediaId: String? = null,
    val runId: String? = null,   // 93g: the scan/pipeline run this line belongs to
    val step: String? = null,    // 93g: the pipeline step (scan_files/pull_tmdb/…) when applicable
)

@Serializable
data class ActivityLogPage(val entries: List<ActivityEntry>, val total: Int)

/** 93g: one scan/pipeline run, for the Activity run picker.
 *  Phase 135 (FR-135-4) — three orthogonal descriptors, replacing the old conflated
 *  `"scan"|"manual"|"scheduled"` vocabulary: [trigger] = manual/scheduled/startup, [scope] =
 *  library (plain file-discovery scan) / pipeline (the full automation), [type] = normal/full
 *  (pipeline-only — the `?full=true` freshness-ignoring run), null for a library-scope run. */
@Serializable
data class RunRecord(
    val runId: String, val trigger: String, val startedAt: Long, val finishedAt: Long? = null,
    val scope: String = "library", val type: String? = null,
    /** DEB-2197 (FR-8.4) — the parts the run skipped, by product name; added, defaulted. */
    val skipped: List<String> = emptyList(),
    /** DEB-2197 (FR-8.4) — `finished` | `cancelled` | `failed`; null while it runs, or for a run recorded before this field existed. */
    val outcome: String? = null,
    /** DEB-6396 (FR-8.4) — the name of the one library a scoped scan covered; null for a run over every library. Added, defaulted. */
    val library: String? = null,
    /** DEB-6396 (FR-8.4) — a realtime ingest of one title (a webhook, the sweep or the retry); added, defaulted. */
    val singleTitle: Boolean = false,
)

/** 93g: a run plus the event/error counts derived from the (retained) activity entries. */
@Serializable
data class RunSummary(
    val runId: String, val trigger: String, val startedAt: Long, val finishedAt: Long? = null,
    val events: Int = 0, val errors: Int = 0,
    val scope: String = "library", val type: String? = null,
    val skipped: List<String> = emptyList(), val outcome: String? = null,
    val library: String? = null, val singleTitle: Boolean = false,
    /** DEB-6396 (FR-8.4) — started since this server did and not finished: running now, as opposed to left open by a restart. In memory only. */
    val open: Boolean = false,
)

class ActivityLog(
    private val filePath: String,
    private val broadcaster: WsBroadcaster,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val entries = ArrayDeque<ActivityEntry>()
    private val runs = ArrayDeque<RunRecord>()       // 93g: recent runs (oldest → newest)
    private var nextId = 0
    private val json = Json { ignoreUnknownKeys = true }
    private val runsFile get() = "$filePath.runs"
    private var persistScheduled = false   // guarded by mutex — see schedulePersistSnapshot()
    private val openStarts = HashMap<String, Int>()   // DEB-6396: starts of a run id not yet finished, since this server started; guarded by mutex

    fun load() {
        val path = Path(filePath)
        if (SystemFileSystem.exists(path)) runCatching {
            val content = FileIo.readText(path)
            val loaded = json.decodeFromString(ListSerializer(ActivityEntry.serializer()), content)
            entries.addAll(loaded)
            nextId = (loaded.maxOfOrNull { it.id } ?: 0) + 1
        }
        val rp = Path(runsFile)
        if (SystemFileSystem.exists(rp)) runCatching {
            val content = FileIo.readText(rp)
            runs.addAll(onePerId(json.decodeFromString(ListSerializer(RunRecord.serializer()), content)))
        }
    }

    suspend fun log(level: String, category: String, message: String, mediaId: String? = null, runId: String? = null, step: String? = null) {
        val entry = mutex.withLock {
            val e = ActivityEntry(id = ++nextId, ts = epochSeconds(), level = level, category = category, message = message, mediaId = mediaId, runId = runId, step = step)
            entries.addLast(e)
            if (entries.size > MAX_ENTRIES) entries.removeFirst()
            e
        }
        schedulePersistSnapshot()
        broadcaster.broadcast(JobEvent.LogLine(entry.level, entry.category, entry.message, entry.mediaId, entry.runId, entry.step))
    }

    /** DEB-7042 — [log] for a caller that cannot suspend: the entry is made on this log's own scope. */
    fun logDetached(level: String, category: String, message: String) {
        scope.launch { log(level, category, message) }
    }

    // 93g — runs index for the Activity run picker. Phase 135: scope/type descriptors (FR-135-4).
    // DEB-6396 (FR-8.4) — a run id is one entry however many times it is started: a realtime ingest's id is its title's, so two events for one
    // title overlap under one id. A second start reopens the entry; it closes when the last start has ended, with how that last one ended.
    suspend fun startRun(
        runId: String, trigger: String, runScope: String = "library", runType: String? = null, skipped: List<String> = emptyList(),
        library: String? = null, singleTitle: Boolean = false,
    ) {
        mutex.withLock {
            runs.removeAll { it.runId == runId }
            runs.addLast(RunRecord(runId, trigger, epochSeconds(), scope = runScope, type = runType, skipped = skipped, library = library, singleTitle = singleTitle))
            if (runs.size > MAX_RUNS) runs.removeFirst()
            openStarts[runId] = (openStarts[runId] ?: 0) + 1
        }
        scope.launch { persistRuns() }
    }

    suspend fun finishRun(runId: String, outcome: String? = null) {
        mutex.withLock {
            val left = (openStarts[runId] ?: 1) - 1
            if (left > 0) openStarts[runId] = left
            else {
                openStarts.remove(runId)
                val i = runs.indexOfLast { it.runId == runId }
                if (i >= 0) runs[i] = runs[i].copy(finishedAt = epochSeconds(), outcome = outcome)
            }
        }
        scope.launch { persistRuns() }
    }

    /** DEB-6396 — a runs index written before one entry per id: the last record of an id is the one that was closed, so it stands for the run. */
    private fun onePerId(records: List<RunRecord>): List<RunRecord> {
        val lastAt = HashMap<String, Int>()
        records.forEachIndexed { i, r -> lastAt[r.runId] = i }
        return records.filterIndexed { i, r -> lastAt[r.runId] == i }
    }

    /** Recent runs (newest first) with event/error counts derived from the retained entries. */
    suspend fun runSummaries(): List<RunSummary> = mutex.withLock {
        val byRun = entries.groupBy { it.runId }
        runs.reversed().map { r ->
            val es = byRun[r.runId].orEmpty()
            RunSummary(r.runId, r.trigger, r.startedAt, r.finishedAt, es.size, es.count { it.level == "ERROR" }, r.scope, r.type, r.skipped, r.outcome, r.library, r.singleTitle, openStarts.containsKey(r.runId))
        }
    }

    // Phase 135 (FR-135-3 item 7) — filter by pipeline step, in addition to category/level/run.
    suspend fun list(page: Int, pageSize: Int, category: String?, level: String?, run: String? = null, step: String? = null): ActivityLogPage {
        val filtered = mutex.withLock {
            entries.filter { e ->
                (category == null || e.category == category) &&
                (level == null || e.level == level) &&
                (run == null || e.runId == run) &&
                (step == null || e.step == step)
            }
        }
        val total = filtered.size
        val paged = filtered.drop((page - 1) * pageSize).take(pageSize)
        return ActivityLogPage(paged, total)
    }

    suspend fun clear() {
        mutex.withLock { entries.clear(); runs.clear(); openStarts.clear() }
        persistSnapshot(); persistRuns()
    }

    // Leading-edge debounce: only one persist is ever scheduled at a time. A log() that arrives while
    // one is already pending just no-ops here — it'll be captured by that same pending write (or, if it
    // arrives after the pending write already started its delay, by the very next one, since the flag
    // resets before the actual write runs).
    private suspend fun schedulePersistSnapshot() {
        val shouldSchedule = mutex.withLock {
            if (persistScheduled) false else { persistScheduled = true; true }
        }
        if (shouldSchedule) {
            scope.launch {
                delay(PERSIST_DEBOUNCE_MS)
                mutex.withLock { persistScheduled = false }
                persistSnapshot()
            }
        }
    }

    private suspend fun persistSnapshot() {
        val snapshot = mutex.withLock { entries.toList() }
        val tmp = "$filePath.tmp"
        runCatching {
            val content = json.encodeToString(ListSerializer(ActivityEntry.serializer()), snapshot)
            FileIo.writeText(Path(tmp), content)   // Phase 134: use{}-scoped
            @OptIn(ExperimentalForeignApi::class)
            platform.posix.rename(tmp, filePath)
        }
    }

    private suspend fun persistRuns() {
        val snapshot = mutex.withLock { runs.toList() }
        val tmp = "$runsFile.tmp"
        runCatching {
            val content = json.encodeToString(ListSerializer(RunRecord.serializer()), snapshot)
            FileIo.writeText(Path(tmp), content)   // Phase 134: use{}-scoped
            @OptIn(ExperimentalForeignApi::class)
            platform.posix.rename(tmp, runsFile)
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun epochSeconds(): Long = platform.posix.time(null)
