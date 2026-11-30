package dev.jellystructure.ravilo.ui.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-5838 (FR-3) — a press shows a 0.97 scale and an `fg` overlay at 8 % from pointer-down until release or cancel, back in
 * the release frame, with no recomposition, and none from a key.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PressedLookTest {
    private val tag = "p"
    private var compositions = 0

    private fun androidx.compose.ui.test.ComposeUiTest.content() = setContent {
        SideEffect { compositions++ }
        Box(Modifier.testTag(tag).size(100.dp).background(Color.Red).dpadFocusable(onSelect = {}))
    }

    /** Red at the node's centre: black = no overlay, about 0.08 under a white `fg` at 8 %. */
    private fun androidx.compose.ui.test.ComposeUiTest.level(): Float = onNodeWithTag(tag).captureToImage().toPixelMap().let { it[it.width / 2, it.height / 2].green }

    /** One pixel in from the left edge: the box's own red at rest, something else once the 100 px box is drawn at 0.97 (1.5 px inset each side). */
    private fun androidx.compose.ui.test.ComposeUiTest.edgeIsBox(): Boolean = onNodeWithTag(tag).captureToImage().toPixelMap().let { it[1, it.height / 2] }.let { it.red > 0.99f && it.green < 0.01f }

    @Test fun `a press draws the overlay and 0_97 scale while down, and is gone in the release frame`() = runComposeUiTest {
        mainClock.autoAdvance = false
        content(); mainClock.advanceTimeByFrame()
        assertTrue(edgeIsBox(), "drawn full size")
        assertEquals(0f, level(), 0.005f)

        onNodeWithTag(tag).performTouchInput { down(center) }
        mainClock.advanceTimeByFrame()
        assertEquals(PRESSED_OVERLAY_ALPHA, level(), 0.02f)
        assertTrue(!edgeIsBox(), "the box is drawn smaller while pressed")

        onNodeWithTag(tag).performTouchInput { up() }
        mainClock.advanceTimeByFrame()
        assertEquals(0f, level(), 0.005f)
        assertTrue(edgeIsBox(), "drawn full size")
    }

    @Test fun `a drag that becomes a scroll shows no press at the end`() = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent {
            Column(Modifier.size(300.dp).verticalScroll(rememberScrollState())) {
                Box(Modifier.size(100.dp))   // room above, so the box is still in view after the scroll
                Box(Modifier.testTag(tag).size(100.dp).background(Color.Red).dpadFocusable(onSelect = {}))
                Box(Modifier.size(1000.dp))
            }
        }
        mainClock.advanceTimeByFrame()
        onNodeWithTag(tag).performTouchInput { down(center) }
        mainClock.advanceTimeByFrame()
        assertTrue(level() > 0.02f, "pressed while the finger is down")
        onNodeWithTag(tag).performTouchInput { moveBy(Offset(0f, -30f)); moveBy(Offset(0f, -30f)) }
        mainClock.advanceTimeByFrame()
        onNodeWithTag(tag).performTouchInput { up() }
        mainClock.advanceTimeByFrame()
        assertEquals(0f, level(), 0.005f)
    }

    @Test fun `a press recomposes nothing`() = runComposeUiTest {
        mainClock.autoAdvance = false
        content(); mainClock.advanceTimeByFrame()
        val before = compositions
        onNodeWithTag(tag).performTouchInput { down(center) }
        mainClock.advanceTimeByFrame()
        onNodeWithTag(tag).performTouchInput { up() }
        mainClock.advanceTimeByFrame()
        assertEquals(before, compositions)
    }

    @Test fun `Enter draws no press`() = runComposeUiTest {
        mainClock.autoAdvance = false
        content(); mainClock.advanceTimeByFrame()
        onNodeWithTag(tag).performKeyInput { keyDown(Key.Enter) }
        mainClock.advanceTimeByFrame()
        assertEquals(0f, level(), 0.005f)
        onNodeWithTag(tag).performKeyInput { keyUp(Key.Enter) }
    }

    @Test fun `a quick click still selects`() = runComposeUiTest {
        var selected = 0
        setContent { Box(Modifier.testTag(tag).size(100.dp).background(Color.Red).dpadFocusable(onSelect = { selected++ })) }
        onNodeWithTag(tag).performTouchInput { click() }
        assertEquals(1, selected)
    }
}
