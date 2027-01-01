package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.components.TileMark
import dev.jellystructure.ravilo.ui.components.posterTileSize
import dev.jellystructure.ravilo.ui.focus.tryRequestFocus
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.isWebPlatform
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.TvCollection
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/*
 * DEB-11815 (DEB-11800, a-title-in-a-collection-shows-the-collection-on-a-tab FR-3, FR-4, FR-5, FR-7) — the Collection tab: More Like This's poster grid,
 * one section per Jellyfin collection headed by its name alone, the opened title in its place marked THIS TITLE, and titles on up to two lines.
 */

/** How many collections the page shows: the tab's word is *Collection* for one and *Collections* for two or more (FR-4). Provided by the title page. */
internal val LocalCollectionCount = compositionLocalOf { 0 }

/** The word of [tab] in the tab row. Every tab's word is its key's, except *Collection*, which is plural when the page shows two or more. */
@Composable
internal fun titleTabWord(tab: TitleTab): String =
    if (tab == TitleTab.COLLECTION) str(collectionTabKey(LocalCollectionCount.current)) else str(tab.labelKey)

/** FR-4 — *Collections* with two or more, *Collection* with one. */
internal fun collectionTabKey(collections: Int): String = if (collections >= 2) "detail.collections" else "detail.collection"

/** The key a collection's tile is found by: a title in two collections has a tile in each, so the title's id alone is not one. */
internal fun collectionTileKey(collectionId: String, cardId: String) = "$collectionId/$cardId"

/** One focus requester for each tile of [collections], by [collectionTileKey]. */
internal fun collectionRequesters(collections: List<TvCollection>): Map<String, FocusRequester> =
    buildMap { collections.forEach { c -> c.items.forEach { put(collectionTileKey(c.id, it.id), FocusRequester()) } } }

/** The collections of a page, as the tab draws them: a collection with no member is dropped (the server already drops one with nobody but the opened title). */
internal fun shownCollections(collections: List<TvCollection>): List<TvCollection> = collections.filter { it.items.isNotEmpty() }

/** The rows [collections] lay out at [columns] across, flat over every collection's tiles; a collection always starts a new row. */
internal fun collectionRowSpans(collections: List<TvCollection>, columns: Int): List<ExtraRowSpan> {
    val per = columns.coerceAtLeast(1)
    var start = 0
    return buildList {
        collections.forEachIndexed { s, c ->
            var left = c.items.size
            while (left > 0) { val n = minOf(per, left); add(ExtraRowSpan(s, start, n)); start += n; left -= n }
        }
    }
}

/**
 * FR-5 (TV) — where the window rests when focus is on row [row] of the tab. Entering a collection (its first row) brings its heading to the top of the
 * window; a later row scrolls only as far as the row needs, as the other grids do, so a long collection is walked by rows and never jumps back to its
 * heading. All values are px, relative to the top of the content; [scroll] is the window's current offset.
 */
internal fun collectionWindowTarget(
    entersCollection: Boolean, sectionTop: Float, rowTop: Float, rowHeight: Float, scroll: Float, windowHeight: Float, clearPx: Float,
): Float = if (entersCollection) sectionTop.coerceAtLeast(0f)
else (scroll + gridWindowScrollDistance(rowTop - scroll, rowHeight, windowHeight, clearPx)).coerceAtLeast(0f)

/** FR-3 — what a screen reader says after a title under the tile: *This title*, then *n percent watched* when it was started (the tile adds *Watched* itself). */
@Composable
internal fun collectionTileDetail(card: MediaCard, isOpened: Boolean): String? {
    val pct = card.progressPct?.takeIf { !card.watched && it > 0f }?.let { (it * 100f).roundToInt().coerceIn(1, 99) }
    val parts = listOfNotNull(
        if (isOpened) str("detail.collection_this_title") else null,
        pct?.let { str("xt.card_a11y_started", mapOf("pct" to it.toString())) },
    )
    return parts.joinToString(", ").ifEmpty { null }
}

/** FR-3 — the mark under the opened title's name: 22 stage px (11 sp) on the TV, 13 sp on the phone and 12 sp in `textSecondary` on the computer. */
@Composable
private fun thisTitleMark(phone: Boolean, tenFoot: Boolean): TileMark = when {
    phone -> TileMark(str("detail.collection_this_title"), 13.sp)
    tenFoot -> TileMark(str("detail.collection_this_title"), 11.sp)
    else -> TileMark(str("detail.collection_this_title"), 12.sp, RaviloTheme.colors.textSecondary)
}

