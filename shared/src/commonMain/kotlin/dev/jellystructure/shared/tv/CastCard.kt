package dev.jellystructure.shared.tv

/** Cast's `MediaMetadata.metadataType` for a film (`MOVIE`), an episode (`TV_SHOW`) and a song (3). */
const val CAST_METADATA_MOVIE = 1
const val CAST_METADATA_TV_SHOW = 2

/**
 * DEB-8622 (FR-1–FR-4) — the card a film or an episode reports to every Cast controller (Play services' notification, the Google
 * Home app, a sender's own dialog): its type, the two lines, the parts a `TV_SHOW` or `MOVIE` record carries and the pictures.
 * [images] are absolute and in order, the landscape still first and the portrait poster after it (FR-4); a picture that is not
 * known is not in the list, never an empty string. A part that is not known is null, never an empty string or a zero.
 */
data class CastCard(
    val metadataType: Int,
    val title: String,
    val subtitle: String?,
    val images: List<String>,
    val seriesTitle: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    /** An episode's first-air date, ISO (`originalAirdate`). */
    val originalAirdate: String? = null,
    /** A film's release date, ISO (`releaseDate`). */
    val releaseDate: String? = null,
)

/** [url] made absolute against [serverUrl], as a song's cover is; a missing or blank one stays out. */
fun castAbsoluteUrl(serverUrl: String, url: String?): String? {
    val u = url?.takeIf { it.isNotBlank() } ?: return null
    return if (u.startsWith("http")) u else serverUrl.trimEnd('/') + (if (u.startsWith("/")) u else "/$u")
}

/**
 * DEB-8622 (FR-4, FR-5) — the poster the item at [index] shows: its own entry's, else the nearest earlier entry's (a sender writes
 * [CastEpisode.posterUrl] only where it changes, so a season's episodes share one and a long list stays inside the message), else [fallback].
 */
fun castEpisodePoster(episodes: List<CastEpisode>, index: Int, fallback: String? = null): String? {
    var i = index.coerceAtMost(episodes.lastIndex)
    while (i >= 0) { episodes[i].posterUrl?.takeIf { it.isNotBlank() }?.let { return it }; i-- }
    return fallback?.takeIf { it.isNotBlank() }
}

/**
 * DEB-8622 (FR-6) — the second line the phone's own card draws from a receiver's `status`: *Series · S01E08*. A kicker that already
 * names the series (the server path's) is left alone, and with no [seriesName] (a film, an older receiver) the kicker is as it came.
 */
fun castShownKicker(seriesName: String?, kicker: String?): String? =
    if (seriesName.isNullOrBlank() || kicker?.contains(seriesName) == true) kicker else episodeKickerOf(seriesName, kicker?.takeIf { it.isNotBlank() })

/**
 * DEB-8622 (FR-1–FR-4) — the card of the film or episode [data] loads. The one function the receiver (for every load,
 * its own next episode, restream and recovery included), the Android sender and the Mac/web/relay sender all use, so all three
 * say the same thing; the same [data] always gives the same card, so a restream reports what it reported before. The episode
 * list's entry for [CastLoadData.currentIndex] is read for what the load itself leaves out: its still, its kicker and its numbers.
 *
 * An episode — the load names a series, or both its numbers — is `TV_SHOW` with *Series · S01E08* as its subtitle; a load that
 * names neither (an older sender) and a film are `MOVIE`, a film's subtitle its year when known and the kicker when not.
 */
fun castCardOf(data: CastLoadData): CastCard {
    val entry = data.episodes.getOrNull(data.currentIndex)
    val kicker = (data.kicker ?: entry?.kicker)?.takeIf { it.isNotBlank() }
    val still = castAbsoluteUrl(data.serverUrl, entry?.stillUrl ?: data.artUrl)
    val poster = castAbsoluteUrl(data.serverUrl, if (entry != null && data.currentIndex >= 0) castEpisodePoster(data.episodes, data.currentIndex, data.posterUrl) else data.posterUrl)
    val images = listOfNotNull(still, poster)
    val series = (entry?.seriesName ?: data.seriesName)?.takeIf { it.isNotBlank() }
    val season = entry?.season ?: data.season
    val episode = entry?.episode ?: data.episode
    if (series != null || (season != null && episode != null)) {
        val code = if (season != null && episode != null) episodeCode(season, episode) else null
        return CastCard(
            metadataType = CAST_METADATA_TV_SHOW,
            title = data.title,
            subtitle = if (series == null) kicker else if (code != null) episodeKickerOf(series, code) else castShownKicker(series, kicker),
            images = images,
            seriesTitle = series, season = season, episode = episode,
            originalAirdate = (entry?.airDate ?: data.airDate)?.takeIf { it.isNotBlank() },
        )
    }
    val year = data.year ?: entry?.year
    return CastCard(
        metadataType = CAST_METADATA_MOVIE,
        title = data.title,
        subtitle = year?.toString() ?: kicker,
        images = images,
        releaseDate = data.airDate?.takeIf { it.isNotBlank() },
    )
}

/**
 * DEB-8622 (FR-5) — the parts of a film's or an episode's card a sender knows beyond its title, kicker and still: what every road that
 * starts one fills in [CastLoadData] ([withFacts]), so a series' Play, a film's Play, *Play there*, a move and the player's own cast say the same.
 */
data class CastCardFacts(
    val seriesName: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    val airDate: String? = null,
    val posterUrl: String? = null,
)

/** [d] with [facts] on it; a blank part is left out, never sent as an empty string. */
fun CastLoadData.withFacts(facts: CastCardFacts): CastLoadData = copy(
    seriesName = facts.seriesName?.takeIf { it.isNotBlank() }, season = facts.season, episode = facts.episode, year = facts.year,
    airDate = facts.airDate?.takeIf { it.isNotBlank() }, posterUrl = facts.posterUrl?.takeIf { it.isNotBlank() },
)
