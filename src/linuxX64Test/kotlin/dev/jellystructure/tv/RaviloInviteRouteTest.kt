package dev.jellystructure.tv

import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.server.routes.inviteRoute
import io.ktor.client.request.get
import io.ktor.client.request.header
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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-5850 (FR-1) — `GET /api/tv/admin/invite` answers the link and the address to type from `public_url` only, and only to an admin. */
class RaviloInviteRouteTest {
    private val path = "/tmp/jellystructure-test-invite-${getpid()}.toml"

    @AfterTest fun tearDown() { listOf(path, "$path.tmp").forEach { runCatching { platform.posix.remove(it) } } }

    private fun invite(publicUrl: String?, block: suspend io.ktor.client.HttpClient.() -> Unit) = testApplication {
        runCatching { platform.posix.remove(path) }
        if (publicUrl != null) dev.jellystructure.io.FileIo.writeText(kotlinx.io.files.Path(path), "public_url = \"$publicUrl\"\n")
        val store = ConfigStore(path).also { runBlocking { it.load() } }
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            intercept(ApplicationCallPipeline.Plugins) {
                if (call.request.headers["X-Test-Admin"] != null) call.attributes.put(SessionKey, SessionData("t", "u-root", "root", "jf", Long.MAX_VALUE))
            }
            routing { route("/api") { inviteRoute(store) } }
        }
        client.block()
    }

    private suspend fun io.ktor.client.HttpClient.asAdmin(host: String? = null) = get("/api/tv/admin/invite") {
        header("X-Test-Admin", "1"); host?.let { header("Host", it); header("X-Forwarded-Host", it) }
    }

    @Test fun `url is public_url plus join and address is its host with no scheme`() = invite("https://media.example.org") {
        val body = Json.parseToJsonElement(asAdmin().bodyAsText()).jsonObject
        assertEquals("https://media.example.org/join", body["url"]?.jsonPrimitive?.content)
        assertEquals("media.example.org", body["address"]?.jsonPrimitive?.content)
    }

    @Test fun `a port stays in the address`() = invite("https://media.example.org:8443/") {
        val body = Json.parseToJsonElement(asAdmin().bodyAsText()).jsonObject
        assertEquals("https://media.example.org:8443/join", body["url"]?.jsonPrimitive?.content)
        assertEquals("media.example.org:8443", body["address"]?.jsonPrimitive?.content)
    }

    @Test fun `with public_url unset both are null`() = invite(null) {
        val r = asAdmin()
        assertEquals(HttpStatusCode.OK, r.status)
        val body = Json.parseToJsonElement(r.bodyAsText()).jsonObject
        assertTrue(body["url"] == null || body["url"] == JsonNull, r.toString())
        assertTrue(body["address"] == null || body["address"] == JsonNull)
    }

    @Test fun `with public_url invalid both are null`() = invite("http://plain.example.org") {
        val body = Json.parseToJsonElement(asAdmin().bodyAsText()).jsonObject
        assertTrue(body["url"] == null || body["url"] == JsonNull)
        assertTrue(body["address"] == null || body["address"] == JsonNull)
    }

    @Test fun `a forged Host header changes nothing`() = invite("https://media.example.org") {
        val body = Json.parseToJsonElement(asAdmin(host = "evil.example.net").bodyAsText()).jsonObject
        assertEquals("https://media.example.org/join", body["url"]?.jsonPrimitive?.content)
        assertEquals("media.example.org", body["address"]?.jsonPrimitive?.content)
    }

    @Test fun `no admin session is refused`() = invite("https://media.example.org") {
        val r = get("/api/tv/admin/invite")
        assertEquals(HttpStatusCode.Unauthorized, r.status)
        assertTrue("media.example.org" !in r.bodyAsText())
    }
}
