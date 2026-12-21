package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.sun.net.httpserver.HttpExchange
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverDetail
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.RequestEntry
import dev.jellystructure.shared.tv.RequestLanguageOption
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-9826 (R172 §F) — when the request-language popup closes, by Back or by a pick, focus is on the control that opened
 * it: the page's action button, or Change language. It used to be on nothing (the focused row had left the tree), and it
 * stays on the action button when the answer to the request swaps Request for the status label.
 */
@OptIn(ExperimentalTestApi::class)
class DiscoverLanguagePopupFocusTest {
    private var server: HttpServer? = null
    private val asked = mutableListOf<String>()

    @AfterTest fun stop() { server?.stop(0) }

    private val languages = listOf(RequestLanguageOption("original", "Original"), RequestLanguageOption("nordic", "Nordic"))

    private fun rec(status: AcquisitionStatus, waiting: Boolean = false) =
        AcquisitionRecord("tmdb:7", tmdbId = 7, status = status, title = "Test film", language = if (waiting) "nordic" else null, languageStrictWaiting = waiting)

    private fun detail(a: AcquisitionRecord) =
        DiscoverDetail(entry = RequestEntry(tmdbId = 7, title = "Test film"), acquisition = a, languages = languages, defaultLanguage = "original", canRequest = true)

    /** [answer] is what `POST /discover/request` returns. */
    private fun start(detail: DiscoverDetail, answer: AcquisitionRecord? = null): TvApiClient {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun reply(ex: HttpExchange, body: String) {
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong()); ex.responseBody.use { it.write(bytes) }
        }
        s.createContext("/api/tv/discover/item/movie/7") { reply(it, RaviloWireJson.encodeToString(DiscoverDetail.serializer(), detail)) }
        s.createContext("/api/tv/discover/request") { ex ->
            synchronized(asked) { asked += ex.requestBody.readBytes().decodeToString() }
            if (answer == null) { ex.sendResponseHeaders(500, -1); ex.close() }
            else reply(ex, RaviloWireJson.encodeToString(AcquisitionRecord.serializer(), answer))
        }
        s.executor = Executors.newCachedThreadPool()
        s.start()
        server = s
        return TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${s.address.port}", { "token" }, platform = "tv")
    }

    private fun ComposeUiTest.screen(api: TvApiClient): DiscoverDetailStore {
        val store = DiscoverDetailStore(api, "movie", 7)
        // The app's root moves focus on an arrow no control consumed (R350); the page is drawn under the same modifier here.
        setContent { Box(Modifier.fillMaxSize().arrowKeysMoveFocus(true)) { DiscoverDetailScreen(store, onWatchMovie = { _, _ -> }, onGoToSeries = {}) } }
        waitUntil(timeoutMillis = 10_000) { store.state.value is DiscoverDetailState.Loaded }
        waitForIdle()
        return store
    }

    private fun focusedOn(label: String) = isFocused().and(hasAnyDescendant(hasText(label)).or(hasText(label)))   // DEB-5838 (FR-4): the button merges its text
    private fun ComposeUiTest.popupIsUp() = onAllNodes(hasText("Request in…")).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.press(key: Key) { onRoot().performKeyInput { pressKey(key) }; waitForIdle() }

    @Test fun `Back in the popup puts focus back on Request`() = runComposeUiTest {
        screen(start(detail(rec(AcquisitionStatus.NOT_REQUESTED))))
        onNode(focusedOn("Request")).assertExists()
        press(Key.Enter)
        assertEquals(true, popupIsUp())
        onNode(focusedOn("Original")).assertExists()

        press(Key.Escape)
        assertEquals(false, popupIsUp())
        onNode(focusedOn("Request")).assertExists()
        assertEquals(0, asked.size)
    }

    @Test fun `a pick leaves focus on the action button, and it is still there once the answer has replaced Request`() = runComposeUiTest {
        val store = screen(start(detail(rec(AcquisitionStatus.NOT_REQUESTED)), answer = rec(AcquisitionStatus.REQUESTED)))
        press(Key.Enter)
        press(Key.DirectionDown)
        onNode(focusedOn("Nordic")).assertExists()
        press(Key.Enter)
        assertEquals(false, popupIsUp())

        waitUntil(timeoutMillis = 10_000) { (store.state.value as? DiscoverDetailState.Loaded)?.detail?.acquisition?.status == AcquisitionStatus.REQUESTED }
        waitForIdle()
        assertEquals(1, asked.size)
        assertEquals(0, onAllNodes(hasText("Request")).fetchSemanticsNodes().size)
        onNode(isFocused()).assertExists()
        onNode(focusedOn("Requested")).assertExists()
    }

    @Test fun `Back in the popup that Change language opened puts focus back on Change language`() = runComposeUiTest {
        screen(start(detail(rec(AcquisitionStatus.REQUESTED, waiting = true))))
        onNode(hasText("Change language")).performSemanticsAction(SemanticsActions.RequestFocus)
        waitForIdle()
        onNode(focusedOn("Change language")).assertExists()
        press(Key.Enter)
        assertEquals(true, popupIsUp())

        press(Key.Escape)
        assertEquals(false, popupIsUp())
        onNode(focusedOn("Change language")).assertExists()
    }
}
