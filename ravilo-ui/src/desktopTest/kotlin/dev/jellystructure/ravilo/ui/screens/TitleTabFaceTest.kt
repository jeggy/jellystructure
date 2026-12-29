package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.GraphiteColors
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.ravilo.ui.theme.MidnightColors
import dev.jellystructure.ravilo.ui.theme.NoirColors
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RaviloThemes
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11547 (FR-1, FR-3, FR-4, FR-13 of one-focus-look-on-the-tv-white-face-no-ring.md, restored) — the title page's tab strip, the season list's rows, the Browse
 * popover rows and Settings' *Back* on the TV take the theme's `focusRing` face with `faceInk` on it, and Back draws no ring. A computer keeps its white face.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TitleTabFaceTest {
    private val aurora = AuroraColors

    private fun ComposeUiTest.on(family: LayoutFamily, content: @Composable () -> Unit) = setContent {
        CompositionLocalProvider(LocalLayoutFamily provides family, LocalReducedMotion provides true) {
            Box(Modifier.fillMaxSize().padding(24.dp)) { content() }
        }
    }

    private fun near(a: Color, b: Color) = abs(a.red - b.red) < 0.08f && abs(a.green - b.green) < 0.08f && abs(a.blue - b.blue) < 0.08f

    /** How many pixels of [tag]'s picture are [c]. */
    private fun ComposeUiTest.count(tag: String, c: Color): Int {
        val pm = onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
        var n = 0
        for (y in 0 until pm.height) for (x in 0 until pm.width) if (near(pm[x, y], c)) n++
        return n
    }

    private fun tabs(family: LayoutFamily, t: ComposeUiTest, details: FocusRequester) = t.on(family) {
        val all = listOf(TitleTab.EPISODES, TitleTab.DETAILS)
        val requesters = remember { mapOf(TitleTab.EPISODES to FocusRequester(), TitleTab.DETAILS to details) }
        TitleTabRow(all, TitleTab.EPISODES, {}, requesters, onUp = {}, onDown = {}, seasonTab = SeasonTab(1, "Season 1", {}))
    }

    @Test fun `a focused tab on the TV is the focusRing face, not white`() = runComposeUiTest {
        val fr = FocusRequester()
        tabs(LayoutFamily.TV, this, fr)
        waitForIdle()
        assertTrue(count(TitleTabsTags.tab(TitleTab.DETAILS), aurora.focusRing) < 50, "at rest there is no face")
        runOnIdle { fr.requestFocus() }
        waitForIdle()
        assertTrue(count(TitleTabsTags.tab(TitleTab.DETAILS), aurora.focusRing) > 200, "focused, the face is the focusRing")
        assertEquals(0, count(TitleTabsTags.tab(TitleTab.DETAILS), aurora.text), "focused, nothing is white")
    }

    @Test fun `a focused tab on a computer keeps its white face`() = runComposeUiTest {
        val fr = FocusRequester()
        tabs(LayoutFamily.DESKTOP, this, fr)
        waitForIdle()
        runOnIdle { fr.requestFocus() }
        waitForIdle()
        assertTrue(count(TitleTabsTags.tab(TitleTab.DETAILS), aurora.text) > 200, "focused, the desktop face is white")
        assertEquals(0, count(TitleTabsTags.tab(TitleTab.DETAILS), aurora.focusRing))
    }

    private fun seasonList(family: LayoutFamily, t: ComposeUiTest) = t.on(family) {
        SeasonList(
            rows = listOf(SeasonListRow(0, "Season 1", "9 of 51"), SeasonListRow(1, "Season 2", null)),
            shown = 0, onChoose = {}, onClose = {}, scope = rememberCoroutineScope(),
        )
    }

    @Test fun `the focused row of the season list on the TV is the focusRing face, not white, and its check is faceInk`() = runComposeUiTest {
        seasonList(LayoutFamily.TV, this)
        waitForIdle()
        mainClock.advanceTimeBy(1000)
        waitForIdle()
        val row = TitleTabsTags.seasonRow(0)
        assertTrue(count(row, aurora.focusRing) > 500, "the shown row has focus and is the focusRing face")
        assertEquals(0, count(row, aurora.text), "no white on the row")
        assertTrue(count(row, aurora.faceInk) > 0, "the word and the check are faceInk on the face")
    }

    @Test fun `the focused row of the season list on a computer keeps its white face`() = runComposeUiTest {
        seasonList(LayoutFamily.DESKTOP, this)
        waitForIdle()
        mainClock.advanceTimeBy(1000)
        waitForIdle()
        assertTrue(count(TitleTabsTags.seasonRow(0), aurora.text) > 500)
        assertEquals(0, count(TitleTabsTags.seasonRow(0), aurora.focusRing))
    }

    @Test fun `a browse popover row on the TV is the focusRing face with faceInk on it in every theme, and white on a computer`() {
        for (c in listOf(AuroraColors, MidnightColors, NoirColors, GraphiteColors)) {
            val focused = popoverRowInk(c, 1f, tv = true)
            assertEquals(c.focusRing, focused.fill, "fill")
            for (ink in listOf(focused.label, focused.quiet, focused.count, focused.mark, focused.glyph)) assertEquals(c.faceInk, ink)
            val rest = popoverRowInk(c, 0f, tv = true)
            assertEquals(0f, rest.fill.alpha)
            assertEquals(c.text, rest.label); assertEquals(c.textSecondary, rest.quiet); assertEquals(c.accent, rest.mark)
            assertEquals(c.text, popoverRowInk(c, 1f).fill, "a computer's fill is still white")
        }
    }

    private fun settingsStore(): SettingsStore {
        val body = RaviloWireJson.encodeToString(RaviloConfig.serializer(), RaviloConfig(themeFollow = false, theme = RaviloThemes.AURORA, themeDark = RaviloThemes.AURORA))
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val request = chain.request()
                    val answer = if (request.url.encodedPath == "/api/tv/config") body else null
                    Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                        .code(if (answer != null) 200 else 404).message(if (answer != null) "OK" else "Not Found")
                        .body((answer ?: "").toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        return SettingsStore(TvApiClient(client, baseUrl = "http://fake.invalid", deviceToken = { "test" }, platform = "tv"))
    }

    @Test fun `Settings' Back on the TV is a focusRing face behind a faceInk word with no ring`() = runComposeUiTest {
        val store = settingsStore()
        setContent {
            CompositionLocalProvider(LocalLayoutFamily provides LayoutFamily.TV, LocalReducedMotion provides true) {
                SettingsScreen(store = store, displayName = "Ada", onSignOut = {}, onBack = {})
            }
        }
        waitForIdle()
        mainClock.advanceTimeBy(1000)
        waitForIdle()
        val pm = onNode(hasText("‹ Back")).captureToImage().toPixelMap()
        var face = 0
        for (y in 0 until pm.height) for (x in 0 until pm.width) if (near(pm[x, y], aurora.focusRing)) face++
        assertTrue(face > pm.width * pm.height / 2, "Back, focused on open, is mostly the focusRing face ($face of ${pm.width * pm.height})")
        // A ring would be a 2 dp line of focusRing outside the face over the page's background: the corner pixel is the page, not the face.
        assertTrue(!near(pm[0, 0], aurora.focusRing), "the corner of the box is rounded off the face, so no ring square is drawn round it")
    }
}
