package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.shared.tv.LiveTvChannel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEB-9966 (R177, FR-R177-3) — in the live player's Now/Next panel on a TV, Down moved the highlight and Up did not.
 * The panel is drawn inside the player root, and the root handles Up (it is the key that opens the panel): a key the
 * focused row leaves alone reaches the root, the root takes it, and Android's own focus move never runs. Down has no
 * handler on the root, which is why it worked. The rows move the highlight themselves, both ways. Stand-in channels only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class LiveTvNowNextOverlayKeysTest {
    @get:Rule val rule = createComposeRule()

    private fun ch(i: Int) = LiveTvChannel(channelId = "c$i", name = "Overlay Test $i", number = i, order = i, shown = true, logoUrl = null, category = "", hasGuide = false)

    private fun press(key: Key, lands: Int) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
        rule.onNode(isFocused()).assertTextContains("$lands · Overlay Test $lands")
    }

    private var hostUps = 0

    private fun open(count: Int, current: Int) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            // what LiveTvPlayerScreen's root is to the panel: an ancestor that handles Up, Left and Right
            Box(Modifier.dpadFocusable(onUp = { hostUps++ }, onLeft = {}, onRight = {})) {
                NowNextOverlay(channels = (1..count).map(::ch), currentChannelId = "c$current", onSelect = {}, onDismiss = {})
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused() and hasText("· Overlay Test $current", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `Up moves the highlight one row up under the player root's own Up handler`() {
        open(count = 5, current = 3)
        press(Key.DirectionDown, lands = 4)
        press(Key.DirectionUp, lands = 3)
        press(Key.DirectionUp, lands = 2)
        press(Key.DirectionUp, lands = 1)
        press(Key.DirectionUp, lands = 1)      // the first row: nothing above it, the highlight stays
        repeat(4) { press(Key.DirectionDown, lands = it + 2) }
        press(Key.DirectionDown, lands = 5)    // the last row: nothing under it
        assertEquals("an Up inside the panel is the panel's, never the player's", 0, hostUps)
    }

    // a lineup longer than the panel: the rows above and under the ones on screen are reached one press at a time
    @Test fun `Up and Down walk a lineup that does not fit the panel`() {
        open(count = 30, current = 20)
        for (n in 19 downTo 1) press(Key.DirectionUp, lands = n)
        for (n in 2..30) press(Key.DirectionDown, lands = n)
        assertEquals(0, hostUps)
    }
}
