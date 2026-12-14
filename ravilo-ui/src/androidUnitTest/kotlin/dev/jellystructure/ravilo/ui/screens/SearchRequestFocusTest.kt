package dev.jellystructure.ravilo.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.DiscoverEntry
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RequestEntry
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.SeerrSearchResults
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * DEB-8493 (search-also-finds-what-you-can-request.md FR-5, FR-8) — Search on a TV, key by key, for a viewer who may request:
 * 14 titles draw one row, the Request group is two Downs from the field, OK on *See all titles* focuses the first title that was
 * not drawn, and Back from a request page lands on the tile that opened it. Stand-in data only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television")
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SearchRequestFocusTest {
    @get:Rule val rule = createComposeRule()

    private val cards = (1..14).map { i ->
        MediaCard(id = "t$i", kind = MediaKind.MOVIE, title = "Stand-in $i", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)
    }
    private val requestable = (1..4).map { i ->
        DiscoverEntry(RequestEntry(tmdbId = i, title = "Requestable $i"), AcquisitionRecord(itemKey = "tmdb:$i", tmdbId = i))
    }

    private fun store() = SearchStore({ q -> SearchResults(q, if (q.isBlank()) emptyList() else cards) }, null, { q -> SeerrSearchResults(q, requestable) })

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun focused(text: String) = rule.onNode(isFocused() and hasAnyDescendant(hasText(text)), useUnmergedTree = true).assertExists()

    private fun drawn(text: String) = rule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private val opened = mutableListOf<String>()
    private var onRequestPage by mutableStateOf(false)

    private fun render(store: SearchStore) {
        opened.clear(); onRequestPage = false
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            if (onRequestPage) Text("a request page")
            else SearchScreen(store = store, visit = 7, onBack = {}, onItemSelect = {}, canRequest = true,
                onOpenRequest = { type, id -> opened += "$type:$id"; onRequestPage = true }, onSeeAllRequests = {})
        }
        rule.waitForIdle()
        press(Key.DirectionCenter)   // OK on the field: editable, keyboard up
        rule.onNodeWithTag(SearchTags.FIELD).performTextInput("Stand")
        // The group may start below the fold: the answer is in the store and the title row is drawn; the Down presses reach the rest.
        rule.waitUntil(10_000) { drawn("See all titles") && store.request.value is RequestGroup.Loaded }
        rule.waitForIdle()
        val seeAll = rule.onNode(hasText("See all titles"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        println("DEB8493 root=${rule.onRoot().fetchSemanticsNode().boundsInRoot} seeAllTitles=$seeAll heading drawn=${drawn("Available to request")}")
    }

    @Test fun `with 14 titles the Request group is two Downs from the field`() {
        render(store())
        assertEquals(true, drawn("See all titles") && !drawn("Stand-in 6"), "one row of titles")
        press(Key.DirectionDown)
        focused("Stand-in 1")
        press(Key.DirectionDown)
        focused("Requestable 1")
    }

    @Test fun `OK on See all titles draws the whole grid and focuses the first title that was not drawn`() {
        render(store())
        press(Key.DirectionDown)
        repeat(5) { press(Key.DirectionRight) }
        focused("See all titles")
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { drawn("Stand-in 6") && !drawn("See all titles") }
        focused("Stand-in 6")
    }

    @Test fun `Back from a request page lands on the tile that opened it`() {
        val store = store()
        render(store)
        press(Key.DirectionDown); press(Key.DirectionDown)
        press(Key.DirectionRight)
        focused("Requestable 2")
        press(Key.DirectionCenter)
        assertEquals(listOf("movie:2"), opened)
        rule.waitUntil(5_000) { drawn("a request page") }
        rule.runOnIdle { onRequestPage = false }   // Back pops to Search, composed again from the store's last answer
        rule.waitUntil(5_000) { drawn("Requestable 2") }
        rule.waitForIdle()
        focused("Requestable 2")
    }
}
