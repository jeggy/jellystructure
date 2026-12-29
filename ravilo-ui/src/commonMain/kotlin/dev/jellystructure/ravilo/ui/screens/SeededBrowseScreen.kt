package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.focus.gutterOriginX
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.components.ChipLabel
import dev.jellystructure.ravilo.ui.components.rememberChipLook
import dev.jellystructure.ravilo.ui.components.EmptyAction
import dev.jellystructure.ravilo.ui.components.EmptyState
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.components.PageTitle
import dev.jellystructure.ravilo.ui.focus.GridFocus
import dev.jellystructure.ravilo.ui.focus.browseLazyGridState
import dev.jellystructure.ravilo.ui.focus.gridColumnKeys
import dev.jellystructure.ravilo.ui.focus.scrollThenFocus
import dev.jellystructure.ravilo.ui.focus.requestFocusAwaiting
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.SideEffect
import dev.jellystructure.ravilo.ui.focus.rememberGridFocus
import dev.jellystructure.ravilo.ui.focus.FollowGridRefresh
import dev.jellystructure.ravilo.ui.focus.RestoreOnReturn
import dev.jellystructure.ravilo.ui.focus.requestFocusRetrying
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import dev.jellystructure.ravilo.ui.components.skeleton
import dev.jellystructure.ravilo.ui.components.ArrowRow
import androidx.compose.foundation.layout.PaddingValues
import dev.jellystructure.ravilo.ui.theme.raviloItemSpacing
import dev.jellystructure.ravilo.ui.theme.raviloRowGap
import dev.jellystructure.ravilo.ui.theme.raviloRowHeadPadB
import dev.jellystructure.ravilo.ui.theme.raviloTrackPadV
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.components.CollectionClapperGlyph
import dev.jellystructure.ravilo.ui.components.CollectionWallGlyph
import dev.jellystructure.ravilo.ui.components.CloseGlyph
import dev.jellystructure.ravilo.ui.components.TriangleGlyph
import dev.jellystructure.ravilo.ui.components.GlyphDirection
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.focus.keepsItsPlaceWhenResized
import dev.jellystructure.ravilo.ui.focus.rememberGutterBringIntoViewSpec
import dev.jellystructure.ravilo.ui.focus.LocalFocusVisible
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.flow.first
import dev.jellystructure.ravilo.ui.components.LoadErrorState
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import dev.jellystructure.ravilo.ui.components.classifyLoadFailure
import dev.jellystructure.ravilo.ui.seams.PageAttempt
import dev.jellystructure.ravilo.ui.seams.PageRetry
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalGridColumns
import dev.jellystructure.ravilo.ui.PlatformBackHandler
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.LocalPortraitGridColumns
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.components.LANG_CC
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.focus.backToTopOnBack
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.tryRequestFocus
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.PrefetchLazyGridEffect
import dev.jellystructure.ravilo.ui.seams.languageName
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.BrowseCard
import dev.jellystructure.shared.tv.SortDir
import dev.jellystructure.shared.tv.SortField
import dev.jellystructure.shared.tv.browseOrder
import dev.jellystructure.shared.tv.canonicalLanguage
import dev.jellystructure.shared.tv.initialBrowseSort
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

// ─── R187 (FR-RV-BROWSE1) — the generic browse page ────────────────────────────

enum class BrowseFacetKey { GENRE, TYPE, MATURITY, YEAR, WATCHED, AUDIO, SUBTITLES, CHANNEL, QUALITY, PEOPLE }   // R325 — PEOPLE is *Cast or crew*
/** Each field's "makes sense first" direction when newly selected (FR-RV-BROWSE1-fix: bidirectional
 *  sort) — e.g. Year defaults to newest-first (DESC), Title to A-Z (ASC). Re-selecting the already-
 *  active field flips [SortDir] instead of resetting to this default. */
private fun defaultDirFor(field: SortField): SortDir = when (field) {
    SortField.SOURCE -> SortDir.DESC
    SortField.RECENT -> SortDir.DESC
    SortField.TITLE -> SortDir.ASC
    SortField.YEAR -> SortDir.DESC
    SortField.MATURITY -> SortDir.ASC
    SortField.IMDB -> SortDir.DESC
    SortField.SIZE -> SortDir.DESC   // R317 — largest first
}

/** null bound = "Any" on that side (FR-RV-BROWSE1-6). Both null = filter off. */
data class MaturityRange(val from: Int? = null, val upTo: Int? = null) {
    val isActive: Boolean get() = from != null || upTo != null
    fun label(): String = when {
        from == null && upTo == null -> ""
        from == null -> "≤ $upTo"
        upTo == null -> "$from+"
        from == upTo -> "$from"
        else -> "$from–$upTo"
    }
}

/** DEB-8695 (DEB-8652, FR-6) — the person page's profile request: running, or over with the answer or without one. */
sealed class PersonProfileState {
    data object Loading : PersonProfileState()
    data class Done(val profile: dev.jellystructure.shared.tv.PersonProfile?) : PersonProfileState()
}

sealed class SeededBrowseState {
    data object Loading : SeededBrowseState()
    data class Loaded(val items: List<BrowseCard>) : SeededBrowseState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : SeededBrowseState()
}

/**
 * R187 — holds the raw fetch (one call, the FULL seed-matching set — see [TvApiClient.browseSeeded]'s
 * doc comment) plus every facet's active selection. Filtering/counting/sorting is plain, cheap Kotlin
 * over that in-memory list (a few hundred items at most) recomputed reactively in the composable via
 * `remember` — no further network round trip as the viewer toggles facets, per FR-RV-BROWSE1-5.
 */
