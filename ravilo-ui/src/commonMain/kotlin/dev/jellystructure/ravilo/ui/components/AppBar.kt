package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusPicture
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.focus.notEnteredByRight
import androidx.compose.runtime.withFrameNanos
import dev.jellystructure.ravilo.ui.focus.requestFocusAwaiting
import androidx.compose.ui.platform.testTag
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.Role
import dev.jellystructure.ravilo.ui.focus.pressedLook
import dev.jellystructure.ravilo.ui.focus.rememberPressedBy
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalUserAvatarUrl
import dev.jellystructure.ravilo.ui.LocalUserProfile
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.seams.windowDragArea
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.AppBarGeometry
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * navFR — entry-point FocusRequester; callers focus this to bring focus into the bar.
 *          It is used as the first nav item's focusRequester so requesting it lands
 *          directly on the first item.
 * onDown — called when D-pad DOWN is pressed from any nav item; typically returns
 *           focus to the screen's hero/content area.
 */
@Composable
fun AppBar(
    navItems: List<String>? = null,
    activeNav: Int = 0,
    onNavSelect: (Int) -> Unit = {},
    navFR: FocusRequester = remember { FocusRequester() },
    onDown: () -> Unit = {},
    onProfile: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    scrolled: Boolean = false,
    // DEB-4270 (FR-15) — the page is past 24 dp ([rememberBarCollapsed]); the bar collapses when this holds and focus is
    // not inside it. Ignored off a TV platform. A page with no scroll position of its own leaves it false: Standard always.
    collapsed: Boolean = false,
    // R250 (FR-R250-3) — fully opaque to whatever scrolls under it while J's backdrop is showing: a
    // rail lit by the backdrop used to show through the 0.95 surface as clutter behind the nav.
    opaque: Boolean = false,
    title: String? = null,   // R136: page context (e.g. channel name) shown after the brand lockup
    /**
     * R267 (FR-R267-2) — the one slot in the handset top row that belongs to a **page**: today the
     * Library type dropdown, and nothing else. It is deliberately a slot and not a growing list of
     * optional controls: the whole difference between this and a permanent *Kategorier* button is
     * that it is **empty on every page that does not own it**, so it can never become a home for
     * controls with nowhere else to live.
     *
     * Ignored when [LocalHandset] is false — the TV and the web app keep the single row.
     */
    handsetTopSlot: (@Composable () -> Unit)? = null,
    /** R321 (FR-R321-4, J3) — a mark beside the brand on a handset: music mode's note, the one always-visible sign of
     *  which mode the phone is in. Null everywhere else. */
    brandBadge: (@Composable () -> Unit)? = null,
    /** R364 (FR-R364-3) / R365 (FR-R365-5) — the avatar's requester, so a page can put focus on the control it was
     *  opened from (My List and Settings come from the profile menu) instead of the active tab. Null = the bar's own. */
    avatarFocusRequester: FocusRequester? = null,
    /** DEB-9812 (FR-3) — Search's requester, so a search page can move focus from its field Up to the bar's Search.
     *  Null = the bar's own. */
    searchFocusRequester: FocusRequester? = null,
    /** DEB-9791 (R337, FR-R337-5) — on a computer, a page whose ground is its own picture (the Playing page) has the
     *  bar see-through on Linux, so no solid strip crosses it. Ignored off the desktop layout; the Mac's is already so. */
    seeThrough: Boolean = false,
    /** DEB-9887 (FR-3, FR-4) — false on the bar of a loading shell: the loaded page's bar replaces it, so the one-shot
     *  return to the avatar or to Search waits for the bar that stays and is spent there, once. */
    takesReturn: Boolean = true,
    modifier: Modifier = Modifier,
) {
    // R337 (FR-R337-5, dev review 5) — on the desktop the page's top bar is the platform's toolbar: the sidebar or rail
    // holds the pages, the search and the viewer, so every screen's AppBar call stays as it is.
    if (dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily.current == dev.jellystructure.ravilo.ui.theme.LayoutFamily.DESKTOP) {
        DesktopToolbar(title = title, solid = opaque || scrolled, seeThrough = seeThrough, modifier = modifier)
        return
    }
    val colors = RaviloTheme.colors
    val sora = Sora
    val spaceGrotesk = SpaceGrotesk
    val ownAvatarFR = remember { FocusRequester() }
    val avatarFR = avatarFocusRequester ?: ownAvatarFR
    // R365 (FR-R365-5) — Back from a page the profile menu opened (Settings, My List, Your profile): the page underneath
    // gets its focus back on the avatar, not on its own default (the active tab). One shot, consumed here; it waits two
    // frames so the page's own arrival focus has run first. A TV/remote affair: a phone draws no focus (R298).
    val avatarReturn = LocalAvatarReturn.current
    if (takesReturn && avatarReturn != null && onProfile != null && !LocalHandset.current) {
        LaunchedEffect(avatarReturn) {
            withFrameNanos { }
            withFrameNanos { }
            avatarFR.requestFocusAwaiting()
            avatarReturn()
        }
    }
    val ownSearchFR = remember { FocusRequester() }
    val searchFR = searchFocusRequester ?: ownSearchFR
    // DEB-9887 (FR-3) — Back from the Search page the bar's Search opened: the same one shot, onto the bar's Search.
    val searchReturn = LocalSearchReturn.current
    if (takesReturn && searchReturn != null && onSearch != null && !LocalHandset.current) {
        LaunchedEffect(searchReturn) {
            withFrameNanos { }
            withFrameNanos { }
            searchFR.requestFocusAwaiting()
            searchReturn()
        }
    }
    // R52: Search is no longer a nav tab — it lives as the magnifier icon in the right cluster.
    val items = navItems ?: listOf(
        str("nav.home"), str("nav.movies"), str("nav.series"), str("nav.my_list"),
    )
    // R352 (FR-R352-3) — the vignette follows the theme: black on a dark one (unchanged), the page's own colour on a
    // light one. A fixed black drew a grey band across Daylight's top bar.
    val light = colors.isLight
    val pageColor = colors.background
    val barGradient = remember(light, pageColor) {
        Brush.verticalGradient(
            0f to (if (light) pageColor.copy(alpha = 0.55f) else Color(0x8C000000)),
            1f to Color.Transparent,
        )
    }
    // R62: animate from transparent (hero mode) to solid surface (scrolled mode)
    val solidBg by animateColorAsState(
        targetValue = when {
            opaque -> colors.surface
            scrolled -> colors.surface.copy(alpha = appBarScrolledSurfaceAlpha(isTvPlatform))
            else -> Color.Transparent
        },
        animationSpec = tween(180),
        label = "appBarBg",
    )

    // R67: place navFR at the activeNav slot so that callers calling navFR.requestFocus() land on
    // the currently active tab instead of always landing on item 0 (Home).
    val innerFRs = remember(items.size) { List(items.size) { FocusRequester() } }
    val allFRs: List<FocusRequester> = remember(navFR, innerFRs, activeNav) {
        innerFRs.mapIndexed { i, fr -> if (i == activeNav.coerceIn(0, innerFRs.lastIndex)) navFR else fr }
    }
    var focusedIdx by remember { mutableIntStateOf(-1) }
    val focusVisible = dev.jellystructure.ravilo.ui.focus.LocalFocusVisible.current
    // R380 (FR-R380-6) — the TV's now-playing pill, between the tabs and Search, while the TV plays music.
    val openNowPlaying = dev.jellystructure.ravilo.ui.music.LocalOpenTvNowPlaying.current
    val musicNow by dev.jellystructure.ravilo.ui.music.MusicEngine.state.collectAsState()
    val pillShown = openNowPlaying != null && musicNow.active
    val pillFR = remember { FocusRequester() }
    var pillFocused by remember { mutableStateOf(false) }
    // DEB-4912 (FR-10) — Apps, between the last tab (or the now-playing pill) and Search, only while the TV's home-screen hook is on. The frame provides the
    // action; null draws nothing and the focus walk skips it.
    val onApps = LocalOpenApps.current
    val appsFR = remember { FocusRequester() }

    // Bug fix: on a narrow/portrait screen the nav items + search + clock + avatar don't all fit and
    // used to just clip off the edge. horizontalScroll can't coexist with the weight(1f) spacer below
    // (it needs a bounded width to compute leftover space; a scrollable Row gives unbounded width) —
    // so compact mode drops the flexible spacer and scrolls instead. Wide (TV/desktop) is untouched:
    // no scroll, same weight-based layout as before.
    val compact = LocalCompact.current
    val navScrollState = rememberScrollState()
    // R267 (FR-R267-1) — the handset layout, gated on R256's platform-class seam. Not a width
    // breakpoint: a phone in landscape is still a phone, and a narrow `ravilo-web` window is not one.
    // When false, everything below is exactly what shipped.
    val handset = LocalHandset.current
    // DEB-4270 (FR-15/FR-17) — the TV bar's numbers, Standard at the top and Slim once collapsed, one fraction between.
    // Read here and nowhere above the bar; the handset row below keeps its own.
    var barFocused by remember { mutableStateOf(false) }
    val collapse by animateFloatAsState(
        targetValue = if (appBarCollapsedTarget(isTvPlatform, collapsed, barFocused)) 1f else 0f,
        animationSpec = tween(180),
        label = "appBarCollapse",
    )
    val g = AppBarGeometry.lerp(AppBarGeometry.Standard, AppBarGeometry.Slim, collapse)

    CompositionLocalProvider(LocalAppBarGeometry provides g) {
    Box(
        modifier = modifier
            .onFocusChanged { barFocused = it.hasFocus }
            .fillMaxWidth()
            .height(g.height)
            .background(solidBg)         // R62: solid layer (transparent when at top)
            .background(barGradient),    // gradient vignette on top
    ) {
        if (handset) {
            // R267 (FR-R267-2) — brand · the page's own control if it has one · cast. Nothing else:
            // search and the profile are bottom-bar items now (FR-R267-5), there is no page-context
            // text, and there is no clock (FR-R267-3 — the platform draws one in the status bar
            // directly above this, and a second one 40 px below it is furniture).
            //
            // No horizontal scroll here either. `LocalCompact`'s scroll was the defect this phase was
            // written against: it "fixes" a crowded bar by letting the brand, the cast button and the
            // avatar slide off-screen at rest.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = raviloHPad).matchParentSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // DEB-6526 (FR-2, FR-3, FR-4, FR-5) — the frame's brand action; never focusable, the bar's full height as its target.
                val brandHome = LocalBrandHome.current
                val phoneSource = remember { MutableInteractionSource() }
                val phonePressed = rememberPressedBy(phoneSource)
                Row(
                    modifier = Modifier.fillMaxHeight()
                        .then(if (brandHome != null) Modifier.pressedLook(phonePressed).focusProperties { canFocus = false }
                            .clickable(interactionSource = phoneSource, indication = null, onClickLabel = str("nav.home"), role = Role.Button) { brandHome() } else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BrandMark(size = 26.dp)
                    Text(
                        text = "Ravilo",
                        color = colors.text,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = spaceGrotesk,
                        letterSpacing = (-1).sp,
                    )
                    brandBadge?.invoke()
                }
                Box(modifier = Modifier.weight(1f))
                handsetTopSlot?.invoke()
                // FR-R267-4 — present or absent, never a gap. CastButton renders nothing when
                // Chromecast is not set up or the platform has no sender, and the spacing closes up.
                CastButton()
            }
            return@Box
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = raviloHPad)
                .matchParentSize()
                .then(if (compact) Modifier.horizontalScroll(navScrollState) else Modifier)
                .notEnteredByRight(),   // DEB-9885 (FR-1) — Right from the page below never lands in the bar
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(g.itemGap),   // R52: denser (was 28); DEB-3967 — 14 dp on Slim
        ) {
            // Brand lockup (R51): gradient jellyfish mark + ink wordmark (not accent-purple text).
            // DEB-6526 (FR-1, FR-3, FR-4) — a click runs the Home tab's callback. Never focusable: a D-pad, Tab or arrow
            // key never stops here, so it is `clickable` with `canFocus = false`, not `dpadFocusable`.
            val brandSource = remember { MutableInteractionSource() }
            val brandPressed = rememberPressedBy(brandSource)
            Row(
                modifier = (if (isTvPlatform) Modifier else Modifier.pressedLook(brandPressed))
                    .handCursor()
                    .focusProperties { canFocus = false }
                    .clickable(
                        interactionSource = brandSource,
                        indication = null,
                        onClickLabel = str("nav.home"),
                        role = Role.Button,
                    ) { onNavSelect(0) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(g.brandGap),
            ) {
                BrandMark(size = g.brandMark)
                Text(
                    text = "Ravilo",
                    color = colors.text,
                    fontSize = g.wordmark,
                    fontWeight = FontWeight.Bold,
                    fontFamily = spaceGrotesk,
                    letterSpacing = g.wordmarkTracking,
                )
            }

            // R136: page context (channel / collection name). Wide: it sits in the flexible slot after the tabs, so it
            // never moves them — the tabs are where the viewer pressed Left to find them on every other page (DEB-4288).
            // Compact has no flexible slot (the row scrolls), so there it stays between the brand and the tabs.
            if (title != null && compact) PageContextLabel(title)

            items.forEachIndexed { i, label ->
                // DEB-7882 (FR-R298-2) — the tab's pill and inverted label are focus paint: drawn only where focus is.
                val isFocused = focusedIdx == i && focusVisible
                val isActive  = i == activeNav

                val bgColor by animateColorAsState(
                    targetValue = if (isFocused) colors.text else Color.Transparent,
                    animationSpec = tween(120),
                    label = "navBg$i",
                )
                val textColor by animateColorAsState(
                    targetValue = when {
                        isFocused -> colors.background
                        isActive  -> colors.text
                        else      -> colors.textSecondary
                    },
                    animationSpec = tween(120),
                    label = "navText$i",
                )

                // DEB-11328 (FR-3) — on the TV a tab is FR-1's white face: the open one is the `text` SemiBold word with a 3 dp `accent` bar, and in focus the
                // word and the bar are `faceInk`, grown 1.05 with nothing outside the face.
                val tv = LocalLayoutFamily.current == LayoutFamily.TV
                val tabFace = rememberFocusFace(tv && isFocused, RoundedCornerShape(g.navCorner), Color.Transparent, colors.focusRing, GROW_CONTROL)
                val tabFocus = Modifier
                        .onFocusChanged { state ->
                            focusedIdx = if (state.isFocused) i
                                         else if (focusedIdx == i) -1
                                         else focusedIdx
                        }
                        .then(if (tv) Modifier else Modifier.background(bgColor, RoundedCornerShape(g.navCorner)))
                        .padding(horizontal = g.navPadH, vertical = g.navPadV)  // R52: compacter (was 14×6)
                        .dpadFocusable(
                            focusRequester = allFRs[i],
                            onFocused  = { focusedIdx = i },
                            onLeft     = { if (i > 0) allFRs[i - 1].requestFocus() },
                            onRight    = {
                                // R52: rightmost nav item → search icon → avatar.
                                if (i < items.lastIndex) allFRs[i + 1].requestFocus()
                                else if (pillShown) pillFR.requestFocus()
                                else if (onApps != null) appsFR.requestFocus()
                                else if (onSearch != null) searchFR.requestFocus()
                                else if (onProfile != null) avatarFR.requestFocus()
                            },
                            onDown     = onDown,
                            onSelect   = { onNavSelect(i) },
                        )
                        .testTag(appBarTabTag(i))
                if (tv) Box(tabFace.modifier.then(tabFocus)) { TabFaceContent(tabFace, label, isActive, colors, g.navType, sora, if (isActive) APP_BAR_TAB_BAR_TAG else null, FontWeight.Normal) }
                else Text(
                    text = label,
                    color = textColor,
                    fontSize = g.navType,                               // R52: compacter (was 16)
                    fontWeight = if (isFocused || isActive) FontWeight.SemiBold else FontWeight.Normal,
                    fontFamily = sora,
                    modifier = tabFocus,
                )
            }

            // Wide: push the right cluster to the far edge. Compact: no bounded width to weight
            // against (see above) — the Row's own spacedBy(g.itemGap) gap is enough; items just scroll.
            if (!compact) Box(modifier = Modifier.weight(1f)) { if (title != null) PageContextLabel(title) }
            // R245 (FR-R245-1) — the cast button, present only when the server says Chromecast is set up
            // and this platform has a sender (CastButton renders nothing otherwise — never greyed).
            CastButton()
            if (pillShown && openNowPlaying != null) {
                dev.jellystructure.ravilo.ui.music.TvMusicPill(
                    focused = pillFocused,
                    modifier = Modifier
                        .onFocusChanged { pillFocused = it.isFocused }
                        .dpadFocusable(
                            focusRequester = pillFR,
                            onFocused = { pillFocused = true },
                            onLeft = { allFRs.last().requestFocus() },
                            onRight = { if (onApps != null) appsFR.requestFocus() else if (onSearch != null) searchFR.requestFocus() else if (onProfile != null) avatarFR.requestFocus() },
                            onDown = onDown,
                            onSelect = openNowPlaying,
                        ),
                )
            }
            if (onApps != null) {
                AppsPill(
                    focusRequester = appsFR,
                    onLeft = { if (pillShown) pillFR.requestFocus() else allFRs.last().requestFocus() },
                    onRight = { if (onSearch != null) searchFR.requestFocus() else if (onProfile != null) avatarFR.requestFocus() },
                    onDown = onDown,
                    onSelect = onApps,
                )
            }
            // R52 right cluster: search icon · clock · avatar (gaps from the Row's spacedBy).
            if (onSearch != null) {
                SearchIcon(
                    focusRequester = searchFR,
                    onLeft = { if (onApps != null) appsFR.requestFocus() else if (pillShown) pillFR.requestFocus() else allFRs.last().requestFocus() },
                    onRight = { if (onProfile != null) avatarFR.requestFocus() },
                    onDown = onDown,
                    onSelect = onSearch,
                )
            }
            ClockDisplay()
            if (onProfile != null) {
                ProfileAvatar(
                    focusRequester = avatarFR,
                    onLeft = { if (onSearch != null) searchFR.requestFocus() else if (onApps != null) appsFR.requestFocus() else if (pillShown) pillFR.requestFocus() else allFRs.last().requestFocus() },
                    onDown = onDown,
                    onSelect = onProfile,
                )
            }
        }

        // Bug fix: a discoverable hint that there's more to scroll to — gesture-only horizontalScroll
        // has no visible affordance on its own. Only rendered when content actually overflows
        // (maxValue > 0); a wide screen where everything fits shows nothing, same as before this fix.
        if (compact && navScrollState.maxValue > 0) {
            NavScrollIndicator(navScrollState, Modifier.align(Alignment.BottomCenter))
        }
    }
    }
}

