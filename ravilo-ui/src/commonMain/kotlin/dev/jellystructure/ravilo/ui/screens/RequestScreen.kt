package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.EdgeBand
import dev.jellystructure.ravilo.ui.focus.LocalRowBand
import dev.jellystructure.ravilo.ui.focus.RowBand
import dev.jellystructure.ravilo.ui.theme.raviloRowGap
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalLiveAcquisition
import dev.jellystructure.ravilo.ui.LocalLiveConfig
import dev.jellystructure.ravilo.ui.components.StaticContentRow
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.rememberEdgeBringIntoViewSpec
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.AcquisitionStatus
import dev.jellystructure.shared.tv.DiscoverEntry
import dev.jellystructure.shared.tv.DiscoverResponse
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RequestEntry
import dev.jellystructure.shared.tv.requestFeedTitle
import kotlinx.coroutines.launch

/** R170 — the Discover tab is always index 3: with the nav collapsed to one optional slot (this
 *  screen and [UpcomingScreen] are now the two segments of the same tab, not separate tabs), there's
 *  no more "shifts to 4 when Upcoming is also present" case to account for. */
const val DISCOVER_NAV_INDEX = 3

/**
 * R262 — content-only: the frame (`screens/DiscoverScreen.kt`) owns the app bar, the page header
 * (title/subtitle/Seerr pill) and the segment bar now; this renders everything below them for the
 * Request segment, anchored on the frame's shared [navBarFR]/[columnFR]/[listState].
 */
@Composable
fun RequestContent(
    store: DiscoverStore,
    data: DiscoverResponse,
    listState: LazyListState,
    navBarFR: FocusRequester,
    columnFR: FocusRequester,
    focusSegmentOnEntry: Boolean,
    onEntrySelect: (mediaType: String, tmdbId: Int) -> Unit,
) {
    val colors = RaviloTheme.colors
    val myRequests by store.myRequests.collectAsState()
    val scope = rememberCoroutineScope()

    // R33 live config refresh + payload-bearing acquisition patching (Phase 56) — only runs while
    // Request is the segment actually composed (FR-R262-8: unchanged from before the merge).
    val live = LocalLiveConfig.current
    LaunchedEffect(live) { live?.collect { store.refresh(silent = true) } }
    val acq = LocalLiveAcquisition.current
    LaunchedEffect(acq) { acq?.collect { store.applyAcquisition(it) } }

    // Restore scroll to last-selected row on Back-return from detail. Bug fix: only default focus to
    // the AppBar on a genuinely fresh entry — when returning from a detail/search screen we just
    // opened a tile from, restoreItemKey (passed to StaticContentRow below) re-focuses that exact tile
    // instead, matching BrowseScreen's R139 pattern.
    LaunchedEffect(Unit) {
        val idx = store.lastSelectedRowIndex
        if (idx >= 0) {
            listState.scrollToItem(idx.coerceAtLeast(0))
        }
        if (store.lastSelectedItemKey == null && !store.returnToSearchPill && !focusSegmentOnEntry) runCatching { navBarFR.requestFocus() }
    }

    Box(Modifier.fillMaxSize()) {
    // R140: match Home — bigger peek (next-row title peeks below), top inset clears the bar on UP.
    // R367 (Fix 2) — inset 0: the 64 dp was Home's (it clears Home's overlay app bar); Discover's list starts below the
    // tab strip and nothing overlays it, so with 64 the row and its tile had no common resting place and the rows bounced.
    val edgeBringIntoViewSpec = rememberEdgeBringIntoViewSpec(EdgeBand.DISCOVER_REQUEST)
    // DEB-9895 (FR-3) — the tab's rows are one band: Down from the tabs or the search pill lands on a row's first tile,
    // and between two rows the column is kept.
    val rowBand = remember { RowBand() }
    @OptIn(ExperimentalFoundationApi::class)
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeBringIntoViewSpec, LocalRowBand provides rowBand) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().focusRequester(columnFR),
            contentPadding = PaddingValues(bottom = 240.dp), // R140 bottom lift
        ) {
            // Phase 139 §D.2 — "In progress": the viewer's own not-yet-available requests, so a
            // strict-waiting pick from days ago is easy to find again (and switch, from its detail page).
            if (myRequests.isNotEmpty()) {
                item(key = "discover-in-progress") {
                    Spacer(Modifier.height(raviloRowGap))
                    StaticContentRow(
                        title = str("request.in_progress"),
                        items = myRequests,
                        itemKey = { e -> "in-progress:${e.entry.tmdbId}" },
                    ) { _, e, fr ->
                        RequestTile(e, focusRequester = fr) {
                            onEntrySelect(if (e.entry.mediaKind == MediaKind.SERIES) "tv" else "movie", e.entry.tmdbId)
                        }
                    }
                }
            }
            if (data.rows.isEmpty()) {
                item(key = "discover-empty") {
                    Column(Modifier.padding(horizontal = raviloHPad, vertical = 32.dp)) {
                        Text(
                            str("request.empty"),
                            color = colors.textSecondary, fontSize = 14.sp,
                        )
                    }
                }
            }
            items(data.rows.size, key = { ri -> data.rows[ri].feedId }) { ri ->
                val row = data.rows[ri]
                val lang = LocalLang.current
                Spacer(Modifier.height(raviloRowGap))
                StaticContentRow(
                    title = requestFeedTitle(row.feedName, row.endpoint) { k, v -> t(k, lang, v) },
                    items = row.entries,
                    itemKey = { e -> "${row.feedId}:${e.entry.tmdbId}" },
                    // Bug fix: only the row we last opened a tile from carries a restore target.
                    restoreItemKey = if (ri == store.lastSelectedRowIndex) store.lastSelectedItemKey else null,
                ) { _, e, fr ->
                    RequestTile(e, focusRequester = fr) {
                        store.lastSelectedRowIndex = ri
                        store.lastSelectedItemKey = "${row.feedId}:${e.entry.tmdbId}"
                        onEntrySelect(if (e.entry.mediaKind == MediaKind.SERIES) "tv" else "movie", e.entry.tmdbId)
                    }
                }
            }
        }
    }
    }
}

