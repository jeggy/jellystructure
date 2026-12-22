package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-9894 (R187 FR-RV-BROWSE1-4a) — the fade the TV's filter strip wears: a plain black box under it, on a white page,
 * is gone at the strip's two outer edges, whole at both gutters' inner edges and whole between them.
 */
@OptIn(ExperimentalTestApi::class)
class FacetStripGutterFadeTest {
    private val tag = "page"
    private val width = 300
    private val gutter = 48

    /** How much of the page shows through at [x] dp: 1 = the box is gone (white), 0 = the box is whole (black). */
    private fun ComposeUiTest.pageThrough(unfaded: () -> ClosedFloatingPointRange<Float>? = { null }): (Int) -> Float {
        setContent {
            Box(Modifier.testTag(tag).size(width.dp, 20.dp).background(Color.White)) {
                Box(Modifier.fillMaxSize().gutterFade(gutter.dp, unfaded).background(Color.Black))
            }
        }
        val pixels = onNodeWithTag(tag).captureToImage().toPixelMap()
        assertEquals(width, pixels.width, "the test reads one pixel per dp")
        return { x -> pixels[x, pixels.height / 2].red }
    }

    @Test fun `the box is gone at both outer edges, whole at both inner edges and whole between them`() = runComposeUiTest {
        val through = pageThrough()
        assertEquals(1f, through(0), 0.03f)
        assertEquals(1f, through(width - 1), 0.03f)
        assertEquals(0f, through(gutter), 0.01f)
        assertEquals(0f, through(width - 1 - gutter), 0.01f)
        assertEquals(0f, through(width / 2), 0.01f)
    }

    @Test fun `the fade is even across a gutter`() = runComposeUiTest {
        val through = pageThrough()
        for (x in listOf(12, 24, 36)) {
            val expected = 1f - (x + 0.5f) / gutter
            assertEquals(expected, through(x), 0.03f, "left gutter at $x dp")
            assertEquals(expected, through(width - 1 - x), 0.03f, "right gutter at $x dp from the edge")
        }
    }

    @Test fun `the span of the chip that has focus is not faded, and what is beside it in the gutter still is`() = runComposeUiTest {
        val through = pageThrough(unfaded = { 10f..30f })
        assertEquals(0f, through(10), 0.01f)
        assertEquals(0f, through(20), 0.01f)
        assertEquals(0f, through(29), 0.01f)
        assertTrue(through(5) > 0.8f, "left of the span is still faded, was ${through(5)}")
        assertEquals(1f - 40.5f / gutter, through(40), 0.03f)
    }
}