/**
 * DEB-4270 (FR-17) — the geometry the bar is drawing right now, for the parts of it that live in their own composables
 * (the avatar, the search circle, the clock, the Apps pill). Provided by [AppBar] and read nowhere else.
 */
internal val LocalAppBarGeometry = compositionLocalOf { AppBarGeometry.Standard }

/** DEB-4270 (FR-15) — how far a page scrolls before the bar collapses: the gap every page leaves under the Standard bar. */
internal val BAR_COLLAPSE_AFTER = 24.dp

/** DEB-4270 (FR-15) — whether a list or grid is past [thresholdPx]: an item has scrolled off, or the first has moved more. */
internal fun pastCollapseLine(firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int, thresholdPx: Float): Boolean =
    firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > thresholdPx

/** DEB-10672 (FR-19) — the scrolled bar's surface: fully opaque on a TV platform, R62's 0.95 everywhere else. */
internal fun appBarScrolledSurfaceAlpha(tvPlatform: Boolean): Float = if (tvPlatform) 1f else 0.95f

/** DEB-4270 (FR-15) — the bar is collapsed only on a TV platform, with the page past the line and focus outside the bar. */
internal fun appBarCollapsedTarget(tvPlatform: Boolean, pageScrolled: Boolean, barHasFocus: Boolean): Boolean =
    tvPlatform && pageScrolled && !barHasFocus

