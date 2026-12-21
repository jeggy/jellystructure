package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/**
 * DEB-9825 (it-feels-fast.md FR-6, as amended 2026-12-21) — the start-up profile's journey steers the top bar by tag: it
 * presses Right until the tab or the Search circle it wants **reports focus**. That only works while the tag sits on the
 * node that takes focus, which is what these hold.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AppBarTagsTest {
    private val tabs = listOf("Home", "Movies", "Series", "Discover")

    @Test
    fun `every tab carries its tag on the node that takes focus`() = runComposeUiTest {
        val fr = FocusRequester()
        setContent {
            Box(Modifier.size(1280.dp, 200.dp)) { AppBar(navItems = tabs, activeNav = 0, navFR = fr, onSearch = {}, onProfile = {}) }
        }
        waitForIdle()
        runOnIdle { fr.requestFocus() }
        tabs.indices.forEach { i ->
            onNodeWithTag(appBarTabTag(i), useUnmergedTree = true).assertIsFocused()
            onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        }
    }

    @Test
    fun `Right from the last tab reaches the Search circle, which reports focus under its tag`() = runComposeUiTest {
        val fr = FocusRequester()
        setContent {
            Box(Modifier.size(1280.dp, 200.dp)) { AppBar(navItems = tabs, activeNav = 0, navFR = fr, onSearch = {}, onProfile = {}) }
        }
        waitForIdle()
        runOnIdle { fr.requestFocus() }
        // Four tabs, then whatever pills this platform draws between them and Search: never more than the journey's own budget.
        var steps = 0
        while (steps < 8 && runCatching { onNodeWithTag(APP_BAR_SEARCH_TAG, useUnmergedTree = true).assertIsFocused() }.isFailure) {
            onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            steps++
        }
        onNodeWithTag(APP_BAR_SEARCH_TAG, useUnmergedTree = true).assertIsFocused()
    }
}
