package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-5838 (FR-6) — a phone's track row takes a 48 dp touch on "more" and is no taller than before (54 dp). */
@OptIn(ExperimentalTestApi::class)
class PhoneTouchTargetTest {
    private val song = MusicTrackItem(id = "t1", title = "Stand-in Song", durationMs = 200_000L)

    @Test fun `the more touch is at least 48 dp, the row is 54 dp, and a touch 10 dp outside the glyph opens it`() = runComposeUiTest {
        var more = 0
        var density = 1f
        setContent {
            density = androidx.compose.ui.platform.LocalDensity.current.density
            Box(Modifier.width(400.dp)) { TrackRow(song, onPlay = {}, onMore = { more++ }, number = "") }
        }
        val box = onNode(hasContentDescription("More")).fetchSemanticsNode().boundsInRoot
        assertTrue(box.width >= 48 * density - 0.5f && box.height >= 48 * density - 0.5f, "touch is ${box.width / density} x ${box.height / density} dp")
        assertEquals(54f, onRoot().fetchSemanticsNode().boundsInRoot.height / density, 0.5f, "the row's height")
        onRoot().performTouchInput { click(Offset(box.center.x + 20 * density, box.center.y)) }   // the glyph is 18 dp, so this is 11 dp outside it
        assertEquals(1, more)
    }
}