/**
 * DEB-4270 (FR-15, FR-18) — a page's own "past 24 dp" for its [AppBar]: a boolean `derivedStateOf`, so the page
 * recomposes when the line is crossed and not on every scroll frame. R62's `scrolled` keeps its own predicate.
 */
@Composable
fun rememberBarCollapsed(list: LazyListState): State<Boolean> {
    val px = with(LocalDensity.current) { BAR_COLLAPSE_AFTER.toPx() }
    return remember(list, px) { derivedStateOf { pastCollapseLine(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, px) } }
}

/** The grid form of [rememberBarCollapsed] (Movies / Series / My List). */
@Composable
fun rememberBarCollapsed(grid: LazyGridState): State<Boolean> {
    val px = with(LocalDensity.current) { BAR_COLLAPSE_AFTER.toPx() }
    return remember(grid, px) { derivedStateOf { pastCollapseLine(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset, px) } }
}

/** The [ScrollState] form of [rememberBarCollapsed] (Coming Soon's detail page and the request page, DEB-9828 FR-9). */
@Composable
fun rememberBarCollapsed(scroll: ScrollState): State<Boolean> {
    val px = with(LocalDensity.current) { BAR_COLLAPSE_AFTER.toPx() }
    return remember(scroll, px) { derivedStateOf { pastCollapseLine(0, scroll.value, px) } }
}

