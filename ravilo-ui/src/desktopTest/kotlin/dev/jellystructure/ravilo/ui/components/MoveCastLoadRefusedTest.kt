package dev.jellystructure.ravilo.ui.components

import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.music.MusicToasts
import dev.jellystructure.ravilo.ui.seams.ActiveCastSender
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.seams.CastRemoteStatus
import dev.jellystructure.ravilo.ui.seams.CastRoute
import dev.jellystructure.ravilo.ui.seams.CastSender
import dev.jellystructure.ravilo.ui.seams.ScreenSender
import dev.jellystructure.ravilo.ui.sessions.MoveFailedToast
import dev.jellystructure.shared.tv.CastLoadData
import dev.jellystructure.shared.tv.SessionDetail
import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionQueueEntry
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * DEB-8996 (FR-R372-2a) — a Cast LOAD that a move sent and the receiver refuses ends the move at once: one *Couldn't move to
 * {place}* toast, nothing pending, and the server's own `move_failed` 10 s later adds no second one. A refusal that is not
 * the move's LOAD ends nothing.
 */
class MoveCastLoadRefusedTest {
    /** A Cast sender whose LOAD is "sent" and then answered by [refuse], as the platform's media channel would. */
    private class FakeCast : CastSender {
        override val link: StateFlow<CastLinkState> = MutableStateFlow(CastLinkState.CONNECTED)
        override val deviceName: StateFlow<String?> = MutableStateFlow("Stue TV")
        override val status: StateFlow<CastRemoteStatus?> = MutableStateFlow(null)
        var listener: ((CastLoadData) -> Unit)? = null
        val loads = mutableListOf<CastLoadData>()
        override fun setLoadRefusedListener(listener: ((CastLoadData) -> Unit)?) { this.listener = listener }
        override fun setAppId(appId: String) {}
        override fun load(data: CastLoadData) { loads += data }
        override fun play() {}
        override fun pause() {}
        override fun seekTo(positionMs: Long) {}
        override fun stop() {}
        override fun selectSubtitle(trackId: Long?) {}
        override fun selectAudio(trackId: Long?) {}
        override fun send(json: String) {}
        fun refuse(data: CastLoadData) { listener?.invoke(data) }
    }

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).also {
        it.createContext("/api/tv/cast/handoff") { ex ->
            val body = """{"code":"c0de","expires_at":1,"ttl_seconds":60}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { s -> s.write(body) }
        }
        it.start()
    }
    private val api = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
    private val fake = FakeCast()
    private val selected = java.util.concurrent.atomic.AtomicInteger(0)
    private val cast = CastController(ActiveCastSender(fake, ScreenSender(api)), api, "http://127.0.0.1:${server.address.port}").also {
        it.routes.value = listOf(CastRoute("r1", "Stue TV", false, { selected.incrementAndGet() }, deviceKey = "dev-1"))
    }
    private val detail = SessionDetail(
        session = SessionView(
            id = "ps-1", revision = 1, owner = SessionOwner("u", "Anna"), mine = true, kind = "movie", title = "Invented Film",
            target = SessionTarget("device", "d", "This phone", "phone"), state = "playing", movingTo = "Stue TV",
        ),
        queue = listOf(SessionQueueEntry("film-1", "Invented Film")),
    )

    @AfterTest fun tearDown() { server.stop(0); dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.clear(); MoveFailedToast.reset() }

    private suspend fun <T> until(f: () -> T?): T = withTimeout(5_000) { var v = f(); while (v == null) { delay(20); v = f() }; v!! }

    /** A move taps through: the route is selected, the connection comes, the app's root sends the move's LOAD. */
    private fun moveAndSend(): CastLoadData = runBlocking {
        MoveFailedToast.reset()
        dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.onList(dev.jellystructure.shared.tv.SessionList(listOf(detail.session), 1L, 0L))
        cast.moveLoad("dev-1", "ps-1", detail, 61_000L)
        until { selected.get().takeIf { it > 0 } }
        val load = assertNotNull(cast.moveLoaded())
        fake.load(load)
        load
    }

    private fun toasts() = MusicToasts.message.value?.second ?: 0L

    @Test fun `a refused move LOAD toasts once and the server's line 10 s later adds none`() {
        val load = moveAndSend()
        val before = toasts()
        fake.refuse(load)
        assertEquals(before + 1, toasts(), "one toast at once")
        assertTrue(MusicToasts.message.value!!.first.contains("Stue TV"), MusicToasts.message.value.toString())
        // The server's own move_failed arrives with its 10 s watchdog: the toast effect calls show() again.
        assertFalse(MoveFailedToast.show("ps-1", "Stue TV", "en", nowMs = System.currentTimeMillis() + 10_000))
        assertEquals(before + 1, toasts())
    }

    @Test fun `a second refusal of the same LOAD says nothing more`() {
        val load = moveAndSend()
        fake.refuse(load)
        val after = toasts()
        fake.refuse(load)
        assertEquals(after, toasts())
    }

    @Test fun `a refusal when no move sent the LOAD ends nothing`() {
        MoveFailedToast.reset()
        val before = toasts()
        // A start (R370) or a plain cast of a title that was refused is not a move: its own paths say it.
        fake.refuse(CastLoadData(serverUrl = "http://x", code = "c", itemId = "film-1", title = "t", sessionId = "ps-1"))
        assertEquals(before, toasts())
    }

    @Test fun `a refusal of another session's LOAD ends nothing`() {
        val load = moveAndSend()
        val before = toasts()
        fake.refuse(load.copy(sessionId = "ps-other"))
        assertEquals(before, toasts())
        fake.refuse(load)
        assertEquals(before + 1, toasts())
    }
}
