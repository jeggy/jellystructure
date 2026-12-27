package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-10847 — the swatches the Fit fill offers (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-10.1, FR-13.1). */
class ArtworkSwatchesTest {
    @Test fun `two flat colours come back as those two colours`() {
        val px = IntArray(100) { if (it < 50) 0xFF0000 else 0x0000FF }
        assertEquals(setOf(0xFF0000, 0x0000FF), ArtworkSwatches.medianCut(px, 2).toSet())
    }

    @Test fun `neutrals end the list and are not repeated`() {
        val list = ArtworkSwatches.withNeutrals(IntArray(10) { 0xFFFFFF })
        assertEquals(listOf(0xFFFFFF, 0x000000), list)
    }

    @Test fun `the hex form is six digits`() {
        assertEquals("#0a0b0c", ArtworkSwatches.hex(0x0a0b0c))
        assertTrue(ArtworkSwatches.medianCut(IntArray(0)).isEmpty())
    }
}
