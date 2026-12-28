package dev.jellystructure.ravilo.ui.components

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * DEB-11472 (DEB-11330 FR-5) — whether a logo is a mark on a transparent ground, which the white face re-inks in `faceInk`, or an opaque tile
 * (a badge, a disc, a rounded square), which a tint would fill into one solid square and which keeps its own colours.
 */
object LogoInk {
    /** The share of the picture that must be transparent for it to count as a mark: a disc's corners are 21 %, a wordmark is most of its box. */
    const val TRANSPARENT_SHARE = 0.30f
    private const val PROBE_PX = 24
    private const val HALF_ALPHA = 0x80

    /** [argb] are premultiplied or straight ARGB pixels; only the alpha byte is read. */
    fun isMark(argb: IntArray): Boolean {
        if (argb.isEmpty()) return false
        val clear = argb.count { (it ushr 24) < HALF_ALPHA }
        return clear.toFloat() / argb.size >= TRANSPARENT_SHARE
    }

    /** Draws [painter] into a small bitmap, stretched to a square (a Fit logo's own empty margins are transparent too) and reads it back. */
    fun isMark(painter: Painter): Boolean = runCatching {
        val bitmap = ImageBitmap(PROBE_PX, PROBE_PX)
        val size = Size(PROBE_PX.toFloat(), PROBE_PX.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), size) {
            with(painter) { draw(size) }
        }
        val pixels = IntArray(PROBE_PX * PROBE_PX)
        bitmap.readPixels(pixels)
        isMark(pixels)
    }.getOrDefault(false)
}
