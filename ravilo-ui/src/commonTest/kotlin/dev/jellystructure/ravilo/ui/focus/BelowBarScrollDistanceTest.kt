package dev.jellystructure.ravilo.ui.focus

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-9845 (seven-small-tv-papercuts.md FR-9) — the request page scrolls by the rule it had before the bar was drawn
 * over it, except where that rule would rest the focused control under the bar. Pure; no Compose.
 */
class BelowBarScrollDistanceTest {
    private val bar = 84f

    @Test fun `a target the page's rule rests below the bar moves exactly as that rule moves it`() {
        assertEquals(0f, belowBarScrollDistance(offset = 300f, pageDistance = 0f, topPx = bar))
        assertEquals(120f, belowBarScrollDistance(offset = 500f, pageDistance = 120f, topPx = bar))
        assertEquals(-40f, belowBarScrollDistance(offset = 60f, pageDistance = -40f, topPx = bar))   // rests at 100
        assertEquals(0f, belowBarScrollDistance(offset = bar, pageDistance = 0f, topPx = bar))       // at the line is below it
    }

    @Test fun `a target the page's rule would rest under the bar rests at the bar's lower edge instead`() {
        assertEquals(-54f, belowBarScrollDistance(offset = 30f, pageDistance = 0f, topPx = bar))     // in view, but under the bar
        assertEquals(-104f, belowBarScrollDistance(offset = -20f, pageDistance = -20f, topPx = bar)) // the rule's rest is the top edge
        assertEquals(316f, belowBarScrollDistance(offset = 400f, pageDistance = 380f, topPx = bar))  // a pivot above the bar's edge
    }
}
