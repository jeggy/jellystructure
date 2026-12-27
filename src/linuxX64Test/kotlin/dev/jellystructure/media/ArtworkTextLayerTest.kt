package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10848 — the studio's text layers (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-4, FR-11). Titles here are invented. */
class ArtworkTextLayerTest {
    /** Ten pixels a character at 100 px, so a width is easy to read off. */
    private val measure: (String, Double) -> Double = { s, px -> s.length * px * 0.1 }

    @Test fun `a new layer carries the stored title verbatim`() {
        assertEquals("The Evening Hour — Season 2", ArtworkText.newLayer("The Evening Hour — Season 2").text)
        assertEquals("", ArtworkText.newLayer("").text)
    }

    @Test fun `a line within the margin stays as typed`() {
        val l = ArtworkText.layout(TextLayer("Short", size = 0.1), 400.0, 600.0, measure)
        assertEquals(listOf("Short"), l.lines)
        assertFalse(l.shrunk)
        assertEquals(60.0, l.fontPx, 1e-9)
    }

    @Test fun `a long title wraps between words at the safe margin and keeps its size`() {
        // 400 px wide: the margin leaves 360. At 60 px a character is 6 px, so 60 characters fit.
        val text = "The Evening Hour of Many Quiet Lanterns and the Slow River Home"
        val l = ArtworkText.layout(TextLayer(text, size = 0.1), 400.0, 600.0, measure)
        assertTrue(l.lines.size > 1)
        assertTrue(l.lines.all { measure(it, l.fontPx) <= 360.0 })
        assertEquals(text, l.lines.joinToString(" "))
        assertEquals(60.0, l.fontPx, 1e-9)
        assertFalse(l.shrunk)
    }

    @Test fun `pressing Left or Right moves the anchor to the margin so the text stays inside the picture`() {
        val text = "The Evening Hour of Many Quiet Lanterns and the Slow River Home"
        for (t in listOf("Short", text)) {
            for (a in TextAlign.entries) {
                val l = ArtworkText.withAlign(TextLayer(t, size = 0.1), a)
                val lay = ArtworkText.layout(l, 400.0, 600.0, measure)
                assertEquals(a.key, l.align)
                assertTrue(lay.left >= 20.0 - 1e-9, "$a left ${lay.left}")
                assertTrue(lay.left + lay.width <= 380.0 + 1e-9, "$a right ${lay.left + lay.width}")
            }
        }
        assertEquals(ArtworkText.MARGIN, ArtworkText.withAlign(TextLayer("A"), TextAlign.LEFT).x, 1e-9)
        assertEquals(1 - ArtworkText.MARGIN, ArtworkText.withAlign(TextLayer("A"), TextAlign.RIGHT).x, 1e-9)
        assertEquals(0.5, ArtworkText.withAlign(TextLayer("A", align = "left", x = 0.05), TextAlign.CENTER).x, 1e-9)
    }

    @Test fun `pressing the alignment a layer already has leaves it where the admin put it`() {
        val l = TextLayer("A", align = "left", x = 0.3)
        assertEquals(l, ArtworkText.withAlign(l, TextAlign.LEFT))
    }

    @Test fun `a single word wider than the margin shrinks the layer until it fits and says so`() {
        val l = ArtworkText.layout(TextLayer("Short Unbelievablylongwordindeed", size = 0.4), 400.0, 600.0, measure)
        assertTrue(l.shrunk)
        assertTrue(l.fontPx < 240.0)
        assertTrue(l.lines.all { measure(it, l.fontPx) <= 360.0 + 1e-6 })
    }

    @Test fun `an explicit newline is kept`() {
        assertEquals(listOf("One", "Two"), ArtworkText.layout(TextLayer("One\nTwo"), 400.0, 600.0, measure).lines)
    }