/**
 * FR-5 — the tab on the TV, Ravilo Web and the desktop. The grid of *More Like This* ([TitleGrid]'s cell, six across on the TV, as many as the column holds
 * elsewhere), one section per collection under its name. A title takes two lines and every row is as tall as a two-line row. The opened title ([openedId]) is in
 * its place marked *THIS TITLE*; OK on it calls [onThisTitle], and OK on any other calls [onSelect].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CollectionTab(
    collections: List<TvCollection>,
    openedId: String,
    requesters: Map<String, FocusRequester>,
    onUp: () -> Unit,
    onThisTitle: () -> Unit,
    window: Dp?,
    onFocused: (TvCollection, MediaCard) -> Unit,
    onSelect: (TvCollection, MediaCard) -> Unit,
) {
    if (collections.isEmpty()) return
    val tenFoot = titlePageIsTenFoot(LocalLayoutFamily.current, isWebPlatform)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val reduced = LocalReducedMotion.current
    val gutter = raviloHPad
    val fallbackSize = posterTileSize()
    val tileWidth = titleGridTileWidth()
    val mark = thisTitleMark(phone = false, tenFoot = tenFoot)
    val flat = remember(collections) { collections.flatMap { c -> c.items.map { c to it } } }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag(TitleTabsTags.COLLECTION)) {
        val available = maxWidth - gutter * 2
        val columns: Int
        val slot: Dp
        val gap: Dp
        if (tenFoot) {
            columns = TITLE_GRID_TV_COLUMNS
            slot = minOf(tileWidth, (available - 4.dp * (columns - 1)) / columns)
            gap = ((available - slot * columns) / (columns - 1)).coerceAtLeast(4.dp)
        } else {
            gap = 12.dp
            slot = tileWidth
            columns = with(density) { gridColumnsFor(available.toPx(), slot.toPx(), gap.toPx()) }
        }
        val pad = if (tenFoot) 5.dp else 2.dp
        val spans = remember(collections, columns) { collectionRowSpans(collections, columns) }
        val measure = remember(collections, columns) { ExtraMeasure() }
        val windowPx = window?.let { with(density) { it.toPx() } } ?: 0f
        val clearPx = with(density) { TITLE_GRID_FOOT_CLEAR_DP.dp.toPx() }
        val travel: (Int) -> Unit = { index ->
            if (window != null) {
                val row = spans.indexOfFirst { index >= it.start && index < it.start + it.count }
                if (row >= 0) {
                    val first = spans.indexOfFirst { it.section == spans[row].section } == row
                    val target = collectionWindowTarget(
                        entersCollection = first, sectionTop = measure.sectionTop(spans[row].section), rowTop = measure.rowTop(row),
                        rowHeight = measure.rowHeight(row), scroll = scroll.value.toFloat(), windowHeight = windowPx, clearPx = clearPx,
                    ).roundToInt()
                    scope.launch { if (reduced) scroll.scrollTo(target) else scroll.animateScrollTo(target) }
                }
            }
        }
        val move: (Int, GridKey) -> Boolean = { index, key ->
            when (val step = extraStep(spans, index, key)) {
                is GridStep.To -> flat.getOrNull(step.index)?.let { (c, card) -> requesters[collectionTileKey(c.id, card.id)]?.tryRequestFocus() }
                GridStep.Stay -> Unit
                GridStep.LeaveUp -> onUp()
            }
            true
        }
        val body: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 10.dp).onGloballyPositioned { measure.contentTop = it.positionInWindow().y }) {
                collections.forEachIndexed { s, collection ->
                    if (s > 0) Spacer(Modifier.height(if (tenFoot) 28.dp else 24.dp))
                    val base = spans.first { it.section == s }.start
                    Column(Modifier.onGloballyPositioned { measure.sectionTops[s] = it.positionInWindow().y }) {
                        SectionHeading(
                            collection.name,
                            Modifier.padding(bottom = if (tenFoot) 14.dp else 10.dp).semantics { heading() }.testTag(TitleTabsTags.collectionHeading(s)),
                            if (tenFoot) 20 else 17,
                        )
                        spans.withIndex().filter { it.value.section == s }.forEachIndexed { k, (r, span) ->
                            if (k > 0) Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier.onGloballyPositioned { measure.rowTops[r] = it.positionInWindow().y; measure.rowHeights[r] = it.size.height.toFloat() },
                                horizontalArrangement = Arrangement.spacedBy(gap),
                            ) {
                                for (i in span.start until span.start + span.count) {
                                    val card = collection.items[i - base]
                                    val column = i - span.start
                                    val isOpened = card.id == openedId
                                    GridFace(
                                        width = slot, pad = pad, growsFrom = gridGrowthOriginX(column, columns), grows = tenFoot, drawsFace = !tenFoot,
                                        modifier = Modifier.testTag(TitleTabsTags.collectionTile(collection.id, card.id)), onKey = { key -> move(i, key) },
                                    ) {
                                        val poster = if (tenFoot) (slot - pad * 2).let { DpSize(it, it * 1.5f) } else fallbackSize
                                        Tile(
                                            title = card.title, posterUrl = card.posterUrl, watched = card.watched, progressPct = card.progressPct ?: 0f,
                                            upcomingLabel = card.upcomingEpisode, upcomingAirUtc = card.upcomingAirUtc, qualityBadge = card.qualityBadge,
                                            a11yDetail = collectionTileDetail(card, isOpened), focusRequester = requesters[collectionTileKey(collection.id, card.id)],
                                            posterSize = poster, titleSp = 13.sp, onFace = !tenFoot, growOriginX = gridGrowthOriginX(column, columns),
                                            titleGap = if (tenFoot) posterTitleGap(poster.height) else 8.dp, titleLines = 2, titleMark = if (isOpened) mark else null,
                                            onFocused = { travel(i); onFocused(collection, card) },
                                            onSelect = { if (isOpened) onThisTitle() else onSelect(collection, card) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // A heading rests at the window's top even for the last collection: room to scroll past the end.
                if (window != null && collections.size > 1) Spacer(Modifier.height(window))
            }
        }
        if (window == null) body()
        else {
            // The window is moved by [travel] alone: the framework's own bring-into-view would bring a tile in without its heading.
            val spec = remember { object : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f } }
            CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
                Box(Modifier.heightIn(max = window).verticalScroll(scroll)) { body() }
            }
        }
    }
}

/**
 * FR-5 (phone) — the tab as a column: each collection's name (17 sp), then its posters three across with the title at 13 sp on up to two lines. The page
 * scrolls as one column, so a heading is the flow's own: the one in view is the last the scroll passed. A tap on a poster opens that title; a tap on the opened
 * one calls [onThisTitle].
 */
