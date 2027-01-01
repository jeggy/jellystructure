package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.SeriesDetail

/**
 * R346 (FR-R346-1) — a catalog row with no Jellyfin item: the server gives it a path as its id
 * (`"${path}#${episode}"`, `DetailService.getSeriesDetail`). It can never be played or ticked.
 */
internal fun Episode.isCatalogOnly(): Boolean = id.startsWith("/") || id.contains('#')

/**
 * R346 (FR-R346-1) — the episodes that count: a season of 1 or more (specials, and episodes with no season,
 * are season 0) and a Jellyfin item. The watched counts, the opening season, the Play fallback and all of
 * R343 (finished, Start over's target, the shuffle set) use this one list, in season and episode order.
 */
internal fun countedEpisodes(seasons: List<Season>): List<Episode> =
    seasons.filter { it.index >= 1 }.sortedBy { it.index }.flatMap { s -> s.episodes.filter { !it.isCatalogOnly() } }

/** R343 (FR-R343-1) — every counted episode is watched by this viewer. False until the overlay lands. */
internal fun seriesFinished(counted: List<Episode>, overlay: Map<String, CardPlayState>): Boolean =
    counted.isNotEmpty() && counted.all { overlay[it.id]?.played == true }

/**
 * DEB-5835 (FR-9) — what Play plays: the resume target when there is one, else the first episode of the shown season, else the
 * first episode of the first season that has one. Returns the episode id and the position in [seasons] of the season holding it
 * (played from its own season, the `sIdx` rule), or null when no season has an episode — the series then draws no Play.
 */
internal fun seriesPlayTarget(seasons: List<Season>, shownIdx: Int, resumeEpId: String?): Pair<String, Int>? {
    val epId = resumeEpId
        ?: seasons.getOrNull(shownIdx)?.episodes?.firstOrNull()?.id
        ?: seasons.firstNotNullOfOrNull { it.episodes.firstOrNull()?.id }
        ?: return null
    val sIdx = seasons.indexOfFirst { s -> s.episodes.any { it.id == epId } }.takeIf { it >= 0 } ?: shownIdx
    return epId to sIdx
}

/**
 * R350 (FR-R350-3) — which season the page opens on: the season holding [primaryId], the episode the primary
 * button plays (the Continue Watching episode, one in progress, the first unwatched counted episode, or S01E01 on
 * a finished series — [primaryEpisodeId]). It used to be the first season with anything unwatched, so a series
 * whose button read *Resume · S13E19* opened on Season 1 and Down focused Season 1.
 *
 * With no primary episode (or one no season holds), R346 (FR-R346-3) / R343 (FR-R343-2): the first season (index
 * ≥ 1) with an unwatched counted episode; on a finished series (or one whose seasons have nothing unwatched) the
 * first season of index ≥ 1; Specials only when the series has nothing else. Returns a position in [seasons].
 */
internal fun openingSeasonIndex(seasons: List<Season>, overlay: Map<String, CardPlayState>, primaryId: String? = null): Int {
    if (primaryId != null) {
        val holding = seasons.indexOfFirst { s -> s.episodes.any { it.id == primaryId } }
        if (holding >= 0) return holding
    }
    val regular = seasons.withIndex().filter { it.value.index >= 1 }
    if (regular.isEmpty()) return 0
    return regular.firstOrNull { (_, s) -> s.episodes.any { ep -> !ep.isCatalogOnly() && overlay[ep.id]?.played != true } }?.index
        ?: regular.minBy { it.value.index }.index
}

/**
 * R375 (FR-R375-5, dev review item 9) — on a finished series that the viewer is re-watching, the episode the server's
 * Continue Watching names (the next one in order after the last finished, `continue_episode_id`) when it is a counted
 * episode; null otherwise (not finished, nothing named, or a special / unplayable row). Null ⇒ *Start over*.
 */
internal fun rewatchEpisodeId(detail: SeriesDetail, overlay: Map<String, CardPlayState>): String? {
    val counted = countedEpisodes(detail.seasons)
    if (!seriesFinished(counted, overlay)) return null
    return overlay[detail.card.id]?.continueEpisodeId?.takeIf { cid -> counted.any { it.id == cid } }
}

/**
 * R346 (FR-R346-3) / R306 (FR-R306-5) / R343 (FR-R343-2) / R375 (FR-R375-5) — the episode the primary button plays.
 *
 * On a finished series: the episode the server names for a re-watch ([rewatchEpisodeId]), else the first counted
 * episode (*Start over*). Otherwise, in this order: the episode this series' Continue Watching tile names; an
 * episode in progress (a started special keeps its place here); the first unwatched counted episode; the first
 * counted episode; any episode at all.
 */
