package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CompletableDeferred
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-6783 (DEB-5837 FR-2, one-look-for-waiting-and-for-nothing-here.md, amended 2026-12-01) — the count line is blank while ANY
 * query loads, a later one over kept results as well as the first: the kept tiles stay drawn, but a count that belongs to the
 * previous query is never shown under the new one. Library search and *Search to request*.
 */
@OptIn(ExperimentalTestApi::class)
class SearchCountWhileLoadingTest {
    private fun cards(n: Int) = (1..n).map { i ->
        MediaCard(id = "t$i", title = "Stand-in $i", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)
    }

    private fun androidx.compose.ui.test.ComposeUiTest.drawn(text: String) =
        onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun `library search draws no count while a later query loads over kept results, then the new count`() = runComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        val store = SearchStore { q ->
            when (q) { "one2" -> { gate.await(); SearchResults(q, cards(2)) }; "one" -> SearchResults(q, cards(3)); else -> SearchResults(q, emptyList()) }
        }
        setContent { SearchScreen(store, onBack = {}, onItemSelect = {}) }
        onNodeWithTag(SearchTags.FIELD).performTextInput("one")
        waitUntil(timeoutMillis = 10_000) { drawn("3 results") }
        onNodeWithTag(SearchTags.FIELD).performTextInput("2")   // appended, so the field is never emptied between the two queries
        waitUntil(timeoutMillis = 10_000) { store.state.value is SearchState.Loading }
        waitForIdle()
        assertTrue(!drawn("3 results") && !drawn("2 results"), "a count is drawn while the second query loads")
        assertTrue(drawn("Stand-in 1"), "the kept results are no longer drawn")
        gate.complete(Unit)
        waitUntil(timeoutMillis = 10_000) { drawn("2 results") }
    }

    @Test fun `Search to request draws no count while a later query loads over kept results, then the new count`() = runComposeUiTest {
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/api/tv/search/seerr") { ex ->
            val q = ex.requestURI.query.orEmpty()
            val n = if (q.contains("q=one2")) { release.await(); 2 } else 3
            val entries = (1..n).joinToString(",") { i ->
                """{"entry":{"tmdbId":$i,"title":"Stand-in $i"},"acquisition":{"itemKey":"tmdb:$i","tmdbId":$i}}"""
            }
            val bytes = """{"query":"x","items":[$entries]}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
            val store = SeerrSearchStore(client)
            setContent { SeerrSearchScreen(store, onBack = {}, onEntrySelect = { _, _ -> }) }
            onNodeWithTag(SearchTags.FIELD).performTextInput("one")
            waitUntil(timeoutMillis = 10_000) { drawn("3 results") }
            onNodeWithTag(SearchTags.FIELD).performTextInput("2")   // appended, so the field is never emptied between the two queries
            waitUntil(timeoutMillis = 10_000) { store.state.value is SeerrSearchState.Loading }
            waitForIdle()
            assertTrue(!drawn("3 results") && !drawn("2 results"), "a count is drawn while the second query loads")
            assertTrue(drawn("Stand-in 1"), "the kept results are no longer drawn")
            release.countDown()
            waitUntil(timeoutMillis = 10_000) { drawn("2 results") }
        } finally { release.countDown(); server.stop(0) }
    }
}
