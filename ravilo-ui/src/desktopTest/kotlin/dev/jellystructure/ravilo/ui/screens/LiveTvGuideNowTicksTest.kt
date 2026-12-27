package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-11042 — an open guide's "now" moves once a minute: Right from a channel's name lands on the programme that is on now,
 * not the one that was on when the guide opened, and the grid does not scroll when it does. Stand-in channels and programmes only.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LiveTvGuideNowTicksTest {
    private val m = 60_000L

    @Test
    fun `Right from the channel follows the clock to the next programme without moving the grid`() {
        val t = System.currentTimeMillis()
        var fake = t
        val channels = """[{"channel_id":"c1","name":"Test Channel","number":1,"order":1,"shown":true,"logo_url":null,"category":"","has_guide":true,"kind":"tv"}]"""
        val programmes = listOf(
            """{"channel_id":"c1","name":"Show Alpha","start_ms":${t - 30 * m},"end_ms":${t + 5 * m}}""",
            """{"channel_id":"c1","name":"Show Beta","start_ms":${t + 5 * m},"end_ms":${t + 65 * m}}""",
        ).joinToString(",", "[", "]")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val bytes = (if (ex.requestURI.path.endsWith("/channels")) channels else if (ex.requestURI.path.endsWith("/guide")) programmes else "[]").toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
            runComposeUiTest {
                setContent {
                    Box(Modifier.arrowKeysMoveFocus(true)) {
                        LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}, now = { fake })
                    }
                }
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Show Alpha")).fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                val before = onNode(hasText("Show Alpha")).getUnclippedBoundsInRoot()
                fake = t + 6 * m
                mainClock.advanceTimeBy(2 * m)
                waitForIdle()
                assertEquals(before, onNode(hasText("Show Alpha")).getUnclippedBoundsInRoot())
                onRoot().performKeyInput { pressKey(Key.DirectionRight) }
                waitForIdle()
                onNode(isFocused()).assertTextContains("Show Beta", substring = true)
            }
        } finally { server.stop(0) }
    }
}
