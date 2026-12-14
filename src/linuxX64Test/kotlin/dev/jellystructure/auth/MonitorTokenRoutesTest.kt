package dev.jellystructure.auth

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.server.routes.monitorTokenManagementRoutes
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * DEB-8533 (FR-3, FR-4, FR-5, FR-6) — the monitor token through the **real** `AuthPlugin` and the real admin routes: the fence a
 * `jsm_` bearer meets on every kind of route, the three allowed paths and their one method, a cookie, a device token or a `jsk_`
 * key on those paths, the 60-a-minute limit, and the admin's create and revoke. A stub handler stands in for each monitor route
 * (slice 2 builds the real ones) and for the routes the monitor must never reach.
 */
class MonitorTokenRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }

    private class Rig(val db: JellystructureDb, val store: MonitorTokenStore, val cookie: String, val apiKey: String)

    private val deviceToken = "a-device-token"

    private fun rig(tag: String, limit: Int = 60, body: suspend ApplicationTestBuilder.(Rig) -> Unit) = testApplication {
        val path = "/tmp/jellystructure-test-montok-routes-$tag-${getpid()}.db"
        val db = createDatabase(path)
        val store = MonitorTokenStore(db) { dev.jellystructure.nowEpochSec() }
        val sessions = SessionService(db)
        val apiKeys = ApiKeyStore(db)
        val rig = Rig(db, store, sessions.create("u-root", "root", "jf-token"), apiKeys.create("ha", "u-anna", "Anna"))
        try {
            application {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
                installAuthPlugin(
                    sessions,
                    validateDeviceToken = { token, _, _ ->
                        if (token == deviceToken) DeviceData("dev-1", token, "u-anna", "Anna", "jf", isAdmin = false) else null
                    },
                    validateApiKey = { apiKeys.validate(it) },
                    validateMonitorToken = { store.validate(it) },
                    monitorLimiter = LoginRateLimiter(maxAttempts = limit),
                )
                routing {
                    route("/api") {
                        monitorTokenManagementRoutes(store)
                        // The three monitor routes, stubbed: the plugin must put the token's attribute on the call.
                        for (p in listOf("summary", "sessions", "events")) {
                            get("/monitor/$p") { call.respondText("monitor $p as ${call.attributes.getOrNull(MonitorTokenKey)?.name}") }
                        }
                        get("/config") { call.respondText("the config") }
                        get("/health") { call.respondText("ok") }
                        get("/health/full") { call.respondText("full health") }
                        get("/remote/devices") { call.respondText("devices") }
                        get("/tv/events") { call.respondText("tv events") }
                        get("/tv/config") { call.respondText("tv config") }
                        post("/tv/login") { call.respondText("login") }
                        get("/settings/api-keys") { call.respondText("keys") }
                    }
                    get("/ws") { call.respondText("socket") }
                }
            }
            body(rig)
        } finally {
            dev.jellystructure.db.closeLastDatabaseForTests()
            for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$path$suffix") }
        }
    }

    private fun HttpRequestBuilder.admin(r: Rig) = header(HttpHeaders.Cookie, "js_session=${r.cookie}")
    private fun HttpRequestBuilder.bearer(token: String) = header(HttpHeaders.Authorization, "Bearer $token")

    private suspend fun HttpClient.issue(r: Rig, name: String = "Home Assistant"): HttpResponse =
        post("/api/settings/monitor-tokens") { admin(r); contentType(ContentType.Application.Json); setBody("""{"name":"$name"}""") }

    private suspend fun tokenOf(res: HttpResponse): String = json.parseToJsonElement(res.bodyAsText()).jsonObject["token"]!!.jsonPrimitive.content

    private suspend fun ApplicationTestBuilder.newToken(r: Rig, name: String = "Home Assistant"): String {
        val res = client.issue(r, name)
        assertEquals(HttpStatusCode.Created, res.status, res.bodyAsText())
        return tokenOf(res)
    }

    // ── FR-3 — the fence ─────────────────────────────────────────────────────────────────────────────────────────────

    @Test fun anUnknownOrRevokedBearerIs401OnEveryKindOfRouteTheOpenOnesIncluded() = rig("fence-401") { r ->
        val revoked = newToken(r)
        val id = r.store.live().single().id
        assertEquals(HttpStatusCode.OK, client.delete("/api/settings/monitor-tokens/$id") { admin(r) }.status)
        for (path in listOf("/monitor/summary", "/config", "/health", "/health/full", "/tv/config", "/tv/events", "/remote/devices", "/settings/api-keys")) {
            for (token in listOf("jsm_not-a-token", revoked)) {
                val res = client.get("/api$path") { bearer(token) }
                assertEquals(HttpStatusCode.Unauthorized, res.status, path)
                assertTrue("monitor_token_invalid" in res.bodyAsText(), path)
            }
        }
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/tv/login") { bearer("jsm_not-a-token") }.status, "an open path is still judged as a monitor call")
        assertEquals(HttpStatusCode.Unauthorized, client.get("/ws") { bearer("jsm_not-a-token") }.status, "the /ws upgrade too")
        // A bearer that is not a jsm_ one is not the monitor's business: no cookie, a plain 401 from the cookie branch.
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/config") { bearer("nope") }.status)
    }

    @Test fun aLiveTokenIs403NotForMonitorOnEveryRouteButTheThree() = rig("fence-403") { r ->
        val token = newToken(r)
        val refused = listOf(
            "GET" to "/ws", "GET" to "/api/tv/events", "GET" to "/api/remote/devices", "GET" to "/api/health", "GET" to "/api/health/full",
            "GET" to "/api/config", "GET" to "/api/settings/api-keys", "GET" to "/api/settings/monitor-tokens", "POST" to "/api/settings/monitor-tokens",
            "DELETE" to "/api/settings/monitor-tokens/x", "GET" to "/api/tv/config", "POST" to "/api/tv/login", "GET" to "/api/monitor", "GET" to "/api/monitor/summary/",
            "GET" to "/api/monitor/other", "POST" to "/api/settings/api-keys",
        )
        for ((method, path) in refused) {
            val res = when (method) {
                "GET" -> client.get(path) { bearer(token) }
                "POST" -> client.post(path) { bearer(token); contentType(ContentType.Application.Json); setBody("""{"name":"x"}""") }
                else -> client.delete(path) { bearer(token) }
            }
            assertEquals(HttpStatusCode.Forbidden, res.status, "$method $path")
            assertTrue("not_for_monitor" in res.bodyAsText(), "$method $path: ${res.bodyAsText()}")
        }
        // The percent-encoded spelling of a refused route is the same route (the decoded path is what is matched).
        assertEquals(HttpStatusCode.Forbidden, client.get("/%61pi/config") { bearer(token) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/%63onfig") { bearer(token) }.status)
        // A jsm_ bearer beside a valid admin cookie is still a monitor call: it is never an admin session.
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/config") { bearer(token); admin(r) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/settings/monitor-tokens") { bearer(token); admin(r); contentType(ContentType.Application.Json); setBody("""{"name":"x"}""") }.status)
        assertEquals(1, r.store.live().size, "the monitor minted nothing")
        // The admin's cookie alone is unchanged.
        assertEquals(HttpStatusCode.OK, client.get("/api/config") { admin(r) }.status)
    }

    // ── FR-4 — the three routes, GET only ────────────────────────────────────────────────────────────────────────────

    @Test fun theThreeRoutesAnswerAGetAndSeeWhichTokenCalled() = rig("allowed") { r ->
        val token = newToken(r, "Home Assistant")
        for (p in listOf("summary", "sessions", "events")) {
            val res = client.get("/api/monitor/$p") { bearer(token) }
            assertEquals(HttpStatusCode.OK, res.status, p)
            assertEquals("monitor $p as Home Assistant", res.bodyAsText())
        }
    }

    @Test fun anyOtherMethodOnTheThreeRoutesIs405() = rig("methods") { r ->
        val token = newToken(r)
        for (p in listOf("summary", "sessions", "events")) {
            for (method in listOf("POST", "PUT", "DELETE")) {
                val res = when (method) {
                    "POST" -> client.post("/api/monitor/$p") { bearer(token) }
                    "PUT" -> client.put("/api/monitor/$p") { bearer(token) }
                    else -> client.delete("/api/monitor/$p") { bearer(token) }
                }
                assertEquals(HttpStatusCode.MethodNotAllowed, res.status, "$method $p")
                assertEquals("GET", res.headers[HttpHeaders.Allow])
            }
        }
    }

    @Test fun theMonitorRoutesTakeNothingButAJsmBearer() = rig("only-jsm") { r ->
        val jsm = newToken(r)
        // A cookie, a device token and a jsk_ key each get 401 there — never the cookie branch's 200.
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/monitor/summary") { admin(r) }.status, "an admin cookie")
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/monitor/summary") { bearer(deviceToken) }.status, "a device token")
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/monitor/summary") { header("X-Ravilo-Device", deviceToken) }.status, "a device token header")
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/monitor/summary") { bearer(r.apiKey) }.status, "a jsk_ key")
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/monitor/summary") { header("X-JS-Api-Key", r.apiKey) }.status, "a jsk_ key in its own header")
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/monitor/events") { admin(r); bearer(r.apiKey) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/monitor/sessions").status, "nothing at all")
        // …and the same credentials still work where they always did.
        assertEquals(HttpStatusCode.OK, client.get("/api/tv/config") { bearer(deviceToken) }.status)
        assertEquals(HttpStatusCode.OK, client.get("/api/monitor/summary") { bearer(jsm) }.status)
    }

    @Test fun aJsmValueInAQueryStringOrACookieIsNotACredential() = rig("not-a-credential") { r ->
        val token = newToken(r)
        for (url in listOf("/api/monitor/summary?token=$token", "/api/monitor/events?token=$token", "/api/monitor/sessions?access_token=$token&jsm=$token")) {
            assertEquals(HttpStatusCode.Unauthorized, client.get(url).status, url)
        }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/monitor/summary") { header(HttpHeaders.Cookie, "js_session=$token") }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/monitor/summary") { header(HttpHeaders.Cookie, "jsm=$token; monitor_token=$token") }.status)
        // On another route a cookie or a query string carrying one is judged as if the token were absent: here, an admin cookie wins.
        assertEquals(HttpStatusCode.OK, client.get("/api/config?token=$token") { admin(r) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/config?token=$token").status)
        // The same request with the token in the header is the one that works.
        assertEquals(HttpStatusCode.OK, client.get("/api/monitor/summary") { bearer(token) }.status)
    }

    @Test fun aRevokeBitesOnTheNextRequest() = rig("revoke-next") { r ->
        val a = newToken(r, "Home Assistant")
        val b = newToken(r, "Grafana")
        assertEquals(HttpStatusCode.OK, client.get("/api/monitor/summary") { bearer(a) }.status)
        assertEquals(HttpStatusCode.OK, client.get("/api/monitor/summary") { bearer(a) }.status)
        val id = r.store.live().first { it.name == "Home Assistant" }.id
        assertEquals(HttpStatusCode.OK, client.delete("/api/settings/monitor-tokens/$id") { admin(r) }.status)
        val after = client.get("/api/monitor/summary") { bearer(a) }
        assertEquals(HttpStatusCode.Unauthorized, after.status, "the very next request, with no cache to outlive the click")
        assertTrue("monitor_token_invalid" in after.bodyAsText())
        assertEquals(HttpStatusCode.OK, client.get("/api/monitor/summary") { bearer(b) }.status, "the other token still works")
    }

    // ── FR-5 — the rate limit ────────────────────────────────────────────────────────────────────────────────────────

    @Test fun the61stRequestInAMinuteIs429WithRetryAfter() = rig("limit") { r ->
        val token = newToken(r)
        val other = newToken(r, "Grafana")
        repeat(60) { i -> assertEquals(HttpStatusCode.OK, client.get("/api/monitor/summary") { bearer(token) }.status, "request ${i + 1}") }
        val over = client.get("/api/monitor/sessions") { bearer(token) }
        assertEquals(HttpStatusCode.TooManyRequests, over.status)
        val wait = over.headers[HttpHeaders.RetryAfter]?.toIntOrNull()
        assertNotNull(wait, "Retry-After is whole seconds")
        assertTrue(wait in 1..60, "Retry-After $wait")
        assertEquals(HttpStatusCode.OK, client.get("/api/monitor/summary") { bearer(other) }.status, "the limit is per token")
        // The cookie-session admin is not on this limiter.
        assertEquals(HttpStatusCode.OK, client.get("/api/config") { admin(r) }.status)
    }

    @Test fun aRefusedCallCountsAgainstTheLimitToo() = rig("limit-refused", limit = 3) { r ->
        val token = newToken(r)
        repeat(3) { assertEquals(HttpStatusCode.Forbidden, client.get("/api/config") { bearer(token) }.status) }
        assertEquals(HttpStatusCode.TooManyRequests, client.get("/api/monitor/summary") { bearer(token) }.status)
    }

    // ── FR-1, FR-6 — the admin's create and revoke ───────────────────────────────────────────────────────────────────

    @Test fun createShowsThePlaintextOnceAndTheListNeverDoes() = rig("admin") { r ->
        val res = client.issue(r, "  Home Assistant  ")
        assertEquals(HttpStatusCode.Created, res.status)
        assertEquals("no-store", res.headers[HttpHeaders.CacheControl])
        val body = json.parseToJsonElement(res.bodyAsText()).jsonObject
        val token = body["token"]!!.jsonPrimitive.content
        assertTrue(token.startsWith("jsm_"))
        assertEquals("Home Assistant", body["monitor_token"]!!.jsonObject["name"]!!.jsonPrimitive.content, "the name is trimmed")
        assertEquals("root", body["monitor_token"]!!.jsonObject["created_by"]!!.jsonPrimitive.content)
        val listed = client.get("/api/settings/monitor-tokens") { admin(r) }
        assertEquals(HttpStatusCode.OK, listed.status)
        assertFalse(token in listed.bodyAsText() || token.drop(4) in listed.bodyAsText(), listed.bodyAsText())
        assertEquals("Home Assistant", json.parseToJsonElement(listed.bodyAsText()).jsonArray.single().jsonObject["name"]!!.jsonPrimitive.content)
        // Several live at once.
        client.issue(r, "Grafana")
        assertEquals(2, r.store.live().size)
    }

    @Test fun theAdminRoutesAreCookieOnlyAndValidateTheName() = rig("admin-guard") { r ->
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/settings/monitor-tokens").status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/settings/monitor-tokens") { contentType(ContentType.Application.Json); setBody("""{"name":"x"}""") }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.delete("/api/settings/monitor-tokens/x").status)
        for (bad in listOf("""{"name":""}""", """{"name":"   "}""", """{}""", """not json""", """{"name":"${"x".repeat(81)}"}""")) {
            val res = client.post("/api/settings/monitor-tokens") { admin(r); contentType(ContentType.Application.Json); setBody(bad) }
            assertEquals(HttpStatusCode.BadRequest, res.status, bad)
        }
        assertEquals(0, r.store.live().size)
        assertEquals(HttpStatusCode.NotFound, client.delete("/api/settings/monitor-tokens/no-such-id") { admin(r) }.status)
    }
}
