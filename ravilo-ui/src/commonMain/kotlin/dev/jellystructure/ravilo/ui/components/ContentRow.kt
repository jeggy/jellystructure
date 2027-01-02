package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.shared.tv.rowHeadingCount
import dev.jellystructure.ravilo.ui.theme.raviloItemSpacing
import dev.jellystructure.ravilo.ui.theme.raviloRowHeadPadB
import dev.jellystructure.ravilo.ui.theme.raviloTrackPadV
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import dev.jellystructure.ravilo.ui.seams.PrefetchLazyRowEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.LocalRowBand
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.focusRestorerFromFirstTile
import dev.jellystructure.ravilo.ui.focus.fallbackIndex
import dev.jellystructure.ravilo.ui.focus.requestFocusAwaiting
import dev.jellystructure.ravilo.ui.focus.rightStaysInside
import dev.jellystructure.ravilo.ui.focus.scrollThenFocus
import dev.jellystructure.ravilo.ui.focus.focusDetailOpenTileGrownWidthPx
import dev.jellystructure.ravilo.ui.focus.focusDetailPanelAvailableWidthPx
import dev.jellystructure.ravilo.ui.focus.focusDetailPanelClampedWidthPx
import dev.jellystructure.ravilo.ui.focus.focusDetailRowOpenDistance
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.focus.rememberGutterBringIntoViewSpec
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import kotlinx.coroutines.launch

/** DEB-3983 (FR-14) — the TV's quieter row heading is 16 sp; the phone and the desktop keep 18. */
fun rowHeadingSize(family: LayoutFamily): TextUnit = if (family == LayoutFamily.TV) 16.sp else 18.sp

/**
 * A titled horizontal rail: the caller supplies the item composables directly.
 *
 * Focus movement is native Compose traversal — items must not consume directional keys.
 * `Modifier.focusRestorer()` returns focus to the row's last-focused child (composing and
 * scrolling it into view) on re-entry. The bring-into-view spec keeps the focused child visible
 * without re-centring tiles that are wholly between the two `raviloHPad` gutters (R42); a tile that
 * reaches into a gutter is revealed at the gutter, so the first and the last item rest at the row's
 * inset (R45, DEB-9886 FR-11).
 */
