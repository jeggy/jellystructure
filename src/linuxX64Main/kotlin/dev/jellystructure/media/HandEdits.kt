package dev.jellystructure.media

import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.RecordedSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * DEB-8897 (FR-5), DEB-8901 (FR-1.1) — the fields of a film or series that `PATCH /api/media/{id}/metadata` can set, so a refresh can tell which the operator wrote.
 * Tags are not one (amendment, DEB-8901): non-JS tags are sourced externally on every path (constitution rule 6) and JS tags survive as always.
 * [key] is the name a new `metadata_edit` row stores in its snapshot's `changed` list (DEB-8901 FR-2.1).
 */
enum class HandField(val key: String) {
    TITLE("title"), OVERVIEW("overview"), YEAR("year"), ORIGINAL_TITLE("originalTitle"), DIRECTOR("director"), STUDIO("studio"), NETWORK("network"), GENRES("genres"),
    /** DEB-11095 (DEB-11072 FR-2) — a home video's recorded date and, with it, its year. Kept only while the stored date is the owner's: clearing it hands the next scan the resolution again. */
    RECORDED("recorded");
    companion object { fun ofKey(key: String): HandField? = entries.firstOrNull { it.key == key } }
}

/** DEB-8901 (FR-4) — the two fields of an episode that its metadata PATCH can set. */
enum class EpisodeField(val key: String) {
    TITLE("title"), OVERVIEW("overview");
    companion object { fun ofKey(key: String): EpisodeField? = entries.firstOrNull { it.key == key } }
}

/**
 * The before-snapshot the metadata route records (`MediaRoutes.kt`, `metadata_edit`); read leniently, a missing field is the default.
 * [changed] (DEB-8901 FR-2.1) names the fields the edit altered, by [HandField.key]; null on a row from before that release.
 */
@Serializable
private data class EditSnap(
    val title: String = "", val overview: String? = null, val year: Int? = null, val originalTitle: String? = null,
    val director: String? = null, val studio: String? = null, val network: String? = null,
    val tags: List<String> = emptyList(), val genres: List<String> = emptyList(),
    val recorded: String? = null, val recordedSource: String? = null,   // DEB-11095: a home video's; null on every other kind and on a row from before
    val changed: List<String>? = null,
) {
    fun differsFrom(o: EditSnap): Set<HandField> = buildSet {
        if (title != o.title) add(HandField.TITLE)
        if (overview != o.overview) add(HandField.OVERVIEW)
        if (year != o.year) add(HandField.YEAR)
        if (originalTitle != o.originalTitle) add(HandField.ORIGINAL_TITLE)
        if (director != o.director) add(HandField.DIRECTOR)
        if (studio != o.studio) add(HandField.STUDIO)
        if (network != o.network) add(HandField.NETWORK)
        if (genres != o.genres) add(HandField.GENRES)
        if (recorded != o.recorded || recordedSource != o.recordedSource) add(HandField.RECORDED)
    }

    companion object {
        fun of(i: MediaItem) = EditSnap(i.title, i.overview, i.year, i.originalTitle, i.director, i.studio, i.network, i.tags, i.genres, i.recorded, i.recordedSource)
    }
}

/** DEB-8901 (FR-4.1) — the before-snapshot an `episode_meta_edit` row stores: the episode's filename, its title and overview before the edit, and what the edit changed. */
@Serializable
data class EpisodeEditSnap(val filename: String, val title: String? = null, val overview: String? = null, val changed: List<String> = emptyList())

/**
 * DEB-8897 (FR-5), DEB-8901 (FR-1) — what the operator wrote by hand and a refresh keeps. [fields] are a film's or series' hand-edited fields,
 * [episodes] the fields of each hand-edited episode by filename. [was] is the title as it stood before the write; [apply] puts those values back
 * onto what the refresh wrote.
 */
class KeepEdits(private val was: MediaItem, val fields: Set<HandField>, val episodes: Map<String, Set<EpisodeField>>) {
    val isEmpty: Boolean get() = fields.isEmpty() && episodes.isEmpty()

