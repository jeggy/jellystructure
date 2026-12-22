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
                AppBar(navItems = raviloNavItems(), activeNav = -1, onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, takesReturn = false)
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
                onContinueHidden = { hide ->
                    store.setContinueHidden(hide) { MusicToasts.show(t(if (hide) "toast.continue_removed" else "toast.continue_restored", lang)) }
                },
                onRelatedSelect = onRelatedSelect,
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
    const val SHUFFLE_CHIP = "series-shuffle-chip"
    /** DEB-5501 — the phone's *Download season* chip and the 44 dp row both chips sit on. */
    const val DOWNLOAD_CHIP = "series-download-chip"
    const val CHIP_ROW = "series-chip-row"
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

private fun episodeDownloadRef(
    group: List<Episode>, seriesId: String, seriesTitle: String, season: dev.jellystructure.shared.tv.Season?, play: () -> Unit,
) = dev.jellystructure.ravilo.ui.downloads.EpisodeDownloadRef(
    episodeDownloadTarget(group, seriesId, seriesTitle, season), episodeDownloadCode(group, season?.index), play,
)

/**
 * DEB-5501 (FR-8) — the line under a card: 320 × 44 dp, the Watched toggle at its start and, on a phone with downloads, the download control at
 * its end, flush with the card's right edge. Without [control] it is today's lone toggle.
 */
