package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import dev.jellystructure.ravilo.ui.focus.rememberGutterBringIntoViewSpec
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.raviloHPad
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.Season
import androidx.compose.ui.focus.FocusRequester

/** R343 (FR-R343-9) — test tags the series page's focus-path test walks by. */
object SeasonPickerTags {
    fun pill(seasonIndex: Int) = "season-pill-$seasonIndex"
    fun bar(seasonIndex: Int) = "season-pill-bar-$seasonIndex"
    const val SHUFFLE = "season-shuffle"
}

/**
 * The season pills, plus (R343, FR-R343-5) a thin divider and a **Shuffle** pill as the row's last item.
 *
 * R343 (FR-R343-9, dev review item 13) — a plain, always-composed `Row` with `horizontalScroll`, not a
 * `LazyRow`. A series has few seasons, and the lazy row put the selected pill's [firstFocusRequester] on a
 * lazy item: the exact R201 failure (a requester attached to nothing when the selected pill sat outside the
 * composed window), kept alive by a `scrollToItem` workaround. Every pill is composed now, so the requester
 * is always attached and the workaround is gone; focusing a pill off-screen brings it into view through the
 * scroll's own bring-into-view (with R250's gutter spec).
 */
@Composable
fun SeasonPicker(
    seasons: List<Season>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    firstFocusRequester: FocusRequester? = null,   // R138: lets the hero hand DOWN-focus straight to the selected season
    watchedSeasons: Set<Int> = emptySet(),
    // R151: season.index -> watched episode count, for the partial (1..n-1 watched) w/N badge + sliver.
    // A season complete per [watchedSeasons] takes the ✓ badge instead, regardless of what's here.
    watchedCounts: Map<Int, Int> = emptyMap(),
    // R343 (FR-R343-5) — the Shuffle pill's label and action; null draws no Shuffle.
    shuffleLabel: String? = null,
    onShuffle: (() -> Unit)? = null,
    // R350 (FR-R350-2) — lets the series page put focus back on Shuffle when the viewer returns from the player.
    shuffleFocusRequester: FocusRequester? = null,
    /** R365 (FR-R365-3) — Down from the OPEN season's pill (the selected one): the card the rail opened on. Null leaves
     *  Down to the native search, as for a pill that is only focused. */
    onDownFromSelected: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = RaviloTheme.colors
    val sora = Sora
    val pillShape = remember { RoundedCornerShape(24.dp) }
    val focusSpec = remember { RaviloMotion.softSpring<Float>() }
    val dpSpec    = remember { RaviloMotion.softSpring<Dp>() }

    // Bug fix (live-tested on stue TV, Fjollerne's 11-season row): every pill has an explicit Left/Right
    // target, so a fast D-pad burst can never outrun native search and escape to the AppBar's profile
    // avatar (a row just under the bar). No-op at both true ends of the row.
    val pillFocusRequesters = remember(seasons) { List(seasons.size) { FocusRequester() } }
    val hasShuffle = shuffleLabel != null && onShuffle != null
    val ownShuffleFR = remember { FocusRequester() }
    val shuffleFR = shuffleFocusRequester ?: ownShuffleFR
    // R350 (FR-R350-1) — the row's memory, used for ONE direction: Up from the rail returns to the pill last
    // focused. It was `focusRestorer()`, which in Compose 1.9 also redirects a `requestFocus()` aimed at a
    // child: Down from Play asked for the open season's pill and got the restored one (Shuffle, typically).
    val lastFocused = remember { arrayOfNulls<FocusRequester>(1) }

    // R250 (FR-R250-6) — a focused pill stays inside the safe area: bring-into-view keeps `raviloHPad`
    // as its margin on both sides, so the row never parks a focused pill against the screen edge.
    @OptIn(ExperimentalFoundationApi::class)
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberGutterBringIntoViewSpec(raviloHPad)) {
        val rowModifier = modifier
            .fillMaxWidth()
            .focusProperties {
                onEnter = {
                    val last = lastFocused[0]
                    if (requestedFocusDirection == FocusDirection.Up && last != null) runCatching { last.requestFocus() }
                }
            }
            // The properties above belong to a focus group of their own; without one they had only the scroll's
            // group to attach to, and a wrapping (non-scrolling) row has none.
            .focusGroup()
        val pills: @Composable () -> Unit = {
            seasons.forEachIndexed { i, season ->
                SeasonPill(
                    season = season,
                    isSelected = i == selectedIndex,
                    requester = pillFocusRequesters[i],
                    entryRequester = firstFocusRequester.takeIf { i == selectedIndex },
                    onFocusedPill = { lastFocused[0] = pillFocusRequesters[i] },
                    isComplete = season.index in watchedSeasons,
                    watchedCount = watchedCounts[season.index] ?: 0,
                    onSelect = { onSelect(i) },
                    onDown = onDownFromSelected.takeIf { i == selectedIndex },
                    onLeft = if (i == 0) {{ }} else {{ runCatching { pillFocusRequesters[i - 1].requestFocus() } }},
                    onRight = when {
                        i < seasons.lastIndex -> {{ runCatching { pillFocusRequesters[i + 1].requestFocus() } }}
                        hasShuffle -> {{ runCatching { shuffleFR.requestFocus() } }}
                        else -> {{ }}
                    },
                    pillShape = pillShape, focusSpec = focusSpec, dpSpec = dpSpec, sora = sora,
                )
            }
            if (hasShuffle) {
                // FR-R343-5 — a thin divider, then Shuffle, focusable like a season pill.
                Box(Modifier.width(1.dp).height(24.dp).background(colors.textSecondary.copy(alpha = 0.35f)))
                ShufflePill(
                    label = shuffleLabel!!,
                    requester = shuffleFR,
                    onFocusedPill = { lastFocused[0] = shuffleFR },
                    onSelect = onShuffle!!,
                    onLeft = { pillFocusRequesters.lastOrNull()?.let { runCatching { it.requestFocus() } } },
                    pillShape = pillShape, focusSpec = focusSpec, dpSpec = dpSpec, sora = sora,
                )
            }
        }
        if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) {
            // R350 (FR-R350-12) — on a computer the pills wrap rather than scroll: a row that ran past the window cut
            // Shuffle off at the right edge (seven seasons + Specials + Shuffle at 1280 px), and a mouse has no way
            // to scroll a row sideways. Left/Right still walk the pills in order; Down from an upper line goes to the
            // line below it, and from the last line to the rail.
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                modifier = rowModifier.padding(horizontal = raviloHPad),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) { pills() }
        } else Row(
            modifier = rowModifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = raviloHPad),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { pills() }
    }
}

