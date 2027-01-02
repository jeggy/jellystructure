package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.focus.gutterOriginX
import dev.jellystructure.ravilo.ui.components.rememberFadeInOnLoad
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.notEnteredByRight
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
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import dev.jellystructure.ravilo.ui.LocalGridColumns
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.LocalPortraitGridColumns
import dev.jellystructure.ravilo.ui.components.CastCircle
import dev.jellystructure.ravilo.ui.components.SeeAllTile
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.focus.backToTopOnBack
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import kotlin.math.roundToInt
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.seams.reportTextFieldFocus
import dev.jellystructure.ravilo.ui.components.RowLook
import dev.jellystructure.ravilo.ui.components.rememberRowLook
import dev.jellystructure.ravilo.ui.components.fieldCaretColor
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RecentSearch
import dev.jellystructure.shared.tv.RecentSearches
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.SeerrSearchResults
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
    const val GRID = "search-grid"   // DEB-8840 — the results grid (on a phone, with the header as its first item)
    const val REQUEST = "search-request"   // DEB-8493 (FR-1) — the Request group's heading
    const val REQUEST_FAILED = "search-request-failed"   // DEB-8493 (FR-4) — the failure line
    const val REQUEST_RETRY = "search-request-retry"   // DEB-8493 (FR-4) — its Try again
}

sealed class SearchState {
    data object Loading : SearchState()
    data class Loaded(val results: SearchResults, val query: String) : SearchState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : SearchState()
}

/** R295 (FR-R295-1) — which result was opened on which visit of Search; read once, on the way back.
 *  DEB-5842 (FR-4) — a face in the People group is remembered the same way, and only its own group reads it back. */
internal class SearchReturnTarget {
    private enum class Kind { TITLE, PERSON, REQUEST }
    private class Target(val visit: Long, val id: String, val index: Int, val kind: Kind)
    private var target: Target? = null
    /** R361 — [index] is where the result sat in the list when it was opened. */
    fun remember(visit: Long, itemId: String, index: Int = 0) { target = Target(visit, itemId, index, Kind.TITLE) }
    /** DEB-5842 (FR-4) — a face in the People group was opened; [index] is where it sat in the row. */
    fun rememberPerson(visit: Long, personId: String, index: Int = 0) { target = Target(visit, personId, index, Kind.PERSON) }
    /** DEB-8493 (FR-5) — a tile of the Request group was opened; [requestId] is [requestKey], [index] where it sat in the row. */
    fun rememberRequest(visit: Long, requestId: String, index: Int = 0) { target = Target(visit, requestId, index, Kind.REQUEST) }
    /** The id to land on when [visit] is the visit it was opened from, else null. Forgets either way. */
    fun take(visit: Long): String? = target?.takeIf { it.visit == visit }?.id.also { target = null }
    /** R361 (FR-R361-6) — the index to land on: the opened result if it is still in [ids], else the result now at
     *  its index (`fallbackIndex`), else null (no results, or another visit). Forgets either way, except that a
     *  remembered face is left for [takePersonIndex] on the same visit. */
    fun takeIndex(visit: Long, ids: List<String>): Int? = takeIn(visit, ids, Kind.TITLE)
    /** DEB-5842 (FR-4) — the same for the People group: the face if it is still in [ids], else the face now at its index. */
    fun takePersonIndex(visit: Long, ids: List<String>): Int? = takeIn(visit, ids, Kind.PERSON)
    /** DEB-8493 (FR-5) — the same for the Request group: the tile if it is still in [ids], else the tile now at its index. */
    fun takeRequestIndex(visit: Long, ids: List<String>): Int? = takeIn(visit, ids, Kind.REQUEST)

