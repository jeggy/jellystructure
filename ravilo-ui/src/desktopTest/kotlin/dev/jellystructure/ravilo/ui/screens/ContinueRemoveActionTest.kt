package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.sun.net.httpserver.HttpServer
import dev.jellystructure.ravilo.ui.components.ContinueMoreItem
import dev.jellystructure.ravilo.ui.components.DetailMoreControl
import dev.jellystructure.ravilo.ui.components.anchoredMenuOffset
import dev.jellystructure.ravilo.ui.components.continueMoreItem
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-5840 (FR-6) — the `⋯` on a movie or series page: one item by state, absent with neither; the state flips at once and goes
 * back on a failure, the answer replaces it, a second press is ignored until the server answers; and the menu never covers the row.
 */
@OptIn(ExperimentalTestApi::class)
class ContinueRemoveActionTest {
    // ── What the playstate says ────────────────────────────────────────────────────────────────────────────────────────

    @Test fun `in the row offers Remove and hidden offers Show`() {
        assertEquals(ContinueMoreItem.REMOVE, continueMoreItem(CardPlayState(inContinue = true)))
        assertEquals(ContinueMoreItem.RESTORE, continueMoreItem(CardPlayState(continueHidden = true)))
        assertEquals("action.continue_remove", ContinueMoreItem.REMOVE.labelKey)
        assertEquals("action.continue_restore", ContinueMoreItem.RESTORE.labelKey)
        assertEquals("toast.continue_removed", ContinueMoreItem.REMOVE.toastKey)
        assertEquals("toast.continue_restored", ContinueMoreItem.RESTORE.toastKey)
        assertTrue(ContinueMoreItem.REMOVE.hide)
    }

    @Test fun `neither state, no playstate yet, or an old backend shows nothing`() {
        assertNull(continueMoreItem(null))
        assertNull(continueMoreItem(CardPlayState(resumeMs = 5_000, favorite = true)))
    }

    // ── Where the surface sits ─────────────────────────────────────────────────────────────────────────────────────────

    @Test fun `the TV panel sits above the anchor and never covers it`() {
        val anchor = IntRect(1_500, 900, 1_544, 944)   // the ⋯, last in a row near the foot of a 1080 window
        val panel = IntSize(300, 120)
        val at = anchoredMenuOffset(anchor, IntSize(1_920, 1_080), panel, above = true, gap = 8)
        assertTrue(at.y + panel.height <= anchor.top, "bottom ${at.y + panel.height} must clear the row's top ${anchor.top}")
        assertTrue(at.x + panel.width <= 1_920 && at.x >= 0)
    }

    @Test fun `the desktop menu sits below the anchor and stays inside the window`() {
        val anchor = IntRect(1_200, 400, 1_244, 444)
        val panel = IntSize(300, 120)
        val at = anchoredMenuOffset(anchor, IntSize(1_280, 800), panel, above = false, gap = 8)
        assertTrue(at.y >= anchor.bottom, "top ${at.y} must clear the control's bottom ${anchor.bottom}")
        assertEquals(1_280 - 300, at.x, "pulled back inside the right edge")
    }

    // ── The control on a pointer surface ───────────────────────────────────────────────────────────────────────────────

    @Test fun `no item draws no control at all`() = runComposeUiTest {
        setContent { DetailMoreControl(null, onSelect = {}) }
        onNodeWithTag("detail-more").assertDoesNotExist()
    }

    @Test fun `the control opens a menu with the one item and pressing it closes the menu and reports it`() = runComposeUiTest {
        val picked = mutableListOf<ContinueMoreItem>()
        setContent { DetailMoreControl(ContinueMoreItem.REMOVE, onSelect = { picked += it }) }
        onNodeWithTag("detail-more-item").assertDoesNotExist()
        onNodeWithTag("detail-more").performClick()
        onNode(hasText("Remove from Continue Watching")).assertExists()
        onNodeWithTag("detail-more-item").performClick()
        waitForIdle()
        assertEquals(listOf(ContinueMoreItem.REMOVE), picked)
        onNodeWithTag("detail-more-item").assertDoesNotExist()
    }

    @Test fun `a hidden title's menu offers Show`() = runComposeUiTest {
        setContent { DetailMoreControl(ContinueMoreItem.RESTORE, onSelect = {}) }
        onNodeWithTag("detail-more").performClick()
        onNode(hasText("Show in Continue Watching")).assertExists()
    }

