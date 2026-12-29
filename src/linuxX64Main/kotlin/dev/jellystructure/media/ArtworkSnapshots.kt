package dev.jellystructure.media

import dev.jellystructure.autofetch.FetchCommands
import dev.jellystructure.filefix.FileFixShell
import dev.jellystructure.filefix.PosixFileFixShell
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.nowEpochSec
import dev.jellystructure.ops.boundedOrNull
import dev.jellystructure.tv.secureHexId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import kotlin.random.Random

/** An answer the studio shows as it is: [status] is the HTTP status the route sends. */
class SnapshotRefused(val status: Int, message: String) : Exception(message)

@Serializable
data class SnapshotEnlarged(val factor: Double, val fromWidth: Int, val fromHeight: Int)

/**
 * One picture in the studio's token store (artwork studio FR-2.7). [at] and [episode] are set for a frame cut from the video; [source] is
 * `snapshot`, `poster`, `backdrop` or `upload`, which the studio's save records in the item's history (FR-5.4).
 */
@Serializable
data class SnapshotDto(
    val token: String,
    val at: Int? = null,
    val episode: String? = null,
    val width: Int,
    val height: Int,
    val source: String = "snapshot",
    val enlarged: SnapshotEnlarged? = null,
)

/** What the studio needs from ffmpeg, so the rules around it (tokens, gate, errors) are tested without a video. */
interface SnapshotTools {
    /** The runtime in seconds, or null when the file cannot be read. */
    suspend fun duration(path: String): Double?
    /** One frame at [atSec] at the source's resolution into [out]; false (and nothing at [out]) when it could not be cut, or was black and [rejectBlack]. */
    suspend fun cut(path: String, atSec: Int, out: String, rejectBlack: Boolean): Boolean
    suspend fun imageSize(path: String): Pair<Int, Int>?
    suspend fun toJpeg(src: String, out: String): Boolean
    suspend fun enlarge(src: String, out: String, factor: Double): Boolean
}

/**
 * ffmpeg and ffprobe at the lowest CPU priority and the lowest best-effort IO priority, never the idle class, and each run killed after
 * [RUN_CEILING_SEC] (FR-2.7, DEB-11494). The black check is [StillPick]'s, the one auto-fetch uses.
 */
class FfmpegSnapshotTools(private val shell: FileFixShell = PosixFileFixShell) : SnapshotTools {
    private fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"
    private val low = "timeout -k 2 $RUN_CEILING_SEC nice -n 19 ionice -c2 -n7"

    override suspend fun duration(path: String): Double? {
        val r = shell.run("$low ffprobe -v error -show_entries format=duration -of default=noprint_wrappers=1:nokey=1 ${q(path)} 2>&1")
        return if (r.ok) r.output.trim().toDoubleOrNull()?.takeIf { it > 0 } else null
    }

    override suspend fun cut(path: String, atSec: Int, out: String, rejectBlack: Boolean): Boolean =
        StillPick.cut(shell, FetchCommands.frame(path, atSec, out, maxWidth = null, lowIo = true, quality = 2, timeoutSec = RUN_CEILING_SEC), out, rejectBlack)

    override suspend fun imageSize(path: String): Pair<Int, Int>? {
        val r = shell.run("$low ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0:s=x ${q(path)} 2>&1")
        if (!r.ok) return null
        val parts = r.output.trim().lineSequence().firstOrNull()?.split('x') ?: return null
        val w = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
        val h = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: return null
        return if (w > 0 && h > 0) w to h else null
    }

    override suspend fun toJpeg(src: String, out: String): Boolean {
        val ok = shell.run("$low ffmpeg -nostdin -y -v error -i ${q(src)} -frames:v 1 -q:v 2 ${q(out)} 2>&1").ok && shell.exists(out)
        if (!ok) shell.remove(out)
        return ok
    }

    /** Lanczos, to even sizes so the JPEG's chroma stays whole. */
    override suspend fun enlarge(src: String, out: String, factor: Double): Boolean {
        val f = if (factor == 1.5) "1.5" else "2"
        val vf = "scale='trunc(iw*$f/2)*2':'trunc(ih*$f/2)*2':flags=lanczos"
        val ok = shell.run("$low ffmpeg -nostdin -y -v error -i ${q(src)} -vf \"$vf\" -frames:v 1 -q:v 2 ${q(out)} 2>&1").ok && shell.exists(out)
        if (!ok) shell.remove(out)
        return ok
    }

    companion object {
        /** One ffmpeg or ffprobe run of the studio is stopped after this many seconds; a stopped cut counts as a failed one (FR-2.7). */
        const val RUN_CEILING_SEC = 20
    }
}