class SeededBrowseStore(
    private val apiClient: TvApiClient,
    val seedQuery: ConditionGroup?,
    val seedMediaKind: String?,
    val continueWatching: Boolean = false,
    // R190 §C — set only for a person seed; drives the Seerr overflow row's own fetch, independent of
    // the facet-filtered grid (the row is person-scoped, not filter-scoped — FR-RV-PPL1-4).
    val personTmdbId: Int? = null,
    // R219 (FR-R219-6) — set only alongside [continueWatching] == true, when this page was reached from
    // a channel's own Continue row; forwarded as-is to continueAll(), which is the sole authority on
    // whether it ends up filtering anything (see HomeFeedService.continueWatchingAll's doc comment).
    val channelId: String? = null,
    // R253 (FR-R253-2) — the (field, direction) the page OPENS in; the viewer's Sort control is untouched.
    initialSort: Pair<SortField, SortDir> = SortField.RECENT to defaultDirFor(SortField.RECENT),
    /** R318 (FR-R318-2b) — the Recommended row's *See all*: fetched from `GET /api/tv/recommendations`
     *  (with [channelId] when the row was on a channel page), opened in the list's own order, and the
     *  Sort control offers that order first, labelled [sourceLabel] (the row's title). */
    val recommendations: Boolean = false,
    val sourceLabel: String? = null,
) {
    /** R317 (FR-R317-4) — whether any loaded card carries a size; the *Size* sort is offered only then. */
    val hasSizes: Boolean get() = (state.value as? SeededBrowseState.Loaded)?.items?.any { it.sizeBytes != null } == true
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<SeededBrowseState>(SeededBrowseState.Loading)
    val state: StateFlow<SeededBrowseState> = _state.asStateFlow()
    private val _seerrOverflow = MutableStateFlow<List<dev.jellystructure.shared.tv.DiscoverEntry>>(emptyList())
    val seerrOverflow: StateFlow<List<dev.jellystructure.shared.tv.DiscoverEntry>> = _seerrOverflow.asStateFlow()
    private val _profile = MutableStateFlow<PersonProfileState>(PersonProfileState.Loading)
    /** DEB-8695 (DEB-8652, FR-6) — who the person is; [PersonProfileState.Done] with a null profile is every way of not having it. */
    val profile: StateFlow<PersonProfileState> = _profile.asStateFlow()
    private var profileJob: Job? = null
    /** DEB-8695 (FR-3, FR-6) — fetched by the person page on every layout (the handset's P2 row, the TV's *More*), once per
     *  kept store: an answer stays across a Back, a failure or a `404` is tried again on the next visit and never shows text. */
    fun loadProfile() {
        val pid = personTmdbId ?: return
        if ((_profile.value as? PersonProfileState.Done)?.profile != null || profileJob?.isActive == true) return
        profileJob = scope.launch {
            val p = runCatching { apiClient.personProfile(pid) }.getOrNull()
            _profile.value = PersonProfileState.Done(p)
        }
    }
    val gridState = browseLazyGridState()
    val facetBarState = LazyListState()
    /** R362 (FR-R362-1) — the facet-bar chip last focused (a facet's name, `"reset"` or `"sort"`): Down from the app
     *  bar and Up from the grid return to it while it is fully on screen. Replaces the bar's `focusRestorer()`. */
    var lastChipKey: String? = null
    /** R362 (FR-R362-6) — each chip's left edge in root coordinates (px), so its popover opens under it.
     *  DEB-10680 (FR-3) — observable, so an open popover follows its chip when the strip moves it. */
    internal val chipX = mutableStateMapOf<String, Float>()
    var focusItemKey: String? = null
    /** R361 (FR-R361-4/5) — where [focusItemKey] sat in the filtered, sorted list when it was opened. */
    var focusItemIndex: Int = 0
    /** R187 (FR-RV-BROWSE1-10) — the sort the grid was last laid out in. The screen scrolls to the top
     *  only when the viewer's choice differs from it, never merely because the page composed again. */
    internal var laidOutSort: Pair<SortField, SortDir> = initialSort
    private var loadJob: Job? = null
    /** Channel id -> display name, for the Channel facet's labels — [BrowseCard] only carries ids.
     *  R187 fix: fetched by the store itself (cheap, config-only) in [load] instead of being threaded
     *  in by whichever screen happened to have a [dev.jellystructure.shared.tv.HomeFeed] already loaded
     *  — that left it silently empty (raw ids shown) whenever the seeded page was reached any other way,
     *  e.g. the Movies/Series tabs. Empty until the fetch resolves. */
    var channelNames by mutableStateOf(emptyMap<String, String>())
        private set
    /** DEB-4077 (DEB-4032, FR-8) — Jellyfin collection id -> name, from the browse response's `box_sets`. Empty on an older server. */
    var boxSetNames by mutableStateOf(emptyMap<String, String>())
        private set

    // Active facet selections — multi-select OR within a facet (FR-RV-BROWSE1-4).
    var genre by mutableStateOf(setOf<String>())
    var type by mutableStateOf(setOf<String>())
    var maturity by mutableStateOf(MaturityRange())
    var year by mutableStateOf(setOf<String>())
    var watched by mutableStateOf(setOf<String>())
    var audio by mutableStateOf(setOf<String>())
    /** DEB-8863 (DEB-8848, FR-5) — selected subtitle languages, as canonical codes ([canonicalLanguage]); `da` and `dan` are one value. */
    var subtitles by mutableStateOf(setOf<String>())
    var channel by mutableStateOf(setOf<String>())
    var quality by mutableStateOf(setOf<String>())
    /** R325 (FR-R325-4) — selected people, as TMDB ids in string form (the facet's value type); names in [peopleNames]. */
    var people by mutableStateOf(setOf<String>())
    var peopleNames by mutableStateOf(emptyMap<String, String>())
        private set
    var sortField by mutableStateOf(initialSort.first)
    var sortDir by mutableStateOf(initialSort.second)
    var openFacet by mutableStateOf<BrowseFacetKey?>(null)
    var sortOpen by mutableStateOf(false)

    val popoverOpen: Boolean get() = openFacet != null || sortOpen

    /** R187 (FR-RV-BROWSE1-8a) — an open popover belongs to one visit to the page, not to the store,
     *  which outlives it (the bottom bar's pages keep their stores between visits). */
    fun closePopovers() { openFacet = null; sortOpen = false }

    val hasActiveFilters: Boolean
        get() = genre.isNotEmpty() || type.isNotEmpty() || maturity.isActive || year.isNotEmpty() ||
            watched.isNotEmpty() || audio.isNotEmpty() || subtitles.isNotEmpty() || channel.isNotEmpty() || quality.isNotEmpty() || people.isNotEmpty()

    fun resetFilters() {
        genre = emptySet(); type = emptySet(); maturity = MaturityRange(); year = emptySet()
        watched = emptySet(); audio = emptySet(); subtitles = emptySet(); channel = emptySet(); quality = emptySet(); people = emptySet()
    }

    fun load() {
        loadJob?.cancel()
        pageRetry.cancel()
        // R187 (FR-RV-BROWSE1-10) — a return re-fetches (the watched ✓ must be fresh) but keeps the list on
        // screen until the new one lands, as R40 says a kept store does. Going through Loading took the grid
        // out of composition and flashed "Loading…" on every Back.
        val refreshing = _state.value is SeededBrowseState.Loaded
        if (!refreshing) _state.value = SeededBrowseState.Loading
        // R187 fix — fetch the Channel facet's id->name map here (cheap, config-only) instead of
        // relying on a caller that may not have one loaded; best-effort, never blocks/fails the main
        // items load.
        if (!continueWatching) scope.launch {
            runCatching { apiClient.getChannels() }.getOrNull()?.let { list ->
                channelNames = list.associate { it.id to it.name }
            }
        }
        // R190 §C — independent of the main items load: empty (Seerr off, or no matches) is a normal,
        // silent outcome, never surfaced as an error.
        personTmdbId?.let { pid ->
            scope.launch {
                _seerrOverflow.value = runCatching { apiClient.getPersonOverflow(pid) }.getOrElse { emptyList() }
            }
        }
        loadJob = scope.launch {
            val r = runCatching { fetchLoaded() }
            failureRetryable = r.isFailure && classifyLoadFailure(r.exceptionOrNull()).retryable
            val next = r.getOrElse { SeededBrowseState.Error(it.message ?: "", loadErrorKindOf(it)) }
            // A superseded load (runCatching also catches its cancellation) and a failed refresh both leave
            // the screen as it is: stale titles beat an error page over a list the viewer was reading.
            if (!isActive || (refreshing && next is SeededBrowseState.Error)) return@launch
            _state.value = next
            pageRetry.update(retryable = failureRetryable)
        }
    }

    private suspend fun fetchLoaded(): SeededBrowseState.Loaded =
        if (recommendations) {
            SeededBrowseState.Loaded(apiClient.recommendations(channelId).items)
        } else if (continueWatching) {
            val items = apiClient.continueAll(channelId)
            SeededBrowseState.Loaded(items.map { BrowseCard(card = it) })
        } else {
            val resp = apiClient.browseSeeded(seedQuery, seedMediaKind)
            boxSetNames = resp.boxSets.associate { it.id to it.name }   // DEB-4077 (FR-8)
            peopleNames = resp.people.mapNotNull { p -> p.id?.let { it.toString() to p.name } }.toMap()   // R325
            SeededBrowseState.Loaded(resp.items)
        }

    private var failureRetryable = false

    /** DEB-6552 (DEB-4390, FR-7) — a failed first load is tried again, quietly, while this page is in the stack. */
    private val pageRetry = PageRetry(scope, isError = { _state.value is SeededBrowseState.Error }, attempt = {
        val r = runCatching { fetchLoaded() }
        currentCoroutineContext().ensureActive()
        val loaded = r.getOrNull()
        if (loaded != null) { if (_state.value is SeededBrowseState.Error) _state.value = loaded; PageAttempt.LOADED }
        else if (classifyLoadFailure(r.exceptionOrNull()).retryable) PageAttempt.RETRY else PageAttempt.VERDICT
    })

    /** DEB-6552 (FR-7) — the navigation stack holds this page (or no longer does). */
    fun setInStack(inStack: Boolean) = pageRetry.update(inStack, failureRetryable)
}

private fun yearDecade(year: Int?): String? = year?.let { "${(it / 10) * 10}s" }

/** Three-state Watched facet (FR-RV-BROWSE1-9 addendum): "in progress" is the same signal Continue
 *  Watching already uses (unwatched but with playback progress), surfaced here as its own value rather
 *  than folded into "unwatched". */
private fun watchedState(c: MediaCard): String = when {
    c.watched -> "watched"
    (c.progressPct ?: 0f) > 0f -> "in_progress"
    else -> "unwatched"
}

/** Does [card] pass every active facet EXCEPT [excluding] — the "count against the seed with every
 *  other active facet applied" semantics of FR-RV-BROWSE1-5. */
internal fun SeededBrowseStore.matches(card: BrowseCard, excluding: BrowseFacetKey?): Boolean {
    val c = card.card
    if (excluding != BrowseFacetKey.GENRE && genre.isNotEmpty() && card.genres.none { it in genre }) return false
    if (excluding != BrowseFacetKey.TYPE && type.isNotEmpty() && c.kind.name !in type) return false
    if (excluding != BrowseFacetKey.MATURITY && maturity.isActive) {
        val age = c.ageRating
        if (maturity.from != null && age < maturity.from!!) return false
        if (maturity.upTo != null && age > maturity.upTo!!) return false
    }
    if (excluding != BrowseFacetKey.YEAR && year.isNotEmpty() && yearDecade(c.year) !in year) return false
    if (excluding != BrowseFacetKey.WATCHED && watched.isNotEmpty() && watchedState(c) !in watched) return false
    if (excluding != BrowseFacetKey.AUDIO && audio.isNotEmpty() && card.audioLanguages.none { it in audio }) return false
    if (excluding != BrowseFacetKey.SUBTITLES && subtitles.isNotEmpty() && card.subtitleLanguageValues().none { it in subtitles }) return false   // DEB-8863
    if (excluding != BrowseFacetKey.CHANNEL && channel.isNotEmpty() && collectionValues(card).none { it in channel }) return false
    if (excluding != BrowseFacetKey.QUALITY && quality.isNotEmpty() && card.quality !in quality) return false
    if (excluding != BrowseFacetKey.PEOPLE && people.isNotEmpty() && card.people.none { it.toString() in people }) return false   // R325
    return true
}

/** DEB-4077 (DEB-4032, FR-8) — the *Collection* chip holds two kinds of value; a Jellyfin collection's id carries this prefix in
 *  client state only, so the two id spaces never meet. A Ravilo collection's value is its bare channel id, as before. */
internal const val BOX_SET_PREFIX = "box:"

internal fun isBoxSetValue(value: String): Boolean = value.startsWith(BOX_SET_PREFIX)

/** Every *Collection* value one card carries: its Ravilo collections, then its Jellyfin collections. */
internal fun collectionValues(card: BrowseCard): List<String> = card.channels + card.boxSets.map { BOX_SET_PREFIX + it }

/** DEB-8863 (DEB-8848, FR-2, FR-5) — the card's subtitle languages as one canonical value each, so `da` and `dan` meet. */
internal fun BrowseCard.subtitleLanguageValues(): List<String> = subtitleLanguages.mapNotNull { canonicalLanguage(it) }.distinct()

internal data class FacetValue(val value: String, val count: Int)

/** Value list for [key], counted against every OTHER active facet, ordered by count desc then by raw
 *  value (FR-RV-BROWSE1-5) — display labels are resolved separately, at render time
 *  ([facetValueLabel]), since [str] is `@Composable` and this runs inside a plain `remember` block. */
internal fun SeededBrowseStore.valuesFor(all: List<BrowseCard>, key: BrowseFacetKey): List<FacetValue> {
    val narrowed = all.filter { matches(it, key) }
    val counts = mutableMapOf<String, Int>()
    fun bump(value: String) { counts[value] = (counts[value] ?: 0) + 1 }
    for (card in narrowed) {
        val c = card.card
        when (key) {
            BrowseFacetKey.GENRE -> card.genres.forEach { bump(it) }
            BrowseFacetKey.TYPE -> bump(c.kind.name)
            BrowseFacetKey.YEAR -> yearDecade(c.year)?.let { bump(it) }
            BrowseFacetKey.WATCHED -> bump(watchedState(c))
            BrowseFacetKey.AUDIO -> card.audioLanguages.forEach { bump(it) }
            BrowseFacetKey.SUBTITLES -> card.subtitleLanguageValues().forEach { bump(it) }   // DEB-8863
            BrowseFacetKey.CHANNEL -> collectionValues(card).forEach { bump(it) }
            BrowseFacetKey.QUALITY -> card.quality?.let { bump(it) }
            BrowseFacetKey.PEOPLE -> card.people.forEach { bump(it.toString()) }   // R325 — ids; names at render time
            BrowseFacetKey.MATURITY -> {} // range picker, not a checklist
        }
    }
    return counts.entries
        .map { (v, n) -> FacetValue(v, n) }
        .sortedWith(compareByDescending<FacetValue> { it.count }.thenBy { it.value.lowercase() })
}

