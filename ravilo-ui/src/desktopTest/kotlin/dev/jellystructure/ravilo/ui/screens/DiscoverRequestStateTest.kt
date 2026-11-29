package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverDetail
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.RequestEntry
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-5835 (a-failure-says-what-happened-and-offers-a-way-out.md FR-8) — a Request says what happened in the viewer's words: the
 * English `reason` is never drawn, the line comes from `reasonCode`, Retry only when the server says it can be sent again,
 * `canRequest == false` draws the GHOST line, an old server's null fields behave as before, and a request that throws keeps
 * the button and says so once.
 */
@OptIn(ExperimentalTestApi::class)
class DiscoverRequestStateTest {
    private val english = "not allowed to request — ask the owner"
    private val asked = AtomicInteger(0)
    private var server: HttpServer? = null

    @AfterTest fun stop() { server?.stop(0) }

    private fun rec(status: AcquisitionStatus, code: String? = null, reason: String? = null, retryable: Boolean = false) =
        AcquisitionRecord("tmdb:7", tmdbId = 7, status = status, title = "Test film", reason = reason, reasonCode = code, retryable = retryable)

    private fun detail(a: AcquisitionRecord, canRequest: Boolean? = null) =
        DiscoverDetail(entry = RequestEntry(tmdbId = 7, title = "Test film"), acquisition = a, canRequest = canRequest)

