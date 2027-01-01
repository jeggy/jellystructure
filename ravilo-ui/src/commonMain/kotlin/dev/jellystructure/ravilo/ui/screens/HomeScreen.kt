package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.LocalReauthRequired
import dev.jellystructure.ravilo.ui.components.fadeInOnLoad
import dev.jellystructure.ravilo.ui.focus.gutterOriginX
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.EdgeBand
import dev.jellystructure.ravilo.ui.theme.raviloRowGap
import dev.jellystructure.ravilo.ui.components.GridGlyph
import dev.jellystructure.shared.tv.offersSeeAll
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.LoadErrorState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import dev.jellystructure.ravilo.ui.focus.scrollThenFocus
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.components.AppBar
import dev.jellystructure.ravilo.ui.components.ChannelCard
import dev.jellystructure.ravilo.ui.components.FOCUS_DETAIL_LINE_HEIGHT
import dev.jellystructure.ravilo.ui.components.FocusDetailBackdrop
import dev.jellystructure.ravilo.ui.components.FocusDetailLine
import dev.jellystructure.ravilo.ui.components.FocusDetailPanel
import dev.jellystructure.ravilo.ui.components.focusDetailOpenTileWidthFor
import dev.jellystructure.ravilo.ui.components.focusDetailPanelWidthFor
import dev.jellystructure.ravilo.ui.components.HeroCarousel
import dev.jellystructure.ravilo.ui.components.ButtonStyle
import dev.jellystructure.ravilo.ui.components.HomeLoadingShell
import dev.jellystructure.ravilo.ui.components.LocalSurpriseMe
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.components.SparkleGlyph
import dev.jellystructure.ravilo.ui.components.SeeAllTile
import dev.jellystructure.ravilo.ui.components.StaticContentRow
import dev.jellystructure.shared.tv.rowHeadingCount
import dev.jellystructure.ravilo.ui.components.Tile
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.effectiveFocusDetailMode
import dev.jellystructure.ravilo.ui.focus.focusDetailRowOpenScrollDelta
import dev.jellystructure.ravilo.ui.focus.rememberEdgeBringIntoViewSpec
import dev.jellystructure.ravilo.ui.focus.backToTopOnBack
import dev.jellystructure.ravilo.ui.focus.requestFocusRetryingOrMoveNative
import dev.jellystructure.ravilo.ui.components.TileVariant
import dev.jellystructure.ravilo.ui.seams.PrefetchLazyColumnRowsEffect
import dev.jellystructure.ravilo.ui.seams.ROW_PREFETCH_TILES_PER_ROW
import dev.jellystructure.ravilo.ui.seams.systemPrefersReducedMotion
import dev.jellystructure.ravilo.ui.components.tileRequestedWidth
import dev.jellystructure.ravilo.ui.components.toTileVariant
import dev.jellystructure.ravilo.ui.seams.sizedProxyUrl
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.accentGradient
import dev.jellystructure.shared.tv.Channel
import dev.jellystructure.shared.tv.LiveTvChannel
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.Row
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.ravilo.ui.focus.ReturnTarget
import dev.jellystructure.ravilo.ui.focus.resolveReturn
import dev.jellystructure.ravilo.ui.focus.tryRequestFocus
import dev.jellystructure.ravilo.ui.focus.requestFocusAwaiting
import androidx.compose.runtime.withFrameNanos

/** R213 (FR-RV-R213-1) — Home's own tag: drawn only once the feed has loaded, so the baseline-profile journey can
 *  assert it reached Home before it records anything (the TV activity exposes tags as resource ids). */
object HomeTags {
    const val LOADED = "home-loaded"
}

/** DEB-6663 — how long after the Sign out dialog closes Home keeps putting focus back on Sign out (a viewer's own Up ends it). */
private const val RESTORE_FOCUS_WINDOW_NANOS = 400_000_000L

/** DEB-4273 — the closing Surprise me button's place in Home's row order (its row key and its one tile's key), for the return rule. */
internal const val SURPRISE_ROW_KEY = "surprise_me"

