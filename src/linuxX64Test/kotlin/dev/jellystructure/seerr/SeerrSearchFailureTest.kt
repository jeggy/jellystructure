package dev.jellystructure.seerr

import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.SeerrConfig
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.tv.RaviloConfigService
import dev.jellystructure.tv.TvEventBus
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * DEB-8383 (a-failure-says-what-happened-and-offers-a-way-out, FR-4, amendment 2026-12-12, DEB-8378) — a search the
 * request service refuses or does not answer is a failed search (null), not an empty one (an empty list).
 */
class SeerrSearchFailureTest {
    private val suffix = getpid()
    private val dbPath = "/tmp/jellystructure-test-seerr-search-failure-$suffix.db"
    private lateinit var service: SeerrDiscoverService
    private lateinit var seerrStub: io.ktor.server.engine.EmbeddedServer<*, *>
    private lateinit var seerrUrl: String

    @BeforeTest fun setUp() {
        seerrStub = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/api/v1/search") {
                    when (call.request.queryParameters["query"]) {
                        "alpha" -> call.respondText(
                            """{"page":1,"totalPages":1,"totalResults":1,"results":[{"id":11,"mediaType":"movie","title":"Alpha","name":"Alpha"}]}""",
                            ContentType.Application.Json,
                        )
                        "nothing" -> call.respondText("""{"page":1,"totalPages":1,"totalResults":0,"results":[]}""", ContentType.Application.Json)
                        "refused" -> call.respondText(
                            """{"message":"Parameter 'query' must be url encoded.","errors":[]}""",
                            ContentType.Application.Json, HttpStatusCode.BadRequest,
                        )
                        else -> call.respondText("""{"message":"boom"}""", ContentType.Application.Json, HttpStatusCode.InternalServerError)
                    }
                }
            }
        }.start(wait = false)
        val port = runBlocking { seerrStub.engine.resolvedConnectors().first().port }
        seerrUrl = "http://127.0.0.1:$port"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-seerr-search-failure-$suffix.toml")
        runBlocking { configStore.update(configStore.current.copy(seerr = SeerrConfig(enabled = true, url = seerrUrl, apiKey = "k"))) }
        val mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-seerr-search-failure-$suffix-tags.json"), configStore)
        val configService = RaviloConfigService(db, TvEventBus(CoroutineScope(SupervisorJob())))
        service = SeerrDiscoverService(configStore, SeerrClient(), configService, mediaStore)
    }

    @AfterTest fun tearDown() {
        runCatching { seerrStub.stop(100, 500) }
        dev.jellystructure.db.closeLastDatabaseForTests()
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") }
    }

    @Test fun `an answered search lists its results`() = runBlocking<Unit> {
        assertEquals(1, service.search("alpha")!!.size)
    }

    @Test fun `an answered search that found nothing is an empty list`() = runBlocking<Unit> {
        assertEquals(emptyList(), service.search("nothing"))
    }

    @Test fun `a search Seerr refuses is null`() = runBlocking<Unit> {
        assertNull(service.search("refused"))
    }

    @Test fun `a search Seerr fails is null`() = runBlocking<Unit> {
        assertNull(service.search("broken"))
    }

    @Test fun `a blank query is an empty list`() = runBlocking<Unit> {
        assertEquals(emptyList(), service.search("   "))
    }

    @Test fun `the client answers null for a refusal and a page for a result`() = runBlocking<Unit> {
        assertNull(SeerrClient().search(seerrUrl, "k", "refused"))
        assertNotNull(SeerrClient().search(seerrUrl, "k", "alpha"))
    }
}
