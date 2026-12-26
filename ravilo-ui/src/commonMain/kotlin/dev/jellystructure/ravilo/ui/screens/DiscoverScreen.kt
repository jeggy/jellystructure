package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.platform.testTag
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.jellystructure.ravilo.ui.components.LoadErrorState
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.focus.backToTopOnBack
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.FacetItem
import dev.jellystructure.shared.tv.UpcomingItem
import kotlinx.coroutines.launch

/**
 * R262 — one Discover frame, not three screens. One [AppBar], one page header (title + subtitle, plus
 * the Seerr pill only for Request) and one [DiscoverSegmentBar], composed **once** for as long as
 * `Dest.Discover` is on top — a chip press changes only the content region below them (FR-R262-1).
 * Loading/Error are content-region states, never page states (FR-R262-2): the frame always stands.
 *
 * The three stores are constructed by the caller (`RaviloApp.kt`'s `is Dest.Discover ->` branch) via
 * `keptStore(...)`, one call per available segment, so entering Discover warms every tab regardless of
 * which one is shown first (FR-R262-7); [upcomingStore]/[requestStore] are `null` exactly when their
 * segment isn't in [segments] (Sonarr/Radarr or Seerr not configured) and are never rendered in that
 * case. [taxonomyStore] is never null — the three library-taxonomy segments are never gated.
 *
 * `navBarFR` and one [LazyListState] + one content-column [FocusRequester] per segment KIND are lifted
 * here (not inside each content composable) so Back-to-top (FR-R262-5) and "AppBar Down → content"
 * (unchanged) can always reach whichever one is active; Studios/Networks/Genres share one, matching
 * their shared store. This also means a Request/Taxonomy scroll position now survives a round trip to
 * a different segment and back within the same visit — more than FR-R262-4 requires, not less.
 */