/** R136 — `· {name}`, the page the bar is over (a channel, a collection). One line, ellipsised when the slot is short. */
@Composable
internal fun PageContextLabel(title: String) {
    Text(
        text = "· $title",
        color = RaviloTheme.colors.textSecondary,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = Sora,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** R337 — whether this page has somewhere to go back to (the stack is deeper than one), provided by the frame.
 *  DEB-9899 — not a static local, and nor is [LocalDesktopForward]: both change the moment a page is pushed or popped, and a
 *  static local that changes recomposes everything under it — the whole of the page that is leaving, in the first frame of
 *  every open and every Back, on platforms where nothing reads them. */
val LocalDesktopBack = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }
/** R337 — the page's name for GNOME's header bar (the sidebar's own name for it), when the page does not give one. */
val LocalDesktopTitle = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }
/** R337 — room at the toolbar's start for the Mac's traffic lights when no sidebar is there to hold them. */
val LocalDesktopChromeStart = androidx.compose.runtime.staticCompositionLocalOf { 0.dp }

/** R337 — the page Back left, for the toolbar's Forward; null when there is none. */
val LocalDesktopForward = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

/**
 * DEB-9791 (R337, FR-R337-7) — the desktop toolbar's height: 52 dp on the Mac, 46 dp on Linux. The one place it is
 * read, so [DesktopToolbar] and a page that starts below it (the Playing page) cannot drift apart.
 */