@Composable
fun <T> StaticContentRow(
    title: String?,
    items: List<T>,
    modifier: Modifier = Modifier,
    seeAllLabel: String? = null,
    onSeeAll: (() -> Unit)? = null,
    itemKey: ((T) -> Any)? = null,
    /** R88: supply a URL per item to warm Coil's cache ahead of the scroll position. */
    urlResolver: ((T) -> String?)? = null,
    /**
     * R108: bring the whole row (title + tiles) into view on focus. Pass `false` on screens whose
     * vertical bring-into-view spec already reserves a top inset for the title (Home, R65): there this
     * is a redundant *second* scroll that competes with the focused tile's native bring-into-view and
     * janks fast up/down navigation. Screens without a top-inset spec (Discover/Channel) keep it true.
     * DEB-6651 — keeping it true needs an [EdgeBand] spec on the list around the row (Request, Channel, Coming Soon have
     * one). Under the platform default (Android TV's pivot spec pins every target's top to one line) the row's request and
     * its tile's can never both be met and the list re-scrolls for as long as a tile stays focused.
     */
    bringRowHeaderIntoView: Boolean = true,
    /** R139: on a Back-return, scroll this row to the item with this key and focus it (the originating tile).
     *  R361: the caller passes the key already resolved (`resolveReturn`); the restore fires whenever it changes
     *  to a non-null key, so a caller can also aim it at a row that is already composed. */
    restoreItemKey: Any? = null,
    /** R361 (FR-R361-1) — where [restoreItemKey] sat when it was selected; used only if the key is no longer in
     *  [items] by the time the restore runs ([fallbackIndex]'s tile instead). */
    restoreItemIndex: Int? = null,
    /** Bug fix: called once the [restoreItemKey] restore actually fires, so the caller can consume it
     *  (null out whatever store field produced it) — without this, a row that's scrolled out of the
     *  LazyColumn's composition window and back in gets a BRAND NEW `restoredOnce` (it's plain local
     *  `remember` state on a disposed-and-recreated composable), so as long as the store still points
     *  at this row/item — which stays true well after the original Back-return, since nothing else ever
     *  clears it — every subsequent scroll-past-and-back-into-view fires the restore again, yanking
     *  focus back into this row out of nowhere. Reported live as focus "getting stuck"/jumping while
     *  navigating. Callers should clear their `focusRowKey`/`focusItemKey` here. */
    onRestored: () -> Unit = {},
    /** An extra, non-[T] tile rendered before [items] (e.g. Home's "Open TV Guide" entry point ahead of
     *  the On Now channel tiles) — its own focus target, unrelated to [itemKey]/[restoreItemKey]. */
    leadingItem: (@Composable () -> Unit)? = null,
    /** DEB-9887 (FR-2) — a Back-return aimed at the [leadingItem] itself (it is no item of [items], so
     *  [restoreItemKey] cannot name it): the leading tile's own requester, non-null only while that return is
     *  pending. The row scrolls to its start if the tile is off screen, focuses it and calls [onRestored]. */
    restoreLeadingFR: FocusRequester? = null,
    /** R187 — the mirror of [leadingItem], rendered AFTER [items]: a real tile in the row's own focus
     *  track (e.g. a "→ See all" card), not a header-level action link. Use this instead of
     *  [seeAllLabel]/[onSeeAll] when the destination should read as one more thing in the row, not a
     *  page-level action — [seeAllLabel] stays for genuinely link-shaped affordances elsewhere. */
    trailingItem: (@Composable () -> Unit)? = null,
    /** A small non-focusable accessory before [title] (e.g. Home On Now's live-dot). */
    titleAccessory: (@Composable () -> Unit)? = null,
    /** A plain, non-interactive label at the header's end — shown only when [seeAllLabel]/[onSeeAll]
     *  aren't (they're mutually exclusive with this: a row has an action link OR an info caption,
     *  never a visual double-up). e.g. Home On Now's "5 channels". */
    trailingInfo: String? = null,
    /** DEB-3983 (FR-14) — the row's count, from [rowHeadingCount]; drawn beside the heading as ` · N` on the TV
     *  only (null ⇒ none). It is independent of [seeAllLabel]/[trailingInfo] at the header's end. */
    headingCount: Int? = null,
    /** R361 (FR-R361-3) — the focused tile left this row in a refresh and nothing is left to focus here (the row
     *  is now empty): the caller resolves "the row now in its place". */
    onEmptiedWhileFocused: () -> Unit = {},
    /** R361 — told the index of the tile that takes focus (the caller keeps it, for "the row now in its place"). */
    onItemFocused: (index: Int) -> Unit = {},
    /**
     * R236 — an optional cross-screen bridge target (e.g. Home's hero-down / app-bar-down jump into
     * "whichever row is first"), attached to the LazyRow ITSELF via [focusRequester] + [focusRestorer],
     * never to a specific item inside it. The previous shape — a plain [FocusRequester] attached to
     * item index 0 — died the moment that item scrolled out of the LazyRow's composed window (R139's
     * own Back-return restore does exactly this by scrolling to whichever tile the viewer opened), so
     * Down from the hero went permanently dead as soon as a viewer had gone right into any row and
     * come back. A row-level requester's target is the row container, which stays composed for as
     * long as the row itself is on screen — [focusRestorer] then lands on whichever child was last
     * focused (or the first, on a fresh entry with no history), including a currently-disposed one.
     */
    rowFocusRequester: FocusRequester? = null,
    /** Phase R240 (FR-R240-3) — J's inert panel is inserted as one more row item, immediately after
     *  the tile whose [itemKey] equals [openAfterKey]. Null ⇒ no panel anywhere in this row (the
     *  household direction isn't "rowOpen", or nothing here is focused/settled yet). */
    openAfterKey: Any? = null,
    /** R250 (FR-R250-4) — receives the widest the panel may be given where the opening tile actually
     *  landed (≤ [openPanelWidth]); the caller clamps its panel to it. */
    openPanel: (@Composable (maxWidth: Dp) -> Unit)? = null,
    /** The width [openPanel] will lay out at. Supplied rather than measured: the panel is spliced in
     *  to the RIGHT of a tile that is often already at the viewport's edge, so its slot lands
     *  off-screen — and a `LazyRow` never *places* an off-screen item, so `onGloballyPositioned` never
     *  fires for it. Measuring it in order to know how far to scroll it into view is therefore
     *  circular. The caller derives this from the row's own tile variant (`focusDetailPanelWidthFor`),
     *  so this row and the panel it scrolls always agree on one number. */
    openPanelWidth: Dp = 0.dp,
    /** DEB-9980 — the width the tile at [openAfterKey] has once it has grown. Supplied for the same reason as
     *  [openPanelWidth]: the tile's measured width is its base width only at rest, and it is often not at rest when its
     *  panel opens (see `focusDetailOpenTileGrownWidthPx`). 0 ⇒ derived from the measured width, as before. */
    openTileWidth: Dp = 0.dp,
    /** DEB-9980 — changes when the panel at [openAfterKey] opens again while the key stays (the same tile, before its
     *  panel had finished closing): the row works out its place again, as it does when the key changes. */
    openAgain: Int = 0,
    /** FR-R240-10 — a SECOND, independent panel slot for the tile that just stopped being open, so a
     *  lateral hop from one open tile straight to another in the same row gets a real two-panel
     *  crossfade (the old one shrinking out on its own exit tween, the new one expanding in) instead of
     *  the old panel node just being reassigned mid-tween with no exit animation. Null ⇒ nothing is
     *  currently closing. Ignored if it equals [openAfterKey] (never render the same tile's panel twice). */
    closingAfterKey: Any? = null,
    closingPanel: (@Composable () -> Unit)? = null,
    /** DEB-5839 (FR-2) — where this row was scrolled to the last time it was on screen; it opens there. */
    keptScroll: KeptRowScroll? = null,
    /** DEB-5839 (FR-2) — told the row's scroll as it settles, for the caller to keep while its store lives. */
    onScrollKept: ((KeptRowScroll) -> Unit)? = null,
    itemContent: @Composable (index: Int, item: T, focusRequester: FocusRequester?) -> Unit,
) {
    val colors = RaviloTheme.colors
    val spaceGrotesk = SpaceGrotesk
    val layoutFamily = LocalLayoutFamily.current

    // R42/R45, DEB-9886 (FR-11): the focused tile is revealed whole between the two `raviloHPad` gutters —
    // minimally, and never moved when it is already there — so a row's first and last tile rest at the inset.
    @OptIn(ExperimentalFoundationApi::class)
    val bringIntoViewSpec = rememberGutterBringIntoViewSpec(raviloHPad)

    val keptLead = if (leadingItem != null) 1 else 0
    val keptStart = remember { resolveKeptRowScroll(keptScroll, items.size, keptLead) { i -> itemKey?.invoke(items[i]) } }
    val listState = rememberLazyListState(keptStart.index, keptStart.offset)
    if (onScrollKept != null) {
        val report by rememberUpdatedState(onScrollKept)
        LaunchedEffect(listState) {
            fun current(): KeptRowScroll {
                val index = listState.firstVisibleItemIndex
                val itemIdx = index - keptLead
                return KeptRowScroll(
                    index,
                    listState.firstVisibleItemScrollOffset,
                    if (itemIdx in items.indices) itemKey?.invoke(items[itemIdx]) else null,
                )
            }
            // Reported once the row settles, not every frame of a scroll; a row that leaves composition
            // mid-scroll still reports where it stopped, so the row-return restore lands on the same tile.
            try {
                snapshotFlow { current().takeUnless { listState.isScrollInProgress } }
                    .collect { settled -> if (settled != null) report(settled) }
            } finally {
                report(current())
            }
        }
    }

    // R248 (FR-R248-3) — focus follows the item, not the index. A silent refresh may reorder this row
    // (Continue Watching after a stop) or drop the focused title from it. Keyed items already keep the
    // focused tile focused when it merely moves; this scrolls it back into view if the move took it out.
    // `rowFocused` is read *during* the composition that applied the new items — before the removed
    // tile's detach clears focus — so the effect knows whether this row owned focus at the swap.
    // DEB-9822 — sampled, not observed: focus entering or leaving the row does not run the row again.
    //
    // R361 (FR-R361-3, amends FR-R248-3) — when the title is gone, focus goes to the tile now at its
    // position (`fallbackIndex`), not to index 0, through a requester on THAT item (never a fixed lazy-item-0
    // requester, which is not composed when the row is scrolled right — the R200/R236 pattern), scrolled into
    // view first, then requested with the bounded retry. An emptied row hands off to the caller.
    var rowFocused by remember { mutableStateOf(false) }
    var focusedKey by remember { mutableStateOf<Any?>(null) }
    val targetFR = remember { FocusRequester() }
    var targetKey by remember { mutableStateOf<Any?>(null) }
    val prevItems = remember { mutableStateOf(items) }
    val hadFocusAtSwap = Snapshot.withoutReadObservation { rowFocused }
    val lead = if (leadingItem != null) 1 else 0
    LaunchedEffect(items) {
        val prev = prevItems.value
        prevItems.value = items
        val key = focusedKey ?: return@LaunchedEffect
        if (itemKey == null || !hadFocusAtSwap || prev === items) return@LaunchedEffect
        val idx = items.indexOfFirst { itemKey(it) == key }
        if (idx < 0) {
            focusedKey = null
            val prevIdx = prev.indexOfFirst { itemKey(it) == key }
            val to = fallbackIndex(prevIdx.coerceAtLeast(0), items.size)
            if (to == null) { onEmptiedWhileFocused(); return@LaunchedEffect }
            val toKey = itemKey(items[to])
            targetKey = toKey
            withFrameNanos { }
            // FR-R361-1 — the one helper: scrolls until the neighbour is FULLY on screen (a partly clipped
            // tile at the edge is not "visible"), then awaits the focus request.
            scrollThenFocus(listState, to + lead, targetFR) {}
            targetKey = null
            return@LaunchedEffect
        }
        withFrameNanos { }
        if (listState.layoutInfo.visibleItemsInfo.none { it.key == key }) {
            runCatching { listState.scrollToItem(idx + lead) }
        }
    }

    // R139: a Back-return into a screen that retained its scroll re-composes this row; if it's the row the
    // user navigated from, scroll it to the originating tile and request focus there. The matching item's
    // content receives `restoreFR` below.
    // R361 (dev review item 6) — keyed on the key (the caller clears it through [onRestored] once it fired, so a
    // row scrolled out of the column and back in does not fire it again); the row scrolls only if the tile is
    // not already on screen (FR-R361-2: the row moves only as far as needed), and the request awaits the layout
    // with the bounded retry rather than racing the scroll.
    val restoreFR = remember { FocusRequester() }
    var restoreKeyNow by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(restoreItemKey) {
        if (restoreItemKey == null || itemKey == null) return@LaunchedEffect
        var idx = items.indexOfFirst { itemKey(it) == restoreItemKey }
        if (idx < 0 && restoreItemIndex != null) idx = fallbackIndex(restoreItemIndex, items.size) ?: -1
        if (idx >= 0) {
            val key = itemKey(items[idx])
            restoreKeyNow = key
            withFrameNanos { }
            if (listState.layoutInfo.visibleItemsInfo.none { it.key == key }) {
                runCatching { listState.scrollToItem(idx + lead) }
            }
            restoreFR.requestFocusAwaiting()
        }
        // R200 — onRestored() must fire whether or not the target was found: it's what clears the caller's
        // pending restore, and a not-found item used to leave that pointer dangling forever.
        onRestored()
    }
    // DEB-9887 (FR-2) — the same return, aimed at the leading tile.
    LaunchedEffect(restoreLeadingFR) {
        val fr = restoreLeadingFR ?: return@LaunchedEffect
        withFrameNanos { }
        if (listState.layoutInfo.visibleItemsInfo.none { it.key == LEADING_ITEM_KEY }) {
            runCatching { listState.scrollToItem(0) }
        }
        fr.requestFocusAwaiting()
        onRestored()
    }

    if (urlResolver != null) {
        // R99: key on urlResolver too — a row-kind/tile-shape change swaps the resolver (poster↔backdrop)
        // while `items` stays the same object, so remember(items) alone would prefetch stale URLs and
        // guarantee a cache miss when the tiles render the new ones.
        // A leadingItem occupies real LazyRow position 0, shifting every items[] tile's actual position
        // by one — prepend a blank placeholder (PrefetchEffect already skips blank URLs) so the index
        // lastVisibleIndex reports lines back up with this list instead of prefetching one item early.
        val prefetchUrls = remember(items, urlResolver, leadingItem != null) {
            val base = items.map { urlResolver(it).orEmpty() }
            if (leadingItem != null) listOf("") + base else base
        }
        PrefetchLazyRowEffect(listState = listState, urls = prefetchUrls)
    }

    // When any descendant gains focus, bring the *whole row* (title + tiles) into view so the
    // vertical LazyColumn scrolls to show the row header, not just the focused tile. R108: skipped
    // when [bringRowHeaderIntoView] is false (the spec's top inset already shows the title there).
    @OptIn(ExperimentalFoundationApi::class)
    val rowBIVR = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val headerInViewModifier = if (bringRowHeaderIntoView) {
        Modifier.bringIntoViewRequester(rowBIVR)
            .onFocusChanged { if (it.hasFocus) scope.launch { rowBIVR.bringIntoView() } }
    } else Modifier

    Column(modifier = modifier.fillMaxWidth().onFocusChanged { rowFocused = it.hasFocus }.then(headerInViewModifier)) {
        if (title != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = raviloHPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (titleAccessory != null) {
                        titleAccessory()
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = title,
                        color = colors.text,
                        fontSize = rowHeadingSize(layoutFamily),
                        fontWeight = FontWeight.SemiBold,
                        // R250 (FR-R250-2) — the heading's own local backing: a halo in the page's own
                        // background colour. Invisible on plain `--bg` (same colour), a dark ground
                        // behind the letters while J's backdrop is lit under this row.
                        style = TextStyle(shadow = Shadow(color = colors.background.copy(alpha = 0.9f), offset = Offset.Zero, blurRadius = 12f)),
                        fontFamily = spaceGrotesk,
                        letterSpacing = (-0.3).sp,
                    )
                    if (headingCount != null && layoutFamily == LayoutFamily.TV) {
                        // DEB-3983 (FR-14) — `Heading · N`: the same 13 sp dim style as [trailingInfo].
                        Text(text = " · $headingCount", color = colors.textDim, fontSize = 13.sp, fontFamily = spaceGrotesk)
                    }
                }
                if (seeAllLabel != null && onSeeAll != null) {
                    // Bug fix: this Text had no clickable/dpadFocusable modifier at all — onSeeAll was
                    // captured but never invoked, so "See All" / "TV Guide" links were dead on every
                    // platform (confirmed live: tapping "TV Guide" on the Home screen did nothing).
                    // dpadFocusable's onSelect covers both D-pad Enter and a pointer tap (see its doc).
                    var seeAllFocused by rememberFocusVisual()
                    val deskMore = dev.jellystructure.ravilo.ui.theme.isDesktopLayout   // R337 — `.rh .more`
                    Text(
                        text = seeAllLabel,
                        color = if (deskMore) colors.textDim else colors.accent,
                        fontSize = if (deskMore) 12.5.sp else 15.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = if (seeAllFocused) TextDecoration.Underline else TextDecoration.None,
                        modifier = Modifier.dpadFocusable(
                            onFocused = { seeAllFocused = true },
                            onBlurred = { seeAllFocused = false },
                            onSelect = onSeeAll,
                        ),
                    )
                } else if (trailingInfo != null) {
                    Text(text = trailingInfo, color = colors.textDim, fontSize = 13.sp, fontFamily = spaceGrotesk)
                }
            }
            Spacer(Modifier.height(raviloRowHeadPadB))
        }
        // Phase R240 (FR-R240-8) — while J holds an open panel in this row, the row's measured height
        // may only ever grow, never shrink back, until focus leaves the row entirely (openAfterKey
        // returns to null clears it below). Without this, closing the old tile's panel a frame before
        // the newly-focused tile's panel opens would let the row's natural (intrinsic) height sag back
        // to its resting size and immediately grow again — exactly the "pump" the spec calls out.
        var heldHeightPx by remember { mutableStateOf(0) }
        if (openAfterKey == null && heldHeightPx != 0) heldHeightPx = 0
        val heldHeightDp = with(LocalDensity.current) { heldHeightPx.toDp() }

        // J's panel needs room to its right, and the native per-tile bring-into-view above can't
        // provide it: that spec only ever knows about the FOCUSED TILE's own bounds, while the panel
        // is a separate `LazyRow` item spliced in after it (FR-R240-3). Without this, a tile focused
        // near the right edge opened a panel that rendered past the viewport entirely — invisible.
        //
        // Two earlier attempts, both wrong, both kept here because the reasons matter:
        //   1. Wait out the panel's own tween, THEN jump the scroll in one animated correction. Reads
        //      as two separate motions (grow, pause, slide) and, running on a clock independent of the
        //      tile's width tween, could momentarily clip the tile's poster while the two raced.
        //   2. Track the panel's measured right edge every frame and scroll incrementally. Smooth in
        //      principle, but it can only react to a panel that has actually been laid out — and the
        //      panel very often isn't. Device logging proved the real failure: after a fast sweep the
        //      dwell fires, `HomeScreen.kt`'s state machine transitions, and this composable genuinely
        //      composes the `FocusDetailPanel` node (all confirmed in logcat) — yet
        //      `onGloballyPositioned` fires exactly once with a pre-layout `0f` and never again, and
        //      the panel is never presented, while the app's own clock keeps ticking (so: not a freeze,
        //      not a data bug, not a dwell race — every one of those was tested and ruled out). A
        //      `LazyRow` never PLACES an item that falls outside its viewport, and this panel lands
        //      outside precisely when it most needs scrolling in. Measure-then-scroll is circular.
        //
        // So: compute the target from KNOWN geometry instead — the tile's current offset/width from
        // `layoutInfo`, its growth factor (FR-R240-7's own constant), and the panel's declared width
        // (the caller-supplied [openPanelWidth], from `focusDetailPanelWidthFor`) — and scroll on the
        // SAME tween the tile and panel animate on, so all three read as one motion. Nothing here
        // depends on the panel having been laid out first.
        val density = LocalDensity.current
        val panelWidthPx = with(density) { openPanelWidth.toPx() }
        val openTileWidthPx = with(density) { openTileWidth.toPx() }
        val itemSpacingPx = with(density) { raviloItemSpacing.toPx() }
        // R250 (FR-R250-4) — 0 = no clamp (the declared width stands); set from the tile's measured
        // landing once the scroll has settled, and reset the moment another tile opens.
        var panelMaxWidthPx by remember { mutableStateOf(0f) }
        val panelMaxWidthDp = if (panelMaxWidthPx > 0f) with(density) { panelMaxWidthPx.toDp() } else openPanelWidth
        val closingNow by rememberUpdatedState(closingAfterKey)
        LaunchedEffect(openAfterKey, openAgain) {
            panelMaxWidthPx = 0f
            val key = openAfterKey ?: return@LaunchedEffect
            val info = listState.layoutInfo
            val tile = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@LaunchedEffect
            // R250 (FR-R250-5) — `viewportEndOffset` is the row's far edge net of its START padding only,
            // i.e. the screen edge in content space, not the end gutter. Targeting it let the panel end at
            // x = 1920 and left the opening tile short of the content start by exactly the end gutter
            // (the 66 px the stue TV measured, less the tile's own inset). The end gutter is the target.
            val endGutterPx = (info.viewportEndOffset - info.afterContentPadding).toFloat()
            // DEB-9980 — the grown width is the caller's number, not this tile's width times the scale: the tile may be
            // part-way through closing, or composed already open, and is then wider than its base.
            val grownPx = focusDetailOpenTileGrownWidthPx(openTileWidthPx, tile.size.toFloat(), RaviloMotion.ROW_OPEN_WIDTH_SCALE)
            // DEB-9979 (FR-11) — what is left to scroll, from where the tile is in the row's last layout.
            fun left(): Float? = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let {
                focusDetailRowOpenDistance(it.offset.toFloat(), grownPx, itemSpacingPx, panelWidthPx, endGutterPx)
            }
            // FR-R250-4 — size the panel from where the tile ACTUALLY landed. Measuring here is not the
            // circularity R240 warns about (that was scrolling on a panel that is never placed until it
            // is scrolled to): the tile is always placed, and a clamp only ever narrows.
            fun clampPanel() {
                val after = listState.layoutInfo
                val landed = after.visibleItemsInfo.firstOrNull { it.key == key } ?: return
                val available = focusDetailPanelAvailableWidthPx(
                    landedTileOffsetPx = landed.offset.toFloat(),
                    grownTileWidthPx = grownPx,
                    itemSpacingPx = itemSpacingPx,
                    endGutterPx = (after.viewportEndOffset - after.afterContentPadding).toFloat(),
                )
                val clamped = focusDetailPanelClampedWidthPx(panelWidthPx, available, with(density) { 280.dp.toPx() })
                panelMaxWidthPx = if (clamped < panelWidthPx) clamped else 0f
            }
            if (left() == 0f && closingNow == null) { clampPanel(); return@LaunchedEffect }
            // DEB-9979 (FR-11) — steered, not fired once. The row is still moving when the dwell fires: the tile that
            // was open is still narrowing and its panel's item is still in the row, so a delta measured now is wrong
            // by whatever the row gives up next (the open tile rested left of the start gutter by that much). On the
            // same tween as before, every frame scrolls its share of what is left **then**; with a row that holds
            // still that is the old motion exactly. One scroll, so the next focus move takes the row over as it did.
            listState.scroll {
                var played = 0f
                animate(0f, 1f, animationSpec = tween(RaviloMotion.ROW_OPEN_TWEEN_MS)) { fraction, _ ->
                    val rest = left()
                    if (rest != null && rest != 0f) {
                        scrollBy(if (fraction >= 1f) rest else rest * ((fraction - played) / (1f - played)).coerceIn(0f, 1f))
                    }
                    played = fraction
                }
                // Then the row keeps the tile's place until it has stopped moving under it. The tile that closed gives
                // up its last pixel in the tween's own last frame; the closing panel's item leaves a little later and
                // takes one item gap with it; and the scroll stops where the row's content ends, while a panel that
                // opens again from part-way closed can still widen behind it (DEB-9980) — the rest is taken as the
                // panel gives it. The panel is sized the first time the tile is in its place. Two frames in place with
                // the closing item gone end it; so does the time, for a row that can never get there (FR-R250-4 has
                // then clamped the panel to where the tile stopped).
                var inPlace = 0
                var sized = false
                val from = withFrameNanos { it }
                while (inPlace < 2) {
                    val rest = left() ?: break
                    if (rest != 0f) scrollBy(rest)
                    if (!sized && left() == 0f) { clampPanel(); sized = true }
                    val closing = listState.layoutInfo.visibleItemsInfo.any { it.contentType == "panel" && it.key != "__openpanel__$key" }
                    inPlace = if (rest == 0f && !closing && closingNow == null) inPlace + 1 else 0
                    if (withFrameNanos { it } - from > OPEN_HOLD_NANOS) break
                }
                if (!sized) clampPanel()
            }
        }

        // DEB-9895 (FR-3) — in a band (Coming Soon's days, the Request tab's rows) Up or Down into this row from
        // anything that is not one of the band's rows lands on its first tile the first time; between two of the
        // band's rows the column is kept. A row in no band (Home, a channel's page) keeps the plain restorer.
        val band = LocalRowBand.current
        val bandRowFR = remember { FocusRequester() }
        if (band != null) DisposableEffect(band) { onDispose { band.rowFocus(bandRowFR, false) } }

        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
            ArrowRow(
                state = listState,
                modifier = Modifier
                    .rightStaysInside()   // DEB-9885 (FR-3) — its own group, outside the row's requester and restorer
                    .then(if (band != null) Modifier.onFocusChanged { band.rowFocus(bandRowFR, it.hasFocus) } else Modifier)
                    .then(if (rowFocusRequester != null) Modifier.focusRequester(rowFocusRequester) else Modifier)
                    .then(if (band != null) Modifier.focusRestorerFromFirstTile(bandRowFR) { !band.holdsFocus } else Modifier.focusRestorer())
                    .heightIn(min = heldHeightDp)
                    .then(if (openAfterKey != null) Modifier.onSizeChanged { if (it.height > heldHeightPx) heldHeightPx = it.height } else Modifier),
                horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                contentPadding = PaddingValues(
                    horizontal = raviloHPad,
                    vertical = raviloTrackPadV,
                ),
            ) {
                if (leadingItem != null) {
                    item(key = LEADING_ITEM_KEY, contentType = "row") { leadingItem() }
                }
                // Manual per-index items (rather than the items() builder) so the panel can be spliced
                // in right after whichever item's key matches openAfterKey — items() has no hook for
                // "one more item conditionally after index i" without this same unrolling underneath.
                for (i in items.indices) {
                    val key = itemKey?.invoke(items[i])
                    item(key = key, contentType = "tile") {
                        val fr = if (itemKey != null && key != null && key == (restoreKeyNow ?: restoreItemKey)) restoreFR else null
                        // R248 (FR-R248-3) — see `focusedKey` above; the wrapper adds no size of its own.
                        // R361 (FR-R361-3) — the refresh's target carries its own requester, keyed to its item.
                        // DEB-12105 (FR-7) — the tile in focus is drawn above its neighbours: the first one grows away from the gutter, so its whole 1.10
                        // (42 px) lands to its right against a 30 px gap, and a later sibling painted over its right-hand line.
                        var tileFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .zIndex(if (tileFocused) 1f else 0f)
                                .onFocusChanged { tileFocused = it.hasFocus; if (it.hasFocus) { focusedKey = key; onItemFocused(i) } }
                                .then(if (key != null && key == targetKey) Modifier.focusRequester(targetFR) else Modifier),
                        ) { itemContent(i, items[i], fr) }
                    }
                    if (openPanel != null && key != null && key == openAfterKey) {
                        item(key = "__openpanel__$key", contentType = "panel") { openPanel(panelMaxWidthDp) }
                    }
                    // FR-R240-10: the closing slot renders at its own tile's position, distinct from
                    // the open slot above — the guard against `closingAfterKey == openAfterKey` stops a
                    // tile from ever getting two panel items on itself (e.g. the instant a hop lands on
                    // what was already the closing key from an even earlier hop).
                    if (closingPanel != null && key != null && key == closingAfterKey && closingAfterKey != openAfterKey) {
                        item(key = "__closingpanel__$key", contentType = "panel") { closingPanel() }
                    }
                }
                if (trailingItem != null) {
                    item(key = "__trailing", contentType = "row") { trailingItem() }
                }
            }
        }
    }
}

