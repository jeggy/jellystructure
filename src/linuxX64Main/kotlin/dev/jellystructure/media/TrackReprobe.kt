package dev.jellystructure.media

import dev.jellystructure.config.AppConfig
import dev.jellystructure.log.Logger
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.ProbeStamp
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.resolver.LanguageResolver
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.serialization.Serializable
import platform.posix.localtime_r
import platform.posix.time_t
import platform.posix.time_tVar
import platform.posix.tm

/*
 * DEB-8897 — a file replaced at the same path has its tracks read again.
 *
 * FR-1 a probe remembers the file it read ([ProbeStamp], taken before the probe by [FileProbe]); FR-2 the hourly pass
 * ([TrackReprobe.pass]) reads a changed file's tracks again; FR-3 a title from before this adopts or probes; FR-4 a changed
 * audio-language list is followed through the language cascade; FR-5 that run keeps what the operator wrote by hand
 * ([HandEdits]); FR-6 the track editor's line ([ProbeLine]); FR-7 the re-probe routes run the same function.
 */

/** The file operations a probe needs, injectable so a test can move a file's stamp under a probe. */
@OptIn(ExperimentalForeignApi::class)
class ProbeIo(
    val stat: (String) -> FileStamp? = { FileIntegrityService.stampOf(it) },
    val probe: suspend (String) -> ProbedTracks = { FfprobeRunner.probeChecked(it) },
    val nowSec: () -> Long = { platform.posix.time(null) },
)

/** What ffprobe answered: the tracks (sidecar subtitles included), whether it failed outright (no output, or output that did not parse), and the container's tags. */
class ProbedTracks(
    val tracks: List<Track>, val failed: Boolean,
    /** DEB-11095 (FR-1) — the container's own tags (`format.tags`), which the same `-show_format` output already holds. */
    val formatTags: Map<String, String> = emptyMap(),
)

/**
 * One probe of one file. [stamp] was taken before the probe started (FR-1); [held] is false when the file's stamp had moved by the time
 * the probe finished, so what was read may be half a file. [stamp] is null when the file is not there.
 */
class FileRead(val tracks: List<Track>, val stamp: ProbeStamp?, val failed: Boolean, val held: Boolean) {
    /** FR-2.2 — the pass stores a read only when the file existed, ffprobe answered and the file held still. */
    val storable: Boolean get() = stamp != null && !failed && held
}

object FileProbe {
    suspend fun read(path: String, io: ProbeIo = ProbeIo()): FileRead {
        val before = io.stat(path) ?: return FileRead(emptyList(), null, failed = true, held = false)
        val probed = io.probe(path)
        val after = io.stat(path)
        val held = after != null && after.size == before.size && after.mtime == before.mtime && after.inode == before.inode
        return FileRead(probed.tracks, ProbeStamp(before.size, before.mtime, before.inode, io.nowSec()), probed.failed, held)
    }

    /**
     * FR-1 — for a path that already probes its own way (the scan, a track edit's read-back, a job): the stamp to store with the tracks
     * it read. Taken **before** the probe, so call it before `FfprobeRunner.probe` and store what it returned beside the tracks.
     */
    fun stampBefore(path: String, io: ProbeIo = ProbeIo()): ProbeStamp? =
        io.stat(path)?.let { ProbeStamp(it.size, it.mtime, it.inode, io.nowSec()) }
}

/** The ordered languages of the audio tracks, top-down — the cascade's input (the constitution's *Language Resolution*, step 3). */
fun audioLanguages(tracks: List<Track>): List<String?> = tracks.filter { it.kind == TrackKind.AUDIO }.map { it.language }

fun issueCountOf(tracks: List<Track>): Int =
    tracks.count { (it.kind == TrackKind.AUDIO || it.kind == TrackKind.SUBTITLE) && it.language == null }

/** `eng → dan, eng, eng` — the history row's wording; an untagged track reads *und*. */
internal fun languagesText(langs: List<String?>): String = if (langs.isEmpty()) "none" else langs.joinToString(", ") { it ?: "und" }