fun desktopToolbarHeight(mac: Boolean = dev.jellystructure.ravilo.ui.isMacPlatform): Dp = if (mac) 52.dp else 46.dp

/**
 * R337 (FR-R337-5) — the desktop's toolbar over a page (`.mtb` / `.ghb` in `design/ravilo/desktop-directions.css`).
 * **macOS:** 52 dp, transparent, a glass pill with Back and Forward at its start and *Play on…* in a glass pill at its
 * end, laid over the page's hero; empty toolbar moves the window, as a title bar does. **GNOME:** the content's header
 * bar (46 dp), a flat Back, the page's title centred, the close button on the right (drawn by the window frame).
 * Solid once the page scrolls under it.
 */
@Composable
private fun DesktopToolbar(title: String?, solid: Boolean, seeThrough: Boolean, modifier: Modifier) {
    val colors = RaviloTheme.colors
    val mac = dev.jellystructure.ravilo.ui.isMacPlatform
    val back = LocalDesktopBack.current
    val forward = LocalDesktopForward.current
    // The Mac's toolbar floats over the page (a hero runs up under it) and turns solid once the page scrolls. GNOME's
    // is a header bar (`.ghb`): always there, the page's colour, the page's name in the middle — the page starts under it.
    val bg by animateColorAsState(if (!mac) (if (seeThrough) Color.Transparent else colors.background) else if (solid) colors.background.copy(alpha = 0.94f) else Color.Transparent, tween(180), label = "deskBar")
    val shownTitle = title ?: LocalDesktopTitle.current
    Box(modifier.fillMaxWidth().height(desktopToolbarHeight(mac)).background(bg).windowDragArea()) {
        Row(
            Modifier.matchParentSize().padding(start = (if (mac) 14.dp else 6.dp) + LocalDesktopChromeStart.current, end = if (mac) 14.dp else dev.jellystructure.ravilo.ui.seams.windowControlsWidth(false).let { if (it > 0.dp) it + 20.dp else 8.dp }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (mac) 8.dp else 6.dp),
        ) {
            val backLabel = str("action.back")
            val forwardLabel = str("desk.forward")
            if (mac) {
                // `.gl.two` — one glass pill, two chevrons; each is dimmed until there is a page that way.
                Row(Modifier.height(32.dp).deskGlass(RoundedCornerShape(16.dp)).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 26.dp, height = 32.dp).then(if (back != null) Modifier.handCursor() else Modifier).clickable(enabled = back != null, interactionSource = remember { MutableInteractionSource() }, indication = null) { back?.invoke() }
                        .semantics { contentDescription = backLabel }, contentAlignment = Alignment.Center) {
                        DeskIcon(DeskIcon.BACK, colors.text.copy(alpha = if (back != null) 1f else 0.4f), 16.dp)
                    }
                    Box(Modifier.size(width = 26.dp, height = 32.dp).then(if (forward != null) Modifier.handCursor() else Modifier).clickable(enabled = forward != null, interactionSource = remember { MutableInteractionSource() }, indication = null) { forward?.invoke() }
                        .semantics { contentDescription = forwardLabel }, contentAlignment = Alignment.Center) {
                        DeskIcon(DeskIcon.FORWARD, colors.text.copy(alpha = if (forward != null) 1f else 0.4f), 16.dp)
                    }
                }
            } else if (back != null) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)).handCursor().clickable(onClick = back).semantics { contentDescription = backLabel }, contentAlignment = Alignment.Center) {
                    DeskIcon(DeskIcon.BACK, colors.text, 18.dp)
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            DeskCastButton()
        }
        // `.ghb.center .tt` — the title sits in the middle of the bar, whatever is on either side of it.
        if (!mac && shownTitle != null) Text(shownTitle, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            fontFamily = dev.jellystructure.ravilo.ui.theme.SystemUiFont, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 96.dp).testTag("desk-toolbar-title"))
    }
}

