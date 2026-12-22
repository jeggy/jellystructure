package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import dev.jellystructure.ravilo.ui.components.APP_BAR_AVATAR_TAG
import dev.jellystructure.ravilo.ui.components.APP_BAR_SEARCH_TAG
import dev.jellystructure.ravilo.ui.components.appBarTabTag
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.Channel
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-10006 (FR-R280-3, amendment 2026-12-22) — the failure card stays in reach of the D-pad. On every page that draws the
 * top bar over a failed load, Down from any of the bar's items goes back to the card's first button; on the TV guide and
 * on a channel's page it did nothing, and on a wall with a filter bar (the Movies and Series tabs, Library, a See-all) it
 * went looking for a filter chip a failed load never draws, so once the ring had left Retry for the bar the page could only
 * be left. Home and the detail pages draw no bar over a
 * failed load, so the card is all their D-pad can reach and they are not here.
 *
 * Each page runs against a server that refuses the connection (the QA's cut network), on a TV's screen under the root's
 * arrow rule (R350), so Up from the button is the focus search a TV runs.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class FailureCardBarReturnTest {
    private val api = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv")
    private val retry = "Retry"

    private fun page(content: @Composable () -> Unit, block: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
            setContent {
                CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalHandset provides false) {
                    Box(Modifier.fillMaxSize().arrowKeysMoveFocus(true)) { content() }
                }
            }
            waitUntil(timeoutMillis = 15_000) { drawn(hasText(retry)) }
            waitForIdle()
            block()
        }

    private fun SkikoComposeUiTest.press(key: Key) { onRoot().performKeyInput { pressKey(key) }; waitForIdle() }
    private fun SkikoComposeUiTest.drawn(matcher: SemanticsMatcher) = onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.on(text: String) = drawn(isFocused() and (hasText(text) or hasAnyDescendant(hasText(text))))
    private fun SkikoComposeUiTest.focused(tag: String) = drawn(hasTestTag(tag) and isFocused())
    private fun SkikoComposeUiTest.onTheBar() =
        focused(APP_BAR_SEARCH_TAG) || focused(APP_BAR_AVATAR_TAG) || (0..3).any { focused(appBarTabTag(it)) }
    /** A bridge may take a frame or two (a requester that is retried); the key must still end on the button. */
    private fun SkikoComposeUiTest.settlesOn(text: String, what: String) {
        runCatching { waitUntil(timeoutMillis = 3_000) { on(text) } }
        assertTrue(on(text), what)
    }

    /** The card has focus on arrival; Up reaches the bar; Down from each of the bar's items comes back to Retry in [downs] presses. */
    private fun SkikoComposeUiTest.downFromTheBarReturnsToRetry(downs: Int = 1) {
        settlesOn(retry, "the failure card takes focus when it appears")
        press(Key.DirectionUp)
        if (downs > 1) press(Key.DirectionUp)
        assertTrue(onTheBar(), "Up from Retry reaches the bar")
        repeat(downs) { press(Key.DirectionDown) }
        settlesOn(retry, "Down from the bar item Up reached returns to Retry")
        for (tag in listOf(appBarTabTag(0), appBarTabTag(3), APP_BAR_SEARCH_TAG, APP_BAR_AVATAR_TAG)) {
            onNode(hasTestTag(tag), useUnmergedTree = true).performSemanticsAction(SemanticsActions.RequestFocus)
            waitForIdle()
            assertTrue(focused(tag), "$tag takes focus")
            repeat(downs) { press(Key.DirectionDown) }
            settlesOn(retry, "Down from $tag returns to Retry")
        }
    }

    @Test fun `the TV guide`() = page({
        LiveTvGuideScreen(store = LiveTvGuideStore(api), displayName = "A", onBack = {}, onTuneChannel = {})
    }) { downFromTheBarReturnsToRetry() }

    @Test fun `a channel's page`() = page({
        ChannelScreen(
            channel = Channel(id = "c1", name = "A channel", logoUrl = null, brandColor = null), store = ChannelStore(api),
            displayName = "A", onBack = {}, onNavSelect = {}, onProfile = {}, onSearch = {}, onItemSelect = {},
        )
    }) { downFromTheBarReturnsToRetry() }

    // The Movies and Series tabs and Library are filtered walls with a filter bar (RaviloApp's Dest.Browse).
    @Test fun `the Movies tab`() = page({
        SeededBrowseScreen(
            store = SeededBrowseStore(api, seedQuery = null, seedMediaKind = "MOVIE", continueWatching = false), title = "Movies",
            breadcrumb = null, subtitle = null, showTypeFacet = false, showFacetBar = true, activeNav = 1,
            displayName = "A", onBack = {}, onProfile = {}, onSearch = {}, onItemSelect = {},
        )
    }) { downFromTheBarReturnsToRetry() }

    @Test fun `My List`() = page({
        BrowseScreen(kind = BrowseKind.MY_LIST, store = BrowseStore(api), displayName = "A", onBack = {}, onItemSelect = {}, onProfile = {}, onSearch = {}, tv = true)
    }) { downFromTheBarReturnsToRetry() }

    @Test fun `a See-all wall with its filter bar`() = page({
        SeededBrowseScreen(
            store = SeededBrowseStore(api, null, null), title = "A wall", breadcrumb = null, subtitle = null,
            showTypeFacet = true, showFacetBar = true, displayName = "A", onBack = {}, onProfile = {}, onSearch = {}, onItemSelect = {},
        )
    }) { downFromTheBarReturnsToRetry() }

    @Test fun `a wall without a filter bar`() = page({
        SeededBrowseScreen(
            store = SeededBrowseStore(api, null, null), title = "A wall", breadcrumb = null, subtitle = null,
            showTypeFacet = false, showFacetBar = false, displayName = "A", onBack = {}, onProfile = {}, onSearch = {}, onItemSelect = {},
        )
    }) { downFromTheBarReturnsToRetry() }

    // R350 (FR-R350-5) — Discover's bar goes to the selected tab first, so the card is the second Down.
    private fun discover(segment: DiscoverSegment) = page({
        DiscoverScreen(
            segment = segment, segments = listOf(DiscoverSegment.COMING_SOON, DiscoverSegment.NETWORKS, DiscoverSegment.REQUEST),
            onSegment = {}, focusSegmentOnEntry = false, onFocusSegmentConsumed = {},
            displayName = "A", onNavSelect = {}, onProfile = {}, onSearch = {},
            upcomingStore = UpcomingStore(api), onUpcomingItemSelect = {}, requestStore = DiscoverStore(api), onEntrySelect = { _, _ -> },
            onSearchSeerr = {}, taxonomyStore = TaxonomyStore(api), onTileSelect = { _, _, _ -> },
        )
    }) { downFromTheBarReturnsToRetry(downs = 2) }

    @Test fun `Discover's Coming Soon`() = discover(DiscoverSegment.COMING_SOON)
    @Test fun `Discover's Networks`() = discover(DiscoverSegment.NETWORKS)
    @Test fun `Discover's Request`() = discover(DiscoverSegment.REQUEST)
}
