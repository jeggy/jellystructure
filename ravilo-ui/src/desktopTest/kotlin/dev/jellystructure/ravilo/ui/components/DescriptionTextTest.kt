package dev.jellystructure.ravilo.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-11070 (FR-10) — the FR-1 text opens a link on a click, only on its characters, and never on a TV or as a focus stop. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class DescriptionTextTest {
    private val url = "https://example.com/watch?v=1"
    private val body = "Words before the link. $url"

    private class Recorder : UriHandler {
        val opened = mutableListOf<String>()
        override fun openUri(uri: String) { opened += uri }
    }

    private inline fun draw(
        text: String = body, live: Boolean = true,
        crossinline block: androidx.compose.ui.test.ComposeUiTest.(Recorder, () -> TextLayoutResult) -> Unit,
    ) = runComposeUiTest {
        val rec = Recorder()
        var layout: TextLayoutResult? = null
        setContent {
            CompositionLocalProvider(LocalUriHandler provides rec) {
                RaviloTheme {
                    DescriptionTextCore(
                        text, live, Modifier.width(600.dp).testTag("desc"), fontSize = 15.sp,
                        onTextLayout = { layout = it },
                    )
                }
            }
        }
        waitForIdle()
        block(rec) { layout!! }
    }

    /** The centre of character [index], in the text's own pixels. */
    private fun TextLayoutResult.centre(index: Int): Offset = getBoundingBox(index).center

    @Test
    fun `a click on the link opens its URL once`() = draw { rec, layout ->
        val at = layout().centre(body.indexOf("example"))
        onNodeWithTag("desc").performTouchInput { click(at) }
        waitForIdle()
        assertEquals(listOf(url), rec.opened)
    }

    @Test
    fun `a mouse click on the link opens its URL once`() = draw { rec, layout ->
        val at = layout().centre(body.indexOf("example"))
        onNodeWithTag("desc").performMouseInput { click(at) }
        waitForIdle()
        assertEquals(listOf(url), rec.opened)
    }

    @Test
    fun `a click on the plain words opens nothing`() = draw { rec, layout ->
        val at = layout().centre(body.indexOf("before"))
        onNodeWithTag("desc").performTouchInput { click(at) }
        waitForIdle()
        assertTrue(rec.opened.isEmpty())
    }

    @Test
    fun `with the TV gate on nothing opens and the string has no link span`() = draw(live = false) { rec, layout ->
        val at = layout().centre(body.indexOf("example"))
        onNodeWithTag("desc").performTouchInput { click(at) }
        waitForIdle()
        assertTrue(rec.opened.isEmpty())
        val node = onNodeWithTag("desc").fetchSemanticsNode()
        val text = node.config.getOrNull(SemanticsProperties.Text)!!.single()
        assertEquals(body, text.text)
        assertTrue(text.spanStyles.isEmpty())
        assertTrue(node.config.getOrNull(SemanticsActions.CustomActions).isNullOrEmpty())
    }

    @Test
    fun `the link is drawn as a span and offers one accessibility action`() = draw { rec, _ ->
        val node = onNodeWithTag("desc").fetchSemanticsNode()
        val text = node.config.getOrNull(SemanticsProperties.Text)!!.single()
        assertEquals(body, text.text)
        assertEquals(1, text.spanStyles.size)
        assertEquals(body.indexOf(url), text.spanStyles.single().start)
        val actions = node.config.getOrNull(SemanticsActions.CustomActions)!!
        assertEquals(1, actions.size)
        actions.single().action()
        assertEquals(listOf(url), rec.opened)
    }

    @Test
    fun `a text with no link is a plain Text`() = draw(text = "No address here.") { rec, layout ->
        val node = onNodeWithTag("desc").fetchSemanticsNode()
        assertTrue(node.config.getOrNull(SemanticsProperties.Text)!!.single().spanStyles.isEmpty())
        assertNull(node.config.getOrNull(SemanticsActions.CustomActions))
        onNodeWithTag("desc").performTouchInput { click(layout().centre(2)) }
        assertTrue(rec.opened.isEmpty())
    }

    /** Tab from a first stop through a description, and report which stop it reaches next. */
    private fun nextStopAfterTab(text: String): String? {
        var reached: String? = null
        runComposeUiTest {
            val first = FocusRequester()
            setContent {
                RaviloTheme {
                    Column {
                        Column(Modifier.focusRequester(first).onFocusChanged { if (it.isFocused) reached = "first" }.focusable()) {}
                        DescriptionTextCore(text, true, Modifier.width(600.dp), fontSize = 15.sp)
                        Column(Modifier.onFocusChanged { if (it.isFocused) reached = "after" }.focusable()) {}
                    }
                }
            }
            waitForIdle()
            runOnIdle { first.requestFocus() }
            waitForIdle()
            onRoot().performKeyInput { pressKey(Key.Tab) }
            waitForIdle()
        }
        return reached
    }

    @Test
    fun `a text holding a link adds no focus stop`() {
        assertEquals("after", nextStopAfterTab("No address here."))
        assertEquals(nextStopAfterTab("No address here."), nextStopAfterTab(body))
    }
}