/** Display label for one facet VALUE (as opposed to [facetLabel], the facet's own name) — Composable
 *  because Type/Watched values need translation; everything else (genre names, decade labels, language
 *  codes, quality tiers) is already display-ready. [channelNames] resolves a channel id to its
 *  configured name (threaded in from the already-loaded Home/channel data by the caller). */
@Composable
private fun facetValueLabel(key: BrowseFacetKey, value: String, channelNames: Map<String, String>, peopleNames: Map<String, String> = emptyMap(), boxSetNames: Map<String, String> = emptyMap()): String = when (key) {
    BrowseFacetKey.TYPE -> when (value) {
        "MOVIE" -> str("browse.type.movie")
        "MUSIC_VIDEO" -> str("browse.type.musicvideo")
        else -> str("browse.type.series")
    }
    BrowseFacetKey.WATCHED -> when (value) {
        "watched" -> str("browse.watched.watched")
        "in_progress" -> str("browse.watched.in_progress")
        else -> str("browse.watched.unwatched")
    }
    BrowseFacetKey.CHANNEL -> if (isBoxSetValue(value)) boxSetNames[value.removePrefix(BOX_SET_PREFIX)] ?: value else channelNames[value] ?: value
    BrowseFacetKey.AUDIO, BrowseFacetKey.SUBTITLES -> languageName(value) ?: value
    BrowseFacetKey.PEOPLE -> peopleNames[value] ?: value   // R325
    else -> value
}

private fun SeededBrowseStore.selectionFor(key: BrowseFacetKey): Set<String> = when (key) {
    BrowseFacetKey.GENRE -> genre; BrowseFacetKey.TYPE -> type; BrowseFacetKey.YEAR -> year
    BrowseFacetKey.WATCHED -> watched; BrowseFacetKey.AUDIO -> audio
    BrowseFacetKey.SUBTITLES -> subtitles
    BrowseFacetKey.CHANNEL -> channel; BrowseFacetKey.QUALITY -> quality
    BrowseFacetKey.PEOPLE -> people
    BrowseFacetKey.MATURITY -> emptySet()
}

private fun SeededBrowseStore.toggle(key: BrowseFacetKey, value: String) {
    val cur = selectionFor(key)
    val next = if (value in cur) cur - value else cur + value
    when (key) {
        BrowseFacetKey.GENRE -> genre = next; BrowseFacetKey.TYPE -> type = next
        BrowseFacetKey.YEAR -> year = next; BrowseFacetKey.WATCHED -> watched = next
        BrowseFacetKey.AUDIO -> audio = next; BrowseFacetKey.SUBTITLES -> subtitles = next; BrowseFacetKey.CHANNEL -> channel = next
        BrowseFacetKey.QUALITY -> quality = next; BrowseFacetKey.PEOPLE -> people = next; BrowseFacetKey.MATURITY -> {}
    }
}

private fun sortedFiltered(store: SeededBrowseStore, all: List<BrowseCard>): List<BrowseCard> =
    browseOrder(all.filter { store.matches(it, null) }, store.sortField, store.sortDir)

/**
 * R187 — the shared browse page (FR-RV-BROWSE1). Movies/Series (predefined [SeededBrowseStore.seedMediaKind]
 * filters, no [breadcrumb]) and a row's "→ See all" drill-in (arbitrary seed + [breadcrumb] naming the
 * row it came from) both render through this one composable — matching every other top-level/drill-in
 * screen in the app (Home, Channel), it always carries the full nav [AppBar], not a page-local back
 * affordance; system/D-pad Back is handled globally (see [onBack]'s doc on the other screens).
 */
