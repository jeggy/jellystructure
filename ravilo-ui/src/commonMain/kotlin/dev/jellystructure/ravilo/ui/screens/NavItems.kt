package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import dev.jellystructure.ravilo.ui.components.TabFaceContent
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora

/**
 * R170 — the AppBar's section tabs are a fixed Home/Movies/Series plus Discover. My List moved out of
 * the section-tab row entirely into the avatar's [dev.jellystructure.ravilo.ui.components.ProfileMenu].
 * This collapses R160/R49's old two-optional-tab (Upcoming, Top 10) index math — Discover folds
 * both destinations into one screen with an internal segment switch.
 *
 * R243 (FR-R243-1) — Discover is no longer optional. Its Coming Soon / Request segments stay gated on
 * their integrations, but the three taxonomy segments (Studios · Networks · Genres) index the library
 * the viewer already has, so the tab is always present. The old `discoverAvailable` gate is gone from
 * this function and from [raviloNavTarget]; [defaultDiscoverSegment] and [discoverSegments] are where
 * availability still matters.
 */
@Composable
fun raviloNavItems(): List<String> = listOf(str("nav.home"), str("nav.movies"), str("nav.series"), str("nav.discover"))

enum class RaviloNavTarget { HOME, MOVIES, SERIES, DISCOVER }

/** Resolves a clicked nav index (as produced by [raviloNavItems]) to a semantic target. */
fun raviloNavTarget(index: Int): RaviloNavTarget = when (index) {
    0 -> RaviloNavTarget.HOME
    1 -> RaviloNavTarget.MOVIES
    2 -> RaviloNavTarget.SERIES
    3 -> RaviloNavTarget.DISCOVER
    else -> RaviloNavTarget.HOME
}

/**
 * R170 — the segments folded under the single Discover tab. R243 added the three taxonomy walls.
 *
 * R366 — the enum's own declaration order is the shipped order (R268's mechanism), so there is only ever one
 * order in this file: anything reaching for `entries` or an ordinal agrees with the bar by construction. Safe to
 * reorder — the segment travels only in `Dest.Discover`, which is in-memory, and `toRoute()` renders Discover as a
 * bare `"/discover"` with no segment component, so no ordinal is persisted or serialised anywhere.
 */
enum class DiscoverSegment { COMING_SOON, NETWORKS, STUDIOS, GENRES, REQUEST }

/**
 * R366 (FR-R366-1, amends R268 FR-R268-1) — the one declared order: **Coming Soon · Networks · Studios · Genres ·
 * Request** (owner, 2026-10-04). Coming Soon comes first where Sonarr or Radarr is set up, then the three library
 * walls (Networks and Studios, the two a viewer browses by habit, then the wider Genres), and Request — asking for
 * a title — last. Gating only filters this list (R268's mechanism, unchanged), so a household without Sonarr/Radarr
 * starts at Networks.
 */
val DISCOVER_SEGMENT_ORDER: List<DiscoverSegment> = DiscoverSegment.entries.toList()

/** R243 — the segments that index the viewer's own library. Never gated.
 *
 *  R268 (dev review item 2) — a **gating set**, never an order. It used to be a `List` spliced into the
 *  bar's contents, which made it a second place order was decided. */
val TAXONOMY_SEGMENTS: Set<DiscoverSegment> =
    setOf(DiscoverSegment.NETWORKS, DiscoverSegment.STUDIOS, DiscoverSegment.GENRES)

/**
 * The segment bar's contents for this household, in the order the bar shows them.
 *
 * R268 (FR-R268-2) — **gating filters the declared order; it never re-orders and never assembles.**
 * That is a correctness fix as much as a cosmetic one. Three functions used to encode order
 * independently — this one, [defaultDiscoverSegment] and [nextDiscoverSegment] — and they had
 * **already drifted once**: `defaultDiscoverSegment` answered only the first two cases, so a household
 * with neither integration reached Discover and landed on a segment that was not rendered. With one
 * declared list and a filter, that entire class of bug is unrepresentable.
 */
fun discoverSegments(
    upcomingAvailable: Boolean,
    discoverAvailable: Boolean,
    /** R310 (FR-R310-1) — the library walls the server says hold anything for this viewer; `null` = no
     *  answer (an older server), so every wall is shown as before. */
    walls: Set<DiscoverSegment>? = null,
): List<DiscoverSegment> =
    DISCOVER_SEGMENT_ORDER.filter { seg ->
        when (seg) {
            DiscoverSegment.COMING_SOON -> upcomingAvailable
            DiscoverSegment.REQUEST -> discoverAvailable
            else -> seg in TAXONOMY_SEGMENTS && (walls == null || seg in walls)
        }
    }