    private fun takeIn(visit: Long, ids: List<String>, kind: Kind): Int? {
        val t = target ?: return null
        // The other group's target stays for the other group's read of this same visit; a stale visit is dropped by either.
        if (t.visit == visit && t.kind != kind) return null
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
internal fun searchEmptyLineShown(loaded: Boolean, queryEmpty: Boolean, titles: Int, genres: Int, people: Int, request: Int = 0, requestPending: Boolean = false): Boolean =
    loaded && !queryEmpty && titles == 0 && genres == 0 && people == 0 && request == 0 && !requestPending

/** DEB-5842 (FR-5, FR-7) — where D-pad focus is on the Search page, in page order: the field, the recent searches (empty field only), the genres (R325), the people, the titles,
 *  and (DEB-8493, FR-5) the Request group — the last one. */
internal enum class SearchZone { FIELD, RECENT, GENRES, PEOPLE, TITLES, REQUEST }

private fun searchZones(recent: Boolean, genres: Boolean, people: Boolean, titles: Boolean, request: Boolean): List<SearchZone> =
    listOfNotNull(SearchZone.FIELD, SearchZone.RECENT.takeIf { recent }, SearchZone.GENRES.takeIf { genres },
        SearchZone.PEOPLE.takeIf { people }, SearchZone.TITLES.takeIf { titles }, SearchZone.REQUEST.takeIf { request })

/** DEB-5842 (FR-5) — Down: the next group the page draws below [from]; null at the last (nothing moves). */
internal fun searchZoneBelow(from: SearchZone, recent: Boolean, genres: Boolean, people: Boolean, titles: Boolean, request: Boolean = false): SearchZone? =
    searchZones(recent, genres, people, titles, request).let { z -> z.getOrNull(z.indexOf(from) + 1) }

/** DEB-5842 (FR-5) — Up: the group the page draws above [from]; null at the field (nothing moves). */
internal fun searchZoneAbove(from: SearchZone, recent: Boolean, genres: Boolean, people: Boolean, titles: Boolean, request: Boolean = false): SearchZone? =
    searchZones(recent, genres, people, titles, request).let { z -> z.getOrNull(z.indexOf(from) - 1) }

/**
 * DEB-5842 (FR-6) — the query to remember when a result is opened or the keyboard's Search is pressed: the one the results on
 * the page belong to (never a partial query the debounce skipped past), and only when it found something. Null otherwise.
 */
internal fun recordableQuery(state: SearchState, requestResults: Int = 0): String? =
    (state as? SearchState.Loaded)
        // DEB-8493 (FR-6) — a query whose only results are in the Request group found something too.
        ?.takeIf { it.query.isNotBlank() && (it.results.items.isNotEmpty() || it.results.genres.isNotEmpty() || it.results.people.isNotEmpty() || requestResults > 0) }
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
    /** DEB-8493 (FR-1) — the request service's search (`GET /api/tv/search/seerr`); null where the page has no Request group to ask for. */
    private val requestSearch: (suspend (String) -> SeerrSearchResults)? = null,
) {
    /** A store with no recent searches behind it: what a test of the results alone builds. */
    internal constructor(search: suspend (String) -> SearchResults) : this(search, null, null)
    constructor(apiClient: TvApiClient) : this({ q -> apiClient.search(q) }, object : RecentSearchesApi {
        override suspend fun list() = apiClient.recentSearches()
        override suspend fun record(query: String) = apiClient.recordRecentSearch(query)
        override suspend fun clear() = apiClient.clearRecentSearches()
    }, { q -> apiClient.searchSeerr(q) })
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

    // DEB-8493 (FR-1, FR-2) — the Request group is its own answer on its own coroutine: the library's groups draw when theirs
    // arrives and never wait for it. Only a viewer who may request (the page says so through [setMayRequest]) sends it.
    private val _request = MutableStateFlow<RequestGroup>(RequestGroup.Off)
    internal val request: StateFlow<RequestGroup> = _request.asStateFlow()
    private var requestJob: kotlinx.coroutines.Job? = null
    private var mayRequest = false

    // DEB-8493 (FR-8) — OK on *See all titles* draws the whole grid in place; kept here so Back from a title opened from the whole
    // grid finds it whole (the page is composed again, the store is not). A new query caps it again.
    private val _titlesExpanded = MutableStateFlow(false)
    internal val titlesExpanded: StateFlow<Boolean> = _titlesExpanded.asStateFlow()
    fun expandTitles() { _titlesExpanded.value = true }

    /** DEB-8493 (FR-1) — [may] is `discoverAvailable`, the test that shows Discover's Request tab. */
    internal fun setMayRequest(may: Boolean) {
        if (may == mayRequest) return
        mayRequest = may
        if (!may) { requestJob?.cancel(); _request.value = RequestGroup.Off; return }
        // The viewer's flag arrived after the answer to a query that was already shown: ask now rather than wait for the next keystroke.
        val shown = (_state.value as? SearchState.Loaded)?.query
        if (!shown.isNullOrBlank() && shown == lastQuery) askRequest(shown)
    }

    private fun askRequest(query: String, retrying: Boolean = false) {
        requestJob?.cancel()
        val ask = requestSearch
        if (!mayRequest || ask == null) { _request.value = RequestGroup.Off; return }
        _request.value = if (retrying) RequestGroup.Failed(query, retrying = true) else RequestGroup.Pending
        requestJob = scope.launch {
            val answer = try {
                RequestGroup.Loaded(query, requestGroupEntries(ask(query).items))
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (_: Throwable) {
                RequestGroup.Failed(query)   // a 502, a timeout, no answer: one line and Try again (FR-4)
            }
            _request.value = answer
        }
    }

    /** DEB-8493 (FR-4) — *Try again* on the Request group asks the request service again and nothing else. */
    fun retryRequest() {
        val failed = _request.value as? RequestGroup.Failed ?: return
        if (failed.retrying) return
        askRequest(failed.query, retrying = true)
    }

    // R295 (FR-R295-1) — the result the viewer opened, and on which visit of the page. The store
    // outlives the composable (R259); the composable's own focus and scroll do not, so without this
    // Back from a detail page landed on the text field with the keyboard up (and, on a phone, on a
    // grid scrolled back to the top) instead of on the tile that was pressed.
    internal val returnTarget = SearchReturnTarget()

    // DEB-5835 (FR-4a) — written from the UI thread, read from the answer's coroutine on Dispatchers.Default.
    @kotlin.concurrent.Volatile private var lastQuery = ""

    /** DEB-5835 (FR-4) — Retry on a failed search asks the same query again. */
    fun retry() = onQuery(lastQuery)

    fun onQuery(query: String) {
        if (query != lastQuery) _titlesExpanded.value = false   // FR-8 — a new query draws the row capped again
        lastQuery = query
        debounceJob?.cancel()
        if (query.isBlank()) {
            requestJob?.cancel(); _request.value = RequestGroup.Off
            debounceJob = scope.launch { loadSuggestions() }
            return
        }
        debounceJob = scope.launch {
            delay(250)
            runQuery(query)
        }
    }

    /** DEB-5842 (FR-7) — search [query] at once, with no 250 ms wait: a recent search was chosen, not typed. */
    fun runNow(query: String) {
        if (query != lastQuery) _titlesExpanded.value = false
        lastQuery = query
        debounceJob?.cancel()
        if (query.isBlank()) { requestJob?.cancel(); _request.value = RequestGroup.Off; debounceJob = scope.launch { loadSuggestions() }; return }
        debounceJob = scope.launch { runQuery(query) }
    }

    private suspend fun runQuery(query: String) {
        askRequest(query)   // FR-2 — out on the same debounce, answered on its own
        _state.value = SearchState.Loading
        answer(query) { SearchState.Loaded(search(query).withUniqueIds(), query) }
    }

    private suspend fun loadSuggestions() = answer("") { SearchState.Loaded(search("").withUniqueIds(), "") }

    /** DEB-5835 (FR-4a) — only the answer for what the field says now is drawn; a replaced query is not a failure and writes nothing. */
    private suspend fun answer(query: String, ask: suspend () -> SearchState) {
        val answer = try {
            ask()
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Throwable) {
            SearchState.Error(t.message ?: "", loadErrorKindOf(t))
        }
        if (query == lastQuery) _state.value = answer
    }

    /** Patch a request tile's badge in place when its acquisition changes (server-pushed, as the request search does); a title that became AVAILABLE leaves the group (FR-3). */
    fun applyAcquisition(rec: AcquisitionRecord) {
        val cur = _request.value as? RequestGroup.Loaded ?: return
        val patched = cur.items.map { e ->
            val matches = (rec.tmdbId != null && rec.tmdbId == e.entry.tmdbId) || rec.itemKey == e.acquisition.itemKey
            if (matches) e.copy(acquisition = rec) else e
        }
        _request.value = cur.copy(items = requestGroupEntries(patched))
    }

    init {
        debounceJob = scope.launch { loadSuggestions() }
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
    /** DEB-8493 (FR-1) — the viewer may request (`discoverAvailable`): the page also asks what can be requested and draws one row of titles. */
    canRequest: Boolean = false,
    /** DEB-8493 (FR-5) — OK on a request tile opens its request page (R171). Null hides the group (no navigation available). */
    onOpenRequest: ((mediaType: String, tmdbId: Int) -> Unit)? = null,
    /** DEB-8493 (FR-3) — the group's *See all*: the request search screen with this query in its field. Null hides the group. */
    onSeeAllRequests: ((query: String) -> Unit)? = null,
    /** DEB-9812 (FR-1) — the top bar's actions on the TV layout. Null draws no bar there (the phone's and computer's are drawn regardless). */
    topBar: SearchPageBar? = null,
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
    // DEB-10697 — the caret's place, so Right at the end of the text can reach Clear; the text itself stays [query].
    var fieldValue by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val shownField = if (fieldValue.text == query) fieldValue else TextFieldValue(query)
    // A query set from outside (a recent search, Back from a result): the caret goes to its end once the field has laid the text out.
    LaunchedEffect(query) { if (fieldValue.text != query) fieldValue = TextFieldValue(query, TextRange(query.length)) }
    val desk = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    LaunchedEffect(externalQuery) { if (externalQuery != null && (externalQuery != query || (store.state.value as? SearchState.Loaded)?.query != externalQuery)) { query = externalQuery; store.onQuery(externalQuery) } }

    // DEB-5837 FR-2 — a search that shows results keeps them while the next query loads.
    val shown = remember { dev.jellystructure.ravilo.ui.components.LastShown<dev.jellystructure.shared.tv.MediaCard>() }
    val items = when (val s = state) {
        is SearchState.Loaded -> shown.resolve(false, s.results.items, s.query)
        is SearchState.Loading -> shown.resolve(true, null, null)
        else -> shown.resolve(false, null, null)
    }
    // R174 — server-configured items per row; portrait viewports use the smaller portrait count. A computer's grid takes as many
    // tiles as fit (R337), so its count is read from the page's width: the one-row groups below need it (DEB-8493, FR-3, FR-8).
    val serverCols = if (LocalPortrait.current) LocalPortraitGridColumns.current else LocalGridColumns.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    var deskWidthDp by remember { mutableStateOf(1280f) }
    val cols = searchRowColumns(if (desk) searchDeskColumns(deskWidthDp, raviloHPad.value, raviloItemSpacing.value) else serverCols)

    // DEB-8493 (FR-1) — the Request group exists for a viewer who may request, and only where the page can open what it finds.
    val mayRequest = canRequest && onOpenRequest != null && onSeeAllRequests != null
    LaunchedEffect(mayRequest) { store.setMayRequest(mayRequest) }
    val requestGroup by store.request.collectAsState()
    val titlesExpanded by store.titlesExpanded.collectAsState()
    val requestAnswer = if (mayRequest) requestGroup else RequestGroup.Off
    val requestEntries = (requestAnswer as? RequestGroup.Loaded)?.items.orEmpty()
    val requestFailed = requestAnswer is RequestGroup.Failed
    val requestDrawn = requestEntries.isNotEmpty() || requestFailed
    // DEB-8840 (FR-1) — on a phone the title row, the field's place, the groups and the count line are the results grid's first
    // item, so the page scrolls as one. [gridDrawn] is whether a grid is on the page at all: with none (loading, a failure, nothing
    // found) the same header sits in the column as before and there is nothing to scroll.
    val phoneHeader = LocalHandset.current && !desk
    val gridDrawn = items.isNotEmpty() || requestDrawn
    val headerInGrid = phoneHeader && gridDrawn
    // search-also-finds-what-you-can-request.md FR-5a — the TV's page is as tight as the frames draw it, so the Request heading is above the fold at rest.
    val tvTight = isTvPlatform && !desk && !phoneHeader
    // FR-5b (DEB-8984) — on a TV the title and the field stay above the grid; what sits under the field (Recent searches, the genre chips,
    // the People row, the count line) is the grid's first item, so it scrolls off the top with the results.
    val tvSplit = tvTight && gridDrawn
    val headerItems = if (phoneHeader || tvSplit) 1 else 0
    val acq = dev.jellystructure.ravilo.ui.LocalLiveAcquisition.current
    LaunchedEffect(acq) { acq?.collect { store.applyAcquisition(it) } }

    // R295 (FR-R295-1) — Back from a result: the index of the tile that was opened, if it is still in
    // the list. Resolved once, when the page is composed again.
    val returnIndex = remember { store.returnTarget.takeIndex(visit, items.map { it.id }) }
    // DEB-5842 (FR-4) — the same for a face in the People group: the page is composed from the store's last answer, so the
    // row is there on the first frame and the face can take focus.
    val peopleHits = (state as? SearchState.Loaded)?.results?.people.orEmpty()
    val returnPersonIndex = remember { store.returnTarget.takePersonIndex(visit, peopleHits.map { it.id }) }
    val returnPersonFR = remember { FocusRequester() }
    // DEB-8493 (FR-5) — and for a tile of the Request group, which the page draws from the store's last answer too.
    val returnRequestIndex = remember { store.returnTarget.takeRequestIndex(visit, requestEntries.map { requestKey(it) }) }
    val returnRequestFR = remember { FocusRequester() }
    // DEB-5842 (FR-5) — where D-pad focus is, in page order. Back from a person's page starts on the face it left.
    var zone by remember { mutableStateOf(when { returnIndex != null -> SearchZone.TITLES; returnPersonIndex != null -> SearchZone.PEOPLE; returnRequestIndex != null -> SearchZone.REQUEST; else -> SearchZone.FIELD }) }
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
    // On a TV the grid's first item is the rows under the field, which take no focus: the first title (or request tile) is entered by name.
    val firstTitleFR = remember { FocusRequester() }
    val firstRequestFR = remember { FocusRequester() }
    // The focused cell's place in its own group (a title, or a request tile): the grid's edge keys read it with [zone].
    var focusedGridIdx by remember { mutableIntStateOf(returnIndex ?: returnRequestIndex ?: 0) }
    // DEB-8493 (FR-8) — OK on *See all titles*: focus goes to the first title that was not drawn once the whole grid is.
    val firstHiddenFR = remember { FocusRequester() }
    var focusFirstHidden by remember { mutableStateOf(false) }
    // Opened scrolled to the returning tile's row, so it is on screen (and composed) from the first frame.
    // DEB-9156 (FR-8a) — only a query's titles are capped; a Loading state keeps a query's results only.
    val forQuery = (state as? SearchState.Loaded)?.query?.isNotBlank() ?: true
    val titleCellsAtOpen = searchTitlesDrawn(items.size, cols, mayRequest, titlesExpanded, forQuery) + if (searchTitlesCapped(items.size, cols, mayRequest, titlesExpanded, forQuery)) 1 else 0
    val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = when {
        returnIndex != null -> headerItems + returnIndex - returnIndex % cols
        // The Request group's heading is a line of its own after the titles. The group may start below the fold, and a tile that is not
        // composed cannot take focus, so the page opens at the heading (the first Down would have scrolled to it as well).
        returnRequestIndex != null -> headerItems + titleCellsAtOpen
        else -> 0
    })
    val scope = rememberCoroutineScope()
    // search-also-finds-what-you-can-request.md FR-5b — on a TV, focus entering the library's last drawn group scrolls the page so the
    // Request group's heading (or the failure line) is on screen below it, the focused row still whole. Runs on that focus move only.
    val lookAheadKey = if (requestFailed) "search-request-failed" else "search-request-heading"
    val nextLinePx = with(density) { (raviloRowGap + 40.dp).roundToPx() }
    val lookAheadOn = isTvPlatform && !desk && (requestFailed || requestEntries.isNotEmpty())
    val lookAheadToRequest: (cell: Int, cells: Int) -> Unit = { cell, cells ->
        if (lookAheadOn && cell / cols == (cells - 1) / cols) scope.launch {
            repeat(2) {
                withFrameNanos { }
                val info = gridState.layoutInfo
                val focusedRow = info.visibleItemsInfo.firstOrNull { it.index == headerItems + cell } ?: return@launch
                val target = info.visibleItemsInfo.firstOrNull { it.key == lookAheadKey }
                val viewEnd = info.viewportEndOffset - info.afterContentPadding
                val viewStart = info.viewportStartOffset + info.beforeContentPadding
                // A heading that is not composed yet is the next line: below the focused row by the row gap and its own height.
                val targetEnd = target?.let { it.offset.y + it.size.height }
                    ?: (focusedRow.offset.y + focusedRow.size.height + nextLinePx)
                val delta = minOf(targetEnd - viewEnd, focusedRow.offset.y - viewStart)
                if (delta <= 0) return@launch
                gridState.animateScrollBy(delta.toFloat())
            }
        }
    }
    val keyboardController = LocalSoftwareKeyboardController.current

    // DEB-8840 (FR-2, FR-3, FR-4) — the phone's field: drawn over the page, hidden by a scroll down and brought back alone by any scroll up.
    val quick = remember { SearchQuickReturn(scope) }
    var fieldFocused by remember { mutableStateOf(false) }
    var titleRowPx by remember { mutableIntStateOf(0) }
    quick.reduced = LocalReducedMotion.current
    quick.frozen = fieldFocused   // FR-3
    quick.range = with(density) { SEARCH_FIELD_HEIGHT.toPx() }
    LaunchedEffect(fieldFocused) { if (fieldFocused) quick.show() }
    LaunchedEffect(gridDrawn) { if (!gridDrawn) quick.reset() }
    // FR-4 — an answer for a different query shows the page whole, from its top; the same answer (Back from a title) keeps its place.
    val answeredQuery = (state as? SearchState.Loaded)?.query
    var seenAnswer by remember { mutableStateOf(answeredQuery) }
    LaunchedEffect(answeredQuery) {
        if (!phoneHeader || answeredQuery == null || answeredQuery == seenAnswer) return@LaunchedEffect
        seenAnswer = answeredQuery
        quick.reset()
        runCatching { gridState.scrollToItem(0) }
    }

    // R277 (FR-R277-1) — on a TV this screen IS the keyboard: the viewer arrives with a D-pad and no
    // other way in, so the field takes focus on entry and the IME comes with it. On a phone the same
    // two effects are the bug — the keyboard is half the screen and it arrives before anyone has said
    // they want to type, covering the suggestions the page exists to show. A phone viewer who wants to
    // type taps the field.
    val handset = LocalHandset.current
    // DEB-9812 (FR-1, FR-3) — the TV layout's bar, and the requester of its Search for Up from the field.
    val tvBarShown = topBar != null && !handset && !desk
    // DEB-9812 (FR-4) — the TV layout's title and field share one row (the sidebar's field on a computer is not this page's).
    val tvRow = !handset && !desk && externalQuery == null
    val barSearchFR = remember { FocusRequester() }
    // R350 (FR-R350-4) — on a TV, focusing the field does not raise the keyboard: OK on the field does. A viewer
    // arriving with a D-pad lands on the field with the suggestions in view, and Back is never spent closing a
    // keyboard they did not ask for. The phone keeps R277 (the keyboard comes with a tap on the field or the bar).
    val keyboardOnOk = isTvPlatform
    // R350 re-test (FR-R350-13) — what makes "no keyboard on focus" true on the TV: the field is read-only until OK.
    // `showKeyboardOnFocus = false` alone was ignored by this (legacy) text field, so arrival raised the keyboard.
    val edit = rememberOkToEdit(trackFocus = !handset && LocalLayoutFamily.current == LayoutFamily.TV)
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
        if (!handset && returnIndex == null && returnPersonIndex == null && returnRequestIndex == null) awaitFieldReady()   // R350 re-test — see OkToEdit
        when {
            handset -> Unit
            returnIndex != null -> requestFocusRetrying(scope, returnFR)
            returnPersonIndex != null -> requestFocusRetrying(scope, returnPersonFR)
            returnRequestIndex != null -> requestFocusRetrying(scope, returnRequestFR)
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
        // The titles and the Request group are one grid (the group follows the last title row), so both are entered through it.
        val fr = when (target) { SearchZone.RECENT -> recentFR; SearchZone.GENRES -> genresFR; SearchZone.PEOPLE -> peopleFR
            SearchZone.TITLES -> if (tvSplit && items.isNotEmpty()) firstTitleFR else gridFR
            SearchZone.REQUEST -> if (tvSplit) firstRequestFR else gridFR
            else -> gridFR }
        // A lazy item off the screen cannot take focus: on a TV the rows under the field are the grid's first item, so bring it back first.
        scope.launch {
            if (tvSplit && (target == SearchZone.RECENT || target == SearchZone.GENRES || target == SearchZone.PEOPLE) &&
                (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0)) runCatching { gridState.animateScrollToItem(0) }
            // And the other way: with the rows laid out one under the other (DEB-9159) the first title row, or the Request group's heading,
            // can start below the fold, and a tile that is not composed cannot take focus — so scroll it in first.
            val reveal = when {
                !tvSplit -> null
                target == SearchZone.TITLES && items.isNotEmpty() -> headerItems
                target == SearchZone.REQUEST -> headerItems + titleCellsAtOpen
                else -> null
            }
            if (reveal != null && gridState.layoutInfo.visibleItemsInfo.none { it.index == reveal }) runCatching { gridState.scrollToItem(reveal) }
            requestFocusRetrying(scope, fr)
        }
    }
    // DEB-5842 (FR-6) — remember the query the visible results belong to; fire and forget, a failure is dropped.
    fun recordSearch() { recordableQuery(store.state.value, requestEntries.size)?.let(store::record) }
    fun moveDown(from: SearchZone): Boolean =
        searchZoneBelow(from, recentDrawn, genresDrawn, peopleDrawn, items.isNotEmpty(), requestDrawn)?.let { enter(it); true } ?: false
    fun moveUp(from: SearchZone): Boolean =
        searchZoneAbove(from, recentDrawn, genresDrawn, peopleDrawn, items.isNotEmpty(), requestDrawn)?.let { enter(it); true } ?: false
    LaunchedEffect(focusFirstHidden) {
        if (focusFirstHidden) { requestFocusRetrying(scope, firstHiddenFR); focusFirstHidden = false }
    }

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
            quick.reset()
            scope.launch { runCatching { gridState.animateScrollToItem(0) } }
            focusInput(true)
            onFocusInputConsumed()
        }
    }

