package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.LastShown
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.TvApiError
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-5835 (a-failure-says-what-happened-and-offers-a-way-out.md FR-4) — a failed search keeps its cause; a loading one keeps the previous results. */
class SearchStoreFailureTest {
    private suspend fun SearchStore.settle(until: (SearchState) -> Boolean) {
        repeat(100) { if (until(state.value)) return; delay(50) }
    }

    @Test fun `an error carries the kind of the failure`() = runBlocking {
        val store = SearchStore { q -> if (q.isBlank()) SearchResults("", emptyList()) else throw TvApiError.Http(401, "no") }
        store.onQuery("abc")
        store.settle { it is SearchState.Error }
        val s = store.state.value
        assertTrue(s is SearchState.Error)
        assertEquals(LoadErrorKind.REAUTH, s.kind)
    }

    @Test fun `retry asks the same query again`() = runBlocking {
        var calls = 0
        val store = SearchStore { q -> if (q == "abc" && calls++ == 0) throw TvApiError.Http(503, "x") else SearchResults(q, emptyList()) }
        store.onQuery("abc")
        store.settle { it is SearchState.Error }
        store.retry()
        store.settle { it is SearchState.Loaded && it.query == "abc" }
        assertEquals("abc", (store.state.value as SearchState.Loaded).query)
    }

    @Test fun `loading keeps the previous items and an error clears them`() {
        val shown = LastShown<String>()
        shown.resolve(false, listOf("a", "b"), "q")
        assertEquals(listOf("a", "b"), shown.resolve(true, null, null))
        assertEquals(emptyList(), shown.resolve(false, null, null))
    }
}
