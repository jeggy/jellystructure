package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.TvExtra
import kotlin.math.roundToInt

/*
 * DEB-11676 (DEB-11501, a-title-shows-its-extras FR-7, FR-10) — the Extras tab on the Samsung app: the rules, with no DOM. It is ravilo-ui's `TitleExtras.kt`
 * (DEB-11525) for the TV, in this module's own words: the data is `MovieDetail.extras` / `SeriesDetail.extras` as the wire sent them, and nothing here derives
 * or invents state. `ScreenDetail` draws it and `screen.css` gives it its look.
 */

/** FR-7 — four across on the TV: 396 × 223 stage px cards, 48 px apart (owner, decision `13b03d69`). */
internal const val EXTRAS_COLUMNS = 4

/** FR-6 — the nine kinds. [wire] is `TvExtra.kind`'s string; a value this build does not know is [EXTRA] (*Extra*). [labelKey] is the shipped table's word. */
internal enum class ExtraKind(val wire: String, val labelKey: String) {
    TRAILER("trailer", "xt.kind.trailer"),
    FEATURETTE("featurette", "xt.kind.featurette"),
    BEHIND("behind_the_scenes", "xt.kind.behind"),
    DELETED("deleted_scene", "xt.kind.deleted"),
    INTERVIEW("interview", "xt.kind.interview"),
    SCENE("scene", "xt.kind.scene"),
    SHORT("short", "xt.kind.short"),
    CLIP("clip", "xt.kind.clip"),
    EXTRA("extra", "xt.kind.extra"),
}

/** FR-6 — the kind a wire string names; any value this build does not know is *Extra*, so a kind added later never breaks a page. */
internal fun extraKindOf(wire: String): ExtraKind = ExtraKind.entries.firstOrNull { it.wire == wire } ?: ExtraKind.EXTRA

/** One heading and the extras under it. A null [heading] draws none. */
internal data class ExtraSection(val heading: String?, val extras: List<TvExtra>)

/**
 * FR-7 — the tab's sections. A film (no [seriesName]) is one section with no heading. A series lists its own extras first under the *series' name*, then
 * *Season N* for each season in the order the wire holds them (the series' own, then by season number, Specials last); a series with only its own extras
 * draws no heading at all. The wire's order is kept inside every section.
 */
internal fun extraSections(extras: List<TvExtra>, seriesName: String?, seasonHeading: (Int) -> String): List<ExtraSection> {
    if (extras.isEmpty()) return emptyList()
    if (seriesName == null) return listOf(ExtraSection(null, extras))
    val own = extras.filter { it.season == null }
    val bySeason = extras.filter { it.season != null }.groupBy { it.season!! }
    return buildList {
        if (own.isNotEmpty()) add(ExtraSection(if (bySeason.isEmpty()) null else seriesName, own))
        for ((n, list) in bySeason) add(ExtraSection(seasonHeading(n), list))
    }
}

/** The runtime in whole minutes (at least 1), or null when the wire has none. */
internal fun extraMinutes(runtimeMs: Long?): Int? = runtimeMs?.takeIf { it > 0 }?.let { ((it + 30_000L) / 60_000L).toInt().coerceAtLeast(1) }

/** The *n percent watched* a started card speaks, 1–99; null for an extra not started or played (the played mark speaks instead). */
internal fun extraPercentWatched(progress: Float, played: Boolean): Int? =
    if (played || progress <= 0f) null else (progress * 100f).roundToInt().coerceIn(1, 99)

/** FR-7 — the card's progress bar: drawn for a started extra that is not played; a played one draws the ✓ instead. */
internal fun extraShowsBar(progress: Float, played: Boolean): Boolean = !played && progress > 0f

/** Where a row of a section sits in the flat order of the tab's extras: [count] cards from [start]. */
internal data class ExtraRowSpan(val section: Int, val start: Int, val count: Int)

/** The rows [sections] lay out at [columns] across; a section always starts a new row. */
internal fun extraRowSpans(sections: List<ExtraSection>, columns: Int = EXTRAS_COLUMNS): List<ExtraRowSpan> {
    val per = columns.coerceAtLeast(1)
    var start = 0
    return buildList {
        sections.forEachIndexed { s, sec ->
            var left = sec.extras.size
            while (left > 0) { val n = minOf(per, left); add(ExtraRowSpan(s, start, n)); start += n; left -= n }
        }
    }
}

/**
 * FR-7 — what a key does from the card at flat [index]: Left and Right stay in the row (nothing wraps), Down and Up keep the column — crossing into the
 * next or the previous section — and fall to the last card of a shorter row; Down from the last row stays, Up from the first row leaves for the tab.
 * Down never skips a row.
 */
internal fun extraStep(spans: List<ExtraRowSpan>, index: Int, key: GridKey): GridStep {
    val row = spans.indexOfFirst { index >= it.start && index < it.start + it.count }
    if (row < 0) return GridStep.Stay
    val span = spans[row]
    val col = index - span.start
    fun at(r: Int): GridStep.To { val s = spans[r]; return GridStep.To(s.start + minOf(col, s.count - 1)) }
    return when (key) {
        GridKey.LEFT -> if (col == 0) GridStep.Stay else GridStep.To(index - 1)
        GridKey.RIGHT -> if (col == span.count - 1) GridStep.Stay else GridStep.To(index + 1)
        GridKey.UP -> if (row == 0) GridStep.LeaveUp else at(row - 1)
        GridKey.DOWN -> if (row == spans.lastIndex) GridStep.Stay else at(row + 1)
    }
}

/**
 * FR-7 — *Kind · n min*, the kind alone when the wire has no runtime. [say] is the shipped table's word for a key and its variables;
 * `up.runtime_min` is the *n min* the episode cards use.
 */
internal fun extraKindLine(extra: TvExtra, say: (String, Map<String, String>) -> String): String {
    val kind = say(extraKindOf(extra.kind).labelKey, emptyMap())
    val minutes = extraMinutes(extra.runtimeMs) ?: return kind
    return "$kind · ${say("up.runtime_min", mapOf("n" to minutes.toString()))}"
}

/** What a screen reader says: *name, kind, n minutes*, then *n percent watched* when started, or *Watched* once played. */
internal fun extraSpoken(extra: TvExtra, say: (String, Map<String, String>) -> String): String {
    val kind = say(extraKindOf(extra.kind).labelKey, emptyMap())
    val minutes = extraMinutes(extra.runtimeMs)
    val head = if (minutes != null) say("xt.card_a11y", mapOf("name" to extra.title, "kind" to kind, "min" to minutes.toString())) else "${extra.title}, $kind"
    val tail = extraPercentWatched(extra.progress, extra.played)?.let { say("xt.card_a11y_started", mapOf("pct" to it.toString())) }
        ?: if (extra.played) say("action.watched", emptyMap()) else null
    return listOfNotNull(head, tail).joinToString(", ")
}

/**
 * FR-10 — what the player is given for an extra: its own name as the title and the title's name as the context line (the kicker). It is a film to the
 * player (`kind` *movie*) with no series, no segments and no episode after it, so no skip-intro, no *Up next* and no credits card rise for it. The title's
 * own play state is never touched: the server files the watch under the extra's id.
 */
internal fun extraPlayRequest(extra: TvExtra, titleName: String): ScreenPlayRequest =
    ScreenPlayRequest(extra.id, dev.jellystructure.shared.tv.MediaKind.MOVIE, extra.title, startOver = false,
        context = ScreenPlayContext("movie", kicker = titleName.takeIf { it.isNotBlank() }))
