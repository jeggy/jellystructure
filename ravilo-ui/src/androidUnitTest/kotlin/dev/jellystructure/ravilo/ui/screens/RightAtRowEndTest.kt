package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.ravilo.ui.components.APP_BAR_AVATAR_TAG
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.Person
import dev.jellystructure.shared.tv.SearchResults
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.SeriesDetail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-9885 — Right at the end of a row stays where it is. With nothing to the right of the focused item the platform's
 * focus search took the nearest focusable up and to the right: a top-bar tab, the bar's Search or avatar, or Search's
 * field. Walked key by key on the Android focus path, on pages drawn with the bar they have in the app: a Right press
 * never ends in the top bar (FR-1) nor in Search's field row (FR-2). Home's rows (FR-3) are in [HomeFocusTest].
 * Stand-in titles only. A TV-sized configuration.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television")
@OptIn(ExperimentalTestApi::class)
class RightAtRowEndTest {
    @get:Rule val rule = createComposeRule()

    @Before fun init() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    private fun card(id: String, kind: MediaKind = MediaKind.MOVIE) = MediaCard(id = id, kind = kind, title = "Stand-in $id", year = 2020,
        genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private val series = SeriesDetail(
        card = card("series", MediaKind.SERIES),
        synopsis = "A stand-in synopsis about a lighthouse keeper.",
        seasons = (1..3).map { s ->
            Season(index = s, name = "Season $s", episodes = (1..6).map { e ->
                Episode(id = "s${s}e$e", episodeNumber = e, title = "Episode $e", runtime = 11, overview = null, stillUrl = null, file = "/tv/show/S${s}E$e.mkv")
            })
        },
        cast = emptyList(), related = emptyList(), startOver = true, shuffle = false,
    )

    private val film = MovieDetail(
        card = card("film"), synopsis = "A stand-in synopsis about a ferry.", runtime = 100,
        cast = (1..3).map { Person(id = "p$it", name = "Person $it", role = null, imageUrl = null) },
        related = (1..3).map { card("rel$it") },
        genres = listOf("Drama", "Comedy"),
    )

    /** [web] — Ravilo Web's wide window: the same layout, the arrows moved by the app root (R350 FR-R350-19). */
    @Composable
    private fun Platform(web: Boolean, content: @Composable () -> Unit) {
        if (web) Box(Modifier.arrowKeysMoveFocus(true)) { content() } else content()
    }

    private fun renderSeries(web: Boolean = false) {
        rule.setContent {
            Platform(web) {
                SeriesDetailLoaded(
                    wireDetail = series, overlay = mapOf(series.card.id to CardPlayState()), onBack = {}, onPlay = {}, onMarkEpisode = { _, _ -> },
                    onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = null, onGenreSelect = null,
                    displayName = "Olivar", onNavSelect = {}, onProfile = {}, onSearch = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(SeriesDetailTags.PLAY).assertIsFocused()
    }

    private fun renderFilm() {
        rule.setContent {
            MovieDetailLoaded(
                detail = film, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {},
                onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = { _, _ -> },
                displayName = "Olivar", onNavSelect = {}, onProfile = {}, onSearch = {}, onAnother = null,
            )
        }
        rule.waitForIdle()
        rule.onNode(isFocused() and (hasTestTag("movie-play") or hasAnyAncestor(hasTestTag("movie-play"))), useUnmergedTree = true).assertExists()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun focusedNode(): SemanticsNode =
        rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().also { assertTrue(it.isNotEmpty(), "something holds focus") }.first()

    private val barItem = SemanticsMatcher("a top-bar item") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("app-bar-") == true }
    private fun focusedOn(matcher: SemanticsMatcher) =
        rule.onAllNodes(isFocused() and (matcher or hasAnyAncestor(matcher) or hasAnyDescendant(matcher)), useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()
    private fun inBar() = focusedOn(barItem)

    /** Right until a press moves nothing; the number of presses that moved focus. */
    private fun rightUntilStill(): Int {
        var moves = 0
        repeat(24) {
            val before = focusedNode().id
            press(Key.DirectionRight)
            if (focusedNode().id == before) return moves
            moves++
        }
        error("Right never stopped moving focus")
    }

    /** From where focus is: Right to the end of the row, and the end is on the row, not above it. */
    private fun rightEndsOnTheRow(what: String) {
        val top = focusedNode().boundsInRoot.top
        rightUntilStill()
        assertFalse(inBar(), "FR-1 — $what: Right ended in the top bar")
        assertTrue(focusedNode().boundsInRoot.top >= top - 1f, "$what: Right moved focus up, from $top to ${focusedNode().boundsInRoot.top}")
    }

    @Test fun `FR-1 — a series page, Right from Play ends on the last action button, not in the bar`() {
        renderSeries()
        rightEndsOnTheRow("the action row")
        press(Key.DirectionRight)
        assertFalse(inBar(), "FR-1 — and a further Right still does nothing")
    }

    @Test fun `FR-1 — a series page, the rows above and below Play end on themselves too`() {
        renderSeries()
        press(Key.DirectionDown)                      // the season pills
        rightEndsOnTheRow("the season pills")
        press(Key.DirectionDown)                      // the episode rail
        rightEndsOnTheRow("the episode rail")
    }

    @Test fun `FR-1 — a film page, Right from Play and from what is above it never ends in the bar`() {
        renderFilm()
        rightEndsOnTheRow("the action row")
        repeat(3) {                                   // the synopsis, the genre chips: whatever the page has above Play
            press(Key.DirectionUp)
            if (inBar()) return
            rightEndsOnTheRow("above Play, step ${it + 1}")
        }
    }

    @Test fun `FR-1 — Up still reaches the bar, Right inside it still walks to the avatar, and Down comes back`() {
        renderSeries()
        repeat(4) { if (!inBar()) press(Key.DirectionUp) }
        assertTrue(inBar(), "Up from the page reaches the bar")
        rightUntilStill()
        assertTrue(focusedOn(hasTestTag(APP_BAR_AVATAR_TAG)), "Right along the bar ends on the avatar")
        press(Key.DirectionDown)
        assertFalse(inBar(), "Down leaves the bar")
    }

    @Test fun `FR-1 — the web's wide window, where the app root moves the arrows — the same end`() {
        renderSeries(web = true)
        rightEndsOnTheRow("the action row, arrows by the root")
        repeat(4) { if (!inBar()) press(Key.DirectionUp) }
        assertTrue(inBar(), "Up from the page reaches the bar")
    }

    @Test fun `FR-2 — Search, Right along a row of results ends on a result, never on the field`() {
        val cards = (1..12).map { card("t$it") }
        val store = SearchStore { q -> SearchResults(q, cards) }
        rule.setContent { SearchScreen(store = store, onBack = {}, onItemSelect = {}, topBar = SearchPageBar(onNavSelect = {}, onProfile = {})) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Stand-in t1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        val field = rule.onNodeWithTag(SearchTags.FIELD)
        field.assertIsFocused()
        press(Key.DirectionDown)
        assertTrue(focusedOn(hasText("Stand-in t1")), "Down from the field is the first result")
        rightEndsOnTheRow("the first row of results")
        field.assertIsNotFocused()
        press(Key.DirectionDown)
        rightEndsOnTheRow("the next row of results")
        field.assertIsNotFocused()
        press(Key.DirectionUp)
        press(Key.DirectionUp)                        // Up from the first row is still the field (R350 FR-R350-4)
        field.assertIsFocused()
    }

    @Test fun `FR-2 — Search, a row of two results, Right on the second stays on it`() {
        val cards = (1..2).map { card("t$it") }
        val store = SearchStore { q -> SearchResults(q, cards) }
        rule.setContent { SearchScreen(store = store, onBack = {}, onItemSelect = {}, topBar = SearchPageBar(onNavSelect = {}, onProfile = {})) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Stand-in t1"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        val field = rule.onNodeWithTag(SearchTags.FIELD)
        press(Key.DirectionDown)
        assertTrue(focusedOn(hasText("Stand-in t1")), "Down from the field is the first result")
        press(Key.DirectionRight)
        assertTrue(focusedOn(hasText("Stand-in t2")), "Right is the second result")
        repeat(2) {
            press(Key.DirectionRight)
            assertTrue(focusedOn(hasText("Stand-in t2")), "Right on the last result of a short row stays on it")
            field.assertIsNotFocused()
            assertFalse(inBar(), "FR-1 — nor in the top bar")
        }
        press(Key.DirectionUp)                        // Up is still the field (R350 FR-R350-4)
        field.assertIsFocused()
    }
}
