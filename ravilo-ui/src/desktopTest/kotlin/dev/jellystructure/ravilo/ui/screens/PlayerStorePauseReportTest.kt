package dev.jellystructure.ravilo.ui.screens

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.seams.PlayerQoeSnapshot
import dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * DEB-8574 (FR-R369-6) — a film player reports a pause or a play the moment it changes. Only the 10 s tick carried it, so a TV that
 * obeyed a phone's pause within a second told the server up to ten seconds later, and the phone's 3 s window ran out first (*Can't
 * reach {TV}* for a command that worked, 5 of 10 presses on a Pixel and a BRAVIA).
 */
class PlayerStorePauseReportTest {
    @Test
    fun `the edge - the first look only seeds, every change after it is one report`() {
        val e = PauseEdge()
        assertFalse(e.changed(false), "the first look is not a change")
        assertFalse(e.changed(false))
        assertTrue(e.changed(true), "a pause")
        assertFalse(e.changed(true), "still paused")
        assertTrue(e.changed(false), "a play")
        val seededPaused = PauseEdge()
        assertFalse(seededPaused.changed(true), "a player that opens paused reports nothing extra")
    }

    private fun HttpExchange.reply(code: Int, body: String) {
        val bytes = body.toByteArray()
        responseHeaders.add("Content-Type", "application/json")
        sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    @Test
    fun `a pause and a play reach the server within a second, long before the 10 s tick`() {
        val progress = CopyOnWriteArrayList<String>()
        val ticket = StreamTicket(
            jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = true,
            hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L,
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val body = ex.requestBody.readBytes().decodeToString()
            when (ex.requestURI.path) {
                "/api/tv/playback/start" -> ex.reply(200, RaviloWireJsonWithDefaults.encodeToString(StreamTicket.serializer(), ticket))
                "/api/tv/playback/progress" -> { progress += body; ex.reply(200, "{}") }
                else -> ex.reply(200, "{}")
            }
        }
        server.start()
        try {
            val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
            val paused = AtomicBoolean(false)
            val states = CopyOnWriteArrayList<PlayerSessionState>()
            val store = PlayerStore(client, boundsStart = false)
            Thread { runBlocking { store.state.collect { states += it } } }.apply { isDaemon = true; start() }
            store.startSession(
                "item-1", positionProvider = { 5_000L }, isPausedProvider = { paused.get() },
                qoeSnapshotProvider = { PlayerQoeSnapshot() }, failedProvider = { false },
            )
            waitFor("Ready") { states.any { it is PlayerSessionState.Ready } }
            Thread.sleep(PAUSE_WATCH_MS * 3)   // the watch has seeded on a playing player
            assertTrue(progress.isEmpty(), "no report before anything changed: $progress")

            paused.set(true)
            waitFor("the pause report", 1_500L) { progress.any { it.contains("\"is_paused\":true") } }
            paused.set(false)
            waitFor("the play report", 1_500L) { progress.size >= 2 }   // the wire leaves a false off: a play is a report without is_paused
            Thread.sleep(PAUSE_WATCH_MS * 3)
            assertEquals(2, progress.size, "one report per change, none for a steady state: $progress")
            assertFalse(progress[1].contains("\"is_paused\":true"), "the second report is the play: ${progress[1]}")
            store.close()
        } finally { server.stop(0) }
    }

    private fun waitFor(what: String, timeoutMs: Long = 10_000L, cond: () -> Boolean) {
        val until = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > until) fail("timed out waiting for $what")
            Thread.sleep(20)
        }
    }
}
