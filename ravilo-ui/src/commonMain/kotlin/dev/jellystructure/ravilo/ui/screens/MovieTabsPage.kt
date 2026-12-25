package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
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
    onContinueHidden: (Boolean) -> Unit,
    onRelatedSelect: (MediaCard) -> Unit,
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
    val myListFR = remember { FocusRequester() }
    val trailerFR = remember { FocusRequester() }
    val moreFR = remember { FocusRequester() }
    val navBarFR = remember { FocusRequester() }
    val genreFR = remember { FocusRequester() }
    val castRowFR = remember { FocusRequester() }
    val relatedRowFR = remember { FocusRequester() }
    var lastButton by remember { mutableStateOf(playFR) }
    val castFRs = remember(detail.card.id) { detail.cast.associate { it.id to FocusRequester() } }
    val relatedFRs = remember(detail.card.id) { detail.related.associate { it.id to FocusRequester() } }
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
    fun park(focus: DetailReturnFocus) { returnTarget?.remember(focus, ListScroll(0, 0)) }

    // ── the tabs ──
    val flagsAny = detail.audioLanguages.isNotEmpty() || detail.subtitleLanguages.isNotEmpty()
    val aboutAny = detail.about?.let { dev.jellystructure.ravilo.ui.components.aboutRows(it, false).isNotEmpty() } == true
    var synopsisCut by remember(detail.card.id) { mutableStateOf(false) }
    val hasDetails = detail.genres.isNotEmpty() || flagsAny || aboutAny || synopsisCut
    val tabs = titleTabs(series = false, hasRelated = detail.related.isNotEmpty(), hasCast = detail.cast.isNotEmpty(), hasDetails = hasDetails)
    var openTabState by remember(detail.card.id) {
        mutableStateOf(
            when (returnFocus?.first) {
                is DetailReturnFocus.Cast -> TitleTab.CAST
                is DetailReturnFocus.Related -> TitleTab.RELATED
                DetailReturnFocus.Genre -> TitleTab.DETAILS
                else -> null
            },
        )
    }
    val openTab = openTabState?.takeIf { it in tabs } ?: tabs.firstOrNull()
    val detailsPaging = rememberDetailsPaging(openTab)   // DEB-10668 (FR-9)
    // DEB-9984 (DEB-9895 FR-4) — Down from a tab enters its row on the tile the row was left on, else at its first tile; a tab's row is gone
    // while another tab is open, so the left tile is asked for by name (the row's scroll is held above, and the tile is composed there).
    val enterRow: (FocusRequester?, FocusRequester) -> Unit = { left, row -> if (left != null) requestFocusRetrying(scope, left) else runCatching { row.requestFocus() } }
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
            is DetailReturnFocus.Cast -> {
                detail.cast.distinctPeople().indexOfFirst { it.id == f.personId }.takeIf { it >= 0 }?.let { i -> withFrameNanos { }; runCatching { castRowState.scrollToItem(i) } }
                requestFocusRetrying(scope, castFRs[f.personId] ?: playFR)
            }
            is DetailReturnFocus.Related -> {
                detail.related.indexOfFirst { it.id == f.cardId }.takeIf { it >= 0 }?.let { i -> withFrameNanos { }; runCatching { relatedRowState.scrollToItem(i) } }
                requestFocusRetrying(scope, relatedFRs[f.cardId] ?: playFR)
            }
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
    // FR-4 — a film's More always holds Mark Watched / Unwatched, and the Continue Watching item when the playstate gives one.
    val moreRows = buildList {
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
            detail.synopsis?.let { Spacer(Modifier.height(10.dp)); TitleSynopsis(it) { cut -> synopsisCut = cut } }
        },
        buttons = {
            val toTabs: () -> Unit = { focusOpenTab() }
            val toBar: () -> Unit = { runCatching { navBarFR.requestFocus() } }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RaviloButton(
                    label = playLabel, focusRequester = playFR, style = ButtonStyle.PRIMARY, progress = progress,
                    modifier = Modifier.widthIn(min = 200.dp).testTag("movie-play"),
                    onFocused = { lastButton = playFR }, onUp = toBar, onDown = toTabs,
                    onSelect = { park(DetailReturnFocus.Play); onPlay(detail) },
                )
                if (onAnother != null) RaviloButton(
                    label = str("detail.another"), focusRequester = anotherFR, style = ButtonStyle.GHOST, modifier = Modifier.widthIn(min = 150.dp),
                    onFocused = { lastButton = anotherFR }, onUp = toBar, onDown = toTabs, onSelect = onAnother,
                )
                RaviloButton(
                    label = if (favorite) str("detail.in_my_list") else "+ ${str("nav.my_list")}", focusRequester = myListFR, style = ButtonStyle.GHOST,
                    leading = if (favorite) { tint -> CheckGlyph(tint, 16.dp) } else null,
                    modifier = Modifier.testTag(TitleTabsTags.MY_LIST),
                    onFocused = { lastButton = myListFR }, onUp = toBar, onDown = toTabs, onSelect = { onMarkFavorite(!favorite) },
                )
                if (detail.trailer != null) RaviloButton(
                    label = "▷ ${str("action.trailer")}", focusRequester = trailerFR, style = ButtonStyle.GHOST,
                    modifier = Modifier.widthIn(min = 130.dp).testTag(TitleTabsTags.TRAILER),
                    onFocused = { lastButton = trailerFR }, onUp = toBar, onDown = toTabs, onSelect = { showTrailer = true },
                )
                RaviloButton(
                    label = "⋯ $moreWord", focusRequester = moreFR, style = ButtonStyle.GHOST,
                    modifier = Modifier.widthIn(min = 120.dp).anchoredTo(anchor).testTag(TitleTabsTags.MORE).semantics { contentDescription = moreWord },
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
                            TitleTab.RELATED -> enterRow(rowsLeft.related?.let { relatedFRs[it] }, relatedRowFR)
                            TitleTab.CAST -> enterRow(rowsLeft.cast?.let { castFRs[it] }, castRowFR)
                            TitleTab.DETAILS -> if (detail.genres.isNotEmpty()) runCatching { genreFR.requestFocus() } else detailsPaging.down()
                            TitleTab.EPISODES -> {}
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                when (openTab) {
                    TitleTab.RELATED -> TileRow(
                        modifier = Modifier.focusRestorerFromFirstTile(relatedRowFR, leftTile = { rowsLeft.related?.let { relatedFRs[it] } }),
                        state = relatedRowState, onUp = focusOpenTab,
                    ) {
                        items(detail.related.size, key = { i -> detail.related[i].id }, contentType = { "tile" }) { i ->
                            val card = detail.related[i]
                            Tile(
                                title = card.title, posterUrl = card.posterUrl, watched = card.watched, upcomingLabel = card.upcomingEpisode,
                                upcomingAirUtc = card.upcomingAirUtc, qualityBadge = card.qualityBadge, focusRequester = relatedFRs[card.id],
                                onFocused = { rowsLeft.related = card.id },
                                onSelect = { park(DetailReturnFocus.Related(card.id)); onRelatedSelect(card) },
                            )
                        }
                    }
                    TitleTab.CAST -> TileRow(
                        modifier = Modifier.focusRestorerFromFirstTile(castRowFR, leftTile = { rowsLeft.cast?.let { castFRs[it] } }),
                        state = castRowState, onUp = focusOpenTab,
                    ) {
                        val castShown = detail.cast.distinctPeople()
                        items(castShown.size, key = { i -> castShown[i].id }, contentType = { "tile" }) { i ->
                            val person = castShown[i]
                            CastCircle(
                                person = person, focusRequester = castFRs[person.id], onFocused = { rowsLeft.cast = person.id },
                                onSelect = onCastSelect?.let { { park(DetailReturnFocus.Cast(person.id)); it(person, detail.card.title) } },
                            )
                        }
                    }
                    TitleTab.DETAILS -> DetailsTab(
                        synopsis = detail.synopsis.takeIf { synopsisCut },
                        genres = detail.genres, audio = detail.audioLanguages, subtitles = subtitleEntriesOf(detail.subtitleVariants, detail.subtitleLanguages),
                        watchedLine = null, about = detail.about, series = false, genreFR = genreFR, paging = detailsPaging, onUp = focusOpenTab,
                        onGenre = onGenreSelect?.let { cb -> { values: List<String> -> park(DetailReturnFocus.Genre); cb(values, detail.card.title) } },
                    )
                    TitleTab.EPISODES -> {}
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
