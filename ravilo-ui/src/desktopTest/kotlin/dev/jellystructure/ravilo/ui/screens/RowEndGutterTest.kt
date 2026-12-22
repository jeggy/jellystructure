package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.components.StaticContentRow
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-9886 (FR-11) — the tile that has focus rests between the two `raviloHPad` gutters, at both ends of a row. */
@OptIn(ExperimentalTestApi::class)
class RowEndGutterTest {
    private val keys = (0 until 30).map { "k$it" }
    private val first = FocusRequester()

    private fun ComposeUiTest.content(withTrailing: Boolean = false) {
        setContent {
            Box(Modifier.width(960.dp).arrowKeysMoveFocus(true)) {
                StaticContentRow(
                    title = "Row", items = keys, itemKey = { it },
                    trailingItem = if (withTrailing) ({ Box(Modifier.testTag("trailing").size(120.dp).focusable()) }) else null,
                ) { i, k, _ ->
                    Box(Modifier.testTag(k).size(120.dp).then(if (i == 0) Modifier.focusRequester(first) else Modifier).focusable())
                }
            }
        }
        waitForIdle()
        runOnIdle { first.requestFocus() }
        waitForIdle()
    }

    private fun ComposeUiTest.press(key: Key, times: Int) {
        repeat(times) {
            onRoot().performKeyInput { keyDown(key); keyUp(key) }
            waitForIdle()
        }
    }

    private fun ComposeUiTest.left(tag: String) = with(density) { onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.left.toDp().value }
    private fun ComposeUiTest.right(tag: String) = with(density) { onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.right.toDp().value }

    @Test fun `the last tile rests at the end gutter`() = runComposeUiTest {
        content()
        press(Key.DirectionRight, keys.size - 1)
        assertEquals(912f, right("k29"), 1f)
    }

    @Test fun `the first tile rests at the start gutter on the way back`() = runComposeUiTest {
        content()
        press(Key.DirectionRight, keys.size - 1)
        press(Key.DirectionLeft, keys.size - 1)
        assertEquals(48f, left("k0"), 1f)
    }

    @Test fun `a move between tiles wholly inside the gutters does not scroll the row`() = runComposeUiTest {
        content()
        // k0 rests at 48; k1 spans 176..296 (with spacing), both well inside 48..912.
        val before = left("k0")
        press(Key.DirectionRight, 1)
        assertEquals(before, left("k0"), 0.5f)
    }

    @Test fun `a trailing tile rests at the end gutter`() = runComposeUiTest {
        content(withTrailing = true)
        press(Key.DirectionRight, keys.size)
        assertEquals(912f, right("trailing"), 1f)
    }
}
