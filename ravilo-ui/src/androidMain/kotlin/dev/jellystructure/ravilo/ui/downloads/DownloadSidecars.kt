package dev.jellystructure.ravilo.ui.downloads

import dev.jellystructure.ravilo.ui.RaviloAppContext
import dev.jellystructure.shared.tv.DownloadTicket
import dev.jellystructure.shared.tv.ScrubPreviews
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File

/**
 * DEB-4070 (DEB-3995 FR-7, FR-13) — what is saved **beside the media** for each download: the ticket's `item` payload verbatim (never
 * merged or edited), every text subtitle as the VTT the server sent, and the artwork the phone shows offline. One folder per viewer and
 * title: `downloads/<userId>/<itemId>/`. A file already there is not fetched again, so a resumed download costs nothing here.
 */
object DownloadSidecars {
    private val json = Json { encodeDefaults = true }

    fun dir(userId: String, itemId: String): File =
        File(File(RaviloDownloadStack.root(RaviloAppContext.get()), safe(userId)), safe(itemId))

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_")

    /** Delete one title's sidecars (and the viewer's folder when it was the last). */
    fun delete(userId: String, itemId: String) {
        val d = dir(userId, itemId)
        d.deleteRecursively()
        d.parentFile?.takeIf { it.isDirectory && it.list().isNullOrEmpty() }?.delete()
    }

    /** DEB-4072 (FR-13) — a refreshed `item` payload replaces the saved one, verbatim. A title with no folder (deleted meanwhile) is not recreated. */
    fun saveItem(userId: String, itemId: String, text: String) {
        val d = dir(userId, itemId)
        if (!d.isDirectory) return
        runCatching { File(d, "item.json").writeText(text) }
    }

    private const val PREVIEWS = "scrub.json"
    private fun sheetFile(d: File, sheet: Int) = File(d, "scrub-$sheet.jpg")

    /** DEB-8864 (DEB-8849 FR-5) — the cut the download's ticket named, as the server sent it. */
    fun saveScrubDescriptor(userId: String, itemId: String, p: ScrubPreviews) {
        val d = dir(userId, itemId).also { it.mkdirs() }
        File(d, PREVIEWS).writeText(json.encodeToString(ScrubPreviews.serializer(), p))
    }

    fun scrubDescriptor(userId: String, itemId: String): ScrubPreviews? =
        runCatching { File(dir(userId, itemId), PREVIEWS).takeIf { it.isFile }?.let { Json { ignoreUnknownKeys = true }.decodeFromString(ScrubPreviews.serializer(), it.readText()) } }.getOrNull()

    fun hasScrubSheet(userId: String, itemId: String, sheet: Int): Boolean = sheetFile(dir(userId, itemId), sheet).let { it.isFile && it.length() > 0 }

    /** One sheet, written whole or not at all. A title deleted meanwhile has no folder, and is not recreated for a late sheet. */
    fun saveScrubSheet(userId: String, itemId: String, sheet: Int, bytes: ByteArray) {
        val d = dir(userId, itemId)
        if (!d.isDirectory) return
        val to = sheetFile(d, sheet)
        val tmp = File(d, to.name + ".part")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(to)) tmp.delete()
    }

    fun scrubSheetBytes(userId: String, itemId: String, sheet: Int): ByteArray? =
        runCatching { sheetFile(dir(userId, itemId), sheet).takeIf { it.isFile && it.length() > 0 }?.readBytes() }.getOrNull()

    /** The descriptor an offline play is handed: [scrubDescriptor] with its `url` naming the saved files, or null when no sheet was saved. */
    fun localScrubPreviews(userId: String, itemId: String): ScrubPreviews? {
        val p = scrubDescriptor(userId, itemId) ?: return null
        val d = dir(userId, itemId)
        if ((0 until sheetCountOf(p)).none { sheetFile(d, it).let { f -> f.isFile && f.length() > 0 } }) return null
        return p.copy(url = File(d, "scrub-{sheet}.jpg").toURI().toString().replace("%7Bsheet%7D", "{sheet}"))
    }

    private fun resolve(base: String, url: String) = if (url.startsWith("/")) base.trimEnd('/') + url else url

    /** Blocking (call on IO). A failure on any one file is skipped: a missing poster or subtitle must never fail a download. */
    fun save(userId: String, itemId: String, ticket: DownloadTicket, baseUrl: String) {
        val d = dir(userId, itemId).also { it.mkdirs() }
        runCatching { File(d, "item.json").writeText(ticket.item.toString()) }
        val index = ticket.subtitles.map { s ->
            SavedSubtitle(s.index, s.language, s.label, s.forced, s.isDefault, "sub-${s.index}.vtt")
        }
        runCatching { File(d, "subs.json").writeText(json.encodeToString(index)) }
        ticket.subtitles.forEach { s -> fetch(resolve(baseUrl, s.url), File(d, "sub-${s.index}.vtt")) }
        ticket.artwork.posterUrl?.let { fetch(resolve(baseUrl, it), File(d, "poster")) }
        ticket.artwork.backdropUrl?.let { fetch(resolve(baseUrl, it), File(d, "backdrop")) }
        ticket.artwork.stillUrl?.let { fetch(resolve(baseUrl, it), File(d, "still")) }
    }

    private fun fetch(url: String, to: File) {
        if (to.isFile && to.length() > 0) return
        runCatching {
            RaviloAppContext.okHttp.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return
                val tmp = File(to.parentFile, to.name + ".part")
                r.body?.byteStream()?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                tmp.renameTo(to)
            }
        }
    }

    @kotlinx.serialization.Serializable
    data class SavedSubtitle(
        val index: Int,
        val language: String?,
        val label: String?,
        val forced: Boolean,
        @kotlinx.serialization.SerialName("is_default") val isDefault: Boolean,
        val file: String,
    )
}
