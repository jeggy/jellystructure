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
}

sealed class SearchState {
    data object Loading : SearchState()
    data class Loaded(val results: SearchResults, val query: String) : SearchState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : SearchState()
}

/** R295 (FR-R295-1) — which result was opened on which visit of Search; read once, on the way back. */
internal class SearchReturnTarget {
    private var target: Triple<Long, String, Int>? = null
    /** R361 — [index] is where the result sat in the list when it was opened. */
    fun remember(visit: Long, itemId: String, index: Int = 0) { target = Triple(visit, itemId, index) }
    /** The id to land on when [visit] is the visit it was opened from, else null. Forgets either way. */
    fun take(visit: Long): String? = target?.takeIf { it.first == visit }?.second.also { target = null }
    /** R361 (FR-R361-6) — the index to land on: the opened result if it is still in [ids], else the result now at
     *  its index (`fallbackIndex`), else null (no results, or another visit). Forgets either way. */
    fun takeIndex(visit: Long, ids: List<String>): Int? {
        val t = target?.takeIf { it.first == visit }
        target = null
        if (t == null) return null
        val found = ids.indexOf(t.second)
        return if (found >= 0) found else fallbackIndex(t.third, ids.size)
    }
}

class SearchStore internal constructor(private val search: suspend (String) -> SearchResults) {
    constructor(apiClient: TvApiClient) : this({ q -> apiClient.search(q) })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<SearchState>(SearchState.Loaded(
        SearchResults("", emptyList()), ""
    ))
    val state: StateFlow<SearchState> = _state.asStateFlow()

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
            _state.value = SearchState.Loading
            _state.value = runCatching {
                SearchState.Loaded(search(query), query)
            }.getOrElse { SearchState.Error(it.message ?: "", loadErrorKindOf(it)) }
        }
    }

    private suspend fun loadSuggestions() {
        _state.value = runCatching {
            SearchState.Loaded(search(""), "")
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
    /** R337 — the desktop sidebar's search text: the page has no field of its own then. Null everywhere else. */
    externalQuery: String? = null,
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
    var inGrid by remember { mutableStateOf(returnIndex != null) }

    val gridFR = remember { FocusRequester() }
    val textFieldFR = remember { FocusRequester() }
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
        if (!handset && returnIndex == null) awaitFieldReady()   // R350 re-test — see OkToEdit
        when {
            handset -> Unit
            returnIndex != null -> requestFocusRetrying(scope, returnFR)
            else -> focusInput(!keyboardOnOk)
        }
    }

    // Return focus to the text field when leaving the results grid (Up/Left from its edge) — R350: on a TV the
    // keyboard waits for OK.
    LaunchedEffect(inGrid) {
        if (!inGrid && !handset) { awaitFieldReady(); focusInput(!keyboardOnOk) }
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
                atTop = { !inGrid || isTvPlatform },
                onBackToTop = {
                    inGrid = false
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
                        if (ev.key == Key.DirectionDown && items.isNotEmpty()) {
                            inGrid = true
                            scope.launch { runCatching { gridFR.requestFocus() } }
                            keyboardController?.hide()
                            true
                        } else false
                    },
                textStyle = TextStyle(color = colors.text, fontSize = 16.sp, fontFamily = sora),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (items.isNotEmpty()) {
                        inGrid = true
                        scope.launch { runCatching { gridFR.requestFocus() } }
                        keyboardController?.hide()
                    }
                }),
                cursorBrush = SolidColor(colors.accent),
                decorationBox = { innerTextField ->
                    if (query.isEmpty()) {
                        Text(str("search.placeholder"), color = colors.textSecondary, fontSize = 16.sp, fontFamily = sora)
                    }
                    innerTextField()
                },
            )
        }
        Spacer(Modifier.height(if (externalQuery != null) 4.dp else 24.dp))

        // R325 (FR-R325-5) — the viewer's genres the query names, as their own group above the titles.
        val genreHits = (state as? SearchState.Loaded)?.results?.genres.orEmpty()
        if (genreHits.isNotEmpty() && onOpenGenre != null && query.isNotEmpty()) {
            Text(str("search.genres"), color = colors.textSecondary, fontSize = if (desk) 13.sp else 16.sp, fontFamily = sora, modifier = Modifier.padding(horizontal = raviloHPad))
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = raviloHPad),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                genreHits.forEach { g -> SearchGenreChip(g.label, g.count) { onOpenGenre(g) } }
            }
            Spacer(Modifier.height(16.dp))
        }
        val label = when {
            query.isEmpty()                              -> str("search.suggestions_label")
            state is SearchState.Error                   -> ""   // DEB-5835 FR-4 — a failure draws no count and no "No results"
            items.isEmpty() && state is SearchState.Loaded -> str("search.empty", mapOf("query" to query))
            state is SearchState.Loading && items.isEmpty() -> ""   // DEB-5837 FR-2 — a first query says nothing; the skeleton waits below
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
            dev.jellystructure.ravilo.ui.components.LoadErrorState(e.kind, onRetry = { store.retry() }, takeFocus = false)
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
                                if (focusedGridIdx < cols) { inGrid = false; true } else false
                            Key.DirectionLeft ->
                                if (focusedGridIdx % cols == 0) { inGrid = false; true } else false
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
                        onFocused = { focusedGridIdx = i; inGrid = true },
                        onSelect = { store.returnTarget.remember(visit, card.id, i); onItemSelect(card) },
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


/** R325 (FR-R325-5) — one genre chip in the search results: the label and how many titles carry it. Focusable for
 *  the D-pad (the grid below stays reachable with Down) and tappable on a phone. */
@Composable
private fun SearchGenreChip(label: String, count: Int, onSelect: () -> Unit) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.background(if (focused) colors.accent else colors.surfaceVariant, shape)
            .dpadFocusable(onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = onSelect)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, color = if (focused) colors.onAccent else colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
        Text(count.toString(), color = if (focused) colors.onAccent.copy(0.8f) else colors.textDim, fontSize = 14.sp, fontFamily = Sora)
    }
}
