package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.ravilo.ui.components.DETAIL_SKELETON_HERO
import dev.jellystructure.ravilo.ui.components.DetailLoadingShell
import dev.jellystructure.ravilo.ui.components.DetailShellPage
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.MediaCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RatingBadge

/**
 * DEB-5839 (FR-4) — a title page opened from a tile draws the tile's title and year on its first frame, in the loaded hero's
 * box, and nothing the detail answer owns (no Play, no progress, no watched mark). With no card it is the plain skeleton.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class DetailCardHeaderTest {
    private val card = MediaCard(
        id = "m1", title = "Invented Film", year = 2001, genre = "Drama", rating = "PG", posterUrl = null, backdropUrl = null,
        progressPct = 0.4f, watched = true,
    )

    @Test fun `the first frame shows the card's title and year`() = runComposeUiTest {
        setContent { RaviloTheme { Box(Modifier.fillMaxSize()) { DetailLoadingShell(card) } } }
        onNodeWithText("Invented Film").assertExists()
        onNodeWithText("2001").assertExists()
    }

    @Test fun `no Play, progress, watched mark or badge is drawn from the card`() = runComposeUiTest {
        setContent { RaviloTheme { Box(Modifier.fillMaxSize()) { DetailLoadingShell(card) } } }
        assertEquals(0, onAllNodesWithTextCount("Play"))
        assertEquals(0, onAllNodesWithTextCount("PG"))
        assertEquals(0, onAllNodesWithTextCount("Drama"))
        assertEquals(0, onAllNodesWithTextCount("Watched"))
    }

    @Test fun `the hero is the same box with a card as without`() = runComposeUiTest {
        var withCard by androidx.compose.runtime.mutableStateOf(false)
        setContent { RaviloTheme { Box(Modifier.fillMaxSize()) { DetailLoadingShell(if (withCard) card else null) } } }
        val before = onNodeWithTag(DETAIL_SKELETON_HERO).fetchSemanticsNode().boundsInRoot
        runOnIdle { withCard = true }
        waitForIdle()
        assertEquals(before, onNodeWithTag(DETAIL_SKELETON_HERO).fetchSemanticsNode().boundsInRoot)
    }

    @Test fun `without a card there is no title text`() = runComposeUiTest {
        setContent { RaviloTheme { Box(Modifier.fillMaxSize()) { DetailLoadingShell(null) } } }
        assertEquals(0, onAllNodesWithTextCount("Invented Film"))
    }

    // DEB-6773 (FR-4) — the first frame reserves the loaded text rows, so a title with the full shape does not move when its detail lands.
    @Test fun `a film with the full shape keeps its title and year still when the detail lands`() = runSkikoComposeUiTest {
        val film = dev.jellystructure.shared.tv.MovieDetail(
            card = MediaCard(id = "m1", kind = MediaKind.MOVIE, title = "Invented Film", year = 2001, genre = null, rating = null, posterUrl = null, backdropUrl = null),
            synopsis = "An invented synopsis. ".repeat(40), runtime = 100, cast = emptyList(), related = emptyList(),
            genres = listOf("Drama", "Comedy"), audioLanguages = listOf("en", "da"), subtitleLanguages = listOf("en", "da"),
            ratingBadge = RatingBadge(region = "US", code = "PG", tier = 1),
        )
        var loaded by mutableStateOf(false)
        setContent {
            WithLocale("en") {
                Box(Modifier.size(1280.dp, 720.dp)) {
                    if (!loaded) DetailLoadingShell(film.card, DetailShellPage.FILM)
                    else MovieDetailLoaded(
                        detail = film, overlay = emptyMap(), onBack = {}, onPlay = {},
                        onMarkPlayed = {}, onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = null, onGenreSelect = null,
                        displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                    )
                }
            }
        }
        assertHeldStill(onLanded = { runOnIdle { loaded = true } })
    }

    @Test fun `a series with the full shape keeps its title and year still when the detail lands`() = runSkikoComposeUiTest {
        val series = dev.jellystructure.shared.tv.SeriesDetail(
            card = MediaCard(id = "s1", kind = MediaKind.SERIES, title = "Invented Series", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null),
            synopsis = "An invented synopsis. ".repeat(40),
            seasons = listOf(dev.jellystructure.shared.tv.Season(index = 1, name = "Season 1", episodes = (1..4).map {
                dev.jellystructure.shared.tv.Episode(id = "e$it", episodeNumber = it, title = "Episode $it", runtime = 11, overview = null, stillUrl = null, file = "/f/e$it.mkv")
            })),
            genres = listOf("Drama", "Comedy"), audioLanguages = listOf("en", "da"), subtitleLanguages = listOf("en", "da"),
            ratingBadge = RatingBadge(region = "US", code = "PG", tier = 1),
            cast = emptyList(), related = emptyList(), startOver = false, shuffle = false,
        )
        var loaded by mutableStateOf(false)
        setContent {
            WithLocale("en") {
                Box(Modifier.size(1280.dp, 720.dp)) {
                    if (!loaded) DetailLoadingShell(series.card, DetailShellPage.SERIES)
                    else SeriesDetailLoaded(
                        wireDetail = series, overlay = emptyMap(), onBack = {}, onPlay = {},
                        onMarkEpisode = { _, _ -> }, onMarkFavorite = {}, onRelatedSelect = {},
                        onCastSelect = null, onGenreSelect = null,
                        displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                    )
                }
            }
        }
        assertHeldStill(onLanded = { runOnIdle { loaded = true } })
    }

    /** The title's and the year's top edges on the first frame, then on the loaded page: within 2 px. */
    @OptIn(ExperimentalTestApi::class)
    private fun androidx.compose.ui.test.SkikoComposeUiTest.assertHeldStill(onLanded: () -> Unit) {
        waitForIdle()
        fun tops() = listOf("Invented", "20").map { text ->
            onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().first().boundsInRoot.top
        }
        val before = tops()
        onLanded()
        waitForIdle()
        val after = tops()
        before.zip(after).forEachIndexed { i, (b, a) ->
            assertTrue(kotlin.math.abs(a - b) <= 2f, "${listOf("title", "year")[i]} moved from $b to $a")
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTextCount(text: String) =
        onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size
}
