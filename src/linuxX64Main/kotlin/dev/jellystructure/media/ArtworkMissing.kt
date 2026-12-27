package dev.jellystructure.media

import dev.jellystructure.io.FileIo
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.tv.ArtworkMissingListDto
import dev.jellystructure.shared.tv.ArtworkMissingRowDto
import dev.jellystructure.shared.tv.ArtworkProblem
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.files.Path
import kotlin.concurrent.AtomicInt
import kotlin.math.abs

/**
 * DEB-10843 (DEB-10826 FR-12) — what `GET /api/media/health/artwork-missing` answers: every item whose poster, backdrop or logo is missing or whose
 * poster is the wrong shape, and every series with seasons that have no poster.
 *
 * It looks at files only. A picture's size comes from its header ([ImageHeader]) and is kept by file size and modification time, so a list of a whole
 * library reads each poster's first bytes once, and no image is decoded (FR-12.5). Home videos are listed (the home-video spec's A-4); this is a page the
 * admin opens, not the *attention* filter, the Triage dock or a sweep, none of which call it.
 */
class ArtworkMissing(
    private val artwork: ArtworkDownloader,
    private val stampOf: (String) -> FileStamp? = FileIntegrityService.Companion::stampOf,
    private val readHead: (String) -> ByteArray = { FileIo.readHead(Path(it), ImageHeader.HEAD_BYTES) },
) {
    private data class Kept(val size: Long, val mtime: Long, val dimensions: ImageHeader.Size?)

    private val lock = Mutex()
    private val kept = HashMap<String, Kept>()
    private val reads = AtomicInt(0)

    /** How many poster headers have been read from a file so far; a list that finds every poster unchanged adds none. */
    val headerReads: Int get() = reads.value

    /** [items] with a problem, home videos and unmatched items first and then by title (FR-12.4); `summary` leaves [ArtworkMissingListDto.items] empty. */
    suspend fun list(items: List<MediaItem>, summary: Boolean = false): ArtworkMissingListDto = lock.withLock {
        val seen = HashSet<String>()
        val rows = items.mapNotNull { row(it, seen) }
        kept.keys.retainAll(seen)
        val ordered = rows.sortedWith(compareBy({ if (it.kind == MediaKind.HOME_VIDEO.name || !it.tmdbMatched) 0 else 1 }, { it.title.lowercase() }, { it.mediaId }))
        ArtworkMissingListDto(ordered.size, if (summary) emptyList() else ordered)
    }

    private fun row(item: MediaItem, seen: MutableSet<String>): ArtworkMissingRowDto? {
        val problems = mutableListOf<String>()
        val poster = artwork.assetPath(item, "poster")?.let { it to stampOf(it) }
        when {
            poster?.second == null -> problems += ArtworkProblem.NO_POSTER
            !posterShaped(poster.first, poster.second!!, seen) -> problems += ArtworkProblem.POSTER_SHAPE
        }
        if (artwork.assetPath(item, "backdrop")?.let(stampOf) == null) problems += ArtworkProblem.NO_BACKDROP
        if (artwork.assetPath(item, "clearlogo")?.let(stampOf) == null) problems += ArtworkProblem.NO_LOGO
        val seasons = if (item.kind == MediaKind.TV_SHOW) {
            item.episodes.mapNotNull { it.seasonNumber }.distinct().sorted().filter { stampOf(artwork.seasonPosterPath(item, it)) == null }
        } else emptyList()
        if (seasons.isNotEmpty()) problems += ArtworkProblem.SEASONS_WITHOUT_POSTER
        if (problems.isEmpty()) return null
        return ArtworkMissingRowDto(item.id, item.kind.name, item.title, item.year, item.tmdbId != null, problems, seasons)
    }

    /** True unless the poster's header says its width ÷ height is more than 5 % off 2 : 3. A file whose size cannot be read is not called mis-shaped. */
    private fun posterShaped(path: String, stamp: FileStamp, seen: MutableSet<String>): Boolean {
        seen += path
        val hit = kept[path]?.takeIf { it.size == stamp.size && it.mtime == stamp.mtime }
        val size = if (hit != null) hit.dimensions else {
            reads.incrementAndGet()
            val read = runCatching { ImageHeader.sizeOf(readHead(path)) }.getOrNull()
            kept[path] = Kept(stamp.size, stamp.mtime, read)
            read
        }
        return size == null || isPosterShaped(size.width, size.height)
    }

    companion object {
        /** FR-12.2 — |width ÷ height − 2/3| ≤ 5 % of 2/3, in whole numbers: 20·|3w − 2h| ≤ 2h. */
        fun isPosterShaped(width: Int, height: Int): Boolean = 20L * abs(3L * width - 2L * height) <= 2L * height
    }
}