@Composable
private fun SeasonPill(
    season: Season,
    isSelected: Boolean,
    requester: FocusRequester,
    entryRequester: FocusRequester?,
    onFocusedPill: () -> Unit,
    isComplete: Boolean,
    watchedCount: Int,
    onSelect: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    pillShape: RoundedCornerShape,
    focusSpec: androidx.compose.animation.core.AnimationSpec<Float>,
    dpSpec: androidx.compose.animation.core.AnimationSpec<Dp>,
    sora: androidx.compose.ui.text.font.FontFamily,
    onDown: (() -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val scale        by animateFloatAsState(if (focused) RaviloMotion.PILL_FOCUS_SCALE else 1f, focusSpec, label = "pillScale")
    // R223 FR-1: a focused pill is always visibly focused, selected or not. `focusRing` sits deliberately
    // close to `accent` in every skin, so over the selected pill's accent fill use `onAccent` instead.
    val borderWidth  by animateDpAsState(if (focused) 2.dp else 0.dp, dpSpec, label = "pillBorder")
    val borderColor  = if (isSelected) colors.onAccent else colors.focusRing
    val glowElevation by animateDpAsState(if (focused) 14.dp else 0.dp, dpSpec, label = "pillShadow")
    // DEB-11328 (FR-3) — on the TV the pill is the white face in focus: `accentDim` when selected with a 3 dp bar under the word (a bar, not a ✓: a ✓ on a
    // season already means watched), `surfaceVariant` otherwise; ring, glow and the spring are the other layouts'.
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val face = rememberFocusFace(tv && focused, pillShape, if (isSelected) colors.accentDim else colors.surfaceVariant, colors.focusRing, GROW_CONTROL)
    val restInk = if (isSelected) colors.onAccentDim else colors.textSecondary

    // Focusable outer keeps a constant layout size; the scale + glow run draw-only on the inner layer so
    // the season picker never chases the focus animation → no viewport jump (R42/R43).
    Box(
        modifier = Modifier
            .testTag(SeasonPickerTags.pill(season.index))
            .then(if (entryRequester != null) Modifier.focusRequester(entryRequester) else Modifier)
            .dpadFocusable(
                focusRequester = requester,
                onFocused = { focused = true; onFocusedPill() },
                onBlurred = { focused = false },
                onSelect = onSelect,
                onLeft = onLeft,
                onRight = onRight,
                onDown = onDown,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = (if (tv) face.modifier else Modifier
                .graphicsLayer {
                    scaleX = scale; scaleY = scale
                    shadowElevation = glowElevation.toPx()
                    shape = pillShape
                    clip = false
                    ambientShadowColor = colors.focusGlow
                    spotShadowColor = colors.focusGlow
                }
                .background(if (isSelected) colors.accent else colors.surfaceVariant, pillShape)
                .border(borderWidth, borderColor, pillShape))
                .padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          // FR-3 — the open season's 3 dp bar is laid over the content box and sits in the pill's own bottom padding, as wide as the content, so a pill is
          // the same size selected or not.
          Box {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // R150/R151: complete → ✓ badge; partial (1..n-1 watched) → w/N count badge + sliver;
            // none watched → plain pill. Empty overlay (watchedSeasons/watchedCounts both empty) shows nothing.
            val total = season.episodes.size
            val isPartial = !isComplete && watchedCount > 0 && total > 0
            // On the selected (accent-filled) pill the badge/sliver invert to stay legible.
            val badgeBg    = if (isSelected) (if (tv) colors.onAccentDim else colors.onAccent).copy(alpha = 0.18f) else colors.progressBg
            val badgeText  = if (isSelected) (if (tv) colors.onAccentDim else colors.onAccent) else colors.text
            val sliverColor = if (isSelected) (if (tv) colors.onAccentDim else colors.onAccent) else colors.progressFill

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (tv) Box(face.inkedBy(restInk, colors.faceInk)) {
                    Text(
                        text = season.name,
                        color = restInk,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        fontFamily = sora,
                    )
                } else Text(
                    text = season.name,
                    color = if (isSelected) colors.onAccent else if (focused) colors.text else colors.textSecondary,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected || focused) FontWeight.SemiBold else FontWeight.Normal,
                    fontFamily = sora,
                )
                if (isComplete) {
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .background(colors.badgeWatched, RoundedCornerShape(50)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CheckGlyph(colors.background, 12.dp, Modifier.padding(horizontal = 6.dp, vertical = 2.dp))   // R315
                    }
                } else if (isPartial) {
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .then(if (tv) Modifier.faceFill(face, badgeBg, colors.faceInk.copy(alpha = 0.14f), RoundedCornerShape(50)) else Modifier.background(badgeBg, RoundedCornerShape(50))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "$watchedCount/$total",
                            color = badgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = sora,
                            modifier = (if (tv) face.inkedBy(badgeText, colors.faceInk) else Modifier).padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (isPartial) {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 5.dp).height(3.dp)) {
                    Box(Modifier.weight(watchedCount.toFloat()).height(3.dp)
                        .then(if (tv) Modifier.faceInkFill(face, sliverColor, colors.faceInk, RoundedCornerShape(3.dp)) else Modifier.background(sliverColor, RoundedCornerShape(3.dp))))
                    Box(Modifier.weight((total - watchedCount).toFloat()))
                }
            }
          }
          if (tv && isSelected) Box(Modifier.matchParentSize()) {
              Box(
                  Modifier.align(Alignment.BottomCenter).offset(y = 5.dp).fillMaxWidth().height(3.dp)
                      .faceInkFill(face, colors.onAccentDim, colors.faceInk, RoundedCornerShape(2.dp))
                      .testTag(SeasonPickerTags.bar(season.index)),
              )
          }
          }
        }
    }
}

