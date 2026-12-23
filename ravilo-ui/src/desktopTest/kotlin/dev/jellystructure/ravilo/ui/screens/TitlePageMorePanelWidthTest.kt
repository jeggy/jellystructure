package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-10316 (DEB-9839, FR-13) — on a pointer layout the title page's *More* panel and season list are menus as wide as their longest
 * row, hung from the control's left edge; a row's `fillMaxWidth()` once made each a bar from the control to the window's right edge.
 */
@OptIn(ExperimentalTestApi::class)
class TitlePageMorePanelWidthTest {
    private val control = Rect(left = 548f, top = 700f, right = 600f, bottom = 744f)

    @Test fun `More on a computer is as wide as its longest row and starts at the control's left edge`() = runComposeUiTest {
        var density = 1f
        setContent {
            density = androidx.compose.ui.platform.LocalDensity.current.density
            val scope = rememberCoroutineScope()
            val anchor = PanelAnchor().also { it.control = control }
            CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.DESKTOP) {
                Box(Modifier.fillMaxSize()) {
                    MorePanel(
                        listOf(MoreRow("more-watched", "Mark Watched") {}, MoreRow("more-remove", "Remove from Continue Watching") {}),
                        anchor, scope,
                    ) {}
                }
            }
        }
        waitForIdle()
        val panel = onNodeWithTag(TitleTabsTags.MORE_PANEL).fetchSemanticsNode().boundsInRoot
        assertTrue(panel.width <= 420f * density, "the panel is ${panel.width / density} dp wide in a 1024 dp window")
        assertEquals(control.left, panel.left, 1f)
        assertTrue(panel.top >= control.bottom, "the panel's top ${panel.top} must clear the control's bottom ${control.bottom}")
    }

    @Test fun `the season list on a computer is a menu, not a bar`() = runComposeUiTest {
        var density = 1f
        setContent {
            density = androidx.compose.ui.platform.LocalDensity.current.density
            CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.DESKTOP) {
                Box(Modifier.fillMaxSize()) {
                    SeasonList(
                        rows = listOf(SeasonListRow(0, "Season 1", "3/10"), SeasonListRow(1, "Season 2", null)),
                        shown = 0, onChoose = {}, onClose = {}, scope = rememberCoroutineScope(),
                    )
                }
            }
        }
        waitForIdle()
        val list = onNodeWithTag(TitleTabsTags.SEASON_LIST).fetchSemanticsNode().boundsInRoot
        assertTrue(list.width <= 420f * density, "the list is ${list.width / density} dp wide in a 1024 dp window")
    }
}