@Composable
internal fun PhoneCollectionTab(
    collections: List<TvCollection>,
    openedId: String,
    onThisTitle: () -> Unit,
    onSelect: (TvCollection, MediaCard) -> Unit,
) {
    val gutter = raviloHPad
    val mark = thisTitleMark(phone = true, tenFoot = false)
    BoxWithConstraints(Modifier.fillMaxWidth().testTag(TitleTabsTags.COLLECTION)) {
        val w = phonePosterWidth((maxWidth - gutter * 2).value)
        Column(Modifier.padding(horizontal = gutter)) {
            collections.forEachIndexed { s, collection ->
                SectionHeading(
                    collection.name,
                    Modifier.padding(top = if (s == 0) 6.dp else 22.dp, bottom = 10.dp).semantics { heading() }.testTag(TitleTabsTags.collectionHeading(s)),
                    17,
                )
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    collection.items.chunked(PHONE_POSTER_COLUMNS).forEach { rowCards ->
                        Row(horizontalArrangement = Arrangement.spacedBy(PHONE_POSTER_GAP.dp)) {
                            rowCards.forEach { card ->
                                val isOpened = card.id == openedId
                                Box(Modifier.testTag(TitleTabsTags.collectionTile(collection.id, card.id))) {
                                    Tile(
                                        title = card.title, posterUrl = card.posterUrl, watched = card.watched, progressPct = card.progressPct ?: 0f,
                                        upcomingLabel = card.upcomingEpisode, upcomingAirUtc = card.upcomingAirUtc, qualityBadge = card.qualityBadge,
                                        downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(card.id), a11yDetail = collectionTileDetail(card, isOpened),
                                        posterSize = DpSize(w.dp, (w * 1.5f).dp), titleSp = 13.sp, titleLines = 2, titleMark = if (isOpened) mark else null,
                                        onSelect = { if (isOpened) onThisTitle() else onSelect(collection, card) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
