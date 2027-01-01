package dev.jellystructure.media

import dev.jellystructure.config.FileCheckSteps
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.jobs.MediaJobSnapshot
import dev.jellystructure.model.ActivityFeature
import dev.jellystructure.model.ActivityRun
import dev.jellystructure.model.ActivityRunLine
import dev.jellystructure.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11744 (DEB-11476, FR-12.1) — the sentences, caps and groups a feature's page is built from: pure, so they are asserted, not eyeballed. */
class FeatureDetailViewsTest {
    private fun ref(id: String, type: String, media: String, label: String) = MediaJobQueue.QueuedRef(id, type, media, label)
    private fun job(label: String, type: String = "segments_season", files: Int = 10, done: Int = 3, pct: Double = 30.0, speed: String? = null, eta: Long? = null, id: String = "j") = MediaJobSnapshot(
        id = id, type = type, mediaId = "m", label = label, state = "running", enqueuedBy = "pipeline", createdAt = 0, fileCount = files, filesDone = done, pct = pct, speed = speed, etaSeconds = eta,
    )
    private val feature = { id: String -> ProcessingFeatures.feature(id)!! }

    // ── waiting ────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `waiting jobs are grouped by series and season and films together and in the order the queue reaches them`() {
        val kinds = mapOf("s1" to (MediaKind.TV_SHOW to "Show One"), "s2" to (MediaKind.TV_SHOW to "Show Two"), "f1" to (MediaKind.MOVIE to "Film A"), "f2" to (MediaKind.MOVIE to "Film B"))
        val refs = listOf(
            ref("1", "verify_file", "s1", "Verify · Show One · S01E01"), ref("2", "verify_file", "f1", "Verify · Film A"),
            ref("3", "verify_file", "s1", "Verify · Show One · S01E02"), ref("4", "verify_file", "s1", "Verify · Show One · S02E01"),
            ref("5", "verify_file", "s2", "Verify · Show Two"), ref("6", "verify_file", "f2", "Verify · Film B"),
        )
        val w = FeatureDetailViews.waiting(ProcessingFeatures.HEALTH, refs, kinds, total = 6, canCancel = true)
        assertEquals(listOf("Show One · Season 1", "Films", "Show One · Season 2", "Show Two · all seasons"), w.groups.map { it.label })
        assertEquals(listOf(2, 2, 1, 1), w.groups.map { it.count })
        assertEquals(listOf("2 files", "2 files", "1 file", "1 file"), w.groups.map { it.countText })
        assertEquals("s1:s1", w.groups[0].key)
        assertEquals("6 waiting", w.totalText)
        assertNull(w.moreText)
        assertTrue(w.canCancel)
    }

    @Test
    fun `Make files play directly groups by title and more than twenty groups say and N more`() {
        val kinds = (1..23).associate { "t$it" to (MediaKind.MOVIE to "Title $it") }
        val refs = (1..23).map { ref("$it", "file_fix", "t$it", "Make file play directly · x") }
        val w = FeatureDetailViews.waiting(ProcessingFeatures.DIRECT_PLAY, refs, kinds, total = 23, canCancel = true)
        assertEquals(20, w.groups.size)
        assertEquals("and 3 more", w.moreText)
        assertEquals("Title 1", w.groups[0].label)
        assertEquals("t1", w.groups[0].key)
    }

    @Test
    fun `a group's key is the same for every job in it and so Cancel finds exactly them`() {
        val a = ref("1", "segments_season", "s1", "Show One S02")
        val b = ref("2", "segments_season", "s1", "Show One S02")
        val c = ref("3", "segments_season", "s1", "Show One S03")
        val kinds = mapOf("s1" to (MediaKind.TV_SHOW to "Show One"))
        val k = { r: MediaJobQueue.QueuedRef -> FeatureDetailViews.groupOf(ProcessingFeatures.SEGMENTS, r, kinds).first }
        assertEquals(k(a), k(b))
        assertTrue(k(a) != k(c))
    }

    // ── now ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `Intro and credits' now reads the episode from its fingerprint detail and shows time left and pace only when measured`() {
        val measured = FeatureDetailViews.now(feature(ProcessingFeatures.SEGMENTS), listOf(job("Show One S02", speed = "fingerprinting Show One S02E04 (4/10)", eta = 840)), { 120 }, null, emptyList())!!
        assertEquals("Show One S02", measured.item)
        assertEquals("episode 4 of 10", measured.countText)
        assertEquals("about 14 min left", measured.etaText)
        assertEquals(840L, measured.etaSeconds)
        assertEquals("about 2 min an episode", measured.speedText)
        val bare = FeatureDetailViews.now(feature(ProcessingFeatures.SEGMENTS), listOf(job("Show One S02", speed = null, eta = null)), { null }, null, emptyList())!!
        assertNull(bare.etaText, "the page never estimates")
        assertNull(bare.speedText)
        assertEquals("episode 4 of 10", bare.countText, "with no detail the count is the job's own files done, plus the one being read")
    }

    @Test
    fun `time left is summed over the feature's running jobs`() {
        val now = FeatureDetailViews.now(feature(ProcessingFeatures.HEALTH), listOf(job("a", "verify_file", eta = 60, id = "a"), job("b", "check_track_lengths", eta = 120, id = "b"), job("c", "check_subtitles", eta = null, id = "c")), { null }, null, emptyList())!!
        assertEquals(180L, now.etaSeconds)
        assertEquals(listOf("b", "c"), now.inFlight)
    }

    @Test
    fun `a pooled part's now lists at most four items in flight and then and N more`() {
        val st = RunProgress.StepState(true, null, 211, 640, "Album X")
        val n = FeatureDetailViews.now(feature(ProcessingFeatures.MUSIC), emptyList(), { null }, st, listOf("a", "b", "c", "d", "e", "f"))!!
        assertEquals("album 212 of 640", n.countText)
        assertEquals(32, n.pct)
        assertEquals(listOf("a", "b", "c", "d"), n.inFlight)
        assertEquals("and 2 more", n.moreText)
        assertNull(FeatureDetailViews.now(feature(ProcessingFeatures.MUSIC), emptyList(), { null }, RunProgress.StepState(false, "done"), emptyList()))
    }

    @Test
    fun `time left reads in minutes and hours`() {
        assertEquals("less than a minute left", FeatureDetailViews.etaText(40))
        assertEquals("about 14 min left", FeatureDetailViews.etaText(840))
        assertEquals("about 3 h left", FeatureDetailViews.etaText(3 * 3600))
        assertNull(FeatureDetailViews.etaText(null))
    }

    // ── failed ─────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `twenty one failed jobs are twenty and and 1 more`() {
        val jobs = (1..20).map { job("Verify · T$it", "verify_file", id = "j$it").copy(state = "failed", error = "the file ended early") }
        val f = FeatureDetailViews.failedJobs(jobs, total = 21)
        assertEquals(20, f.items.size)
        assertEquals("and 1 more", f.moreText)
        assertEquals(21, f.total)
        assertEquals("the file ended early.", f.items[0].error)
        assertEquals("j1", f.items[0].jobId)
        assertTrue(f.items[0].canRetry)
    }

    @Test
    fun `a failed job whose title has left the library shows Retry disabled with its reason`() {
        val gone = job("Verify · Gone", "verify_file", id = "g1").copy(state = "failed", error = "Media item no longer exists")
        val other = job("Verify · T", "verify_file", id = "g2").copy(state = "failed", error = "the file ended early")
        val f = FeatureDetailViews.failedJobs(listOf(gone, other), total = 2)
        assertEquals(false, f.items[0].canRetry)
        assertEquals("This title is no longer in the library.", f.items[0].retryReason)
        assertEquals("Media item no longer exists.", f.items[0].error)
        assertTrue(f.items[1].canRetry)
        assertEquals(null, f.items[1].retryReason)
    }

    @Test
    fun `a failure that is no job comes from the run's log and newest first and and is retryable only when the line names the title`() {
        val lines = listOf(
            ActivityEntry(1, 100, "WARN", "pipeline", "pull_tmdb failed for 'Show One': TMDB did not answer", mediaId = "s1", runId = "r", step = "pull_tmdb"),
            ActivityEntry(2, 101, "INFO", "pipeline", "fine", runId = "r", step = "pull_tmdb"),
            ActivityEntry(3, 102, "WARN", "pipeline", "[W#2] fetch_artwork failed for 'Show Two': no poster", runId = "r", step = "fetch_artwork"),
        )
        val f = FeatureDetailViews.failedLines(ProcessingFeatures.METADATA, lines)
        assertEquals(listOf("Show Two", "Show One"), f.items.map { it.item })
        assertEquals("no poster.", f.items[0].error)
        assertFalse(f.items[0].canRetry)
        assertEquals("This line does not say which title it was.", f.items[0].retryReason)
        assertTrue(f.items[1].canRetry)
        assertEquals("s1", f.items[1].itemId)
        val music = FeatureDetailViews.failedLines(ProcessingFeatures.MUSIC, lines.take(1))
        assertFalse(music.items[0].canRetry)
        assertEquals("This runs for the whole library. Run it again with Run now.", music.items[0].retryReason)
    }

    // ── parts, controls ────────────────────────────────────────────────────────────────────────────────────────

    private fun pview(f: String, vararg parts: ProcessingPartView) = ProcessingFeatureView(
        id = f, name = f, queuesWork = false, enabled = true, locked = false, canRun = true, state = "on", interval = "", lastRan = "", next = "", waitingText = "", parts = parts.toList(),
    )

    @Test
    fun `parts are done with their sentence and running with n of m and waiting and skipped or blocked with the reason`() {
        val v = pview(
            ProcessingFeatures.HEALTH,
            ProcessingPartView(FileCheckSteps.VERIFY, "Read files end to end", on = true, canRun = true),
            ProcessingPartView(FileCheckSteps.LENGTHS, "Track lengths", on = true, canRun = true),
            ProcessingPartView(FileCheckSteps.AVSYNC, "Sound in step with the picture", on = true, canRun = false, reason = "The measuring service is not set up."),
        )
        val steps = mapOf(FileCheckSteps.VERIFY to RunProgress.StepState(true, null, 9, 40, "x"), FileCheckSteps.LENGTHS to RunProgress.StepState(false, "40 files read"))
        val parts = FeatureDetailViews.parts(feature(ProcessingFeatures.HEALTH), v, steps, plan = setOf(FileCheckSteps.VERIFY, "check_track_lengths", FileCheckSteps.AVSYNC), runActive = true, queuedByType = mapOf(FileCheckSchedule.VERIFY_JOB to 412))
        assertEquals(listOf("running", "done", "blocked"), parts.map { it.state })
        assertEquals("10 of 40", parts[0].text)
        assertEquals("40 files read", parts[1].text)
        assertEquals("The measuring service is not set up.", parts[2].reason)
        assertEquals(412, parts[0].waiting, "File health's parts each show their own waiting count")
    }

    @Test
    fun `a feature with one part has no Parts block`() {
        val v = pview(ProcessingFeatures.SEGMENTS, ProcessingPartView("detect_segments", "Intro & credits", on = true, canRun = true))
        assertEquals(emptyList(), FeatureDetailViews.parts(feature(ProcessingFeatures.SEGMENTS), v, emptyMap(), emptySet(), false, emptyMap()))
    }

    private fun af(state: String = "idle", queues: Boolean = false, id: String = "music", waiting: Int = 0) = ActivityFeature(id = id, name = "Music", queuesWork = queues, state = state, waiting = waiting)

    @Test
    fun `Run anyway takes Run now's place while the scan holds for a TV and and only a scan feature has Cancel run`() {
        val holdingRun = ActivityRun(state = "holding", jobId = "scan-1", canCancel = true, canRunAnyway = true, lines = listOf(ActivityRunLine("music", "Music", "holding")))
        val c = FeatureDetailViews.controls(af("holding"), holdingRun)
        assertTrue(c.runAnyway)
        assertEquals("scan-1", c.runAnywayJobId)
        assertTrue(c.canCancelRun)
        assertEquals("This stops the whole scan, not only Music.", c.cancelRunHint)
        val queued = FeatureDetailViews.controls(af("running", queues = true, id = "segments"), ActivityRun(state = "running", jobId = "scan-1", canCancel = true))
        assertFalse(queued.canCancelRun, "Cancel run would not stop the item being read on a queue feature")
        assertFalse(queued.runAnyway)
        assertNull(queued.cancelRunHint)
    }

    @Test
    fun `an Off feature keeps Empty and Retry and Cancel but disables each with Off in Settings`() {
        val off = FeatureDetailViews.controls(ActivityFeature(id = "segments", name = "Intro & credits", queuesWork = true, state = "off", waiting = 2, canEmpty = true, emptyTitle = "Empty?"), ActivityRun())
        assertFalse(off.canEmpty)
        assertEquals("Off in Settings.", off.emptyReason)
        assertNull(off.emptyTitle)
        val idle = FeatureDetailViews.controls(ActivityFeature(id = "segments", name = "Intro & credits", queuesWork = true, state = "off"), ActivityRun())
        assertEquals("Off in Settings.", idle.emptyReason, "Off, not Nothing is waiting, when nothing waits")
        val scan = FeatureDetailViews.controls(ActivityFeature(id = "find", name = "Find new & changed", state = "off"), ActivityRun())
        assertNull(scan.emptyReason, "a feature with no queue has no Empty to explain")
        val failed = FeatureDetailViews.failedOff(FeatureDetailViews.failedJobs(listOf(job("x")), 1))
        assertFalse(failed.items.single().canRetry)
        assertEquals("Off in Settings.", failed.items.single().retryReason)
        val w = FeatureDetailViews.waitingOff(FeatureDetailViews.waiting(ProcessingFeatures.SEGMENTS, listOf(ref("1", "segments_season", "m", "x")), emptyMap(), 1, canCancel = true))
        assertEquals("Off in Settings.", w.cancelReason)
        assertNull(FeatureDetailViews.waiting(ProcessingFeatures.SEGMENTS, emptyList(), emptyMap(), 0, canCancel = true).cancelReason)
    }

    @Test
    fun `a feature whose step the held scan waits on is Holding for a TV in the server's words even when its own summary reads running`() {
        val run = ActivityRun(state = "holding", jobId = "scan-1", canCancel = true, canRunAnyway = true, lines = listOf(ActivityRunLine("find", "Find new & changed", "holding", "Living-room TV is playing", chip = "Holding")))
        val find = ActivityFeature(id = "find", name = "Find new & changed", state = "running")
        assertEquals("holding", FeatureDetailViews.state(find, run))
        assertEquals("Living-room TV is playing", FeatureDetailViews.holdingText(find, run))
        assertEquals("running", FeatureDetailViews.state(find, ActivityRun(state = "running", jobId = "scan-1")))
        assertNull(FeatureDetailViews.holdingText(find, ActivityRun()))
    }

    @Test
    fun `queued work with nothing being read is waiting`() {
        assertEquals("waiting", FeatureDetailViews.state(af("idle", queues = true, id = "health", waiting = 5)))
        assertEquals("idle", FeatureDetailViews.state(af("idle", queues = true, id = "health", waiting = 0)))
        assertEquals("running", FeatureDetailViews.state(af("running", queues = true, id = "health", waiting = 5)))
    }

    @Test
    fun `the log is this feature's lines and oldest first so the newest is at the bottom and with the part's name`() {
        val lines = listOf(
            ActivityEntry(5, 50, "ERROR", "jobs", "later", runId = "r", step = "detect_segments"),
            ActivityEntry(2, 20, "INFO", "jobs", "earlier", runId = "r", step = "detect_segments"),
        )
        val log = FeatureDetailViews.log("Log · this run", lines)
        assertEquals(listOf("earlier", "later"), log.lines.map { it.text })
        assertEquals(listOf("info", "error"), log.lines.map { it.level })
        assertEquals("Intro & credits", log.lines[0].who)
    }
}
