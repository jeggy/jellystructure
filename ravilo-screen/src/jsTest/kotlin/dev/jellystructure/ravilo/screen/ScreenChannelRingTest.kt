package dev.jellystructure.ravilo.screen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11936 (DEB-11932, FR-14, Samsung) — the shade of a channel card's focus line, decided from its inline brand colour. */
class ScreenChannelRingTest {
    @Test fun aLightSolidFillTakesTheDeepLine() = assertTrue(ScreenChannelRing.deep("#f0f0f0"))

    @Test fun aDarkSolidFillKeepsTheRing() = assertFalse(ScreenChannelRing.deep("#123456"))

    @Test fun pureWhiteIsAlreadyClearOfThreeToOne() = assertFalse(ScreenChannelRing.deep("#ffffff"))   // the ring is 3.10 : 1 on it, as ScreenPictureEdgeTest says

    @Test fun aShortHexIsReadLikeALongOne() = assertEquals(ScreenChannelRing.luminance("#ffeeaa"), ScreenChannelRing.luminance("#fea"))

    @Test fun aGradientIsTheMeanOfItsStops() {
        val mean = (ScreenChannelRing.luminance("#ffffff")!! + ScreenChannelRing.luminance("#000000")!!) / 2
        assertEquals(mean, ScreenChannelRing.luminance("linear-gradient(135deg, #ffffff 0%, #000000 100%)")!!, 1e-9)
        assertFalse(ScreenChannelRing.deep("linear-gradient(135deg, #c2185b, #4a148c)"))
        assertTrue(ScreenChannelRing.deep("linear-gradient(to right, #f5f5f5, #e8e8e8)"))
    }

    @Test fun aTranslucentStopIsLaidOverTheCard() {
        val over = ScreenChannelRing.luminance("#ffffff10")!!
        assertTrue(over < ScreenChannelRing.luminance("#ffffff")!!)
        assertNotNull(over)
    }

    @Test fun noFillOrOneThatDoesNotParseKeepsTheRing() {
        assertNull(ScreenChannelRing.luminance(null))
        assertNull(ScreenChannelRing.luminance("red"))
        assertFalse(ScreenChannelRing.deep(null))
        assertFalse(ScreenChannelRing.deep("linear-gradient(135deg)"))
    }
}