    @Test fun `the anchor is the centre the left edge or the right edge by alignment`() {
        val c = ArtworkText.layout(TextLayer("abcd", size = 0.1, x = 0.5), 400.0, 600.0, measure)
        assertEquals(200.0 - c.width / 2, c.left, 1e-9)
        val l = ArtworkText.layout(TextLayer("abcd", size = 0.1, x = 0.1, align = "left"), 400.0, 600.0, measure)
        assertEquals(40.0, l.left, 1e-9)
        val r = ArtworkText.layout(TextLayer("abcd", size = 0.1, x = 0.9, align = "right"), 400.0, 600.0, measure)
        assertEquals(360.0 - r.width, r.left, 1e-9)
    }

    @Test fun `a box near the centre snaps to it and shows the guide`() {
        val s = ArtworkText.snap(left = 0.30, top = 0.4, width = 0.405, height = 0.1)   // centre 0.5025
        assertEquals(-0.0025, s.dx, 1e-9)
        assertTrue(SnapGuide.CENTRE in s.guides)
    }

    @Test fun `a box near the safe margin snaps to it`() {
        val left = ArtworkText.snap(left = 0.058, top = 0.4, width = 0.3, height = 0.1)
        assertEquals(-0.008, left.dx, 1e-9)
        assertTrue(SnapGuide.LEFT in left.guides)
        val bottom = ArtworkText.snap(left = 0.3, top = 0.84, width = 0.3, height = 0.1)   // bottom 0.94 -> 0.95
        assertEquals(0.01, bottom.dy, 1e-9)
        assertTrue(SnapGuide.BOTTOM in bottom.guides)
        val right = ArtworkText.snap(left = 0.64, top = 0.4, width = 0.3, height = 0.1)    // right 0.94 -> 0.95
        assertTrue(SnapGuide.RIGHT in right.guides)
    }

    @Test fun `a box away from every line does not snap`() {
        val s = ArtworkText.snap(left = 0.2, top = 0.3, width = 0.2, height = 0.1)
        assertEquals(0.0, s.dx); assertEquals(0.0, s.dy); assertTrue(s.guides.isEmpty())
    }

    @Test fun `the arrow keys nudge a percent and Shift five`() {
        val l = TextLayer("x", x = 0.5, y = 0.5)
        assertEquals(0.51, ArtworkText.nudge(l, 1, 0, far = false).x, 1e-9)
        assertEquals(0.45, ArtworkText.nudge(l, 0, -1, far = true).y, 1e-9)
        assertEquals(1.0, ArtworkText.nudge(l.copy(x = 0.99), 1, 0, far = true).x)
    }

    @Test fun `undo goes at least twenty deep and redo returns`() {
        val h = UndoHistory<Int>()
        var cur = 0
        for (i in 1..25) { h.record(cur); cur = i }
        var back = 0
        while (true) { cur = h.undo(cur) ?: break; back++ }
        assertTrue(back >= 20)
        assertEquals(0, cur)
        assertEquals(1, h.redo(cur))
    }

    @Test fun `a new change clears what could be redone and the oldest drops past the limit`() {
        val h = UndoHistory<Int>(limit = 3)
        for (i in 0 until 5) h.record(i)
        assertEquals(3, h.depth)
        h.undo(9)
        assertTrue(h.canRedo)
        h.record(9)
        assertFalse(h.canRedo)
        assertNull(UndoHistory<Int>().undo(0))
    }

    @Test fun `a style template with a missing token leaves it empty and names it`() {
        val f = ArtworkText.fillTemplate("{title} · {year}", mapOf("title" to "The Evening Hour", "year" to null))
        assertEquals("The Evening Hour · ", f.text)
        assertEquals(listOf("year"), f.missing)
        assertEquals(listOf("season_name"), ArtworkText.fillTemplate("{season_name}", mapOf("season_name" to "  ")).missing)
        val ok = ArtworkText.fillTemplate("Season {season}", mapOf("season" to "2"))
        assertEquals("Season 2", ok.text); assertTrue(ok.missing.isEmpty())
    }

