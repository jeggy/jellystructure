package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.Person
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * DEB-10241 (DEB-9839, FR-12) — every scrim is the page's own background: under a short tab (a film whose only tab is Cast & Crew,
 * one row of faces) the page's colour runs to the foot of the screen, folded or not, so the backdrop picture never shows below it.
 * A TV-sized configuration, so the layout family keeps its TV default.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp")
@OptIn(ExperimentalTestApi::class)
class TitlePageBackdropFootTest {
    @get:Rule val rule = createComposeRule()

    private val film = MovieDetail(
        card = MediaCard(id = "film", kind = MediaKind.MOVIE, title = "Stand-in film", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null),
        synopsis = null, runtime = 100,
        cast = (1..3).map { Person(id = "p$it", name = "Person $it", role = "Role $it", imageUrl = null) },
        related = emptyList(),
    )

    private fun footOfThePageColour(): Pair<Float, Float> {
        val below = rule.onNode(hasTestTag(TitleTabsTags.BELOW), useUnmergedTree = true).fetchSemanticsNode()
        val root = rule.onRoot().fetchSemanticsNode()
        return (below.positionInRoot.y + below.size.height) to root.size.height.toFloat()
    }

    @Test fun `the page's colour reaches the foot of the screen under a short tab, unfolded and folded`() {
        dev.jellystructure.ravilo.ui.RaviloAppContext.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        rule.setContent {
            MovieDetailLoaded(
                detail = film, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {},
                onRelatedSelect = {}, onCastSelect = { _, _ -> }, onGenreSelect = null,
                displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
            )
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        val (unfoldedFoot, screen) = footOfThePageColour()
        assertTrue(unfoldedFoot >= screen - 0.5f, "unfolded, the page's colour ends ${screen - unfoldedFoot} px above the foot")
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }   // the tab row: the hero folds
        rule.mainClock.advanceTimeBy(2_000)
        val (foldedFoot, _) = footOfThePageColour()
        assertTrue(foldedFoot >= screen - 0.5f, "folded, the page's colour ends ${screen - foldedFoot} px above the foot")
    }
}
