package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.EdgeBand
import dev.jellystructure.ravilo.ui.focus.fallbackIndex
import dev.jellystructure.ravilo.ui.theme.raviloItemSpacing
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import dev.jellystructure.ravilo.ui.components.rememberShimmerBrush
import dev.jellystructure.ravilo.ui.components.skeleton
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalLiveConfig
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.tryRequestFocus
import dev.jellystructure.ravilo.ui.focus.rememberEdgeBringIntoViewSpec
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.components.rememberRowLook
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.shared.tv.BrowseFacets
import dev.jellystructure.shared.tv.FacetItem
import kotlinx.coroutines.launch

/** R243 — which list of the facets payload a taxonomy segment renders, and the seed facet its tile opens. */
internal fun DiscoverSegment.taxonomyKind(): String = when (this) {
    DiscoverSegment.STUDIOS -> "studios"
    DiscoverSegment.NETWORKS -> "networks"
    DiscoverSegment.GENRES -> "genres"
    else -> error("not a taxonomy segment: $this")
}

/** The workbench facet name the seeded browse page filters on for this segment (FR-R243-5). */
internal fun DiscoverSegment.seedFacet(): String = when (this) {
    DiscoverSegment.STUDIOS -> "studio"
    DiscoverSegment.NETWORKS -> "network"
    DiscoverSegment.GENRES -> "genre"
    else -> error("not a taxonomy segment: $this")
}

/**
 * R243 — one of the three library-taxonomy walls under Discover (Studios · Networks · Genres): the
 * viewer-side of Jellystructure's Metadata page. A wall of tiles, each with a count, each opening the
 * browse grid that already exists — no third kind of list.
 *
 * FR-R243-2: a tile with artwork shows the logo on a neutral card with the name and count beneath; a
 * tile without sets the NAME as the wordmark and captions only the count. Never a "no logo" badge.
 * FR-R243-4: the header states the scope, plus one line when Phase 216 answers `scoped: true`.
 * FR-R243-7: wall rows are ordinary D-pad rows; Up from the first row reaches the segment bar; nothing
 * auto-focuses a tile on load; no focus-detail behaviour applies here.
 *
 * R262 — content-only: the frame (`screens/DiscoverScreen.kt`) owns the app bar, the page header
 * (title/subtitle) and the segment bar now; this renders everything below them, anchored on the
 * frame's shared [navBarFR]/[columnFR]/[listState].
 */
