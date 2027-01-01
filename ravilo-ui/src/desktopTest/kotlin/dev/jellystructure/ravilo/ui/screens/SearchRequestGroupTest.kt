package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverEntry
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RequestEntry
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.SeerrSearchResults
import dev.jellystructure.shared.tv.TvApiError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8493 (search-also-finds-what-you-can-request.md FR-1 to FR-8) — the Search page's Request group, in the store with both
 * calls stubbed, and the title row and the request row on the page. Stand-in titles only.
 */
@OptIn(ExperimentalTestApi::class)
class SearchRequestGroupTest {
    private fun cards(n: Int) = (1..n).map { i ->
        MediaCard(id = "t$i", title = "Stand-in $i", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)
    }

    private fun entry(i: Int, status: AcquisitionStatus = AcquisitionStatus.NOT_REQUESTED) =
        DiscoverEntry(RequestEntry(tmdbId = i, title = "Requestable $i"), AcquisitionRecord(itemKey = "tmdb:$i", tmdbId = i, status = status))

    private suspend fun <T> poll(read: () -> T, until: (T) -> Boolean): T {
        repeat(200) { if (until(read())) return read(); delay(25) }
        return read()
    }

    private fun mayRequestStore(
        library: suspend (String) -> SearchResults = { q -> SearchResults(q, cards(3)) },
        request: suspend (String) -> SeerrSearchResults,
    ) = SearchStore(library, null, request).also { it.setMayRequest(true) }

    // ── FR-1, FR-2 ────────────────────────────────────────────────────────────────

    @Test fun `one debounce sends both queries`() = runBlocking {
        val library = AtomicInteger(); val request = AtomicInteger()
        val store = mayRequestStore(library = { q -> if (q.isNotBlank()) library.incrementAndGet(); SearchResults(q, cards(2)) },
            request = { q -> request.incrementAndGet(); SeerrSearchResults(q, listOf(entry(1))) })
        store.onQuery("a"); store.onQuery("ab"); store.onQuery("abc")   // typed fast: one debounce
        poll({ store.request.value }) { it is RequestGroup.Loaded }
        assertEquals(1, library.get()); assertEquals(1, request.get())
    }

