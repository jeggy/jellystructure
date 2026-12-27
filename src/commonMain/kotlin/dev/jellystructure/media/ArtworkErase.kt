package dev.jellystructure.media

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** An erase rectangle in picture pixels, half-open: x in [x0, x1), y in [y0, y1). */
data class EraseRect(val x0: Int, val y0: Int, val x1: Int, val y1: Int) {
    val w get() = x1 - x0
    val h get() = y1 - y0
}

/**
 * FR-13.3 — Erase. Each rectangle is filled by a **harmonic (Laplace) fill from its border**: the pixels inside
 * are solved so each is the mean of its four neighbours, with the pixels just outside the rectangle held fixed. The
 * solve runs on a copy at a quarter of the size and is scaled back, so a big box costs little, and the caller adds
 * light grain ([grain]) so the patch does not read as a smooth smudge. Pure `commonMain`, so a test pins it.
 *
 * Pictures are one [FloatArray] per channel, row-major, `w * h` long.
 */
object ArtworkErase {
    const val SCALE = 4
    private const val MAX_SWEEPS = 400
    private const val OMEGA = 1.85   // successive over-relaxation: converges in a fraction of plain Gauss-Seidel's sweeps

    /** Solves [rect] on [ch] in place at full size (used on the quarter-size copy, and directly in tests). */
    fun solve(ch: FloatArray, w: Int, h: Int, rect: EraseRect) {
        val r = clamp(rect, w, h) ?: return
        // An initial guess that is already smooth: inverse-distance blend of the four border pixels, so the
        // relaxation only has to remove what the blend got wrong.
        for (y in r.y0 until r.y1) for (x in r.x0 until r.x1) {
            var sum = 0.0; var wt = 0.0
            fun add(v: Float, d: Int) { val k = 1.0 / d; sum += v * k; wt += k }
            if (r.x0 > 0) add(ch[y * w + r.x0 - 1], x - r.x0 + 1)
            if (r.x1 < w) add(ch[y * w + r.x1], r.x1 - x)
            if (r.y0 > 0) add(ch[(r.y0 - 1) * w + x], y - r.y0 + 1)
            if (r.y1 < h) add(ch[r.y1 * w + x], r.y1 - y)
            if (wt > 0) ch[y * w + x] = (sum / wt).toFloat()
        }
        for (sweep in 0 until MAX_SWEEPS) {
            var delta = 0f
            for (y in r.y0 until r.y1) for (x in r.x0 until r.x1) {
                var sum = 0f; var n = 0
                if (x > 0) { sum += ch[y * w + x - 1]; n++ }
                if (x < w - 1) { sum += ch[y * w + x + 1]; n++ }
                if (y > 0) { sum += ch[(y - 1) * w + x]; n++ }
                if (y < h - 1) { sum += ch[(y + 1) * w + x]; n++ }
                if (n == 0) continue
                val old = ch[y * w + x]
                val nv = old + (OMEGA * (sum / n - old)).toFloat()
                ch[y * w + x] = nv
                val d = if (nv > old) nv - old else old - nv
                if (d > delta) delta = d
            }
            if (delta < 0.01f) break
        }
    }

    /**
     * The shipped method: solve at a quarter of the size, scale the rectangle back up bilinearly. [ch] is changed
     * in place, and only inside [rect]. A rectangle too small to be worth a quarter-size copy is solved directly.
     */
    fun fill(ch: FloatArray, w: Int, h: Int, rect: EraseRect) {
        val r = clamp(rect, w, h) ?: return
        if (r.w < SCALE * 4 || r.h < SCALE * 4) { solve(ch, w, h, r); return }
        val cw = (w + SCALE - 1) / SCALE
        val chh = (h + SCALE - 1) / SCALE
        val small = FloatArray(cw * chh)
        for (cy in 0 until chh) for (cx in 0 until cw) {
            var s = 0f; var n = 0
            for (y in cy * SCALE until min(h, cy * SCALE + SCALE)) for (x in cx * SCALE until min(w, cx * SCALE + SCALE)) { s += ch[y * w + x]; n++ }
            small[cy * cw + cx] = s / n
        }
        // The coarse rectangle covers the fine one, so the ring it holds fixed lies outside the erased area.
        val cr = EraseRect(r.x0 / SCALE, r.y0 / SCALE, (r.x1 + SCALE - 1) / SCALE, (r.y1 + SCALE - 1) / SCALE)
        solve(small, cw, chh, cr)
        for (y in r.y0 until r.y1) for (x in r.x0 until r.x1) {
            val fx = ((x + 0.5f) / SCALE - 0.5f).coerceIn(0f, (cw - 1).toFloat())
            val fy = ((y + 0.5f) / SCALE - 0.5f).coerceIn(0f, (chh - 1).toFloat())
            val x0 = fx.toInt(); val y0 = fy.toInt()
            val x1 = min(cw - 1, x0 + 1); val y1 = min(chh - 1, y0 + 1)
            val tx = fx - x0; val ty = fy - y0
            val top = small[y0 * cw + x0] * (1 - tx) + small[y0 * cw + x1] * tx
            val bot = small[y1 * cw + x0] * (1 - tx) + small[y1 * cw + x1] * tx
            ch[y * w + x] = top * (1 - ty) + bot * ty
        }
    }

    /**
     * Where the quarter-size solve happens for [rect] in a [w] x [h] picture: the picture region to copy ([rx], [ry], [rw], [rh], on
     * a multiple of [SCALE] so cells line up), its size in coarse cells, and the erase rectangle in those cells, rounded outward so the
     * ring the solve holds fixed lies outside what is erased. The admin's canvas copies only this region, never the whole picture.
     */
    data class CoarsePlan(val rx: Int, val ry: Int, val rw: Int, val rh: Int, val cw: Int, val ch: Int, val coarse: EraseRect)

    fun plan(rect: EraseRect, w: Int, h: Int): CoarsePlan? {
        val r = clamp(rect, w, h) ?: return null
        val margin = SCALE * 2
        val rx = max(0, r.x0 - margin) / SCALE * SCALE
        val ry = max(0, r.y0 - margin) / SCALE * SCALE
        val rx1 = min(w, r.x1 + margin)
        val ry1 = min(h, r.y1 + margin)
        val cw = (rx1 - rx + SCALE - 1) / SCALE
        val ch = (ry1 - ry + SCALE - 1) / SCALE
        val coarse = EraseRect((r.x0 - rx) / SCALE, (r.y0 - ry) / SCALE, (r.x1 - rx + SCALE - 1) / SCALE, (r.y1 - ry + SCALE - 1) / SCALE)
        return CoarsePlan(rx, ry, min(w - rx, cw * SCALE), min(h - ry, ch * SCALE), cw, ch, coarse)
    }

    /** Light, deterministic grain in [-amount, +amount] for pixel (x, y), so a patch matches the picture's noise and a redraw is stable. */
    fun grain(x: Int, y: Int, amount: Float = 1.5f): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return ((n and 0xffff) / 65535f * 2f - 1f) * amount
    }

    fun toByte(v: Float): Int = v.roundToInt().coerceIn(0, 255)

    private fun clamp(r: EraseRect, w: Int, h: Int): EraseRect? {
        val c = EraseRect(max(0, r.x0), max(0, r.y0), min(w, r.x1), min(h, r.y1))
        return if (c.w > 0 && c.h > 0) c else null
    }
}
