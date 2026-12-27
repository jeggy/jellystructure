package dev.jellystructure.shared.tv

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** DEB-10843 (DEB-10826 FR-12.2) — the problems an item can have in the *Artwork to make* list, as they travel in [ArtworkMissingRowDto.problems]. */
object ArtworkProblem {
    const val NO_POSTER = "no_poster"
    /** The poster's width ÷ height is more than 5 % off 2 : 3. */
    const val POSTER_SHAPE = "poster_shape"
    const val NO_BACKDROP = "no_backdrop"
    const val NO_LOGO = "no_logo"
    /** A series only: one or more of its seasons has no poster. Counted as one problem; the seasons are in [ArtworkMissingRowDto.seasons]. */
    const val SEASONS_WITHOUT_POSTER = "seasons_without_poster"
}

/**
 * One item of `GET /api/media/health/artwork-missing`. [kind] is the item's `MediaKind` name (`HOME_VIDEO` among them, DEB-10826 A-4); [tmdbMatched] is
 * whether it has a TMDB id. [problems] is in the order of [ArtworkProblem]'s declaration, so the first one is the target *Make artwork* opens.
 */
@Serializable
data class ArtworkMissingRowDto(
    @SerialName("media_id") val mediaId: String,
    val kind: String,
    val title: String,
    val year: Int? = null,
    @SerialName("tmdb_matched") val tmdbMatched: Boolean,
    val problems: List<String>,
    /** The season numbers that have no poster, in order. Empty unless [problems] holds [ArtworkProblem.SEASONS_WITHOUT_POSTER]. */
    val seasons: List<Int> = emptyList(),
)

/** `GET /api/media/health/artwork-missing` — [count] is the items with a problem; [items] is empty for `?summary=1` (the Library's *Artwork to make (n)* chip). */
@Serializable
data class ArtworkMissingListDto(val count: Int = 0, val items: List<ArtworkMissingRowDto> = emptyList())