@Composable
fun SeededBrowseScreen(
    store: SeededBrowseStore,
    title: String,
    breadcrumb: String?,
    subtitle: String?,
    showTypeFacet: Boolean,
    showFacetBar: Boolean,
    displayName: String,
    /** Which nav tab (if any) to highlight — pass Movies/Series' own index when this IS that tab;
     *  -1 (default) for a seeded drill-in that isn't itself one of the section tabs. */
    activeNav: Int = -1,
    onBack: () -> Unit,
    onNavSelect: (Int) -> Unit = {},
    onProfile: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    onItemSelect: (MediaCard) -> Unit,
    // R190 §B — the role/department meta line under the title, for a person seed only (FR-RV-PPL1-3).
    personRoleLine: String? = null,
    /** DEB-8695 (DEB-8652, FR-1) — the person's `w185` photo, carried in from the face that was tapped; null draws the initial. */
    personImageUrl: String? = null,
    // R190 §C — opens the existing Seerr request flow for an overflow-row tile; null when this page
    // isn't a person seed (the row itself is hidden then too, see [SeededBrowseStore.seerrOverflow]).
    onRequestSelect: ((dev.jellystructure.shared.tv.DiscoverEntry) -> Unit)? = null,
    /** R267 (FR-R267-2/-5c) — the Library page's type dropdown, drawn in the handset top row. Null on
     *  every other use of this screen, which is the point: the slot is empty on a page it does not
     *  belong to. */
    handsetTopSlot: (@Composable () -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    // R267 — keyed on the STORE, not on Unit. Found on the Pixel 9: switching the Library type swaps
    // in a different store (one per kind), but this screen is not recomposed from scratch when only
    // the type changes — R262's `contentKey = "section"` keeps Home/Browse/Discover as one entry in
    // the content transition on purpose — so a `LaunchedEffect(Unit)` never re-ran and the new store
    // was never loaded. The page sat on "Loading…" forever. Keying on the store is also just more
    // honest: the effect's job is "load THIS store".
    LaunchedEffect(store) {
        // R362 (FR-R362-4, amends R187 FR-RV-BROWSE1-10) — every arrival shows the facet bar from its start, so the
        // applied filter chips are in view; the bar keeps its scroll only while the viewer is in it.
        // `requestScrollToItem`, not `scrollToItem`: the latter waits for the bar's first layout, which on a first
        // visit only comes after the load below.
        store.facetBarState.requestScrollToItem(0)
        store.load()
    }
    // R187 (FR-RV-BROWSE1-8a) — leaving the page closes its popovers. Found on the Pixel 9: the open flag
    // lives on the store, so a Genre popover left open came back with the Library tab on every visit.
    DisposableEffect(store) { onDispose { store.closePopovers() } }
    // R187 (FR-RV-BROWSE1-8b) — a phone's Back gesture never reaches the popover rows' key-event onBack
    // (the dispatcher takes it, and a touch-opened popover holds no focus), so it ran RaviloApp's ladder
    // instead: back-to-top, then Home. Registered after RaviloApp's handler, so it wins while enabled
    // (FR-R304-3's pattern). Off on the TV, whose Back is a key event the focused row already consumes.
    PlatformBackHandler(enabled = !isTvPlatform && store.popoverOpen) { store.closePopovers() }
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val gridState = store.gridState
    val firstCellFR = remember { FocusRequester() }
    val navBarFR = remember { FocusRequester() }
    // R187 fix — one FocusRequester per facet chip (plus sort), so a closed popover can restore focus
    // to the exact chip that opened it. Without this, Compose's default focus-loss recovery on the
    // popover's removal was landing focus on the AppBar's Home tab instead — a stray next D-pad press
    // (a normal "move to the next facet" RIGHT+OK) silently navigated the viewer clean out of the page.
    val facetChipFRs = remember { BrowseFacetKey.entries.associateWith { FocusRequester() } }
    val sortChipFR = remember { FocusRequester() }
    val resetChipFR = remember { FocusRequester() }
    val emptyResetFR = remember { FocusRequester() }   // DEB-5837 (FR-5) — the empty grid's own Reset filters button
    val firstFacetFR = facetChipFRs.getValue(BrowseFacetKey.GENRE)
    // R361/R362 — the grid's focus bookkeeping, hoisted so the facet bar's Down can aim at a real tile.
    val gridFocus = rememberGridFocus(gridState)
    val focusManager = LocalFocusManager.current
    // R362 (FR-R362-2/7) — the grid's first fully visible tile, by a key-targeted requester (never one fixed to
    // item 0, which is not composed once the grid has scrolled); the native move if even that fails.
    var gridKeys by remember { mutableStateOf<List<Any>>(emptyList()) }
    val focusGridTop: (FocusDirection) -> Unit = { dir ->
        scope.launch {
            val keys = gridKeys
            val vis = gridState.layoutInfo.visibleItemsInfo.filter { it.index < keys.size }
            val idx = (vis.firstOrNull { it.offset.y >= 0 } ?: vis.firstOrNull())?.index ?: 0
            if (keys.isEmpty() || !gridFocus.focusIndex(keys, idx)) focusManager.moveFocus(dir)
        }
    }
    // R362 (FR-R362-1/2) — the facet bar's entry: the chip last focused if it is fully on screen, else the bar back
    // at its start and Genre; if neither can be focused, the grid's first visible tile. Never a dead key.
    val focusFacetBar: () -> Unit = {
        scope.launch {
            val info = store.facetBarState.layoutInfo
            val fully = info.visibleItemsInfo
                .filter { it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset }
                .map { it.key.toString() }.toSet() + "sort"   // DEB-7511 — Sort is pinned outside the row: always on screen
            val target = facetEntryTarget(store.lastChipKey, fully)
            val fr = when (target) {
                null -> null
                "sort" -> sortChipFR
                "reset" -> resetChipFR
                else -> BrowseFacetKey.entries.firstOrNull { it.name == target }?.let { facetChipFRs.getValue(it) }
            }
            if (fr != null && fr.requestFocusAwaiting(maxFrames = 3)) return@launch
            scrollThenFocus(store.facetBarState, 0, firstFacetFR) { focusGridTop(FocusDirection.Down) }
        }
    }
    // DEB-10006 (FR-R280-3) — Down into the page from above it. A failed load has neither chips nor grid: its card's
    // first button is the page, and with a filter bar promised the key went looking for a chip and ended nowhere.
    val failureFR = remember { FocusRequester() }
    val focusPageTop: () -> Unit = {
        when {
            state is SeededBrowseState.Error -> { runCatching { failureFR.requestFocus() } }
            showFacetBar -> focusFacetBar()
            else -> focusGridTop(FocusDirection.Down)
        }
    }
    // R267 (FR-R267-6) — on a handset there is no nav row in the AppBar to focus (the pages moved to
    // the bottom bar), so this request fell through to the first grid cell and drew a D-pad focus ring
    // around a poster on a touch screen. Found on the Pixel 9. Selection on a phone is never carried
    // by focus; the bar's own pill carries it.
    val handsetLayout = LocalHandset.current
    // DEB-8695 (DEB-8652, FR-5) — P2 · Compact is the handset's person page; every other layout is DEB-8824's C · Header photo (TV, Mac, Linux, wide Web).
    val compactProfile = handsetLayout && store.personTmdbId != null
    val headerProfile = !handsetLayout && store.personTmdbId != null
    val profileState by store.profile.collectAsState()
    val collapse = remember(store) { ProfileCollapse() }
    val space = remember(store) { ProfileSpace(resolvedAtStart = profileState is PersonProfileState.Done) }
    var bioOpen by remember(store) { mutableStateOf(false) }
    val moreFR = remember { FocusRequester() }
    LaunchedEffect(store, compactProfile, headerProfile) { if (compactProfile || headerProfile) store.loadProfile() }
    // FR-4 (phone) — the space settles only if the viewer has not scrolled or touched; either one keeps it for the visit.
    LaunchedEffect(profileState is PersonProfileState.Done) { if (profileState is PersonProfileState.Done) space.resolved() }
    LaunchedEffect(store, compactProfile) {
        if (!compactProfile) return@LaunchedEffect
        snapshotFlow { collapse.offset < 0f || gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 }
            .first { it }
        space.touch()
    }
    // R361 — whether this arrival is a Back-return to an opened tile (read once: the grid spends the key).
    val returning = remember(store) { store.focusItemKey != null }
    LaunchedEffect(Unit) {
        if (!handsetLayout && !returning) navBarFR.tryRequestFocus()
    }
    // R257 (FR-R257-1) — a seeded page is pushed from a tile / See all / a cast face: the viewer's
    // attention is on the content, not the app bar (whose first item, with activeNav = -1, is *Home* —
    // one stray OK left the page). The bar only HOLDS focus until the first results compose (R60:
    // something must, or Back bypasses Compose); then the first cell takes it — unless the viewer has
    // already moved off the bar themselves.
    val freshEntry = !returning
    // DEB-4287 — the bar and the title draw first; the facet strip and the grid compose in the next frame (a Back-return
    // keeps its tile at once), and a swap of the store (Movies to Series) takes the old grid down a frame before the new one.
    val pastFirstFrame = dev.jellystructure.ravilo.ui.components.rememberPastFirstFrame(key = store, skip = returning)
    // DEB-4291 — per store: the screen outlives a swap of the store (Movies to Series), and a Down pressed on the first
    // must not turn the second's arrival focus off.
    var movedOffBar by remember(store) { mutableStateOf(false) }
    val barCollapsed by dev.jellystructure.ravilo.ui.components.rememberBarCollapsed(gridState)   // DEB-4270 (FR-15, FR-18)
    val barScrolled by remember { derivedStateOf {
        gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0
    } }
    val navItems = raviloNavItems()

    Box(
        modifier = Modifier.fillMaxSize().background(colors.background)
            .then(if (compactProfile) Modifier.pointerInput(space) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.type == PointerEventType.Press || e.type == PointerEventType.Scroll) space.touch()
                    }
                }
            } else Modifier)
            .backToTopOnBack(
                atTop = { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0 && collapse.offset == 0f },
                onBackToTop = {
                    scope.launch {
                        collapse.reset()
                        runCatching { gridState.animateScrollToItem(0) }
                        runCatching { navBarFR.requestFocus() }
                    }
                },
            ),
    ) {
        Column(Modifier.fillMaxSize().padding(top = RaviloDimens.appBarHeight + 24.dp)
            .then(if (compactProfile) Modifier.nestedScroll(collapse.connection) else Modifier)) {
            // DEB-7459 (DEB-7398, FR-1..FR-5, FR-8) — breadcrumb, title, role and count on one line (B · Split).
            val count = (state as? SeededBrowseState.Loaded)?.let { sortedFiltered(store, it.items).size }
            val role = listOfNotNull(personRoleLine, subtitle).joinToString(" · ").ifBlank { null }
            val lang = LocalLang.current
            val profile = (profileState as? PersonProfileState.Done)?.profile
            val moreShown = headerProfile && personHasMore(profile, lang)
            if (compactProfile) PersonCompactProfile(
                name = title, breadcrumb = breadcrumb, role = role, count = count, loadingCount = state is SeededBrowseState.Loading,
                carriedImageUrl = personImageUrl, state = profileState, holding = space.holding, onMore = { bioOpen = true },
                modifier = Modifier.collapsing(collapse),
            ) else if (headerProfile) {
                // DEB-8824 (DEB-8652, FR-5's TV amendment) — C · Header photo: the carried-in portrait, the name, then *More* once the
                // answer has something to open; the line is 68 dp whatever has arrived, so the grid never moves (FR-4).
                val scale = personHeaderScale(dev.jellystructure.ravilo.ui.theme.isDesktopLayout)
                BrowseHeader(
                    title = title, breadcrumb = breadcrumb, role = role,
                    count = count, loading = state is SeededBrowseState.Loading,
                    lead = { PersonHeaderPhoto(title, personImageUrl, scale) },
                    trail = if (moreShown) ({
                        PersonMoreButton(
                            moreFR, scale, onOpen = { bioOpen = true },
                            onUp = { requestFocusRetrying(scope, navBarFR) },
                            onDown = focusPageTop,
                        )
                    }) else null,
                    minLineHeight = PERSON_LINE_HEIGHT * scale, leadScale = scale,
                )
            } else BrowseHeader(
                title = title, breadcrumb = breadcrumb, role = role,
                count = count, loading = state is SeededBrowseState.Loading,
            )
            Spacer(Modifier.height(if (handsetLayout) 12.dp else 16.dp))

            // DEB-2349 (FR-5) — the grid (or the error) fades in once over the loading line; the title above it does not.
            Column(Modifier.fillMaxWidth().weight(1f).fadeInOnLoad(loading = state is SeededBrowseState.Loading)) {
                if (pastFirstFrame) when (val s = state) {
                    // DEB-4091 FR-1 — poster shimmers in the loaded grid's columns, not a centred line.
                    is SeededBrowseState.Loading -> Column(Modifier.fillMaxWidth().weight(1f)) {
                        if (showFacetBar) {
                            FacetBarSkeleton()
                            Spacer(Modifier.height(14.dp))
                        }
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            dev.jellystructure.ravilo.ui.components.TileShimmerGrid(
                                if (LocalPortrait.current) LocalPortraitGridColumns.current else LocalGridColumns.current,
                            )
                        }
                    }
                    is SeededBrowseState.Error -> Box(Modifier.fillMaxWidth().weight(1f)) {
                        LoadErrorState(s.kind, onRetry = { store.load() }, onBack = onBack, primaryFocus = failureFR)
                    }
                    is SeededBrowseState.Loaded -> {
                        if (showFacetBar) {
                            FacetBar(
                                store = store, all = s.items, showTypeFacet = showTypeFacet,
                                facetChipFRs = facetChipFRs, sortChipFR = sortChipFR, resetChipFR = resetChipFR,
                                onBarUp = { requestFocusRetrying(scope, if (moreShown) moreFR else navBarFR) },
                                onBarDown = { focusGridTop(FocusDirection.Down) },
                            )
                            // R187 fix — small, restrained open/close motion (fade + vertical expand, ~150ms)
                            // instead of the popover just snapping in; matches AppBar's own tween(180) idiom.
                            AnimatedVisibility(
                                visible = store.popoverOpen,
                                enter = fadeIn(tween(150)) + expandVertically(tween(150)),
                                exit = fadeOut(tween(120)) + shrinkVertically(tween(120)),
                            ) {
                                val open = store.openFacet
                                if (open != null) {
                                    FacetPopover(
                                        store = store, all = s.items, key = open,
                                        onClose = { store.openFacet = null; requestFocusRetrying(scope, facetChipFRs.getValue(open)) },
                                    )
                                } else if (store.sortOpen) {
                                    SortPopover(store = store, onClose = { store.sortOpen = false; requestFocusRetrying(scope, sortChipFR) })
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                        }
                        val filtered = remember(s.items, store.genre, store.type, store.maturity, store.year, store.watched, store.audio, store.subtitles, store.channel, store.quality, store.people, store.sortField, store.sortDir) {
                            sortedFiltered(store, s.items)
                        }
                        // Bug fix — a sort change kept whatever grid position/focus the viewer had before,
                        // so "A–Z" could open still scrolled halfway down showing unrelated titles with the
                        // old focused tile silently re-highlighted. A new sort is a new list: drop the stale
                        // focus target and jump back to the top so the first (now differently-ordered) items
                        // are what's actually on screen — focus itself stays on the sort chip (unchanged).
                        // R187 (FR-RV-BROWSE1-10) — only on a real change. An effect also runs when it first
                        // composes, and this page composes afresh on every Back, so this used to throw away
                        // the kept scroll position (and R139's tile to refocus) on each return.
                        LaunchedEffect(store.sortField, store.sortDir) {
                            val sort = store.sortField to store.sortDir
                            if (sort == store.laidOutSort) return@LaunchedEffect
                            store.laidOutSort = sort
                            store.focusItemKey = null
                            runCatching { gridState.scrollToItem(0) }
                        }
                        val seerrOverflow by store.seerrOverflow.collectAsState()
                        val gridCards = remember(filtered) { filtered.map { it.card } }
                        SideEffect { gridKeys = gridCards.map { it.id } }
                        BrowseCardGrid(
                            items = gridCards,
                            gridState = gridState,
                            gridFocus = gridFocus,
                            firstCellFR = firstCellFR,
                            // R267 (FR-R267-6) — never on a handset. R257 hands focus to the first cell so
                            // a D-pad has somewhere to land; a touch screen has no D-pad, and the result
                            // is a focus ring drawn around one poster that the viewer never asked for and
                            // cannot clear. Seen on the Pixel 9. Selection on a phone is carried by the
                            // bottom bar's pill, never by focus.
                            focusFirstOnLoad = freshEntry && !movedOffBar && !handsetLayout,
                            // R187 (FR-RV-BROWSE1-10) — a TV refocuses the opened tile (R139). A phone
                            // focuses nothing: focus brings the tile fully into view, so a poster tapped
                            // at the screen's edge would move the grid the viewer came back to.
                            restoreItemKey = if (handsetLayout) null else store.focusItemKey,
                            // R361 (FR-R361-4) — a title that left the filtered list: the tile now at its index.
                            restoreItemIndex = store.focusItemIndex,
                            onRestoreResolved = { store.focusItemKey = null },
                            // An empty grid on return: the facet bar (the grid's own empty state shows), else the bar.
                            onEmpty = { requestFocusRetrying(scope, if (store.hasActiveFilters) emptyResetFR else if (showFacetBar) firstFacetFR else navBarFR) },
                            emptyAction = if (store.hasActiveFilters) EmptyAction(str("browse.reset_filters"), emptyResetFR) {
                                store.resetFilters()
                                // DEB-10025 (FR-R362-7) — the button goes with the filter, and focus left to that is the app
                                // bar's first tab's: the first title takes it as on arrival, else the filter row.
                                if (!handsetLayout) scope.launch { if (!firstCellFR.requestFocusAwaiting()) focusFacetBar() }
                            } else null,
                            onItemSelect = { card ->
                                store.focusItemKey = card.id
                                store.focusItemIndex = filtered.indexOfFirst { it.card.id == card.id }.coerceAtLeast(0)
                                onItemSelect(card)
                            },
                            seerrOverflow = if (onRequestSelect != null) seerrOverflow else emptyList(),
                            seerrRowLabel = str("browse.seerr_more", mapOf("name" to title)),
                            onRequestSelect = onRequestSelect,
                            onFirstRowUp = if (showFacetBar) focusFacetBar else null,
                        )
                    }
                }
            }
        }

        AppBar(
            navItems = navItems,
            activeNav = activeNav,
            onNavSelect = onNavSelect,
            navFR = navBarFR,
            onDown = {
                movedOffBar = true
                // R362 (FR-R362-1) — always into the page: a visible chip, else the grid's first visible tile.
                focusPageTop()
            },
            onProfile = onProfile,
            onSearch = onSearch,
            handsetTopSlot = handsetTopSlot,
            scrolled = barScrolled,
            collapsed = barCollapsed,
        )
        if (headerProfile && bioOpen) {
            // DEB-8824 (FR-5) — Back, Close, Escape or a click outside shuts the panel and puts focus back on *More*.
            PersonProfilePanel(
                name = title, profile = (profileState as? PersonProfileState.Done)?.profile, carriedUrl = personImageUrl,
                onClose = { bioOpen = false; requestFocusRetrying(scope, moreFR) },
            )
        }
        if (compactProfile) {
            // FR-5 — Back closes the sheet first; the page under it does not move.
            PlatformBackHandler(enabled = bioOpen) { bioOpen = false }
            PersonBioSheet(open = bioOpen, name = title, biography = (profileState as? PersonProfileState.Done)?.profile?.biography, onClose = { bioOpen = false })
        }
    }
}

