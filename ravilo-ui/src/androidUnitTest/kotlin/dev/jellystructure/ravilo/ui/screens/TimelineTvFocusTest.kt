package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.Channel
import dev.jellystructure.shared.tv.ChannelLayout
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TimelineFeed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * DEB-11098 (DEB-11072 FR-7) — the Timeline page on a TV: bands are rows; focus opens on the first tile, Up reaches the header's
 * controls and Up again the bar, Down never skips a band, Back from a title returns to the tile that opened it, and OK on a control
 * opens its list with focus on the first row. TV layout, D-pad focus. Stand-in videos only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television")
@OptIn(ExperimentalTestApi::class)
class TimelineTvFocusTest {
    @get:Rule val rule = createComposeRule()

    private val channel = Channel(id = "tl1", name = "Stand-in Videos", logoUrl = null, brandColor = null, layout = ChannelLayout.TIMELINE)

    private fun card(title: String, recorded: String?) = MediaCard(id = title, kind = MediaKind.MOVIE, title = title, year = recorded?.take(4)?.toIntOrNull(),
        genre = null, rating = null, posterUrl = null, backdropUrl = null, recorded = recorded, runtimeSeconds = 600)

    // Five-year bands, newest first: 2020–2024 (School play), 2015–2019 (Beach day, Birthday party), 1995–1999 (Old tape).
    private val videos = listOf(card("Beach day", "2019-07-14"), card("Birthday party", "2016"), card("School play", "2023-06-02"), card("Old tape", "1998"))

    private var opened: String? = null

    private fun render() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        TimelinePrefs.set(channel.id, null)
        val feed = HomeFeed(heroes = emptyList(), channels = emptyList(), rows = emptyList(), autoAdvanceSeconds = 0, timeline = TimelineFeed(items = videos))
        val api = fakeTvApiClient { path -> if (path == "/api/tv/channel/tl1") RaviloWireJson.encodeToString(HomeFeed.serializer(), feed) else null }
        val store = ChannelStore(api)
        rule.setContent {
            ChannelScreen(channel = channel, store = store, displayName = "Olivar", onBack = {}, onNavSelect = {}, onProfile = {}, onSearch = {},
                onItemSelect = { opened = it.id })
        }
        rule.waitUntil(5_000) { store.state.value is HomeState.Loaded }
        rule.waitForIdle()
    }

    private fun focused(text: String) = rule.onAllNodes(isFocused() and (hasText(text) or hasAnyDescendant(hasText(text))), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun focusedTag(tag: String) = rule.onAllNodes(isFocused() and hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun press(k: Key) { rule.onRoot().performKeyInput { pressKey(k) }; rule.waitForIdle() }

    @Test fun `the page opens on the first tile, Up reaches the header then the bar, and Down returns`() {
        render()
        rule.waitUntil(5_000) { focused("School play") }
        press(Key.DirectionUp)
        assertTrue(focusedTag(TIMELINE_ORDER_TAG) || focusedTag(TIMELINE_GROUP_TAG), "Up from the first row reaches a header control")
        press(Key.DirectionUp)
        assertTrue(!focusedTag(TIMELINE_ORDER_TAG) && !focusedTag(TIMELINE_GROUP_TAG), "Up again leaves the header for the bar")
        press(Key.DirectionDown)
        assertTrue(focusedTag(TIMELINE_ORDER_TAG), "Down from the bar is the header's first control")
        press(Key.DirectionDown)
        assertTrue(focused("School play"), "Down from the header is the first tile")
    }

    @Test fun `Down never skips a band`() {
        render()
        rule.waitUntil(5_000) { focused("School play") }
        press(Key.DirectionDown)
        assertTrue(focused("Beach day"), "the second band's first tile, not the third")
        press(Key.DirectionDown)
        assertTrue(focused("Old tape"), "then the third band")
    }

    @Test fun `OK on Group opens its list on the first row and picking a value returns focus to the control`() {
        render()
        rule.waitUntil(5_000) { focused("School play") }
        press(Key.DirectionUp)
        press(Key.DirectionRight)   // Order → Group
        assertTrue(focusedTag(TIMELINE_GROUP_TAG))
        press(Key.Enter)
        rule.waitUntil(3_000) { focused("Year") }
        press(Key.Enter)            // Year
        rule.waitUntil(3_000) { focusedTag(TIMELINE_GROUP_TAG) }
        assertTrue(rule.onAllNodes(hasText("2023 · 1 video"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the page re-banded by year at once")
    }

    @Test fun `OK on a tile opens that title`() {
        render()
        rule.waitUntil(5_000) { focused("School play") }
        press(Key.DirectionDown)
        assertTrue(focused("Beach day"))
        press(Key.Enter)
        assertTrue(opened == "Beach day")
    }
}