/** A series' majority language: the vote on each episode's first audio track, as the scanner's `languageMix` branch counts it (FR-4.6). */
fun majorityLanguage(episodes: List<Episode>): String? {
    val votes = mutableMapOf<String, Int>()
    for (ep in episodes) {
        val lang = ep.tracks.firstOrNull { it.kind == TrackKind.AUDIO }?.language?.let { LanguageResolver.normalize(it) } ?: continue
        votes[lang] = (votes[lang] ?: 0) + 1
    }
    return votes.maxByOrNull { it.value }?.key
}

/** One file as the pass sees it: its path, the stamp its tracks were read at, whether FR-3 can adopt it, and the tracks stored for it. */
private data class FileView(val path: String, val stored: ProbeStamp?, val adoptable: Boolean, val tracks: List<Track>)

/** What the pass (or a Re-probe) stores for one file: the new stamp, and the tracks when it read them — null tracks is FR-3's *adopt*, which stores the stamp alone. */
class ReadFacts(val stamp: ProbeStamp, val tracks: List<Track>?)

/** One file's tracks changed under a title: [before] and [after] are the ordered audio languages (FR-4). */
data class ProbeChange(
    val itemId: String,
    val kind: MediaKind,
    val season: Int?,
    val epFilename: String?,
    val before: List<String?>,
    val after: List<String?>,
    /** The series' majority language before and after this write (a series only; null for a film). */
    val majorityBefore: String? = null,
    val majorityAfter: String? = null,
) {
    val languagesChanged: Boolean get() = before != after
    val noAudioLeft: Boolean get() = after.isEmpty() && before.isNotEmpty()
}

private fun Episode.withFacts(facts: ReadFacts): Episode {
    val tracks = facts.tracks
    return copy(
        tracks = tracks ?: this.tracks,
        issueCount = if (tracks != null) issueCountOf(tracks) else issueCount,
        fileSizeBytes = facts.stamp.size,
        probeStamp = facts.stamp,
        // FR-7 — `resolvedLanguage` is the language TMDB answered in. A read never sets it; only the fetch FR-4 starts does, or null when no audio is left.
        resolvedLanguage = if (tracks != null && tracks.none { it.kind == TrackKind.AUDIO }) null else resolvedLanguage,
    )
}

/**
 * The item with each file in [facts] (by path) recorded, and what changed in the audio languages; null when nothing in it is touched.
 * A file the item already holds this read of (same stamp, same tracks) is left alone, so a scan's write in between is not undone twice.
 * A change is recorded for a file that had a stamp (a real change, FR-2.4), or whose languages differ from what was stored (the stale probe).
 */
internal fun MediaItem.withFileFacts(facts: Map<String, ReadFacts>): Pair<MediaItem, List<ProbeChange>>? {
    fun already(stored: ProbeStamp?, storedTracks: List<Track>, f: ReadFacts): Boolean =
        stored != null && stored.describes(f.stamp) && stored.probedAt >= f.stamp.probedAt && (f.tracks == null || storedTracks == f.tracks)
    fun recorded(stored: ProbeStamp?, storedTracks: List<Track>, f: ReadFacts): Boolean =
        f.tracks != null && (stored != null || audioLanguages(storedTracks) != audioLanguages(f.tracks))

    if (kind == MediaKind.TV_SHOW) {
        val changes = mutableListOf<ProbeChange>()
        var touched = false
        val majorityBefore = majorityLanguage(episodes)
        val eps = episodes.map { ep ->
            val f = facts[ep.path]
            if (f == null || already(ep.probeStamp, ep.tracks, f)) ep
            else {
                touched = true
                if (recorded(ep.probeStamp, ep.tracks, f))
                    changes += ProbeChange(id, kind, ep.seasonNumber, ep.filename, audioLanguages(ep.tracks), audioLanguages(f.tracks!!), majorityBefore, null)
                ep.withFacts(f)
            }
        }
        if (!touched) return null
        val majorityAfter = majorityLanguage(eps)
        return copy(episodes = eps, issueCount = eps.sumOf { it.issueCount }) to changes.map { it.copy(majorityAfter = majorityAfter) }
    }
    val f = facts[path] ?: return null
    if (already(probeStamp, tracks, f)) return null
    val changes = if (recorded(probeStamp, tracks, f)) listOf(ProbeChange(id, kind, null, null, audioLanguages(tracks), audioLanguages(f.tracks!!))) else emptyList()
    val newTracks = f.tracks
    return copy(
        tracks = newTracks ?: tracks,
        issueCount = if (newTracks != null) issueCountOf(newTracks) else issueCount,
        fileSizeBytes = f.stamp.size,
        probeStamp = f.stamp,
        resolvedLanguage = if (newTracks != null && newTracks.none { it.kind == TrackKind.AUDIO }) null else resolvedLanguage,
    ) to changes
}

