package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import kotlin.test.Test

/**
 * DEB-10698 (a-title-page-on-the-tv-has-tabs-under-a-lean-hero, FR-8 and FR-4; the *Build note* of DEB-10104) — an open season list or
 * More panel holds focus: Left and Right do nothing in it. They once left it for the tabs beside it, and the page swapped under the list.
 */
@OptIn(ExperimentalTestApi::class)
class TitlePagePanelHoldsFocusTest {
    private fun ComposeUiTest.pressDpad(key: Key) = onRoot().performKeyInput { pressKey(key) }

    private fun ComposeUiTest.holdsFocus(rowTag: String, content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
        setContent {
            Row(Modifier.fillMaxSize().arrowKeysMoveFocus(true)) {
                Box(Modifier.size(40.dp).testTag("tab-left").focusable())
                Box(Modifier.weight(1f)) { content() }
                Box(Modifier.size(40.dp).testTag("tab-right").focusable())
            }
        }
        waitForIdle()
        onNodeWithTag(rowTag).assertIsFocused()
        repeat(2) {
            pressDpad(Key.DirectionRight); waitForIdle()
            onNodeWithTag(rowTag).assertIsFocused()
            pressDpad(Key.DirectionLeft); waitForIdle()
            onNodeWithTag(rowTag).assertIsFocused()
        }
        onNodeWithTag("tab-left").assertIsNotFocused()
        onNodeWithTag("tab-right").assertIsNotFocused()
    }

    @Test fun `Right and Left in the open season list leave focus on its row`() = runComposeUiTest {
        holdsFocus(TitleTabsTags.seasonRow(1)) {
            SeasonList(
                rows = List(3) { SeasonListRow(it, "Season ${it + 1}", null) },
                shown = 1, onChoose = {}, onClose = {}, scope = rememberCoroutineScope(),
            )
        }
    }

    @Test fun `Right and Left in the open More panel leave focus on its row`() = runComposeUiTest {
        holdsFocus("more-watched") {
            MorePanel(
                listOf(MoreRow("more-watched", "Mark Watched") {}, MoreRow("more-remove", "Mark Unwatched") {}),
                PanelAnchor().also { it.control = androidx.compose.ui.geometry.Rect(0f, 300f, 60f, 340f) }, rememberCoroutineScope(),
            ) {}
        }
    }
}
