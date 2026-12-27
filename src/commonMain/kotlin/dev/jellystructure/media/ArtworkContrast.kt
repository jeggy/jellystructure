package dev.jellystructure.media

import kotlin.math.pow

/**
 * DEB-10848 — *Readable by default* (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-10.2): the WCAG contrast between a layer's fill and the
 * picture under it. Colours are `0xRRGGBB`.
 */
object ArtworkContrast {
    /** Under this, with no edge effect, a layer says *Hard to read here*. */
    const val MIN_RATIO = 3.0

    private fun lin(c: Int): Double { val s = c / 255.0; return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }

    /** WCAG relative luminance. */
    fun luminance(rgb: Int): Double = 0.2126 * lin((rgb shr 16) and 0xFF) + 0.7152 * lin((rgb shr 8) and 0xFF) + 0.0722 * lin(rgb and 0xFF)

    /** WCAG contrast ratio, 1.0 to 21.0, in either order. */
    fun ratio(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** The average of [pixels] (`0xRRGGBB`), channel by channel. */
    fun average(pixels: IntArray): Int {
        if (pixels.isEmpty()) return 0
        var r = 0L; var g = 0L; var b = 0L
        for (p in pixels) { r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF }
        val n = pixels.size
        return ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
    }

    /** A gradient counts at its worse stop. */
    fun layerRatio(fill: TextFill, behind: Int): Double = fill.stops().minOf { ratio(it, behind) }

    /** FR-10.2: below 3 : 1 with no edge. A layer with a shadow, outline or glow shows no warning. */
    fun hardToRead(layer: TextLayer, behind: Int): Boolean = layer.edge.edge == EdgeKind.NONE && layerRatio(layer.fill, behind) < MIN_RATIO

    /** "1.2 : 1", the number the warning prints. */
    fun label(ratio: Double): String = "${(ratio * 10).toInt() / 10.0} : 1"
}
