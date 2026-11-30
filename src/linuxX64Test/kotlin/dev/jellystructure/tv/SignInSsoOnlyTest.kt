package dev.jellystructure.tv

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.LoginRateLimiter
import dev.jellystructure.auth.SessionService
import dev.jellystructure.auth.installAuthPlugin
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.server.routes.authRoutes
import dev.jellystructure.server.routes.configureConfigRoutes
import dev.jellystructure.server.routes.tvPasswordRoutes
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
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.uri
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.delete
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-6523 (FR-1, FR-3, FR-4) — `sign_in_sso_only`. The real `/api/tv/login`, `/api/auth/login` and `/api/tv/account/password` handlers behind the
 * real `AuthPlugin`, against a Jellyfin on the loopback that answers every request 401 and records it: with the switch on, nothing may reach it.
 */
private val signInRun = getpid().toString()

class SignInSsoOnlyTest {
    private val cleanup = mutableListOf<String>()
    @AfterTest fun tearDown() { cleanup.forEach { runCatching { platform.posix.remove(it) } } }

    private val wire = Json { ignoreUnknownKeys = true }
    private val loginBody = """{"username":"alice","password":"hunter2","device_id":"tv-1","device_name":"Living room"}"""

    private class Rig(
        val hits: MutableList<String>, val store: ConfigStore, val devices: RaviloDeviceService, val sessions: SessionService,
        val limiter: LoginRateLimiter, val deviceToken: String, val deviceUserToken: String,
    )