/** The Mac's glass, drawn: a translucent fill and a hairline (`.gl`). Nothing is blurred — Skia's backdrop blur costs a layer per button. */
@Composable
fun Modifier.deskGlass(shape: androidx.compose.ui.graphics.Shape): Modifier {
    val colors = RaviloTheme.colors
    val fill = if (colors.isLight) Color.White.copy(alpha = 0.72f) else colors.surface.copy(alpha = 0.62f)
    return clip(shape).background(fill).border(1.dp, colors.fg.copy(alpha = 0.12f), shape)
}

/** R337 — *Play on…* in the desktop toolbar: a glass pill on the Mac, a flat button on GNOME; absent where nothing can be cast to. */
@Composable
private fun DeskCastButton() {
    val musicMode = LocalMusicMode.current
    // R360 (FR-R360-6, dev review item 7) — the shared rule, not the capability alone.
    val cast = LocalCast.current
    if (!rememberCastIconShown(cast, musicMode) || cast == null) return
    val colors = RaviloTheme.colors
    val mac = dev.jellystructure.ravilo.ui.isMacPlatform
    val link by cast.sender.link.collectAsState()
    val label = str("cast.sheet_music")
    val tint = if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.NONE) colors.text else colors.accentSecondary
    val shape = if (mac) RoundedCornerShape(16.dp) else RoundedCornerShape(6.dp)
    Box(
        (if (mac) Modifier.size(width = 46.dp, height = 32.dp).deskGlass(shape) else Modifier.size(34.dp).clip(shape))
            .handCursor().clickable { cast.openSheet(null, music = musicMode) }.semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        DeskIcon(DeskIcon.CAST, tint, if (mac) 16.dp else 18.dp)
        SessionCountBadge(Modifier.align(Alignment.TopEnd))   // R368 (FR-R368-7) — sessions elsewhere
    }
}