    // The field. On a computer it sits in the column; on a phone it is drawn over the page ([extra] places it); on the TV
    // layout it sits in the title's row ([inRow], DEB-9812 FR-4), the row giving it its width.
    val fieldBox: @Composable (Modifier, Boolean) -> Unit = { extra, inRow ->
        // Native IME text field. On a phone the OS keyboard comes with a tap; on a TV with OK (R350), and the field
        // shows its focus with a ring meanwhile.
        val fieldShape = RoundedCornerShape(if (inRow) 12.dp else 14.dp)
        val fieldLook = rememberSearchFieldLook(edit.focused, fieldShape, colors)
        val onFace = fieldLook.tv && edit.focused
        Box(
            modifier = extra
                .then(if (inRow) Modifier else Modifier.fillMaxWidth().padding(horizontal = raviloHPad))
                .height(if (inRow) SEARCH_FIELD_HEIGHT_TV else SEARCH_FIELD_HEIGHT)
                .then(fieldLook.surface)
                .padding(horizontal = if (inRow) 20.dp else 24.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = shownField,
                onValueChange = { fieldValue = it; if (it.text != query) { query = it.text; store.onQuery(it.text) } },
                readOnly = edit.readOnly,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(textFieldFR)
                    .onFocusChanged { fieldFocused = it.isFocused }
                    .reportTextFieldFocus()
                    .testTag(SearchTags.FIELD)
                    // R350 (FR-R350-4/13) — on a TV, OK on the field is what makes it editable and raises the keyboard.
                    .okToEdit(edit, keyboardController)
                    // D-pad Down moves focus into the results grid and hides the IME
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        // R365 (FR-R365-1) — Right from the field reaches Clear on a TV; while the field is being edited it
                        // is the caret's until the caret is at the end (DEB-10697: Back hides the keyboard but leaves the field editing).
                        if (ev.key == Key.DirectionRight && !handset && query.isNotEmpty() &&
                            (edit.readOnly || (shownField.selection.collapsed && shownField.selection.end >= query.length))) {
                            clearFR.tryRequestFocus()
                            return@onPreviewKeyEvent true
                        }
                        // DEB-9812 (FR-3) — Up from the field reaches the bar's Search on the TV layout. Editing or not: the field is one
                        // line, so Up is never the caret's, and with the keyboard up the keyboard takes the key first (DEB-10697).
                        if (ev.key == Key.DirectionUp && tvBarShown) {
                            keyboardController?.hide()
                            barSearchFR.tryRequestFocus()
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
                textStyle = TextStyle(color = searchFieldInk(colors, onFace), fontSize = 16.sp, fontFamily = sora),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (items.isNotEmpty() || requestDrawn) {
                        recordSearch()   // DEB-5842 (FR-6) — the keyboard's Search with results
                        enter(if (items.isNotEmpty()) SearchZone.TITLES else SearchZone.REQUEST)
                    }
                }),
                cursorBrush = SolidColor(fieldCaretColor(colors, fieldLook.tv)),
                decorationBox = { innerTextField ->
                    if (query.isEmpty()) {
                        Text(str(if (onOpenPerson != null) "search.placeholder_people" else "search.placeholder"), color = searchPlaceholderInk(colors, onFace), fontSize = 16.sp, fontFamily = sora)
                    }
                    innerTextField()
                },
            )
        }
    }
    val headerTop: @Composable () -> Unit = {
        if (phoneHeader) Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth()
                .then(if (phoneHeader) Modifier.onSizeChanged { titleRowPx = it.height } else Modifier)
                .padding(horizontal = raviloHPad)
                // DEB-9885 (FR-2) — the field and Clear are in this row on the TV layout: Right from a result below never lands here.
                .then(if (tvRow) Modifier.notEnteredByRight() else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                str("nav.search"),
                color = colors.text,
                fontSize = if (desk) 30.sp else if (tvRow) 24.sp else 28.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = spaceGrotesk,
                letterSpacing = (-0.5).sp,
            )
            // DEB-9812 (FR-4) — on the TV layout the field is in this row, so the page's results start one field higher.
            if (tvRow) { Spacer(Modifier.width(24.dp)); fieldBox(Modifier.weight(1f), true) }
            else Spacer(Modifier.weight(1f))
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
                // DEB-11328 (FR-3) — on the TV layout Clear is the white face behind the word (8 × 4 dp, radius 8 dp), the word `faceInk`, no ring and no underline.
                val clearTv = !handset && LocalLayoutFamily.current == LayoutFamily.TV
                val clearFace = rememberFocusFace(clearTv && clearFocused, RoundedCornerShape(8.dp), androidx.compose.ui.graphics.Color.Transparent, colors.focusRing, GROW_CONTROL)
                Text(
                    str("search.clear"),
                    color = colors.accent,
                    fontSize = 16.sp,
                    fontFamily = sora,
                    textDecoration = if (clearFocused && !clearTv) androidx.compose.ui.text.style.TextDecoration.Underline else null,
                    modifier = if (!handset) Modifier
                        .testTag(SearchTags.CLEAR)
                        .then(if (clearTv) clearFace.modifier else Modifier.focusRing(clearFocused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp))
                        .dpadFocusable(
                            focusRequester = clearFR,
                            onFocused = { clearFocused = true }, onBlurred = { clearFocused = false },
                            onSelect = { focusInput(false); query = ""; store.onQuery("") },
                            onLeft = backToField, onDown = backToField, onRight = {},
                            // DEB-9896 — Up from Clear reaches the bar's Search on the TV layout, as it does from the field.
                            onUp = { if (tvBarShown) barSearchFR.tryRequestFocus() },
                        )
                        .padding(vertical = 4.dp, horizontal = 8.dp)
                        .then(if (clearTv) clearFace.inkedBy(colors.accent, colors.faceInk) else Modifier)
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
        if (!tvRow) Spacer(Modifier.height(12.dp))

        // DEB-8840 — on a phone this is only the field's place; the field itself is drawn over the page (see [fieldBox]).
        if (externalQuery == null && !tvRow) { if (phoneHeader) Spacer(Modifier.height(SEARCH_FIELD_HEIGHT)) else fieldBox(Modifier, false) }
        Spacer(Modifier.height(if (externalQuery != null || tvTight) 4.dp else 24.dp))
    }
    val headerRest: @Composable () -> Unit = {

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
            // DEB-8493 (FR-4) — and the Request group: empty, or answered with nothing; while it is still out the page does not yet say so.
            searchEmptyLineShown(state is SearchState.Loaded, query.isEmpty(), items.size,
                if (genreHits.isNotEmpty() && onOpenGenre != null) genreHits.size else 0, if (showPeople) peopleHits.size else 0,
                request = if (requestDrawn) 1 else 0, requestPending = requestAnswer is RequestGroup.Pending) ->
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
        Spacer(Modifier.height(if (phoneHeader) 12.dp + raviloTrackPadV else if (tvSplit) 0.dp else if (tvTight) 4.dp else 12.dp))
    }
    val header: @Composable () -> Unit = { headerTop(); headerRest() }

    Box(Modifier.fillMaxSize().background(colors.background)) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { deskWidthDp = it.width / density.density }
            // The gap is for the app bar this screen is drawn under. R277 (FR-R277-4) cut it to 16 dp on
            // a handset while Search had no top row; R267's open item closed 2026-09-25 by giving it
            // the same brand · cast row as every other page (FR-R267-2, and the mockup's persistent
            // row), so the gap is the ordinary one again on every platform.
            // DEB-8840 — on a phone the 24 dp is the header's own first spacer, so a scrolled page's results start under the app bar.
            .padding(top = if (desk) 58.dp else if (phoneHeader) RaviloDimens.appBarHeight else RaviloDimens.appBarHeight + if (tvTight) 0.dp else 24.dp)
            .then(if (phoneHeader) Modifier.nestedScroll(quick.connection) else Modifier)
            // R350 (FR-R350-4) — on a TV, Back from the results (or the suggestions) leaves Search, one press: it
            // used to move focus to the field and raise the keyboard, then close the keyboard, then leave. Back
            // while the keyboard is up still closes it (the system's own handling, before the app sees the key).
            // The phone keeps Back-to-top: a scrolled grid scrolls back first.
            .backToTopOnBack(
                // DEB-8840 (FR-4) — on a phone the page is at its top only when the header item is whole in view.
                atTop = {
                    if (phoneHeader) !gridDrawn || (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0)
                    else (zone != SearchZone.TITLES && zone != SearchZone.REQUEST) || isTvPlatform
                },
                onBackToTop = {
                    zone = SearchZone.FIELD
                    quick.reset()
                    scope.launch { runCatching { gridState.animateScrollToItem(0) } }
                },
            ),
    ) {
        // One call site for the top, so the field is the same node whether or not the results have arrived (a moved field would lose its focus).
        if (tvSplit || !headerInGrid) headerTop()
        if (!tvSplit && !headerInGrid) headerRest()

        if (state is SearchState.Loading && items.isEmpty()) dev.jellystructure.ravilo.ui.components.SearchLoadingGrid(cols)
        (state as? SearchState.Error)?.let { e ->
            dev.jellystructure.ravilo.ui.components.LoadErrorState(
                e.kind, onRetry = { store.retry() }, takeFocus = false,
                primaryFocus = failureFR, onPrimaryUp = { enter(SearchZone.FIELD) },
            )
        }
        if (gridDrawn) {
            // DEB-8493 (FR-8) — a viewer who may request gets one row of titles and *See all titles*; OK on it draws the whole grid.
            val titleCells = searchTitlesDrawn(items.size, cols, mayRequest, titlesExpanded, forQuery)
            val hiddenTitles = searchTitlesHidden(items.size, cols, mayRequest, titlesExpanded, forQuery)
            // DEB-8493 (FR-3) — the Request group is the grid's last lines: a heading, then columns − 1 tiles and *See all*.
            val requestTiles = searchRequestTilesDrawn(requestEntries.size, cols)
            LazyVerticalGrid(
                // R337 — a computer's grid takes as many of its own tiles as fit; [cols] is that count.
                columns = GridCells.Fixed(cols),
                state = gridState,
                modifier = Modifier
                    // DEB-8840 — on a phone the header is in the grid and must not fade with the results; each tile does instead.
                    .then(if (phoneHeader) Modifier else Modifier.fadeInOnLoad(resultsFade))
                    .testTag(SearchTags.GRID)
                    .focusRequester(gridFR)
                    .focusRestorer()
                    // Native traversal moves between cells; intercept only the top-edge (Up) and
                    // left-edge (Left) exits to return focus to the text field, re-showing the IME.
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown || desk) return@onPreviewKeyEvent false
                        // On a TV the rows under the field are in this grid: their keys are their own (searchRowKeys), not the tiles' edge rules.
                        if (zone != SearchZone.TITLES && zone != SearchZone.REQUEST) return@onPreviewKeyEvent false
                        // The first line is the titles' (or, with no titles, the Request group's); under one row of titles the group's own Up is native.
                        val firstLine = if (zone == SearchZone.REQUEST) titleCells == 0 else focusedGridIdx < cols
                        when (ev.key) {
                            Key.DirectionUp ->
                                if (firstLine) { moveUp(zone); true } else false
                            Key.DirectionLeft ->
                                if (focusedGridIdx % cols == 0) { zone = SearchZone.FIELD; true } else false
                            else -> false
                        }
                    },
                contentPadding = PaddingValues(
                    start = raviloHPad,
                    top = if (phoneHeader) 0.dp else if (tvSplit) 0.dp else if (tvTight) minOf(raviloTrackPadV, 8.dp) else raviloTrackPadV,
                    end = raviloHPad,
                    bottom = raviloTrackPadV,
                ),
                horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                verticalArrangement = Arrangement.spacedBy(if (tvTight) 12.dp else raviloRowGap),
            ) {
                // DEB-8840 (FR-1) — the page's first item: the title row, the field's place, the groups and the count line.
                if (phoneHeader || tvSplit) item(key = "search-header", span = { GridItemSpan(maxLineSpan) }) {
                    // A Column, not a Box: header() and headerRest() emit siblings, and in a Box they all sit at y = 0 (DEB-9159).
                    Column(Modifier.searchFullBleed(with(density) { raviloHPad.roundToPx() })) { if (phoneHeader) header() else headerRest() }
                }
                items(titleCells, key = { i -> items[i].id }) { i ->
                    val card = items[i]
                    val tile: @Composable () -> Unit = { Tile(
                        title = card.title,
                        posterUrl = card.posterUrl,
                        progressPct = card.progressPct ?: 0f,
                        watched = card.watched,
                        upcomingLabel = card.upcomingEpisode,
                        upcomingAirUtc = card.upcomingAirUtc,
                        qualityBadge = card.qualityBadge,   // R325
                        downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(card.id),   // DEB-4071 (FR-8)
                        focusRequester = when { i == returnIndex -> returnFR; i == 0 && tvSplit -> firstTitleFR; titlesExpanded && i == cols - 1 -> firstHiddenFR; else -> null },
                        onFocused = { focusedGridIdx = i; zone = SearchZone.TITLES; lookAheadToRequest(i, titleCells + if (hiddenTitles != null) 1 else 0) },
                        onSelect = { recordSearch(); store.returnTarget.remember(visit, card.id, i); onItemSelect(card) },
                        scrollLongTitle = isTvPlatform,   // DEB-2204 FR-6
                        growOriginX = gutterOriginX(i % cols, cols),   // DEB-11329 (FR-1)
                    ) }
                    if (phoneHeader) Box(Modifier.fadeInOnLoad(resultsFade)) { tile() } else tile()
                }
                if (hiddenTitles != null) item(key = "search-see-all-titles") {
                    SeeAllTile(
                        count = hiddenTitles, labelKey = "search.see_all_titles",
                        onFocused = { focusedGridIdx = titleCells; zone = SearchZone.TITLES; lookAheadToRequest(titleCells, titleCells + 1) },
                        onSelect = { store.expandTitles(); focusFirstHidden = true },
                    )
                }
                if (requestFailed) {
                    // FR-4 — one line, no heading, and a stop for the remote that never takes focus on its own.
                    item(key = "search-request-failed", span = { GridItemSpan(maxLineSpan) }) {
                        SearchRequestFailedLine(
                            retrying = (requestAnswer as RequestGroup.Failed).retrying,
                            onFocused = { focusedGridIdx = 0; zone = SearchZone.REQUEST },
                            onRetry = { store.retryRequest() },
                        )
                    }
                } else if (requestEntries.isNotEmpty()) {
                    item(key = "search-request-heading", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            str("search.request_heading"), color = colors.text, fontSize = if (desk) 15.sp else 20.sp,
                            fontWeight = FontWeight.SemiBold, fontFamily = spaceGrotesk,
                            modifier = Modifier.padding(top = 4.dp).testTag(SearchTags.REQUEST),
                        )
                    }
                    items(requestTiles, key = { i -> "request:" + requestKey(requestEntries[i]) }) { i ->
                        val e = requestEntries[i]
                        RequestTile(
                            e = e,
                            focusRequester = when { i == returnRequestIndex -> returnRequestFR; i == 0 && tvSplit -> firstRequestFR; else -> null },
                            onFocused = { focusedGridIdx = i; zone = SearchZone.REQUEST },
                            onSelect = {
                                recordSearch(); store.returnTarget.rememberRequest(visit, requestKey(e), i)
                                onOpenRequest?.invoke(if (e.entry.mediaKind == MediaKind.SERIES) "tv" else "movie", e.entry.tmdbId)
                            },
                        )
                    }
                    item(key = "search-request-see-all") {
                        SeeAllTile(
                            count = null,   // FR-3 — the request search's length is not a number this page knows
                            onFocused = { focusedGridIdx = requestTiles; zone = SearchZone.REQUEST },
                            onSelect = { recordSearch(); onSeeAllRequests?.invoke((state as? SearchState.Loaded)?.query ?: query) },
                        )
                    }
                }
            }
        }
    }
    // DEB-8840 (FR-2) — the phone's field, over the page: where the page puts it while the header is in view, else pinned under the app
    // bar by the quick return. Clipped at the app bar's lower edge, so a hidden field is simply gone. Read in the layout lambda only.
    if (phoneHeader && externalQuery == null) Box(Modifier.fillMaxSize().padding(top = RaviloDimens.appBarHeight).clipToBounds()) {
        val slotPx = with(density) { (24.dp + 12.dp).toPx() }
        fieldBox(Modifier.offset {
            val slot = when {
                !gridDrawn -> slotPx + titleRowPx
                gridState.firstVisibleItemIndex == 0 -> slotPx + titleRowPx - gridState.firstVisibleItemScrollOffset
                else -> Float.NEGATIVE_INFINITY
            }
            IntOffset(0, maxOf(slot, quick.offset).roundToInt())
        }, false)
    }
    // R267 (FR-R267-2) — the handset's top row: brand · cast, as on every other page; the phone's search and profile live in
    // the bottom bar. DEB-9812 (FR-1, FR-3) — the TV layout draws the bar every other page draws; its Search and Down both
    // come back to the field.
    SearchPageTopBar(topBar, barSearchFR, onDown = { enter(SearchZone.FIELD) }, onSearch = { enter(SearchZone.FIELD) })
    }
}

