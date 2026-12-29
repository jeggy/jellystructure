package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.EdgeBand
import dev.jellystructure.ravilo.ui.focus.requestFocusRetryingOrMoveNative
import dev.jellystructure.ravilo.ui.components.ArrowRow
import dev.jellystructure.ravilo.ui.theme.raviloItemSpacing
import dev.jellystructure.ravilo.ui.theme.raviloRowGap
import dev.jellystructure.ravilo.ui.theme.raviloRowHeadPadB
import dev.jellystructure.ravilo.ui.theme.raviloTrackPadV
import dev.jellystructure.ravilo.ui.components.CheckGlyph
import dev.jellystructure.ravilo.ui.components.RingGlyph
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import dev.jellystructure.ravilo.ui.focus.focusRestorerFromFirstTile
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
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
import dev.jellystructure.ravilo.ui.components.EpisodeCard
import dev.jellystructure.ravilo.ui.components.cardEpisodeCode
import dev.jellystructure.ravilo.ui.components.SortDescendingGlyph
import dev.jellystructure.ravilo.ui.components.DetailSynopsis
import dev.jellystructure.ravilo.ui.components.GenreChipRow
import dev.jellystructure.ravilo.ui.components.ImdbChip
import dev.jellystructure.ravilo.ui.components.MultiEpisodeCard
import dev.jellystructure.ravilo.ui.components.DetailMoreControl
import dev.jellystructure.ravilo.ui.components.continueMoreItem
import dev.jellystructure.ravilo.ui.music.MusicToasts
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.components.SeasonPicker
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.components.TitleLogoOrText
import dev.jellystructure.ravilo.ui.components.TrailerOverlay
import dev.jellystructure.ravilo.ui.focus.reframeFromItsStart
import dev.jellystructure.ravilo.ui.focus.rememberEdgeBringIntoViewSpec
import dev.jellystructure.ravilo.ui.focus.restsAboveTvBottomEdge
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.ravilo.ui.components.castConnectedDeviceName
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.components.DetailHeroScrims
import dev.jellystructure.ravilo.ui.components.HeroPictureLayer
import dev.jellystructure.ravilo.ui.components.heroTextBlock
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.requestFocusRetrying
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.shared.tv.groupedByFile

@Composable
fun SeriesDetailScreen(
    itemId: String,
    store: SeriesDetailStore,
    /** DEB-5839 (FR-4) — the tile this page was opened from; the store holds it for the first load only. */
    card: MediaCard? = null,
    onBack: () -> Unit,
    onPlay: (EpisodePlayContext) -> Unit,
    onRelatedSelect: (MediaCard) -> Unit,
    /** DEB-11525 (DEB-11501 FR-10) — play one of the series' extras; the caller opens the player. */
    onPlayExtra: (dev.jellystructure.shared.tv.SeriesDetail, dev.jellystructure.shared.tv.TvExtra) -> Unit = { _, _ -> },
    // R190 §A — see MovieDetailScreen's identical parameter doc.
    onCastSelect: ((dev.jellystructure.shared.tv.Person, sourceTitle: String) -> Unit)? = null,
    // R221 §B — see MovieDetailScreen's identical parameter doc.
    onGenreSelect: ((genres: List<String>, sourceTitle: String) -> Unit)? = null,
    displayName: String = "",
    onNavSelect: (Int) -> Unit = {},
    onProfile: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    // R343 (FR-R343-5) — Shuffle pressed: the whole shuffled order (see buildShufflePlan).
    onShuffle: (List<EpisodePlayContext>) -> Unit = {},
    // DEB-3984 (FR-12) — set only on a page Surprise me opened: the SURPRISE kicker above the title, and *Another one* beside
    // Play asking for the next title (the caller replaces this page with it). Null = an ordinary detail page.
    onAnother: (() -> Unit)? = null,
    // DEB-4280 — see [MovieDetailScreen].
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
    // 309 (FR-309-3/-6) — 2 s on the page: the speed test, then the encode of the episode Play would play (once the
    // playstate says which); leaving stops it.
    val loadedSeries = (state as? SeriesDetailState.Loaded)?.detail
    val prewarmEp = if (loadedSeries != null && overlay.isNotEmpty()) primaryEpisodeId(loadedSeries, overlay) else null
    LaunchedEffect(prewarmEp) { prewarmEp?.let { store.prewarm.dwell(it, seriesId = loadedSeries?.card?.id) } }
    dev.jellystructure.ravilo.ui.components.PublishPagePlayTarget(prewarmEp)   // R265 FR-R265-7a — the episode Play starts

    // DEB-2349 (FR-5) — the page fades in once over the loading shell; one from `DetailStore`'s cache does not.
    Box(modifier = Modifier.fillMaxSize().background(colors.background).fadeInOnLoad(loading = state is SeriesDetailState.Loading)) {
        when (val s = state) {
            is SeriesDetailState.Loading -> {
                DetailLoadingShell(card = openingCard, page = DetailShellPage.SERIES)
                // DEB-5837 (FR-3) — the real app bar, drawn as when loaded.
                AppBar(navItems = raviloNavItems(), activeNav = LocalTitlePageSection.current, onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, takesReturn = false)
            }
            is SeriesDetailState.Error -> DetailErrorState(kind = s.kind, onRetry = { store.retry() }, onBack = onBack)
            // DEB-6771 — see MovieDetailScreen: one page per title, so a swap between two series pages rebuilds.
            is SeriesDetailState.Loaded -> key(s.detail.card.id) { SeriesDetailLoaded(
                wireDetail = s.detail,
                overlay = overlay,
                onBack = onBack,
                onPlay = onPlay,
                onMarkEpisode = { epId, played -> store.setEpisodePlayed(epId, played) },
                onMarkGroup = { epId, played, ids -> store.setEpisodePlayed(epId, played, ids) },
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
                displayName = displayName,
                onNavSelect = onNavSelect,
                onProfile = onProfile,
                onSearch = onSearch,
                onShuffle = onShuffle,
                onAnother = onAnother,
                anotherEntryFocus = anotherEntryFocus,
                onAnotherFocused = onAnotherFocused,
                returnTarget = store.returnTarget,
            ) }
        }
    }
}

