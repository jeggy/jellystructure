package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.focus.gutterOriginX
import dev.jellystructure.ravilo.ui.components.DescriptionText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.jellystructure.ravilo.ui.components.AboutSection
import dev.jellystructure.ravilo.ui.LocalTitlePageSection
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.components.ArrowRow
import dev.jellystructure.ravilo.ui.components.ButtonStyle
import dev.jellystructure.ravilo.ui.components.CastCircle
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.components.EpisodeCard
import dev.jellystructure.ravilo.ui.components.MultiEpisodeCard
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.components.ShuffleGlyph
import dev.jellystructure.ravilo.ui.components.RingGlyph
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.components.TitleFlagsLine
import dev.jellystructure.ravilo.ui.components.TitleLogoOrText
import dev.jellystructure.ravilo.ui.components.TrailerOverlay
import dev.jellystructure.ravilo.ui.components.castConnectedDeviceName
import dev.jellystructure.ravilo.ui.components.continueMoreItem
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.focusRestorerFromFirstTile
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.focus.rememberGutterBringIntoViewSpec
import dev.jellystructure.ravilo.ui.focus.requestFocusRetrying
import dev.jellystructure.ravilo.ui.focus.requestFocusRetryingOrMoveNative
import dev.jellystructure.ravilo.ui.focus.restsAboveTvBottomEdge
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.raviloItemSpacing
import dev.jellystructure.ravilo.ui.theme.raviloTrackPadV
import dev.jellystructure.shared.tv.subtitleEntriesOf
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.SeriesDetail

/** FR-7 — the card for an episode that has not aired: where it sits in the row and what it reads. */
internal data class ComingCard(val date: String, val code: String, val title: String?)

/** FR-7 — which season's row the *Coming* card ends: its own, or the last season's when its season is not in the library yet. */
internal fun comingCardSeasonIndex(seasons: List<dev.jellystructure.shared.tv.Season>, nextSeason: Int): Int? {
    val own = seasons.indexOfFirst { it.index == nextSeason }
    if (own >= 0) return own
    val counted = seasons.withIndex().filter { it.value.index >= 1 }
    return counted.lastOrNull()?.index
}

/**
 * DEB-9839 (FR-1 to FR-13, FR-15 to FR-17) — the series page on the TV and the computer: the hero, the tabs, one tab's content.
 * The phone keeps [SeriesDetailLoaded]'s own body. Everything here reads state the server pushed: the playstate overlay, the
 * detail. The focus rules are R343 FR-9's: the tab row (its first tab is the season control, FR-27) and the buttons are always composed, no requester is
 * attached inside a lazy item that focus is sent to from outside it, and the episode row is entered only through its restorer.
 */
