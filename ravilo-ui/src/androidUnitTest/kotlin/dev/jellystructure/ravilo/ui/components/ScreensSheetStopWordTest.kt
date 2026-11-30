package dev.jellystructure.ravilo.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-2667 (one-remote FR-7, FR-15; R245's 2026-10-23 amendment) — the Screens sheet's end row reads *Stop*, the word every
 * stop control draws; *Stop casting* is no longer drawn there. (The music cast block keeps `cast.stop` until slice 3 retires it.)
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class ScreensSheetStopWordTest {
    @get:Rule val rule = createComposeRule()

    private fun draw(onStop: (() -> Unit)?) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            ScreensSheetBody(
                devices = emptyList(), routes = emptyList(), loaded = true, lastDevice = null, myUserId = null, playingTitle = null,
                music = false, tier2Open = false, onToggleTier2 = {}, onTapDevice = {}, onTapRoute = {}, isConnected = { false },
                airplayAvailable = false, onAirplay = {}, onStop = onStop, onClose = {},
            )
        }
        rule.waitForIdle()
    }

    @Test fun `the end row reads Stop and not Stop casting`() {
        var stopped = 0
        draw { stopped++ }
        rule.onNodeWithText("Stop").assertExists()
        assertTrue(runCatching { rule.onNodeWithText("Stop casting").assertExists() }.isFailure)
        rule.onNodeWithText("Stop").performClick()
        assertEquals(1, stopped)
    }

    @Test fun `with no link there is no end row`() {
        draw(null)
        assertTrue(runCatching { rule.onNodeWithText("Stop").assertExists() }.isFailure)
    }
}