/** R343 (FR-R343-9) — the tags `SeriesDetailFocusTest` walks the page's D-pad path by. */
internal object SeriesDetailTags {
    const val PLAY = "series-play"
    const val ANOTHER = "series-another"   // DEB-4280
    const val NO_EPISODES = "series-no-episodes"   // DEB-5835 (FR-9)
    const val RAIL = "series-rail"
    /** DEB-5501 — the phone's *Download season* chip and the 44 dp row both chips sit on. */
    fun card(id: String) = "series-card-$id"
    fun toggle(id: String) = "series-toggle-$id"
}

/**
 * Phase R179 bug fix: when [ep] belongs to a multi-episode file group (`partCount > 1`), the player is
 * genuinely playing the whole shared file — its on-screen kicker/title used to show just this one
 * episode (e.g. "S1 · E1" / episode 1's own title) even though episodes 2 and 3 play right along with
 * it, reading as if only one episode were showing. Returns the group's (lowest, highest) episode
 * number when [ep] is grouped, else null for the ordinary single-episode case.
 */
internal fun episodeGroupRange(ep: Episode, episodes: List<Episode>): Pair<Int, Int>? {
    if (ep.partCount <= 1 || ep.file.isBlank()) return null
    val nums = episodes.filter { it.file == ep.file }.map { it.episodeNumber }
    val lo = nums.minOrNull() ?: return null
    val hi = nums.maxOrNull() ?: return null
    return if (lo != hi) lo to hi else null
}

/** R346 (FR-R346-5) — the player's kicker and the page's codes are one spelling: `S01E05`, a multi-episode
 *  file `S01E01–E03` (was `S1 · E5` here and `S1E5` beside it). */
private fun episodeKicker(sNum: Int, ep: Episode, episodes: List<Episode>): String = seasonEpisodeCode(sNum, ep, episodes)

/**
 * DEB-2938 (FR-9) — what names an episode where a viewer would see its code (the player's kicker above its title, the
 * button, the resume kicker): on a newest-first series its *when* (*Mon 23 Nov · 21.00*, DEB-5432), else — no date, a
 * multi-episode file's range, or any other series — [seasonEpisodeCode].
 */
internal fun episodeLabel(newestFirst: Boolean, sNum: Int, ep: Episode, episodes: List<Episode>, lang: String): String =
    if (episodeGroupRange(ep, episodes) != null) seasonEpisodeCode(sNum, ep, episodes)
    else episodeName(newestFirst, ep, lang) { seasonEpisodeCode(sNum, ep, episodes) }

