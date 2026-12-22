package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.toSize
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverDetail
import dev.jellystructure.shared.tv.Person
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
 *
 * DEB-9828 (seven-small-tv-papercuts.md FR-5) — on the TV the cast row under the button can be walked: Down lands on the first
 * face, which draws the ring, Left and Right walk the row, the page scrolls the face on screen, and Up returns to the button.
 */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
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

    // ─── the cast row (DEB-9828 FR-5) ─────────────────────────────────────────

    private val faces = listOf("Ada Vale", "Bo Lind", "Cy Marsh", "Di Roan", "Ed Sorrel", "Fay Holt")

    /** A page long enough that the cast row starts below a TV's 540 dp. */
    private fun castDetail() = DiscoverDetail(
        entry = RequestEntry(tmdbId = 7, title = "Test film", overview = "An invented overview that runs on. ".repeat(40)),
        acquisition = rec(AcquisitionStatus.NOT_REQUESTED),
        cast = faces.mapIndexed { i, name -> Person("p$i", name, "Role $i", null) },
        canRequest = true,
    )

    /** A TV's screen, 960 x 540 dp, under the root's arrow rule (R350); [block] gets the theme's ring colour. */
    private fun castPage(family: LayoutFamily, block: SkikoComposeUiTest.(ring: Color) -> Unit) =
        runSkikoComposeUiTest(size = Size(960f, 540f), density = Density(1f)) {
            val store = store(start(castDetail()))
            var ring = Color.Unspecified
            setContent {
                ring = RaviloTheme.colors.focusRing
                CompositionLocalProvider(LocalLayoutFamily provides family) {
                    Box(Modifier.fillMaxSize().arrowKeysMoveFocus(true)) { DiscoverDetailScreen(store, onWatchMovie = { _, _ -> }, onGoToSeries = {}) }
                }
            }
            waitUntil(timeoutMillis = 10_000) { store.state.value is DiscoverDetailState.Loaded }
            waitForIdle()
            block(ring)
        }

    private fun focusedOn(label: String) = isFocused().and(hasAnyDescendant(hasText(label)).or(hasText(label)))
    private fun SkikoComposeUiTest.press(key: Key) { onRoot().performKeyInput { pressKey(key) }; waitForIdle() }
    /** Where a node is laid out, not clipped to the scroller: `boundsInRoot` would always be inside the window. */
    private fun SkikoComposeUiTest.placed(matcher: SemanticsMatcher) = onNode(matcher).fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }
    /** The colour on face [i]'s left edge, where the ring's stroke runs. */
    private fun SkikoComposeUiTest.edgeOf(i: Int): Color =
        onAllNodesWithTag(DISCOVER_CAST_FACE_TAG)[i].captureToImage().toPixelMap().let { it[1, it.height / 2] }

    @Test fun `on the TV Down from Request lands on the first face, which draws the ring, and the row can be walked`() = castPage(LayoutFamily.TV) { ring ->
        onNode(focusedOn("Request")).assertExists()
        assertTrue(placed(hasText(faces[0])).top >= 540f, "the cast row starts below the screen: ${placed(hasText(faces[0]))}")

        press(Key.DirectionDown)
        val first = placed(focusedOn(faces[0]))
        assertTrue(first.top >= 0f && first.bottom <= 540f && first.height > 0f, "the focused face is fully on screen: $first")
        assertEquals(ring, edgeOf(0))
        assertTrue(edgeOf(1) != ring, "only the focused face draws the ring")

        press(Key.DirectionRight)
        onNode(focusedOn(faces[1])).assertExists()
        assertEquals(ring, edgeOf(1))
        assertTrue(edgeOf(0) != ring, "the ring left the first face")

        press(Key.DirectionLeft)
        onNode(focusedOn(faces[0])).assertExists()

        press(Key.DirectionUp)
        onNode(focusedOn("Request")).assertExists()
    }

    @Test fun `Up from the last face returns to the request button too, and selecting a face does nothing`() = castPage(LayoutFamily.TV) { _ ->
        press(Key.DirectionDown)
        repeat(faces.size - 1) { press(Key.DirectionRight) }
        onNode(focusedOn(faces.last())).assertExists()
        press(Key.Enter)
        onNode(focusedOn(faces.last())).assertExists()
        assertEquals(0, asked.get())

        press(Key.DirectionUp)
        onNode(focusedOn("Request")).assertExists()
    }

    @Test fun `on a computer a focused face stays as it was, with no ring`() = castPage(LayoutFamily.DESKTOP) { ring ->
        press(Key.DirectionDown)
        onNode(focusedOn(faces[0])).assertExists()
        assertTrue(edgeOf(0) != ring, "no ring off the TV")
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
