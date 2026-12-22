package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * DEB-10005 (seven-small-tv-papercuts FR-15) — Back from a channel tuned from the guide finds the guide where it was
 * left. Only the top of the app's stack is composed, so the page is taken away while the channel plays and built again
 * on the same store on Back; each test does the same with a stand-in for the player.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LiveTvGuidePlayerReturnTest {
    private val radio = 33   // a station with no guide: one Live radio block
    private val long = 27    // a programme on now that is wider than the window

    /** Forty channels in two categories; each has a programme on now and two later ones. */
    private class Guide(val store: LiveTvGuideStore, val channelAsks: AtomicInteger) {
        var playing by mutableStateOf<String?>(null)
    }

    private fun withGuide(block: ComposeUiTest.(Guide) -> Unit) {
        val now = System.currentTimeMillis()
        val h = 3_600_000L
        val asks = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            val body = when {
                path.endsWith("/channels") -> {
                    asks.incrementAndGet()
                    (1..40).joinToString(",", "[", "]") {
                        val cat = if (it % 2 == 0) "Even" else "Odd"
                        val kind = if (it == radio) "radio" else "tv"
                        """{"channel_id":"c$it","name":"Chan $it","number":$it,"order":$it,"shown":true,"logo_url":null,"category":"$cat","has_guide":${it != radio},"kind":"$kind"}"""
                    }
                }
                path.endsWith("/guide") -> (1..40).filter { it != radio }.joinToString(",", "[", "]") {
                    if (it == long) """{"channel_id":"c$it","name":"Long $it","start_ms":${now - 3 * h},"end_ms":${now + 3 * h}}"""
                    else """{"channel_id":"c$it","name":"Prog $it","start_ms":${now - h / 2},"end_ms":${now + h}},
                            {"channel_id":"c$it","name":"Later $it","start_ms":${now + h},"end_ms":${now + 2 * h}},
                            {"channel_id":"c$it","name":"Night $it","start_ms":${now + 2 * h},"end_ms":${now + 3 * h}}"""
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
            val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
            val guide = Guide(LiveTvGuideStore(client), asks)
            runComposeUiTest {
                setContent {
                    if (guide.playing == null) {
                        LiveTvGuideScreen(store = guide.store, displayName = "A", onBack = {}, onTuneChannel = { guide.playing = it.channelId })
                    } else Box(Modifier.testTag("player"))
                }
                waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Chan 1")).fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                block(guide)
            }
        } finally { server.stop(0) }
    }

    private fun focusedOn(text: String) = isFocused().and(hasText(text, substring = true).or(hasAnyDescendant(hasText(text, substring = true))))
    private fun ComposeUiTest.shows(text: String) = onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.press(key: Key) { onRoot().performKeyInput { pressKey(key) }; waitForIdle() }
    private fun ComposeUiTest.scrollTo(channel: String) {
        onNode(SemanticsMatcher("the vertical list") { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null })
            .performScrollToNode(hasText(channel))
        waitForIdle()
    }
    private fun ComposeUiTest.focus(text: String) {
        onNode(hasText(text, substring = true)).performSemanticsAction(SemanticsActions.RequestFocus)
        waitForIdle()
        onNode(focusedOn(text)).assertExists()
    }
    private fun ComposeUiTest.topOf(text: String) = onNode(hasText(text)).getUnclippedBoundsInRoot().top
    private fun ComposeUiTest.leftOfFocused() = onNode(isFocused()).getUnclippedBoundsInRoot().left
    /** The channel plays (the guide is gone), then Back builds the guide again. */
    private fun ComposeUiTest.backFromPlayer(guide: Guide, channelId: String) {
        assertEquals(channelId, guide.playing)
        onNodeWithTag("player").assertExists()
        guide.playing = null
        waitForIdle()
    }
    private fun ComposeUiTest.awaitFocusOn(text: String) {
        waitUntil(timeoutMillis = 5_000) { onAllNodes(focusedOn(text)).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    @Test
    fun `Back after Watch live returns to the cell that opened the details`() = withGuide { guide ->
        scrollTo("Chan 25")
        focus("Prog 25")
        val top = topOf("Chan 25")
        press(Key.Enter)   // the details
        press(Key.Enter)   // Watch live
        backFromPlayer(guide, "c25")
        awaitFocusOn("Prog 25")
        assertEquals(top, topOf("Chan 25"), "the channel list sits where it sat")
        assertTrue(!shows("Chan 1"), "the list must not have gone back to channel 1")
        assertTrue(!shows("Watch live"), "the details are closed")
        assertEquals(1, guide.channelAsks.get(), "the guide is not loaded again")
        // The cell is still the row's on-now cell: Right from the channel's name lands on it (DEB-9897 FR-1).
        focus("Chan 25")
        press(Key.DirectionRight)
        onNode(focusedOn("Prog 25")).assertExists()
    }

    @Test
    fun `Back after OK on a channel's name returns to that name`() = withGuide { guide ->
        scrollTo("Chan 30")
        focus("Chan 30")
        val top = topOf("Chan 30")
        press(Key.Enter)
        backFromPlayer(guide, "c30")
        awaitFocusOn("Chan 30")
        assertEquals(top, topOf("Chan 30"), "the channel list sits where it sat")
        assertEquals(1, guide.channelAsks.get(), "the guide is not loaded again")
    }

    @Test
    fun `Back after OK on a station's Live radio block returns to that block`() = withGuide { guide ->
        scrollTo("Chan $radio")
        focus("Live radio")
        val top = topOf("Chan $radio")
        press(Key.Enter)
        backFromPlayer(guide, "c$radio")
        awaitFocusOn("Live radio")
        assertEquals(top, topOf("Chan $radio"), "the channel list sits where it sat")
        assertEquals(1, guide.channelAsks.get(), "the guide is not loaded again")
    }

    @Test
    fun `the grid shows the same stretch of time`() = withGuide { guide ->
        // The screen leaves Left and Right between cells to the platform's focus search, which a desktop test does
        // not have, so the highlight is put on each cell of the walk.
        scrollTo("Chan 25")
        focus("Later 25")
        val opened = leftOfFocused()
        focus("Night 25")   // the third cell is clipped at the right edge: the grid moves on to show it
        focus("Later 25")   // the second is in view, so the grid stays where the third put it
        val left = leftOfFocused()
        assertNotEquals(opened, left, "the walk moved the grid away from where the guide opens")
        press(Key.Enter)
        press(Key.Enter)
        backFromPlayer(guide, "c25")
        awaitFocusOn("Later 25")
        assertEquals(left, leftOfFocused(), "the cell is at the same place on screen")
    }

    @Test
    fun `a programme wider than the window stays put when the highlight comes back to it`() = withGuide { guide ->
        scrollTo("Chan $long")
        focus("Long $long")
        val left = leftOfFocused()
        press(Key.Enter)
        press(Key.Escape)   // FR-1 — Back from the details
        awaitFocusOn("Long $long")
        assertEquals(left, leftOfFocused(), "Back from the details must not slide the grid to the cell's end")
        press(Key.Enter)
        press(Key.Enter)
        backFromPlayer(guide, "c$long")
        awaitFocusOn("Long $long")
        assertEquals(left, leftOfFocused(), "Back from the player must not slide the grid to the cell's end")
    }

    @Test
    fun `the chosen category chip is still chosen`() = withGuide { guide ->
        focus("Even")
        press(Key.Enter)
        waitUntil(timeoutMillis = 2_000) { !shows("Chan 1") }
        focus("Chan 2")
        press(Key.Enter)
        backFromPlayer(guide, "c2")
        awaitFocusOn("Chan 2")
        assertTrue(!shows("Chan 1") && !shows("Chan 3"), "only the chosen category's channels are listed")
        assertTrue(shows("Chan 4"))
    }

    @Test
    fun `the place is read once, and a page built again without a tune loads and opens on channel 1`() = withGuide { guide ->
        scrollTo("Chan 30")
        focus("Chan 30")
        press(Key.Enter)
        backFromPlayer(guide, "c30")
        awaitFocusOn("Chan 30")
        // The page goes and comes back with no tune from it (another page was opened over it, say).
        guide.playing = "elsewhere"
        waitForIdle()
        guide.playing = null
        waitForIdle()
        awaitFocusOn("Chan 1")
        assertEquals(2, guide.channelAsks.get(), "a new visit loads the guide")
        assertTrue(!shows("Chan 30"), "the list is at the top")
    }

    @Test
    fun `a control that is no longer there gives the highlight to the first channel's name`() = withGuide { guide ->
        guide.store.leaveAt(GuidePlace("ch:gone", null, ListScroll(20, 0), 0f))
        guide.playing = "c20"
        waitForIdle()
        guide.playing = null
        waitForIdle()
        awaitFocusOn("Chan 1")
        assertEquals(1, guide.channelAsks.get(), "the guide is not loaded again")
    }
}
