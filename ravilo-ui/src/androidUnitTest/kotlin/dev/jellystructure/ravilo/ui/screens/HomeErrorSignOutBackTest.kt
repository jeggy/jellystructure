package dev.jellystructure.ravilo.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * DEB-6875 (DEB-5835 FR-2, DEB-6079) — the system Back with the Sign out confirm open on Home's can't-reach page closes
 * the confirm and the app stays up. A phone's Back never arrives as a key event (the desktop test sends one), so this
 * goes through the activity's OnBackPressedDispatcher, with a callback registered before the page standing in for the
 * root's exit: it must not run while the confirm is open, and does once it is closed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class HomeErrorSignOutBackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var exits = 0
    private var signedOut = 0

    private fun openConfirm() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) { override fun handleOnBackPressed() { exits++ } })
        rule.setContent {
            CompositionLocalProvider(LocalHandset provides true) {
                HomeErrorState(LoadErrorKind.UNREACHABLE, fakeTvApiClient { null }, {}, { signedOut++ }, desktop = false)
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Sign out").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Cancel").assertExists()
    }

    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    @Test fun `Back with the confirm open closes it and does not leave the page`() {
        openConfirm()
        back()
        rule.onNodeWithText("Cancel").assertDoesNotExist()
        rule.onNodeWithText("Retry").assertExists()
        assertEquals(0, exits)
        assertEquals(0, signedOut)
    }

    @Test fun `Back with the confirm closed is left to the root`() {
        openConfirm()
        back()
        back()
        assertEquals(1, exits)
    }
}
