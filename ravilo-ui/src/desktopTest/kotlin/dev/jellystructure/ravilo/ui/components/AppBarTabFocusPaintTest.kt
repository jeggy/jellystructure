package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.LocalFocusVisible
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * DEB-7882 (restores FR-R298-2) — a top-bar tab's focus pill is drawn only where focus is drawn. On Ravilo Web at rest
 * (`LocalFocusVisible` false) a page with no tab selected (`activeNav = -1`, e.g. My List) still hands arrival focus to
 * the bar, and the pill used to light Home.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AppBarTabFocusPaintTest {
    private val tabs = listOf("Home", "Movies", "Series", "Discover")

    /** The colour at the left padding of the Home tab, where the pill (if any) is and no glyph is, [focus] requested or not. */
    private fun homeEdge(focusVisible: Boolean, focus: Boolean): Color {
        var edge = Color.Unspecified
        runComposeUiTest {
            val fr = FocusRequester()
            setContent {
                CompositionLocalProvider(LocalFocusVisible provides focusVisible) {
                    Box(Modifier.size(1280.dp, 200.dp)) { AppBar(navItems = tabs, activeNav = -1, navFR = fr) }
                }
            }
            waitForIdle()
            if (focus) { runOnIdle { fr.requestFocus() }; waitForIdle() }
            edge = onNodeWithText("Home").captureToImage().toPixelMap().let { it[3, it.height / 2] }
        }
        return edge
    }

    @Test
    fun `a focused tab draws no pill where focus is not drawn`() {
        assertEquals(homeEdge(focusVisible = false, focus = false), homeEdge(focusVisible = false, focus = true))
    }

    @Test
    fun `a focused tab still draws its pill where focus is drawn`() {
        assertNotEquals(homeEdge(focusVisible = true, focus = false), homeEdge(focusVisible = true, focus = true))
    }
}