@Composable
private fun NavScrollIndicator(scrollState: ScrollState, modifier: Modifier = Modifier) {
    val colors = RaviloTheme.colors
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = raviloHPad, vertical = 3.dp)
            .height(3.dp),
    ) {
        val viewport = scrollState.viewportSize.toFloat()
        val totalContent = viewport + scrollState.maxValue.toFloat()
        val thumbFraction = if (totalContent > 0f) (viewport / totalContent).coerceIn(0.12f, 1f) else 1f
        val scrollFraction = if (scrollState.maxValue > 0) scrollState.value.toFloat() / scrollState.maxValue.toFloat() else 0f
        val thumbOffset = maxWidth * (1 - thumbFraction) * scrollFraction

        Box(Modifier.fillMaxSize().background(colors.textSecondary.copy(alpha = 0.15f), RoundedCornerShape(2.dp)))
        Box(
            Modifier
                .fillMaxWidth(thumbFraction)
                .fillMaxHeight()
                .offset(x = thumbOffset)
                .background(colors.textSecondary.copy(alpha = 0.5f), RoundedCornerShape(2.dp)),
        )
    }
}

@Composable
private fun ProfileAvatar(
    focusRequester: FocusRequester,
    onLeft: () -> Unit,
    onDown: () -> Unit,
    onSelect: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val g = LocalAppBarGeometry.current
    var focused by rememberFocusVisual()
    val avatarUrl = LocalUserAvatarUrl.current
    val profile = LocalUserProfile.current
    // DEB-11329 (FR-7) — the avatar is a picture with no label: in focus it grows 1.05 and draws one 3 dp line in the ring colour inside its 40 dp circle.
    // The outset ring (bar spec FR-11) is gone: nothing is drawn outside the circle.
    val picture = rememberFocusPicture(focused, CircleShape, colors.focusRing, GROW_CONTROL)
    Box(
        modifier = Modifier
            .size(g.circle)
            .then(picture.modifier)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onLeft = onLeft,
                onDown = onDown,
                onSelect = onSelect,
            )
            .testTag(APP_BAR_AVATAR_TAG),
        contentAlignment = Alignment.Center,
    ) {
        // DEB-2597 (FR-2) — focus shows the ring only; the face keeps the viewer's own colour.
        ProfileFace(profile.userId, profile.displayName, avatarUrl, g.circle)
        // DEB-1501 (FR-2) — the web's avatar button: an unread support reply, read from the server and never counted here.
        // DEB-5851 (FR-6) — and on the TV, a newer Ravilo: until Settings has been opened once for that release. Drawn only.
        if (dev.jellystructure.ravilo.ui.support.supportUnreadShows() || (dev.jellystructure.ravilo.ui.isTvPlatform && clientUpdateDotShows(UpdateSurface.TvSettings))) {
            UpdateDot(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp), size = 10.dp, ring = colors.background)
        }
    }
}

