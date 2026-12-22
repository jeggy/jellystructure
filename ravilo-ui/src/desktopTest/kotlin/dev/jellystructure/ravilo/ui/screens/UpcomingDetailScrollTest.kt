package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.UpcomingDetail
import dev.jellystructure.shared.tv.UpcomingFeed
import dev.jellystructure.shared.tv.UpcomingItem
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-9828 (seven-small-tv-papercuts.md FR-4) — Coming Soon's detail page scrolls with the D-pad on the TV: Down a step a
 * press until the footer is on screen, Up back to the top, Back past the page from any scroll position. The page was
 * its own only focus target and scrolled by touch alone, so a TV could never show the schedule's end or the footer.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class UpcomingDetailScrollTest {
    private var server: HttpServer? = null

    @AfterTest fun stop() { server?.stop(0) }

    private val footer = "Added to your library automatically when it airs or releases."

    /** A stack of twenty episodes airing on one day: the schedule lists every one of them, so it runs well off a TV's screen. */
    private fun episode(n: Int) = UpcomingItem(
        id = "e$n", kind = MediaKind.SERIES, title = "Test series", date = "2031-01-05", time = "20:00",
        season = 1, episode = n, seriesKey = "s1", synopsis = "An invented synopsis.",
    )

    private fun start(): TvApiClient {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun reply(ex: HttpExchange, body: String) {
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong()); ex.responseBody.use { it.write(bytes) }
        }
        s.createContext("/api/tv/upcoming/item/e1") { reply(it, RaviloWireJson.encodeToString(UpcomingDetail.serializer(), UpcomingDetail(episode(1)))) }
        s.createContext("/api/tv/upcoming") { reply(it, RaviloWireJson.encodeToString(UpcomingFeed.serializer(), UpcomingFeed(enabled = true, items = (1..20).map(::episode)))) }
        s.start()
        server = s
        return TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${s.address.port}", { "token" }, platform = "tv")
    }

    /** A TV's screen: 960 x 540 dp. [escapes] counts the Back presses the page let through to the app's root. */
    private fun page(family: LayoutFamily, escapes: MutableList<Key> = mutableListOf(), block: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
            val store = UpcomingDetailStore(start(), "e1")
            setContent {
                CompositionLocalProvider(LocalLayoutFamily provides family) {
                    Box(Modifier.fillMaxSize().onKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) escapes += it.key; false }) {
                        UpcomingDetailScreen(store)
                    }
                }
            }
            waitUntil(timeoutMillis = 10_000) { (store.state.value as? UpcomingDetailState.Loaded)?.members?.size == 20 }
            waitForIdle()
            block()
        }

    private val scrolls = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    private fun SkikoComposeUiTest.range() = onNode(scrolls).fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!
    private fun SkikoComposeUiTest.scroll() = range().value()
    private fun SkikoComposeUiTest.press(key: Key) { onRoot().performKeyInput { pressKey(key) }; waitForIdle() }
    /** Where the footer is laid out, not clipped to the scroller: `boundsInRoot` would always be inside the window. */
    private fun SkikoComposeUiTest.footerBounds() = onNode(hasText(footer)).fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

    @Test fun `on the TV Down scrolls a step a press until the footer is on screen, and Up returns to the top`() = page(LayoutFamily.TV) {
        assertEquals(0f, scroll())
        assertTrue(footerBounds().top >= 540f, "the footer starts below the screen: ${footerBounds()}")

        press(Key.DirectionDown)
        assertEquals(120f, scroll(), 1f)

        var presses = 1
        while (scroll() < range().maxValue() && presses < 40) { press(Key.DirectionDown); presses++ }
        assertEquals(range().maxValue(), scroll())
        assertTrue(presses > 2, "a long schedule takes more than two presses, took $presses")
        val foot = footerBounds()
        assertTrue(foot.top >= 0f && foot.bottom <= 540f && foot.height > 0f, "the footer is fully on screen: $foot")

        // Down at the end moves nothing.
        press(Key.DirectionDown)
        assertEquals(range().maxValue(), scroll())

        press(Key.DirectionUp)
        assertEquals(range().maxValue() - 120f, scroll(), 1f)
        repeat(presses) { press(Key.DirectionUp) }
        assertEquals(0f, scroll())
    }

    @Test fun `Back is left to the root from any scroll position`() {
        val escapes = mutableListOf<Key>()
        page(LayoutFamily.TV, escapes) {
            press(Key.Escape)
            press(Key.DirectionDown); press(Key.DirectionDown)
            assertTrue(scroll() > 0f)
            press(Key.Escape)
            assertEquals(2, escapes.size)
        }
    }

    @Test fun `on a phone and a computer the arrows do not scroll the page`() {
        for (family in listOf(LayoutFamily.PHONE, LayoutFamily.DESKTOP)) page(family) {
            press(Key.DirectionDown)
            assertEquals(0f, scroll(), "$family")
            server?.stop(0)
        }
    }
}
