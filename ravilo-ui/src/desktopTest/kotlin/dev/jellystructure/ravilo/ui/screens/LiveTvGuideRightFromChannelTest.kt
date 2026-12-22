package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import kotlin.test.Test

/** DEB-9897 — Right from a channel's name lands on the programme that is on now, not on a cell that is already over. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LiveTvGuideRightFromChannelTest {
    @Test
    fun `Right from the channel focuses the on-now cell, not the first past one`() {
        val now = System.currentTimeMillis()
        val h = 3_600_000L
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val body = when {
                ex.requestURI.path.endsWith("/channels") ->
                    """[{"channel_id":"c1","name":"Test Channel","number":1,"order":1,"shown":true,"logo_url":null,"category":"","has_guide":true}]"""
                ex.requestURI.path.endsWith("/guide") ->
                    """[{"channel_id":"c1","name":"Over Show","start_ms":${now - 3 * h},"end_ms":${now - h}},
                        {"channel_id":"c1","name":"Live Show","start_ms":${now - h},"end_ms":${now + h}},
                        {"channel_id":"c1","name":"Later Show","start_ms":${now + h},"end_ms":${now + 2 * h}}]"""
                else -> "[]"
            }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
            runComposeUiTest {
                setContent { LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}) }
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Live Show")).fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                onRoot().performKeyInput { pressKey(Key.DirectionRight) }
                waitForIdle()
                onNode(isFocused()).assertTextContains("Live Show")
            }
        } finally { server.stop(0) }
    }
}