@Composable
fun HomeScreen(
    store: HomeStore,
    apiClient: TvApiClient,
    activeNav: Int = 0,
    displayName: String = "",
    onNavSelect: (Int) -> Unit = {},
    onItemSelect: (MediaCard) -> Unit = {},
    onItemPlay: (MediaCard) -> Unit = {},
    onChannelSelect: (Channel) -> Unit = {},
    onSeeAll: (dev.jellystructure.shared.tv.Row) -> Unit = {},
    onProfile: () -> Unit = {},
    onSearch: () -> Unit = {},
    // Fires when the user signs out from the error state (see HomeErrorState) — a device whose
    // locally-cached token no longer matches any server-side record can never recover via Retry.
    onSignOut: () -> Unit = {},
    // DEB-5835 (FR-2) — after ONE profile is signed out: the caller routes by what is left (Login vs ProfilePicker).
    onSignedOutOne: () -> Unit = onSignOut,
    // DEB-6460 — after Everyone on this TV: the server is forgotten too, as the dialog's sentence says (R340).
    onSignedOutEveryone: () -> Unit = onSignOut,
    // Phase R177 — selecting an "On now" tile tunes straight into the live player (never a top-nav tab).
    onLiveTvChannelSelect: (LiveTvChannel) -> Unit = {},
    onOpenLiveTvGuide: () -> Unit = {},
    // DEB-4072 (DEB-3995 FR-11) — non-null only when this viewer has downloads on this phone: Home's unreachable state offers them.
    onWatchDownloads: (() -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    val state by store.state.collectAsState()
    // R33: silently re-pull the home feed when this user's layout changes elsewhere.
    val live = dev.jellystructure.ravilo.ui.LocalLiveConfig.current
    LaunchedEffect(live) { live?.collect { store.refresh(silent = true) } }

    // DEB-5851 (FR-2) — the quiet update check's first ask waits for this.
    LaunchedEffect(state is HomeState.Loaded) { if (state is HomeState.Loaded) dev.jellystructure.ravilo.ui.components.ClientUpdate.homeDrawn() }

    // DEB-2349 (FR-5) — the loaded feed (or the error) fades in once over the loading shell; a feed from R212's snapshot does not.
    Box(modifier = Modifier.fillMaxSize().background(colors.background).fadeInOnLoad(loading = state is HomeState.Loading)) {
        when (val s = state) {
            is HomeState.Loading -> {
                HomeLoadingShell()
                // DEB-5837 (FR-3) — the real app bar, drawn as when loaded.
                AppBar(navItems = raviloNavItems(), activeNav = activeNav, onNavSelect = onNavSelect, onProfile = onProfile, onSearch = onSearch, takesReturn = false)
            }
            is HomeState.Error   -> HomeErrorState(
                kind = s.kind,
                apiClient = apiClient,
                onRetry = { store.refresh() },
                onSignOut = onSignOut,
                onSignedOutOne = onSignedOutOne,
                onSignedOutEveryone = onSignedOutEveryone,
                onWatchDownloads = onWatchDownloads,
            )
            is HomeState.Loaded  -> HomeLoaded(
                feed = s.feed,
                store = store,   // R137 retained scroll + R139 focus-key
                activeNav = activeNav,
                displayName = displayName,
                // DEB-9822 — each callback keeps one identity and calls the caller's latest, so a caller that hands Home new
                // lambdas (it closes over what it read this time round) does not run the page and its rows again.
                onNavSelect = rememberLatest(onNavSelect),
                onItemSelect = rememberLatest(onItemSelect),
                onItemPlay = rememberLatest(onItemPlay),
                onChannelSelect = rememberLatest(onChannelSelect),
                onSeeAll = rememberLatest(onSeeAll),
                onProfile = rememberLatest(onProfile),
                onSearch = rememberLatest(onSearch),
                onLiveTvChannelSelect = rememberLatest(onLiveTvChannelSelect),
                onOpenLiveTvGuide = rememberLatest(onOpenLiveTvGuide),
            )
        }
    }
}

/** DEB-9822 — [block] under one identity for as long as the caller is composed: calling it calls the latest [block] handed in. */
@Composable
private fun <T> rememberLatest(block: (T) -> Unit): (T) -> Unit {
    val latest by rememberUpdatedState(block)
    return remember { { latest(it) } }
}

@Composable
private fun rememberLatest(block: () -> Unit): () -> Unit {
    val latest by rememberUpdatedState(block)
    return remember { { latest() } }
}

/**
 * DEB-9822 (it-feels-fast.md, DEB-5839) — a recompose scope of its own for [content]: a state read inside runs [content]
 * again and not the composable that called this. It draws nothing and adds no layout node, so [content] lays out as if
 * it had been written in place.
 */
@Composable
private fun OwnScope(content: @Composable () -> Unit) = content()

/**
 * DEB-5837 (FR-3) — the Home hero band's height, from the one function the loaded Home and its skeleton both call.
 * [heroPct] is the feed's share of the screen (R27, 56 until a feed is known); [portraitHeroPct] replaces it on a portrait
 * viewport when set (R159). A computer's hero is the mockup's band instead (R337).
 */
@Composable
internal fun homeHeroHeight(heroPct: Int = 56, portraitHeroPct: Int? = null): androidx.compose.ui.unit.Dp {
    val density = LocalDensity.current
    val containerH = LocalWindowInfo.current.containerSize.height
    val pct = if (LocalPortrait.current && portraitHeroPct != null) portraitHeroPct.coerceIn(20, 100) else heroPct.coerceIn(40, 100)
    val screenH = with(density) { containerH.toDp() }
    // R337 — a computer's hero is the mockup's band (`.hero`: 380 of 760), not a TV's share of the screen.
    return when {
        containerH <= 0 -> 460.dp
        dev.jellystructure.ravilo.ui.theme.isDesktopLayout -> maxOf(380.dp, screenH * 0.5f)
        else -> screenH * (pct / 100f)
    }
}

@Composable
private fun HomeLoaded(
    feed: dev.jellystructure.shared.tv.HomeFeed,
    store: HomeStore,
    activeNav: Int,
    displayName: String,
    onNavSelect: (Int) -> Unit,
    onItemSelect: (MediaCard) -> Unit,
    onItemPlay: (MediaCard) -> Unit,
    onChannelSelect: (Channel) -> Unit,
    onSeeAll: (dev.jellystructure.shared.tv.Row) -> Unit,
    onProfile: () -> Unit,
    onSearch: () -> Unit,
    onLiveTvChannelSelect: (LiveTvChannel) -> Unit,
    onOpenLiveTvGuide: () -> Unit,
) {
    val listState = store.listState   // R137
    store.column.Attach()   // DEB-9978 — after Back the rows ahead of the column are composed again
    val liveTvChannels by store.liveTvChannels.collectAsState()
    // R212 — true while showing a cached/stale snapshot and the background refresh keeps failing.
    val showingStale by store.showingStaleContent.collectAsState()
    val onNowRowIndex = feed.liveTvHome?.onNowRowPosition?.coerceAtLeast(0) ?: 0
    val scope = rememberCoroutineScope()
    // R236 (FR-R236-2) — the hero/app-bar Down bridges fall back to this when firstRowFR genuinely
    // can't be reached, so the key press is never a dead end.
    val focusManager = LocalFocusManager.current

    // Hero height as a % of the screen, per the user's config (R27); auto-advance interval too.
    // R159 — portrait override, when set, replaces the landscape value; both are already on the feed
    // (no refetch), the client only selects by its own viewport (presentation selection, not derived state).
    val heroHeight = homeHeroHeight(feed.heroHeightPct, feed.portraitHeroHeightPct)

    val hasHero     = feed.heroes.isNotEmpty()
    val hasChannels = feed.channels.isNotEmpty()
    // Bug fix: DOWN from the hero landed on the 2nd tile of the row below (e.g. "On Now"'s KVF1
    // instead of DR1) — confirmed live on soveværelse TV. The old comment below assumed native
    // focus search handles hero↔first-row correctly, but the hero's focus box spans the full
    // width while the row's tiles are left-anchored, so Compose's nearest-candidate search picks
    // whichever tile sits closest to the hero's horizontal center — not index 0. Explicit bridge,
    // same idiom as heroFR/navBarFR below.
    val onNowIsFirstRow = !hasChannels && onNowRowIndex.coerceIn(0, feed.rows.size) == 0 && liveTvChannels.isNotEmpty()
    val firstRowFR = remember { FocusRequester() }
    // DEB-4273 (FR-12) — a Loaded Home with no row to draw still ends with the button, so it takes the first-row bridge: Down
    // from the hero (or the bar, with no hero) lands on it as it would on a first row. Otherwise it keeps a requester of its own.
    val surpriseOwnFR = remember { FocusRequester() }

    // Native focus traversal handles movement between rows and within a row. Only the app-bar
    // overlay and the hero→first-row jump need explicit bridges (neither is a reliable spatial
    // neighbour of what's below/above it): heroFR receives down-from-app-bar, navBarFR receives
    // up-from-hero, firstRowFR receives down-from-hero AND down-from-app-bar-when-hero-less — it is
    // passed as the `rowFocusRequester` of whichever row is currently first (channels / a content row
    // / On Now), attached to that ROW, never to one of its items (see StaticContentRow's own doc for
    // why: R236 found firstRowFR wired to lazy item index 0 here, which died the instant that item
    // scrolled out of its LazyRow's composed window — R139's own Back-return restore does exactly
    // that — permanently breaking Down from the hero after visiting any tile and returning).
    //
    // Bug fix: down-from-app-bar used to request focus on a `columnFR` attached to the LazyColumn
    // container itself — per Compose docs, requesting focus on a container with no focusable of its
    // own is unreliable (whether a descendant's focus target silently claims the delegated request
    // is unspecified). Reported live: D-pad Down from the nav bar sometimes did nothing, stranding
    // focus in the top bar. Now uses the same firstRowFR bridge the hero uses, which is guaranteed to
    // be attached to a real focusable tile whenever the feed has any content.
    val navBarFR = remember { FocusRequester() }
    val heroFR   = remember { FocusRequester() }

    // Phase R240 — this Home content-row phase is the only thing FocusDetailController tracks; every
    // OTHER focusable Home surface (hero, channel rail, nav bar) must say so by clearing it the moment
    // IT takes focus, or L/J would keep stating a title that's no longer focused (FR-R240-1's reverse).
    // DEB-9822 — collected here and read only in the leaves (the backdrop, the bar's opacity, L's strip), each in a scope
    // of its own: every focus move changes it, and while this body read it a move ran every row and tile on the page again.
    val fdState = store.focusDetail.current.collectAsState()
    // Open question 3 — a system "reduce motion" preference falls back to L: J's whole mechanism IS
    // the motion (see seams/ReducedMotion.kt's doc), so there is no reduced version of it to offer.
    // Read once per composition, not live-observed — the same tradeoff R216's link-state sampling
    // makes (a mid-session toggle is vanishingly rare; a ContentObserver for it isn't worth the seam).
    val reduceMotion = remember { systemPrefersReducedMotion() }
    val effectiveFocusDetail = effectiveFocusDetailMode(feed.focusDetail, reduceMotion, dev.jellystructure.ravilo.ui.isTvPlatform)  // R314
    val lineActive = effectiveFocusDetail == "line"
    // FR-R240-13 — a config change re-runs the reveal rule for whichever tile is focused right now,
    // through the same path a real focus move takes (not merely "the next natural refetch").
    LaunchedEffect(effectiveFocusDetail, feed.focusDetailDelayMs) {
        store.focusDetail.reapply(effectiveFocusDetail, feed.focusDetailDelayMs)
    }

    // R361 — the page's rows in order (channels, the content rows with On Now at its place), as the return
    // resolver sees them, and the LazyColumn's own item keys in the same order (plus the hero).
    val clampedOnNowIndex = onNowRowIndex.coerceIn(0, feed.rows.size)
    // DEB-4273 (FR-12, FR-13) — Surprise me closes Home: a TV whose server sends `surprise_me` (the frame provides the action,
    // null otherwise). It is the last place on the page, so the return rule sees it as a one-tile row after every other.
    val onSurprise = LocalSurpriseMe.current
    // DEB-9822 — one list for as long as what it is built from stands: the rows' callbacks close over it, and a list built
    // anew each time round handed every row new ones.
    val hasSurprise = onSurprise != null
    val rowOrder: List<Pair<String, List<String>>> = remember(feed, liveTvChannels, hasSurprise) {
        buildList {
            if (hasChannels) add("channels" to feed.channels.map { it.id })
            feed.rows.take(clampedOnNowIndex).forEach { add(it.id to it.items.map { c -> c.id }) }
            if (liveTvChannels.isNotEmpty()) add("on_now" to liveTvChannels.map { it.channelId })
            feed.rows.drop(clampedOnNowIndex).forEach { add(it.id to it.items.map { c -> c.id }) }
            if (hasSurprise) add(SURPRISE_ROW_KEY to listOf(SURPRISE_ROW_KEY))
        }
    }
    val rowIndexOf: (String) -> Int = { key -> rowOrder.indexOfFirst { it.first == key } }
    // DEB-4273 (FR-12) — Down from ANY tile of the last row lands on the button, whichever column the tile is in: the button sits at
    // the left gutter, and a tile far to the right is outside its beam, so the native search is not trusted with it. The key
    // bubbles up from a tile that left Down alone; the last row catches it here.
    val lastRowKey = rowOrder.lastOrNull { it.first != SURPRISE_ROW_KEY && it.second.isNotEmpty() }?.first
    val surpriseLazyIndex = (if (hasHero) 1 else 0) + rowIndexOf(SURPRISE_ROW_KEY)
    val surpriseFR = if (rowOrder.none { it.first != SURPRISE_ROW_KEY && it.second.isNotEmpty() }) firstRowFR else surpriseOwnFR
    val downToSurprise: (String) -> Modifier = { rowKey ->
        if (onSurprise == null || rowKey != lastRowKey) Modifier
        else Modifier.onKeyEvent { ev ->
            if (ev.key != Key.DirectionDown) return@onKeyEvent false
            if (ev.type == KeyEventType.KeyDown) scope.launch { scrollThenFocus(listState, surpriseLazyIndex, surpriseFR) { focusManager.moveFocus(FocusDirection.Down) } }
            true
        }
    }

    // R361 (FR-R361-1/5, dev review item 4) — a Back-return is resolved ONCE, against the rows about to be laid
    // out, before they compose: the same tile if it survives, else its neighbour, else the row now in its place.
    // The store's keys are cleared at once (so a row that vanished can no longer leak them, R200's door), and the
    // resolved tile is handed to its row only, whose own R139 effect scrolls and focuses it; the row clears this
    // through onRestored once it fired.
    var pendingRestore by remember {
        val rk = store.focusRowKey
        val ik = store.focusItemKey
        mutableStateOf(when {
            rk == null || ik == null -> null
            // DEB-9887 (FR-2) — the Open TV Guide tile is a tile of On Now but none of its channels: while the row
            // stands the return is the tile itself; a row that is gone falls to the rule below (the row in its place).
            rk == "on_now" && ik == ON_NOW_GUIDE_KEY && rowOrder.any { it.first == "on_now" } -> ReturnTarget("on_now", ON_NOW_GUIDE_KEY)
            else -> resolveReturn(rowOrder, rk, ik, store.focusRowIndex, store.focusItemIndex)
        })
    }
    val onRowRestored: () -> Unit = { pendingRestore = null }
    // The row the viewer was last focused in (key, tile index) — for a row that vanishes while it holds focus.
    var lastFocus by remember { mutableStateOf<Pair<String, Int>?>(null) }
    // DEB-4273 — the tile (row key, tile key) Surprise me was reached from, for Up.
    var surpriseFrom by remember { mutableStateOf<Pair<String, String>?>(null) }
    var contentFocused by remember { mutableStateOf(false) }
    // Sampled in the composition that applies a new row order, not observed (DEB-9822): focus crossing between the bar and
    // the rows does not run the page again.
    val rowsHadFocusAtSwap = Snapshot.withoutReadObservation { contentFocused }

    // DEB-4290 — the rows below the last visible one get their first tiles warmed as focus nears them, so a fast
    // scroll down meets cached posters instead of a decode per new row. Keys are the LazyColumn's own item keys.
    val rowPrefetch = remember(feed, hasChannels, liveTvChannels.isNotEmpty(), clampedOnNowIndex) {
        buildList<Pair<Any, List<String>>> {
            if (hasChannels) add("channels" to emptyList())
            fun content(r: Row) {
                val variant = if (r.kind == RowKind.CONTINUE) TileVariant.LANDSCAPE else feed.tileShape.toTileVariant()
                add(r.id to r.items.mapNotNull { homeTileImageUrl(it, variant) })
            }
            feed.rows.take(clampedOnNowIndex).forEach(::content)
            if (liveTvChannels.isNotEmpty()) add("on_now" to emptyList())
            feed.rows.drop(clampedOnNowIndex).forEach(::content)
        }
    }
    PrefetchLazyColumnRowsEffect(listState, rowPrefetch)

    // R361 — a resolved row that the LazyColumn has not composed (rare: the row below usually slid up into view)
    // is scrolled in first, so its restore can run; a restore that never fires is dropped rather than left armed.
    suspend fun bringRowIn(target: ReturnTarget) {
        withFrameNanos { }
        val info = listState.layoutInfo
        if (info.visibleItemsInfo.none { it.key == target.rowKey }) {
            val lazyIndex = (if (hasHero) 1 else 0) + rowIndexOf(target.rowKey)
            if (lazyIndex >= 0) runCatching { listState.scrollToItem(lazyIndex) }
        }
        kotlinx.coroutines.delay(1_000)
        if (pendingRestore == target) pendingRestore = null
    }

    // R361 (FR-R361-3) — the row that held focus left the feed (its last title went) or emptied: focus goes to
    // the row now in its place, same column clamped, never to Compose's recovery (the app bar's first tab).
    val prevOrder = remember { mutableStateOf(rowOrder) }
    fun rowGoneWhileFocused(goneKey: String, prev: List<Pair<String, List<String>>>) {
        val lf = lastFocus ?: return
        if (lf.first != goneKey) return
        val prevIdx = prev.indexOfFirst { it.first == goneKey }.coerceAtLeast(0)
        val t = resolveReturn(rowOrder.filter { it.first != goneKey }, goneKey, "", prevIdx, lf.second) ?: return
        pendingRestore = t
        scope.launch { bringRowIn(t) }
    }
    LaunchedEffect(rowOrder) {
        val prev = prevOrder.value
        prevOrder.value = rowOrder
        val lf = lastFocus ?: return@LaunchedEffect
        if (!rowsHadFocusAtSwap || prev == rowOrder) return@LaunchedEffect
        if (rowOrder.any { it.first == lf.first && it.second.isNotEmpty() }) return@LaunchedEffect  // its own row handles it (R248)
        rowGoneWhileFocused(lf.first, prev)
    }

    // Land focus somewhere sensible on entry. With a hero, focus it; otherwise focus the app bar
    // (always composed + focusable) so a hero-less feed never opens with nothing focused — Down
    // then enters the content. Requesting focus on the LazyColumn container itself is unreliable.
    LaunchedEffect(Unit) {
        // R139/R361: on a Back-return from a tile/channel, the resolved row's own effect scrolls to + focuses
        // the resolved tile — skip the default entry focus so we don't fight it. The keys are spent here.
        // R137: otherwise the retained scroll is preserved; focus the hero on a fresh/at-top entry, else the
        // app bar (a fixed overlay — focusing it doesn't disturb the scroll).
        store.focusRowKey = null
        store.focusItemKey = null
        pendingRestore?.let { bringRowIn(it); return@LaunchedEffect }
        val wasScrolled = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        // R361 — awaited (bounded retry): the hero (lazy item 0) may attach a frame after this effect starts.
        (if (!wasScrolled && hasHero) heroFR else navBarFR).requestFocusAwaiting()
    }

    // R55: Back scrolls a scrolled feed to the top (refocusing the hero / app bar so bring-into-view
    // doesn't yank it back) before falling through to RaviloApp's pop/exit — harder to close by accident.
    Box(
        modifier = Modifier.fillMaxSize().testTag(HomeTags.LOADED).backToTopOnBack(
            atTop = { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 },
            onBackToTop = {
                // Scroll to the top first, THEN focus the hero — when scrolled down the hero (item 0) is
                // disposed, so requesting its focus only works once it's back in view. The app bar
                // (an always-composed overlay) is the fallback when there is no hero.
                scope.launch {
                    runCatching { listState.animateScrollToItem(0) }
                    runCatching { (if (hasHero) heroFR else navBarFR).requestFocus() }
                }
            },
        ),
    ) {
    // Phase R242 — the focused title's own backdrop, painted as the FIRST child of this Box so it
    // sits behind the LazyColumn, the AppBar overlay and L's foot strip alike (FR-R242-4). Reacts to
    // the same shared [fdState] every row's own panel already reads — no new state at the feed/store
    // level, no new payload (FR-R242-2).
    OwnScope { FocusDetailBackdrop(fd = fdState.value) }
    @Suppress("OPT_IN_USAGE")
    // R140: comfortable vertical framing for content rows.
    //  - topInsetDp clears the 60dp AppBar + the full ~64dp row-title band (was 34, too small → the title
    //    slid under the bar when navigating UP). Now the focused row's title is always clearly visible.
    //  - centerLineDp (DOWN) is a focus band: the focused row's top snaps to ~1/3 down, so the row you're
    //    looking at sits toward the middle (not the bottom), with the next row peeking below.
    // R367 — Home's numbers live with the rule (EdgeBand.HOME: 124 · 0.3 · 150), where the convergence test sees them.
    val edgeBringIntoViewSpec = rememberEdgeBringIntoViewSpec(EdgeBand.HOME)
    @OptIn(ExperimentalFoundationApi::class)
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeBringIntoViewSpec) {
    // DEB-4287 — the app bar draws first; the hero and the rows compose in the next frame (a Back-return keeps its tile at once).
    // The arrival focus below already awaits the hero for up to 30 frames.
    if (dev.jellystructure.ravilo.ui.components.rememberPastFirstFrame(skip = pendingRestore != null)) LazyColumn(
        state = listState,
        // R140: generous bottom padding so the LAST row can still scroll up to the same comfortable height
        // as the others (never stranded at the very bottom of the screen).
        // Phase R240 (FR-R240-2) — L is not an overlay: this padding grows by the strip's own height
        // for as long as the household's resolved direction is "line", so the last row can always
        // clear it. Kept for as long as L is CONFIGURED, not merely while something is focused, or the
        // page would shift the moment the very first tile ever takes focus.
        contentPadding = PaddingValues(bottom = 240.dp + (if (lineActive) FOCUS_DETAIL_LINE_HEIGHT else 0.dp)),
        modifier = Modifier.fillMaxSize().onFocusChanged { contentFocused = it.hasFocus },
    ) {
        // DEB-5837 (FR-5) — a feed with no hero, no channel and no row (On Now counts as a row) says so, under the bar.
        if (!hasHero && !hasChannels && feed.rows.isEmpty() && liveTvChannels.isEmpty()) item(key = "empty", contentType = "hero") {
            Box(Modifier.fillParentMaxHeight().padding(top = RaviloDimens.appBarHeight)) {
                dev.jellystructure.ravilo.ui.components.EmptyState(str("home.empty"), body = str("home.empty_body"))
            }
        }
        // Hero carousel
        if (hasHero) {
            item(key = "hero", contentType = "hero") {
                // R45: whenever the hero holds focus — on launch and when focus returns up from a
                // content row — snap the list to the top so the full hero re-frames (the buttons sit
                // low in the hero, so a bare bring-into-view would otherwise strand it mid-scroll).
                Box(
                    modifier = Modifier.onFocusChanged {
                        // Phase R240 — the hero is outside Home content rows (spec non-goal list); it
                        // must say nothing on the status line/row-open panel.
                        if (it.hasFocus) { scope.launch { listState.scrollToItem(0) }; store.focusDetail.clear(); lastFocus = null }
                    }
                ) {
                    HeroCarousel(
                        items = feed.heroes,
                        focusRequester = heroFR,
                        heightDp = heroHeight,
                        autoAdvanceSeconds = feed.autoAdvanceSeconds,
                        onPlay = onItemPlay,   // R337 — the desktop hero's Play
                        // R53: button-less — the whole hero opens detail (movie + series alike); the detail
                        // screen owns Play/resume. Left/Right pages the carousel inside HeroCarousel.
                        // R139: opened from the hero (not a tile) → clear the saved key so Back returns to the hero.
                        onOpenDetail = { store.focusRowKey = null; store.focusItemKey = null; onItemSelect(it) },
                        onUp = { navBarFR.requestFocus() },
                        // R101: freeze the Ken Burns drift while the list is actively scrolling so the
                        // full-width hero stops its per-frame scaled redraw during the gesture.
                        // R383: …and while the hero is scrolled out of sight (DEB-1536: a stepper left running off screen
                        // still dirtied a layer ~28 times a second, so Home drew with nothing to see).
                        driftEnabled = { !listState.isScrollInProgress && listState.firstVisibleItemIndex == 0 },
                        // DEB-4283: …and the slide interval, so no crossfade runs for a hero nobody can see.
                        inView = { listState.firstVisibleItemIndex == 0 },
                        onDown = { requestFocusRetryingOrMoveNative(scope, firstRowFR, focusManager, FocusDirection.Down) },
                        initialHeroId = store.heroId,                 // R365 (FR-R365-10)
                        onActiveChanged = { store.heroId = it },
                    )
                }
            }
        }

        // Channel rail
        if (hasChannels) {
            item(key = "channels", contentType = "row") {
                Spacer(Modifier.height(24.dp))
                // Phase R240 — the channel rail is outside Home content rows (spec non-goal list).
                Box(modifier = Modifier.onFocusChanged { if (it.hasFocus) store.focusDetail.clear() }.then(downToSurprise("channels"))) {
                StaticContentRow(
                    title = str("section.channels"),
                    items = feed.channels,
                    itemKey = { ch -> ch.id },
                    urlResolver = { ch -> ch.logoUrl },
                    bringRowHeaderIntoView = false,  // R108: spec topInset already shows the title
                    restoreItemKey = pendingRestore?.takeIf { it.rowKey == "channels" }?.itemKey,  // R139 / R361
                    // Bug fix: consume the restore once it fires — else scrolling this row out of the
                    // LazyColumn's composed window and back in re-triggers it and yanks focus back here.
                    onRestored = onRowRestored,
                    onItemFocused = { i -> lastFocus = "channels" to i },
                    onEmptiedWhileFocused = { rowGoneWhileFocused("channels", rowOrder) },
                    // R236 — channels is always the first row whenever it exists; the bridge targets the
                    // row itself now, never a specific tile (see StaticContentRow's rowFocusRequester doc).
                    rowFocusRequester = firstRowFR,
                    keptScroll = store.keptRowScroll("channels"),   // DEB-5839 (FR-2)
                    onScrollKept = { store.keepRowScroll("channels", it) },
                ) { chIdx, ch, fr ->
                    ChannelCard(
                        name = ch.name,
                        logoUrl = ch.logoUrl,
                        brandColor = ch.brandColor,
                        logoPadding = if (ch.style == dev.jellystructure.shared.tv.ChannelStyle.LOGO) ch.paddingLogo else ch.paddingText,
                        focusRequester = fr,  // R139 restore target only
                        growOriginX = gutterOriginX(chIdx, feed.channels.size),   // DEB-11932 (FR-14, FR-1) — the first and last card grow away from the gutter
                        onSelect = { store.rememberReturn("channels", ch.id, rowIndexOf("channels"), chIdx); onChannelSelect(ch) },  // R139 / R361
                    )
                }
                }
            }
        }

        // Content rows, with the Phase R177 "On now" row interleaved at feed.liveTvHome's configured
        // position (never a top-nav tab — it only ever lives among the Home rows).
        items(clampedOnNowIndex, key = { ri -> feed.rows[ri].id }, contentType = { "row" }) { ri ->
            val row = feed.rows[ri]
            HeadingClearOfAppBar(listState, downToSurprise(row.id)) {
                ContentRowItem(row, feed, store, listState, onItemSelect, onSeeAll, reduceMotion, rowFocusRequester = if (!hasChannels && ri == 0) firstRowFR else null,
                    returnTo = RowReturn(rowIndexOf(row.id), pendingRestore?.takeIf { it.rowKey == row.id }?.itemKey, onRowRestored,
                        onItemFocused = { i -> lastFocus = row.id to i }, onEmptied = { rowGoneWhileFocused(row.id, rowOrder) }))
            }
        }
        if (liveTvChannels.isNotEmpty()) {
            item(key = "on_now", contentType = "row") {
                Spacer(Modifier.height(raviloRowGap))
                // Phase R240 — On Now isn't a Home content row either (spec non-goal list).
                HeadingClearOfAppBar(listState) {
                Box(modifier = Modifier.onFocusChanged { if (it.hasFocus) store.focusDetail.clear() }.then(downToSurprise("on_now"))) {
                    OnNowRow(liveTvChannels, store, onLiveTvChannelSelect, onOpenLiveTvGuide, rowFocusRequester = if (onNowIsFirstRow) firstRowFR else null,
                        returnTo = RowReturn(rowIndexOf("on_now"), pendingRestore?.takeIf { it.rowKey == "on_now" }?.itemKey, onRowRestored,
                            onItemFocused = { i -> lastFocus = "on_now" to i }, onEmptied = { rowGoneWhileFocused("on_now", rowOrder) }))
                }
                }
            }
        }
        items(feed.rows.size - clampedOnNowIndex, key = { i -> feed.rows[clampedOnNowIndex + i].id }, contentType = { "row" }) { i ->
            val isVeryFirstRow = !hasChannels && clampedOnNowIndex == 0 && liveTvChannels.isEmpty() && i == 0
            val row = feed.rows[clampedOnNowIndex + i]
            HeadingClearOfAppBar(listState, downToSurprise(row.id)) {
                ContentRowItem(row, feed, store, listState, onItemSelect, onSeeAll, reduceMotion, rowFocusRequester = if (isVeryFirstRow) firstRowFR else null,
                    returnTo = RowReturn(rowIndexOf(row.id), pendingRestore?.takeIf { it.rowKey == row.id }?.itemKey, onRowRestored,
                        onItemFocused = { idx -> lastFocus = row.id to idx }, onEmptied = { rowGoneWhileFocused(row.id, rowOrder) }))
            }
        }
        // DEB-4273 (FR-12) — Surprise me, the last thing on Home: one ghost button one row gap below the last row, on the rows' side
        // gutter, no heading. With the gate off there is no item, so no gap.
        if (onSurprise != null) {
            item(key = SURPRISE_ROW_KEY, contentType = "row") {
                Spacer(Modifier.height(raviloRowGap))
                val surpriseRestore = pendingRestore?.takeIf { it.rowKey == SURPRISE_ROW_KEY }
                // R139/R361 — the return from the page Surprise me opened (after any number of Another one): spent once focused.
                LaunchedEffect(surpriseRestore) {
                    if (surpriseRestore == null) return@LaunchedEffect
                    surpriseFR.requestFocusAwaiting()
                    onRowRestored()
                }
                Box(Modifier.padding(start = RaviloDimens.screenPadH)) {
                    RaviloButton(
                        label = str("nav.surprise"),
                        style = ButtonStyle.GHOST,
                        focusRequester = surpriseFR,
                        leading = { tint -> SparkleGlyph(tint, Modifier.size(17.dp)) },
                        onFocused = {
                            // Not a Home content row (R240/R242): the focus line and backdrop clear, as for On now. Remember the tile
                            // the viewer came down from, for Up.
                            store.focusDetail.clear()
                            lastFocus?.takeIf { it.first != SURPRISE_ROW_KEY }?.let { (rowKey, idx) ->
                                rowOrder.firstOrNull { it.first == rowKey }?.second?.getOrNull(idx)?.let { surpriseFrom = rowKey to it }
                            }
                            lastFocus = SURPRISE_ROW_KEY to 0
                        },
                        // Up returns to the tile of the last row they came down from, or that row's first tile if it is gone; with
                        // no row above, the native search finds the hero or the bar.
                        onUp = surpriseUp@{
                            val last = rowOrder.lastOrNull { it.first != SURPRISE_ROW_KEY && it.second.isNotEmpty() }
                            if (last == null) { focusManager.moveFocus(FocusDirection.Up); return@surpriseUp }
                            val from = surpriseFrom?.takeIf { it.first == last.first }
                            val key = from?.second?.takeIf { it in last.second } ?: last.second.first()
                            pendingRestore = ReturnTarget(last.first, key)
                        },
                        onLeft = {}, onRight = {}, onDown = {},   // nothing beyond it
                        onSelect = {
                            store.rememberReturn(SURPRISE_ROW_KEY, SURPRISE_ROW_KEY, rowIndexOf(SURPRISE_ROW_KEY), 0)
                            onSurprise()
                        },
                    )
                }
            }
        }
    }
    }

    // AppBar overlay (transparent gradient over hero)
    val navItems = raviloNavItems()
    val appBarScrolled by remember { derivedStateOf {
        listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
    } }
    val barCollapsed by dev.jellystructure.ravilo.ui.components.rememberBarCollapsed(listState)   // DEB-4270 (FR-15, FR-18)
    OwnScope {   // DEB-9822 — the bar's own states (scrolled, collapsed, opaque) run the bar again, not the page
    AppBar(
        navItems = navItems,
        activeNav = activeNav,
        onNavSelect = onNavSelect,
        navFR = navBarFR,
        onDown = {
            if (hasHero) {
                // Bug fix: heroFR.requestFocus() used to be called directly here — if the list had been
                // scrolled down, the hero (lazy item 0) was disposed and requestFocus() threw, silently
                // swallowed, stranding focus in the nav bar. Scrolling to the top first (same idiom as
                // backToTopOnBack above) forces the hero back into composition before focusing it.
                scope.launch {
                    runCatching { listState.scrollToItem(0) }
                    runCatching { heroFR.requestFocus() }
                }
            } else {
                // R236 (FR-R236-3) — same guarantee as the hero's own Down bridge above.
                requestFocusRetryingOrMoveNative(scope, firstRowFR, focusManager, FocusDirection.Down)
            }
        },
        onProfile = onProfile,
        onSearch = onSearch,
        scrolled = appBarScrolled,
        collapsed = barCollapsed,
        // R250 (FR-R250-3) — opaque to anything scrolled under it for as long as J's backdrop is up.
        opaque = fdState.value?.mode == "rowOpen",
        // Phase R240 — the nav bar is outside Home content rows too.
        modifier = Modifier.onFocusChanged { if (it.hasFocus) store.focusDetail.clear() },
    )
    }
    // R212 — small, non-blocking: a cached snapshot is on screen and the background refresh keeps
    // failing. Never takes over the screen (no Loading/Error state change) and disappears the
    // instant any refresh succeeds (HomeStore clears the flag on every successful getHome()).
    if (showingStale) {
        StaleContentBanner(modifier = Modifier.align(Alignment.TopCenter).padding(top = RaviloDimens.appBarHeight + 12.dp))
    }
    // Phase R240 (FR-R240-2) — L's foot strip. Reserved space comes from the LazyColumn's own bottom
    // padding above; this is an overlay ONLY in the sense that it paints on top of that reserved,
    // never-scrolled-under band — it never covers a tile.
    val lineModifier = Modifier.align(Alignment.BottomCenter)
    OwnScope { FocusDetailLine(ui = fdState.value, active = lineActive, modifier = lineModifier) }
    }
}

