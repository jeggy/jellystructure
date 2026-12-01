package dev.jellystructure.media

import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ProcessingCarryOver
import dev.jellystructure.config.ProcessingConfig
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.jobs.JobEvent
import dev.jellystructure.jobs.MediaJobSnapshot
import dev.jellystructure.model.ActivityFeature
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-2197 (DEB-1664, FR-7, FR-8, FR-12) — what Activity shows: the per-feature summary and its two controls, the run card's line per feature,
 * History's entries, and the push that sends a feature's summary when it changes, at most once a second.
 */
class ProcessingActivityTest {
    private val now = 1_000_000L
    private fun cfg(p: ProcessingConfig = ProcessingConfig()) = ProcessingCarryOver.settle(AppConfig(processing = p))
    private fun idle() = RunInputs(now)
    private fun view(inp: ProcessingInputs = ProcessingInputs(now), a: ActivityInputs = ActivityInputs(now, run = idle()), c: AppConfig = cfg()) =
        ActivityViews.features(ProcessingViews.build(c, inp), a).associateBy { it.id }

    private fun job(label: String, type: String, files: Int = 1, done: Int = 0, pct: Double = 0.0) = MediaJobSnapshot(
        id = "j", type = type, mediaId = "m", label = label, state = "running", enqueuedBy = "pipeline", createdAt = now, fileCount = files, filesDone = done, pct = pct,
    )