    @Test fun `the library's groups are drawn while the request call is still pending`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val store = mayRequestStore(request = { q -> gate.await(); SeerrSearchResults(q, listOf(entry(1))) })
        store.onQuery("abc")
        val s = poll({ store.state.value }) { it is SearchState.Loaded && it.query == "abc" }
        assertTrue(s is SearchState.Loaded && s.results.items.size == 3, "the library's answer waits for nobody")
        assertEquals(RequestGroup.Pending, store.request.value)
        gate.complete(Unit)
        assertTrue(poll({ store.request.value }) { it is RequestGroup.Loaded } is RequestGroup.Loaded)
    }

    @Test fun `a viewer who may not request sends no request query`() = runBlocking {
        val request = AtomicInteger()
        val store = SearchStore({ q -> SearchResults(q, cards(14)) }, null, { q -> request.incrementAndGet(); SeerrSearchResults(q) })
        store.setMayRequest(false)
        store.onQuery("abc")
        poll({ store.state.value }) { it is SearchState.Loaded && it.query == "abc" }
        delay(100)
        assertEquals(0, request.get()); assertEquals(RequestGroup.Off, store.request.value)
        assertEquals(14, searchTitlesDrawn(14, 6, mayRequest = false, expanded = false, forQuery = true), "the whole title list, nothing added")
        assertNull(searchTitlesHidden(14, 6, mayRequest = false, expanded = false, forQuery = true))
    }

    // ── FR-3 ──────────────────────────────────────────────────────────────────────

    @Test fun `what the library already holds is left out, everything else stays`() = runBlocking {
        val all = AcquisitionStatus.entries.mapIndexed { i, st -> entry(i + 1, st) }
        val store = mayRequestStore(request = { q -> SeerrSearchResults(q, all) })
        store.onQuery("abc")
        val g = poll({ store.request.value }) { it is RequestGroup.Loaded } as RequestGroup.Loaded
        assertFalse(g.items.any { it.acquisition.status == AcquisitionStatus.AVAILABLE })
        assertEquals(AcquisitionStatus.entries.size - 1, g.items.size)
    }

    @Test fun `the request row is columns minus one tiles and See all follows the last tile`() {
        assertEquals(5, searchRequestTilesDrawn(9, 6)); assertEquals(2, searchRequestTilesDrawn(9, 3)); assertEquals(4, searchRequestTilesDrawn(9, 5))
        assertEquals(2, searchRequestTilesDrawn(2, 6), "fewer results: a shorter row")
        assertEquals(1, searchRequestTilesDrawn(1, 6))
    }

    // ── FR-4 ──────────────────────────────────────────────────────────────────────

    @Test fun `a failed request search is the failure state, and Try again asks only the request call`() = runBlocking {
        val library = AtomicInteger(); val request = AtomicInteger()
        val store = mayRequestStore(library = { q -> if (q.isNotBlank()) library.incrementAndGet(); SearchResults(q, cards(3)) },
            request = { q -> if (request.incrementAndGet() == 1) throw TvApiError.Http(502, "bad gateway") else SeerrSearchResults(q, listOf(entry(1))) })
        store.onQuery("abc")
        poll({ store.request.value }) { it is RequestGroup.Failed }
        val s = poll({ store.state.value }) { it is SearchState.Loaded && it.query == "abc" }   // the two answers arrive independently (FR-2)
        assertTrue(store.request.value is RequestGroup.Failed)
        assertTrue(s is SearchState.Loaded && s.results.items.size == 3, "the library's groups are unaffected")
        store.retryRequest()
        assertTrue(poll({ store.request.value }) { it is RequestGroup.Loaded } is RequestGroup.Loaded)
        assertEquals(2, request.get()); assertEquals(1, library.get(), "the library is not asked again")
    }

    @Test fun `No results shows only when every group is empty, the request group included`() {
        assertTrue(searchEmptyLineShown(loaded = true, queryEmpty = false, titles = 0, genres = 0, people = 0))
        assertFalse(searchEmptyLineShown(true, false, 0, 0, 0, request = 1), "request results are results")
        assertFalse(searchEmptyLineShown(true, false, 0, 0, 0, requestPending = true), "the request answer is still out")
        assertFalse(searchEmptyLineShown(true, false, 0, 0, 0, request = 1, requestPending = false))
    }

    // ── FR-8 ──────────────────────────────────────────────────────────────────────

    @Test fun `the empty field's suggestions are drawn whole for a viewer who may request`() {
        assertEquals(14, searchTitlesDrawn(14, 6, mayRequest = true, expanded = false, forQuery = false))
        assertNull(searchTitlesHidden(14, 6, mayRequest = true, expanded = false, forQuery = false))
        assertEquals(5, searchTitlesDrawn(14, 6, mayRequest = true, expanded = false, forQuery = true))
        assertEquals(9, searchTitlesHidden(14, 6, mayRequest = true, expanded = false, forQuery = true))
    }

    @Test fun `the title row is capped whatever the request call is doing, and the hidden count holds`() {
        // The cap is a function of the titles, the columns and the viewer — never of the request answer.
        assertEquals(5, searchTitlesDrawn(14, 6, mayRequest = true, expanded = false, forQuery = true))
        assertEquals(9, searchTitlesHidden(14, 6, mayRequest = true, expanded = false, forQuery = true))
        assertEquals(14, searchTitlesDrawn(14, 6, mayRequest = true, expanded = true, forQuery = true), "OK on See all titles: the whole grid")
        assertNull(searchTitlesHidden(14, 6, mayRequest = true, expanded = true, forQuery = true))
        assertEquals(6, searchTitlesDrawn(6, 6, mayRequest = true, expanded = false, forQuery = true), "a row's worth: no cell")
        assertNull(searchTitlesHidden(6, 6, mayRequest = true, expanded = false, forQuery = true))
        assertEquals(2, searchTitlesDrawn(14, 3, mayRequest = true, expanded = false, forQuery = true)); assertEquals(12, searchTitlesHidden(14, 3, true, false, forQuery = true))
    }

    @Test fun `a new query caps the title row again`() = runBlocking {
        val store = mayRequestStore(request = { q -> SeerrSearchResults(q) })
        store.onQuery("abc"); store.expandTitles()
        assertTrue(store.titlesExpanded.value)
        store.onQuery("abcd")
        assertFalse(store.titlesExpanded.value)
    }

    @Test fun `the desktop grid's columns are the ones Adaptive 138 dp makes`() {
        assertEquals(5, searchDeskColumns(widthDp = 840f, hPadDp = 28f, spacingDp = 14f))
        assertEquals(1, searchDeskColumns(100f, 28f, 14f))
    }

    // ── FR-6 ──────────────────────────────────────────────────────────────────────

    @Test fun `a query whose only results are request results is remembered`() {
        val none = SearchState.Loaded(SearchResults("abc", emptyList()), "abc")
        assertNull(recordableQuery(none))
        assertEquals("abc", recordableQuery(none, requestResults = 2))
    }

    // ── the page ─────────────────────────────────────────────────────────────────

    private fun androidx.compose.ui.test.ComposeUiTest.drawn(text: String) =
        onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun page(store: SearchStore, may: Boolean, opened: MutableList<String> = mutableListOf(), all: MutableList<String> = mutableListOf()):
        @androidx.compose.runtime.Composable () -> Unit = {
        SearchScreen(store, onBack = {}, onItemSelect = {}, canRequest = may,
            onOpenRequest = { t, id -> opened += "$t:$id" }, onSeeAllRequests = { all += it })
    }

    @Test fun `the page draws one row of titles with See all titles whether the request call is pending, empty or failed`() {
        for (mode in listOf("pending", "empty", "failed")) runComposeUiTest {
            val gate = CompletableDeferred<Unit>()
            val store = mayRequestStore(library = { q -> SearchResults(q, cards(14)) }, request = { q ->
                when (mode) { "pending" -> { gate.await(); SeerrSearchResults(q) }; "empty" -> SeerrSearchResults(q); else -> throw TvApiError.Http(502, "no") }
            })
            setContent(page(store, may = true))
            onNodeWithTag(SearchTags.FIELD).performTextInput("stand")
            waitUntil(timeoutMillis = 10_000) { drawn("See all titles") }
            assertTrue(drawn("Stand-in 5") && !drawn("Stand-in 6"), "[$mode] one row: columns − 1 titles")
            assertTrue(drawn("9"), "[$mode] the count of titles not drawn")
            assertTrue(drawn("14 results"), "[$mode] the count line is unchanged")
            if (mode == "failed") waitUntil(timeoutMillis = 10_000) { drawn("Couldn't check what you can request.") }
            if (mode == "failed") assertFalse(drawn("Available to request"), "the failed state draws no heading")
            if (mode == "empty") { waitUntil(timeoutMillis = 10_000) { store.request.value is RequestGroup.Loaded }; assertFalse(drawn("Available to request")) }
            gate.complete(Unit)
        }
    }

    @Test fun `the page draws the Request group under the titles and a viewer who may not request gets the whole grid`() = runComposeUiTest {
        val store = mayRequestStore(library = { q -> SearchResults(q, cards(14)) },
            request = { q -> SeerrSearchResults(q, (1..9).map { entry(it) } + entry(10, AcquisitionStatus.AVAILABLE)) })
        setContent(page(store, may = true))
        onNodeWithTag(SearchTags.FIELD).performTextInput("stand")
        waitUntil(timeoutMillis = 10_000) { drawn("Available to request") }
        assertTrue(drawn("Requestable 5") && !drawn("Requestable 6"), "columns − 1 tiles")
        assertFalse(drawn("Requestable 10"), "an AVAILABLE result is left out")
    }

    @Test fun `a viewer who may not request sees no Request group and a whole grid`() = runComposeUiTest {
        val asked = AtomicInteger()
        val store = SearchStore({ q -> SearchResults(q, cards(14)) }, null, { q -> asked.incrementAndGet(); SeerrSearchResults(q, listOf(entry(1))) })
        setContent(page(store, may = false))
        onNodeWithTag(SearchTags.FIELD).performTextInput("stand")
        waitUntil(timeoutMillis = 10_000) { drawn("14 results") }
        waitForIdle()
        assertFalse(drawn("See all titles") || drawn("Available to request"))
        assertEquals(0, asked.get())
    }
}
