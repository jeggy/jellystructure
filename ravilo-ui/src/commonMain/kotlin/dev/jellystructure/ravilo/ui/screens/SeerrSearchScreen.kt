package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.platform.testTag
import dev.jellystructure.ravilo.ui.focus.tryRequestFocus
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.theme.raviloItemSpacing
import dev.jellystructure.ravilo.ui.theme.raviloRowGap
import dev.jellystructure.ravilo.ui.theme.raviloTrackPadV
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import dev.jellystructure.ravilo.ui.LocalGridColumns
import dev.jellystructure.ravilo.ui.LocalLiveAcquisition
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.LocalPortraitGridColumns
import dev.jellystructure.ravilo.ui.focus.backToTopOnBack
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.seams.reportTextFieldFocus
import dev.jellystructure.ravilo.ui.components.rememberRowLook
import dev.jellystructure.ravilo.ui.components.fieldCaretColor
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.shared.tv.MediaKind
import kotlinx.coroutines.launch

/**
 * R171 (FR-R171-3) — search scoped to the Seerr catalogue only, opened from the Request tab's search
 * pill. Structurally a trimmed parallel of [SearchScreen] (same native-IME `BasicTextField` + grid +
 * D-pad focus-restore pattern) rather than a shared/generalized screen: the two searches differ enough
 * in result type (request tiles with a live status badge vs. plain library `MediaCard`s) and intent
 * (browse-and-request vs. play) that forcing one screen to cover both seemed like the riskier change.
 * Back returns to the Request tab (handled by the caller's nav stack, same as any other pushed screen).
 */
