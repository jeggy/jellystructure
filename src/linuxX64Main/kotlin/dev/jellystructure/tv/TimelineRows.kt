package dev.jellystructure.tv

import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.Row
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.TimelineBands
import dev.jellystructure.shared.tv.TimelineFeed
import dev.jellystructure.shared.tv.TimelineOrder

/**
 * DEB-11097 (DEB-11072 FR-4) — the rows an app that predates Timeline draws for a Timeline collection: one row per band, in the collection's
 * default Order and Group, from [TimelineBands] (the same code the apps that know Timeline band `timeline.items` with).
 */
internal object TimelineRows {
    /** FR-4 — a band row carries at most this many videos; a band with more offers See all. */
    const val BAND_ROW_CAP = 30

    /**
     * [collectionName] titles the one band of *None*. [language] is the viewer's, for a band's label. [seed] ANDs the collection's own query
     * onto a band's year range, so See all reproduces the band's members (`withChannelSeed`). A band within the cap has no seed, because
     * R187 offers See all on any seeded row of more than eight titles. The Undated row is uncapped and has none.
     */
    fun bandRows(timeline: TimelineFeed, collectionName: String, language: String?, seed: (ConditionGroup) -> ConditionGroup): List<Row> =
        TimelineBands.bands(timeline.items, timeline.order, timeline.group).map { band ->
            val title = TimelineBands.label(band, timeline.group, language) ?: collectionName
            val row = Row(id = "timeline-${band.id}", title = title, kind = RowKind.CUSTOM, items = band.cards)
            if (band.undated || band.cards.size <= BAND_ROW_CAP) row
            else {
                val range = band.startYear?.let { Condition(facet = "year", op = "is_any_of", values = listOf("$it", "${band.endYear}")) }
                row.copy(
                    items = band.cards.take(BAND_ROW_CAP),
                    seedQuery = seed(ConditionGroup(QueryJoin.AND, children = listOfNotNull(range))),
                    seedTotalCount = band.cards.size,
                    sortBy = "year",
                    sortDescending = timeline.order == TimelineOrder.NEWEST,
                )
            }
        }
}