/** What a Re-probe answered: the tracks it read, and whether it already wrote the title's `tracks_reprobe` row (it does when the read is a change). */
class Reprobed(val tracks: List<Track>, val recorded: Boolean)

/** What the language cascade does about one title after a read: nothing to follow, follow it, or not follow it and why (FR-4). */
sealed interface LanguageFollow {
    data object Nothing : LanguageFollow
    data class Fetch(val seasons: List<Int>, val series: Boolean) : LanguageFollow
    data class NotFollowed(val reason: String) : LanguageFollow
}

/** The cascade's side of FR-4, so the pass can be tested without a TMDB: [blocked] says why a fetch will not run, [start] queues it as a background job. */
interface LanguageFollower {
    fun blocked(item: MediaItem, season: Int?, cfg: AppConfig): String?
    fun start(itemId: String, seasons: List<Int>, series: Boolean)
}

data class PassResult(val titles: Int, val adopted: Int, val probed: Int, val changes: Int, val millis: Long)

/**
 * FR-2, FR-3, FR-7 — the one function that reads files' tracks again: the hourly pass (every file the library knows), and a Re-probe
 * button (one file). It stats every file once, probes the ones whose stamp is not the stored one — one at a time, through the ffprobe slot —
 * and stores sizes, stamps and tracks in one transaction with one feed bump ([MediaStore.setFileFacts]).
 */
