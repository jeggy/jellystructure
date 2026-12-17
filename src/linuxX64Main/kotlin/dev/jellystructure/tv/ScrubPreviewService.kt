package dev.jellystructure.tv

import dev.jellystructure.OutboundHttp
import dev.jellystructure.auth.JellyfinTrickplayInfo
import dev.jellystructure.auth.jellyfinAuth
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.io.FileIo
import dev.jellystructure.log.Logger
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.contentType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * DEB-5849 (FR-3) — the media server's preview sheets (a grid of small frames per sheet, several sheets per title), fetched with
 * the server's own credential in a header and kept on disk under `$dataDir/artwork/previews`, so a viewer's app never holds a
 * media server credential and a second viewer's scrub is a file read.
 *
 * **Keyed on the file's own numbers.** The name carries item, media source, width, tile count and interval: a replaced file
 * makes new sheets with other numbers, so it never serves the old file's frames. **Bounded.** Past [capBytes] the oldest-written
 * sheets go, down to 80 %. **Only a real picture is kept:** an upstream error, an empty body or a non-image is answered with
 * nothing and never written.
 */
class ScrubPreviewService(
    dataDir: String,
    private val configStore: ConfigStore,
    private val capBytes: Long = 512L * 1024 * 1024,
) {
    private val http = OutboundHttp.client
    private val dir = "$dataDir/artwork/previews"
    private val lock = Mutex()
    private val index = LinkedHashMap<String, Long>()   // file name → bytes, oldest-write-first
    private var bytesHeld = 0L
    private var indexed = false

    /** The sheets' shape each ticket was made with, so a sheet request needs no media server round trip to know its count. */
    private val shapes = LinkedHashMap<String, JellyfinTrickplayInfo>()

    fun note(itemId: String, source: String, width: Int, info: JellyfinTrickplayInfo) {
        val key = "$itemId/$source/$width"
        shapes.remove(key)
        shapes[key] = info
        if (shapes.size > MAX_SHAPES) shapes.remove(shapes.keys.first())
    }

    fun known(itemId: String, source: String, width: Int): JellyfinTrickplayInfo? = shapes["$itemId/$source/$width"]

    /** Sheet [sheet] of the entry [info] describes, or null: past the last sheet (no media server call), an unsafe id, or nothing usable upstream. */
    suspend fun sheet(itemId: String, source: String, width: Int, sheet: Int, info: JellyfinTrickplayInfo): Pair<ByteArray, String>? {
        if (!safe(itemId) || !safe(source) || width <= 0 || sheet < 0) return null
        val perSheet = info.tileWidth * info.tileHeight
        if (perSheet <= 0 || info.thumbnailCount <= 0) return null
        if (sheet > (info.thumbnailCount - 1) / perSheet) return null
        val name = "$itemId-$source-$width-${info.thumbnailCount}-${info.interval}-$sheet.jpg"
        readCached(name)?.let { return it to JPEG }
        return OutboundHttp.withPermit {
            readCached(name)?.let { return@withPermit it to JPEG }
            val base = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
            val token = configStore.current.apiKeys.jellyfinToken
            if (base.isBlank() || token.isBlank()) return@withPermit null
            val resp = runCatching { http.get("$base/Videos/$itemId/Trickplay/$width/$sheet.jpg?MediaSourceId=$source") { jellyfinAuth(token) } }
                .getOrElse { Logger.warn("ScrubPreview: fetch failed item=$itemId source=$source sheet $sheet ($name) — ${it.message}", "tv-image"); return@withPermit null }
            val bytes = runCatching { resp.readRawBytes() }.getOrNull() ?: return@withPermit null
            val ct = resp.contentType()?.let { "${it.contentType}/${it.contentSubtype}" } ?: ""
            if (resp.status.value !in 200..299 || bytes.isEmpty() || !ct.startsWith("image/")) {
                // DEB-8858 (FR-7) — an upstream that answered but gave no picture is named with its item, so a report can be read off the log.
                Logger.warn("ScrubPreview: upstream gave no picture for item=$itemId source=$source sheet $sheet — HTTP ${resp.status.value}, ${bytes.size} bytes, '$ct'", "tv-image")
                return@withPermit null
            }
            store(name, bytes)
            bytes to ct
        }
    }

    // Ids come off a URL: nothing that could leave the cache directory, nothing a file name cannot hold.
    private fun safe(id: String) = id.isNotEmpty() && id.length <= 64 && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    private suspend fun readCached(name: String): ByteArray? {
        ensureIndexed()
        if (lock.withLock { name !in index }) return null
        return runCatching { FileIo.readBytes(Path("$dir/$name")) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private suspend fun ensureIndexed() = lock.withLock {
        if (indexed) return@withLock
        indexed = true
        runCatching { SystemFileSystem.createDirectories(Path(dir)) }
        for (p in runCatching { SystemFileSystem.list(Path(dir)) }.getOrDefault(emptyList()).filter { it.name.endsWith(".jpg") }.sortedBy { it.name }) {
            val size = SystemFileSystem.metadataOrNull(p)?.size ?: continue
            index[p.name] = size
            bytesHeld += size
        }
    }

    private suspend fun store(name: String, bytes: ByteArray) {
        ensureIndexed()
        val tmp = "$dir/$name.tmp"
        val written = runCatching {
            SystemFileSystem.sink(Path(tmp)).buffered().use { it.write(bytes, 0, bytes.size) }
            platform.posix.rename(tmp, "$dir/$name") == 0
        }.getOrDefault(false)
        if (!written) { Logger.warn("ScrubPreview: cache write failed $name", "tv-image"); return }
        val victims = lock.withLock {
            index.remove(name)?.let { bytesHeld -= it }
            index[name] = bytes.size.toLong()
            bytesHeld += bytes.size
            if (bytesHeld <= capBytes) return@withLock emptyList()
            val out = ArrayList<String>()
            val low = capBytes / 10 * 8
            val it = index.entries.iterator()
            while (bytesHeld > low && it.hasNext()) {
                val e = it.next()
                if (e.key == name) continue
                val (key, size) = e.key to e.value   // read before remove(): the entry is invalid after it
                it.remove()
                bytesHeld -= size
                out.add(key)
            }
            out
        }
        for (v in victims) runCatching { SystemFileSystem.delete(Path("$dir/$v"), false) }
    }

    /** Files and bytes held — for the tests. */
    internal suspend fun held(): Pair<Int, Long> { ensureIndexed(); return lock.withLock { index.size to bytesHeld } }

    private companion object {
        const val JPEG = "image/jpeg"
        const val MAX_SHAPES = 512
    }
}
