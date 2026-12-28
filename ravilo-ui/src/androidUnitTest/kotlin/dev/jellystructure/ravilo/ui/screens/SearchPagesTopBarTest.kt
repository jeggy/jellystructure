package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-9812 (search-pages-keep-the-top-bar.md) — the library Search page and the request search page draw the top bar every
 * other page draws (FR-1, FR-2), and on the TV layout Up from the field reaches the bar's Search, Down comes back (FR-3).
 * DEB-9896 (FR-3, amended 2026-12-22) — Up from Clear reaches it too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television")
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SearchPagesTopBarTest {
    @get:Rule val rule = createComposeRule()

    @Before fun init() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    private val tabs = mutableListOf<Int>()
    private val bar = SearchPageBar(onNavSelect = { tabs += it }, onProfile = {})

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private val field get() = rule.onNodeWithTag(SearchTags.FIELD)
    private fun brandDrawn() = rule.onAllNodes(hasText("Ravilo"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun tabFocused(label: String) =
        // DEB-11328 — on the TV a tab is a face with the word inside it, so the focus node is the face and the word is its child.
        rule.onNode(isFocused() and (hasText(label) or hasAnyDescendant(hasText(label))), useUnmergedTree = true).assertExists()

    private val libraryStore get() = SearchStore { q -> SearchResults(q, emptyList()) }

    /** A client whose every request answers 503: the request search page needs one, and its answer does not matter here. */
    private fun client(): TvApiClient {
        val http = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(503).message("Unavailable")
                        .body("x".toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        return TvApiClient(http, baseUrl = "http://fake.invalid", deviceToken = { "test" }, platform = "tv")
    }

    @Test fun `the library Search page draws the TV bar when given its actions, and none without`() {
        var withBar by mutableStateOf(false)
        rule.setContent { SearchScreen(store = libraryStore, onBack = {}, onItemSelect = {}, topBar = if (withBar) bar else null) }
        rule.waitForIdle()
        assertTrue(!brandDrawn(), "no actions, no bar: the shape every other Search test composes")
        withBar = true
        rule.waitForIdle()
        assertTrue(brandDrawn(), "FR-1 — the brand is on the TV layout's Search page")
        for (label in listOf("Home", "Movies", "Series", "Discover")) {
            assertTrue(rule.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "FR-1 — the $label tab")
        }
    }

    @Test fun `on the library Search page Up from the field reaches the bar's Search and Down comes back`() {
        rule.setContent { SearchScreen(store = libraryStore, onBack = {}, onItemSelect = {}, topBar = bar) }
        rule.waitForIdle()
        field.assertIsFocused()                       // R350 — arrival is unchanged
        press(Key.DirectionUp)
        field.assertIsNotFocused()
        press(Key.DirectionLeft)                      // Left from the bar's Search is the last tab: Up landed on Search
        tabFocused("Discover")
        press(Key.DirectionDown)
        field.assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionCenter)                    // the bar's Search on Search: back to the field, no second page
        field.assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)                    // a tab does what it does on every page
        assertEquals(listOf(3), tabs)
    }

    @Test fun `on the library Search page Up from Clear reaches the bar's Search and Down comes back to the field`() {
        val cards = (1..12).map { i ->
            MediaCard(id = "t$i", kind = MediaKind.MOVIE, title = "Stand-in $i", year = 2020, genre = null, rating = null,
                posterUrl = null, backdropUrl = null)
        }
        val store = SearchStore { q -> SearchResults(q, cards) }
        val clear = rule.onNodeWithTag(SearchTags.CLEAR, useUnmergedTree = true)
        rule.setContent { SearchScreen(store = store, onBack = {}, onItemSelect = {}, topBar = bar) }
        rule.waitForIdle()
        press(Key.DirectionCenter)                    // R350 — OK on the field is what lets it take text
        field.performTextInput("Stand")
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Stand-in 1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        press(Key.DirectionDown)                      // to the results and back: on the field, no longer editing
        press(Key.DirectionUp)
        field.assertIsFocused()
        press(Key.DirectionRight)                     // R365 — Clear is Right of the field
        clear.assertIsFocused()
        press(Key.DirectionUp)
        clear.assertIsNotFocused()
        press(Key.DirectionLeft)                      // Left from the bar's Search is the last tab: Up landed on Search
        tabFocused("Discover")
        press(Key.DirectionDown)
        field.assertIsFocused()                       // Down from the bar is the field's, never Clear's
    }

    @Test fun `with no results and the field still being edited, Right at the end reaches Clear and Up reaches the bar's Search`() {
        val store = SearchStore { q -> SearchResults(q, emptyList()) }
        val clear = rule.onNodeWithTag(SearchTags.CLEAR, useUnmergedTree = true)
        rule.setContent { SearchScreen(store = store, onBack = {}, onItemSelect = {}, topBar = bar) }
        rule.waitForIdle()
        press(Key.DirectionCenter)                    // OK starts editing; Back would hide the keyboard and leave it so
        field.performTextInput("zzqx")
        rule.waitForIdle()
        press(Key.DirectionRight)                     // the caret is at the end of the text: Clear
        clear.assertIsFocused()
        press(Key.DirectionLeft)
        field.assertIsFocused()
        press(Key.DirectionUp)                        // still editing, one line: Up is the bar's
        field.assertIsNotFocused()
        press(Key.DirectionLeft)
        tabFocused("Discover")
    }

    @Test fun `the request search page draws the TV bar, Up reaches its Search and OK there opens the library Search`() {
        var opened = 0
        rule.setContent {
            SeerrSearchScreen(store = SeerrSearchStore(client()), onBack = {}, onEntrySelect = { _, _ -> }, topBar = bar, onOpenSearch = { opened++ })
        }
        rule.waitForIdle()
        assertTrue(brandDrawn(), "FR-2 — the brand is on the TV layout's request search page")
        field.assertIsFocused()
        press(Key.DirectionUp)
        field.assertIsNotFocused()
        press(Key.DirectionDown)
        field.assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(1, opened)
    }

    @Test fun `on the TV layout the field sits in the title's row, so the results start one field higher`() {
        rule.setContent { SearchScreen(store = libraryStore, onBack = {}, onItemSelect = {}, topBar = bar) }
        rule.waitForIdle()
        val fieldBox = field.getBoundsInRoot()
        val titleBox = rule.onNode(hasText("Search"), useUnmergedTree = true).getBoundsInRoot()
        val fieldMid = (fieldBox.top + fieldBox.bottom) / 2
        val titleMid = (titleBox.top + titleBox.bottom) / 2
        assertTrue(kotlin.math.abs((fieldMid - titleMid).value) <= 2f, "FR-4 — the field and the title share a row ($fieldMid vs $titleMid)")
        assertTrue(fieldBox.left > titleBox.right, "FR-4 — the field starts after the title")
    }

    @Test fun `the request search page draws the phone's brand row`() {
        rule.setContent {
            CompositionLocalProvider(LocalHandset provides true) {
                SeerrSearchScreen(store = SeerrSearchStore(client()), onBack = {}, onEntrySelect = { _, _ -> })
            }
        }
        rule.waitForIdle()
        assertTrue(brandDrawn(), "FR-2 — brand · cast on a phone")
    }
}