/**
 * Where pressing Discover lands: the first **rendered** chip — Coming Soon where Sonarr or Radarr is set up,
 * otherwise the first library wall left (Networks, or the next one R310 left), and `null` when nothing is
 * (Discover then opens with no chips and one sentence).
 *
 * R268 (FR-R268-2) — derived from [discoverSegments] rather than re-deciding precedence, which is what makes the
 * two incapable of disagreeing.
 *
 * R366 (owner decision, 2026-10-04) — [upcomingEmpty] is the calendar's last known answer (kept across launches):
 * `true` (nothing on the calendar; overdue episodes alone count as nothing) skips Coming Soon **for the entry
 * chip only**, so Discover opens on the next chip; the strip itself still starts with Coming Soon, and the
 * Discover button's step ([nextDiscoverSegment]) still reaches it. `null` (never fetched) and `false` open on
 * Coming Soon. If Coming Soon is the only chip it still opens there, since skipping it would land on nothing.
 */
fun defaultDiscoverSegment(
    upcomingAvailable: Boolean,
    discoverAvailable: Boolean,
    walls: Set<DiscoverSegment>? = null,
    upcomingEmpty: Boolean? = null,
): DiscoverSegment? {
    val segments = discoverSegments(upcomingAvailable, discoverAvailable, walls)
    if (upcomingEmpty == true && segments.firstOrNull() == DiscoverSegment.COMING_SOON && segments.size > 1) {
        return segments[1]
    }
    return segments.firstOrNull()
}

/** The segment after [current] in [segments] (wrapping) — what the Discover nav button does while a
 *  Discover screen is already showing, so the button is never inert under focus. */
fun nextDiscoverSegment(segments: List<DiscoverSegment>, current: DiscoverSegment): DiscoverSegment? {
    if (segments.size < 2) return null
    val i = segments.indexOf(current)
    return segments[(i + 1).mod(segments.size)]
}

@Composable
fun discoverSegmentLabel(seg: DiscoverSegment): String = when (seg) {
    DiscoverSegment.COMING_SOON -> str("seg.coming")
    DiscoverSegment.REQUEST -> str("seg.request")
    DiscoverSegment.STUDIOS -> str("seg.studios")
    DiscoverSegment.NETWORKS -> str("seg.networks")
    DiscoverSegment.GENRES -> str("seg.genres")
}

/**
 * R243 (FR-R243-1/7) — the Discover segment bar: one focusable chip per available segment, the
 * current one marked. Replaces R170's single "↔ Discover: <other>" pill now that there are up to five
 * segments. Switching tabs keeps focus on the tab you pressed — the screen that renders next passes
 * [focusActiveOnEntry] and the bar re-focuses its current chip, so the segment stays steerable and
 * Down drops into the content. Left/Right along the bar is plain Compose focus order.
 *
 * R262 (dev review item 2) — [onFocusConsumed] fires once, right after the chip actually takes focus,
 * so the caller can clear the press token on the destination that requested it (`focusSegment` lives on
 * the stack entry, not here, so it survives a drill-in/Back round trip — the token itself has to be
 * consumed there too, or a return from a seeded grid re-steals focus from R257's tile restore).
 */
