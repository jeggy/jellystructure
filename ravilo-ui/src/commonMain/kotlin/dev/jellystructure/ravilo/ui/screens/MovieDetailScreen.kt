package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.focus.EdgeBand
import dev.jellystructure.ravilo.ui.components.ArrowRow
import dev.jellystructure.ravilo.ui.theme.raviloItemSpacing
import dev.jellystructure.ravilo.ui.theme.raviloRowGap
import dev.jellystructure.ravilo.ui.theme.raviloRowHeadPadB
import dev.jellystructure.ravilo.ui.theme.raviloTrackPadV
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.FocusRequester
import dev.jellystructure.ravilo.ui.focus.requestFocusRetrying
import dev.jellystructure.ravilo.ui.focus.focusRestorerFromFirstTile
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.DetailMetaFlow
import dev.jellystructure.ravilo.ui.components.focusBleedScroll
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.components.AudioSubtitleFlagLine
import dev.jellystructure.ravilo.ui.components.ButtonStyle
import dev.jellystructure.ravilo.ui.components.CastCircle
import dev.jellystructure.ravilo.ui.components.CertBadge
import dev.jellystructure.ravilo.ui.components.DetailErrorState
import dev.jellystructure.ravilo.ui.components.DetailLoadingShell
import dev.jellystructure.ravilo.ui.components.DetailShellPage
import dev.jellystructure.ravilo.ui.components.DetailSynopsis
import dev.jellystructure.ravilo.ui.components.GenreChipRow
import dev.jellystructure.ravilo.ui.components.ImdbChip
import dev.jellystructure.ravilo.ui.components.DetailMoreControl
import dev.jellystructure.ravilo.ui.components.continueMoreItem
import dev.jellystructure.ravilo.ui.music.MusicToasts
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.components.TitleLogoOrText
import dev.jellystructure.ravilo.ui.components.TrailerOverlay
import dev.jellystructure.ravilo.ui.focus.reframeFromItsStart
import dev.jellystructure.ravilo.ui.focus.rememberEdgeBringIntoViewSpec
import dev.jellystructure.ravilo.ui.focus.restsAboveTvBottomEdge
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.components.castConnectedDeviceName
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.components.DetailHeroScrims
import dev.jellystructure.ravilo.ui.components.HeroPictureLayer
import dev.jellystructure.ravilo.ui.components.heroTextBlock
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalWindowWidth
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.downloads.DownloadControlLayout
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MovieDetail

