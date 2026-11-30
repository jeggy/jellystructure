package dev.jellystructure.media

import dev.jellystructure.arr.ArrEpisode
import dev.jellystructure.arr.ArrEpisodeFile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// DEB-6379 (FR-1) — a daily release is named for its day. Year 19xx/20xx, month 01-12, day 01-31, joined by one of
// `.` `-` `_` or a space, and no digit directly before the year or after the day, so `1080p`, `x264`, `H.264` and
// `5.1` can never read as one.
private val AIR_DATE_RE = Regex("""(?:^|\D)((?:19|20)\d{2})[. _\-](0[1-9]|1[0-2])[. _\-](0[1-9]|[12]\d|3[01])(?:\D|$)""")

/** The `yyyy-MM-dd` air date a filename carries, or null. Only the filename is read, never a folder. */
internal fun parseAirDate(path: String): String? {
    val m = AIR_DATE_RE.find(path.substringAfterLast('/')) ?: return null
    return "${m.groupValues[1]}-${m.groupValues[2]}-${m.groupValues[3]}"
}

private val ONLY_DATE_RE = Regex("""\d{4}[. _\-]\d{2}[. _\-]\d{2}""")

/** One episode from a source that numbers by air date. */
internal data class DatedEpisode(
    val season: Int,
    val episode: Int,
    val airDate: String,
    val title: String? = null,
    val overview: String? = null,
)

internal enum class NumberingSource { TMDB, SONARR }

/** The season/episode a date-named file resolved to, and which source numbered it (Sonarr's are TheTVDB's). */
internal data class DateNumbering(val episode: DatedEpisode, val source: NumberingSource) {
    val season: Int get() = episode.season
    val number: Int get() = episode.episode
}

/** FR-4 — a Sonarr title that is empty, `TBA`, or only a date is no title; nothing is made up in its place. */
internal fun usableTitle(raw: String?): String? {
    val t = raw?.trim().orEmpty()
    if (t.isEmpty() || t.equals("TBA", ignoreCase = true) || t.equals("TBD", ignoreCase = true)) return null
    if (ONLY_DATE_RE.matches(t)) return null
    return t
}

/** Sonarr's episode list for one series, indexed for the two ways a file finds its episode. */
internal class SonarrEpisodes(episodes: List<ArrEpisode>, files: List<ArrEpisodeFile>) {
    private val dated: List<DatedEpisode> = episodes.mapNotNull { e ->
        val date = (e.airDate ?: e.airDateUtc?.take(10))?.takeIf { it.length == 10 } ?: return@mapNotNull null
        DatedEpisode(e.seasonNumber, e.episodeNumber, date, usableTitle(e.title), e.overview?.takeIf { it.isNotBlank() })
    }
    private val byDate: Map<String, List<DatedEpisode>> = dated.groupBy { it.airDate }
    private val byFileName: Map<String, DatedEpisode> = run {
        val episodeOfFile = episodes.filter { it.episodeFileId > 0 }.groupBy { it.episodeFileId }
        buildMap {
            for (f in files) {
                val name = (f.relativePath ?: f.path)?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: continue
                val e = episodeOfFile[f.id]?.minByOrNull { it.episodeNumber } ?: continue
                val date = (e.airDate ?: e.airDateUtc?.take(10)).orEmpty()
                put(name, DatedEpisode(e.seasonNumber, e.episodeNumber, date, usableTitle(e.title), e.overview?.takeIf { it.isNotBlank() }))
            }
        }
    }

    fun forFile(fileName: String): DatedEpisode? = byFileName[fileName]
    /** Exactly one episode on [airDate], or null: two on one date is not a guess to make. */
    fun forDate(airDate: String): DatedEpisode? = byDate[airDate]?.singleOrNull()
}

/**
 * DEB-6379 — numbers a file that no filename rule and no Jellyfin number numbered. [tmdb] and [sonarr] are
 * fetched lazily, once, and only when a file asks (FR-5): a series whose files all carry `SxxEyy` never calls them.
 */
internal class DateNamedEpisodes(
    private val tmdb: suspend () -> List<DatedEpisode>,
    private val sonarr: suspend () -> SonarrEpisodes?,
) {
    private val lock = Mutex()
    private var tmdbList: List<DatedEpisode>? = null
    private var sonarrList: SonarrEpisodes? = null
    private var sonarrLoaded = false

    private suspend fun tmdbEpisodes(): List<DatedEpisode> = lock.withLock { tmdbList ?: tmdb().also { tmdbList = it } }
    private suspend fun sonarrEpisodes(): SonarrEpisodes? = lock.withLock {
        if (!sonarrLoaded) { sonarrList = sonarr(); sonarrLoaded = true }
        sonarrList
    }

    suspend fun resolve(path: String): DateNumbering? {
        val fileName = path.substringAfterLast('/')
        val date = parseAirDate(fileName)
        if (date != null) {
            tmdbEpisodes().filter { it.airDate == date }.singleOrNull()?.let { return DateNumbering(it, NumberingSource.TMDB) }
        }
        val s = sonarrEpisodes() ?: return null
        val hit = s.forFile(fileName) ?: date?.let { s.forDate(it) } ?: return null
        return DateNumbering(hit, NumberingSource.SONARR)
    }
}
