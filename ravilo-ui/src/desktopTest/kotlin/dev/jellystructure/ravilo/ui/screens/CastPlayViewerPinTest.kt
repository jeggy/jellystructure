package dev.jellystructure.ravilo.ui.screens

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.seams.PlayerQoeSnapshot
import dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * DEB-8770 (FR-R266-4a, FR-R266-4b) — acceptance 9–11 of R266: a cast's play is the casting viewer's from its first report to its last,
 * and a press on the picker a cast replaced does nothing. A real HTTP server records the bearer each request carried.
 */
class CastPlayViewerPinTest {
    private val anna = LocalSession("u-anna", "Anna", "tok-anna", isAdmin = false)
    private val olivar = LocalSession("u-olivar", "Olivar", "tok-olivar", isAdmin = false)

    private class Seen(val path: String, val bearer: String?)

    private fun HttpExchange.reply(code: Int, body: String) {
        val bytes = body.toByteArray()
        responseHeaders.add("Content-Type", "application/json")
        sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private fun withServer(seen: CopyOnWriteArrayList<Seen>, body: (base: String) -> Unit) {
        val ticket = StreamTicket(
            jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = true,
            hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L,
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            ex.requestBody.readBytes()
            seen += Seen(ex.requestURI.path, ex.requestHeaders.getFirst("Authorization"))
            when (ex.requestURI.path) {
                "/api/tv/playback/start" -> ex.reply(200, RaviloWireJsonWithDefaults.encodeToString(StreamTicket.serializer(), ticket))
                else -> ex.reply(200, "{}")
            }
        }
        server.start()
        try { body("http://127.0.0.1:${server.address.port}") } finally { server.stop(0) }
    }

    /** The TV is on [olivar]; a cast from [anna] plays and closes; the switch back runs the moment the player leaves the top, ahead of the stop. */
    private fun castPlay(base: String, pinned: Boolean, seen: CopyOnWriteArrayList<Seen>): PlayerStore {
        var active = anna   // the cast's switch put the casting viewer here
        val activeClient = TvApiClient(HttpClient(OkHttp), base, { active.deviceToken }, platform = "tv")
        val api = if (pinned) pinnedViewerApi(activeClient, anna, noViewerToken = { null }, held = { listOf(anna, olivar) }) else activeClient
        val store = PlayerStore(api, boundsStart = false, viewerUserId = if (pinned) anna.userId else null)
        store.startSession(
            "item-1", positionProvider = { 5_000L }, isPausedProvider = { false },
            qoeSnapshotProvider = { PlayerQoeSnapshot() }, failedProvider = { false },
        )
        waitFor("the start") { seen.any { it.path == "/api/tv/playback/start" } }
        active = olivar   // FR-R266-4's switch back (or a press that landed): the TV's own profile is active again
        store.close()
        waitFor("the stop") { seen.any { it.path == "/api/tv/playback/stop" } }
        return store
    }

    @Test
    fun `without a pin the stop of a cast goes out under the profile the switch back made active - the case this fixes`() {
        val seen = CopyOnWriteArrayList<Seen>()
        withServer(seen) { base -> castPlay(base, pinned = false, seen = seen) }
        assertEquals("Bearer tok-anna", seen.first { it.path == "/api/tv/playback/start" }.bearer)
        assertEquals("Bearer tok-olivar", seen.first { it.path == "/api/tv/playback/stop" }.bearer, "the unpinned stop is the other profile's")
    }

    @Test
    fun `acceptance 9 - B active, cast from A, close - start and stop both go under A`() {
        val seen = CopyOnWriteArrayList<Seen>()
        withServer(seen) { base -> castPlay(base, pinned = true, seen = seen) }
        val plays = seen.filter { it.path.startsWith("/api/tv/playback/") }
        assertTrue(plays.size >= 2, "a start and a stop: ${plays.map { it.path }}")
        assertTrue(plays.all { it.bearer == "Bearer tok-anna" }, "every report is the casting viewer's: ${plays.map { it.path + " " + it.bearer }}")
    }

    @Test
    fun `the pin follows the viewer's own renewed token and never the active profile's`() {
        val renewed = anna.copy(deviceToken = "tok-anna-2")
        assertEquals("tok-anna-2", viewerDeviceToken(anna, listOf(olivar, renewed), noViewerToken = "legacy"))
        assertEquals("tok-anna", viewerDeviceToken(anna, listOf(olivar), noViewerToken = "legacy"), "a session no longer held: the token it was opened with")
        assertEquals("legacy", viewerDeviceToken(null, listOf(olivar), noViewerToken = "legacy"), "nobody active when it opened")
    }

    @Test
    fun `acceptance 10 - a press on the picker after the cast took the screen changes nothing`() {
        var topIsPicker = true
        val calls = mutableListOf<String>()
        topIsPicker = false   // the cast's switch has run and its player is on top
        val acted = chooseProfile({ topIsPicker }, { calls += "setActive" }) { calls += "push Home" }
        assertFalse(acted)
        assertEquals(emptyList(), calls, "no switch, no Home over the cast's player")
    }

    @Test
    fun `acceptance 11 - a press before the LOAD's switch is acted on, and is the profile the cast switches back to`() {
        val calls = mutableListOf<String>()
        val acted = chooseProfile({ true }, { calls += "setActive B" }) { calls += "push Home B" }
        assertTrue(acted)
        assertEquals(listOf("setActive B", "push Home B"), calls)
    }

    private fun waitFor(what: String, timeoutMs: Long = 10_000L, cond: () -> Boolean) {
        val until = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > until) fail("timed out waiting for $what")
            Thread.sleep(20)
        }
    }
}