    @Test fun `applying a style adds a layer with its look and the template filled`() {
        val src = TextLayer("Typed", font = "bebas-neue", size = 0.12, y = 0.1, fill = TextFill(true, 0xFFFFFF, 0xF2D48A, 180), edge = TextEdge("shadow", 0, 60))
        val style = ArtworkText.styleOf(src, "{title}")
        val (layer, missing) = ArtworkText.fromStyle(style, mapOf("title" to "Another Title"))
        assertEquals("Another Title", layer.text)
        assertEquals(src.copy(text = "Another Title"), layer)
        assertTrue(missing.isEmpty())
    }

    @Test fun `restyling the selected layer keeps its own text`() {
        val style = StyleSpec(template = "{title}", font = "caveat", size = 0.07)
        val r = ArtworkText.restyle(TextLayer("Kept"), style)
        assertEquals("Kept", r.text); assertEquals("caveat", r.font); assertEquals(0.07, r.size)
    }

    @Test fun `a glyph the font lacks is named and Latin-1 and Latin Extended-A are covered`() {
        assertEquals(listOf('Ж'), ArtworkText.missingGlyphs(PosterFont.BEBAS_NEUE, "AЖA"))
        assertTrue(ArtworkText.missingGlyphs(PosterFont.CAVEAT, "Čđšžć Ærø Þórr — “quoted” … €").isEmpty())
        assertEquals(listOf('漢'), ArtworkText.missingGlyphs(PosterFont.PLAYFAIR, "A漢\n漢"))
    }

    @Test fun `every font covers the Serbian and Croatian letters and the per-font gaps are named`() {
        for (font in PosterFont.entries) assertTrue(ArtworkText.missingGlyphs(font, "Čeština Đ ć ž š Č Ć Š Ž đ").isEmpty(), font.key)
        assertEquals(listOf('ſ'), ArtworkText.missingGlyphs(PosterFont.BEBAS_NEUE, "ſ"))
        assertEquals(listOf('ſ'), ArtworkText.missingGlyphs(PosterFont.CAVEAT, "ſ"))
        assertTrue(ArtworkText.missingGlyphs(PosterFont.ARCHIVO_BLACK, "ſ").isEmpty())
        assertEquals(listOf('„'), ArtworkText.missingGlyphs(PosterFont.PLAYFAIR, "„"))
        assertTrue(ArtworkText.missingGlyphs(PosterFont.SPACE_GROTESK, "„ “").isEmpty())
    }

    @Test fun `the logo is the layers' bounds plus four percent and at least 800 px wide`() {
        val a = TextLayout(listOf("a"), 10.0, 11.0, 100.0, 50.0, 200.0, 40.0, false, listOf(200.0))
        val b = TextLayout(listOf("b"), 10.0, 11.0, 150.0, 120.0, 100.0, 30.0, false, listOf(100.0))
        val box = assertNotNull(ArtworkText.bounds(listOf(a, b), 0.04))
        // 100..300 wide (200), 50..150 tall (100): padding is 4 % of the larger side, 8 px.
        assertEquals(92.0, box.x, 1e-9); assertEquals(42.0, box.y, 1e-9)
        assertEquals(216.0, box.w, 1e-9); assertEquals(116.0, box.h, 1e-9)
        assertEquals(800.0 / 216.0, ArtworkText.logoScale(box.w), 1e-9)
        assertEquals(1.0, ArtworkText.logoScale(2000.0))
        assertNull(ArtworkText.bounds(emptyList(), 0.04))
    }

    @Test fun `Add shadow sets a shadow at the default strength`() {
        val l = ArtworkText.withShadow(TextLayer("x"))
        assertEquals(EdgeKind.SHADOW, l.edge.edge)
        assertEquals(TextEdge.DEFAULT_STRENGTH, l.edge.strength)
    }

    @Test fun `size and letter spacing stay in their ranges`() {
        assertEquals(ArtworkText.MAX_SIZE, ArtworkText.withSize(TextLayer("x"), 5.0).size)
        assertEquals(ArtworkText.MIN_SPACING, ArtworkText.withSpacing(TextLayer("x"), -1.0).spacing)
        assertEquals(ArtworkText.MAX_SPACING, ArtworkText.withSpacing(TextLayer("x"), 1.0).spacing)
    }
}