/** R309 (FR-R309-4/5) / R346 (FR-R346-5): `S01E01–E03` for a multi-episode file, `S01E04` for a lone
 *  episode — the primary button and the hero's resume line, from the same [episodeGroupRange] the kicker uses. */
internal fun seasonEpisodeCode(sNum: Int, ep: Episode, episodes: List<Episode>): String {
    val range = episodeGroupRange(ep, episodes)
    return if (range != null) dev.jellystructure.shared.tv.episodeCode(sNum, range.first, range.second)
    else dev.jellystructure.shared.tv.episodeCode(sNum, ep.episodeNumber)
}

/** R309 (FR-R309-5): a multi-episode file's title is `up.episodes_range` in the viewer's language
 *  (*Partar 1–3*), the same string its card shows — it was a hard-coded English "Episodes 1-3". */
private fun episodeDisplayTitle(ep: Episode, episodes: List<Episode>, lang: String): String {
    val range = episodeGroupRange(ep, episodes)
    return if (range != null) t("up.episodes_range", lang, mapOf("a" to "${range.first}", "b" to "${range.second}")) else ep.title
}

/** Groups consecutive episodes sharing a physical `file` (a multi-episode release) into one unit;
 *  a lone episode is its own group of 1. Mirrors the episode rail's grouping (below) so the player's
 *  in-player episode picker never shows one entry per contained episode of the same file — bug fix:
 *  it used to map the flat episode list 1:1, so a 3-episode file produced 3 duplicate-looking picker
 *  entries all titled "Episodes 1-3", none of which reflected which file was actually playing. */
internal fun episodeGroups(episodes: List<Episode>): List<List<Episode>> =
    // Bug fix (auto-play-next loop): grouping is by FILE, so two different files that both claim the same
    // episode (a library folder extracted twice, or a mislabelled release) used to become two rail slots
    // carrying the SAME id — the "next" group after episode 1 was episode 1 again, the credits card
    // announced it, and requesting a jump to the id already playing could only be a no-op. It also fed
    // duplicate keys to the rail's LazyRow. The backend now exposes one id per file, but an
    // unscanned/older library can still hand us a collision, so the id is deduped here too: whatever
    // the metadata says, an id occupies exactly one group.
    // R309: one id, one FILE — the parts of a multi-episode file share its one Jellyfin id on purpose,
    // and a per-entry dedupe had kept only part 1 (every such file drew as one 7-minute episode).
    episodes.groupedByFile()

/** DEB-5501 (DEB-3995 FR-8) — the card body's min-height on a phone with downloads, so the line under every card sits on one baseline. */
internal const val EPISODE_BODY_MIN_DP = 106

/**
 * DEB-5501 (FR-8) — what one rail card downloads: the episode, or for a file that holds several the file once. Its parts share the file's
 * one id, so the group's first episode is the one entry; the group's runtime is the file's. [season] gives the season number and name.
 */
internal fun episodeDownloadTarget(
    group: List<Episode>, seriesId: String, seriesTitle: String, season: dev.jellystructure.shared.tv.Season?,
): dev.jellystructure.ravilo.ui.downloads.DownloadTarget {
    val first = group.minByOrNull { it.partIndex } ?: group.first()
    return dev.jellystructure.ravilo.ui.downloads.DownloadTarget(
        itemId = first.id, kind = "episode", title = first.title, seriesId = seriesId, seriesTitle = seriesTitle,
        season = season?.index, seasonCustomName = season?.customName, stillUrl = first.stillUrl, episode = first.episodeNumber, runtimeMinutes = group.sumOf { it.runtime },
    )
}

/** FR-5 — *Download season*'s entries: one per file (a multi-episode file is queued, and counted in the totals, once), in episode order, none for a row with no Jellyfin item. */
internal fun seasonDownloadTargets(
    seriesId: String, seriesTitle: String, season: dev.jellystructure.shared.tv.Season?, episodes: List<Episode>,
): List<dev.jellystructure.ravilo.ui.downloads.DownloadTarget> =
    episodeGroups(episodes).filter { g -> g.any { !it.isCatalogOnly() } }
        .map { episodeDownloadTarget(it, seriesId, seriesTitle, season) }
        .sortedBy { it.episode }

/** The code that names a rail card's download: `S01E05`, or `S01E01–E02` for a file that holds two episodes. */
internal fun episodeDownloadCode(group: List<Episode>, seasonNumber: Int?): String {
    val ordered = group.sortedBy { it.partIndex }
    val first = cardEpisodeCode(seasonNumber, ordered.first().episodeNumber)
    return if (ordered.size > 1) "$first–E${ordered.last().episodeNumber.toString().padStart(2, '0')}" else first
}