/** R343 (FR-R343-5) — the Shuffle pill: the shuffle glyph and its label, focusable like a season pill. */
@Composable
private fun ShufflePill(
    label: String,
    requester: FocusRequester,
    onFocusedPill: () -> Unit,
    onSelect: () -> Unit,
    onLeft: () -> Unit,
    pillShape: RoundedCornerShape,
    focusSpec: androidx.compose.animation.core.AnimationSpec<Float>,
    dpSpec: androidx.compose.animation.core.AnimationSpec<Dp>,
    sora: androidx.compose.ui.text.font.FontFamily,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val scale by animateFloatAsState(if (focused) RaviloMotion.PILL_FOCUS_SCALE else 1f, focusSpec, label = "shuffleScale")
    val borderWidth by animateDpAsState(if (focused) 2.dp else 0.dp, dpSpec, label = "shuffleBorder")
    val glowElevation by animateDpAsState(if (focused) 14.dp else 0.dp, dpSpec, label = "shuffleShadow")
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val face = rememberFocusFace(tv && focused, pillShape, colors.surfaceVariant, colors.focusRing, GROW_CONTROL)
    Box(
        modifier = Modifier
            .testTag(SeasonPickerTags.SHUFFLE)
            .dpadFocusable(
                focusRequester = requester,
                onFocused = { focused = true; onFocusedPill() },
                onBlurred = { focused = false },
                onSelect = onSelect,
                onLeft = onLeft,
                onRight = { },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = (if (tv) face.modifier else Modifier
                .graphicsLayer {
                    scaleX = scale; scaleY = scale
                    shadowElevation = glowElevation.toPx()
                    shape = pillShape
                    clip = false
                    ambientShadowColor = colors.focusGlow
                    spotShadowColor = colors.focusGlow
                }
                .background(colors.surfaceVariant, pillShape)
                .border(borderWidth, colors.focusRing, pillShape))
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // DEB-11328 (FR-3) — on the TV the glyph and the word are one ink that eases to `faceInk` with the face.
            Row(if (tv) face.inkedBy(colors.textSecondary, colors.faceInk) else Modifier, verticalAlignment = Alignment.CenterVertically) {
                ShuffleGlyph(if (tv) colors.textSecondary else if (focused) colors.text else colors.textSecondary, 15.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = label,
                    color = if (tv) colors.textSecondary else if (focused) colors.text else colors.textSecondary,
                    fontSize = 14.sp,
                    fontWeight = if (focused && !tv) FontWeight.SemiBold else FontWeight.Normal,
                    fontFamily = sora,
                )
            }
        }
    }
}
