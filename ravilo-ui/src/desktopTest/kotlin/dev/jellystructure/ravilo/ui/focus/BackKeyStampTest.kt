package dev.jellystructure.ravilo.ui.focus

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-7265 (DEB-6821, FR-R260-1) — the Back stamp has to see a key-down that the inner `dpadFocusable` consumes (the up stroke goes to the platform callback, not to Compose). Laid out as
 * the player lays it out: the stamp outside, `dpadFocusable` (which handles Back and returns true) inside.
 */
@OptIn(ExperimentalTestApi::class)
class BackKeyStampTest {
    private fun stampedPress(key: Key): Pair<BackKeyEcho, Int> {
        var now = 1_000L
        val echo = BackKeyEcho(windowMs = 400, nowMs = { now })
        var handled = 0
        runComposeUiTest {
            val fr = FocusRequester()
            setContent {
                Box(
                    Modifier.testTag("p").size(40.dp)
                        .stampsBackKeys(echo)
                        .dpadFocusable(focusRequester = fr, onBack = { handled++ }),
                )
            }
            runOnIdle { fr.requestFocus() }
            onNodeWithTag("p").performKeyInput { keyDown(key) }   // only the down stroke: the platform runs the callback on the up and does not deliver it
            waitForIdle()
            now += 2   // the platform callback runs just after the up stroke
        }
        return echo to handled
    }

    @Test fun `a Back key the inner handler consumes still opens the echo window`() {
        val (echo, handled) = stampedPress(Key.Back)
        assertEquals(1, handled)
        assertFalse(echo.dispatcherMayAct())
    }

    @Test fun `Escape is stamped the same way`() {
        val (echo, handled) = stampedPress(Key.Escape)
        assertEquals(1, handled)
        assertFalse(echo.dispatcherMayAct())
    }

    @Test fun `a key that is not Back leaves the dispatcher free`() {
        val (echo, _) = stampedPress(Key.DirectionLeft)
        assertTrue(echo.dispatcherMayAct())
    }
}
