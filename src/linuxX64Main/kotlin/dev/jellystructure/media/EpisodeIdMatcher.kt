package dev.jellystructure.media

import dev.jellystructure.auth.JellyfinEpisodeItem
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem

/**
 * R346 (FR-R346-7, DEB-6831) — a file Jellyfin has is matched within minutes.
 *
 * A scan builds a series' episodes from the files on disk and takes each Jellyfin id from Jellyfin's episode list *at that
 * moment* (`Scanner.scanSeries`, R82; season and episode, then path, Phase 152). A file Jellyfin lists 50–60 s after it was
 * placed therefore has no id until the next thing rescans the series. Every [EVERY_MS] this asks Jellyfin once for each
 * series that has such an episode and fills in the id by the scan's own rules, and **changes nothing else**: no probe, no
 * TMDB, no NFO.
 *
 * It re-derives everything it does, FR-314-21's *asserted, never remembered*: the store is reread on every tick and there is no
 * queue, so an episode removed or rescanned in between needs no cleanup, and a series with no unmatched episode costs no
 * request. The two things it says once — the notice at [NOTICE_AFTER_SEC] and the warning at [WARN_AFTER_SEC] — are derived from
 * the title's own history, which is also what survives a restart; an unmatched file's age is its episode's `createdAt`.
 *
 * Which episodes count as unmatched: one with a season and an episode number, whose file is on disk, that is not the redundant
 * copy in a [DuplicateEpisodes] group. A copy has its id cleared on purpose (one id, one file), and a file with no numbering has no
 * key to find in Jellyfin's list — asking for either every two minutes forever would only be noise.
 */
class EpisodeIdMatcher(
    /** Every stored series that Jellyfin knows by id and whose library is not kept out of matching. */
    private val series: suspend () -> List<MediaItem>,
    /** The row as stored *now*: a scan may have rewritten it while Jellyfin was being asked. */
    private val reread: suspend (String) -> MediaItem?,
    /** Jellyfin's episode list for one series; empty when Jellyfin is not configured or did not answer. */
    private val jellyfinEpisodes: suspend (String) -> List<JellyfinEpisodeItem>,
    /** A local file path in Jellyfin's own view of it (the library prefix mapping). */
    private val jellyfinView: (String) -> String,
    private val onDisk: (String) -> Boolean,
    /** Writes the row back as it is, nothing else touched. */
    private val save: suspend (MediaItem) -> Unit,
    /** `POST /Library/Media/Updated` with `Created` for one path in Jellyfin's view; true when Jellyfin took it. */
    private val tellJellyfin: suspend (String) -> Boolean,
    private val history: (mediaId: String) -> List<String>,
    private val record: (mediaId: String, text: String) -> Unit,
    private val warn: suspend (mediaId: String, text: String) -> Unit,
    private val nowSec: () -> Long,
) {
    /** One pass. Returns how many ids it filled in (0 is the normal, quiet answer). */
    suspend fun tick(): Int {
        var filled = 0
        for (item in series()) {
            val pending = unmatched(item)
            if (pending.isEmpty()) continue
            val jfId = item.jellyfinId ?: continue
            val meta = jellyfinEpisodes(jfId)
            val fresh = reread(item.id) ?: continue
            val bySeasonEp = bySeasonEpDeterministic(meta)
            val byPath = meta.mapNotNull { e -> e.path?.let { it to e } }.toMap()
            val extras = DuplicateEpisodes.extraIndices(fresh.episodes)
            var n = 0
            val episodes = fresh.episodes.mapIndexed { i, ep ->
                if (!isCandidate(ep) || i in extras) return@mapIndexed ep
                // The scan's own rules: season and episode first, then the path in Jellyfin's view (Phase 152).
                val hit = bySeasonEp[ep.seasonNumber!! to ep.episodeNumber!!] ?: byPath[jellyfinView(ep.path)]
                if (hit == null) ep else { n++; ep.copy(jellyfinId = hit.id) }
            }
            if (n > 0) {
                save(fresh.copy(episodes = episodes))
                filled += n
            }
            // What is still unmatched after the fill is what ages.
            val still = unmatched(fresh.copy(episodes = episodes))
            for ((path, parts) in still.groupBy { it.path }) age(fresh, path, parts)
        }
        return filled
    }

    private fun isCandidate(ep: Episode) =
        ep.jellyfinId.isNullOrBlank() && ep.seasonNumber != null && ep.episodeNumber != null && onDisk(ep.path)

    private fun unmatched(item: MediaItem): List<Episode> {
        if (item.jellyfinId.isNullOrBlank()) return emptyList()
        val extras = DuplicateEpisodes.extraIndices(item.episodes)
        return item.episodes.filterIndexed { i, ep -> i !in extras && isCandidate(ep) }
    }

    /** The notice at [NOTICE_AFTER_SEC] and the warning at [WARN_AFTER_SEC], each once per file; an unknown age says nothing. */
    private suspend fun age(item: MediaItem, path: String, parts: List<Episode>) {
        val since = parts.mapNotNull { it.createdAt }.minOrNull() ?: return
        val unmatchedFor = nowSec() - since
        if (unmatchedFor < NOTICE_AFTER_SEC) return
        val name = path.substringAfterLast('/')
        val said = history(item.id)
        val noticeText = NOTICE_PREFIX + name
        if (noticeText !in said && tellJellyfin(jellyfinView(path))) record(item.id, noticeText)
        val warnText = WARN_PREFIX + name
        if (unmatchedFor >= WARN_AFTER_SEC && warnText !in said) {
            record(item.id, warnText)
            warn(item.id, "${item.title}: $name has been on disk for over an hour and Jellyfin still has no item for it.")
        }
    }

    companion object {
        const val EVERY_MS = 2 * 60 * 1000L
        const val NOTICE_AFTER_SEC = 15 * 60L
        const val WARN_AFTER_SEC = 60 * 60L
        const val HISTORY_ACTION = "jellyfin_unmatched"
        const val NOTICE_PREFIX = "Jellyfin was told again, by path, about "
        const val WARN_PREFIX = "Jellyfin still has no item for "
    }
}
