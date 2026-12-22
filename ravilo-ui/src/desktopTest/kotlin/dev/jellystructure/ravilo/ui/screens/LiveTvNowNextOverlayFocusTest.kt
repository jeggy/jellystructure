package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.shared.tv.LiveTvChannel
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-9893 (R177, Live TV viewing) — the Now/Next panel that Up opens takes focus on the row of the channel being
 * watched; OK tunes it. Focus used to stay on the player root, so no key did anything.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LiveTvNowNextOverlayFocusTest {
    private fun ch(i: Int) = LiveTvChannel(channelId = "c$i", name = "Overlay Test $i", number = i, order = i, shown = true, logoUrl = null, category = "", hasGuide = false)

    @Test
    fun `the panel opens with focus on the current channel's row and OK tunes it`() = runComposeUiTest {
        var tuned: String? = null
        setContent { NowNextOverlay(channels = (1..5).map(::ch), currentChannelId = "c3", onSelect = { tuned = it.channelId }, onDismiss = {}) }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        onNode(isFocused()).assertTextContains("Overlay Test 3", substring = true)
        onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        waitForIdle()
        assertEquals("c3", tuned)
    }

    /**
     * DEB-9966 — the rows move the highlight themselves, both ways, so it does not depend on what the host does with
     * a key: the player root takes Up (LiveTvNowNextOverlayKeysTest has the TV's case), and a computer's arrow keys
     * have no focus move of their own, so there neither key moved it.
     */
    @Test
    fun `Up and Down move the highlight under a host that has its own Up handler`() = runComposeUiTest {
        var hostUps = 0
        setContent {
            // what LiveTvPlayerScreen's root is to the panel: an ancestor that handles Up, Left and Right
            Box(Modifier.dpadFocusable(onUp = { hostUps++ }, onLeft = {}, onRight = {})) {
                NowNextOverlay(channels = (1..5).map(::ch), currentChannelId = "c3", onSelect = {}, onDismiss = {})
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(isFocused() and hasText("Overlay Test 3", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        fun press(key: Key, lands: Int) {
            onRoot().performKeyInput { pressKey(key) }
            waitForIdle()
            onNode(isFocused()).assertTextContains("Overlay Test $lands", substring = true)
        }
        press(Key.DirectionDown, lands = 4)
        press(Key.DirectionUp, lands = 3)
        press(Key.DirectionUp, lands = 2)
        press(Key.DirectionUp, lands = 1)
        press(Key.DirectionUp, lands = 1)      // the first row: nothing above it, the highlight stays
        repeat(4) { press(Key.DirectionDown, lands = it + 2) }
        press(Key.DirectionDown, lands = 5)    // the last row: nothing under it
        assertEquals(0, hostUps, "an Up inside the panel is the panel's, never the player's")
    }
}
