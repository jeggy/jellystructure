package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.WaitIndicator
import dev.jellystructure.ravilo.ui.components.WaitSize
import dev.jellystructure.shared.tv.weekdayKey
import dev.jellystructure.shared.tv.monthKey
import dev.jellystructure.ravilo.ui.focus.chipFocusRing
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalLiveConfig
import dev.jellystructure.ravilo.ui.components.StaticContentRow
import dev.jellystructure.ravilo.ui.focus.EdgeBand
import dev.jellystructure.ravilo.ui.focus.LocalRowBand
import dev.jellystructure.ravilo.ui.focus.RowBand
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.rememberEdgeBringIntoViewSpec
import dev.jellystructure.ravilo.ui.focus.rememberGutterBringIntoViewSpec
import dev.jellystructure.ravilo.ui.focus.requestFocusAwaiting
import dev.jellystructure.ravilo.ui.focus.scrollThenFocus
import dev.jellystructure.ravilo.ui.focus.wholeOrGoneScrollDistance
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.UpcomingFeed
import dev.jellystructure.shared.tv.UpcomingItem
import dev.jellystructure.shared.tv.UpcomingStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

sealed class UpcomingState {
    data object Loading : UpcomingState()
    data class Loaded(val feed: UpcomingFeed) : UpcomingState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : UpcomingState()
}

/**
 * R366 (owner decision, 2026-10-04) — the calendar's last known answer, as [defaultDiscoverSegment]'s
 * `upcomingEmpty`: a `Loaded` feed with no `items` is empty (`true`) — overdue (`missing`) episodes alone do not
 * change that, as the page then still reads *Nothing scheduled* under *All* — and one with any item is not
 * (`false`). `Loading` and `Error` keep [previous], so a failed refresh never forgets the last answer and a first
 * launch stays `null` (never fetched).
 */
fun upcomingEmptyAfter(previous: Boolean?, state: UpcomingState): Boolean? = when (state) {
    is UpcomingState.Loaded -> state.feed.items.isEmpty()
    UpcomingState.Loading, is UpcomingState.Error -> previous
}

/** R160 — the calendar is the same for every viewer; `getUpcoming()` is itself server-cached
 *  (UpcomingService), so re-fetching on every silent refresh is cheap. */
class UpcomingStore(private val apiClient: TvApiClient) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<UpcomingState>(UpcomingState.Loading)
    val state: StateFlow<UpcomingState> = _state.asStateFlow()
    val listState = LazyListState()
    /** Bug fix: the exact card (matching `StaticContentRow`'s `itemKey` — a plain item id for the
     *  day rows, "missing:<id>" for the missing row) to re-focus on Back-return, so the user lands
     *  back on the card they opened instead of the nav bar. */
    var lastSelectedItemKey: String? = null

    init { load() }

    fun load() {
        _state.value = UpcomingState.Loading
        scope.launch {
            _state.value = runCatching { UpcomingState.Loaded(apiClient.getUpcoming()) }
                .getOrElse { UpcomingState.Error(it.message ?: "", loadErrorKindOf(it)) }
        }
    }

    fun refresh(silent: Boolean = true) {
        if (!silent) { load(); return }
        scope.launch {
            runCatching { apiClient.getUpcoming() }.getOrNull()?.let { _state.value = UpcomingState.Loaded(it) }
        }
    }
}

private enum class UpcomingFilter { ALL, SERIES, MOVIES }

/**
 * DEB-9977 (FR-3) — the opened card's key, for the one row that holds it. A row told a key it does not hold reports
 * it restored at once, which would spend the key before the row that holds the card had focused it; and the key
 * was never spent at all, so that row focused the card again each time the list scrolled it back in.
 */
private fun UpcomingStore.returnKeyIn(row: List<UpcomingEntry>, inMissingRow: Boolean): String? =
    lastSelectedItemKey?.takeIf { key -> row.any { it.restoreKey(inMissingRow) == key } }

