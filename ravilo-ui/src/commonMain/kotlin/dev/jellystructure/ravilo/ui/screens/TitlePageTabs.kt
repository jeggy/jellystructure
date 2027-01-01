package dev.jellystructure.ravilo.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.jellystructure.ravilo.ui.components.ChevronGlyph
import dev.jellystructure.ravilo.ui.components.DetailHeroScrims
import dev.jellystructure.ravilo.ui.components.GlyphDirection
import dev.jellystructure.ravilo.ui.components.HeroPictureLayer
import dev.jellystructure.ravilo.ui.components.HeroTextBlock
import dev.jellystructure.ravilo.ui.components.heroTextBlock
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.components.rememberRowLook
import dev.jellystructure.ravilo.ui.focus.playerBackGesture
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.focus.requestFocusRetrying
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.isWebPlatform
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.painterResource

/*
 * DEB-9839 (DEB-10103) — the film and series page on the TV and the computer: a lean hero, then tabs, one tab's content
 * at a time. The phone's page (LayoutFamily.PHONE) is the old one and is not drawn from here.
 */

/** Whether this layout draws the tabs page: every layout but the phone's (a handset is the phone whatever the family says). */
@Composable
internal fun drawsTitleTabs(): Boolean = LocalLayoutFamily.current != LayoutFamily.PHONE && !dev.jellystructure.ravilo.ui.theme.LocalHandset.current

/** FR-5 — the four tabs. Their order on the page is [titleTabs]'s (FR-23), not this enum's. */
internal enum class TitleTab(val labelKey: String) {
    EPISODES("detail.episodes"),
    RELATED("section.related"),
    CAST("detail.cast"),
    DETAILS("detail.details"),
    EXTRAS("xt.tab"),   // DEB-11525 (DEB-11501 FR-7)
    COLLECTION("detail.collection"),   // DEB-11815 (DEB-11800 FR-4) — its word is plural with two collections: [titleTabWord]
}

/**
 * FR-13 — whether the page takes the TV's shape (the folding hero, More opening above its row). Ravilo Web is in [LayoutFamily.TV] for
 * layout, but it is a pointer: it never folds and its menus open below the control, like the desktop's.
 */
internal fun titlePageIsTenFoot(family: LayoutFamily, isWeb: Boolean): Boolean = family == LayoutFamily.TV && !isWeb

/**
 * FR-5, FR-23 — a tab with nothing in it is not drawn; *Episodes* is always drawn on a series, and a film with no tab has no row. The order is
 * *Episodes · Details · Extras · Cast & Crew · Collection · More Like This* (a film starts at *Details*), on the phone too.
 */
internal fun titleTabs(series: Boolean, hasRelated: Boolean, hasCast: Boolean, hasDetails: Boolean, hasExtras: Boolean = false, hasCollection: Boolean = false): List<TitleTab> = buildList {
    if (series) add(TitleTab.EPISODES)
    if (hasDetails) add(TitleTab.DETAILS)
    if (hasExtras) add(TitleTab.EXTRAS)   // DEB-11525 (DEB-11501 FR-7) — after Details, only when the title has an extra
    if (hasCast) add(TitleTab.CAST)
    if (hasCollection) add(TitleTab.COLLECTION)   // DEB-11815 (DEB-11800 FR-4) — just before More Like This, the two grids of titles together
    if (hasRelated) add(TitleTab.RELATED)
}

/** FR-4 — the minutes left: the runtime × (1 − progress), rounded up; null when there is no runtime on the wire or nothing is left. */
internal fun minutesLeft(runtimeMinutes: Int, progress: Float): Int? {
    if (runtimeMinutes <= 0) return null
    val left = ceil(runtimeMinutes * (1.0 - progress.coerceIn(0f, 1f))).toInt()
    return left.takeIf { it > 0 }
}