/**
 * DEB-9812 (FR-1, FR-2) — what a search page's top bar does on the TV layout: a tab (index into [raviloNavItems]) and the
 * avatar. The page decides what the bar's Search does.
 */
class SearchPageBar(val onNavSelect: (Int) -> Unit, val onProfile: () -> Unit)

/**
 * DEB-9812 (FR-1, FR-2, FR-3) — a search page's top bar: the phone's brand · cast row and the computer's toolbar always,
 * and on the TV layout the bar a title's page draws (no tab active) when [bar] is given. [searchFR] is the bar's Search,
 * for Up from the page's field; [onDown] is Down from any of the bar's items.
 *
 * DEB-9828 (FR-9) — Coming Soon's detail page and the request page draw it too. Their content scrolls under it, so they
 * pass [scrolled] and [collapsed] as a title's page does.
 */
@Composable
internal fun SearchPageTopBar(
    bar: SearchPageBar?,
    searchFR: FocusRequester,
    onDown: () -> Unit,
    onSearch: () -> Unit,
    scrolled: Boolean = false,
    collapsed: Boolean = false,
) {
    when {
        LocalHandset.current || dev.jellystructure.ravilo.ui.theme.isDesktopLayout -> AppBar(scrolled = scrolled)
        bar != null -> AppBar(
            navItems = raviloNavItems(),
            activeNav = -1,
            onNavSelect = bar.onNavSelect,
            onDown = onDown,
            onProfile = bar.onProfile,
            onSearch = onSearch,
            scrolled = scrolled,
            collapsed = collapsed,
            searchFocusRequester = searchFR,
        )
    }
}