internal fun primaryEpisodeId(detail: SeriesDetail, overlay: Map<String, CardPlayState>): String? {
    // DEB-2938 (FR-10) — a newest-first series always plays its newest episode, from this list and not from the
    // server's pointer (which an older server does not set that way); a series with only specials falls through.
    if (detail.newestFirst) newestEpisode(detail.seasons)?.let { return it.id }
    val all = detail.seasons.flatMap { it.episodes }
    val counted = countedEpisodes(detail.seasons)
    if (seriesFinished(counted, overlay)) return rewatchEpisodeId(detail, overlay) ?: counted.first().id
    return overlay[detail.card.id]?.continueEpisodeId?.takeIf { cid -> all.any { it.id == cid } }
        ?: all.firstOrNull { ep -> overlay[ep.id].let { ps -> ps != null && !ps.played && ps.resumeMs > 0 } }?.id
        ?: counted.firstOrNull { ep -> overlay[ep.id]?.played != true }?.id
        ?: counted.firstOrNull()?.id
        ?: all.firstOrNull()?.id
}

/** R346 / R343 — whether the viewer has begun this series at all (anything watched or in progress): the
 *  primary button then reads *Resume*, else *Play*. */
internal fun seriesStarted(counted: List<Episode>, overlay: Map<String, CardPlayState>): Boolean =
    counted.any { ep -> overlay[ep.id].let { ps -> ps != null && (ps.played || ps.resumeMs > 0) } }

/**
 * R350 (FR-R350-3) — where the episode rail opens in a season: the slot holding [anchorId] (the card the viewer
 * comes back to, FR-R350-2), else the slot holding [primaryId] (the primary button's episode), else the slot of
 * the first unwatched episode, else the start. [groups] are the rail's slots (a multi-episode file is one).
 */
internal fun railOpeningIndex(
    groups: List<List<Episode>>,
    overlay: Map<String, CardPlayState>,
    primaryId: String?,
    anchorId: String? = null,
    newestFirst: Boolean = false,
): Int {
    fun slotOf(id: String?) = id?.let { target -> groups.indexOfFirst { g -> g.any { it.id == target } } }?.takeIf { it >= 0 }
    // DEB-2938 (FR-8) — a newest-first rail starts at its newest, the first slot, never at "the first unwatched".
    return slotOf(anchorId)
        ?: slotOf(primaryId)
        ?: (if (newestFirst) null else slotOf(groups.flatten().firstOrNull { ep -> overlay[ep.id]?.played != true }?.id))
        ?: 0
}

/** R350 (FR-R350-2) — the control that started playback on the series page, and the season open then. */
internal sealed class SeriesReturnFocus {
    abstract val seasonIdx: Int
    /** R350 (FR-R350-2, amended 2026-10-02) — the page's scroll when Play was pressed, so Back lands where it was. */
    data class Play(override val seasonIdx: Int, val scroll: ListScroll? = null) : SeriesReturnFocus()
    data class Shuffle(override val seasonIdx: Int) : SeriesReturnFocus()
    /** [cardId] is the rail slot's first episode id (a multi-episode file's card counts as one). [scroll] is the phone's page, where its list was left (DEB-10872, FR-26). */
    data class Episode(override val seasonIdx: Int, val cardId: String, val scroll: ListScroll? = null) : SeriesReturnFocus()
    /** R365 (FR-R365-9) — the episode the player moved on to (next-up card, *Next*, the rail); the page resolves it to
     *  its season and card with [returnFocusFor] when it is composed again. */
    data class EpisodeId(val episodeId: String, override val seasonIdx: Int = -1) : SeriesReturnFocus()
    /** DEB-5839 (FR-1) — a cast face, a related title or a genre chip opened something; the page's scroll comes with it. */
    data class Cast(override val seasonIdx: Int, val personId: String, val scroll: ListScroll) : SeriesReturnFocus()
    data class Related(override val seasonIdx: Int, val cardId: String, val scroll: ListScroll) : SeriesReturnFocus()
    data class Genre(override val seasonIdx: Int, val scroll: ListScroll) : SeriesReturnFocus()
    /** DEB-11525 (DEB-11501 FR-10) — an extra was played from the Extras tab; Back opens that tab with its card focused. */
    data class Extra(override val seasonIdx: Int, val extraId: String, val scroll: ListScroll) : SeriesReturnFocus()
    /** DEB-11815 (DEB-11800 FR-4) — a title was opened from the Collection tab; Back opens that tab with the same tile focused. */
    data class Collection(override val seasonIdx: Int, val collectionId: String, val cardId: String, val scroll: ListScroll) : SeriesReturnFocus()
}

/**
 * R365 (FR-R365-9) — where Back lands for an episode the player moved on to: the season holding it and its rail card
 * (a multi-episode file's card is its first episode's id); `null` for an id no season holds.
 */
internal fun returnFocusFor(seasons: List<Season>, episodeId: String): SeriesReturnFocus.Episode? {
    seasons.forEachIndexed { si, season ->
        val group = episodeGroups(season.episodes).firstOrNull { g -> g.any { it.id == episodeId } }
        if (group != null) return SeriesReturnFocus.Episode(si, group.first().id)
    }
    return null
}