/** The test tags `SeriesDetailFocusTest` and `MovieDetailFocusTest` walk the tabs page by. */
internal object TitleTabsTags {
    fun tab(tab: TitleTab) = "title-tab-${tab.name.lowercase()}"
    const val SEASON_CONTROL = "title-season-control"   // the phone's season control (FR-19); on the TV and the computer the control is the first tab (FR-27)
    const val SEASON_LIST = "title-season-list"
    fun seasonRow(listIndex: Int) = "title-season-row-$listIndex"
    const val SHUFFLE = "title-shuffle"
    const val MY_LIST = "title-my-list"
    const val TRAILER = "title-trailer"
    const val MORE = "title-more"
    const val MORE_PANEL = "title-more-panel"
    const val MORE_MY_LIST = "title-more-my-list"   // DEB-11497 (FR-30) — My List as the first row of More
    const val MORE_MARK = "title-more-mark"
    const val MORE_CONTINUE = "title-more-continue"
    const val MORE_TRAILER = "title-more-trailer"   // DEB-10861 (FR-28) — Trailer as the first row of More when the row would hold six
    const val DETAILS = "title-details"
    const val ABOUT = "title-about"   // DEB-11360 (FR-29) — the phone's About column
    const val SYNOPSIS_FULL = "title-synopsis-full"
    const val STATUS = "title-status"
    const val EXTRAS = "title-extras"   // DEB-11525 (DEB-11501 FR-7) — the open Extras tab
    fun extra(id: String) = "title-extra-$id"
    fun extrasHeading(section: Int) = "title-extras-heading-$section"
    const val GRID = "title-grid"   // FR-24 — the open More Like This or Cast & Crew grid
    const val COLLECTION = "title-collection"   // DEB-11815 (DEB-11800 FR-5) — the open Collection tab
    fun collectionHeading(section: Int) = "title-collection-heading-$section"
    fun collectionTile(collectionId: String, cardId: String) = "title-collection-tile-$collectionId-$cardId"
    const val FLAGS = "title-flags-line"   // FR-22
    const val BELOW = "title-below"   // the page-coloured column under the hero: tabs and the open tab
    const val COMING = "title-coming-card"
    const val LANGUAGE_ENTRY = "title-language-entry"
    const val SDH_BADGE = "title-sdh-badge"
    const val BAND = "title-folded-band"
    fun cast(personId: String) = "title-cast-$personId"
    fun related(cardId: String) = "title-related-$cardId"
}

/**
 * DEB-10668 (FR-9) — how tall the open tab's window is on the TV: from under the tab row (it rests at [FOLDED_TOP]) to the screen's foot.
 * Null on a layout whose page scrolls itself (the computer, Ravilo Web): there the open tab is not a window.
 */
internal val LocalTitleBodyHeight = compositionLocalOf<Dp?> { null }

/**
 * DEB-10668 (FR-9) — the Details tab's scroll, paged by Down and Up. The TV page has no scroll of its own and About is read, not focused,
 * so a tab taller than the window could not be brought on screen. [down] and [up] move a step (three quarters of the window) and say
 * whether they did; at an end they return false and the key does what it did before.
 */
@Stable
internal class DetailsPaging(val scroll: ScrollState, private val scope: CoroutineScope) {
    var reduced = false
    var stepPx = 0

    private fun move(by: Int) {
        scope.launch { if (reduced) scroll.scrollBy(by.toFloat()) else scroll.animateScrollBy(by.toFloat()) }
    }

    fun down(): Boolean {
        if (scroll.value >= scroll.maxValue || stepPx <= 0) return false
        move(stepPx)
        return true
    }

    fun up(): Boolean {
        if (scroll.value <= 0 || stepPx <= 0) return false
        move(-stepPx)
        return true
    }
}

/** The page's [DetailsPaging]; leaving the Details tab puts it back at the top, so the tab always opens there. */
@Composable
internal fun rememberDetailsPaging(openTab: TitleTab?): DetailsPaging {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val paging = remember(scroll, scope) { DetailsPaging(scroll, scope) }
    paging.reduced = LocalReducedMotion.current
    LaunchedEffect(openTab) { if (openTab != TitleTab.DETAILS) scroll.scrollTo(0) }
    return paging
}

/** Where the page lays its overlays: the window position of the page and of the control a panel hangs from. */
internal class PanelAnchor {
    var control by mutableStateOf<Rect?>(null)
    var origin by mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)
}

/** FR-4 / FR-8 — the opaque surface of a panel and a list: the page's background under a 7 % white lift. */
@Composable
private fun Modifier.panelSurface(): Modifier {
    val colors = RaviloTheme.colors
    val shape = RoundedCornerShape(12.dp)
    return this.clip(shape).background(colors.background).background(colors.fg.copy(alpha = 0.07f))
        .border(1.dp, colors.fg.copy(alpha = 0.10f), shape)
}

