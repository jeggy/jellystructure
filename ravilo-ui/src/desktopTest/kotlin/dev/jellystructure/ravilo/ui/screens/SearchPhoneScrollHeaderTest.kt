package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.RecentSearch
import dev.jellystructure.shared.tv.RecentSearches
import dev.jellystructure.shared.tv.SearchPersonHit
import dev.jellystructure.shared.tv.SearchResults
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-8840 (search-on-a-phone-gives-the-results-the-screen.md, FR-1–FR-4) — on a phone the title row, the groups and the count
 * line scroll away with the results; the field goes with them and comes back alone, pinned under the app bar, on any scroll up;
 * it stays while it holds focus; scrolled to the top, the page is whole in today's order.
 */
@OptIn(ExperimentalTestApi::class)
class SearchPhoneScrollHeaderTest {
    private fun cards(n: Int) = (1..n).map { i ->
        MediaCard(id = "t$i", title = "Stand-in $i", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)
    }
    private val people = listOf(SearchPersonHit("p1", "Face One", count = 3), SearchPersonHit("p2", "Face Two", count = 2))
    /** The query is put to the store, not typed: a typed field holds focus, and a focused field never hides (FR-3). */
    private fun seeded(): SearchStore {
        // A new store loads the suggestions (a blank search) on its own, on another thread, and writes the answer to the state when
        // it lands. Asked "ab" before that, the store can take the blank answer over the real one, and the page never shows it
        // (DEB-9212): so the first thing the test waits for is that blank answer, written.
        val blankAnswered = AtomicBoolean(false)
        val store = SearchStore { q ->
            if (q.isBlank()) SearchResults(q, emptyList()).also { blankAnswered.set(true) } else SearchResults(q, cards(60), people = people)
        }
        val until = System.currentTimeMillis() + 10_000
        while (!blankAnswered.get() && System.currentTimeMillis() < until) Thread.sleep(20)
        Thread.sleep(200)   // the answer is written to the state a moment after the search returns
        store.runNow("ab")
        while ((store.state.value as? SearchState.Loaded)?.query != "ab" && System.currentTimeMillis() < until + 10_000) Thread.sleep(20)
        check((store.state.value as? SearchState.Loaded)?.query == "ab") { "the store never loaded the seeded query: ${store.state.value}" }
        return store
    }

