package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.FocusFace
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.chipFocusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloTheme

/**
 * DEB-11328 (FR-3, one-focus-look-on-the-tv-white-face-no-ring.md) — what a filter chip is, on every layout.
 *
 * **TV:** FR-1's white face, grown [GROW_CONTROL], nothing outside it. At rest `surfaceVariant`; selected is `accentDim` with an `onAccentDim` SemiBold label
 * and a ✓ before the word (see [ChipLabel]). In focus the label and the ✓ are `faceInk`.
 * **Desktop and phone:** unchanged — the chip's own fill and [chipFocusRing] (the desktop keeps its 2 dp ring; the phone draws no focus).
 *
 * [surface] replaces the site's `.background(...).chipFocusRing(...)` pair, in the same place in the chain (outermost, ahead of the focus target and the padding).
 */
@Stable
class ChipLook internal constructor(
    val tv: Boolean,
    val selected: Boolean,
    /** Put this where the site's `.background(fill, shape).chipFocusRing(...)` was. */
    val surface: Modifier,
    private val face: FocusFace?,
    /** The label's colour at rest on the TV: `onAccentDim` selected, `textSecondary` otherwise. */
    val restInk: Color,
    private val faceInk: Color,
) {
    /** The ink easing to `faceInk` with the face; empty off the TV. Put it on the box that holds the label and the ✓ and nothing else. */
    fun ink(): Modifier = face?.inkedBy(restInk, faceInk) ?: Modifier

    /** For content whose lines rest in different colours and all go `faceInk` in focus (the Coming Soon date strip). Empty off the TV. */
    fun inkOver(): Modifier = face?.inkedOver(faceInk) ?: Modifier

    /** A mark drawn beside the label (a bar) that eases from [rest] to `faceInk` with the face. Empty off the TV. */
    fun bar(rest: Color, shape: Shape): Modifier = face?.let { Modifier.faceInkFill(it, rest, faceInk, shape) } ?: Modifier.background(rest, shape)
}

@Composable
fun rememberChipLook(
    focused: Boolean,
    selected: Boolean,
    shape: Shape,
    colors: RaviloColors,
    legacyFill: Color,
    originX: Float = 0.5f,
): ChipLook {
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val rest = if (selected) colors.accentDim else colors.surfaceVariant
    val face = rememberFocusFace(tv && focused, shape, rest, colors.focusRing, GROW_CONTROL, originX)
    return if (tv) ChipLook(true, selected, face.modifier, face, if (selected) colors.onAccentDim else colors.textSecondary, colors.faceInk)
    else ChipLook(false, selected, Modifier.background(legacyFill, shape).chipFocusRing(focused, selected, shape, colors), null, colors.textSecondary, colors.faceInk)
}

/**
 * Lays [faceInk] over everything the content drew, by the face's fraction: 0 leaves each line in its own colour, 1 makes every line [faceInk]
 * (a strip of dates whose lines rest in four colours and all go dark together). Where [FocusFace.inkedBy] replaces the colour, this blends it.
 */
fun FocusFace.inkedOver(faceInk: Color): Modifier = Modifier
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(faceInk.copy(alpha = faceInk.alpha * ink()), blendMode = BlendMode.SrcAtop)
    }

/** FR-13 — a mark drawn in the label's ink (a bar, a sliver): [rest] until the 75 ms midpoint and [ink] from it, one step, in the draw phase. */
fun Modifier.faceInkFill(face: FocusFace, rest: Color, ink: Color, shape: Shape): Modifier = drawBehind {
    drawOutline(shape.createOutline(size, layoutDirection, this), if (face.ink() >= 0.5f) ink else rest)
}

/** A fill that eases from [rest] to [focus] with [face]'s fraction, in the draw phase. */
fun Modifier.faceFill(face: FocusFace, rest: Color, focus: Color, shape: Shape): Modifier = drawBehind {
    drawOutline(shape.createOutline(size, layoutDirection, this), lerp(rest, focus, face.fraction()))
}

/**
 * The word of a chip. On the TV: [look]'s ink, with a ✓ before the word when the chip is selected, and SemiBold only when selected. Off the TV: the site's own
 * colour and weight, exactly as it drew them.
 */
@Composable
fun ChipLabel(
    look: ChipLook,
    text: String,
    legacyColor: Color,
    legacyWeight: FontWeight,
    fontSize: TextUnit,
    fontFamily: FontFamily? = null,
    modifier: Modifier = Modifier,
) {
    if (!look.tv) {
        Text(text, color = legacyColor, fontSize = fontSize, fontFamily = fontFamily, fontWeight = legacyWeight, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    Row(modifier.then(look.ink()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (look.selected) {
            CheckGlyph(look.restInk, (fontSize.value + 1f).dp, Modifier.testTag(ChipFaceTags.CHECK))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text, color = look.restInk, fontSize = fontSize, fontFamily = fontFamily,
            fontWeight = if (look.selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * DEB-11328 (FR-3) — the inside of a TV tab (a top-nav tab, a Discover segment): the word, and under it a 3 dp bar when it is the open one. Selected is the
 * `text` SemiBold label and an `accent` bar; at rest the others are `textSecondary`. In focus the word and the bar are `faceInk`, easing with [face].
 * The bar sits in the tab's own bottom padding, 2 dp under the word and as wide as it, so selecting a tab never changes its size.
 */
@Composable
fun TabFaceContent(face: FocusFace, label: String, selected: Boolean, colors: RaviloColors, fontSize: TextUnit, fontFamily: FontFamily, barTag: String? = null, restWeight: FontWeight = FontWeight.Medium) {
    val restInk = if (selected) colors.text else colors.textSecondary
    Box {
        Box(face.inkedBy(restInk, colors.faceInk)) {
            Text(label, color = restInk, fontSize = fontSize, fontFamily = fontFamily, fontWeight = if (selected) FontWeight.SemiBold else restWeight, maxLines = 1)
        }
        if (selected) Box(Modifier.matchParentSize()) {
            Box(
                Modifier.align(Alignment.BottomCenter).offset(y = 2.dp + 3.dp).fillMaxWidth().height(3.dp)
                    .faceInkFill(face, colors.accent, colors.faceInk, RoundedCornerShape(2.dp))
                    .then(if (barTag != null) Modifier.testTag(barTag) else Modifier),
            )
        }
    }
}

/** DEB-11328 (FR-3) — test tags: the ✓ before a selected chip's word. */
object ChipFaceTags {
    const val CHECK = "chip-check"
}
