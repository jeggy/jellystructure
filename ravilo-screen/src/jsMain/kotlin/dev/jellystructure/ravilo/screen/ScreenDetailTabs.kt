package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.Season
import kotlin.math.ceil

/**
 * DEB-9839 (FR-5, FR-14) — the Samsung page's four tabs, in the order they are drawn. [id] is what the element ids and `data-tab` carry;
 * [labelKey] is the shipped table's word.
 */
internal enum class DetailTab(val id: String, val labelKey: String) {
    EPISODES("episodes", "detail.episodes"),
    RELATED("related", "section.related"),
    CAST("cast", "detail.cast"),
    DETAILS("details", "detail.details"),
}

/** FR-5 — a tab with nothing in it is not drawn; *Episodes* is always drawn on a series; a film with no tab at all has no row. */
internal fun detailTabs(series: Boolean, hasRelated: Boolean, hasCast: Boolean, hasDetails: Boolean): List<DetailTab> = buildList {
    if (series) add(DetailTab.EPISODES)
    if (hasRelated) add(DetailTab.RELATED)
    if (hasCast) add(DetailTab.CAST)
    if (hasDetails) add(DetailTab.DETAILS)
}

/** FR-6 — the tab Left or Right lands on, or null at either end (Left from the first and Right from the last do nothing). */
internal fun neighbourTab(tabs: List<DetailTab>, from: DetailTab, direction: Int): DetailTab? = tabs.getOrNull(tabs.indexOf(from) + direction)

/** FR-4 — the minutes left: the runtime × (1 − progress), rounded up; null when the wire has no runtime or nothing is left. */
internal fun minutesLeft(runtimeMinutes: Int, progress: Float): Int? {
    if (runtimeMinutes <= 0) return null
    // The epsilon is for JS, where 1 − 1/3 times 90 is 60.00000000000001 and would round up to 61: a whole number of minutes left is that number.
    val left = ceil(runtimeMinutes * (1.0 - progress.coerceIn(0f, 1f)) - 1e-6).toInt()
    return left.takeIf { it > 0 }
}

/** FR-7 — the season whose row ends with the *Coming* card: the next episode's own season, else the last counted one (S03E01 after two seasons). */
internal fun comingSeasonIndex(seasons: List<Season>, nextSeason: Int): Int? =
    seasons.firstOrNull { it.index == nextSeason }?.index ?: seasons.filter { it.index >= 1 }.maxOfOrNull { it.index }

/** FR-7 point 4, round 2 (DEB-10329) — a season's cards left to right: oldest to newest, and on a newest-first series newest to oldest, so the *Coming* card leads. */
internal fun <T> episodeRowOrder(oldestFirst: List<T>, newestFirst: Boolean): List<T> = if (newestFirst) oldestFirst.asReversed() else oldestFirst

/**
 * FR-11 — the hero folds while focus is on a tab or below it. A target's `data-row` says where it is: the buttons' row and the bar's keep
 * the hero open, so do the loading shell's target and a failure's button (no row). A list's row is `popup`: the season list is under the
 * hero and folds it, but the film's *More* panel opens inside the hero from a button, so its rows ([morePanel]) keep it open (DEB-10286).
 */
internal fun foldsFor(row: String?, morePanel: Boolean = false): Boolean =
    row != null && row != "actions" && row != "bar" && row != "body" && !(row == "popup" && morePanel)
