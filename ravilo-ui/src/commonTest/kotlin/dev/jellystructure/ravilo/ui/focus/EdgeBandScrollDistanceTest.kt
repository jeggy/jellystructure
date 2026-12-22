package dev.jellystructure.ravilo.ui.focus

import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * R367 (FR-R367-3) — the framing rule converges: for every caller's band, every list height that matters and every
 * target size, one step from any start reaches a resting position (distance 0). Pure; no Compose.
 *
 * List heights (dp): 540 (the TV), 338 (Discover's list on the TV, dev review item 3), 600 (a 600 dp-tall desktop
 * window) and 398 (Discover's list in that window); densities 1 and 2.
 */
class EdgeBandScrollDistanceTest {
    private val lists = listOf(540f, 338f, 600f, 398f)
    private val densities = listOf(1f, 2f)
    private val eps = 0.01f

    private fun f(band: EdgeBand, d: Float, offset: Float, size: Float, container: Float) =
        edgeBandScrollDistance(offset, size, container, band.topInsetDp * d, container * band.centerLineFraction, band.peekDp * d)

    /** 50 integer starting offsets spread over −1.5 × to +1.5 × the container. */
    private fun starts(container: Float) = (0 until 50).map { i -> (-1.5f * container + i * (3f * container / 49f)).toInt().toFloat() }

    private fun forEachCase(block: (band: EdgeBand, d: Float, container: Float, size: Float) -> Unit) {
        for (band in EDGE_BANDS) for (d in densities) for (listDp in lists) {
            val container = listDp * d
            var sizeDp = 40f
            while (sizeDp <= 1.5f * listDp) { block(band, d, container, sizeDp * d); sizeDp += 1f }
        }
    }

    @Test fun everyCallerRestsAfterOneStep() {
        var failures = 0
        var first: String? = null
        forEachCase { band, d, container, size ->
            for (start in starts(container)) {
                val next = start - f(band, d, start, size, container)
                val again = f(band, d, next, size, container)
                if (abs(again) > eps) {
                    failures++
                    if (first == null) first = "band=$band d=$d container=$container size=$size start=$start → $next, then $again"
                }
            }
        }
        if (failures > 0) fail("$failures cases move again after one step; first: $first")
    }

    @Test fun aTargetThatFitsRestsInTheBandWithItsBottomOnScreen() {
        forEachCase { band, d, container, size ->
            if (band.centerLineFraction <= 0f) return@forEachCase
            val top = band.topInsetDp * d
            if (size > container - top) return@forEachCase
            val center = container * band.centerLineFraction
            for (start in starts(container)) {
                val rest = start - f(band, d, start, size, container)
                assertTrue(rest >= top - eps && rest <= maxOf(top, minOf(center, container - size)) + eps, "$band rest=$rest size=$size")
                assertTrue(rest + size <= container + eps, "$band bottom on screen: rest=$rest size=$size container=$container")
            }
        }
    }

    @Test fun aTargetTooTallRestsAtTheInsetWithNoPeek() {
        forEachCase { band, d, container, size ->
            if (band.centerLineFraction <= 0f) return@forEachCase
            val top = band.topInsetDp * d
            if (size <= container - top) return@forEachCase
            for (start in starts(container)) {
                val rest = start - f(band, d, start, size, container)
                assertEquals(top, rest, eps, "$band size=$size container=$container start=$start")
            }
        }
        // Request's 357 dp row in a 338 dp list rests with its heading at the list's top.
        assertEquals(0f, 200f - f(EdgeBand.DISCOVER_REQUEST, 1f, 200f, 357f, 338f), eps)
    }

    @Test fun aBandOffRevealNeverPushesTheTopAboveTheInset() {
        forEachCase { band, d, container, size ->
            if (band.centerLineFraction > 0f) return@forEachCase
            val top = band.topInsetDp * d
            for (start in starts(container)) {
                val rest = start - f(band, d, start, size, container)
                assertTrue(rest >= top - eps, "$band rest=$rest top=$top size=$size")
            }
        }
    }

    @Test fun aDiscoverRowAndItsTileAgreeOnOnePosition() {
        // Discover's numbers (dev review item 3): a Request row of 357 dp whose tile (283 dp) starts 54 dp below it.
        for (listDp in listOf(338f, 398f)) {
            val band = EdgeBand.DISCOVER_REQUEST
            fun fRow(rowTop: Float) = f(band, 1f, rowTop, 357f, listDp)
            fun fTile(rowTop: Float) = f(band, 1f, rowTop + 54f, 283f, listDp)
            for (start in starts(listDp)) {
                var a = start; a -= fRow(a); a -= fTile(a); a -= fRow(a)      // row, then tile
                var b = start; b -= fTile(b); b -= fRow(b); b -= fTile(b)     // tile, then row
                assertEquals(a, b, eps, "list=$listDp start=$start")
                assertEquals(0f, fRow(a), eps); assertEquals(0f, fTile(a), eps)
            }
        }
        // At 338 the row's top rests at 0, its last caption line inside the list.
        assertEquals(0f, 300f - f(EdgeBand.DISCOVER_REQUEST, 1f, 300f, 357f, 338f), eps)
    }

    /**
     * DEB-9891 (FR-R367-4) — a title page's row asks for a rect that ends 48 dp under its last line. Compose re-reads the
     * rule every frame and stops where it answers 0, so the promise is about **every** offset the rule calls rest: there
     * the row's last line is clear of the bottom edge and the target's top is not under the bar. The page's rows (dp):
     * the target's top and height in its row, and the row's height (20 dp of track padding under the last line).
     */
    @Test fun aTitlePageRowRestsWithItsLastLineClearOfTheBottomEdge() {
        data class RowCase(val name: String, val top: Float, val height: Float, val rowHeight: Float)
        val rows = listOf(
            RowCase("an episode card", 20f, 239f, 330f), RowCase("the chip under it", 265f, 45f, 330f),
            RowCase("a cast face", 20f, 150f, 190f), RowCase("a poster", 20f, 275f, 315f),
        )
        val band = EdgeBand.DETAIL
        for (d in densities) for (listDp in listOf(540f, 600f)) {
            val container = listDp * d
            val edge = 48f * d
            for (row in rows) {
                val asked = rowRequestAboveBottomEdge(Rect(0f, row.top * d, 100f * d, (row.top + row.height) * d), row.rowHeight * d, 20f * d, edge)
                val lastLine = (row.rowHeight - 20f) * d
                assertEquals(lastLine + edge, asked.bottom, eps, "${row.name}: the request ends $edge under the last line")
                assertEquals(row.top * d, asked.top, eps, "${row.name}: the request keeps the target's top")
                var rowTop = -1.5f * container
                while (rowTop <= 1.5f * container) {
                    val distance = f(band, d, rowTop + asked.top, asked.height, container)
                    val clear = rowTop + lastLine <= container - edge + eps
                    if (abs(distance) <= eps) {
                        assertTrue(clear, "${row.name} rests with its last line ${container - rowTop - lastLine} px above the bottom (d=$d list=$listDp)")
                        assertTrue(rowTop + asked.top >= band.topInsetDp * d - eps, "${row.name} rests with its top under the bar")
                    } else if (distance > 0f) {
                        assertTrue(!clear, "${row.name} is clear of the edge and still scrolls down by $distance (d=$d list=$listDp rowTop=$rowTop)")
                    }
                    rowTop += 1f
                }
                // One step from anywhere is a resting place too (FR-R367-3 holds for the stretched rect).
                for (start in starts(container)) {
                    val rest = start - f(band, d, start + asked.top, asked.height, container)
                    assertEquals(0f, f(band, d, rest + asked.top, asked.height, container), eps, "${row.name} start=$start")
                }
            }
            // A card and the chip under it ask for the same bottom: after the card's reveal the chip asks for nothing.
            val card = rowRequestAboveBottomEdge(Rect(0f, 20f * d, 100f * d, 259f * d), 330f * d, 20f * d, edge)
            val chip = rowRequestAboveBottomEdge(Rect(0f, 265f * d, 100f * d, 310f * d), 330f * d, 20f * d, edge)
            assertEquals(card.bottom, chip.bottom, eps)
            for (start in starts(container).filter { it + card.bottom > container }) {
                val rest = start - f(band, d, start + card.top, card.height, container)
                assertEquals(0f, f(band, d, rest + chip.top, chip.height, container), eps, "the chip moves the page after its card (start=$start)")
            }
        }
        // A target taller than its row's last line (none today) still gets the edge under its own bottom.
        assertEquals(148f, rowRequestAboveBottomEdge(Rect(0f, 0f, 10f, 100f), 90f, 20f, 48f).bottom, eps)
    }

    /** Today's body before R367, frozen here: where it had a resting point, the new rule answers the same. */
    private fun oldBody(offset: Float, size: Float, containerSize: Float, topPx: Float, centerPx: Float, peekPx: Float): Float = when {
        offset < topPx -> offset - topPx
        centerPx > 0f && offset > centerPx -> offset - centerPx
        offset + size > containerSize -> offset + size - containerSize + peekPx
        else -> 0f
    }

    @Test fun identicalToTodayWhereTodayHadARestingPoint() {
        for (band in listOf(EdgeBand.HOME, EdgeBand.CHANNEL, EdgeBand.DETAIL)) for (container in listOf(540f, 600f)) {
            val top = band.topInsetDp; val peek = band.peekDp; val center = container * band.centerLineFraction
            val maxSize = if (center > 0f) container - center else container - top - peek
            var size = 40f
            while (size <= maxSize) {
                var offset = -1.5f * container
                while (offset <= 1.5f * container) {
                    assertEquals(oldBody(offset, size, container, top, center, peek), edgeBandScrollDistance(offset, size, container, top, center, peek), eps,
                        "$band container=$container size=$size offset=$offset")
                    offset += 7f
                }
                size += 1f
            }
        }
    }
}