@Composable
fun DiscoverScreen(
    /** R310 (FR-R310-5) — `null` when no segment is available: no chips, and FR-R243-8's sentence. */
    segment: DiscoverSegment?,
    segments: List<DiscoverSegment>,
    onSegment: (DiscoverSegment) -> Unit,
    // R262 (dev review item 2) — lives on the destination (R243's focusSegment), so it survives a
    // drill-in/Back round trip; must be consumed (below) the instant the chip takes focus, or a return
    // from a seeded grid re-steals focus from R257's tile restore.
    focusSegmentOnEntry: Boolean,
    onFocusSegmentConsumed: () -> Unit,
    displayName: String,
    onNavSelect: (Int) -> Unit,
    onProfile: () -> Unit,
    onSearch: () -> Unit,
    upcomingStore: UpcomingStore?,
    onUpcomingItemSelect: (UpcomingItem) -> Unit,
    requestStore: DiscoverStore?,
    onEntrySelect: (mediaType: String, tmdbId: Int) -> Unit,
    onSearchSeerr: () -> Unit,
    taxonomyStore: TaxonomyStore,
    onTileSelect: (segment: DiscoverSegment, item: FacetItem, crumb: String) -> Unit,
    /** R267 (FR-R267-9) — the phone's bottom-bar Discover item tapped while on Discover. */
    reselectTick: Int = 0,
) {
    val colors = RaviloTheme.colors
    val navItems = raviloNavItems()
    val scope = rememberCoroutineScope()

    val navBarFR = remember { FocusRequester() }
    val pillFR = remember { FocusRequester() }     // R350 (FR-R350-20..22) — Search to request
    val segmentFR = remember { FocusRequester() }   // R350 (FR-R350-5) — the selected tab
    val upcomingColumnFR = remember { FocusRequester() }
    val requestColumnFR = remember { FocusRequester() }
    val taxonomyColumnFR = remember { FocusRequester() }
    // Request/Taxonomy have no store-held scroll state (unlike UpcomingStore.listState) — lifted here,
    // outside the `when` below, so a segment switch and back doesn't reset them either.
    val requestListState = remember { LazyListState() }
    val taxonomyListState = remember { LazyListState() }

    val activeListState = when (segment) {
        DiscoverSegment.COMING_SOON -> upcomingStore?.listState ?: requestListState
        DiscoverSegment.REQUEST -> requestListState
        else -> taxonomyListState
    }
    // R267 (FR-R267-9) — a re-tap scrolls the segment on screen to its top. RaviloApp moves to the first
    // available segment in the same tap, so this runs against that segment's own state.
    dev.jellystructure.ravilo.ui.components.OnReselect(reselectTick) {
        runCatching { activeListState.animateScrollToItem(0) }
    }
    val activeColumnFR = when (segment) {
        DiscoverSegment.COMING_SOON -> upcomingColumnFR
        DiscoverSegment.REQUEST -> requestColumnFR
        else -> taxonomyColumnFR
    }
    // R257 (FR-R257-2), moved here from TaxonomyScreen's own willRestore check (dev review item 2): a
    // pending restore on the active segment's own store wins over the chip taking focus. Checking "any
    // pending key at all" rather than confirming the exact tile is still present trades a hair of
    // precision (a stale key with a since-vanished tile would leave focus on neither) for not needing
    // this frame to know each content composable's row/tile shape.
    val activeHasPendingRestore = when (segment) {
        DiscoverSegment.COMING_SOON -> upcomingStore?.lastSelectedItemKey != null
        DiscoverSegment.REQUEST -> requestStore?.lastSelectedItemKey != null || requestStore?.returnToSearchPill == true
        else -> taxonomyStore.lastSelectedKey != null
    }

    // R350 (FR-R350-22) — Back from the request search lands on the pill; the flag is spent the instant it does.
    val pillReturn = segment == DiscoverSegment.REQUEST && requestStore?.returnToSearchPill == true
    LaunchedEffect(pillReturn) {
        if (!pillReturn) return@LaunchedEffect
        // the pill is placed (and the tab's own entry focus has run) a frame or two after composition: ask until it takes it
        repeat(10) {
            withFrameNanos { }
            if (runCatching { pillFR.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }   // the flag stays up until focus leaves the pill, so the tab's focus-on-entry cannot take it back
    }

    // DEB-10781 — the strip spends the destination's token the instant it takes focus, but the wall composes a frame
    // later (DEB-4287) or once its store has loaded, and reads the token then: spent, it sent focus back to the app bar,
    // one Down short of the page. This remembers, per segment on screen, that the strip was asked for, so the wall reads it.
    var stripAsked by remember(segment) { mutableStateOf(false) }
    if (focusSegmentOnEntry && !stripAsked) stripAsked = true
    val wallFocusSegmentOnEntry = focusSegmentOnEntry || stripAsked

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Box(
            // FR-R262-5/6 — "at the top" is the content region's own scroll state, never which element
            // has focus (the bug this phase fixes: the nav bar having focus isn't the same as being
            // scrolled to the top, and cost a whole extra Back press). Gated to the TV inside the
            // modifier itself (FR-R262-6).
            modifier = Modifier.fillMaxSize().backToTopOnBack(
                atTop = { activeListState.firstVisibleItemIndex == 0 && activeListState.firstVisibleItemScrollOffset == 0 },
                onBackToTop = {
                    runCatching { navBarFR.requestFocus() }
                    scope.launch { activeListState.scrollToItem(0) }
                },
            ),
        ) {
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(RaviloDimens.appBarHeight + 24.dp))
                Column(Modifier.fillMaxWidth().padding(horizontal = raviloHPad).padding(bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            // R311 (FR-R311-1/3) — the page's name at one size on every tab: the frame above the
                            // chips never changes on a chip press (R262 FR-R262-1). The subtitle says what the
                            // selected tab holds.
                            Text(
                                str("nav.discover"), color = colors.text,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk,
                            )
                            if (segment != null) Text(discoverHeaderSubtitle(segment), color = colors.textSecondary, fontSize = 13.sp)
                        }
                        if (segment == DiscoverSegment.REQUEST) SeerrSearchPill(
                            onSelect = {
                                // FR-R350-22 — the pill (not a tile) opened the search, so a stale tile restore is dropped.
                                requestStore?.let { it.lastSelectedItemKey = null; it.returnToSearchPill = true }
                                onSearchSeerr()
                            },
                            focusRequester = pillFR,
                            // focus leaving the pill by key spends the flag; the pill's removal (the push) must not
                            onLeft = { requestStore?.returnToSearchPill = false; runCatching { segmentFR.requestFocus() } },
                            onDown = { requestStore?.returnToSearchPill = false; runCatching { segmentFR.requestFocus() } },
                            onUp = { requestStore?.returnToSearchPill = false; runCatching { navBarFR.requestFocus() } },
                            onRight = {},
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    if (segments.isNotEmpty()) DiscoverSegmentBar(
                        segments = segments,
                        active = segment,
                        onSelect = onSegment,
                        focusActiveOnEntry = focusSegmentOnEntry && !activeHasPendingRestore,
                        onFocusConsumed = onFocusSegmentConsumed,
                        activeFocusRequester = segmentFR,
                        onUp = { runCatching { navBarFR.requestFocus() } },
                        // FR-R350-20 — the pill when it is on screen; otherwise nothing, so focus never leaves sideways.
                        onRightFromLast = { if (segment == DiscoverSegment.REQUEST) runCatching { pillFR.requestFocus() } },
                    )
                }
                // FR-R262-2 — loading/error are content-region states; the frame above never changes.
                // DEB-4287 — the bar, the title and the tabs draw first; the segment's content composes in the next frame
                // (a Back-return to a tile keeps it at once).
                val pastFirstFrame = dev.jellystructure.ravilo.ui.components.rememberPastFirstFrame(skip = activeHasPendingRestore)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (pastFirstFrame) when (segment) {
                        // R310 (FR-R310-5) — nothing to discover for this household: one sentence, no chips.
                        null -> Text(
                            str("tx.empty"), color = colors.textSecondary, fontSize = 16.sp,
                            modifier = Modifier.padding(horizontal = raviloHPad, vertical = 26.dp),
                        )
                        DiscoverSegment.COMING_SOON -> {
                            val store = upcomingStore
                            if (store == null) DiscoverLoading() else {
                                val upcomingState by store.state.collectAsState()
                                // DEB-2349 (FR-5) — each tab's content (or its error) fades in once over its own loading view; a tab already loaded does not.
                                Box(Modifier.fillMaxSize().fadeInOnLoad(loading = upcomingState is UpcomingState.Loading)) {
                                    when (val s = upcomingState) {
                                        is UpcomingState.Loading -> DiscoverLoading()
                                        is UpcomingState.Error -> DiscoverError(s.kind, onRetry = { store.load() })
                                        is UpcomingState.Loaded -> UpcomingContent(
                                            store = store,
                                            feed = s.feed,
                                            listState = activeListState,
                                            navBarFR = navBarFR,
                                            columnFR = activeColumnFR,
                                            focusSegmentOnEntry = wallFocusSegmentOnEntry,
                                            onItemSelect = onUpcomingItemSelect,
                                        )
                                    }
                                }
                            }
                        }
                        DiscoverSegment.REQUEST -> {
                            val store = requestStore
                            if (store == null) DiscoverLoading() else {
                                val requestState by store.state.collectAsState()
                                Box(Modifier.fillMaxSize().fadeInOnLoad(loading = requestState is DiscoverState.Loading)) {
                                    when (val s = requestState) {
                                        is DiscoverState.Loading -> DiscoverLoading()
                                        is DiscoverState.Error -> DiscoverError(s.kind, onRetry = { store.load() })
                                        is DiscoverState.Loaded -> RequestContent(
                                            store = store,
                                            data = s.data,
                                            listState = activeListState,
                                            navBarFR = navBarFR,
                                            columnFR = activeColumnFR,
                                            focusSegmentOnEntry = wallFocusSegmentOnEntry,
                                            onEntrySelect = onEntrySelect,
                                        )
                                    }
                                }
                            }
                        }
                        DiscoverSegment.STUDIOS, DiscoverSegment.NETWORKS, DiscoverSegment.GENRES -> {
                            val taxState by taxonomyStore.state.collectAsState()
                            Box(Modifier.fillMaxSize().fadeInOnLoad(loading = taxState is TaxonomyState.Loading)) {
                                when (val s = taxState) {
                                    is TaxonomyState.Loading -> DiscoverLoading(segment)
                                    is TaxonomyState.Error -> DiscoverError(s.kind, onRetry = { taxonomyStore.load() })
                                    is TaxonomyState.Loaded -> TaxonomyContent(
                                        store = taxonomyStore,
                                        facets = s.facets,
                                        segment = segment,
                                        listState = activeListState,
                                        navBarFR = navBarFR,
                                        columnFR = activeColumnFR,
                                        focusSegmentOnEntry = wallFocusSegmentOnEntry,
                                        onTileSelect = onTileSelect,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val appBarScrolled by remember(activeListState) { derivedStateOf {
                activeListState.firstVisibleItemIndex > 0 || activeListState.firstVisibleItemScrollOffset > 0
            } }
            val barCollapsed by dev.jellystructure.ravilo.ui.components.rememberBarCollapsed(activeListState)   // DEB-4270 (FR-15, FR-18)
            AppBar(
                navItems = navItems,
                activeNav = DISCOVER_NAV_INDEX,
                onNavSelect = onNavSelect,
                navFR = navBarFR,
                // R350 (FR-R350-5) — top bar → the selected tab → the content, both ways. It went straight to the
                // content, past the tabs (Up from the content did reach them). No tabs (R310): the content.
                onDown = {
                    val toTabs = segments.isNotEmpty() && segment != null && runCatching { segmentFR.requestFocus() }.getOrDefault(false)
                    if (!toTabs) runCatching { activeColumnFR.requestFocus() }
                },
                onProfile = onProfile,
                onSearch = onSearch,
                scrolled = appBarScrolled,
                collapsed = barCollapsed,
            )
        }
    }
}

@Composable
private fun discoverHeaderSubtitle(segment: DiscoverSegment): String = when (segment) {
    DiscoverSegment.COMING_SOON -> str("up.subtitle")
    DiscoverSegment.REQUEST -> str("request.sub")
    DiscoverSegment.STUDIOS, DiscoverSegment.NETWORKS, DiscoverSegment.GENRES -> str("tx.sub_${segment.taxonomyKind()}")
}

// FR-R262-2 — Browse's own one-line treatment (open question 3: acceptable per the FR text; the
// per-segment shimmer it also allows is deliberately left as later polish, zero design work needed).
@Composable
internal fun DiscoverLoading(segment: DiscoverSegment? = null) {
    // DEB-5837 FR-2 — the wall's tile grid in the loaded columns; DEB-6709 — a taxonomy wall in its own (landscape cards under a count line).
    Box(Modifier.fillMaxSize().testTag(DISCOVER_SKELETON)) {
        if (segment == DiscoverSegment.STUDIOS || segment == DiscoverSegment.NETWORKS || segment == DiscoverSegment.GENRES) TaxonomyLoadingGrid(segment)
        else dev.jellystructure.ravilo.ui.components.TileShimmerGrid(
            if (dev.jellystructure.ravilo.ui.LocalPortrait.current) dev.jellystructure.ravilo.ui.LocalPortraitGridColumns.current
            else dev.jellystructure.ravilo.ui.LocalGridColumns.current,
        )
    }
}

internal const val DISCOVER_SKELETON = "discover-skeleton"

@Composable
private fun DiscoverError(kind: LoadErrorKind, onRetry: (() -> Unit)? = null) {
    LoadErrorState(kind, onRetry = onRetry)
}
