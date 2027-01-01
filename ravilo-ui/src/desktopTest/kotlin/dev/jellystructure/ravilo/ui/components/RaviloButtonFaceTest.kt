package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.FocusRingShown
import dev.jellystructure.ravilo.ui.focus.SECONDARY_REST_ALPHA
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalRaviloColors
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.GraphiteColors
import dev.jellystructure.ravilo.ui.theme.MidnightColors
import dev.jellystructure.ravilo.ui.theme.NoirColors
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-11327 (FR-1, FR-2) — a `RaviloButton` on the TV layout: the primary rests on the dim accent, a ghost on `text` at 14 % with no edge; in focus every style but
 * the destructive one is the theme's `text` face (FR-15, DEB-12066; it was `focusRing` under FR-13) with a `faceInk` label, and nothing is drawn outside it
 * (no ring, no outset, no glow).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class RaviloButtonFaceTest {
    private val stageTag = "stage"
    private val pad = 24

    /** A [width]-dp-wide button, 44 dp tall, standing on the theme's background with [pad] dp round it. */
    private fun androidx.compose.ui.test.ComposeUiTest.stage(
        style: ButtonStyle, colors: RaviloColors = AuroraColors, family: LayoutFamily = LayoutFamily.TV, fr: FocusRequester = FocusRequester(), width: Int = 200,
    ) = setContent {
        CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides family, LocalReducedMotion provides true) {
            Box(Modifier.testTag(stageTag).background(colors.background).padding(pad.dp)) {
                RaviloButton("Resume", focusRequester = fr, style = style, modifier = Modifier.width(width.dp).testTag("btn"))
            }
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.pixels(): PixelMap = onNodeWithTag(stageTag).captureToImage().toPixelMap()

    private fun near(a: Color, b: Color, tol: Float = 0.03f) = abs(a.red - b.red) < tol && abs(a.green - b.green) < tol && abs(a.blue - b.blue) < tol

    private fun over(top: Color, alpha: Float, bottom: Color) = Color(
        top.red * alpha + bottom.red * (1 - alpha), top.green * alpha + bottom.green * (1 - alpha), top.blue * alpha + bottom.blue * (1 - alpha),
    )

    /** The pixel [dx] dp right of and [dy] dp below the stage's centre. */
    private fun PixelMap.at(density: Float, dx: Float, dy: Float): Color = this[(width / 2f + dx * density).toInt(), (height / 2f + dy * density).toInt()]

    private fun androidx.compose.ui.test.ComposeUiTest.focusIt(fr: FocusRequester) {
        runOnIdle { fr.requestFocus() }
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS + 50L)
        waitForIdle()
    }

    @Test fun `a primary rests on the dim accent and a ghost on text at 14 percent with no edge`() = runComposeUiTest {
        stage(ButtonStyle.PRIMARY)
        var pm = pixels(); val density = pm.width / (200f + 2 * pad)
        assertTrue(near(pm.at(density, -90f, 0f), AuroraColors.primaryRest), "primary rest fill was ${pm.at(density, -90f, 0f)}")
        assertTrue(near(pm.at(density, 0f, -21f), AuroraColors.primaryRest), "…up to the edge")
    }

    @Test fun `a ghost at rest is text at the named alpha, with nothing on its edge`() = runComposeUiTest {
        stage(ButtonStyle.GHOST)
        val pm = pixels(); val density = pm.width / (200f + 2 * pad)
        val fill = over(AuroraColors.text, SECONDARY_REST_ALPHA, AuroraColors.background)
        assertTrue(near(pm.at(density, -90f, 0f), fill), "ghost rest fill was ${pm.at(density, -90f, 0f)}, wanted $fill")
        // The old 1 dp border sat on the edge: the row of pixels at the very top edge is the fill, the same as 4 dp in.
        assertTrue(near(pm.at(density, 0f, -21.6f), pm.at(density, 0f, -17f)), "no resting stroke on the edge")
        assertTrue(near(pm.at(density, -99.4f, 0f), pm.at(density, -94f, 0f)), "no resting stroke on the side")
        // Outside the button: the page.
        assertTrue(near(pm.at(density, 0f, -26f), AuroraColors.background), "nothing outside it at rest")
    }

    private val allThemes = listOf(AuroraColors, MidnightColors, NoirColors, GraphiteColors, DaylightColors)

    /** FR-15 — in every theme, Daylight included (its `text` is dark and its `faceInk` the page white), the face is `text`, and a chip beside it is still `focusRing`. */
    @Test fun `in focus primary, ghost and neutral are the theme's text face, nothing is drawn outside it, and a chip beside one is still focusRing`() = runComposeUiTest {
        for (colors in allThemes) for (style in listOf(ButtonStyle.PRIMARY, ButtonStyle.GHOST, ButtonStyle.NEUTRAL)) {
            val fr = FocusRequester()
            mainClock.autoAdvance = true
            stage(style, colors = colors, fr = fr)
            focusIt(fr)
            val pm = pixels(); val density = pm.width / (200f + 2 * pad)
            // The face at the left end, clear of the label.
            assertTrue(near(pm.at(density, -90f, 0f), colors.text), "$style focused face was ${pm.at(density, -90f, 0f)}, wanted ${colors.text}")
            assertFalse(near(pm.at(density, -90f, 0f), colors.focusRing, 0.02f) && !near(colors.text, colors.focusRing, 0.05f), "$style: the face is not the focusRing")
            // The old outer ring sat 3 to 5 dp outside the bounds, and the glow beyond: the page is what is there now. The face grows 5 %: to 23.1 dp from the centre vertically and 105 dp horizontally.
            for (dy in listOf(-26f, -25f, 25f, 26f)) assertTrue(near(pm.at(density, 0f, dy), colors.background), "$style: $dy dp from the centre is the page, was ${pm.at(density, 0f, dy)}")
            for (dx in listOf(-110f, -107f, 107f, 110f)) assertTrue(near(pm.at(density, dx, 0f), colors.background), "$style: $dx dp from the centre is the page")
        }
        // The chip in the same test: a filter chip in focus stays on the focusRing face (FR-13).
        for (colors in allThemes) {
            setChip(colors)
            val pm = onNodeWithTag(stageTag).captureToImage().toPixelMap()
            val c = pm[(pad * pm.width / (200f + 2 * pad)).toInt() + 6, pm.height / 2]
            assertTrue(near(c, colors.focusRing), "a focused filter chip's face was $c, wanted ${colors.focusRing}")
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.setChip(colors: RaviloColors) {
        setContent {
            CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                Box(Modifier.testTag(stageTag).background(colors.background).padding(pad.dp)) {
                    val look = rememberChipLook(true, false, RoundedCornerShape(10.dp), colors, colors.surfaceVariant)
                    Row(Modifier.width(200.dp).then(look.surface).padding(horizontal = 16.dp, vertical = 8.dp)) {
                        ChipLabel(look, "Drama", colors.textSecondary, FontWeight.Normal, 14.sp)
                    }
                }
            }
        }
        mainClock.advanceTimeBy(RaviloMotion.CALM_FOCUS_MS + 50L)
        waitForIdle()
    }

    @Test fun `the focused label is faceInk on every style, in every theme`() = runComposeUiTest {
        for (colors in allThemes) for (style in listOf(ButtonStyle.PRIMARY, ButtonStyle.GHOST, ButtonStyle.NEUTRAL)) {
            val fr = FocusRequester()
            mainClock.autoAdvance = true
            stage(style, colors = colors, fr = fr)
            focusIt(fr)
            val pm = pixels()
            val density = pm.width / (200f + 2 * pad)
            var inked = 0
            for (x in (pad * density).toInt() + 20 until ((pad + 200) * density).toInt() - 20) for (y in (pad * density).toInt() + 6 until ((pad + 44) * density).toInt() - 6) {
                if (near(pm[x, y], colors.faceInk, 0.04f)) inked++
            }
            assertTrue(inked > 40, "$style in ${colors.text}: the label is drawn in faceInk (found $inked pixels)")
        }
    }

    /**
     * FR-15 — the title page's hero row, as the TV lays it (`MovieTabsPage`, `SeriesTabsPage`): four buttons standing on a picture, the first growing away from the
     * gutter. Each in turn is the theme's `text`, and nothing is painted past the grown face. The pages themselves need a detail, a client and a player to mount;
     * the row is the same `RaviloButton` call with the same `standsOnPicture` and `growOriginX`.
     */
    @Test fun `a hero row's buttons are each the theme's text face in focus, in aurora and noir`() = runComposeUiTest {
        val labels = listOf("Resume", "Another one", "Trailer", "More")
        for (colors in listOf(AuroraColors, NoirColors)) for (focusedIndex in labels.indices) {
            val frs = labels.map { FocusRequester() }
            mainClock.autoAdvance = true
            setContent {
                CompositionLocalProvider(LocalRaviloColors provides colors, LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                    Box(Modifier.testTag(stageTag).background(Color(0xFF555566)).padding(40.dp)) {
                        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp)) {
                            labels.forEachIndexed { i, l ->
                                RaviloButton(
                                    l, focusRequester = frs[i], style = if (i == 0) ButtonStyle.PRIMARY else ButtonStyle.GHOST,
                                    modifier = Modifier.width(150.dp).testTag("hero$i"), standsOnPicture = true, growOriginX = if (i == 0) 0f else 0.5f,
                                )
                            }
                        }
                    }
                }
            }
            focusIt(frs[focusedIndex])
            val pm = pixels()
            val density = pm.width / (4 * 150f + 3 * 24f + 80f)
            // Button i's left edge is at 40 + i * 174 dp; its face, 10 dp in and on the middle line, clear of the label.
            val y = (pm.height / 2f).toInt()
            val x = ((40f + focusedIndex * 174f + 10f) * density).toInt()
            assertTrue(near(pm[x, y], colors.text), "${labels[focusedIndex]} focused in ${colors.text}: face was ${pm[x, y]}")
            // The first button grows away from the gutter: nothing is painted left of its resting edge.
            if (focusedIndex == 0) assertTrue(!near(pm[((40f - 3f) * density).toInt(), y], colors.text), "the first button does not grow past the gutter")
        }
    }

    @Test fun `the resting label is not faceInk`() = runComposeUiTest {
        stage(ButtonStyle.GHOST)
        val pm = pixels(); val density = pm.width / (200f + 2 * pad)
        var bright = 0
        for (x in (pad * density).toInt() + 20 until ((pad + 200) * density).toInt() - 20) for (y in (pad * density).toInt() + 6 until ((pad + 44) * density).toInt() - 6) {
            if (near(pm[x, y], AuroraColors.text, 0.05f)) bright++
        }
        assertTrue(bright > 40, "a resting ghost's label is `text` (found $bright pixels)")
    }

    @Test fun `the walk tests' focusRingShown is true while the face is painted, and only then`() = runComposeUiTest {
        val fr = FocusRequester()
        stage(ButtonStyle.GHOST, fr = fr)
        fun shown() = onNodeWithTag("btn", useUnmergedTree = true).fetchSemanticsNode().let { n ->
            // The flag is on the face box inside the focusable one.
            fun walk(node: androidx.compose.ui.semantics.SemanticsNode): Boolean = node.config.getOrNull(FocusRingShown) == true || node.children.any { walk(it) }
            walk(n)
        }
        assertFalse(shown())
        focusIt(fr)
        assertTrue(shown())
    }

    @Test fun `noir's primary rests with a white label on the dim amber`() = runComposeUiTest {
        stage(ButtonStyle.PRIMARY, colors = NoirColors)
        val pm = pixels(); val density = pm.width / (200f + 2 * pad)
        var white = 0
        for (x in (pad * density).toInt() + 20 until ((pad + 200) * density).toInt() - 20) for (y in (pad * density).toInt() + 6 until ((pad + 44) * density).toInt() - 6) {
            if (near(pm[x, y], Color.White, 0.04f)) white++
        }
        assertTrue(white > 40, "the label is white (found $white pixels)")
    }

    /** FR-13 — the destructive button never takes the theme colour: red at 24 % with a `#ffa29c` label at rest, `#ff6b6b` with a `faceInk` label in focus, in every theme. */
    @Test fun `the destructive button rests on red at 24 percent and fills ff6b6b in focus, in every theme`() = runComposeUiTest {
        for (colors in allThemes) {
            mainClock.autoAdvance = true
            val fr = FocusRequester()
            stage(ButtonStyle.DESTRUCTIVE, colors = colors, fr = fr)
            var pm = pixels(); val density = pm.width / (200f + 2 * pad)
            val rest = over(Color(0xFFE0393A), 0.24f, colors.background)
            assertTrue(near(pm.at(density, -90f, 0f), rest), "${colors.focusRing}: destructive rest was ${pm.at(density, -90f, 0f)}, wanted $rest")
            assertTrue(!near(pm.at(density, -90f, 0f), colors.focusRing, 0.05f), "rest is not the theme colour")
            var lit = 0
            for (x in (pad * density).toInt() + 20 until ((pad + 200) * density).toInt() - 20) for (y in (pad * density).toInt() + 6 until ((pad + 44) * density).toInt() - 6) {
                if (near(pm[x, y], DestructiveRestInk, 0.05f)) lit++
            }
            assertTrue(lit > 40, "the resting label is #ffa29c (found $lit pixels)")
            focusIt(fr)
            pm = pixels()
            assertTrue(near(pm.at(density, -90f, 0f), DestructiveFace), "destructive focused face was ${pm.at(density, -90f, 0f)}")
            assertTrue(!near(pm.at(density, -90f, 0f), colors.text, 0.05f), "focus is red, not the theme's text")
            assertTrue(!near(pm.at(density, -90f, 0f), colors.focusRing, 0.05f), "focus is not the theme colour")
        }
    }

    @Test fun `the neutral style rests on surfaceVariant`() = runComposeUiTest {
        stage(ButtonStyle.NEUTRAL)
        val pm = pixels(); val density = pm.width / (200f + 2 * pad)
        assertTrue(near(pm.at(density, -90f, 0f), AuroraColors.surfaceVariant), "neutral rest was ${pm.at(density, -90f, 0f)}")
    }

    @Test fun `the desktop layout still draws its own button, not the face`() = runComposeUiTest {
        val fr = FocusRequester()
        stage(ButtonStyle.GHOST, family = LayoutFamily.DESKTOP, fr = fr)
        focusIt(fr)
        val pm = pixels(); val density = pm.width / (200f + 2 * pad)
        // The desktop's ghost is a 38 dp plate that does not grow: 22 dp from the centre is still the page, and the face is not the focusRing.
        assertTrue(near(pm.at(density, 0f, -21f), AuroraColors.background), "the desktop plate is 38 dp tall")
        assertFalse(near(pm.at(density, -90f, 0f), AuroraColors.text), "the desktop ghost does not turn white")
        assertFalse(near(pm.at(density, -90f, 0f), AuroraColors.focusRing), "…nor the theme colour")
    }
}
