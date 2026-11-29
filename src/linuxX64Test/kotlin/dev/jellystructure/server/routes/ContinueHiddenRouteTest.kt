package dev.jellystructure.server.routes

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.DeviceKey
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.closeLastDatabaseForTests
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.tmdb.TmdbClient
import dev.jellystructure.tv.ContinueHiddenStore
import dev.jellystructure.tv.DetailService
import dev.jellystructure.tv.HomeFeedService
import dev.jellystructure.tv.PlaybackStartSampleStore
import dev.jellystructure.tv.PlaystateCache
import dev.jellystructure.tv.RaviloConfigService
import dev.jellystructure.tv.RaviloDeviceService
import dev.jellystructure.tv.TvEventBus
import io.ktor.client.request.get
import io.ktor.client.request.put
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
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.response.respond
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-5840 slice 3 (FR-4, FR-5) — `PUT /api/tv/continue/hidden` and the two flags on the playstate answer. Offline: the canonical
 * list is seeded through [HomeFeedService.continueSourceForTest], the playstate cache through [PlaystateCache.replaceForTest], and
 * the Jellyfin client is a bare one with no server behind it, so any call it made would fail the write.
 */
class ContinueHiddenRouteTest {
    private val dir = "/tmp/jellystructure-test-deb5840r-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var mediaStore: MediaStore
    private lateinit var home: HomeFeedService
    private lateinit var detail: DetailService
    private lateinit var hidden: ContinueHiddenStore
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val device = DeviceData(deviceId = "dev1", deviceToken = "tok1", jellyfinUserId = "user1", jellyfinUsername = "user1", jellyfinUserToken = "jtok1", isAdmin = false)

    @BeforeTest
    fun setUp() {
        platform.posix.system("mkdir -p '$dir'")
        db = createDatabase("$dir/test.db")
        val config = ConfigStore("$dir/config.toml")
        mediaStore = MediaStore(db, JsTagStore("$dir/tags.json"), config)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        val artwork = ArtworkDownloader(TmdbClient(config), Screengrabber())
        home = HomeFeedService(mediaStore, RaviloConfigService(db, bus), JellyfinClient(), config, bus, artwork)
        hidden = ContinueHiddenStore(db, clock = { 1_000L })
        home.continueHidden = hidden
        detail = DetailService(mediaStore, JellyfinClient(), config, artwork, MediaSegmentStore(db), RaviloDeviceService(db), PlaybackStartSampleStore(db))
        PlaystateCache.replaceForTest("user1", mapOf("film" to CardPlayState(resumeMs = 61_000, playedPct = 12f, favorite = true)))
    }