// R262 — not private: the frame's shared header (screens/DiscoverScreen.kt) renders this beside the
// title on the Request segment, same file boundary as RequestTile/tmdbImg below.
@Composable
internal fun SeerrSearchPill(
    onSelect: () -> Unit,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onBlurred: () -> Unit = {},
    // R350 (FR-R350-21) — Left/Down: the selected tab; Up: the top bar's Discover item; Right: nothing (swallowed).
    onLeft: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    onUp: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    Text(
        text = str("search_seerr"),
        color = if (focused) colors.background else colors.text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = Sora,
        modifier = Modifier
            .background(if (focused) colors.text else colors.surfaceVariant, RoundedCornerShape(20.dp))
            .focusRing(focused, RoundedCornerShape(20.dp), colors.focusRing, 2.dp)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true; onFocused() }, onBlurred = { focused = false; onBlurred() },
                onLeft = onLeft, onDown = onDown, onUp = onUp, onRight = onRight,
                onSelect = onSelect,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/**
 * R171 — a plain Request tile (poster + status badge + title + year·genre·rating), replacing the
 * retired chart `RankTile` (no rank numeral, weeks-on-chart, or trend arrow — Seerr's discover feeds
 * carry no chart framing). Reuses the shared [Tile] component like every other row in the app.
 * Non-private: also used by [SeerrSearchScreen]'s result grid.
 */
@Composable
internal fun RequestTile(e: DiscoverEntry, focusRequester: FocusRequester? = null, onFocused: () -> Unit = {}, onSelect: () -> Unit) {
    val colors = RaviloTheme.colors
    Tile(
        title = e.entry.title,
        posterUrl = tmdbPoster(e.entry.posterPath) ?: tmdbImg(e.entry.backdropPath),
        subtitle = requestSubline(e.entry),
        episodeBadge = discoverStatusLabel(e.acquisition, LocalLang.current),
        episodeBadgeColor = discoverStatusColor(e.acquisition.status, colors.accent).copy(alpha = 0.92f),
        focusRequester = focusRequester,
        onFocused = onFocused,
        onSelect = onSelect,
    )
}

// ── shared helpers (also used by DiscoverDetailScreen) ──────────────────────────

internal fun tmdbImg(path: String?): String? =
    path?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w780$it" }

/** Portrait poster URL for Request tiles (w500 fits the ~150dp poster well). */
internal fun tmdbPoster(path: String?): String? =
    path?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w500$it" }

internal fun requestSubline(e: RequestEntry): String =
    listOfNotNull(e.year?.toString(), e.genre, e.rating?.let { "★$it" }).joinToString("  ·  ")

/**
 * R279 — was nine English sentences written straight into this `when`, on every device in every
 * language. [lang] is the viewer's, from `LocalLang` at both call sites.
 */
internal fun discoverStatusLabel(a: AcquisitionRecord, lang: String): String? = when (a.status) {
    AcquisitionStatus.AVAILABLE -> t("acq.in_library", lang)
    AcquisitionStatus.REQUESTED -> t("acq.requested", lang)
    AcquisitionStatus.QUEUED -> a.queuePosition
        ?.let { t("acq.in_queue_n", lang, mapOf("n" to it.toString())) }
        ?: t("acq.in_queue", lang)
    AcquisitionStatus.DOWNLOADING -> {
        val amt = if (a.episodesTotal > 0) "${a.episodesDone}/${a.episodesTotal}" else "${a.progress}%"
        val flag = when {
            a.flags.stalled -> " · " + t("acq.flag_stalled", lang)
            a.flags.metadata -> " · " + t("acq.flag_starting", lang)
            else -> ""
        }
        t("acq.fetching", lang, mapOf("amount" to amt)) + flag
    }
    AcquisitionStatus.IMPORTING -> t("acq.importing", lang)
    AcquisitionStatus.FAILED -> t("acq.failed", lang)
    // Bug fix (2026-07-05): every not-yet-requested tile showed a "Request" badge — every title in a
    // feed always has this state until acted on, so it added noise rather than information. No badge
    // at all is the tile's neutral/default look; a real status only appears once one exists.
    AcquisitionStatus.NOT_REQUESTED -> null
}

internal fun discoverStatusColor(status: AcquisitionStatus, accent: Color): Color = when (status) {
    AcquisitionStatus.AVAILABLE -> Color(0xFF38C172)
    AcquisitionStatus.FAILED -> Color(0xFFE3554E)
    AcquisitionStatus.NOT_REQUESTED -> Color.Black.copy(alpha = 0.6f)
    else -> accent
}
