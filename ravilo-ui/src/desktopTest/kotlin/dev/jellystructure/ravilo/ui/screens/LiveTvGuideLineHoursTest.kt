package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-10017 (tv-guide-right-from-channel FR-5) — every line is drawn under the hours its programmes belong to. A line
 * whose listings end early is empty after its last programme, where it used to be held at that programme while the
 * ruler and the other lines moved on. Stand-in channels and programmes only.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LiveTvGuideLineHoursTest {
    private val m = 60_000L
    private val h = 60 * m

    private fun channel(i: Int, name: String) =
        """{"channel_id":"c$i","name":"$name","number":$i,"order":$i,"shown":true,"logo_url":null,"category":"","has_guide":true,"kind":"tv"}"""

    private fun programme(channel: Int, name: String, startMs: Long, endMs: Long) =
        """{"channel_id":"c$channel","name":"$name","start_ms":$startMs,"end_ms":$endMs}"""

    private fun withGuide(channels: List<String>, programmes: List<String>, shown: String, block: ComposeUiTest.() -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val body = when {
                ex.requestURI.path.endsWith("/channels") -> channels.joinToString(",", "[", "]")
                ex.requestURI.path.endsWith("/guide") -> programmes.joinToString(",", "[", "]")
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
                setContent {
                    Box(Modifier.arrowKeysMoveFocus(true)) {
                        LiveTvGuideScreen(store = LiveTvGuideStore(client), displayName = "A", onBack = {}, onTuneChannel = {})
                    }
                }
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(shown, substring = true)).fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                block()
            }
        } finally { server.stop(0) }
    }

    private fun ComposeUiTest.press(key: Key) {
        onRoot().performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private fun ComposeUiTest.assertFocusLandsOn(text: String) {
        runCatching { waitUntil(timeoutMillis = 5_000) { onAllNodes(isFocused() and hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() } }
        waitForIdle()
        onNode(isFocused()).assertTextContains(text, substring = true)
    }

    /** The programme's cell where it is laid out, cut by nothing: its left and right edge in the window. */
    private fun ComposeUiTest.cell(name: String): SemanticsNode = onNode(hasText(name, substring = true)).fetchSemanticsNode()
    private val SemanticsNode.left: Float get() = positionInRoot.x
    private val SemanticsNode.right: Float get() = positionInRoot.x + size.width

    private fun ComposeUiTest.isDrawn(name: String): Boolean = onAllNodes(hasText(name, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `a line whose only programme ended three hours ago is empty when the guide opens`() {
        val now = System.currentTimeMillis()
        withGuide(
            listOf(channel(1, "Chan One"), channel(2, "Chan Two")),
            listOf(
                programme(1, "Live Show", now - h, now + h),
                programme(1, "Later Show", now + h, now + 2 * h),
                programme(2, "Ended Show", now - 4 * h, now - 3 * h),
            ),
            shown = "Live Show",
        ) {
            assertTrue(!isDrawn("Ended Show"), "a programme that ended three hours ago is not under the hours the guide opens on")
            assertTrue(!isDrawn("No program info"), "the line has a listing: it is empty, it does not read No program info")
            assertTrue(isDrawn("Chan Two"), "the line still shows its name")
            press(Key.DirectionRight)
            assertFocusLandsOn("Live Show")
            press(Key.DirectionDown)
            waitForIdle()
            assertTrue(onAllNodes(isFocused() and hasText("Ended Show", substring = true)).fetchSemanticsNodes().isEmpty(), "Down does not land on a programme three hours back")
            assertTrue(!isDrawn("Ended Show"), "and the line stays empty")
        }
    }

    @Test
    fun `a line's last programme ends under the time it ends`() {
        val now = System.currentTimeMillis()
        withGuide(
            listOf(channel(1, "Chan One"), channel(2, "Chan Two")),
            listOf(
                programme(1, "Early One", now - 3 * h, now - 30 * m),
                programme(1, "Ends Here", now - 30 * m, now + 30 * m),   // the line's last listing
                programme(2, "Early Two", now - 3 * h, now - 30 * m),
                programme(2, "Goes On", now - 30 * m, now + 30 * m),
                programme(2, "After It", now + 30 * m, now + 4 * h),
            ),
            shown = "Goes On",
        ) {
            val last = cell("Ends Here")
            val other = cell("Goes On")
            assertEquals(other.left, last.left, 1f, "both programmes started thirty minutes ago")
            assertEquals(other.right, last.right, 1f, "both programmes end in thirty minutes")
        }
    }

    @Test
    fun `at the guide's far end the ruler and every line still show one stretch of time`() {
        // On the hour, so the ruler has a label at the start of the longest line's last programme.
        val base = System.currentTimeMillis() / h * h
        val lastStart = base + 5 * h
        withGuide(
            listOf(channel(1, "Long Line"), channel(2, "Same End"), channel(3, "Short Line")),
            listOf(
                programme(1, "Live Show", base - h, base + 2 * h),
                programme(1, "Middle Show", base + 2 * h, lastStart),
                programme(1, "Last Long", lastStart, base + 6 * h),
                programme(2, "Other Live", base - h, base + 2 * h),
                programme(2, "Last Other", base + 4 * h + 30 * m, base + 6 * h),
                programme(3, "Short Live", base - h, base + h),
                programme(3, "Short Last", base + h, base + 2 * h),
            ),
            shown = "Live Show",
        ) {
            // A drag on the first line, as far forward as the guide goes and then some.
            val y = cell("Live Show").let { it.positionInRoot.y + it.size.height / 2f }
            repeat(6) {
                onRoot().performTouchInput { swipe(Offset(900f, y), Offset(250f, y), durationMillis = 200) }
                waitForIdle()
            }
            val windowRight = onRoot().fetchSemanticsNode().size.width.toFloat()
            val longest = cell("Last Long")
            val other = cell("Last Other")
            assertEquals(windowRight, longest.right, 1.5f, "the longest line's last programme ends on the screen's edge")
            assertEquals(longest.right, other.right, 1f, "two programmes that end at the same time end at the same x")
            val hour = formatGuideTime(lastStart)
            val tick = onNode(SemanticsMatcher("the ruler's $hour") { n -> n.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == hour }).fetchSemanticsNode()
            assertEquals(longest.left, tick.positionInRoot.x, 1f, "the ruler's $hour is over the programme that starts at $hour")
            assertTrue(!isDrawn("Short Last"), "a line that ended four hours before these is empty here")
            assertTrue(isDrawn("Short Line"), "and still shows its name")
        }
    }
}