internal fun episodeDownloadRef(
    group: List<Episode>, seriesId: String, seriesTitle: String, season: dev.jellystructure.shared.tv.Season?, play: () -> Unit,
) = dev.jellystructure.ravilo.ui.downloads.EpisodeDownloadRef(
    episodeDownloadTarget(group, seriesId, seriesTitle, season), episodeDownloadCode(group, season?.index), play,
)

/** R179 §C.1 — the toggle on a multi-episode card writes every episode in the file, not only the entry point. */
internal fun markGroup(group: List<Episode>, entry: Episode, played: Boolean, onMark: (String, Boolean, List<String>) -> Unit) =
    onMark(entry.id, played, group.map { it.id })

/** Picks the group's natural entry point: in-progress, else first unwatched, else the first episode. */
internal fun groupEntryPoint(group: List<Episode>, overlay: Map<String, CardPlayState>): Episode =
    group.filterNot { it.isCatalogOnly() }.ifEmpty { group }.let { playable ->
        playable.firstOrNull { ep -> overlay[ep.id].let { ps -> ps != null && !ps.played && ps.resumeMs > 0 } }
            ?: playable.firstOrNull { ep -> overlay[ep.id]?.played != true }
            ?: playable.first()
    }

/** One season for the rail. The same entries also form the series-wide play and cast order. */
private fun playerEntriesForSeason(
    season: dev.jellystructure.shared.tv.Season,
    episodes: List<Episode>,
    overlay: Map<String, CardPlayState>,
    lang: String,
    newestFirst: Boolean,
): List<PlayerEpisodeEntry> {
    val sNum = season.index
    return episodeGroups(episodes).filter { group -> season.index == 0 || group.any { !it.isCatalogOnly() } }.map { g ->
        val rep = groupEntryPoint(g, overlay)
        val ps = overlay[rep.id]
        val totalRuntime = g.sumOf { it.runtime }
        val groupWatched = g.all { overlay[it.id]?.played ?: it.playback?.watched ?: false }
        PlayerEpisodeEntry(
            id = rep.id,
            numberLabel = if (g.size > 1) null else rep.episodeNumber.toString(),
            title = episodeDisplayTitle(rep, episodes, lang),
            kicker = episodeLabel(newestFirst, sNum, rep, episodes, lang),
            durationLabel = if (totalRuntime > 0) "${totalRuntime}m" else "",
            progressPct = ps?.playedPct ?: rep.playback?.pct ?: 0f,
            watched = groupWatched,
            stillUrls = g.take(3).map { it.stillUrl },
            segments = g.last().segments,
            seasonPosterUrl = season.posterUrl,
            seasonNumber = sNum, seasonName = season.name, seasonCustomName = season.customName,
            episodeNumber = if (g.size > 1) null else rep.episodeNumber, airDate = rep.airDate,   // DEB-8622 (FR-5)
            overview = rep.overview,   // DEB-10070 (DEB-9778 FR-6)
        )
    }
}

internal fun buildEpisodeContext(
    detail: SeriesDetail,
    seasonIdx: Int,
    episodes: List<Episode>,
    epId: String,
    overlay: Map<String, CardPlayState> = emptyMap(),
    lang: String,
): EpisodePlayContext {
    val season = detail.seasons.getOrNull(seasonIdx)
    val sNum = season?.index ?: (seasonIdx + 1)
    val groups = episodeGroups(episodes).filter { g -> sNum == 0 || g.any { !it.isCatalogOnly() } }
    val groupIdx = groups.indexOfFirst { g -> g.any { it.id == epId } }.coerceAtLeast(0)
    val group = groups.getOrElse(groupIdx) { groups.firstOrNull() ?: episodes.take(1) }
    val ep = group.firstOrNull { it.id == epId } ?: group.firstOrNull() ?: episodes.first()
    val nf = detail.newestFirst   // DEB-2938 (FR-9) — the player's title line names a dated episode by its date
    val entries = season?.let { playerEntriesForSeason(it, episodes, overlay, lang, nf) }.orEmpty()
    val seriesEntries = if (sNum == 0) entries else detail.seasons
        .filter { it.index >= 1 }.sortedBy { it.index }
        .flatMap { playerEntriesForSeason(it, it.episodes, overlay, lang, nf) }
    val orderIndex = entries.getOrNull(groupIdx)?.id?.let { id -> seriesEntries.indexOfFirst { it.id == id } } ?: -1
    // DEB-2939 (FR-13) — nothing follows an episode of a newest-first series, even one not yet seen.
    val nextEp = if (nf || sNum == 0 || orderIndex < 0) null else seriesEntries.getOrNull(orderIndex + 1)
    return EpisodePlayContext(
        episodeId    = epId,
        episodeTitle = episodeDisplayTitle(ep, episodes, lang),
        kicker       = episodeLabel(nf, sNum, ep, episodes, lang),
        nextEpId     = nextEp?.id,
        nextEpLabel  = nextEp?.kicker,
        nextEpTitle  = nextEp?.title,
        episodes     = entries,
        currentEpIndex = groupIdx,
        seriesEpisodes = seriesEntries,
        seriesId = detail.card.id,
        originalLanguage = detail.originalLanguage,
        segments = ep.segments,  // Phase 150 — the CURRENTLY PLAYING episode's own segments
        seriesPosterUrl = detail.card.posterUrl,  // R194
        logoUrl = detail.logoUrl, logoInk = detail.logoInk, seriesName = detail.card.title,  // R303 (FR-R303-2)
        nothingFollows = nf || sNum == 0,
    )
}

