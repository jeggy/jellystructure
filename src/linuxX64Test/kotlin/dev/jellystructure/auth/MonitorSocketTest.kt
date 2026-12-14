package dev.jellystructure.auth

import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.AdminSessionRow
import dev.jellystructure.model.MonitorScan
import dev.jellystructure.model.MonitorServer
import dev.jellystructure.monitor.MONITOR_CLOSE_REVOKED
import dev.jellystructure.monitor.MonitorHub
import dev.jellystructure.monitor.MonitorSources
import dev.jellystructure.server.routes.monitorRoutes
import dev.jellystructure.server.routes.monitorTokenManagementRoutes
import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets as ServerWebSockets
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * DEB-8533 (FR-2, FR-5, FR-12–FR-14) — the monitor's three routes behind the **real** `AuthPlugin`, on a real socket: the summary
 * and the sessions as JSON, the snapshot as a socket's first frame, the 5th socket of a token refused with 429 before the upgrade,
 * and a revoke closing the open socket with 4401 within a second. The state itself is in [dev.jellystructure.monitor.MonitorTest].
 */
class MonitorSocketTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun row(id: String, owner: String, positionMs: Long) = AdminSessionRow(
        id = id, revision = 1, ownerId = "u-$owner", ownerName = owner, kind = "film", title = "A Film", targetKind = "app", targetId = "dev-$id", targetName = "Stue TV",
        targetIcon = "tv", state = "playing", positionMs = positionMs, durationMs = 1_000_000, createdAt = 1_000,
    )

    private fun rig(tag: String, body: suspend (port: Int, client: HttpClient, store: MonitorTokenStore, cookie: String, hub: MonitorHub) -> Unit) = runBlocking {
        val path = "/tmp/jellystructure-test-monitor-socket-$tag-${getpid()}.db"
        val db = createDatabase(path)
        val store = MonitorTokenStore(db) { dev.jellystructure.nowEpochSec() }
        val sessions = SessionService(db)
        val cookie = sessions.create("u-root", "root", "jf-token")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val hub = MonitorHub(
            scope,
            MonitorSources(ravilo = { listOf(row("s1", "Anna", 250_000)) }, server = { MonitorServer("ok", "1.0", "12.1", true) }, scan = { MonitorScan(false) }),
            windowMs = 100, minRefreshMs = 0, tickMs = 60_000,
        )
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            install(ServerWebSockets)
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            installAuthPlugin(sessions, validateMonitorToken = { store.validate(it) }, monitorLimiter = LoginRateLimiter(maxAttempts = 60), monitorSocketsFull = { hub.socketsFull(it) })
            routing {
                route("/api") {
                    monitorTokenManagementRoutes(store, hub)
                    monitorRoutes(hub)
                }
            }
        }.start(wait = false)
        val port = server.engine.resolvedConnectors().first().port
        val client = HttpClient(Curl) { install(WebSockets) }
        try {
            withTimeout(60_000) { body(port, client, store, cookie, hub) }
        } finally {
            client.close()
            server.stop(100, 500)
            scope.cancel()
            dev.jellystructure.db.closeLastDatabaseForTests()
            for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$path$suffix") }
        }
    }

    private suspend fun openSocket(client: HttpClient, port: Int, token: String) =
        client.webSocketSession("ws://127.0.0.1:$port/api/monitor/events") { header(HttpHeaders.Authorization, "Bearer $token") }

    @Test fun theSummaryAndSessionsRoutesAnswerAndTheSocketsFirstFrameIsASnapshot() = rig("routes") { port, client, store, _, _ ->
        val token = store.issue("HA", "root").token
        val summary = client.get("http://127.0.0.1:$port/api/monitor/summary") { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.OK, summary.status)
        val s = json.parseToJsonElement(summary.bodyAsText()).jsonObject
        assertEquals("1", s["ravilo_playing"]!!.jsonPrimitive.content)
        assertEquals("ok", s["server"]!!.jsonObject["status"]!!.jsonPrimitive.content)
        assertTrue("\"next_run\":null" in summary.bodyAsText(), "a null is written as null")

        val sessions = client.get("http://127.0.0.1:$port/api/monitor/sessions") { header(HttpHeaders.Authorization, "Bearer $token") }
        val sess = json.parseToJsonElement(sessions.bodyAsText()).jsonObject
        assertEquals("250000", sess["sessions"]!!.toString().substringAfter("\"position_ms\":").substringBefore(","))
        assertEquals("25", sess["sessions"]!!.toString().substringAfter("\"progress_pct\":").substringBefore(","))

        val ws = openSocket(client, port, token)
        val first = json.parseToJsonElement((withTimeout(5_000) { ws.incoming.receive() } as Frame.Text).readText()).jsonObject
        assertEquals("snapshot", first["type"]!!.jsonPrimitive.content)
        assertEquals("Anna", first["sessions"]!!.toString().substringAfter("\"user\":\"").substringBefore("\""))
        assertFalse("position_ms" in first.toString(), "a frame never carries an exact position")
        ws.close()
    }

    @Test fun theFifthSocketOfATokenIsRefusedWith429BeforeTheUpgrade() = rig("limit") { port, client, store, _, _ ->
        val token = store.issue("HA", "root").token
        val open = (1..4).map { openSocket(client, port, token) }
        for (ws in open) withTimeout(5_000) { ws.incoming.receive() }   // all four are in: each got its snapshot
        val fifth = client.get("http://127.0.0.1:$port/api/monitor/events") { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.TooManyRequests, fifth.status)
        assertTrue("monitor_socket_limit" in fifth.bodyAsText())
        val refused = runCatching { openSocket(client, port, token) }
        assertTrue(refused.isFailure, "the upgrade of the 5th socket does not happen")
        // Another token has its own four, and one closing frees a slot.
        val other = store.issue("Other", "root").token
        assertNotNull(openSocket(client, port, other))
        open.first().close()
        var freed = false
        repeat(40) { if (!freed) { freed = runCatching { openSocket(client, port, token) }.isSuccess; if (!freed) kotlinx.coroutines.delay(100) } }
        assertTrue(freed, "a closed socket frees its slot")
        for (ws in open.drop(1)) ws.close()
    }

    @Test fun revokingATokenClosesItsOpenSocketWith4401WithinASecond() = rig("revoke") { port, client, store, cookie, _ ->
        val token = store.issue("HA", "root").token
        val id = store.live().single().id
        val ws = openSocket(client, port, token)
        withTimeout(5_000) { ws.incoming.receive() }   // the snapshot
        val mark = TimeSource.Monotonic.markNow()
        assertEquals(HttpStatusCode.OK, client.delete("http://127.0.0.1:$port/api/settings/monitor-tokens/$id") { header(HttpHeaders.Cookie, "js_session=$cookie") }.status)
        val reason = withTimeoutOrNull(1_500) { ws.closeReason.await() }
        assertNotNull(reason, "the socket closed")
        assertEquals(MONITOR_CLOSE_REVOKED, reason.code)
        assertTrue(mark.elapsedNow().inWholeMilliseconds < 1_000, "closed in ${mark.elapsedNow()}")
        val after = client.get("http://127.0.0.1:$port/api/monitor/summary") { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.Unauthorized, after.status)
    }
}