    /** [answer] is what `POST /discover/request` returns (null = a 500); [holdMs] keeps the answer waiting. */
    private fun start(detail: DiscoverDetail, answer: AcquisitionRecord? = null, holdMs: Long = 0): TvApiClient {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun reply(ex: com.sun.net.httpserver.HttpExchange, body: String) {
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong()); ex.responseBody.use { it.write(bytes) }
        }
        s.createContext("/api/tv/discover/item/movie/7") { reply(it, RaviloWireJson.encodeToString(DiscoverDetail.serializer(), detail)) }
        s.createContext("/api/tv/discover/request") { ex ->
            asked.incrementAndGet()
            if (holdMs > 0) Thread.sleep(holdMs)
            if (answer == null) { ex.sendResponseHeaders(500, -1); ex.close() }
            else reply(ex, RaviloWireJson.encodeToString(AcquisitionRecord.serializer(), answer))
        }
        s.executor = java.util.concurrent.Executors.newCachedThreadPool()
        s.start()
        server = s
        return TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${s.address.port}", { "token" }, platform = "tv")
    }

    private fun store(api: TvApiClient) = DiscoverDetailStore(api, "movie", 7)

    private suspend fun <T> until(f: () -> T?): T = withTimeout(5_000) { var v = f(); while (v == null) { delay(20); v = f() }; v!! }

    private fun androidx.compose.ui.test.ComposeUiTest.screen(store: DiscoverDetailStore) {
        setContent { DiscoverDetailScreen(store, onWatchMovie = { _, _ -> }, onGoToSeries = {}) }
        waitUntil(timeoutMillis = 10_000) { store.state.value is DiscoverDetailState.Loaded }
        waitForIdle()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.count(s: String) = onAllNodes(hasText(s, substring = true)).fetchSemanticsNodes().size

    // ─── the lines and the button ─────────────────────────────────────────────

    @Test fun `each code reaches its own line and an unknown or missing code reaches none`() {
        assertEquals("request.reason.not_allowed", requestReasonKey("not_allowed"))
        assertEquals("request.reason.not_set_up", requestReasonKey("not_set_up"))
        assertEquals("request.reason.language", requestReasonKey("language_not_set_up"))
        assertEquals("request.reason.failed", requestReasonKey("request_failed"))
        assertNull(requestReasonKey("something_newer"))
        assertNull(requestReasonKey(null))
    }

    @Test fun `Retry stands only where the server says the request can be sent again`() {
        assertEquals(RequestButton.RETRY, requestButtonFor(rec(AcquisitionStatus.FAILED, retryable = true), canRequest = null))
        assertEquals(RequestButton.STATUS, requestButtonFor(rec(AcquisitionStatus.FAILED, retryable = false), canRequest = null))
        assertEquals(RequestButton.NOT_ALLOWED, requestButtonFor(rec(AcquisitionStatus.NOT_REQUESTED), canRequest = false))
        assertEquals(RequestButton.REQUEST, requestButtonFor(rec(AcquisitionStatus.NOT_REQUESTED), canRequest = true))
        assertEquals(RequestButton.REQUEST, requestButtonFor(rec(AcquisitionStatus.NOT_REQUESTED), canRequest = null))
    }

    @Test fun `a refusal draws its line and the status label, never the English reason, and no Retry`() = runComposeUiTest {
        val a = rec(AcquisitionStatus.FAILED, code = "not_allowed", reason = english, retryable = false)
        screen(store(start(detail(a))))
        onNodeWithText("This profile can't request titles.").assertIsDisplayed()
        assertEquals(0, count(english))
        assertEquals(0, count("Retry request"))
        assertTrue(count("Failed") >= 1)
    }

    @Test fun `a failure that can be retried draws its line and Retry`() = runComposeUiTest {
        val a = rec(AcquisitionStatus.FAILED, code = "request_failed", reason = "Seerr request failed", retryable = true)
        screen(store(start(detail(a))))
        onNodeWithText("The request didn't go through.").assertIsDisplayed()
        onNodeWithText("Retry request").assertIsDisplayed()
        assertEquals(0, count("Seerr request failed"))
    }

    @Test fun `a failure with a code the app does not know draws no line at all`() = runComposeUiTest {
        val a = rec(AcquisitionStatus.FAILED, code = "something_newer", reason = "Something newer went wrong", retryable = true)
        screen(store(start(detail(a))))
        assertEquals(0, count("Something newer went wrong"))
        onNodeWithText("Retry request").assertIsDisplayed()
    }

    @Test fun `canRequest false draws the GHOST line in place of Request`() = runComposeUiTest {
        screen(store(start(detail(rec(AcquisitionStatus.NOT_REQUESTED), canRequest = false))))
        onNodeWithText("Requests are off for this profile").assertIsDisplayed()
        assertEquals(0, onAllNodes(hasText("Request")).fetchSemanticsNodes().size)
    }

    @Test fun `an older server's null fields behave as before`() = runComposeUiTest {
        screen(store(start(detail(rec(AcquisitionStatus.NOT_REQUESTED), canRequest = null))))
        onNodeWithText("Request").assertIsDisplayed()
        assertEquals(0, count("Requests are off"))
    }

    // ─── the press ────────────────────────────────────────────────────────────

    @Test fun `a request that gets no answer keeps the button and reports once, and the press can be repeated`() = runBlocking {
        val api = start(detail(rec(AcquisitionStatus.NOT_REQUESTED)), answer = null)
        val failures = mutableListOf<Throwable?>()
        val store = DiscoverDetailStore(api, "movie", 7, onRequestFailed = { failures += it })
        until { (store.state.value as? DiscoverDetailState.Loaded) }
        store.request()
        until { failures.takeIf { it.size == 1 } }
        assertEquals(AcquisitionStatus.NOT_REQUESTED, (store.state.value as DiscoverDetailState.Loaded).detail.acquisition.status)
        store.request()
        until { failures.takeIf { it.size == 2 } }
        assertEquals(2, asked.get())
    }

    @Test fun `a second press while one is in flight is ignored and the answer is applied once`() = runBlocking {
        val answer = rec(AcquisitionStatus.REQUESTED)
        val api = start(detail(rec(AcquisitionStatus.NOT_REQUESTED)), answer = answer, holdMs = 400)
        val local = mutableListOf<AcquisitionRecord>()
        val store = DiscoverDetailStore(api, "movie", 7, onLocalAcquisition = { local += it }, onRequestFailed = { error("no failure expected") })
        until { (store.state.value as? DiscoverDetailState.Loaded) }
        store.request(); store.request(); store.request()
        until { local.takeIf { it.isNotEmpty() } }
        delay(600)
        assertEquals(1, asked.get())
        assertEquals(1, local.size)
        assertEquals(AcquisitionStatus.REQUESTED, (store.state.value as DiscoverDetailState.Loaded).detail.acquisition.status)
    }
}
