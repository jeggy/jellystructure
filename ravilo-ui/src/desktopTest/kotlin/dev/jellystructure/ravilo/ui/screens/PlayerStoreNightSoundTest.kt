package dev.jellystructure.ravilo.ui.screens

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * DEB-10059 (FR-4, FR-11) — every stream the TV's film player asks for carries the switch as it is at that moment: the start, an audio
 * pick's restream, a subtitle burn-in, a picture version, a replacement the viewer did not ask for, and the next episode's prepare.
 * A restream that forgot it would switch Night sound off mid-film. Run against a real HTTP server, as the replacement tests are.
 */
class PlayerStoreNightSoundTest {
    private val ticket = StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = false,
        hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L, encoder = "ours", adaptive = true, startVariantBps = 8_000_000L,
    )
    private val ticketJson = RaviloWireJsonWithDefaults.encodeToString(StreamTicket.serializer(), ticket)

    private class Rig(val client: TvApiClient) {
        /** Every stream request, in order: the route's last word and the body. */
        val asks = CopyOnWriteArrayList<Pair<String, String>>()
        val tickets = AtomicInteger(0)
        fun bodies(route: String) = asks.filter { it.first == route }.map { it.second }
    }

    private fun HttpExchange.reply(code: Int, body: String, type: String = "application/json") {
        val bytes = body.toByteArray()
        responseHeaders.add("Content-Type", type)
        sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private fun <T> withRig(block: (Rig) -> T): T {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val base = "http://127.0.0.1:${server.address.port}"
        lateinit var rig: Rig
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            val body = ex.requestBody.readBytes().decodeToString()
            when (path) {
                "/api/tv/playback/start", "/api/tv/playback/restream", "/api/tv/playback/prepare" -> {
                    rig.asks += path.substringAfterLast('/') to body
                    if (path.endsWith("prepare")) ex.reply(404, "{}")
                    else ex.reply(200, ticketJson.replace("master.m3u8", "master.m3u8?s=${rig.tickets.incrementAndGet()}"))
                }
                else -> when {
                    path.endsWith("master.m3u8") -> ex.reply(200, "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=8000000\nv0/index.m3u8\n", "application/vnd.apple.mpegurl")
                    path.endsWith("index.m3u8") -> ex.reply(200, "#EXTM3U\n#EXTINF:4.0,\nseg0.ts\n#EXTINF:4.0,\nseg1.ts\n", "application/vnd.apple.mpegurl")
                    path.endsWith(".ts") -> ex.reply(200, "x", "video/mp2t")
                    else -> ex.reply(200, "{}")
                }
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

    /** DEB-10617 — the state is the `Ready` of the rig's ticket number [n] (`?s=n`): each pick is waited for by its own answer, not by the request reaching the server. */
    private fun readyTicket(states: List<PlayerSessionState>, n: Int): Boolean =
        (states.lastOrNull() as? PlayerSessionState.Ready)?.ticket?.hlsUrl?.endsWith("s=$n") == true

    /** `night_sound` as the request said it; absent is false (the field's default, and an old app's body). */
    private fun nightSoundOf(body: String): Boolean =
        Json.parseToJsonElement(body).jsonObject["night_sound"]?.jsonPrimitive?.booleanOrNull ?: false

    private fun start(rig: Rig, nightSound: () -> Boolean, failed: AtomicBoolean, states: MutableList<PlayerSessionState>): PlayerStore {
        val store = PlayerStore(rig.client, replacementRetryMs = listOf(20L, 20L, 20L, 20L), unseenReplacements = true, nightSound = nightSound)
        Thread { runBlocking { store.state.collect { states += it } } }.apply { isDaemon = true; start() }
        store.startSession(
            "item-1", positionProvider = { 60_000L }, isPausedProvider = { false }, failedProvider = { failed.get() },
            watchProvider = { PlayerWatch(60_000L, wantsToPlay = true, waiting = false, firstFrame = true, bufferedAheadMs = 20_000L) },
        )
        waitFor("the first Ready") { states.any { it is PlayerSessionState.Ready } }
        Thread.sleep(700)   // the failure watch has seen the flag clear (FailureLatch)
        return store
    }

    @Test
    fun `every restream path carries the switch - an audio pick, a burn-in, a picture version, a replacement and the next episode's prepare`() = withRig { rig ->
        val failed = AtomicBoolean(false)
        val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, nightSound = { true }, failed = failed, states = states)
        assertEquals(listOf(true), rig.bodies("start").map(::nightSoundOf), "the start")

        store.restreamWithSub("item-1", -1, 61_000L, audioStreamIndex = 2)              // an audio pick (R284)
        waitFor("the audio pick's Ready") { readyTicket(states, 2) }
        store.restreamWithSub("item-1", 6, 62_000L, audioStreamIndex = 2)               // a subtitle burned in (R56)
        waitFor("the burn-in's Ready") { readyTicket(states, 3) }
        store.restreamVersion("item-1", "source-2", 63_000L, -1, 2)                      // another picture version (314c)
        waitFor("the picture version's Ready") { readyTicket(states, 4) }
        Thread.sleep(700)
        val readyBefore = states.count { it is PlayerSessionState.Ready }
        failed.set(true)                                                                 // a stream that failed: replaced behind the picture
        waitFor("the replacement") { states.count { it is PlayerSessionState.Ready } > readyBefore }
        failed.set(false)
        store.prepareNext("item-2")                                                      // R381 — the next episode
        waitFor("the prepare") { rig.bodies("prepare").size == 1 }

        val restreams = rig.bodies("restream")
        assertTrue(restreams.size >= 4, "four restreams at least: $restreams")
        assertTrue(restreams.all(::nightSoundOf), "every restream carries night_sound: $restreams")
        assertTrue(nightSoundOf(rig.bodies("prepare").single()), "the prepare carries it")
        store.close()
    }

    @Test
    fun `each request carries the switch as it is at that moment`() = withRig { rig ->
        val on = AtomicBoolean(false)
        val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, nightSound = { on.get() }, failed = AtomicBoolean(false), states = states)
        on.set(true)                                                                     // FR-11 — OK stored On, then the restream
        store.restreamWithSub("item-1", -1, 61_000L, audioStreamIndex = 2)
        waitFor("the restream") { rig.bodies("restream").size == 1 }
        on.set(false)                                                                    // and Off again
        store.restreamWithSub("item-1", -1, 62_000L, audioStreamIndex = 2)
        waitFor("the second restream") { rig.bodies("restream").size == 2 }
        assertEquals(listOf(false), rig.bodies("start").map(::nightSoundOf))
        assertEquals(listOf(true, false), rig.bodies("restream").map(::nightSoundOf))
        store.close()
    }

    @Test
    fun `a store with the switch off asks exactly as today`() = withRig { rig ->
        val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, nightSound = { false }, failed = AtomicBoolean(false), states = states)
        store.restreamWithSub("item-1", -1, 61_000L, audioStreamIndex = 2)
        waitFor("the restream") { rig.bodies("restream").size == 1 }
        assertTrue(rig.asks.none { "night_sound" in it.second }, "no field at all: ${rig.asks}")
        store.close()
    }
}