@Composable
fun MovieDetailScreen(
    itemId: String,
    store: MovieDetailStore,
    /** DEB-5839 (FR-4) — the tile this page was opened from; the store holds it for the first load only. */
    card: MediaCard? = null,
    onBack: () -> Unit,
    // R181/R180: the whole detail (not just the card) so the caller can thread seriesId +
    // originalLanguage into Dest.Player for per-series remembered tracks + the "Dubbed" badge.
    onPlay: (MovieDetail) -> Unit,
    onRelatedSelect: (MediaCard) -> Unit,
    // R190 §A — OK on a cast/crew face; sourceTitle is this detail's own title (for the person
    // browse page's breadcrumb, FR-RV-PPL1-3). null = face stays inert (no call site opts in yet).
    onCastSelect: ((dev.jellystructure.shared.tv.Person, sourceTitle: String) -> Unit)? = null,
    // R221 §B — OK on a genre chip; sourceTitle is this detail's own title (matches onCastSelect's
    // shape). null = the chip stays inert (no call site opts in yet).
    onGenreSelect: ((genres: List<String>, sourceTitle: String) -> Unit)? = null,
    displayName: String = "",
    onNavSelect: (Int) -> Unit = {},
    onProfile: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    // DEB-3984 (FR-12) — set only on a page Surprise me opened: the SURPRISE kicker above the title, and *Another one* beside
    // Play asking for the next title (the caller replaces this page with it). Null = an ordinary detail page.
    onAnother: (() -> Unit)? = null,
    // DEB-4280 — true only for the page Another one just opened: the viewer was on that button, so it opens there (once —
    // [onAnotherFocused] spends the mark), and the next OK rolls again instead of starting the film. Otherwise Play.
    anotherEntryFocus: Boolean = false,
    onAnotherFocused: () -> Unit = {},
) {
    val colors = RaviloTheme.colors
    val lang = LocalLang.current   // DEB-5840 — the `⋯` item's toast
    LaunchedEffect(itemId) { store.load(itemId, card) }
    val state by store.state.collectAsState()
    val openingCard by store.openingCard.collectAsState()   // DEB-5839 (FR-4) — the tile's card, for the first load only
    // R84: phase-2 overlay — empty map until /api/tv/playstate returns after the catalog paint
    val overlay by store.playstateOverlay.collectAsState()
    // 309 (FR-309-3/-6) — 2 s on the page: the speed test, then the encode Play would start; leaving stops it.
    val prewarmId = (state as? MovieDetailState.Loaded)?.detail?.card?.id
    LaunchedEffect(prewarmId) { prewarmId?.let { store.prewarm.dwell(it) } }
    dev.jellystructure.ravilo.ui.components.PublishPagePlayTarget(prewarmId)   // R265 FR-R265-7a — the app bar's cast sheet starts it

    // DEB-2349 (FR-5) — the page fades in once over the loading shell; one from `DetailStore`'s cache does not.
    Box(modifier = Modifier.fillMaxSize().background(colors.background).fadeInOnLoad(loading = state is MovieDetailState.Loading)) {
        when (val s = state) {
            is MovieDetailState.Loading -> {
                DetailLoadingShell(card = openingCard, page = DetailShellPage.FILM)
                // DEB-5837 (FR-3) — the real app bar, drawn as when loaded.
                AppBar(navItems = raviloNavItems(), activeNav = -1, onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, takesReturn = false)
            }
            is MovieDetailState.Error -> DetailErrorState(kind = s.kind, onRetry = { store.retry() }, onBack = onBack)
            // DEB-6771 — a swap between two film pages (Back from a related title) reuses this slot; the page is rebuilt per title,
            // so its return target is read and its focus placed as on any other return.
            is MovieDetailState.Loaded -> key(s.detail.card.id) { MovieDetailLoaded(
                detail = s.detail,
                overlay = overlay,
                onBack = onBack,
                onPlay = onPlay,
                onMarkPlayed = { played -> store.setPlayed(played) },
                onMarkFavorite = { favorite -> store.setFavorite(favorite) },
                onContinueHidden = { hide ->
                    store.setContinueHidden(hide) { MusicToasts.show(t(if (hide) "toast.continue_removed" else "toast.continue_restored", lang)) }
                },
                onRelatedSelect = onRelatedSelect,
                onCastSelect = onCastSelect,
                onGenreSelect = onGenreSelect,
                returnTarget = store.returnTarget,
                displayName = displayName,
                onNavSelect = onNavSelect,
                onProfile = onProfile,
                onSearch = onSearch,
                onAnother = onAnother,
                anotherEntryFocus = anotherEntryFocus,
                onAnotherFocused = onAnotherFocused,
            ) }
        }
    }
}

