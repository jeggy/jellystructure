package dev.jellystructure.server.routes

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.MediaJobParams
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.media.ActivityLog
import dev.jellystructure.media.FileCheckSchedule
import dev.jellystructure.media.FileUnit
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaJobQueue
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.ScanTracker
import dev.jellystructure.model.ActivityEmptied
import dev.jellystructure.model.ActivityHistory
import dev.jellystructure.model.ActivityRefusal
import dev.jellystructure.model.ActivityView
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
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
 * DEB-2197 (DEB-1664, FR-7, FR-8) — the routes Activity reads and acts through: the seed, History, and *Empty* by feature.
 * Acceptance 6: emptying File health leaves Intro & credits' waiting jobs in place.
 */
class ProcessingActivityRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = "/tmp/jellystructure-test-activity-routes-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var queue: MediaJobQueue
    private lateinit var scope: CoroutineScope
    private lateinit var activity: ProcessingActivityService
    private lateinit var configStore: ConfigStore
    private lateinit var store: MediaStore
    private lateinit var tracker: ScanTracker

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
        activity = ProcessingActivityService(configStore, null, queue, tracker, ActivityLog("$dir/activity.json", broadcaster, scope), broadcaster)
    }

    @AfterTest
    fun tearDown() {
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
            routing { route("/api") { processingRoutes(configStore, null, queue, tracker, store, activity) } }
        }
        client.block()
    }

    @Test
    fun `the seed answers every feature with the four that queue work marked`() = app {
        val view = json.decodeFromString(ActivityView.serializer(), get("/api/processing/activity").bodyAsText())
        assertEquals(9, view.features.size)
        assertEquals(4, view.features.count { it.queuesWork })
        assertEquals("none", view.run.state)
    }

    @Test
    fun `History answers and an unknown run's log is empty and not an error`() = app {
        assertEquals(ActivityHistory(), json.decodeFromString(ActivityHistory.serializer(), get("/api/processing/history").bodyAsText()))
        assertEquals(HttpStatusCode.OK, get("/api/processing/history/nope").status)
    }

    @Test
    fun `Empty on File health removes its waiting jobs and leaves Intro and credits' where they are`() = app {
        queue.enqueueFileCheck(FileCheckSchedule.VERIFY_JOB, FileUnit(film("v1"), "$dir/v1.mp4", null), FileCheckSchedule.PRIORITY_NEW, defer = false)
        queue.enqueueFileCheck(FileCheckSchedule.VERIFY_JOB, FileUnit(film("v2"), "$dir/v2.mp4", null), FileCheckSchedule.PRIORITY_NEW, defer = false)
        queue.enqueueSegments("segments_movie", "i1", "Film", MediaJobParams(), 1, "seg:movie:i1")

        val response = post("/api/processing/health/empty")
        assertEquals(HttpStatusCode.OK, response.status)
        val body = json.decodeFromString(ActivityEmptied.serializer(), response.bodyAsText())
        assertEquals(2, body.removed)
        assertEquals("2 waiting removed from File health.", body.text)
        assertEquals(0, body.feature!!.waiting)
        assertFalse(body.feature!!.canEmpty)
        assertEquals(mapOf("segments_movie" to 1), queue.queuedCounts())

        val seg = json.decodeFromString(ActivityView.serializer(), get("/api/processing/activity").bodyAsText()).features.first { it.id == "segments" }
        assertEquals(1, seg.waiting, "Intro & credits still has its job")
        assertNotNull(seg.emptyTitle)
        assertTrue(json.decodeFromString(ActivityHistory.serializer(), get("/api/processing/history").bodyAsText()).entries.any { it.kind == "emptied" && it.line.startsWith("Emptied File health") })
    }

    @Test
    fun `Empty on a feature that queues no work is 409 with the server's reason and on no feature at all 404`() = app {
        assertEquals(HttpStatusCode.NotFound, post("/api/processing/no-such-feature/empty").status)
        val response = post("/api/processing/metadata/empty")
        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals("That feature queues no work, so there is nothing to empty.", json.decodeFromString(ActivityRefusal.serializer(), response.bodyAsText()).reason)
    }
}
