package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-10017 (tv-guide-right-from-channel FR-4) — Right and Left from a programme move along that programme's line: to
 * the next and the previous programme, drawn or not, and never to another channel's line. The arrow keys move focus
 * natively, as they do on a TV, so a key nobody handles is seen to leave the line. Stand-in channels and programmes only.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LiveTvGuideAlongLineTest {
    private val m = 60_000L
    private val h = 60 * m
    private val shows = listOf("First", "Second", "Third", "Fourth", "Fifth", "Sixth", "Seventh", "Eighth", "Ninth").map { "$it Show" }

    private fun channel(i: Int, name: String, kind: String = "tv") =
        """{"channel_id":"c$i","name":"$name","number":$i,"order":$i,"shown":true,"logo_url":null,"category":"","has_guide":true,"kind":"$kind"}"""

    private fun programme(channel: Int, name: String, startMs: Long, endMs: Long) =
        """{"channel_id":"c$channel","name":"$name","start_ms":$startMs,"end_ms":$endMs}"""

    /**
     * Chan One: nine one-hour programmes, the second on now. Chan Two: one-hour programmes on the other half hours, so
     * wherever a cell of Chan One ends on the screen's edge a cell of Chan Two crosses that edge. Chan Three: two hours
     * without a listing between two programmes. Chan Four: a five-minute programme between two longer ones. Chan Five: a
     * radio station with no guide.
     */
    private fun lines(now: Long) = listOf(
        channel(1, "Chan One"), channel(2, "Chan Two"), channel(3, "Chan Three"), channel(4, "Chan Four"), channel(5, "Chan Five", kind = "radio"),
    ) to buildList {
        shows.forEachIndexed { i, name -> add(programme(1, name, now - 80 * m + i * h, now - 20 * m + i * h)) }
        for (i in 0 until 10) add(programme(2, "Other $i", now - 110 * m + i * h, now - 50 * m + i * h))
        add(programme(3, "Before Gap", now - 30 * m, now + 30 * m))
        add(programme(3, "After Gap", now + 150 * m, now + 210 * m))
        add(programme(4, "Long Before", now - 30 * m, now + 30 * m))
        add(programme(4, "Blip", now + 30 * m, now + 35 * m))
        add(programme(4, "Long After", now + 35 * m, now + 95 * m))
    }

    private fun withGuide(block: ComposeUiTest.() -> Unit) {
        val (channels, programmes) = lines(System.currentTimeMillis())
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
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Second Show")).fetchSemanticsNodes().isNotEmpty() }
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

    private fun ComposeUiTest.focusedTexts(): List<String> =
        onAllNodes(isFocused()).fetchSemanticsNodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }

    /** The five-minute programme is 22 dp wide; since DEB-10679 (FR-1) it still carries its title, cut to fit. */
    private fun ComposeUiTest.assertFocusOnTheFiveMinuteCell() {
        waitForIdle()
        val node = onNode(isFocused()).fetchSemanticsNode()
        assertEquals(22f, node.size.width / density.density, 0.6f, "the five-minute cell has focus (it reads ${focusedTexts()})")
        assertTrue("Blip" in focusedTexts(), "a cell this narrow still carries its title, focus is on ${focusedTexts()}")
    }

    @Test
    fun `Right walks the line to its last programme and Left walks it back to the channel's name`() = withGuide {
        press(Key.DirectionRight)
        assertFocusLandsOn("Second Show")
        for (show in shows.drop(2)) {
            press(Key.DirectionRight)
            assertFocusLandsOn(show)
        }
        press(Key.DirectionRight)
        assertFocusLandsOn("Ninth Show")
        for (show in shows.dropLast(1).reversed()) {
            press(Key.DirectionLeft)
            assertFocusLandsOn(show)
        }
        press(Key.DirectionLeft)
        assertFocusLandsOn("Chan One")
    }

    @Test
    fun `two hours without a listing are passed in one press, in both directions`() = withGuide {
        press(Key.DirectionDown, times = 2)
        assertFocusLandsOn("Chan Three")
        press(Key.DirectionRight)
        assertFocusLandsOn("Before Gap")
        press(Key.DirectionRight)
        assertFocusLandsOn("After Gap")
        press(Key.DirectionRight)
        assertFocusLandsOn("After Gap")
        press(Key.DirectionLeft)
        assertFocusLandsOn("Before Gap")
        press(Key.DirectionLeft)
        assertFocusLandsOn("Chan Three")
    }

    @Test
    fun `a five-minute programme is a stop in both directions`() = withGuide {
        press(Key.DirectionDown, times = 3)
        assertFocusLandsOn("Chan Four")
        press(Key.DirectionRight)
        assertFocusLandsOn("Long Before")
        press(Key.DirectionRight)
        assertFocusOnTheFiveMinuteCell()
        press(Key.DirectionRight)
        assertFocusLandsOn("Long After")
        press(Key.DirectionLeft)
        assertFocusOnTheFiveMinuteCell()
        press(Key.DirectionLeft)
        assertFocusLandsOn("Long Before")
    }

    @Test
    fun `a programme whose details were opened and closed is reached from both sides`() = withGuide {
        press(Key.DirectionRight, times = 2)
        assertFocusLandsOn("Third Show")
        press(Key.Enter)
        assertTrue(onAllNodes(hasText("Watch live", ignoreCase = true)).fetchSemanticsNodes().isNotEmpty(), "the details are open")
        press(Key.Escape)
        assertFocusLandsOn("Third Show")
        press(Key.DirectionLeft)
        assertFocusLandsOn("Second Show")
        press(Key.DirectionRight)
        assertFocusLandsOn("Third Show")
        press(Key.DirectionRight)
        assertFocusLandsOn("Fourth Show")
        press(Key.DirectionLeft)
        assertFocusLandsOn("Third Show")
    }

    @Test
    fun `Left from a Live radio block lands on the station's name and Right stays on the block`() = withGuide {
        press(Key.DirectionDown, times = 4)
        assertFocusLandsOn("Chan Five")
        press(Key.DirectionRight)
        assertFocusLandsOn("Live radio")
        press(Key.DirectionRight)
        assertFocusLandsOn("Live radio")
        press(Key.DirectionLeft)
        assertFocusLandsOn("Chan Five")
    }

    /** Right to the fifth programme: the guide has moved to show it, its end is on the screen's edge and the sixth is not drawn. */
    private fun ComposeUiTest.walkToTheFifth() {
        press(Key.DirectionRight)
        for (show in shows.subList(2, 5)) press(Key.DirectionRight)
        assertFocusLandsOn("Fifth Show")
        assertTrue(onAllNodes(hasText("Sixth Show", substring = true)).fetchSemanticsNodes().isEmpty(), "the sixth programme is not drawn yet")
    }

    @Test
    fun `a second Right before the guide has moved does not pass over a programme`() = withGuide {
        walkToTheFifth()
        // Both presses arrive before a frame is drawn: the sixth programme has not taken focus when the second one comes.
        onRoot().performKeyInput {
            keyDown(Key.DirectionRight); keyUp(Key.DirectionRight)
            keyDown(Key.DirectionRight); keyUp(Key.DirectionRight)
        }
        assertFocusLandsOn("Sixth Show")
    }

    @Test
    fun `holding Right walks the line to its last programme, one programme at a time`() = withGuide {
        val landings = mutableListOf<String>()
        fun note() { focusedTexts().firstOrNull { it in shows || it == "Chan One" }.let { if (it != landings.lastOrNull()) landings += it ?: "another line: ${focusedTexts()}" } }
        // The test moves the clock itself, three frames at a time, so that no more than one repeat of the held key comes
        // between two readings: it repeats every 50 ms once it has been down for 500.
        mainClock.autoAdvance = false
        note()
        onRoot().performKeyInput { keyDown(Key.DirectionRight) }
        note()
        repeat(150) {
            mainClock.advanceTimeBy(48)
            onRoot().performKeyInput { advanceEventTime(0) }
            note()
        }
        onRoot().performKeyInput { keyUp(Key.DirectionRight) }
        mainClock.autoAdvance = true
        waitForIdle()
        note()
        assertEquals(listOf("Chan One") + shows.drop(1), landings)
    }

    @Test
    fun `a programme the guide was moving to does not take focus after another key has moved it away`() = withGuide {
        walkToTheFifth()
        // Right asks for the sixth programme, which has to be brought on screen; Down comes before a frame is drawn.
        onRoot().performKeyInput {
            keyDown(Key.DirectionRight); keyUp(Key.DirectionRight)
            keyDown(Key.DirectionDown); keyUp(Key.DirectionDown)
        }
        waitForIdle()
        mainClock.advanceTimeBy(3_000)
        waitForIdle()
        val focused = focusedTexts()
        assertTrue(focused.any { it.startsWith("Other ") }, "Down moved focus to the line below, and it stays there: $focused")
    }
}
