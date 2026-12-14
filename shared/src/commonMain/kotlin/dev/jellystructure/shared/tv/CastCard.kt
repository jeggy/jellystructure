package dev.jellystructure.shared.tv

/** Cast's `MediaMetadata.metadataType` for a film (`MOVIE`); a song is 3. */
const val CAST_METADATA_MOVIE = 1

/**
 * DEB-8622 (FR-1) — the card a film or an episode reports to every Cast controller (Play services' notification, the Google
 * Home app, a sender's own dialog): its type, the two lines and the pictures. [images] are absolute and in order, the landscape
 * still first (FR-4); a picture that is not known is not in the list, never an empty string.
 */
data class CastCard(
    val metadataType: Int,
    val title: String,
    val subtitle: String?,
    val images: List<String>,
)

/** [url] made absolute against [serverUrl], as a song's cover is; a missing or blank one stays out. */
fun castAbsoluteUrl(serverUrl: String, url: String?): String? {
    val u = url?.takeIf { it.isNotBlank() } ?: return null
    return if (u.startsWith("http")) u else serverUrl.trimEnd('/') + (if (u.startsWith("/")) u else "/$u")
}

/**
 * DEB-8622 (FR-1, FR-3, FR-4) — the card of the film or episode [data] loads. The one function the receiver (for every load,
 * its own next episode, restream and recovery included), the Android sender and the Mac/web/relay sender all use, so all three
 * say the same thing; the same [data] always gives the same card, so a restream reports what it reported before. The episode
 * list's entry for [CastLoadData.currentIndex] is read for what the load itself leaves out: its still, then its kicker.
 *
 * Slice 1 of the spec: a film and an episode are both `MOVIE` with the title and the sender's kicker; `TV_SHOW`, the series and
 * the year come when the wire carries them (FR-2, FR-5).
 */
fun castCardOf(data: CastLoadData): CastCard {
    val entry = data.episodes.getOrNull(data.currentIndex)
    return CastCard(
        metadataType = CAST_METADATA_MOVIE,
        title = data.title,
        subtitle = (data.kicker ?: entry?.kicker)?.takeIf { it.isNotBlank() },
        images = listOfNotNull(castAbsoluteUrl(data.serverUrl, entry?.stillUrl ?: data.artUrl)),
    )
}
