package dev.jellystructure.media

import dev.jellystructure.model.MediaItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * DEB-8897 (FR-5) — the fields of a film or series that `PATCH /api/media/{id}/metadata` can set, so a run can tell which the operator wrote.
 * Tags are not one (amendment, DEB-8901): non-JS tags are sourced externally on every path (constitution rule 6) and JS tags survive as always.
 */
enum class HandField { TITLE, OVERVIEW, YEAR, ORIGINAL_TITLE, DIRECTOR, STUDIO, NETWORK, GENRES }

/** The before-snapshot the metadata route records (`MediaRoutes.kt`, `metadata_edit`); read leniently, a missing field is the default. */
@Serializable
private data class EditSnap(
    val title: String = "", val overview: String? = null, val year: Int? = null, val originalTitle: String? = null,
    val director: String? = null, val studio: String? = null, val network: String? = null,
    val tags: List<String> = emptyList(), val genres: List<String> = emptyList(),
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
    }

    companion object {
        fun of(i: MediaItem) = EditSnap(i.title, i.overview, i.year, i.originalTitle, i.director, i.studio, i.network, i.tags, i.genres)
    }
}

/**
 * DEB-8897 (FR-5) — what the operator wrote by hand, kept by the one run FR-4 starts. [fields] are a film's or series' hand-edited fields,
 * [episodes] the filenames of episodes with an `episode_meta_edit` (which keep both title and overview: that row has no snapshot).
 * [was] is the title as it stood before the run; [apply] puts those values back onto what the fetch wrote.
 */
class KeepEdits(private val was: MediaItem, val fields: Set<HandField>, val episodes: Set<String>) {
    val isEmpty: Boolean get() = fields.isEmpty() && episodes.isEmpty()

    fun apply(fresh: MediaItem): MediaItem {
        var out = fresh
        for (f in fields) out = when (f) {
            HandField.TITLE -> out.copy(title = was.title)
            HandField.OVERVIEW -> out.copy(overview = was.overview)
            HandField.YEAR -> out.copy(year = was.year)
            HandField.ORIGINAL_TITLE -> out.copy(originalTitle = was.originalTitle)
            HandField.DIRECTOR -> out.copy(director = was.director)
            HandField.STUDIO -> out.copy(studio = was.studio)
            HandField.NETWORK -> out.copy(network = was.network)
            HandField.GENRES -> out.copy(genres = was.genres)
        }
        if (episodes.isNotEmpty()) out = out.copy(episodes = out.episodes.map { ep ->
            if (ep.filename !in episodes) ep
            else was.episodes.firstOrNull { it.filename == ep.filename && it.episodeNumber == ep.episodeNumber }
                ?.let { w -> ep.copy(title = w.title, overview = w.overview) } ?: ep
        })
        return out
    }
}

object HandEdits {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * FR-5 — the fields any `metadata_edit` row changed: each row's before-snapshot against the value after it (the next row's snapshot, or
     * [item] as it is now for the last row), the union over the rows. A row whose snapshot cannot be read says nothing, so every field is kept.
     * [history] is the title's history in any order.
     */
    fun keepFor(item: MediaItem, history: List<HistoryEntry>): KeepEdits {
        val rows = history.filter { it.action == "metadata_edit" }.sortedBy { it.id.toLongOrNull() ?: 0L }
        val snaps = rows.map { r -> runCatching { json.decodeFromString(EditSnap.serializer(), r.beforeSnapshot) }.getOrNull() }
        val fields = HashSet<HandField>()
        for ((i, before) in snaps.withIndex()) {
            if (before == null) { fields += HandField.entries; break }
            val after = snaps.getOrNull(i + 1) ?: EditSnap.of(item)
            fields += before.differsFrom(after)
        }
        val episodes = history.filter { it.action == "episode_meta_edit" }.mapNotNull { it.detail.removePrefix("ep=").takeIf { d -> it.detail.startsWith("ep=") } }.toSet()
        return KeepEdits(item, fields, episodes)
    }
}
