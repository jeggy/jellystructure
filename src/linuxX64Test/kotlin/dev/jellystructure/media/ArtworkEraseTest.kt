package dev.jellystructure.media

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-10847 — Erase's harmonic fill (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-13.3). */
class ArtworkEraseTest {
    @Test fun `a rectangle in a flat field fills with that flat colour`() {
        val w = 64; val h = 48
        val ch = FloatArray(w * h) { 120f }
        for (y in 10 until 30) for (x in 12 until 40) ch[y * w + x] = 255f   // the unwanted text
        ArtworkErase.solve(ch, w, h, EraseRect(12, 10, 40, 30))
        for (v in ch) assertTrue(abs(v - 120f) < 0.5f, "got $v")
    }

    @Test fun `the quarter-size fill of a flat field is flat too`() {
        val w = 128; val h = 96
        val ch = FloatArray(w * h) { 77f }
        for (y in 20 until 70) for (x in 30 until 100) ch[y * w + x] = 0f
        ArtworkErase.fill(ch, w, h, EraseRect(30, 20, 100, 70))
        for (v in ch) assertTrue(abs(v - 77f) < 0.5f, "got $v")
    }

    @Test fun `a fill between two colours is a smooth ramp`() {
        val w = 80; val h = 20
        val ch = FloatArray(w * h) { i -> if (i % w < 40) 0f else 200f }
        for (y in 5 until 15) for (x in 30 until 50) ch[y * w + x] = 255f
        // Left of the box is 0, right of it 200 (both outside the box): the fill is a ramp between them.
        for (y in 0 until h) for (x in 0 until 30) ch[y * w + x] = 0f
        for (y in 0 until h) for (x in 50 until w) ch[y * w + x] = 200f
        ArtworkErase.solve(ch, w, h, EraseRect(30, 5, 50, 15))
        val row = 10
        for (x in 30 until 49) assertTrue(ch[row * w + x] <= ch[row * w + x + 1] + 0.01f, "not monotonic at $x")
        assertTrue(ch[row * w + 30] in 0f..20f, "left edge ${ch[row * w + 30]}")
        assertTrue(ch[row * w + 49] in 180f..200f, "right edge ${ch[row * w + 49]}")
        val mid = ch[row * w + 40]
        assertTrue(mid in 80f..120f, "middle $mid")
    }

    @Test fun `pixels outside the rectangle are never touched`() {
        val w = 32; val h = 32
        val before = FloatArray(w * h) { (it * 7 % 251).toFloat() }
        val ch = before.copyOf()
        ArtworkErase.fill(ch, w, h, EraseRect(8, 8, 24, 24))
        for (y in 0 until h) for (x in 0 until w) {
            if (x in 8 until 24 && y in 8 until 24) continue
            assertEquals(before[y * w + x], ch[y * w + x])
        }
    }

    @Test fun `a rectangle off the picture is clamped and one wholly off it does nothing`() {
        val ch = FloatArray(16 * 16) { 50f }
        ArtworkErase.fill(ch, 16, 16, EraseRect(-5, -5, 40, 40))
        ArtworkErase.fill(ch, 16, 16, EraseRect(100, 100, 120, 120))
        assertTrue(ch.all { it.isFinite() })
    }

    @Test fun `grain is small and deterministic`() {
        assertEquals(ArtworkErase.grain(3, 9), ArtworkErase.grain(3, 9))
        for (i in 0 until 500) assertTrue(abs(ArtworkErase.grain(i, i * 3)) <= 1.5f)
    }
}

class ArtworkErasePlanTest {
    @Test fun `the coarse region lines up on the scale and holds the rectangle with a ring`() {
        val p = ArtworkErase.plan(EraseRect(103, 57, 211, 130), 1920, 1080)!!
        assertEquals(0, p.rx % ArtworkErase.SCALE)
        assertEquals(0, p.ry % ArtworkErase.SCALE)
        assertTrue(p.rx <= 103 - 8 + 3 && p.rx + p.cw * ArtworkErase.SCALE >= 211 + 8)
        // The coarse rectangle covers the erase and leaves at least one cell on every side inside the region.
        assertTrue(p.coarse.x0 >= 1 && p.coarse.y0 >= 1 && p.coarse.x1 <= p.cw - 1 && p.coarse.y1 <= p.ch - 1, "$p")
        assertTrue(p.rx + p.coarse.x0 * ArtworkErase.SCALE <= 103 && p.rx + p.coarse.x1 * ArtworkErase.SCALE >= 211)
    }

    @Test fun `a rectangle on the picture's edge has no ring on that side`() {
        val p = ArtworkErase.plan(EraseRect(0, 0, 40, 40), 200, 100)!!
        assertEquals(0, p.rx); assertEquals(0, p.coarse.x0); assertEquals(0, p.coarse.y0)
    }

    @Test fun `a rectangle off the picture has no plan`() {
        assertEquals(null, ArtworkErase.plan(EraseRect(500, 500, 600, 600), 200, 100))
    }
}