@Composable
fun TaxonomyContent(
    store: TaxonomyStore,
    facets: BrowseFacets,
    segment: DiscoverSegment,
    listState: LazyListState,
    navBarFR: FocusRequester,
    columnFR: FocusRequester,
    focusSegmentOnEntry: Boolean,
    /** Select on a tile: the segment it came from, the value, and the crumb naming the path. */
    onTileSelect: (segment: DiscoverSegment, item: FacetItem, crumb: String) -> Unit,
) {
    // R33 — only runs while a taxonomy segment is the one actually composed (FR-R262-8: unchanged from
    // before the merge, when switching segments tore this down the same way).
    val live = LocalLiveConfig.current
    LaunchedEffect(live) { live?.collect { store.refresh(silent = true) } }

    val colors = RaviloTheme.colors
    val handset = LocalHandset.current
    val kind = segment.taxonomyKind()
    // FR-R243-3 — rendered as handed over: the server's order, the server's names, the server's counts.
    val list = when (segment) {
        DiscoverSegment.STUDIOS -> facets.studios
        DiscoverSegment.NETWORKS -> facets.networks
        else -> facets.genres
    }
    val titles = facets.titles[kind] ?: 0
    // R259 (FR-R259-7, owner decision 2026-09-17 on the stue TV) — 6-up on the TV for all three walls; R243's
    // 4-up / 5-up came from the mockup's 1920-px canvas and left tiles ~200 dp wide. Phone unchanged (2 / 3).
    val perRow = taxonomyColumns(handset, segment)
    val rows = remember(list, perRow) { list.chunked(perRow) }
    // FR-R243-5 — the crumb the seeded page shows: `Discover · Networks` (the page title is the value).
    val crumb = "${str("nav.discover")} · ${discoverSegmentLabel(segment)}"

    val scope = rememberCoroutineScope()
    val restoreFR = remember { FocusRequester() }
    // remember{}: the key is consumed (cleared) by the restore below; a recomposition must not drop the
    // tile's requester before the restore has run.
    // R361 (FR-R361-6) — the opened value if it is still on this wall, else the one now at its place.
    val restoreKey = remember {
        val k = store.lastSelectedKey
        when {
            k == null || !k.startsWith("$kind:") -> k
            list.any { "$kind:${it.name}" == k } -> k
            else -> fallbackIndex(store.lastSelectedIndex, list.size)?.let { "$kind:${list[it].name}" } ?: k
        }
    }
    val willRestore = remember { restoreKey != null && list.any { "$kind:${it.name}" == restoreKey } }

    // Fresh entry ⇒ focus the AppBar (the same rule every tab screen follows); a segment switch keeps
    // focus on the pressed chip (the frame's shared segment bar suppresses its own focus request when
    // a restore is pending — see DiscoverScreen.kt); a Back-return re-focuses the opened tile.
    LaunchedEffect(Unit) {
        when {
            // R257 (FR-R257-2) — a pending tile restore wins over the chip: the destination on the stack
            // still carries focusSegment = true from the chip press that selected this tab, so checking
            // it first meant Back from a studio's grid never reached the restore below. The key is
            // consumed, so a later switch back to this wall focuses the chip, not an old tile.
            willRestore -> {
                store.lastSelectedKey = null
                val ri = rows.indexOfFirst { row -> row.any { "$kind:${it.name}" == restoreKey } }
                if (ri >= 0) listState.scrollToItem(ri + 1)  // +1: meta item (the title/segment bar are the frame's now)
                repeat(10) { if (restoreFR.tryRequestFocus()) return@LaunchedEffect; kotlinx.coroutines.delay(16) }
            }
            focusSegmentOnEntry -> Unit
            else -> runCatching { navBarFR.requestFocus() }
        }
    }

    Box(Modifier.fillMaxSize()) {
        val edgeBringIntoViewSpec = rememberEdgeBringIntoViewSpec(EdgeBand.DISCOVER_WALLS)   // R367 (Fix 2): inset 0, as Request
        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides edgeBringIntoViewSpec) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().focusRequester(columnFR),
                contentPadding = PaddingValues(bottom = 240.dp),
            ) {
                item(key = "taxo-meta") {
                    // FR-R243-4 — "{n} networks · {n} titles", plus the scoped line when 216 says so.
                    Row(Modifier.padding(horizontal = raviloHPad).padding(top = TAXO_META_TOP, bottom = TAXO_META_BOTTOM), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(str("tx.n_$kind", mapOf("n" to list.size.toString())), color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora)
                        Text("·", color = colors.textSecondary, fontSize = 15.sp)
                        Text(titleCountLabel(titles), color = colors.textSecondary, fontSize = 15.sp, fontFamily = Sora)
                        if (facets.scoped) {
                            Text("·", color = colors.textSecondary, fontSize = 15.sp)
                            Text(str("tx.scoped_note"), color = colors.textSecondary, fontSize = 15.sp, fontFamily = Sora)
                        }
                    }
                }
                if (rows.isEmpty()) {
                    // FR-R243-8 — one sentence, no grid furniture.
                    item(key = "taxo-empty") {
                        Text(str("tx.empty"), color = colors.textSecondary, fontSize = 16.sp, fontFamily = Sora, modifier = Modifier.padding(horizontal = raviloHPad, vertical = 26.dp))
                    }
                }
                items(rows.size, key = { ri -> "taxo-row-$ri" }) { ri ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = raviloHPad).padding(top = if (ri == 0) TAXO_FIRST_ROW_TOP else 0.dp, bottom = TAXO_ROW_BOTTOM)
                            .then(if (ri == 0) Modifier.testTag(TAXONOMY_FIRST_ROW) else Modifier),
                        horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                    ) {
                        rows[ri].forEach { item ->
                            val key = "$kind:${item.name}"
                            Box(Modifier.weight(1f).testTag(TAXONOMY_CELL)) {
                                TaxonomyTile(
                                    item = item,
                                    genre = segment == DiscoverSegment.GENRES,
                                    focusRequester = if (key == restoreKey) restoreFR else null,
                                    onSelect = {
                                        store.lastSelectedKey = key
                                        store.lastSelectedIndex = list.indexOf(item).coerceAtLeast(0)
                                        onTileSelect(segment, item, crumb)
                                    },
                                )
                            }
                        }
                        // keep the last row's cells the same width as a full row
                        repeat(perRow - rows[ri].size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** R259 (FR-R259-7) — a wall's tiles per row: the TV's 6, a phone's 2 (Genres 3). The loaded wall and its skeleton both read this. */
internal fun taxonomyColumns(handset: Boolean, segment: DiscoverSegment): Int = when {
    handset -> if (segment == DiscoverSegment.GENRES) 3 else 2
    else -> TAXO_TV_COLUMNS
}

/** A tile's card height, the one number the tile and its skeleton share. */
private fun taxonomyCardHeight(handset: Boolean, genre: Boolean) = when {
    handset -> if (genre) 64.dp else 96.dp
    else -> if (genre) 72.dp else 88.dp      // a ~130 dp tile: roughly 3:2, was 158 dp at 4-up
}

private val TAXO_META_TOP = 14.dp
private val TAXO_META_BOTTOM = 6.dp
private val TAXO_FIRST_ROW_TOP = 12.dp
private val TAXO_ROW_BOTTOM = 26.dp

/** Test seams: the first row of the loaded wall and of its skeleton, and each tile / skeleton tile in it. */
internal const val TAXONOMY_FIRST_ROW = "taxonomy-first-row"
internal const val TAXONOMY_CELL = "taxonomy-cell"
internal const val TAXONOMY_SKELETON_FIRST_ROW = "taxonomy-skeleton-first-row"
internal const val TAXONOMY_SKELETON_CELL = "taxonomy-skeleton-cell"

/**
 * DEB-5837 FR-2 / FR-3 (DEB-6709) — a taxonomy wall's loading view in the loaded wall's own shape: the count line's height
 * (the loaded `taxo-meta` row, same padding), then rows of [taxonomyColumns] landscape cards at the loaded card height with
 * one caption line under each, at the loaded row padding. Nothing moves when the facets land.
 */
@Composable
internal fun TaxonomyLoadingGrid(segment: DiscoverSegment) {
    val handset = LocalHandset.current
    val genre = segment == DiscoverSegment.GENRES
    val cols = taxonomyColumns(handset, segment)
    val cardHeight = taxonomyCardHeight(handset, genre)
    val brush = rememberShimmerBrush()
    val colors = RaviloTheme.colors
    val shape = RoundedCornerShape(16.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        // A row is at least its card, the caption's line (13 sp) and the loaded row's foot; one more than fits fills the page.
        val rows = maxOf(1, (maxHeight / (cardHeight + 10.dp + 18.dp + TAXO_ROW_BOTTOM)).toInt() + 1)
        Column(Modifier.fillMaxWidth().wrapContentHeight(align = Alignment.Top, unbounded = true)) {
            // The count line: its text is measured (a blank at the loaded size), its look is the skeleton's.
            Row(Modifier.padding(horizontal = raviloHPad).padding(top = TAXO_META_TOP, bottom = TAXO_META_BOTTOM)) {
                Text(" ", color = Color.Transparent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora,
                    modifier = Modifier.width(170.dp).skeleton(RoundedCornerShape(4.dp), brush))
            }
            repeat(rows) { ri ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = raviloHPad).padding(top = if (ri == 0) TAXO_FIRST_ROW_TOP else 0.dp, bottom = TAXO_ROW_BOTTOM)
                        .then(if (ri == 0) Modifier.testTag(TAXONOMY_SKELETON_FIRST_ROW) else Modifier),
                    horizontalArrangement = Arrangement.spacedBy(raviloItemSpacing),
                ) {
                    repeat(cols) {
                        Column(Modifier.weight(1f).testTag(TAXONOMY_SKELETON_CELL)) {
                            Box(Modifier.fillMaxWidth().height(cardHeight).skeleton(shape, brush))
                            Spacer(Modifier.height(10.dp))
                            Text(" ", color = Color.Transparent, fontSize = 13.sp, fontFamily = Sora,
                                modifier = Modifier.fillMaxWidth(0.6f).skeleton(RoundedCornerShape(4.dp), brush))
                        }
                    }
                }
            }
        }
    }
}

