package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.music.Load
import dev.jellystructure.ravilo.ui.music.MusicBrowseStore
import dev.jellystructure.shared.tv.MusicSearch
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.SeerrSearchResults
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-5835 FR-4a — a page draws only the answer for what the field says now; a replaced query writes nothing. */
class SearchStaleAnswerTest {
    private suspend fun until(cond: () -> Boolean) { repeat(100) { if (cond()) return; delay(50) } }

    @Test fun `typing over a query in flight never draws an error`() = runBlocking {
        val held = CompletableDeferred<SearchResults>()
        val store = SearchStore { q -> when (q) { "abc" -> held.await(); else -> SearchResults(q, emptyList()) } }
        store.onQuery("ab"); until { (store.state.value as? SearchState.Loaded)?.query == "ab" }
        store.onQuery("abc"); until { store.state.value is SearchState.Loading }
        store.onQuery("abcd")                                  // cancels the suspended "abc"
        repeat(8) { assertTrue(store.state.value !is SearchState.Error); delay(50) }
        assertEquals("abcd", (store.state.value as SearchState.Loaded).query)
        held.complete(SearchResults("abc", emptyList())); Unit
    }

    @Test fun `a late suggestions answer does not replace a typed word`() = runBlocking {
        val sugg = CompletableDeferred<SearchResults>()
        var first = true
        val store = SearchStore { q -> if (q.isEmpty()) { if (first) { first = false; SearchResults("", emptyList()) } else sugg.await() } else SearchResults(q, emptyList()) }
        until { (store.state.value as? SearchState.Loaded)?.query == "" }
        store.onQuery(""); delay(50)
        store.onQuery("word"); until { (store.state.value as? SearchState.Loaded)?.query == "word" }
        sugg.complete(SearchResults("", emptyList())); delay(200)
        assertEquals("word", (store.state.value as SearchState.Loaded).query)
    }

    @Test fun `init suggestions released after runNow do not replace it`() = runBlocking {
        val init = CompletableDeferred<SearchResults>()
        val store = SearchStore { q -> if (q.isEmpty()) init.await() else SearchResults(q, emptyList()) }
        store.runNow("x"); until { (store.state.value as? SearchState.Loaded)?.query == "x" }
        init.complete(SearchResults("", emptyList())); delay(200)
        assertEquals("x", (store.state.value as SearchState.Loaded).query)
    }

    @Test fun `request search replaced by a blank field stays loaded`() = runBlocking {
        val held = CompletableDeferred<SeerrSearchResults>()
        val store = SeerrSearchStore { held.await() }
        store.runNow("x"); until { store.state.value is SeerrSearchState.Loading }
        store.onQuery("")
        delay(200)
        assertTrue(store.state.value is SeerrSearchState.Loaded)
        held.complete(SeerrSearchResults("x")); delay(200)
        assertEquals(SeerrSearchResults(""), (store.state.value as SeerrSearchState.Loaded).results)
    }

    @Test fun `music search typed over never fails`() = runBlocking {
        val held = CompletableDeferred<MusicSearch>()
        val store = MusicBrowseStore(TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv"))
        store.searchMusic = { q -> if (q == "abc") held.await() else MusicSearch() }
        store.onQuery("abc"); delay(400)
        store.onQuery("abcd"); delay(100)
        assertTrue(store.results.value !is Load.Failed)
        assertNull(store.searchFailure)
    }
}
