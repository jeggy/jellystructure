package dev.jellystructure.ravilo.screen

import dev.jellystructure.ravilo.i18n.t
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.SubtitleVariant
import dev.jellystructure.shared.tv.subtitleEntriesOf
import dev.jellystructure.shared.tv.NextAiring
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.RatingBadge
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.shared.tv.TileShape
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvApiError
import dev.jellystructure.shared.tv.TvCollection
import dev.jellystructure.shared.tv.TvExtra
import dev.jellystructure.shared.tv.TvImdbRating
import dev.jellystructure.shared.tv.aboutRows
import dev.jellystructure.shared.tv.airDateText
import dev.jellystructure.shared.tv.canonicalLanguage
import dev.jellystructure.shared.tv.flagCountryFor
import dev.jellystructure.shared.tv.languageName
import dev.jellystructure.shared.tv.languageNameIn
import dev.jellystructure.shared.tv.episodeCode
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlin.js.Date
import kotlin.math.roundToLong
import org.w3c.dom.HTMLElement

/** What the primary button of a series' page does with [episode]. */
internal enum class SeriesPrimaryMode { PLAY, RESUME, START_OVER }

/** [lastPart] is the last episode number of a multi-episode file that shares [episode]'s id (the kicker reads `S01E01–E03`). */
internal data class SeriesPrimary(val episode: Episode, val season: Int, val lastPart: Int, val mode: SeriesPrimaryMode)

/** Mirrors ravilo-ui's `Episode.isCatalogOnly`: a path id or a `#` suffix is a catalog row, never a file that plays. */
private fun Episode.playable() = !id.startsWith("/") && !id.contains('#')

/**
 * DEB-11438 (DEB-9839, FR-9; R325) — a *Details* language's name in the viewer's language [lang]: `langname.<code>` from the shipped i18n files,
 * then the English table, then the code itself.
 */
internal fun detailsLanguageName(code: String, lang: String): String =
    languageNameIn(code) { key, vars -> t(key, lang, vars) } ?: code.uppercase()

/**
 * DEB-4660 (FR-7) — the episode a series' primary button plays, from what the server said about the viewer. It never offers a
 * watched episode (owner, 10-29): the server names the next one (`continue_episode_id`, R306/R375) and this only checks the
 * answer. Order, as ravilo-ui's `primaryEpisodeId`: a newest-first series' newest counted episode; on a finished series the
 * episode the server names for a re-watch, else the first counted one as *Start over* (when the server can clear it, R343);
 * else the Continue Watching episode, one in progress, the first unwatched counted episode, the first counted, any.
 * *Counted* is R346's: season 1 or later with a Jellyfin item. Null = nothing in it can play.
 */
internal fun seriesPrimary(detail: SeriesDetail, seriesId: String, overlay: Map<String, CardPlayState>): SeriesPrimary? {
    val counted = detail.seasons.filter { it.index >= 1 }.sortedBy { it.index }
        .flatMap { s -> s.episodes.filter { it.playable() }.sortedBy { it.episodeNumber }.map { s.index to it } }
    val all = detail.seasons.flatMap { s -> s.episodes.filter { it.playable() }.map { s.index to it } }
    val played = { id: String -> overlay[id]?.played == true }
    val inProgress = { id: String -> overlay[id].let { it != null && !it.played && it.resumeMs > 0 } }
    val finished = counted.isNotEmpty() && counted.all { played(it.second.id) }
    val named = overlay[seriesId]?.continueEpisodeId
    val started = counted.any { overlay[it.second.id].let { ps -> ps != null && (ps.played || ps.resumeMs > 0) } }
    fun pick(entry: Pair<Int, Episode>, mode: SeriesPrimaryMode): SeriesPrimary {
        val last = counted.lastOrNull { it.second.id == entry.second.id }?.second?.episodeNumber ?: entry.second.episodeNumber
        return SeriesPrimary(entry.second, entry.first, last, mode)
    }
    if (detail.newestFirst) counted.lastOrNull()?.let { return pick(it, if (inProgress(it.second.id)) SeriesPrimaryMode.RESUME else SeriesPrimaryMode.PLAY) }
    if (finished) {
        named?.let { id -> counted.firstOrNull { it.second.id == id } }?.let { return pick(it, SeriesPrimaryMode.RESUME) }
        return pick(counted.first(), if (detail.startOver) SeriesPrimaryMode.START_OVER else SeriesPrimaryMode.PLAY)
    }
    val entry = named?.takeIf { !played(it) || inProgress(it) }?.let { id -> all.firstOrNull { it.second.id == id } }
        ?: all.firstOrNull { inProgress(it.second.id) }
        ?: counted.firstOrNull { !played(it.second.id) }
        ?: counted.firstOrNull()
        ?: all.firstOrNull()
        ?: return null
    return pick(entry, if (started) SeriesPrimaryMode.RESUME else SeriesPrimaryMode.PLAY)
}

/**
 * DEB-4660 (FR-7) — a title's page. The server owns every fact on it: the labels come from `getPlaystate`, and `setPlayed` and
 * `setFavorite` change them by their answer (a refused write leaves the button as it was; nothing is flipped here first).
 * The page loads itself and calls [onChange] when it has something new to draw; the router owns focus and Back.
 */
