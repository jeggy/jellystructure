package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertIsFocused
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-6663 (DEB-6079 FR-2) — on Android's own focus system (what the TV runs), Cancel and Back from Home's can't-reach
 * Sign out dialog put focus on Sign out, still there several frames later, and one more Select reopens the dialog.
 * The desktop test of the same page passes against the build the Stue TV showed on Retry, so this one reads focus itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class HomeErrorSignOutFocusTest {
    @get:Rule val rule = createComposeRule()
    private var retries = 0
    private var focusManager: FocusManager? = null

    @Composable private fun Page() {
        focusManager = LocalFocusManager.current
        CompositionLocalProvider(LocalHandset provides false) {
            HomeErrorState(LoadErrorKind.UNREACHABLE, fakeTvApiClient { null }, { retries++ }, {}, desktop = false)
        }
    }

    private fun open() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)   // a TV is never in touch mode
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent { Page() }
        rule.waitForIdle()
        rule.onNodeWithText("Retry").assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithText("Sign out").assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        rule.onNodeWithText("Everyone on this TV").assertExists()
    }

    private fun assertBackOnSignOut() {
        rule.mainClock.advanceTimeBy(3_500)
        rule.waitForIdle()
        rule.onNodeWithText("Everyone on this TV").assertDoesNotExist()
        rule.onNodeWithText("Sign out").assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        rule.onNodeWithText("Everyone on this TV").assertExists()
        assertEquals(0, retries)
    }

    private fun key(k: Key) { rule.onRoot().performKeyInput { pressKey(k) }; rule.waitForIdle() }

    @Test fun `Cancel by Select leaves focus on Sign out`() {
        open()
        key(Key.DirectionDown); key(Key.DirectionDown); key(Key.DirectionLeft)
        rule.onNodeWithText("Cancel").assertIsFocused()
        key(Key.DirectionCenter)
        assertBackOnSignOut()
    }

    @Test fun `Back leaves focus on Sign out`() {
        open()
        key(Key.Back)
        assertBackOnSignOut()
    }

    /**
     * What the Stue TV showed: the platform hands focus to the first focusable (Retry) when the dialog's focused node
     * leaves (frame 1 here, before Sign out is asked for again), and on the device it can land after the first ask.
     */
    @Test fun `a platform refocus to Retry after the dialog closed is put back on Sign out`() {
        open()
        rule.mainClock.autoAdvance = false
        rule.onRoot().performKeyInput { pressKey(Key.Back) }
        var frames = 0
        while (rule.onAllNodes(hasText("Sign out") and isFocused()).fetchSemanticsNodes().isEmpty() && frames++ < 30) rule.mainClock.advanceTimeByFrame()
        assertTrue(frames < 30, "focus never came back to Sign out")
        rule.runOnIdle { focusManager!!.moveFocus(FocusDirection.Up) }
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        rule.mainClock.autoAdvance = true
        assertBackOnSignOut()
    }

    @Test fun `Up from Sign out right after the dialog closed is the viewer's and stays on Retry`() {
        open()
        key(Key.Back)
        key(Key.DirectionUp)
        rule.mainClock.advanceTimeBy(3_500)
        rule.waitForIdle()
        rule.onNodeWithText("Retry").assertIsFocused()
    }
}