    // ── the summary ────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the four features that queue work are marked and no other is`() {
        val v = view()
        assertEquals(setOf(ProcessingFeatures.SEGMENTS, ProcessingFeatures.HEALTH, ProcessingFeatures.SUBTITLES, ProcessingFeatures.DIRECT_PLAY), v.values.filter { it.queuesWork }.map { it.id }.toSet())
        assertEquals(9, v.size)
    }

    @Test
    fun `a waiting count is read from counts by job type and per feature and and File health does not count Intro and credits`() {
        val inp = ProcessingInputs(now, queuedByType = mapOf("verify_file" to 9_600, "check_av_sync" to 12, "segments_season" to 37, "check_subtitles" to 5))
        val v = view(inp)
        assertEquals(9_612, v[ProcessingFeatures.HEALTH]!!.waiting)
        assertEquals(37, v[ProcessingFeatures.SEGMENTS]!!.waiting)
        assertEquals(5, v[ProcessingFeatures.SUBTITLES]!!.waiting)
        assertEquals("9 612", v[ProcessingFeatures.HEALTH]!!.waitingText)
        assertEquals("—", v[ProcessingFeatures.METADATA]!!.waitingText, "a feature that queues nothing has no waiting count to show")
    }

    @Test
    fun `a running job says what is read and how far and and how many wait`() {
        val running = mapOf(ProcessingFeatures.SEGMENTS to job("Some Title S2", "segments_season", files = 10, done = 4, pct = 40.0))
        val on = cfg(ProcessingConfig().let { it.copy(segments = it.segments.copy(enabled = true)) })   // Intro & credits is off on a fresh install
        val f = view(ProcessingInputs(now, queuedByType = mapOf("segments_season" to 37)), ActivityInputs(now, runningByFeature = running, run = idle()), on)[ProcessingFeatures.SEGMENTS]!!
        assertEquals("running", f.state)
        assertEquals("running · Some Title S2 · 4 of 10 · 37 waiting", f.line)
        assertEquals(40, f.pct)
        assertEquals("Some Title S2", f.runningLabel)
    }

    @Test
    fun `a feature with work waiting while a TV plays is holding and names the device`() {
        val inp = ProcessingInputs(now, queuedByType = mapOf("verify_file" to 1_204))
        val a = ActivityInputs(now, playingDevices = listOf("Living room"), deferWhilePlaying = true, run = idle())
        val f = view(inp, a)[ProcessingFeatures.HEALTH]!!
        assertEquals("holding", f.state)
        assertEquals("Living room is playing", f.holdingText)
        assertEquals("Living room is playing · 1 204 waiting", f.line)
        assertEquals("idle", view(inp, a.let { ActivityInputs(now, playingDevices = it.playingDevices, deferWhilePlaying = false, run = idle()) })[ProcessingFeatures.HEALTH]!!.state, "the household switch is off: nothing is held")
    }

    @Test
    fun `Run now on a feature that is off is disabled with its reason and and Empty is disabled with its own when nothing waits`() {
        val c = cfg(ProcessingConfig().let { it.copy(suggestions = it.suggestions.copy(enabled = false)) })
        val v = view(c = c)
        val off = v[ProcessingFeatures.SUGGESTIONS]!!
        assertFalse(off.canRun)
        assertEquals("Off in Settings — nothing would run. Switch it on there and it runs by itself.", off.runReason)
        assertTrue(off.settingsLink)
        val health = v[ProcessingFeatures.HEALTH]!!
        assertFalse(health.canEmpty)
        assertEquals("Nothing is waiting for it.", health.emptyReason)
        assertNull(health.emptyTitle)
        assertNull(v[ProcessingFeatures.METADATA]!!.emptyReason, "a feature that queues nothing has no Empty to explain")
    }

    @Test
    fun `Empty carries one confirmation naming the feature and the count and what keeps going`() {
        val running = mapOf(ProcessingFeatures.HEALTH to job("a file", "verify_file"))
        val f = view(ProcessingInputs(now, queuedByType = mapOf("verify_file" to 9_600)), ActivityInputs(now, runningByFeature = running, run = idle()))[ProcessingFeatures.HEALTH]!!
        assertTrue(f.canEmpty)
        assertEquals("Empty the File health queue?", f.emptyTitle)
        assertEquals("9 600 waiting files are removed from the queue. They are not done, and they go back in the queue the next time they are due.", f.emptyBody)
        assertEquals("What is being read right now keeps going. This cannot be undone.", f.emptyKeep)
        val one = view(ProcessingInputs(now, queuedByType = mapOf("check_subtitles" to 1)))[ProcessingFeatures.SUBTITLES]!!
        assertTrue(one.emptyBody!!.startsWith("1 waiting job is removed"))
        assertEquals("This cannot be undone.", one.emptyKeep)
    }

    @Test
    fun `while a scan runs a Run now that would start a second scan says so and and Make files play directly does not`() {
        val v = view(ProcessingInputs(now, directPlay = listOf("Stereo for everything" to true)), ActivityInputs(now, scanBusy = true, run = idle()))
        assertFalse(v[ProcessingFeatures.METADATA]!!.canRun)
        assertEquals("A scan is running. Wait for it, or cancel it on Now.", v[ProcessingFeatures.METADATA]!!.runReason)
        assertTrue(v[ProcessingFeatures.DIRECT_PLAY]!!.canRun, "it queues a repair, it starts no scan")
    }

    // ── the run card ───────────────────────────────────────────────────────────────────────────────────────────────

    private fun step(summary: String?, running: Boolean = false) = RunProgress.StepState(running, summary)

    @Test
    fun `the run card has a line per feature that ran and saying what it did or what it queued`() {
        val r = RunInputs(
            now, status = "RUNNING", jobId = "scan-1", startedAt = now - 720, trigger = "manual", plan = listOf("scan_files", "pull_tmdb", "detect_segments", "check_subtitles"),
            steps = mapOf("scan_files" to step("3 new, 41 changed"), "pull_tmdb" to step("44 items"), "detect_segments" to step("queued 37"), "check_subtitles" to step("5 queued")),
            queued = mapOf(ProcessingFeatures.SEGMENTS to "Queued 37 episodes", ProcessingFeatures.SUBTITLES to "Queued 5 titles"),
        )
        val features = view(ProcessingInputs(now, queuedByType = mapOf("segments_season" to 37)), ActivityInputs(now, run = r)).values.toList()
        val run = ActivityViews.run(r, features)
        assertEquals("running", run.state)
        assertEquals("Scan · started 12 min ago", run.title)
        assertTrue(run.canCancel)
        assertEquals(listOf("find", "metadata", "segments", "subtitles"), run.lines.map { it.featureId })
        assertEquals("3 new, 41 changed", run.lines[0].text)
        assertEquals("done", run.lines[0].state)
        val intro = run.lines.first { it.featureId == ProcessingFeatures.SEGMENTS }
        assertEquals("queued", intro.state)
        assertEquals("Queued 37 episodes", intro.text)
        assertEquals("being read in the background", intro.chip)
        assertNull(run.lines.first { it.featureId == ProcessingFeatures.SUBTITLES }.chip, "nothing of Subtitles waits, so there is nothing being read")
        assertTrue(run.sub.contains("the run did not wait for that"))
    }

    @Test
    fun `a run that is waiting for a TV holds on the feature it reached and offers Run anyway`() {
        val r = RunInputs(
            now, status = "RUNNING", jobId = "scan-1", startedAt = now - 60, trigger = "scheduled", plan = listOf("scan_files", "verify_files"), activeStep = "verify_files",
            steps = mapOf("scan_files" to step("nothing new")), deferred = true, deferredDevices = listOf("Living room"),
        )
        val run = ActivityViews.run(r, emptyList())
        assertEquals("holding", run.state)
        assertTrue(run.canRunAnyway && run.canCancel)
        val health = run.lines.first { it.featureId == ProcessingFeatures.HEALTH }
        assertEquals("holding", health.state)
        assertEquals("Living room is playing", health.text)
        assertEquals("Holding", health.chip)
    }

    @Test
    fun `a cancelled run says how far it got and offers Continue scan and or the server's reason it cannot`() {
        val base = RunInputs(now, status = "CANCELLED", jobId = "scan-1", startedAt = now - 600, endedAt = now - 120, processed = 41, plan = listOf("scan_files"))
        val can = ActivityViews.run(base, emptyList())
        assertEquals("cancelled", can.state)
        assertEquals("Scan cancelled 2 min ago", can.title)
        assertTrue(can.sub.startsWith("41 titles were looked at."))
        val resumable = ActivityViews.run(RunInputs(now, status = "CANCELLED", jobId = "scan-1", endedAt = now - 120, canResume = true), emptyList())
        assertTrue(resumable.canResume)
        assertNull(resumable.resumeReason)
        val refused = ActivityViews.run(RunInputs(now, status = "CANCELLED", jobId = "scan-1", endedAt = now - 120, resumeReason = "The server restarted."), emptyList())
        assertFalse(refused.canResume)
        assertEquals("The server restarted.", refused.resumeReason)
    }

    @Test
    fun `no run at all is an empty card`() {
        assertEquals("none", ActivityViews.run(RunInputs(now), emptyList()).state)
        assertEquals("none", ActivityViews.run(RunInputs(now, status = "IDLE", jobId = "scan-1"), emptyList()).state)
    }

    @Test
    fun `the run card reads the steps off the events the engine already broadcasts`() {
        val p = RunProgress()
        p.observe(JobEvent.StepStarted("scan-1", "pull_tmdb", 10))
        assertTrue(p.stepsOf("scan-1")["pull_tmdb"]!!.running)
        p.observe(JobEvent.StepFinished("scan-1", "pull_tmdb", "44 items"))
        assertEquals("44 items", p.stepsOf("scan-1")["pull_tmdb"]!!.summary)
        assertTrue(p.stepsOf("an-ingest").isEmpty(), "another job's steps are not this run's")
    }

    // ── History ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `History lists a run with its trigger and skipped parts and outcome and and an Empty as one entry`() {
        val runs = listOf(
            RunSummary("scan-3", "manual", now - 720, null, 10, 0),
            RunSummary("scan-2", "scheduled", now - 4_320, now - 4_320 + 271, 40, 0, skipped = listOf("Intro & credits"), outcome = "finished"),
            RunSummary("scan-1", "manual", now - 9_000, now - 8_990, 5, 2, outcome = "cancelled"),
        )
        val emptied = listOf(MediaJobSnapshot("e", "queue_emptied", "", "Emptied File health · 9600 waiting removed", "done", "root", now - 100, finishedAt = now - 100, speed = "kept the running job — a file"))
        val h = ActivityViews.history(runs, emptied, currentJobId = "scan-3", running = true, nowSec = now).entries
        assertEquals(listOf("emptied", "run", "run", "run"), h.map { it.kind })
        assertEquals("busy", h[1].state)
        assertEquals("Running · started by hand", h[1].line)
        assertEquals("ok", h[2].state)
        assertEquals("Finished in 4 min 31 s · started on its schedule · skipped Intro & credits", h[2].line)
        assertEquals(listOf("Intro & credits"), h[2].skipped)
        assertEquals("bad", h[3].state, "a run that logged errors is not shown as clean")
        assertEquals("Cancelled after 10 s · started by hand · 2 problems", h[3].line)
        assertEquals("Emptied File health · 9600 waiting removed · Kept the running job — a file", h[0].line)
    }

    @Test
    fun `History titles a subtitle fix press and says what it did and who started it`() {
        val runs = listOf(
            RunSummary("subtitle-fix:episode:3", "admin", now - 30, null, 4, 0, scope = "subtitle-fix", open = true),
            RunSummary("subtitle-fix:episode:2", "admin", now - 720, now - 700, 9, 0, scope = "subtitle-fix", outcome = "finished"),
            RunSummary("subtitle-fix:shift:1", "admin", now - 9_000, null, 1, 0, scope = "subtitle-fix"),
        )
        val facts = mapOf(
            "subtitle-fix:episode:3" to SubtitleFixFacts("Move them in Bazarr", 9, 2, 1),
            "subtitle-fix:episode:2" to SubtitleFixFacts("Move them in Bazarr", 9, 6, 3),
            "subtitle-fix:shift:1" to SubtitleFixFacts("Sync them in Bazarr", 1, 0, 0),
        )
        val h = ActivityViews.history(runs, emptyList(), currentJobId = null, running = false, nowSec = now, fixes = facts).entries
        assertEquals("Subtitle fix · just now", h[0].title)
        assertEquals("busy", h[0].state)
        assertEquals("Running · Move them in Bazarr · 9 subtitles · 2 done · 1 not done · started from the admin", h[0].line)
        assertEquals("Subtitle fix · 12 min ago", h[1].title)
        assertEquals("ok", h[1].state)
        assertEquals("Move them in Bazarr · 9 subtitles · 6 done · 3 not done · started from the admin", h[1].line)
        assertEquals("subtitle-fix:episode:2", h[1].runId, "Open log needs the run id")
        assertEquals("bad", h[2].state, "a press cut off by a restart reads as one")
        assertEquals("Interrupted by a restart · Sync them in Bazarr · 1 subtitle · 0 done · 0 not done · started from the admin", h[2].line)
    }

    @Test
    fun `Now carries a card per subtitle group being fixed and none when nothing is`() {
        val runs = listOf(
            dev.jellystructure.bazarr.BazarrSteering.FitRun("episode", 9, done = 2, notDone = 1),
            dev.jellystructure.bazarr.BazarrSteering.FitRun("slight", 3, done = 3, finished = true),
            dev.jellystructure.bazarr.BazarrSteering.FitRun("shift", 5),
        )
        val cards = ActivityViews.subtitleFixes(runs)
        assertEquals(listOf("shift", "episode"), cards.map { it.group }, "in the Subtitles page's order, and a finished run is not a card")
        assertEquals("Move them in Bazarr", cards[1].action)
        assertEquals(listOf(9, 2, 1), listOf(cards[1].total, cards[1].done, cards[1].notDone))
        assertTrue(ActivityViews.subtitleFixes(emptyList()).isEmpty())
    }

    @Test
    fun `a run's log files each line under a product name and never a step id`() {
        val entries = listOf(
            ActivityEntry(1, now, "INFO", "scan", "3 new, 41 changed", runId = "r", step = "scan_files"),
            ActivityEntry(2, now, "INFO", "scan", "44 titles written", runId = "r", step = "write_nfo"),
            ActivityEntry(3, now, "WARN", "system", "something general", runId = "r"),
        )
        val log = ActivityViews.runLog("r", RunSummary("r", "manual", now - 720, null, 3, 0), entries, now)
        assertEquals("Log · the run 12 min ago", log.title)
        assertEquals(listOf("Find new & changed", "Metadata & artwork", null), log.lines.map { it.who })
        assertEquals("warn", log.lines.last().level)
    }

    // ── FR-12.2: pushed on change, at most once a second per feature ───────────────────────────────────────────────

    @Test
    fun `the throttle sends a changed value and holds a second change inside the gap and and sends the newest value after it`() {
        val t = SummaryThrottle(1_000)
        assertTrue(t.admit("health", "a", 0))
        assertFalse(t.admit("health", "a", 500), "unchanged is never sent")
        assertFalse(t.admit("health", "b", 500), "changed, but the last push was 500 ms ago")
        assertFalse(t.admit("health", "c", 999))
        assertTrue(t.admit("health", "c", 1_000), "the gap has passed: the newest value goes, the ones in between are coalesced")
        assertFalse(t.admit("health", "c", 5_000))
    }

    @Test
    fun `each feature has its own gap`() {
        val t = SummaryThrottle(1_000)
        assertTrue(t.admit("health", "a", 0))
        assertTrue(t.admit("subtitles", "x", 10), "another feature is not held by health's push")
        assertFalse(t.admit("health", "b", 10))
    }

    private fun feature(id: String, waiting: Int) = ActivityFeature(id = id, name = id, queuesWork = true, waiting = waiting, waitingText = "$waiting")

    @Test
    fun `the publisher pushes one summary per feature when it changes and at most once a second and nothing while unchanged or unheard`() = runBlocking {
        val pushed = mutableListOf<Pair<Long, JobEvent>>()
        var clock = 0L
        var heard = true
        var waiting = 5
        var builds = 0
        val publisher = ActivityPublisher(
            listening = { heard },
            build = { builds++; dev.jellystructure.model.ActivityView(features = listOf(feature("health", waiting), feature("subtitles", 1))) },
            push = { pushed += clock to it },
            clockMs = { clock },
        )
        publisher.tick()                                   // first look: both features and the run card go out
        assertEquals(3, pushed.size)
        clock = 500; waiting = 6; publisher.tick()         // changed 500 ms after its push: held
        clock = 700; waiting = 7; publisher.tick()         // changed again: still held
        assertEquals(3, pushed.size)
        clock = 1_000; publisher.tick()                    // the gap has passed: one push, the newest value
        val health = pushed.drop(3).map { it.second }.filterIsInstance<JobEvent.ProcessingFeatureChanged>()
        assertEquals(listOf(7), health.map { it.feature.waiting })
        assertEquals(1_000L, pushed.last().first)
        clock = 3_000; publisher.tick()                    // unchanged: nothing
        assertEquals(4, pushed.size)
        heard = false; waiting = 99; val before = builds
        clock = 9_000; publisher.tick()                    // nobody connected: the summary is not even built
        assertEquals(before, builds)
        assertEquals(4, pushed.size)
        Unit
    }
}
