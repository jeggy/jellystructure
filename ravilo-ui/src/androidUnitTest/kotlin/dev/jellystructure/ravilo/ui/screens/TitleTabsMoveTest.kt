package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.ravilo.ui.theme.LocalReducedMotion
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.Person
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * DEB-10870 (DEB-10830 FR-25) — the tabs move: a press builds the new tab's content 120 ms later and lands it at 220 ms, the old one is on screen until
 * then; a held key never builds a tab it passes through; reduced motion is a cut. The timing itself is pinned in [TitlePageMotionTest]; this walks it
 * through the page on a paused clock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class TitleTabsMoveTest {
    @get:Rule val rule = createComposeRule()

    private fun card(id: String) = MediaCard(id = id, title = "Title $id", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    // A film: Details · Cast & Crew · More Like This, and it opens on Details.
    private val film = MovieDetail(
        card = card("film"), synopsis = null, runtime = 100,
        cast = (1..8).map { Person(id = "p$it", name = "Person $it", role = null, imageUrl = null) },
        related = (1..8).map { card("rel$it") },
        genres = listOf("Drama"),
    )

    private fun render(reduced: Boolean = false) {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides reduced) {
                MovieDetailLoaded(
                    detail = film, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {},
                    onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = null,
                    displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                    returnTarget = DetailReturnTarget(),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("movie-play").assertIsFocused()
        pressIdle(Key.DirectionDown)                                   // the open tab: Details
        rule.onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS), useUnmergedTree = true).assertIsFocused()
    }

    private fun pressIdle(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun built(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun details() = built(TitleTabsTags.DETAILS)
    private fun castFaces() = built(TitleTabsTags.cast("p1"))
    private fun relatedTiles() = built(TitleTabsTags.related("rel1"))

    @Test fun `a press leaves the old tab on screen until the new one is built at 120 ms, and settles on the new one at 220 ms`() {
        render()
        rule.mainClock.autoAdvance = false
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.mainClock.advanceTimeBy(16)
        assertEquals(1, details(), "the outgoing tab is still there at 16 ms")
        assertEquals(0, castFaces(), "the incoming tab is not built yet")
        rule.mainClock.advanceTimeBy(64)                                // ~80 ms
        assertEquals(1, details()); assertEquals(0, castFaces())
        rule.mainClock.advanceTimeBy(64)                                // ~144 ms: built
        assertEquals(0, details(), "the outgoing tab is gone once the incoming is built")
        assertEquals(1, castFaces())
        rule.mainClock.advanceTimeBy(300)
        assertEquals(0, details()); assertEquals(1, castFaces())
        rule.onNodeWithTag(TitleTabsTags.tab(TitleTab.CAST), useUnmergedTree = true).assertIsFocused()
    }

    @Test fun `holding Right builds only the tab it comes to - a tab passed through in under 120 ms is never composed`() {
        render()
        rule.mainClock.autoAdvance = false
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }           // Details → Cast & Crew
        rule.mainClock.advanceTimeBy(48)
        assertEquals(0, castFaces(), "Cast & Crew is passed through")
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }           // → More Like This
        for (step in 1..6) {
            rule.mainClock.advanceTimeBy(16)
            assertEquals(0, castFaces(), "Cast & Crew is never built (${step * 16} ms after the second press)")
        }
        rule.mainClock.advanceTimeBy(400)
        assertEquals(0, castFaces()); assertEquals(0, details())
        assertEquals(1, relatedTiles(), "the content lands on More Like This")
        rule.onNodeWithTag(TitleTabsTags.tab(TitleTab.RELATED), useUnmergedTree = true).assertIsFocused()
        assertEquals(1, built(TitleTabsTags.GRID), "one grid on screen")
    }

    @Test fun `under reduced motion every change of tab is a cut`() {
        render(reduced = true)
        rule.mainClock.autoAdvance = false
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.mainClock.advanceTimeBy(32)
        assertEquals(0, details()); assertEquals(1, castFaces())
    }
}
