package dev.jellystructure.ravilo.screen

import dev.jellystructure.shared.tv.FLAG_STRIP_MAX
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.countFlagStrip
import dev.jellystructure.shared.tv.flagCountryFor
import kotlin.math.ceil

/**
 * DEB-9839 (FR-5, FR-14) — the Samsung page's four tabs, in the order they are drawn. DEB-10873 (DEB-10830, FR-23): *Episodes · Details · Cast & Crew · More Like This*. [id] is what the element ids and `data-tab` carry;
 * [labelKey] is the shipped table's word.
 */
internal enum class DetailTab(val id: String, val labelKey: String) {
    EPISODES("episodes", "detail.episodes"),
    DETAILS("details", "detail.details"),
    /** DEB-11676 (DEB-11501, FR-7) — a title's extras, after *Details*; drawn only when the title has one. */
    EXTRAS("extras", "xt.tab"),
    CAST("cast", "detail.cast"),
    /** DEB-11816 (DEB-11800, FR-4) — the Jellyfin collection(s) the title is in, just before *More Like This*; drawn only when the page has one. The word is [collectionTabKey]'s. */
    COLLECTION("collection", "detail.collection"),
    RELATED("related", "section.related"),
}

/** FR-5 — a tab with nothing in it is not drawn (DEB-11676: *Extras* only when the title has an extra; DEB-11816: *Collection* only when the page carries a collection); *Episodes* is always drawn on a series; a film with no tab at all has no row. */
internal fun detailTabs(series: Boolean, hasRelated: Boolean, hasCast: Boolean, hasDetails: Boolean, hasExtras: Boolean = false, hasCollection: Boolean = false): List<DetailTab> = buildList {
    if (series) add(DetailTab.EPISODES)
    if (hasDetails) add(DetailTab.DETAILS)
    if (hasExtras) add(DetailTab.EXTRAS)   // DEB-11676 (DEB-11501, FR-7): Episodes · Details · Extras · Cast & Crew · More Like This
    if (hasCast) add(DetailTab.CAST)
    if (hasCollection) add(DetailTab.COLLECTION)   // DEB-11816 (DEB-11800, FR-4): … Cast & Crew · Collection · More Like This
    if (hasRelated) add(DetailTab.RELATED)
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

// ── DEB-10873 (DEB-10830 FR-22 to FR-25; DEB-10861 FR-27) — the title page after the owner lived with it ───────────────────────────────

/**
 * FR-27 — the first tab's word. On a series of two or more seasons it names the shown season (*Season 2*, and the page draws its ▾ after it);
 * a one-season series keeps *Episodes*. [say] is the shipped table's word for a key and its variables.
 */
internal fun episodesTabWord(seasonCount: Int, season: Int, say: (String, Map<String, String>) -> String): String =
    if (seasonCount > 1) say("detail.season_n", mapOf("n" to season.toString())) else say(DetailTab.EPISODES.labelKey, emptyMap())

/** FR-27 — the first tab is the season control only on a series with two or more seasons. */
internal fun seasonTabDrawn(seasonCount: Int): Boolean = seasonCount > 1

// ── FR-22 — the flags line ─────────────────────────────────────────────────────────────────────────────────────────────────────────────

/** FR-22 — one group of the hero's flags line: the country codes of the flags drawn and the honest +N ([extra]). */
internal data class HeroFlagGroup(val countries: List<String>, val extra: Int, val names: List<String>)

/** FR-22 — what the flags line draws: the audio group, then the subtitle group (each null with no language at all). */
internal data class HeroFlags(val audio: HeroFlagGroup?, val subtitles: HeroFlagGroup?)

/**
 * FR-22 — one group as R239 counts it ([countFlagStrip], at most [FLAG_STRIP_MAX] flags, a language with no flag passed over, +N counting every
 * language not drawn). [nameOf] gives a language its spoken name, for the sentence a screen reader reads (the first language of each distinct flag).
 */
internal fun heroFlagGroup(languages: List<String>, nameOf: (String) -> String): HeroFlagGroup? {
    if (languages.isEmpty()) return null
    val counts = countFlagStrip(languages)
    if (!counts.hasAnyLanguage) return null
    val seen = HashSet<String>()
    val named = ArrayList<String>()
    for (language in languages) {
        val country = flagCountryFor(language) ?: continue
        if (seen.add(country)) named.add(nameOf(language))
    }
    return HeroFlagGroup(counts.shown, counts.extra, named.take(FLAG_STRIP_MAX))
}

/** FR-22 — the flags line for a title, or null when it has no language in either group (the line then takes no space). */
internal fun heroFlags(audio: List<String>, subtitles: List<String>, nameOf: (String) -> String): HeroFlags? {
    val a = heroFlagGroup(audio, nameOf)
    val s = heroFlagGroup(subtitles, nameOf)
    return if (a == null && s == null) null else HeroFlags(a, s)
}

/** FR-22 — the spoken sentence for one group: *Audio: English, Danish and 9 more.* [more] words the honest +N. */
internal fun flagGroupSentence(label: String, group: HeroFlagGroup, more: (Int) -> String): String {
    val body = buildString {
        append(group.names.joinToString(", "))
        if (group.extra > 0) { if (isNotEmpty()) append(' '); append(more(group.extra)) }
    }
    return "$label: $body."
}

// ── FR-24 — the grids ───────────────────────────────────────────────────────────────────────────────────────────────────────────────────

/** FR-24 — six across on the TV and the Samsung app. */
internal const val GRID_COLUMNS = 6

/** FR-24 — the clear space below a focused row going down: 24 stage px. */
internal const val GRID_FOOT_CLEAR_PX = 24.0

internal enum class GridKey { LEFT, RIGHT, UP, DOWN }

/** What a key does in a grid: move to an item, stay put (the key is consumed), or leave upward for the tab row. */
internal sealed interface GridStep {
    data class To(val index: Int) : GridStep
    data object Stay : GridStep
    data object LeaveUp : GridStep
}

/**
 * FR-24 — where [key] takes focus from item [index] of [count] laid [columns] across. Left from the first of a row and Right from the last
 * stay put (nothing wraps); Down and Up keep the column, and when the row below is shorter focus goes to its last item; Down from the last
 * row does nothing; Up from the first row returns to the tab.
 */
internal fun gridStep(index: Int, count: Int, columns: Int, key: GridKey): GridStep {
    if (count <= 0 || columns <= 0 || index !in 0 until count) return GridStep.Stay
    val row = index / columns
    val lastRow = (count - 1) / columns
    return when (key) {
        GridKey.LEFT -> if (index % columns == 0) GridStep.Stay else GridStep.To(index - 1)
        GridKey.RIGHT -> if (index % columns == columns - 1 || index == count - 1) GridStep.Stay else GridStep.To(index + 1)
        GridKey.UP -> if (row == 0) GridStep.LeaveUp else GridStep.To(index - columns)
        GridKey.DOWN -> when {
            row == lastRow -> GridStep.Stay
            index + columns >= count -> GridStep.To(count - 1)
            else -> GridStep.To(index + columns)
        }
    }
}

/** The grid key a page key is, or null for any other key. */
internal fun gridKeyOf(key: String): GridKey? = when (key) {
    "ArrowLeft" -> GridKey.LEFT
    "ArrowRight" -> GridKey.RIGHT
    "ArrowUp" -> GridKey.UP
    "ArrowDown" -> GridKey.DOWN
    else -> null
}

/**
 * FR-24 — how far the page scrolls for a grid item whose top is [top] and foot [bottom] (viewport px) in a window running from [windowTop] to
 * [windowBottom]: none while it is wholly inside, going down just far enough that its foot is [clearPx] above the window's foot, going up just
 * far enough that its top is the window's top. Positive scrolls the content up. An item taller than the window rests with its top at the window's.
 */
internal fun gridScrollDelta(top: Double, bottom: Double, windowTop: Double, windowBottom: Double, clearPx: Double = GRID_FOOT_CLEAR_PX): Double = when {
    top < windowTop -> top - windowTop
    (bottom - top) + clearPx > windowBottom - windowTop -> top - windowTop
    bottom > windowBottom - clearPx -> bottom - (windowBottom - clearPx)
    else -> 0.0
}

// ── FR-25 — the tabs move ───────────────────────────────────────────────────────────────────────────────────────────────────────────────────

/** FR-25 — a move lands 220 ms after the last press. */
internal const val TAB_MOVE_MS = 220L

/** FR-25 — the outgoing content has faded out by 45 % of the move (100 ms). */
internal const val TAB_OUT_FADE_MS = 100L

/** FR-25 — the incoming content starts at 25 % of the move (55 ms)… */
internal const val TAB_IN_START_MS = 55L

/**
 * FR-25 (build note, DEB-10870) — …but a tab that was the target for under 120 ms is never built, so the incoming content is built when 120 ms
 * have passed with no further press, and it comes in over what is left of the move (a lone press still lands at 220 ms).
 */
internal const val TAB_BUILD_AFTER_MS = 120L

/** FR-25 — the open tab's bar arrives at 80 % of the move (176 ms). */
internal const val TAB_BAR_MS = 176

/** FR-25 — the outgoing content moves 48 stage px toward the side it lies on; the incoming one comes in from 120 px. */
internal const val TAB_OUT_SHIFT_PX = 48.0
internal const val TAB_IN_SHIFT_PX = 120.0

/** One tab's content as it is drawn at an instant: [offsetPx] along x, [alpha] 0..1. */
internal data class TabLayer(val tab: DetailTab, val offsetPx: Double, val alpha: Double)

/** The ease-out both fades and both slides use: `1 − (1 − t)³`. */
internal fun easeOut(t: Double): Double {
    val x = 1.0 - t.coerceIn(0.0, 1.0)
    return 1.0 - x * x * x
}

/**
 * FR-25 — one move: the [outgoing] content (null when nothing was on screen), the [target] it comes to, and which side the target lies on
 * ([side] +1 to the right of what was open, −1 to its left). A move that interrupts another starts from where that one was drawn:
 * [outFromOffset] and [outFromAlpha] are the outgoing layer's state at [startMs], and a [target] that is already the layer drawn
 * ([inFromAlpha] > 0) continues from its drawn state and needs no build.
 */
internal data class TabMove(
    val outgoing: DetailTab?,
    val outFromOffset: Double,
    val outFromAlpha: Double,
    val target: DetailTab,
    val side: Int,
    val startMs: Long,
    val inFromOffset: Double,
    val inFromAlpha: Double,
) {
    /** Milliseconds from the start at which the target is built: at once when it is already on screen, else [TAB_BUILD_AFTER_MS]. */
    val buildAtMs: Long get() = if (inFromAlpha > 0.0) 0L else TAB_BUILD_AFTER_MS

    fun settled(nowMs: Long): Boolean = nowMs - startMs >= TAB_MOVE_MS

    /** The outgoing layer at [nowMs], or null once it has faded out. */
    fun outgoingLayer(nowMs: Long): TabLayer? {
        val tab = outgoing ?: return null
        val elapsed = (nowMs - startMs).coerceAtLeast(0L)
        if (elapsed >= TAB_OUT_FADE_MS || outFromAlpha <= 0.0) return null
        val eased = easeOut(elapsed.toDouble() / TAB_MOVE_MS)
        val rest = -side * TAB_OUT_SHIFT_PX
        return TabLayer(tab, outFromOffset + (rest - outFromOffset) * eased, outFromAlpha * (1.0 - elapsed.toDouble() / TAB_OUT_FADE_MS))
    }

    /** The incoming layer at [nowMs], or null while the target is not built yet. */
    fun incomingLayer(nowMs: Long): TabLayer? {
        val elapsed = (nowMs - startMs).coerceAtLeast(0L)
        if (elapsed < buildAtMs) return null
        if (elapsed >= TAB_MOVE_MS) return TabLayer(target, 0.0, 1.0)
        val begin = maxOf(TAB_IN_START_MS, buildAtMs)
        val p = easeOut((elapsed - begin).coerceAtLeast(0L).toDouble() / (TAB_MOVE_MS - begin))
        val fromOffset = if (inFromAlpha > 0.0) inFromOffset else side * TAB_IN_SHIFT_PX
        return TabLayer(target, fromOffset * (1.0 - p), inFromAlpha + (1.0 - inFromAlpha) * p)
    }

    /** What is drawn at [nowMs]: at most the outgoing layer and the incoming one, outgoing first. */
    fun layers(nowMs: Long): List<TabLayer> = listOfNotNull(outgoingLayer(nowMs), incomingLayer(nowMs))

    /**
     * The tabs that are built at [nowMs]: the outgoing one until the incoming is built (so the content's height does not collapse between the
     * two), then the target. A tab passed through in under [TAB_BUILD_AFTER_MS] is never in this list.
     */
    fun built(nowMs: Long): List<DetailTab> {
        if (settled(nowMs)) return listOf(target)
        val elapsed = (nowMs - startMs).coerceAtLeast(0L)
        val out = outgoing?.takeIf { it != target }
        return buildList {
            if (out != null && (elapsed < buildAtMs || outgoingLayer(nowMs) != null)) add(out)
            if (elapsed >= buildAtMs) add(target)
        }
    }

    companion object {
        /**
         * FR-25 — the move a press at [nowMs] starts: from [shown] (the tab the last move was heading for) to [to], on the order [tabs] are drawn in.
         * When [previous] is still moving, the layer drawn most strongly at [nowMs] becomes the outgoing one from its drawn offset and alpha, so only
         * one move is ever on screen; a layer that was never built is not drawn.
         */
        fun restart(previous: TabMove?, tabs: List<DetailTab>, shown: DetailTab, to: DetailTab, nowMs: Long): TabMove {
            val side = if (tabs.indexOf(to) >= tabs.indexOf(shown)) 1 else -1
            val moving = previous?.takeIf { !it.settled(nowMs) }
            val drawn = moving?.layers(nowMs)?.filter { it.alpha > 0.0 }?.maxByOrNull { it.alpha }
            return when {
                moving == null -> TabMove(shown, 0.0, 1.0, to, side, nowMs, 0.0, 0.0)   // nothing was moving: the shown tab is on screen, whole
                drawn == null -> TabMove(null, 0.0, 0.0, to, side, nowMs, 0.0, 0.0)     // a move with nothing on screen yet: a tab never built is not drawn
                drawn.tab == to -> TabMove(null, 0.0, 0.0, to, side, nowMs, drawn.offsetPx, drawn.alpha)
                else -> TabMove(drawn.tab, drawn.offsetPx, drawn.alpha, to, side, nowMs, 0.0, 0.0)
            }
        }
    }
}
