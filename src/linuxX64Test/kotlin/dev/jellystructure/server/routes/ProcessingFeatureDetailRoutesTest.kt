package dev.jellystructure.server.routes

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.MediaJobParams
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.log.Logger
import dev.jellystructure.log.RunContext
import dev.jellystructure.media.ActivityLog
import dev.jellystructure.media.FileCheckSchedule
import dev.jellystructure.media.FileUnit
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaJobQueue
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.RefreshResultDto
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.media.TitleRefresh
import dev.jellystructure.model.ActivityHistory
import dev.jellystructure.model.FeatureDetail
import dev.jellystructure.model.FeatureGroupCancelled
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * DEB-11744 (DEB-11476, FR-12, FR-6.2, FR-7.2, FR-8.2) — a feature's page: its detail and the caps on it, *Cancel* on one waiting group, *Retry* on a failure that is
 * no job, and Intro & credits' lines filed under the run and the feature.
 */
class ProcessingFeatureDetailRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = "/tmp/jellystructure-test-feature-detail-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var queue: MediaJobQueue
    private lateinit var scope: CoroutineScope
    private lateinit var activity: ProcessingActivityService
    private lateinit var configStore: ConfigStore
    private lateinit var store: MediaStore
    private lateinit var tracker: ScanTracker
    private lateinit var log: ActivityLog
    private var retried: Pair<String, String>? = null
    private var retryAnswer: TitleRefresh.Outcome? = null

    @BeforeTest
    fun setUp() {
        SystemFileSystem.createDirectories(Path(dir))
        db = createDatabase("$dir/test.db")
        configStore = ConfigStore("$dir/config.toml")
        store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        scope = CoroutineScope(Dispatchers.Default)
        val broadcaster = WsBroadcaster()
        queue = MediaJobQueue(db, store, broadcaster, JellyfinClient(), configStore, MediaHistory(db), SeedingGuard(SeedingSnapshot(configStore, QBittorrentClient())), null, scope)
        tracker = ScanTracker(db)
        log = ActivityLog("$dir/activity.json", broadcaster, scope)
        activity = ProcessingActivityService(configStore, null, queue, tracker, log, broadcaster, store)
    }

    @AfterTest
    fun tearDown() {
        Logger.activityLog = null
        scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun film(name: String) = MediaItem(
        id = name, title = "Film", year = 2020, kind = MediaKind.MOVIE, path = "$dir/$name.mp4", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, runtime = 90, tracks = emptyList(),
    )

    private fun app(block: suspend io.ktor.client.HttpClient.() -> Unit) = testApplication {
        application {
            install(ContentNegotiation) { json(json) }
            intercept(ApplicationCallPipeline.Plugins) { call.attributes.put(SessionKey, SessionData("t", "u-root", "root", "jf", Long.MAX_VALUE)) }
            routing {
                route("/api") {
                    processingRoutes(configStore, null, queue, tracker, store, activity) { item, feature -> retried = item to feature; retryAnswer }
                }
            }
        }
        client.block()
    }

    private suspend fun detail(c: io.ktor.client.HttpClient, id: String) = json.decodeFromString(FeatureDetail.serializer(), c.get("/api/processing/$id/detail").bodyAsText())

    private fun fail(id: String, error: String = "ffprobe could not read it") {
        db.mediaJobQueries.markFinished("failed", 1_000L, error, 0L, id)
    }

    private suspend fun segSeason(media: String, season: Int) =
        queue.enqueueSegments("segments_season", media, "$media S${season.toString().padStart(2, '0')}", MediaJobParams(segmentSeason = season), 10, "seg:season:$media:$season").snapshot

    private suspend fun segEpisodes(media: String, season: Int, n: Int) =
        queue.enqueueSegments("segments_episodes", media, "$media S${season.toString().padStart(2, '0')}", MediaJobParams(), 1, "seg:eps:$media:$season:$n").snapshot

    // ── the GET ────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the detail answers for a feature and 404 with the server's sentence for none`() = app {
        val d = detail(this, "segments")
        assertEquals("segments", d.id)
        assertEquals("Intro & credits", d.name)
        assertEquals("Finds where each intro and the credits start and end.", d.about)
        assertEquals(emptyList(), d.parts, "Intro & credits has one part, so no Parts block")
        assertEquals(HttpStatusCode.NotFound, get("/api/processing/no-such-feature/detail").status)
        assertEquals(9, ProcessingFeatureNames.ids.count { detail(this, it).id == it })
    }

    /** Intro & credits is off in a default config; FR-11.3 disables every action of an off page, so a test of the actions switches it on. */
    private suspend fun segmentsOn(on: Boolean) {
        val p = dev.jellystructure.config.ProcessingConfig().let { it.copy(segments = it.segments.copy(enabled = on)) }
        configStore.update(configStore.current.copy(processing = p))
    }

    @Test
    fun `an off feature's page keeps Retry and Cancel and Empty and disables each with Off in Settings`() = app {
        queue.enqueueSegments("segments_movie", "f1", "Film 1", MediaJobParams(), 1, "seg:movie:f1")
        val failedId = queue.enqueueSegments("segments_movie", "f2", "Film 2", MediaJobParams(), 1, "seg:movie:f2").snapshot.id
        fail(failedId)
        val d = detail(this, "segments")
        assertEquals("off", d.state)
        assertFalse(d.controls.canEmpty)
        assertEquals("Off in Settings.", d.controls.emptyReason)
        assertTrue(d.failed.items.isNotEmpty() && d.failed.items.none { it.canRetry })
        assertEquals("Off in Settings.", d.failed.items.first().retryReason)
        assertTrue(d.waiting.canCancel)
        assertEquals("Off in Settings.", d.waiting.cancelReason)
    }

    @Test
    fun `twenty one failed jobs are twenty and and 1 more and and a job a later row replaced is not a failure`() = app {
        segmentsOn(true)
        val ids = (1..21).map { n -> queue.enqueueSegments("segments_movie", "f$n", "Film $n", MediaJobParams(), 1, "seg:movie:f$n").snapshot.id }
        ids.forEach { fail(it) }
        val failed = detail(this, "segments").failed
        assertEquals(20, failed.items.size)
        assertEquals(21, failed.total)
        assertEquals("and 1 more", failed.moreText)
        assertEquals("ffprobe could not read it.", failed.items[0].error)
        assertTrue(failed.items.all { it.canRetry && it.jobId != null })

        // Retry f1 (the oldest): its failed row is history once a later row for the same work waits, so 20 remain.
        queue.enqueueSegments("segments_movie", "f1", "Film 1", MediaJobParams(), 1, "seg:movie:f1")
        val after = detail(this, "segments").failed
        assertEquals(20, after.total)
        assertEquals(null, after.moreText)
    }

    @Test
    fun `waiting jobs are grouped by series and season and Films and with the total`() = app {
        segEpisodes("showone", 2, 1); segEpisodes("showone", 2, 2); segEpisodes("showone", 1, 1)
        queue.enqueueSegments("segments_movie", "film1", "A Film", MediaJobParams(), 1, "seg:movie:film1")
        val w = detail(this, "segments").waiting
        assertEquals(4, w.total)
        assertEquals("4 waiting", w.totalText)
        assertEquals(listOf("showone:s2", "showone:s1", "films"), w.groups.map { it.key })
        assertEquals(listOf(2, 1, 1), w.groups.map { it.count })
        assertEquals(listOf("showone · Season 2", "showone · Season 1", "Films"), w.groups.map { it.label })
        assertTrue(w.canCancel)
    }

    // ── Cancel on one group ────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `Cancel on a group removes that feature's waiting jobs for it and leaves File health's and a running job and other groups alone`() = app {
        val s2a = segEpisodes("show1", 2, 1); val s2b = segEpisodes("show1", 2, 2)
        val s1 = segEpisodes("show1", 1, 1)
        val running = segSeason("show1", 3)
        db.mediaJobQueries.markRunning(1_000L, running.id)
        queue.enqueueFileCheck(FileCheckSchedule.VERIFY_JOB, FileUnit(film("show1"), "$dir/e.mp4", "S02E01"), FileCheckSchedule.PRIORITY_NEW, defer = false)

        val response = post("/api/processing/segments/waiting/cancel") { contentType(ContentType.Application.Json); setBody("""{"group":"show1:s2"}""") }
        assertEquals(HttpStatusCode.OK, response.status)
        val body = json.decodeFromString(FeatureGroupCancelled.serializer(), response.bodyAsText())
        assertEquals(2, body.removed)
        assertTrue(body.text.startsWith("2 waiting jobs cancelled for show1 · Season 2."), body.text)
        assertEquals("cancelled", db.mediaJobQueries.findById(s2a.id).executeAsOne().state)
        assertEquals("cancelled", db.mediaJobQueries.findById(s2b.id).executeAsOne().state)
        assertEquals("queued", db.mediaJobQueries.findById(s1.id).executeAsOne().state, "another season of the same title stays")
        assertEquals("running", db.mediaJobQueries.findById(running.id).executeAsOne().state, "what is being read is never touched")
        assertEquals(mapOf("segments_episodes" to 1, FileCheckSchedule.VERIFY_JOB to 1), queue.queuedCounts(), "File health's job for the same episode stays")
        assertEquals(1, detail(this, "segments").waiting.groups.size)

        val entries = json.decodeFromString(ActivityHistory.serializer(), get("/api/processing/history").bodyAsText()).entries
        assertEquals(1, entries.count { it.kind == "emptied" }, "one History entry, as Empty writes")
        assertTrue(entries.single { it.kind == "emptied" }.line.startsWith("Cancelled show1 · Season 2 in Intro & credits"))

        val again = json.decodeFromString(FeatureGroupCancelled.serializer(), post("/api/processing/segments/waiting/cancel") { contentType(ContentType.Application.Json); setBody("""{"group":"show1:s2"}""") }.bodyAsText())
        assertEquals(0, again.removed)
    }

    @Test
    fun `Cancel is refused for no feature and a feature that queues nothing and no group`() = app {
        suspend fun cancel(feature: String, body: String) = post("/api/processing/$feature/waiting/cancel") { contentType(ContentType.Application.Json); setBody(body) }.status
        assertEquals(HttpStatusCode.NotFound, cancel("no-such-feature", """{"group":"x"}"""))
        assertEquals(HttpStatusCode.Conflict, cancel("music", """{"group":"x"}"""))
        assertEquals(HttpStatusCode.BadRequest, cancel("segments", """{}"""))
    }

    // ── Retry on a failure that is no job ──────────────────────────────────────────────────────────────────────

    @Test
    fun `Retry runs that feature's part for the one title and answers what ran`() = app {
        retryAnswer = TitleRefresh.Outcome.Done(RefreshResultDto("metadata", "Metadata & artwork", emptyList(), emptyList(), "Ran for Show One."))
        val r = post("/api/processing/metadata/retry") { contentType(ContentType.Application.Json); setBody("""{"item":"s1"}""") }
        assertEquals(HttpStatusCode.OK, r.status)
        assertEquals("s1" to "metadata", retried)
        assertTrue("Ran for Show One." in r.bodyAsText())

        retryAnswer = TitleRefresh.Outcome.Refused("A scan is running. Wait for it, or cancel it on Now.")
        assertEquals(HttpStatusCode.Conflict, post("/api/processing/metadata/retry") { contentType(ContentType.Application.Json); setBody("""{"item":"s1"}""") }.status)
        retryAnswer = null
        assertEquals(HttpStatusCode.NotFound, post("/api/processing/metadata/retry") { contentType(ContentType.Application.Json); setBody("""{"item":"gone"}""") }.status)
    }

    @Test
    fun `Retry is refused for a feature that runs for the whole library and no feature and no item`() = app {
        suspend fun retry(feature: String, body: String) = post("/api/processing/$feature/retry") { contentType(ContentType.Application.Json); setBody(body) }.status
        retried = null
        assertEquals(HttpStatusCode.Conflict, retry("music", """{"item":"a1"}"""))
        assertEquals(null, retried, "nothing ran")
        assertEquals(HttpStatusCode.NotFound, retry("no-such-feature", """{"item":"a1"}"""))
        assertEquals(HttpStatusCode.BadRequest, retry("metadata", """{}"""))
    }

    // ── Intro & credits' log lines ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun `an Intro and credits job's lines carry the run that queued it and the feature and and show on its page`() = app {
        Logger.activityLog = log
        val queued = withContext(RunContext("run-7", "detect_segments")) { segSeason("showone", 2) }
        val byHand = segSeason("showone", 4)
        val rowOf = { id: String -> db.mediaJobQueries.findById(id).executeAsOne() }

        val ctx = queue.runContextOf(rowOf(queued.id)) as RunContext
        assertEquals("run-7", ctx.runId)
        assertEquals("detect_segments", ctx.step)
        assertEquals(kotlin.coroutines.EmptyCoroutineContext, queue.runContextOf(rowOf(byHand.id)), "a job a person queued belongs to no run")

        withContext(ctx) { Logger.info("fingerprinting showone S02E01 (1/10)", "jobs") }
        withContext(RunContext("run-7", "verify_files")) { Logger.info("a File health line", "jobs") }
        Logger.info("a line with no run", "jobs")

        val entry = log.list(1, 100, null, null, "run-7", "detect_segments").entries.single()
        assertEquals("fingerprinting showone S02E01 (1/10)", entry.message)

        val page = detail(this, "segments").log
        assertEquals(listOf("fingerprinting showone S02E01 (1/10)"), page.lines.map { it.text })
        assertEquals("Intro & credits", page.lines.single().who)
        assertNotNull(page.title.takeIf { it.startsWith("Log") })
        assertEquals(emptyList(), detail(this, "health").log.lines.filter { "fingerprinting" in it.text }, "another feature's page never shows it")
    }
}

/** The nine feature ids, spelled out so a tenth is a decision and not an accident. */
private object ProcessingFeatureNames {
    val ids = listOf("find", "metadata", "segments", "health", "subtitles", "suggestions", "music", "audiobooks", "direct_play")
}
