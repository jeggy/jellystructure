package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.shared.tv.BrowseFacets
import dev.jellystructure.shared.tv.FacetItem
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.DiscoverEntry
import dev.jellystructure.shared.tv.DiscoverResponse
import dev.jellystructure.shared.tv.DiscoverRow
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.RequestEntry
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * R350 (FR-R350-20..22) — Discover's *Search to request* pill is a D-pad stop: Right off the last tab reaches it, its own
 * four edges, Right off the last tab on any other tab stays put, and Back from the request search lands on it.
 * Stand-in data only; the stores have no server behind them.
 */
@OptIn(ExperimentalTestApi::class)
class DiscoverSearchPillFocusTest {
    // A loaded Discover feed (one stand-in row), so the Request tab's own focus-on-entry runs the way it does on a TV.
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        fun reply(path: String, body: String) = createContext(path) { ex ->
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong()); ex.responseBody.use { it.write(bytes) }
        }
        reply("/api/tv/discover", RaviloWireJson.encodeToString(DiscoverResponse.serializer(), DiscoverResponse(
            available = true, canRequest = true,
            rows = listOf(DiscoverRow(feedId = "feed1", feedName = "Wishlist", entries = (1..3).map { i ->
                DiscoverEntry(
                    entry = RequestEntry(tmdbId = 70 + i, title = "Wish $i", year = 2000 + i, genre = "Drama"),
                    acquisition = AcquisitionRecord(itemKey = "tmdb:${70 + i}"),
                )
            })),
        )))
        reply("/api/tv/discover/requests/mine", "[]")
        start()
    }
    private val api = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")

    @AfterTest fun stop() = server.stop(0)
    private val facets = BrowseFacets(networks = (1..3).map { FacetItem(name = "Network $it", count = 9 - it) })
    private val segments = listOf(DiscoverSegment.COMING_SOON, DiscoverSegment.NETWORKS, DiscoverSegment.REQUEST)

    private fun ComposeUiTest.render(
        segment: DiscoverSegment,
        store: DiscoverStore = DiscoverStore(api),
        onSearchSeerr: () -> Unit = {},
    ) {
        setContent {
            DiscoverScreen(
                segment = segment, segments = segments,
                onSegment = {}, focusSegmentOnEntry = false, onFocusSegmentConsumed = {},
                displayName = "Olivar", onNavSelect = {}, onProfile = {}, onSearch = {},
                upcomingStore = null, onUpcomingItemSelect = {}, requestStore = store, onEntrySelect = { _, _ -> },
                onSearchSeerr = onSearchSeerr, taxonomyStore = TaxonomyStore { facets }, onTileSelect = { _, _, _ -> },
            )
        }
        waitForIdle()
    }

    private fun ComposeUiTest.press(key: Key) {
        onRoot().performKeyInput { keyDown(key); keyUp(key) }
        waitForIdle()
    }

    private fun ComposeUiTest.focus(text: String) {
        // DEB-11328 — a TV segment is a face with the word inside it, so the click and the word are one merged node.
        onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.RequestFocus)
        waitForIdle()
    }

    private fun ComposeUiTest.focusedWithText(text: String) =
        onNode(isFocused() and (hasText(text) or hasAnyDescendant(hasText(text))), useUnmergedTree = true).assertExists()

    @Test fun rightFromTheLastTabFocusesThePill() = runComposeUiTest {
        render(DiscoverSegment.REQUEST)
        val pill = "Search to request"
        focus("Request")
        press(Key.DirectionRight)
        focusedWithText(pill)
    }

    @Test fun thePillsOwnEdges() = runComposeUiTest {
        render(DiscoverSegment.REQUEST)
        val pill = "Search to request"
        fun toPill() { focus("Request"); press(Key.DirectionRight); focusedWithText(pill) }
        toPill(); press(Key.DirectionLeft); focusedWithText("Request")
        press(Key.DirectionRight); focusedWithText(pill)
        press(Key.DirectionDown); focusedWithText("Request")
        press(Key.DirectionRight); focusedWithText(pill)
        press(Key.DirectionRight); focusedWithText(pill)           // Right does nothing
        press(Key.DirectionUp); focusedWithText("Discover")        // the top bar's Discover item
    }

    @Test fun rightFromTheLastTabOnAnotherTabStaysPut() = runComposeUiTest {
        render(DiscoverSegment.COMING_SOON)
        focus("Request")
        press(Key.DirectionRight)
        focusedWithText("Request")
    }

    @Test fun okOnThePillOpensTheSearchOnce() = runComposeUiTest {
        var opened = 0
        render(DiscoverSegment.REQUEST, onSearchSeerr = { opened++ })
        focus("Request"); press(Key.DirectionRight)
        focusedWithText("Search to request")
        press(Key.Enter)
        assertEquals(1, opened)
    }

    @Test fun backFromTheSearchLandsOnThePill() = runComposeUiTest {
        val store = DiscoverStore(api).also { it.returnToSearchPill = true }
        render(DiscoverSegment.REQUEST, store)
        mainClock.advanceTimeBy(500)
        waitForIdle()
        focusedWithText("Search to request")
        press(Key.DirectionDown)
        assertFalse(store.returnToSearchPill)   // spent once focus left the pill
    }

    @Test fun aPendingTileRestoreWinsWhenThePillDidNotOpenTheSearch() = runComposeUiTest {
        val store = DiscoverStore(api).also { it.lastSelectedItemKey = "feed1:7" }
        render(DiscoverSegment.REQUEST, store)
        onNode(isFocused() and hasText("Search to request"), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun backAfterARealPushLandsOnThePill() = runComposeUiTest {
        val store = DiscoverStore(api)
        var onDiscover by mutableStateOf(true)
        setContent {
            if (onDiscover) DiscoverScreen(
                segment = DiscoverSegment.REQUEST, segments = segments,
                onSegment = {}, focusSegmentOnEntry = false, onFocusSegmentConsumed = {},
                displayName = "Olivar", onNavSelect = {}, onProfile = {}, onSearch = {},
                upcomingStore = null, onUpcomingItemSelect = {}, requestStore = store, onEntrySelect = { _, _ -> },
                onSearchSeerr = { onDiscover = false }, taxonomyStore = TaxonomyStore { facets }, onTileSelect = { _, _, _ -> },
            )
        }
        waitForIdle()
        focus("Request"); press(Key.DirectionRight)
        focusedWithText("Search to request")
        press(Key.Enter)
        onDiscover = true
        mainClock.advanceTimeBy(500)
        waitForIdle()
        focusedWithText("Search to request")
    }
}
