package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.performSemanticsAction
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
import java.util.concurrent.CountDownLatch
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-4284 — Down from the guide's top bar goes back into the guide (the first channel row), as it does on Movies,
 * Series and Discover. The guide gave the bar no `onDown`, so the key had nowhere to go and focus stayed on the tab.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LiveTvGuideBarReturnTest {
    private val channelName = "Guide Test Channel"

    private fun <T> withGuideServer(block: (TvApiClient) -> T): T {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val body = if (ex.requestURI.path.endsWith("/channels")) {
                """[{"channel_id":"c1","name":"$channelName","number":1,"order":1,"shown":true,"logo_url":null,"category":"","has_guide":false}]"""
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
    fun `Down from the top bar returns to the first channel row`() = withGuideServer { client ->
        runComposeUiTest {
            setContent { LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}) }
            val onChannel = isFocused().and(hasAnyDescendant(hasText(channelName)).or(hasText(channelName)))   // DEB-5838 (FR-4): the button merges its text
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(channelName)).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()

            // The viewer is on the bar's first tab (the repro: Up out of the grid, onto Home).
            onNode(hasText("Home")).performSemanticsAction(SemanticsActions.RequestFocus)
            waitForIdle()
            assertTrue(onAllNodes(onChannel).fetchSemanticsNodes().isEmpty(), "focus should be on the bar")
            onNode(isFocused()).assertTextContains("Home")

            onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            waitForIdle()
            onNode(onChannel).assertExists()
        }
    }

    // DEB-9826 (R236 FR-R236-5) — the guide opens with focus on its first channel row, which is an item of a lazy list:
    // one requestFocus() before that item is attached moves nothing, and the first arrow key then has nowhere to start.
    @Test
    fun `the guide opens with focus on the first channel row`() = withGuideServer { client ->
        runComposeUiTest {
            setContent { LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}) }
            val onChannel = isFocused().and(hasAnyDescendant(hasText(channelName)).or(hasText(channelName)))
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(channelName)).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            onNode(onChannel).assertExists()
        }
    }

    // DEB-9834 — a guide of [n] channels, each with one programme on now, optionally holding the channel answer back.
    private fun <T> withBigGuideServer(n: Int, hold: CountDownLatch? = null, block: (TvApiClient) -> T): T {
        val now = System.currentTimeMillis()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            if (path.endsWith("/channels")) hold?.await()
            val body = when {
                path.endsWith("/channels") -> (1..n).joinToString(",", "[", "]") {
                    """{"channel_id":"c$it","name":"Chan $it","number":$it,"order":$it,"shown":true,"logo_url":null,"category":"","has_guide":true}"""
                }
                path.endsWith("/guide") -> (1..n).joinToString(",", "[", "]") {
                    """{"channel_id":"c$it","name":"Prog $it","start_ms":${now - 1_800_000},"end_ms":${now + 3_600_000}}"""
                }
                else -> "[]"
            }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            return block(TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv"))
        } finally { hold?.countDown(); server.stop(0) }
    }

    // DEB-9834 (FR-1) — Back from a programme's details returns to the cell that opened them, twenty-five channels down,
    // and the guide does not jump back to channel 1.
    @Test
    fun `Back from a programme returns to its own cell and the list does not scroll`() = withBigGuideServer(40) { client ->
        runComposeUiTest {
            setContent { LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}) }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Chan 1")).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            // Scroll the channel list to channel 25 (the first row leaves the lazy list), then focus its on-now cell.
            onNode(SemanticsMatcher("the vertical list") { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null })
                .performScrollToNode(hasText("Chan 25"))
            waitForIdle()
            onNode(hasText("Prog 25", substring = true)).performSemanticsAction(SemanticsActions.RequestFocus)
            waitForIdle()
            onNode(isFocused()).assertTextContains("Prog 25", substring = true)
            assertTrue(onAllNodes(hasText("Chan 1")).fetchSemanticsNodes().isEmpty(), "channel 25 is far below the first row")
            onRoot().performKeyInput { pressKey(Key.Enter) }
            waitForIdle()
            onRoot().performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            waitUntil(timeoutMillis = 2_000) { onAllNodes(isFocused().and(hasText("Prog 25", substring = true))).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(onAllNodes(hasText("Chan 1")).fetchSemanticsNodes().isEmpty(), "the list must not have scrolled back to channel 1")
        }
    }

    // DEB-9834 (FR-2) — a Down pressed on the bar while the guide loads is kept: channel 1's on-now cell has focus on arrival.
    @Test
    fun `a Down pressed while the guide loads lands on channel 1's on-now cell`() {
        val hold = CountDownLatch(1)
        withBigGuideServer(5, hold) { client ->
            runComposeUiTest {
                setContent { LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}) }
                waitForIdle()
                onNode(hasText("Home")).performSemanticsAction(SemanticsActions.RequestFocus)
                onRoot().performKeyInput { pressKey(Key.DirectionDown) }
                waitForIdle()
                onNode(isFocused()).assertTextContains("Home")
                hold.countDown()
                waitUntil(timeoutMillis = 5_000) { onAllNodes(isFocused().and(hasText("Prog 1", substring = true))).fetchSemanticsNodes().isNotEmpty() }
            }
        }
    }

    @Test
    fun `without a Down the guide still opens on channel 1's row`() {
        val hold = CountDownLatch(1)
        withBigGuideServer(5, hold) { client ->
            runComposeUiTest {
                setContent { LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}) }
                waitForIdle()
                hold.countDown()
                waitUntil(timeoutMillis = 5_000) { onAllNodes(isFocused().and(hasText("Chan 1", substring = true))).fetchSemanticsNodes().isNotEmpty() }
            }
        }
    }

    // DEB-9834 (FR-3) — an answer with no channel says so, with no ruler and no chips.
    @Test
    fun `a guide with no channels says so`() = withBigGuideServer(0) { client ->
        runComposeUiTest {
            setContent { LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}) }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("No channels yet")).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(onAllNodes(hasText("All")).fetchSemanticsNodes().isEmpty(), "no category chips")
            // Below the page's title, that is: the bar's clock, above it, reads HH:00 for the first minute of every hour.
            val titleTop = onNodeWithText("TV Guide").fetchSemanticsNode().boundsInRoot.top
            val hours = onAllNodes(SemanticsMatcher("an hour label") { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { Regex("\\d\\d:00").matches(it.text) } == true }).fetchSemanticsNodes()
            assertTrue(hours.none { it.boundsInRoot.top >= titleTop }, "no hour ruler")
        }
    }

    // DEB-9834 (FR-7, FR-8) — the TV layout's title sits on the 48 dp edge, and the cell's time range is 12 sp.
    @Test
    fun `the TV layout's guide title is on the 48 dp edge and a time range is 12 sp`() = withBigGuideServer(3) { client ->
        runComposeUiTest {
            setContent { LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {}) }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Chan 1")).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            assertEquals(48.dp, onNodeWithText("TV Guide").getUnclippedBoundsInRoot().left)
            val range = onAllNodes(hasText("–", substring = true)).fetchSemanticsNodes().first()
            val results = mutableListOf<TextLayoutResult>()
            range.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            assertEquals(12.sp, results.first().layoutInput.style.fontSize)
        }
    }
}
