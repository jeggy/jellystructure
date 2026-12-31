package dev.jellystructure.ravilo.screen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11707 (DEB-11324, FR-7, Samsung) — the decision that picks a picture's focus line: aurora's `#8e82ff`, or `#6b5cff` on light artwork. */
class ScreenPictureEdgeTest {
    private val side = ScreenPictureEdge.SIDE

    private fun solid(r: Int, g: Int, b: Int, a: Int = 255) = IntArray(side * side * 4) { when (it % 4) { 0 -> r; 1 -> g; 2 -> b; else -> a } }

    private fun band(r: Int, g: Int, b: Int) = ScreenPictureEdge.bandLuminance(solid(r, g, b))

    @Test fun aNearWhiteBandTakesTheDeepLine() = assertTrue(ScreenPictureEdge.deep(band(0xeb, 0xe7, 0xdd)))

    @Test fun aNearBlackBandKeepsTheRing() = assertFalse(ScreenPictureEdge.deep(band(0x10, 0x10, 0x14)))

    @Test fun pureWhiteAndPureBlackAreTheTwoEnds() {
        // The ring is 3.10 : 1 on pure white, so it is already clear there; the stand-in's cream (2.5 : 1) is where it is not.
        assertFalse(ScreenPictureEdge.deep(band(255, 255, 255)))
        assertFalse(ScreenPictureEdge.deep(band(0, 0, 0)))
        assertTrue(ScreenPictureEdge.deep(band(0xf0, 0xf0, 0xf0)))
    }

    @Test fun aMidToneBandTakesWhicheverContrastsMore() {
        // Reaches 3 : 1 in neither shade: the deeper line is chosen only when it contrasts more than the ring.
        val dark = band(0x30, 0x30, 0x40)!!
        val light = band(0xc0, 0xc0, 0xc8)!!
        assertEquals(ScreenPictureEdge.contrast(ScreenPictureEdge.luminance(0x6b, 0x5c, 0xff), dark) >
            ScreenPictureEdge.contrast(ScreenPictureEdge.luminance(0x8e, 0x82, 0xff), dark), ScreenPictureEdge.deep(dark))
        assertEquals(ScreenPictureEdge.contrast(ScreenPictureEdge.luminance(0x6b, 0x5c, 0xff), light) >
            ScreenPictureEdge.contrast(ScreenPictureEdge.luminance(0x8e, 0x82, 0xff), light), ScreenPictureEdge.deep(light))
        assertTrue(ScreenPictureEdge.deep(light))
        assertFalse(ScreenPictureEdge.deep(dark))
    }

    @Test fun noReadingKeepsTheRing() = assertFalse(ScreenPictureEdge.deep(null))

    @Test fun theBandIsTheOuterTwoPixelsAndNothingInside() {
        val pixels = solid(255, 255, 255)
        for (y in 2 until side - 2) for (x in 2 until side - 2) { val at = (y * side + x) * 4; pixels[at] = 0; pixels[at + 1] = 0; pixels[at + 2] = 0 }
        assertEquals(1.0, ScreenPictureEdge.bandLuminance(pixels)!!, 1e-9)
    }

    @Test fun aClearPictureHasNoEdgeToRead() = assertNull(ScreenPictureEdge.bandLuminance(solid(255, 255, 255, a = 0)))

    @Test fun aPictureShorterThanItsSideHasNoReading() = assertNull(ScreenPictureEdge.bandLuminance(IntArray(10), side = side))

    @Test fun halfOpaquePixelsCountAndClearerOnesDoNot() {
        assertNotNull(ScreenPictureEdge.bandLuminance(solid(255, 255, 255, a = 0x80)))
        assertNull(ScreenPictureEdge.bandLuminance(solid(255, 255, 255, a = 0x7f)))
    }

    @Test fun theDeepShadeReachesThreeToOneOnTheNearWhiteStandIn() {
        // FR-7: ringDeep is darkened until it is at least 3.2 : 1 on the near-white stand-in #ebe7dd, and the ring is not.
        val stand = ScreenPictureEdge.luminance(0xeb, 0xe7, 0xdd)
        assertTrue(ScreenPictureEdge.contrast(ScreenPictureEdge.luminance(0x6b, 0x5c, 0xff), stand) >= 3.2)
        assertTrue(ScreenPictureEdge.contrast(ScreenPictureEdge.luminance(0x8e, 0x82, 0xff), stand) < ScreenPictureEdge.MIN_CONTRAST)
    }
}