/**
 * The artwork studio's token store and snapshot cutting (DEB-10841; studio FR-2, FR-13.2).
 *
 * A snapshot — a frame, the item's current poster or backdrop, or an upload — is one JPEG under [dir], which is under the data directory and
 * never the media folder, where Jellyfin could pick it up. It is named by an unguessable token and belongs to one item. A token is deleted after
 * [TTL_SEC], or when the studio saves ([discard]). The store is held in memory: a restart wipes the directory, and a token never outlives it.
 *
 * Nothing here logs a path or a title: a home video's frames, title and file name never leave the server (home-video spec A-3).
 */
class ArtworkSnapshots(
    private val dir: String,
    private val tools: SnapshotTools,
    private val now: () -> Long = ::nowEpochSec,
    private val random: Random = Random.Default,
    private val newToken: () -> String = ::secureHexId,
    private val requestCeilingMs: Long = REQUEST_CEILING_MS,
) {
    private class Meta(val itemId: String, val dto: SnapshotDto, val createdAt: Long)

    /** Two ffmpeg runs at a time, like `Screengrabber`, so a studio session never takes a frame from a playing viewer (Phase 178). */
    private val gate = Semaphore(2)
    private val lock = Mutex()
    private val metas = LinkedHashMap<String, Meta>()

    init {
        SystemFileSystem.createDirectories(Path(dir))
        for (f in SystemFileSystem.list(Path(dir))) runCatching { SystemFileSystem.delete(f) }
    }

    fun fileOf(token: String): String = "${dir.trimEnd('/')}/$token.jpg"

    /**
     * Cuts [count] frames (FR-2.1–2.3), or the one at [at] (FR-2.4). It answers within [requestCeilingMs] with the frames cut so far; with none it
     * is a `502` with [SLOW_READ] (FR-2.7, DEB-11494). A cut still running at the ceiling is cancelled, and is killed by its own run ceiling.
     */
    suspend fun cutSnapshots(item: MediaItem, count: Int, exclude: List<Int>, at: Int?, episode: String?, season: Int?): List<SnapshotDto> {
        sweep()
        val sources = sourcesOf(item, season)
        if (sources.isEmpty()) throw SnapshotRefused(404, "This title has no video file.")
        val out = ArrayList<SnapshotDto>()
        val finished = boundedOrNull(requestCeilingMs, "artwork studio cut") {
            if (at != null) out += cutAt(item, sources, at, episode) else cutSpread(item, sources, count, exclude, out)
            true
        }
        if (out.isEmpty()) throw SnapshotRefused(502, if (finished == null) SLOW_READ else "No frame could be cut from this video.")
        return out
    }

    /** Fills [out] frame by frame, so a request that runs out of time still has what was cut. */
    private suspend fun cutSpread(item: MediaItem, sources: List<Src>, count: Int, exclude: List<Int>, out: MutableList<SnapshotDto>) {
        val n = count.coerceIn(1, MAX_COUNT)
        val rnd = if (exclude.isEmpty()) null else random
        val plan = spreadEpisodes(sources.size, n, if (rnd == null) null else random)
        var deficit = 0
        val used = HashSet<Int>()
        for ((idx, quota) in plan) {
            used += idx
            val before = out.size
            cutFrom(item, sources[idx], quota, exclude, rnd, out)
            deficit += quota - (out.size - before)
        }
        // An unreadable or all-black episode leaves its share to the others; a film has no others.
        for (idx in sources.indices) {
            if (deficit <= 0) break
            if (idx in used) continue
            val before = out.size
            cutFrom(item, sources[idx], minOf(deficit, maxOf(1, n / plan.size)), exclude, rnd, out)
            deficit -= out.size - before
        }
    }

    private suspend fun cutAt(item: MediaItem, sources: List<Src>, at: Int, episode: String?): SnapshotDto {
        if (at < 0) throw SnapshotRefused(400, "The moment cannot be before the start.")
        val src = if (item.kind == MediaKind.TV_SHOW) {
            if (episode.isNullOrBlank()) throw SnapshotRefused(400, "Pick an episode for this moment.")
            sources.firstOrNull { it.episode == episode } ?: throw SnapshotRefused(400, "That episode is not in this series.")
        } else sources.first()
        val duration = tools.duration(src.path) ?: throw SnapshotRefused(502, "This video could not be read.")
        if (at > duration) throw SnapshotRefused(400, "That is past the end of the video, which runs ${clock(duration.toInt())}.")
        val token = newToken()
        // The admin chose this moment, so it is cut as asked, black or not (FR-2.4 refuses only a moment past the runtime).
        val ok = gate.withPermit { tools.cut(src.path, at, fileOf(token), rejectBlack = false) }
        if (!ok) throw SnapshotRefused(502, "No frame could be cut at that moment.")
        return register(item.id, token, at, src.episode, "snapshot") ?: throw SnapshotRefused(502, "No frame could be cut at that moment.")
    }

    private suspend fun cutFrom(item: MediaItem, src: Src, quota: Int, exclude: List<Int>, rnd: Random?, out: MutableList<SnapshotDto>) {
        val duration = tools.duration(src.path) ?: return
        val tokens = List(quota) { newToken() }
        try {
            // Each kept frame goes into [out] the moment it is cut, so the request's ceiling answers with it.
            StillPick.pick(quota, duration, exclude, rnd) { at, slot ->
                val cut = gate.withPermit { tools.cut(src.path, at, fileOf(tokens[slot]), rejectBlack = true) }
                val dto = if (cut) register(item.id, tokens[slot], at, src.episode, "snapshot") else null
                if (dto != null) out += dto
                dto != null
            }
        } finally {
            // A rejected nudge, or a cut the ceiling cancelled, leaves a file no token names.
            val kept = out.mapTo(HashSet()) { it.token }
            for (t in tokens) if (t !in kept) removeFile(fileOf(t))
        }
    }

    /** The item's current poster or backdrop, or an upload, as [bytes] into a token (FR-2.5); [at] and [episode] are kept for a recipe's source picture coming back (DEB-10842, FR-14.2). Only a JPEG, PNG or WebP by its signature (FR-192-1) is taken; [source] is `poster`, `backdrop` or `upload`. */
    suspend fun ingest(item: MediaItem, bytes: ByteArray, source: String, at: Int? = null, episode: String? = null): SnapshotDto {
        sweep()
        if (bytes.size > MAX_UPLOAD) throw SnapshotRefused(413, "That picture is larger than ${MAX_UPLOAD / 1_000_000} MB.")
        val kind = sniffImageSignature(bytes)
        if (kind != SniffedImage.JPEG && kind != SniffedImage.PNG && kind != SniffedImage.WEBP) throw SnapshotRefused(400, "That is not a JPEG, PNG or WebP picture.")
        val token = newToken()
        val jpg = fileOf(token)
        if (kind == SniffedImage.JPEG) writeFile(jpg, bytes) else {
            val raw = "$jpg.src"
            writeFile(raw, bytes)
            val ok = gate.withPermit { tools.toJpeg(raw, jpg) }
            removeFile(raw)
            if (!ok) { removeFile(jpg); throw SnapshotRefused(400, "That picture could not be read.") }
        }
        return register(item.id, token, at, episode, source) ?: throw SnapshotRefused(400, "That picture could not be read.")
    }

    /** The token's JPEG for [itemId], or null once it expired, was discarded, or belongs to another item. */
    suspend fun read(itemId: String, token: String): ByteArray? {
        sweep()
        if (meta(itemId, token) == null) return null
        return readFile(fileOf(token))
    }

    /** DEB-10842 (studio FR-5.4, FR-14.1) — what [token] is (its moment, episode, source and any enlargement), or null once it is gone or is another item's. */
    suspend fun describe(itemId: String, token: String): SnapshotDto? {
        sweep()
        return meta(itemId, token)?.dto
    }

    /**
     * FR-13.2 — [token] enlarged by [factor] (1.5 or 2) with Lanczos into a new token. Only a picture below the minimum of [target]
     * (`poster` 1000 × 1500, `backdrop` 1920 × 1080; with no target, below either) is enlarged, and never past [MAX_SIDE] a side.
     */
    suspend fun enlarge(itemId: String, token: String, factor: Double, target: String?): SnapshotDto {
        sweep()
        if (factor != 1.5 && factor != 2.0) throw SnapshotRefused(400, "factor must be 1.5 or 2.")
        val src = meta(itemId, token) ?: throw SnapshotRefused(404, "That picture is gone; make it again.")
        val w = src.dto.width
        val h = src.dto.height
        val big = when (target) {
            "poster" -> w >= 1000 && h >= 1500
            "backdrop" -> w >= 1920 && h >= 1080
            null, "" -> w >= 1920 && h >= 1500
            else -> throw SnapshotRefused(400, "target must be poster or backdrop.")
        }
        if (big) throw SnapshotRefused(400, "That picture is already large enough.")
        if (w * factor > MAX_SIDE || h * factor > MAX_SIDE) throw SnapshotRefused(400, "That would be larger than $MAX_SIDE pixels a side.")
        val out = newToken()
        if (!gate.withPermit { tools.enlarge(fileOf(token), fileOf(out), factor) }) { removeFile(fileOf(out)); throw SnapshotRefused(502, "The picture could not be enlarged.") }
        val from = src.dto.enlarged
        val enlarged = SnapshotEnlarged((from?.factor ?: 1.0) * factor, from?.fromWidth ?: w, from?.fromHeight ?: h)
        return register(itemId, out, src.dto.at, src.dto.episode, src.dto.source, enlarged) ?: throw SnapshotRefused(502, "The picture could not be enlarged.")
    }

    /** The studio saved (or closed): every token of [itemId] goes. */
    suspend fun discard(itemId: String) {
        val gone = lock.withLock { metas.filterValues { it.itemId == itemId }.keys.toList().also { it.forEach(metas::remove) } }
        gone.forEach { removeFile(fileOf(it)) }
    }

    /** Deletes what is older than [TTL_SEC]. Called on every use and on a timer. */
    suspend fun sweep() {
        val cutoff = now() - TTL_SEC
        val gone = lock.withLock { metas.filterValues { it.createdAt <= cutoff }.keys.toList().also { it.forEach(metas::remove) } }
        gone.forEach { removeFile(fileOf(it)) }
    }

    private suspend fun meta(itemId: String, token: String): Meta? =
        if (!TOKEN.matches(token)) null else lock.withLock { metas[token]?.takeIf { it.itemId == itemId && it.createdAt > now() - TTL_SEC } }

    /** Reads the cut file's size and records it; null (and the file gone) when it is not a picture. */
    private suspend fun register(itemId: String, token: String, at: Int?, episode: String?, source: String, enlarged: SnapshotEnlarged? = null): SnapshotDto? {
        val size = tools.imageSize(fileOf(token))
        if (size == null) { removeFile(fileOf(token)); return null }
        val dto = SnapshotDto(token, at, episode, size.first, size.second, source, enlarged)
        val evicted = lock.withLock {
            metas[token] = Meta(itemId, dto, now())
            val over = metas.keys.toList().dropLast(MAX_TOKENS)
            over.forEach(metas::remove)
            over
        }
        evicted.forEach { removeFile(fileOf(it)) }
        return dto
    }

    private class Src(val path: String, val episode: String?)

    /** A film, music video or home video has its one file; a series its episodes in order, or one season's. */
    private fun sourcesOf(item: MediaItem, season: Int?): List<Src> = when (item.kind) {
        MediaKind.TV_SHOW -> item.episodes
            .filter { it.path.isNotBlank() && (season == null || it.seasonNumber == season) }
            .distinctBy { it.path }
            .sortedWith(compareBy({ it.seasonNumber ?: Int.MAX_VALUE }, { it.episodeNumber ?: Int.MAX_VALUE }, { it.filename }))
            .map { Src(it.path, it.filename) }
        else -> if (item.path.isBlank()) emptyList() else listOf(Src(item.path, null))
    }

    private fun clock(sec: Int): String = if (sec >= 3600) "${sec / 3600}:${(sec / 60 % 60).toString().padStart(2, '0')}:${(sec % 60).toString().padStart(2, '0')}" else "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"

    private fun writeFile(path: String, bytes: ByteArray) {
        SystemFileSystem.sink(Path(path)).buffered().use { it.write(bytes, 0, bytes.size); it.flush() }
    }

    private fun readFile(path: String): ByteArray? =
        runCatching { SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() } }.getOrNull()

    private fun removeFile(path: String) { runCatching { if (SystemFileSystem.exists(Path(path))) SystemFileSystem.delete(Path(path)) } }

    companion object {
        const val TTL_SEC = 3600L
        const val MAX_COUNT = 12
        const val MAX_TOKENS = 150
        const val MAX_UPLOAD = 30_000_000
        const val MAX_SIDE = 8192
        const val REQUEST_CEILING_MS = 60_000L
        const val SLOW_READ = "The video is slow to read right now. Try again in a minute."
        private val TOKEN = Regex("[A-Za-z0-9_-]{1,64}")

        /**
         * FR-2.1 — which of [n] episodes the [count] frames come from, and how many from each: [count] episodes spread across the series (or
         * all of them when it has fewer), one frame each, the extra frames to the first. With [random], each pick is random within its stretch of
         * the series, so *More snapshots* shows other episodes.
         */
        internal fun spreadEpisodes(n: Int, count: Int, random: Random?): List<Pair<Int, Int>> {
            val m = minOf(count, n)
            return (0 until m).map { i ->
                val a = i * n / m
                val b = (i + 1) * n / m
                val idx = if (random == null) (2 * i + 1) * n / (2 * m) else a + random.nextInt(maxOf(1, b - a))
                idx to (count / m + if (i < count % m) 1 else 0)
            }
        }
    }
}
