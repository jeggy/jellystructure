package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.TvCollection
import kotlin.math.roundToInt

/*
 * DEB-11816 (DEB-11800, a-title-in-a-collection-shows-the-collection-on-a-tab FR-6) — the Collection tab on the Samsung app: the rules, with no DOM. The data
 * is `MovieDetail.collections` / `SeriesDetail.collections` as the wire sent them, already in release order (FR-3) and in FR-2's order of collections; nothing
 * here sorts, counts or derives state. `ScreenDetail` draws it and `screen.css` gives it its look.
 */

/** FR-4 — the tab's word: *Collection* for one collection, *Collections* for two or more (a key of the shipped table). */
internal fun collectionTabKey(collectionCount: Int): String = if (collectionCount > 1) "detail.collections" else DetailTab.COLLECTION.labelKey

/** FR-3 — the opened title's own tile: the one that carries *THIS TITLE*. [openedId] is the page's title. */
internal fun isThisTitle(card: MediaCard, openedId: String): Boolean = card.id == openedId

/**
 * FR-5, FR-6 — the rows of the tab's tiles: each collection lays out [columns] across (six on the Samsung app) and starts a new row, so a heading always
 * has its own row under it. The spans' `start` is the flat index of the tab's tiles, collection after collection.
 */
internal fun collectionRowSpans(collections: List<TvCollection>, columns: Int = GRID_COLUMNS): List<ExtraRowSpan> {
    val per = columns.coerceAtLeast(1)
    var start = 0
    return buildList {
        collections.forEachIndexed { s, collection ->
            var left = collection.items.size
            while (left > 0) { val n = minOf(per, left); add(ExtraRowSpan(s, start, n)); start += n; left -= n }
        }
    }
}

/** FR-5 — a key from the tile at flat [index]: FR-24's walk, crossing from one collection's last row into the next one's first and never skipping a row. */
internal fun collectionStep(spans: List<ExtraRowSpan>, index: Int, key: GridKey): GridStep = extraStep(spans, index, key)

/** FR-5 — the tab's tiles in the flat order the walk uses. */
internal fun collectionTiles(collections: List<TvCollection>): List<MediaCard> = collections.flatMap { it.items }

/** The *n percent watched* a started tile speaks, 1–99; null for a title not started or watched. */
internal fun collectionPercentWatched(card: MediaCard): Int? =
    card.progressPct?.takeIf { !card.watched && it > 0f }?.let { (it * 100f).roundToInt().coerceIn(1, 99) }

/**
 * FR-7 — what a screen reader says of the opened title's tile: *name, This title*, then *n percent watched* when it is started. Any other tile is read as
 * a *More Like This* tile is (its own text), so it has no spoken override.
 */
internal fun collectionThisTitleSpoken(card: MediaCard, say: (String, Map<String, String>) -> String): String {
    val head = "${card.title}, ${say("detail.collection_this_title", emptyMap())}"
    val tail = collectionPercentWatched(card)?.let { say("xt.card_a11y_started", mapOf("pct" to it.toString())) }
    return listOfNotNull(head, tail).joinToString(", ")
}