    @AfterTest
    fun tearDown() {
        PlaystateCache.replaceForTest("user1", emptyMap())
        closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun item(id: String, kind: MediaKind = MediaKind.MOVIE) = MediaItem(
        id = id, title = id, year = 2020, kind = kind, path = "/lib/$id", tmdbId = null, originalLanguage = null, posterPath = null,
        overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, episodes = emptyList(), genres = listOf("Action"), tags = emptyList(), jellyfinId = id,
    )

    private suspend fun seed(vararg items: MediaItem) {
        for (i in items) mediaStore.addOrUpdate(i)
        home.continueSourceForTest = { items.mapIndexed { n, mi -> Triple(mi, 10f, 100L - n) } }
        home.refreshContinueListFor(device)
    }

    private fun ApplicationTestBuilder.mount() = application {
        install(ContentNegotiation) { json(json) }
        intercept(ApplicationCallPipeline.Plugins) { call.attributes.put(DeviceKey, device) }
        routing {
            continueHiddenRoute(home, detail)
            get("/tv/playstate") {
                val ids = call.request.queryParameters["ids"].orEmpty().split(",")
                call.respond(playstateAnswer(device.jellyfinUserId, detail.getPlaystate(device, ids), ids, home.continueEpisodes(device), continueFlags = home.continueFlags(device, ids)))
            }
        }
    }

    private suspend fun io.ktor.client.HttpClient.hide(id: String, hidden: Boolean): Pair<HttpStatusCode, CardPlayState?> {
        val r = put("/tv/continue/hidden") { contentType(ContentType.Application.Json); setBody("""{"item_id":"$id","hidden":$hidden}""") }
        return r.status to runCatching { json.decodeFromString<CardPlayState>(r.bodyAsText()) }.getOrNull()
    }

    private suspend fun homeIds() = home.getHomeFeed(device).rows.firstOrNull { it.kind == RowKind.CONTINUE }?.items?.map { it.id }

    @Test
    fun `hiding a title in the row answers its playstate with continue_hidden and takes it off Home`() = runBlocking {
        seed(item("film"), item("other"))
        assertEquals(listOf("film", "other"), homeIds(), "control, and it fills the feed cache the write must drop")
        testApplication {
            mount()
            val (status, answer) = client.hide("film", true)
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(CardPlayState(resumeMs = 61_000, playedPct = 12f, favorite = true, inContinue = false, continueHidden = true), answer)
        }
        assertEquals(listOf("other"), homeIds(), "the cached feed was dropped")
        assertEquals(1, db.continueHiddenQueries.forUser("user1").executeAsList().size)
    }

    @Test
    fun `restoring answers in_continue and puts it back at its place`() = runBlocking {
        seed(item("film"), item("other"))
        testApplication {
            mount()
            client.hide("film", true)
            val (status, answer) = client.hide("film", false)
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(true, answer!!.inContinue)
            assertFalse(answer.continueHidden)
        }
        assertEquals(listOf("film", "other"), homeIds())
        assertEquals(0, db.continueHiddenQueries.forUser("user1").executeAsList().size)
    }

    @Test
    fun `an id that is not in the viewer's list answers false and stores nothing`() = runBlocking {
        seed(item("film"))
        testApplication {
            mount()
            val (status, answer) = client.hide("not-in-the-row", true)
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(CardPlayState(), answer)
        }
        assertEquals(0, db.continueHiddenQueries.forUser("user1").executeAsList().size)
    }

    @Test
    fun `the write is idempotent`() = runBlocking {
        seed(item("film"))
        testApplication {
            mount()
            val first = client.hide("film", true)
            assertEquals(first, client.hide("film", true))
            assertEquals(client.hide("film", false), client.hide("film", false))
        }
        assertEquals(0, db.continueHiddenQueries.forUser("user1").executeAsList().size)
    }

    @Test
    fun `the playstate answer carries the two flags for a title in the row whether hidden or not and omits them for one that is not`() = runBlocking {
        seed(item("film"), item("show", MediaKind.TV_SHOW))
        hidden.hide("user1", "show", activityAt = 99L)
        testApplication {
            mount()
            val answer = json.decodeFromString<Map<String, CardPlayState>>(client.get("/tv/playstate?ids=film,show,stranger").bodyAsText())
            assertTrue(answer.getValue("film").inContinue)
            assertFalse(answer.getValue("film").continueHidden)
            assertFalse(answer.getValue("show").inContinue)
            assertTrue(answer.getValue("show").continueHidden)
            assertFalse("stranger" in answer, "an id with no playstate and no entry has no answer")
        }
    }

    @Test
    fun `a viewer's removal never reaches another viewer`() = runBlocking {
        seed(item("film"))
        testApplication {
            mount()
            client.hide("film", true)
        }
        val other = device.copy(deviceId = "dev2", jellyfinUserId = "user2")
        home.refreshContinueListFor(other)
        assertEquals(true, home.continueFlags(other, listOf("film"))["film"]?.inContinue)
    }

    @Test
    fun `the answer's JSON names the new fields in snake case`() = runBlocking {
        seed(item("film"))
        testApplication {
            mount()
            val body = client.put("/tv/continue/hidden") { contentType(ContentType.Application.Json); setBody("""{"item_id":"film","hidden":true}""") }.bodyAsText()
            assertTrue("\"in_continue\":false" in body && "\"continue_hidden\":true" in body, body)
        }
    }
}