/** R361 — what a Home row needs to take part in the return rule: its place on the page, the tile resolved for
 *  it (if any), and the callbacks that keep HomeLoaded's resolver informed. A data class, so a row handed an equal one
 *  is not run again (DEB-9822). */
private data class RowReturn(
    val rowIndex: Int = -1,
    val restoreItemKey: String? = null,
    val onRestored: () -> Unit = {},
    val onItemFocused: (Int) -> Unit = {},
    val onEmptied: () -> Unit = {},
)

@Composable
private fun StaleContentBanner(modifier: Modifier = Modifier) {
    val colors = RaviloTheme.colors
    Row(
        modifier = modifier
            .background(colors.surface.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(modifier = Modifier.size(8.dp).background(colors.textSecondary, CircleShape))
        Text(str("home.showing_saved"), color = colors.textSecondary, fontSize = 13.sp)
    }
}

/** The image a Home tile of [variant] requests — what the row's own prefetch and the page's row-ahead prefetch (DEB-4290) warm. */
private fun homeTileImageUrl(card: MediaCard, variant: TileVariant): String? {
    val u = if (variant == TileVariant.LANDSCAPE) card.backdropUrl ?: card.posterUrl else card.posterUrl
    // R96 fix: prefetch the SAME ?w= URL the Tile will request (else prefetch warms the
    // full-size image and the tile cache-misses → double download).
    return u?.let { sizedProxyUrl(it, tileRequestedWidth(variant)) }
}

/**
 * DEB-4396 (DEB-4390, FR-4.3) — what the first Home screen draws, from a feed seeded off the R212 snapshot: the
 * hero's first backdrop and logo (requested as the hero requests them, with no `?w=`) and the first
 * [ROW_PREFETCH_TILES_PER_ROW] tiles of the first two rows at the tile sizes ([homeTileImageUrl]). Enqueued at once,
 * so a viewer who opens the app and scrolls straight down meets cached posters rather than placeholders.
 */
fun homeSeedWarmUrls(feed: dev.jellystructure.shared.tv.HomeFeed): List<String> = buildList {
    feed.heroes.firstOrNull()?.let { h -> add(h.backdropUrl); h.logoUrl?.let(::add) }
    feed.rows.take(2).forEach { r ->
        val variant = if (r.kind == RowKind.CONTINUE) TileVariant.LANDSCAPE else feed.tileShape.toTileVariant()
        r.items.take(ROW_PREFETCH_TILES_PER_ROW).mapNotNullTo(this) { homeTileImageUrl(it, variant) }
    }
}.filter { it.isNotBlank() }

/**
 * DEB-6761 (DEB-4390, FR-4, 2026-12-01 am. 1) — the warm-up for the first feed a session loads when Home was *not* seeded
 * from a snapshot (a fresh sign-in, a cleared cache, a new profile): the same [homeSeedWarmUrls] list. Empty when a
 * snapshot seeded Home (its warm-up already ran at cold start) or when this session has already warmed once.
 */
fun firstFeedWarmUrls(seededFromSnapshot: Boolean, alreadyWarmed: Boolean, feed: dev.jellystructure.shared.tv.HomeFeed): List<String> =
    if (seededFromSnapshot || alreadyWarmed) emptyList() else homeSeedWarmUrls(feed)

@Composable
private fun ContentRowItem(
    row: Row,
    feed: dev.jellystructure.shared.tv.HomeFeed,
    store: HomeStore,
    listState: LazyListState,
    onItemSelect: (MediaCard) -> Unit,
    onSeeAll: (Row) -> Unit = {},
    reduceMotion: Boolean = false,
    rowFocusRequester: FocusRequester? = null,
    returnTo: RowReturn = RowReturn(),
) {
    // Compute variant here so urlResolver and Tile use the same value.
    val rowVariant = if (row.kind == RowKind.CONTINUE) TileVariant.LANDSCAPE else feed.tileShape.toTileVariant()
    val effectiveFocusDetail = effectiveFocusDetailMode(feed.focusDetail, reduceMotion, dev.jellystructure.ravilo.ui.isTvPlatform)  // R314
    // J's panel takes whatever a grown tile of THIS row's variant leaves — see focusDetailPanelWidthFor.
    // Passed to StaticContentRow too so its scroll target and the panel it scrolls agree on one number.
    val panelWidth = focusDetailPanelWidthFor(rowVariant)
    Spacer(Modifier.height(raviloRowGap))
    // R187 (FR-RV-BROWSE1-1) — a "→ See all" TILE (not a header link — see SeeAllTile's doc comment)
    // only when there's more than a screen's worth AND the row has something to resolve into: CONTINUE
    // has its own dedicated seed-less path (still navigable, HomeFeedService.continueWatchingAll),
    // everything else needs Row.seedQuery.
    val canSeeAll = row.offersSeeAll()   // R187 / R318 — the one rule, in shared

    // Phase R240 — this row's own slice of the shared FocusDetailController state.
    // DEB-9822 — the row's body does not read it: a focus move changes it for every row on the page, and a row that read it
    // ran itself and all its tiles again for a title that is not its own. The panel's effects read it in a scope of their
    // own below, and a tile reads only whether it is the open one.
    val fdState = store.focusDetail.current.collectAsState()
    // FR-R240-7 — the panel item stays anchored at [panelKey] through its whole exit tween (not
    // immediately reassigned to wherever focus lands next), so leaving the row entirely gets a real
    // narrow-out instead of the node just vanishing.
    // DEB-9980 (DEB-5839 FR-2) — a row that composes while its own panel is stated (Back from the title page: the store's
    // state outlived the page) composes with the panel in place, so its kept scroll is a place the row can be at from its
    // first measure. Started closed, the last tile's row had no panel to scroll past and opened at its far end. Read off
    // the flow, not the state: the body must not run on a focus move (DEB-9822).
    val openAtStart = remember(row.id) { store.focusDetail.current.value?.takeIf { it.rowId == row.id && it.mode == "rowOpen" } }
    var panelKey by remember(row.id) { mutableStateOf(openAtStart?.itemKey) }
    var panelVisible by remember(row.id) { mutableStateOf(openAtStart != null) }
    // Kept alive through the exit tween below — [fd] itself may already be null (or about a
    // different row) by the time the panel is merely narrowing out, and the panel must keep showing
    // the title it was open on, not vanish, until FR-R240-7's close animation actually finishes.
    // Updated ONLY inside the effect below (never unconditionally from [fd]) so a lateral hop can
    // still read the PREVIOUS tile's snapshot after [fd] has already moved on to the new one.
    var panelUi by remember(row.id) { mutableStateOf(openAtStart) }
    // DEB-9980 — counts the times [panelKey]'s panel opened again without the key changing; the row places itself again.
    var panelOpens by remember(row.id) { mutableStateOf(0) }

    // FR-R240-10 — a second, independent slot for the panel that's on its way OUT when a lateral hop
    // within the SAME row swaps which tile is open before the previous panel finished closing: the old
    // tile's panel moves here and shrinks out on its own clock while the new one expands in [panelKey]
    // above, instead of one shared node being re-anchored mid-tween with no exit animation for the one
    // that just lost focus.
    var closingKey by remember(row.id) { mutableStateOf<String?>(null) }
    var closingUi by remember(row.id) { mutableStateOf<dev.jellystructure.ravilo.ui.focus.FocusDetailUi?>(null) }

    // FR-R240-9 — the row's own top/foot in window space, refreshed on every layout pass (incl. every
    // frame of the open/collapse width-and-height tween). The effect below only ever READS these once
    // the tween has settled, so a mid-animation value never leaks into the scroll target.
    var rowTopPx by remember(row.id) { mutableStateOf(0f) }
    var rowFootPx by remember(row.id) { mutableStateOf(0f) }

    OwnScope {
    val fd by fdState
    val rowHasOpen = fd?.rowId == row.id && fd?.mode == "rowOpen"
    LaunchedEffect(rowHasOpen, fd) {
        val targetKey = if (rowHasOpen) fd?.itemKey else null
        if (targetKey == panelKey) {
            if (targetKey != null) {
                // DEB-9980 — the same tile, stated again: with what the feed says of it now, and open again if its panel
                // was on its way out (focus left the row and came back to this tile inside the close). It used to stay
                // shut beside a grown tile, because nothing here had changed.
                panelUi = fd
                if (!panelVisible) { panelVisible = true; panelOpens++ }
            }
            return@LaunchedEffect
        }
        if (targetKey != null && panelKey != null) {
            // Lateral hop: the tile that WAS open moves to the closing slot (its own exit tween, handled
            // by the LaunchedEffect(closingKey) below) while the new tile opens immediately.
            closingKey = panelKey
            closingUi = panelUi
            panelKey = targetKey
            panelUi = fd
            panelVisible = true
        } else if (targetKey != null) {
            // Nothing was open in this row — first open, no closing slot involved.
            panelKey = targetKey
            panelUi = fd
            panelVisible = true
        } else {
            // Leaving the row entirely — the open slot itself narrows out and self-clears (FR-R240-7).
            panelVisible = false
            kotlinx.coroutines.delay(RaviloMotion.ROW_OPEN_TWEEN_MS.toLong() + 60L)
            if (!rowHasOpen) panelKey = null
        }
    }
    // Scoped to [closingKey] itself (not the outer effect above) so a later hop overwriting
    // [closingKey] cleanly cancels and restarts this delay rather than leaving the earlier one's
    // cleanup orphaned by the outer effect's own restart.
    LaunchedEffect(closingKey) {
        val key = closingKey ?: return@LaunchedEffect
        kotlinx.coroutines.delay(RaviloMotion.ROW_OPEN_TWEEN_MS.toLong() + 60L)
        if (closingKey == key) { closingKey = null; closingUi = null }
    }

    val density = LocalDensity.current
    val appBarHeight = RaviloDimens.appBarHeight   // DEB-3967 — the active header style's, read where it can be
    val screenHeightPx = LocalWindowInfo.current.containerSize.height.toFloat()
    val scope = rememberCoroutineScope()
    LaunchedEffect(rowHasOpen) {
        if (rowHasOpen) {
            // Sequenced after the growth (R232's hazard): wait out the same tween Tile/FocusDetailPanel
            // animate on, so rowFootPx reflects the GROWN row, not the row mid-tween.
            kotlinx.coroutines.delay(RaviloMotion.ROW_OPEN_TWEEN_MS.toLong())
            val peekPx = with(density) { 150.dp.toPx() }
            val footMarginPx = with(density) { 40.dp.toPx() }
            val delta = focusDetailRowOpenScrollDelta(rowTopPx, rowFootPx, screenHeightPx, peekPx, footMarginPx)
            // FR-R240-9's own "never scrolls back up": a row that already fits (delta <= 0) is left alone.
            if (delta > 0f) scope.launch { runCatching { listState.animateScrollBy(delta) } }
            else {
                // R257 (FR-R257-5) — the row ABOVE may still be giving back its held height (its collapse
                // cleanup runs ROW_OPEN_TWEEN_MS + 60 after focus left it); measure once that is done.
                kotlinx.coroutines.delay(90L)
                val minTopPx = with(density) { (appBarHeight + 16.dp).toPx() }
                val up = dev.jellystructure.ravilo.ui.focus.focusDetailRowOpenHeadingDelta(rowTopPx, rowFootPx, screenHeightPx, minTopPx, footMarginPx)
                if (up < 0f) scope.launch { runCatching { listState.animateScrollBy(up) } }
            }
        }
    }
    }

    StaticContentRow(
        title = row.title,
        items = row.items,
        headingCount = rowHeadingCount(row.seedTotalCount, row.items.size),  // DEB-3983 FR-14
        modifier = Modifier.onGloballyPositioned { coords ->
            rowTopPx = coords.positionInWindow().y
            rowFootPx = rowTopPx + coords.size.height
        },
        trailingItem = if (canSeeAll) ({
            // Phase R240 — a "→ See all" tile carries no MediaCard/facts; focusing it must say nothing.
            Box(modifier = Modifier.onFocusChanged { if (it.hasFocus) store.focusDetail.clear() }) {
                SeeAllTile(count = row.seedTotalCount ?: row.items.size, variant = rowVariant, growOriginX = 1f, onSelect = { onSeeAll(row) })
            }
        }) else null,
        itemKey = { card -> card.id },
        urlResolver = { card -> homeTileImageUrl(card, rowVariant) },
        bringRowHeaderIntoView = false,  // R108: spec topInset already shows the title
        restoreItemKey = returnTo.restoreItemKey,  // R139 / R361 — resolved by HomeLoaded
        // Bug fix: consume the restore once it fires — else scrolling this row out of the LazyColumn's
        // composed window and back in re-triggers it and yanks focus back here.
        onRestored = returnTo.onRestored,
        onItemFocused = returnTo.onItemFocused,
        onEmptiedWhileFocused = returnTo.onEmptied,
        rowFocusRequester = rowFocusRequester,  // R236
        // Phase R240 (FR-R240-3) — J's panel, spliced in right after [panelKey]'s tile. Deliberately
        // NOT given a FocusRequester anywhere inside it (FR-R240-5) — see FocusDetailPanel's own doc.
        openPanelWidth = panelWidth,
        openTileWidth = focusDetailOpenTileWidthFor(rowVariant),   // DEB-9980 — the same number the panel's width came from
        openAfterKey = panelKey,
        openAgain = panelOpens,
        openPanel = if (panelKey != null) ({ maxWidth ->
            // R250 (FR-R250-4) — never wider than the room the landed tile actually left.
            panelUi?.let { FocusDetailPanel(ui = it, visible = panelVisible, width = minOf(panelWidth, maxWidth)) }
        }) else null,
        // FR-R240-10 — always exiting (visible = false): this slot only ever holds the tile that just
        // stopped being open, mid-shrink, independent of whatever is opening in [panelKey] above.
        closingAfterKey = closingKey,
        keptScroll = store.keptRowScroll(row.id),   // DEB-5839 (FR-2)
        onScrollKept = { store.keepRowScroll(row.id, it) },
        closingPanel = if (closingKey != null) ({
            closingUi?.let { FocusDetailPanel(ui = it, visible = false, width = panelWidth) }
        }) else null,
    ) { cardIdx, card, fr ->
        // R113: in Continue Watching, show the season/episode as a small on-image badge for TV
        // shows and leave just the series title below (was "S1E3 · Episode" as the subtitle).
        val isContinue = row.kind == RowKind.CONTINUE
        // R309 (FR-R309-7): a multi-episode file reads S1:E1–3, as its series page does.
        val episodeBadge = if (isContinue && card.seasonNumber != null && card.episodeNumber != null)
            dev.jellystructure.shared.tv.episodeCode(card.seasonNumber!!, card.episodeNumber!!, card.episodeNumberEnd) else null   // R346 (FR-R346-5) — S01E05 / S01E01–E03
        // DEB-2938 (FR-15) — a newest-first series' card names its episode by air date, in the code's place.
        val dateBadge = if (isContinue) continueDateBadge(card.episodeAirDate, card.progressPct ?: 0f, LocalLang.current, airTime = card.episodeAirTime) else null
        // DEB-9822 — whether THIS tile is the open one, as a state of its own: a move runs the tiles it changes, not the row's.
        val open by remember(row.id, card.id) {
            derivedStateOf { fdState.value.let { it != null && it.rowId == row.id && it.mode == "rowOpen" && it.itemKey == card.id } }
        }
        Tile(
            title = card.title,
            subtitle = if (isContinue) null else card.nextUpLabel,
            episodeBadge = dateBadge ?: episodeBadge,
            a11yDetail = dateBadge,
            posterUrl = if (rowVariant == TileVariant.LANDSCAPE) card.backdropUrl ?: card.posterUrl else card.posterUrl,
            variant = rowVariant,
            progressPct = card.progressPct ?: 0f,
            watched = card.watched,
            upcomingLabel = card.upcomingEpisode,
            upcomingAirUtc = card.upcomingAirUtc,
            qualityBadge = card.qualityBadge,   // R325
            downloaded = dev.jellystructure.ravilo.ui.downloads.isDownloaded(card.id),   // DEB-4071 (FR-8)
            focusRequester = fr,  // R139 restore target only — the hero-down bridge is row-level now (R236)
            // Phase R240 — the tile that's actually open right now grows in place (FR-R240-7); every
            // other tile in every other row is untouched.
            open = open,
            // DEB-11329 (FR-1) — the row's first tile grows away from the start gutter. The last one stays centred: it opens its panel on its right and
            // rests where the row's scroll puts it (HomeRowOpenBackTest), and its 7.75 dp of growth is well inside the end gutter.
            growOriginX = if (cardIdx == 0) 0f else 0.5f,
            onFocused = { store.focusDetail.onFocus(row.id, card.id, card, effectiveFocusDetail, feed.focusDetailDelayMs) },
            onSelect = { store.rememberReturn(row.id, card.id, returnTo.rowIndex, cardIdx); onItemSelect(card) },  // R139 / R361
        )
    }
}

/** Phase R177 — the Home "On now" row: each tile is a channel's currently-airing program with its
 *  live elapsed-time progress bar (reuses [Tile]'s existing progressPct rendering). Selecting a tile
 *  tunes that channel directly (opens the live player) — there is no intermediate detail screen.
 *  User request: real channel logos are square, so tiles are SQUARE (not LANDSCAPE) here — with Fit
 *  content scale that now matches the tile's own aspect, a square logo fills it edge to edge with no
 *  letterboxing at all. The "Open TV Guide" entry point used to be a text link in the row header
 *  (dead space-wise and easy to miss); it's now its own leading tile in the track, matching the design
 *  mockup's `lt-guidetile` treatment (`design/ravilo/ravilo-livetv.js` `onNowRow()`). */
/**
 * R259 (FR-R259-2) — the general form of FR-R257-5: whichever row HOLDS FOCUS makes sure its own heading
 * is clear of the app bar once things have settled. Leaving an opened row downwards, the row above gives
 * back its held height AFTER bring-into-view has parked the new row, dragging it under the bar (stue TV
 * 2026-09-17: the *On Now* heading at y = 72 px, bar ends at 120). The correction cannot live in the
 * collapsing row — it scrolls out of the lazy list and is disposed before its delayed work runs (tried,
 * measured, removed) — but the focused row is never disposed. Wrap a row's content in this.
 */
@Composable
private fun HeadingClearOfAppBar(listState: androidx.compose.foundation.lazy.LazyListState, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var hasFocus by remember { mutableStateOf(false) }
    var topPx by remember { mutableStateOf(0f) }
    var footPx by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val appBarHeight = RaviloDimens.appBarHeight   // DEB-3967 — the active header style's, read where it can be
    val screenHeightPx = LocalWindowInfo.current.containerSize.height.toFloat()
    LaunchedEffect(hasFocus) {
        if (!hasFocus) return@LaunchedEffect
        // after the neighbour's collapse (ROW_OPEN_TWEEN_MS + its 60 ms cleanup) and any scroll it caused
        kotlinx.coroutines.delay(RaviloMotion.ROW_OPEN_TWEEN_MS.toLong() + 160L)
        val up = dev.jellystructure.ravilo.ui.focus.focusDetailRowOpenHeadingDelta(
            topPx, footPx, screenHeightPx,
            minTopPx = with(density) { (appBarHeight + 16.dp).toPx() }, footMarginPx = with(density) { 40.dp.toPx() },
        )
        if (up < 0f) runCatching { listState.animateScrollBy(up) }
    }
    val measured = modifier
        .onFocusChanged { hasFocus = it.hasFocus }
        .onGloballyPositioned { c -> topPx = c.positionInWindow().y; footPx = topPx + c.size.height }
    // R337 — a row is its gap and then the row. In a Box the two overlap and the gap is lost: a computer's rows sat on
    // each other (seen on GNOME, 2026-09-30). The TV keeps the Box it has been measured and seen with.
    if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) Column(measured) { content() } else Box(measured) { content() }
}

