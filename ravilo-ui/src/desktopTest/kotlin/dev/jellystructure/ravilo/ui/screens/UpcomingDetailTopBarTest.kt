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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.components.APP_BAR_AVATAR_TAG
import dev.jellystructure.ravilo.ui.components.APP_BAR_SEARCH_TAG
import dev.jellystructure.ravilo.ui.components.LocalDesktopBack
import dev.jellystructure.ravilo.ui.components.LocalDesktopTitle
import dev.jellystructure.ravilo.ui.components.appBarTabTag
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalHandset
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
 * DEB-9845 (seven-small-tv-papercuts.md FR-9, FR-10; Acceptance 9 and 10) — Coming Soon's detail page draws its layout's
 * bar: the TV's brand, four tabs, Search and avatar, the phone's brand row, the computer's toolbar. On the TV an Up at the
 * top of the page reaches the bar's Search, an Up on a scrolled page still scrolls, Down from any of the bar's items
 * comes back to the page where it was, and Back from the bar is left to the root.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class UpcomingDetailTopBarTest {
    private var server: HttpServer? = null

    @AfterTest fun stop() { server?.stop(0) }

    private val tabLabels = listOf("Home", "Movies", "Series", "Discover")
    private val tabs = mutableListOf<Int>()
    private var profiles = 0
    private var searches = 0
    private val escapes = mutableListOf<Key>()

    /** A stack of twenty episodes airing on one day: the schedule lists every one of them, so the page scrolls on a TV. */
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

    /** A TV's screen, 960 x 540 dp, under the root's arrow rule (R350), with the route's bar actions. */
    private fun page(family: LayoutFamily, block: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
            val store = UpcomingDetailStore(start(), "e1")
            setContent {
                CompositionLocalProvider(
                    LocalLayoutFamily provides family, LocalHandset provides (family == LayoutFamily.PHONE),
                    LocalDesktopBack provides {}, LocalDesktopTitle provides "Coming Soon",
                ) {
                    Box(
                        Modifier.fillMaxSize().arrowKeysMoveFocus(true)
                            .onKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) escapes += it.key; false },
                    ) {
                        UpcomingDetailScreen(
                            store,
                            topBar = SearchPageBar(onNavSelect = { tabs += it }, onProfile = { profiles++ }),
                            onSearch = { searches++ },
                        )
                    }
                }
            }
            waitUntil(timeoutMillis = 10_000) { (store.state.value as? UpcomingDetailState.Loaded)?.members?.size == 20 }
            waitForIdle()
            block()
        }

    private val scrolls = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    private fun SkikoComposeUiTest.scroll() = onNode(scrolls).fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!.value()
    private fun SkikoComposeUiTest.press(key: Key) { onRoot().performKeyInput { pressKey(key) }; waitForIdle() }
    private fun SkikoComposeUiTest.drawn(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.focused(tag: String) = drawn(hasTestTag(tag) and isFocused())
    private fun SkikoComposeUiTest.barHasFocus() =
        focused(APP_BAR_SEARCH_TAG) || focused(APP_BAR_AVATAR_TAG) || tabLabels.indices.any { focused(appBarTabTag(it)) }

    // ─── Acceptance 9 ─────────────────────────────────────────────────────────

    @Test fun `the TV layout draws the brand, the four tabs with none active, Search and the avatar`() = page(LayoutFamily.TV) {
        assertTrue(drawn(hasText("Ravilo")), "the brand")
        for (label in tabLabels) assertTrue(drawn(hasText(label)), "the $label tab")
        assertTrue(drawn(hasTestTag(APP_BAR_SEARCH_TAG)), "Search")
        assertTrue(drawn(hasTestTag(APP_BAR_AVATAR_TAG)), "the avatar")
        assertTrue(!barHasFocus(), "arrival is unchanged: the page holds focus, not the bar")
    }

    @Test fun `the phone layout draws the brand row and no tabs`() = page(LayoutFamily.PHONE) {
        assertTrue(drawn(hasText("Ravilo")), "the brand")
        assertTrue(!drawn(hasTestTag(appBarTabTag(0))) && !drawn(hasTestTag(APP_BAR_SEARCH_TAG)), "no TV bar on a phone")
    }

    @Test fun `the desktop layout draws the toolbar`() = page(LayoutFamily.DESKTOP) {
        assertTrue(drawn(hasTestTag("desk-toolbar-title")), "the toolbar's title")
        assertTrue(drawn(hasContentDescription("Back")), "the toolbar's Back")
        assertTrue(!drawn(hasText("Ravilo")) && !drawn(hasTestTag(appBarTabTag(0))), "no TV bar on a computer")
    }

    // ─── Acceptance 10 ────────────────────────────────────────────────────────

    @Test fun `Up at the top of the page reaches the bar's Search and Down comes back to the page`() = page(LayoutFamily.TV) {
        assertEquals(0f, scroll())
        press(Key.DirectionUp)
        assertTrue(focused(APP_BAR_SEARCH_TAG), "Up at scroll 0 lands on the bar's Search")
        assertEquals(0f, scroll())

        press(Key.DirectionDown)
        assertTrue(!barHasFocus(), "Down from Search returns focus to the page")
        assertEquals(0f, scroll(), "the Down that left the bar is not a scroll step")
        press(Key.DirectionDown)
        assertEquals(120f, scroll(), 1f)                 // FR-4 — the page has focus again, so Down scrolls it
    }

    @Test fun `an Up on a scrolled page keeps scrolling, and only the Up at the top reaches the bar`() = page(LayoutFamily.TV) {
        press(Key.DirectionDown); press(Key.DirectionDown)
        assertEquals(240f, scroll(), 1f)
        press(Key.DirectionUp)
        assertEquals(120f, scroll(), 1f)
        assertTrue(!barHasFocus(), "a scrolled page scrolls on Up")
        press(Key.DirectionUp)
        assertEquals(0f, scroll())
        assertTrue(!barHasFocus(), "the Up that reached the top is still a scroll step")
        press(Key.DirectionUp)
        assertTrue(focused(APP_BAR_SEARCH_TAG), "Up at the top lands on the bar's Search")
    }

    @Test fun `Down from any bar item returns to the page at the scroll it had`() = page(LayoutFamily.TV) {
        // Every item of the bar in turn: Search, then the tabs leftwards, then the avatar.
        val walks: List<Pair<String, List<Key>>> = listOf(APP_BAR_SEARCH_TAG to emptyList<Key>()) +
            tabLabels.indices.reversed().map { i -> appBarTabTag(i) to List(tabLabels.size - i) { Key.DirectionLeft } } +
            listOf(APP_BAR_AVATAR_TAG to listOf(Key.DirectionRight))
        for ((tag, keys) in walks) {
            press(Key.DirectionUp)
            keys.forEach { press(it) }
            assertTrue(focused(tag), "$tag has focus")
            press(Key.DirectionDown)
            assertTrue(!barHasFocus(), "Down from $tag returns focus to the page")
            assertEquals(0f, scroll(), "Down from $tag moves nothing")
        }
    }

    @Test fun `the bar's items do what the route gave them, and Back from the bar is left to the root`() = page(LayoutFamily.TV) {
        press(Key.DirectionUp)
        press(Key.Enter)
        assertEquals(1, searches)
        press(Key.DirectionLeft)
        press(Key.Enter)
        assertEquals(listOf(3), tabs)                    // the last tab, by the route's rule and no other
        press(Key.DirectionRight); press(Key.DirectionRight)
        assertTrue(focused(APP_BAR_AVATAR_TAG))
        press(Key.Enter)
        assertEquals(1, profiles)

        press(Key.Escape)
        assertEquals(1, escapes.size, "Back from the bar leaves the page in one press")
    }
}
