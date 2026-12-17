package dev.jellystructure.ravilo.ui.downloads

import androidx.media3.common.util.UnstableApi
import dev.jellystructure.ravilo.ui.RaviloAppContext
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.screens.MultiTokenStore
import dev.jellystructure.shared.tv.DownloadOptions
import dev.jellystructure.shared.tv.DownloadStartRequest
import dev.jellystructure.shared.tv.DownloadTicket
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * DEB-4070 — the one [DownloadsController] of this process, so a download goes on when the screen that asked for it is gone (the service
 * keeps the process alive). A TV never has one (the layout family decides, spec FR-1). The api behind it is rebound on every call, because
 * the client is rebuilt when the viewer or server changes.
 */
@OptIn(UnstableApi::class)
private object RaviloDownloads {
    @Volatile private var client: TvApiClient? = null
    private var controller: DownloadsController? = null

    private val api = object : DownloadApi {
        override suspend fun options(itemId: String, mediaSourceId: String?): DownloadOptions =
            requireNotNull(client) { "no api" }.getDownloadOptions(itemId, mediaSourceId)
        override suspend fun start(request: DownloadStartRequest): DownloadTicket =
            requireNotNull(client) { "no api" }.startDownload(request)
        override suspend fun previewSheet(url: String, sheet: Int): ByteArray? = client?.previewSheet(url, sheet)
    }

    /** DEB-4072 (FR-13, FR-15) — the outbox's three calls and a title's page, on whatever client is current. */
    private val sync = object : DownloadSyncApi {
        override suspend fun playstate(ids: List<String>) = requireNotNull(client) { "no api" }.getPlaystateStrict(ids)
        override suspend fun progress(itemId: String, positionMs: Long) =
            // Paused: a position being handed over is not a play happening now, so it must not show as *Playing now*.
            requireNotNull(client) { "no api" }.reportProgress(itemId, positionMs, isPaused = true)
        override suspend fun mark(itemId: String, watched: Boolean) = requireNotNull(client) { "no api" }.markPlayed(itemId, watched)
        override suspend fun title(kind: String, itemId: String, seriesId: String?) =
            requireNotNull(client) { "no api" }.getTitleJson(kind, itemId, seriesId)
    }

    fun controller(api0: TvApiClient): DownloadsController {
        client = api0
        controller?.let { return it }
        val ctx = RaviloAppContext.get()
        var engine: RaviloDownloadEngine? = null
        val prefs = AndroidDownloadPrefs(ctx) { engine?.wifiOnlyChanged() }
        val built = RaviloDownloadEngine(ctx, prefs).also { engine = it }
        return DownloadsController(
            userId = { MultiTokenStore.getActive()?.userId },
            api = api,
            engine = built,
            library = DownloadLibrary(AndroidDownloadIndexStorage()),
            prefs = prefs,
            baseUrl = { client?.baseUrl.orEmpty() },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            now = { System.currentTimeMillis() },
            sync = sync,
            outbox = ProgressOutbox(AndroidDownloadIndexStorage("outbox")),
            saveItem = { u, id, text -> DownloadSidecars.saveItem(u, id, text) },
            media = AndroidLocalMedia(),
            previews = AndroidPreviewSheetStore(),
        ).also { controller = it }
    }
}

@OptIn(UnstableApi::class)
actual fun platformDownloads(api: TvApiClient): DownloadsController? =
    if (isTvPlatform) null else RaviloDownloads.controller(api)