@Composable
private fun EpisodeLine(toggle: @Composable () -> Unit, control: (@Composable () -> Unit)?) {
    if (control == null) { toggle(); return }
    Row(Modifier.width(320.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        toggle()
        Spacer(Modifier.weight(1f))
        control()
    }
}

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
    /** DEB-5840 (FR-6) — the `⋯` item: true takes the series out of Continue Watching, false puts it back. */
    onContinueHidden: (Boolean) -> Unit = {},
    onRelatedSelect: (MediaCard) -> Unit,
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
    // DEB-9839 (DEB-10103) — the TV and the computer draw the page in tabs under a lean hero; the phone keeps this body (its own round is DEB-10102).
    if (drawsTitleTabs()) {
        SeriesTabsLoaded(
            wireDetail = wireDetail, overlay = overlay, onBack = onBack, onPlay = onPlay, onMarkEpisode = onMarkEpisode, onMarkGroup = onMarkGroup,
            onMarkFavorite = onMarkFavorite, onContinueHidden = onContinueHidden, onRelatedSelect = onRelatedSelect, onCastSelect = onCastSelect,
            onGenreSelect = onGenreSelect, onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, onShuffle = onShuffle,
            onAnother = onAnother, anotherEntryFocus = anotherEntryFocus, onAnotherFocused = onAnotherFocused, returnTarget = returnTarget,
        )
        return
    }
    val colors = RaviloTheme.colors
    val lang = LocalLang.current  // R309 (FR-R309-5): the player's title for a multi-episode file
    val detail = remember(wireDetail) { wireDetail.forDisplay() }
    val nf = detail.newestFirst   // DEB-2938 — a newest-first series (FR-8..FR-12)
    val newest = remember(detail) { if (nf) newestEpisode(detail.seasons) else null }
    val spaceGrotesk = SpaceGrotesk
    val sora = Sora
    // R109: LazyColumn so below-hero rails (season picker, episodes, cast, related) compose only when
    // scrolled into view — first paint is hero-only (supersedes R107's timed defer).
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current   // R365 (FR-R365-3)
    val density = LocalDensity.current

    // R350 (FR-R350-2) — the control that started playback, read once as the page is rebuilt on the way back.
    // Every control brings its season back with it — Play (and Start over) too, as Shuffle does (amended 2026-10-02:
    // Play used to follow the opening rule and land at the top of the page).
    // R365 (FR-R365-9) — an episode the player moved on to resolves to its season and card here (else, unknown: Play).
    val returnFocus = remember(detail.card.id) {
        returnTarget?.take()?.let { f -> if (f is SeriesReturnFocus.EpisodeId) returnFocusFor(detail.seasons, f.episodeId) else f }
    }
    val returnSeason = returnFocus?.seasonIdx?.takeIf { it in detail.seasons.indices }
    // R84: key on series id (not whole detail object) so overlay hydration never resets the season picker
    var selectedSeasonIdx by remember(detail.card.id) { mutableIntStateOf(returnSeason ?: 0) }
    // Auto-select the opening season once the playstate overlay arrives (one-shot).
    var autoSeasonDone by remember(detail.card.id) { mutableStateOf(returnSeason != null) }
    // R343 (FR-R343-9, dev review item 13) — this one-shot sets the selected season ONLY; it never moves focus,
    // so no focus move on this page depends on when the overlay lands.
    LaunchedEffect(overlay, detail.card.id) {
        if (!autoSeasonDone && overlay.isNotEmpty()) {
            autoSeasonDone = true
            // R350 (FR-R350-3) — the season holding the primary button's episode; without one, R346's rule (the
            // first season of index ≥ 1 with an unwatched counted episode; a finished series opens on Season 1).
            selectedSeasonIdx = openingSeasonIndex(detail.seasons, overlay, primaryEpisodeId(detail, overlay))
        }
    }
    val currentSeason = detail.seasons.getOrNull(selectedSeasonIdx)
    val episodes: List<Episode> = currentSeason?.episodes ?: emptyList()
    // DEB-4070 (DEB-3995 FR-5) — *Download season* on the phone: the season's episodes, in episode order, each a download of its own.
    // Null on a TV, the web and the desktops, and on a server whose config does not say `downloads`.
    val downloads = dev.jellystructure.ravilo.ui.downloads.LocalDownloads.current
    val downloadsAllowed = downloads?.allowed?.collectAsState()?.value != false
    val seasonPanel = if (downloads != null) dev.jellystructure.ravilo.ui.downloads.rememberSeasonDownloadPanel(
        downloads, seasonDownloadTargets(detail.card.id, detail.card.title, currentSeason, episodes),
    ) else null
    // DEB-5501 (FR-8) — one episode, from the line under its card: the control and the sheets every card on the rail shares. Null wherever
    // *Download season* is, and for a viewer FR-2 does not allow.
    val episodeRail = if (downloads != null && downloadsAllowed) dev.jellystructure.ravilo.ui.downloads.rememberEpisodeDownloadRail(downloads) else null

    // DEB-4071 (FR-9, FR-10) — the Downloads page keeps each episode's *Watched* true to the server's word, read from this page (never a write).
    LaunchedEffect(downloads, overlay) { if (downloads != null) overlay.forEach { (id, ps) -> downloads.observe(id, ps.played) } }

    // R84: derive all progress values from the phase-2 overlay (empty map = not yet loaded)
    val allEps = remember(detail) { detail.seasons.flatMap { it.episodes } }
    // R346 (FR-R346-1/4) — the watched counts, finished and Shuffle's set are the episodes that count:
    // seasons of index ≥ 1, rows with a Jellyfin item. A Specials pill keeps its own badge (R151).
    val counted = remember(detail) { countedEpisodes(detail.seasons) }
    val overlayLoaded = overlay.isNotEmpty()
    // R107: memoize the O(N)-over-all-episodes scans so they don't re-run on every recomposition
    // (notably the phase-2 overlay re-emit) — only when the episode set or overlay actually changes.
    val watchedCount = remember(counted, overlay) { counted.count { ep -> overlay[ep.id]?.played == true } }
    // R343 (FR-R343-1) — every counted episode watched by this viewer.
    val finished = remember(counted, overlay) { overlayLoaded && seriesFinished(counted, overlay) }
    // Set of season indices (season.index, not list position) where every episode is watched.
    val watchedSeasons: Set<Int> = remember(detail.seasons, overlay) {
        detail.seasons
            .filter { season -> season.episodes.isNotEmpty() && season.episodes.all { ep -> overlay[ep.id]?.played == true } }
            .map { it.index }
            .toSet()
    }
    // R151: per-season watched episode count, for the picker's partial (1..n-1 watched) w/N badge + sliver.
    val watchedCounts: Map<Int, Int> = remember(detail.seasons, overlay) {
        detail.seasons.associate { season -> season.index to season.episodes.count { ep -> overlay[ep.id]?.played == true } }
    }
    // R306 (FR-R306-5) / R346 (FR-R346-3) / R343 (FR-R343-2) — the episode the primary button plays: the
    // Continue Watching tile's episode, else one in progress (a started special keeps its place), else the
    // first unwatched counted episode; on a finished series the first counted episode (Start over). Bug fix
    // kept: a fully-watched series never falls through to the LAST episode.
    val resumeEpId: String? = remember(allEps, overlay) { primaryEpisodeId(detail, overlay) }
    // R375 (FR-R375-5) — a finished series being re-watched: the server names the next episode in order, and the
    // page resumes it (Resume, the kicker, no `start_over`); *Start over* only when it names nothing. The *All {n}
    // episodes watched* line, Reset progress and Shuffle keep plain `finished`.
    val startOverMode = remember(finished, overlay) { !nf && finished && rewatchEpisodeId(detail, overlay) == null }
    // R343 (FR-R343-10) — Start over and Shuffle only when this server says it can do them.
    val canStartOver = detail.startOver
    val canShuffle = detail.shuffle && !nf   // DEB-2938 (FR-11) — a newest-first series has no Shuffle
    val compact = LocalCompact.current
    // FR-R343-5 / dev review item 8 — a pill row for 2+ seasons; on the TV family also for one season with
    // Shuffle (one Season 1 pill, then Shuffle). The phone's Shuffle is a chip in the Episodes header instead.
    val pillShuffle = canShuffle && !compact
    val hasPillRow = detail.seasons.size > 1 || pillShuffle
    val startShuffle: () -> Unit = {
        val plan = buildShufflePlan(detail, overlay, lang)
        if (plan.isNotEmpty()) {
            returnTarget?.remember(SeriesReturnFocus.Shuffle(selectedSeasonIdx))   // R350 (FR-R350-2)
            onShuffle(plan)
        }
    }
    // R350 (FR-R350-2) — an episode card starts playback: remember the card (its slot's first id) and the season.
    val playCard: (cardId: String, ctx: EpisodePlayContext) -> Unit = { cardId, ctx ->
        returnTarget?.remember(SeriesReturnFocus.Episode(selectedSeasonIdx, cardId))
        onPlay(ctx)
    }
    val shuffleFR = remember { FocusRequester() }      // R350 (FR-R350-2) — Shuffle: the TV's pill or the phone's chip
    val returnCardFR = remember { FocusRequester() }   // R350 (FR-R350-2) — the card the viewer comes back to
    val returnCardId = (returnFocus as? SeriesReturnFocus.Episode)?.cardId
    // R350 (FR-R350-3) — hoisted out of the rail's lazy item so the way back can scroll it before the item is composed.
    val epRowState = rememberLazyListState()
    // R350 (FR-R350-2/3) — `railOpenFor`: the rail opens on the card the viewer comes back to, else on the primary
    // button's episode when this season holds it, else on the first unwatched one, else the start (the old
    // `if (scrollTo > 0)` lesson kept: always scroll, including to 0). Keyed on the season and on the overlay having
    // LANDED, not on every overlay change: a later change (the refresh after coming back from the player, a Watched
    // toggle) used to scroll the rail away from the focused card. `requestScrollToItem` applies on the rail's next
    // measure, so it is safe whether or not the rail's lazy item is composed right now.
    val railGroups = remember(episodes) { episodeGroups(episodes) }
    // DEB-2938 (FR-12) — the *NEW* ribbon rides on the newest episode's card, under *New Episode*'s condition.
    val newRibbon = nf && newestState(detail, overlay) == NewestState.NEW_EPISODE
    LaunchedEffect(selectedSeasonIdx, overlayLoaded, railGroups) {
        if (!overlayLoaded) return@LaunchedEffect
        epRowState.requestScrollToItem(railOpeningIndex(railGroups, overlay, resumeEpId, returnCardId, nf))
    }
    // R365 (FR-R365-3) — Down from the open season's pill lands on the card the rail opened on (`railOpeningIndex`:
    // the primary episode when this season holds it, else the first unwatched, else the start), through a requester
    // on that card; never the card that merely sits under the pill.
    val entryCardFR = remember { FocusRequester() }
    val entryCardId = railGroups.getOrNull(railOpeningIndex(railGroups, overlay, resumeEpId, returnCardId, nf))?.first()?.id
    val focusEntryCard: () -> Unit = {
        requestFocusRetryingOrMoveNative(scope, if (entryCardId != null && entryCardId == returnCardId) returnCardFR else entryCardFR,
            focusManager, androidx.compose.ui.focus.FocusDirection.Down)
    }

    val playFR = remember { FocusRequester() }
    val anotherFR = remember { FocusRequester() }   // DEB-4280
    val genreFR = remember { FocusRequester() }   // R221 — first (lead) genre chip
    val synopsisFR = remember { FocusRequester() }   // R135
    val seasonFirstFR = remember { FocusRequester() }   // R138
    val navBarFR = remember { FocusRequester() }
    val trailerFR = remember { FocusRequester() }   // R163
    var showTrailer by remember { mutableStateOf(false) }

    // R343 (FR-R343-9, dev review item 13) — the ONE way anything outside the page's LazyColumn item sends
    // focus to Play (item 0) or the selected pill (item 1): await the scroll that composes the item, then
    // request focus with retries (R232's sequence). Never a bare requestFocus() on either, and never a
    // scroll and a focus request racing each other (the R232 bug: the overlay's recomposition ate the
    // retry budget and the first Down press focused nothing).
    val focusInList: (index: Int, requester: FocusRequester, offsetPx: Int) -> Unit = { index, requester, offsetPx ->
        scope.launch {
            if (index == 0) runCatching { listState.scrollToItem(0) }
            else runCatching { listState.animateScrollToItem(index, offsetPx) }
            requestFocusRetrying(scope, requester)
        }
    }
    val focusPlay: () -> Unit = { focusInList(0, playFR, 0) }
    // R350 (FR-R350-2, amended 2026-10-02) — set for the one focus request that brings Play back on a scrolled page (a
    // mouse can press Play with the page scrolled): R72's reframe to the top would undo the restored scroll.
    var keepScrollOnPlayFocus by remember { mutableStateOf(false) }
    var buttonsTookFocusOnce by remember { mutableStateOf(false) }   // DEB-10112: from the second time the buttons take focus, the reframe always runs
    // DEB-5839 (FR-1) — a requester per cast face and related title, and the rails' own scroll, so Back lands on the one opened.
    val castFRs = remember(detail.card.id) { detail.cast.associate { it.id to FocusRequester() } }
    val relatedFRs = remember(detail.card.id) { detail.related.associate { it.id to FocusRequester() } }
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
    fun listScrollNow() = ListScroll(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    // Scroll the page to where it was, bring the rail's item on screen, then focus it — the scroll-then-focus sequence.
    fun focusAt(at: ListScroll, rail: LazyListState?, railIndex: Int, requester: FocusRequester?) {
        if (requester == null) { focusPlay(); return }
        scope.launch {
            runCatching { listState.scrollToItem(at.index, at.offset) }
            if (rail != null && railIndex >= 0) { withFrameNanos { }; runCatching { rail.scrollToItem(railIndex) } }
            requestFocusRetrying(scope, requester)
        }
    }
    // Item 1 (the Episodes header, with the pills when there are any) parked just below the overlay AppBar.
    val belowBarPx = with(density) { (RaviloDimens.appBarHeight + 24.dp).toPx() }.toInt()

    // R350 (FR-R350-2) — arriving: Play; coming back from the player: the control that started it, scrolled into
    // view below the app bar. An episode card is focused once the rail has opened on it (railOpeningIndex anchors
    // it), through the same scroll-then-focus sequence; a card the season no longer holds falls back to Play.
    LaunchedEffect(Unit) {
        // DEB-4280 — Another one just replaced the page the viewer pressed it on: keep focus on that button (once).
        if (anotherEntryFocus && onAnother != null && returnFocus == null) {
            onAnotherFocused()
            focusInList(0, anotherFR, 0)
            return@LaunchedEffect
        }
        when (returnFocus) {
            is SeriesReturnFocus.Shuffle -> if (canShuffle) focusInList(1, shuffleFR, -belowBarPx) else focusPlay()
            is SeriesReturnFocus.Episode -> {
                val held = detail.seasons.getOrNull(selectedSeasonIdx)?.episodes?.any { it.id == returnFocus.cardId } == true
                if (held) focusInList(1, returnCardFR, -belowBarPx) else focusPlay()
            }
            // Amended 2026-10-02 — Play / Start over: the page's scroll as it was when it was pressed (a mouse may have
            // scrolled the page with Play still on screen), then Play; never a jump to the top.
            is SeriesReturnFocus.Play -> returnFocus.scroll?.let { at ->
                scope.launch {
                    runCatching { listState.scrollToItem(at.index, at.offset) }
                    keepScrollOnPlayFocus = at.index > 0 || at.offset > 0   // R72's reframe stays out of it, once
                    requestFocusRetrying(scope, playFR)
                }
            } ?: focusPlay()
            is SeriesReturnFocus.Cast -> focusAt(returnFocus.scroll, castRowState, detail.cast.indexOfFirst { it.id == returnFocus.personId }, castFRs[returnFocus.personId])
            is SeriesReturnFocus.Related -> focusAt(returnFocus.scroll, relatedRowState, detail.related.indexOfFirst { it.id == returnFocus.cardId }, relatedFRs[returnFocus.cardId])
            is SeriesReturnFocus.Genre -> if (detail.genres.isNotEmpty()) focusAt(returnFocus.scroll, null, -1, genreFR) else focusPlay()
            is SeriesReturnFocus.EpisodeId, null -> focusPlay()   // EpisodeId is resolved above; unknown → Play
        }
    }

    // Bug fix: pressing UP from the season picker / episode rail / cast / related rows relied entirely
    // on Compose's native spatial focus search reaching the hero above — but the hero is a full-height
    // `item(key = "hero")` in this same LazyColumn, so once scrolled a couple of rows past it, the hero
    // (and every FocusRequester inside it, including the one navBarFR itself bridges through) is
    // disposed. With nothing composed for native search to land on, the UP key silently did nothing —
    // reported live as focus "getting stuck" while navigating a series' season/episode area. Snap the
    // list back to the top (recomposing the hero) and focus Play once it's attached.
    val upToHero: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { ev ->
        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
            focusPlay()
            true
        } else false
    }

    // R223 FR-2: every path that sends focus to the nav bar from inside the hero must also guarantee the
    // list is at item 0 — never a bare navBarFR.requestFocus() that assumes some OTHER path already
    // scrolled there. Bug fix (live-tested on stue TV): a fast burst of Up presses could outrun upToHero's
    // async scrollToItem(0) — a later Up event, processed once focus already reached the Play row, took
    // the "just move focus, we must already be at the top" branch straight to navBarFR, landing focus on
    // the always-visible AppBar overlay while the LazyColumn itself never finished catching up. Since the
    // AppBar sits outside the LazyColumn, nothing about focusing it brings the list back into view, so it
    // stayed stuck exactly where the race left it — title and top of the backdrop hidden, with no further
    // Up press able to fix it (only AppBar's own onDown, a non-obvious reverse gesture, recovered it).
    // Reissuing scrollToItem(0) unconditionally on every call, rather than relying on an earlier call from
    // a different code path, means the LAST Up event in any burst always converges on the correct state.
    val goToNavBar: () -> Unit = {
        scope.launch { runCatching { listState.scrollToItem(0) } }
        runCatching { navBarFR.requestFocus() }
    }

    // R79: appBarHeight + 24dp top inset so season picker / episode rail title isn't hidden under the bar.
    val detailBivSpec = rememberEdgeBringIntoViewSpec(EdgeBand.DETAIL)   // R367 — 84 · no band · 60
    // R109: boolean derivedStateOf (notifies only on threshold cross) — no per-scroll-frame recompose.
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
            // Full-bleed hero: title · meta · progress · synopsis · resume · actions overlaid in the lower third.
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
                            // R145: full width on a phone (TV 60% column wastes a narrow screen); TV unchanged.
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
                        val meta = remember(detail.card.year, detail.card.genre, detail.genres) {
                            listOfNotNull(detail.card.year?.toString(), detail.card.genre.takeIf { detail.genres.isEmpty() }).joinToString(" · ")
                        }
                        if (meta.isNotEmpty() || detail.ratingBadge != null || detail.imdbRating != null) {
                            Spacer(Modifier.height(8.dp))
                            // R307 (FR-R307-1) — a flow, not a Row: a whole piece wraps, never the inside of one.
                            DetailMetaFlow {
                                if (meta.isNotEmpty()) Text(meta, color = colors.textSecondary, fontSize = 15.sp, maxLines = 1, softWrap = false)
                                // Phase 106/R153: server-resolved age-rating badge.
                                if (detail.ratingBadge != null) CertBadge(detail.ratingBadge)
                                // R164: server-pushed IMDb rating chip (show-level), after the cert badge.
                                if (detail.imdbRating != null) ImdbChip(detail.imdbRating, openable = true)   // R387
                            }
                        }
                        if (detail.genres.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            GenreChipRow(
                                genres = detail.genres,
                                onGenreSelect = onGenreSelect?.let { cb -> { values: List<String> -> returnTarget?.remember(SeriesReturnFocus.Genre(selectedSeasonIdx, listScrollNow())); cb(values, detail.card.title) } },
                                entryFocusRequester = genreFR,
                                onUp = goToNavBar,
                                onDown = { if (detail.synopsis != null) runCatching { synopsisFR.requestFocus() } else focusPlay() },
                            )
                        }
                        if (detail.audioLanguages.isNotEmpty() || detail.subtitleLanguages.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            AudioSubtitleFlagLine(detail.audioLanguages, detail.subtitleLanguages)  // R134: one line
                        }
                        // R84: reserve the watched-count line from first paint; fade in when overlay lands
                        // (no-flicker rule: the text line occupies space even before overlay arrives).
                        // R343 (FR-R343-2) — on a finished series the accent line below says it once (*All
                        // {n} episodes watched*), so this line is hidden; its space stays reserved (no shift).
                        val progressAlpha by animateFloatAsState(
                            targetValue = if (overlayLoaded && counted.isNotEmpty() && !finished && !nf) 1f else 0f,
                            label = "watchedCountAlpha",
                        )
                        // DEB-2938 (FR-11) — a newest-first series shows no watched count at all (no line, no space).
                        if (!nf) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                // R346 (FR-R346-4) — counted episodes only (no specials, no unplayable rows).
                                text = str("detail.episodes_watched", mapOf("watched" to watchedCount.toString(), "total" to counted.size.toString())),
                                color = colors.textDim,
                                fontSize = 13.sp,
                                modifier = Modifier.alpha(progressAlpha),
                            )
                        }
                        detail.synopsis?.let {
                            Spacer(Modifier.height(10.dp))
                            DetailSynopsis(   // R135: focusable; SELECT expands the full text inline
                                text = it,
                                collapsedMaxLines = 2,
                                focusRequester = synopsisFR,
                                // R221: Up from synopsis reaches the genre row (its lead chip) when present.
                                onUp = { if (detail.genres.isNotEmpty()) runCatching { genreFR.requestFocus() } else goToNavBar() },
                                onDown = { focusPlay() },
                            )
                        }
                        // Resume kicker: derived from overlay; always reserves a line so synopsis doesn't shift
                        // R306 (FR-R306-5) — the same episode the Resume button plays when Continue Watching names one.
                        // DEB-2938 (FR-9/10) — on a newest-first series, only the newest, and only while it is in progress.
                        val resumeEpEntry = if (overlayLoaded && !startOverMode) (
                            if (nf) newest?.takeIf { newestInProgress(it, overlay) }
                            else overlay[detail.card.id]?.continueEpisodeId?.let { cid -> allEps.firstOrNull { it.id == cid } }
                                ?: allEps.firstOrNull { ep -> overlay[ep.id].let { ps -> ps != null && !ps.played && ps.resumeMs > 0 } }
                        ) else null
                        val resumeKicker = resumeEpEntry?.let { ep ->
                            val season = detail.seasons.firstOrNull { s -> s.episodes.any { it.id == ep.id } }
                            // R309: a multi-episode file is named by its range alone (S1E1–3) — the
                            // resume point sits somewhere in three episodes, so no one title is right.
                            when {
                                season == null -> ep.title
                                episodeGroupRange(ep, season.episodes) != null -> seasonEpisodeCode(season.index, ep, season.episodes)
                                else -> "${episodeLabel(nf, season.index, ep, season.episodes, lang)} · ${ep.title}"
                            }
                        }
                        val kickerAlpha by animateFloatAsState(
                            targetValue = if (resumeKicker != null || (finished && !nf)) 1f else 0f,
                            label = "resumeKickerAlpha",
                        )
                        Spacer(Modifier.height(8.dp))
                        if (finished && !nf) {
                            // R343 (FR-R343-2) — ✓ All {n} episodes watched, in place of the up-next line.
                            FinishedHint(counted.size, Modifier.alpha(kickerAlpha))
                        } else Text(
                            text = resumeKicker ?: "",
                            color = colors.accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.alpha(kickerAlpha),
                        )
                        // DEB-2938 (FR-12) — the series' mark and the viewer's state, under the synopsis.
                        if (nf) {
                            Spacer(Modifier.height(10.dp))
                            NewestFirstPills(newestState(detail, overlay))
                        }
                        // R149: next-airing line — in the hero, beside the resume/up-next kicker above the
                        // fold (design's .dnext-row), not below the season picker. No source attribution.
                        detail.nextAiring?.let { na ->
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(6.dp).background(colors.accent, CircleShape))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = buildString {
                                        append(str("sonarr.next_ep"))
                                        append(" · S${na.season.toString().padStart(2, '0')}E${na.episode.toString().padStart(2, '0')}")
                                        if (!na.title.isNullOrBlank()) append(" “${na.title}”")
                                        append(" · ")
                                        append(nextAiringText(na.airDate, LocalLang.current))
                                    },
                                    color = colors.textSecondary,
                                    fontSize = 13.sp,
                                    fontFamily = sora,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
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
                            // R79/R135/R138: UP → synopsis (or AppBar); DOWN → smoothly scroll the season
                            // picker into view (composing the lazy item) and land on the selected season, so
                            // native traversal can't skip the not-yet-composed picker and jump to episodes.
                            .onKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                                when (ev.key) {
                                    Key.DirectionUp -> {
                                        when {
                                            detail.synopsis != null -> runCatching { synopsisFR.requestFocus() }
                                            detail.genres.isNotEmpty() -> runCatching { genreFR.requestFocus() }
                                            else -> goToNavBar()
                                        }
                                        true
                                    }
                                    Key.DirectionDown -> if (hasPillRow) {
                                        // Bug fix (live-tested on stue TV, Fjollerne's 11-season case):
                                        // animateScrollToItem(1) alone lands the season row flush at
                                        // scroll offset 0 — exactly where the overlay AppBar (drawn last,
                                        // outside this LazyColumn, see the R79 comment below) sits on top
                                        // of it, clipping the pills' top half under the bar. The comment
                                        // that used to be here ("BIV reveals it below the AppBar") assumed
                                        // focusing seasonFirstFR would trigger a compensating bring-into-
                                        // view scroll through detailBivSpec's topInsetDp, but that request
                                        // has to bubble out of the season row's own nested LazyRow into
                                        // this outer LazyColumn, and doesn't reliably fire that way — the
                                        // row was still visibly cut off after the focus request settled.
                                        // Passing the same inset directly as a negative pixel offset here
                                        // is the same pattern LiveTvGuideScreen already uses to land
                                        // content below a fixed header, and doesn't depend on that chain.
                                        // Bug fix (live-tested on stue TV, Fjollerne): this used to launch the
                                        // scroll and call requestFocusRetrying independently/concurrently.
                                        // requestFocusRetrying's first attempt runs synchronously, before
                                        // the scroll coroutine below has even started — on a series whose
                                        // season row had never been scrolled to before, item 1 genuinely
                                        // isn't composed yet, so that attempt always failed as expected.
                                        // The retry loop was supposed to catch it a few frames later, but
                                        // this page also has an async playstate overlay landing around the
                                        // same time (R84), and the resulting recomposition churn could eat
                                        // the whole 30-frame retry budget without the target ever settling
                                        // — reproduced live as: first Down press scrolls the row into view
                                        // but leaves real focus behind on the hero's button row (silently,
                                        // no visual cue), and only a SECOND Down press actually focuses the
                                        // season pill. Sequencing this — await the scroll finishing, THEN
                                        // request focus — means the season row is always composed and
                                        // settled before the first attempt, so retries are a pure safety
                                        // net rather than the only path to success. R343 (FR-R343-9) — that
                                        // sequence is now the page's one helper, [focusInList].
                                        focusInList(1, seasonFirstFR, -belowBarPx)   // hero=0, Episodes header + pills=1
                                        true
                                    } else false
                                    else -> false
                                }
                            },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // R84: overlay-derived resume; neutral "Play · E1" until playstate lands
                        // R309 (FR-R309-5): a multi-episode file reads Resume · S1E1–3, matching its kicker.
                        val resumeShort = resumeEpId?.let { rid ->
                            val season = detail.seasons.firstOrNull { s -> s.episodes.any { it.id == rid } }
                            val ep = season?.episodes?.firstOrNull { it.id == rid }
                            if (season != null && ep != null) episodeLabel(nf, season.index, ep, season.episodes, lang) else null   // DEB-2938 (FR-9)
                        }
                        // R346 — Resume once the viewer has begun the series (or the target is in progress);
                        // else Play. Both name the episode by its code (was the literal "Play · E1").
                        val targetInProgress = resumeEpId?.let { overlay[it] }?.let { !it.played && it.resumeMs > 0 } == true
                        val hasResume = overlayLoaded && resumeEpId != null && !startOverMode && (targetInProgress || seriesStarted(counted, overlay))
                        // R343 (FR-R343-2/10) — a finished series: *Start over · S01E01* (the server clears it
                        // once 5 % has played), or *Play · S01E01* on a server that can't clear.
                        val startOverNow = startOverMode && canStartOver
                        val castDevice = castConnectedDeviceName()   // R245 (FR-R245-4)
                        val playLabel = when {
                            // R351 (FR-R351-8) — connected, it still names the episode it will play (R346).
                            castDevice != null -> str("cast.play_on", mapOf("device" to castDevice)) + (resumeShort?.let { " · $it" } ?: "")
                            // DEB-2938 (FR-10) — Resume · Thu 29 Oct while the newest is in progress, else Play newest · Thu 29 Oct
                            // (a watched newest plays again from the start); never a count of anything.
                            nf -> newestButtonLabel(resumeShort, targetInProgress, lang)
                            startOverNow && resumeShort != null -> "${str("detail.start_over")} · $resumeShort"
                            hasResume && resumeShort != null -> "${str("action.resume")} · $resumeShort"
                            resumeShort != null -> "${str("action.play")} · $resumeShort"
                            else -> str("action.play")
                        }
                        // Fixed min-width: sized for the longest "Resume · SNNEN" label so swapping
                        // Play→Resume never shifts the "My List" button (no-flicker rule).
                        // DEB-5835 (FR-9) — no episode anywhere: no Play, the line instead, focus on My List.
                        val playTarget = seriesPlayTarget(detail.seasons, selectedSeasonIdx, resumeEpId)
                        if (playTarget != null) RaviloButton(
                            label = playLabel,
                            focusRequester = playFR,
                            style = ButtonStyle.PRIMARY,
                            modifier = Modifier.widthIn(min = 220.dp).testTag(SeriesDetailTags.PLAY),
                            onSelect = {
                                val (epId, sIdx) = playTarget
                                // The target may not live in the shown season: play it from *its own* season so the
                                // player's episode index and nextEpId are right (buildEpisodeContext's indexOfFirst).
                                val seasonEps = detail.seasons.getOrNull(sIdx)?.episodes ?: episodes
                                // R343 (FR-R343-4) — Start over plays S01E01 from 0:00 with `start_over`.
                                returnTarget?.remember(SeriesReturnFocus.Play(selectedSeasonIdx, ListScroll(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)))   // R350 (FR-R350-2)
                                onPlay(buildEpisodeContext(detail, sIdx, seasonEps, epId, overlay, lang).copy(startOver = startOverNow))
                            },
                        ) else Text(
                            str("detail.no_episodes"),
                            color = colors.textSecondary,
                            fontSize = 15.sp,
                            modifier = Modifier.testTag(SeriesDetailTags.NO_EPISODES),
                        )
                        // DEB-3984 (FR-12) — Surprise me's next title; this page is replaced, so one Back still leaves the run.
                        if (onAnother != null) RaviloButton(
                            label = str("detail.another"),
                            focusRequester = anotherFR,
                            style = ButtonStyle.GHOST,
                            modifier = Modifier.widthIn(min = 150.dp).testTag(SeriesDetailTags.ANOTHER),
                            onSelect = onAnother,
                        )
                        // Bug fix: this button had no `onSelect` at all -- pressing OK did nothing, and
                        // there was no backend call anywhere to add/remove a Jellyfin favorite (only a
                        // read path existed, for the My List browse grid's own filter). My List/Favorite
                        // is series-level, keyed by the series' own id (not any one episode).
                        val favorite = overlay[detail.card.id]?.favorite == true
                        RaviloButton(
                            label = if (favorite) "− ${str("nav.my_list")}" else "+ ${str("nav.my_list")}",
                            focusRequester = if (playTarget == null) playFR else null,   // DEB-5835 (FR-9) — with no Play, focus lands here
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
                        // DEB-5840 (FR-6) — the last control: absent unless the series is in the viewer's Continue Watching or hidden from it.
                        DetailMoreControl(continueMoreItem(overlay[detail.card.id]), onSelect = { onContinueHidden(it.hide) }, testTagPrefix = "series-more")
                    }
                }
            }
            } // item: hero

            // R142: season-scoped watched count (the loaded season's episodes). Marking watched is
            // episode-level only (the season-wide "Mark all" toggle was removed by request).
            val seasonWatched = episodes.count { overlay[it.id]?.played == true }
            // R343 (FR-R343-5/9) — the Episodes header: title, the season's count and, on the phone, the
            // Shuffle chip at its right. Nothing focusable on the TV.
            val episodesHeader: @Composable () -> Unit = {
                EpisodesHeader(
                    watchedLabel = if (overlayLoaded && !nf) "$seasonWatched / ${episodes.size} ${str("action.watched").lowercase()}" else null,
                    shuffleLabel = if (canShuffle && compact) str("detail.shuffle") else null,
                    onShuffle = startShuffle,
                    shuffleFocusRequester = shuffleFR,
                    downloadLabel = if (seasonPanel != null && downloadsAllowed) str("download.season") else null,
                    onDownload = { seasonPanel?.open("${detail.card.title} · ${currentSeason?.name.orEmpty()}") },
                    compact = compact,
                )
            }

            // R343 (FR-R343-9, owner) — as the mockup draws it: hero, then the Episodes header, then the season
            // pills (with Shuffle last on the TV), then the episode rail. The header and the pill row are ONE
            // lazy item (key `seasons`), still item 1, so Down from the hero keeps landing on the selected pill.
            // With no pill row the header stays in the rail's own item, as before (R296's single-season path).
            if (hasPillRow) item(key = "seasons", contentType = "row") {
                Column {
                    Spacer(Modifier.height(28.dp))
                    episodesHeader()
                    Spacer(Modifier.height(raviloRowHeadPadB))
                    SeasonPicker(
                        seasons = detail.seasons,
                        selectedIndex = selectedSeasonIdx,
                        // Bug fix: picking a season before the playstate overlay finished its first
                        // load got silently reverted — LaunchedEffect(overlay, ...) above runs its
                        // ONE-SHOT auto-select the moment overlay first arrives non-empty, gated only on
                        // autoSeasonDone; if the viewer picked a season during that window, autoSeasonDone
                        // was still false and the auto-select stomped their choice right back. Marking it
                        // done here makes a manual pick permanently win, no matter when it happens.
                        onSelect = { selectedSeasonIdx = it; autoSeasonDone = true },
                        firstFocusRequester = seasonFirstFR,   // R138
                        watchedSeasons = if (nf) emptySet() else watchedSeasons,   // DEB-2938 (FR-11) — no watched counts
                        watchedCounts = if (nf) emptyMap() else watchedCounts,
                        shuffleLabel = if (pillShuffle) str("detail.shuffle") else null,
                        onShuffle = if (pillShuffle) startShuffle else null,
                        shuffleFocusRequester = shuffleFR,
                        onDownFromSelected = focusEntryCard,   // R365 (FR-R365-3)
                        modifier = Modifier.onKeyEvent(upToHero),
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }

            // Episode rail — own lazy item.
            if (episodes.isNotEmpty()) item(key = "episodes", contentType = "row") {
                Column {
                    if (!hasPillRow) {
                        Spacer(Modifier.height(28.dp))
                        episodesHeader()
                    }

                    // Phase R179: group consecutive episodes sharing a physical `file` (a multi-episode
                    // release, e.g. S01E01E02E03.mkv) into ONE rail slot — a lone episode is its own
                    // group of 1. Built from server-pushed `file` only; never inspects filenames. Shared
                    // with buildEpisodeContext so the in-player episode picker groups the same way.
                    val episodeGroups = remember(episodes) { episodeGroups(episodes) }
                    // Scroll to the GROUP containing the first unwatched episode whenever the selected
                    // season changes. Bug fix: this used to index into the flat `episodes`
                    // list, which no longer matches the rail's item count once episodes are grouped.
                    //
                    // Bug fix (live-tested on stue TV): the old `if (scrollTo > 0)` guard skipped the
                    // scroll whenever the TARGET was index 0 -- exactly the common case (a season that's
                    // either brand new/never-watched, or fully watched with no "first unwatched" episode
                    // at all, both resolve to 0). That left the rail showing whatever mid-season slice a
                    // PREVIOUSLY selected season had scrolled to -- confirmed live: switching from Season 5
                    // (scrolled to E15) to a completely unwatched Season 6 kept E15-E17 on screen instead
                    // of resetting to E1, and Down from the season picker landed focus on E17, not E1
                    // (focusRestorer() falls back to whatever's at the current scroll position once the
                    // old focused episode's composable is gone). Always scrolling -- including to 0 --
                    // fixes both: the rail visibly resets, and focus entering it lands on the right episode.
                    // R350 (FR-R350-2/3) — that scroll now runs at the page level (see `railOpenFor`), against the
                    // hoisted [epRowState], so this item leaving and re-entering composition never re-runs it.
                    Spacer(Modifier.height(raviloRowHeadPadB))
                    // R365 (FR-R365-3) — keyed on the season, so a new season's rail starts with no saved card (the
                    // restorer kept the previous season's and could redirect a request aimed at a child, R350 FR-1).
                    androidx.compose.runtime.key(selectedSeasonIdx) {
                    ArrowRow(
                        state = epRowState,
                        // R296 — the single-season Up bridge to the hero lives on each card (cardUp below),
                        // not on this row: on the row it also swallowed Up from the Watched toggle under a
                        // card, so the card became unreachable and focusRestorer kept returning to the toggle.
                        modifier = Modifier.testTag(SeriesDetailTags.RAIL).focusRestorer().restsAboveTvBottomEdge(raviloTrackPadV),   // DEB-9891 (FR-R367-4)
                        contentPadding = PaddingValues(horizontal = raviloHPad, vertical = raviloTrackPadV),
                        horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                    ) {
                        // Bug fix: with a single season there's no season picker row above to catch native
                        // search, so this rail sits directly under the (often-unmounted-once-scrolled)
                        // hero — same "UP does nothing" gap as the season picker itself. With multiple
                        // seasons the picker is right above and stays composed, so native search already
                        // reaches it reliably; no bridge needed there.
                        val cardUp = if (!hasPillRow) Modifier.onKeyEvent(upToHero) else Modifier   // R343 — a one-season Shuffle row is "a row above" too
                        items(episodeGroups.size, key = { i -> episodeGroups[i].first().id }, contentType = { "tile" }) { i ->
                            val group = episodeGroups[i]
                            if (group.size > 1) {
                                // The whole card plays/toggles as one unit — target whichever contained
                                // episode is the natural entry point: in-progress, else first unwatched,
                                // else the group's first episode.
                                val targetEp = groupEntryPoint(group, overlay)
                                val groupWatched = group.all { overlay[it.id]?.played == true }
                                val dl = episodeRail?.takeIf { !group.all { it.isCatalogOnly() } }   // DEB-5501 — a row with no Jellyfin item has nothing to download
                                val word = dev.jellystructure.ravilo.ui.downloads.rememberCardWord(if (dl != null) downloads else null, group.first().id)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(cardUp.testTag(SeriesDetailTags.card(group.first().id))) {
                                        MultiEpisodeCard(
                                            episodes = group,
                                            focusRequester = if (group.first().id == returnCardId) returnCardFR else if (group.first().id == entryCardId) entryCardFR else null,   // R350 / R365
                                            isResumeGroup = overlayLoaded && !nf && group.any { it.id == resumeEpId },
                                            newRibbon = newRibbon && group.any { it.id == newest?.id },   // DEB-2938 (FR-12)
                                            playstateOverlay = overlay,
                                            seasonNumber = currentSeason?.index,   // R350 (FR-R350-10)
                                            downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(group.first().id),   // DEB-5501 (FR-8) — one file, one mark
                                            bodyMinHeight = if (episodeRail != null) EPISODE_BODY_MIN_DP.dp else 0.dp,
                                            wordLine = word?.let { str(it.key) },
                                            wordFailed = word?.failed == true,
                                            onSelect = { playCard(group.first().id, buildEpisodeContext(detail, selectedSeasonIdx, episodes, targetEp.id, overlay, lang)) },
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    EpisodeLine(
                                        toggle = { EpisodeWatchToggle(watched = groupWatched, onToggle = { markGroup(group, targetEp, !groupWatched, onMarkGroup) }, tag = SeriesDetailTags.toggle(group.first().id)) },
                                        control = dl?.let { rail -> {
                                            rail.Control(episodeDownloadRef(group, detail.card.id, detail.card.title, currentSeason) {
                                                playCard(group.first().id, buildEpisodeContext(detail, selectedSeasonIdx, episodes, targetEp.id, overlay, lang))
                                            })
                                        } },
                                    )
                                }
                            } else {
                                val ep = group.first()
                                val epWatched = overlay[ep.id]?.played == true
                                val dl = episodeRail?.takeIf { !ep.isCatalogOnly() }   // DEB-5501
                                val word = dev.jellystructure.ravilo.ui.downloads.rememberCardWord(if (dl != null) downloads else null, ep.id)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(cardUp.testTag(SeriesDetailTags.card(ep.id))) {
                                        EpisodeCard(
                                            episode = ep,
                                            focusRequester = if (ep.id == returnCardId) returnCardFR else if (ep.id == entryCardId) entryCardFR else null,   // R350 (FR-R350-2) / R365
                                            // R84: overlay-driven; no "UP NEXT" ribbon until playstate arrives
                                            isResumeEpisode = overlayLoaded && !nf && ep.id == resumeEpId,   // DEB-2938 (FR-11) — no UP NEXT on a newest-first series
                                            airLabel = if (nf) airWhenLabel(ep) else null,   // DEB-2938 / DEB-5432 (FR-9)
                                            newRibbon = newRibbon && ep.id == newest?.id,   // DEB-2938 (FR-12)
                                            downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(ep.id),   // DEB-4071 (FR-8)
                                            playstateOverride = overlay[ep.id],
                                            seasonNumber = currentSeason?.index,   // R350 (FR-R350-10) — S01E05 on the card
                                            bodyMinHeight = if (episodeRail != null) EPISODE_BODY_MIN_DP.dp else 0.dp,   // DEB-5501 (FR-8)
                                            wordLine = word?.let { str(it.key) },
                                            wordFailed = word?.failed == true,
                                            onSelect = { playCard(ep.id, buildEpisodeContext(detail, selectedSeasonIdx, episodes, ep.id, overlay, lang)) },
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    EpisodeLine(
                                        toggle = { EpisodeWatchToggle(watched = epWatched, onToggle = { onMarkEpisode(ep.id, !epWatched) }, tag = SeriesDetailTags.toggle(ep.id)) },
                                        control = dl?.let { rail -> {
                                            rail.Control(episodeDownloadRef(group, detail.card.id, detail.card.title, currentSeason) {
                                                playCard(ep.id, buildEpisodeContext(detail, selectedSeasonIdx, episodes, ep.id, overlay, lang))
                                            })
                                        } },
                                    )
                                }
                            }
                        }
                    }
                    } // key(selectedSeasonIdx), R365
                }
            }

            // Cast row — own lazy item.
            // R325 (FR-R325-1) — the About section: after the synopsis and the episodes, before the cast.
            detail.about?.let { about ->
                item(key = "about", contentType = "row") { dev.jellystructure.ravilo.ui.components.AboutSection(about, series = true, twoColumns = !LocalCompact.current) }
            }
            if (detail.cast.isNotEmpty()) item(key = "cast", contentType = "row") {
                Column {
                    Spacer(Modifier.height(raviloRowGap))
                    Text(str("detail.cast"), color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        fontFamily = spaceGrotesk, letterSpacing = (-0.5).sp,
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
                            CastCircle(person = person, focusRequester = castFRs[person.id], onFocused = { rowsLeft.cast = person.id }, onSelect = onCastSelect?.let { { returnTarget?.remember(SeriesReturnFocus.Cast(selectedSeasonIdx, person.id, listScrollNow())); it(person, detail.card.title) } })
                        }
                    }
                }
            }

            // More Like This — own lazy item.
            if (detail.related.isNotEmpty()) item(key = "related", contentType = "row") {
                Column {
                    Spacer(Modifier.height(raviloRowGap))
                    Text(str("section.related"), color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        fontFamily = spaceGrotesk, letterSpacing = (-0.5).sp,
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
                                onSelect = { returnTarget?.remember(SeriesReturnFocus.Related(selectedSeasonIdx, card.id, listScrollNow())); onRelatedSelect(card) },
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
            // scrolled down into seasons/episodes/cast/related, the hero (lazy item 0) was disposed and
            // requestFocus() threw, silently swallowed, stranding focus in the nav bar (D-pad Down did
            // nothing). Same root cause + fix as HomeScreen's AppBar.onDown. Scroll to the top first so
            // the hero is back in composition before focusing it.
            onDown = { focusPlay() },   // R343 (FR-R343-9) — the one scroll-then-focus helper
            onProfile = onProfile,
            onSearch = onSearch,
            scrolled = appBarScrolled,
            collapsed = barCollapsed,
        )

        // DEB-4070 — the season's quality sheet, over the AppBar too.
        seasonPanel?.Overlays()
        episodeRail?.Overlays()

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

/**
 * R343 (FR-R343-5/9) — the Episodes header: the title and the season's watched count, and on the phone the
 * **Shuffle** chip (36 dp tall; the row is at least 44 dp, the hit target's height). On the TV it
 * holds nothing focusable — Shuffle is the pill row's last pill there.
 *
 * DEB-5501 (DEB-3995, owner) — on the **phone** (`compact`) the chips take their own 44 dp row under the title row, at the gutter,
 * *Download season* then *Shuffle*, 8 dp apart: one row held about 438 dp and cut *Episodes* off at 412 dp and 360 dp. The row holds the chips
 * the page has, and there is none when it has neither. The TV and the desktops keep their one row.
 */
@Composable
internal fun EpisodesHeader(
    watchedLabel: String?, shuffleLabel: String?, onShuffle: () -> Unit, shuffleFocusRequester: FocusRequester? = null,
    // DEB-4070 (FR-5) — the phone's *Download season* chip, left of Shuffle; touch only.
    downloadLabel: String? = null, onDownload: () -> Unit = {},
    compact: Boolean = false,
) {
    val colors = RaviloTheme.colors
    @Composable fun Title() {
        Text(
            str("detail.episodes"),
            color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            fontFamily = SpaceGrotesk, letterSpacing = (-0.5).sp,
        )
        if (watchedLabel != null) {
            Spacer(Modifier.width(12.dp))
            Text(watchedLabel, color = colors.textSecondary, fontSize = 13.sp)
        }
    }
    @Composable fun DownloadChip() {
        Row(
            modifier = Modifier.testTag(SeriesDetailTags.DOWNLOAD_CHIP).height(36.dp).clip(RoundedCornerShape(18.dp)).background(colors.surfaceVariant)
                .clickable(onClick = onDownload).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(downloadLabel.orEmpty(), color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, softWrap = false)
        }
    }
    @Composable fun ShuffleChip() {
        val shape = RoundedCornerShape(18.dp)
        var focused by rememberFocusVisual()
        Row(
            modifier = Modifier
                .testTag(SeriesDetailTags.SHUFFLE_CHIP)
                .height(36.dp)
                .clip(shape)
                .background(colors.surfaceVariant)
                .focusRing(focused, shape, colors.focusRing, 2.dp)
                .dpadFocusable(focusRequester = shuffleFocusRequester, onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = onShuffle)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            dev.jellystructure.ravilo.ui.components.ShuffleGlyph(colors.text, 15.dp)
            Spacer(Modifier.width(7.dp))
            Text(shuffleLabel.orEmpty(), color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
        }
    }
    if (compact) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = raviloHPad), verticalAlignment = Alignment.CenterVertically) { Title() }
            if (downloadLabel != null || shuffleLabel != null) Row(
                Modifier.testTag(SeriesDetailTags.CHIP_ROW).fillMaxWidth().padding(horizontal = raviloHPad).height(44.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (downloadLabel != null) DownloadChip()
                if (shuffleLabel != null) ShuffleChip()
            }
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = raviloHPad)
            .then(if (shuffleLabel != null || downloadLabel != null) Modifier.heightIn(min = 44.dp) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Title()
        if (downloadLabel != null) {
            Spacer(Modifier.weight(1f))
            DownloadChip()
            if (shuffleLabel != null) Spacer(Modifier.width(8.dp))
        } else if (shuffleLabel != null) {
            Spacer(Modifier.weight(1f))
        }
        if (shuffleLabel != null) ShuffleChip()
    }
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

/**
 * R142 — per-episode played toggle: a second focusable below each EpisodeCard (the card stays the play
 * target; D-pad steps card → toggle → next card). SELECT marks the episode played/unplayed via the
 * server, and the store overlay re-emit re-renders the ✓ / count / season bar / up-next.
 */
@Composable
private fun EpisodeWatchToggle(watched: Boolean, onToggle: () -> Unit, tag: String = "") {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val shape = RoundedCornerShape(8.dp)
    val bg = if (watched) colors.badgeWatched.copy(alpha = 0.16f) else colors.surfaceVariant
    Row(
        modifier = Modifier
            .testTag(tag)
            .clip(shape)
            .background(bg)
            .focusRing(focused, shape, colors.focusRing, 2.dp)
            .dpadFocusable(
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onSelect = onToggle,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // R315 — drawn, not typed.
        if (watched) CheckGlyph(colors.badgeWatched, 13.dp) else RingGlyph(colors.textSecondary, 13.dp)
        Spacer(Modifier.width(5.dp))
        Text(
            if (watched) str("action.watched") else str("action.mark_watched"),
            color = colors.text,
            fontSize = 12.sp,
        )
    }
}