    @Test fun `the desktop menu is a menu under the control, not a strip across the window`() = runComposeUiTest {
        var density = 1f
        setContent {
            density = androidx.compose.ui.platform.LocalDensity.current.density
            Box(Modifier.fillMaxSize()) { DetailMoreControl(ContinueMoreItem.REMOVE, onSelect = {}, modifier = Modifier.align(Alignment.TopEnd).padding(top = 100.dp, end = 40.dp)) }
        }
        onNodeWithTag("detail-more").performClick()
        waitForIdle()
        val more = onNodeWithTag("detail-more").fetchSemanticsNode().boundsInRoot
        val menu = onNodeWithTag("detail-more-menu").fetchSemanticsNode().boundsInRoot
        val window = onAllNodes(isRoot())[0].fetchSemanticsNode().boundsInRoot
        assertTrue(menu.width <= 400f * density, "menu is ${menu.width / density} dp wide in a ${window.width / density} dp window")
        assertTrue(menu.top >= more.bottom, "menu top ${menu.top} must clear the ⋯'s bottom ${more.bottom}")
        assertTrue(menu.right <= window.right && menu.left >= 0f)
    }

    @Test fun `a control at the foot of the window opens the menu above it, never over it`() = runComposeUiTest {
        setContent {
            Box(Modifier.fillMaxSize()) { DetailMoreControl(ContinueMoreItem.REMOVE, onSelect = {}, modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 8.dp, end = 40.dp)) }
        }
        onNodeWithTag("detail-more").performClick()
        waitForIdle()
        val more = onNodeWithTag("detail-more").fetchSemanticsNode().boundsInRoot
        val menu = onNodeWithTag("detail-more-menu").fetchSemanticsNode().boundsInRoot
        assertTrue(menu.bottom <= more.top, "menu bottom ${menu.bottom} must clear the ⋯'s top ${more.top}")
    }

    @Test fun `the pointer menu flips above when it does not fit below`() {
        val anchor = IntRect(1_200, 780, 1_244, 824)
        val at = anchoredMenuOffset(anchor, IntSize(1_600, 900), IntSize(300, 120), above = false, gap = 8)
        assertTrue(at.y + 120 <= anchor.top, "bottom ${at.y + 120} must clear the control's top ${anchor.top}")
    }

    // ── The phone ──────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test fun `on a phone the control is a 44 dp square and opens the sheet with the same one item`() = runComposeUiTest {
        val picked = mutableListOf<ContinueMoreItem>()
        var density = 1f
        setContent {
            density = androidx.compose.ui.platform.LocalDensity.current.density
            CompositionLocalProvider(dev.jellystructure.ravilo.ui.theme.LocalHandset provides true) {
                DetailMoreControl(ContinueMoreItem.REMOVE, onSelect = { picked += it })
            }
        }
        val box = onNodeWithTag("detail-more").fetchSemanticsNode().boundsInRoot
        assertEquals(44f, box.width / density, 0.5f)
        assertEquals(44f, box.height / density, 0.5f)
        onNodeWithTag("detail-more").performClick()
        onNode(hasText("Remove from Continue Watching")).assertExists()
        onNodeWithTag("detail-more-item").performClick()
        waitForIdle()
        assertEquals(listOf(ContinueMoreItem.REMOVE), picked)
    }

    // ── The store: at once, undone on a failure, one press at a time ───────────────────────────────────────────────────

    private val agree = AtomicBoolean(false)
    private val writes = AtomicInteger(0)
    private lateinit var server: HttpServer
    private lateinit var api: TvApiClient

    private fun start(holdMs: Long = 0, answer: CardPlayState = CardPlayState(continueHidden = true, resumeMs = 61_000)) {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/tv/continue/hidden") { ex ->
            writes.incrementAndGet()
            if (holdMs > 0) Thread.sleep(holdMs)
            if (agree.get()) {
                val body = RaviloWireJson.encodeToString(CardPlayState.serializer(), answer).toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
            } else { ex.sendResponseHeaders(500, -1); ex.close() }
        }
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        server.start()
        api = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
    }

    private suspend fun <T> until(f: () -> T?): T = withTimeout(5_000) { var v = f(); while (v == null) { delay(20); v = f() }; v!! }

    /** A store that has been told which title it is on: `load` of an unreachable id leaves currentId set. */
    private fun movieStore(failures: MutableList<Throwable?>) = MovieDetailStore(api) { failures += it }.also { it.load("film1") }

    @Test fun `Remove shows at once, the answer replaces it and the toast callback runs`() = runBlocking {
        start(); agree.set(true)
        try {
            val store = movieStore(mutableListOf())
            // The title is in the row: that is what the page read before the press.
            store.seedOverlayForTest("film1", CardPlayState(inContinue = true, resumeMs = 61_000))
            var saved = 0
            store.setContinueHidden(true) { saved++ }
            assertEquals(CardPlayState(inContinue = false, continueHidden = true, resumeMs = 61_000), store.playstateOverlay.value["film1"], "flipped at once, nothing else touched")
            until { saved.takeIf { it > 0 } }
            assertEquals(true, store.playstateOverlay.value["film1"]?.continueHidden)
            assertEquals(1, writes.get())
        } finally { server.stop(0) }
    }

    @Test fun `a failed save puts the state back and says nothing was saved`() = runBlocking {
        start()
        try {
            val failures = mutableListOf<Throwable?>()
            val store = movieStore(failures)
            val before = CardPlayState(inContinue = true, resumeMs = 61_000)
            store.seedOverlayForTest("film1", before)
            var saved = 0
            store.setContinueHidden(true) { saved++ }
            assertEquals(true, store.playstateOverlay.value["film1"]?.continueHidden)
            until { failures.takeIf { it.isNotEmpty() } }
            assertEquals(before, store.playstateOverlay.value["film1"], "back to exactly what it held")
            assertEquals(0, saved, "no success toast for a failed save")
        } finally { server.stop(0) }
    }

    @Test fun `a second press while one is pending is ignored`() = runBlocking {
        start(holdMs = 600); agree.set(true)
        try {
            val store = movieStore(mutableListOf())
            store.seedOverlayForTest("film1", CardPlayState(inContinue = true))
            store.setContinueHidden(true)
            store.setContinueHidden(false)
            assertEquals(true, store.playstateOverlay.value["film1"]?.continueHidden, "the second press changed nothing")
            delay(1_200)
            assertEquals(1, writes.get())
        } finally { server.stop(0) }
    }

    @Test fun `a series page writes the series' own id`() = runBlocking {
        val paths = java.util.concurrent.CopyOnWriteArrayList<String>()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/tv/continue/hidden") { ex ->
            paths += ex.requestBody.readBytes().decodeToString()
            val body = RaviloWireJson.encodeToString(CardPlayState.serializer(), CardPlayState(continueHidden = true)).toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
        }
        server.start()
        api = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
        try {
            val store = SeriesDetailStore(api) { }.also { it.load("series1") }
            store.setContinueHidden(true)
            until { paths.firstOrNull() }
            assertTrue("\"item_id\":\"series1\"" in paths.single() && "\"hidden\":true" in paths.single(), paths.single())
        } finally { server.stop(0) }
    }

    // ── My List leaves the More control alone (DEB-10669) ──────────────────────────────────────────────────────────────

    /** `PUT /tv/favorite` answers with Jellyfin's user data alone: no continue fields, as the real route does. */
    private fun startFavoriteServer() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/tv/favorite") { ex ->
            ex.requestBody.readBytes()
            val body = RaviloWireJson.encodeToString(CardPlayState.serializer(), CardPlayState(favorite = true, resumeMs = 61_000)).toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.use { it.write(body) }
        }
        server.start()
        api = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:${server.address.port}", { "token" }, platform = "tv")
    }

    @Test fun `My List on a series in the row keeps More`() = runBlocking {
        startFavoriteServer()
        try {
            val store = SeriesDetailStore(api) { }.also { it.load("series1") }
            store.seedOverlayForTest("series1", CardPlayState(inContinue = true, continueEpisodeId = "ep7", resumeMs = 5_000))
            store.setFavorite(true)
            val after = until { store.playstateOverlay.value["series1"]?.takeIf { it.resumeMs == 61_000L } }
            assertEquals(ContinueMoreItem.REMOVE, continueMoreItem(after), "More is still offered")
            assertEquals("ep7", after.continueEpisodeId, "the resume pointer is kept too")
        } finally { server.stop(0) }
    }

    @Test fun `My List on a film in the row keeps More, and on a hidden one keeps Show`() = runBlocking {
        startFavoriteServer()
        try {
            val store = movieStore(mutableListOf())
            store.seedOverlayForTest("film1", CardPlayState(continueHidden = true))
            store.setFavorite(true)
            val after = until { store.playstateOverlay.value["film1"]?.takeIf { it.resumeMs == 61_000L } }
            assertEquals(ContinueMoreItem.RESTORE, continueMoreItem(after))
        } finally { server.stop(0) }
    }

    @Test fun `the favourite answer keeps its own favourite and keeps what the old entry had when there is none`() {
        assertEquals(CardPlayState(favorite = true, inContinue = true), CardPlayState(favorite = true).keepingContinueFrom(CardPlayState(inContinue = true)))
        assertEquals(CardPlayState(favorite = true), CardPlayState(favorite = true).keepingContinueFrom(null))
    }
}

