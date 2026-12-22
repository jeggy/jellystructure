package dev.jellystructure.ravilo.ui.focus

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * DEB-9909 (FR-1) — Coming Soon's framing rule with the whole-or-gone correction on top: from any scroll position, one
 * step for any target ends with the leading block whole or not drawn, and the step after it is 0. Pure; no Compose.
 *
 * The model is the page: a block [head] high, then rows [row] high, in a list [container] high scrolled by `s`.
 * A target is a whole row (the row's own request) or a card inside it (the focused tile's).
 */
class WholeOrGoneScrollDistanceTest {
    private val band = EdgeBand.DISCOVER_COMING_SOON
    private val eps = 0.01f

    private fun step(offset: Float, size: Float, container: Float, headOffset: Float, head: Float, d: Float): Float {
        val rule = edgeBandScrollDistance(offset, size, container, band.topInsetDp * d, container * band.centerLineFraction, band.peekDp * d)
        return wholeOrGoneScrollDistance(rule, offset, size, container, headOffset, head)
    }

    @Test fun aDistanceThatLeavesTheBlockWholeStands() {
        assertEquals(0f, wholeOrGoneScrollDistance(0f, offset = 130f, size = 190f, containerSize = 600f, headOffset = 0f, headSize = 130f))
    }

    @Test fun aDistanceThatTakesTheBlockOutStands() {
        assertEquals(200f, wholeOrGoneScrollDistance(200f, offset = 320f, size = 190f, containerSize = 297f, headOffset = 0f, headSize = 130f))
    }

    @Test fun aTargetBelowACutBlockPutsItsRowFirstUnderTheEdge() {
        // The band asks for 41: the block would show its lower 89. The answer is the block's whole height.
        assertEquals(130f, wholeOrGoneScrollDistance(41f, offset = 130f, size = 190f, containerSize = 297f, headOffset = 0f, headSize = 130f))
    }

    @Test fun aTargetInsideACutBlockBringsTheBlockBackWhole() {
        // A date under the chips, focused from below: the band asks for the date's top on the edge, the answer is the block's.
        assertEquals(-130f, wholeOrGoneScrollDistance(-80f, offset = -80f, size = 80f, containerSize = 297f, headOffset = -130f, headSize = 130f))
    }

    @Test fun aBlockTallerThanTheListIsLeftToTheRule() {
        assertEquals(41f, wholeOrGoneScrollDistance(41f, offset = 130f, size = 60f, containerSize = 120f, headOffset = 0f, headSize = 130f))
    }

    @Test fun oneStepEndsWholeOrGoneAndTheNextIsZero() {
        var cases = 0
        var failures = 0
        var first: String? = null
        for (d in listOf(1f, 2f)) for (listDp in listOf(237, 297, 357, 477, 837)) for (headDp in listOf(34, 96, 130, 180)) for (rowDp in listOf(120, 190, 260, 340)) {
            val container = listDp * d; val head = headDp * d; val row = rowDp * d
            if (head > container) continue
            // Targets: the chips at the block's top, a date at its bottom, then rows 1–4 and a card 40 dp into each.
            val targets = buildList {
                add(0f to 34f * d)
                add(head - minOf(head, 80f * d) to minOf(head, 80f * d))
                for (r in 0 until 4) { add(head + r * row to row); add(head + r * row + 40f * d to minOf(124f * d, row - 40f * d)) }
            }
            val maxScroll = (head + 4 * row).toInt()
            for ((pos, size) in targets) for (s in 0..maxScroll step maxOf(1, (7 * d).toInt())) {
                cases++
                val next = s + step(pos - s, size, container, -s.toFloat(), head, d)
                val headTop = -next
                val whole = headTop >= -0.5f
                val gone = headTop + head <= 0.5f
                val again = step(pos - next, size, container, headTop, head, d)
                if (next < -eps || !(whole || gone) || abs(again) > eps) {
                    failures++
                    if (first == null) first = "d=$d list=$listDp head=$headDp row=$rowDp target=($pos,$size) from $s → $next (block top $headTop), then $again"
                }
            }
        }
        if (failures > 0) fail("$failures of $cases cases do not rest whole-or-gone after one step; first: $first")
    }
}
