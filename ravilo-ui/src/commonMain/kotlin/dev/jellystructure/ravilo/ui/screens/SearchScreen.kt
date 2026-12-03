package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.rememberFadeInOnLoad
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.tryRequestFocus
import dev.jellystructure.ravilo.ui.focus.fallbackIndex
import dev.jellystructure.ravilo.ui.theme.raviloItemSpacing
import dev.jellystructure.ravilo.ui.theme.raviloRowGap
import dev.jellystructure.ravilo.ui.theme.raviloTrackPadV
import dev.jellystructure.ravilo.ui.focus.requestFocusRetrying
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import dev.jellystructure.ravilo.ui.LocalGridColumns
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.LocalPortraitGridColumns
import dev.jellystructure.ravilo.ui.components.CastCircle
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.focus.backToTopOnBack
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.seams.reportTextFieldFocus
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.RecentSearch
import dev.jellystructure.shared.tv.RecentSearches
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** R350 — test tags. */
internal object SearchTags {
    const val FIELD = "search-field"
    const val CLEAR = "search-clear"   // R365 (FR-R365-1)
    const val PEOPLE = "search-people"   // DEB-5842 (FR-4) — the People group's heading
    const val RECENT = "search-recent"   // DEB-5842 (FR-7) — the Recent searches heading
    const val RECENT_CLEAR = "search-recent-clear"   // DEB-5842 (FR-7) — its Clear
}

sealed class SearchState {
    data object Loading : SearchState()
    data class Loaded(val results: SearchResults, val query: String) : SearchState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : SearchState()
}

/** R295 (FR-R295-1) — which result was opened on which visit of Search; read once, on the way back.
 *  DEB-5842 (FR-4) — a face in the People group is remembered the same way, and only its own group reads it back. */
internal class SearchReturnTarget {
    private class Target(val visit: Long, val id: String, val index: Int, val person: Boolean)
    private var target: Target? = null
    /** R361 — [index] is where the result sat in the list when it was opened. */
    fun remember(visit: Long, itemId: String, index: Int = 0) { target = Target(visit, itemId, index, person = false) }
    /** DEB-5842 (FR-4) — a face in the People group was opened; [index] is where it sat in the row. */
    fun rememberPerson(visit: Long, personId: String, index: Int = 0) { target = Target(visit, personId, index, person = true) }
    /** The id to land on when [visit] is the visit it was opened from, else null. Forgets either way. */
    fun take(visit: Long): String? = target?.takeIf { it.visit == visit }?.id.also { target = null }
    /** R361 (FR-R361-6) — the index to land on: the opened result if it is still in [ids], else the result now at
     *  its index (`fallbackIndex`), else null (no results, or another visit). Forgets either way, except that a
     *  remembered face is left for [takePersonIndex] on the same visit. */
    fun takeIndex(visit: Long, ids: List<String>): Int? = takeIn(visit, ids, person = false)
    /** DEB-5842 (FR-4) — the same for the People group: the face if it is still in [ids], else the face now at its index. */
    fun takePersonIndex(visit: Long, ids: List<String>): Int? = takeIn(visit, ids, person = true)

    private fun takeIn(visit: Long, ids: List<String>, person: Boolean): Int? {
        val t = target ?: return null
        // The other group's target stays for the other group's read of this same visit; a stale visit is dropped by either.
        if (t.visit == visit && t.person != person) return null
        target = null
        if (t.visit != visit) return null
        val found = ids.indexOf(t.id)
        return if (found >= 0) found else fallbackIndex(t.index, ids.size)
    }
}

/**
 * DEB-5842 (FR-4) — *No results for "…"* shows only when the titles, the genres and the people are all empty: a search
 * that found a person and no title is not a search that found nothing. Counts are of what the page draws.
 */
internal fun searchEmptyLineShown(loaded: Boolean, queryEmpty: Boolean, titles: Int, genres: Int, people: Int): Boolean =
    loaded && !queryEmpty && titles == 0 && genres == 0 && people == 0

/** DEB-5842 (FR-5, FR-7) — where D-pad focus is on the Search page, in page order: the field, the recent searches (empty field only), the genres (R325), the people, the titles. */
internal enum class SearchZone { FIELD, RECENT, GENRES, PEOPLE, TITLES }

private fun searchZones(recent: Boolean, genres: Boolean, people: Boolean, titles: Boolean): List<SearchZone> =
    listOfNotNull(SearchZone.FIELD, SearchZone.RECENT.takeIf { recent }, SearchZone.GENRES.takeIf { genres },
        SearchZone.PEOPLE.takeIf { people }, SearchZone.TITLES.takeIf { titles })

