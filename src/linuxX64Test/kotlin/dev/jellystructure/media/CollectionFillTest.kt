package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-10850 (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-15.4) — the fill builder writes the string the brand-fill field takes and reads it back. */
class CollectionFillTest {
    @Test fun `two stops and an angle write the field's own gradient string`() {
        val f = CollectionFill(135, listOf(FillStop("#3b2a78", 0), FillStop("#15102e", 100)))
        assertEquals("linear-gradient(135deg,#3b2a78 0%,#15102e 100%)", f.css())
    }

    @Test fun `the string the field holds today is read back with its spaces`() {
        assertEquals(CollectionFill(135, listOf(FillStop("#3b2a78", 0), FillStop("#15102e", 100))), CollectionFill.parse("linear-gradient(135deg,#3b2a78,#15102e)"))
        assertEquals(CollectionFill(90, listOf(FillStop("#ff0000", 0), FillStop("#00ff00", 40), FillStop("#0000ff", 100))), CollectionFill.parse("linear-gradient( 90deg , #FF0000 0% , #00ff00 40% , #0000ff 100% )"))
    }

    @Test fun `a built fill parses back to itself`() {
        val f = CollectionFill.default.withAngle(200).withThird().withStop(1, color = "#aa5500", pos = 30)
        assertEquals(f, CollectionFill.parse(f.css()))
    }

    @Test fun `a solid colour opens as a fill from it to a darker shade`() {
        val f = CollectionFill.parse("#e50914")!!
        assertEquals("#e50914", f.stops.first().color)
        assertEquals("#5c0408", f.stops.last().color)
    }

    @Test fun `what cannot be read gives null so the builder starts from the default`() {
        assertNull(CollectionFill.parse("radial-gradient(#000,#fff)"))
        assertNull(CollectionFill.parse("red"))
        assertNull(CollectionFill.parse("linear-gradient(90deg,#000,#111,#222,#333)"))
        assertNull(CollectionFill.parse(""))
    }

    @Test fun `the angle wraps and a position is clamped and the third stop comes and goes`() {
        assertEquals(10, CollectionFill.default.withAngle(370).angle)
        assertEquals(100, CollectionFill.default.withStop(0, pos = 150).stops[0].pos)
        val three = CollectionFill.default.withThird()
        assertEquals(listOf(0, 50, 100), three.stops.map { it.pos })
        assertEquals(CollectionFill.default, three.withoutThird())
    }

    @Test fun `the collection logo is the padded tile at three times`() {
        assertEquals(672 to 282, CollectionLogoCanvas.size(0, 0, 0, 0))
        assertEquals((224 - 12 - 12) * 3 to (94 - 6 - 6) * 3, CollectionLogoCanvas.size(6, 12, 6, 12))
        assertEquals(3 to 3, CollectionLogoCanvas.size(200, 300, 200, 300))
    }

    @Test fun `the tile the canvas is cut from is Ravilo's channel button`() {
        assertEquals(dev.jellystructure.shared.tv.ChannelButtonSpec.WIDTH_DP * 3 to dev.jellystructure.shared.tv.ChannelButtonSpec.HEIGHT_DP * 3, CollectionLogoCanvas.size(0, 0, 0, 0))
    }

    // DEB-11448 — the editor's tile follows the fill builder's angle instead of forcing 135deg.
    @Test fun `the tile fill keeps the authored angle and stops`() {
        assertEquals("linear-gradient(45.0deg,#112233 0%,#445566 100%)", channelFillCss("linear-gradient(45deg, #112233 0%, #445566 100%)"))
        assertEquals("linear-gradient(90.0deg,#c4603f 0%,#4a1e44 100%)", channelFillCss(CollectionFill(90, listOf(FillStop("#c4603f", 0), FillStop("#4a1e44", 100))).css()))
        assertEquals("linear-gradient(180.0deg,#111,#222)", channelFillCss("linear-gradient(to right, #111, #222)"))
        assertEquals("#abcdef", channelFillCss(" #abcdef "))
        assertEquals("linear-gradient(135deg,#3b2a78,#15102e)", channelFillCss(null))
    }

    @Test fun `a refusal reads as a sentence`() {
        assertEquals("Unsupported file — use PNG/SVG/JPG/WebP up to 2 MB.", refusalSentence("unsupported file — use PNG/SVG/JPG/WebP up to 2 MB"))
        assertEquals("Too big.", refusalSentence("Too big. "))
        assertEquals("The upload failed.", refusalSentence("  "))
    }
}
