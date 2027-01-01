package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.LocalTitlePageSection
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.components.ButtonStyle
import dev.jellystructure.ravilo.ui.components.CastCircle
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.components.TitleFlagsLine
import dev.jellystructure.ravilo.ui.components.TitleLogoOrText
import dev.jellystructure.ravilo.ui.components.TrailerOverlay
import dev.jellystructure.ravilo.ui.components.castConnectedDeviceName
import dev.jellystructure.ravilo.ui.components.continueMoreItem
import dev.jellystructure.ravilo.ui.focus.focusRestorerFromFirstTile
import dev.jellystructure.ravilo.ui.focus.requestFocusRetrying
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.shared.tv.subtitleEntriesOf
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.TvExtra

/**
 * DEB-9839 (DEB-10103) — the film page on the TV and the computer: the lean hero (no genres, flags, watched chip or *Watched* button),
 * then *More Like This · Cast & Crew · Details*, one tab's content at a time. The phone keeps [MovieDetailLoaded]'s own body.
 */
@Composable
internal fun MovieTabsLoaded(
    detail: MovieDetail,
    overlay: Map<String, CardPlayState>,
    onPlay: (MovieDetail) -> Unit,
    onMarkPlayed: (Boolean) -> Unit,
    onMarkFavorite: (Boolean) -> Unit,
    /** DEB-11497 (FR-30) — My List from *More*: the same write, then the *Added to / Removed from My List* note once it is saved. */
    onMarkFavoriteFromMore: (Boolean) -> Unit = onMarkFavorite,
    onContinueHidden: (Boolean) -> Unit,
    onRelatedSelect: (MediaCard) -> Unit,
    /** DEB-11525 (DEB-11501 FR-10) — OK on an extra's card: it plays in the normal player and Back returns here with that card focused. */
    onPlayExtra: (MovieDetail, TvExtra) -> Unit = { _, _ -> },
    onCastSelect: ((dev.jellystructure.shared.tv.Person, sourceTitle: String) -> Unit)?,
    onGenreSelect: ((genres: List<String>, sourceTitle: String) -> Unit)?,
    onNavSelect: (Int) -> Unit,
    onProfile: (() -> Unit)?,
    onSearch: (() -> Unit)?,
    onAnother: (() -> Unit)?,
    anotherEntryFocus: Boolean,
    onAnotherFocused: () -> Unit,
    returnTarget: DetailReturnTarget?,
) {
    val colors = dev.jellystructure.ravilo.ui.theme.RaviloTheme.colors
    val scope = rememberCoroutineScope()
    val anchor = remember { PanelAnchor() }
    val returnFocus = remember(detail.card.id) { returnTarget?.take() }

    val tabFRs = remember { TitleTab.entries.associateWith { FocusRequester() } }
    val playFR = remember { FocusRequester() }
    val anotherFR = remember { FocusRequester() }
    val trailerFR = remember { FocusRequester() }
    val moreFR = remember { FocusRequester() }
    val navBarFR = remember { FocusRequester() }
    val genreFR = remember { FocusRequester() }
    var lastButton by remember { mutableStateOf(playFR) }
    val castFRs = remember(detail.card.id, detail.cast.map { it.id }) { detail.cast.associate { it.id to FocusRequester() } }
    val relatedFRs = remember(detail.card.id, detail.related.map { it.id }) { detail.related.associate { it.id to FocusRequester() } }
    val extraFRs = remember(detail.card.id, detail.extras.map { it.id }) { detail.extras.associate { it.id to FocusRequester() } }
    val collections = remember(detail.collections) { shownCollections(detail.collections) }   // DEB-11815 (DEB-11800 FR-4)
    val collectionFRs = remember(detail.card.id, collections) { collectionRequesters(collections) }
    val extraSections = rememberExtraSections(detail.extras, seriesName = null, seasons = null)
    val rowsBack = remember(detail.card.id) {
        returnTarget?.rows()?.let { back ->
            RowPlaces(back.cast?.takeIf { p -> detail.cast.any { it.id == p.tileId } }, back.related?.takeIf { p -> detail.related.any { it.id == p.tileId } })
        }
    }
    val rowsLeft = remember(detail.card.id) { RowsLeft(rowsBack) }
    // FR-24 — the two grids scroll inside the tab's window and open at its top; what is held for the way back is which item had focus.
    DisposableEffect(returnTarget, rowsLeft) {
        onDispose { returnTarget?.leaveRows(rowsLeft.places(ListScroll(0, 0), ListScroll(0, 0))) }
    }
    fun park(focus: DetailReturnFocus) { returnTarget?.remember(focus, ListScroll(0, 0)) }

    // ── the tabs ──
    val flagsAny = detail.audioLanguages.isNotEmpty() || detail.subtitleLanguages.isNotEmpty()
    val aboutAny = detail.about?.let { dev.jellystructure.ravilo.ui.components.aboutRows(it, false).isNotEmpty() } == true
    var synopsisCut by remember(detail.card.id) { mutableStateOf(false) }
    val hasDetails = detail.genres.isNotEmpty() || flagsAny || aboutAny || synopsisCut
    val tabs = titleTabs(series = false, hasRelated = detail.related.isNotEmpty(), hasCast = detail.cast.isNotEmpty(), hasDetails = hasDetails, hasExtras = detail.extras.isNotEmpty(), hasCollection = collections.isNotEmpty())
    var openTabState by remember(detail.card.id) {
        mutableStateOf(
            when (returnFocus?.first) {
                is DetailReturnFocus.Cast -> TitleTab.CAST
                is DetailReturnFocus.Related -> TitleTab.RELATED
                is DetailReturnFocus.Extra -> TitleTab.EXTRAS
                is DetailReturnFocus.Collection -> TitleTab.COLLECTION
                DetailReturnFocus.Genre -> TitleTab.DETAILS
                else -> null
            },
        )
    }
    val openTab = openTabState?.takeIf { it in tabs } ?: tabs.firstOrNull()
    val detailsPaging = rememberDetailsPaging(openTab)   // DEB-10668 (FR-9)
    // FR-24 — Down from a tab enters its grid on the first item (DEB-9984's *the tile the row was left on* is superseded; Back from a title still lands on the item it left).
    val enterGrid: (FocusRequester?) -> Unit = { first -> first?.let { requestFocusRetrying(scope, it) } }
    val castShown = remember(detail.cast) { detail.cast.distinctPeople() }
    val focusOpenTab: () -> Unit = { openTab?.let { runCatching { tabFRs.getValue(it).requestFocus() } } }

    var moreOpen by remember { mutableStateOf(false) }
    var showTrailer by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (anotherEntryFocus && onAnother != null) {
            onAnotherFocused()
            requestFocusRetrying(scope, anotherFR)
            return@LaunchedEffect
        }
        when (val f = returnFocus?.first) {
            is DetailReturnFocus.Cast -> requestFocusRetrying(scope, castFRs[f.personId] ?: playFR)
            is DetailReturnFocus.Related -> requestFocusRetrying(scope, relatedFRs[f.cardId] ?: playFR)
            is DetailReturnFocus.Extra -> requestFocusRetrying(scope, extraFRs[f.extraId] ?: playFR)   // DEB-11525 (FR-10)
            is DetailReturnFocus.Collection -> requestFocusRetrying(scope, collectionFRs[collectionTileKey(f.collectionId, f.cardId)] ?: playFR)   // DEB-11815 (FR-4)
            DetailReturnFocus.Genre -> requestFocusRetrying(scope, if (detail.genres.isNotEmpty()) genreFR else playFR)
            else -> requestFocusRetrying(scope, playFR)
        }
    }

    // ── the buttons ──
    val ps = overlay[detail.card.id]
    val played = ps?.played == true
    val isResume = ps != null && ps.resumeMs > 0 && !ps.played
    val runtimeMs = detail.runtime.toLong() * 60_000L
    // FR-4 — the runtime × (1 − progress), rounded up (the series' rule); a runtime the file outruns leaves no estimate (it never reads a negative).
    val minsLeft = if (isResume && ps != null && runtimeMs > 0) (minutesLeft(detail.runtime, ps.resumeMs.toFloat() / runtimeMs) ?: 0) else 0
    val castDevice = castConnectedDeviceName()
    val playLabel = when {
        castDevice != null -> str("cast.play_on", mapOf("device" to castDevice))
        played -> str("action.play_again")
        isResume && minsLeft > 0 -> str("action.resume_mins_left", mapOf("resume" to str("action.resume"), "n" to minsLeft.toString()))
        isResume -> str("action.resume")
        else -> str("action.play")
    }
    val progress = if (isResume && ps != null && runtimeMs > 0 && castDevice == null) (ps.resumeMs.toFloat() / runtimeMs).coerceIn(0f, 1f) else null
    val favorite = ps?.favorite == true
    val moreItem = continueMoreItem(ps)
    // FR-4, FR-30 — a film's More holds My List first, then Mark Watched / Unwatched, and the Continue Watching item when the playstate gives one.
    val moreRows = buildList {
        add(MoreRow(TitleTabsTags.MORE_MY_LIST, if (favorite) "✓ ${str("detail.in_my_list")}" else "+ ${str("nav.my_list")}") { moreOpen = false; onMarkFavoriteFromMore(!favorite) })
        add(MoreRow(TitleTabsTags.MORE_MARK, if (played) str("action.mark_unwatched") else str("action.mark_watched")) { moreOpen = false; onMarkPlayed(!played) })
        moreItem?.let { item -> add(MoreRow(TitleTabsTags.MORE_CONTINUE, str(item.labelKey)) { moreOpen = false; onContinueHidden(item.hide) }) }
    }
    // FR-6, FR-9 — focus goes back to More when its panel CLOSES; first composition is not a close, or More would take the page's opening
    // focus (Play, or the card just played) whenever it is already laid out by the time this runs.
    var moreWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(moreOpen) {
        if (moreOpen) moreWasOpen = true
        else if (moreWasOpen) { moreWasOpen = false; if (anchor.control != null) runCatching { moreFR.requestFocus() } }
    }
    val moreWord = str("action.more")

    val navItems = raviloNavItems()
    CompositionLocalProvider(LocalCollectionCount provides collections.size) {
    TitleTabsPage(
        backdropUrl = detail.card.backdropUrl ?: detail.card.posterUrl,
        topBar = { m ->
            Box(m) {
                AppBar(navItems = navItems, activeNav = LocalTitlePageSection.current, onNavSelect = onNavSelect, navFR = navBarFR, onDown = { requestFocusRetrying(scope, playFR) }, onProfile = onProfile, onSearch = onSearch)
            }
        },
        band = {
            TitleLogoOrText(logoUrl = detail.logoUrl, logoInk = detail.logoInk, title = detail.card.title, logoModifier = Modifier.height(36.dp).widthIn(max = 220.dp))
            TitleMeta(detail.card.year, detail.ratingBadge, detail.imdbRating, runtimeLabel(detail.runtime), detail.card.qualityBadge)
        },
        heroText = {
            if (onAnother != null) dev.jellystructure.ravilo.ui.components.SurpriseKicker()
            TitleLogoOrText(logoUrl = detail.logoUrl, logoInk = detail.logoInk, title = detail.card.title, logoModifier = Modifier.height(80.dp).widthIn(max = 360.dp))
            Spacer(Modifier.height(8.dp))
            TitleMeta(detail.card.year, detail.ratingBadge, detail.imdbRating, runtimeLabel(detail.runtime), detail.card.qualityBadge)
            // FR-22 — the flags line, directly under the meta line; the folded band above does not carry it.
            if (flagsAny) TitleFlagsLine(detail.audioLanguages, detail.subtitleLanguages, Modifier.padding(top = 10.dp).testTag(TitleTabsTags.FLAGS))
            detail.synopsis?.let { Spacer(Modifier.height(10.dp)); TitleSynopsis(it) { cut -> synopsisCut = cut } }
        },
        buttons = {
            val toTabs: () -> Unit = { focusOpenTab() }
            val toBar: () -> Unit = { runCatching { navBarFR.requestFocus() } }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RaviloButton(
                    label = playLabel, focusRequester = playFR, style = ButtonStyle.PRIMARY, progress = progress,
                    modifier = Modifier.widthIn(min = 200.dp).testTag("movie-play"), standsOnPicture = true, growOriginX = 0f,
                    onFocused = { lastButton = playFR }, onUp = toBar, onDown = toTabs,
                    onSelect = { park(DetailReturnFocus.Play); onPlay(detail) },
                )
                if (onAnother != null) RaviloButton(
                    label = str("detail.another"), focusRequester = anotherFR, style = ButtonStyle.GHOST, modifier = Modifier.widthIn(min = 150.dp), standsOnPicture = true,
                    onFocused = { lastButton = anotherFR }, onUp = toBar, onDown = toTabs, onSelect = onAnother,
                )
                if (detail.trailer != null) RaviloButton(
                    label = str("action.trailer"), focusRequester = trailerFR, style = ButtonStyle.GHOST,
                    // DEB-11583 (FR-R315-10) — drawn, not typed: the web's fallback ▷ has a taller line box and made this button 58 px beside 44 px ones.
                    leading = { tint -> dev.jellystructure.ravilo.ui.components.PlayOutlineGlyph(tint, 16.dp) },
                    modifier = Modifier.widthIn(min = 130.dp).testTag(TitleTabsTags.TRAILER), standsOnPicture = true,
                    onFocused = { lastButton = trailerFR }, onUp = toBar, onDown = toTabs, onSelect = { showTrailer = true },
                )
                RaviloButton(
                    label = moreWord, focusRequester = moreFR, style = ButtonStyle.GHOST,
                    leading = { tint -> dev.jellystructure.ravilo.ui.components.DotsGlyph(tint, 16.dp) },
                    modifier = Modifier.widthIn(min = 120.dp).anchoredTo(anchor).testTag(TitleTabsTags.MORE).semantics { contentDescription = moreWord }, standsOnPicture = true,
                    onFocused = { lastButton = moreFR }, onUp = toBar, onDown = toTabs, onSelect = { moreOpen = true },
                )
            }
        },
        below = {
            if (openTab != null) {
                TitleTabRow(
                    tabs = tabs, open = openTab, onOpen = { openTabState = it }, requesters = tabFRs,
                    onUp = { if (openTab != TitleTab.DETAILS || !detailsPaging.up()) runCatching { lastButton.requestFocus() } },
                    onDown = {
                        when (openTab) {
                            TitleTab.RELATED -> enterGrid(detail.related.firstOrNull()?.let { relatedFRs[it.id] })
                            TitleTab.CAST -> enterGrid(castShown.firstOrNull()?.let { castFRs[it.id] })
                            TitleTab.DETAILS -> if (detail.genres.isNotEmpty()) runCatching { genreFR.requestFocus() } else detailsPaging.down()
                            TitleTab.EXTRAS -> enterGrid(detail.extras.firstOrNull()?.let { extraFRs[it.id] })
                            TitleTab.COLLECTION -> enterGrid(collections.firstOrNull()?.items?.firstOrNull()?.let { collectionFRs[collectionTileKey(collections.first().id, it.id)] })
                            TitleTab.EPISODES -> {}
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                TitleTabSlide(openTab, tabs) { shown ->
                    when (shown) {
                        TitleTab.RELATED -> RelatedGrid(
                            related = detail.related, requesters = relatedFRs, onUp = focusOpenTab, window = LocalTitleBodyHeight.current,
                            onFocused = { rowsLeft.related = it.id },
                            onSelect = { card -> park(DetailReturnFocus.Related(card.id)); onRelatedSelect(card) },
                        )
                        TitleTab.CAST -> CastGrid(
                            people = castShown, requesters = castFRs, onUp = focusOpenTab, window = LocalTitleBodyHeight.current,
                            onFocused = { rowsLeft.cast = it.id },
                            onSelect = onCastSelect?.let { cb -> { person -> park(DetailReturnFocus.Cast(person.id)); cb(person, detail.card.title) } },
                        )
                        TitleTab.DETAILS -> DetailsTab(
                            synopsis = detail.synopsis.takeIf { synopsisCut },
                            genres = detail.genres, audio = detail.audioLanguages, subtitles = subtitleEntriesOf(detail.subtitleVariants, detail.subtitleLanguages),
                            watchedLine = null, about = detail.about, series = false, genreFR = genreFR, paging = detailsPaging, onUp = focusOpenTab,
                            onGenre = onGenreSelect?.let { cb -> { values: List<String> -> park(DetailReturnFocus.Genre); cb(values, detail.card.title) } },
                        )
                        TitleTab.EXTRAS -> ExtrasTab(
                            sections = extraSections, requesters = extraFRs, onUp = focusOpenTab, window = LocalTitleBodyHeight.current,
                            onFocused = {},
                            onSelect = { extra -> park(DetailReturnFocus.Extra(extra.id)); onPlayExtra(detail, extra) },
                        )
                        TitleTab.COLLECTION -> CollectionTab(
                            collections = collections, openedId = detail.card.id, requesters = collectionFRs, onUp = focusOpenTab, window = LocalTitleBodyHeight.current,
                            onThisTitle = { runCatching { playFR.requestFocus() } },   // FR-3 — OK on the opened title takes focus back to the primary button
                            onFocused = { _, _ -> },
                            onSelect = { collection, card -> park(DetailReturnFocus.Collection(collection.id, card.id)); onRelatedSelect(card) },
                        )
                        TitleTab.EPISODES -> {}
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        },
        anchor = anchor,
        overlay = {
            if (moreOpen) MorePanel(moreRows, anchor, scope) { moreOpen = false }
            val trailer = detail.trailer
            if (showTrailer && trailer != null) TrailerOverlay(trailer = trailer, title = detail.card.title, onClose = { showTrailer = false; runCatching { trailerFR.requestFocus() } })
        },
    )
    }
}