@Composable
fun DiscoverSegmentBar(
    segments: List<DiscoverSegment>,
    active: DiscoverSegment?,
    onSelect: (DiscoverSegment) -> Unit,
    focusActiveOnEntry: Boolean = false,
    onFocusConsumed: () -> Unit = {},
    // R350 (FR-R350-5) — the selected chip's requester, so the app bar's Down can land on it.
    activeFocusRequester: FocusRequester? = null,
    // R350 (FR-R350-5) — Up from any tab: the page's own nav item in the app bar (not whichever bar item sits
    // nearest above the chip).
    onUp: (() -> Unit)? = null,
    // R350 (FR-R350-20) — Right from the LAST tab only; every other chip keeps the strip's own Right.
    onRightFromLast: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = RaviloTheme.colors
    val ownActiveFR = remember { FocusRequester() }
    val activeFR = activeFocusRequester ?: ownActiveFR
    // R268 (FR-R268-4) — the strip scrolls rather than clipping. Five chips do not fit a portrait
    // phone, and on a TV they used to run past the `Search on Seerr` pill that shares the row. The
    // scroll is confined to this bar: it never moves the page or the nav row above it.
    val scrollState = rememberScrollState()
    // FR-R268-6/-7 — where each chip sits in the scroller, so a chip can be carried into view. Keyed
    // by segment rather than index so a gated segment appearing or disappearing cannot shift them.
    val chipBounds = remember { mutableStateMapOf<DiscoverSegment, IntRange>() }
    var viewportWidth by remember { mutableStateOf(0) }

    suspend fun revealChip(seg: DiscoverSegment, animate: Boolean) {
        val b = chipBounds[seg] ?: return
        if (viewportWidth <= 0) return
        // Leave a chip's worth of margin so the neighbour peeks — FR-R268-6's affordance, and what
        // keeps a focused chip off the very edge of the screen.
        val margin = 48
        val target = when {
            b.first - margin < scrollState.value -> b.first - margin
            b.last + margin > scrollState.value + viewportWidth -> b.last + margin - viewportWidth
            else -> return
        }.coerceIn(0, scrollState.maxValue)
        if (animate) scrollState.animateScrollTo(target) else scrollState.scrollTo(target)
    }

    LaunchedEffect(focusActiveOnEntry, active, active?.let { chipBounds[it] }, viewportWidth) {
        if (!focusActiveOnEntry) return@LaunchedEffect
        // R310 (FR-R310-5) — no segment at all: nothing to focus, and the press token is spent.
        if (active == null) { onFocusConsumed(); return@LaunchedEffect }
        // FR-R268-7 + dev review item 5 — SEQUENCE the scroll and the focus request; never race them.
        // This codebase has been bitten by exactly that three times: R232 (the season row's scroll and
        // focus ran as concurrent coroutines, so the first Down only *looked* like it focused), R223
        // (season-picker focus with rapid-Up stranding) and R200/R201 (a FocusRequester whose target
        // was never placed). Await the scroll, then request focus.
        revealChip(active, animate = false)
        runCatching { activeFR.requestFocus() }
        onFocusConsumed()
    }

    Row(
        modifier = modifier
            .background(colors.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .onSizeChanged { viewportWidth = it.width }
            // R350 (FR-R350-5) — coming into the strip from above or below lands on the SELECTED tab: Up from the
            // wall's first row used to take whichever chip sat nearest above the tile (Studios over Networks).
            .focusProperties {
                onEnter = {
                    if (active != null && (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down)) {
                        runCatching { activeFR.requestFocus() }
                    }
                }
            }
            .focusGroup()
            .horizontalScroll(scrollState)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        segments.forEach { seg ->
            var focused by rememberFocusVisual()
            val isCur = seg == active
            val scope = rememberCoroutineScope()
            // DEB-11328 (FR-3) — on the TV a segment is FR-1's white face; the open one is the `text` SemiBold word with a 3 dp `accent` bar, both `faceInk` in focus.
            val tv = LocalLayoutFamily.current == LayoutFamily.TV
            val face = rememberFocusFace(tv && focused, RoundedCornerShape(12.dp), Color.Transparent, colors.focusRing, GROW_CONTROL)
            val label = discoverSegmentLabel(seg)
            // Measured against the scroller's own content, so the bounds are scroll-independent. Outside the face's layer: its 1.05 growth is drawn only, and a
            // bound that followed it would change with focus and re-run the entry effect above.
            val placed = Modifier.onPlaced { chipBounds[seg] = it.positionInParent().x.toInt()..(it.positionInParent().x.toInt() + it.size.width) }
            val target = Modifier
                    .dpadFocusable(
                        focusRequester = if (isCur) activeFR else null,
                        onFocused = {
                            focused = true
                            // FR-R268-6 — D-pad Left/Right carries the newly focused chip into view,
                            // with the neighbour peeking. Focus never lands on an off-screen chip.
                            scope.launch { revealChip(seg, animate = true) }
                        },
                        onBlurred = { focused = false },
                        onUp = onUp,
                        onRight = if (seg == segments.last()) onRightFromLast else null,
                        onSelect = { if (!isCur) onSelect(seg) },
                    )
            if (tv) Box(
                placed.then(face.modifier).then(target).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp).testTag(DiscoverSegmentTags.tab(seg)),
            ) { TabFaceContent(face, label, isCur, colors, 14.sp, Sora, if (isCur) DiscoverSegmentTags.BAR else null) }
            else Text(
                text = label,
                color = if (focused) colors.background else if (isCur) colors.text else colors.textSecondary,
                fontSize = 14.sp,
                fontWeight = if (isCur || focused) FontWeight.SemiBold else FontWeight.Medium,
                fontFamily = Sora,
                // FR-R268-5 — a chip is never shrunk, truncated or ellipsised to make five fit. The
                // strip gets longer, not denser: the 13 sp floor and the 46 dp target win over fitting
                // everything on screen at once.
                maxLines = 1,
                modifier = Modifier
                    .background(if (focused) colors.text else Color.Transparent, RoundedCornerShape(12.dp))
                    .then(placed).then(target)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** DEB-11328 (FR-3) — the TV's Discover segments by tag: the tab, and the open one's 3 dp bar. */
object DiscoverSegmentTags {
    const val BAR = "discover-segment-bar"
    fun tab(seg: DiscoverSegment) = "discover-segment-${seg.name}"
}
