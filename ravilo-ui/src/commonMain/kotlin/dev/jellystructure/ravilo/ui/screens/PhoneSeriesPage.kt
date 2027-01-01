package dev.jellystructure.ravilo.ui.screens

import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.components.ButtonStyle
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.components.TitleLogoOrText
import dev.jellystructure.ravilo.ui.components.TitleFlagsLine
import dev.jellystructure.ravilo.ui.components.FlagsLineSizes
import dev.jellystructure.ravilo.ui.components.TrailerOverlay
import dev.jellystructure.ravilo.ui.components.castConnectedDeviceName
import dev.jellystructure.ravilo.ui.components.continueMoreItem
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.SeriesDetail

/**
 * DEB-9839 (DEB-10127, FR-18 to FR-20) — the series page on the phone: a hero of about 330 dp (its flags line under the meta line, FR-22), the primary
 * line (Play, then My List · More as icon buttons with no word, the minutes left under it), the tab row (*Episodes · Details · Cast & Crew · More Like
 * This*, FR-23), and the Episodes tab with its season line (*Season 2 ▾ · 3 of 10 watched*, then *Download season* and *Shuffle* as round buttons)
 * over the episodes as a vertical list, each row with FR-19's line under it (DEB-10872, FR-26). The season control opens a sheet. A sideways swipe on
 * the open tab changes tab ([PhoneTabPager]). Server-pushed state only: the playstate overlay and the detail.
 */
