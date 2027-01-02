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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * DEB-11766 (FR-8 to FR-11) — a play that ends on an error says so on its final report: the token function, and the store against a
 * real HTTP server with a player that fails. The freeze and stuck-stream rows share [StoreErrorEnd]'s path with these and are not waited for
 * here (their bounds are 5 s and 20 s of wall clock).
 */
class PlayerStoreErrorEndTest {
    @Test
    fun `the token - code and cause, the code alone, and anything unsafe or long is unknown`() {
        assertEquals("ERROR_CODE_DECODING_FAILED_MediaCodecDecoderException", engineErrorToken("ERROR_CODE_DECODING_FAILED", "MediaCodecDecoderException"))
        assertEquals("ERROR_CODE_DECODING_FAILED", engineErrorToken("ERROR_CODE_DECODING_FAILED", null))
        assertEquals("unknown", engineErrorToken("A".repeat(40), "B".repeat(30)), "70 characters")
        assertEquals("unknown", playErrorToken("a.b"))
        assertEquals("unknown", playErrorToken("a/b"))
        assertEquals("unknown", playErrorToken(null))
        assertEquals("unknown", playErrorToken(""))
        assertEquals("RAVILO_FROZEN", playErrorToken(RAVILO_FROZEN))
    }

    private class Rig(val client: TvApiClient) {
        val qoe = CopyOnWriteArrayList<String>()
        val stops = CopyOnWriteArrayList<String>()
        val restreams = AtomicInteger(0)
        val qoeCalls = AtomicInteger(0)
        @Volatile var failFirstQoe = false
        /** DEB-12116 — every restream is refused: the server cannot be reached. */
        @Volatile var failRestreams = false
        /** DEB-12093 — this many error posts are refused, the network being gone. */
        val refuseErrorPosts = AtomicInteger(0)
        @Volatile var startTicket: StreamTicket = ours()
    }

    private companion object {
        fun ours() = StreamTicket(
            jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = false,
            hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L, encoder = "ours", adaptive = true, startVariantBps = 8_000_000L,
        )
        fun direct() = ours().copy(directPlay = true, encoder = null, adaptive = false, startVariantBps = null)
        fun jellyfin() = ours().copy(encoder = null, hlsUrl = "/Videos/item-1/master.m3u8")
        fun json(t: StreamTicket) = RaviloWireJsonWithDefaults.encodeToString(StreamTicket.serializer(), t)
    }