@Composable
private fun OnNowRow(
    channels: List<LiveTvChannel>,
    store: HomeStore,
    onLiveTvChannelSelect: (LiveTvChannel) -> Unit,
    onOpenLiveTvGuide: () -> Unit,
    rowFocusRequester: FocusRequester? = null,
    returnTo: RowReturn = RowReturn(),
) {
    // DEB-9887 (FR-2) — Back from the guide lands on the tile that opened it.
    val guideFR = remember { FocusRequester() }
    val returnsToGuide = returnTo.restoreItemKey == ON_NOW_GUIDE_KEY
    StaticContentRow(
        title = str("livetv.on_now"),
        items = channels,
        itemKey = { it.channelId },
        urlResolver = { it.logoUrl },
        bringRowHeaderIntoView = false,
        restoreItemKey = returnTo.restoreItemKey.takeUnless { returnsToGuide },  // R139 / R361 — resolved by HomeLoaded
        restoreLeadingFR = guideFR.takeIf { returnsToGuide },
        // Bug fix: consume the restore once it fires — else scrolling this row out of the LazyColumn's
        // composed window and back in re-triggers it and yanks focus back here.
        onRestored = returnTo.onRestored,
        onItemFocused = returnTo.onItemFocused,
        onEmptiedWhileFocused = returnTo.onEmptied,
        keptScroll = store.keptRowScroll("on-now"),   // DEB-5839 (FR-2)
        onScrollKept = { store.keepRowScroll("on-now", it) },
        rowFocusRequester = rowFocusRequester,  // R236 — lands on the leading guide tile by default (first in composition order) via focusRestorer
        // The guide tile is the row's first item, reached via the row-level bridge above.
        leadingItem = {
            LiveTvGuideTile(
                onClick = { store.rememberReturn("on_now", ON_NOW_GUIDE_KEY, returnTo.rowIndex, 0); onOpenLiveTvGuide() },
                focusRequester = guideFR,
            )
        },
        // Design inspiration (design/ravilo/ravilo-livetv.js onNowRow()'s lt-onnow-head): a live-dot
        // beside the title and a "N channels" info line where the old "TV Guide" link used to sit —
        // now that the guide has its own tile, that slot is free for this instead. User request:
        // Ravilo doesn't mention Jellyfin by name anywhere in its own UI (a branding/white-label
        // choice — Jellyfin is jellystructure's own backend detail, not something the viewer-facing
        // app surfaces), so this drops the design mockup's own "· From Jellyfin" suffix.
        titleAccessory = { LiveDot() },
        trailingInfo = str("livetv.channels_from_jellyfin", mapOf("count" to channels.size.toString())),
    ) { chIdx, ch, fr ->
        val program = ch.currentProgram
        val nowMs = remember { kotlin.time.Clock.System.now().toEpochMilliseconds() }
        // DEB-2658 (DEB-2628 FR-6) — a station with no guide keeps its name in the name's place and only *Live radio* takes the
        // programme's, with no time range and no progress bar; a channel keeps R177's text.
        val text = liveTileText(ch, str("radio.live_radio"), str("livetv.no_programs")) { c ->
            c.currentProgram?.let { "${formatGuideTime(it.startMs)}–${formatGuideTime(it.endMs)}" }
        }
        val progress = if (text.showProgress && program != null)
            ((nowMs - program.startMs).toFloat() / (program.endMs - program.startMs).toFloat()).coerceIn(0f, 1f)
        else 0f
        Tile(
            title = text.title,
            subtitle = text.subtitle,
            // User request ("show timestamps on the channels home screen") — the current program's
            // time range, matching the design's `.ptime` line (design/ravilo/ravilo-livetv.css).
            caption = text.caption,
            radioMark = ch.isRadio,   // DEB-2658 (DEB-2628 FR-6) — the broadcast glyph in a dark plate, top-right
            episodeBadge = if (ch.number > 0) ch.number.toString() else null,
            posterUrl = ch.logoUrl,
            variant = TileVariant.SQUARE,
            // Bug fix: Crop (Tile's default, right for photographic posters/backdrops) cut the top off
            // channel logos and let a white logo canvas bleed through the progress track's ~20%-alpha
            // background. Fit shows the whole mark on a neutral card instead — same treatment the TV
            // Guide's channel column and program-details overlay already use for the same logos.
            contentScale = ContentScale.Fit,
            progressPct = progress,
            focusRequester = fr,
            onSelect = { store.rememberReturn("on_now", ch.channelId, returnTo.rowIndex, chIdx); onLiveTvChannelSelect(ch) },
        )
    }
}