/**
 * FR-1, FR-11, FR-13 — the page: a full-screen backdrop; the hero (text, buttons) at the bottom of its first screen; the tab row and
 * the open tab's content under it. On a TV the hero folds while focus is on a tab or below it: the page is moved up under a band (the
 * logo and the meta line) with a `translationY` and an `alpha`, 250 ms at most, a cut under reduced motion. On a computer nothing
 * folds, and the page scrolls as one column.
 */
@Composable
internal fun TitleTabsPage(
    backdropUrl: String?,
    topBar: @Composable (Modifier) -> Unit,
    band: @Composable () -> Unit,
    heroText: @Composable ColumnScope.() -> Unit,
    buttons: @Composable () -> Unit,
    below: @Composable ColumnScope.() -> Unit,
    anchor: PanelAnchor,
    overlay: @Composable BoxScope.() -> Unit,
) {
    val colors = RaviloTheme.colors
    val tv = titlePageIsTenFoot(LocalLayoutFamily.current, isWebPlatform)
    var folded by remember { mutableStateOf(false) }
    val reduced = LocalReducedMotion.current
    val progress by animateFloatAsState(if (tv && folded) 1f else 0f, if (reduced) snap() else tween(FOLD_MS), label = "titleFold")
    val textBlock = remember { HeroTextBlock() }
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.background).onGloballyPositioned { anchor.origin = it.positionInWindow() },
    ) {
        val screenHeight = maxHeight
        val heroHeight = (maxHeight - HERO_PEEK).coerceAtLeast(240.dp)
        val foldPx = with(density) { (heroHeight + FADE_IN - FOLDED_TOP).toPx() }   // the tab row comes to rest at FOLDED_TOP
        val backdrop: @Composable BoxScope.() -> Unit = {
            HeroPictureLayer {
                if (backdropUrl != null) RemoteImage(url = backdropUrl, contentDescription = null, modifier = Modifier.matchParentSize(), alignment = RaviloDimens.heroBackdropAlignment)
                else Box(Modifier.matchParentSize().background(colors.surfaceVariant))
                DetailHeroScrims(textBlock)
            }
        }
        val hero: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(bottom = HERO_FOOT).heroTextBlock(textBlock), verticalArrangement = Arrangement.Bottom) {
                Column(Modifier.fillMaxWidth(0.6f).padding(horizontal = raviloHPad)) { heroText() }
                Spacer(Modifier.height(18.dp))
                Box(Modifier.padding(horizontal = raviloHPad)) { buttons() }
            }
        }
        if (tv) {
            Box(Modifier.fillMaxSize()) { backdrop() }
            Column(
                Modifier.fillMaxSize().wrapContentHeight(align = Alignment.Top, unbounded = true)
                    .graphicsLayer { translationY = -foldPx * progress },
            ) {
                // The fold is a `translationY` and an `alpha` and nothing else (FR-11): the hero fades as the page rises under the band.
                Box(Modifier.fillMaxWidth().height(heroHeight).graphicsLayer { alpha = 1f - progress }, contentAlignment = Alignment.BottomStart) { hero() }
                // The page's own colour rises under the tab row; below it the page is solid (FR-12: every scrim is the page's background).
                Box(Modifier.fillMaxWidth().height(FADE_IN).background(Brush.verticalGradient(listOf(Color.Transparent, colors.background))))
                // DEB-10241 (FR-12): a short tab must not end the page's colour above the screen's foot, so the backdrop shows below it.
                Column(
                    Modifier.fillMaxWidth().heightIn(min = screenHeight).background(colors.background).testTag(TitleTabsTags.BELOW)
                        .onFocusChanged { folded = it.hasFocus }.focusGroup(),
                ) { CompositionLocalProvider(LocalTitleBodyHeight provides (screenHeight - FOLDED_TOP - TAB_ROW_SPAN - FOOT_MARGIN).coerceAtLeast(120.dp)) { below() } }
            }
            // The band is read only while it is drawn: unfolded, the hero's own logo and meta line say it.
            Box(Modifier.fillMaxWidth().graphicsLayer { alpha = progress }.testTag(TitleTabsTags.BAND).then(if (progress < 0.5f) Modifier.clearAndSetSemantics { } else Modifier)) {
                Row(Modifier.padding(start = raviloHPad, end = raviloHPad, top = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) { band() }
            }
            topBar(Modifier.graphicsLayer { alpha = 1f - progress })
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().height(heroHeight)) {
                    backdrop()
                    Box(Modifier.align(Alignment.BottomStart)) { hero() }
                }
                Column(Modifier.fillMaxWidth().background(colors.background).focusGroup()) { below() }
            }
            topBar(Modifier)
        }
        overlay()
    }
}

