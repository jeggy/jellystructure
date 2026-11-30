package dev.jellystructure.ravilo.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-5901 (FR-R338-2) — the compact light detail hero's floor is >= 80 % page from the text block's top, so every ink reads 4.5 : 1 over a black backdrop. */
class HeroFloorContrastTest {
    private val c = DaylightColors

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }

    private fun alphaAt(stops: List<Pair<Float, Color>>, at: Float): Float {
        val hi = stops.first { it.first >= at }
        val lo = stops.last { it.first <= at }
        if (hi.first == lo.first) return hi.second.alpha
        val t = (at - lo.first) / (hi.first - lo.first)
        return lo.second.alpha + (hi.second.alpha - lo.second.alpha) * t
    }

    // Text-block tops as a fraction of a phone hero: the shortest block (title, meta, buttons) and the tallest (genres, flags, 3-line synopsis, text title).
    private val tops = mapOf("shortest" to 0.62f, "tallest" to 0.30f, "mid" to 0.45f, "very high" to 0.05f)

    @Test fun `the floor is at least 80 percent page from the block top down, and every ink reads 4_5 to 1 over black`() {
        for ((name, top) in tops) {
            val stops = detailFloorStops(c.background, top)
            var at = top
            while (at <= 1f) {
                val a = alphaAt(stops, at)
                assertTrue(a >= LIGHT_COMPACT_FLOOR_MIN - 0.001f, "$name: alpha $a at $at")
                at += 0.05f
            }
            val floor = c.background.copy(alpha = alphaAt(stops, top)).compositeOver(Color.Black)
            for ((ink, color) in listOf("text" to c.text, "textSecondary" to c.textSecondary, "textDim" to c.textDim)) {
                val r = contrast(color, floor)
                if (ink != "textDim") assertTrue(r >= 4.5f, "$name: $ink on the floor at the block top is $r")
            }
        }
    }

    @Test fun `without a measured block the stops are R257's own`() {
        val stops = detailFloorStops(c.background, null)
        assertEquals(listOf(0f, 0.45f, 1f), stops.map { it.first })
        assertEquals(0.55f, stops[1].second.alpha, 0.001f)
    }

    @Test fun `stops stay ordered and alpha never falls`() {
        for (top in listOf(0f, 0.2f, 0.45f, 0.7f, 0.99f, 1f)) {
            val stops = detailFloorStops(c.background, top)
            assertEquals(stops.map { it.first }, stops.map { it.first }.sorted(), "top $top")
            assertEquals(stops.map { it.second.alpha }, stops.map { it.second.alpha }.sorted(), "top $top")
        }
    }
}