class TrackReprobe(
    private val store: MediaStore,
    private val history: MediaHistory,
    private val config: () -> AppConfig,
    private val io: ProbeIo = ProbeIo(),
    private val follower: LanguageFollower? = null,
) {
    /** `path|size|mtime|inode` already logged as a failed probe, so a file ffprobe cannot read is said once per stamp (FR-2.2). */
    private val failedLogged = HashSet<String>()

    /**
     * The pass over [paths] (null = every file the library knows). A file holding the stored stamp costs one `stat`; nothing else.
     * Never throws a probe failure: a file that cannot be read is left as it was and tried again on the next pass.
     */
    suspend fun pass(paths: Collection<String>? = null): PassResult {
        val started = kotlin.time.TimeSource.Monotonic.markNow()
        val wanted = paths?.toHashSet()
        val items = store.allItems()
        val stats = HashMap<String, FileStamp?>()
        fun stat(p: String): FileStamp? = stats.getOrPut(p) { io.stat(p) }
        // path → the holders' view of it: the stored stamp (null = none) and whether FR-3 can adopt it.
        val toProbe = LinkedHashSet<String>()
        val toAdopt = LinkedHashMap<String, ProbeStamp>()
        // DEB-10571 (FR-144-A3) — the files read again only to learn the cover-art flag: their history row says so, not "file changed".
        val flagRereads = HashSet<String>()
        for (item in items) {
            val files: List<FileView> =
                if (item.kind == MediaKind.TV_SHOW) item.episodes.map { FileView(it.path, it.probeStamp, false, it.tracks) }   // FR-3 — no timestamp proves an episode's probe: syncSeason(probeFiles = false) writes without one
                else listOf(FileView(item.path, item.probeStamp, item.tracks.isNotEmpty(), item.tracks))
            for ((p, stored, adoptable, storedTracks) in files) {
                if (wanted != null && p !in wanted) continue
                val now = stat(p) ?: continue   // FR-2.5 — a vanished file is the scan's
                val current = ProbeStamp(now.size, now.mtime, now.inode, io.nowSec())
                val unchanged = stored != null && stored.describes(current)
                when {
                    unchanged && TriageDetection.coverFlagUnread(storedTracks) -> { toProbe += p; flagRereads += p }
                    stored != null -> if (!stored.describes(current)) toProbe += p
                    // FR-3 — the last probe of this film's file is its `scannedAt`; later than the file's mtime, the tracks were read after it last changed.
                    adoptable && item.scannedAt > now.mtime -> toAdopt[p] = current.copy(probedAt = item.scannedAt)
                    else -> toProbe += p
                }
            }
        }
        toAdopt.keys.removeAll(toProbe)

        val facts = HashMap<String, ReadFacts>()
        for ((p, stamp) in toAdopt) facts[p] = ReadFacts(stamp, null)
        var probed = 0; var unsettled = 0
        for (p in toProbe) {
            val read = FileProbe.read(p, io)
            if (!read.storable) {
                unsettled++
                if (read.failed && read.stamp != null && failedLogged.add("$p|${read.stamp.size}|${read.stamp.mtime}|${read.stamp.inode}"))
                    Logger.warn("Tracks: ffprobe could not read $p; left as it was, tried again next pass", "media")
                continue
            }
            facts[p] = ReadFacts(read.stamp!!, read.tracks)
            probed++
        }
        val sizes = HashMap<String, Long>()
        for (item in items) {
            val files = if (item.kind == MediaKind.TV_SHOW) item.episodes.map { it.path } else listOf(item.path)
            for (p in files) if (wanted == null || p in wanted) stat(p)?.let { sizes[p] = it.size }
        }
        val written = store.setFileFacts(sizes, facts)
        val flagKeys = flagRereadKeys(items, flagRereads)
        if (written.changes.isNotEmpty()) afterWrite(written.changes, flagKeys)
        val millis = started.elapsedNow().inWholeMilliseconds
        if (toAdopt.isNotEmpty() || probed > 0 || unsettled > 0)
            Logger.info("Tracks: ${toAdopt.size} file(s) adopted, $probed read${if (unsettled > 0) ", $unsettled not settled (tried again next pass)" else ""}, ${written.changes.size} changed, ${millis} ms", "media")
        return PassResult(written.titles, toAdopt.size, probed, written.changes.size, millis)
    }

    /** The (item id, episode filename) of each file in [paths], as a [ProbeChange] names it (a film's filename is null). */
    private fun flagRereadKeys(items: List<MediaItem>, paths: Set<String>): Set<Pair<String, String?>> {
        if (paths.isEmpty()) return emptySet()
        val keys = HashSet<Pair<String, String?>>()
        for (item in items) {
            if (item.kind == MediaKind.TV_SHOW) item.episodes.filter { it.path in paths }.forEach { keys += item.id to it.filename }
            else if (item.path in paths) keys += item.id to null
        }
        return keys
    }

    /**
     * FR-7 — one file's Re-probe, through the pass's code. An explicit press stores what it read even when ffprobe answered nothing, so a
     * corrupt file's empty state still says why (phase 128); only a file that is not there stores nothing. Answers the tracks now stored.
     */
    suspend fun reprobeOne(path: String): Reprobed? {
        val read = FileProbe.read(path, io)
        val stamp = read.stamp ?: return null
        val written = store.setFileFacts(mapOf(path to stamp.size), mapOf(path to ReadFacts(stamp, read.tracks)))
        if (written.changes.isNotEmpty()) afterWrite(written.changes)
        return Reprobed(read.tracks, recorded = written.changes.isNotEmpty())
    }

    /** FR-2.4 and FR-4 — one `tracks_reprobe` row per title naming the languages before and after, then the cascade's follow-through. */
    private suspend fun afterWrite(changes: List<ProbeChange>, flagRereads: Set<Pair<String, String?>> = emptySet()) {
        val cfg = config()
        for ((itemId, own) in changes.groupBy { it.itemId }) {
            val item = store.get(itemId)
            val changed = own.filter { it.languagesChanged }
            val follow = if (item == null) LanguageFollow.Nothing else followFor(item, own, changed, cfg)
            val words = own.joinToString("; ") { c ->
                (c.epFilename?.let { "ep=$it " } ?: "") + "audio ${languagesText(c.before)} → ${languagesText(c.after)}"
            }
            val tail = when (follow) {
                LanguageFollow.Nothing -> if (changed.isEmpty()) "language unchanged" else "no metadata fetch"
                is LanguageFollow.Fetch -> "metadata fetched again in the new language"
                is LanguageFollow.NotFollowed -> "language change not followed: ${follow.reason}"
            }
            // DEB-10571 (FR-144-A3) — a title whose every read was the one-off read for the cover-art flag did not change on disk.
            val reason = if (own.all { (it.itemId to it.epFilename) in flagRereads }) "tracks read again for the cover-art flag" else "file changed"
            history.record(itemId, "tracks_reprobe", "reason=$reason; $words; $tail")
            if (follow is LanguageFollow.Fetch) follower?.start(itemId, follow.seasons, follow.series)
        }
    }

    internal fun followFor(item: MediaItem, own: List<ProbeChange>, changed: List<ProbeChange>, cfg: AppConfig): LanguageFollow {
        if (changed.isEmpty()) return LanguageFollow.Nothing
        // FR-4.4 — no audio left: `resolvedLanguage` is already null (withFileFacts); there is nothing to fetch in.
        if (changed.all { it.after.isEmpty() }) return LanguageFollow.Nothing
        if (!item.metadataLanguage.isNullOrBlank()) return LanguageFollow.NotFollowed("the title's metadata language is set by hand")
        val f = follower ?: return LanguageFollow.Nothing
        if (item.kind == MediaKind.TV_SHOW) {
            val seasons = changed.map { it.season ?: 0 }.distinct().sorted()
            f.blocked(item, seasons.first(), cfg)?.let { return LanguageFollow.NotFollowed(it) }
            val series = own.any { it.majorityBefore != it.majorityAfter }
            return LanguageFollow.Fetch(seasons, series)
        }
        f.blocked(item, null, cfg)?.let { return LanguageFollow.NotFollowed(it) }
        return LanguageFollow.Fetch(emptyList(), false)
    }
}

