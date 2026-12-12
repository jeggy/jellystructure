package dev.jellystructure.ravilo.desktop

import dev.jellystructure.ravilo.ui.desktop.UiScale
import dev.jellystructure.ravilo.ui.desktop.X11Scale
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * R333 (FR-R333-8, DEB-8302, acceptance 1) — the scale a Linux window is drawn at is the first valid of the user's
 * override, `GDK_SCALE` and `Xft.dpi` ÷ 96, and the window that scale gives fits the screen it opens on.
 */
class UiScaleTest {
    private fun pick(override: String? = null, gdk: String? = null, dpi: String? = null) = UiScale.choose(override, gdk) { dpi }.scale

    @Test fun `each source wins over the ones below it`() {
        assertEquals(1.25, pick(override = "1.25", gdk = "2", dpi = "163"), 0.0)
        assertEquals(2.0, pick(gdk = "2", dpi = "163"), 0.0)
        assertEquals(1.70, pick(dpi = "163"), 0.05)
        assertEquals(1.0, pick(), 0.0)
    }

    @Test fun `dpi maps to a fractional scale clamped to one to four`() {
        assertEquals(1.70, pick(dpi = "163"), 0.05)   // fractional stays fractional, never 1 or 2
        assertEquals(1.0, pick(dpi = "96"), 0.0)
        assertEquals(1.0, pick(dpi = "72"), 0.0)      // below 1.0 is taken as 1.0
        assertEquals(4.0, pick(dpi = "480"), 0.0)
        assertEquals(1.70, pick(dpi = "163.0"), 0.05)
    }

    @Test fun `empty zero negative and malformed values fall through to the next source`() {
        for (bad in listOf("", "  ", "0", "-1", "-1.5", "abc", "NaN", "Infinity")) {
            assertEquals(2.0, pick(override = bad, gdk = "2", dpi = "163"), 0.0, "override '$bad'")
            assertEquals(1.70, pick(override = bad, gdk = bad, dpi = "163"), 0.05, "override and GDK_SCALE '$bad'")
            assertEquals(1.0, pick(override = bad, gdk = bad, dpi = bad), 0.0, "all three '$bad'")
        }
        // GDK_SCALE is a whole number of 1 or more: 1.5 is not one.
        assertEquals(1.70, pick(gdk = "1.5", dpi = "163"), 0.05)
    }

    @Test fun `an override below one is used as given`() {
        assertEquals(0.9, pick(override = "0.9", gdk = "2", dpi = "163"), 0.0)
    }

    @Test fun `a lower source is not read while a higher one answers`() {
        var asked = false
        UiScale.choose("1.25", "2") { asked = true; "163" }
        UiScale.choose(null, "2") { asked = true; "163" }
        assertTrue(!asked, "no X connection is opened when an override or GDK_SCALE decides")
    }

    @Test fun `the resource database's Xft dot dpi is found among the other lines`() {
        val db = "Xft.antialias:\t1\nXft.dpi:\t163\nXft.hinting:\t1\nXcursor.size:\t24\n"
        assertEquals("163", X11Scale.xrmDpi(db))
        assertNull(X11Scale.xrmDpi("Xft.antialias:\t1\nXcursor.size:\t24\n"))
        assertNull(X11Scale.xrmDpi(""))
    }

    /** One XSETTINGS property in the byte order given: an integer, a string, then Xft/DPI (×1024). */
    private fun xsettings(msb: Boolean, dpi: Int, withDpi: Boolean = true): ByteArray {
        val out = ByteArrayOutputStream()
        fun u16(v: Int) { if (msb) { out.write(v shr 8); out.write(v) } else { out.write(v); out.write(v shr 8) } }
        fun u32(v: Int) { if (msb) { u16(v ushr 16); u16(v and 0xffff) } else { u16(v and 0xffff); u16(v ushr 16) } }
        fun name(n: String) { u16(n.length); out.write(n.toByteArray()); repeat(((n.length + 3) and 3.inv()) - n.length) { out.write(0) } }
        out.write(if (msb) 1 else 0); repeat(3) { out.write(0) }
        u32(1); u32(if (withDpi) 3 else 2)
        out.write(0); out.write(0); name("Net/CursorBlink"); u32(1); u32(1)
        out.write(1); out.write(0); name("Net/ThemeName"); u32(2); u32(5); out.write("Adwaita".toByteArray().copyOf(5)); repeat(3) { out.write(0) }
        if (withDpi) { out.write(0); out.write(0); name("Xft/DPI"); u32(3); u32(dpi * 1024) }
        return out.toByteArray()
    }

    @Test fun `XSETTINGS Xft slash DPI is read in either byte order`() {
        assertEquals(163.0, X11Scale.xsettingsXftDpi(xsettings(msb = false, dpi = 163))!!, 0.0)
        assertEquals(163.0, X11Scale.xsettingsXftDpi(xsettings(msb = true, dpi = 163))!!, 0.0)
        assertNull(X11Scale.xsettingsXftDpi(xsettings(msb = false, dpi = 163, withDpi = false)))
        assertNull(X11Scale.xsettingsXftDpi(ByteArray(0)))
        assertNull(X11Scale.xsettingsXftDpi(xsettings(msb = false, dpi = 163).copyOf(30)))   // cut short: no crash
    }

    @Test fun `a window saved maximised at 1x opens inside the work area at 1_7 and the minimum holds`() {
        val scale = 1.7f
        val workW = 1779f; val workH = 1112f   // logical: the physical work area ÷ 1.7
        val (w, h) = WindowBounds.fit(3024f, 1890f, workW, workH)
        assertTrue(w <= workW && h <= workH, "$w × $h inside $workW × $workH")
        assertEquals(workW, w); assertEquals(workH, h)
        assertTrue(w * scale <= workW * scale + 0.01f && h * scale <= workH * scale + 0.01f, "and so in device pixels")
        // The 1280 × 800 default needs no shrinking where it fits, and is shrunk where it does not.
        assertEquals(1280f to 800f, WindowBounds.fit(1280f, 800f, workW, workH))
        assertEquals(1000f to 600f, WindowBounds.fit(1280f, 800f, 1000f, 600f))
        // The 360 × 600 minimum beats a work area smaller than it.
        assertEquals(360f to 600f, WindowBounds.fit(2000f, 2000f, 200f, 300f))
        assertEquals(360f to 600f, WindowBounds.fit(100f, 100f, 1779f, 1112f))
    }
}