@Composable
internal fun SeriesTabsLoaded(
    wireDetail: SeriesDetail,
    overlay: Map<String, CardPlayState>,
    onBack: () -> Unit,
    onPlay: (EpisodePlayContext) -> Unit,
    onMarkEpisode: (String, Boolean) -> Unit,
    onMarkGroup: (String, Boolean, List<String>) -> Unit,
    onMarkFavorite: (Boolean) -> Unit,
    /** DEB-11497 (FR-30) — My List from *More*: the same write, then the *Added to / Removed from My List* note once it is saved. */
    onMarkFavoriteFromMore: (Boolean) -> Unit = onMarkFavorite,
    onContinueHidden: (Boolean) -> Unit,
    onRelatedSelect: (MediaCard) -> Unit,
    /** DEB-11525 (DEB-11501 FR-10) — OK on an extra's card: it plays in the normal player and Back returns here with that card focused. */
    onPlayExtra: (dev.jellystructure.shared.tv.SeriesDetail, dev.jellystructure.shared.tv.TvExtra) -> Unit = { _, _ -> },
    onCastSelect: ((dev.jellystructure.shared.tv.Person, sourceTitle: String) -> Unit)?,
    onGenreSelect: ((genres: List<String>, sourceTitle: String) -> Unit)?,
    onNavSelect: (Int) -> Unit,
    onProfile: (() -> Unit)?,
    onSearch: (() -> Unit)?,
    onShuffle: (List<EpisodePlayContext>) -> Unit,
    onAnother: (() -> Unit)?,
    anotherEntryFocus: Boolean,
    onAnotherFocused: () -> Unit,
    returnTarget: SeriesReturnTarget?,
) {
    val colors = RaviloTheme.colors
    val lang = LocalLang.current
    val detail = remember(wireDetail) { wireDetail.forDisplay() }
    val nf = detail.newestFirst
    val newest = remember(detail) { if (nf) newestEpisode(detail.seasons) else null }
    val scope = rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val anchor = remember { PanelAnchor() }

    // R350 (FR-R350-2) — the control that started playback, read once as the page is rebuilt on the way back.
    val returnFocus = remember(detail.card.id) {
        returnTarget?.take()?.let { f -> if (f is SeriesReturnFocus.EpisodeId) returnFocusFor(detail.seasons, f.episodeId) else f }
    }
    val returnSeason = returnFocus?.seasonIdx?.takeIf { it in detail.seasons.indices }
    var selectedSeasonIdx by remember(detail.card.id) { mutableIntStateOf(returnSeason ?: 0) }
    var autoSeasonDone by remember(detail.card.id) { mutableStateOf(returnSeason != null) }
    // R343 (FR-R343-9) — this one-shot sets the season ONLY; it never moves focus.
    LaunchedEffect(overlay, detail.card.id) {
        if (!autoSeasonDone && overlay.isNotEmpty()) {
            autoSeasonDone = true
            selectedSeasonIdx = openingSeasonIndex(detail.seasons, overlay, primaryEpisodeId(detail, overlay))
        }
    }
    val currentSeason = detail.seasons.getOrNull(selectedSeasonIdx)
    val episodes: List<Episode> = currentSeason?.episodes ?: emptyList()

    val allEps = remember(detail) { detail.seasons.flatMap { it.episodes } }
    val counted = remember(detail) { countedEpisodes(detail.seasons) }
    val overlayLoaded = overlay.isNotEmpty()
    val watchedCount = remember(counted, overlay) { counted.count { ep -> overlay[ep.id]?.played == true } }
    val finished = remember(counted, overlay) { overlayLoaded && seriesFinished(counted, overlay) }
    val resumeEpId: String? = remember(allEps, overlay) { primaryEpisodeId(detail, overlay) }
    val startOverMode = remember(finished, overlay) { !nf && finished && rewatchEpisodeId(detail, overlay) == null }
    val canStartOver = detail.startOver
    // FR-7 — Shuffle only with 9+ counted episodes, never on a newest-first series.
    val canShuffle = detail.shuffle && !nf && counted.size >= 9
    val startShuffle: () -> Unit = {
        val plan = buildShufflePlan(detail, overlay, lang)
        if (plan.isNotEmpty()) {
            returnTarget?.remember(SeriesReturnFocus.Shuffle(selectedSeasonIdx))
            onShuffle(plan)
        }
    }
    val playCard: (cardId: String, ctx: EpisodePlayContext) -> Unit = { cardId, ctx ->
        returnTarget?.remember(SeriesReturnFocus.Episode(selectedSeasonIdx, cardId))
        onPlay(ctx)
    }

    // ── the episode row's opening (R350 FR-3, R365 FR-3) ──
    val returnCardFR = remember { FocusRequester() }
    val entryCardFR = remember { FocusRequester() }
    val returnCardId = (returnFocus as? SeriesReturnFocus.Episode)?.cardId
    val epRowState = rememberLazyListState()
    val railGroups = remember(episodes) { episodeGroups(episodes) }
    val newRibbon = nf && newestState(detail, overlay) == NewestState.NEW_EPISODE
    // The *Coming* card (FR-7): the next episode that has not aired, on a series that is not finished.
    val coming: ComingCard? = remember(detail, finished) {
        detail.nextAiring?.takeIf { !finished || nf }?.let { na ->
            ComingCard(na.airDate, dev.jellystructure.shared.tv.episodeCode(na.season, na.episode), na.title)
        }
    }
    val comingSeasonIdx = remember(detail) { detail.nextAiring?.let { comingCardSeasonIndex(detail.seasons, it.season) } }
    val comingHere = coming != null && comingSeasonIdx == selectedSeasonIdx && !finished
    // A newest-first row runs newest to oldest, so *Coming* leads it; otherwise it ends the row.
    val comingLeads = comingHere && nf
    LaunchedEffect(selectedSeasonIdx, overlayLoaded, railGroups) {
        if (!overlayLoaded) return@LaunchedEffect
        epRowState.requestScrollToItem(railOpeningIndex(railGroups, overlay, resumeEpId, returnCardId, nf) + if (comingLeads) 1 else 0)
    }
    val entryCardId = railGroups.getOrNull(railOpeningIndex(railGroups, overlay, resumeEpId, returnCardId, nf))?.first()?.id

    // DEB-11497 (FR-30) — a series with nothing to play opens on More (My List was the first stop before it moved there).
    val playTarget = seriesPlayTarget(detail.seasons, selectedSeasonIdx, resumeEpId)
    // ── focus requesters ──
    val tabFRs = remember { TitleTab.entries.associateWith { FocusRequester() } }
    val playFR = remember { FocusRequester() }
    val anotherFR = remember { FocusRequester() }
    val trailerFR = remember { FocusRequester() }
    val moreFR = remember { FocusRequester() }
    val navBarFR = remember { FocusRequester() }
    val shuffleFR = remember { FocusRequester() }
    val genreFR = remember { FocusRequester() }
    val openFR = if (playTarget != null) playFR else moreFR
    var lastButton by remember { mutableStateOf(openFR) }
    val castFRs = remember(detail.card.id, detail.cast.map { it.id }) { detail.cast.associate { it.id to FocusRequester() } }
    val relatedFRs = remember(detail.card.id, detail.related.map { it.id }) { detail.related.associate { it.id to FocusRequester() } }
    val extraFRs = remember(detail.card.id, detail.extras.map { it.id }) { detail.extras.associate { it.id to FocusRequester() } }
    val collections = remember(detail.collections) { shownCollections(detail.collections) }   // DEB-11815 (DEB-11800 FR-4)
    val collectionFRs = remember(detail.card.id, collections) { collectionRequesters(collections) }
    val extraSections = rememberExtraSections(detail.extras, seriesName = detail.card.title, seasons = detail.seasons)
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

    // ── the tabs ──
    val flagsAny = detail.audioLanguages.isNotEmpty() || detail.subtitleLanguages.isNotEmpty()
    val aboutAny = detail.about?.let { dev.jellystructure.ravilo.ui.components.aboutRows(it, true).isNotEmpty() } == true
    var synopsisCut by remember(detail.card.id) { mutableStateOf(false) }
    val hasDetails = detail.genres.isNotEmpty() || flagsAny || aboutAny || synopsisCut
    val tabs = titleTabs(series = true, hasRelated = detail.related.isNotEmpty(), hasCast = detail.cast.isNotEmpty(), hasDetails = hasDetails, hasExtras = detail.extras.isNotEmpty(), hasCollection = collections.isNotEmpty())
    var openTabState by remember(detail.card.id) {
        mutableStateOf(
            when (returnFocus) {
                is SeriesReturnFocus.Cast -> TitleTab.CAST
                is SeriesReturnFocus.Related -> TitleTab.RELATED
                is SeriesReturnFocus.Extra -> TitleTab.EXTRAS
                is SeriesReturnFocus.Collection -> TitleTab.COLLECTION
                is SeriesReturnFocus.Genre -> TitleTab.DETAILS
                else -> TitleTab.EPISODES
            },
        )
    }
    val openTab = openTabState.takeIf { it in tabs } ?: TitleTab.EPISODES
    val detailsPaging = rememberDetailsPaging(openTab)   // DEB-10668 (FR-9)
    // FR-24 — Down from a tab enters its grid on the first item (DEB-9984's *the tile the row was left on* is superseded; Back from a title still lands on the item it left).
    val enterGrid: (FocusRequester?) -> Unit = { first -> first?.let { requestFocusRetrying(scope, it) } }
    val castShown = remember(detail.cast) { detail.cast.distinctPeople() }
    val focusOpenTab: () -> Unit = { runCatching { tabFRs.getValue(openTab).requestFocus() } }

    var seasonListOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var showTrailer by remember { mutableStateOf(false) }

    // FR-27 — with 2+ seasons the first tab is the season control: *Season 2 ▾*, and OK on it opens FR-8's list under it.
    val hasSeasonControl = detail.seasons.size >= 2
    val hasShuffle = canShuffle
    val focusEntryCard: () -> Unit = {
        requestFocusRetryingOrMoveNative(scope, if (entryCardId != null && entryCardId == returnCardId) returnCardFR else entryCardFR, focusManager, androidx.compose.ui.focus.FocusDirection.Down)
    }
    // FR-28 — Down from the Episodes tab enters the row; Up from any card returns to the tab. Nothing passes over a row.
    val enterEpisodes: () -> Unit = focusEntryCard
    val upFromRow: () -> Unit = focusOpenTab

    // Arriving: the primary button; coming back from the player or a page: the control that started it (R350 FR-2, DEB-5839 FR-1).
    LaunchedEffect(Unit) {
        if (anotherEntryFocus && onAnother != null && returnFocus == null) {
            onAnotherFocused()
            requestFocusRetrying(scope, anotherFR)
            return@LaunchedEffect
        }
        when (returnFocus) {
            is SeriesReturnFocus.Shuffle -> requestFocusRetrying(scope, if (hasShuffle) shuffleFR else openFR)
            is SeriesReturnFocus.Episode -> {
                val held = detail.seasons.getOrNull(selectedSeasonIdx)?.episodes?.any { it.id == returnFocus.cardId } == true
                requestFocusRetrying(scope, if (held) returnCardFR else openFR)
            }
            is SeriesReturnFocus.Cast -> requestFocusRetrying(scope, castFRs[returnFocus.personId] ?: openFR)
            is SeriesReturnFocus.Related -> requestFocusRetrying(scope, relatedFRs[returnFocus.cardId] ?: openFR)
            is SeriesReturnFocus.Extra -> requestFocusRetrying(scope, extraFRs[returnFocus.extraId] ?: openFR)   // DEB-11525 (FR-10)
            is SeriesReturnFocus.Collection -> requestFocusRetrying(scope, collectionFRs[collectionTileKey(returnFocus.collectionId, returnFocus.cardId)] ?: openFR)   // DEB-11815 (FR-4)
            is SeriesReturnFocus.Genre -> requestFocusRetrying(scope, if (detail.genres.isNotEmpty()) genreFR else openFR)
            else -> requestFocusRetrying(scope, openFR)
        }
    }

    val resumeShort = resumeEpId?.let { rid ->
        val season = detail.seasons.firstOrNull { s -> s.episodes.any { it.id == rid } }
        val ep = season?.episodes?.firstOrNull { it.id == rid }
        if (season != null && ep != null) episodeLabel(nf, season.index, ep, season.episodes, lang) else null
    }
    val targetInProgress = resumeEpId?.let { overlay[it] }?.let { !it.played && it.resumeMs > 0 } == true
    val hasResume = overlayLoaded && resumeEpId != null && !startOverMode && (targetInProgress || seriesStarted(counted, overlay))
    val startOverNow = startOverMode && canStartOver
    val castDevice = castConnectedDeviceName()
    // FR-4 — Resume · S02E03 · 32 min left: the label, the code and the minutes; the minutes are the runtime × (1 − progress), rounded up.
    val resumeProgress: Float? = if (hasResume && targetInProgress && resumeEpId != null) {
        val season = detail.seasons.firstOrNull { s -> s.episodes.any { it.id == resumeEpId } }
        val group = season?.episodes?.let { eps -> episodeGroups(eps).firstOrNull { g -> g.any { it.id == resumeEpId } } }
        val runtime = group?.sumOf { it.runtime } ?: 0
        val ps = overlay[resumeEpId]
        ps?.let { if (it.playedPct > 0f) it.playedPct else if (runtime > 0) it.resumeMs / (runtime * 60_000f) else 0f }
    } else null
    val resumeMinutes = if (resumeProgress != null && resumeEpId != null) {
        val season = detail.seasons.firstOrNull { s -> s.episodes.any { it.id == resumeEpId } }
        val group = season?.episodes?.let { eps -> episodeGroups(eps).firstOrNull { g -> g.any { it.id == resumeEpId } } }
        minutesLeft(group?.sumOf { it.runtime } ?: 0, resumeProgress)
    } else null
    val playLabel = when {
        castDevice != null -> str("cast.play_on", mapOf("device" to castDevice)) + (resumeShort?.let { " · $it" } ?: "")
        nf -> newestButtonLabel(resumeShort, targetInProgress, lang)
        startOverNow && resumeShort != null -> "${str("detail.start_over")} · $resumeShort"
        hasResume && resumeShort != null && resumeMinutes != null ->
            str("detail.resume_episode", mapOf("resume" to str("action.resume"), "code" to resumeShort, "n" to resumeMinutes.toString()))
        hasResume && resumeShort != null -> "${str("action.resume")} · $resumeShort"
        resumeShort != null -> "${str("action.play")} · $resumeShort"
        else -> str("action.play")
    }
    val favorite = overlay[detail.card.id]?.favorite == true
    val moreItem = continueMoreItem(overlay[detail.card.id])
    // FR-28, FR-30 — the row's composition: *My List* is not a button; it is the first row of *More*.
    val heroRow = seriesHeroButtons(
        hasPrimary = playTarget != null, another = onAnother != null, shuffle = hasShuffle,
        trailer = detail.trailer != null,
    )
    val moreRows = buildList {
        add(MoreRow(TitleTabsTags.MORE_MY_LIST, if (favorite) "✓ ${str("detail.in_my_list")}" else "+ ${str("nav.my_list")}") { moreOpen = false; onMarkFavoriteFromMore(!favorite) })
        if (heroRow.trailerInMore) add(MoreRow(TitleTabsTags.MORE_TRAILER, "▷ ${str("action.trailer")}") { moreOpen = false; showTrailer = true })
        moreItem?.let { item ->
            add(MoreRow(TitleTabsTags.MORE_CONTINUE, str(item.labelKey)) { moreOpen = false; onContinueHidden(item.hide) })
        }
    }
    // FR-6, FR-9 — focus goes back to More when its panel CLOSES; first composition is not a close, or More would take the page's opening
    // focus (Play, or the card just played) whenever it is already laid out by the time this runs.
    var moreWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(moreOpen) {
        if (moreOpen) moreWasOpen = true
        else if (moreWasOpen) { moreWasOpen = false; if (anchor.control != null) runCatching { moreFR.requestFocus() } }
    }

    val navItems = raviloNavItems()
    CompositionLocalProvider(LocalCollectionCount provides collections.size) {
    TitleTabsPage(
        backdropUrl = detail.card.backdropUrl ?: detail.card.posterUrl,
        topBar = { m ->
            Box(m) {
                AppBar(navItems = navItems, activeNav = LocalTitlePageSection.current, onNavSelect = onNavSelect, navFR = navBarFR, onDown = { requestFocusRetrying(scope, openFR) }, onProfile = onProfile, onSearch = onSearch)
            }
        },
        band = {
            TitleLogoOrText(logoUrl = detail.logoUrl, logoInk = detail.logoInk, title = detail.card.title, logoModifier = Modifier.height(36.dp).widthIn(max = 220.dp))
            TitleMeta(detail.card.year, detail.ratingBadge, detail.imdbRating, seasonCountLabel(detail.seasons.count { it.index >= 1 }), detail.card.qualityBadge)
        },
        heroText = {
            if (onAnother != null) dev.jellystructure.ravilo.ui.components.SurpriseKicker()
            TitleLogoOrText(logoUrl = detail.logoUrl, logoInk = detail.logoInk, title = detail.card.title, logoModifier = Modifier.height(80.dp).widthIn(max = 360.dp))
            Spacer(Modifier.height(8.dp))
            TitleMeta(detail.card.year, detail.ratingBadge, detail.imdbRating, seasonCountLabel(detail.seasons.count { it.index >= 1 }), detail.card.qualityBadge)
            // FR-22 — the flags line, directly under the meta line and above the status line; the folded band does not carry it.
            if (flagsAny) TitleFlagsLine(detail.audioLanguages, detail.subtitleLanguages, Modifier.padding(top = 10.dp).testTag(TitleTabsTags.FLAGS))
            // FR-3 — the status line, only when it has something to say.
            if ((finished && !nf) || nf) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.testTag(TitleTabsTags.STATUS), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (finished && !nf) {
                        FinishedHint(counted.size, Modifier)
                        detail.nextAiring?.let { na ->
                            Text("·", color = colors.textSecondary, fontSize = 15.sp)
                            // DEB-10241 — the episode's title gives way (an ellipsis); the date is one unbreakable piece, so a narrow line
                            // never drops its last word ("Ons 23. Dec" read "Ons 23.").
                            Text(
                                buildString {
                                    append(str("sonarr.next_ep"))
                                    append(" · ").append(dev.jellystructure.shared.tv.episodeCode(na.season, na.episode))
                                    if (!na.title.isNullOrBlank()) append(" · ").append(na.title)
                                },
                                color = colors.textSecondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                            )
                            Text("· " + nextAiringText(na.airDate, lang), color = colors.textSecondary, fontSize = 15.sp, maxLines = 1, softWrap = false)
                        }
                    } else NewestFirstPills(newestState(detail, overlay))
                }
            }
            detail.synopsis?.let { Spacer(Modifier.height(10.dp)); TitleSynopsis(it) { cut -> synopsisCut = cut } }
        },
        buttons = {
            val toTabs: () -> Unit = { if (tabs.isNotEmpty()) focusOpenTab() }
            val toBar: () -> Unit = { runCatching { navBarFR.requestFocus() } }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (playTarget != null) RaviloButton(
                    label = playLabel, focusRequester = playFR, style = ButtonStyle.PRIMARY, progress = resumeProgress,
                    modifier = Modifier.widthIn(min = 220.dp).testTag(SeriesDetailTags.PLAY), standsOnPicture = true, growOriginX = 0f,
                    onFocused = { lastButton = playFR }, onUp = toBar, onDown = toTabs,
                    onSelect = {
                        val (epId, sIdx) = playTarget
                        val seasonEps = detail.seasons.getOrNull(sIdx)?.episodes ?: episodes
                        returnTarget?.remember(SeriesReturnFocus.Play(selectedSeasonIdx, ListScroll(0, 0)))
                        onPlay(buildEpisodeContext(detail, sIdx, seasonEps, epId, overlay, lang).copy(startOver = startOverNow))
                    },
                ) else Text(str("detail.no_episodes"), color = colors.textSecondary, fontSize = 15.sp, modifier = Modifier.testTag(SeriesDetailTags.NO_EPISODES))
                if (onAnother != null) RaviloButton(
                    label = str("detail.another"), focusRequester = anotherFR, style = ButtonStyle.GHOST,
                    modifier = Modifier.widthIn(min = 150.dp).testTag(SeriesDetailTags.ANOTHER), standsOnPicture = true, growOriginX = if (playTarget == null) 0f else 0.5f,
                    onFocused = { lastButton = anotherFR }, onUp = toBar, onDown = toTabs, onSelect = onAnother,
                )
                // FR-28 — *Shuffle* is a hero button after the primary (after *Another one* on a *Surprise me* page), a glyph and its word.
                if (SeriesHeroButton.SHUFFLE in heroRow.buttons) RaviloButton(
                    label = str("detail.shuffle"), focusRequester = shuffleFR, style = ButtonStyle.GHOST,
                    leading = { tint -> dev.jellystructure.ravilo.ui.components.ShuffleGlyph(tint, 16.dp) },
                    modifier = Modifier.testTag(TitleTabsTags.SHUFFLE), standsOnPicture = true, growOriginX = if (playTarget == null && onAnother == null) 0f else 0.5f,
                    onFocused = { lastButton = shuffleFR }, onUp = toBar, onDown = toTabs, onSelect = startShuffle,
                )
                if (SeriesHeroButton.TRAILER in heroRow.buttons) RaviloButton(
                    label = str("action.trailer"), focusRequester = trailerFR, style = ButtonStyle.GHOST,
                    // DEB-11583 (FR-R315-10) — drawn, not typed: the web's fallback ▷ has a taller line box and made this button 58 px beside 44 px ones.
                    leading = { tint -> dev.jellystructure.ravilo.ui.components.PlayOutlineGlyph(tint, 16.dp) },
                    modifier = Modifier.widthIn(min = 130.dp).testTag(TitleTabsTags.TRAILER), standsOnPicture = true,
                    onFocused = { lastButton = trailerFR }, onUp = toBar, onDown = toTabs, onSelect = { showTrailer = true },
                )
                // FR-30 — More is on every page (it always holds My List); the ⋯ is the button's leading glyph, 8 dp before the word, as Shuffle's is.
                val moreWord = str("action.more")
                if (SeriesHeroButton.MORE in heroRow.buttons) RaviloButton(
                    label = moreWord, focusRequester = moreFR, style = ButtonStyle.GHOST,
                    leading = { tint -> dev.jellystructure.ravilo.ui.components.DotsGlyph(tint, 16.dp) },
                    modifier = Modifier.widthIn(min = 120.dp).anchoredTo(anchor).testTag(TitleTabsTags.MORE).semantics { contentDescription = moreWord }, standsOnPicture = true,
                    growOriginX = if (playTarget == null && onAnother == null && SeriesHeroButton.SHUFFLE !in heroRow.buttons && SeriesHeroButton.TRAILER !in heroRow.buttons) 0f else 0.5f,
                    onFocused = { lastButton = moreFR }, onUp = toBar, onDown = toTabs, onSelect = { moreOpen = true },
                )
            }
        },
        below = {
            TitleTabRow(
                tabs = tabs, open = openTab, onOpen = { openTabState = it }, requesters = tabFRs,
                seasonTab = if (hasSeasonControl) SeasonTab(currentSeason?.index ?: 1, str("detail.season_n", mapOf("n" to (currentSeason?.index ?: 1).toString()))) { seasonListOpen = true } else null,
                onUp = { if (openTab != TitleTab.DETAILS || !detailsPaging.up()) runCatching { lastButton.requestFocus() } },
                onDown = {
                    when (openTab) {
                        TitleTab.EPISODES -> enterEpisodes()
                        TitleTab.EXTRAS -> enterGrid(detail.extras.firstOrNull()?.let { extraFRs[it.id] })
                        TitleTab.RELATED -> enterGrid(detail.related.firstOrNull()?.let { relatedFRs[it.id] })
                        TitleTab.COLLECTION -> enterGrid(collections.firstOrNull()?.let { c -> c.items.firstOrNull()?.let { collectionFRs[collectionTileKey(c.id, it.id)] } })
                        TitleTab.CAST -> enterGrid(castShown.firstOrNull()?.let { castFRs[it.id] })
                        TitleTab.DETAILS -> if (detail.genres.isNotEmpty()) runCatching { genreFR.requestFocus() } else detailsPaging.down()
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            TitleTabSlide(openTab, tabs) { shown ->
            when (shown) {
                TitleTab.EPISODES -> Box {
                    Column {
                        if (episodes.isEmpty()) Text(str("detail.no_episodes"), color = colors.textSecondary, fontSize = 15.sp, modifier = Modifier.padding(horizontal = raviloHPad))
                        else androidx.compose.runtime.key(selectedSeasonIdx) {
                            GutterRevealed { ArrowRow(
                                state = epRowState,
                                modifier = Modifier.testTag(SeriesDetailTags.RAIL)
                                    .focusRestorer().restsAboveTvBottomEdge(raviloTrackPadV),
                                contentPadding = PaddingValues(horizontal = raviloHPad, vertical = raviloTrackPadV),
                                horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                            ) {
                                // FR-28 — Up from any card returns to the tab.
                                val cardUp = Modifier.onKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) { upFromRow(); true } else false
                                }
                                if (comingLeads) item(key = "coming", contentType = "coming") { ComingCardView(coming!!) }
                                items(railGroups.size, key = { i -> railGroups[i].first().id }, contentType = { "tile" }) { i ->
                                    val group = railGroups[i]
                                    val first = group.first()
                                    // DEB-11329 (FR-1) — the rail's first and last card grow away from the gutter (the Coming card, where it shows, is a stop of its own).
                                    val growOrigin = gutterOriginX(i + (if (comingLeads) 1 else 0), railGroups.size + (if (comingLeads || comingHere) 1 else 0))
                                    val cardFR = if (first.id == returnCardId) returnCardFR else if (first.id == entryCardId) entryCardFR else null
                                    if (group.size > 1) {
                                        val targetEp = groupEntryPoint(group, overlay)
                                        val groupWatched = group.all { overlay[it.id]?.played == true }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(cardUp.testTag(SeriesDetailTags.card(first.id))) {
                                                MultiEpisodeCard(
                                                    episodes = group, focusRequester = cardFR,
                                                    isResumeGroup = overlayLoaded && !nf && group.any { it.id == resumeEpId },
                                                    newRibbon = newRibbon && group.any { it.id == newest?.id },
                                                    playstateOverlay = overlay, seasonNumber = currentSeason?.index, growOriginX = growOrigin,
                                                    onSelect = { playCard(first.id, buildEpisodeContext(detail, selectedSeasonIdx, episodes, targetEp.id, overlay, lang)) },
                                                )
                                            }
                                            Spacer(Modifier.height(8.dp))
                                            WatchedToggle(groupWatched, SeriesDetailTags.toggle(first.id)) { markGroup(group, targetEp, !groupWatched, onMarkGroup) }
                                        }
                                    } else {
                                        val epWatched = overlay[first.id]?.played == true
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(cardUp.testTag(SeriesDetailTags.card(first.id))) {
                                                EpisodeCard(
                                                    episode = first, focusRequester = cardFR,
                                                    isResumeEpisode = overlayLoaded && !nf && first.id == resumeEpId,
                                                    airLabel = if (nf) airWhenLabel(first) else null,
                                                    newRibbon = newRibbon && first.id == newest?.id,
                                                    playstateOverride = overlay[first.id], seasonNumber = currentSeason?.index, growOriginX = growOrigin,
                                                    onSelect = { playCard(first.id, buildEpisodeContext(detail, selectedSeasonIdx, episodes, first.id, overlay, lang)) },
                                                )
                                            }
                                            Spacer(Modifier.height(8.dp))
                                            WatchedToggle(epWatched, SeriesDetailTags.toggle(first.id)) { onMarkEpisode(first.id, !epWatched) }
                                        }
                                    }
                                }
                                if (comingHere && !comingLeads) item(key = "coming", contentType = "coming") { ComingCardView(coming!!) }
                            } }
                        }
                    }
                    if (seasonListOpen) {
                        val rows = detail.seasons.mapIndexed { i, s ->
                            SeasonListRow(i, str("detail.season_n", mapOf("n" to s.index.toString())),
                                if (nf || !overlayLoaded) null else str("detail.season_watched", mapOf("w" to s.episodes.count { overlay[it.id]?.played == true }.toString(), "n" to s.episodes.size.toString())))
                        }
                        SeasonList(
                            rows = rows, shown = selectedSeasonIdx, scope = scope,
                            // FR-27 — anchored under the first tab, which the list's close and a choice both return to.
                            modifier = Modifier.align(Alignment.TopStart).padding(start = raviloHPad).zIndex(5f),
                            onChoose = { i -> selectedSeasonIdx = i; autoSeasonDone = true; seasonListOpen = false; requestFocusRetrying(scope, tabFRs.getValue(TitleTab.EPISODES)) },
                            onClose = { seasonListOpen = false; requestFocusRetrying(scope, tabFRs.getValue(TitleTab.EPISODES)) },
                        )
                    }
                }
                TitleTab.EXTRAS -> ExtrasTab(
                    sections = extraSections, requesters = extraFRs, onUp = focusOpenTab, window = LocalTitleBodyHeight.current,
                    onFocused = {},
                    onSelect = { extra -> returnTarget?.remember(SeriesReturnFocus.Extra(selectedSeasonIdx, extra.id, ListScroll(0, 0))); onPlayExtra(detail, extra) },
                )
                TitleTab.RELATED -> RelatedGrid(
                    related = detail.related, requesters = relatedFRs, onUp = focusOpenTab, window = LocalTitleBodyHeight.current,
                    onFocused = { rowsLeft.related = it.id },
                    onSelect = { card -> returnTarget?.remember(SeriesReturnFocus.Related(selectedSeasonIdx, card.id, ListScroll(0, 0))); onRelatedSelect(card) },
                )
                TitleTab.COLLECTION -> CollectionTab(
                    collections = collections, openedId = detail.card.id, requesters = collectionFRs, onUp = focusOpenTab, window = LocalTitleBodyHeight.current,
                    onThisTitle = { runCatching { openFR.requestFocus() } },   // FR-3 — OK on the opened title takes focus back to the primary button
                    onFocused = { _, _ -> },
                    onSelect = { collection, card -> returnTarget?.remember(SeriesReturnFocus.Collection(selectedSeasonIdx, collection.id, card.id, ListScroll(0, 0))); onRelatedSelect(card) },
                )
                TitleTab.CAST -> CastGrid(
                    people = castShown, requesters = castFRs, onUp = focusOpenTab, window = LocalTitleBodyHeight.current,
                    onFocused = { rowsLeft.cast = it.id },
                    onSelect = onCastSelect?.let { cb -> { person -> returnTarget?.remember(SeriesReturnFocus.Cast(selectedSeasonIdx, person.id, ListScroll(0, 0))); cb(person, detail.card.title) } },
                )
                TitleTab.DETAILS -> DetailsTab(
                    synopsis = detail.synopsis.takeIf { synopsisCut },
                    genres = detail.genres, audio = detail.audioLanguages, subtitles = subtitleEntriesOf(detail.subtitleVariants, detail.subtitleLanguages),
                    watchedLine = if (!nf && !finished && overlayLoaded && counted.isNotEmpty()) str("detail.episodes_watched", mapOf("watched" to watchedCount.toString(), "total" to counted.size.toString())) else null,
                    about = detail.about, series = true, genreFR = genreFR, paging = detailsPaging, onUp = focusOpenTab,
                    onGenre = onGenreSelect?.let { cb -> { values: List<String> -> returnTarget?.remember(SeriesReturnFocus.Genre(selectedSeasonIdx, ListScroll(0, 0))); cb(values, detail.card.title) } },
                )
            }
            }
            Spacer(Modifier.height(24.dp))
        },
        anchor = anchor,
        overlay = {
            if (moreOpen) MorePanel(moreRows, anchor, scope) { moreOpen = false }
            val trailer = detail.trailer
            if (showTrailer && trailer != null) TrailerOverlay(trailer = trailer, title = detail.card.title, onClose = { showTrailer = false; runCatching { (if (heroRow.trailerInMore) moreFR else trailerFR).requestFocus() } })
        },
    )
    }
}

