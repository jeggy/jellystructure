package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.TvApiError
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * DEB-6782 (DEB-5835 FR-4, a-failure-says-what-happened-and-offers-a-way-out.md) — on a TV, Down from the search field reaches
 * Retry when the search failed, and Up from Retry returns to the field. A failure still never takes focus by itself
 * (`takeFocus = false`): the field keeps focus until the viewer presses Down. Library search and *Search to request*.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television")
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SearchFailureFocusTest {
    @get:Rule val rule = createComposeRule()

    private val cards = (1..3).map { i ->
        MediaCard(id = "t$i", kind = MediaKind.MOVIE, title = "Stand-in $i", year = 2020, genre = null, rating = null,
            posterUrl = null, backdropUrl = null)
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private val field get() = rule.onNodeWithTag(SearchTags.FIELD)
    private fun retryDrawn() = rule.onAllNodes(hasText("Retry"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun retryFocused() = rule.onNode(isFocused() and hasAnyDescendant(hasText("Retry")), useUnmergedTree = true).assertExists()

    private fun typeAndFail() {
        press(Key.DirectionCenter)
        field.performTextInput("boom")
        rule.waitUntil(10_000) { retryDrawn() }
        rule.waitForIdle()
    }

    @Test fun `a failed library search leaves focus on the field, Down reaches Retry and Up comes back`() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val asked = mutableListOf<String>()
        val store = SearchStore { q -> asked += q; if (q == "boom") throw TvApiError.Http(503, "x") else SearchResults(q, cards) }
        rule.setContent { SearchScreen(store = store, onBack = {}, onItemSelect = {}) }
        rule.waitForIdle()
        field.assertIsFocused()
        typeAndFail()
        field.assertIsFocused()                       // a failure never pulls focus off the field
        press(Key.DirectionDown)
        retryFocused()
        press(Key.DirectionUp)
        field.assertIsFocused()
        press(Key.DirectionDown)
        retryFocused()
        val before = asked.count { it == "boom" }
        press(Key.DirectionCenter)                    // OK on Retry asks the same query again
        rule.waitUntil(10_000) { asked.count { it == "boom" } > before }
        assertEquals(before + 1, asked.count { it == "boom" })
    }

    /** A [dev.jellystructure.shared.tv.TvApiClient] whose every request answers 503. */
    private fun failingClient(): dev.jellystructure.shared.tv.TvApiClient {
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(503).message("Unavailable")
                        .body("x".toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        return dev.jellystructure.shared.tv.TvApiClient(client, baseUrl = "http://fake.invalid", deviceToken = { "test" }, platform = "tv")
    }

    @Test fun `a failed Search to request leaves focus on the field, Down reaches Retry and Up comes back`() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val store = SeerrSearchStore(failingClient())
        rule.setContent { SeerrSearchScreen(store = store, onBack = {}, onEntrySelect = { _, _ -> }) }
        rule.waitForIdle()
        field.assertIsFocused()
        typeAndFail()
        field.assertIsFocused()
        press(Key.DirectionDown)
        retryFocused()
        press(Key.DirectionUp)
        field.assertIsFocused()
    }
}
