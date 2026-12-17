package dev.jellystructure.ravilo.ui.downloads

import dev.jellystructure.shared.tv.ScrubPreviews
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** DEB-8864 (DEB-8849 FR-5) — the Android phone's [PreviewSheetStore]: the sheets sit in the download's sidecar folder, written off the main thread. */
class AndroidPreviewSheetStore : PreviewSheetStore {
    override fun descriptor(userId: String, itemId: String): ScrubPreviews? = DownloadSidecars.scrubDescriptor(userId, itemId)
    override suspend fun saveDescriptor(userId: String, itemId: String, previews: ScrubPreviews) =
        withContext(Dispatchers.IO) { DownloadSidecars.saveScrubDescriptor(userId, itemId, previews) }
    override fun hasSheet(userId: String, itemId: String, sheet: Int): Boolean = DownloadSidecars.hasScrubSheet(userId, itemId, sheet)
    override suspend fun saveSheet(userId: String, itemId: String, sheet: Int, bytes: ByteArray) =
        withContext(Dispatchers.IO) { DownloadSidecars.saveScrubSheet(userId, itemId, sheet, bytes) }
}
