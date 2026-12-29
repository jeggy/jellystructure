package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.shared.tv.Person
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DEB-11543 (DEB-11329 FR-7) — a face in *Cast & Crew* on the TV is a picture: in focus it takes no white card from the grid's cell
 * (the cell's padding stays the page's colour), and it draws the `focusRing` line inside its circle.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class CastGridPictureFocusTest {
    private val colors = AuroraColors
    private val people = (1..3).map { Person(id = "p$it", name = "Name $it", role = "Role", imageUrl = null) }

    private fun near(a: Color, b: Color, tol: Float = 0.03f) = abs(a.red - b.red) < tol && abs(a.green - b.green) < tol && abs(a.blue - b.blue) < tol

    private fun androidx.compose.ui.test.ComposeUiTest.grid(family: LayoutFamily, requesters: Map<String, FocusRequester>) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides family, LocalReducedMotion provides true) {
            androidx.compose.foundation.layout.Box(Modifier.testTag("stage").background(colors.background)) {
                CastGrid(people = people, requesters = requesters, onUp = {}, window = null, onFocused = {}, onSelect = {})
            }
        }
    }

    /** The colour of the cell's own padding, 1 dp inside its left edge at mid height, with the middle face (column 1) in focus. */
    private fun androidx.compose.ui.test.ComposeUiTest.cellPaddingInFocus(family: LayoutFamily): Color {
        val requesters = people.associate { it.id to FocusRequester() }
        grid(family, requesters)
        runOnIdle { requesters.getValue("p2").requestFocus() }
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS + 50L)
        waitForIdle()
        val cell = onNodeWithTag(TitleTabsTags.cast("p2")).fetchSemanticsNode().boundsInRoot
        val stage = onNodeWithTag("stage").captureToImage().toPixelMap()
        val root = onNodeWithTag("stage").fetchSemanticsNode().boundsInRoot
        val d = stage.width / root.width
        return stage[((cell.left + 1f) * d).toInt(), (cell.center.y * d).toInt()]
    }

    @Test fun `on the TV a focused cast face has no white card under it`() = runComposeUiTest {
        val c = cellPaddingInFocus(LayoutFamily.TV)
        assertTrue(!near(c, colors.text), "the cell paints no white card on the TV, was $c")
        assertTrue(near(c, colors.background), "the cell's padding stays the page's colour, was $c")
    }

    @Test fun `on a computer a focused cast face keeps the grid's white face`() = runComposeUiTest {
        val c = cellPaddingInFocus(LayoutFamily.DESKTOP)
        assertTrue(near(c, colors.text), "the desktop grid still draws its white face, was $c")
    }
}
