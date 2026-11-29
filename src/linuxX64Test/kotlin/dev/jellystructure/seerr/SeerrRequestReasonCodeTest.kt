package dev.jellystructure.seerr

import dev.jellystructure.arr.RequestLanguageService
import dev.jellystructure.arr.ArrClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.RequestLanguageConfig
import dev.jellystructure.config.RequestLanguageIntent
import dev.jellystructure.config.SeerrConfig
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverConfig
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.tv.RaviloConfigService
import dev.jellystructure.tv.TvEventBus
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-5835 (FR-8) — a refused request carries a code the client words in the viewer's language, and the item route says
 * whether the viewer may request at all. Against a stand-in Seerr that refuses every `POST /request`: `u1` is allowed to
 * request, `u2` is not, and an admin always is.
 */
class SeerrRequestReasonCodeTest {
    private val suffix = getpid()
    private val dbPath = "/tmp/jellystructure-test-request-reason-$suffix.db"
    private lateinit var configStore: ConfigStore
    private lateinit var service: SeerrDiscoverService
    private lateinit var seerrStub: io.ktor.server.engine.EmbeddedServer<*, *>
    private var seerrUrl = ""

    @BeforeTest fun setUp() {
        // The stand-in is started outside runBlocking: an engine started inside it is cancelled when that block returns.
        seerrStub = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/api/v1/movie/{id}") { call.respondText("""{"id":${call.parameters["id"]},"title":"Film"}""", ContentType.Application.Json) }
                post("/api/v1/request") { call.respond(HttpStatusCode.InternalServerError) }
            }
        }.start(wait = false)
        val port = runBlocking { seerrStub.engine.resolvedConnectors().first().port }
        seerrUrl = "http://127.0.0.1:$port"
        val db = createDatabase(dbPath)
        configStore = ConfigStore("/tmp/jellystructure-test-request-reason-$suffix.toml")
        runBlocking { configStore.update(configStore.current.copy(seerr = SeerrConfig(enabled = true, url = seerrUrl, apiKey = "k"))) }
        val mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-request-reason-$suffix-tags.json"), configStore)
        val configService = RaviloConfigService(db, TvEventBus(CoroutineScope(SupervisorJob())))
        configService.save("u1", RaviloConfig(discover = DiscoverConfig(enabled = true, canRequest = true)))
        configService.save("u2", RaviloConfig(discover = DiscoverConfig(enabled = true, canRequest = false)))
        service = SeerrDiscoverService(configStore, SeerrClient(), configService, mediaStore, RequestLanguageService(configStore, ArrClient()))
    }

    @AfterTest fun tearDown() {
        runCatching { seerrStub.stop(100, 500) }
        dev.jellystructure.db.closeLastDatabaseForTests()
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") }
    }

    private suspend fun ask(userId: String, isAdmin: Boolean = false) = service.request(userId, isAdmin, "movie", 101, "Film")

    @Test fun `a profile that may not request is refused as not_allowed and not retryable`() = runBlocking<Unit> {
        val r = ask("u2")
        assertEquals(AcquisitionStatus.FAILED, r.status)
        assertEquals("not_allowed", r.reasonCode)
        assertEquals(false, r.retryable)
    }

    @Test fun `no request service is not_set_up and retryable`() = runBlocking<Unit> {
        configStore.update(configStore.current.copy(seerr = SeerrConfig(enabled = false, url = seerrUrl, apiKey = "k")))
        val r = ask("u1")
        assertEquals("not_set_up", r.reasonCode)
        assertEquals(true, r.retryable)
    }

    @Test fun `a language with no profile behind it is language_not_set_up`() = runBlocking<Unit> {
        val intent = RequestLanguageIntent(id = "xx", label = "Language", match = "(?i)xx", default = true)
        configStore.update(configStore.current.copy(requestLanguage = RequestLanguageConfig(intents = listOf(intent))))
        val r = ask("u1")
        assertEquals("language_not_set_up", r.reasonCode)
        assertEquals(true, r.retryable)
    }

    @Test fun `a request Seerr refuses is request_failed and retryable`() = runBlocking<Unit> {
        val r = ask("u1")
        assertEquals("request_failed", r.reasonCode)
        assertEquals(true, r.retryable)
    }

    @Test fun `the English reason stays for the admin and for installed apps`() = runBlocking<Unit> {
        assertEquals("not allowed to request — ask the owner", ask("u2").reason)
        assertEquals("Seerr request failed", ask("u1").reason)
    }

    @Test fun `the item route says whether the viewer may request by the rule a request applies`() = runBlocking<Unit> {
        assertEquals(true, service.getEntry("movie", 101, "u1")?.canRequest)
        assertEquals(false, service.getEntry("movie", 101, "u2")?.canRequest)
        assertEquals(true, service.getEntry("movie", 101, "u2", isAdmin = true)?.canRequest)
        assertNull(service.getEntry("movie", 101)?.canRequest)   // no viewer, nothing to say
    }

    @Test fun `an admin whose profile may not request is let through to Seerr as canRequest says`() = runBlocking<Unit> {
        assertEquals("request_failed", ask("u2", isAdmin = true).reasonCode)
    }
}
