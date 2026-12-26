package dev.jellystructure.shared.tv

/**
 * DEB-10701 (R171 amendment) — the heading of one Request rail in the viewer's language.
 *
 * The title on the wire is the feed's admin-typed name, and the admin editor fills it with an English catalogue label when a
 * row is added (`ui/RaviloConfig.kt`, `SEERR_ENDPOINTS`). A row still carrying exactly that label has not been renamed, so it
 * is named from `request.feed.<endpoint>` in the shipped i18n JSON — which also tells *Discover (popular)* for films from the
 * one for series. A renamed row, a row with a parameter (*By genre · 18*, a network's own name), a server that sends no
 * [endpoint], or a language without the key all show [feedName] as sent.
 */
fun requestFeedTitle(feedName: String, endpoint: String?, str: AboutStr): String {
    val ep = endpoint ?: return feedName
    val default = DEFAULT_FEED_LABELS[ep] ?: return feedName
    if (feedName.trim() != default) return feedName
    return translatedName("request.feed", ep.lowercase(), str) ?: feedName
}

/** The admin editor's English label per parameterless endpoint (`SeerrDiscoverEndpoint`) — what an unrenamed row is named. */
private val DEFAULT_FEED_LABELS = mapOf(
    "MOVIES_POPULAR" to "Discover (popular)",
    "TV_POPULAR" to "Discover (popular)",
    "MOVIES_UPCOMING" to "Upcoming",
    "TV_UPCOMING" to "Upcoming",
    "TRENDING" to "Trending",
)
