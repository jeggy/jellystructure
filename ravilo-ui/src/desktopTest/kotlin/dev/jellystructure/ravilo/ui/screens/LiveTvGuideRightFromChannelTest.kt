package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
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

/**
 * DEB-9897 — Right from a channel's name lands on the programme that is on now, not on a cell that is already over.
 * DEB-10004 (FR-3) — and it is decided by that channel's line alone: the next programme when nothing is on now, nothing at
 * all when the line has none, never a cell of another line. Stand-in channels and programmes only.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LiveTvGuideRightFromChannelTest {
    private val m = 60_000L
    private val h = 60 * m

    private fun channel(i: Int, name: String, kind: String = "tv") =
        """{"channel_id":"c$i","name":"$name","number":$i,"order":$i,"shown":true,"logo_url":null,"category":"","has_guide":true,"kind":"$kind"}"""

    private fun programme(channel: Int, name: String, startMs: Long, endMs: Long) =
        """{"channel_id":"c$channel","name":"$name","start_ms":$startMs,"end_ms":$endMs}"""

    /** One channel: a past, an on-now and a later programme. */
    private fun oneLine(now: Long) = listOf(channel(1, "Test Channel")) to listOf(
        programme(1, "Over Show", now - 3 * h, now - h),
        programme(1, "Live Show", now - h, now + h),
        programme(1, "Later Show", now + h, now + 2 * h),
    )

    /**
     * Six lines: a full one, one with no listing, one whose only programme has ended, one that starts in half an hour, one that
     * starts in six hours, and a radio station with no listing.
     */
    private fun sixLines(now: Long) = listOf(
        channel(1, "Chan One"), channel(2, "Chan Two"), channel(3, "Chan Three"), channel(4, "Chan Four"), channel(5, "Chan Five"),
        channel(6, "Chan Six", kind = "radio"),
    ) to listOf(
        programme(1, "Over Show", now - 3 * h, now - h),
        programme(1, "Live Show", now - h, now + h),
        programme(1, "Later Show", now + h, now + 2 * h),
        programme(3, "Ended Show", now - 4 * h, now - 3 * h),
        programme(4, "Next Show", now + 30 * m, now + 90 * m),
        programme(5, "Ahead Show", now + 6 * h, now + 7 * h),
    )

    /** The guide with the arrow keys moving focus natively, as they do on a TV — so a Right nobody handles is seen to leave the line. */
    private fun withGuide(lineup: (Long) -> Pair<List<String>, List<String>>, block: ComposeUiTest.() -> Unit) {
        val (channels, programmes) = lineup(System.currentTimeMillis())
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
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Live Show")).fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                block()
            }
        } finally { server.stop(0) }
    }

    private fun ComposeUiTest.press(key: Key, times: Int = 1) = repeat(times) {
        onRoot().performKeyInput { pressKey(key) }
        waitForIdle()
    }

    /** Focus is on [text] once the guide has settled — a move that has to bring its target on screen first takes a few frames. */
    private fun ComposeUiTest.assertFocusLandsOn(text: String) {
        runCatching { waitUntil(timeoutMillis = 5_000) { onAllNodes(isFocused() and hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() } }
        waitForIdle()
        onNode(isFocused()).assertTextContains(text, substring = true)
    }

    @Test
    fun `Right from the channel focuses the on-now cell, not the first past one`() = withGuide(::oneLine) {
        press(Key.DirectionRight)
        onNode(isFocused()).assertTextContains("Live Show")
    }

    @Test
    fun `Right from a channel with no listing keeps focus on its name`() = withGuide(::sixLines) {
        press(Key.DirectionDown)
        assertFocusLandsOn("Chan Two")
        press(Key.DirectionRight)
        assertFocusLandsOn("Chan Two")
    }

    @Test
    fun `Right from a channel whose only programme has ended keeps focus on its name`() = withGuide(::sixLines) {
        press(Key.DirectionDown, times = 2)
        assertFocusLandsOn("Chan Three")
        press(Key.DirectionRight)
        assertFocusLandsOn("Chan Three")
    }

    @Test
    fun `Right from a channel with nothing on now focuses its next programme`() = withGuide(::sixLines) {
        press(Key.DirectionDown, times = 3)
        assertFocusLandsOn("Chan Four")
        press(Key.DirectionRight)
        assertFocusLandsOn("Next Show")
    }

    @Test
    fun `the next programme is reached when it is hours ahead, and the on-now cell from wherever the guide was left`() = withGuide(::sixLines) {
        press(Key.DirectionDown, times = 4)
        assertFocusLandsOn("Chan Five")
        press(Key.DirectionRight)
        assertFocusLandsOn("Ahead Show")
        // The guide now shows six hours ahead: no cell of Chan One is drawn. Back to its name, and Right again.
        press(Key.DirectionLeft)
        assertFocusLandsOn("Chan Five")
        press(Key.DirectionUp, times = 4)
        assertFocusLandsOn("Chan One")
        press(Key.DirectionRight)
        assertFocusLandsOn("Live Show")
    }

    @Test
    fun `Right from a radio station with no listing focuses its Live radio block`() = withGuide(::sixLines) {
        press(Key.DirectionDown, times = 5)
        assertFocusLandsOn("Chan Six")
        press(Key.DirectionRight)
        assertFocusLandsOn("Live radio")
    }

    @Test
    fun `the on-now cell is still reached after its details were opened and closed`() = withGuide(::oneLine) {
        press(Key.DirectionRight)
        assertFocusLandsOn("Live Show")
        press(Key.Enter)
        press(Key.Escape)
        assertFocusLandsOn("Live Show")
        press(Key.DirectionLeft, times = 2)   // the past programme, then the name
        assertFocusLandsOn("Test Channel")
        press(Key.DirectionRight)
        assertFocusLandsOn("Live Show")
    }
}
