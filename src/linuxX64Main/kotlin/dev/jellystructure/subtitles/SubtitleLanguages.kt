package dev.jellystructure.subtitles

import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.resolver.LanguageResolver

/**
 * DEB-8861 (DEB-8848, FR-1, FR-2) — which subtitle languages a title has, for the browse card and for the
 * `subtitle_language` condition, so the two cannot disagree. A track counts when it is not forced and, if it is a
 * sidecar, the player offers it (Phase 273 FR-273-17); an SDH track counts like any other.
 */
object SubtitleLanguages {
    /** The value a condition and a picker use for a qualifying track with no usable language tag. */
    const val UNTAGGED = "untagged"

    /** FR-2 / FR-2a — one value per language: [LanguageResolver.normalize], then the clients' canonical language. Audio uses it too (DEB-8872). */
    fun normalize(tag: String): String =
        dev.jellystructure.shared.tv.canonicalLanguage(LanguageResolver.normalize(tag)) ?: LanguageResolver.normalize(tag)

    /** FR-1 — whether [track] is a subtitle that counts toward its title, whatever its language. */
    fun qualifies(track: Track): Boolean =
        track.kind == TrackKind.SUBTITLE && !track.forced &&
            !(track.external && !SubtitleVerdicts.isOffered(track.externalPath))

    /** A qualifying track's language in the FR-2 form, or [UNTAGGED] for a blank / `und` tag. */
    fun valueOf(track: Track): String {
        val tag = track.language?.trim()?.lowercase()
        return if (tag.isNullOrEmpty() || tag == "und") UNTAGGED else normalize(tag)
    }

    /** Every track of [item] a subtitle can come from, in order: a series' episodes in episode order, then track order. */
    private fun tracksOf(item: MediaItem): List<Track> =
        if (item.kind == MediaKind.TV_SHOW) item.episodes.flatMap { it.tracks } else item.tracks

    /** FR-3 — the title's tagged subtitle languages, distinct, in first-seen order. */
    fun of(item: MediaItem): List<String> = values(item).filter { it != UNTAGGED }

    /** FR-4 — [of] plus [UNTAGGED] where a qualifying track has no tag; a set, for matching. */
    fun valuesOf(item: MediaItem): Set<String> = values(item).toSet()

    private fun values(item: MediaItem): List<String> =
        tracksOf(item).filter(::qualifies).map(::valueOf).distinct()
}
