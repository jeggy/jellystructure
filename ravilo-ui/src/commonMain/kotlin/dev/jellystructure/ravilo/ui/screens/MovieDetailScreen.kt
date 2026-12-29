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
import dev.jellystructure.ravilo.ui.LocalTitlePageSection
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
    /** DEB-11525 (DEB-11501 FR-10) — play one of the film's extras; the caller opens the player. */
    onPlayExtra: (MovieDetail, dev.jellystructure.shared.tv.TvExtra) -> Unit = { _, _ -> },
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
                AppBar(navItems = raviloNavItems(), activeNav = LocalTitlePageSection.current, onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, takesReturn = false)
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
                onMarkFavoriteFromMore = { favorite ->
                    store.setFavorite(favorite) { MusicToasts.show(t(if (favorite) "toast.my_list_added" else "toast.my_list_removed", lang)) }
                },
                onContinueHidden = { hide ->
                    store.setContinueHidden(hide) { MusicToasts.show(t(if (hide) "toast.continue_removed" else "toast.continue_restored", lang)) }
                },
                onRelatedSelect = onRelatedSelect,
                onPlayExtra = onPlayExtra,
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
    /** DEB-11497 (FR-30) — My List from *More* on the tabbed layouts (the phone's button keeps [onMarkFavorite]): the write, then the note once saved. */
    onMarkFavoriteFromMore: (Boolean) -> Unit = onMarkFavorite,
    /** DEB-5840 (FR-6) — the `⋯` item: true takes the film out of Continue Watching, false puts it back. */
    onContinueHidden: (Boolean) -> Unit = {},
    onRelatedSelect: (MediaCard) -> Unit,
    onPlayExtra: (MovieDetail, dev.jellystructure.shared.tv.TvExtra) -> Unit = { _, _ -> },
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
    // DEB-9839 — every layout draws the page in tabs under a lean hero: the TV and the computer (DEB-10103), the phone in its own shape (DEB-10127, FR-18 to FR-20).
    if (drawsTitleTabs()) {
        MovieTabsLoaded(
            detail = detail, overlay = overlay, onPlay = onPlay, onMarkPlayed = onMarkPlayed, onMarkFavorite = onMarkFavorite, onMarkFavoriteFromMore = onMarkFavoriteFromMore,
            onContinueHidden = onContinueHidden, onRelatedSelect = onRelatedSelect, onPlayExtra = onPlayExtra, onCastSelect = onCastSelect, onGenreSelect = onGenreSelect,
            onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, onAnother = onAnother,
            anotherEntryFocus = anotherEntryFocus, onAnotherFocused = onAnotherFocused, returnTarget = returnTarget,
        )
        return
    }
    MoviePhoneLoaded(
        detail = detail, overlay = overlay, onPlay = onPlay, onMarkPlayed = onMarkPlayed, onMarkFavorite = onMarkFavorite,
        onContinueHidden = onContinueHidden, onRelatedSelect = onRelatedSelect, onPlayExtra = onPlayExtra, onCastSelect = onCastSelect, onGenreSelect = onGenreSelect,
        onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, onAnother = onAnother,
        anotherEntryFocus = anotherEntryFocus, onAnotherFocused = onAnotherFocused, returnTarget = returnTarget,
    )
}
