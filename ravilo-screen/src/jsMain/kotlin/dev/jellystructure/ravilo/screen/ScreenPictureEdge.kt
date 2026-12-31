package dev.jellystructure.ravilo.screen

import kotlinx.browser.document
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLImageElement
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * DEB-11707 (DEB-11324, FR-7, Samsung bullet) — which shade a picture's focus line is drawn in. `#8e82ff` is under 3 : 1 on a near-white poster, so on light artwork the
 * line takes `#6b5cff` (aurora's `ringDeep`): one extra class, `ring-deep`, on the picture's target, which `screen.css` turns into the deeper `::after` line. The rule is
 * `PictureEdge.pick`'s (ravilo-ui), restated here because this module takes no Compose: the same 3 : 1, the same 48 px probe with a 2 px band, the same half-alpha cut.
 *
 * The reading is made from a SECOND, anonymous-CORS load of the same URL, never from the tile's own `<img>`: the pictures come from the server's origin, not the widget's,
 * so a canvas drawn from the visible image would be tainted, and asking the visible image for CORS would make a server that refuses it lose the picture. The second load
 * only ever fails quietly; the tile keeps the shipped ring then, and shows its picture as it always did.
 */
internal object ScreenPictureEdge {
    /** The contrast a focus line is meant to reach against the picture it sits on (FR-7's rule, `PictureEdge.MIN_CONTRAST`). */
    const val MIN_CONTRAST = 3.0
    const val SIDE = 48
    const val BAND = 2
    private const val HALF_ALPHA = 0x80
    private const val RING = 0x8e82ff
    private const val DEEP = 0x6b5cff
    const val CLASS = "ring-deep"

    /** Relative luminance (0 black .. 1 white) of an sRGB colour, as WCAG defines it. */
    fun luminance(r: Int, g: Int, b: Int): Double {
        fun channel(v: Int): Double { val c = v / 255.0; return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    private fun luminance(rgb: Int) = luminance((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF)

    fun contrast(a: Double, b: Double): Double = (max(a, b) + 0.05) / (min(a, b) + 0.05)

    /**
     * The mean relative luminance of the outermost [band] pixels of a [side] x [side] picture, all the way round, from [rgba] (four bytes a pixel, as a canvas gives them),
     * counting only pixels that are at least half opaque. Null when there is none (a clear picture has no edge to read).
     */
    fun bandLuminance(rgba: IntArray, side: Int = SIDE, band: Int = BAND): Double? {
        if (side <= 0 || rgba.size < side * side * 4) return null
        var sum = 0.0
        var n = 0
        for (y in 0 until side) for (x in 0 until side) {
            if (x >= band && x < side - band && y >= band && y < side - band) continue
            val at = (y * side + x) * 4
            if (rgba[at + 3] < HALF_ALPHA) continue
            sum += luminance(rgba[at], rgba[at + 1], rgba[at + 2])
            n++
        }
        return if (n == 0) null else sum / n
    }

    /** Whether the line takes the deeper shade on a band of luminance [band]: the ring is under 3 : 1 on it and the deep shade contrasts more. No reading is the ring. */
    fun deep(band: Double?): Boolean {
        if (band == null) return false
        val onRing = contrast(luminance(RING), band)
        return onRing < MIN_CONTRAST && contrast(luminance(DEEP), band) > onRing
    }

    /** url -> whether it took the deep line; a refused or failed read is cached as false, so a tile that leaves and comes back does not ask again. */
    private val verdicts = HashMap<String, Boolean>()

    /** Reads [img]'s band once when it loads and marks the picture's target. A tile whose image is re-created (FR-42's slots) is a new load, and hits [verdicts]. */
    fun watch(img: HTMLElement) {
        img.addEventListener("load", { read(img) })
    }

    private fun targetOf(img: HTMLElement): HTMLElement? {
        var node = img.parentElement
        while (node != null && !node.classList.contains("shell-target")) node = node.parentElement
        return node as? HTMLElement
    }

    /** Sets the class, and `data-ring-read` on every outcome (deep, kept, refused): the picture's read has finished, which a test waits for before it counts DOM changes. */
    private fun mark(target: HTMLElement, deep: Boolean) {
        if (deep) target.classList.add(CLASS) else target.classList.remove(CLASS)
        target.setAttribute("data-ring-read", if (deep) "deep" else "ring")
    }

    private fun read(img: HTMLElement) {
        val url = img.getAttribute("src")?.takeIf { it.isNotBlank() } ?: return
        val target = targetOf(img) ?: return
        verdicts[url]?.let { mark(target, it); return }
        val probe = document.createElement("img") as HTMLImageElement
        probe.crossOrigin = "anonymous"
        probe.addEventListener("error", { verdicts[url] = false; mark(target, false) })
        probe.addEventListener("load", {
            val deep = runCatching { deep(bandLuminance(pixelsOf(probe))) }.getOrDefault(false)   // a tainted canvas throws on the read: the shipped ring
            verdicts[url] = deep
            mark(target, deep)
        })
        probe.src = url
    }

    private fun pixelsOf(picture: HTMLImageElement): IntArray {
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        canvas.width = SIDE
        canvas.height = SIDE
        val context = canvas.getContext("2d") as CanvasRenderingContext2D
        context.drawImage(picture, 0.0, 0.0, SIDE.toDouble(), SIDE.toDouble())
        val data = context.getImageData(0.0, 0.0, SIDE.toDouble(), SIDE.toDouble()).data.asDynamic()
        return IntArray(SIDE * SIDE * 4) { data[it].unsafeCast<Int>() }
    }
}