@Composable
private fun facetChipPadding(): PaddingValues =
    if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) PaddingValues(horizontal = 13.dp, vertical = 7.dp) else PaddingValues(horizontal = 14.dp, vertical = 8.dp)

@Composable
private fun facetChipFont() = if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) 12.5.sp else 14.sp

internal const val SEEDED_COUNT_SKELETON = "seeded-count-skeleton"
internal const val SEEDED_FACET_SKELETON = "seeded-facet-skeleton"

/**
 * DEB-6709 (DEB-5837 FR-2/FR-3) — the facet strip while the grid loads: chips of the loaded chips' own height (their padding
 * around a measured line of their font) in the strip's own padding and spacing, so the grid starts where it will.
 */
@Composable
private fun FacetBarSkeleton() {
    val desk = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    val pad = facetChipPadding()
    val font = facetChipFont()
    val brush = dev.jellystructure.ravilo.ui.components.rememberShimmerBrush()
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = raviloHPad).testTag(SEEDED_FACET_SKELETON),
        horizontalArrangement = Arrangement.spacedBy(if (desk) 8.dp else 10.dp),
    ) {
        listOf(76.dp, 64.dp, 88.dp, 72.dp, 110.dp).forEach { w ->
            Text(" ", color = androidx.compose.ui.graphics.Color.Transparent, fontSize = font, fontFamily = Sora, maxLines = 1,
                modifier = Modifier.skeleton(shape, brush).padding(pad).width(w))
        }
    }
}

/** The facet chips the bar draws, in order (DEB-8863: *Subtitles* directly after *Audio*, only when a card carries a subtitle language). */
internal fun browseFacetKeys(all: List<BrowseCard>, showTypeFacet: Boolean): List<BrowseFacetKey> = buildList {
    add(BrowseFacetKey.GENRE)
    if (showTypeFacet) add(BrowseFacetKey.TYPE)
    add(BrowseFacetKey.MATURITY); add(BrowseFacetKey.YEAR); add(BrowseFacetKey.WATCHED)
    add(BrowseFacetKey.AUDIO)
    if (all.any { it.subtitleLanguages.isNotEmpty() }) add(BrowseFacetKey.SUBTITLES)   // DEB-8863 (DEB-8848, FR-5) — absent when no card carries one
    if (all.any { it.channels.isNotEmpty() || it.boxSets.isNotEmpty() }) add(BrowseFacetKey.CHANNEL)
    if (all.any { it.quality != null }) add(BrowseFacetKey.QUALITY)
    if (all.any { it.people.isNotEmpty() }) add(BrowseFacetKey.PEOPLE)   // R325 (FR-R325-4)
}

/**
 * DEB-9894 (R187 FR-RV-BROWSE1-4a) — the TV strip's two gutters fade: what is drawn under this is whole at each
 * [gutter]'s inner edge and gone at its outer edge. An opacity mask, so no colour is painted over the page and the fade
 * is right on every theme. [unfaded] is the span of x, in this box, the mask leaves alone: the chip that has focus.
 */