    private fun HttpExchange.reply(code: Int, body: String) {
        val bytes = body.toByteArray()
        responseHeaders.add("Content-Type", "application/json")
        sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private fun <T> withRig(block: (Rig) -> T): T {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val base = "http://127.0.0.1:${server.address.port}"
        lateinit var rig: Rig
        server.createContext("/") { ex ->
            val body = ex.requestBody.readBytes().decodeToString()
            when (ex.requestURI.path) {
                "/api/tv/playback/start" -> ex.reply(200, json(rig.startTicket))
                "/api/tv/playback/restream" -> if (rig.failRestreams) ex.reply(503, "{}") else {
                    val t = if (rig.startTicket.encoder == "ours" && rig.restreams.get() == 0) ours() else jellyfin()
                    ex.reply(200, json(t.copy(hlsUrl = t.hlsUrl + "?s=${rig.restreams.incrementAndGet()}")))
                }
                "/api/tv/playback/qoe" -> {
                    // Only the error report is refused (once): an interval post is not the row under test.
                    val isError = body.contains("\"ended_by\"")
                    val refuse = (rig.failFirstQoe && isError && rig.qoeCalls.incrementAndGet() == 1) ||
                        (isError && rig.refuseErrorPosts.getAndUpdate { if (it > 0) it - 1 else 0 } > 0)
                    if (refuse) ex.reply(500, "{}") else { rig.qoe += body; ex.reply(200, "{}") }
                }
                "/api/tv/playback/stop" -> { rig.stops += "stop@${rig.qoe.size}"; ex.reply(200, "{}") }
                else -> ex.reply(200, "{}")
            }
        }
        server.start()
        try {
            rig = Rig(TvApiClient(HttpClient(OkHttp), base, { "token" }, platform = "tv"))
            return block(rig)
        } finally { server.stop(0) }
    }

    private fun waitFor(what: String, timeoutMs: Long = 15_000L, cond: () -> Boolean) {
        val until = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > until) fail("timed out waiting for $what")
            Thread.sleep(20)
        }
    }

    private fun start(
        rig: Rig, failed: AtomicBoolean, firstFrame: Boolean, states: MutableList<PlayerSessionState>,
        snapshot: PlayerQoeSnapshot = PlayerQoeSnapshot(),
        lateErrorReportMs: List<Long> = LATE_ERROR_REPORT_MS,
        replacementRetryMs: List<Long> = REPLACEMENT_RETRY_MS,
    ): PlayerStore {
        val store = PlayerStore(rig.client, unseenReplacements = true, boundsStart = true, startMoveMs = 1_500L, startEndMs = 2_500L,
            lateErrorReportMs = lateErrorReportMs, replacementRetryMs = replacementRetryMs)
        Thread { runBlocking { store.state.collect { states += it } } }.apply { isDaemon = true; start() }
        store.startSession(
            "item-1", positionProvider = { 42_000L }, isPausedProvider = { false },
            qoeSnapshotProvider = { snapshot }, failedProvider = { failed.get() },
            watchProvider = { PlayerWatch(42_000L, wantsToPlay = true, waiting = false, firstFrame = firstFrame, bufferedAheadMs = 0L) },
        )
        waitFor("the first Ready") { states.any { it is PlayerSessionState.Ready } }
        return store
    }

    @Test
    fun `an engine error on Jellyfin's stream ends with the engine's token, the position and no recovery tried`() = withRig { rig ->
        rig.startTicket = jellyfin()
        val failed = AtomicBoolean(false); val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, failed, true, states, PlayerQoeSnapshot(playError = "ERROR_CODE_AUDIO_TRACK_INIT_FAILED_InitializationException"))
        Thread.sleep(700); failed.set(true)
        waitFor("the error") { states.any { it is PlayerSessionState.Error } }
        waitFor("the final report") { rig.qoe.any { it.contains("\"ended_by\":\"error\"") } }
        val row = rig.qoe.first { it.contains("\"ended_by\":\"error\"") }
        assertTrue(row.contains("\"play_error\":\"ERROR_CODE_AUDIO_TRACK_INIT_FAILED_InitializationException\""), row)
        assertTrue(row.contains("\"play_error_recovery_tried\":false"), row)
        assertTrue(row.contains("\"play_error_position_ms\":42000"), row)
        store.close()
    }

    @Test
    fun `an engine error with no engine code says unknown`() = withRig { rig ->
        rig.startTicket = jellyfin()
        val failed = AtomicBoolean(false); val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, failed, true, states)
        Thread.sleep(700); failed.set(true)
        waitFor("the final report") { rig.qoe.any { it.contains("\"ended_by\":\"error\"") } }
        assertTrue(rig.qoe.first { it.contains("\"ended_by\":\"error\"") }.contains("\"play_error\":\"unknown\""))
        store.close()
    }

    @Test
    fun `a start moved once and then ended on the bound says recovery tried`() = withRig { rig ->
        rig.startTicket = direct()   // DEB-3630's moveStart asks again as a transcode; the second leg never shows a picture either
        val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, AtomicBoolean(false), false, states)
        waitFor("the error") { states.any { it is PlayerSessionState.Error } }
        waitFor("the final report") { rig.qoe.any { it.contains("\"ended_by\":\"error\"") } }
        val row = rig.qoe.first { it.contains("\"ended_by\":\"error\"") }
        assertTrue(row.contains("\"play_error\":\"RAVILO_NO_FIRST_FRAME\""), row)
        assertTrue(row.contains("\"play_error_recovery_tried\":true"), row)
        store.close()
    }

    @Test
    fun `no first frame on the last route ends with RAVILO_NO_FIRST_FRAME`() = withRig { rig ->
        rig.startTicket = jellyfin()
        val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, AtomicBoolean(false), false, states)
        waitFor("the error") { states.any { it is PlayerSessionState.Error } }
        waitFor("the final report") { rig.qoe.any { it.contains("\"ended_by\":\"error\"") } }
        val row = rig.qoe.first { it.contains("\"ended_by\":\"error\"") }
        assertTrue(row.contains("\"play_error\":\"RAVILO_NO_FIRST_FRAME\""), row)
        assertTrue(row.contains("\"play_error_recovery_tried\":false"), row)
        store.close()
    }

    @Test
    fun `Back mid-play posts none of the four fields`() = withRig { rig ->
        rig.startTicket = jellyfin()
        val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, AtomicBoolean(false), true, states)
        store.stopSession(42_000L)
        waitFor("the stop") { rig.stops.isNotEmpty() }
        assertTrue(rig.qoe.isNotEmpty(), "the stop posts the final report")
        assertTrue(rig.qoe.none { it.contains("ended_by") || it.contains("play_error") }, rig.qoe.toString())
        store.close()
    }

    @Test
    fun `an error report answered 500 is posted again, and the stop follows it`() = withRig { rig ->
        rig.startTicket = jellyfin(); rig.failFirstQoe = true
        val failed = AtomicBoolean(false); val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, failed, true, states)
        Thread.sleep(700); failed.set(true)
        waitFor("the repeated report") { rig.qoe.any { it.contains("\"ended_by\":\"error\"") } }
        assertEquals(2, rig.qoeCalls.get(), "the first error post was refused, the second landed")
        waitFor("the stop") { rig.stops.isNotEmpty() }
        assertFalse(rig.stops.first() == "stop@0", "the stop came after the report landed: ${rig.stops}")
        store.close()
    }

    @Test
    fun `an error report that all three posts could not land is posted again when the network is back`() = withRig { rig ->
        rig.startTicket = jellyfin(); rig.refuseErrorPosts.set(3)   // now, 1 s, 2 s: the network is still gone
        val failed = AtomicBoolean(false); val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, failed, true, states, PlayerQoeSnapshot(playError = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED"), lateErrorReportMs = listOf(300L, 300L))
        Thread.sleep(700); failed.set(true)
        waitFor("the stop") { rig.stops.isNotEmpty() }
        assertTrue(rig.qoe.none { it.contains("\"ended_by\"") }, "nothing landed while the network was gone")
        waitFor("the late report") { rig.qoe.any { it.contains("\"ended_by\":\"error\"") } }
        val row = rig.qoe.first { it.contains("\"ended_by\":\"error\"") }
        assertTrue(row.contains("\"play_error\":\"ERROR_CODE_IO_NETWORK_CONNECTION_FAILED\""), row)
        assertTrue(row.contains("\"play_error_position_ms\":42000"), row)
        store.close()
    }

    @Test
    fun `a late error report is dropped when the same item is played again`() = withRig { rig ->
        rig.startTicket = jellyfin(); rig.refuseErrorPosts.set(3)
        val failed = AtomicBoolean(false); val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, failed, true, states, lateErrorReportMs = listOf(4_000L))
        Thread.sleep(700); failed.set(true)
        waitFor("the error") { states.any { it is PlayerSessionState.Error } }
        waitFor("the stop") { rig.stops.isNotEmpty() }
        failed.set(false)
        store.startSession("item-1", positionProvider = { 1_000L }, isPausedProvider = { false })
        Thread.sleep(4_500)
        assertTrue(rig.qoe.none { it.contains("\"ended_by\"") }, "the new play's row is not written over: ${rig.qoe}")
        store.close()
    }

    @Test
    fun `our encoder's stream fails and the ask-again runs out of retries - the play ends on the engine's error, with recovery tried`() = withRig { rig ->
        rig.startTicket = ours()
        val failed = AtomicBoolean(false); val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, failed, true, states,
            PlayerQoeSnapshot(playError = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED_UnknownHostException"), replacementRetryMs = listOf(50L, 50L))
        Thread.sleep(700); rig.failRestreams = true; failed.set(true)
        waitFor("the error screen") { states.any { it is PlayerSessionState.Error } }
        waitFor("the final report") { rig.qoe.any { it.contains("\"ended_by\":\"error\"") } }
        val row = rig.qoe.first { it.contains("\"ended_by\":\"error\"") }
        assertTrue(row.contains("\"play_error\":\"ERROR_CODE_IO_NETWORK_CONNECTION_FAILED_UnknownHostException\""), row)
        assertTrue(row.contains("\"play_error_recovery_tried\":true"), row)
        assertTrue(row.contains("\"play_error_position_ms\":42000"), row)
        waitFor("the stop") { rig.stops.isNotEmpty() }
        store.close()
    }

    @Test
    fun `the same with the network gone for the error posts - the report is posted again when it is back`() = withRig { rig ->
        rig.startTicket = ours(); rig.refuseErrorPosts.set(3)
        val failed = AtomicBoolean(false); val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, failed, true, states, PlayerQoeSnapshot(playError = "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED_UnknownHostException"),
            lateErrorReportMs = listOf(300L, 300L), replacementRetryMs = listOf(50L, 50L))
        Thread.sleep(700); rig.failRestreams = true; failed.set(true)
        waitFor("the stop") { rig.stops.isNotEmpty() }
        assertTrue(rig.qoe.none { it.contains("\"ended_by\"") }, "nothing landed while the network was gone")
        waitFor("the late report") { rig.qoe.any { it.contains("\"ended_by\":\"error\"") } }
        assertTrue(rig.qoe.first { it.contains("\"ended_by\":\"error\"") }.contains("\"play_error\":\"ERROR_CODE_IO_NETWORK_CONNECTION_FAILED_UnknownHostException\""))
        store.close()
    }

    @Test
    fun `a restream the viewer asked for that fails with no engine error says RAVILO_RESTREAM_FAILED`() = withRig { rig ->
        rig.startTicket = jellyfin()
        val states = CopyOnWriteArrayList<PlayerSessionState>()
        val store = start(rig, AtomicBoolean(false), true, states)
        rig.failRestreams = true
        store.restreamWithSub("item-1", -1, 42_000L, null)
        waitFor("the error screen") { states.any { it is PlayerSessionState.Error } }
        waitFor("the final report") { rig.qoe.any { it.contains("\"ended_by\":\"error\"") } }
        val row = rig.qoe.first { it.contains("\"ended_by\":\"error\"") }
        assertTrue(row.contains("\"play_error\":\"RAVILO_RESTREAM_FAILED\""), row)
        store.close()
    }
}
