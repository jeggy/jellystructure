package dev.jellystructure.ravilo.ui.focus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-6109 (DEB-4909, FR-3) — a Home press at a stack root runs the page's back-to-top lambda (scroll AND focus), not just a scroll. */
class BackToTopHomeRequestTest {
    private fun entry(atTop: Boolean, onBackToTop: () -> Unit) = BackToTopEntry().also { it.atTop = { atTop }; it.onBackToTop = onBackToTop }

    @Test fun homeRequestOnAScrolledPageRunsBackToTop() {
        val registry = BackToTopRegistry()
        var ran = 0
        registry.registerHome(entry(atTop = false) { ran++ })
        assertTrue(registry.consumeHome())
        assertEquals(1, ran)
    }

    @Test fun homeRequestAtTopStillMovesFocusToTheTopTarget() {
        val registry = BackToTopRegistry()
        var ran = 0
        registry.registerHome(entry(atTop = true) { ran++ })
        assertTrue(registry.consumeHome())
        assertEquals(1, ran)
    }

    @Test fun noPageDeclaredLeavesTheCallerToScroll() {
        assertFalse(BackToTopRegistry().consumeHome())
    }

    @Test fun releasedPageIsNoLongerConsulted() {
        val registry = BackToTopRegistry()
        val e = entry(atTop = false) {}
        registry.registerHome(e)
        registry.releaseHome(e)
        assertFalse(registry.consumeHome())
    }
}