internal fun Modifier.gutterFade(gutter: androidx.compose.ui.unit.Dp, unfaded: () -> ClosedFloatingPointRange<Float>? = { null }): Modifier =
    graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        val g = gutter.toPx()
        val mask = androidx.compose.ui.graphics.BlendMode.DstIn
        val fade = {
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = g), size = Size(g, size.height), blendMode = mask)
            drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - g, endX = size.width),
                topLeft = Offset(size.width - g, 0f), size = Size(g, size.height), blendMode = mask)
        }
        val keep = unfaded()
        if (keep == null) fade() else clipRect(left = keep.start, right = keep.endInclusive, clipOp = androidx.compose.ui.graphics.ClipOp.Difference) { fade() }
    }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun FacetBar(
    store: SeededBrowseStore,
    all: List<BrowseCard>,
    showTypeFacet: Boolean,
    facetChipFRs: Map<BrowseFacetKey, FocusRequester>,
    sortChipFR: FocusRequester,
    resetChipFR: FocusRequester,
    onBarUp: () -> Unit,
    onBarDown: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val facets = browseFacetKeys(all, showTypeFacet)
    val chipShape = remember { RoundedCornerShape(18.dp) }
    // R337 — a computer's chips are the mockup's (`.chips b`: 30 dp, 12.5 sp, a faint plate; the active one ink on the
    // page's colour), so the whole bar — sort included — fits a 1200 dp window without scrolling sideways.
    val desk = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    val chipPad = facetChipPadding()
    val chipFont = facetChipFont()
    val chipIdle = if (desk) colors.fg.copy(alpha = 0.07f) else colors.surfaceVariant
    val chipGap = if (desk) 8.dp else 10.dp
    // DEB-9894 (R187 FR-RV-BROWSE1-4a) — the TV layout only: the chip that has focus rests wholly between the strip's
    // two raviloHPad gutters (the season row's rule, with Sort's left edge in the place of the screen's right edge),
    // the strip ends on the gutter, and the chips fade out across both. The phone and the desktop keep theirs.
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val gutter = raviloHPad
    // The Reset item is always in the row, empty with no filter applied, and still takes the row's spacing: the TV's
    // end padding gives that much back, so the last chip rests exactly raviloHPad before Sort either way.
    val endPad = if (tv) gutter - (if (store.hasActiveFilters) 0.dp else chipGap) else chipGap
    val reveal = if (tv) rememberGutterBringIntoViewSpec(gutter) else LocalBringIntoViewSpec.current
    // The chip whose ring is drawn, by its item key: never faded, wherever the strip is (mid-scroll, or moved by the wheel).
    val focusDrawn = LocalFocusVisible.current
    var ringedChip by remember { mutableStateOf<String?>(null) }
    // DEB-10025 (FR-R362-7) — Reset takes itself out of the row, and focus left to that is the app bar's first tab's.
    // The ring goes to the chip before Reset first (Sort if that chip cannot take it), then the filters are cleared.
    // Not on a handset, where nothing is selected by focus (FR-R267-6).
    val scope = rememberCoroutineScope()
    val handset = LocalHandset.current
    val resetFromRow: () -> Unit = {
        if (handset) store.resetFilters() else scope.launch {
            scrollThenFocus(store.facetBarState, facets.lastIndex, facetChipFRs.getValue(facets.last())) { sortChipFR.tryRequestFocus() }
            store.resetFilters()
        }
    }
    val unfaded = {
        val info = store.facetBarState.layoutInfo
        info.visibleItemsInfo.firstOrNull { focusDrawn && it.key == ringedChip }?.let { chip ->
            val x = (chip.offset - info.viewportStartOffset).toFloat()
            x..(x + chip.size)
        }
    }
    // R187 (FR-RV-BROWSE1-4, DEB-7511) — the Sort control is right-aligned: pinned outside the scrolling chips at the
    // page's right padding, so it sits under the header's count at rest however wide the chips are.
    Row(Modifier.fillMaxWidth().padding(end = raviloHPad).testTag(SEEDED_FACET_BAR_TAG), verticalAlignment = Alignment.CenterVertically) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides reveal) {
    LazyRow(
        // R187 (FR-RV-BROWSE1-10) — the strip comes back scrolled as it was left, like the grid.
        state = store.facetBarState,
        // R362 (review item 6) — no focusRestorer(): the screen's focusFacetBar() keeps the chip explicitly
        // (store.lastChipKey), and a restorer could redirect its request to a chip that is no longer composed.
        modifier = Modifier.weight(1f).then(if (tv) Modifier.gutterFade(gutter, unfaded) else Modifier),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = raviloHPad, end = endPad),
        horizontalArrangement = Arrangement.spacedBy(chipGap),
    ) {
        items(facets.size, key = { i -> facets[i].name }) { i ->
            val key = facets[i]
            val label = facetLabel(key)
            val active = when (key) {
                BrowseFacetKey.MATURITY -> store.maturity.isActive
                else -> store.selectionFor(key).isNotEmpty()
            }
            val badge = facetChipSummary(store, key)
            var focused by rememberFocusVisual()
            // R187 fix — was an instant color snap; a short tween reads as one more small, restrained
            // bit of polish rather than a jarring toggle (same idiom as AppBar's own scrolled-bg tween).
            val chipBg by animateColorAsState(if (active) (if (desk) colors.text else colors.accent) else chipIdle, tween(150), label = "facetChipBg")
            val look = rememberChipLook(focused, active, chipShape, colors, chipBg, originX = if (i == 0) 0f else 0.5f)
            Box(
                Modifier
                    // Outside the face's layer: the 1.05 growth is drawn only, so the chip's place the strip scrolls by does not move with focus.
                    .onGloballyPositioned { store.chipX[key.name] = it.positionInRoot().x }
                    .then(look.surface)
                    // DEB-10024 (R187 FR-RV-BROWSE1-4a) — the label is semi-bold with focus, so the chip is wider a frame
                    // after focus asked for its place; it asks again, or the last chip rests inside the right gutter.
                    // DEB-10680 (FR-3) — also while its popover is open: picking a value adds it to the label, and the chip that grew under the
                    // right fade was left there with focus in the popover.
                    .then(if (tv) Modifier.keepsItsPlaceWhenResized { focused || store.openFacet == key } else Modifier)
                    .dpadFocusable(
                        focusRequester = facetChipFRs[key],
                        onFocused = { focused = true; ringedChip = key.name; store.lastChipKey = key.name },
                        onBlurred = { focused = false; if (ringedChip == key.name) ringedChip = null },
                        onSelect = { store.openFacet = if (store.openFacet == key) null else key; store.sortOpen = false },
                        onUp = onBarUp, onDown = { if (store.openFacet == null) onBarDown() },
                        // Bug fix (live-tested on stue TV): this row sits directly under the AppBar, close
                        // enough that Right past the LAST chip fell through to native focus search and
                        // landed on the profile avatar instead of doing nothing -- an unrelated,
                        // disorienting jump. Left on the FIRST chip has the same risk. No-op both ends
                        // explicitly; every chip in between is untouched (still pure native search).
                        onLeft = { }.takeIf { i == 0 },
                    )
                    .padding(chipPad),
                contentAlignment = Alignment.Center,
            ) {
                ChipLabel(look, if (badge != null) "$label ($badge)" else label,
                    if (active) (if (desk) colors.background else colors.onAccent) else if (focused) colors.text else colors.textSecondary,
                    if (active || focused || desk) FontWeight.SemiBold else FontWeight.Normal, chipFont, Sora)
            }
        }
        item(key = "reset") {
            if (store.hasActiveFilters) {
                var focused by rememberFocusVisual()
                Box(
                    Modifier
                        .background(chipIdle, chipShape)
                        .focusRing(focused, chipShape, colors.focusRing, 2.dp)
                        .dpadFocusable(focusRequester = resetChipFR, onFocused = { focused = true; ringedChip = "reset"; store.lastChipKey = "reset" }, onBlurred = { focused = false; if (ringedChip == "reset") ringedChip = null }, onSelect = resetFromRow, onUp = onBarUp, onDown = onBarDown)
                        .padding(chipPad),
                    contentAlignment = Alignment.Center,
                ) {
                    // R315 — the ✕ is drawn, not typed.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CloseGlyph(colors.textSecondary, 13.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(str("browse.reset"), color = colors.textSecondary, fontSize = chipFont, fontFamily = Sora)
                    }
                }
            }
        }
    }
    }
        var focused by rememberFocusVisual()
        Box(
            Modifier
                .testTag(SEEDED_SORT_CHIP_TAG)
                .background(chipIdle, chipShape)
                .focusRing(focused, chipShape, colors.focusRing, 2.dp)
                .onGloballyPositioned { store.chipX["sort"] = it.positionInRoot().x }
                .dpadFocusable(
                    focusRequester = sortChipFR,
                    onFocused = { focused = true; store.lastChipKey = "sort" }, onBlurred = { focused = false },
                    onDown = { if (!store.sortOpen) onBarDown() },
                    onSelect = { store.sortOpen = !store.sortOpen; store.openFacet = null },
                    onUp = onBarUp,
                    // Bug fix -- see the matching comment on the facet chips above: this is always the
                    // row's true last item, so Right here must no-op rather than escape to the avatar.
                    onRight = { },
                )
                .padding(chipPad),
            contentAlignment = Alignment.Center,
        ) {
            // R315 — the direction triangle is drawn, not typed.
            val ink = if (focused) colors.text else colors.textSecondary
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(str("browse.sort") + ": " + sortLabel(store.sortField, store.sourceLabel), color = ink, fontSize = chipFont, fontFamily = Sora, fontWeight = if (desk) FontWeight.SemiBold else FontWeight.Normal)
                Spacer(Modifier.width(6.dp))
                TriangleGlyph(if (store.sortDir == SortDir.DESC) GlyphDirection.DOWN else GlyphDirection.UP, ink, 12.dp)
            }
        }
    }
}

/** R187 fix — the active-selection summary shown in a facet chip: the actual value name(s) for 1-2
 *  selections (e.g. "Action, Comedy"), then "+N" once there are more, instead of a bare count. */
@Composable
private fun facetChipSummary(store: SeededBrowseStore, key: BrowseFacetKey): String? {
    if (key == BrowseFacetKey.MATURITY) return store.maturity.label().takeIf { it.isNotBlank() }
    val sel = store.selectionFor(key)
    if (sel.isEmpty()) return null
    val names = sel.map { facetValueLabel(key, it, store.channelNames, store.peopleNames, store.boxSetNames) }
    return if (names.size <= 2) names.joinToString(", ") else names.take(2).joinToString(", ") + " +${names.size - 2}"
}

@Composable
private fun facetLabel(key: BrowseFacetKey): String = when (key) {
    BrowseFacetKey.GENRE -> str("browse.facet.genre"); BrowseFacetKey.TYPE -> str("browse.facet.type")
    BrowseFacetKey.MATURITY -> str("browse.facet.maturity"); BrowseFacetKey.YEAR -> str("browse.facet.year")
    BrowseFacetKey.WATCHED -> str("browse.facet.watched"); BrowseFacetKey.AUDIO -> str("browse.facet.audio")
    BrowseFacetKey.SUBTITLES -> str("browse.facet.subtitles")   // DEB-8863
    BrowseFacetKey.CHANNEL -> str("browse.facet.channel"); BrowseFacetKey.QUALITY -> str("browse.facet.quality")
    BrowseFacetKey.PEOPLE -> str("browse.facet.people")   // R325
}

@Composable
private fun sortLabel(field: SortField, sourceLabel: String?): String = when (field) {
    SortField.SOURCE -> sourceLabel.orEmpty()   // R318 — the page's own title; never a new string
    SortField.RECENT -> str("browse.sort.recent"); SortField.TITLE -> str("browse.sort.title")
    SortField.YEAR -> str("browse.sort.year")
    SortField.MATURITY -> str("browse.sort.maturity"); SortField.IMDB -> str("browse.sort.imdb")
    SortField.SIZE -> str("browse.sort.size")   // R317
}

/** Bidirectional-sort fix — a short, direction-aware sub-label under the field name in the popover
 *  (e.g. "Newest first" / "Oldest first", "A–Z" / "Z–A") so the arrow isn't the only cue. */
@Composable
private fun sortDirLabel(field: SortField, dir: SortDir): String = when (field) {
    SortField.SOURCE -> if (dir == SortDir.DESC) str("browse.sort.high_first") else str("browse.sort.low_first")
    SortField.TITLE -> if (dir == SortDir.ASC) str("browse.sort.az") else str("browse.sort.za")
    SortField.RECENT -> if (dir == SortDir.DESC) str("browse.sort.newest") else str("browse.sort.oldest")
    SortField.YEAR -> if (dir == SortDir.DESC) str("browse.sort.newest") else str("browse.sort.oldest")
    SortField.MATURITY -> if (dir == SortDir.ASC) str("browse.sort.low_first") else str("browse.sort.high_first")
    SortField.IMDB -> if (dir == SortDir.DESC) str("browse.sort.high_first") else str("browse.sort.low_first")
    SortField.SIZE -> if (dir == SortDir.DESC) str("browse.sort.largest") else str("browse.sort.smallest")   // R317
}

/**
 * R187 (FR-RV-BROWSE1-8) — "the popover owns the remote while open": this is a Box with its own
 * [dpadFocusable] elements, requesting focus onto itself the moment it opens. Compose's own focus
 * system is exclusive (only the focused element receives key events), so this needs no manual global
 * key interception the way the player's picker does — that pattern belongs to PlayerScreen's own
 * single-focus-root architecture, not this grid's native traversal (see the spec's backend-review
 * addendum). onBack closes and returns focus to the facet bar via [onClose].
 */
private fun facetChannelName(store: SeededBrowseStore, value: String): String? =
    if (isBoxSetValue(value)) store.boxSetNames[value.removePrefix(BOX_SET_PREFIX)] else store.channelNames[value]

/** R187 fix — the popover's width tracks its actual content instead of always spanning the full facet
 *  bar: a rough char-count heuristic over the (already display-ready, per [facetValueLabel]'s doc
 *  comment) longest value, clamped to a sane range. Audio gets extra room for its flag glyph. */