/**
 * R365 (FR-R365-9, owner decision 2) — what the series page's return target becomes when the player moves on to
 * [nextEpisodeId]: unchanged without a series page below the player (a play from Home's Continue Watching returns to
 * Home, and a target left in a kept store would fire on a later, unrelated visit); unchanged while a shuffle is still
 * running (Back lands on Shuffle, where the viewer started); else that episode.
 */
internal fun moveOnReturnFocus(
    current: SeriesReturnFocus?,
    nextEpisodeId: String,
    shuffleActive: Boolean,
    seriesPageBelow: Boolean,
): SeriesReturnFocus? = when {
    !seriesPageBelow -> current
    shuffleActive -> current
    else -> SeriesReturnFocus.EpisodeId(nextEpisodeId)
}

/** A LazyColumn's scroll: its first visible item and that item's offset. */
internal data class ListScroll(val index: Int, val offset: Int)

/** DEB-9984 (DEB-9895 FR-4) — where a row of a title page was left: the tile, and the row's own scroll. */
internal data class RowPlace(val tileId: String, val scroll: ListScroll)

/**
 * DEB-9984 (DEB-9895 FR-4) — the cast row's and the related row's places. A page opened from a title page and Back is
 * the same visit, and the page is built again on that Back, so the places wait in the store's return target.
 */
internal data class RowPlaces(val cast: RowPlace? = null, val related: RowPlace? = null)

/** DEB-9984 — the tile each row was last on, as the page stands now; it starts from what a return brought back. */
internal class RowsLeft(from: RowPlaces?) {
    var cast: String? = from?.cast?.tileId
    var related: String? = from?.related?.tileId
    fun places(castScroll: ListScroll, relatedScroll: ListScroll) =
        RowPlaces(cast?.let { RowPlace(it, castScroll) }, related?.let { RowPlace(it, relatedScroll) })
}

/**
 * R350 (FR-R350-2) — held by the page's store, which outlives the page (only the top of the navigation stack is
 * composed, so coming back from the player rebuilds the page). Written when a control starts playback, read once
 * when the page is composed again.
 */
class SeriesReturnTarget {
    private var target: SeriesReturnFocus? = null
    private var rows: RowPlaces? = null
    internal fun remember(focus: SeriesReturnFocus) { target = focus }
    /** The control to land on, once. Forgets it either way. With nothing to land on this is a new visit: the rows' places go too. */
    internal fun take(): SeriesReturnFocus? = target.also { target = null; if (it == null) rows = null }
    /** R365 — what is held, without spending it. */
    internal fun peek(): SeriesReturnFocus? = target
    /** DEB-6771 — an arrival from a tile has nothing to return to: a target never read does not outlive it. */
    internal fun clear() { target = null; rows = null }
    /** DEB-9984 (DEB-9895 FR-4) — written as the page goes away, read after [take] when it is built again. */
    internal fun leaveRows(places: RowPlaces) { rows = places }
    internal fun rows(): RowPlaces? = rows
}

/** DEB-5839 (FR-1) — the control the film or series page was left from for a cast face, a related title or a genre chip. */
internal sealed class DetailReturnFocus {
    data object Play : DetailReturnFocus()
    data object Genre : DetailReturnFocus()
    data class Cast(val personId: String) : DetailReturnFocus()
    data class Related(val cardId: String) : DetailReturnFocus()
    /** DEB-11525 (DEB-11501 FR-10) — an extra was played from the Extras tab; Back opens that tab with its card focused. */
    data class Extra(val extraId: String) : DetailReturnFocus()
    /** DEB-11815 (DEB-11800 FR-4) — a title was opened from the Collection tab; Back opens that tab with the same tile focused. */
    data class Collection(val collectionId: String, val cardId: String) : DetailReturnFocus()
}

/**
 * DEB-5839 (FR-1) — held by a title page's store, which outlives the page. Written when a control opens something,
 * read once when the page is composed again; a later arrival finds nothing and focuses Play.
 */
class DetailReturnTarget {
    private var focus: DetailReturnFocus? = null
    private var scroll: ListScroll? = null
    private var rows: RowPlaces? = null
    internal fun remember(focus: DetailReturnFocus, scroll: ListScroll) { this.focus = focus; this.scroll = scroll }
    /** The control and the page's scroll, once. Forgets them either way. With nothing to land on this is a new visit: the rows' places go too. */
    internal fun take(): Pair<DetailReturnFocus, ListScroll>? {
        val f = focus; val sc = scroll
        focus = null; scroll = null
        if (f == null || sc == null) { rows = null; return null }
        return f to sc
    }
    /** DEB-6771 — an arrival from a tile has nothing to return to: a target never read does not outlive it. */
    internal fun clear() { focus = null; scroll = null; rows = null }
    /** DEB-9984 (DEB-9895 FR-4) — written as the page goes away, read after [take] when it is built again. */
    internal fun leaveRows(places: RowPlaces) { rows = places }
    internal fun rows(): RowPlaces? = rows
}
