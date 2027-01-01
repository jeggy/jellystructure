package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.seams.windowDragArea
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11988 (DEB-10072, FR-10) — on Linux the player's `‹` and *Play on a TV* sit inside the top 46 dp the window's drag area covers. The area used to be the app-level title strip, a
 * later sibling than the page, so it took the press (QA DEB-11991: `‹` dead at y 28–48, working at y 52). It now sits under the chrome. The hit test is what is proven here; the
 * frames themselves are QA's.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerWindowDragAreaTest {
    private fun chrome(onClick: (PlFocus) -> Unit): @Composable () -> Unit = {
        PlayerCalmChrome(
            colors = DaylightColors, itemTitle = "t", episodeLine = "", logoUrl = null, logoInk = null, seriesName = null,
            positionMs = 600_000L, durationMs = 3_600_000L, bufferedMs = 0L, scrubbing = false, scrubPos = 0L, scrubPreview = null,
            isPlaying = true, focus = PlFocus.PLAY, items = calmRowItems(CalmSurface.DESKTOP, false, false, hasPip = false, hasFullscreen = false),
            stallActive = false, surface = CalmSurface.DESKTOP, castSlot = null,
            onMore = {}, onVolume = {}, onMute = {},
            onControlClick = onClick, onControlHover = {}, onSeekStart = {}, onSeekDrag = {}, onSeekEnd = {},
        )
    }

    @Test fun `Back sits inside the drag area's height, so the order of the two is what decides the click`() = runComposeUiTest {
        setContent { Box(Modifier.fillMaxSize()) { chrome {}() } }
        val b = onNodeWithTag(PLAYER_BACK_TAG).getUnclippedBoundsInRoot()
        assertTrue((b.top + b.bottom) / 2 < PLAYER_DRAG_HEIGHT, "Back's centre is inside the top ${PLAYER_DRAG_HEIGHT}: $b")
    }

    @Test fun `with the drag area under the chrome a click on Back reaches the player`() = runComposeUiTest {
        val clicks = ArrayList<PlFocus>()
        setContent { Box(Modifier.fillMaxSize()) { PlayerWindowDragArea(); chrome { clicks += it }() } }
        onNodeWithTag(PLAYER_DRAG_TAG).assertExists()
        onNodeWithTag(PLAYER_BACK_TAG).performClick()
        assertEquals(listOf(PlFocus.BACK), clicks)
    }

    @Test fun `a drag area laid over the chrome, as the title strip was, takes the click Back was sent`() = runComposeUiTest {
        val clicks = ArrayList<PlFocus>()
        setContent {
            Box(Modifier.fillMaxSize()) {
                chrome { clicks += it }()
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(PLAYER_DRAG_HEIGHT).windowDragArea())
            }
        }
        onNodeWithTag(PLAYER_BACK_TAG).performClick()
        assertEquals(emptyList<PlFocus>(), clicks, "the control stays dead under an overlay: this is the bug, kept as a control for the test above")
    }
}