/** `1 title` / `{n} titles` — the singular form is its own string in all three languages (FR-R243-9). */
@Composable
internal fun titleCountLabel(n: Int): String =
    if (n == 1) str("tx.title_one") else str("tx.titles", mapOf("n" to n.toString()))

/**
 * FR-R243-2 — the two tile variants. A logo tile: the logo contained on a neutral card, name + count
 * beneath. A wordmark tile: the name fills the card, and the caption is the count alone — the name is
 * not repeated, and nothing ever says "no logo". Both carry exactly one caption line so the grid stays
 * regular. Not a [dev.jellystructure.ravilo.ui.components.Tile]: no poster, no progress, no badge.
 */
private const val TAXO_TV_COLUMNS = 6
private val TAXO_LOGO_PLATE = androidx.compose.ui.graphics.Color(0xFFE8EAF0)

/** FR-13 (DEB-11467) — on the TV the plate rests at `#E8EAF0` again, as R308 drew it: white no longer means focus, so a wall of near-white plates is no wall of focused things. Focus fills it with the theme's `focusRing`. */
internal val TAXO_LOGO_PLATE_TV = TAXO_LOGO_PLATE

/** The Studios and Networks plate's resting colour by layout family: `#E8EAF0` on every one (R308; FR-13 withdrew the TV's darker rest). */
internal fun taxoLogoPlate(family: LayoutFamily): androidx.compose.ui.graphics.Color = if (family == LayoutFamily.TV) TAXO_LOGO_PLATE_TV else TAXO_LOGO_PLATE
/** R308 (FR-R308-2/3) — the one dark ink on the plate: a no-logo tile's name, and a re-inked logo. Fixed,
 *  not the skin's `colors.text` (light on every skin, so it would vanish on the plate). */
