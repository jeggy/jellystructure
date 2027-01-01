package dev.jellystructure.ravilo.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import dev.jellystructure.ravilo.ui.focus.FocusFace
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloColors

/**
 * DEB-11330 (FR-1, FR-4, FR-5, one-focus-look-on-the-tv-white-face-no-ring.md) — what a row, a field, a card or a cell is on every layout.
 *
 * **TV:** FR-1's white face, nothing outside it, grown [grow] (1f for a row, a field or a cell that fills a column or a grid, 1.05 for a card). The content
 * lines keep their own colours at rest and every one of them goes `faceInk` with the face ([ink], blended in the draw phase).
 * **Desktop and phone:** unchanged — the site's [legacy] fill and ring.
 *
 * [surface] replaces the site's `.background(...).focusRing(...)` pair, in the same place in the chain (outermost, ahead of the focus target and the padding).
 */
@Stable
class RowLook internal constructor(
    val tv: Boolean,
    /** Put this where the site's `.background(fill, shape).focusRing(...)` was. */
    val surface: Modifier,
    val face: FocusFace?,
    private val faceInk: Color,
) {
    /** Every colour the content draws eases to `faceInk` with the face; empty off the TV. Put it on the box that holds the lines and nothing else. */
    fun ink(): Modifier = face?.inkedOver(faceInk) ?: Modifier
}

/** [faceColor] is the face in focus: the theme's `focusRing` on a row, chip or pill; `text` (white) on a button (FR-15, DEB-12066) and on the Search page's field (DEB-11932, FR-14). */
@Composable
fun rememberRowLook(
    focused: Boolean,
    shape: Shape,
    colors: RaviloColors,
    rest: Color,
    legacy: Modifier,
    grow: Float = 1f,
    originX: Float = 0.5f,
    faceColor: Color = colors.focusRing,
): RowLook {
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val face = rememberFocusFace(tv && focused, shape, rest, faceColor, grow, originX)
    return if (tv) RowLook(true, face.modifier, face, colors.faceInk) else RowLook(false, legacy, null, colors.faceInk)
}

/**
 * DEB-11330 (FR-4), amended by FR-13 (DEB-11467) — the text caret on the TV is `faceInk`: the field's face is `focusRing` in focus, and the dim accent is 3 : 1 or
 * less against it. The caret is drawn only while the field has focus, which is when it is on the face.
 */
fun fieldCaretColor(colors: RaviloColors, tv: Boolean): Color = if (tv) colors.faceInk else colors.accent