@Composable
fun SeerrSearchScreen(
    store: SeerrSearchStore,
    onBack: () -> Unit,
    onEntrySelect: (mediaType: String, tmdbId: Int) -> Unit,
    /** DEB-8493 (FR-3) — the Search page's *See all*: the words typed there are in the field and their results are showing. */
    initialQuery: String = "",
    /** DEB-9812 (FR-2) — the top bar's actions on the TV layout. Null draws no bar there (the phone's and computer's are drawn regardless). */
    topBar: SearchPageBar? = null,
    /** DEB-9812 (FR-2) — the TV layout bar's Search: the library's Search page. Null puts focus on this page's field. */
    onOpenSearch: (() -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    val sora = Sora
    val spaceGrotesk = SpaceGrotesk
    val state by store.state.collectAsState()

    val acq = LocalLiveAcquisition.current
    LaunchedEffect(acq) { acq?.collect { store.applyAcquisition(it) } }

    var query by remember { mutableStateOf(initialQuery) }
    LaunchedEffect(initialQuery) { if (initialQuery.isNotBlank()) store.runNow(initialQuery) }
    var inGrid by remember { mutableStateOf(false) }

    // DEB-5837 FR-2 — a search that shows results keeps them while the next query loads.
    val shown = remember { dev.jellystructure.ravilo.ui.components.LastShown<dev.jellystructure.shared.tv.DiscoverEntry>() }
    val items = when (val s = state) {
        is SeerrSearchState.Loaded -> shown.resolve(false, s.results.items, s.results.query)
        is SeerrSearchState.Loading -> shown.resolve(true, null, null)
        else -> shown.resolve(false, null, null)
    }

    val gridFR = remember { FocusRequester() }
    val textFieldFR = remember { FocusRequester() }
    // DEB-6782 (DEB-5835 FR-4) — the failure block's first button; a failure never takes focus, Down from the field reaches it.
    val failureFR = remember { FocusRequester() }
    var focusedGridIdx by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    // DEB-9812 (FR-2, FR-3) — the TV layout's bar, and the requester of its Search for Up from the field.
    val tvBarShown = topBar != null && !dev.jellystructure.ravilo.ui.theme.LocalHandset.current && !dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    val barSearchFR = remember { FocusRequester() }
    val backToField: () -> Unit = { inGrid = false; scope.launch { runCatching { textFieldFR.requestFocus() } } }

    // R350 (FR-R350-4), as on the library's Search — on a TV the field takes focus without raising the keyboard
    // (OK on the field raises it), and Back from the results leaves, one press.
    val keyboardOnOk = isTvPlatform
    // R350 re-test (FR-R350-13) — read-only until OK on a TV, or focusing the field raises the keyboard regardless.
    val edit = rememberOkToEdit()
    LaunchedEffect(Unit) {
        awaitFieldReady()   // R350 re-test — see OkToEdit
        textFieldFR.requestFocus()
        if (!keyboardOnOk) keyboardController?.show()
    }
    LaunchedEffect(inGrid) {
        if (!inGrid) {
            awaitFieldReady()
            textFieldFR.requestFocus()
            if (!keyboardOnOk) keyboardController?.show()
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(top = RaviloDimens.appBarHeight + 24.dp)
            .backToTopOnBack(
                atTop = { !inGrid || keyboardOnOk },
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
                str("search_seerr"),
                color = colors.text,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = spaceGrotesk,
                letterSpacing = (-0.5).sp,
            )
        }
        Spacer(Modifier.height(12.dp))

        val fieldShape = RoundedCornerShape(14.dp)
        // DEB-11330 (FR-4) — on the TV a focused field is the white face (text and placeholder `faceInk`, caret `accentDim`).
        val fieldLook = rememberRowLook(edit.focused, fieldShape, colors, colors.surfaceVariant,
            Modifier.background(colors.surfaceVariant, fieldShape).focusRing(edit.focused, fieldShape, colors.focusRing, 3.dp))
        val onFace = fieldLook.tv && edit.focused
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = raviloHPad)
                .height(60.dp)
                .then(fieldLook.surface)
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
                    .okToEdit(edit, keyboardController)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        if (ev.key == Key.DirectionUp && tvBarShown && edit.readOnly) {
                            // DEB-9812 (FR-3) — Up from the field (not editing) reaches the bar's Search on the TV layout.
                            keyboardController?.hide()
                            barSearchFR.tryRequestFocus()
                            true
                        } else if (ev.key == Key.DirectionDown && items.isNotEmpty()) {
                            inGrid = true
                            scope.launch { runCatching { gridFR.requestFocus() } }
                            keyboardController?.hide()
                            true
                        } else if (ev.key == Key.DirectionDown && state is SeerrSearchState.Error) {
                            // DEB-6782 (DEB-5835 FR-4) — a failure is drawn and there are no results: Down reaches Retry.
                            keyboardController?.hide()
                            failureFR.tryRequestFocus()
                            true
                        } else false
                    },
                textStyle = TextStyle(color = if (onFace) colors.faceInk else colors.text, fontSize = 16.sp, fontFamily = sora),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (items.isNotEmpty()) {
                        inGrid = true
                        scope.launch { runCatching { gridFR.requestFocus() } }
                        keyboardController?.hide()
                    }
                }),
                cursorBrush = SolidColor(fieldCaretColor(colors, fieldLook.tv)),
                decorationBox = { innerTextField ->
                    if (query.isEmpty()) {
                        Text(str("search.placeholder"), color = if (onFace) colors.faceInk.copy(alpha = 0.6f) else colors.textSecondary, fontSize = 16.sp, fontFamily = sora)
                    }
                    innerTextField()
                },
            )
        }
        Spacer(Modifier.height(24.dp))

        val label = when {
            query.isEmpty()                                  -> str("request.search_hint")
            state is SeerrSearchState.Error                  -> ""   // DEB-5835 FR-4 — a failure draws no count and no "No results"
            items.isEmpty() && state is SeerrSearchState.Loaded -> str("search.empty", mapOf("query" to query))
            state is SeerrSearchState.Loading           -> ""   // DEB-5837 FR-2 — any query that loads says nothing, a later one over kept results too; a count would be the previous query's
            else                                              -> str("search.results", mapOf("count" to items.size.toString()))
        }
        Text(
            label,
            color = colors.textSecondary,
            fontSize = 16.sp,
            fontFamily = sora,
            modifier = Modifier.padding(horizontal = raviloHPad),
        )
        Spacer(Modifier.height(12.dp))

        if (state is SeerrSearchState.Loading && items.isEmpty()) dev.jellystructure.ravilo.ui.components.SearchLoadingGrid(
            if (LocalPortrait.current) LocalPortraitGridColumns.current else LocalGridColumns.current,
        )
        (state as? SeerrSearchState.Error)?.let { e ->
            dev.jellystructure.ravilo.ui.components.LoadErrorState(
                e.kind, onRetry = { store.retry() }, takeFocus = false,
                primaryFocus = failureFR, onPrimaryUp = { scope.launch { runCatching { textFieldFR.requestFocus() } } },
            )
        }
        if (items.isNotEmpty()) {
            // R174 — server-configured items per row; portrait viewports use the smaller portrait count.
            val cols = if (LocalPortrait.current) LocalPortraitGridColumns.current else LocalGridColumns.current
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                state = gridState,
                modifier = Modifier
                    .focusRequester(gridFR)
                    .focusRestorer()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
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
                items(items.size, key = { i -> items[i].entry.tmdbId }) { i ->
                    val e = items[i]
                    RequestTile(
                        e = e,
                        onFocused = { focusedGridIdx = i; inGrid = true },
                        onSelect = { onEntrySelect(if (e.entry.mediaKind == MediaKind.SERIES) "tv" else "movie", e.entry.tmdbId) },
                    )
                }
            }
        }
    }
    // DEB-9812 (FR-2) — the bar every other page draws: brand · cast on a phone, the toolbar on a computer, the TV bar.
    SearchPageTopBar(topBar, barSearchFR, onDown = backToField, onSearch = onOpenSearch ?: backToField)
    }
}