/** DEB-5842 (FR-5) — Down: the next group the page draws below [from]; null at the last (nothing moves). */
internal fun searchZoneBelow(from: SearchZone, recent: Boolean, genres: Boolean, people: Boolean, titles: Boolean): SearchZone? =
    searchZones(recent, genres, people, titles).let { z -> z.getOrNull(z.indexOf(from) + 1) }

/** DEB-5842 (FR-5) — Up: the group the page draws above [from]; null at the field (nothing moves). */
internal fun searchZoneAbove(from: SearchZone, recent: Boolean, genres: Boolean, people: Boolean, titles: Boolean): SearchZone? =
    searchZones(recent, genres, people, titles).let { z -> z.getOrNull(z.indexOf(from) - 1) }

/**
 * DEB-5842 (FR-6) — the query to remember when a result is opened or the keyboard's Search is pressed: the one the results on
 * the page belong to (never a partial query the debounce skipped past), and only when it found something. Null otherwise.
 */
internal fun recordableQuery(state: SearchState): String? =
    (state as? SearchState.Loaded)
        ?.takeIf { it.query.isNotBlank() && (it.results.items.isNotEmpty() || it.results.genres.isNotEmpty() || it.results.people.isNotEmpty()) }
        ?.query?.trim()

/** DEB-5842 (FR-4) — the key of the role line for a hit's `known_for`; null for a value this app does not know (no line). */
internal fun searchPersonRoleKey(knownFor: String?): String? = when (knownFor) {
    "acting" -> "search.person_actor"
    "directing" -> "search.person_director"
    else -> null
}

/** DEB-5842 (FR-10) — the three calls behind the recent searches; a seam so the store can be tested without a server. */
internal interface RecentSearchesApi {
    suspend fun list(): RecentSearches
    suspend fun record(query: String): RecentSearches
    suspend fun clear(): RecentSearches
}

/** DEB-7178 — the result grids key their cells by id and Compose throws on a repeat, so a title (or face) the answer
 *  carries twice is kept once, at its first place. The count, the grid and the Back-to-tile index then all read the same list. */
internal fun SearchResults.withUniqueIds(): SearchResults {
    val items = items.distinctBy { it.id }
    val people = people.distinctBy { it.id }
    return if (items.size == this.items.size && people.size == this.people.size) this
    else copy(items = items, total = if (total == this.items.size) items.size else total, people = people)
}

