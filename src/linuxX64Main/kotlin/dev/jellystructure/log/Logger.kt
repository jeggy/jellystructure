package dev.jellystructure.log

import dev.jellystructure.media.ActivityLog
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.datetime.Clock

/** Carries the scan worker's ID on the coroutine context so logs can be attributed to a worker. */
class WorkerId(val id: Int) : AbstractCoroutineContextElement(WorkerId) {
    companion object Key : CoroutineContext.Key<WorkerId>
}

/** 93g: carries the current run's id (and optional pipeline step) on the coroutine context so every
 *  log line emitted during a scan/pipeline run is tagged — and therefore filterable in Activity by run. */
class RunContext(val runId: String, val step: String? = null) : AbstractCoroutineContextElement(RunContext) {
    companion object Key : CoroutineContext.Key<RunContext>
}

/**
 * Single logging entry point for the entire backend.
 *
 * Outputs to stdout, the backend's own log file (DEB-7042, [logFile]), the in-process activity store, and
 * (via the store) the WS `log_line` event. Wire up [activityLog] and [logFile] once at startup via Main.kt;
 * until then only stdout is active.
 *
 * The suspend methods are for suspend callers. A caller that sits in a non-suspend context uses the `...Now` twins
 * — never `println`, which carries no level and reaches neither the file nor the ring (DEB-7042, FR-5). The
 * only prints left are the ones in `main()` that run before the file opens.
 *
 * Pass [category] at call sites where the event belongs to a specific domain:
 * "scan", "nfo", "artwork", "track". Defaults to "system".
 *
 * [inActivity] false keeps a line out of the Activity ring and its WS push; stdout and the file still get it
 * (DEB-7042, FR-6: a summary that says nothing happened).
 */
object Logger {
    var activityLog: ActivityLog? = null
    var logFile: LogFile? = null

    suspend fun info(msg: String, category: String = "system", mediaId: String? = null, inActivity: Boolean = true) =
        log("INFO", category, msg, mediaId, inActivity = inActivity)
    suspend fun warn(msg: String, category: String = "system", mediaId: String? = null) =
        log("WARN", category, msg, mediaId)
    suspend fun error(msg: String, category: String = "system", mediaId: String? = null) =
        log("ERROR", category, msg, mediaId)

    fun infoNow(msg: String, category: String = "system", inActivity: Boolean = true) = logNow("INFO", category, msg, inActivity)
    fun warnNow(msg: String, category: String = "system", inActivity: Boolean = true) = logNow("WARN", category, msg, inActivity)
    fun errorNow(msg: String, category: String = "system", inActivity: Boolean = true) = logNow("ERROR", category, msg, inActivity)

    /** 93g: open a run in the runs index (for the Activity run picker).
     *  Phase 135 (FR-135-4): [trigger] = manual/scheduled/startup, [scope] = library/pipeline,
     *  [type] = normal/full (pipeline-only). */
    suspend fun startRun(runId: String, trigger: String, scope: String = "library", type: String? = null, skipped: List<String> = emptyList(), library: String? = null, singleTitle: Boolean = false) =
        activityLog?.startRun(runId, trigger, scope, type, skipped, library, singleTitle)
    /** 93g: mark a run finished in the runs index. DEB-2197: [outcome] is `finished` | `cancelled` | `failed`, for History. */
    suspend fun finishRun(runId: String, outcome: String? = null) = activityLog?.finishRun(runId, outcome)

    /** One line at [level] ("INFO" / "WARN" / "ERROR"). [runId] names the run it belongs to when the caller is not inside a [RunContext] (auto-fetch's). */
    suspend fun log(level: String, category: String, msg: String, mediaId: String? = null, runId: String? = null, inActivity: Boolean = true) {
        val ctx = currentCoroutineContext()
        val workerId = ctx[WorkerId]?.id
        val run = ctx[RunContext]
        val prefix = if (workerId != null) "[W#$workerId] " else ""
        write(level, category, "$prefix$msg")
        if (inActivity) activityLog?.log(level, category, "$prefix$msg", mediaId, runId ?: run?.runId, run?.step)
    }

    /** The non-suspend twin of [log]: stdout and the file at once, the Activity ring from a background coroutine. */
    private fun logNow(level: String, category: String, msg: String, inActivity: Boolean) {
        write(level, category, msg)
        if (inActivity) activityLog?.logDetached(level, category, msg)
    }

    /** stdout (`[LEVEL] message`, as ever) and the log file (FR-1). Never throws, never waits on the disk. */
    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    private fun write(level: String, category: String, text: String) {
        // One fputs of the whole line, so threads never interleave two messages on one line.
        platform.posix.fputs("[$level] $text\n", platform.posix.stdout)
        platform.posix.fflush(platform.posix.stdout)
        logFile?.append(LogFile.line(Clock.System.now().epochSeconds, level, category, text))
    }
}