/** DEB-9887 (FR-2) — the Open TV Guide tile's key in Home's return rule: a tile of the On Now row that is no channel. */
private const val ON_NOW_GUIDE_KEY = "__guide"

/** A small solid red dot beside the "On Now" title — the same red as the in-player LIVE badge
 *  (LiveTvPlayerScreen.kt), reused here per the design mockup's `.live-dot` (ravilo-livetv.css). */
@Composable
private fun LiveDot() {
    Box(modifier = Modifier.size(8.dp).background(Color(0xFFE0263B), CircleShape))
}

/** The row's leading "Open TV Guide" entry point (see [OnNowRow]'s doc comment) — an icon + kicker +
 *  title + subtitle card, sized to match the SQUARE channel tiles beside it. */
@Composable
private fun LiveTvGuideTile(onClick: () -> Unit, focusRequester: FocusRequester? = null) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val scale by animateFloatAsState(if (focused) RaviloMotion.TILE_FOCUS_SCALE else 1f, label = "guideTileScale")
    val tileShape = remember(colors.tileRadius) { RoundedCornerShape(colors.tileRadius) }
    // DEB-4271 — the focus target is the unscaled 180 dp box and only the card inside grows. Compose's 2-D focus
    // search measures a target's bounds through its graphicsLayer, so a scaled guide tile reached 4 dp above the
    // row and the taller channel tile beside it (title and time line under the square) counted as "below" it:
    // Down moved right instead of leaving the row.
    Box(
        modifier = Modifier
            .width(180.dp).height(180.dp)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onSelect = onClick,
            ),
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(colors.surfaceVariant, tileShape)
            .focusRing(focused, tileShape, colors.focusRing, 2.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.size(40.dp).background(colors.accentGradient, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) { GridGlyph(Color.White, 20.dp) }   // R315 — drawn, not typed
        Spacer(Modifier.height(10.dp))
        Text(
            str("livetv.guide_kicker"), color = colors.textDim, fontSize = 11.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
        )
        Text(
            str("livetv.open_guide"), color = colors.text, fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 2,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            str("livetv.guide_subtitle"), color = colors.textSecondary, fontSize = 12.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
    }
}