    fun apply(fresh: MediaItem): MediaItem {
        var out = fresh
        for (f in fields) out = when (f) {
            HandField.TITLE -> out.copy(title = was.title)
            HandField.OVERVIEW -> out.copy(overview = was.overview)
            // A home video's year is its recorded year (DEB-11095), so RECORDED owns it.
            HandField.YEAR -> if (out.kind == MediaKind.HOME_VIDEO) out else out.copy(year = was.year)
            HandField.ORIGINAL_TITLE -> out.copy(originalTitle = was.originalTitle)
            HandField.DIRECTOR -> out.copy(director = was.director)
            HandField.STUDIO -> out.copy(studio = was.studio)
            HandField.NETWORK -> out.copy(network = was.network)
            HandField.GENRES -> out.copy(genres = was.genres)
            HandField.RECORDED ->
                if (out.kind == MediaKind.HOME_VIDEO && was.recordedSource == RecordedSource.OWNER.key && was.recorded != null)
                    out.copy(recorded = was.recorded, recordedSource = was.recordedSource, year = was.recorded.take(4).toInt())
                else out
        }
        if (episodes.isNotEmpty()) out = out.copy(episodes = out.episodes.map { ep ->
            val kept = episodes[ep.filename] ?: return@map ep
            val w = was.episodes.firstOrNull { it.filename == ep.filename && it.episodeNumber == ep.episodeNumber } ?: return@map ep
            var e = ep
            if (EpisodeField.TITLE in kept) e = e.copy(title = w.title)
            if (EpisodeField.OVERVIEW in kept) e = e.copy(overview = w.overview)
            e
        })
        return out
    }

    /** DEB-8901 (FR-6.5) — the names of what [apply] changed on [fresh], for the one log line: `title, overview`, an episode's as `ep <filename> title`. */
    fun keptOf(fresh: MediaItem): List<String> {
        val kept = apply(fresh)
        return buildList {
            for (f in HandField.entries) if (f in fields && fieldOf(f, kept) != fieldOf(f, fresh)) add(f.key)
            for (ep in kept.episodes) {
                val before = fresh.episodes.firstOrNull { it.filename == ep.filename } ?: continue
                if (ep.title != before.title) add("ep ${ep.filename} title")
                if (ep.overview != before.overview) add("ep ${ep.filename} overview")
            }
        }
    }

    private fun fieldOf(f: HandField, i: MediaItem): Any? = when (f) {
        HandField.TITLE -> i.title; HandField.OVERVIEW -> i.overview; HandField.YEAR -> i.year; HandField.ORIGINAL_TITLE -> i.originalTitle
        HandField.DIRECTOR -> i.director; HandField.STUDIO -> i.studio; HandField.NETWORK -> i.network; HandField.GENRES -> i.genres
        HandField.RECORDED -> i.recorded to i.recordedSource
    }
}

object HandEdits {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** The history actions that carry a hand edit (FR-6.3: the store keeps the ids of titles that have one). */
    val EDIT_ACTIONS = listOf("metadata_edit", "episode_meta_edit")

    /** DEB-8901 (FR-2.1) — the [HandField.key]s of what [after] altered from [before], for a new `metadata_edit` row's snapshot. Tags are not one. */
    fun changedKeys(before: MediaItem, after: MediaItem): List<String> =
        EditSnap.of(before).differsFrom(EditSnap.of(after)).map { it.key }

    /** DEB-8901 (FR-4.1) — the same for an episode's title and overview. */
    fun changedKeys(before: Episode, after: Episode): List<String> = buildList {
        if (before.title != after.title) add(EpisodeField.TITLE.key)
        if (before.overview != after.overview) add(EpisodeField.OVERVIEW.key)
    }

    private fun idOf(e: HistoryEntry): Long = e.id.toLongOrNull() ?: 0L
    private fun episodeOf(e: HistoryEntry): String? = e.detail.takeIf { it.startsWith("ep=") }?.removePrefix("ep=")
    private val revertDetail = Regex("""^reverted entry (\d+) \((\w+)\)""")

