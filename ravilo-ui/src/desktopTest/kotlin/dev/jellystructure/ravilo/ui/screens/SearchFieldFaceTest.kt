package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.GraphiteColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.MidnightColors
import dev.jellystructure.ravilo.ui.theme.NoirColors
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11932 (FR-14, one-focus-look-on-the-tv-white-face-no-ring.md) — the Search page's field on the TV layout is `surfaceVariant` at rest and a `#FFFFFF` face in
 * focus in every theme, with `faceInk` text and the placeholder at 60 %; the sign-in field keeps `focusRing`. The Search field's look is [rememberSearchFieldLook],
 * the same one the page uses; `isTvPlatform` cannot be set on the desktop, so the focus is driven by the test.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SearchFieldFaceTest {
    private val themes: Map<String, RaviloColors> = mapOf("aurora" to AuroraColors, "midnight" to MidnightColors, "noir" to NoirColors, "graphite" to GraphiteColors)
    private val white = Color(0xFFFFFFFF)

    private fun near(a: Color, b: Color, tol: Float = 0.03f) = abs(a.red - b.red) < tol && abs(a.green - b.green) < tol && abs(a.blue - b.blue) < tol

    private fun androidx.compose.ui.test.ComposeUiTest.centre(tag: String): Color =
        onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap().let { it[it.width / 2, it.height / 2] }

    @Composable private fun SearchFace(colors: RaviloColors, focused: Boolean) {
        val look = rememberSearchFieldLook(focused, RoundedCornerShape(12.dp), colors)
        Box(Modifier.testTag("field").width(300.dp).height(48.dp).then(look.surface))
    }

    private fun androidx.compose.ui.test.ComposeUiTest.search(colors: RaviloColors, focused: () -> Boolean) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
            SearchFace(colors, focused())
        }
    }

    @Test fun `focused the search field is FFFFFF in every theme, and at rest it is surfaceVariant`() {
        for ((name, c) in themes) runComposeUiTest {
            var focused by mutableStateOf(false)
            search(c) { focused }
            waitForIdle()
            assertTrue(near(centre("field"), c.surfaceVariant), "$name at rest, was ${centre("field")}")
            focused = true
            waitForIdle()
            assertTrue(near(centre("field"), white), "$name focused is white, was ${centre("field")}")
            assertTrue(!near(centre("field"), c.focusRing) || near(c.focusRing, white), "$name is not the focusRing")
            focused = false
            waitForIdle()
            assertTrue(near(centre("field"), c.surfaceVariant), "$name back at rest")
        }
    }

    @Test fun `on the face the text is faceInk and the placeholder is faceInk at 60 percent, and off it text and textSecondary`() {
        for ((name, c) in themes) {
            assertEquals(c.faceInk, searchFieldInk(c, onFace = true), name)
            assertEquals(c.faceInk.copy(alpha = 0.6f), searchPlaceholderInk(c, onFace = true), name)
            assertEquals(c.text, searchFieldInk(c, onFace = false), name)
            assertEquals(c.textSecondary, searchPlaceholderInk(c, onFace = false), name)
        }
    }

    @Test fun `the sign-in field in focus is still the focusRing face in every theme`() {
        for ((name, c) in themes) runComposeUiTest {
            val edit = OkToEdit(tv = true)
            val fr = FocusRequester()
            setContent {
                CompositionLocalProvider(LocalRaviloColors provides c, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                    Box(Modifier.testTag("login").width(400.dp)) {
                        LoginField("Password", "", {}, fr, edit, "pw", enabled = true, imeAction = ImeAction.Done, onImeAction = {})
                    }
                }
            }
            waitForIdle()
            // The field's box is the bottom 52 dp of the column: sample 8 dp in from its left edge and 8 dp up, clear of the text and the caret.
            fun sample(): Color = onNodeWithTag("login", useUnmergedTree = true).captureToImage().toPixelMap().let { pm ->
                val d = pm.width / 400f
                pm[(8 * d).toInt(), pm.height - (8 * d).toInt()]
            }
            assertTrue(near(sample(), c.surfaceVariant), "$name at rest, was ${sample()}")
            runOnIdle { edit.onFocus(true) }
            waitForIdle()
            assertTrue(near(sample(), c.focusRing), "$name focused is the focusRing face, was ${sample()}")
        }
    }
}