/**
 * R343 (FR-R343-5, dev review item 14) — a new shuffle: every counted episode of the series (all seasons of
 * index ≥ 1, specials and unplayable rows out — R346), each once, in random order. A multi-episode file is
 * one entry and plays whole, from its first id. Each entry is the ordinary context for its own season (the
 * player's rail keeps that season in its own order), with the kicker *Shuffle · S02E07* and its next pointing
 * at the next ENTRY, not the next episode; the last entry has no next, so playback ends there (Q6).
 */
internal fun buildShufflePlan(
    detail: SeriesDetail,
    overlay: Map<String, CardPlayState>,
    lang: String,
    random: kotlin.random.Random = kotlin.random.Random.Default,
): List<EpisodePlayContext> {
    val entries = detail.seasons.withIndex().filter { it.value.index >= 1 }.flatMap { (sIdx, season) ->
        episodeGroups(season.episodes).mapNotNull { g -> g.firstOrNull { !it.isCatalogOnly() }?.let { sIdx to it.id } }
    }.shuffled(random)
    val base = entries.map { (sIdx, id) -> buildEpisodeContext(detail, sIdx, detail.seasons[sIdx].episodes, id, overlay, lang) }
    val shuffleWord = t("detail.shuffle", lang)
    return base.mapIndexed { i, ctx ->
        val next = base.getOrNull(i + 1)
        ctx.copy(
            kicker = ctx.kicker?.let { "$shuffleWord · $it" },
            nextEpId = next?.episodeId, nextEpLabel = next?.kicker, nextEpTitle = next?.episodeTitle,
        )
    }
}

