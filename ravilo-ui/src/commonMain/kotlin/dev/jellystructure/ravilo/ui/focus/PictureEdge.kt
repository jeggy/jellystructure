package dev.jellystructure.ravilo.ui.focus

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import dev.jellystructure.ravilo.ui.components.PictureBand
import dev.jellystructure.ravilo.ui.theme.isDesktopLayout

/**
 * DEB-11706 (DEB-11324, FR-7, amended 2026-12-29) — which colour a picture's line is drawn in. `focusRing` is under 3 : 1 on a near-white poster, so on light
 * artwork the line takes `ringDeep`, the ring's own hue darkened. [pick] is the whole decision, kept pure; [PictureEdgeProbe] holds the one reading it is made from.
 */
object PictureEdge {
    /** The contrast a focus line is meant to reach against the picture it sits on. */
    const val MIN_CONTRAST = 3f

    /** DEB-12101 — where the ring is under [MIN_CONTRAST], the deep shade wins unless the ring contrasts more than this many times as much. */
    const val DEEP_BIAS = 1.5f

    /** WCAG contrast of two relative luminances. */
    fun contrast(a: Float, b: Float): Float = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)

    /**
     * [ring] unless it is under [MIN_CONTRAST] against a band of luminance [band] and [deep] contrasts at least 1 / [DEEP_BIAS] as much; a mid-tone band, which
     * reaches 3 : 1 in neither, leans to [deep] (DEB-12101: a pale edge must not keep the bright line on a reading a few hundredths low). No reading ([band] null: the bitmap has not loaded, there is none, or the read was refused) is [ring].
     */
    fun pick(ring: Color, deep: Color, band: Float?): Color {
        if (band == null) return ring
        val onRing = contrast(ring.luminance(), band)
        if (onRing >= MIN_CONTRAST) return ring
        return if (contrast(deep.luminance(), band) * DEEP_BIAS > onRing) deep else ring
    }
}

/**
 * What one picture read of its own outer band, kept with the picture. [onLoaded] runs once per loaded bitmap (the image's own success callback: a retry is a new
 * load, a focus move is not one), never per frame. [band] is read in the draw phase by [rememberFocusPicture], so a reading lands without recomposing the tile.
 * A picture made of several bitmaps (the triptych) reports each under its own [slot] and the line follows their mean.
 *
 * @param enabled false on a computer, whose tiles keep the ring they have today: nothing is read and the line stays `focusRing`.
 */
@Stable
class PictureEdgeProbe internal constructor(private val enabled: Boolean) {
    private val slots = HashMap<Int, Float>()

    /** The band's mean relative luminance, null until a bitmap has loaded. */
    var band: Float? by mutableStateOf(null)
        private set

    /** How many bitmaps have been read: the test's proof that the probe does not run per focus move. */
    var reads: Int = 0
        private set

    fun onLoaded(painter: Painter, slot: Int = 0) {
        if (enabled) record(slot, PictureBand.luminance(painter))
    }

    fun onLoaded(bitmap: ImageBitmap, slot: Int = 0) {
        if (enabled) record(slot, PictureBand.luminance(bitmap))
    }

    internal fun record(slot: Int, luminance: Float?) {
        reads++
        if (luminance == null) slots.remove(slot) else slots[slot] = luminance
        band = if (slots.isEmpty()) null else slots.values.sum() / slots.size
    }
}

/** A probe for the picture at [key] (its URL, or the list of them): a new picture starts unread, with `focusRing`. Off on a computer. */
@Composable
fun rememberPictureEdgeProbe(key: Any?): PictureEdgeProbe {
    val enabled = !isDesktopLayout
    return remember(key, enabled) { PictureEdgeProbe(enabled) }
}
