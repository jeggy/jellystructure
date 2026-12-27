package dev.jellystructure.shared.tv

/**
 * DEB-11097 (DEB-11072 FR-6) — one band of a Timeline page: the videos whose recorded year falls in [startYear]..[endYear], or the Undated ones.
 * [id] is stable for a band (`y2019`, `f2015`, `d2010`, `all`, `undated`), so a row id or a focus key can carry it.
 */
data class TimelineBand(
    val id: String,
    val startYear: Int?,
    val endYear: Int?,
    val undated: Boolean,
    val cards: List<MediaCard>,
)

/**
 * DEB-11097 (DEB-11072 FR-6) — the one place a Timeline collection's videos become bands. The server builds the rows it sends to apps that
 * predate Timeline with it, and the apps band `timeline.items` with it, so the two can never drift.
 *
 * A card's date is its [MediaCard.recorded] (`YYYY`, `YYYY-MM`, `YYYY-MM-DD`), else its [MediaCard.year] at year precision, else none.
 */
object TimelineBands {
    /** The Undated band's id. */
    const val UNDATED = "undated"

    /** A card's sort key as `yyyymmdd`; a year-only date sorts as 1 January, a month-only date as the 1st. Null when the card is Undated. */
    fun dateKey(card: MediaCard): Int? {
        val r = card.recorded
        if (r != null) {
            val parts = r.split('-')
            val y = parts.getOrNull(0)?.takeIf { it.length == 4 }?.toIntOrNull()
            if (y != null) {
                val m = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..12 } ?: 1
                val d = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..31 } ?: 1
                return y * 10_000 + m * 100 + d
            }
        }
        return card.year?.let { it * 10_000 + 101 }
    }

    /** The card's recorded year, or null when Undated. */
    fun yearOf(card: MediaCard): Int? = dateKey(card)?.div(10_000)

    /** The year range a band of [group] puts [year] in; `NONE` has none. */
    fun range(year: Int, group: TimelineGroup): Pair<Int, Int>? = when (group) {
        TimelineGroup.YEAR -> year to year
        TimelineGroup.FIVE_YEARS -> (year - year.mod(5)).let { it to it + 4 }
        TimelineGroup.DECADE -> (year - year.mod(10)).let { it to it + 9 }
        TimelineGroup.NONE -> null
    }

    private val byTitle = compareBy<MediaCard>({ it.title.lowercase() }, { it.title }, { it.id })

    /**
     * FR-6's bands. Newest first puts the newest band and, inside it, the newest video first; oldest first reverses both. Ties break by
     * title. Undated is always last, whatever the order, and is ordered by title. A band with no videos is not returned. With
     * [TimelineGroup.NONE] the dated videos are one band with no range, and Undated still stands after it as its own band.
     */
    fun bands(cards: List<MediaCard>, order: TimelineOrder, group: TimelineGroup): List<TimelineBand> {
        val newest = order == TimelineOrder.NEWEST
        val within = if (newest) compareByDescending<MediaCard> { dateKey(it) ?: 0 }.then(byTitle) else compareBy<MediaCard> { dateKey(it) ?: 0 }.then(byTitle)
        val dated = cards.filter { dateKey(it) != null }
        val out = mutableListOf<TimelineBand>()
        if (group == TimelineGroup.NONE) {
            if (dated.isNotEmpty()) out.add(TimelineBand("all", null, null, false, dated.sortedWith(within)))
        } else {
            val byRange = dated.groupBy { range(yearOf(it)!!, group)!! }
            val keys = if (newest) byRange.keys.sortedByDescending { it.first } else byRange.keys.sortedBy { it.first }
            for (k in keys) {
                val prefix = when (group) { TimelineGroup.YEAR -> "y"; TimelineGroup.FIVE_YEARS -> "f"; else -> "d" }
                out.add(TimelineBand("$prefix${k.first}", k.first, k.second, false, byRange.getValue(k).sortedWith(within)))
            }
        }
        val undated = cards.filter { dateKey(it) == null }
        if (undated.isNotEmpty()) out.add(TimelineBand(UNDATED, null, null, true, undated.sortedWith(byTitle)))
        return out
    }

    /**
     * A band's label in [language] (`da`, `fo`, anything else is English): `2019`, `2015–2019`, `2010s` / `2010'erne` / `2010-árini`,
     * *Undated*. Null for the one unlabelled band of [TimelineGroup.NONE], which the caller titles with the collection's name.
     */
    fun label(band: TimelineBand, group: TimelineGroup, language: String?): String? {
        val lang = language?.trim()?.substringBefore('-')?.lowercase()
        if (band.undated) return when (lang) { "da" -> "Udateret"; "fo" -> "Ódagfest"; else -> "Undated" }
        val start = band.startYear ?: return null
        return when (group) {
            TimelineGroup.YEAR -> "$start"
            TimelineGroup.FIVE_YEARS -> "$start–${band.endYear}"
            TimelineGroup.DECADE -> when (lang) { "da" -> "$start'erne"; "fo" -> "$start-árini"; else -> "${start}s" }
            TimelineGroup.NONE -> null
        }
    }
}
