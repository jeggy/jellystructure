package dev.jellystructure.ravilo.ui.screens

import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.SearchGenreHit
import dev.jellystructure.shared.tv.SearchPersonHit
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-5842 (FR-6, FR-7, FR-10, FR-11) — the recent searches in the client, against a real local server and the real
 * [TvApiClient]: the three calls decode, an answer that is not the list (an old server's `200 text/html`) or a failure reads as
 * an empty list without a word, the query travels in the body and never in a URL, *Clear* only empties on an answer, and a list
 * held for one profile is never shown to another. Every name here is invented.
 */
class RecentSearchesClientTest {
    private class Seen(val method: String, val uri: String, val body: String)

    /** One scripted answer per call: `(status, contentType, body)`. */
    private fun <T> withServer(answer: (method: String) -> Triple<Int, String, String>, block: (TvApiClient, List<Seen>) -> T): T {
        val seen = CopyOnWriteArrayList<Seen>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            seen += Seen(ex.requestMethod, ex.requestURI.toString(), ex.requestBody.readBytes().decodeToString())
            val (status, type, text) = answer(ex.requestMethod)
            val bytes = text.toByteArray()
            ex.responseHeaders.add("Content-Type", type)
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
            ex.close()
        }
        server.start()
        try {
            return block(TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv"), seen)
        } finally { server.stop(0) }
    }

    /** Only the calls to the recent-searches route: the store also asks for its suggestions when it is built. */
    private val List<Seen>.recent get() = filter { it.uri.startsWith("/api/tv/search/recent") }

    private fun json(vararg q: String) = Triple(200, "application/json",
        """{"items":[${q.mapIndexed { i, s -> """{"query":"$s","searched_at":${1000 + i}}""" }.joinToString(",")}]}""")

    private fun store(client: TvApiClient) = SearchStore(client)

    private suspend fun settle(until: () -> Boolean) { repeat(100) { if (until()) return; delay(30) } }

    @Test fun `the list is fetched and decoded newest first`() = withServer({ json("newer one", "older one") }) { client, seen ->
        runBlocking {
            val s = store(client)
            s.openRecents("ann")
            settle { s.recents.value.isNotEmpty() }
            assertEquals(listOf("newer one", "older one"), s.recents.value.map { it.query })
            assertEquals(1000L, s.recents.value.first().searchedAt)
            assertEquals("GET", seen.recent.single().method)
            assertEquals("/api/tv/search/recent", seen.recent.single().uri)
        }
    }

    @Test fun `an answer that is html and not the list reads as an empty list`() =
        withServer({ Triple(200, "text/html", "<!doctype html><html><body>app</body></html>") }) { client, _ ->
            runBlocking {
                val s = store(client)
                s.openRecents("ann")
                delay(300)
                assertEquals(emptyList(), s.recents.value)
            }
        }

    @Test fun `a failed fetch reads as an empty list and throws nothing`() = withServer({ Triple(500, "text/plain", "boom") }) { client, _ ->
        runBlocking {
            val s = store(client)
            s.openRecents("ann")
            delay(300)
            assertEquals(emptyList(), s.recents.value)
        }
    }

    @Test fun `the raw client calls throw on a failure so the store can decide`() = withServer({ Triple(500, "text/plain", "boom") }) { client, _ ->
        runBlocking {
            assertTrue(runCatching { client.recentSearches() }.isFailure)
            assertTrue(runCatching { client.recordRecentSearch("x") }.isFailure)
            assertTrue(runCatching { client.clearRecentSearches() }.isFailure)
        }
    }

    @Test fun `a recorded query goes in the body and never in the url, and the answer is the new list`() = withServer({ m ->
        if (m == "POST") json("harbour lights") else json()
    }) { client, seen ->
        runBlocking {
            val s = store(client)
            s.record("  Harbour Lights  ")
            settle { s.recents.value.isNotEmpty() }
            assertEquals(listOf("harbour lights"), s.recents.value.map { it.query })
            val post = seen.recent.single()
            assertEquals("POST", post.method)
            assertEquals("/api/tv/search/recent", post.uri, "no query string, no path segment")
            assertTrue("Harbour Lights" in post.body, post.body)
            assertTrue(seen.none { it.uri.contains("harbour", ignoreCase = true) }, "no URL holds the query")
        }
    }

    @Test fun `a blank query is not sent and a failed record is dropped silently`() = withServer({ Triple(500, "text/plain", "boom") }) { client, seen ->
        runBlocking {
            val s = store(client)
            s.record("   ")
            s.record("fails")
            delay(300)
            assertEquals(1, seen.recent.size, "the blank one never left the app")
            assertEquals(emptyList(), s.recents.value)
        }
    }

    @Test fun `Clear empties the list only when the server answers`() {
        var ok = true
        withServer({ m -> if (m == "DELETE") (if (ok) json() else Triple(500, "text/plain", "boom")) else json("a one", "b two") }) { client, _ ->
            runBlocking {
                val s = store(client)
                s.openRecents("ann")
                settle { s.recents.value.size == 2 }
                ok = false
                s.clearRecents()
                delay(300)
                assertEquals(2, s.recents.value.size, "the call failed: the group stays and nothing else changes")
                ok = true
                s.clearRecents()
                settle { s.recents.value.isEmpty() }
                assertEquals(emptyList(), s.recents.value)
            }
        }
    }

    @Test fun `a list held for one profile is dropped when the profile changes, before any answer`() {
        var fail = false
        withServer({ if (fail) Triple(500, "text/plain", "boom") else json("ann only") }) { client, _ ->
            runBlocking {
                val s = store(client)
                s.openRecents("ann")
                settle { s.recents.value.isNotEmpty() }
                assertEquals(listOf("ann only"), s.recents.value.map { it.query })
                fail = true
                s.openRecents("bob")
                assertEquals(emptyList(), s.recents.value, "Bob never sees Ann's list, not even for a moment")
                delay(300)
                assertEquals(emptyList(), s.recents.value)
            }
        }
    }

    // ── FR-7: a chosen recent search skips the debounce ──

    @Test fun `a chosen recent search runs at once while a typed one waits 250 ms`() = runBlocking {
        val asked = CopyOnWriteArrayList<Long>()
        val store = SearchStore(search = { q -> if (q.isNotBlank()) asked += System.nanoTime(); SearchResults(q, emptyList()) }, recentApi = null)
        delay(100)   // the suggestions the store loads when it is built
        val t0 = System.nanoTime()
        store.runNow("chosen")
        settle { asked.isNotEmpty() }
        val chosenMs = (asked.first() - t0) / 1_000_000
        assertTrue(chosenMs < 150, "a chosen search ran after $chosenMs ms")
        asked.clear()
        val t1 = System.nanoTime()
        store.onQuery("typed")
        settle { asked.isNotEmpty() }
        val typedMs = (asked.first() - t1) / 1_000_000
        assertTrue(typedMs >= 240, "a typed search waited only $typedMs ms")
    }

    // ── what is recorded ──

    private fun card(id: String) = MediaCard(id = id, kind = MediaKind.MOVIE, title = id, year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    @Test fun `only a query whose results are on the page and found something is recorded`() {
        val withTitles = SearchState.Loaded(SearchResults("harbour", listOf(card("a"))), "harbour")
        assertEquals("harbour", recordableQuery(withTitles))
        assertEquals("harbour", recordableQuery(SearchState.Loaded(SearchResults("harbour", emptyList(), people = listOf(SearchPersonHit("1", "N", null, "acting", 1))), "  harbour ")))
        assertEquals("harbour", recordableQuery(SearchState.Loaded(SearchResults("harbour", emptyList(), genres = listOf(SearchGenreHit(1, "Drama", 2))), "harbour")))
        assertNull(recordableQuery(SearchState.Loaded(SearchResults("harbour", emptyList()), "harbour")), "found nothing")
        assertNull(recordableQuery(SearchState.Loaded(SearchResults("", listOf(card("a"))), "")), "the suggestions of the empty field")
        assertNull(recordableQuery(SearchState.Loading))
        assertNull(recordableQuery(SearchState.Error("x")))
    }
}