@Composable
internal fun SeriesPhoneLoaded(
    wireDetail: SeriesDetail,
    overlay: Map<String, CardPlayState>,
    onPlay: (EpisodePlayContext) -> Unit,
    onMarkEpisode: (String, Boolean) -> Unit,
    onMarkGroup: (String, Boolean, List<String>) -> Unit,
    onMarkFavorite: (Boolean) -> Unit,
    onContinueHidden: (Boolean) -> Unit,
    onRelatedSelect: (MediaCard) -> Unit,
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
    val scroll = rememberScrollState()

    // R350 (FR-R350-2) — the control that started playback, read once as the page is rebuilt on the way back.
    val returnFocus = remember(detail.card.id) {
        returnTarget?.take()?.let { f -> if (f is SeriesReturnFocus.EpisodeId) returnFocusFor(detail.seasons, f.episodeId) else f }
    }
    val returnSeason = returnFocus?.seasonIdx?.takeIf { it in detail.seasons.indices }
    var selectedSeasonIdx by remember(detail.card.id) { mutableIntStateOf(returnSeason ?: 0) }
    var autoSeasonDone by remember(detail.card.id) { mutableStateOf(returnSeason != null) }
    LaunchedEffect(overlay, detail.card.id) {
        if (!autoSeasonDone && overlay.isNotEmpty()) {
            autoSeasonDone = true
            selectedSeasonIdx = openingSeasonIndex(detail.seasons, overlay, primaryEpisodeId(detail, overlay))
        }
    }
    val currentSeason = detail.seasons.getOrNull(selectedSeasonIdx)
    val episodes: List<Episode> = currentSeason?.episodes ?: emptyList()

    // DEB-4070 (DEB-3995 FR-5) — *Download season* and the line's control under each card: null on a server whose config does not say `downloads`.
    val downloads = dev.jellystructure.ravilo.ui.downloads.LocalDownloads.current
    val downloadsAllowed = downloads?.allowed?.collectAsState()?.value != false
    val seasonPanel = if (downloads != null) dev.jellystructure.ravilo.ui.downloads.rememberSeasonDownloadPanel(
        downloads, seasonDownloadTargets(detail.card.id, detail.card.title, currentSeason, episodes),
    ) else null
    val episodeRail = if (downloads != null && downloadsAllowed) dev.jellystructure.ravilo.ui.downloads.rememberEpisodeDownloadRail(downloads) else null
    LaunchedEffect(downloads, overlay) { if (downloads != null) overlay.forEach { (id, ps) -> downloads.observe(id, ps.played) } }

    val allEps = remember(detail) { detail.seasons.flatMap { it.episodes } }
    val counted = remember(detail) { countedEpisodes(detail.seasons) }
    val overlayLoaded = overlay.isNotEmpty()
    val watchedCount = remember(counted, overlay) { counted.count { ep -> overlay[ep.id]?.played == true } }
    val finished = remember(counted, overlay) { overlayLoaded && seriesFinished(counted, overlay) }
    val resumeEpId: String? = remember(allEps, overlay) { primaryEpisodeId(detail, overlay) }
    val startOverMode = remember(finished, overlay) { !nf && finished && rewatchEpisodeId(detail, overlay) == null }
    val canShuffle = detail.shuffle && !nf && counted.size >= 9
    val startShuffle: () -> Unit = {
        val plan = buildShufflePlan(detail, overlay, lang)
        if (plan.isNotEmpty()) {
            returnTarget?.remember(SeriesReturnFocus.Shuffle(selectedSeasonIdx))
            onShuffle(plan)
        }
    }
    fun here() = ListScroll(0, scroll.value)
    val playCard: (cardId: String, ctx: EpisodePlayContext) -> Unit = { cardId, ctx ->
        returnTarget?.remember(SeriesReturnFocus.Episode(selectedSeasonIdx, cardId, here()))
        onPlay(ctx)
    }

    // ── the list (FR-26): it starts at the season's first episode, so the page is not scrolled away from its hero to the UP NEXT row ──
    val railGroups = remember(episodes) { episodeGroups(episodes) }
    val newRibbon = nf && newestState(detail, overlay) == NewestState.NEW_EPISODE
    val coming: ComingCard? = remember(detail, finished) {
        detail.nextAiring?.takeIf { !finished || nf }?.let { na ->
            ComingCard(na.airDate, dev.jellystructure.shared.tv.episodeCode(na.season, na.episode), na.title)
        }
    }
    val comingSeasonIdx = remember(detail) { detail.nextAiring?.let { comingCardSeasonIndex(detail.seasons, it.season) } }
    val comingHere = coming != null && comingSeasonIdx == selectedSeasonIdx && !finished
    val comingLeads = comingHere && nf

    LaunchedEffect(Unit) {
        if (anotherEntryFocus && onAnother != null && returnFocus == null) onAnotherFocused()   // a touch screen has no focus to keep: the mark is spent
        val at = when (returnFocus) {
            is SeriesReturnFocus.Cast -> returnFocus.scroll
            is SeriesReturnFocus.Related -> returnFocus.scroll
            is SeriesReturnFocus.Genre -> returnFocus.scroll
            is SeriesReturnFocus.Extra -> returnFocus.scroll
            is SeriesReturnFocus.Collection -> returnFocus.scroll
            is SeriesReturnFocus.Play -> returnFocus.scroll
            is SeriesReturnFocus.Episode -> returnFocus.scroll   // FR-26 — the page where its list was left
            else -> null
        }
        at?.takeIf { it.offset > 0 }?.let { runCatching { scroll.scrollTo(it.offset) } }
    }

    // ── the tabs (FR-5) ──
    val flagsAny = detail.audioLanguages.isNotEmpty() || detail.subtitleLanguages.isNotEmpty()
    val aboutAny = detail.about?.let { dev.jellystructure.ravilo.ui.components.aboutRows(it, true).isNotEmpty() } == true
    var synopsisCut by remember(detail.card.id) { mutableStateOf(false) }
    val collections = remember(detail.collections) { shownCollections(detail.collections) }   // DEB-11815 (DEB-11800 FR-4)
    val pageScope = androidx.compose.runtime.rememberCoroutineScope()
    val tabs = titleTabs(series = true, hasRelated = detail.related.isNotEmpty(), hasCast = detail.cast.isNotEmpty(), hasDetails = detail.genres.isNotEmpty() || flagsAny || aboutAny || synopsisCut, hasExtras = detail.extras.isNotEmpty(), hasCollection = collections.isNotEmpty())
    val extraSections = rememberExtraSections(detail.extras, seriesName = detail.card.title, seasons = detail.seasons)
    val extraFRs = remember(detail.card.id, detail.extras.map { it.id }) { detail.extras.associate { it.id to androidx.compose.ui.focus.FocusRequester() } }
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

    // ── the primary line (FR-18 item 2, FR-4) ──
    val resumeShort = resumeEpId?.let { rid ->
        val season = detail.seasons.firstOrNull { s -> s.episodes.any { it.id == rid } }
        val ep = season?.episodes?.firstOrNull { it.id == rid }
        if (season != null && ep != null) episodeLabel(nf, season.index, ep, season.episodes, lang) else null
    }
    val targetInProgress = resumeEpId?.let { overlay[it] }?.let { !it.played && it.resumeMs > 0 } == true
    val hasResume = overlayLoaded && resumeEpId != null && !startOverMode && (targetInProgress || seriesStarted(counted, overlay))
    val startOverNow = startOverMode && detail.startOver
    val playTarget = seriesPlayTarget(detail.seasons, selectedSeasonIdx, resumeEpId)
    val castDevice = castConnectedDeviceName()
    val resumeProgress: Float? = if (hasResume && targetInProgress && resumeEpId != null) {
        val season = detail.seasons.firstOrNull { s -> s.episodes.any { it.id == resumeEpId } }
        val group = season?.episodes?.let { eps -> episodeGroups(eps).firstOrNull { g -> g.any { it.id == resumeEpId } } }
        val runtime = group?.sumOf { it.runtime } ?: 0
        overlay[resumeEpId]?.let { if (it.playedPct > 0f) it.playedPct else if (runtime > 0) it.resumeMs / (runtime * 60_000f) else 0f }
    } else null
    val resumeMinutes = if (resumeProgress != null && resumeEpId != null) {
        val season = detail.seasons.firstOrNull { s -> s.episodes.any { it.id == resumeEpId } }
        val group = season?.episodes?.let { eps -> episodeGroups(eps).firstOrNull { g -> g.any { it.id == resumeEpId } } }
        minutesLeft(group?.sumOf { it.runtime } ?: 0, resumeProgress)
    } else null
    val showMinutes = castDevice == null && !nf && !startOverNow && hasResume && resumeShort != null && resumeMinutes != null
    val verbOf: (String) -> PhonePrimaryLabel = { verb -> PhonePrimaryLabel("$verb · $resumeShort", verb = verb, code = resumeShort) }
    val label = when {
        castDevice != null -> str("cast.play_on", mapOf("device" to castDevice)).let { on -> if (resumeShort != null) verbOf(on) else PhonePrimaryLabel(on) }
        nf -> PhonePrimaryLabel(newestButtonLabel(resumeShort, targetInProgress, lang))
        startOverNow && resumeShort != null -> verbOf(str("detail.start_over"))
        hasResume && resumeShort != null -> verbOf(str("action.resume")).let { l ->
            if (showMinutes) l.copy(spoken = str("detail.resume_episode", mapOf("resume" to str("action.resume"), "code" to resumeShort, "n" to resumeMinutes.toString()))) else l
        }
        resumeShort != null -> verbOf(str("action.play"))
        else -> PhonePrimaryLabel(str("action.play"))
    }
    val favorite = overlay[detail.card.id]?.favorite == true
    val moreItem = continueMoreItem(overlay[detail.card.id])
    var moreOpen by remember { mutableStateOf(false) }
    var showTrailer by remember { mutableStateOf(false) }
    var seasonSheetOpen by remember { mutableStateOf(false) }
    val kinds = phoneMoreKinds(hasTrailer = detail.trailer != null, film = false, hasContinueItem = moreItem != null)
    val moreRows = kinds.map { kind ->
        when (kind) {
            PhoneMoreKind.TRAILER -> PhoneMoreRow(kind, TitleTabsTags.TRAILER, str("action.trailer")) { showTrailer = true }
            else -> PhoneMoreRow(kind, TitleTabsTags.MORE_CONTINUE, str(moreItem!!.labelKey)) { onContinueHidden(moreItem.hide) }
        }
    }

    // ── the season line (FR-19) ──
    val hasSeasonControl = detail.seasons.size >= 2
    val seasonWatched = episodes.count { overlay[it.id]?.played == true }
    val countLabel = if (overlayLoaded && !nf && episodes.isNotEmpty()) str("detail.season_watched", mapOf("w" to seasonWatched.toString(), "n" to episodes.size.toString())) else null
    val navItems = raviloNavItems()

    androidx.compose.runtime.CompositionLocalProvider(LocalCollectionCount provides collections.size) {
    PhoneTitlePage(
        backdropUrl = detail.card.backdropUrl ?: detail.card.posterUrl,
        scroll = scroll,
        appBar = { scrolled -> AppBar(navItems = navItems, activeNav = -1, onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, scrolled = scrolled, opaque = scrolled) },
        heroText = {
            if (onAnother != null) dev.jellystructure.ravilo.ui.components.SurpriseKicker()
            TitleLogoOrText(logoUrl = detail.logoUrl, logoInk = detail.logoInk, title = detail.card.title, logoModifier = Modifier.height(64.dp).widthIn(max = 300.dp))
            Spacer(Modifier.height(8.dp))
            TitleMeta(detail.card.year, detail.ratingBadge, detail.imdbRating, seasonCountLabel(detail.seasons.count { it.index >= 1 }), detail.card.qualityBadge)
            // FR-22 — the flags line, directly under the meta line and above the status line.
            if (flagsAny) TitleFlagsLine(detail.audioLanguages, detail.subtitleLanguages, Modifier.padding(top = 10.dp).testTag(TitleTabsTags.FLAGS), FlagsLineSizes.Phone)
            // FR-3 — the status line, only when it has something to say.
            if (finished || nf) {
                Spacer(Modifier.height(8.dp))
                Column(Modifier.testTag(TitleTabsTags.STATUS), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (finished && !nf) {
                        FinishedHint(counted.size, Modifier)
                        detail.nextAiring?.let { na ->
                            Text(
                                buildString {
                                    append(str("sonarr.next_ep"))
                                    append(" · ").append(dev.jellystructure.shared.tv.episodeCode(na.season, na.episode))
                                    if (!na.title.isNullOrBlank()) append(" · ").append(na.title)
                                    append(" · ").append(nextAiringText(na.airDate, lang))
                                },
                                color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora, maxLines = 2,
                            )
                        }
                    } else NewestFirstPills(newestState(detail, overlay))
                }
            }
            detail.synopsis?.let { Spacer(Modifier.height(10.dp)); TitleSynopsis(it) { cut -> synopsisCut = cut } }
        },
        primary = {
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(PhoneLine.ICON_GAP.dp), verticalAlignment = Alignment.CenterVertically) {
                if (playTarget != null) PhonePrimaryButton(
                    label, resumeProgress, SeriesDetailTags.PLAY, modifier = Modifier.weight(1f),
                    onClick = {
                        val (epId, sIdx) = playTarget
                        val seasonEps = detail.seasons.getOrNull(sIdx)?.episodes ?: episodes
                        returnTarget?.remember(SeriesReturnFocus.Play(selectedSeasonIdx, here()))
                        onPlay(buildEpisodeContext(detail, sIdx, seasonEps, epId, overlay, lang).copy(startOver = startOverNow))
                    },
                ) else Text(str("detail.no_episodes"), color = colors.textSecondary, fontSize = 15.sp, modifier = Modifier.weight(1f).testTag(SeriesDetailTags.NO_EPISODES))
                PhoneMyListButton(favorite) { onMarkFavorite(!favorite) }
                if (moreRows.isNotEmpty()) PhoneMoreButton { moreOpen = true }
            }
            if (showMinutes) PhoneSubline(str("fd.min_left", mapOf("n" to resumeMinutes.toString())), PhoneTitleTags.MINUTES, Modifier.padding(top = 8.dp))
            if (onAnother != null) Box(Modifier.padding(top = 10.dp)) {
                RaviloButton(label = str("detail.another"), style = ButtonStyle.GHOST, modifier = Modifier.widthIn(min = 150.dp).testTag(SeriesDetailTags.ANOTHER), onSelect = onAnother)
            }
        },
        tabs = tabs, open = openTab, onOpen = { openTabState = it },
        content = { tab ->
            when (tab) {
                TitleTab.EPISODES -> Column {
                    PhoneSeasonLine(
                        season = if (hasSeasonControl) str("detail.season_n", mapOf("n" to (currentSeason?.index ?: 1).toString())) else null,
                        count = countLabel, onOpenSeasons = { seasonSheetOpen = true },
                        downloadName = if (seasonPanel != null && downloadsAllowed) str("download.season") else null,
                        onDownload = { seasonPanel?.open("${detail.card.title} · ${currentSeason?.name.orEmpty()}") },
                        shuffleName = if (canShuffle) str("detail.shuffle") else null, onShuffle = startShuffle,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (episodes.isEmpty()) Text(str("detail.no_episodes"), color = colors.textSecondary, fontSize = 15.sp, modifier = Modifier.padding(horizontal = raviloHPad))
                    else androidx.compose.runtime.key(selectedSeasonIdx) {
                        Column(Modifier.testTag(SeriesDetailTags.RAIL)) {
                            if (comingLeads) PhoneComingRow(coming!!)
                            railGroups.forEach { group ->
                                androidx.compose.runtime.key(group.first().id) {
                                    val first = group.first()
                                    val dl = episodeRail?.takeIf { !group.all { it.isCatalogOnly() } }   // DEB-5501 — a row with no Jellyfin item has nothing to download
                                    val target = if (group.size > 1) groupEntryPoint(group, overlay) else first
                                    val control: (@Composable () -> Unit)? = dl?.let { rail -> {
                                        rail.Control(episodeDownloadRef(group, detail.card.id, detail.card.title, currentSeason) {
                                            playCard(first.id, buildEpisodeContext(detail, selectedSeasonIdx, episodes, target.id, overlay, lang))
                                        })
                                    } }
                                    val watched = if (group.size > 1) group.all { overlay[it.id]?.played == true } else overlay[first.id]?.played == true
                                    PhoneEpisodeRow(
                                        group = group, seasonNumber = currentSeason?.index, overlay = overlay,
                                        isResume = overlayLoaded && !nf && group.any { it.id == resumeEpId },
                                        newRibbon = newRibbon && group.any { it.id == newest?.id },
                                        downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(first.id),
                                        airLabel = if (nf && group.size == 1) airWhenLabel(first) else null,
                                        toggle = {
                                            PhoneWatchToggle(watched, SeriesDetailTags.toggle(first.id)) {
                                                if (group.size > 1) markGroup(group, target, !watched, onMarkGroup) else onMarkEpisode(first.id, !watched)
                                            }
                                        },
                                        control = control, cardTag = SeriesDetailTags.card(first.id),
                                        onSelect = { playCard(first.id, buildEpisodeContext(detail, selectedSeasonIdx, episodes, target.id, overlay, lang)) },
                                    )
                                }
                            }
                            if (comingHere && !comingLeads) PhoneComingRow(coming!!)
                        }
                    }
                }
                TitleTab.EXTRAS -> PhoneExtrasList(
                    extraSections, extraFRs, onFocused = {},
                    onSelect = { extra -> returnTarget?.remember(SeriesReturnFocus.Extra(selectedSeasonIdx, extra.id, here())); onPlayExtra(detail, extra) },
                )
                TitleTab.RELATED -> PhoneRelatedGrid(detail.related) { card ->
                    returnTarget?.remember(SeriesReturnFocus.Related(selectedSeasonIdx, card.id, here())); onRelatedSelect(card)
                }
                TitleTab.COLLECTION -> PhoneCollectionTab(
                    collections, openedId = detail.card.id,
                    onThisTitle = { pageScope.launch { scroll.animateScrollTo(0) } },   // a touch screen has no focus to return: the tap takes the page back up to the primary line
                    onSelect = { collection, card -> returnTarget?.remember(SeriesReturnFocus.Collection(selectedSeasonIdx, collection.id, card.id, here())); onRelatedSelect(card) },
                )
                TitleTab.CAST -> PhoneCastList(
                    detail.cast.distinctPeople(),
                    onCastSelect?.let { cb -> { person -> returnTarget?.remember(SeriesReturnFocus.Cast(selectedSeasonIdx, person.id, here())); cb(person, detail.card.title) } },
                )
                TitleTab.DETAILS -> PhoneDetailsTab(
                    synopsis = detail.synopsis.takeIf { synopsisCut },
                    genres = detail.genres, audio = detail.audioLanguages, subtitles = dev.jellystructure.shared.tv.subtitleEntriesOf(detail.subtitleVariants, detail.subtitleLanguages),
                    watchedLine = if (!nf && !finished && overlayLoaded && counted.isNotEmpty()) str("detail.episodes_watched", mapOf("watched" to watchedCount.toString(), "total" to counted.size.toString())) else null,
                    about = detail.about, series = true,
                    onGenre = onGenreSelect?.let { cb -> { values: List<String> -> returnTarget?.remember(SeriesReturnFocus.Genre(selectedSeasonIdx, here())); cb(values, detail.card.title) } },
                )
            }
        },
        overlays = {
            val rows = detail.seasons.mapIndexed { i, s ->
                SeasonListRow(i, str("detail.season_n", mapOf("n" to s.index.toString())),
                    if (nf || !overlayLoaded) null else str("detail.season_watched", mapOf("w" to s.episodes.count { overlay[it.id]?.played == true }.toString(), "n" to s.episodes.size.toString())))
            }
            PhoneSeasonSheet(
                visible = seasonSheetOpen, rows = rows, shown = selectedSeasonIdx,
                onChoose = { i -> selectedSeasonIdx = i; autoSeasonDone = true; seasonSheetOpen = false },
                onDismiss = { seasonSheetOpen = false },
            )
            PhoneMoreSheet(visible = moreOpen, rows = moreRows, onDismiss = { moreOpen = false })
            seasonPanel?.Overlays()
            episodeRail?.Overlays()
            val trailer = detail.trailer
            if (showTrailer && trailer != null) TrailerOverlay(trailer = trailer, title = detail.card.title, onClose = { showTrailer = false })
        },
    )    }
}