internal class ScreenDetail(
    private val api: TvApiClient,
    private val serverUrl: String,
    private val id: String,
    private val kind: MediaKind,
    private val fallbackTitle: String,
    private val onChange: (ScreenDetail) -> Unit,
    private val onPlay: (ScreenPlayRequest) -> Unit,
    /** DEB-5631 (FR-49) — OK on a face: the person and the title the face was on. */
    private val onPerson: (Person, String) -> Unit = { _, _ -> },
    /** DEB-5649 (FR-51) — the poster tiles' maker: Home's own tile, so the row looks like every other poster tile. */
    private val tiles: ScreenHome? = null,
    /** DEB-5649 (FR-51) — OK on a *More like this* tile: that card's page, over this one. */
    private val onTitle: (MediaCard) -> Unit = {},
    /** DEB-10104 (DEB-9839, FR-6) — the page moved focus itself (a tab opened, a list closed): the route's focus id, set before the redraw it asks for. */
    private val onFocusId: (String) -> Unit = {},
    /** DEB-10873 (FR-25) — a tab's content was built in place, after the page drew (a move between tabs): its tiles ask for their art as a focus move would. */
    private val onBuilt: () -> Unit = {},
) {
    private var movie: MovieDetail? = null
    private var series: SeriesDetail? = null
    private var overlay: Map<String, CardPlayState> = emptyMap()
    private var loading = false
    private var busy = false
    private var failure: Int? = null
    private var season = Int.MIN_VALUE
    private var reading = false
    private var readAgain = false
    /** DEB-10104 (DEB-9839, FR-5) — the open tab, the viewer's own, kept across redraws and across a page that covers this one; null = the first drawn. */
    private var tab: DetailTab? = null

    /** DEB-10873 (FR-25) — the move between tabs that is on screen, or null when the open tab has landed; one at a time, restarted by each press. */
    private var move: TabMove? = null
    private var ticking = false

    /** FR-8, FR-4 — the one list that is open over the page: [POPUP_SEASONS] or [POPUP_MORE]. */
    private var popup: String? = null

    /** FR-1, FR-9 — the hero's synopsis was cut by its two lines, so *Details* holds it whole; known once the page is in the DOM. */
    private var synopsisCut = false

    // DEB-5578 (DEB-5576, FR-31) — what the last draw left in the mount, so a redraw keeps the page still (see render).
    private var drawn: HTMLElement? = null
    private var drawnSeason = Int.MIN_VALUE
    private var backdrop: HTMLElement? = null
    private var logo: HTMLElement? = null
    private var logoLoaded = false
    private var titleNode: HTMLElement? = null

    /** DEB-5698 (FR-64) — a push said the playstate changed while another route covered this page: it is read when the page shows. */
    private var stale = false

    /** DEB-9863 (FR-68) — the language changed in Settings while this page was under it: what the server worded is read again when the page shows. */
    private var reword = false
    private var rewording = false

    val ready get() = movie != null || series != null

    /** DEB-5648 (FR-50) — the page's own reads failed, so nothing on it will ever be ready. */
    val failed get() = failure != null

    /** The primary button: where focus lands when the page has drawn. */
    val primaryFocusId = "detail-play"

    /**
     * DEB-5396 (DEB-5394, FR-35) — the item Play would play, the one the router warms an encode for: the film, or the series' primary
     * episode (what [seriesPrimary] names from the overlay as it is now, so an FR-31 re-read that moves it moves this). Null until the
     * page has drawn, and for a series nothing in which can play.
     */
    fun prewarmTarget(): String? = when {
        movie != null -> id
        else -> series?.let { seriesPrimary(it, id, overlay)?.episode?.id }
    }

    /** The series whose remembered audio the prewarm asks for (FR-23); null for a film, as a start's own. */
    val prewarmSeriesId: String? get() = if (series != null) id else null

    /** The cause of the failed read, for the router's failure view and its Sign in; null while the page has not failed. */
    val failureKind get() = failure?.let(ScreenLoadKind::of)

    /** DEB-5696 (FR-60) — Retry on a failed page: it is asked for again, so the router's next [load] runs. */
    fun retry() {
        if (loading) return
        failure = null
    }

    fun load() {
        if (loading || ready || failure != null) return   // a failed page is not retried by every redraw; leaving it and coming back is
        loading = true
        // DEB-5024 (FR-24) — Android TV's DetailPrewarm moment: measure this TV's path while the viewer reads the page. The server
        // answers 204 when it was measured within 24 h, so opening more pages costs nothing; nothing waits on it.
        GlobalScope.launch { api.probe() }
        GlobalScope.launch {
            if (kind == MediaKind.SERIES) {
                val result = runCatching { api.getSeries(id) }
                val detail = result.getOrNull()
                if (detail != null) {
                    val ids = (listOf(id) + detail.seasons.flatMap { s -> s.episodes.map { it.id } }).distinct()
                    overlay = runCatching { api.getPlaystate(ids) }.getOrDefault(emptyMap())
                    series = detail
                    season = seriesPrimary(detail, id, overlay)?.season ?: detail.seasons.firstOrNull()?.index ?: 0
                } else failure = (result.exceptionOrNull() as? TvApiError.Http)?.status ?: 0
            } else {
                val result = runCatching { api.getMovie(id) }
                val detail = result.getOrNull()
                if (detail != null) {
                    overlay = runCatching { api.getPlaystate(listOf(id)) }.getOrDefault(emptyMap())
                    movie = detail
                } else failure = (result.exceptionOrNull() as? TvApiError.Http)?.status ?: 0
            }
            loading = false
            onChange(this@ScreenDetail)
            if (readAgain) { readAgain = false; refresh() }
        }
    }

    /**
     * DEB-5050 (DEB-5047, FR-31) — Android TV's FR-R351-7: the page reads `getPlaystate` again for the title (a series: the series and
     * every episode) because it can have changed — it is shown again after the player, or the events socket pushed `home_changed` or
     * `playstate_changed`. The old values stay until new ones arrive; a failed read, or one that answers `{}`, keeps them. One read at
     * a time: a call during one asks for exactly one more after it, never a queue. Nothing is drawn but [onChange]'s plain redraw,
     * so focus and the season pill stay where they were and no skeleton appears. A page still loading reads once it has loaded.
     * DEB-5578 (DEB-5576, FR-31 amended) — an answer equal to what the page holds, for every id it asked for, draws nothing: the
     * server's 20 s push is mostly that, and the page's DOM is not touched.
     */
    fun refresh() {
        stale = false
        if (!ready) { if (loading) readAgain = true; return }
        if (reading) { readAgain = true; return }
        reading = true
        GlobalScope.launch {
            do {
                readAgain = false
                val ids = series?.let { s -> (listOf(id) + s.seasons.flatMap { sn -> sn.episodes.map { it.id } }).distinct() } ?: listOf(id)
                val fresh = runCatching { api.getPlaystate(ids) }.getOrNull()
                var changed = false
                if (!fresh.isNullOrEmpty() && ids.any { fresh[it] != overlay[it] }) { overlay = fresh; changed = true }
                // DEB-11676 (DEB-11501, FR-7, FR-10) — an extra's started / played state is on the title's own answer, so a title that has extras reads it again.
                if (extras().isNotEmpty() && readExtras()) changed = true
                if (changed) onChange(this@ScreenDetail)
            } while (readAgain)
            reading = false
        }
    }

    /**
     * DEB-5698 (DEB-5685, FR-64) — another route covers this page: it keeps its data and lets go of its drawn nodes (the page, the backdrop, the
     * logo, the title), which would otherwise stay in memory for as long as the route stays in the stack. [render] draws it again from the data
     * when it shows; held data is not a load, so no skeleton and no fade (FR-20).
     */
    fun cover() {
        move = null
        drawn = null
        backdrop = null
        logo = null
        logoLoaded = false
        titleNode = null
    }

    /** FR-64 — the events socket pushed while this page was under another route: it reads when it shows, not now. */
    fun markStale() { stale = true }

    /** FR-64 — the page shows: a read it was told about while covered is made now (FR-31 decides whether the answer redraws). */
    fun shown() {
        if (stale) refresh()
        if (reword) readFacts()
    }

    /** DEB-9863 (FR-68) — Settings changed the language: the genre names this page holds are the server's, in the language it was asked in. */
    fun languageChanged() { reword = true }

    /**
     * DEB-9863 (FR-68) — the title's facts, read again in the language now on screen. The page draws what it holds until the answer comes
     * and keeps it if none does; the season, the open overview and the play state are the viewer's and stay. A page that holds nothing
     * yet is left to its own [load], which asks in the new language anyway; one still loading asks once that answer has drawn.
     */
    private fun readFacts() {
        if (loading || rewording) return
        reword = false
        if (!ready) return
        rewording = true
        GlobalScope.launch {
            var changed = false
            if (series != null) {
                runCatching { api.getSeries(id) }.getOrNull()?.takeIf { it != series }?.let { fresh ->
                    series = fresh
                    if (fresh.seasons.none { it.index == season }) season = seriesPrimary(fresh, id, overlay)?.season ?: fresh.seasons.firstOrNull()?.index ?: 0
                    changed = true
                }
            } else {
                runCatching { api.getMovie(id) }.getOrNull()?.takeIf { it != movie }?.let { movie = it; changed = true }
            }
            rewording = false
            if (changed) onChange(this@ScreenDetail)
        }
    }

    // ── What OK does ──────────────────────────────────────────────────────────

    fun activate(element: HTMLElement) {
        when (element.getAttribute("data-action")) {
            "play" -> play(startOver = false)
            "start-over" -> play(startOver = true)
            // DEB-11497 (FR-30) — My List is More's first row: the list closes at once and the server's answer redraws the word. The app has no note surface.
            "list" -> { closePopup(MORE_ID); write { api.setFavorite(id, overlay[id]?.favorite != true)?.let { mapOf(id to it) } } }
            // FR-4 — a film's Mark Watched lives in More: the list closes at once and the server's answer redraws the word.
            "watched" -> { closePopup(MORE_ID); write { api.setPlayed(id, overlay[id]?.played != true) } }
            "watched-ep" -> element.getAttribute("data-episode-id")?.let(::toggleEpisode)
            "more-open" -> openPopup(POPUP_MORE, "$MORE_ROW_PREFIX${0}")
            "season-open" -> openPopup(POPUP_SEASONS, "$SEASON_ROW_PREFIX$season")
            "season" -> element.getAttribute("data-season")?.toIntOrNull()?.let { season = it; closePopup(SEASON_CONTROL_ID, redraw = false); onChange(this) }
            "related" -> element.getAttribute("data-related")?.toIntOrNull()?.let { index -> related().getOrNull(index)?.let(onTitle) }
            // DEB-11816 (DEB-11800, FR-5, FR-3) — OK on a collection's member opens its page; on the opened title's own tile it takes focus back to the primary button.
            "collection" -> element.getAttribute("data-collection")?.toIntOrNull()?.let { index ->
                collectionTiles(collections()).getOrNull(index)?.let { card -> if (isThisTitle(card, id)) onFocusId(primaryFocusId) else onTitle(card) }
            }
            // DEB-11676 (DEB-11501, FR-10) — OK on an extra's card plays it in the normal player, from the server's resume point.
            "extra" -> element.getAttribute("data-extra")?.toIntOrNull()?.let { index -> extras().getOrNull(index)?.let { onPlay(extraPlayRequest(it, (movie?.card ?: series?.card)?.title ?: fallbackTitle)) } }
            "person" -> element.getAttribute("data-person")?.toIntOrNull()?.let { index ->
                cast().getOrNull(index)?.let { onPerson(it, (movie?.card ?: series?.card)?.title ?: fallbackTitle) }
            }
            "episode" -> element.getAttribute("data-episode-id")?.let { episodeId -> seasonEpisodes().firstOrNull { it.second.id == episodeId }?.let { playEpisode(it.first, it.second, startOver = false) } }
        }
    }

    // ── Tabs, lists and the fold (DEB-9839, FR-6, FR-8, FR-11) ────────────────

    private fun openPopup(which: String, focus: String) {
        popup = which
        onFocusId(focus)
        onChange(this)
    }

    /** Closes the open list and puts focus on [opener]; true when one was open. [redraw] false when the caller redraws next anyway. */
    private fun closePopup(opener: String, redraw: Boolean = true): Boolean {
        if (popup == null) return false
        popup = null
        onFocusId(opener)
        if (redraw) onChange(this)
        return true
    }

    /** FR-4, FR-8 — Back closes an open list first, with focus on its control; any other Back leaves the page. */
    fun back(): Boolean = when (popup) {
        POPUP_MORE -> closePopup(MORE_ID)
        POPUP_SEASONS -> closePopup(SEASON_CONTROL_ID)
        else -> false
    }

    /**
     * FR-6 — the keys that are the page's and not the router's spatial move. [focusId] is where focus is, [rowFocus] the route's last
     * target per row. Returns true when it handled the key; it has then set the route's focus id ([onFocusId]) and, when the page must be
     * drawn again, asked for it ([onChange]); the router puts focus on that id.
     */
    fun key(key: String, focusId: String, rowFocus: Map<String, String>): Boolean {
        if (!ready) return false
        val element = document.getElementById(focusId) as? HTMLElement ?: return false
        val row = element.getAttribute("data-row")
        // An open list owns the arrows: Up and Down walk its rows, Left and Right stay in it, and nothing leaves it but Back or OK.
        if (popup != null) {
            if (row != "popup") return false
            val found = element.parentElement?.querySelectorAll(".detail-pop-row")
            val rows = (0 until (found?.length ?: 0)).mapNotNull { found?.item(it) as? HTMLElement }
            when (key) {
                "ArrowDown" -> rows.getOrNull(rows.indexOf(element) + 1)?.let { onFocusId(it.id) }
                "ArrowUp" -> rows.getOrNull(rows.indexOf(element) - 1)?.let { onFocusId(it.id) }
                "ArrowLeft", "ArrowRight" -> {}
                else -> return false
            }
            return true
        }
        val tabs = tabs()
        val open = openTab(tabs)
        when (row) {
            // Down from any button focuses the OPEN tab, never the first one.
            "actions" -> when (key) {
                "ArrowDown" -> if (open != null) { onFocusId("$TAB_PREFIX${open.id}"); return true }
                // Up leaves for the bar, on the item it last had. It is not left to the spatial move: pressed while the hero is still unfolding (250 ms),
                // that move measures the tab row where the fold has it, above the button, and goes back to it.
                "ArrowUp" -> {
                    val last = rowFocus["bar"]?.takeIf { document.getElementById(it) != null } ?: "nav-home"
                    if (document.getElementById(last) != null) { onFocusId(last); return true }
                }
            }
            "tabs" -> when (key) {
                // The tab that has focus opens and its content slides in (FR-25), in place: the row stays, so the bar can travel; the ends do nothing.
                "ArrowLeft", "ArrowRight" -> {
                    val next = open?.let { neighbourTab(tabs, it, if (key == "ArrowLeft") -1 else 1) }
                    if (next != null) { showTab(tabs, open, next); onFocusId("$TAB_PREFIX${next.id}") }
                    return true
                }
                // Up returns to the button last left, the primary the first time.
                "ArrowUp" -> {
                    val last = rowFocus["actions"]?.takeIf { document.getElementById(it) != null } ?: primaryFocusId
                    onFocusId(last)
                    return true
                }
                // A tab with nothing under it (Details, FR-14's build note: its genres are text) has no focus stop to go down to; the key is
                // consumed there, since left to the spatial move it finds no target below and falls back to the page's first one, the primary.
                "ArrowDown" -> { settleMove(); contentEntry(open)?.let { onFocusId(it) }; return true }
            }
            // DEB-10861 (FR-27) — the season control is the first tab now, so Up from a card is the Episodes tab, always.
            "episodes" -> if (key == "ArrowUp") { onFocusId("$TAB_PREFIX${DetailTab.EPISODES.id}"); return true }
            // DEB-11676 (DEB-11501, FR-7) — the Extras grid, four across, its sections one after the other: Down keeps the column and never skips a row.
            "extras" -> {
                val k = gridKeyOf(key) ?: return false
                val at = focusId.substringAfterLast('-').toIntOrNull() ?: return false
                when (val step = extraStep(extraSpans(), at, k)) {
                    is GridStep.To -> onFocusId("$EXTRA_PREFIX${step.index}")
                    GridStep.LeaveUp -> open?.let { onFocusId("$TAB_PREFIX${it.id}") }
                    GridStep.Stay -> {}
                }
                return true
            }
            // DEB-11816 (DEB-11800, FR-5, FR-6) — the Collection grid, six across, a collection's heading above its own rows: focus walks it by index, Down never skips a row.
            "collection" -> {
                val k = gridKeyOf(key) ?: return false
                val at = focusId.substringAfterLast('-').toIntOrNull() ?: return false
                when (val step = collectionStep(collectionSpans(), at, k)) {
                    is GridStep.To -> onFocusId("$COLLECTION_PREFIX${step.index}")
                    GridStep.LeaveUp -> open?.let { onFocusId("$TAB_PREFIX${it.id}") }
                    GridStep.Stay -> {}
                }
                return true
            }
            // DEB-10830 (FR-24) — a grid six across: the page walks it by index, since the spatial move would let Right from a short last row find the row above.
            "related", "cast" -> {
                val k = gridKeyOf(key) ?: return false
                val at = focusId.substringAfterLast('-').toIntOrNull() ?: return false
                when (val step = gridStep(at, if (row == "related") related().size else cast().size, GRID_COLUMNS, k)) {
                    is GridStep.To -> onFocusId("detail-$row-${step.index}")
                    GridStep.LeaveUp -> open?.let { onFocusId("$TAB_PREFIX${it.id}") }
                    GridStep.Stay -> {}
                }
                return true
            }
        }
        return false
    }

    /** FR-27 — where Down from the Episodes tab goes: the row, on its UP NEXT card. FR-24 — a grid's tab enters it at its first item. */
    private fun contentEntry(open: DetailTab?): String? = when (open) {
        DetailTab.EPISODES -> rowEntry()
        DetailTab.EXTRAS -> "${EXTRA_PREFIX}0".takeIf { extras().isNotEmpty() }
        DetailTab.COLLECTION -> "${COLLECTION_PREFIX}0".takeIf { collectionSpans().isNotEmpty() }
        DetailTab.RELATED -> "detail-related-0"
        DetailTab.CAST -> "detail-cast-0"
        else -> null
    }

    /** FR-7 — the *UP NEXT* card of the shown season, else its first card. */
    private fun rowEntry(): String? {
        val list = seasonEpisodes()
        val next = overlay[id]?.continueEpisodeId
        // A newest-first series has no UP NEXT card (FR-7 point 4): Down lands on the first real card, the newest.
        val index = if (series?.newestFirst == true) 0 else list.indexOfFirst { it.second.id == next }.takeIf { it >= 0 } ?: 0
        return "detail-ep-$index".takeIf { list.isNotEmpty() }
    }

    /**
     * FR-11 — the hero folds while focus is on a tab or below it, and unfolds on a button or in the bar. [row] is the focused target's
     * `data-row`. The fold is one class on the page: the CSS moves the part under the hero by transform and fades the hero and the band.
     */
    fun fold(row: String?) {
        drawn?.classList?.toggle("folded", foldsFor(row, morePanel = popup == POPUP_MORE))
    }

    private fun tabs(): List<DetailTab> = detailTabs(
        series = series != null, hasRelated = related().isNotEmpty() && tiles != null, hasCast = cast().isNotEmpty(), hasDetails = hasDetails(),
        hasExtras = extras().isNotEmpty(), hasCollection = collections().isNotEmpty() && tiles != null,
    )

    private fun openTab(tabs: List<DetailTab> = tabs()): DetailTab? = tabs.firstOrNull { it == tab } ?: tabs.firstOrNull()

    /** FR-5 — *Details* has something when a genre, a language, an About row or a synopsis the hero cut is there. */
    private fun hasDetails(): Boolean {
        val facts = (movie?.about ?: series?.about)?.let { aboutRows(it, series != null) { key, vars -> t(key, ScreenLanguage.lang, vars) } }.orEmpty()
        return (movie?.genres ?: series?.genres.orEmpty()).isNotEmpty() ||
            (movie?.audioLanguages ?: series?.audioLanguages.orEmpty()).isNotEmpty() || (movie?.subtitleLanguages ?: series?.subtitleLanguages.orEmpty()).isNotEmpty() ||
            facts.isNotEmpty() || synopsisCut
    }

    /** A write-through: the server's answer replaces what was drawn, and a refusal changes nothing. One at a time. */
    private fun write(call: suspend () -> Map<String, CardPlayState>?) {
        if (busy) return
        busy = true
        GlobalScope.launch {
            val answer = runCatching { call() }.getOrNull()
            if (answer != null) overlay = overlay + answer
            busy = false
            onChange(this@ScreenDetail)
        }
    }

    /**
     * DEB-5651 (DEB-5640, FR-53) — Android TV's `markGroup`: the toggle under an episode tile writes the opposite of what the server last
     * said for the whole file (a multi-episode file's every episode). The page does not flip it; the answer's play-state map redraws it.
     */
    private fun toggleEpisode(episodeId: String) {
        val group = series?.seasons?.firstOrNull { it.index == season }?.episodes.orEmpty().filter { it.playable() && it.id == episodeId }
        if (group.isEmpty()) return
        write { api.setPlayed(episodeId, overlay[episodeId]?.played != true, group.map { it.id }) }
    }

    private fun play(startOver: Boolean) {
        val m = movie
        if (m != null) {
            // Resume starts with no position: the server's playstate decides where, as it does for every start. Start over names 0.
            onPlay(ScreenPlayRequest(id, MediaKind.MOVIE, m.card.title, startOver = startOver,
                context = ScreenPlayContext("movie", logoUrl = m.logoUrl, logoInk = m.logoInk, segments = m.segments)))
            return
        }
        val s = series ?: return
        val primary = seriesPrimary(s, id, overlay) ?: return
        playEpisode(primary.season, primary.episode, primary.mode == SeriesPrimaryMode.START_OVER, primary.lastPart)
    }

    private fun playEpisode(seasonIndex: Int, episode: Episode, startOver: Boolean, lastPart: Int = episode.episodeNumber) {
        val s = series ?: return
        val counted = countedEpisodes(s)
        val at = counted.indexOfFirst { it.second.id == episode.id }
        val after = if (s.newestFirst || at < 0) emptyList() else counted.drop(at + 1).filter { it.second.id != episode.id }.distinctBy { it.second.id }
        val next = after.firstOrNull()
        onPlay(ScreenPlayRequest(episode.id, MediaKind.MOVIE, episode.title, startOver = startOver,
            context = ScreenPlayContext("episode", kicker = episodeCode(seasonIndex, episode.episodeNumber, lastPart), seriesId = id, seriesName = s.card.title,
                logoUrl = s.logoUrl, logoInk = s.logoInk, segments = episode.segments,
                nextId = next?.second?.id, nextTitle = next?.second?.title, nextKicker = next?.let { episodeCode(it.first, it.second.episodeNumber) },
                following = after.map { ScreenFollowing(it.second.id, it.second.title, episodeCode(it.first, it.second.episodeNumber), it.second.segments) },
                seasons = railSeasons(s), newestFirst = s.newestFirst)))
    }

    /**
     * DEB-5652 (FR-54) — ravilo-ui's `playerEntriesForSeason` for the player's rail: each season's episodes one card per file, with the
     * page's overlay as it is now. Specials (index 0) are a season of their own and nothing follows them.
     */
    private fun railSeasons(s: SeriesDetail): List<ScreenRailSeason> = s.seasons.sortedBy { it.index }.mapNotNull { sn ->
        val playable = sn.episodes.filter { it.playable() }.sortedBy { it.episodeNumber }
        if (playable.isEmpty()) return@mapNotNull null
        val entries = playable.distinctBy { it.id }.map { ep ->
            val group = playable.filter { it.id == ep.id }
            val state = overlay[ep.id]
            ScreenRailEntry(ep.id, ep.episodeNumber.takeIf { group.size == 1 }, ep.title, episodeCode(sn.index, ep.episodeNumber, group.maxOf { it.episodeNumber }),
                group.sumOf { it.runtime }, ep.stillUrl, state?.playedPct?.coerceIn(0f, 1f) ?: 0f, state?.played == true, ep.segments)
        }
        ScreenRailSeason(sn.index, if (sn.index == 0) sn.name.ifBlank { "${t("detail.season", ScreenLanguage.lang)} 0" } else "${t("detail.season", ScreenLanguage.lang)} ${sn.index}", entries)
    }

    private fun countedEpisodes(s: SeriesDetail) = s.seasons.filter { it.index >= 1 }.sortedBy { it.index }
        .flatMap { sn -> sn.episodes.filter { it.playable() }.sortedBy { it.episodeNumber }.map { sn.index to it } }

    /**
     * The chosen season's episodes, one per file: a multi-episode file is one tile that plays once. DEB-10329 (FR-7 point 4, round 2): the
     * row of a newest-first series runs newest to oldest, so its *Coming* card leads it.
     */
    private fun seasonEpisodes(): List<Pair<Int, Episode>> {
        val sn = series?.seasons?.firstOrNull { it.index == season } ?: return emptyList()
        val list = sn.episodes.filter { it.playable() }.sortedBy { it.episodeNumber }.distinctBy { it.id }.map { sn.index to it }
        return episodeRowOrder(list, series?.newestFirst == true)
    }

    // ── Drawing ───────────────────────────────────────────────────────────────

    /**
     * DEB-5578 (DEB-5576, FR-31 amended) — a redraw of a page that is already in [mount] keeps it still: the backdrop and logo are the
     * same elements (no new fade, no new `load`), the title is hidden at once when the logo has loaded (the head keeps its height),
     * and the body's scroll and the episode rail's place are put back. A season switch starts the rail again at the left.
     * DEB-10104 (DEB-9839, FR-1 to FR-12, FR-14) — the page is a lean hero (logo, one meta line, the status line, two lines of synopsis,
     * at most three worded buttons), a row of tabs, and the open tab's content only. The part under the hero is one box, so the fold
     * (FR-11) is one transform; the hero is a fixed height, so how far it moves is a constant of the stylesheet.
     */
    fun render(mount: HTMLElement, fade: Boolean = false) {
        val previous = drawn?.takeIf { it.parentElement === mount }
        val scroll = mount.scrollTop
        val oldTrack = previous?.querySelector(".detail-episodes .rail-track") as? HTMLElement
        val oldRail = oldTrack?.parentElement as? HTMLElement
        val oldToggles = previous?.querySelector(".detail-ep-toggles .rail-track") as? HTMLElement
        val keepRail = previous != null && drawnSeason == season
        val keptBackdrop = if (previous != null) backdrop else null
        val keptLogo = if (previous != null) logo else null
        val wasFolded = previous?.classList?.contains("folded") == true
        drawn = null
        backdrop = null
        logo = null
        titleNode = null
        if (previous == null) mount.textContent = ""
        val m = movie
        val s = series
        if (m == null && s == null) {
            mount.textContent = ""
            val f = failure
            if (f == null) {
                // DEB-4893 (FR-20) — a title's page that is still loading draws a skeleton, never a word.
                mount.appendChild(ScreenSkeleton.detail())
                return
            }
            // DEB-5696 (FR-60) — the one failure view, which replaces DEB-4660's bare line: its cause, and the button that cause allows.
            mount.appendChild(ScreenSkeleton.failure(ScreenLoadKind.of(f)))
            return
        }
        val card = m?.card ?: s!!.card
        val page = node("div", if (wasFolded) "detail folded" else "detail")
        if (fade) ScreenSkeleton.fadeIn(page)
        val backdropBox = keptBackdrop ?: card.backdropUrl?.let(::image)?.let { img ->
            node("div", "detail-backdrop").also { it.appendChild(ScreenSkeleton.fadeOnLoad(img)) }
        }
        backdropBox?.let { page.appendChild(it) }
        val hero = node("div", "detail-head detail-hero")
        val inner = node("div", "detail-hero-in")
        val title = label("h1", "detail-title", card.title)
        titleNode = title
        val logoImage = keptLogo ?: (m?.logoUrl ?: s?.logoUrl)?.let(::image)?.let { img ->
            img.className = "detail-logo"
            // The listener reads the page's current title, so a logo kept across a redraw hides the new one.
            img.addEventListener("load", { logoLoaded = true; titleNode?.classList?.add("hidden") })
            img
        }
        if (keptLogo == null) logoLoaded = false
        logoImage?.let { inner.appendChild(it) }
        if (logoImage != null && logoLoaded) title.classList.add("hidden")
        inner.appendChild(title)
        inner.appendChild(metaLine(card, m, s))
        flagsLine(m, s)?.let { inner.appendChild(it) }   // DEB-10873 (DEB-10830, FR-22) — directly under the meta line, above the status line
        statusLine(s)?.let { inner.appendChild(it) }
        // FR-1 — the synopsis: two lines, cut with an ellipsis, not a focus stop and with no *more*; what it cut is in *Details* (FR-9).
        val synopsis = (m?.synopsis ?: s?.synopsis)?.takeIf { it.isNotBlank() }?.let { label("p", "detail-overview", it) }
        synopsis?.let { inner.appendChild(it) }
        inner.appendChild(actions(m, s))
        hero.appendChild(inner)
        page.appendChild(hero)
        page.appendChild(band(card, m, s, (m?.logoUrl ?: s?.logoUrl)))
        val under = node("div", "detail-under")
        val tabs = tabs()
        val open = openTab(tabs)
        if (open != null) {
            under.appendChild(tabRow(tabs, open))
            val body = node("div", "detail-tabbody")
            fillBody(body, open)
            under.appendChild(body)
        }
        page.appendChild(under)
        if (previous != null) mount.replaceChild(page, previous) else mount.appendChild(page)
        backdrop = backdropBox
        logo = logoImage
        drawn = page
        drawnSeason = season
        placeBar(page, animate = false)
        // The bar's place is the open word's centre, and the faces are set after the first draw: it is put again once they are in.
        runCatching { document.asDynamic().fonts.ready.then({ drawn?.takeIf { it === page }?.let { placeBar(it, animate = false) } }) }
        if (move != null) schedule()
        // FR-9 — the hero cut its synopsis, so *Details* has it whole. Known only once the page is laid out; a change draws once more.
        synopsis?.let { text ->
            val cut = text.scrollHeight > text.clientHeight + 1
            if (cut != synopsisCut) { synopsisCut = cut; GlobalScope.launch { onChange(this@ScreenDetail) } }
        }
        if (previous != null) {
            mount.scrollTop = scroll
            val track = page.querySelector(".detail-episodes .rail-track") as? HTMLElement
            if (keepRail && track != null && oldTrack != null) carryRail(oldTrack, track, oldRail?.scrollLeft ?: 0.0)
            val toggleTrack = page.querySelector(".detail-ep-toggles .rail-track") as? HTMLElement
            if (keepRail && toggleTrack != null && oldToggles != null) carryRail(oldToggles, toggleTrack, 0.0)
        }
    }

    private fun carryRail(old: HTMLElement, track: HTMLElement, scrollLeft: Double) {
        old.getAttribute("data-tx")?.let { track.setAttribute("data-tx", it) }
        // DEB-5755 (FR-31): `.rail-track` transitions its transform, so a new track given the kept one would slide in
        // from 0. Land it with the transition off, force a style flush so the kept place is the first one computed, then
        // give the transition back for the next real move.
        track.style.transition = "none"
        track.style.transform = old.style.transform
        track.offsetWidth
        track.style.removeProperty("transition")
        (track.parentElement as? HTMLElement)?.scrollLeft = scrollLeft
    }

    /**
     * DEB-5699 (DEB-5685, FR-56) — Android TV's `ImdbChip`: the gold *IMDb* tag, the rating to one decimal and the votes abbreviated
     * (`24800` → `24.8K`). `imdb.a11y` is its label, read and never drawn. Not a focus target, and there is no link out on a TV.
     */
    private fun imdbChip(rating: TvImdbRating): HTMLElement {
        val ratingText = tenths(rating.aggregateRating * 10)
        val votes = when {
            rating.voteCount >= 1_000_000 -> tenths(rating.voteCount / 100_000.0, trimZero = true) + "M"
            rating.voteCount >= 1_000 -> tenths(rating.voteCount / 100.0, trimZero = true) + "K"
            else -> rating.voteCount.toString()
        }
        val chip = node("span", "detail-imdb")
        chip.setAttribute("aria-label", t("imdb.a11y", ScreenLanguage.lang, mapOf("rating" to ratingText, "votes" to votes)))
        chip.appendChild(label("span", "detail-imdb-tag", "IMDb"))
        chip.appendChild(label("span", "detail-imdb-rating", ratingText))
        chip.appendChild(label("span", "detail-imdb-votes", votes))
        return chip
    }

    /** [tenthsTimesTen] is a value in tenths of a unit, so `78.4` prints `7.8`; [trimZero] drops a `.0` (`8.0` → `8`, as `ImdbChip`'s votes). */
    private fun tenths(tenthsTimesTen: Double, trimZero: Boolean = false): String {
        val whole = tenthsTimesTen.roundToLong()
        return if (trimZero && whole % 10 == 0L) (whole / 10).toString() else "${whole / 10}.${whole % 10}"
    }

    /**
     * FR-2 — the one meta line: year · age rating · IMDb · seasons (a series) or runtime (a film) · the quality badge last. Each piece is
     * its own box and the line wraps by pieces; a piece with no value is left out with its separator. No genre is ever here.
     */
    private fun metaLine(card: MediaCard, m: MovieDetail?, s: SeriesDetail?): HTMLElement {
        val pieces = listOfNotNull(
            card.year?.let { label("span", "detail-fact", it.toString()) },
            (m?.ratingBadge ?: s?.ratingBadge)?.let(::badge),
            (m?.imdbRating ?: s?.imdbRating)?.let(::imdbChip),
            (if (s != null) s.seasons.count { it.index >= 1 }.let { n -> if (n == 1) t("detail.n_seasons_one", ScreenLanguage.lang) else if (n > 1) t("detail.n_seasons", ScreenLanguage.lang, n) else null }
            else m?.runtime?.let(::runtimeText))?.let { label("span", "detail-fact", it) },
            card.qualityBadge?.takeIf { it.isNotBlank() }?.let { label("span", "detail-quality", it) },
        )
        val meta = node("div", "detail-meta")
        pieces.forEachIndexed { index, piece ->
            if (index > 0) meta.appendChild(label("span", "detail-meta-dot", "·"))
            meta.appendChild(piece)
        }
        return meta
    }

    /** FR-2 — a film's runtime as *1 h 52 min* or *48 min*; null when the wire has none. */
    private fun runtimeText(minutes: Int): String? = when {
        minutes <= 0 -> null
        minutes >= 60 -> t("migrate.timeHourMin", ScreenLanguage.lang, mapOf("h" to (minutes / 60).toString(), "m" to (minutes % 60).toString()))
        else -> t("up.runtime_min", ScreenLanguage.lang, minutes)
    }

    /** FR-11 — what the folded hero is: the logo (or the title) small, with the meta line beside it. It fades in as the hero fades out. */
    private fun band(card: MediaCard, m: MovieDetail?, s: SeriesDetail?, logoUrl: String?): HTMLElement {
        val band = node("div", "detail-band")
        val mark = logoUrl?.let(::image)?.also { it.className = "detail-band-logo" }
        if (mark != null) band.appendChild(mark) else band.appendChild(label("div", "detail-band-title", card.title))
        band.appendChild(metaLine(card, m, s))
        return band
    }

    /** A series is finished when every counted episode is watched (R343): the page's overlay says so, and it has to have arrived. */
    private fun finished(s: SeriesDetail): Boolean {
        val counted = countedEpisodes(s)
        return overlay.isNotEmpty() && counted.isNotEmpty() && counted.all { overlay[it.second.id]?.played == true }
    }

    /**
     * DEB-10873 (DEB-10830, FR-22) — the flags line, directly under the meta line: the audio flags with no word before them, then a speech-box glyph and the
     * subtitle flags, each group with its +N (R239's counting, [heroFlags]). A group with no language is not drawn, nor its glyph; with neither the line takes no
     * space. It is not a focus stop and reads as one sentence. It is never clipped: at most five flags and a +N a group is about 650 px of the 1210 px the
     * hero's text may take, so it needs no fitting here (Android TV shrinks it by measuring).
     */
    private fun flagsLine(m: MovieDetail?, s: SeriesDetail?): HTMLElement? {
        val line = heroFlags(m?.audioLanguages ?: s?.audioLanguages.orEmpty(), m?.subtitleLanguages ?: s?.subtitleLanguages.orEmpty()) { languageName(it) ?: it.uppercase() } ?: return null
        val box = node("div", "detail-flags")
        val more = { n: Int -> t("detail.languages_more_a11y", ScreenLanguage.lang, mapOf("n" to n.toString())) }
        box.setAttribute("role", "img")
        box.setAttribute("aria-label", listOfNotNull(
            line.audio?.let { flagGroupSentence(t("player.tab_audio", ScreenLanguage.lang), it, more) },
            line.subtitles?.let { flagGroupSentence(t("player.tab_subtitles", ScreenLanguage.lang), it, more) },
        ).joinToString(" "))
        line.audio?.let { box.appendChild(flagGroup(it, "hero-flag-group")) }
        line.subtitles?.let { group ->
            val subs = flagGroup(group, "hero-flag-group hero-flag-subs")
            subs.insertBefore(speechBox(), subs.firstChild)
            box.appendChild(subs)
        }
        return box
    }

    private fun flagGroup(group: HeroFlagGroup, className: String): HTMLElement {
        val box = node("span", className)
        group.countries.forEach { country ->
            val flag = node("img", "hero-flag")
            flag.setAttribute("src", "flags/$country.png")
            flag.setAttribute("alt", "")
            box.appendChild(flag)
        }
        if (group.extra > 0) box.appendChild(label("span", "hero-flag-more", "+${group.extra}"))
        return box
    }

    /** FR-22 — the speech box that stands for the subtitles: an outlined box with a tail and two lines of text (Android TV's `SpeechBoxGlyph`, at 36 px). */
    private fun speechBox(): HTMLElement {
        val glyph = node("span", "hero-flag-glyph")
        glyph.innerHTML = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"36\" height=\"36\" viewBox=\"0 0 36 36\" fill=\"none\" stroke=\"#F3F4FB\" " +
            "stroke-width=\"2.88\" stroke-linecap=\"round\" stroke-linejoin=\"round\"><rect x=\"2.88\" y=\"5.04\" width=\"30.24\" height=\"20.16\" rx=\"4.32\"/>" +
            "<path d=\"M10.08 25.2 L10.08 31.68 L18 25.2\"/><path d=\"M8.64 12.24 L27.36 12.24 M8.64 18 L20.88 18\"/></svg>"
        return glyph
    }

    /**
     * FR-3 — under the meta line, only when it has something to say: a finished series reads *✓ All 14 episodes watched* and, when an air
     * date is known, *Next episode · S03E01 · {title} · {date}*. Anything else has no line; the next episode that has not aired is a card
     * at the end of its season's row (FR-7).
     */
    private fun statusLine(s: SeriesDetail?): HTMLElement? {
        if (s == null || !finished(s)) return null
        val line = node("div", "detail-status")
        line.appendChild(label("span", "detail-status-done", "✓ " + t("detail.all_watched", ScreenLanguage.lang, countedEpisodes(s).map { it.second.id }.distinct().size)))
        s.nextAiring?.let { next ->
            line.appendChild(label("span", "detail-meta-dot", "·"))
            val title = next.title?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
            line.appendChild(label("span", "detail-status-next",
                "${t("sonarr.next_ep", ScreenLanguage.lang)} · ${episodeCode(next.season, next.episode)}$title · ${airDateOrRaw(next.airDate)}"))
        }
        return line
    }

    private fun airDateOrRaw(iso: String): String = airDateText(iso, Date().getUTCFullYear()) { key, vars -> t(key, ScreenLanguage.lang, vars) } ?: iso

    /**
     * FR-5 — the tabs as words on an underline, one focus stop each; the open one is marked by its ink and the row's one bar. The ids are
     * `detail-tab-<id>`; OK on a tab does nothing (it opened when it took focus), but on the first tab of a series of two or more seasons, which reads
     * *Season 2 ▾* and names the shown season, it opens the season list under it (DEB-10861, FR-27). FR-25: the bar is one element that travels
     * between the words ([placeBar]), so the row is built once and a move between tabs changes it in place.
     */
    private fun tabRow(tabs: List<DetailTab>, open: DetailTab): HTMLElement {
        val row = node("div", "detail-tabs")
        val seasonCount = playableSeasons().size
        for (each in tabs) {
            val first = each == DetailTab.EPISODES && series != null
            val seasonTab = first && seasonTabDrawn(seasonCount)
            val text = when {
                first -> episodesTabWord(seasonCount, season) { key, vars -> t(key, ScreenLanguage.lang, vars) }
                each == DetailTab.COLLECTION -> t(collectionTabKey(collections().size), ScreenLanguage.lang)   // DEB-11816 (FR-4): Collections with two or more
                else -> t(each.labelKey, ScreenLanguage.lang)
            }
            val word = label("div", "shell-target detail-tab" + (if (each == open) " open" else "") + (if (seasonTab) " season" else ""), text)
            word.id = "$TAB_PREFIX${each.id}"
            word.setAttribute("data-row", "tabs")
            word.setAttribute("data-tab", each.id)
            word.setAttribute("data-action", if (seasonTab) "season-open" else "tab")
            word.setAttribute("tabindex", "-1")
            word.setAttribute("aria-selected", (each == open).toString())
            if (seasonTab) {
                word.setAttribute("aria-haspopup", "listbox")
                word.setAttribute("aria-label", t("detail.season_tab_a11y", ScreenLanguage.lang, mapOf("n" to season.toString())))
            }
            row.appendChild(word)
        }
        row.appendChild(node("i", "detail-tab-bar"))
        if (popup == POPUP_SEASONS) seasonList()?.let { row.appendChild(it) }
        return row
    }

    /** The seasons that hold an episode that plays, in order: what the first tab names and the season list lists. */
    private fun playableSeasons(): List<dev.jellystructure.shared.tv.Season> =
        series?.seasons.orEmpty().filter { it.episodes.any { e -> e.playable() } }.sortedBy { it.index }

    /** FR-25 — the bar rests under the open word's centre; [animate] false puts it there at once (a draw), true lets it glide (a move). */
    private fun placeBar(page: HTMLElement, animate: Boolean) {
        val bar = page.querySelector(".detail-tab-bar") as? HTMLElement ?: return
        val word = page.querySelector(".detail-tab.open") as? HTMLElement ?: return
        val x = word.offsetLeft + word.offsetWidth / 2 - TAB_BAR_WIDTH_PX / 2
        if (!animate) bar.style.transition = "none"
        bar.style.transform = "translate3d(${x}px, 0, 0)"
        if (!animate) {
            bar.offsetWidth   // a style flush: the bar is at its place before the transition is given back
            bar.style.removeProperty("transition")
        }
    }

    // ── FR-25 — the tabs move ─────────────────────────────────────────────────────────────────────────────────────────────────────

    private fun nowMs(): Long = Date.now().toLong()

    /** FR-25 — under reduced motion every change of tab is a cut. */
    private fun reducedMotion(): Boolean = runCatching { window.matchMedia("(prefers-reduced-motion: reduce)").matches }.getOrDefault(false)

    /** One tab's content, or null when it has none to draw. */
    private fun tabContent(which: DetailTab): HTMLElement? = when (which) {
        DetailTab.EPISODES -> series?.let(::episodes)
        DetailTab.EXTRAS -> extrasTab()
        DetailTab.COLLECTION -> collectionTab()
        DetailTab.RELATED -> relatedRow()
        DetailTab.CAST -> castRow()
        DetailTab.DETAILS -> detailsTab(series != null, series?.let { finished(it) } == true)
    }

    private fun layer(which: DetailTab): HTMLElement {
        val box = node("div", "detail-layer")
        box.setAttribute("data-tab", which.id)
        tabContent(which)?.let { box.appendChild(it) }
        return box
    }

    /** The open tab's content under the row: one layer, or the layers of the move that is still on screen. */
    private fun fillBody(body: HTMLElement, open: DetailTab) {
        val now = nowMs()
        val m = move?.takeIf { !it.settled(now) && it.target == open }
        if (m == null) {
            move = null
            body.appendChild(layer(open))
            return
        }
        syncLayers(body, m, now)
    }

    /**
     * FR-25 — a press on Left or Right: the tab that has focus opens. The words and the bar change at once, and the content moves from where it
     * is drawn, so only one move is ever on screen ([TabMove.restart]); a tab passed through in under 120 ms is never built, only its word lights up.
     */
    private fun showTab(tabs: List<DetailTab>, from: DetailTab, next: DetailTab) {
        tab = next
        val page = drawn ?: return
        val words = page.querySelectorAll(".detail-tab")
        for (index in 0 until words.length) {
            val word = words.item(index) as? HTMLElement ?: continue
            val isOpen = word.getAttribute("data-tab") == next.id
            word.classList.toggle("open", isOpen)
            word.setAttribute("aria-selected", isOpen.toString())
        }
        val body = page.querySelector(".detail-tabbody") as? HTMLElement ?: return
        if (reducedMotion()) {
            move = null
            placeBar(page, animate = false)
            body.textContent = ""
            body.appendChild(layer(next))
            onBuilt()
            return
        }
        placeBar(page, animate = true)
        val now = nowMs()
        val m = TabMove.restart(move, tabs, from, next, now)
        move = m
        syncLayers(body, m, now)
        schedule()
    }

    /** FR-25 — a key that goes into the open tab's content cuts the move short: the tab is built at once, so the content has what it goes to. */
    private fun settleMove() {
        if (move == null) return
        move = null
        val open = openTab() ?: return
        val body = drawn?.querySelector(".detail-tabbody") as? HTMLElement ?: return
        body.textContent = ""
        body.appendChild(layer(open))
        onBuilt()
    }

    /**
     * FR-25 — what the body holds at [now]: a layer for each tab the move has built, the target's in the flow (the outgoing one over it, once the
     * target is built), each at its drawn offset and fade. `transform` and `opacity` only. A landed move leaves one plain layer.
     */
    private fun syncLayers(body: HTMLElement, m: TabMove, now: Long) {
        val built = m.built(now)
        val layers = m.layers(now)
        var added = false
        val have = HashMap<String, HTMLElement>()
        val kids = body.children
        for (index in kids.length - 1 downTo 0) {
            val kid = kids.item(index) as? HTMLElement ?: continue
            val id = kid.getAttribute("data-tab")
            if (id == null || built.none { it.id == id }) body.removeChild(kid) else have[id] = kid
        }
        for (each in built) if (!have.containsKey(each.id)) { val made = layer(each); body.appendChild(made); have[each.id] = made; added = true }
        val inFlow = if (m.target in built) m.target else built.firstOrNull()
        for (each in built) {
            val box = have[each.id] ?: continue
            box.classList.toggle("over", each != inFlow)   // the layer that is not in the flow lies over it, at the same place
            if (m.settled(now)) {
                box.style.removeProperty("transform"); box.style.removeProperty("opacity")
                continue
            }
            val drawnNow = layers.firstOrNull { it.tab == each }
            box.style.transform = if (drawnNow == null) "none" else "translate3d(${drawnNow.offsetPx}px, 0, 0)"
            box.style.opacity = (drawnNow?.alpha ?: 0.0).toString()   // built but not yet drawn (between the old one's fade and the new one's start): it holds the height
        }
        if (added) onBuilt()
    }

    private fun schedule() {
        if (ticking) return
        ticking = true
        window.requestAnimationFrame { tick() }
    }

    private fun tick() {
        ticking = false
        val m = move ?: return
        val body = drawn?.querySelector(".detail-tabbody") as? HTMLElement
        if (body == null) { move = null; return }
        val now = nowMs()
        syncLayers(body, m, now)
        if (m.settled(now)) move = null else schedule()
    }

    /**
     * FR-9 — the Details tab, two columns. Left: the whole synopsis when the hero cut it, the genres (each its own chip; the Samsung app has
     * no genre page to open, so they are text and not focus stops), Audio and Subtitles as flag and name, the watched count of an unfinished
     * series. Right: About. With nothing focusable in it the tab has no focus stop under it and its content fits the screen.
     */
    private fun detailsTab(isSeries: Boolean, finished: Boolean): HTMLElement {
        val box = node("div", "detail-details")
        val left = node("div", "details-col")
        val right = node("div", "details-col")
        if (synopsisCut) (movie?.synopsis ?: series?.synopsis)?.takeIf { it.isNotBlank() }?.let { left.appendChild(label("p", "details-synopsis", it)) }
        val genres = movie?.genres ?: series?.genres.orEmpty()
        if (genres.isNotEmpty()) {
            val group = detailsGroup(t("detail.genres", ScreenLanguage.lang))
            val chips = node("div", "details-chips")
            genres.forEach { chips.appendChild(label("span", "details-chip", it)) }
            group.appendChild(chips)
            left.appendChild(group)
        }
        languageGroup("fd.audio", (movie?.audioLanguages ?: series?.audioLanguages.orEmpty()).map { SubtitleVariant(it) })?.let { left.appendChild(it) }
        // FR-21 — each subtitle entry, an SDH one with the badge; an older server sends none, and today's list is drawn.
        val subs = movie?.let { subtitleEntriesOf(it.subtitleVariants, it.subtitleLanguages) }
            ?: series?.let { subtitleEntriesOf(it.subtitleVariants, it.subtitleLanguages) }.orEmpty()
        languageGroup("fd.subs", subs)?.let { left.appendChild(it) }
        val s = series
        if (isSeries && s != null && !finished && !s.newestFirst && overlay.isNotEmpty()) {
            val counted = countedEpisodes(s).map { it.second }.distinctBy { it.id }
            if (counted.isNotEmpty()) left.appendChild(label("div", "details-count",
                t("detail.episodes_watched", ScreenLanguage.lang, mapOf("watched" to counted.count { overlay[it.id]?.played == true }.toString(), "total" to counted.size.toString()))))
        }
        aboutBlock(isSeries)?.let { right.appendChild(it) }
        box.appendChild(left)
        box.appendChild(right)
        return box
    }

    private fun detailsGroup(title: String): HTMLElement {
        val group = node("div", "details-group")
        group.appendChild(label("div", "details-title", title))
        return group
    }

    /**
     * FR-9 — *Audio* or *Subtitles*: each distinct language as its flag **and** its name (R247), in the order the wire gives them; a code with
     * no name is still listed (R239). The flags are PNGs packed in the widget as `flags/<cc>.png`, never fetched from the server. Null with none.
     */
    private fun languageGroup(titleKey: String, languages: List<SubtitleVariant>): HTMLElement? {
        val entries = languages.distinctBy { (canonicalLanguage(it.language) ?: it.language.lowercase()) to it.sdh }
        if (entries.isEmpty()) return null
        val group = detailsGroup(t(titleKey, ScreenLanguage.lang))
        val list = node("div", "details-langs")
        entries.forEach { entry ->
            val code = entry.language
            val item = node("span", "details-lang")
            flagCountryFor(canonicalLanguage(code) ?: code.lowercase())?.let { cc ->
                val flag = node("img", "lang-flag")
                flag.setAttribute("src", "flags/$cc.png")
                flag.setAttribute("alt", "")
                item.appendChild(flag)
            }
            item.appendChild(label("span", "details-lang-name", detailsLanguageName(code, ScreenLanguage.lang)))
            if (entry.sdh) item.appendChild(label("span", "details-lang-sdh", t("player.badge_sdh", ScreenLanguage.lang)))   // FR-21
            list.appendChild(item)
        }
        group.appendChild(list)
        return group
    }

    /** About (R325 FR-1): the rows [aboutRows] makes, text only. Null with no `about` or no row, so there is no heading either. */
    private fun aboutBlock(series: Boolean): HTMLElement? {
        val facts = (movie?.about ?: this.series?.about) ?: return null
        val rows = aboutRows(facts, series) { key, vars -> t(key, ScreenLanguage.lang, vars) }
        if (rows.isEmpty()) return null
        val section = detailsGroup(t("about.title", ScreenLanguage.lang))
        val grid = node("div", "about-grid")
        rows.forEach { (name, value) ->
            val row = node("div", "about-row")
            row.appendChild(label("div", "about-label", name))
            row.appendChild(label("div", "about-value", value))
            grid.appendChild(row)
        }
        section.appendChild(grid)
        return section
    }

    /**
     * FR-4, DEB-11497 (FR-30) — the buttons, each with a word: the primary one (a series: *Resume · S02E03 · 32 min left*, with a thin progress
     * line inside; a film: as it was) and *More*, on a film and a series alike. *More* holds *+ My List* / *✓ In My List* first and on a film
     * *Mark Watched* after it; the Continue Watching item and the trailer are not here, this app has neither.
     */
    private fun actions(m: MovieDetail?, s: SeriesDetail?): HTMLElement {
        val row = node("div", "detail-actions")
        val state = overlay[id]
        val resume = t("action.resume", ScreenLanguage.lang)
        if (m != null) {
            val played = state?.played == true
            val resumeMs = state?.resumeMs ?: 0L
            val resuming = resumeMs > 0 && !played
            val progress = if (resuming && m.runtime > 0) (resumeMs.toFloat() / (m.runtime * 60_000f)).coerceIn(0f, 1f) else null
            // The metadata runtime can understate the file; a negative estimate is dropped rather than shown (as ravilo-ui does).
            val left = progress?.let { minutesLeft(m.runtime, it) }
            val play = when {
                played -> t("action.play_again", ScreenLanguage.lang)
                resuming && left != null -> t("action.resume_mins_left", ScreenLanguage.lang, mapOf("resume" to resume, "n" to left.toString()))
                resuming -> resume
                else -> t("action.play", ScreenLanguage.lang)
            }
            row.appendChild(button("detail-play", "play", play, primary = true, progress = progress))
        } else if (s != null) {
            val primary = seriesPrimary(s, id, overlay)
            val code = primary?.let { episodeCode(it.season, it.episode.episodeNumber, it.lastPart) }
            val ps = primary?.let { overlay[it.episode.id] }
            val inProgress = ps != null && !ps.played && ps.resumeMs > 0
            // The runtime of the whole file (a multi-episode file is one card) is what the minutes are taken from.
            val runtime = primary?.let { p -> s.seasons.firstOrNull { it.index == p.season }?.episodes.orEmpty().filter { it.playable() && it.id == p.episode.id }.sumOf { it.runtime } } ?: 0
            val progress = if (inProgress && ps != null) (if (ps.playedPct > 0f) ps.playedPct else if (runtime > 0) ps.resumeMs / (runtime * 60_000f) else 0f).coerceIn(0f, 1f) else null
            val left = progress?.let { minutesLeft(runtime, it) }
            val label = when {
                primary == null || code == null -> t("action.play", ScreenLanguage.lang)
                primary.mode == SeriesPrimaryMode.START_OVER -> "${t("detail.start_over", ScreenLanguage.lang)} · $code"
                primary.mode == SeriesPrimaryMode.RESUME && inProgress && left != null ->
                    t("detail.resume_episode", ScreenLanguage.lang, mapOf("resume" to resume, "code" to code, "n" to left.toString()))
                primary.mode == SeriesPrimaryMode.RESUME -> "$resume · $code"
                else -> "${t("action.play", ScreenLanguage.lang)} · $code"
            }
            row.appendChild(button("detail-play", "play", label, primary = true, progress = progress))
        }
        val wrap = node("div", "detail-more-wrap")
        // FR-30 — the ⋯ is a glyph of its own, 16 px (8 dp) before the word, as the Android TV's button draws it.
        wrap.appendChild(button(MORE_ID, "more-open", t("action.more", ScreenLanguage.lang), glyph = "⋯"))
        if (popup == POPUP_MORE) {
            val list = node("div", "detail-popup detail-more-panel")
            val inList = state?.favorite == true
            list.appendChild(popupRow("${MORE_ROW_PREFIX}0", "list", if (inList) "✓ ${t("detail.in_my_list", ScreenLanguage.lang)}" else "+ ${t("nav.my_list", ScreenLanguage.lang)}"))
            if (m != null) {
                val played = state?.played == true
                val word = if (played) t("action.mark_unwatched", ScreenLanguage.lang) else t("action.mark_watched", ScreenLanguage.lang)
                list.appendChild(popupRow("${MORE_ROW_PREFIX}1", "watched", word))
            }
            wrap.appendChild(list)
        }
        row.appendChild(wrap)
        return row
    }

    private fun popupRow(elementId: String, action: String, text: String): HTMLElement {
        val b = label("div", "shell-target detail-pop-row", text)
        b.id = elementId
        b.setAttribute("data-row", "popup")
        b.setAttribute("data-action", action)
        b.setAttribute("tabindex", "-1")
        return b
    }

    /**
     * FR-7 — the Episodes tab: the row of cards with the *Coming* card at its end, and the toggle under each card. DEB-10873 (DEB-10861, FR-27, FR-28)
     * — there is no season line: the season control is the first tab, and the shown season's *{w} of {n} watched* is on its row in the season list.
     */
    private fun episodes(s: SeriesDetail): HTMLElement {
        val section = node("div", "detail-episodes")
        val seasons = playableSeasons()
        val rail = node("div", "detail-rail")
        val lane = node("div", "rail-track")
        rail.appendChild(lane)
        val toggles = node("div", "detail-rail detail-ep-toggles")
        val toggleLane = node("div", "rail-track")
        toggles.appendChild(toggleLane)
        val list = seasonEpisodes()
        val groups = series?.seasons?.firstOrNull { it.index == season }?.episodes.orEmpty().filter { it.playable() }
        val thisYear = Date().getUTCFullYear()
        val upNext = overlay[id]?.continueEpisodeId
        list.forEachIndexed { index, (seasonIndex, episode) ->
            val tile = node("div", "shell-target detail-ep")
            tile.id = "detail-ep-$index"
            tile.setAttribute("data-row", "episodes")
            tile.setAttribute("tabindex", "-1")
            tile.setAttribute("data-action", "episode")
            tile.setAttribute("data-episode-id", episode.id)
            tile.setAttribute("data-twin", "detail-ep-toggle-$index")
            val art = node("div", "detail-ep-art")
            episode.stillUrl?.let(::image)?.let { ScreenPictureEdge.watch(it); art.appendChild(it) }   // DEB-11707: a light still takes the deeper focus line
            val state = overlay[episode.id]
            if (state?.played == true) art.appendChild(label("span", "detail-ep-check", "✓"))
            else if (state != null && state.resumeMs > 0) {
                val track = node("div", "tile-progress")
                val fill = node("div", "tile-progress-fill")
                fill.style.width = "${state.playedPct.coerceIn(0f, 1f) * 100f}%"
                track.appendChild(fill)
                art.appendChild(track)
            }
            tile.appendChild(art)
            val last = groups.filter { it.id == episode.id }.maxOfOrNull { it.episodeNumber } ?: episode.episodeNumber
            // FR-7 — the card's title is *S02E03 · {title}* (R350 FR-R350-10).
            tile.appendChild(label("div", "detail-ep-code", episodeCode(seasonIndex, episode.episodeNumber, last)))
            tile.appendChild(label("div", "tile-title", episode.title))
            // DEB-5651 (FR-53) — the runtime and the date on one line, the overview clamped to two.
            val facts = listOfNotNull(
                episode.runtime.takeIf { it > 0 }?.let { t("up.runtime_min", ScreenLanguage.lang, it) },
                airDateText(episode.airDate, thisYear) { key, vars -> t(key, ScreenLanguage.lang, vars) },
            )
            if (facts.isNotEmpty()) tile.appendChild(label("div", "detail-ep-facts", facts.joinToString(" · ")))
            episode.overview?.takeIf { it.isNotBlank() }?.let { tile.appendChild(label("div", "detail-ep-overview", it)) }
            // FR-53 names `up.new_episode` for this ribbon (Android TV's own resume ribbon reads `player.up_next`); the spec wins.
            if (episode.id == upNext && !(state != null && !state.played && state.resumeMs > 0)) art.appendChild(label("span", "detail-ep-ribbon", t("up.new_episode", ScreenLanguage.lang)))
            lane.appendChild(tile)
            val watched = state?.played == true
            val toggle = label("div", if (watched) "shell-target detail-ep-toggle on" else "shell-target detail-ep-toggle",
                if (watched) "✓ ${t("action.watched", ScreenLanguage.lang)}" else t("action.mark_watched", ScreenLanguage.lang))
            toggle.id = "detail-ep-toggle-$index"
            toggle.setAttribute("data-row", "episode-toggles")
            toggle.setAttribute("tabindex", "-1")
            toggle.setAttribute("data-action", "watched-ep")
            toggle.setAttribute("data-episode-id", episode.id)
            toggle.setAttribute("data-twin", "detail-ep-$index")
            toggleLane.appendChild(toggle)
        }
        // FR-7 — the next episode that has not aired, on a series that is not finished: a card at the end of its own season's row (or the last
        // season's, when its season is not in the library yet). It is text: no focus stop, no toggle, and Right from the last real card skips it.
        val next = s.nextAiring
        // On a newest-first series the row runs newest to oldest, so the card leads it, on the future side; the toggles' rail gets a spacer of the
        // card's width so each toggle stays under its card (the two rails move together, DEB-6551).
        if (next != null && !finished(s) && comingSeasonIndex(seasons, next.season) == season && list.isNotEmpty()) {
            if (s.newestFirst) {
                lane.insertBefore(comingCard(next), lane.firstChild)
                toggleLane.insertBefore(node("div", "detail-coming-spacer"), toggleLane.firstChild)
            } else lane.appendChild(comingCard(next))
        }
        section.appendChild(rail)
        if (list.isNotEmpty()) section.appendChild(toggles)
        return section
    }

    /** FR-7 — *Coming 3 January* over *S03E01 · {title}*, in the row's own size. */
    private fun comingCard(next: NextAiring): HTMLElement {
        val card = node("div", "detail-coming")
        card.appendChild(label("div", "detail-coming-when", t("detail.coming_on", ScreenLanguage.lang, mapOf("date" to airDateOrRaw(next.airDate)))))
        val name = episodeCode(next.season, next.episode) + (next.title?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        card.appendChild(label("div", "detail-coming-name", name))
        return card
    }

    /**
     * FR-8, FR-27 — the season list OK on the first tab opens, under it: an opaque list, a row per season in today's order, each with its
     * *{w} of {n} watched*, the shown season marked with a ✓. The list is a column of rows that is always in the DOM when it is open (no lazy
     * list); a long one scrolls inside itself.
     */
    private fun seasonList(): HTMLElement? {
        val seasons = playableSeasons().takeIf { seasonTabDrawn(it.size) } ?: return null
        val list = node("div", "detail-popup detail-season-list")
        for (sn in seasons) {
            val playable = sn.episodes.filter { it.playable() }.distinctBy { it.id }
            val count = if (overlay.isNotEmpty() && sn.index >= 1) t("detail.season_watched", ScreenLanguage.lang,
                mapOf("w" to playable.count { overlay[it.id]?.played == true }.toString(), "n" to playable.size.toString())) else null
            val row = popupRow("$SEASON_ROW_PREFIX${sn.index}", "season", "")
            row.setAttribute("data-season", sn.index.toString())
            row.appendChild(label("span", "pop-check", if (sn.index == season) "✓" else ""))
            row.appendChild(label("span", "pop-name", t("detail.season_n", ScreenLanguage.lang, mapOf("n" to sn.index.toString()))))
            count?.let { row.appendChild(label("span", "pop-count", it)) }
            list.appendChild(row)
        }
        return list
    }

    /** DEB-11676 (DEB-11501, FR-6) — this title's extras as the wire sent them, in the order the tab draws them; an older backend sends none. */
    private fun extras(): List<TvExtra> = movie?.extras ?: series?.extras.orEmpty()

    /**
     * DEB-11676 (FR-7) — the tab's sections: a film's one section with no heading; a series' own extras under its name, then each season under the name the
     * season list gives it (Specials under its own name).
     */
    private fun extraSectionList(): List<ExtraSection> {
        val s = series
        return extraSections(extras(), s?.card?.title) { n ->
            s?.seasons?.firstOrNull { it.index == n }?.takeIf { n == 0 }?.name?.takeIf { it.isNotBlank() }
                ?: t("detail.season_n", ScreenLanguage.lang, mapOf("n" to n.toString()))
        }
    }

    private fun extraSpans(): List<ExtraRowSpan> = extraRowSpans(extraSectionList())

    /**
     * DEB-11676 (DEB-11501, FR-7 amended, round `design/incoming/2026-12-29-title-extras/`) — the Extras tab: a grid four across that runs downwards, cards
     * 396 × 223 with 48 px between them, the section's heading above its rows (a film has none; a series heads its own extras with its name and then each
     * season, and only its own extras draw no heading). A card is the picture at 16:9 (or a plain card with the kind's word when there is none), an inset
     * progress bar when started, the ✓ when played, the name at two lines and *Kind · n min*. It reads the extras' order and state from the wire and derives
     * nothing. Items are inline-blocks with margins: no CSS grid and no flex `gap` (FR-14).
     */
    private fun extrasTab(): HTMLElement? {
        val sections = extraSectionList()
        if (sections.isEmpty()) return null
        val box = node("div", "detail-extras")
        var index = 0
        sections.forEachIndexed { sectionIndex, section ->
            val part = node("div", "extras-section")
            if (sectionIndex == sections.lastIndex) part.classList.add("last")
            section.heading?.let { part.classList.add("headed"); part.appendChild(label("h3", "extras-heading", it)) }
            var from = 0
            extraRowSpans(listOf(section)).forEachIndexed { rowInSection, span ->
                val row = node("div", "extras-row")
                for (column in 0 until span.count) {
                    row.appendChild(extraCard(section.extras[from + column], index, column, sectionIndex, rowInSection))
                    index++
                }
                from += span.count
                part.appendChild(row)
            }
            box.appendChild(part)
        }
        return box
    }

    private fun extraCard(extra: TvExtra, index: Int, column: Int, sectionIndex: Int, rowInSection: Int): HTMLElement {
        val say = { key: String, vars: Map<String, String> -> t(key, ScreenLanguage.lang, vars) }
        val card = node("div", "shell-target detail-xcard")
        if (column == 0) card.classList.add("xc-first")
        if (column == EXTRAS_COLUMNS - 1) card.classList.add("xc-last")   // the grid's edges: a card grows from the edge nearest the gutter
        card.id = "$EXTRA_PREFIX$index"
        card.setAttribute("data-row", "extras")
        card.setAttribute("tabindex", "-1")
        card.setAttribute("data-action", "extra")
        card.setAttribute("data-extra", index.toString())
        card.setAttribute("data-xsec", sectionIndex.toString())   // where the page rests for it: a section's first row brings its heading to the top (ScreenFocus)
        card.setAttribute("data-xrow", rowInSection.toString())
        card.setAttribute("aria-label", extraSpoken(extra, say))
        val art = node("div", "xc-art")
        val picture = extra.imageUrl?.let(::image)
        if (picture != null) { ScreenPictureEdge.watch(picture); art.appendChild(picture) }
        else art.appendChild(label("span", "xc-kind", say(extraKindOf(extra.kind).labelKey, emptyMap())))   // no picture: a plain card that says what it is
        if (extra.played) art.appendChild(label("span", "detail-ep-check", "✓"))
        else if (extraShowsBar(extra.progress, extra.played)) {
            val track = node("div", "tile-progress")
            val fill = node("div", "tile-progress-fill")
            fill.style.width = "${extra.progress.coerceIn(0f, 1f) * 100f}%"
            track.appendChild(fill)
            art.appendChild(track)
        }
        card.appendChild(art)
        card.appendChild(label("div", "xc-name", extra.title))
        card.appendChild(label("div", "xc-line", extraKindLine(extra, say)))
        return card
    }

    /**
     * DEB-11676 (FR-7, FR-10) — the extras read again from the title's own answer, for their started and played marks after the player. True when they
     * changed; a failed read, or one that answers with none, keeps what is held (the tab never empties itself).
     */
    private suspend fun readExtras(): Boolean {
        val m = movie
        val s = series
        return when {
            m != null -> runCatching { api.getMovie(id) }.getOrNull()?.extras?.takeIf { it.isNotEmpty() && it != m.extras }?.let { movie = m.copy(extras = it); true } ?: false
            s != null -> runCatching { api.getSeries(id) }.getOrNull()?.extras?.takeIf { it.isNotEmpty() && it != s.extras }?.let { series = s.copy(extras = it); true } ?: false
            else -> false
        }
    }

    private fun cast(): List<Person> = movie?.cast ?: series?.cast.orEmpty()

    /**
     * DEB-5631 (FR-7 amended) — Android TV's `CastCircle` in DOM: the round photo, the name, the role under it. A rail under FR-4, FR-39 and
     * FR-41; null with no cast, so there is no heading either. The photo's holder is a `.tile-art`, so FR-42's cap counts it like any
     * other tile's image; the initials sit under it and show for a person with no photo and for one whose image fails.
     */
    private fun castRow(): HTMLElement? {
        val people = cast()
        if (people.isEmpty()) return null
        val section = node("div", "detail-cast detail-grid")
        people.forEachIndexed { index, person ->
            val face = node("div", "shell-target detail-face")
            face.id = "detail-cast-$index"
            face.setAttribute("data-row", "cast")
            face.setAttribute("tabindex", "-1")
            face.setAttribute("data-action", "person")
            face.setAttribute("data-person", index.toString())
            val photo = node("div", "face-photo")
            photo.appendChild(label("span", "face-initials", initials(person.name)))
            val art = node("div", "tile-art face-art")
            person.imageUrl?.takeIf { it.isNotBlank() }?.let { art.setAttribute("data-art-url", if (it.startsWith("/")) serverUrl.trimEnd('/') + it else it) }
            photo.appendChild(art)
            face.appendChild(photo)
            face.appendChild(label("div", "face-name", person.name))
            person.role?.takeIf { it.isNotBlank() }?.let { face.appendChild(label("div", "face-role", it)) }
            gridRow(section, index).appendChild(markGridItem(face, index))
        }
        return section
    }

    /**
     * DEB-10873 (DEB-10830, FR-24) — a grid's row for item [index]: six to a row, each row its own box so a row never wraps by itself. The items are
     * inline-blocks with margins: no CSS grid and no flex `gap` (FR-14).
     */
    private fun gridRow(section: HTMLElement, index: Int): HTMLElement {
        val row = index / GRID_COLUMNS
        val last = section.lastElementChild as? HTMLElement
        if (last != null && last.getAttribute("data-grid-row") == row.toString()) return last
        return node("div", "detail-grid-row").also { it.setAttribute("data-grid-row", row.toString()); section.appendChild(it) }
    }

    /** FR-24 — the item grows from its edge nearest the gutter: the first of a row from its left edge, the last from its right. */
    private fun markGridItem(item: HTMLElement, index: Int): HTMLElement {
        item.classList.add("detail-grid-item")
        item.setAttribute("data-grid-row", (index / GRID_COLUMNS).toString())
        if (index % GRID_COLUMNS == 0) item.classList.add("grid-first")
        if (index % GRID_COLUMNS == GRID_COLUMNS - 1) item.classList.add("grid-last")
        return item
    }

    private fun related(): List<MediaCard> = movie?.related ?: series?.related.orEmpty()

    private fun collections(): List<TvCollection> = movie?.collections ?: series?.collections.orEmpty()

    private fun collectionSpans(): List<ExtraRowSpan> = collectionRowSpans(collections())

    /**
     * DEB-11816 (DEB-11800, FR-5, FR-6) — the Collection tab: each collection's name as a block heading (the name alone, in the page's text ink) and under it its
     * members as *More Like This* tiles, six across, in the order the wire sent (release order, never re-sorted). A title takes up to two lines here and every row
     * is as tall as a two-line row; the opened title is in its place with *THIS TITLE* under its name. Each row is its own box and the tiles are inline-blocks
     * with margins: no CSS grid and no flex `gap` (FR-14). Null with no collection, so there is no tab.
     */
    private fun collectionTab(): HTMLElement? {
        val maker = tiles ?: return null
        val all = collections()
        if (all.none { it.items.isNotEmpty() }) return null
        val say = { key: String, vars: Map<String, String> -> t(key, ScreenLanguage.lang, vars) }
        val box = node("div", "detail-collection")
        var index = 0
        all.forEachIndexed { sectionIndex, collection ->
            if (collection.items.isEmpty()) return@forEachIndexed
            val part = node("div", "collection-section")
            if (sectionIndex == all.lastIndex) part.classList.add("last")
            part.appendChild(label("h3", "collection-heading", collection.name))
            var row: HTMLElement? = null
            collection.items.forEachIndexed { position, card ->
                if (position % GRID_COLUMNS == 0) {
                    row = node("div", "detail-grid-row")
                    row!!.setAttribute("data-grid-row", (position / GRID_COLUMNS).toString())
                    part.appendChild(row!!)
                }
                val tile = maker.tile(card, "$COLLECTION_PREFIX$index", "collection", TileShape.POSTER, showProgress = true)
                tile.setAttribute("data-action", "collection")
                tile.setAttribute("data-collection", index.toString())
                tile.setAttribute("data-xsec", sectionIndex.toString())   // where the page rests for it: a section's first row brings its heading to the top (ScreenFocus)
                tile.setAttribute("data-xrow", (position / GRID_COLUMNS).toString())
                if (isThisTitle(card, id)) {
                    tile.classList.add("this-title")
                    tile.setAttribute("aria-label", collectionThisTitleSpoken(card, say))
                    tile.appendChild(label("div", "tile-this", say("detail.collection_this_title", emptyMap())))
                }
                markGridItem(tile, position)
                row!!.appendChild(tile)
                index++
            }
            box.appendChild(part)
        }
        return box
    }

    /**
     * DEB-5649 (DEB-5640, FR-51) — Android TV's *More like this* row: [ScreenHome.tile] at `TileShape.POSTER`, headed `section.related`, the
     * page's last row. A rail under FR-4, FR-39 and FR-41 whose tiles count toward FR-42's image slots; null with nothing related, so
     * there is no heading either. OK on a tile is [onTitle] (the router pushes that title's page; Back lands on the same tile).
     */
    private fun relatedRow(): HTMLElement? {
        val cards = related()
        val maker = tiles
        if (cards.isEmpty() || maker == null) return null
        val section = node("div", "detail-related detail-grid")
        cards.forEachIndexed { index, card ->
            val tile = maker.tile(card, "detail-related-$index", "related", TileShape.POSTER)
            tile.setAttribute("data-action", "related")
            tile.setAttribute("data-related", index.toString())
            gridRow(section, index).appendChild(markGridItem(tile, index))
        }
        return section
    }

    /** The first letters of the first and last word of [name], upper-cased; the plain circle's face when there is no photo. */
    private fun initials(name: String): String {
        val words = name.trim().split(' ').filter { it.isNotEmpty() }
        return when (words.size) {
            0 -> ""
            1 -> words[0].take(1)
            else -> words.first().take(1) + words.last().take(1)
        }.uppercase()
    }

    private fun badge(b: RatingBadge): HTMLElement {
        val chip = node("span", "detail-badge")
        chip.appendChild(label("span", "detail-badge-region", b.region))
        val code = label("span", "detail-badge-code", b.code)
        code.setAttribute("data-tier", b.tier.coerceIn(0, 4).toString())
        chip.appendChild(code)
        return chip
    }

    /** A worded button of the hero. [progress] is the thin line inside a primary one (a title being resumed), a fraction of its width. */
    private fun button(elementId: String, action: String, text: String, primary: Boolean = false, row: String = "actions", progress: Float? = null, glyph: String? = null): HTMLElement {
        val cls = (if (primary) "shell-target detail-btn primary" else "shell-target detail-btn") + (if (progress != null) " has-progress" else "")
        val b = label("div", cls, if (glyph == null) text else "")
        if (glyph != null) { b.appendChild(label("span", "detail-btn-glyph", glyph)); b.appendChild(document.createTextNode(text)) }
        b.id = elementId
        b.setAttribute("data-row", row)
        b.setAttribute("data-action", action)
        b.setAttribute("tabindex", "-1")
        if (progress != null) {
            val track = node("div", "detail-btn-progress")
            val fill = node("i", "")
            fill.style.width = "${(progress * 100f).roundToLong()}%"
            track.appendChild(fill)
            b.appendChild(track)
        }
        return b
    }

    private fun image(url: String): HTMLElement? {
        if (url.isBlank()) return null
        val img = node("img", "")
        img.setAttribute("src", if (url.startsWith("/")) serverUrl.trimEnd('/') + url else url)
        img.setAttribute("alt", "")
        return img
    }

    private fun node(tag: String, className: String): HTMLElement =
        (document.createElement(tag) as HTMLElement).also { it.className = className }

    private fun label(tag: String, className: String, value: String): HTMLElement =
        node(tag, className).also { it.textContent = value }

    private companion object {
        const val MORE_ID = "detail-more"
        /** DEB-11676 (FR-7) — an extra's card is `detail-extra-<index in the tab's flat order>`. */
        const val EXTRA_PREFIX = "detail-extra-"
        const val COLLECTION_PREFIX = "detail-collection-"
        const val TAB_PREFIX = "detail-tab-"
        /** FR-27 — the season control is the first tab, so closing the season list puts focus there. */
        const val SEASON_CONTROL_ID = TAB_PREFIX + "episodes"
        /** FR-25 — the travelling bar is 44 dp wide (88 stage px), centred under the open word. */
        const val TAB_BAR_WIDTH_PX = 88
        const val MORE_ROW_PREFIX = "detail-more-row-"
        const val SEASON_ROW_PREFIX = "detail-season-row-"
        const val POPUP_MORE = "more"
        const val POPUP_SEASONS = "seasons"
    }
}
