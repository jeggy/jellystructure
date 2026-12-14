package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-8600 (DEB-8577 FR-1, last bullet) — the phone's ▾ menu stays above the bottom bar and inside the window: below the control if it fits, else above it, else it scrolls. */
@OptIn(ExperimentalTestApi::class)
class PlayMenuTest {
    // A page 1000 px tall with the bottom bar over the last 100 px: its floor is 900. The control is 48 px tall, the gap 6.
    @Test fun `a menu that fits below the control opens below it`() {
        assertEquals(300 + 48 + 6, playMenuTop(anchorTop = 300, anchorBottom = 348, ceiling = 0, floor = 900, height = 260, gap = 6))
    }

    @Test fun `a menu that would run under the bar opens above the control`() {
        // 700..748 leaves 900 - 754 = 146 px below, and 694 above: 260 fits only above.
        assertEquals(700 - 6 - 260, playMenuTop(anchorTop = 700, anchorBottom = 748, ceiling = 0, floor = 900, height = 260, gap = 6))
    }

    @Test fun `a menu that fits neither way takes the roomier side and its room is its height`() {
        assertEquals(10 + 40 + 6, playMenuTop(anchorTop = 10, anchorBottom = 50, ceiling = 0, floor = 200, height = 500, gap = 6), "more room below (144) than above (4)")
        assertEquals(0, playMenuTop(anchorTop = 190, anchorBottom = 230, ceiling = 0, floor = 250, height = 500, gap = 6), "above is roomier (184): it starts at the ceiling")
        assertEquals(144 to 4, playMenuRoom(10, 50, 0, 200, 6))
    }

    private fun androidx.compose.ui.test.ComposeUiTest.control(floor: Int, anchorY: Int, rows: Int) {
        val bounds = mutableStateOf<IntRect?>(IntRect(0, 0, 1024, floor))
        setContent {
            CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.PHONE, LocalMenuBounds provides bounds) {
                Box(Modifier.requiredSize(1024.dp, 768.dp)) {
                    Box(Modifier.offset(x = 20.dp, y = anchorY.dp).width(300.dp).height(48.dp).testTag("anchor")) {
                        PlayMenu(open = true, onDismiss = {}, width = 280.dp) {
                            repeat(rows) { Box(Modifier.fillMaxWidth().height(52.dp).testTag("row-$it")) { Text("Row $it") } }
                        }
                    }
                }
            }
        }
    }

    @Test fun `on the phone the menu opens above the control when it would reach the bar, and every row stays above it`() = runComposeUiTest {
        control(floor = 600, anchorY = 500, rows = 4)   // below: 600 - 554 = 46 px; the menu is 4 * 52 + 16 = 224
        val anchor = onNodeWithTag("anchor").fetchSemanticsNode().boundsInRoot
        for (i in 0 until 4) {
            val r = onNodeWithTag("row-$i").fetchSemanticsNode().boundsInRoot
            assertTrue(r.bottom <= 600f, "row $i ends at ${r.bottom}, under the bar at 600")
            assertTrue(r.bottom <= anchor.top, "row $i is above the control")
        }
    }

    @Test fun `on the phone the menu opens below the control when it fits above the bar`() = runComposeUiTest {
        control(floor = 760, anchorY = 100, rows = 4)
        val anchor = onNodeWithTag("anchor").fetchSemanticsNode().boundsInRoot
        val first = onNodeWithTag("row-0").fetchSemanticsNode().boundsInRoot
        val last = onNodeWithTag("row-3").fetchSemanticsNode().boundsInRoot
        assertTrue(first.top >= anchor.bottom, "the first row is below the control")
        assertTrue(last.bottom <= 760f)
    }

    @Test fun `on the phone a menu that fits neither way scrolls inside the page`() = runComposeUiTest {
        control(floor = 300, anchorY = 120, rows = 8)   // 8 rows = 432 px: 300 - 174 = 126 below, 114 above
        val menu = onNodeWithTag("play-menu").fetchSemanticsNode().boundsInRoot
        assertTrue(menu.top >= 120f + 48f, "it takes the roomier side, below the control")
        assertTrue(menu.bottom <= 300f, "and ends above the bar: ${menu.bottom}")
        assertTrue(menu.height < 8 * 52f, "the list scrolls inside it instead of growing past the page")
    }
}