/** DEB-9979, DEB-9980 — how long past its tween a row goes on keeping the open tile's place: the tween's length again, which
 *  outlasts the closing panel's item (taken out 60 ms after the tween) and a panel that is still widening. */
private const val OPEN_HOLD_NANOS = RaviloMotion.ROW_OPEN_TWEEN_MS * 1_000_000L

/**
 * DEB-5839 (FR-2) — a Home row's horizontal scroll: the first visible list index (counting a leading tile), its offset, and
 * the key of the item there so a row whose items changed can find its place again.
 */
data class KeptRowScroll(val index: Int, val offset: Int, val key: Any? = null)

/**
 * DEB-5839 (FR-2) — the first index and offset a row opens at. The kept index if the same item is still there; else the
 * kept item's new place if the row still holds it; else the start. Never an index past the row's end.
 */
fun resolveKeptRowScroll(kept: KeptRowScroll?, itemCount: Int, lead: Int, keyAt: (Int) -> Any?): KeptRowScroll {
    val start = KeptRowScroll(0, 0)
    if (kept == null || itemCount <= 0) return start
    if (kept.index < lead) return KeptRowScroll(kept.index.coerceAtLeast(0), kept.offset.coerceAtLeast(0))   // the leading tile is still first
    val key = kept.key ?: return if (kept.index - lead < itemCount) KeptRowScroll(kept.index, kept.offset) else start
    if (kept.index - lead < itemCount && keyAt(kept.index - lead) == key) return KeptRowScroll(kept.index, kept.offset)
    val moved = (0 until itemCount).firstOrNull { keyAt(it) == key } ?: return start
    return KeptRowScroll(moved + lead, 0)
}

/** The LazyRow key of a row's leading tile ([StaticContentRow]'s `leadingItem`). */
private const val LEADING_ITEM_KEY = "__leading"