/** FR-7, round 2 — the toggle under a card: its word 26 px (13 sp) and the toggle 56 px (28 dp) tall, as it is read to act on. */
@Composable
internal fun WatchedToggle(watched: Boolean, tag: String, onToggle: () -> Unit) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val shape = RoundedCornerShape(10.dp)
    val bg = when {
        focused -> colors.text
        watched -> colors.badgeWatched.copy(alpha = 0.16f)
        else -> colors.surfaceVariant
    }
    Row(
        Modifier.testTag(tag).heightIn(min = 28.dp).clip(shape).background(bg)
            .dpadFocusable(onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = onToggle)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (focused) colors.background else colors.text
        if (watched) CheckGlyph(if (focused) colors.background else colors.badgeWatched, 14.dp) else RingGlyph(if (focused) colors.background else colors.textSecondary, 14.dp)
        Spacer(Modifier.width(6.dp))
        Text(if (watched) str("action.watched") else str("action.mark_watched"), color = ink, fontSize = 13.sp, fontFamily = Sora, maxLines = 1, softWrap = false)
    }
}

/** FR-7 — *Coming 3 January* over *S03E01 · title*: a card at the end of a row that is not focusable and has no toggle; read as text. */
@Composable
internal fun ComingCardView(card: ComingCard) {
    val colors = RaviloTheme.colors
    val lang = LocalLang.current
    val `when` = str("detail.coming_on", mapOf("date" to nextAiringText(card.date, lang)))
    val name = card.code + (card.title?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
    Column(
        Modifier.testTag(TitleTabsTags.COMING).width(320.dp).heightIn(min = 180.dp).clip(RoundedCornerShape(12.dp))
            .border(1.dp, colors.fg.copy(alpha = 0.18f), RoundedCornerShape(12.dp)).background(colors.card)
            .semantics(mergeDescendants = true) { contentDescription = listOf(`when`, name).joinToString(separator = SEPARATOR) }.padding(18.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(`when`, color = colors.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Sora)
        Spacer(Modifier.height(6.dp))
        Text(name, color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 2)
    }
}

/** FR-10 — one tab's row of tiles (More Like This, Cast & Crew): Up returns to the open tab; Down from the tab enters at the first. */
@Composable
internal fun TileRow(
    modifier: Modifier,
    state: androidx.compose.foundation.lazy.LazyListState,
    onUp: () -> Unit,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    GutterRevealed {
        ArrowRow(
            modifier = modifier.onKeyEvent { ev -> if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) { onUp(); true } else false }.restsAboveTvBottomEdge(raviloTrackPadV),
            state = state,
            contentPadding = PaddingValues(horizontal = raviloHPad, vertical = raviloTrackPadV),
            horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
            content = content,
        )
    }
}

/**
 * DEB-10671 (FR-11 of seven-small-tv-papercuts, extended to the title page) — a card of this page's rows that takes focus is
 * revealed between the two `raviloHPad` gutters, as Home's rows do, not left against the screen's edge with the card before it
 * cut mid-word right beside it. Only the rows inside [content] read it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GutterRevealed(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberGutterBringIntoViewSpec(raviloHPad), content = content)
}

/** FR-9 — the Details tab: two columns. Left, the cut synopsis whole, Genres (each a focus stop), Audio, Subtitles, the watched count; right, About. */
@Composable
internal fun DetailsTab(
    synopsis: String?,
    genres: List<String>,
    audio: List<String>,
    subtitles: List<dev.jellystructure.shared.tv.SubtitleVariant>,
    watchedLine: String?,
    about: dev.jellystructure.shared.tv.AboutFacts?,
    series: Boolean,
    genreFR: FocusRequester,
    paging: DetailsPaging,
    onUp: () -> Unit,
    onGenre: ((List<String>) -> Unit)?,
) {
    val colors = RaviloTheme.colors
    // DEB-10668 (FR-9) — on the TV the tab is a window the page's foot ends, and Down and Up on a chip page its content.
    val window = LocalTitleBodyHeight.current
    Box(if (window == null) Modifier else Modifier.heightIn(max = window).onSizeChanged { paging.stepPx = it.height * 3 / 4 }.verticalScroll(paging.scroll)) {
    Row(Modifier.fillMaxWidth().testTag(TitleTabsTags.DETAILS).padding(horizontal = raviloHPad), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            synopsis?.let { DescriptionText(it, color = colors.text, fontSize = 15.sp, modifier = Modifier.testTag(TitleTabsTags.SYNOPSIS_FULL)) }
            if (genres.isNotEmpty()) DetailsGroup(str(if (genres.size == 1) "detail.genre" else "detail.genres")) {
                // Every genre as a chip, each one a focus stop that opens that genre's page (R221); Up returns to the open tab.
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    genres.forEachIndexed { i, g ->
                        dev.jellystructure.ravilo.ui.components.GenreChip(
                            text = g, lead = i == 0, focusRequester = if (i == 0) genreFR else null,
                            onUp = { if (window == null || !paging.up()) onUp() },
                            onDown = if (window == null) null else {{ paging.down() }},
                            onSelect = onGenre?.let { { it(listOf(g)) } },
                        )
                    }
                }
            }
            if (audio.isNotEmpty()) DetailsGroup(str("fd.audio")) { LanguageNames(audio) }
            if (subtitles.isNotEmpty()) DetailsGroup(str("fd.subs")) { LanguageEntries(subtitles) }
            watchedLine?.let { Text(it, color = colors.textSecondary, fontSize = 15.sp) }
        }
        Column(Modifier.weight(1f)) {
            about?.let { AboutSection(it, series = series, twoColumns = false) }
        }
    }
    }
}

/** Between the two spoken parts of the *Coming* card (its date, then its episode): a pause, not prose. */
private const val SEPARATOR = ". "
