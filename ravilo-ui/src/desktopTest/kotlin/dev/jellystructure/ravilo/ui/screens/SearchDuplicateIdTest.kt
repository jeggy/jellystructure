package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.SearchPersonHit
import dev.jellystructure.shared.tv.SearchResults
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-7178 — an answer that lists a title twice reaches the grid once: Compose throws on a repeated cell key. */
class SearchDuplicateIdTest {
    private fun card(id: String) = MediaCard(id = id, title = "t$id", year = null, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private suspend fun SearchStore.settle(until: (SearchState) -> Boolean) {
        repeat(100) { if (until(state.value)) return; delay(50) }
    }

    @Test fun `a title the answer lists twice is kept once`() = runBlocking {
        val store = SearchStore { q ->
            if (q.isBlank()) SearchResults("", emptyList())
            else SearchResults(q, listOf(card("a"), card("b"), card("a")), people = listOf(SearchPersonHit("p", "n"), SearchPersonHit("p", "n")))
        }
        store.onQuery("abc")
        store.settle { it is SearchState.Loaded && it.query == "abc" }
        val r = (store.state.value as SearchState.Loaded).results
        assertEquals(listOf("a", "b"), r.items.map { it.id })
        assertEquals(2, r.total)
        assertEquals(listOf("p"), r.people.map { it.id })
    }

    @Test fun `an answer with no repeat is returned as it is`() {
        val r = SearchResults("q", listOf(card("a"), card("b")), total = 40)
        assertTrue(r.withUniqueIds() === r)
    }
}