    private fun ComposeUiTest.open(reduced: Boolean = true) {
        val store = seeded()
        setContent {
            CompositionLocalProvider(LocalHandset provides true, LocalReducedMotion provides reduced) {
                SearchScreen(store, onBack = {}, onItemSelect = {}, onOpenPerson = { _, _ -> })
            }
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("60 results", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun ComposeUiTest.appBarBottom() = RaviloDimens.appBarHeight.value * density.density
    /** The middle of the field's 60 dp box (the text field sits centred in it), in px from the top of the window. */
    private fun ComposeUiTest.fieldMid() = onNodeWithTag(SearchTags.FIELD).fetchSemanticsNode().let { it.positionInRoot.y + it.size.height / 2f }
    /** At least half of the box is below the app bar. */
    private fun ComposeUiTest.fieldShown() = fieldMid() > appBarBottom() + 1f
    private fun ComposeUiTest.swipeGridUp(n: Int = 1) = repeat(n) {
        onNodeWithTag(SearchTags.GRID).performTouchInput { swipeUp(startY = height * 0.9f, endY = height * 0.1f, durationMillis = 120) }
        waitForIdle()
    }
    private fun ComposeUiTest.swipeGridDown(fraction: Float = 0.8f) {
        onNodeWithTag(SearchTags.GRID).performTouchInput { swipeDown(startY = height * 0.1f, endY = height * (0.1f + fraction), durationMillis = 120) }
        waitForIdle()
    }

    @Test fun `at the top the page is whole, the field under the title row`() = runComposeUiTest {
        open()
        onNodeWithTag(SearchTags.PEOPLE).assertIsDisplayed()
        assertTrue(fieldShown(), "the field is not where it sits at the top")
    }

    @Test fun `scrolling down takes the people row and the field off the screen`() = runComposeUiTest {
        open()
        swipeGridUp(3)
        onNodeWithTag(SearchTags.PEOPLE).assertDoesNotExist()
        assertTrue(!fieldShown(), "the field stayed pinned going down")
    }

    @Test fun `a small scroll up brings the field back and not the people row`() = runComposeUiTest {
        open()
        swipeGridUp(3)
        swipeGridDown(fraction = 0.25f)
        onNodeWithTag(SearchTags.PEOPLE).assertDoesNotExist()
        assertTrue(fieldShown(), "a scroll up did not bring the field back")
        assertEquals(appBarBottom() + 30f * density.density, fieldMid(), 1f, "the field is not pinned directly under the app bar")
    }

    @Test fun `the field goes again on the next scroll down`() = runComposeUiTest {
        open()
        swipeGridUp(3)
        swipeGridDown(fraction = 0.25f)
        swipeGridUp(1)
        assertTrue(!fieldShown(), "the field stayed after scrolling down again")
    }

    @Test fun `scrolled back to the top the people row and the field are both there`() = runComposeUiTest {
        open()
        swipeGridUp(3)
        repeat(6) { swipeGridDown() }
        onNodeWithTag(SearchTags.PEOPLE).assertIsDisplayed()
        assertTrue(fieldShown(), "the field is missing at the top")
    }

    @Test fun `the field stays while it holds focus`() = runComposeUiTest {
        open()
        onNodeWithTag(SearchTags.FIELD).performClick()
        waitForIdle()
        swipeGridUp(3)
        assertTrue(fieldShown(), "the field hid while the viewer was typing")
    }

    // ── DEB-9159 (FR-1, FR-2) — geometry: the header's parts one under the other, the field covering nothing ──

    private fun ComposeUiTest.top(text: String) =
        onAllNodes(hasText(text), useUnmergedTree = true).onFirst().fetchSemanticsNode().positionInRoot.y
    private fun ComposeUiTest.topOfTag(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y
    private fun ComposeUiTest.fieldBottom() = onNodeWithTag(SearchTags.FIELD).fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }

    private fun assertIncreasing(vararg tops: Pair<String, Float>) {
        tops.toList().zipWithNext().forEach { (a, b) ->
            assertTrue(a.second < b.second, "${a.first} (${a.second}) is not above ${b.first} (${b.second})")
        }
    }

    @Test fun `at rest with people the header's parts are one under the other and the field covers no tile`() = runComposeUiTest {
        open()
        val first = top("Stand-in 1")
        assertIncreasing(
            "title" to top("Search"), "field" to topOfTag(SearchTags.FIELD), "People" to topOfTag(SearchTags.PEOPLE),
            "count line" to top("60 results"), "first tile" to first,
        )
        assertTrue(fieldBottom() <= first, "the field (bottom ${fieldBottom()}) covers the first tile (top $first)")
    }

    @Test fun `on the empty field the title, field, Recent searches, the label and the first tile are one under the other`() = runComposeUiTest {
        val api = object : RecentSearchesApi {
            private fun now() = RecentSearches(listOf(RecentSearch("stand-in query", 1000L)))
            override suspend fun list() = now()
            override suspend fun record(query: String) = now()
            override suspend fun clear() = RecentSearches(emptyList())
        }
        val store = SearchStore({ q -> SearchResults(q, cards(20)) }, api, null)
        setContent {
            CompositionLocalProvider(LocalHandset provides true, LocalReducedMotion provides true) {
                SearchScreen(store, onBack = {}, onItemSelect = {}, onOpenPerson = { _, _ -> }, profileKey = "ann")
            }
        }
        waitUntil(timeoutMillis = 10_000) {
            onAllNodes(hasText("stand-in query"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
                onAllNodes(hasText("Stand-in 1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        waitForIdle()
        val first = top("Stand-in 1")
        assertIncreasing(
            "title" to top("Search"), "field" to topOfTag(SearchTags.FIELD), "Recent searches" to topOfTag(SearchTags.RECENT),
            "Suggestions label" to top("Suggestions"), "first tile" to first,
        )
        assertTrue(fieldBottom() <= first, "the field (bottom ${fieldBottom()}) covers the first tile (top $first)")
    }
}