    @Serializable private data class TmdbIdSnap(val tmdbId: Int? = null)

    /**
     * Which rows still count (DEB-8901 FR-3, FR-4.2, FR-5), oldest first. A `revert` of `metadata_edit` row N cancels N and every
     * `metadata_edit` row before the revert; a revert of an `episode_meta_edit` row cancels it and the later ones for the same episode;
     * a `set_tmdb_id` that changed the id and a `tmdb_match_clear` cancel everything before them. A row the history no longer holds cancels nothing.
     */
    private fun counting(rows: List<HistoryEntry>): List<HistoryEntry> {
        val active = ArrayList<HistoryEntry>()
        for (r in rows) when (r.action) {
            "metadata_edit", "episode_meta_edit" -> active += r
            "tmdb_match_clear" -> active.clear()
            "set_tmdb_id" -> {
                // The row's snapshot is the id before, its detail the id after; one that cannot be read cancels nothing (errs toward keeping).
                val before = runCatching { json.decodeFromString(TmdbIdSnap.serializer(), r.beforeSnapshot) }.getOrNull()
                if (before != null && before.tmdbId != r.detail.removePrefix("tmdbId=").trim().toIntOrNull()) active.clear()
            }
            "revert" -> {
                val m = revertDetail.find(r.detail) ?: continue
                val n = m.groupValues[1].toLongOrNull() ?: continue
                when (m.groupValues[2]) {
                    "metadata_edit" -> active.removeAll { it.action == "metadata_edit" && idOf(it) >= n }
                    "episode_meta_edit" -> {
                        val ep = rows.firstOrNull { idOf(it) == n }?.let(::episodeOf) ?: continue
                        active.removeAll { it.action == "episode_meta_edit" && idOf(it) >= n && episodeOf(it) == ep }
                    }
                }
            }
        }
        return active
    }

    /**
     * DEB-8897 FR-5, DEB-8901 FR-2 — the fields the operator wrote by hand, by one rule. [history] is the title's history in any order, [item]
     * the title as it is stored now. A `metadata_edit` row that names its `changed` fields marks exactly those; an older row marks the
     * fields its before-snapshot differs from the value after it (the next row's snapshot, or [item] for the last row); a row whose
     * snapshot cannot be read marks every field, which errs toward keeping. The union is taken over the rows that still count.
     */
    fun keepFor(item: MediaItem, history: List<HistoryEntry>): KeepEdits {
        val rows = history.sortedBy(::idOf)
        val active = counting(rows)
        val edits = rows.filter { it.action == "metadata_edit" }
        val fields = HashSet<HandField>()
        for (r in active.filter { it.action == "metadata_edit" }) {
            val before = runCatching { json.decodeFromString(EditSnap.serializer(), r.beforeSnapshot) }.getOrNull()
            if (before == null) { fields += HandField.entries; continue }
            val named = before.changed
            if (named != null) { fields += named.mapNotNull(HandField::ofKey); continue }
            val next = edits.getOrNull(edits.indexOf(r) + 1)
            val after = next?.let { n -> runCatching { json.decodeFromString(EditSnap.serializer(), n.beforeSnapshot) }.getOrNull() } ?: EditSnap.of(item)
            fields += before.differsFrom(after)
        }
        val episodes = HashMap<String, MutableSet<EpisodeField>>()
        for (r in active.filter { it.action == "episode_meta_edit" }) {
            val name = episodeOf(r) ?: continue
            val snap = r.beforeSnapshot.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(EpisodeEditSnap.serializer(), it) }.getOrNull() }
            val kept = if (snap == null) EpisodeField.entries else snap.changed.mapNotNull(EpisodeField::ofKey)
            episodes.getOrPut(name) { HashSet() } += kept
        }
        episodes.values.removeAll { it.isEmpty() }
        return KeepEdits(item, fields, episodes)
    }
}