class SearchStore internal constructor(
    private val search: suspend (String) -> SearchResults,
    private val recentApi: RecentSearchesApi?,
) {
    /** A store with no recent searches behind it: what a test of the results alone builds. */
    internal constructor(search: suspend (String) -> SearchResults) : this(search, null)
    constructor(apiClient: TvApiClient) : this({ q -> apiClient.search(q) }, object : RecentSearchesApi {
        override suspend fun list() = apiClient.recentSearches()
        override suspend fun record(query: String) = apiClient.recordRecentSearch(query)
        override suspend fun clear() = apiClient.clearRecentSearches()
    })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<SearchState>(SearchState.Loaded(
        SearchResults("", emptyList()), ""
    ))
    val state: StateFlow<SearchState> = _state.asStateFlow()

    // DEB-5842 (FR-6, FR-7) — the viewer's recent searches as the server last said, held in memory for one profile and
    // never written to disk. A failed or undecodable answer is an empty list, and nothing is logged about it.
    private val _recents = MutableStateFlow<List<RecentSearch>>(emptyList())
    val recents: StateFlow<List<RecentSearch>> = _recents.asStateFlow()
    private var recentsProfile: String? = null

    /**
     * DEB-5842 (FR-7) — the Search page opened: fetch the list for [profile] (the signed-in user's id). The page draws without it
     * and adds the group when the answer arrives. A list held for another profile is dropped first, so it is never shown to this one.
     */
    fun openRecents(profile: String?) {
        val api = recentApi ?: return
        if (profile != recentsProfile) { _recents.value = emptyList(); recentsProfile = profile }
        scope.launch {
            // An answer that does not decode (an old server's `200 text/html`) or a failure reads as an empty list.
            val items = runCatching { api.list().items }.getOrDefault(emptyList())
            if (profile == recentsProfile) _recents.value = items
        }
    }

    /** DEB-5842 (FR-6) — [query] was acted on: a result opened from it, or the keyboard's Search with results. Fire and forget;
     *  a failure is dropped silently. The server's answer is the updated list. */
    fun record(query: String) {
        val api = recentApi ?: return
        val q = query.trim()
        if (q.isEmpty()) return
        val profile = recentsProfile
        scope.launch { runCatching { api.record(q) }.onSuccess { if (profile == recentsProfile) _recents.value = it.items } }
    }

    /** DEB-5842 (FR-7) — *Clear*: the group goes when the server answers; if the call fails it stays and nothing else changes. */
    fun clearRecents() {
        val api = recentApi ?: return
        val profile = recentsProfile
        scope.launch { runCatching { api.clear() }.onSuccess { if (profile == recentsProfile) _recents.value = emptyList() } }
    }

    private var debounceJob: kotlinx.coroutines.Job? = null

    // R295 (FR-R295-1) — the result the viewer opened, and on which visit of the page. The store
    // outlives the composable (R259); the composable's own focus and scroll do not, so without this
    // Back from a detail page landed on the text field with the keyboard up (and, on a phone, on a
    // grid scrolled back to the top) instead of on the tile that was pressed.
    internal val returnTarget = SearchReturnTarget()

    private var lastQuery = ""

    /** DEB-5835 (FR-4) — Retry on a failed search asks the same query again. */
    fun retry() = onQuery(lastQuery)

    fun onQuery(query: String) {
        lastQuery = query
        debounceJob?.cancel()
        if (query.isBlank()) {
            scope.launch { loadSuggestions() }
            return
        }
        debounceJob = scope.launch {
            delay(250)
            runQuery(query)
        }
    }

    /** DEB-5842 (FR-7) — search [query] at once, with no 250 ms wait: a recent search was chosen, not typed. */
    fun runNow(query: String) {
        lastQuery = query
        debounceJob?.cancel()
        if (query.isBlank()) { scope.launch { loadSuggestions() }; return }
        debounceJob = scope.launch { runQuery(query) }
    }

    private suspend fun runQuery(query: String) {
        _state.value = SearchState.Loading
        _state.value = runCatching {
            SearchState.Loaded(search(query).withUniqueIds(), query)
        }.getOrElse { SearchState.Error(it.message ?: "", loadErrorKindOf(it)) }
    }

    private suspend fun loadSuggestions() {
        _state.value = runCatching {
            SearchState.Loaded(search("").withUniqueIds(), "")
        }.getOrElse { SearchState.Error(it.message ?: "", loadErrorKindOf(it)) }
    }

    init {
        scope.launch { loadSuggestions() }
        // R147: patch result tiles in place when a watched-state change is broadcast (instant, no re-fetch).
        scope.launch {
            WatchedBus.patches.collect { patch ->
                val s = _state.value as? SearchState.Loaded ?: return@collect
                _state.value = SearchState.Loaded(
                    s.results.copy(items = s.results.items.map { it.applyWatchedPatch(patch) }), s.query,
                )
            }
        }
    }
}

