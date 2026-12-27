package dev.jellystructure.media

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The artwork studio's crop maths (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-3, FR-13.1). Pure, so the
 * wasm admin draws it and a test checks it.
 *
 * Everything is in **source pixels**: the crop box lives on the picked picture at its own resolution, and the output
 * size is that box's size, never more than the source (FR-3.4: nothing is upscaled unless the admin presses Enlarge).
 */
data class CropBox(val x: Double, val y: Double, val w: Double, val h: Double) {
    val right get() = x + w
    val bottom get() = y + h
}

/** A target's ratio and the size under which the quiet note appears (FR-1, FR-3.4). */
enum class ArtworkTarget(val ratioW: Int, val ratioH: Int, val minW: Int, val minH: Int) {
    POSTER(2, 3, 1000, 1500),
    BACKDROP(16, 9, 1920, 1080);

    val ratio: Double get() = ratioW.toDouble() / ratioH

    companion object {
        fun of(asset: String): ArtworkTarget? = when (asset) {
            "poster" -> POSTER
            "backdrop", "fanart" -> BACKDROP
            else -> null
        }
    }
}

object ArtworkCrop {
    /** The smallest box a drag may shrink to, as a share of the source's shorter side (so a handle is never lost). */
    const val MIN_SHARE = 0.1

    /** FR-3.1: the largest box of [ratio] (w / h) that fits the source, centred. */
    fun largestBox(srcW: Int, srcH: Int, ratio: Double): CropBox {
        require(srcW > 0 && srcH > 0 && ratio > 0.0)
        val w: Double
        val h: Double
        if (srcW.toDouble() / srcH >= ratio) { h = srcH.toDouble(); w = h * ratio } else { w = srcW.toDouble(); h = w / ratio }
        return CropBox((srcW - w) / 2, (srcH - h) / 2, w, h)
    }

    /** FR-3.2: move the box by (dx, dy); it never leaves the picture, and keeps its size. */
    fun move(box: CropBox, dx: Double, dy: Double, srcW: Int, srcH: Int): CropBox {
        val nx = (box.x + dx).coerceIn(0.0, max(0.0, srcW - box.w))
        val ny = (box.y + dy).coerceIn(0.0, max(0.0, srcH - box.h))
        return box.copy(x = nx, y = ny)
    }

    /**
     * FR-3.2: resize the box to width [newW], keeping its ratio and the corner opposite the dragged one fixed
     * ([anchorRight] / [anchorBottom] say which edge stays). Clamped to the picture and to [MIN_SHARE].
     */
    fun resize(box: CropBox, newW: Double, anchorRight: Boolean, anchorBottom: Boolean, srcW: Int, srcH: Int): CropBox {
        val ratio = box.w / box.h
        val ax = if (anchorRight) box.right else box.x
        val ay = if (anchorBottom) box.bottom else box.y
        val roomW = if (anchorRight) ax else srcW - ax
        val roomH = if (anchorBottom) ay else srcH - ay
        val maxW = min(roomW, roomH * ratio)
        val minW = min(maxW, max(srcW, srcH) * MIN_SHARE * min(1.0, ratio))
        val w = newW.coerceIn(minW, maxW)
        val h = w / ratio
        return CropBox(if (anchorRight) ax - w else ax, if (anchorBottom) ay - h else ay, w, h)
    }

    /** FR-3.4: the crop's pixel size at source resolution. Never above the source, never below 1. */
    fun outputSize(box: CropBox, srcW: Int, srcH: Int): Pair<Int, Int> =
        min(srcW, max(1, box.w.roundToInt())) to min(srcH, max(1, box.h.roundToInt()))

    /** FR-3.4: whether the quiet "smaller than a TMDB poster" note shows. Information, never a block. */
    fun belowMinimum(target: ArtworkTarget, w: Int, h: Int): Boolean = w < target.minW || h < target.minH

    /** FR-13.2: Enlarge is offered when the picture is below the minimum on either side. */
    fun enlargeFactors(target: ArtworkTarget, w: Int, h: Int): List<Double> =
        if (belowMinimum(target, w, h)) listOf(1.5, 2.0) else emptyList()

    /**
     * FR-3.3: *Fit*. The whole picture goes in and bands fill the rest. [canvasW] x [canvasH] is the output canvas, the
     * smallest one of [ratio] that holds the picture at its own size (so nothing is upscaled); [picture] is where the
     * picture sits in it, and [bands] are the empty rectangles (two, or none for a picture already of the ratio).
     */
    data class FitLayout(val canvasW: Int, val canvasH: Int, val picture: CropBox, val bands: List<CropBox>)

    fun fit(srcW: Int, srcH: Int, ratio: Double): FitLayout {
        require(srcW > 0 && srcH > 0 && ratio > 0.0)
        val srcRatio = srcW.toDouble() / srcH
        if (abs(srcRatio - ratio) < 1e-9) {
            return FitLayout(srcW, srcH, CropBox(0.0, 0.0, srcW.toDouble(), srcH.toDouble()), emptyList())
        }
        return if (srcRatio > ratio) {
            // Wider than the target (a 16:9 frame into 2:3): the width is kept, bands top and bottom.
            val cw = srcW
            val ch = (srcW / ratio).roundToInt()
            val band = (ch - srcH) / 2.0
            FitLayout(cw, ch, CropBox(0.0, band, srcW.toDouble(), srcH.toDouble()), listOf(
                CropBox(0.0, 0.0, cw.toDouble(), band),
                CropBox(0.0, band + srcH, cw.toDouble(), ch - band - srcH),
            ))
        } else {
            val ch = srcH
            val cw = (srcH * ratio).roundToInt()
            val band = (cw - srcW) / 2.0
            FitLayout(cw, ch, CropBox(band, 0.0, srcW.toDouble(), srcH.toDouble()), listOf(
                CropBox(0.0, 0.0, band, ch.toDouble()),
                CropBox(band + srcW, 0.0, cw - band - srcW, ch.toDouble()),
            ))
        }
    }

    /** "720 × 1080 from a 1080p frame" (FR-3.4): the source's shorter side names the class, as a viewer would. */
    fun sizeLine(outW: Int, outH: Int, srcW: Int, srcH: Int): String =
        "$outW × $outH from a ${min(srcW, srcH)}p frame"

    /** The enlarge label (FR-13.2): "Enlarged ×2 from 720 × 1080". */
    fun enlargedLabel(factor: Double, fromW: Int, fromH: Int): String =
        "Enlarged ×${if (factor % 1.0 == 0.0) factor.toInt().toString() else factor.toString()} from $fromW × $fromH"
}