private const val FOLD_MS = 250
internal val HERO_FOOT = 12.dp   // the hero's own bottom padding; the loading shell keeps the same
internal val HERO_PEEK = 150.dp   // how much of the tabs' content the first screen shows (round 2, frame 1)
private val FOLDED_TOP = 76.dp   // where the tab row rests while the hero is folded (round 2, frame 2)
private val FADE_IN = 24.dp
private val TAB_ROW_SPAN = 56.dp   // the tab row and the 10 dp under it: what sits between FOLDED_TOP and the open tab's content
private val FOOT_MARGIN = 24.dp

/**
 * FR-5, FR-6, FR-25 — a row of words on an underline. Each tab is one focus stop; the open tab has its ink and a bar under the word; the
 * one that has focus opens, and the bar travels between the two words (arriving at 80 % of the move, a cut under reduced motion).
 * Left from the first tab and Right from the last do nothing. [onDown] enters the open tab's content.
 * DEB-10861 (FR-27) — with a [seasonTab] the *Episodes* tab reads *Season 2 ▾* and OK on it opens the season list.
 */
@Composable
internal fun TitleTabRow(
    tabs: List<TitleTab>,
    open: TitleTab,
    onOpen: (TitleTab) -> Unit,
    requesters: Map<TitleTab, FocusRequester>,
    onUp: () -> Unit,
    onDown: () -> Unit,
    seasonTab: SeasonTab? = null,
) {
    if (tabs.isEmpty()) return
    val colors = RaviloTheme.colors
    val reduced = LocalReducedMotion.current
    // FR-25 — one bar for the row: it rests under the open word's centre and glides to the next one. It is placed once, then animated.
    val centers = remember { mutableStateMapOf<TitleTab, Float>() }
    val bar = remember { Animatable(0f) }
    var barPlaced by remember { mutableStateOf(false) }
    val barTarget = centers[open]
    LaunchedEffect(barTarget, reduced) {
        if (barTarget == null) return@LaunchedEffect
        if (!barPlaced || reduced) { bar.snapTo(barTarget); barPlaced = true }
        else bar.animateTo(barTarget, tween(TAB_BAR_MS, easing = EaseOut))
    }
    val barHalf = with(LocalDensity.current) { (TAB_BAR_WIDTH / 2).toPx() }
    Column(Modifier.fillMaxWidth().padding(horizontal = raviloHPad)) {
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { i, tab ->
                    var focused by rememberFocusVisual()
                    val isOpen = tab == open
                    // DEB-11547 (FR-3, FR-13) — on the TV a tab's focused face is the theme's focusRing with a faceInk word, not white; the first one grows away from the gutter.
                    val tabTv = LocalLayoutFamily.current == LayoutFamily.TV
                    val tabFace = rememberFocusFace(tabTv && focused, RoundedCornerShape(12.dp), Color.Transparent, colors.focusRing, GROW_CONTROL, if (i == 0) 0f else 0.5f)
                    val season = seasonTab.takeIf { tab == TitleTab.EPISODES }
                    val name = season?.word ?: titleTabWord(tab)
                    val spoken = season?.let { str("detail.season_tab_a11y", mapOf("n" to it.number.toString())) } ?: name
                    Column(
                        Modifier.testTag(TitleTabsTags.tab(tab))
                            .onPlaced { centers[tab] = it.positionInParent().x + it.size.width / 2f }
                            .semantics { selected = isOpen; contentDescription = spoken }
                            .dpadFocusable(
                                focusRequester = requesters[tab],
                                onFocused = { focused = true; onOpen(tab) },
                                onBlurred = { focused = false },
                                onLeft = { tabs.getOrNull(i - 1)?.let { requesters[it]?.let { fr -> runCatching { fr.requestFocus() } } } },
                                onRight = { tabs.getOrNull(i + 1)?.let { requesters[it]?.let { fr -> runCatching { fr.requestFocus() } } } },
                                onUp = onUp,
                                onDown = onDown,
                                onSelect = { if (season != null) season.onOpenList() else onOpen(tab) },
                                role = Role.Tab,
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // The focused face has no ring; its word sits 14 dp inside the gutter. A computer keeps its white face.
                        Box(
                            (if (tabTv) tabFace.modifier else Modifier.clip(RoundedCornerShape(12.dp)).background(if (focused) colors.text else Color.Transparent))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            val ink = when { tabTv -> if (isOpen) colors.text else colors.textSecondary; focused -> colors.background; isOpen -> colors.text; else -> colors.textSecondary }
                            Row(if (tabTv) tabFace.inkedBy(ink, colors.faceInk) else Modifier, verticalAlignment = Alignment.CenterVertically) {
                                Text(name, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, softWrap = false)
                                // FR-27 — the one tab that also opens a list says so: a ▾ at the word's size.
                                if (season != null) {
                                    Spacer(Modifier.width(6.dp))
                                    ChevronGlyph(GlyphDirection.DOWN, ink, 14.dp)
                                }
                            }
                        }
                        Spacer(Modifier.height(3.dp))   // the bar's place; the bar itself is the row's one traveling bar
                    }
                }
            }
            // State is never colour alone: the open tab has a bar under its word (amber in noir — it is the accent).
            if (barPlaced) Box(
                Modifier.align(Alignment.BottomStart).offset { IntOffset((bar.value - barHalf).toInt(), 0) }
                    .width(TAB_BAR_WIDTH).height(3.dp).clip(RoundedCornerShape(2.dp)).background(colors.accent),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.fg.copy(alpha = 0.12f)))
    }
}

