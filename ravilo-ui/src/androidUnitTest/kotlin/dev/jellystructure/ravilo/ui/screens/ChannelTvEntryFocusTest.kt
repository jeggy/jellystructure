package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.Channel
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.Row
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * DEB-9888 (FR-1) — a collection without a hero opens on the TV with focus on its first title, not on the bar: no tab
 * is current on a collection's page, so focus on the bar sat on the Home tab and cost a Down before anything could be
 * picked. An empty collection has no title to take it and keeps the bar. TV layout (the default), D-pad focus.
 * Stand-in titles only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class ChannelTvEntryFocusTest {
    @get:Rule val rule = createComposeRule()

    private val channel = Channel(id = "c1", name = "Stand-in Collection", logoUrl = null, brandColor = null)

    private fun card(i: Int) = MediaCard(id = "t$i", kind = MediaKind.MOVIE, title = "Tile$i", year = 2001,
        genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private fun render(rows: List<Row>) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val feed = HomeFeed(heroes = emptyList(), channels = emptyList(), rows = rows, autoAdvanceSeconds = 0)
        val api = fakeTvApiClient { path ->
            if (path == "/api/tv/channel/c1") RaviloWireJson.encodeToString(HomeFeed.serializer(), feed) else null
        }
        val store = ChannelStore(api)
        rule.setContent {
            ChannelScreen(channel = channel, store = store, displayName = "Olivar", onBack = {}, onNavSelect = {},
                onProfile = {}, onSearch = {}, onItemSelect = {})
        }
        rule.waitUntil(5_000) { store.state.value is HomeState.Loaded }
        rule.waitForIdle()
    }

    private fun focused(text: String) =
        rule.onNode(isFocused() and (hasText(text) or hasAnyDescendant(hasText(text))), useUnmergedTree = true)

    private fun somethingIsFocused() = rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun `a hero-less collection on the TV opens with focus on its first title and Up reaches the bar`() {
        render(listOf(Row(id = "r1", title = "Shelf", items = (1..4).map(::card)), Row(id = "r2", title = "Second shelf", items = (5..8).map(::card))))
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused() and (hasText("Tile1") or hasAnyDescendant(hasText("Tile1"))), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        focused("Tile1").assertExists()
        // The bar is one Up away, and Down from it is the first title again.
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        focused("Tile1").assertDoesNotExist()
        assertTrue(somethingIsFocused(), "the bar took focus")
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        focused("Tile1").assertExists()
    }

    @Test fun `an empty collection keeps focus on the bar`() {
        render(emptyList())
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Nothing in this collection yet."), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        assertTrue(somethingIsFocused(), "the bar holds focus on an empty collection")
    }
}