@Composable
internal fun MovieDetailLoaded(
    detail: MovieDetail,
    overlay: Map<String, CardPlayState>,
    onBack: () -> Unit,
    onPlay: (MovieDetail) -> Unit,
    onMarkPlayed: (Boolean) -> Unit,
    onMarkFavorite: (Boolean) -> Unit,
    /** DEB-5840 (FR-6) — the `⋯` item: true takes the film out of Continue Watching, false puts it back. */
    onContinueHidden: (Boolean) -> Unit = {},
    onRelatedSelect: (MediaCard) -> Unit,
    onCastSelect: ((dev.jellystructure.shared.tv.Person, sourceTitle: String) -> Unit)?,
    onGenreSelect: ((genres: List<String>, sourceTitle: String) -> Unit)?,
    displayName: String,
    onNavSelect: (Int) -> Unit,
    onProfile: (() -> Unit)?,
    onSearch: (() -> Unit)?,
    onAnother: (() -> Unit)?,
    anotherEntryFocus: Boolean = false,
    onAnotherFocused: () -> Unit = {},
    returnTarget: DetailReturnTarget? = null,
) {
    // DEB-9839 (DEB-10103) — the TV and the computer draw the page in tabs under a lean hero; the phone keeps this body (its own round is DEB-10102).
    if (drawsTitleTabs()) {
        MovieTabsLoaded(
            detail = detail, overlay = overlay, onPlay = onPlay, onMarkPlayed = onMarkPlayed, onMarkFavorite = onMarkFavorite,
            onContinueHidden = onContinueHidden, onRelatedSelect = onRelatedSelect, onCastSelect = onCastSelect, onGenreSelect = onGenreSelect,
            onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, onAnother = onAnother,
            anotherEntryFocus = anotherEntryFocus, onAnotherFocused = onAnotherFocused, returnTarget = returnTarget,
        )
        return
    }
    val colors = RaviloTheme.colors
    val spaceGrotesk = SpaceGrotesk
    // R109: LazyColumn so the below-hero rails (cast, related) compose only when scrolled into view —
    // the full-bleed hero is item 0 and fills the viewport, so on open nothing below it composes
    // (supersedes R107's timed defer; the eager off-screen composition was the detail-open hitch).
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // DEB-4070 (DEB-3995 FR-1, FR-2, FR-8) — the phone's Download control, beside Play. Null on a TV, the web and the desktops, and on a
    // server whose config does not say `downloads`: the page then draws exactly what it drew before.
    val downloads = dev.jellystructure.ravilo.ui.downloads.LocalDownloads.current
    val downloadsAllowed = downloads?.allowed?.collectAsState()?.value != false
    val downloadPanel = if (downloads != null) dev.jellystructure.ravilo.ui.downloads.rememberTitleDownloadPanel(
        downloads,
        dev.jellystructure.ravilo.ui.downloads.DownloadTarget(itemId = detail.card.id, kind = "movie", title = detail.card.title, runtimeMinutes = detail.runtime),
        onPlay = { onPlay(detail) },
    ) else null
    val downloadWidth = if (downloadPanel != null) dev.jellystructure.ravilo.ui.downloads.rememberDownloadControlWidth() else null
    // DEB-4071 (FR-9, FR-10) — the Downloads page keeps *Watched* true to the server's word, read from this page (never a write).
    val playedHere = overlay[detail.card.id]?.played
    LaunchedEffect(downloads, detail.card.id, playedHere) { if (playedHere != null) downloads?.observe(detail.card.id, playedHere) }

    val playFR = remember { FocusRequester() }
    val genreFR = remember { FocusRequester() }   // R221 — first (lead) genre chip
    val synopsisFR = remember { FocusRequester() }   // R135
    val navBarFR = remember { FocusRequester() }
    val trailerFR = remember { FocusRequester() }   // R163
    var showTrailer by remember { mutableStateOf(false) }
    val anotherFR = remember { FocusRequester() }
    // DEB-5839 (FR-1) — the control a cast face, related title, genre chip or Play was opened from, read once as the page
    // is rebuilt on the way back. A requester per face and per related title lets Back land on that exact one.
    val returnFocus = remember(detail.card.id) { returnTarget?.take() }
    val castFRs = remember(detail.card.id) { detail.cast.associate { it.id to FocusRequester() } }
    val relatedFRs = remember(detail.card.id) { detail.related.associate { it.id to FocusRequester() } }
    // The rails' own scroll, held here so the return can bring the opened face or title on screen before it is focused.
    // DEB-9984 (DEB-9895 FR-4) — a page opened from this one and Back is the same visit, and this page is built again on
    // that Back: each rail's left tile and scroll wait in the store, read here (after the take above) and written as
    // the page goes away. A place whose tile the rail no longer holds is dropped, so that rail starts at its beginning.
    val rowsBack = remember(detail.card.id) {
        returnTarget?.rows()?.let { back ->
            RowPlaces(back.cast?.takeIf { p -> detail.cast.any { it.id == p.tileId } }, back.related?.takeIf { p -> detail.related.any { it.id == p.tileId } })
        }
    }
    val rowsLeft = remember(detail.card.id) { RowsLeft(rowsBack) }
    val castRowState = rememberLazyListState(rowsBack?.cast?.scroll?.index ?: 0, rowsBack?.cast?.scroll?.offset ?: 0)
    val relatedRowState = rememberLazyListState(rowsBack?.related?.scroll?.index ?: 0, rowsBack?.related?.scroll?.offset ?: 0)
    DisposableEffect(returnTarget, rowsLeft) {
        onDispose {
            returnTarget?.leaveRows(rowsLeft.places(
                ListScroll(castRowState.firstVisibleItemIndex, castRowState.firstVisibleItemScrollOffset),
                ListScroll(relatedRowState.firstVisibleItemIndex, relatedRowState.firstVisibleItemScrollOffset),
            ))
        }
    }
    // DEB-9895 (FR-1) — each rail's own requester: Up or Down into a rail not entered yet lands on its first tile.
    val castRowFR = remember { FocusRequester() }
    val relatedRowFR = remember { FocusRequester() }
    var keepScrollOnPlayFocus by remember { mutableStateOf(false) }   // R72's reframe stays out of a return's one focus
    var buttonsTookFocusOnce by remember { mutableStateOf(false) }   // DEB-10112: from the second time the buttons take focus, the reframe always runs
    fun park(focus: DetailReturnFocus) {
        returnTarget?.remember(focus, ListScroll(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset))
    }
    LaunchedEffect(Unit) {
        if (anotherEntryFocus && onAnother != null) {
            onAnotherFocused()
            runCatching { anotherFR.requestFocus() }.onFailure { runCatching { playFR.requestFocus() } }
            return@LaunchedEffect
        }
        val target = returnFocus?.let { (focus, at) ->
            when (focus) {
                DetailReturnFocus.Play -> playFR
                DetailReturnFocus.Genre -> genreFR.takeIf { detail.genres.isNotEmpty() }
                is DetailReturnFocus.Cast -> castFRs[focus.personId]
                is DetailReturnFocus.Related -> relatedFRs[focus.cardId]
            }?.let { it to at }
        }
        if (target == null) { requestFocusRetrying(scope, playFR); return@LaunchedEffect }
        // R350's sequence: the page to where it was, then the focus with the bounded retry — never a bare requestFocus.
        val (fr, at) = target
        runCatching { listState.scrollToItem(at.index, at.offset) }
        when (val f = returnFocus?.first) {
            is DetailReturnFocus.Cast -> detail.cast.indexOfFirst { it.id == f.personId }.takeIf { it >= 0 }?.let { i ->
                withFrameNanos { }
                runCatching { castRowState.scrollToItem(i) }
            }
            is DetailReturnFocus.Related -> detail.related.indexOfFirst { it.id == f.cardId }.takeIf { it >= 0 }?.let { i ->
                withFrameNanos { }
                runCatching { relatedRowState.scrollToItem(i) }
            }
            else -> {}
        }
        keepScrollOnPlayFocus = fr === playFR && (at.index > 0 || at.offset > 0)
        requestFocusRetrying(scope, fr)
    }

    // R223 FR-2: every path that sends focus to the nav bar from inside the hero must also guarantee the
    // list is at item 0 — never a bare navBarFR.requestFocus() that assumes it's already there. Bug fix
    // (found live-testing the identical structure on SeriesDetailScreen, on stue TV): a fast burst of Up
    // presses can land focus on the nav bar — an overlay outside the LazyColumn — while the list is stuck
    // mid-scroll, hiding the title and top of the backdrop with no further Up press able to fix it.
    // Reissuing scrollToItem(0) unconditionally on every call means the LAST Up event in any burst always
    // converges on the correct state, regardless of timing.
    val goToNavBar: () -> Unit = {
        scope.launch { runCatching { listState.scrollToItem(0) } }
        runCatching { navBarFR.requestFocus() }
    }

    // R79: appBarHeight + 24dp top inset so cast/related rows aren't hidden under the overlay bar.
    val detailBivSpec = rememberEdgeBringIntoViewSpec(EdgeBand.DETAIL)   // R367 — 84 · no band · 60
    // R109: boolean derivedStateOf (notifies only on threshold cross) — avoids recomposing on every
    // scroll frame, unlike the prior `scrollState.value > 0` read at composition scope.
    val appBarScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    // DEB-4270 (FR-15, FR-18) — the TV bar collapses once the page is past 24 dp.
    val barCollapsed by dev.jellystructure.ravilo.ui.components.rememberBarCollapsed(listState)

    val navItems = raviloNavItems()

    Box(Modifier.fillMaxSize()) {
        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides detailBivSpec) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            // Full-bleed hero: title · meta · synopsis · actions overlaid in the lower third.
            item(key = "hero", contentType = "hero") {
            // R295 (FR-R295-3) — the hero fills the LIST'S visible height, not the window's. The list sits
            // inside the safe-area insets, so a window-sized hero always overhung it by the system bars —
            // and by a different amount right after the landscape, bars-hidden player, which pushed Play
            // below the fold on a phone. On a TV (no insets) the two heights are the same number.
            Box(modifier = Modifier.fillMaxWidth().fillParentMaxHeight()) {
                val backdropUrl = detail.card.backdropUrl ?: detail.card.posterUrl
                val textBlock = remember { dev.jellystructure.ravilo.ui.components.HeroTextBlock() }
                HeroPictureLayer {   // DEB-9899 — the picture and its scrims are one layer on a TV
                    if (backdropUrl != null) {
                        RemoteImage(
                            url = backdropUrl,
                            contentDescription = null,
                            modifier = Modifier.matchParentSize(),
                            alignment = RaviloDimens.heroBackdropAlignment,
                        )
                    } else {
                        Box(modifier = Modifier.matchParentSize().background(colors.surfaceVariant))
                    }
                    DetailHeroScrims(textBlock)  // R257 (FR-R257-4) — tint + head band + floor, shared with Home's hero; DEB-5901: a light phone floor starts at the text
                }
                // R306 (FR-R306-1b) — the hero spans the page between nothing but its bottom padding: the
                // text keeps exactly its column (the inner Column below), and the action row takes the
                // page's width, as `.dactions` does in the mockup — on a TV every button is on screen.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(bottom = 44.dp)
                        .heroTextBlock(textBlock),
                ) {
                    Column(
                        modifier = Modifier
                            // R145: full width on a phone (the TV 60% column wastes a narrow screen and
                            // wraps/cuts the title, flags, synopsis and buttons); TV keeps the 60% column.
                            .fillMaxWidth(if (LocalCompact.current) 1f else 0.6f)
                            .padding(start = raviloHPad, end = raviloHPad),
                    ) {
                        if (onAnother != null) dev.jellystructure.ravilo.ui.components.SurpriseKicker()
                        // R130: clearlogo when it loads, else the title as readable text.
                        TitleLogoOrText(
                            logoUrl = detail.logoUrl, logoInk = detail.logoInk,
                            title = detail.card.title,
                            logoModifier = Modifier.height(80.dp).widthIn(max = 360.dp),
                        )
                        // R307 (FR-R307-2) — no genre when R221's genre row below already says it.
                        val runtimeText = if (detail.runtime > 0) str("up.runtime_min", mapOf("n" to detail.runtime.toString())) else null
                        val meta = remember(detail.card.year, runtimeText, detail.card.genre, detail.genres) {
                            listOfNotNull(
                                detail.card.year?.toString(),
                                runtimeText,
                                detail.card.genre.takeIf { detail.genres.isEmpty() },
                            ).joinToString(" · ")
                        }
                        if (meta.isNotEmpty() || detail.ratingBadge != null || detail.imdbRating != null) {
                            Spacer(Modifier.height(8.dp))
                            // R307 (FR-R307-1) — a flow, not a Row: on a phone a whole piece moves to the next
                            // line instead of the last one wrapping inside itself ("Watc / hed").
                            DetailMetaFlow {
                                if (meta.isNotEmpty()) Text(meta, color = colors.textSecondary, fontSize = 15.sp, maxLines = 1, softWrap = false)
                                // Phase 106/R153: server-resolved age-rating badge.
                                if (detail.ratingBadge != null) CertBadge(detail.ratingBadge)
                                // R164: server-pushed IMDb rating chip, after the certification badge.
                                if (detail.imdbRating != null) ImdbChip(detail.imdbRating, openable = true)   // R387
                                // R142: ✓ Watched chip when the movie is played.
                                if (overlay[detail.card.id]?.played == true) {
                                    Text(
                                        "✓ ${str("action.watched")}",
                                        color = colors.badgeWatched,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                        if (detail.genres.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            GenreChipRow(
                                genres = detail.genres,
                                onGenreSelect = onGenreSelect?.let { cb -> { values: List<String> -> park(DetailReturnFocus.Genre); cb(values, detail.card.title) } },
                                entryFocusRequester = genreFR,
                                onUp = goToNavBar,
                                onDown = { if (detail.synopsis != null) runCatching { synopsisFR.requestFocus() } else runCatching { playFR.requestFocus() } },
                            )
                        }
                        if (detail.audioLanguages.isNotEmpty() || detail.subtitleLanguages.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            AudioSubtitleFlagLine(detail.audioLanguages, detail.subtitleLanguages)  // R134: one line
                        }
                        detail.synopsis?.let {
                            Spacer(Modifier.height(10.dp))
                            DetailSynopsis(   // R135: focusable; SELECT expands the full text inline
                                text = it,
                                collapsedMaxLines = 3,
                                focusRequester = synopsisFR,
                                // R221: Up from synopsis reaches the genre row (its lead chip) when present,
                                // preserving the existing title → genres → synopsis → actions order.
                                onUp = { if (detail.genres.isNotEmpty()) runCatching { genreFR.requestFocus() } else goToNavBar() },
                                onDown = { runCatching { playFR.requestFocus() } },
                            )
                        }
                        // 309 (FR-309-10) — R222's "slow to start" line is gone: every play starts at once.
                    }
                    Spacer(Modifier.height(18.dp))
                    val phoneDownloadsRow = LocalHandset.current && downloadPanel != null && downloadWidth != null && downloadsAllowed
                    val phonePlayWidth = if (phoneDownloadsRow) DownloadControlLayout.playWidthDp(
                        (LocalWindowWidth.current - raviloHPad * 2).value, downloadWidth.value,
                    ).coerceAtLeast(0f).dp else 0.dp
                    val playTextMeasurer = rememberTextMeasurer()
                    Row(
                        // R72: scroll(UserInput) wins over bring-into-view (Default priority) so
                        // focusing Play/Resume reliably reframes the full backdrop.
                        modifier = Modifier
                            // R306 (FR-R306-1b) — the row spans the page between the gutters (on a TV every
                            // button fits and it never scrolls). The scroll stays for a narrow screen, where
                            // the buttons outgrow the width: every button keeps its natural size and D-pad
                            // focus brings the target into view. The gutter padding sits OUTSIDE the bleed
                            // (FR-R306-1), which reaches into it so a focused button's growth is never cut.
                            .padding(horizontal = raviloHPad)
                            .focusBleedScroll(rememberScrollState())
                            .onFocusChanged {
                                // R72: focusing Play/Resume reframes the full backdrop. R115: only when the
                                // hero is actually scrolled — on open the list is already at the top (offset 0),
                                // so skip the competing scroll(UserInput) that otherwise fights bring-into-view
                                // mid-transition (the open transition was the jankiest pass on-device).
                                // DEB-9981: scrolled is the hero partly off screen or, under an About section, wholly.
                                // DEB-10112: and always from the second time the buttons take focus. A burst of Down and Up can
                                // take focus back while the row's own bring-into-view is still in flight, with the offset
                                // read here still 0; the buttons are on screen so they ask for nothing, the animation
                                // runs on and leaves the page part-way. The reframe on a page at its start is a no-op
                                // that still cancels the animation, and it can't fight the open: that is the first focus.
                                val again = buttonsTookFocusOnce
                                if (it.hasFocus) buttonsTookFocusOnce = true
                                if (it.hasFocus && keepScrollOnPlayFocus) keepScrollOnPlayFocus = false
                                else if (it.hasFocus && (again || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) scope.launch {
                                    listState.reframeFromItsStart()
                                }
                            }
                            // R79/R135: UP from actions → the focusable synopsis if present, else the AppBar.
                            .onKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                    when {
                                        detail.synopsis != null -> runCatching { synopsisFR.requestFocus() }
                                        detail.genres.isNotEmpty() -> runCatching { genreFR.requestFocus() }
                                        else -> goToNavBar()
                                    }
                                    true
                                } else false
                            },
                        horizontalArrangement = Arrangement.spacedBy(if (phoneDownloadsRow) DownloadControlLayout.GAP_DP.dp else 12.dp),
                    ) {
                        // R84: phase-2 overlay drives Play/Resume label; safe to press before it arrives
                        val ps = overlay[detail.card.id]
                        val played = ps?.played == true
                        val isResume = ps != null && ps.resumeMs > 0 && !ps.played
                        val runtimeMs = detail.runtime.toLong() * 60_000L
                        val minsLeft = if (isResume && ps != null && runtimeMs > 0)
                            ((runtimeMs - ps.resumeMs) / 60_000L).toInt() else 0
                        // R245 (FR-R245-4) — while connected, the primary action casts and says so.
                        val castDevice = castConnectedDeviceName()
                        val playLabel = when {
                            castDevice != null -> str("cast.play_on", mapOf("device" to castDevice))
                            played -> str("action.play_again")          // R142
                            // Bug fix: detail.runtime is the item's metadata runtime (whole minutes,
                            // e.g. from TMDB/NFO) which can understate the actual media file's duration
                            // — when it does, minsLeft goes negative ("Resume · -1 min left"). The
                            // metadata is untrustworthy here, not the resume position, so drop the
                            // estimate rather than show a nonsensical or fabricated number.
                            isResume && minsLeft > 0 -> str(
                                "action.resume_mins_left",
                                mapOf("resume" to str("action.resume"), "n" to minsLeft.toString()),
                            )
                            isResume -> str("action.resume")
                            else -> str("action.play")
                        }
                        val shortResume = str("action.resume")
                        val playFont = Sora
                        val playDensity = LocalDensity.current
                        val shownPlayLabel = if (phoneDownloadsRow && isResume && castDevice == null && !played) DownloadControlLayout.resumeLabel(
                            playLabel, shortResume, phonePlayWidth.value,
                        ) { label -> with(playDensity) {
                            playTextMeasurer.measure(label, TextStyle(fontFamily = playFont, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)).size.width.toDp().value
                        } } else playLabel
                        // Fixed min-width: sized for the longest "Resume · NN min left" label so
                        // swapping Play→Resume never shifts the adjacent buttons (no-flicker rule).
                        RaviloButton(
                            label = shownPlayLabel,
                            focusRequester = playFR,
                            style = ButtonStyle.PRIMARY,
                            modifier = (if (phoneDownloadsRow) Modifier.width(phonePlayWidth) else Modifier.widthIn(min = 200.dp)).testTag("movie-play"),
                            onSelect = { park(DetailReturnFocus.Play); onPlay(detail) },
                        )
                        // DEB-4070 (FR-8, amended) — Play · Download · My List: the control has one fixed width per language, so Play never moves.
                        if (downloadPanel != null && downloadWidth != null && downloadsAllowed) downloadPanel.Control(downloadWidth, Modifier.testTag("movie-download"))
                        val favorite = ps?.favorite == true
                        if (phoneDownloadsRow) dev.jellystructure.ravilo.ui.downloads.MyListIconButton(
                            favorite, str("nav.my_list"), onClick = { onMarkFavorite(!favorite) }, modifier = Modifier.testTag("movie-my-list"),
                        )
                        // DEB-3984 (FR-12) — Surprise me's next title; this page is replaced, so one Back still leaves the run.
                        if (!phoneDownloadsRow && onAnother != null) RaviloButton(
                            label = str("detail.another"),
                            focusRequester = anotherFR,
                            style = ButtonStyle.GHOST,
                            modifier = Modifier.widthIn(min = 150.dp),
                            onSelect = onAnother,
                        )
                        // R142: mark played / unplayed write-through. Re-renders from the server-returned state.
                        RaviloButton(
                            label = if (played) "✓ ${str("action.watched")}" else str("action.mark_watched"),
                            style = ButtonStyle.GHOST,
                            onSelect = { onMarkPlayed(!played) },
                        )
                        // Bug fix: this button had no `onSelect` at all -- pressing OK did nothing, and
                        // there was no backend call anywhere to add/remove a Jellyfin favorite (only a
                        // read path existed, for the My List browse grid's own filter). Now a real
                        // write-through toggle, same pattern as Mark Watched just above.
                        if (!phoneDownloadsRow && downloadPanel != null) {
                            // FR-8 (amended) — My List becomes a 44 dp icon; its label stays as the accessibility description.
                            dev.jellystructure.ravilo.ui.downloads.MyListIconButton(favorite, str("nav.my_list"), onClick = { onMarkFavorite(!favorite) })
                        } else if (!phoneDownloadsRow) RaviloButton(
                            label = if (favorite) "− ${str("nav.my_list")}" else "+ ${str("nav.my_list")}",
                            style = ButtonStyle.GHOST,
                            onSelect = { onMarkFavorite(!favorite) },
                        )
                        // R163: only when Phase 130 ingested a usable trailer — never a dead affordance.
                        if (detail.trailer != null) {
                            // Bug fix: with no minimum width this button intermittently measured to a
                            // ~0-width label (collapsing the whole pill into a tiny near-square sliver,
                            // completely unreadable) — same defensive fix already applied to Play above.
                            RaviloButton(
                                label = "▷ ${str("action.trailer")}",
                                focusRequester = trailerFR,
                                style = ButtonStyle.GHOST,
                                modifier = Modifier.widthIn(min = 130.dp),
                                onSelect = { showTrailer = true },
                            )
                        }
                        if (phoneDownloadsRow && onAnother != null) RaviloButton(
                            label = str("detail.another"),
                            focusRequester = anotherFR,
                            style = ButtonStyle.GHOST,
                            modifier = Modifier.widthIn(min = 150.dp),
                            onSelect = onAnother,
                        )
                        // DEB-5840 (FR-6) — the last control: absent unless the title is in the viewer's Continue Watching or hidden from it.
                        DetailMoreControl(continueMoreItem(ps), onSelect = { onContinueHidden(it.hide) }, testTagPrefix = "movie-more")
                    }
                    // DEB-4070 — why a download is waiting or failed (FR-6, FR-7), or that this viewer may not download (FR-2).
                    if (downloadPanel != null) {
                        if (!downloadsAllowed) Text(str("download.not_allowed"), color = colors.textSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = raviloHPad).padding(top = 8.dp))
                        else downloadPanel.StatusLine(Modifier.padding(horizontal = raviloHPad).padding(top = 8.dp))
                    }
                }
            }
            } // item: hero

            // Cast row — its own lazy item, so it composes only when scrolled into view (R109).
            // R325 (FR-R325-1) — the About section: after the synopsis, before the cast.
            detail.about?.let { about ->
                item(key = "about", contentType = "row") { dev.jellystructure.ravilo.ui.components.AboutSection(about, series = false, twoColumns = !LocalCompact.current) }
            }
            if (detail.cast.isNotEmpty()) item(key = "cast", contentType = "row") {
                Column {
                    Spacer(Modifier.height(raviloRowGap))
                    Text(str("detail.cast"), color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        fontFamily = spaceGrotesk, letterSpacing = (-0.3).sp,
                        modifier = Modifier.padding(horizontal = raviloHPad))
                    Spacer(Modifier.height(raviloRowHeadPadB))
                    val castShown = detail.cast.distinctPeople()
                    ArrowRow(
                        modifier = Modifier.focusRestorerFromFirstTile(castRowFR, leftTile = { rowsLeft.cast?.let { castFRs[it] } }).restsAboveTvBottomEdge(raviloTrackPadV),   // DEB-9891 (FR-R367-4)
                        state = castRowState,
                        contentPadding = PaddingValues(horizontal = raviloHPad, vertical = raviloTrackPadV),
                        horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                    ) {
                        items(castShown.size, key = { i -> castShown[i].id }, contentType = { "tile" }) { i ->
                            val person = castShown[i]
                            CastCircle(person = person, focusRequester = castFRs[person.id], onFocused = { rowsLeft.cast = person.id }, onSelect = onCastSelect?.let { { park(DetailReturnFocus.Cast(person.id)); it(person, detail.card.title) } })
                        }
                    }
                }
            }

            // More Like This — own lazy item.
            if (detail.related.isNotEmpty()) item(key = "related", contentType = "row") {
                Column {
                    Spacer(Modifier.height(raviloRowGap))
                    Text(str("section.related"), color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        fontFamily = spaceGrotesk, letterSpacing = (-0.3).sp,
                        modifier = Modifier.padding(horizontal = raviloHPad))
                    Spacer(Modifier.height(raviloRowHeadPadB))
                    ArrowRow(
                        modifier = Modifier.focusRestorerFromFirstTile(relatedRowFR, leftTile = { rowsLeft.related?.let { relatedFRs[it] } }).restsAboveTvBottomEdge(raviloTrackPadV),   // DEB-9891 (FR-R367-4)
                        state = relatedRowState,
                        contentPadding = PaddingValues(horizontal = raviloHPad, vertical = raviloTrackPadV),
                        horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                    ) {
                        items(detail.related.size, key = { i -> detail.related[i].id }, contentType = { "tile" }) { i ->
                            val card = detail.related[i]
                            Tile(
                                title = card.title,
                                posterUrl = card.posterUrl,
                                watched = card.watched,
                                upcomingLabel = card.upcomingEpisode,
                                upcomingAirUtc = card.upcomingAirUtc,
                                qualityBadge = card.qualityBadge,   // R325
                                downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(card.id),   // DEB-4071 (FR-8)
                                focusRequester = relatedFRs[card.id],
                                onFocused = { rowsLeft.related = card.id },   // DEB-9984 (DEB-9895 FR-4)
                                onSelect = { park(DetailReturnFocus.Related(card.id)); onRelatedSelect(card) },
                            )
                        }
                    }
                }
            }
            item(key = "tail", contentType = "tail") { Spacer(Modifier.height(48.dp)) }
        }
        } // CompositionLocalProvider

        // R79: AppBar overlay — last child of the Box so it renders over the scroll content.
        AppBar(
            navItems = navItems,
            activeNav = -1,
            onNavSelect = onNavSelect,
            navFR = navBarFR,
            // Bug fix: playFR.requestFocus() used to be called directly here — if the list had been
            // scrolled down into cast/related, the hero (lazy item 0) was disposed and requestFocus()
            // threw, silently swallowed, stranding focus in the nav bar (D-pad Down did nothing). Same
            // root cause + fix as HomeScreen's AppBar.onDown. Scroll to the top first so the hero is
            // back in composition before focusing it.
            onDown = { scope.launch { runCatching { listState.scrollToItem(0) }; runCatching { playFR.requestFocus() } } },
            onProfile = onProfile,
            onSearch = onSearch,
            scrolled = appBarScrolled,
            collapsed = barCollapsed,
        )

        // DEB-4070 — the quality sheet, the control's menu and the delete confirm: page-level overlays, over the AppBar too.
        downloadPanel?.Overlays()

        // R163: fullscreen embedded trailer, last child so it paints over the AppBar too.
        // Cross-module `val` properties (detail.trailer is declared in :shared) aren't smart-cast —
        // bind to a local val first.
        val trailer = detail.trailer
        if (showTrailer && trailer != null) {
            TrailerOverlay(
                trailer = trailer,
                title = detail.card.title,
                onClose = { showTrailer = false; runCatching { trailerFR.requestFocus() } },
            )
        }
    }
}
