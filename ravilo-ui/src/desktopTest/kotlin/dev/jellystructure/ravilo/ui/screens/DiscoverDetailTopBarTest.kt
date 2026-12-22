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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyDescendant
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
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverDetail
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.RequestEntry
import dev.jellystructure.shared.tv.RequestLanguageOption
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-9845 (seven-small-tv-papercuts.md FR-9, FR-10; Acceptance 9 and 10) — the request page draws its layout's bar: the
 * TV's brand, four tabs, Search and avatar, the phone's brand row, the computer's toolbar. On the TV Up from the request
 * button reaches the bar's Search, Down from any of the bar's items comes back to the request button, and Back from the
 * bar is left to the root. Change language and the cast row keep the Up they had before the bar was there.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class DiscoverDetailTopBarTest {
    private var server: HttpServer? = null

    @AfterTest fun stop() { server?.stop(0) }

    private val tabLabels = listOf("Home", "Movies", "Series", "Discover")
    private val tabs = mutableListOf<Int>()
    private var profiles = 0
    private var searches = 0
    private val escapes = mutableListOf<Key>()

    private val languages = listOf(RequestLanguageOption("original", "Original"), RequestLanguageOption("nordic", "Nordic"))
    private val faces = listOf("Ada Vale", "Bo Lind", "Cy Marsh", "Di Roan", "Ed Sorrel", "Fay Holt")   // invented names

    /** A film nobody has asked for yet, or one whose request still waits for its language (Change language is drawn then). */
    private fun detail(waiting: Boolean = false, cast: List<String> = emptyList()) = DiscoverDetail(
        entry = RequestEntry(tmdbId = 7, title = "Test film", overview = "An invented overview."),
        acquisition = AcquisitionRecord(
            "tmdb:7", tmdbId = 7, status = if (waiting) AcquisitionStatus.REQUESTED else AcquisitionStatus.NOT_REQUESTED,
            title = "Test film", language = if (waiting) "nordic" else null, languageStrictWaiting = waiting,
        ),
        cast = cast.mapIndexed { i, name -> Person("p$i", name, "Role $i", null) },
        languages = if (waiting) languages else emptyList(), defaultLanguage = if (waiting) "original" else null,
        canRequest = true,
    )

    private fun start(detail: DiscoverDetail): TvApiClient {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun reply(ex: HttpExchange, body: String) {
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong()); ex.responseBody.use { it.write(bytes) }
        }
        s.createContext("/api/tv/discover/item/movie/7") { reply(it, RaviloWireJson.encodeToString(DiscoverDetail.serializer(), detail)) }
        s.start()
        server = s
        return TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${s.address.port}", { "token" }, platform = "tv")
    }

    /** A TV's screen, 960 x 540 dp, under the root's arrow rule (R350), with the route's bar actions. */
    private fun page(family: LayoutFamily, detail: DiscoverDetail = detail(), block: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
            val store = DiscoverDetailStore(start(detail), "movie", 7)
            setContent {
                CompositionLocalProvider(
                    LocalLayoutFamily provides family, LocalHandset provides (family == LayoutFamily.PHONE),
                    LocalDesktopBack provides {}, LocalDesktopTitle provides "Discover",
                ) {
                    Box(
                        Modifier.fillMaxSize().arrowKeysMoveFocus(true)
                            .onKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) escapes += it.key; false },
                    ) {
                        DiscoverDetailScreen(
                            store, onWatchMovie = { _, _ -> }, onGoToSeries = {},
                            topBar = SearchPageBar(onNavSelect = { tabs += it }, onProfile = { profiles++ }),
                            onSearch = { searches++ },
                        )
                    }
                }
            }
            waitUntil(timeoutMillis = 10_000) { store.state.value is DiscoverDetailState.Loaded }
            waitForIdle()
            block()
        }

    private fun SkikoComposeUiTest.press(key: Key) { onRoot().performKeyInput { pressKey(key) }; waitForIdle() }
    private fun SkikoComposeUiTest.drawn(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.focused(tag: String) = drawn(hasTestTag(tag) and isFocused())
    private fun SkikoComposeUiTest.barHasFocus() =
        focused(APP_BAR_SEARCH_TAG) || focused(APP_BAR_AVATAR_TAG) || tabLabels.indices.any { focused(appBarTabTag(it)) }
    /** The page's button with this label has focus (DEB-5838 FR-4: the button merges its text). */
    private fun SkikoComposeUiTest.focusedOn(label: String) =
        onAllNodes(isFocused().and(hasAnyDescendant(hasText(label)).or(hasText(label)))).fetchSemanticsNodes().isNotEmpty()

    // ─── Acceptance 9 ─────────────────────────────────────────────────────────

    @Test fun `the TV layout draws the brand, the four tabs with none active, Search and the avatar`() = page(LayoutFamily.TV) {
        assertTrue(drawn(hasText("Ravilo")), "the brand")
        for (label in tabLabels) assertTrue(drawn(hasText(label)), "the $label tab")
        assertTrue(drawn(hasTestTag(APP_BAR_SEARCH_TAG)), "Search")
        assertTrue(drawn(hasTestTag(APP_BAR_AVATAR_TAG)), "the avatar")
        assertTrue(focusedOn("Request"), "arrival is unchanged: the request button holds focus, not the bar")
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

    @Test fun `Up from the request button reaches the bar's Search and Down comes back to it`() = page(LayoutFamily.TV) {
        press(Key.DirectionUp)
        assertTrue(focused(APP_BAR_SEARCH_TAG), "Up from Request lands on the bar's Search")
        press(Key.DirectionDown)
        assertTrue(focusedOn("Request"), "Down from Search lands on the request button")
        assertTrue(!barHasFocus())
    }

    @Test fun `Down from any bar item returns to the request button`() = page(LayoutFamily.TV) {
        // Every item of the bar in turn: Search, then the tabs leftwards, then the avatar.
        val walks: List<Pair<String, List<Key>>> = listOf(APP_BAR_SEARCH_TAG to emptyList<Key>()) +
            tabLabels.indices.reversed().map { i -> appBarTabTag(i) to List(tabLabels.size - i) { Key.DirectionLeft } } +
            listOf(APP_BAR_AVATAR_TAG to listOf(Key.DirectionRight))
        for ((tag, keys) in walks) {
            press(Key.DirectionUp)
            keys.forEach { press(it) }
            assertTrue(focused(tag), "$tag has focus")
            press(Key.DirectionDown)
            assertTrue(focusedOn("Request"), "Down from $tag lands on the request button")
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

    // ─── FR-9: nothing else on the page moves or changes ─────────────────────

    @Test fun `Change language is still one Up from the action button, and the bar is one Up further`() = page(LayoutFamily.TV, detail(waiting = true)) {
        assertTrue(!barHasFocus() && !focusedOn("Change language"), "arrival is on the action button")
        press(Key.DirectionUp)
        assertTrue(focusedOn("Change language"), "Up from the action button is Change language, as before the bar")
        press(Key.DirectionUp)
        assertTrue(focused(APP_BAR_SEARCH_TAG), "Up from Change language lands on the bar's Search")
        press(Key.DirectionDown)
        assertTrue(!barHasFocus() && !focusedOn("Change language"), "Down from the bar lands on the action button")
    }

    @Test fun `Up from a face far along the cast row is the request button, not the bar`() = page(LayoutFamily.TV, detail(cast = faces)) {
        press(Key.DirectionDown)
        repeat(faces.size - 1) { press(Key.DirectionRight) }
        assertTrue(drawn(isFocused() and hasAnyDescendant(hasText(faces.last()))) || drawn(isFocused() and hasText(faces.last())), "the last face has focus")
        press(Key.DirectionUp)
        assertTrue(focusedOn("Request"), "Up from the last face lands on the request button")
        assertTrue(!barHasFocus())
    }
}
