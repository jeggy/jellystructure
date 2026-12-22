package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-10007 (seven-small-tv-papercuts FR-7) — a channel the server sends with an empty `logo_url` has no logo: its number
 * and name start on the 48 dp edge, as a channel with no `logo_url` at all does. The guide drew an image slot and the
 * 8 dp gap after it for any text that was not null, so this one channel's name stood 8 dp right of the edge.
 */
@OptIn(ExperimentalTestApi::class)
class LiveTvGuideChannelNoLogoTest {
    private fun <T> withGuideServer(block: (TvApiClient) -> T): T {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val body = if (ex.requestURI.path.endsWith("/channels")) {
                listOf("null", "\"\"", "\"   \"", "\"/api/tv/livetv/logo/c4\"").mapIndexed { i, logo ->
                    val n = i + 1
                    """{"channel_id":"c$n","name":"Chan $n","number":$n,"order":$n,"shown":true,"logo_url":$logo,"category":"","has_guide":false}"""
                }.joinToString(",", "[", "]")
            } else "[]"
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            return block(TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv"))
        } finally { server.stop(0) }
    }

    @Test
    fun `a channel with an empty or blank logo_url starts its name on the 48 dp edge`() = withGuideServer { client ->
        runComposeUiTest {
            setContent { LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}) }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Chan 4")).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            assertEquals(48.dp, onNodeWithText("Chan 1", useUnmergedTree = true).getUnclippedBoundsInRoot().left, "no logo_url")
            assertEquals(48.dp, onNodeWithText("Chan 2", useUnmergedTree = true).getUnclippedBoundsInRoot().left, "an empty logo_url")
            assertEquals(48.dp, onNodeWithText("Chan 3", useUnmergedTree = true).getUnclippedBoundsInRoot().left, "a blank logo_url")
        }
    }
}