@Composable
private fun facetPopoverWidth(store: SeededBrowseStore, values: List<FacetValue>, key: BrowseFacetKey): androidx.compose.ui.unit.Dp {
    val maxLen = remember(values, store.channelNames, store.peopleNames, store.boxSetNames) {
        values.maxOfOrNull { v ->
            when (key) {
                BrowseFacetKey.CHANNEL -> facetChannelName(store, v.value)?.length ?: v.value.length
                BrowseFacetKey.AUDIO, BrowseFacetKey.SUBTITLES -> (languageName(v.value) ?: v.value).length
                BrowseFacetKey.PEOPLE -> store.peopleNames[v.value]?.length ?: v.value.length
                else -> v.value.length
            }
        } ?: 8
    }
    val flagAllowance = if (key == BrowseFacetKey.AUDIO || key == BrowseFacetKey.SUBTITLES || key == BrowseFacetKey.CHANNEL) 28 else 0   // DEB-4077 (FR-9): the kind glyph costs what the flag does
    return (maxLen * 8 + 110 + flagAllowance).coerceIn(220, 420).dp
}

/**
 * DEB-4079 (R187, FR-RV-BROWSE1-5a) — the colours of one row in a browse popover (facet checklist, Maturity range, Sort). A focused
 * row is inverted the way the TV bar's focused tab is: `colors.text` fill, `colors.background` ink, so nothing on it is drawn in
 * `accent` on the light fill. [focus] is 0 (resting) to 1 (focused); the three popovers share this, and the test reads it.
 */
internal class PopoverRowInk(val fill: Color, val label: Color, val quiet: Color, val count: Color, val mark: Color, val glyph: Color)

internal fun popoverRowInk(colors: RaviloColors, focus: Float, tv: Boolean = false): PopoverRowInk =
    // DEB-11547 (FR-4, FR-13 of one-focus-look-on-the-tv-white-face-no-ring.md) — on the TV the row's face is the theme's `focusRing` and every line is `faceInk`
    // at full strength, changing in one step at the midpoint of the fill's move, never a fade through the fill's own lightness.
    if (tv) {
        val on = focus >= 0.5f
        PopoverRowInk(
            fill = colors.focusRing.copy(alpha = focus),
            label = if (on) colors.faceInk else colors.text,
            quiet = if (on) colors.faceInk else colors.textSecondary,
            count = if (on) colors.faceInk else colors.textSecondary,
            mark = if (on) colors.faceInk else colors.accent,
            glyph = if (on) colors.faceInk else colors.text,
        )
    } else PopoverRowInk(
        fill = colors.text.copy(alpha = focus),
        label = lerp(colors.text, colors.background, focus),
        quiet = lerp(colors.textSecondary, colors.background, focus),
        count = lerp(colors.textSecondary, colors.background.copy(alpha = 0.7f), focus),
        mark = lerp(colors.accent, colors.background, focus),
        glyph = lerp(colors.text, colors.background, focus),   // DEB-4077 (FR-9): the kind glyph, inverted with the row like the check
    )

/** The fill change follows the focus ring's FR-1 timing (DEB-2204): 200 ms on [RaviloMotion.EASE], a jump under reduced motion. */
@Composable
internal fun rememberPopoverRowInk(focused: Boolean): PopoverRowInk {
    val focus by animateFloatAsState(
        if (focused) 1f else 0f,
        if (LocalReducedMotion.current) snap() else tween(RaviloMotion.FOCUS_RING_MS, easing = RaviloMotion.EASE),
        label = "popoverRowFocus",
    )
    return popoverRowInk(RaviloTheme.colors, focus, tv = LocalLayoutFamily.current == LayoutFamily.TV)
}

