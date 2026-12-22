package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.shared.tv.LiveTvChannel
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-9893 (R177, Live TV viewing) — the Now/Next panel that Up opens takes focus on the row of the channel being
 * watched; OK tunes it (Up/Down are the platform's focus traversal, checked on the device). Focus used to stay on the player root, so no key did anything.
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
}
