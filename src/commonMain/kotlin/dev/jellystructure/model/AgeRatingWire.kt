package dev.jellystructure.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * DEB-6462 (FR-6, FR-8, FR-9) — the age-rating wire shapes, in `commonMain` so the server that sends them and the admin
 * frontend that reads them are one declaration. Additive only: nothing an installed Ravilo client reads is here.
 */

/** DEB-6462 (FR-9) — what a bulk set did: the titles it set, and the ones it could not (unknown id, or not a movie or series). */
@Serializable
data class AgeRatingBulkAnswer(val set: List<String>, val skipped: List<String>)

/** DEB-6462 (FR-6) — the age set here, as the admin reads it. [kind] is `until_tmdb` or `replaces_tmdb`. */
@Serializable
data class AgeSetHereAnswer(
    val age: Int,
    val kind: String,
    @SerialName("set_by") val setBy: String?,
    @SerialName("set_at") val setAt: Long,
)

/**
 * DEB-6462 (FR-6) — what the admin's item response gains, as `age_rating`: the title's resolved age and its [source]
 * (`tmdb` · `set_here` · `none`), [tmdbTookOver] when an age set until TMDB rates it is no longer used, TMDB's own
 * code and age (the comparison's other side), and the age set here. The card renders these; it never re-derives FR-2.
 */
@Serializable
data class AgeRatingAnswer(
    val age: Int,
    val source: String,
    @SerialName("tmdb_took_over") val tmdbTookOver: Boolean,
    @SerialName("tmdb_region") val tmdbRegion: String? = null,
    @SerialName("tmdb_code") val tmdbCode: String? = null,
    @SerialName("tmdb_age") val tmdbAge: Int? = null,
    @SerialName("set_here") val setHere: AgeSetHereAnswer? = null,
)

/** One title on the age-ratings tab's lists: what the admin needs to show a row and link to the title page. */
@Serializable
data class AgeTitleRow(
    val id: String,
    val title: String,
    val year: Int? = null,
    /** `movie` · `series`. */
    val kind: String,
    val posterPath: String? = null,
)

/** FR-8 *No rating*: [reason] is `none` (TMDB has no certification at all) or `outside_cascade` ([outside] = e.g. `FR U`). */
@Serializable
data class NoRatingRow(val title: AgeTitleRow, val reason: String, val outside: List<String> = emptyList())

/** FR-8 *Set here*: [kind] as [AgeSetHereAnswer]; [tookOver] puts the row first. */
@Serializable
data class SetHereRow(
    val title: AgeTitleRow,
    val age: Int,
    val kind: String,
    val setBy: String? = null,
    val setAt: Long,
    val tookOver: Boolean,
    /** TMDB's age while it has one (what took over, or what this replaces). */
    val tmdbAge: Int? = null,
)