@Composable
internal fun FacetPopover(store: SeededBrowseStore, all: List<BrowseCard>, key: BrowseFacetKey, onClose: () -> Unit) {
    val colors = RaviloTheme.colors
    val firstRowFR = remember(key) { FocusRequester() }
    LaunchedEffect(key) { firstRowFR.requestFocusAwaiting() }
    val popoverWidth = if (key == BrowseFacetKey.MATURITY) 320.dp else facetPopoverWidth(store, remember(all, key) { store.valuesFor(all, key) }, key)
    Box(
        Modifier.underChip(store.chipX[key.name], popoverWidth)
            .dpadFocusable(onBack = onClose)
    ) {
        if (key == BrowseFacetKey.MATURITY) {
            Column(
                Modifier.width(320.dp).background(colors.surfaceVariant, RoundedCornerShape(12.dp)).padding(12.dp),
            ) {
                MaturityRangePicker(store, firstRowFR, onClose)
            }
        } else {
            val values = remember(all, store.genre, store.type, store.maturity, store.year, store.watched, store.audio, store.subtitles, store.channel, store.quality, store.people) {
                store.valuesFor(all, key)
            }
            Column(
                Modifier.width(facetPopoverWidth(store, values, key)).background(colors.surfaceVariant, RoundedCornerShape(12.dp)).padding(12.dp),
            ) {
                // R362 (FR-R362-6) — as tall as its options, up to the old fixed 280 dp.
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(values.size, key = { i -> values[i].value }) { i ->
                        val v = values[i]
                        val selected = v.value in store.selectionFor(key)
                        var focused by rememberFocusVisual()
                        val ink = rememberPopoverRowInk(focused)
                        Row(
                            Modifier.fillMaxWidth()
                                .background(ink.fill, RoundedCornerShape(8.dp))
                                .dpadFocusable(
                                    focusRequester = if (i == 0) firstRowFR else null,
                                    onFocused = { focused = true }, onBlurred = { focused = false },
                                    onSelect = { store.toggle(key, v.value) },
                                    onLeft = onClose, onRight = onClose, onBack = onClose,
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // R187 fix — no unselected-row bullet; a fixed-width slot keeps the checkmark
                            // from shifting the label when a row becomes (un)selected.
                            Box(Modifier.width(18.dp)) {
                                if (selected) CheckGlyph(ink.mark, 14.dp)
                            }
                            if (key == BrowseFacetKey.AUDIO || key == BrowseFacetKey.SUBTITLES) {
                                val flag = LANG_CC[v.value.lowercase()]
                                if (flag != null) {
                                    Image(
                                        painterResource(flag), contentDescription = null,
                                        modifier = Modifier.width(20.dp).height(14.dp).clip(RoundedCornerShape(2.dp)),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                            }
                            if (key == BrowseFacetKey.CHANNEL) {
                                // DEB-4077 (DEB-4032, FR-9) — its own 18 dp slot after the check slot, 8 dp before the name.
                                val jellyfin = isBoxSetValue(v.value)
                                val kind = str(if (jellyfin) "browse.facet.collection.kind.jellyfin" else "browse.facet.collection.kind.ravilo")
                                if (jellyfin) CollectionClapperGlyph(ink.glyph, 18.dp, description = kind)
                                else CollectionWallGlyph(ink.glyph, 18.dp, description = kind)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(facetValueLabel(key, v.value, store.channelNames, store.peopleNames, store.boxSetNames), color = ink.label, fontSize = 14.sp, fontFamily = Sora, modifier = Modifier.weight(1f))
                            Text(v.count.toString(), color = ink.count, fontSize = 13.sp, fontFamily = Sora)
                        }
                    }
                }
            }
        }
    }
}

private const val MATURITY_MAX = 18

@Composable
private fun MaturityRangePicker(store: SeededBrowseStore, firstRowFR: FocusRequester, onClose: () -> Unit) {
    val colors = RaviloTheme.colors
    var row by remember { mutableStateOf(0) } // 0 = From, 1 = Up to
    val upToRowFR = remember { FocusRequester() }

    fun stepFrom(delta: Int) {
        val cur = store.maturity.from
        val next = (cur ?: -1) + delta
        val newFrom = if (next < 0) null else next.coerceAtMost(MATURITY_MAX)
        val upTo = store.maturity.upTo
        if (newFrom != null && upTo != null && newFrom > upTo) return
        store.maturity = store.maturity.copy(from = newFrom)
    }
    fun stepUpTo(delta: Int) {
        val cur = store.maturity.upTo
        val next = (cur ?: MATURITY_MAX + 1) + delta
        val newUpTo = if (next > MATURITY_MAX) null else next.coerceAtLeast(0)
        val from = store.maturity.from
        if (newUpTo != null && from != null && newUpTo < from) return
        store.maturity = store.maturity.copy(upTo = newUpTo)
    }

    // Ladder viz — highlights the selected span.
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (age in 0..MATURITY_MAX) {
            val inSpan = (store.maturity.from == null || age >= store.maturity.from!!) &&
                (store.maturity.upTo == null || age <= store.maturity.upTo!!)
            Box(
                Modifier.weight(1f).height(6.dp)
                    .background(if (inSpan) colors.accent else colors.surface, RoundedCornerShape(3.dp)),
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    listOf(
        Triple(str("browse.maturity.from"), store.maturity.from?.toString() ?: str("browse.maturity.any"), 0),
        Triple(str("browse.maturity.upto"), store.maturity.upTo?.toString() ?: str("browse.maturity.any"), 1),
    ).forEach { (label, value, idx) ->
        var focused by rememberFocusVisual()
        val ink = rememberPopoverRowInk(focused)
        Row(
            Modifier.fillMaxWidth()
                .background(ink.fill, RoundedCornerShape(8.dp))
                .dpadFocusable(
                    focusRequester = if (idx == 0) firstRowFR else upToRowFR,
                    onFocused = { focused = true; row = idx }, onBlurred = { focused = false },
                    onLeft = { if (idx == 0) stepFrom(-1) else stepUpTo(-1) },
                    onRight = { if (idx == 0) stepFrom(1) else stepUpTo(1) },
                    // ▲▼ switches between From/Up-to (FR-RV-BROWSE1-6) — explicit bridge since the two
                    // rows are the only focusables in this popover, same idiom as the rest of the app's
                    // single/dual-target focus bridges (e.g. HomeScreen's heroFR/navBarFR).
                    onUp = if (idx == 1) ({ runCatching { firstRowFR.requestFocus() } }) else null,
                    onDown = if (idx == 0) ({ runCatching { upToRowFR.requestFocus() } }) else null,
                    onSelect = onClose, onBack = onClose,
                )
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = ink.quiet, fontSize = 14.sp, fontFamily = Sora, modifier = Modifier.weight(1f))
            TriangleGlyph(GlyphDirection.LEFT, ink.quiet, 12.dp)
            Text(value, color = ink.label, fontSize = 16.sp, fontFamily = Sora, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TriangleGlyph(GlyphDirection.RIGHT, ink.quiet, 12.dp)
        }
    }
    Text(str("browse.maturity.hint"), color = colors.textSecondary, fontSize = 12.sp, fontFamily = Sora, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun SortPopover(store: SeededBrowseStore, onClose: () -> Unit) {
    val colors = RaviloTheme.colors
    val firstFR = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFR.requestFocusAwaiting() }
    Box(Modifier.underChip(store.chipX["sort"], 260.dp).dpadFocusable(onBack = onClose)) {
        Column(Modifier.width(260.dp).background(colors.surfaceVariant, RoundedCornerShape(12.dp)).padding(12.dp)) {
            // R318 — the list's own order exists only on a source-ordered page.
            // R317 (FR-R317-4) — Size only once the server sends sizes (an older server sends none).
            SortField.entries.filter { (it != SortField.SOURCE || store.recommendations) && (it != SortField.SIZE || store.hasSizes) }.forEachIndexed { i, opt ->
                var focused by rememberFocusVisual()
                val ink = rememberPopoverRowInk(focused)
                val active = store.sortField == opt
                Row(
                    Modifier.fillMaxWidth()
                        .background(ink.fill, RoundedCornerShape(8.dp))
                        .dpadFocusable(
                            focusRequester = if (i == 0) firstFR else null,
                            onFocused = { focused = true }, onBlurred = { focused = false },
                            // Bug fix (bidirectional sort): picking an already-active field used to be a
                            // no-op — there was no way to flip newest-first ↔ oldest-first etc. without
                            // this popover exposing a direction at all. Re-selecting the active field now
                            // flips it; selecting a different field switches to its sensible default dir.
                            onSelect = {
                                if (active) store.sortDir = if (store.sortDir == SortDir.ASC) SortDir.DESC else SortDir.ASC
                                else { store.sortField = opt; store.sortDir = defaultDirFor(opt) }
                                onClose()
                            },
                            onLeft = onClose, onRight = onClose, onBack = onClose,
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // R187 fix — same no-dot-when-unselected treatment as FacetPopover's checklist.
                    Box(Modifier.width(18.dp)) {
                        if (active) CheckGlyph(ink.mark, 14.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(sortLabel(opt, store.sourceLabel), color = ink.label, fontSize = 14.sp, fontFamily = Sora)
                        Text(
                            sortDirLabel(opt, if (active) store.sortDir else defaultDirFor(opt)),
                            color = ink.count, fontSize = 12.sp, fontFamily = Sora,
                        )
                    }
                    if (active) {
                        TriangleGlyph(if (store.sortDir == SortDir.DESC) GlyphDirection.DOWN else GlyphDirection.UP, ink.mark, 12.dp)
                    }
                }
            }
        }
    }
}

/** Up from the grid's first row lands on the facet bar via native spatial search (both are left-anchored
 *  at the same horizontal offset, unlike e.g. the full-width hero → left-anchored row case elsewhere in
 *  this app, which needed an explicit bridge) — matches the pre-existing `BrowseScreen.kt`'s own
 *  `BrowseGrid`, which relies on the same native traversal with no bridge. If that proves unreliable in
 *  practice (the same failure class as this app's documented hero/OnNow off-by-one bugs), add an
 *  explicit `onUp` bridge on the first tile then — `Tile` doesn't expose one today. */
@Composable
private fun BrowseCardGrid(
    items: List<MediaCard>,
    gridState: LazyGridState,
    gridFocus: GridFocus,
    firstCellFR: FocusRequester,
    restoreItemKey: String?,
    onItemSelect: (MediaCard) -> Unit,
    /** R361 (FR-R361-4) — where [restoreItemKey] sat when opened; the tile now there if it is gone. */
    restoreItemIndex: Int = 0,
    /** R361 — the restore resolved (found or not): the caller clears its key. */
    onRestoreResolved: () -> Unit = {},
    /** R361 — a return or a refresh left nothing to focus in the grid. */
    onEmpty: () -> Unit = {},
    /** DEB-5837 (FR-5) — what an empty grid offers: Reset filters when filters are set, nothing otherwise. */
    emptyAction: EmptyAction? = null,
    // R257 (FR-R257-1) — hand focus to the first cell once, when the first non-empty result composes.
    focusFirstOnLoad: Boolean = false,
    // R190 §C — a person-scoped Seerr row, appended after every grid item as one full-width span (not
    // a nested scrollable — TV D-pad traversal handles a second scrollable inside a grid poorly, and
    // this keeps it in the same natural Down-navigation flow as the grid itself).
    seerrOverflow: List<dev.jellystructure.shared.tv.DiscoverEntry> = emptyList(),
    seerrRowLabel: String = "",
    onRequestSelect: ((dev.jellystructure.shared.tv.DiscoverEntry) -> Unit)? = null,
    // R350 (FR-R350-9) — Up from a tile in the first row: the facet bar. Null leaves Up to the native search.
    onFirstRowUp: (() -> Unit)? = null,
) {
    val prefetchUrls = remember(items) { items.map { it.posterUrl.orEmpty() } }
    PrefetchLazyGridEffect(gridState = gridState, urls = prefetchUrls)
    // R139 / R361 (FR-R361-4) — the opened tile if it is still in the list, else the tile now at its index
    // (scrolled in first, then focused with the bounded retry); the key is spent either way.
    val keys = remember(items) { items.map { it.id } }
    val gridScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    // R361 (FR-R361-7) — spent when focus lands, and started again if the refetch changes the list meanwhile.
    RestoreOnReturn(
        gridFocus, keys, restoreItemKey, restoreItemIndex,
        onResolved = onRestoreResolved, onEmpty = onEmpty, emptyIsHandled = seerrOverflow.isNotEmpty(),
    )
    // R361 (FR-R361-3 for grids) — a refresh that drops the focused tile: the tile now at its position.
    FollowGridRefresh(gridFocus, keys, onEmpty = onEmpty)
    // DEB-4291 — per grid state (a swap of the store, Movies to Series, brings a new one), so the second store's first
    // load is a first load too.
    var firstFocusDone by remember(gridFocus) { mutableStateOf(false) }
    LaunchedEffect(items.isNotEmpty(), gridFocus) {
        if (focusFirstOnLoad && !firstFocusDone && items.isNotEmpty()) {
            firstFocusDone = true
            // The cell's requester attaches on the grid's first layout pass, one frame after this effect. Counted in
            // frames, not milliseconds: a 60-120 ms first composition on a TV spent the old 10 x 16 ms retry before
            // the cell had attached, so a grid that was already cached left focus on the tab.
            firstCellFR.requestFocusAwaiting()
        }
    }
    val cols = if (LocalPortrait.current) LocalPortraitGridColumns.current else LocalGridColumns.current
    if (items.isEmpty() && seerrOverflow.isEmpty()) {
        EmptyState(str(if (emptyAction != null) "browse.empty" else "browse.empty_none"), action = emptyAction)
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        state = gridState,
        modifier = Modifier.focusRestorer()
            .onFocusChanged { gridFocus.gridFocused = it.hasFocus }
            // R350 (FR-R350-9) — Up from the first row went by the native search, which from the right-hand tiles
            // passed the facet bar (it ends partway across) and landed on the app bar's search or avatar above them.
            // R362 (FR-R362-5) — Down and Up keep the column (index ± cols), not the native 2-D search.
            .gridColumnKeys(gridFocus, { keys }, cols, gridScope, focusManager, onFirstRowUp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = raviloHPad, vertical = raviloTrackPadV),
        horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
        verticalArrangement = Arrangement.spacedBy(raviloRowGap),
    ) {
        items(items.size, key = { i -> items[i].id }) { i ->
            val card = items[i]
            // R361 — the wrapper carries the restore/refresh target's requester and tracks focus; it adds no size.
            Box(gridFocus.itemModifier(card.id, i)) {
                Tile(
                    title = card.title,
                    posterUrl = card.posterUrl,
                    progressPct = card.progressPct ?: 0f,
                    watched = card.watched,
                    upcomingLabel = card.upcomingEpisode,
                    upcomingAirUtc = card.upcomingAirUtc,
                    qualityBadge = card.qualityBadge,   // R325
                    downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(card.id),   // DEB-4071 (FR-8)
                    // R55 / R257 — the first cell's own requester, always on it (R362 review item 2: it used to
                    // step aside for a restore target and leave Down from the facet bar with nothing to reach).
                    focusRequester = if (i == 0) firstCellFR else null,
                    onSelect = { onItemSelect(card) },
                    scrollLongTitle = isTvPlatform,   // DEB-2204 FR-6
                    growOriginX = gutterOriginX(i % cols, cols),   // DEB-11329 (FR-1) — the first and last column grow away from the gutter
                )
            }
        }
        if (seerrOverflow.isNotEmpty() && onRequestSelect != null) {
            item(key = "seerr-overflow", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = raviloRowGap)) {
                    Text(
                        seerrRowLabel, color = RaviloTheme.colors.text, fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold, fontFamily = Sora,
                    )
                    Spacer(Modifier.height(raviloRowHeadPadB))
                    ArrowRow(
                        modifier = Modifier.focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                    ) {
                        items(seerrOverflow.size, key = { i -> "overflow:${seerrOverflow[i].entry.tmdbId}" }) { i ->
                            val e = seerrOverflow[i]
                            RequestTile(e) { onRequestSelect(e) }
                        }
                    }
                }
            }
        }
    }
}

/** R350 (FR-R350-9) — the browse page's facet bar, by tag for the focus tests. */
internal const val SEEDED_FACET_BAR_TAG = "browse-facet-bar"

/** DEB-7511 — the Sort control, pinned at the page's right padding. */
internal const val SEEDED_SORT_CHIP_TAG = "browse-sort-chip"

/**
 * R362 (FR-R362-6) — a popover's horizontal place: its left edge under the chip that opened it ([chipX], root px),
 * clamped inside the screen's side padding (`popoverOffsetX`). No recorded chip (never laid out) keeps the old
 * left-edge place.
 */
@Composable
private fun Modifier.underChip(chipX: Float?, width: androidx.compose.ui.unit.Dp): Modifier {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screenW = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toFloat()
    val hPadPx = with(density) { raviloHPad.toPx() }
    if (chipX == null || screenW <= 0f) return this.padding(horizontal = raviloHPad)
    val x = popoverOffsetX(chipX, with(density) { width.toPx() }, screenW, hPadPx)
    return this.offset { androidx.compose.ui.unit.IntOffset(x.toInt(), 0) }
}