// ── FR-6 — the track editor's line ──────────────────────────────────────────────────────────────────────────

@Serializable
data class ProbeLineDto(val line: String, val changed: Boolean)

object ProbeLine {
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** FR-6 — the three lines. [file] is the file's stamp now (null when it cannot be read), [stored] the one its tracks were read at. */
    fun of(stored: ProbeStamp?, file: FileStamp?): ProbeLineDto = when {
        stored == null -> ProbeLineDto("Tracks read: not recorded", changed = false)
        file != null && !stored.describes(ProbeStamp(file.size, file.mtime, file.inode, 0)) ->
            ProbeLineDto("The file changed on ${day(file.mtime)} at ${time(file.mtime)}, after its tracks were read on ${day(stored.probedAt)}", changed = true)
        else -> ProbeLineDto("Tracks read ${day(stored.probedAt)}, ${time(stored.probedAt)}", changed = false)
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun parts(epochSec: Long): IntArray = memScoped {
        val t = alloc<time_tVar>().apply { value = epochSec.convert<time_t>() }
        val out = alloc<tm>()
        localtime_r(t.ptr, out.ptr)
        intArrayOf(out.tm_mday, out.tm_mon, out.tm_hour, out.tm_min)
    }

    private fun day(epochSec: Long): String = parts(epochSec).let { "${it[0]} ${MONTHS[it[1]]}" }
    private fun time(epochSec: Long): String = parts(epochSec).let { it[2].toString().padStart(2, '0') + ":" + it[3].toString().padStart(2, '0') }
}