/** The search field's height (R277); on a phone also the distance a scroll travels to hide or show it (DEB-8840, FR-2). */
private val SEARCH_FIELD_HEIGHT = 60.dp

/** DEB-9812 (FR-4) — the field's height in the TV layout's title row. */
private val SEARCH_FIELD_HEIGHT_TV = 48.dp

/** DEB-11932 (FR-14) — the Search field's face in focus on the TV, #FFFFFF in every theme: the owner asked for white, not the theme's `focusRing`. */
internal val SEARCH_FIELD_FACE = androidx.compose.ui.graphics.Color(0xFFFFFFFF)

/** DEB-11932 (FR-14) — the placeholder on that face is `faceInk` at 60 %, 5.2 : 1 on white. */
internal const val SEARCH_PLACEHOLDER_ON_FACE_ALPHA = 0.6f

/**
 * DEB-11330 (FR-4), DEB-11932 (FR-14) — the Search field's look. On the TV it is `surfaceVariant` at rest and a [SEARCH_FIELD_FACE] face in focus in every theme; the
 * other layouts keep the box and the ring. The sign-in and server-address fields keep `rememberRowLook`'s `focusRing` face: the owner named search only.
 */
@Composable
internal fun rememberSearchFieldLook(focused: Boolean, shape: androidx.compose.ui.graphics.Shape, colors: dev.jellystructure.ravilo.ui.theme.RaviloColors): RowLook =
    rememberRowLook(focused, shape, colors, colors.surfaceVariant,
        Modifier.background(colors.surfaceVariant, shape).focusRing(focused, shape, colors.focusRing, 3.dp),
        faceColor = SEARCH_FIELD_FACE)