/**
 * R262 — content-only: the frame (`screens/DiscoverScreen.kt`) owns the app bar, the page header
 * (title/subtitle) and the segment bar now; this renders everything below them for the Coming Soon
 * segment, into a [LazyColumn] anchored on the frame's shared [navBarFR]/[columnFR]/[listState] so
 * Back-to-top and "AppBar Down → content" keep working the same as before the merge.
 */
@Composable
fun UpcomingContent(
    store: UpcomingStore,
    feed: UpcomingFeed,
    listState: LazyListState,
    navBarFR: FocusRequester,
    columnFR: FocusRequester,
    // True only on the fresh entry a chip press caused — a genuinely fresh tab entry (no chip press,
    // no restore target) still wants the AppBar focused, same as every other tab screen.
    focusSegmentOnEntry: Boolean,
    onItemSelect: (UpcomingItem) -> Unit,
) {
    val colors = RaviloTheme.colors
    val scope = rememberCoroutineScope()
    // R33 — only runs while this segment is the one actually composed (FR-R262-8: unchanged from
    // before the merge, when switching segments tore this down the same way).
    val live = LocalLiveConfig.current
    LaunchedEffect(live) { live?.collect { store.refresh(silent = true) } }
    var filter by remember { mutableStateOf(UpcomingFilter.ALL) }
    val filtered = remember(feed, filter) {
        when (filter) {
            UpcomingFilter.ALL -> feed.items
            UpcomingFilter.SERIES -> feed.items.filter { it.kind == MediaKind.SERIES }
            UpcomingFilter.MOVIES -> feed.items.filter { it.kind == MediaKind.MOVIE }
        }
    }
    // `feed.items` is already server-sorted by date — LinkedHashMap preserves that chronological order.
    val grouped = remember(filtered) {
        val map = LinkedHashMap<String, MutableList<UpcomingItem>>()
        filtered.forEach { map.getOrPut(it.date) { mutableListOf() }.add(it) }
        map
    }
    val days = remember(grouped) { grouped.keys.toList() }
    // DEB-2078 FR-2/FR-7 — the rows are stacked entries; `grouped` stays per item, so the date strip's number
    // and the Missing pill keep counting episodes.
    val dayEntries = remember(grouped) { grouped.mapValues { (_, items) -> stackUpcoming(items, byDay = true) } }
    val missingEntries = remember(feed.missing) { stackUpcoming(feed.missing, byDay = false) }
    // Item 0 = controls (filter chips/jump pill/date rail). Then either one "empty" placeholder or one
    // item per day. Used to compute the missing-jump-pill's scroll target correctly in both cases.
    val missingHeaderIndex = 1 + (if (filtered.isEmpty()) 1 else days.size)
    // DEB-9977 (FR-1, FR-2) — a date and the Missing pill scrolled the list and kept the highlight, on a control the
    // scroll had just taken off the screen. The row they scroll to now takes it: its first card, or the card left there.
    val dayRowFRs = remember(days) { days.associateWith { FocusRequester() } }
    val missingRowFR = remember { FocusRequester() }
    fun jumpTo(index: Int, row: FocusRequester?) {
        scope.launch {
            // Sequenced, never raced: a key during the scroll cancels it, and the row is then not asked.
            listState.animateScrollToItem(index)
            row?.requestFocusAwaiting()
        }
    }

    // Bug fix: only default focus to the AppBar on a genuinely fresh entry — when returning from a
    // detail screen we just opened a card from, restoreItemKey (passed to StaticContentRow below)
    // re-focuses that exact card instead, matching BrowseScreen's R139 pattern.
    LaunchedEffect(Unit) { if (store.lastSelectedItemKey == null && !focusSegmentOnEntry) runCatching { navBarFR.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        // Index accounting for animateScrollToItem from the date rail: item 0 = controls block
        // (filter chips/jump pill/date rail), then one item per day section.
        // DEB-6651 (restores FR-R367-1) — one framing rule for the row's heading request and the card's own, as Request
        // has had since R367. Left to the platform default, Android TV's pivot spec pins BOTH targets' tops to its pivot
        // line; they are ~97 px apart, so the list re-scrolled between them for as long as a card stayed focused.
        val edgeBringIntoViewSpec = rememberEdgeBringIntoViewSpec(EdgeBand.DISCOVER_COMING_SOON)
        // DEB-9909 (FR-1) — the band put a focused day's row a third of the way down the list, which left the bottom of
        // the chips-and-dates block showing under the tab strip. Item 0 is that block: it rests whole or not drawn.
        @OptIn(ExperimentalFoundationApi::class)
        val framingSpec = remember(edgeBringIntoViewSpec, listState) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                    val distance = edgeBringIntoViewSpec.calculateScrollDistance(offset, size, containerSize)
                    val controls = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 } ?: return distance
                    return wholeOrGoneScrollDistance(distance, offset, size, containerSize, controls.offset.toFloat(), controls.size.toFloat())
                }
            }
        }
        // DEB-9895 (FR-3) — the day rows and the overdue row are one band: Down from the chips or the date strip lands
        // on a row's first card, and between two days the column is kept.
        val rowBand = remember { RowBand() }
        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides framingSpec, LocalRowBand provides rowBand) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().focusRequester(columnFR),
                contentPadding = PaddingValues(bottom = 120.dp),
            ) {
                item(key = "up-controls") {
                    // DEB-9909 (FR-2) — the date strip runs to both screen edges and pads itself, as the day rows under it.
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(horizontal = raviloHPad),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilterChips(filter, onFilterChange = { filter = it })
                            if (feed.missing.isNotEmpty()) {
                                Spacer(Modifier.weight(1f))
                                MissingJumpPill(feed.missing.size) { jumpTo(missingHeaderIndex, missingRowFR) }
                            }
                        }
                        if (days.isNotEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            DateRail(days, grouped) { day -> jumpTo(1 + days.indexOf(day), dayRowFRs[day]) }
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item(key = "up-empty") {
                        Box(Modifier.fillMaxWidth().padding(horizontal = raviloHPad, vertical = 60.dp)) {
                            Text(str("up.nothing"), color = colors.textSecondary, fontSize = 15.sp)
                        }
                    }
                } else {
                    days.forEach { day ->
                        item(key = "up-day:$day") {
                            val entries = dayEntries[day].orEmpty()
                            StaticContentRow(
                                title = dayLabel(day),
                                items = entries,
                                itemKey = { it.restoreKey(inMissingRow = false) },
                                restoreItemKey = store.returnKeyIn(entries, inMissingRow = false),
                                onRestored = { store.lastSelectedItemKey = null },
                                rowFocusRequester = dayRowFRs[day],
                            ) { _, entry, fr ->
                                UpcomingCard(entry, fr, onSelect = { store.lastSelectedItemKey = entry.restoreKey(inMissingRow = false); onItemSelect(entry.opens()) })
                            }
                        }
                    }
                }

                if (feed.missing.isNotEmpty()) {
                    item(key = "up-missing-head") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = raviloHPad).padding(top = 28.dp, bottom = 8.dp)) {
                            Text(str("up.missing_title"), color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Text(str("up.missing_sub"), color = colors.textSecondary, fontSize = 13.sp)
                        }
                    }
                    item(key = "up-missing-row") {
                        StaticContentRow(
                            title = null,
                            items = missingEntries,
                            itemKey = { it.restoreKey(inMissingRow = true) },
                            restoreItemKey = store.returnKeyIn(missingEntries, inMissingRow = true),
                            onRestored = { store.lastSelectedItemKey = null },
                            rowFocusRequester = missingRowFR,
                        ) { _, entry, fr ->
                            UpcomingCard(entry, fr, onSelect = { store.lastSelectedItemKey = entry.restoreKey(inMissingRow = true); onItemSelect(entry.opens()) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChips(active: UpcomingFilter, onFilterChange: (UpcomingFilter) -> Unit) {
    val colors = RaviloTheme.colors
    val chips = listOf(UpcomingFilter.ALL to "up.all", UpcomingFilter.SERIES to "up.series", UpcomingFilter.MOVIES to "up.movies")
    val frs = remember { chips.map { FocusRequester() } }
    val activeIdx = chips.indexOfFirst { it.first == active }.coerceAtLeast(0)
    // R365 (FR-R365-4) — any entry into the row (Down from the tab strip, Up from the date rail) lands on the SELECTED
    // chip, not the one nearest the key (R350 FR-5's rule for the tab strip, applied here). Not lazy: always attached.
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .focusProperties { onEnter = { runCatching { frs[activeIdx].requestFocus() } } }
            .focusGroup(),
    ) {
        chips.forEachIndexed { i, (kind, labelKey) ->
            val isActive = active == kind
            var focused by rememberFocusVisual()
            Box(
                modifier = Modifier
                    .background(if (isActive) colors.accent else colors.surfaceVariant, RoundedCornerShape(20.dp))
                    .then(if (focused && !isActive) Modifier.background(colors.surfaceVariant, RoundedCornerShape(20.dp)) else Modifier)
                    // Bug fix: the active chip's solid accent background hid focus entirely (only the
                    // inactive branch above got a focus treatment) — a border shows regardless of active
                    // state, so you can always tell which chip has D-pad focus.
                    .chipFocusRing(focused, isActive, RoundedCornerShape(20.dp), colors)
                    .dpadFocusable(
                        focusRequester = frs[i],
                        onFocused = { focused = true },
                        onBlurred = { focused = false },
                        onLeft = { if (i > 0) frs[i - 1].requestFocus() },
                        onRight = { if (i < chips.lastIndex) frs[i + 1].requestFocus() },
                        onSelect = { onFilterChange(kind) },
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    str(labelKey),
                    color = if (isActive) colors.onAccent else colors.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun MissingJumpPill(count: Int, onClick: () -> Unit) {
    val fr = remember { FocusRequester() }
    var focused by rememberFocusVisual()
    Box(
        modifier = Modifier
            .background(Color(0xFFE0393A).copy(alpha = if (focused) 0.9f else 0.75f), RoundedCornerShape(20.dp))
            .dpadFocusable(focusRequester = fr, onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(str("up.missing_jump", mapOf("count" to count.toString())), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DateRail(days: List<String>, grouped: Map<String, List<UpcomingItem>>, onDaySelect: (String) -> Unit) {
    val colors = RaviloTheme.colors
    val frs = remember(days) { days.map { FocusRequester() } }
    val railState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // DEB-9909 (FR-2) — a date scrolled off the strip is not composed and its requester is attached to nothing: asking
    // it for focus did nothing, and the walk back stopped on the first date still drawn. Such a date is scrolled in first.
    fun focusDate(to: Int) {
        if (railState.layoutInfo.visibleItemsInfo.any { it.index == to }) frs[to].requestFocus()
        else scope.launch { scrollThenFocus(railState, to, frs[to]) {} }
    }
    // DEB-9909 (FR-2) — the strip's own horizontal rule. It used to inherit the page's vertical band, which held the
    // focused date 30 % of the way along the strip.
    @OptIn(ExperimentalFoundationApi::class)
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberGutterBringIntoViewSpec(raviloHPad)) {
        LazyRow(
            state = railState,
            contentPadding = PaddingValues(horizontal = raviloHPad),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(days.size, key = { i -> "rail:${days[i]}" }) { i ->
                val day = days[i]
                val date = remember(day) { runCatching { LocalDate.parse(day) }.getOrNull() }
                var focused by rememberFocusVisual()
                Column(
                    modifier = Modifier
                        .background(colors.surfaceVariant, RoundedCornerShape(10.dp))
                        // DEB-9909 (FR-3) — the ring the filter chips above draw; the 25 % accent tint it replaces read as a mark on a day.
                        .chipFocusRing(focused, selected = false, RoundedCornerShape(10.dp), colors)
                        .dpadFocusable(
                            focusRequester = frs[i],
                            onFocused = { focused = true },
                            onBlurred = { focused = false },
                            onLeft = { if (i > 0) focusDate(i - 1) },
                            onRight = { if (i < days.lastIndex) focusDate(i + 1) },
                            onSelect = { onDaySelect(day) },
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        date?.let { weekdayAbbrev(it.dayOfWeek).uppercase() } ?: "",
                        color = colors.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        date?.day?.toString() ?: "?",
                        color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        date?.let { monthAbbrev(it.month).uppercase() } ?: "",
                        color = colors.textSecondary, fontSize = 10.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${grouped[day]?.size ?: 0}",
                        color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

/** DEB-2078 FR-3 — the deck: how much of each edge shows, and how far the face gives up for them. */
private val STACK_EDGE_PEEK = 8.dp
private val STACK_FACE_INSET = 16.dp

@Composable
private fun UpcomingCard(entry: UpcomingEntry, focusRequester: FocusRequester?, onSelect: () -> Unit) {
    val colors = RaviloTheme.colors
    val item = entry.opens()
    val stack = (entry as? UpcomingEntry.Stack)?.members
    val status = remember(entry) { stack?.let { stackStatus(it) } }
    var focused by rememberFocusVisual()
    val gradient = remember(item.title) { gradientFor(item.title) }
    // Same draw-only focus treatment as Tile.kt (R42/R43): scale + shadow in graphicsLayer, ring in
    // drawWithCache — no animated value is read at composition, so the card never recomposes per frame.
    val focusSpec = remember { RaviloMotion.focusSpring<Float>() }
    val dpSpec = remember { RaviloMotion.focusSpring<Dp>() }
    val scale by animateFloatAsState(if (focused) RaviloMotion.TILE_FOCUS_SCALE else 1f, focusSpec, label = "upCardScale")
    val ringWidth by animateDpAsState(if (focused) 3.dp else 0.dp, dpSpec, label = "upCardRing")
    val glowElevation by animateDpAsState(if (focused) 24.dp else 0.dp, dpSpec, label = "upCardShadow")
    val cardShape = remember { RoundedCornerShape(10.dp) }
    // Cross-module `val` properties (item.posterUrl is declared in :shared) aren't
    // smart-cast — bind to a local val first. R167: not-held items have no on-disk poster —
    // fall back to the client-direct-CDN remote poster before the gradient placeholder.
    val posterUrl = item.posterUrl ?: item.posterRemoteUrl

    Column(modifier = Modifier.width(220.dp)) {
        // FR-5 — the whole footprint is the one focus stop and scales together; the shadow, the clip and the ring
        // belong to the front face alone, so the deck stays visible behind a ring that traces the card you press.
        Box(
            modifier = Modifier
                .width(220.dp)
                .height(124.dp)
                .dpadFocusable(focusRequester = focusRequester, onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = onSelect)
                .graphicsLayer { scaleX = scale; scaleY = scale },
        ) {
            if (stack != null) {
                StackEdge(posterUrl, item.title, gradient, Modifier.padding(end = STACK_EDGE_PEEK, top = 7.dp, bottom = 7.dp), dim = 0.42f, highlight = 0.40f)
                StackEdge(posterUrl, item.title, gradient, Modifier.padding(top = 14.dp, bottom = 14.dp), dim = 0.64f, highlight = 0.28f)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = if (stack != null) STACK_FACE_INSET else 0.dp)
                    .graphicsLayer {
                        shadowElevation = glowElevation.toPx()
                        shape = cardShape
                        clip = true
                        ambientShadowColor = colors.focusGlow
                        spotShadowColor = colors.focusGlow
                    }
                    .drawWithCache {
                        val radius = CornerRadius(10.dp.toPx())
                        onDrawWithContent {
                            drawContent()
                            val bw = ringWidth.toPx()
                            if (bw > 0f) drawRoundRect(
                                color = colors.focusRing,
                                cornerRadius = radius,
                                style = Stroke(width = bw),
                                topLeft = Offset(bw / 2f, bw / 2f),
                                size = Size(size.width - bw, size.height - bw),
                            )
                        }
                    },
            ) {
                if (posterUrl != null) {
                    RemoteImage(posterUrl, item.title, Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize().background(gradient))
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))))

                Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (item.kind == MediaKind.MOVIE) str("up.movie") else str("up.episode"),
                        color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    if (status != null) {
                        stackPillText(status)?.let { (label, color) -> StatusPill(label, color, spinner = false) }
                        status.downloading?.let { d -> StatusPill(d.progress?.let { "$it%" } ?: "…", Color(0xFF3B82F6), spinner = true) }
                    } else {
                        statusPillText(item)?.let { (label, color) -> StatusPill(label, color, spinner = item.status == UpcomingStatus.DOWNLOADING) }
                    }
                }

                // FR-3 — a stack says the stack's earliest air time (none on a Missing stack) and how many it holds.
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom) {
                    Text(
                        (if (stack != null) stackEarliestTime(stack) else item.time) ?: releaseTypeLabel(item) ?: "",
                        color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp,
                    )
                    if (stack != null) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            str("up.episodes_count", mapOf("n" to stack.size.toString())),
                            color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                            modifier = Modifier
                                .background(Color(0xBD0A0C13), RoundedCornerShape(5.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(5.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(item.title, color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val episodeLine = when {
            stack != null -> stackEpisodeRange(stack)
            item.kind == MediaKind.SERIES && item.season != null && item.episode != null ->
                dev.jellystructure.shared.tv.episodeCode(item.season!!, item.episode!!) + (item.episodeTitle?.let { " · $it" } ?: "")   // R346
            else -> null
        }
        // DEB-2250 FR-1..FR-3: the lines under the title; the year is not one of them.
        upcomingCardSubLines(item.kind == MediaKind.MOVIE, episodeLine, item.network, item.genre).forEachIndexed { i, line ->
            Text(line, color = colors.textSecondary.copy(alpha = if (i == 0) 1f else 0.8f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val wasDue = when {
            status != null -> if (status.pill == StackPill.ALL_MISSING) stackEarliestDate(stack!!) else null
            item.status == UpcomingStatus.MISSING -> item.date
            else -> null
        }
        if (wasDue != null) {
            Text(str("up.was_due", mapOf("date" to dateTextOrRaw(wasDue, LocalLang.current))), color = Color(0xFFE0393A), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** FR-3 — one card edge of the deck: the series' own art, dimmed, with a light line along the top. */
@Composable
private fun StackEdge(posterUrl: String?, title: String, gradient: Brush, modifier: Modifier, dim: Float, highlight: Float) {
    val shape = RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)
    Box(modifier.fillMaxSize().clip(shape)) {
        if (posterUrl != null) RemoteImage(posterUrl, title, Modifier.fillMaxSize(), alignment = Alignment.CenterEnd)
        else Box(Modifier.fillMaxSize().background(gradient))
        Box(Modifier.fillMaxSize().background(Color(0xFF04050A).copy(alpha = dim)))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = highlight)))
    }
}

@Composable
private fun StatusPill(label: String, color: Color, spinner: Boolean) {
    Row(
        modifier = Modifier.background(color, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (spinner) {
            WaitIndicator()
        }
        Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** FR-4 — the stack's own status pill; its words carry the state, the colour only echoes them. */
@Composable
private fun stackPillText(status: StackStatus): Pair<String, Color>? = when (status.pill) {
    StackPill.ALL_AVAILABLE -> str("up.available") to Color(0xFF22A559)
    StackPill.SOME_AVAILABLE -> str("up.available_of", mapOf("k" to status.available.toString(), "n" to status.size.toString())) to Color(0xFFB7791F)
    StackPill.ALL_MISSING -> str("up.missing") to Color(0xFFE0393A)
    StackPill.NONE -> null
}

/**
 * DEB-2250 FR-1..FR-3 — the lines under a Coming Soon card's title. A film: its genre, if any. A series:
 * the episode line, then `network · genre` with blank parts dropped. Never the year.
 */
internal fun upcomingCardSubLines(isMovie: Boolean, episodeLine: String?, network: String?, genre: String?): List<String> {
    if (isMovie) return listOfNotNull(genre?.takeIf { it.isNotBlank() })
    val last = listOfNotNull(network?.takeIf { it.isNotBlank() }, genre?.takeIf { it.isNotBlank() }).joinToString("  ·  ")
    return listOfNotNull(episodeLine ?: "", last.takeIf { it.isNotEmpty() })
}

@Composable
private fun statusPillText(item: UpcomingItem): Pair<String, Color>? = when (item.status) {
    UpcomingStatus.DOWNLOADING -> (item.progress?.let { "$it%" } ?: "…") to Color(0xFF3B82F6)
    UpcomingStatus.AVAILABLE -> str("up.available") to Color(0xFF22A559)
    UpcomingStatus.MISSING -> str("up.missing") to Color(0xFFE0393A)
    UpcomingStatus.MONITORED -> null
}

/** FR-R168-8 — the string key for the label an item carries: its release type, or "Expected" for Radarr's estimate. */
internal fun releaseTypeLabelKey(releaseType: String?, dateEstimated: Boolean): String? = when {
    releaseType == "digital" -> "up.release_digital"
    releaseType == "physical" -> "up.release_physical"
    releaseType == "cinema" -> "up.release_cinema"
    dateEstimated -> "up.release_expected"
    else -> null
}

@Composable
private fun releaseTypeLabel(item: UpcomingItem): String? =
    releaseTypeLabelKey(item.releaseType, item.dateEstimated)?.let { str(it) }

@Composable
private fun dayLabel(dateStr: String): String {
    val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return dateStr
    val relativeKey = relativeDayKey(date, todayOn(TimeZone.currentSystemDefault(), Clock.System.now()))
    if (relativeKey != null) return str(relativeKey)
    return str(
        "date.weekday_day_month",
        mapOf(
            "weekday" to weekdayAbbrev(date.dayOfWeek),
            "day" to date.day.toString(),
            "month" to monthAbbrev(date.month),
        ),
    )
}

/** The viewer's calendar date in [zone] — what a day label is measured against, not the UTC date (DEB-4289). */
internal fun todayOn(zone: TimeZone, now: Instant): LocalDate = now.toLocalDateTime(zone).date

/** The string key for a day row that is yesterday, today or tomorrow relative to [today]; null for any other day. */
internal fun relativeDayKey(date: LocalDate, today: LocalDate): String? = when (today.daysUntil(date)) {
    0 -> "up.day_today"
    1 -> "up.day_tomorrow"
    -1 -> "up.day_yesterday"
    else -> null
}

/**
 * R279 — was seven English literals. The calendar rail draws these upper-cased, which is a
 * presentational choice and not part of the string, so it is applied here rather than baked into
 * every translation.
 */
@Composable
internal fun weekdayAbbrev(d: DayOfWeek): String = str(weekdayKey(d))

/** R279 — see [weekdayAbbrev]; `month.*` is shared with the episode card's air date. */
@Composable
internal fun monthAbbrev(m: Month): String = str(monthKey(m))

// internal, not private: UpcomingDetailScreen.kt (a different file, same package) reuses this too.
internal val UPCOMING_GRADIENTS = listOf(
    Brush.linearGradient(listOf(Color(0xFF6D28D9), Color(0xFF1E3A8A))),
    Brush.linearGradient(listOf(Color(0xFFBE185D), Color(0xFF7C2D92))),
    Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF1E3A8A))),
    Brush.linearGradient(listOf(Color(0xFF9A3412), Color(0xFF7C2D12))),
    Brush.linearGradient(listOf(Color(0xFF334155), Color(0xFF0F172A))),
)

internal fun gradientFor(title: String): Brush =
    UPCOMING_GRADIENTS[(title.hashCode().let { if (it < 0) -it else it }) % UPCOMING_GRADIENTS.size]
