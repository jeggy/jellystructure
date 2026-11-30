package dev.jellystructure.media

import dev.jellystructure.io.FileIo
import dev.jellystructure.jobs.WsBroadcaster
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-6396 (DEB-1664, FR-8.4) — History lists a run once, with its own outcome, and names a scope narrower than every library.
 * The index half drives a real [ActivityLog]; the sentence half is [ActivityViews.history], pure.
 */
@OptIn(ExperimentalForeignApi::class)
class ActivityRunIndexTest {
    private val now = 1_800_000_000L

    private fun log(name: String) = ActivityLog("/tmp/jellystructure-test-deb6396-$name-${getpid()}.json", WsBroadcaster(), CoroutineScope(Dispatchers.Default))

    private fun history(runs: List<RunSummary>) = ActivityViews.history(runs, emptyList(), currentJobId = null, running = false, nowSec = now).entries

    // ── one entry per run id ───────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `two starts under one id then two finishes are one entry that finished`() = runBlocking {
        val a = log("twice")
        a.startRun("realtime-ingest-x", "ingest", singleTitle = true)
        a.startRun("realtime-ingest-x", "ingest", singleTitle = true)
        a.finishRun("realtime-ingest-x", "finished")
        a.finishRun("realtime-ingest-x", "finished")
        val runs = a.runSummaries()
        assertEquals(1, runs.size)
        assertEquals("finished", runs[0].outcome)
        assertTrue(runs[0].finishedAt != null)
        val h = history(runs)
        assertEquals(1, h.size)
        assertTrue(h[0].line.startsWith("Finished in "), h[0].line)
        assertTrue("Interrupted" !in h[0].line)
    }

    @Test
    fun `two starts and one finish is one entry still running and never interrupted`() = runBlocking {
        val a = log("overlap")
        a.startRun("realtime-ingest-y", "ingest", singleTitle = true)
        a.startRun("realtime-ingest-y", "ingest", singleTitle = true)
        a.finishRun("realtime-ingest-y", "finished")
        val runs = a.runSummaries()
        assertEquals(1, runs.size)
        assertNull(runs[0].finishedAt, "the second start is still going")
        assertEquals("Running", history(runs)[0].line.substringBefore(" · "))
    }

    @Test
    fun `the outcome is how the last start ended`() = runBlocking {
        val a = log("last")
        a.startRun("r", "ingest")
        a.startRun("r", "ingest")
        a.finishRun("r", "finished")
        a.finishRun("r", "failed")
        assertEquals("failed", a.runSummaries().single().outcome)
    }

    @Test
    fun `a run id started again after it finished is one entry that is open again`() = runBlocking {
        val a = log("again")
        a.startRun("r", "ingest")
        a.finishRun("r", "finished")
        a.startRun("r", "ingest")
        val one = a.runSummaries().single()
        assertNull(one.finishedAt)
        assertTrue(one.open)
    }

    @Test
    fun `a run left open by a restart still reads Interrupted by a restart`() = runBlocking {
        val path = "/tmp/jellystructure-test-deb6396-restart-${getpid()}.json"
        FileIo.writeText(Path("$path.runs"), Json.encodeToString(ListSerializer(RunRecord.serializer()), listOf(RunRecord("scan-1", "manual", now - 600))))
        val a = ActivityLog(path, WsBroadcaster(), CoroutineScope(Dispatchers.Default))
        a.load()
        val runs = a.runSummaries()
        assertEquals(false, runs.single().open, "this server never started it")
        assertTrue(history(runs).single().line.startsWith("Interrupted by a restart"))
    }

    @Test
    fun `an index already written twice reads as one run and the closed one`() = runBlocking {
        val path = "/tmp/jellystructure-test-deb6396-legacy-${getpid()}.json"
        val written = listOf(
            RunRecord("realtime-ingest-z", "ingest", now - 900),
            RunRecord("scan-9", "manual", now - 800, now - 700, outcome = "finished"),
            RunRecord("realtime-ingest-z", "ingest", now - 899, now - 880, outcome = "finished"),
        )
        FileIo.writeText(Path("$path.runs"), Json.encodeToString(ListSerializer(RunRecord.serializer()), written))
        val a = ActivityLog(path, WsBroadcaster(), CoroutineScope(Dispatchers.Default))
        a.load()
        val runs = a.runSummaries()
        assertEquals(listOf("realtime-ingest-z", "scan-9"), runs.map { it.runId })
        assertEquals("finished", runs[0].outcome)
        assertTrue(history(runs).none { "Interrupted" in it.line })
    }

    // ── the scope on the line ──────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a library-scoped run's line names the library`() {
        val line = history(listOf(RunSummary("s", "manual", now - 200, now - 32, 3, 0, outcome = "finished", library = "Test Library"))).single().line
        assertEquals("Finished in 2 min 48 s · started by hand · only Test Library", line)
    }

    @Test
    fun `a single-title run's line says one title`() {
        val line = history(listOf(RunSummary("realtime-ingest-q", "ingest", now - 200, now - 190, 3, 0, outcome = "finished", singleTitle = true))).single().line
        assertEquals("Finished in 10 s · started by a new or changed title · one title", line)
    }

    @Test
    fun `a run over every library adds nothing`() {
        val line = history(listOf(RunSummary("s", "manual", now - 200, now - 32, 3, 0, outcome = "finished"))).single().line
        assertEquals("Finished in 2 min 48 s · started by hand", line)
    }

    @Test
    fun `the scope sits with the skipped parts and the problem count which stay as they are`() {
        val line = history(listOf(RunSummary("s", "manual", now - 200, now - 32, 3, 2, skipped = listOf("Intro & credits"), outcome = "finished", library = "Test Library"))).single().line
        assertEquals("Finished in 2 min 48 s · started by hand · only Test Library · 2 problems · skipped Intro & credits", line)
    }
}
