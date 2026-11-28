package dev.jellystructure.ravilo.ui.components

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.i18n.str
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-5837 FR-5 — the one empty look: a title, an optional body, an optional action. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EmptyStateCasesTest {
    @Test fun `no filter shows the title alone`() = runComposeUiTest {
        var title = ""; var reset = ""
        setContent { title = str("browse.empty_none"); reset = str("browse.reset_filters"); EmptyState(title) }
        onNodeWithText(title).assertExists()
        onAllNodesWithText(reset).assertCountEquals(0)
    }

    @Test fun `a filter that matches nothing shows the title and Reset, which acts`() = runComposeUiTest {
        var resets = 0; var reset = ""; var title = ""
        setContent { reset = str("browse.reset_filters"); title = str("browse.empty"); EmptyState(title, action = EmptyAction(reset) { resets++ }) }
        onNodeWithText(title).assertExists()
        onNodeWithText(reset).performClick()
        assertEquals(1, resets)
    }

    @Test fun `an empty feed shows title over body`() = runComposeUiTest {
        var title = ""; var body = ""
        setContent { title = str("home.empty"); body = str("home.empty_body"); EmptyState(title, body = body) }
        onNodeWithText(title).assertExists()
        onNodeWithText(body).assertExists()
    }

    @Test fun `an empty My List reads its own title over the hint`() = runComposeUiTest {
        var title = ""; var hint = ""
        setContent { title = str("browse.mylist_empty_title"); hint = str("browse.mylist_empty_hint", mapOf("button" to "+ x")); EmptyState(title, body = hint) }
        onNodeWithText(title).assertExists()
        onNodeWithText(hint).assertExists()
    }
}