/** The typed text: `faceInk` while the field wears its face, `text` otherwise. */
internal fun searchFieldInk(colors: dev.jellystructure.ravilo.ui.theme.RaviloColors, onFace: Boolean) = if (onFace) colors.faceInk else colors.text

/** The placeholder: `faceInk` at 60 % on the face, `textSecondary` otherwise. */
internal fun searchPlaceholderInk(colors: dev.jellystructure.ravilo.ui.theme.RaviloColors, onFace: Boolean) =
    if (onFace) colors.faceInk.copy(alpha = SEARCH_PLACEHOLDER_ON_FACE_ALPHA) else colors.textSecondary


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

/**
 * DEB-8493 (FR-4) — the Request group when the request service could not be asked: one line, no heading (a heading would claim
 * there is something to request), and *Try again*. The line never takes focus on its own; *Try again* is a D-pad stop, and on a
 * phone at least 46 dp tall.
 */
@Composable
private fun SearchRequestFailedLine(retrying: Boolean, onFocused: () -> Unit, onRetry: () -> Unit) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp).testTag(SearchTags.REQUEST_FAILED)
            .background(colors.surface, shape).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(str("search.request_failed"), color = colors.textSecondary, fontSize = 16.sp, fontFamily = Sora, modifier = Modifier.weight(1f, fill = false))
        Box(
            Modifier.testTag(SearchTags.REQUEST_RETRY)
                .heightIn(min = 46.dp)
                .background(if (focused) colors.accent else colors.surfaceVariant, shape)
                .dpadFocusable(
                    onFocused = { focused = true; onFocused() }, onBlurred = { focused = false },
                    onSelect = { if (!retrying) onRetry() },
                )
                .padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(str("tvsignin.try_again"), color = if (focused) colors.onAccent else colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
        }
    }
}
