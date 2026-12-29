package dev.jellystructure.ravilo.ui.components

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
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
    fun isMark(painter: Painter): Boolean = drawnSmall(painter, PROBE_PX)?.let { isMark(it) } ?: false
}

/** Draws [painter] into a [px] x [px] bitmap, stretched to a square, and reads it back as ARGB; null when the platform refuses. */
internal fun drawnSmall(painter: Painter, px: Int): IntArray? = runCatching {
    val bitmap = ImageBitmap(px, px)
    val size = Size(px.toFloat(), px.toFloat())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), size) {
        with(painter) { draw(size) }
    }
    IntArray(px * px).also { bitmap.readPixels(it) }
}.getOrNull()

/**
 * DEB-11706 (DEB-11324, FR-7) — how light a picture's outer band is, for the one decision that picks a picture's focus line: `focusRing` or its deeper
 * `ringDeep`. A sibling of [LogoInk]: the same small draw and read-back, once per loaded picture, never per frame or per focus move.
 */
object PictureBand {
    /** The probe is this many pixels square, so the band is [BAND_PX] of [PROBE_PX] per side: about 4 %, the 3 dp line plus about 3 dp inside it on a 150 dp tile. */
    const val PROBE_PX = 48
    const val BAND_PX = 2
    private const val HALF_ALPHA = 0x80

    /**
     * The mean relative luminance (0 black .. 1 white) of the outermost [band] pixels of a [side] x [side] picture in [argb], all the way round, counting only
     * pixels that are at least half opaque. Null when there is no such pixel (a clear picture has no edge to read).
     */
    fun luminance(argb: IntArray, side: Int = PROBE_PX, band: Int = BAND_PX): Float? {
        if (side <= 0 || argb.size < side * side) return null
        var sum = 0.0
        var n = 0
        for (y in 0 until side) for (x in 0 until side) {
            if (x >= band && x < side - band && y >= band && y < side - band) continue
            val p = argb[y * side + x]
            if ((p ushr 24) < HALF_ALPHA) continue
            sum += Color(p or (0xFF shl 24)).luminance()
            n++
        }
        return if (n == 0) null else (sum / n).toFloat()
    }

    /** [painter]'s band, null when the read is refused or the picture is clear. */
    fun luminance(painter: Painter): Float? = drawnSmall(painter, PROBE_PX)?.let { luminance(it) }

    /** The same for a bitmap already in memory (an app's banner). */
    fun luminance(bitmap: ImageBitmap): Float? = runCatching {
        val side = PROBE_PX
        val scaled = ImageBitmap(side, side)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(scaled), Size(side.toFloat(), side.toFloat())) {
            drawImage(bitmap, dstSize = IntSize(side, side))
        }
        IntArray(side * side).also { scaled.readPixels(it) }
    }.getOrNull()?.let { luminance(it) }
}
