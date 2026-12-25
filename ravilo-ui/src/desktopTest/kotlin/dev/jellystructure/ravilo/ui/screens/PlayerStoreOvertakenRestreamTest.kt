package dev.jellystructure.ravilo.ui.screens

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * DEB-10617 (FR-R237-9) — a restream the viewer overtook is not a failure: it writes no `Error`, no `Ready` of its own and arms no
 * failure watch; only the newest restream decides the state. A restream that really fails is still FR-R237-1's error. Run against a
 * real HTTP server whose answers the test holds and releases, as DEB-10566's held-card test does.
 */
class PlayerStoreOvertakenRestreamTest {
    private val ticket = StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = false,
        hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L, encoder = "ours", adaptive = true, startVariantBps = 8_000_000L,
    )
    private val ticketJson = RaviloWireJsonWithDefaults.encodeToString(StreamTicket.serializer(), ticket)

    private class Rig(val client: TvApiClient) {
        /** Restream requests that reached the server. */
        val arrivals = AtomicInteger(0)
        val tickets = AtomicInteger(0)
        /** Arrival number (1 = the first restream) to the latch that holds its answer until the test counts it down. */
        val holds = ConcurrentHashMap<Int, CountDownLatch>()
        val failNext = AtomicInteger(0)
    }

    private fun HttpExchange.reply(code: Int, body: String, type: String = "application/json") {
        val bytes = body.toByteArray()
        responseHeaders.add("Content-Type", type)
        try {
            sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            responseBody.use { it.write(bytes) }
        } catch (_: java.io.IOException) { /* the client gave up on a held answer: that is the case under test */ }
    }

    private fun <T> withRig(block: (Rig) -> T): T {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }   // a held answer must not hold the next request
        val base = "http://127.0.0.1:${server.address.port}"
        lateinit var rig: Rig
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            ex.requestBody.readBytes()
            when {
                path == "/api/tv/playback/start" -> ex.reply(200, ticketJson.replace("master.m3u8", "master.m3u8?s=${rig.tickets.incrementAndGet()}"))
                path == "/api/tv/playback/restream" -> {
                    val n = rig.arrivals.incrementAndGet()
                    val s = rig.tickets.incrementAndGet()   // numbered on arrival, so the held first restream is s=2 and the second s=3
                    rig.holds[n]?.await(10, TimeUnit.SECONDS)
                    if (rig.failNext.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) ex.reply(500, "{}")
                    else ex.reply(200, ticketJson.replace("master.m3u8", "master.m3u8?s=$s"))
                }
                path.endsWith("master.m3u8") -> ex.reply(200, "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=8000000\nv0/index.m3u8\n", "application/vnd.apple.mpegurl")
                path.endsWith("index.m3u8") -> ex.reply(200, "#EXTM3U\n#EXTINF:4.0,\nseg0.ts\n#EXTINF:4.0,\nseg1.ts\n", "application/vnd.apple.mpegurl")
                path.endsWith(".ts") -> ex.reply(200, "x", "video/mp2t")
                else -> ex.reply(200, "{}")
            }
        }
        server.start()
        try {
            rig = Rig(TvApiClient(HttpClient(OkHttp), base, { "token" }, platform = "tv"))
            return block(rig)
        } finally { server.stop(0) }
    }

    private fun waitFor(what: String, timeoutMs: Long = 10_000L, cond: () -> Boolean) {
        val until = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > until) fail("timed out waiting for $what")
            Thread.sleep(20)
        }
    }

    private fun readyTicket(states: List<PlayerSessionState>, n: Int): Boolean =
        (states.lastOrNull() as? PlayerSessionState.Ready)?.ticket?.hlsUrl?.endsWith("s=$n") == true

    private fun start(rig: Rig, states: MutableList<PlayerSessionState>): PlayerStore {
        val store = PlayerStore(rig.client, replacementRetryMs = listOf(20L, 20L, 20L, 20L), unseenReplacements = true)
        Thread { runBlocking { store.state.collect { states += it } } }.apply { isDaemon = true; start() }
        store.startSession(
            "item-1", positionProvider = { 60_000L }, isPausedProvider = { false }, failedProvider = { false },
            watchProvider = { PlayerWatch(60_000L, wantsToPlay = true, waiting = false, firstFrame = true, bufferedAheadMs = 20_000L) },
        )
        waitFor("the first Ready") { states.any { it is PlayerSessionState.Ready } }
        Thread.sleep(700)   // the failure watch has seen the flag clear (FailureLatch)
        return store
    }

    @Test
    fun `a restream the viewer overtook writes no Error and the newer one decides the state`() = withRig { rig ->
        val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, states)
        val releaseA = CountDownLatch(1)
        val releaseB = CountDownLatch(1)
        rig.holds[1] = releaseA
        rig.holds[2] = releaseB

        store.restreamWithSub("item-1", -1, 61_000L, audioStreamIndex = 2)               // A: an audio pick, held at the server
        waitFor("A at the server") { rig.arrivals.get() == 1 }
        store.restreamWithSub("item-1", 6, 62_000L, audioStreamIndex = 2)                // B: a burn-in overtakes it, also held
        waitFor("B at the server") { rig.arrivals.get() == 2 }
        Thread.sleep(300)   // A was cancelled when B was asked for: the old code wrote Error here
        assertTrue(states.none { it is PlayerSessionState.Error }, "no Error for the overtaken restream: $states")
        assertTrue(states.last() is PlayerSessionState.Loading, "B is loading: ${states.last()}")

        releaseA.countDown()
        releaseB.countDown()
        waitFor("B's own Ready") { readyTicket(states, 3) }
        Thread.sleep(300)
        assertTrue(states.none { it is PlayerSessionState.Error }, "still no Error once A's answer is released: $states")
        assertTrue(readyTicket(states, 3), "the last word is B's ticket: ${states.last()}")
        assertTrue(states.none { (it as? PlayerSessionState.Ready)?.ticket?.hlsUrl?.endsWith("s=2") == true }, "no Ready of its own for A: $states")
        store.close()
    }

    @Test
    fun `a restream that really fails still ends on the error`() = withRig { rig ->
        val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, states)
        rig.failNext.set(1)
        store.restreamWithSub("item-1", -1, 61_000L, audioStreamIndex = 2)
        waitFor("the error") { states.lastOrNull() is PlayerSessionState.Error }
        store.close()
    }
}
