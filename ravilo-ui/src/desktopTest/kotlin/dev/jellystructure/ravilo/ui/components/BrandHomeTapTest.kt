package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.i18n.str
import kotlin.test.Test
import androidx.compose.runtime.CompositionLocalProvider
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import kotlin.test.assertEquals

/** DEB-6526 slice 1 (FR-1, FR-3, FR-4) — the wide bar's logo + wordmark is a Home tap that never takes focus. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BrandHomeTapTest {
    private val tabs = listOf("Home", "Movies", "Series", "Discover")

    private var homeLabel = ""

    private inline fun bar(active: Int = 2, crossinline block: androidx.compose.ui.test.ComposeUiTest.(List<Int>) -> Unit) = runComposeUiTest {
        val picked = mutableListOf<Int>()
        setContent { homeLabel = str("nav.home"); Box(Modifier.size(1280.dp, 200.dp)) { AppBar(navItems = tabs, activeNav = active, onNavSelect = { picked += it }) } }
        waitForIdle()
        block(picked)
    }

    @Test
    fun `a click on the wordmark records Home`() = bar { picked ->
        onNodeWithText("Ravilo").performClick()
        assertEquals(listOf(0), picked)
    }

    @Test
    fun `the lockup takes no focus`() = bar { _ ->
        val node = onNodeWithText("Ravilo")
        node.fetchSemanticsNode().config.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke()
        waitForIdle()
        node.assertIsNotFocused()
        repeat(8) {
            onRoot().performKeyInput { pressKey(Key.Tab) }
            waitForIdle()
            node.assertIsNotFocused()
        }
    }

    @Test
    fun `the lockup is a Home button for a screen reader`() = bar { picked ->
        val node = onNodeWithText("Ravilo")
        node.assert(SemanticsMatcher("Role.Button") { it.config.getOrNull(SemanticsProperties.Role) == Role.Button })
        val action = node.fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)
        assertEquals(homeLabel, action?.label)
        action?.action?.invoke()
        waitForIdle()
        assertEquals(listOf(0), picked)
    }

    @Test
    fun `the Home tab still records Home`() = bar { picked ->
        onNodeWithText("Home").performClick()
        assertEquals(listOf(0), picked)
    }

    private inline fun phone(noinline home: (() -> Unit)?, badge: Boolean = false, crossinline block: androidx.compose.ui.test.ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalHandset provides true, LocalBrandHome provides home) {
                Box(Modifier.size(400.dp, 200.dp)) {
                    AppBar(navItems = tabs, activeNav = 0, onNavSelect = {}, brandBadge = if (badge) ({ androidx.compose.material3.Text("Badge") }) else null)
                }
            }
        }
        waitForIdle()
        block()
    }

    @Test
    fun `a phone tap on the wordmark runs the brand action once`() {
        var n = 0
        phone({ n++ }) { onNodeWithText("Ravilo").performClick(); assertEquals(1, n) }
    }

    @Test
    fun `a phone tap on the badge runs the brand action`() {
        var n = 0
        phone({ n++ }, badge = true) { onNodeWithText("Badge").performClick(); assertEquals(1, n) }
    }

    @Test
    fun `the phone lockup click action runs the brand action`() {
        var n = 0
        phone({ n++ }) {
            onNodeWithText("Ravilo").fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            waitForIdle()
            assertEquals(1, n)
        }
    }

    @Test
    fun `the phone lockup takes no focus`() {
        phone({}) {
            val node = onNodeWithText("Ravilo")
            node.fetchSemanticsNode().config.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke()
            waitForIdle()
            node.assertIsNotFocused()
        }
    }

    @Test
    fun `a phone with no brand action does nothing and does not crash`() {
        phone(null) { onNodeWithText("Ravilo").performClick() }
    }
}
