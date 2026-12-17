package dev.jellystructure.ravilo.ui.downloads

import dev.jellystructure.shared.tv.ScrubPreviews

/**
 * DEB-8864 (DEB-8849 FR-5) — where a download keeps its preview sheets, beside the media: the descriptor the ticket carried and one file per
 * sheet. The platform half (the Android phone's sidecar folder); the controller decides when to fetch.
 */
interface PreviewSheetStore {
    /** The cut the download's ticket named, or null: a download made before the sheets were kept, or a title that has none. */
    fun descriptor(userId: String, itemId: String): ScrubPreviews?
    suspend fun saveDescriptor(userId: String, itemId: String, previews: ScrubPreviews)
    fun hasSheet(userId: String, itemId: String, sheet: Int): Boolean
    suspend fun saveSheet(userId: String, itemId: String, sheet: Int, bytes: ByteArray)
}

/** How many sheets a descriptor's tiles fill: [ScrubPreviews.columns] × [ScrubPreviews.rows] to a sheet. 0 for a malformed one. */
fun sheetCountOf(p: ScrubPreviews): Int {
    val perSheet = p.columns * p.rows
    return if (perSheet <= 0 || p.count <= 0) 0 else (p.count + perSheet - 1) / perSheet
}
