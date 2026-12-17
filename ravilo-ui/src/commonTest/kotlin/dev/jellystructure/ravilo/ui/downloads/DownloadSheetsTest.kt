package dev.jellystructure.ravilo.ui.downloads

import dev.jellystructure.shared.tv.DownloadOption
import dev.jellystructure.shared.tv.DownloadOptions
import dev.jellystructure.shared.tv.DownloadStartRequest
import dev.jellystructure.shared.tv.DownloadTicket
import dev.jellystructure.shared.tv.ScrubPreviews
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-8864 (DEB-8849 FR-5) — a download keeps its preview sheets beside the file, fetched after it, and a sheet that fails never fails the download. */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadSheetsTest {
    /** 250 tiles at 10 × 10 to a sheet: three sheets. */
    private val cut = ScrubPreviews("/api/tv/previews/m1/src/320/{sheet}.jpg", 320, 180, 10, 10, 250, 10_000)

    private class Api(val scrub: ScrubPreviews?) : DownloadApi {
        val sheetsAsked = mutableListOf<Int>()
        var failing = emptySet<Int>()
        var throwing = emptySet<Int>()
        override suspend fun options(itemId: String, mediaSourceId: String?) = DownloadOptions(listOf(DownloadOption("original", 2160, 1L, exact = true)))
        override suspend fun start(request: DownloadStartRequest) =
            DownloadTicket(kind = "file", quality = "original", url = "/u/${request.itemId}", bytes = 1L, expiresAt = 0L, itemKind = "movie", item = JsonNull, scrubPreviews = scrub)
        override suspend fun previewSheet(url: String, sheet: Int): ByteArray? {
            sheetsAsked += sheet
            if (sheet in throwing) error("boom")
            return if (sheet in failing) null else byteArrayOf(sheet.toByte(), 1, 2)
        }
    }

    private class Engine : DownloadEngine {
        private val p = MutableStateFlow<Map<String, DownloadPhase>>(emptyMap())
        override val phases: StateFlow<Map<String, DownloadPhase>> = p.asStateFlow()
        override fun enqueue(job: DownloadJob) { p.value = p.value + (job.id to DownloadPhase.Running(0)) }
        override fun pause(id: String) {}
        override fun resume(id: String) {}
        override fun remove(id: String) { p.value = p.value - id }
        override fun freeBytes() = 50_000_000_000L
        override fun totalBytes() = 128_000_000_000L
        override fun busy() = false
        fun set(id: String, phase: DownloadPhase) { p.value = p.value + (id to phase) }
    }

    private class Store : PreviewSheetStore {
        var descriptor: ScrubPreviews? = null
        val sheets = mutableMapOf<Int, ByteArray>()
        var writeFails = emptySet<Int>()
        override fun descriptor(userId: String, itemId: String) = descriptor
        override suspend fun saveDescriptor(userId: String, itemId: String, previews: ScrubPreviews) { descriptor = previews }
        override fun hasSheet(userId: String, itemId: String, sheet: Int) = sheet in sheets
        override suspend fun saveSheet(userId: String, itemId: String, sheet: Int, bytes: ByteArray) {
            if (sheet in writeFails) throw IllegalStateException("disk full")
            sheets[sheet] = bytes
        }
    }

    private class Rig(scope: CoroutineScope, scrub: ScrubPreviews?) {
        val api = Api(scrub); val engine = Engine(); val store = Store()
        val controller = DownloadsController(
            userId = { "alice" }, api = api, engine = engine, library = DownloadLibrary(InMemoryDownloadIndexStorage()), prefs = InMemoryDownloadPrefs(),
            baseUrl = { "https://srv" }, scope = scope, now = { 1L }, previews = store,
        )
        val id = downloadId("alice", "m1")
    }

    private fun TestScope.rig(scrub: ScrubPreviews?) = Rig(CoroutineScope(StandardTestDispatcher(testScheduler)), scrub)
    private val target = DownloadTarget(itemId = "m1", kind = "movie", title = "T", runtimeMinutes = 100)
    private val original = DownloadOption("original", 2160, 5_000_000_000L, exact = true)

    @Test fun `the ticket's cut is kept at once, and the sheets are fetched only after the file is complete`() = runTest {
        val r = rig(cut)
        r.controller.download(listOf(target), original); advanceUntilIdle()
        assertEquals(cut, r.store.descriptor)
        assertTrue(r.api.sheetsAsked.isEmpty(), "nothing is fetched while the file is still coming")
        r.engine.set(r.id, DownloadPhase.Downloaded); advanceUntilIdle()
        assertEquals(listOf(0, 1, 2), r.api.sheetsAsked)
        assertEquals(setOf(0, 1, 2), r.store.sheets.keys)
        assertEquals(DownloadPhase.Downloaded, r.controller.phases.value["m1"])
    }

    @Test fun `a sheet that cannot be fetched or written leaves the download complete and the other sheets saved`() = runTest {
        val r = rig(cut)
        r.api.failing = setOf(0); r.api.throwing = setOf(1)
        r.controller.download(listOf(target), original); advanceUntilIdle()
        r.engine.set(r.id, DownloadPhase.Downloaded); advanceUntilIdle()
        assertEquals(DownloadPhase.Downloaded, r.controller.phases.value["m1"], "the download is complete whatever the sheets did")
        assertEquals(setOf(2), r.store.sheets.keys)
        // A write that fails is no different.
        val w = rig(cut); w.store.writeFails = setOf(2)
        w.controller.download(listOf(target), original); advanceUntilIdle()
        w.engine.set(w.id, DownloadPhase.Downloaded); advanceUntilIdle()
        assertEquals(DownloadPhase.Downloaded, w.controller.phases.value["m1"])
        assertEquals(setOf(0, 1), w.store.sheets.keys)
    }

    @Test fun `a sheet already held is not fetched again, and the engine's repeated reports fetch nothing twice`() = runTest {
        val r = rig(cut)
        r.store.sheets[1] = byteArrayOf(9)
        r.controller.download(listOf(target), original); advanceUntilIdle()
        r.engine.set(r.id, DownloadPhase.Downloaded); advanceUntilIdle()
        r.engine.set(r.id, DownloadPhase.Downloaded); advanceUntilIdle()
        assertEquals(listOf(0, 2), r.api.sheetsAsked)
    }

    @Test fun `a title with no cut, or a download made before the sheets were kept, asks for nothing`() = runTest {
        val none = rig(null)
        none.controller.download(listOf(target), original); advanceUntilIdle()
        none.engine.set(none.id, DownloadPhase.Downloaded); advanceUntilIdle()
        assertNull(none.store.descriptor)
        assertTrue(none.api.sheetsAsked.isEmpty())
        assertEquals(DownloadPhase.Downloaded, none.controller.phases.value["m1"])
    }

    @Test fun `a malformed cut has no sheets to fetch`() {
        assertEquals(3, sheetCountOf(cut))
        assertEquals(0, sheetCountOf(cut.copy(columns = 0)))
        assertEquals(0, sheetCountOf(cut.copy(count = 0)))
    }
}