/** R343 (FR-R343-9) — internal (not private) so the focus-path test can render it with a fixed detail and overlay. */
@Composable
internal fun SeriesDetailLoaded(
    // DEB-2938 (FR-8) — as the server sent it; the page draws [detail] below, which a newest-first series reverses.
    wireDetail: SeriesDetail,
    overlay: Map<String, CardPlayState>,
    onBack: () -> Unit,
    onPlay: (EpisodePlayContext) -> Unit,
    onMarkEpisode: (String, Boolean) -> Unit,
    /** R179 §C.1 — a multi-episode card's toggle: the entry episode and every id in the card's group. */
    onMarkGroup: (String, Boolean, List<String>) -> Unit = { id, played, _ -> onMarkEpisode(id, played) },
    onMarkFavorite: (Boolean) -> Unit,
    /** DEB-11497 (FR-30) — My List from *More* on the tabbed layouts (the phone's button keeps [onMarkFavorite]): the write, then the note once saved. */
    onMarkFavoriteFromMore: (Boolean) -> Unit = onMarkFavorite,
    /** DEB-5840 (FR-6) — the `⋯` item: true takes the series out of Continue Watching, false puts it back. */
    onContinueHidden: (Boolean) -> Unit = {},
    onRelatedSelect: (MediaCard) -> Unit,
    onPlayExtra: (dev.jellystructure.shared.tv.SeriesDetail, dev.jellystructure.shared.tv.TvExtra) -> Unit = { _, _ -> },
    onCastSelect: ((dev.jellystructure.shared.tv.Person, sourceTitle: String) -> Unit)?,
    onGenreSelect: ((genres: List<String>, sourceTitle: String) -> Unit)?,
    displayName: String,
    onNavSelect: (Int) -> Unit,
    onProfile: (() -> Unit)?,
    onSearch: (() -> Unit)?,
    onShuffle: (List<EpisodePlayContext>) -> Unit = {},
    // DEB-3984 (FR-12) — see [SeriesDetailScreen].
    onAnother: (() -> Unit)? = null,
    anotherEntryFocus: Boolean = false,
    onAnotherFocused: () -> Unit = {},
    // R350 (FR-R350-2) — the store's, so it outlives this page; null = nothing to come back to.
    returnTarget: SeriesReturnTarget? = null,
) {
    // DEB-9839 — every layout draws the page in tabs under a lean hero: the TV and the computer (DEB-10103), the phone in its own shape (DEB-10127, FR-18 to FR-20).
    if (drawsTitleTabs()) {
        SeriesTabsLoaded(
            wireDetail = wireDetail, overlay = overlay, onBack = onBack, onPlay = onPlay, onMarkEpisode = onMarkEpisode, onMarkGroup = onMarkGroup,
            onMarkFavorite = onMarkFavorite, onMarkFavoriteFromMore = onMarkFavoriteFromMore, onContinueHidden = onContinueHidden, onRelatedSelect = onRelatedSelect, onPlayExtra = onPlayExtra, onCastSelect = onCastSelect,
            onGenreSelect = onGenreSelect, onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, onShuffle = onShuffle,
            onAnother = onAnother, anotherEntryFocus = anotherEntryFocus, onAnotherFocused = onAnotherFocused, returnTarget = returnTarget,
        )
        return
    }
    SeriesPhoneLoaded(
        wireDetail = wireDetail, overlay = overlay, onPlay = onPlay, onMarkEpisode = onMarkEpisode, onMarkGroup = onMarkGroup,
        onMarkFavorite = onMarkFavorite, onContinueHidden = onContinueHidden, onRelatedSelect = onRelatedSelect, onPlayExtra = onPlayExtra, onCastSelect = onCastSelect,
        onGenreSelect = onGenreSelect, onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, onShuffle = onShuffle,
        onAnother = onAnother, anotherEntryFocus = anotherEntryFocus, onAnotherFocused = onAnotherFocused, returnTarget = returnTarget,
    )
}

/**
 * DEB-2938 (FR-12) — the hero's two pills on a newest-first series. The first is a property of the series, *Newest
 * first* with a sort-descending glyph (a screen reader says `detail.newest_first_a11y`); the second is the viewer's
 * state, *New Episode* or *Caught up* (✓), and is absent otherwise. Neither takes focus.
 */
@Composable
internal fun NewestFirstPills(state: NewestState) {
    val colors = RaviloTheme.colors
    val shape = RoundedCornerShape(24.dp)
    val a11y = str("detail.newest_first_a11y")
    @Composable
    fun Pill(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Row(
        modifier = modifier.clip(shape).background(Color.Black.copy(alpha = 0.4f)).border(1.dp, colors.textDim.copy(alpha = 0.35f), shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill(Modifier.semantics { contentDescription = a11y }) {
            SortDescendingGlyph(colors.textSecondary, 16.dp)
            Spacer(Modifier.width(7.dp))
            Text(str("browse.sort.newest"), color = colors.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        when (state) {
            NewestState.NEW_EPISODE -> Pill {
                Box(modifier = Modifier.size(7.dp).background(colors.accent, CircleShape))
                Spacer(Modifier.width(7.dp))
                Text(str("up.new_episode"), color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            NewestState.CAUGHT_UP -> Pill {
                CheckGlyph(colors.badgeWatched, 14.dp)
                Spacer(Modifier.width(6.dp))
                Text(str("detail.caught_up"), color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            NewestState.NONE -> {}
        }
    }
}

/** R343 (FR-R343-2) — *✓ All {n} episodes watched*, in the accent line's place on a finished series. */
@Composable
internal fun FinishedHint(total: Int, modifier: Modifier) {
    val colors = RaviloTheme.colors
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        CheckGlyph(colors.accent, 14.dp)   // R315 — drawn, not typed
        Spacer(Modifier.width(6.dp))
        Text(
            text = str("detail.all_watched", mapOf("n" to total.toString())),
            color = colors.accent,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
