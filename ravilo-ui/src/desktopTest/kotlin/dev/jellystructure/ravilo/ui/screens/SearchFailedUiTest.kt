package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.TvApiError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-5835 (a-failure-says-what-happened-and-offers-a-way-out.md FR-4) — a failed search says so, draws no count, and Retry re-queries. */
@OptIn(ExperimentalTestApi::class)
class SearchFailedUiTest {
    @Test fun `a failed search draws the failure with no count and Retry re-queries`() = runComposeUiTest {
        val asked = mutableListOf<String>()
        val store = SearchStore { q -> asked += q; if (q == "abc") throw TvApiError.Http(503, "x") else SearchResults(q, emptyList()) }
        setContent { SearchScreen(store, onBack = {}, onItemSelect = {}, externalQuery = "abc") }
        waitUntil(timeoutMillis = 10_000) { store.state.value is SearchState.Error }
        waitForIdle()
        onNodeWithText("Retry").assertIsDisplayed()
        assertTrue(onAllNodesWithTextCount("results") == 0 && onAllNodesWithTextCount("No results") == 0)
        val before = asked.count { it == "abc" }
        onNodeWithText("Retry").performClick()
        waitUntil(timeoutMillis = 10_000) { asked.count { it == "abc" } > before }
        assertEquals(before + 1, asked.count { it == "abc" })
    }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTextCount(s: String) =
        onAllNodes(hasText(s, substring = true)).fetchSemanticsNodes().size
}