private val TAB_BAR_WIDTH = 44.dp

/** DEB-10861 (FR-27) — the first tab on a series of 2+ seasons: [word] is *Season 2* (the shown season), [onOpenList] is OK on it. */
internal data class SeasonTab(val number: Int, val word: String, val onOpenList: () -> Unit)

/**
 * FR-25 — the open tab's content, and the move between two of them: when [open] changes, the content slides in from the side it lies on
 * over 220 ms (`transform` and `opacity` only), the old one 24 dp toward its side and gone by 100 ms. A press during a move restarts it from
 * where the content is drawn; a tab passed through in under 120 ms is never built ([TabMove]). Under reduced motion every change is a cut.
 * [content] is built for each tab on screen, so what it holds (the rows' state, the focus requesters) is the caller's, hoisted above.
 */
@Composable
internal fun TitleTabSlide(open: TitleTab, tabs: List<TitleTab>, content: @Composable (TitleTab) -> Unit) {
    val reduced = LocalReducedMotion.current
    val slide = remember { TabSlide(open) }
    val tabsNow by rememberUpdatedState(tabs)
    LaunchedEffect(open, reduced) { slide.follow(open, { tabsNow }, reduced) }
    val density = LocalDensity.current.density
    Box {
        slide.built.forEach { tab ->
            androidx.compose.runtime.key(tab) {
                Box(
                    Modifier.graphicsLayer {
                        val layer = slide.layerOf(tab)
                        translationX = layer.offsetDp * density
                        alpha = layer.alpha
                    },
                ) { content(tab) }
            }
        }
    }
}

/** The state of [TitleTabSlide]: which tabs are built, and the clock the draw phase reads. Only [built] and [clock] are snapshot state. */
@Stable
internal class TabSlide(first: TitleTab, private val shift: TabShift = TabShift.Wide) {
    var built by mutableStateOf(listOf(first))
        private set
    private var clock by mutableLongStateOf(0L)
    private var move: TabMove? = null
    private var shown: TitleTab = first

    /** What [tab] is drawn as right now. Read in the draw phase, so a frame never recomposes the content. */
    fun layerOf(tab: TitleTab): TabLayer {
        val now = clock
        val m = move ?: return TabLayer(tab, 0f, 1f)
        return m.layers(now).firstOrNull { it.tab == tab } ?: TabLayer(tab, 0f, 0f)
    }

