package dev.jellystructure.ravilo.ui.screens

import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.seams.ArtworkRetrySignal
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.SeededBrowseResponse
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-6552 (DEB-4390, FR-7) — a film-side page whose own load failed is tried again, quietly, while it is in the stack:
 * the channel page, the seeded grid and the film and series pages. Error -> Loaded with no Loading between, an attempt at
 * once on a nudge, a verdict (401) never retried, and nothing retried once the page left the stack. Invented titles only.
 */
class FailedPageRetryTest {
    private val up = java.util.concurrent.atomic.AtomicReference(500)   // the status every page route answers with; 200 = the page
    private val calls = AtomicInteger()
    private val card = MediaCard(id = "t1", kind = MediaKind.MOVIE, title = "Invented Film", year = 2001, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).also { srv ->
        srv.createContext("/") { ex ->
            val path = ex.requestURI.path
            val page = path.startsWith("/api/tv/channel/") || path.startsWith("/api/tv/movie/") ||
                path.startsWith("/api/tv/series/") || path == "/api/tv/browse/seeded"
            val status = if (page) up.get() else 404
            val body = if (status != 200) "" else when {
                path.startsWith("/api/tv/channel/") -> RaviloWireJson.encodeToString(HomeFeed.serializer(), HomeFeed(heroes = emptyList(), channels = emptyList(), rows = emptyList(), autoAdvanceSeconds = 0))
                path.startsWith("/api/tv/movie/") -> RaviloWireJson.encodeToString(MovieDetail.serializer(), MovieDetail(card, "Invented", 90, emptyList(), emptyList()))
                path.startsWith("/api/tv/series/") -> RaviloWireJson.encodeToString(SeriesDetail.serializer(), SeriesDetail(card, "Invented", emptyList(), emptyList(), emptyList()))
                else -> RaviloWireJson.encodeToString(SeededBrowseResponse.serializer(), SeededBrowseResponse(items = emptyList(), total = 0))
            }
            if (page) calls.incrementAndGet()
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, if (status == 200) bytes.size.toLong() else -1)
            if (status == 200) ex.responseBody.use { it.write(bytes) } else ex.close()
        }
        srv.start()
    }
    private val api = TvApiClient(
        HttpClient(OkHttp) { install(HttpTimeout) { requestTimeoutMillis = 2_000; socketTimeoutMillis = 2_000; connectTimeoutMillis = 2_000 } },
        "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv",
    )

    @AfterTest fun stop() = server.stop(0)

    /** One page store seen through the four things the rules need. */
    private class Page<S : Any>(val state: StateFlow<S>, val load: () -> Unit, val inStack: (Boolean) -> Unit, val isError: (S) -> Boolean, val isLoaded: (S) -> Boolean, val isLoading: (S) -> Boolean)

    private fun pages(): Map<String, () -> Page<*>> = mapOf(
        "channel" to { ChannelStore(api).let { s -> Page(s.state, { s.load("c1") }, s::setInStack, { it is HomeState.Error }, { it is HomeState.Loaded }, { it is HomeState.Loading }) } },
        "seeded grid" to { SeededBrowseStore(api, null, "MOVIE").let { s -> Page(s.state, s::load, s::setInStack, { it is SeededBrowseState.Error }, { it is SeededBrowseState.Loaded }, { it is SeededBrowseState.Loading }) } },
        "film" to { MovieDetailStore(api).let { s -> Page(s.state, { s.load("t1") }, s::setInStack, { it is MovieDetailState.Error }, { it is MovieDetailState.Loaded }, { it is MovieDetailState.Loading }) } },
        "series" to { SeriesDetailStore(api).let { s -> Page(s.state, { s.load("t1") }, s::setInStack, { it is SeriesDetailState.Error }, { it is SeriesDetailState.Loaded }, { it is SeriesDetailState.Loading }) } },
    )

    @Suppress("UNCHECKED_CAST")
    private fun <S : Any> every(body: suspend (Page<S>) -> Unit) = pages().forEach { (name, make) ->
        try { runBlocking { calls.set(0); up.set(500); val p = make() as Page<S>; try { body(p) } finally { p.inStack(false) } } } catch (e: Throwable) { throw AssertionError("$name: ${e.message}", e) }
    }

    private suspend fun <S : Any> Page<S>.failedFirstLoad() { load(); withTimeout(10_000) { state.first(isError) } }

    @Test fun `a failed page recovers on a nudge with no skeleton in between`() = every<Any> { p ->
        val seen = CopyOnWriteArrayList<Any>()
        val watcher = GlobalScope.launch(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) { p.state.collect { seen += it } }
        p.failedFirstLoad()
        p.inStack(true)
        up.set(200)
        ArtworkRetrySignal.nudge()
        withTimeout(5_000) { p.state.first(p.isLoaded) }
        watcher.cancel()
        assertEquals(1, seen.count { p.isLoading(it) }, "only the first visit's skeleton")
        assertTrue(p.isLoaded(seen.last()))
    }

    @Test fun `a nudge triggers an attempt at once`() = every<Any> { p ->
        p.failedFirstLoad()
        p.inStack(true)
        delay(100)
        val before = calls.get()
        ArtworkRetrySignal.nudge()
        withTimeout(900) { while (calls.get() == before) delay(20) }   // well before the first 1 s step
        assertTrue(p.isError(p.state.value), "a failed quiet attempt changes nothing on screen")
    }

    @Test fun `the schedule retries on its own after one second`() = every<Any> { p ->
        p.failedFirstLoad()
        p.inStack(true)
        up.set(200)
        withTimeout(5_000) { p.state.first(p.isLoaded) }
    }

    @Test fun `a verdict is never retried`() = every<Any> { p ->
        up.set(401)
        p.failedFirstLoad()
        p.inStack(true)
        ArtworkRetrySignal.nudge()
        delay(400)
        assertEquals(1, calls.get())
    }

    @Test fun `a page outside the stack is left alone`() = every<Any> { p ->
        p.failedFirstLoad()
        ArtworkRetrySignal.nudge()
        delay(400)
        assertEquals(1, calls.get())
        p.inStack(true)
        p.inStack(false)
        up.set(200)
        ArtworkRetrySignal.nudge()
        delay(400)
        assertFalse(p.isLoaded(p.state.value))
        assertEquals(1, calls.get())
    }

}