@Composable
fun SearchScreen(
    store: SearchStore,
    visit: Long = 0L,
    onBack: () -> Unit,
    onItemSelect: (MediaCard) -> Unit,
    // R277 (FR-R277-2) — set by a tap on the bottom bar's Search item while Search is already showing,
    // and consumed immediately, so the next tap sets a fresh one. A flag left true would raise the
    // keyboard once and then be indistinguishable from false for the rest of the page's life.
    focusInputOnEntry: Boolean = false,
    onFocusInputConsumed: () -> Unit = {},
    /** R325 (FR-R325-5) — a genre chip opens Browse seeded to it; null hides the group (no navigation available). */
    onOpenGenre: ((dev.jellystructure.shared.tv.SearchGenreHit) -> Unit)? = null,
    /** DEB-5842 (FR-4) — a face in the People group opens that person's page; the role line is what the face showed
     *  (null when the app does not know the hit's `known_for`). Null hides the group (no navigation available). */
    onOpenPerson: ((dev.jellystructure.shared.tv.SearchPersonHit, String?) -> Unit)? = null,
    /** R337 — the desktop sidebar's search text: the page has no field of its own then. Null everywhere else. */
    externalQuery: String? = null,
    /** DEB-5842 (FR-7) — the signed-in user's id: the recent searches fetched for one profile are never shown to another. */
    profileKey: String? = null,
    /** DEB-5842 (FR-7) — set where the field is not this page's own (the desktop sidebar's): a recent search fills it. Null otherwise. */
    onQueryChange: ((String) -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    val sora = Sora
    val spaceGrotesk = SpaceGrotesk
    val state by store.state.collectAsState()
    // DEB-2349 (FR-5) — made here, not at the grid: the grid leaves composition while a query loads, and its fade must not reset
    // with it. The results fade in once over the "loading" line; the page Back returns to, already loaded, does not.
    val resultsFade = rememberFadeInOnLoad(loading = state is SearchState.Loading)

    // R259 — the store outlives this composable (it survives a push to a detail page), the text field
    // did not: Back from a result showed the previous results under an EMPTY field, relabelled
    // "Suggestions" (stue TV, 2026-09-17). The field starts from the query the results belong to.
    var query by remember { mutableStateOf(externalQuery ?: (store.state.value as? SearchState.Loaded)?.query.orEmpty()) }
    val desk = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    LaunchedEffect(externalQuery) { if (externalQuery != null && (externalQuery != query || (store.state.value as? SearchState.Loaded)?.query != externalQuery)) { query = externalQuery; store.onQuery(externalQuery) } }

    // DEB-5837 FR-2 — a search that shows results keeps them while the next query loads.
    val shown = remember { dev.jellystructure.ravilo.ui.components.LastShown<dev.jellystructure.shared.tv.MediaCard>() }
    val items = when (val s = state) {
        is SearchState.Loaded -> shown.resolve(false, s.results.items, s.query)
        is SearchState.Loading -> shown.resolve(true, null, null)
        else -> shown.resolve(false, null, null)
    }
    // R174 — server-configured items per row; portrait viewports use the smaller portrait count.
    val cols = if (LocalPortrait.current) LocalPortraitGridColumns.current else LocalGridColumns.current

    // R295 (FR-R295-1) — Back from a result: the index of the tile that was opened, if it is still in
    // the list. Resolved once, when the page is composed again.
    val returnIndex = remember { store.returnTarget.takeIndex(visit, items.map { it.id }) }
    // DEB-5842 (FR-4) — the same for a face in the People group: the page is composed from the store's last answer, so the
    // row is there on the first frame and the face can take focus.
    val peopleHits = (state as? SearchState.Loaded)?.results?.people.orEmpty()
    val returnPersonIndex = remember { store.returnTarget.takePersonIndex(visit, peopleHits.map { it.id }) }
    val returnPersonFR = remember { FocusRequester() }
    // DEB-5842 (FR-5) — where D-pad focus is, in page order. Back from a person's page starts on the face it left.
    var zone by remember { mutableStateOf(when { returnIndex != null -> SearchZone.TITLES; returnPersonIndex != null -> SearchZone.PEOPLE; else -> SearchZone.FIELD }) }
    val genresFR = remember { FocusRequester() }
    val peopleFR = remember { FocusRequester() }
    // What the page draws, which the D-pad order follows (FR-5): the genre chips and the people row appear only with a query.
    val genreHits = (state as? SearchState.Loaded)?.results?.genres.orEmpty()
    val genresDrawn = genreHits.isNotEmpty() && onOpenGenre != null && query.isNotEmpty()
    val peopleDrawn = peopleHits.isNotEmpty() && onOpenPerson != null && query.isNotEmpty()
    // DEB-5842 (FR-7) — the recent searches, fetched each time the page opens; the page draws without them and adds the group when
    // the answer arrives. Only with the field empty.
    val recents by store.recents.collectAsState()
    val recentFR = remember { FocusRequester() }
    val recentDrawn = query.isEmpty() && recents.isNotEmpty()
    LaunchedEffect(profileKey) { store.openRecents(profileKey) }

    val gridFR = remember { FocusRequester() }
    val textFieldFR = remember { FocusRequester() }
    // DEB-6782 (DEB-5835 FR-4) — the failure block's first button (Retry, or Sign in on a REAUTH); a failure never takes focus, Down from the field reaches it.
    val failureFR = remember { FocusRequester() }
    val clearFR = remember { FocusRequester() }   // R365 (FR-R365-1) — Clear, reachable on a TV
    val returnFR = remember { FocusRequester() }
    var focusedGridIdx by remember { mutableIntStateOf(returnIndex ?: 0) }
    // Opened scrolled to the returning tile's row, so it is on screen (and composed) from the first frame.
    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = returnIndex?.let { it - it % cols.coerceAtLeast(1) } ?: 0)
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    // R277 (FR-R277-1) — on a TV this screen IS the keyboard: the viewer arrives with a D-pad and no
    // other way in, so the field takes focus on entry and the IME comes with it. On a phone the same
    // two effects are the bug — the keyboard is half the screen and it arrives before anyone has said
    // they want to type, covering the suggestions the page exists to show. A phone viewer who wants to
    // type taps the field.
    val handset = LocalHandset.current
    // R350 (FR-R350-4) — on a TV, focusing the field does not raise the keyboard: OK on the field does. A viewer
    // arriving with a D-pad lands on the field with the suggestions in view, and Back is never spent closing a
    // keyboard they did not ask for. The phone keeps R277 (the keyboard comes with a tap on the field or the bar).
    val keyboardOnOk = isTvPlatform
    // R350 re-test (FR-R350-13) — what makes "no keyboard on focus" true on the TV: the field is read-only until OK.
    // `showKeyboardOnFocus = false` alone was ignored by this (legacy) text field, so arrival raised the keyboard.
    val edit = rememberOkToEdit()
    val focusInput: (showKeyboard: Boolean) -> Unit = focus@{ showKeyboard ->
        if (externalQuery != null) return@focus   // the field is the sidebar's
        textFieldFR.requestFocus()
        // Called even when the field already holds focus: Back dismisses the IME without moving focus,
        // so requestFocus() is a no-op there and show() is the half that does the work (FR-R277-2).
        if (showKeyboard) keyboardController?.show()
    }

    // Focus the field on screen entry (a TV: no keyboard until OK, R350) — unless this is Back from a result, which
    // lands on that result (R295 FR-R295-1). A phone takes no focus either way; it only keeps its place in the grid.
    LaunchedEffect(Unit) {
        if (!handset && returnIndex == null && returnPersonIndex == null) awaitFieldReady()   // R350 re-test — see OkToEdit
        when {
            handset -> Unit
            returnIndex != null -> requestFocusRetrying(scope, returnFR)
            returnPersonIndex != null -> requestFocusRetrying(scope, returnPersonFR)
            else -> focusInput(!keyboardOnOk)
        }
    }

    // DEB-5842 (FR-5) — enter a group by key: the FIELD is reached through [zone] (its effect below puts focus there and,
    // on a TV, leaves the keyboard down); a group is entered through its own requester, with the keyboard hidden.
    fun enter(target: SearchZone) {
        if (target == SearchZone.FIELD) {
            // The zone's effect puts focus on the field when it changes; when it did not (a stale zone), do it here.
            if (zone == SearchZone.FIELD) focusInput(!keyboardOnOk) else zone = SearchZone.FIELD
            return
        }
        zone = target
        keyboardController?.hide()
        val fr = when (target) { SearchZone.RECENT -> recentFR; SearchZone.GENRES -> genresFR; SearchZone.PEOPLE -> peopleFR; else -> gridFR }
        scope.launch { runCatching { fr.requestFocus() } }
    }
    // DEB-5842 (FR-6) — remember the query the visible results belong to; fire and forget, a failure is dropped.
    fun recordSearch() { recordableQuery(store.state.value)?.let(store::record) }
    fun moveDown(from: SearchZone): Boolean =
        searchZoneBelow(from, recentDrawn, genresDrawn, peopleDrawn, items.isNotEmpty())?.let { enter(it); true } ?: false
    fun moveUp(from: SearchZone): Boolean =
        searchZoneAbove(from, recentDrawn, genresDrawn, peopleDrawn, items.isNotEmpty())?.let { enter(it); true } ?: false

    // Return focus to the text field when leaving the results grid (Up/Left from its edge) — R350: on a TV the
    // keyboard waits for OK.
    LaunchedEffect(zone) {
        if (zone == SearchZone.FIELD && !handset) { awaitFieldReady(); focusInput(!keyboardOnOk) }
    }

    // FR-R277-2 — the bottom bar's own Search item, tapped while already here.
    // R267 (FR-R267-9) — and the results scroll back to their top; the query is kept. The scroll runs in
    // the screen's own scope: consuming the flag restarts this effect, which would cancel it mid-scroll
    // (seen on the Pixel 9 — the keyboard came up and the grid stayed where it was).
    LaunchedEffect(focusInputOnEntry) {
        if (focusInputOnEntry) {
            scope.launch { runCatching { gridState.animateScrollToItem(0) } }
            focusInput(true)
            onFocusInputConsumed()
        }
    }

    Box(Modifier.fillMaxSize().background(colors.background)) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            // The gap is for the app bar this screen is drawn under. R277 (FR-R277-4) cut it to 16 dp on
            // a handset while Search had no top row; R267's open item closed 2026-09-25 by giving it
            // the same brand · cast row as every other page (FR-R267-2, and the mockup's persistent
            // row), so the gap is the ordinary one again on every platform.
            .padding(top = if (desk) 58.dp else RaviloDimens.appBarHeight + 24.dp)
            // R350 (FR-R350-4) — on a TV, Back from the results (or the suggestions) leaves Search, one press: it
            // used to move focus to the field and raise the keyboard, then close the keyboard, then leave. Back
            // while the keyboard is up still closes it (the system's own handling, before the app sees the key).
            // The phone keeps Back-to-top: a scrolled grid scrolls back first.
            .backToTopOnBack(
                atTop = { zone != SearchZone.TITLES || isTvPlatform },
                onBackToTop = {
                    zone = SearchZone.FIELD
                    scope.launch { runCatching { gridState.animateScrollToItem(0) } }
                },
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = raviloHPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                str("nav.search"),
                color = colors.text,
                fontSize = if (desk) 30.sp else 28.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = spaceGrotesk,
                letterSpacing = (-0.5).sp,
            )
            Spacer(Modifier.weight(1f))
            if (query.isNotEmpty() && externalQuery == null) {
                // R277 (FR-R277-3) — this was a plain Text: an accent-coloured affordance that had
                // never been clickable. It clears and nothing else; raising the keyboard is the
                // field's job and the bar's, and clearing mid-typing keeps the IME up on its own
                // because focus never moves.
                //
                // Handset only, and NOT because a TV has no pointer: Modifier.clickable is focusable,
                // so applying it unconditionally would insert a new node into the TV's D-pad graph on
                // this screen — reachable by Up from the field, ahead of whatever the viewer expects.
                // The TV's search flow is this phase's own non-goal; a focusable header control there
                // is a change someone should make deliberately, with a TV in front of them.
                // R365 (FR-R365-1) — on a TV, Clear is now a focusable control, reached by Right from the field (not
                // by Up, so it is never ahead of what the viewer expects): OK moves focus to the field FIRST (Clear
                // leaves the composition once the query is empty) and then clears; Left or Down go back to the field.
                var clearFocused by rememberFocusVisual()
                val backToField: () -> Unit = { focusInput(false) }
                Text(
                    str("search.clear"),
                    color = colors.accent,
                    fontSize = 16.sp,
                    fontFamily = sora,
                    textDecoration = if (clearFocused) androidx.compose.ui.text.style.TextDecoration.Underline else null,
                    modifier = if (!handset) Modifier
                        .testTag(SearchTags.CLEAR)
                        .focusRing(clearFocused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp)
                        .dpadFocusable(
                            focusRequester = clearFR,
                            onFocused = { clearFocused = true }, onBlurred = { clearFocused = false },
                            onSelect = { focusInput(false); query = ""; store.onQuery("") },
                            onLeft = backToField, onDown = backToField, onUp = {}, onRight = {},
                        )
                        .padding(vertical = 4.dp, horizontal = 8.dp)
                    else Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { query = ""; store.onQuery("") }
                        // Past the 46 dp touch floor without moving the label off the title's baseline.
                        .padding(vertical = 12.dp, horizontal = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        // Native IME text field. On a phone the OS keyboard comes with a tap; on a TV with OK (R350), and the field
        // shows its focus with a ring meanwhile.
        if (externalQuery == null) Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = raviloHPad)
                .height(60.dp)
                .background(colors.surfaceVariant, RoundedCornerShape(14.dp))
                .focusRing(edit.focused, RoundedCornerShape(14.dp), colors.focusRing, 3.dp)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = query,
                onValueChange = { query = it; store.onQuery(it) },
                readOnly = edit.readOnly,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(textFieldFR)
                    .reportTextFieldFocus()
                    .testTag(SearchTags.FIELD)
                    // R350 (FR-R350-4/13) — on a TV, OK on the field is what makes it editable and raises the keyboard.
                    .okToEdit(edit, keyboardController)
                    // D-pad Down moves focus into the results grid and hides the IME
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        // R365 (FR-R365-1) — Right from the field (not editing: while the keyboard is up, Right is
                        // the caret's) reaches Clear on a TV.
                        if (ev.key == Key.DirectionRight && !handset && edit.readOnly && query.isNotEmpty()) {
                            clearFR.tryRequestFocus()
                            return@onPreviewKeyEvent true
                        }
                        // DEB-5842 (FR-5) — Down goes to the first group the page draws: the genres, the people, the titles.
                        if (ev.key != Key.DirectionDown) return@onPreviewKeyEvent false
                        if (moveDown(SearchZone.FIELD)) return@onPreviewKeyEvent true
                        // DEB-6782 (DEB-5835 FR-4) — with a failure drawn and no group below, Down from the field reaches Retry.
                        if (state is SearchState.Error) {
                            keyboardController?.hide()
                            failureFR.tryRequestFocus()
                            true
                        } else false
                    },
                textStyle = TextStyle(color = colors.text, fontSize = 16.sp, fontFamily = sora),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (items.isNotEmpty()) {
                        recordSearch()   // DEB-5842 (FR-6) — the keyboard's Search with results
                        enter(SearchZone.TITLES)
                    }
                }),
                cursorBrush = SolidColor(colors.accent),
                decorationBox = { innerTextField ->
                    if (query.isEmpty()) {
                        Text(str(if (onOpenPerson != null) "search.placeholder_people" else "search.placeholder"), color = colors.textSecondary, fontSize = 16.sp, fontFamily = sora)
                    }
                    innerTextField()
                },
            )
        }
        Spacer(Modifier.height(if (externalQuery != null) 4.dp else 24.dp))

        // R325 (FR-R325-5) — the viewer's genres the query names, as their own group above the titles.
        if (genresDrawn && onOpenGenre != null) {
            Text(str("search.genres"), color = colors.textSecondary, fontSize = if (desk) 13.sp else 16.sp, fontFamily = sora, modifier = Modifier.padding(horizontal = raviloHPad))
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth()
                    .focusRequester(genresFR).focusRestorer()
                    .onFocusChanged { if (it.hasFocus) zone = SearchZone.GENRES }
                    .searchRowKeys(onUp = { moveUp(SearchZone.GENRES) }, onDown = { moveDown(SearchZone.GENRES) })
                    .horizontalScroll(rememberScrollState()).padding(horizontal = raviloHPad),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                genreHits.forEach { g -> SearchGenreChip(g.label, g.count) { recordSearch(); onOpenGenre(g) } }
            }
            Spacer(Modifier.height(16.dp))
        }
        // DEB-5842 (FR-4) — the actors and directors the query names, under the genres and above the titles. A face is a
        // CastCircle (the detail page's), opening R190's person page; a row on a phone scrolls, and Back lands on the face.
        val showPeople = peopleDrawn
        if (showPeople) {
            Text(str("search.people"), color = colors.textSecondary, fontSize = if (desk) 13.sp else 16.sp, fontFamily = sora, modifier = Modifier.padding(horizontal = raviloHPad).testTag(SearchTags.PEOPLE))
            Spacer(Modifier.height(8.dp))
            LazyRow(
                state = rememberLazyListState(initialFirstVisibleItemIndex = returnPersonIndex ?: 0),
                modifier = Modifier
                    .focusRequester(peopleFR).focusRestorer()
                    .onFocusChanged { if (it.hasFocus) zone = SearchZone.PEOPLE }
                    .searchRowKeys(onUp = { moveUp(SearchZone.PEOPLE) }, onDown = { moveDown(SearchZone.PEOPLE) }),
                contentPadding = PaddingValues(horizontal = raviloHPad),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(peopleHits.size, key = { i -> peopleHits[i].id }) { i ->
                    val hit = peopleHits[i]
                    val roleKey = searchPersonRoleKey(hit.knownFor)
                    val roleLine = roleKey?.let { str(it) }
                    val count = if (hit.count == 1) str("search.person_title_one") else str("search.person_titles", mapOf("count" to hit.count.toString()))
                    CastCircle(
                        person = dev.jellystructure.shared.tv.Person(
                            id = hit.id, name = hit.name, role = listOfNotNull(roleLine, count).joinToString(" · "), imageUrl = hit.imageUrl,
                        ),
                        focusRequester = if (i == returnPersonIndex) returnPersonFR else null,
                        onSelect = { recordSearch(); store.returnTarget.rememberPerson(visit, hit.id, i); onOpenPerson?.invoke(hit, roleLine) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        // DEB-5842 (FR-7) — Recent searches above the suggestions, in R325's chip style. OK on a chip fills the field and searches at
        // once (and records it again, so it moves to the top); Clear empties the account's list when the server answers.
        if (recentDrawn) {
            Text(str("search.recent"), color = colors.textSecondary, fontSize = if (desk) 13.sp else 16.sp, fontFamily = sora,
                modifier = Modifier.padding(horizontal = raviloHPad).testTag(SearchTags.RECENT))
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth()
                    .focusRequester(recentFR).focusRestorer()
                    .onFocusChanged { if (it.hasFocus) zone = SearchZone.RECENT }
                    .searchRowKeys(onUp = { moveUp(SearchZone.RECENT) }, onDown = { moveDown(SearchZone.RECENT) })
                    .horizontalScroll(rememberScrollState()).padding(horizontal = raviloHPad),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                recents.forEach { r ->
                    SearchGenreChip(r.query, null) {
                        // The chip leaves the page once the field is not empty: focus goes to the field first, as Clear does (R365).
                        enter(SearchZone.FIELD)
                        query = r.query
                        onQueryChange?.invoke(r.query)
                        store.runNow(r.query)
                        store.record(r.query)
                    }
                }
                Text(
                    str("search.recent_clear"), color = colors.accent, fontSize = 14.sp, fontFamily = sora,
                    modifier = Modifier.testTag(SearchTags.RECENT_CLEAR)
                        .dpadFocusable(onSelect = { enter(SearchZone.FIELD); store.clearRecents() })
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
        }
        val label = when {
            query.isEmpty()                              -> str("search.suggestions_label")
            state is SearchState.Error                   -> ""   // DEB-5835 FR-4 — a failure draws no count and no "No results"
            // DEB-5842 (FR-4) — only when the genres and the people the page draws are empty too.
            searchEmptyLineShown(state is SearchState.Loaded, query.isEmpty(), items.size,
                if (genreHits.isNotEmpty() && onOpenGenre != null) genreHits.size else 0, if (showPeople) peopleHits.size else 0) ->
                str("search.empty", mapOf("query" to query))
            items.isEmpty() && state is SearchState.Loaded -> ""   // a person or a genre was found, no title: no "No results" line
            state is SearchState.Loading                -> ""   // DEB-5837 FR-2 — any query that loads says nothing, a later one over kept results too; a count would be the previous query's
            // Bug fix: "1 results" read wrong — found during general mobile exploration testing.
            items.size == 1                              -> str("search.result_one")
            else                                         -> str("search.results", mapOf("count" to items.size.toString()))
        }
        Text(
            label,
            color = colors.textSecondary,
            fontSize = if (desk) 13.sp else 16.sp,
            fontFamily = sora,
            modifier = Modifier.padding(horizontal = raviloHPad),
        )
        Spacer(Modifier.height(12.dp))

        if (state is SearchState.Loading && items.isEmpty()) dev.jellystructure.ravilo.ui.components.SearchLoadingGrid(cols)
        (state as? SearchState.Error)?.let { e ->
            dev.jellystructure.ravilo.ui.components.LoadErrorState(
                e.kind, onRetry = { store.retry() }, takeFocus = false,
                primaryFocus = failureFR, onPrimaryUp = { enter(SearchZone.FIELD) },
            )
        }
        if (items.isNotEmpty()) {
            LazyVerticalGrid(
                // R337 — a computer's grid takes as many of its own tiles as fit.
                columns = if (desk) GridCells.Adaptive(138.dp) else GridCells.Fixed(cols),
                state = gridState,
                modifier = Modifier
                    .fadeInOnLoad(resultsFade)
                    .focusRequester(gridFR)
                    .focusRestorer()
                    // Native traversal moves between cells; intercept only the top-edge (Up) and
                    // left-edge (Left) exits to return focus to the text field, re-showing the IME.
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown || desk) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionUp ->
                                if (focusedGridIdx < cols) { moveUp(SearchZone.TITLES); true } else false
                            Key.DirectionLeft ->
                                if (focusedGridIdx % cols == 0) { zone = SearchZone.FIELD; true } else false
                            else -> false
                        }
                    },
                contentPadding = PaddingValues(
                    horizontal = raviloHPad,
                    vertical = raviloTrackPadV,
                ),
                horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                verticalArrangement = Arrangement.spacedBy(raviloRowGap),
            ) {
                items(items.size, key = { i -> items[i].id }) { i ->
                    val card = items[i]
                    Tile(
                        title = card.title,
                        posterUrl = card.posterUrl,
                        progressPct = card.progressPct ?: 0f,
                        watched = card.watched,
                        upcomingLabel = card.upcomingEpisode,
                        upcomingAirUtc = card.upcomingAirUtc,
                        qualityBadge = card.qualityBadge,   // R325
                        downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(card.id),   // DEB-4071 (FR-8)
                        focusRequester = if (i == returnIndex) returnFR else null,
                        onFocused = { focusedGridIdx = i; zone = SearchZone.TITLES },
                        onSelect = { recordSearch(); store.returnTarget.remember(visit, card.id, i); onItemSelect(card) },
                        scrollLongTitle = isTvPlatform,   // DEB-2204 FR-6
                    )
                }
            }
        }
    }
    // R267 (FR-R267-2) — the handset's top row: brand · cast, as on every other page. The TV keeps no
    // bar here (unchanged), and the phone's search and profile live in the bottom bar.
    if (handset || desk) AppBar()
    }
}


/** DEB-5842 (FR-5) — Up and Down on a row of the page (the genre chips, the faces) move between the groups; Left and Right stay
 *  the row's own. Only on a key the focused child did not take, so it adds nothing per item. */
private fun Modifier.searchRowKeys(onUp: () -> Boolean, onDown: () -> Boolean): Modifier = onKeyEvent { ev ->
    if (ev.type != KeyEventType.KeyDown) false else when (ev.key) {
        Key.DirectionUp -> onUp()
        Key.DirectionDown -> onDown()
        else -> false
    }
}

/** R325 (FR-R325-5) — one genre chip in the search results: the label and how many titles carry it. Focusable for
 *  the D-pad (the grid below stays reachable with Down) and tappable on a phone. */
@Composable
private fun SearchGenreChip(label: String, count: Int?, onSelect: () -> Unit) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.background(if (focused) colors.accent else colors.surfaceVariant, shape)
            .dpadFocusable(onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = onSelect)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, color = if (focused) colors.onAccent else colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 260.dp))
        if (count != null) Text(count.toString(), color = if (focused) colors.onAccent.copy(0.8f) else colors.textDim, fontSize = 14.sp, fontFamily = Sora)
    }
}
