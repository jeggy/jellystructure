package dev.jellystructure.media

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-10847 — the studio's crop maths (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-3, FR-13.1, FR-13.2). */
class ArtworkCropTest {
    private fun near(a: Double, b: Double, eps: Double = 1e-6) = assertTrue(abs(a - b) < eps, "$a != $b")

    @Test fun `the largest 2 by 3 box in a 16 by 9 frame is full height and centred`() {
        val b = ArtworkCrop.largestBox(1920, 1080, 2.0 / 3)
        near(b.h, 1080.0); near(b.w, 720.0); near(b.y, 0.0); near(b.x, (1920 - 720) / 2.0)
    }

    @Test fun `the largest 16 by 9 box in a tall picture is full width`() {
        val b = ArtworkCrop.largestBox(1000, 1500, 16.0 / 9)
        near(b.w, 1000.0); near(b.h, 562.5); near(b.x, 0.0); near(b.y, (1500 - 562.5) / 2)
    }

    @Test fun `a move is clamped to the picture and keeps the box size`() {
        val b = ArtworkCrop.largestBox(1920, 1080, 2.0 / 3)
        val left = ArtworkCrop.move(b, -5000.0, 40.0, 1920, 1080)
        near(left.x, 0.0); near(left.y, 0.0); near(left.w, b.w)
        val right = ArtworkCrop.move(b, 5000.0, 0.0, 1920, 1080)
        near(right.right, 1920.0)
    }

    @Test fun `a resize keeps the ratio and the anchored corner`() {
        val b = CropBox(600.0, 100.0, 400.0, 600.0)
        val r = ArtworkCrop.resize(b, 200.0, anchorRight = true, anchorBottom = true, srcW = 1920, srcH = 1080)
        near(r.w / r.h, 2.0 / 3); near(r.right, b.right); near(r.bottom, b.bottom); near(r.w, 200.0)
    }

    @Test fun `a resize never leaves the picture`() {
        val b = CropBox(600.0, 100.0, 400.0, 600.0)
        val r = ArtworkCrop.resize(b, 9000.0, anchorRight = false, anchorBottom = false, srcW = 1920, srcH = 1080)
        assertTrue(r.right <= 1920.0 + 1e-6 && r.bottom <= 1080.0 + 1e-6, "$r")
        near(r.w / r.h, 2.0 / 3)
        val tiny = ArtworkCrop.resize(b, 1.0, anchorRight = false, anchorBottom = false, srcW = 1920, srcH = 1080)
        assertTrue(tiny.w >= 1920 * ArtworkCrop.MIN_SHARE * 2.0 / 3 - 1e-6, "$tiny")
    }

    @Test fun `the output size is the box at source resolution and never above it`() {
        assertEquals(720 to 1080, ArtworkCrop.outputSize(ArtworkCrop.largestBox(1920, 1080, 2.0 / 3), 1920, 1080))
        assertEquals(500 to 400, ArtworkCrop.outputSize(CropBox(0.0, 0.0, 9999.0, 9999.0), 500, 400))
    }

    @Test fun `the size line names the source's class`() {
        assertEquals("720 × 1080 from a 1080p frame", ArtworkCrop.sizeLine(720, 1080, 1920, 1080))
    }

    @Test fun `the small note shows under a poster's or a backdrop's minimum only`() {
        assertTrue(ArtworkCrop.belowMinimum(ArtworkTarget.POSTER, 720, 1080))
        assertTrue(!ArtworkCrop.belowMinimum(ArtworkTarget.POSTER, 1000, 1500))
        assertTrue(ArtworkCrop.belowMinimum(ArtworkTarget.BACKDROP, 1280, 720))
        assertTrue(!ArtworkCrop.belowMinimum(ArtworkTarget.BACKDROP, 1920, 1080))
    }

    @Test fun `Enlarge is offered only below the minimum`() {
        assertEquals(listOf(1.5, 2.0), ArtworkCrop.enlargeFactors(ArtworkTarget.POSTER, 720, 1080))
        assertEquals(emptyList(), ArtworkCrop.enlargeFactors(ArtworkTarget.POSTER, 1000, 1500))
    }

    @Test fun `Fit of a 16 by 9 frame into 2 by 3 keeps the width and bands top and bottom`() {
        val f = ArtworkCrop.fit(1920, 1080, 2.0 / 3)
        assertEquals(1920 to 2880, f.canvasW to f.canvasH)
        near(f.picture.y, 900.0); near(f.picture.h, 1080.0)
        assertEquals(2, f.bands.size)
        near(f.bands[0].h, 900.0); near(f.bands[1].h, 900.0); near(f.bands[1].y, 1980.0)
        near(f.bands.sumOf { it.h } + f.picture.h, f.canvasH.toDouble())
    }

    @Test fun `Fit of a tall picture into 16 by 9 bands left and right`() {
        val f = ArtworkCrop.fit(800, 1200, 16.0 / 9)
        assertEquals(1200 * 16 / 9, f.canvasW)   // 2133
        near(f.picture.x, (f.canvasW - 800) / 2.0)
        assertEquals(2, f.bands.size)
        near(f.bands[0].w, f.picture.x)
    }

    @Test fun `Fit of a picture already of the ratio has no bands`() {
        val f = ArtworkCrop.fit(1920, 1080, 16.0 / 9)
        assertTrue(f.bands.isEmpty())
    }

    @Test fun `the enlarge label says where it came from`() {
        assertEquals("Enlarged ×2 from 720 × 1080", ArtworkCrop.enlargedLabel(2.0, 720, 1080))
        assertEquals("Enlarged ×1.5 from 720 × 1080", ArtworkCrop.enlargedLabel(1.5, 720, 1080))
    }
}