    /** FR-26 — a swipe has finished into [tab] on its own: nothing moves again when the page's open tab follows. */
    fun snapTo(tab: TitleTab) { move = null; shown = tab; if (built != listOf(tab)) built = listOf(tab) }

    suspend fun follow(target: TitleTab, tabs: () -> List<TitleTab>, reduced: Boolean) {
        if (reduced) { move = null; shown = target; if (built != listOf(target)) built = listOf(target); return }
        if (target != shown) {
            val t = withFrameMillis { it }
            clock = t
            move = TabMove.restart(move, tabs(), shown, target, t, shift)
            shown = target
        }
        val m = move ?: run { if (built != listOf(target)) built = listOf(target); return }
        while (true) {
            val t = withFrameMillis { it }
            clock = t
            val now = m.built(t)
            if (now != built) built = now
            if (m.settled(t)) { move = null; return }
        }
    }
}

/**
 * One row of the season list or the More panel. An open panel holds focus until a row is chosen or Back closes it (FR-8, FR-4; the
 * *Build note* of DEB-10104): Left and Right are consumed here, or the native search leaves it for a tab and the page swaps (DEB-10698).
 */
@Composable
internal fun PanelRow(
    text: String,
    secondary: String?,
    marked: Boolean,
    requester: FocusRequester,
    modifier: Modifier = Modifier,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onBack: () -> Unit,
    onSelect: () -> Unit,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val shape = RoundedCornerShape(8.dp)
    // DEB-11547 (FR-4, FR-13) — on the TV a row's focused face is the theme's focusRing and every line on it is faceInk, with no growth (a row fills its column).
    // A computer keeps its white face.
    val look = rememberRowLook(focused, shape, colors, Color.Transparent, Modifier.clip(shape).background(if (focused) colors.text else Color.Transparent))
    val legacyFocus = focused && !look.tv
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).then(look.surface)
            .dpadFocusable(focusRequester = requester, onFocused = { focused = true }, onBlurred = { focused = false }, onLeft = {}, onRight = {}, onUp = onUp, onDown = onDown, onBack = onBack, onSelect = onSelect)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).then(look.ink()), verticalAlignment = Alignment.CenterVertically) {
            val ink = if (legacyFocus) colors.background else colors.text
            Text(text, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, softWrap = false)
            if (secondary != null) {
                Spacer(Modifier.width(14.dp))
                Text(secondary, color = if (legacyFocus) colors.background else colors.textSecondary, fontSize = 13.sp, fontFamily = Sora, maxLines = 1, softWrap = false)
            }
            if (marked) {
                Spacer(Modifier.weight(1f).widthIn(min = 14.dp))
                dev.jellystructure.ravilo.ui.components.CheckGlyph(if (legacyFocus) colors.background else colors.accent, 16.dp)
            }
        }
    }
}

/** What the season list shows for one season. */
internal data class SeasonListRow(val listIndex: Int, val name: String, val watched: String?)

/**
 * FR-8 — the list under the control: one row per season, the shown one marked, focus opening on it. An always-composed column that
 * scrolls inside itself (14 seasons stay on screen), never a lazy list (the R201 failure). Up and Down stop at its ends; Back closes.
 */
