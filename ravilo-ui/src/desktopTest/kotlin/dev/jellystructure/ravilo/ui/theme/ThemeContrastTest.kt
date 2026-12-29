package dev.jellystructure.ravilo.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-5838 (FR-1, FR-2) — in Daylight and Midnight every label ink on every fill it is drawn on is 4.5 : 1 or more:
 * the primary button resting and focused, a selected chip. The pairs of all five themes are printed for the record.
 */
class ThemeContrastTest {
    private val themes = listOf("Aurora" to AuroraColors, "Midnight" to MidnightColors, "Noir" to NoirColors, "Graphite" to GraphiteColors, "Daylight" to DaylightColors)

    private fun lum(c: Color): Double {
        fun ch(v: Float): Double = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }

    private fun ratio(a: Color, b: Color): Double = lum(a).let { x -> lum(b).let { y -> (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) } }

    private fun pairs(c: RaviloColors) = listOf(
        "primary resting" to (c.onAccentDim to c.primaryRest),
        "primary focused / selected chip" to (c.onAccent to c.accent),
        "label on accentDim" to (c.onAccentDim to c.accentDim),
    )

    @Test fun `every pair of all five themes is printed`() {
        for ((name, c) in themes) for ((what, p) in pairs(c)) println("%-9s %-32s %.2f : 1".format(name, what, ratio(p.first, p.second)))
    }

    @Test fun `Daylight and Midnight read at 4_5 to 1 or more wherever a label sits on an accent fill`() {
        for ((name, c) in themes.filter { it.first == "Daylight" || it.first == "Midnight" }) {
            val resting = ratio(if (name == "Daylight") c.onAccent else c.onAccentDim, c.primaryRest)
            assertTrue(resting >= 4.5, "$name primary resting is %.2f : 1".format(resting))
            val focused = ratio(c.onAccent, c.accent)
            assertTrue(focused >= 4.5, "$name focused / selected is %.2f : 1".format(focused))
        }
    }

    @Test fun `Midnight's ink steps at the fill's midpoint and each ink reads on its own side of it`() {
        val c = MidnightColors
        // Compose's lerp (Oklab) is what the ring draws, so this is the fill the viewer sees at t = 0.5, not the spec's sRGB #128A7F.
        val mid = lerp(c.primaryRest, c.accent, 0.5f)
        val lit = ratio(c.onAccent, mid); val dim = ratio(c.onAccentDim, mid)
        println("Midnight midpoint fill %.2f : 1 with the lit ink, %.2f : 1 with white".format(lit, dim))
        assertTrue(ratio(c.onAccentDim, c.primaryRest) >= 4.5)
        assertTrue(lit >= 4.0, "the lit ink at t = 0.5 is %.2f : 1".format(lit))
        assertTrue(dim >= 4.0, "the dim ink just under t = 0.5 is %.2f : 1".format(dim))
        assertTrue(ratio(c.onAccentDim, c.accentDim) >= 4.5, "white on Midnight's accentDim")
        // Never worse than 4 : 1 anywhere on the 200 ms ease for the ink the step picks.
        for (k in 0..100) {
            val t = k / 100f
            val ink = if (t >= 0.5f) c.onAccent else c.onAccentDim
            val r = ratio(ink, lerp(c.primaryRest, c.accent, t))
            assertTrue(r >= 4.0, "t = $t reads %.2f : 1".format(r))
        }
    }

    @Test fun `the other three themes rest on their dim accent`() {
        for ((name, c) in themes.filter { it.first in listOf("Aurora", "Noir", "Graphite") }) assertTrue(c.primaryRest == c.accentDim, "$name rests on accentDim")
    }

    @Test fun `Aurora and Graphite have one ink and Noir's dim ink is white`() {
        for ((name, c) in themes.filter { it.first in listOf("Aurora", "Graphite") }) assertTrue(c.onAccentDim == c.onAccent, "$name has one ink")
        assertTrue(NoirColors.onAccentDim == Color.White, "DEB-11327 (FR-6) — Noir's label on its dim amber is white")
    }

    /** DEB-11327 (FR-6) — the label on the dim accent reads at 4.5 : 1 in every theme: on the fill a primary button rests on, and on `accentDim` itself wherever a chip is drawn on it. */
    @Test fun `onAccentDim reads at 4_5 to 1 on the dim accent in every theme`() {
        for ((name, c) in themes) {
            val onRest = ratio(c.onAccentDim, c.primaryRest)
            assertTrue(onRest >= 4.5, "$name: onAccentDim on primaryRest is %.2f : 1".format(onRest))
            // Daylight's accentDim is a pale tint a chip never carries a white label on (its primary rests on the accent): that pair is the chip piece's.
            if (name != "Daylight") {
                val onDim = ratio(c.onAccentDim, c.accentDim)
                assertTrue(onDim >= 4.5, "$name: onAccentDim on accentDim is %.2f : 1".format(onDim))
            }
        }
    }

    /** DEB-11327 (FR-1) — the ink on the white face (the theme's `text`, 17.5 : 1 or better on the dark themes). */
    @Test fun `faceInk reads at 4_5 to 1 on the face in every theme`() {
        for ((name, c) in themes) {
            val r = ratio(c.faceInk, c.text)
            println("%-9s faceInk on the face %.2f : 1".format(name, r))
            assertTrue(r >= 4.5, "$name: faceInk on text is %.2f : 1".format(r))
        }
    }

    /**
     * FR-13 (DEB-11467) — the focus face fills with `focusRing`: `faceInk` on it reads at 4.5 : 1, and it stands off `accentDim` (a selected control, in focus) by 3 : 1.
     * The four themes the owner picked B-flat in; Daylight's page-white ink on its indigo is printed with them.
     */
    @Test fun `faceInk reads on the focusRing face and the face stands off accentDim in the four dark themes`() {
        for ((name, c) in themes) println("%-9s faceInk on focusRing %.2f : 1, focusRing vs accentDim %.2f : 1".format(name, ratio(c.faceInk, c.focusRing), ratio(c.focusRing, c.accentDim)))
        for ((name, c) in themes.filter { it.first != "Daylight" }) {
            val ink = ratio(c.faceInk, c.focusRing)
            assertTrue(ink >= 4.5, "$name: faceInk on focusRing is %.2f : 1".format(ink))
            val sel = ratio(c.focusRing, c.accentDim)
            assertTrue(sel >= 3.0, "$name: focusRing against accentDim is %.2f : 1".format(sel))
        }
        assertTrue(ratio(DaylightColors.faceInk, DaylightColors.focusRing) >= 4.5, "Daylight: faceInk on focusRing")
    }
}