private val TAXO_PLATE_INK = androidx.compose.ui.graphics.Color(0xFF1B1E2B)

@Composable
private fun TaxonomyTile(
    item: FacetItem,
    genre: Boolean,
    focusRequester: FocusRequester?,
    onSelect: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val handset = LocalHandset.current
    var focused by rememberFocusVisual()
    val cardHeight = taxonomyCardHeight(handset, genre)
    val wmSize = when {
        handset -> if (genre) 15.sp else 19.sp
        // R257 — 34 sp was the mockup's px on a 1920 canvas; a 4-up TV tile is ~200 dp wide and it had
        // never been seen there (R256: the TV drew the handset branch). "Entertainment" clips at 24 sp, fits at 20.
        else -> 15.sp   // 6-up: ~102 dp of text width; up to three lines (below)
    }
    val shape = RoundedCornerShape(16.dp)
    val family = LocalLayoutFamily.current
    val plate = taxoLogoPlate(family)
    // DEB-11330 (FR-5) — on the TV the card (a plate, or a genre's `surfaceVariant`) fills with `focusRing` in focus (FR-13) and grows 1.05 with nothing outside it; the plate's
    // ink and a genre's name go `faceInk`. The other layouts keep their 1.045 scale and ring.
    val look = rememberRowLook(focused, shape, colors, if (genre) colors.surfaceVariant else plate,
        Modifier.graphicsLayer { val sc = if (focused) 1.045f else 1f; scaleX = sc; scaleY = sc }
            .background(if (!genre) TAXO_LOGO_PLATE else colors.surfaceVariant, shape)
            .focusRing(focused, shape, colors.focusRing, 2.dp), grow = 1.05f)
    Column(
        Modifier
            .fillMaxWidth()
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onSelect = onSelect,
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(cardHeight)
                // R257 (FR-R257-3) — a captured logo is dark ink on transparency far more often than not (88
                // of 135 in production; TMDB draws them for a light page), so a logo gets a light plate.
                // R308 (FR-R308-1) — every Studios and Networks tile now sits on it, logo or not, whatever its
                // ink (supersedes R243/R257's dark wordmark card and R259's dark card for a light-ink logo):
                // one ground per wall. The server says which logos only re-inking can show (FR-R308-3).
                // Genres keep their dark cards (FR-R308-6).
                .then(look.surface)
                .padding(horizontal = if (handset || item.logoUrl == null) 10.dp else 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val logo = item.logoUrl
            if (logo != null) {
                RemoteImage(
                    url = logo,
                    contentDescription = item.name,
                    modifier = Modifier.fillMaxWidth(0.74f).height(cardHeight * 0.56f),
                    contentScale = ContentScale.Fit,
                    colorFilter = if (item.logoReink == true) androidx.compose.ui.graphics.ColorFilter.tint(TAXO_PLATE_INK) else null,
                )
            } else {
                Text(
                    item.name,
                    color = if (genre) (if (look.tv && focused) colors.faceInk else colors.text) else TAXO_PLATE_INK,
                    fontSize = wmSize,
                    fontWeight = FontWeight.Bold,
                    fontFamily = SpaceGrotesk,
                    textAlign = TextAlign.Center,
                    maxLines = if (handset) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = wmSize * 1.05f,
                )
            }
        }
        // R257 — on a TV the name and the count stack: side by side they need ~215 dp and a 4-up tile has
        // ~200 ("Marvel Stu… 36 titles"). A handset's 2-up tile keeps R243's single line.
        val nameText: @Composable (Modifier) -> Unit = { m ->
            Text(
                item.name,
                color = if (focused) colors.text else colors.textSecondary,
                fontSize = 14.sp,   // 6-up TV tile (~122 dp of text): "Cartoon Network" fits at 14, clipped at 15
                fontWeight = FontWeight.SemiBold,
                fontFamily = Sora,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = m,
            )
        }
        val countText: @Composable () -> Unit = {
            Text(titleCountLabel(item.count), color = colors.textSecondary, fontSize = if (handset) 13.sp else 13.sp, fontFamily = Sora, maxLines = 1)
        }
        if (handset || genre) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp, start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (item.logoUrl != null) nameText(Modifier.weight(1f, fill = false))
                countText()
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(top = 10.dp, start = 4.dp, end = 4.dp)) {
                if (item.logoUrl != null) nameText(Modifier)
                countText()
            }
        }
    }
}