@Composable
internal fun SeasonList(
    rows: List<SeasonListRow>,
    shown: Int,
    onChoose: (Int) -> Unit,
    onClose: () -> Unit,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val requesters = remember(rows.size) { List(rows.size) { FocusRequester() } }
    LaunchedEffect(rows.size) { requesters.getOrNull(shown)?.let { requestFocusRetrying(scope, it) } }
    val tv = titlePageIsTenFoot(LocalLayoutFamily.current, isWebPlatform)
    val density = LocalDensity.current
    val windowHeight = LocalWindowInfo.current.containerSize.height
    // DEB-10389 (FR-8, FR-13) — on a pointer layout the list hangs under the control inside a page that scrolls, so its natural place can
    // be below the window's foot. [top] is where that place is (the window y of the marker below); the list takes the side of the control
    // with room, and scrolls inside itself in the room there is.
    var top by remember { mutableStateOf<Float?>(null) }
    var listHeight by remember { mutableStateOf(0) }
    val gutter = with(density) { SEASON_LIST_GUTTER.toPx() }
    val controlSpan = with(density) { SEASON_LIST_CONTROL_SPAN.toPx() }
    val maxPx = with(density) { SEASON_LIST_MAX_HEIGHT.toPx() }
    val below = top?.let { windowHeight - it - gutter }
    val above = top?.let { it - controlSpan - gutter }
    val flip = !tv && below != null && above != null && listHeight > below && above > below
    val room = if (tv || below == null || above == null) null else if (flip) above else below
    val cap = if (room == null) SEASON_LIST_MAX_HEIGHT else with(density) { minOf(maxPx, room).coerceAtLeast(0f).toDp() }
    val scroll = rememberScrollState()
    val place = if (flip) Modifier.offset { IntOffset(0, -(listHeight + controlSpan.toInt())) } else Modifier
    if (!tv) Box(modifier.size(0.dp).onGloballyPositioned { top = it.positionInWindow().y })
    Column(
        // DEB-10316 — as wide as its longest row: a row's fillMaxWidth() otherwise takes the whole window width.
        // unbounded: a parent's padding above the list must not shrink the room it is capped to.
        modifier.then(place).wrapContentHeight(Alignment.Top, unbounded = true).onSizeChanged { listHeight = it.height }
            .testTag(TitleTabsTags.SEASON_LIST).widthIn(min = 300.dp).width(IntrinsicSize.Max).heightIn(max = cap).panelSurface()
            .playerBackGesture(onClose).verticalScroll(scroll).padding(6.dp),
    ) {
        rows.forEachIndexed { i, row ->
            // FR-8 — the focused row is always on screen: the list scrolls it into view as focus lands (the opening row too).
            var rowTop by remember { mutableStateOf(0) }
            var rowHeight by remember { mutableStateOf(0) }
            PanelRow(
                text = row.name, secondary = row.watched, marked = i == shown, requester = requesters[i],
                modifier = Modifier.testTag(TitleTabsTags.seasonRow(i)).onPlaced { rowTop = it.positionInParent().y.toInt(); rowHeight = it.size.height }
                    .onFocusChanged { if (it.hasFocus) scope.launch { scroll.scrollToShow { rowTop to rowHeight } } },
                onUp = { requesters.getOrNull(i - 1)?.let { runCatching { it.requestFocus() } } },
                onDown = { requesters.getOrNull(i + 1)?.let { runCatching { it.requestFocus() } } },
                onBack = onClose, onSelect = { onChoose(i) },
            )
        }
    }
}

/** FR-8 — scroll the least that puts the row [top, top + height) inside the viewport. */
private suspend fun ScrollState.scrollToShow(row: () -> Pair<Int, Int>) {
    // Focus can land before the list has been measured: wait for a viewport.
    val viewport = snapshotFlow { viewportSize }.first { it > 0 }
    val (top, height) = snapshotFlow { row() }.first { it.second > 0 }
    if (top < value) scrollTo(top) else if (top + height > value + viewport) scrollTo(top + height - viewport)
}

private val SEASON_LIST_MAX_HEIGHT = 300.dp
private val SEASON_LIST_GUTTER = 24.dp
private val SEASON_LIST_CONTROL_SPAN = 64.dp   // the tab row (about 44 dp), the 10 dp under it and the 8 dp gap above the list (FR-27: it hangs from the tab)

/** One row of the More panel. */
internal data class MoreRow(val tag: String, val label: String, val onChoose: () -> Unit)

/**
 * FR-4 — the *More* panel. On a TV it opens above the row from More's left edge (DEB-10680), on a computer under the control (FR-13).
 * Opaque. Focus opens on the first row; Back closes it and focus returns to More (the caller's).
 */
@Composable
internal fun BoxScope.MorePanel(
    rows: List<MoreRow>,
    anchor: PanelAnchor,
    scope: CoroutineScope,
    onClose: () -> Unit,
) {
    val control = anchor.control ?: return
    val tv = titlePageIsTenFoot(LocalLayoutFamily.current, isWebPlatform)
    val density = LocalDensity.current
    val requesters = remember(rows.size) { List(rows.size) { FocusRequester() } }
    LaunchedEffect(rows.size) { requesters.firstOrNull()?.let { requestFocusRetrying(scope, it) } }
    var window by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val rel = control.translate(-anchor.origin.x, -anchor.origin.y)
    val windowWidth = LocalWindowInfo.current.containerSize.width - anchor.origin.x
    val gutterPx = with(density) { raviloHPad.toPx() }
    val place = if (tv) Modifier.align(Alignment.TopStart).offset {
        // DEB-10680 (FR-2) — above the row, the panel's left edge on More's left edge, held inside the right gutter.
        IntOffset(
            morePanelLeft(rel.left, window.width.toFloat(), windowWidth, gutterPx).toInt(),
            (rel.top - window.height - with(density) { 8.dp.toPx() }).toInt().coerceAtLeast(0),
        )
    } else Modifier.align(Alignment.TopStart).offset { IntOffset(rel.left.toInt(), (rel.bottom + with(density) { 8.dp.toPx() }).toInt()) }
    Column(
        place.zIndex(5f).onGloballyPositioned { window = it.size }.testTag(TitleTabsTags.MORE_PANEL)
            .widthIn(min = 300.dp).width(IntrinsicSize.Max).panelSurface().playerBackGesture(onClose).padding(6.dp),
    ) {
        rows.forEachIndexed { i, row ->
            PanelRow(
                text = row.label, secondary = null, marked = false, requester = requesters[i],
                modifier = Modifier.testTag(row.tag),
                onUp = { requesters.getOrNull(i - 1)?.let { runCatching { it.requestFocus() } } },
                onDown = { requesters.getOrNull(i + 1)?.let { runCatching { it.requestFocus() } } },
                onBack = onClose, onSelect = row.onChoose,
            )
        }
    }
}

/**
 * DEB-10680 (FR-2) — where the TV's *More* panel starts, x in the page's coordinates: its left edge on the control's, moved left only as far as
 * it takes to keep the panel's right edge [gutter] inside the page (More as the last button of a narrow window), never past the page's left edge.
 */
internal fun morePanelLeft(controlLeft: Float, panelWidth: Float, pageWidth: Float, gutter: Float): Float =
    minOf(controlLeft, pageWidth - gutter - panelWidth).coerceAtLeast(0f)

/** The More button's place on the page, kept for [MorePanel]. */
internal fun Modifier.anchoredTo(anchor: PanelAnchor): Modifier = onGloballyPositioned { anchor.control = it.boundsInWindow() }

/** FR-9 — one labelled group of the Details tab. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailsGroup(title: String, content: @Composable () -> Unit) {
    val colors = RaviloTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Text(title, color = colors.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = SpaceGrotesk, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

/** FR-9 — each language as its flag **and** its name in the viewer's language (R247); a code with no name is still listed (R239). */
@Composable
internal fun LanguageNames(codes: List<String>) = LanguageEntries(codes.map { dev.jellystructure.shared.tv.SubtitleVariant(it) })

/**
 * FR-9, FR-21 — the same, one entry each; an SDH entry carries the *SDH* badge after the name (`player.badge_sdh`) and a screen
 * reader speaks the name, then the badge. A language with both kinds is two entries, as the server sends it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LanguageEntries(entries: List<dev.jellystructure.shared.tv.SubtitleVariant>) {
    val colors = RaviloTheme.colors
    val lang = dev.jellystructure.ravilo.ui.i18n.LocalLang.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.forEach { entry ->
            val code = entry.language
            Row(
                Modifier.testTag(TitleTabsTags.LANGUAGE_ENTRY).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                dev.jellystructure.ravilo.ui.components.flagFor(code)?.let { res ->
                    Image(
                        painter = painterResource(res), contentDescription = null,
                        modifier = Modifier.size(width = 26.dp, height = 18.dp).clip(RoundedCornerShape(3.dp)).border(0.5.dp, colors.fg.copy(alpha = 0.18f), RoundedCornerShape(3.dp)),
                    )
                }
                Text(dev.jellystructure.shared.tv.languageNameIn(code) { key, vars -> dev.jellystructure.ravilo.ui.i18n.t(key, lang, vars) } ?: code.uppercase(), color = colors.text, fontSize = 14.sp, fontFamily = Sora)
                if (entry.sdh) Text(
                    str("player.badge_sdh"), color = colors.text, fontSize = 14.sp, fontFamily = Sora, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag(TitleTabsTags.SDH_BADGE).clip(RoundedCornerShape(4.dp)).background(colors.fg.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}
