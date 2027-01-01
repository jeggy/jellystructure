package dev.jellystructure.ravilo.ui.screens

import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.components.ButtonStyle
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.components.FlagsLineSizes
import dev.jellystructure.ravilo.ui.components.TitleFlagsLine
import dev.jellystructure.ravilo.ui.components.TitleLogoOrText
import dev.jellystructure.ravilo.ui.components.TrailerOverlay
import dev.jellystructure.ravilo.ui.components.castConnectedDeviceName
import dev.jellystructure.ravilo.ui.components.continueMoreItem
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MovieDetail

/**
 * DEB-9839 (DEB-10127, FR-18 to FR-20) — the film page on the phone: a hero of about 330 dp, the primary line (Play, then My List ·
 * Download · More as icon buttons with no word), the tab row (it sticks under the top bar) and one tab's content at a time. The
 * minutes left, then a download's percent, wait or failure, are lines under the primary line. Its hero has the flags line under the meta line (FR-22); the tabs are *Details · Cast & Crew · More Like This* (FR-23), More Like This three across and Cast & Crew a list (FR-24), and a sideways swipe changes tab (FR-26, DEB-10872). Server-pushed state only.
 */
@Composable
internal fun MoviePhoneLoaded(
    detail: MovieDetail,
    overlay: Map<String, CardPlayState>,
    onPlay: (MovieDetail) -> Unit,
    onMarkPlayed: (Boolean) -> Unit,
    onMarkFavorite: (Boolean) -> Unit,
    onContinueHidden: (Boolean) -> Unit,
    onRelatedSelect: (MediaCard) -> Unit,
    onPlayExtra: (MovieDetail, dev.jellystructure.shared.tv.TvExtra) -> Unit = { _, _ -> },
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
    val scroll = rememberScrollState()
    val returnFocus = remember(detail.card.id) { returnTarget?.take() }
    // The page's own downloads: the phone's Download button, null on a server whose config does not say `downloads` (FR-19).
    val downloads = dev.jellystructure.ravilo.ui.downloads.LocalDownloads.current
    val downloadsAllowed = downloads?.allowed?.collectAsState()?.value != false
    // DEB-10206 (FR-2) — the config says this viewer is switched off, so there is no controller but the line still shows.
    val downloadsOff = dev.jellystructure.ravilo.ui.downloads.LocalDownloadsOff.current
    val downloadPanel = if (downloads != null) dev.jellystructure.ravilo.ui.downloads.rememberTitleDownloadPanel(
        downloads,
        dev.jellystructure.ravilo.ui.downloads.DownloadTarget(itemId = detail.card.id, kind = "movie", title = detail.card.title, runtimeMinutes = detail.runtime),
        onPlay = { onPlay(detail) },
    ) else null
    val playedHere = overlay[detail.card.id]?.played
    LaunchedEffect(downloads, detail.card.id, playedHere) { if (playedHere != null) downloads?.observe(detail.card.id, playedHere) }

    fun park(focus: DetailReturnFocus) { returnTarget?.remember(focus, ListScroll(0, scroll.value)) }
    LaunchedEffect(Unit) {
        if (anotherEntryFocus && onAnother != null) onAnotherFocused()   // a touch screen has no focus to keep: the mark is spent
        returnFocus?.second?.takeIf { it.offset > 0 }?.let { runCatching { scroll.scrollTo(it.offset) } }
    }

    // ── the tabs (FR-5) ──
    val flagsAny = detail.audioLanguages.isNotEmpty() || detail.subtitleLanguages.isNotEmpty()
    val aboutAny = detail.about?.let { dev.jellystructure.ravilo.ui.components.aboutRows(it, false).isNotEmpty() } == true
    var synopsisCut by remember(detail.card.id) { mutableStateOf(false) }
    val collections = remember(detail.collections) { shownCollections(detail.collections) }   // DEB-11815 (DEB-11800 FR-4)
    val pageScope = androidx.compose.runtime.rememberCoroutineScope()
    val tabs = titleTabs(series = false, hasRelated = detail.related.isNotEmpty(), hasCast = detail.cast.isNotEmpty(), hasDetails = detail.genres.isNotEmpty() || flagsAny || aboutAny || synopsisCut, hasExtras = detail.extras.isNotEmpty(), hasCollection = collections.isNotEmpty())
    val extraSections = rememberExtraSections(detail.extras, seriesName = null, seasons = null)
    val extraFRs = remember(detail.card.id, detail.extras.map { it.id }) { detail.extras.associate { it.id to androidx.compose.ui.focus.FocusRequester() } }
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

    // ── the primary line (FR-18 item 2, FR-4) ──
    val ps = overlay[detail.card.id]
    val played = ps?.played == true
    val isResume = ps != null && ps.resumeMs > 0 && !ps.played
    val runtimeMs = detail.runtime.toLong() * 60_000L
    val minsLeft = if (isResume && ps != null && runtimeMs > 0) (minutesLeft(detail.runtime, ps.resumeMs.toFloat() / runtimeMs) ?: 0) else 0
    val castDevice = castConnectedDeviceName()
    val playWord = when {
        castDevice != null -> str("cast.play_on", mapOf("device" to castDevice))
        played -> str("action.play_again")
        isResume -> str("action.resume")
        else -> str("action.play")
    }
    val showMinutes = castDevice == null && !played && isResume && minsLeft > 0
    val spoken = if (showMinutes) str("action.resume_mins_left", mapOf("resume" to str("action.resume"), "n" to minsLeft.toString())) else playWord
    val label = PhonePrimaryLabel(text = playWord, spoken = spoken)
    val progress = if (isResume && ps != null && runtimeMs > 0 && castDevice == null) (ps.resumeMs.toFloat() / runtimeMs).coerceIn(0f, 1f) else null
    val favorite = ps?.favorite == true
    val moreItem = continueMoreItem(ps)

    var moreOpen by remember { mutableStateOf(false) }
    var showTrailer by remember { mutableStateOf(false) }
    val kinds = phoneMoreKinds(hasTrailer = detail.trailer != null, film = true, hasContinueItem = moreItem != null)
    val moreRows = kinds.map { kind ->
        when (kind) {
            PhoneMoreKind.TRAILER -> PhoneMoreRow(kind, TitleTabsTags.TRAILER, str("action.trailer")) { showTrailer = true }
            PhoneMoreKind.MARK -> PhoneMoreRow(kind, TitleTabsTags.MORE_MARK, if (played) str("action.mark_unwatched") else str("action.mark_watched")) { onMarkPlayed(!played) }
            PhoneMoreKind.CONTINUE -> PhoneMoreRow(kind, TitleTabsTags.MORE_CONTINUE, str(moreItem!!.labelKey)) { onContinueHidden(moreItem.hide) }
        }
    }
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
            TitleMeta(detail.card.year, detail.ratingBadge, detail.imdbRating, runtimeLabel(detail.runtime), detail.card.qualityBadge)
            // FR-22 — the flags line, directly under the meta line.
            if (flagsAny) TitleFlagsLine(detail.audioLanguages, detail.subtitleLanguages, Modifier.padding(top = 10.dp).testTag(TitleTabsTags.FLAGS), FlagsLineSizes.Phone)
            detail.synopsis?.let { Spacer(Modifier.height(10.dp)); TitleSynopsis(it) { cut -> synopsisCut = cut } }
        },
        primary = {
            val allowed = downloadPanel != null && downloadsAllowed
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(PhoneLine.ICON_GAP.dp)) {
                PhonePrimaryButton(label, progress, "movie-play", onClick = { park(DetailReturnFocus.Play); onPlay(detail) }, modifier = Modifier.weight(1f))
                PhoneMyListButton(favorite) { onMarkFavorite(!favorite) }
                if (allowed) PhoneDownloadButton(downloadPanel!!.phaseNow(), downloadPanel::onControlClick)
                if (moreRows.isNotEmpty()) PhoneMoreButton { moreOpen = true }
            }
            // Under the line: the minutes, then a download's percent, wait or failure (FR-19), or that this viewer may not download (FR-2).
            if (showMinutes) PhoneSubline(str("fd.min_left", mapOf("n" to minsLeft.toString())), PhoneTitleTags.MINUTES, Modifier.padding(top = 8.dp))
            if (downloadPanel == null) {
                if (downloadsOff) PhoneSubline(str("download.not_allowed"), PhoneTitleTags.NOT_ALLOWED, Modifier.padding(top = 8.dp))
            } else {
                if (!downloadsAllowed) PhoneSubline(str("download.not_allowed"), PhoneTitleTags.NOT_ALLOWED, Modifier.padding(top = 8.dp))
                else downloadPanel.statusText()?.let { PhoneSubline(it, PhoneTitleTags.STATUS, Modifier.padding(top = if (showMinutes) 2.dp else 8.dp), amber = downloadPanel.phaseNow() is dev.jellystructure.ravilo.ui.downloads.DownloadPhase.Failed) }
            }
            // Surprise me's next title keeps today's phone button, on its own line under the primary line (and the minutes).
            if (onAnother != null) Box(Modifier.padding(top = 10.dp)) {
                RaviloButton(label = str("detail.another"), style = ButtonStyle.GHOST, modifier = Modifier.widthIn(min = 150.dp), onSelect = onAnother)
            }
        },
        tabs = tabs, open = openTab, onOpen = { openTabState = it },
        content = { tab ->
            when (tab) {
                TitleTab.RELATED -> PhoneRelatedGrid(detail.related) { card -> park(DetailReturnFocus.Related(card.id)); onRelatedSelect(card) }
                TitleTab.EXTRAS -> PhoneExtrasList(
                    extraSections, extraFRs, onFocused = {},
                    onSelect = { extra -> park(DetailReturnFocus.Extra(extra.id)); onPlayExtra(detail, extra) },
                )
                TitleTab.COLLECTION -> PhoneCollectionTab(
                    collections, openedId = detail.card.id,
                    onThisTitle = { pageScope.launch { scroll.animateScrollTo(0) } },   // a touch screen has no focus to return: the tap takes the page back up to the primary line
                    onSelect = { collection, card -> park(DetailReturnFocus.Collection(collection.id, card.id)); onRelatedSelect(card) },
                )
                TitleTab.CAST -> PhoneCastList(
                    detail.cast.distinctPeople(),
                    onCastSelect?.let { cb -> { person -> park(DetailReturnFocus.Cast(person.id)); cb(person, detail.card.title) } },
                )
                TitleTab.DETAILS -> PhoneDetailsTab(
                    synopsis = detail.synopsis.takeIf { synopsisCut },
                    genres = detail.genres, audio = detail.audioLanguages, subtitles = dev.jellystructure.shared.tv.subtitleEntriesOf(detail.subtitleVariants, detail.subtitleLanguages), watchedLine = null,
                    about = detail.about, series = false,
                    onGenre = onGenreSelect?.let { cb -> { values: List<String> -> park(DetailReturnFocus.Genre); cb(values, detail.card.title) } },
                )
                else -> {}
            }
        },
        overlays = {
            PhoneMoreSheet(visible = moreOpen, rows = moreRows, onDismiss = { moreOpen = false })
            downloadPanel?.Overlays()
            val trailer = detail.trailer
            if (showTrailer && trailer != null) TrailerOverlay(trailer = trailer, title = detail.card.title, onClose = { showTrailer = false })
        },
    )    }
}