// HomeLoadingShell is imported from Shimmer.kt

/**
 * Bug fix: this used to render only text — [onRetry] was accepted but never wired to anything, and
 * there was no way back to the login screen. A device whose locally-cached token no longer matches
 * any server-side record (re-pair, DB reset, "old local storage") could never recover from here
 * short of clearing app data outside the app. Retry re-runs the load; Sign out clears the local
 * session and best-effort revokes it server-side (see [unpairAllSessions]) so the device lands back
 * on the login screen instead of being permanently stuck.
 */
@Composable
internal fun HomeErrorState(
    kind: LoadErrorKind,
    apiClient: TvApiClient,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
    onWatchDownloads: (() -> Unit)? = null,
    onSignedOutOne: () -> Unit = onSignOut,
    onSignedOutEveryone: () -> Unit = onSignOut,
    desktop: Boolean = dev.jellystructure.ravilo.ui.isDesktopPlatform,
) {
    val colors = RaviloTheme.colors
    val scope = rememberCoroutineScope()
    var signOutFocused by rememberFocusVisual()
    // DEB-5835 (FR-2) — Sign out asks first, with the confirmation the client's own menu opens.
    var askSignOut by remember { mutableStateOf(false) }
    val signOutRef = remember { arrayOfNulls<FocusRequester>(1) }
    val handset = dev.jellystructure.ravilo.ui.theme.LocalHandset.current
    // DEB-6460 / DEB-6663 (FR-2) — Cancel and Back put focus back on Sign out, but only once the overlay has left the
    // composition: asked in the same step as closing it, the request lands under the overlay and focus falls to Retry.
    // The effect is keyed on a counter it never writes (DEB-6460 reset its own key, which restarts the effect and can
    // cancel it at the frame wait before it asks), and it keeps asking for a few frames: the platform hands focus to the
    // first focusable (Retry) when the dialog's focused node detaches, on its own schedule, which the Stue TV showed.
    var signOutHasFocus by remember { mutableStateOf(false) }
    var leftSignOutByKey by remember { mutableStateOf(false) }
    var restoreSignOutFocus by remember { mutableIntStateOf(0) }
    val closeAsk: () -> Unit = { askSignOut = false; leftSignOutByKey = false; restoreSignOutFocus++ }
    // DEB-6875 (DEB-5835 FR-2) — the system Back (a phone's gesture or button never reaches Compose as a key) closes the
    // confirm and leaves the page up. Registered after RaviloApp's own handler, so it wins while the confirm is open;
    // without it Back reached the root's exit and the app left to the launcher.
    dev.jellystructure.ravilo.ui.PlatformBackHandler(enabled = askSignOut, onBack = closeAsk)
    LaunchedEffect(restoreSignOutFocus) {
        if (restoreSignOutFocus == 0) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            if (!signOutHasFocus) runCatching { signOutRef[0]?.requestFocus() }
            val now = withFrameNanos { it }
            if (leftSignOutByKey || now - start > RESTORE_FOCUS_WINDOW_NANOS) break
        }
    }
    // R280 (FR-R280-3) — the heading, the sentence and the cause-appropriate action are the shared
    // surface now; Home keeps Sign out as its own second action, because Home is where a viewer with
    // a dead session lands and R237 already treats signing out as Home's case, not every screen's.
    LoadErrorState(
        kind,
        onRetry = onRetry,
        // DEB-5835 (FR-1) — Home's Sign in takes the player's route too, so a dead profile does not stay in the picker.
        onSignIn = LocalReauthRequired.current ?: onSignOut,
        onWatchDownloads = onWatchDownloads,
        offerApps = true,   // DEB-4912 (FR-12) — Apps under Retry while the hook is on
        extraAction = { primaryFR, signOutFR ->
            Box(
                modifier = Modifier
                    .background(colors.surfaceVariant, RoundedCornerShape(8.dp))
                    .focusRing(signOutFocused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp)
                    .dpadFocusable(
                        focusRequester = signOutFR.also { signOutRef[0] = it },
                        onFocused = { signOutFocused = true; signOutHasFocus = true },
                        onBlurred = { signOutFocused = false; signOutHasFocus = false },
                        onUp = { leftSignOutByKey = true; runCatching { primaryFR.requestFocus() } },
                        onSelect = { askSignOut = true },
                    )
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) { Text(str("profile.sign_out"), color = colors.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        },
    )
    if (askSignOut) {
        // The revoke stays best effort (signOutActiveSession / unpairAllSessions), so this works with the server unreachable.
        if (!handset && !desktop) {
            SignOutChoiceOverlay(
                displayName = MultiTokenStore.getActive()?.displayName.orEmpty(),
                onCancel = closeAsk,
                onOnly = { askSignOut = false; scope.launch { signOutActiveSession(apiClient); onSignedOutOne() } },
                onEveryone = { askSignOut = false; scope.launch { unpairAllSessions(apiClient); onSignedOutEveryone() } },
            )
        } else {
            ConfirmOverlay(
                title = str(if (desktop) "profile.signout_title_desk" else "profile.signout_title"),
                description = str("profile.signout_body"),
                confirmLabel = str("profile.signout_confirm"),
                onCancel = closeAsk,
                onConfirm = { askSignOut = false; scope.launch { signOutActiveSession(apiClient); onSignedOutOne() } },
            )
        }
    }
}