/**
 * R52 — the right-cluster search affordance: a 40 dp circle with a drawn magnifier glyph
 * (`design/ravilo/ravilo.css` `.search-ic`: circle r7 + 16.5,16.5→21,21 handle). Inverts on focus like
 * the avatar; `onSelect` opens the Search screen.
 */
@Composable
private fun SearchIcon(
    focusRequester: FocusRequester,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onDown: () -> Unit,
    onSelect: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val g = LocalAppBarGeometry.current
    var focused by rememberFocusVisual()
    // DEB-11328 (FR-3) — on the TV the round Search button is FR-1's white disc with its glyph `faceInk`, nothing outside the circle. The outset ring
    // (DEB-3967) and the accent disc are the other layouts'.
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val face = rememberFocusFace(tv && focused, CircleShape, Color.Transparent, colors.focusRing, GROW_CONTROL)
    Box(
        modifier = Modifier
            .size(g.circle)
            .then(if (tv) face.modifier else Modifier
                .background(if (focused) colors.accent else Color.Transparent, CircleShape)
                .focusRing(focused, CircleShape, colors.focusRing, 2.dp, outset = BAR_RING_OUTSET, over = false))
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onLeft = onLeft,
                onRight = onRight,
                onDown = onDown,
                onSelect = onSelect,
            )
            .testTag(APP_BAR_SEARCH_TAG),
        contentAlignment = Alignment.Center,
    ) {
        val glyph = if (tv) colors.text else if (focused) colors.onAccent else colors.text
        Canvas(modifier = Modifier.size(g.searchGlyph).then(if (tv) face.inkedBy(colors.text, colors.faceInk) else Modifier)) {
            val s = size.minDimension / 24f          // glyph authored in a 24×24 viewBox
            drawCircle(
                color = glyph,
                radius = 7f * s,
                center = Offset(11f * s, 11f * s),
                style = Stroke(width = 2f * s, cap = StrokeCap.Round),
            )
            drawLine(
                color = glyph,
                start = Offset(16.5f * s, 16.5f * s),
                end = Offset(21f * s, 21f * s),
                strokeWidth = 2f * s,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun ClockDisplay() {
    // R267 (FR-R267-3) — never on a handset. The handset row does not call this, but the guard lives
    // here too so a future call site cannot reintroduce a second clock 40 px under the platform's own.
    // On a TV it is the only clock in the room, so nothing changes there.
    if (LocalHandset.current) return
    val colors = RaviloTheme.colors
    val sora = Sora
    val g = LocalAppBarGeometry.current
    var timeStr by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
            timeStr = "${now.hour.toString().padStart(2, '0')}:${now.minute.toString().padStart(2, '0')}"
            delay(30_000L)
        }
    }

    Text(
        text = timeStr,
        color = colors.textSecondary,
        fontSize = g.clock,
        fontFamily = sora,
        textAlign = TextAlign.End,
    )
}

/**
 * DEB-3967 (FR-11) — the search and avatar circles' focus ring: its 2 dp stroke held 2 dp clear of the fill (the outer
 * edge 4 dp out), as `RaviloButton` holds its own. Flush against the accent fill the ring (`#8e82ff` on `#7b6ef0`) was a
 * 4 % difference nobody could see from the sofa. Both bars.
 */
internal val BAR_RING_OUTSET = 4.dp

/** R364 / R365 — the app bar's avatar, by tag for the focus tests. */
const val APP_BAR_AVATAR_TAG = "app-bar-avatar"

/** DEB-9825 — the bar's Search circle and its section tabs by tag: the start-up profile's journey steers the bar by them. */
const val APP_BAR_SEARCH_TAG = "app-bar-search"

/** DEB-11328 (FR-3) — the TV's open tab's 3 dp bar. */
const val APP_BAR_TAB_BAR_TAG = "app-bar-tab-bar"
fun appBarTabTag(index: Int) = "app-bar-tab-$index"

/**
 * R365 (FR-R365-5) — provided by the app frame to the page the profile menu was opened from, once that page is on top
 * again: a one-shot "put focus back on the avatar", consumed (called) by the page's [AppBar]. Null everywhere else.
 */
val LocalAvatarReturn = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

/**
 * DEB-9887 (FR-3) — the same for the bar's Search: provided to the page the bar's Search was pressed on, once that page
 * is on top again. Null everywhere else.
 */
val LocalSearchReturn = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }
