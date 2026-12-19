package dev.jellystructure.server

import dev.jellystructure.auth.SessionService
import dev.jellystructure.auth.installAuthPlugin
import dev.jellystructure.db.createDatabase
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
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
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import platform.posix.getpid

/**
 * Phase 247 (FR-247-3, FR-247-4, FR-247-5, FR-247-6) — the CORS policies, wired by `installCorsPolicies` exactly as Server.kt
 * wires them, over routes registered the way Server.kt registers them (flat `"/tv/…"` paths under `route("/api")`,
 * after the policies). A Tizen widget's handshake (10.0, 5.0) carries `Origin: file://` and a 5.0 POST carries
 * `Origin: null` (measured on the 5.0 emulator, DEB-4721); `file://` must reach the token-only routes, `null` only
 * `/api/tv` minus the admin and password routes, plus `/api/remote` (FR-247-6, DEB-5129), and neither anything else. (WebSockets cannot run in a native test
 * client, so the events route answers a plain GET here; the handshake itself is asserted against the real binary in
 * `tests/e2e/ravilo-screen-cors.spec.ts`.)
 */
class CorsPolicyTest {
    private val devOrigin = "localhost:8080"
    private val dbPath = "/tmp/jellystructure-test-cors-${getpid()}.db"

    @AfterTest fun tearDown() {
        listOf(dbPath, "$dbPath-wal", "$dbPath-shm").forEach { runCatching { platform.posix.remove(it) } }
    }

    // What FR-247-5 and FR-247-6 admit `null` on, and what it admits `file://` on.
    private val nullPosts = listOf("/api/tv/signin/code", "/api/tv/playback/start", "/api/remote/play")
    private val passwordPosts = listOf("/api/tv/login", "/api/tv/account/password")
    private val filePosts = nullPosts + passwordPosts
    private val cookiePosts = listOf("/api/tv/admin/config", "/api/auth/login", "/api/scan/cancel")

    private fun ApplicationTestBuilder.wired() = application {
        routing {
            installCorsPolicies(listOf(devOrigin))
            route("/api") {
                post("/tv/login") { call.respondText("login") }
                post("/tv/account/password") { call.respondText("password") }
                post("/tv/signin/code") { call.respondText("code") }
                post("/tv/playback/start") { call.respondText("start") }
                post("/tv/admin/config") { call.respondText("admin") }
                post("/remote/play") { call.respondText("play") }
                post("/auth/login") { call.respondText("auth") }
                post("/scan/cancel") { call.respondText("scan") }
                get("/tv/home") { call.respondText("home") }
            }
            route("/api/tv/events") { get { call.respondText("events") } }
            get("/ws") { call.respondText("admin socket") }
        }
    }

    private suspend fun ApplicationTestBuilder.post(path: String, origin: String): HttpResponse =
        client.post(path) { header(HttpHeaders.Origin, origin) }

    private suspend fun ApplicationTestBuilder.assertAdmitted(r: HttpResponse, origin: String, what: String) {
        assertEquals(200, r.status.value, what)
        assertEquals(origin, r.headers[HttpHeaders.AccessControlAllowOrigin], what)
    }

    private fun assertRefused(r: HttpResponse, what: String) {
        assertEquals(403, r.status.value, what)
        assertNull(r.headers[HttpHeaders.AccessControlAllowOrigin], what)
    }

    @Test
    fun `the widget origin reaches every token-only route including the events handshake`() = testApplication {
        wired()
        for (path in filePosts) assertAdmitted(post(path, TIZEN_WIDGET_ORIGIN), TIZEN_WIDGET_ORIGIN, path)
        for (path in listOf("/api/tv/events", "/api/tv/home")) {
            assertAdmitted(client.get(path) { header(HttpHeaders.Origin, TIZEN_WIDGET_ORIGIN) }, TIZEN_WIDGET_ORIGIN, path)
        }
    }

    @Test
    fun `the widget origin is refused on the admin routes the socket and every cookie route`() = testApplication {
        wired()
        for (path in cookiePosts) assertRefused(post(path, TIZEN_WIDGET_ORIGIN), path)
        assertRefused(client.get("/ws") { header(HttpHeaders.Origin, TIZEN_WIDGET_ORIGIN) }, "/ws")
    }

    @Test
    fun `null reaches the token-only TV and remote routes and the events handshake and nothing else`() = testApplication {
        wired()
        for (path in nullPosts) assertAdmitted(post(path, "null"), "null", "null $path")
        for (path in listOf("/api/tv/events", "/api/tv/home")) {
            assertAdmitted(client.get(path) { header(HttpHeaders.Origin, "null") }, "null", "null $path")
        }
        for (path in passwordPosts + cookiePosts) assertRefused(post(path, "null"), "null $path")
        assertRefused(client.get("/ws") { header(HttpHeaders.Origin, "null") }, "null /ws")
    }

    // The admin SPA and Ravilo Web call their own server, and a browser puts the page's own origin on a same-origin POST.
    @Test
    fun `a same-origin request is never refused by a policy`() = testApplication {
        wired()
        for (path in filePosts + cookiePosts) assertEquals(200, post(path, "http://localhost").status.value, path)
        for (path in listOf("/api/tv/events", "/ws", "/api/tv/home")) {
            assertEquals(200, client.get(path) { header(HttpHeaders.Origin, "http://localhost") }.status.value, path)
        }
    }

    // What a browser really sends before a JSON POST with custom headers (the e2e screen is a listed cross-origin page).
    @Test
    fun `a browser preflight with request headers from a listed origin is answered on every route`() = testApplication {
        wired()
        for (path in filePosts + cookiePosts + "/api/tv/home") {
            val r = client.options(path) {
                header(HttpHeaders.Origin, "http://$devOrigin")
                header(HttpHeaders.AccessControlRequestMethod, "POST")
                header(HttpHeaders.AccessControlRequestHeaders, "content-type,authorization,x-ravilo-platform,x-ravilo-version")
            }
            assertEquals(200, r.status.value, path)
            assertEquals("http://$devOrigin", r.headers[HttpHeaders.AccessControlAllowOrigin], path)
            assertEquals("true", r.headers[HttpHeaders.AccessControlAllowCredentials], path)
        }
    }

    @Test
    fun `a foreign origin reaches nothing`() = testApplication {
        wired()
        for (origin in listOf("https://evil.example.com", "file://evil")) {
            for (path in filePosts + cookiePosts) assertRefused(post(path, origin), "$origin $path")
            for (path in listOf("/api/tv/events", "/ws", "/api/tv/home")) {
                assertRefused(client.get(path) { header(HttpHeaders.Origin, origin) }, "$origin $path")
            }
        }
    }

    @Test
    fun `an allow-listed dev origin still reaches every route because each widget policy restates the shared one`() = testApplication {
        wired()
        for (path in filePosts + cookiePosts) assertAdmitted(post(path, "http://$devOrigin"), "http://$devOrigin", path)
        for (path in listOf("/api/tv/events", "/ws", "/api/tv/home")) {
            assertAdmitted(client.get(path) { header(HttpHeaders.Origin, "http://$devOrigin") }, "http://$devOrigin", path)
        }
    }

    @Test
    fun `a preflight from a foreign origin is refused and the widget origins are answered only where admitted`() = testApplication {
        wired()
        suspend fun preflight(path: String, origin: String) = client.options(path) {
            header(HttpHeaders.Origin, origin)
            header(HttpHeaders.AccessControlRequestMethod, "POST")
        }
        assertEquals(403, preflight("/api/tv/home", "https://evil.example.com").status.value)
        assertEquals(200, preflight("/api/tv/home", "http://$devOrigin").status.value)
        assertEquals(200, preflight("/api/tv/signin/code", "null").status.value)
        assertEquals(200, preflight("/api/tv/login", TIZEN_WIDGET_ORIGIN).status.value)
        assertEquals(403, preflight("/api/tv/login", "null").status.value)
        assertEquals(403, preflight("/api/tv/admin/config", TIZEN_WIDGET_ORIGIN).status.value)
    }

    /**
     * FR-247-5's condition, pinned: `null` is admitted only where a cookie is no credential. Real AuthPlugin, a real
     * admin session, and the same routes as above — a request carrying only that cookie must be answered exactly as
     * one carrying nothing (401 on a device-token route, the anonymous answer on an open path), never as a signed-in
     * admin. A route added under `/api/tv` that starts reading `js_session` breaks this test.
     */
    @Test
    fun `a cookie alone is no credential on any route that admits null`() = testApplication {
        val db = createDatabase(dbPath)
        val sessions = SessionService(db)
        val cookie = "js_session=" + sessions.create("u-admin", "admin", "admin-jf-token")
        application {
            install(ContentNegotiation) { json() }   // AuthPlugin answers 401 with a JSON map
            installAuthPlugin(sessions, validateDeviceToken = { _, _, _ -> null })
            routing {
                installCorsPolicies(listOf(devOrigin))
                route("/api") {
                    post("/tv/signin/code") { call.respondText("anonymous") }
                    post("/tv/playback/start") { call.respondText("start") }
                    post("/remote/play") { call.respondText("play") }
                    get("/tv/home") { call.respondText("home") }
                }
                route("/api/tv/events") { get { call.respondText("events") } }
            }
        }
        for (path in nullPosts + "/api/tv/home") {
            suspend fun ask(withCookie: Boolean) = if (path == "/api/tv/home") {
                client.get(path) { header(HttpHeaders.Origin, "null"); if (withCookie) header(HttpHeaders.Cookie, cookie) }
            } else {
                client.post(path) { header(HttpHeaders.Origin, "null"); if (withCookie) header(HttpHeaders.Cookie, cookie) }
            }
            val bare = ask(false); val withCookie = ask(true)
            assertEquals(bare.status.value, withCookie.status.value, path)
            assertEquals(bare.bodyAsText(), withCookie.bodyAsText(), path)
        }
        for (path in listOf("/api/tv/playback/start", "/api/remote/play")) {
            val r = client.post(path) { header(HttpHeaders.Origin, "null"); header(HttpHeaders.Cookie, cookie) }
            assertEquals(401, r.status.value, path)
        }
    }
    /**
     * DEB-6700 (DEB-5835 FR-1) — AuthPlugin answers a refusal before routing, so the route-scoped CORS plugins never see it. A
     * browser that is not shown the 401 reads `net::ERR_FAILED` as "can't reach the server" and Ravilo Web never offers Sign in.
     * Every refusal AuthPlugin sends carries the headers its route's policy would have sent, and only for an origin that policy admits.
     */
    @Test
    fun `an auth refusal carries the CORS headers of the policy its route would have applied`() = testApplication {
        val db = createDatabase(dbPath)
        application {
            install(ContentNegotiation) { json() }
            installAuthPlugin(SessionService(db), validateDeviceToken = { _, _, _ -> null }, corsOriginFor = { path, origin -> admittedCorsOrigin(path, origin, listOf(devOrigin)) })
            routing {
                installCorsPolicies(listOf(devOrigin))
                route("/api") { get("/tv/home") { call.respondText("home") } }
            }
        }
        val listed = "http://$devOrigin"
        // 401 on a device-token route, a bad bearer, the origin the Ravilo Web page is served from.
        val tv = client.get("/api/tv/home") { header(HttpHeaders.Origin, listed); header(HttpHeaders.Authorization, "Bearer x") }
        assertEquals(401, tv.status.value)
        assertEquals(listed, tv.headers[HttpHeaders.AccessControlAllowOrigin])
        assertEquals("true", tv.headers[HttpHeaders.AccessControlAllowCredentials])
        // The remote and cookie-session refusals, the three other 401 branches.
        for (path in listOf("/api/remote/play", "/api/tv/admin/config", "/api/scan/cancel")) {
            val r = client.post(path) { header(HttpHeaders.Origin, listed) }
            assertEquals(401, r.status.value, path)
            assertEquals(listed, r.headers[HttpHeaders.AccessControlAllowOrigin], path)
        }
        // An origin the policy refuses is told nothing; `null` is admitted on the device-token route only.
        val foreign = client.get("/api/tv/home") { header(HttpHeaders.Origin, "https://evil.example.com") }
        assertEquals(401, foreign.status.value)
        assertNull(foreign.headers[HttpHeaders.AccessControlAllowOrigin])
        assertEquals("null", client.get("/api/tv/home") { header(HttpHeaders.Origin, "null") }.headers[HttpHeaders.AccessControlAllowOrigin])
        assertNull(client.post("/api/tv/admin/config") { header(HttpHeaders.Origin, "null") }.headers[HttpHeaders.AccessControlAllowOrigin])
        assertNull(client.get("/api/tv/home").headers[HttpHeaders.AccessControlAllowOrigin])
    }

    // DEB-9214 (a-samsung-tv-takes-its-app-from-the-server FR-2) — /screen/** is public and read-only: it admits `null` and `file://` for GET and no more.
    // The route's own behaviour (files, header, exposed header, no credentials) is ScreenBuildRoutesTest's; here the policy table is held against the shared one.
    @Test
    fun `the screen route admits null and the widget origin for GET only and never over a cookie route`() = testApplication {
        application {
            routing {
                installCorsPolicies(listOf(devOrigin))
                get("/screen/manifest.json") { call.respondText("manifest") }
                post("/api/auth/login") { call.respondText("auth") }
            }
        }
        for (origin in listOf("null", TIZEN_WIDGET_ORIGIN)) {
            assertAdmitted(client.get("/screen/manifest.json") { header(HttpHeaders.Origin, origin) }, origin, "$origin /screen")
            assertNull(client.get("/screen/manifest.json") { header(HttpHeaders.Origin, origin) }.headers[HttpHeaders.AccessControlAllowCredentials], "$origin /screen credentials")
            assertEquals(403, client.options("/screen/manifest.json") { header(HttpHeaders.Origin, origin); header(HttpHeaders.AccessControlRequestMethod, "PUT") }.status.value, "$origin PUT /screen")
            assertRefused(post("/api/auth/login", origin), "$origin /api/auth/login")
        }
        assertRefused(client.get("/screen/manifest.json") { header(HttpHeaders.Origin, "https://evil.example.com") }, "foreign /screen")
        assertEquals("http://$devOrigin", client.get("/screen/manifest.json") { header(HttpHeaders.Origin, "http://$devOrigin") }.headers[HttpHeaders.AccessControlAllowOrigin])
    }

    /** The refusal's origin test is a restatement of the installed policies; this keeps the two from drifting. */
    @Test
    fun `the refusal origin test agrees with the installed policies on every route and origin`() = testApplication {
        wired()
        val origins = listOf("http://$devOrigin", "https://$devOrigin", "http://other:1", TIZEN_WIDGET_ORIGIN, OPAQUE_ORIGIN, "file://evil", "https://evil.example.com")
        val paths = filePosts + cookiePosts + listOf("/api/tv/events", "/api/tv/home", "/ws")
        for (path in paths) for (origin in origins) {
            val r = if (path in filePosts + cookiePosts) post(path, origin) else client.get(path) { header(HttpHeaders.Origin, origin) }
            assertEquals(r.headers[HttpHeaders.AccessControlAllowOrigin], admittedCorsOrigin(path, origin, listOf(devOrigin)), "$origin $path")
        }
    }
}
