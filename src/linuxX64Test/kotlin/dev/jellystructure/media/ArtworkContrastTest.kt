package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-10848 — the WCAG ratio behind *Hard to read here* (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-10.2) and the swatches (FR-10.1). */
class ArtworkContrastTest {
    @Test fun `black on white is 21 to 1 and the order does not matter`() {
        assertEquals(21.0, ArtworkContrast.ratio(0x000000, 0xFFFFFF), 1e-9)
        assertEquals(21.0, ArtworkContrast.ratio(0xFFFFFF, 0x000000), 1e-9)
        assertEquals(1.0, ArtworkContrast.ratio(0x336699, 0x336699), 1e-9)
    }

    @Test fun `white on the round's sky colour reads 1 point 2 to 1`() {
        // The round measured the title box as #deeef0 and white on it at 1.2 : 1 (its REPORT.md).
        assertEquals(1.2, ArtworkContrast.ratio(0xFFFFFF, 0xDEEEF0), 0.05)
        assertEquals("1.1 : 1", ArtworkContrast.label(1.19))
    }

    @Test fun `the average of fixed pixels is channel by channel`() {
        assertEquals(0x7F7F7F, ArtworkContrast.average(intArrayOf(0x000000, 0xFFFFFF)))
        assertEquals(0x204060, ArtworkContrast.average(intArrayOf(0x204060, 0x204060, 0x204060)))
        assertEquals(0, ArtworkContrast.average(IntArray(0)))
    }

    @Test fun `a gradient counts at its worse stop`() {
        val fill = TextFill(gradient = true, a = 0xFFFFFF, b = 0x000000)
        assertEquals(ArtworkContrast.ratio(0xFFFFFF, 0xDEEEF0), ArtworkContrast.layerRatio(fill, 0xDEEEF0), 1e-9)
    }

    @Test fun `below 3 to 1 with no edge a layer is hard to read and a shadow clears it`() {
        val sky = 0xDEEEF0
        val plain = TextLayer("x", fill = TextFill(a = 0xFFFFFF))
        assertTrue(ArtworkContrast.hardToRead(plain, sky))
        assertFalse(ArtworkContrast.hardToRead(ArtworkText.withShadow(plain), sky))
        assertFalse(ArtworkContrast.hardToRead(plain.copy(fill = TextFill(a = 0x000000)), sky))
        assertFalse(ArtworkContrast.hardToRead(plain.copy(edge = TextEdge("outline")), sky))
    }

    @Test fun `swatches from fixed pixels are the picture's colours then white and black`() {
        val px = IntArray(64 * 64) { if (it % 2 == 0) 0xC03020 else 0x2060C0 }
        val sw = ArtworkSwatches.withNeutrals(px)
        assertEquals(listOf(0xFFFFFF, 0x000000), sw.takeLast(2))
        assertTrue(0xC03020 in sw && 0x2060C0 in sw)
        assertTrue(sw.size <= 8)
    }
}
