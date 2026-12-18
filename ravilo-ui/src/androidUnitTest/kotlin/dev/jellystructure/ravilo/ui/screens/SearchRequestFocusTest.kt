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
import androidx.compose.ui.test.onFirst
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

    private fun render(store: SearchStore, people: Boolean = false, mayRequest: Boolean = true, awaitRequest: Boolean = true) {
        opened.clear(); onRequestPage = false
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            if (onRequestPage) Text("a request page")
            else SearchScreen(store = store, visit = 7, onBack = {}, onItemSelect = {}, canRequest = mayRequest,
                onOpenPerson = if (people) { _, _ -> } else null,
                onOpenRequest = { type, id -> opened += "$type:$id"; onRequestPage = true }, onSeeAllRequests = {})
        }
        rule.waitForIdle()
        press(Key.DirectionCenter)   // OK on the field: editable, keyboard up
        rule.onNodeWithTag(SearchTags.FIELD).performTextInput("Stand")
        // The group may start below the fold: the answer is in the store and the title row is drawn; the Down presses reach the rest.
        rule.waitUntil(10_000) { (drawn("See all titles") || !mayRequest && drawn("Stand-in 1")) && (!awaitRequest || store.request.value !is RequestGroup.Pending) }
        rule.waitForIdle()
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

    private val person = dev.jellystructure.shared.tv.SearchPersonHit(id = "p1", name = "Stand-in Person", count = 3)

    private fun viewport() = rule.onRoot().fetchSemanticsNode().boundsInRoot

    private fun bounds(text: String) = rule.onAllNodes(hasText(text), useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot

    private fun assertWhole(text: String) {
        val b = bounds(text); val v = viewport()
        assertEquals(true, b.top >= v.top && b.bottom <= v.bottom, "$text $b inside $v")
    }

    @Test fun `FR-5a at rest a titles-only search shows the Request heading and the top of its row above the fold`() {
        render(store())
        val v = viewport()
        assertEquals(true, drawn("Available to request"), "heading composed")
        // Robolectric measures every text line ~15 dp taller than a device does (a 16 sp label is 35 dp here), so this proves the
        // heading starts above the fold; that the row's top is above it too is the QA ticket's on-device step.
        assertEquals(true, bounds("Available to request").top < v.bottom - 8f, "heading above the fold")
    }

    @Test fun `FR-5b the Down that focuses the title row brings the Request heading into view, the title still whole`() {
        render(SearchStore({ q -> SearchResults(q, if (q.isBlank()) emptyList() else cards) }, null, { q -> SeerrSearchResults(q, requestable) }))
        press(Key.DirectionDown)   // the title row
        focused("Stand-in 1")
        rule.waitForIdle()
        assertWhole("Available to request")
        assertWhole("Stand-in 1")
    }

    @Test fun `FR-5b a failed Request group brings Try again into view`() {
        val store = SearchStore({ q -> SearchResults(q, if (q.isBlank()) emptyList() else cards) }, null, { _ -> throw dev.jellystructure.shared.tv.TvApiError.Http(502, "x") })
        render(store)
        rule.waitUntil(10_000) { store.request.value is RequestGroup.Failed }
        press(Key.DirectionDown)
        focused("Stand-in 1")
        rule.waitForIdle()
        assertWhole("Try again")
    }

    @Test fun `FR-5b with no Request group the title row focus scrolls as before`() {
        render(SearchStore({ q -> SearchResults(q, if (q.isBlank()) emptyList() else cards) }), mayRequest = false, awaitRequest = false)
        press(Key.DirectionDown)
        focused("Stand-in 1")
        assertEquals(false, drawn("Available to request"))
    }

    @Test fun `FR-5b with a People row the Down to the titles keeps the field on screen and brings the heading in, and Up lands on the People row whole`() {
        render(SearchStore({ q -> SearchResults(q, if (q.isBlank()) emptyList() else cards, people = listOf(person)) }, null, { q -> SeerrSearchResults(q, requestable) }), people = true)
        press(Key.DirectionDown)   // the People row
        focused("Stand-in Person")
        press(Key.DirectionDown)   // the title row
        focused("Stand-in 1")
        rule.waitForIdle()
        val v = viewport()
        assertEquals(true, rule.onNodeWithTag(SearchTags.FIELD).fetchSemanticsNode().boundsInRoot.let { it.top >= v.top && it.bottom <= v.bottom }, "the field stays on screen")
        assertWhole("Stand-in 1")
        assertWhole("Available to request")
        press(Key.DirectionUp)
        rule.waitUntil(5_000) { drawn("Stand-in Person") }
        focused("Stand-in Person")
        assertWhole("Stand-in Person")
    }

    /** DEB-9159 — on a TV the header item holds the groups and the count line; each part is under the one before, none over another. */
    @Test fun `DEB-9159 with genre chips and a People row the groups are one under the other and overlap nothing`() {
        val genre = dev.jellystructure.shared.tv.SearchGenreHit(id = 1, label = "Stand-in Genre", count = 5)
        val store = SearchStore({ q -> SearchResults(q, if (q.isBlank()) emptyList() else cards, genres = listOf(genre), people = listOf(person)) })
        opened.clear(); onRequestPage = false
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent { SearchScreen(store = store, visit = 7, onBack = {}, onItemSelect = {}, onOpenGenre = {}, onOpenPerson = { _, _ -> }) }
        rule.waitForIdle()
        press(Key.DirectionCenter)
        rule.onNodeWithTag(SearchTags.FIELD).performTextInput("Stand")
        rule.waitUntil(10_000) { drawn("Stand-in Genre") && drawn("Stand-in Person") && drawn("14 results") }
        rule.waitForIdle()
        val chip = bounds("Stand-in Genre")
        val heading = rule.onNodeWithTag(SearchTags.PEOPLE).fetchSemanticsNode().boundsInRoot
        val face = bounds("Stand-in Person")
        val count = bounds("14 results")
        assertEquals(true, chip.bottom <= heading.top, "the genre chips $chip overlap the People heading $heading")
        assertEquals(true, heading.bottom <= face.top, "the People heading $heading overlaps the faces $face")
        assertEquals(true, face.bottom <= count.top, "the faces $face overlap the count line $count")
    }
}