    private fun rig(tag: String, ssoOnly: Boolean = true, body: suspend ApplicationTestBuilder.(Rig) -> Unit) = testApplication {
        val hits = mutableListOf<String>()
        val jf = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                route("/{path...}") {
                    get { hits += "GET ${call.request.uri}"; call.respondText("no", status = HttpStatusCode.Unauthorized) }
                    post { hits += "POST ${call.request.uri}"; call.respondText("no", status = HttpStatusCode.Unauthorized) }
                    put { hits += "PUT ${call.request.uri}"; call.respondText("no", status = HttpStatusCode.Unauthorized) }
                    delete { hits += "DELETE ${call.request.uri}"; call.respondText("no", status = HttpStatusCode.Unauthorized) }
                }
            }
        }.start(wait = false)
        val base = "http://127.0.0.1:${jf.engine.resolvedConnectors().first().port}"
        val cfg = "/tmp/jellystructure-test-ssoonly-$tag-$signInRun.toml"
        val dbPath = "/tmp/jellystructure-test-ssoonly-$tag-$signInRun.db"
        cleanup += listOf(cfg, "$cfg.tmp", dbPath, "$dbPath-wal", "$dbPath-shm")
        runCatching { platform.posix.remove(dbPath) }
        val store = ConfigStore(cfg)
        runBlocking {
            store.update(store.current.copy(
                apiKeys = store.current.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "machine-token-$signInRun"),
                signInSsoOnly = ssoOnly,
            ))
        }
        val db = createDatabase(dbPath)
        val devices = RaviloDeviceService(db)
        val sessions = SessionService(db)
        val limiter = LoginRateLimiter()   // the real bucket: five a minute per address, shared by both login routes' own use
        // A device that signed in with a password before the switch went on.
        val (_, token) = devices.loginDevice(
            deviceId = "phone-1", deviceName = "Alice phone", jellyfinUserId = "u-alice", jellyfinUsername = "alice", jellyfinUserToken = "alice-jf-token",
            isAdmin = false, isKids = false,
        )
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            installAuthPlugin(sessions, validateDeviceToken = { t, v, p -> devices.validateDeviceToken(t, v, p) })
            routing {
                route("/api") {
                    tvPasswordRoutes(devices, JellyfinClient(), store, limiter)
                    authRoutes(sessions, JellyfinClient(), store, limiter)
                    get("/tv/ping") { call.respondText("pong") }   // any route behind a device token
                }
            }
        }
        try { body(Rig(hits, store, devices, sessions, limiter, token, "alice-jf-token")) } finally { runCatching { jf.stop(0, 0) } }
    }

    private suspend fun ApplicationTestBuilder.post(path: String, body: String, bearer: String? = null): HttpResponse = client.post(path) {
        header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        header("X-Forwarded-For", "203.0.113.9")
        bearer?.let { header(HttpHeaders.Authorization, "Bearer $it") }
        setBody(body)
    }

    private suspend fun Rig.switchOff() { store.update(store.current.copy(signInSsoOnly = false)) }

    // ── FR-3 ───────────────────────────────────────────────────────────────────────

    @Test fun `a viewer password is refused 403 sso_only never reaches Jellyfin and takes no slot in the login bucket`() = rig("tvlogin") { r ->
        repeat(8) {   // five a minute is the bucket: eight would have been three 429s
            val res = post("/api/tv/login", loginBody)
            assertEquals(HttpStatusCode.Forbidden, res.status)
            assertEquals("""{"reason":"sso_only"}""", res.bodyAsText())
        }
        assertEquals(HttpStatusCode.Forbidden, post("/api/tv/login", "not json").status, "the body is read and dropped, whatever it is")
        assertTrue(r.hits.isEmpty(), "no call to Jellyfin: ${r.hits}")
        r.switchOff()
        val after = post("/api/tv/login", loginBody)
        assertTrue(after.status != HttpStatusCode.TooManyRequests && after.status != HttpStatusCode.Forbidden, "the bucket was never touched: ${after.status}")
        assertEquals(1, r.hits.size, "with the switch off the password goes to Jellyfin as before: ${r.hits}")
    }

    @Test fun `the admins password sign-in is refused the same way`() = rig("authlogin") { r ->
        repeat(8) {
            val res = post("/api/auth/login", """{"username":"admin","password":"hunter2"}""")
            assertEquals(HttpStatusCode.Forbidden, res.status)
            assertEquals("""{"reason":"sso_only"}""", res.bodyAsText())
        }
        assertTrue(r.hits.isEmpty(), "no call to Jellyfin: ${r.hits}")
        r.switchOff()
        val after = post("/api/auth/login", """{"username":"admin","password":"hunter2"}""")
        assertEquals(HttpStatusCode.Unauthorized, after.status, "off: the form's answer, from Jellyfin's refusal, and the bucket still had its slots")
        assertEquals(1, r.hits.size)
    }

    @Test fun `a password change answers managed elsewhere without reading the account`() = rig("pwchange") { r ->
        val res = post("/api/tv/account/password", """{"current_password":"old","new_password":"new"}""", r.deviceToken)
        assertEquals(HttpStatusCode.OK, res.status, res.bodyAsText())
        val o = wire.parseToJsonElement(res.bodyAsText()).jsonObject
        assertFalse(o["ok"]!!.jsonPrimitive.boolean)
        assertTrue(o["managed_elsewhere"]!!.jsonPrimitive.boolean)
        assertTrue(r.hits.isEmpty(), "the account is not read and nothing is relayed: ${r.hits}")
        r.switchOff()
        post("/api/tv/account/password", """{"current_password":"old","new_password":"new"}""", r.deviceToken)
        assertTrue(r.hits.isNotEmpty(), "off: the route reads the account as it did")
    }

    @Test fun `turning the switch on ends no session and a device token from before still answers 200`() = rig("keeps") { r ->
        assertEquals(HttpStatusCode.OK, client.get("/api/tv/ping") { header(HttpHeaders.Authorization, "Bearer ${r.deviceToken}") }.status)
        assertNotNull(r.devices.validateDeviceToken(r.deviceToken), "the row is still there")
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/tv/ping") { header(HttpHeaders.Authorization, "Bearer not-a-token") }.status, "control: a bad token is still refused")
        val admin = r.sessions.create("u-admin", "admin", "admin-jf-token")
        assertNotNull(r.sessions.validate(admin), "an admin session made before the switch keeps working")
    }

    // ── FR-4 ───────────────────────────────────────────────────────────────────────

    @Test fun `every account reads as managed elsewhere while the switch is on and its own answer returns when it goes off`() {
        val dbPath = "/tmp/jellystructure-test-ssoonly-cfg-$signInRun.db"
        cleanup += listOf(dbPath, "$dbPath-wal", "$dbPath-shm")
        val db = createDatabase(dbPath)
        var on = false
        val svc = RaviloConfigService(db, passwordManagedFor = { false }, passwordPage = { "https://account.example.org/p" }, signInSsoOnly = { on })
        val local = svc.getConfig("u-local")
        assertFalse(local.passwordManagedElsewhere); assertNull(local.passwordChangeUrl)
        on = true
        val managed = svc.getConfig("u-local")
        assertTrue(managed.passwordManagedElsewhere, "a local account too")
        assertEquals("https://account.example.org/p", managed.passwordChangeUrl, "the page follows DEB-1854 FR-5's rule")
        on = false
        assertFalse(svc.getConfig("u-local").passwordManagedElsewhere)
        assertFalse(RaviloConfigService(db, passwordManagedFor = { false }).getConfig("u-local").passwordManagedElsewhere, "no wiring, no change")
    }

    // ── FR-1 ───────────────────────────────────────────────────────────────────────

    private fun save(
        stored: Boolean, providers: List<String>, body: String,
        check: suspend (status: HttpStatusCode, text: String, store: ConfigStore) -> Unit,
    ) = testApplication {
        val path = "/tmp/jellystructure-test-ssoonly-save-$signInRun.toml"
        cleanup += listOf(path, "$path.tmp")
        runCatching { platform.posix.remove(path) }
        val store = ConfigStore(path).also { s -> runBlocking { s.load(); s.update(s.current.copy(signInSsoOnly = stored)) } }
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            routing { route("/api") { configureConfigRoutes(store, effectiveScanThreads = 4, ssoProviders = { providers }) } }
        }
        val r = client.put("/api/config") { header(HttpHeaders.ContentType, ContentType.Application.Json.toString()); setBody(body) }
        check(r.status, r.bodyAsText(), store)
    }

    private fun config(on: Boolean, schedule: String = "") = """{"public_url":"","scan_schedule":"$schedule","sign_in_sso_only":$on}"""

    @Test fun `a save that turns it on is refused while the provider list is empty`() = save(false, emptyList(), config(true)) { status, text, store ->
        assertEquals(HttpStatusCode.BadRequest, status)
        assertTrue("sign_in_sso_only" in text && "No single sign-on is set up on this server, so nobody could sign in." in text, text)
        assertFalse(store.current.signInSsoOnly)
        assertFalse(store.signInSsoOnly)
    }

    @Test fun `a save that turns it on is accepted when a provider is listed`() = save(false, listOf("Harbour ID"), config(true)) { status, _, store ->
        assertEquals(HttpStatusCode.NoContent, status)
        assertTrue(store.signInSsoOnly)
    }

    @Test fun `turning it off is never refused and a save that leaves it on while the provider is down still saves`() {
        save(true, emptyList(), config(false)) { status, _, store ->
            assertEquals(HttpStatusCode.NoContent, status); assertFalse(store.signInSsoOnly)
        }
        save(true, emptyList(), config(true, schedule = "")) { status, text, store ->
            assertEquals(HttpStatusCode.NoContent, status, text); assertTrue(store.signInSsoOnly)
        }
    }

    @Test fun `a load never refuses it and an absent key is off`() = runBlocking {
        val path = "/tmp/jellystructure-test-ssoonly-load-$signInRun.toml"
        cleanup += listOf(path, "$path.tmp")
        runCatching { platform.posix.remove(path) }
        assertFalse(ConfigStore(path).also { it.load() }.signInSsoOnly, "a fresh install is off")
        ConfigStore(path).also { it.load(); it.update(it.current.copy(signInSsoOnly = true)) }
        assertTrue(ConfigStore(path).also { it.load() }.signInSsoOnly, "on, with no provider anywhere, loads as on")
    }
}
