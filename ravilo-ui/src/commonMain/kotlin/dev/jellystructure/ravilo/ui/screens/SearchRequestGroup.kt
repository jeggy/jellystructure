package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverEntry
import dev.jellystructure.shared.tv.MediaKind

/**
 * DEB-8493 (FR-1, FR-3, FR-4) — what the Search page's *Request* group knows. Only [Loaded] with entries and [Failed] draw
 * anything: [Off] (the viewer may not request, or nothing is asked) and [Pending] (asked, not answered) draw no heading, no
 * spinner and no sentence.
 */
internal sealed class RequestGroup {
    data object Off : RequestGroup()
    data object Pending : RequestGroup()
    /** [items] are the request service's answer with what is already in the library left out (FR-3), once each. */
    data class Loaded(val query: String, val items: List<DiscoverEntry>) : RequestGroup()
    /** A 502, a timeout or no answer. [retrying] keeps the line (and the focus on *Try again*) drawn while the second ask is out. */
    data class Failed(val query: String, val retrying: Boolean = false) : RequestGroup()
}

/** DEB-8493 (FR-3) — the entries the group draws: not what the library already holds (`AVAILABLE`), each title once. */
internal fun requestGroupEntries(answer: List<DiscoverEntry>): List<DiscoverEntry> =
    answer.filter { it.acquisition.status != AcquisitionStatus.AVAILABLE }.distinctBy { requestKey(it) }

/** The cell key of a request result, and what Back to the tile remembers: a movie and a series may share a TMDB id. */
internal fun requestKey(e: DiscoverEntry): String =
    "${if (e.entry.mediaKind == MediaKind.SERIES) "tv" else "movie"}:${e.entry.tmdbId}"

/** DEB-8493 (FR-3, FR-8) — the Search grid's column count as a row decides it; never below 2, so a row keeps one tile and its See all cell. */
internal fun searchRowColumns(cols: Int): Int = cols.coerceAtLeast(2)

/**
 * DEB-8493 (FR-8) — how many of [total] titles the grid draws. A viewer who may request gets one row: [cols] − 1 titles and a
 * *See all titles* cell when there are more titles than columns, until OK on that cell ([expanded]). Everyone else, and a
 * search with a row's worth of titles or fewer, gets all of them. Whatever the request service is doing never enters into it.
 * DEB-9156 (FR-8a) — the cap is a query's: the empty field's suggestions ([forQuery] false) are drawn whole for every viewer.
 */
internal fun searchTitlesDrawn(total: Int, cols: Int, mayRequest: Boolean, expanded: Boolean, forQuery: Boolean): Int =
    if (searchTitlesCapped(total, cols, mayRequest, expanded, forQuery)) searchRowColumns(cols) - 1 else total

internal fun searchTitlesCapped(total: Int, cols: Int, mayRequest: Boolean, expanded: Boolean, forQuery: Boolean): Boolean =
    forQuery && mayRequest && !expanded && total > searchRowColumns(cols)

/** DEB-8493 (FR-8) — the count on the *See all titles* cell (`.sa-n`): the titles not drawn; null when the grid is not capped. */
internal fun searchTitlesHidden(total: Int, cols: Int, mayRequest: Boolean, expanded: Boolean, forQuery: Boolean): Int? =
    if (searchTitlesCapped(total, cols, mayRequest, expanded, forQuery)) total - (searchRowColumns(cols) - 1) else null

/** DEB-8493 (FR-3) — request tiles in the row: [cols] − 1 at most, and the *See all* cell follows the last one. */
internal fun searchRequestTilesDrawn(results: Int, cols: Int): Int = minOf(results, searchRowColumns(cols) - 1)

/**
 * The columns of a computer's grid, which takes as many 138 dp tiles as fit (R337): the same count
 * `GridCells.Adaptive(138.dp)` makes, read here because the rows above need it.
 */
internal fun searchDeskColumns(widthDp: Float, hPadDp: Float, spacingDp: Float): Int =
    (((widthDp - 2 * hPadDp + spacingDp) / (138f + spacingDp)).toInt()).coerceAtLeast(1)
