package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.ScrubPreviewFrame
import dev.jellystructure.shared.tv.ScrubPreviews
import dev.jellystructure.shared.tv.ScrubSheetHolder
import dev.jellystructure.shared.tv.ScrubTileStats
import kotlinx.coroutines.GlobalScope
import org.khronos.webgl.Uint8Array
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag

/**
 * DEB-5849 (FR-7) — the Samsung player's preview sheets: the shared rule (FR-4: nothing before the first step, one sheet in flight, the
 * neighbour near an edge, two held, freed on hide) over blob URLs. A sheet comes through the shared API client with the device token,
 * becomes a blob URL the tile's `background-image` reads, and the URL is revoked the moment the holder lets the sheet go.
 */
internal class ScreenScrubPreview(private val fetch: suspend (ScrubPreviews, Int) -> ByteArray?) {
    private var current: ScrubPreviews? = null
    private var holder: ScrubSheetHolder<String>? = null

    /** DEB-8858 (FR-7) — this item's scrub counts; [newPlay] starts them again. Shared by every holder of the play (a restream's new descriptor). */
    var stats = ScrubTileStats()
        private set

    fun newPlay() { release(); holder = null; current = null; stats = ScrubTileStats() }

    /** What the tile shows may have changed (a sheet landed or failed): repaint. */
    var onChange: () -> Unit = {}

    /** The ticket's descriptor (null: none). The same descriptor on a restream keeps what is held. */
    fun use(previews: ScrubPreviews?) {
        if (previews == current) return
        holder?.release()
        current = previews
        holder = previews?.let { p ->
            ScrubSheetHolder<String>(p, GlobalScope, dispose = { URL.revokeObjectURL(it) }, stats = stats) { n -> fetch(p, n)?.let(::blobUrl) }
                .also { it.onChange = { onChange() } }
        }
    }

    fun aim(positionMs: Long) { holder?.aim(positionMs) }

    fun frameAt(positionMs: Long): ScrubPreviewFrame<String> = holder?.frameAt(positionMs) ?: ScrubPreviewFrame.None

    /** The controls hid (or the play ended): revoke every blob URL. */
    fun release() { stats.endScrub(); holder?.release() }

    private fun blobUrl(bytes: ByteArray): String =
        URL.createObjectURL(Blob(arrayOf(bytes.unsafeCast<Uint8Array>()), BlobPropertyBag(type = "image/jpeg")))
}
