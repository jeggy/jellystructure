package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.shared.tv.Episode
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.Season
import dev.jellystructure.shared.tv.SeriesDetail
import kotlin.test.Test
import kotlin.test.assertTrue

/** DEB-6606 (FR-R295-3, FR-R306-1b) — on a phone the hero's text block sits at the hero's foot, not its top. */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class PhoneDetailHeroTest {
    private val detail = SeriesDetail(
        card = MediaCard(id = "s1", kind = MediaKind.SERIES, title = "Invented Series", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null),
        synopsis = "An invented synopsis.",
        seasons = listOf(Season(index = 1, name = "Season 1", episodes = (1..12).map {
            Episode(id = "e$it", episodeNumber = it, title = "Episode $it", runtime = 11, overview = null, stillUrl = null, file = "/f/e$it.mkv")
        })),
        genres = listOf("Drama","Comedy"), audioLanguages = listOf("en","da"), subtitleLanguages = listOf("en","da","fo"), logoUrl = "/img/logo.png", logoInk = "light",
        cast = emptyList(), related = emptyList(), startOver = false, shuffle = false,
    )

    @Test fun `phone series hero with the more control keeps its actions 44 dp above the hero foot`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(1080f, 2400f), density = Density(2.625f)) {
        setContent {
            CompositionLocalProvider(LocalCompact provides true, dev.jellystructure.ravilo.ui.theme.LocalHandset provides true) {
                WithLocale("en") {
                    Box(Modifier.size(411.dp, 914.dp)) {
                        SeriesDetailLoaded(
                            wireDetail = detail, overlay = mapOf("s1" to dev.jellystructure.shared.tv.CardPlayState(inContinue = true)), onBack = {}, onPlay = {},
                            onMarkEpisode = { _, _ -> }, onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = null, onGenreSelect = null,
                            displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                        )
                    }
                }
            }
        }
        waitForIdle()
        val play = onNodeWithTag(SeriesDetailTags.PLAY).fetchSemanticsNode().boundsInRoot
        val h = with(density) { 914.dp.toPx() }
        assertTrue(kotlin.math.abs(play.bottom - (h - with(density) { 44.dp.toPx() })) <= 1.5f, "Play bottom ${play.bottom} of $h")
    }

    @Test fun `phone film hero with the more control keeps its actions 44 dp above the hero foot`() = runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(1080f, 2400f), density = Density(2.625f)) {
        val film = dev.jellystructure.shared.tv.MovieDetail(
            card = MediaCard(id = "m1", kind = MediaKind.MOVIE, title = "Invented Film", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null),
            synopsis = "An invented synopsis.", runtime = 100, cast = emptyList(), related = emptyList(),
            genres = listOf("Drama", "Comedy"), audioLanguages = listOf("en", "da"), subtitleLanguages = listOf("en", "da"),
        )
        setContent {
            CompositionLocalProvider(LocalCompact provides true, dev.jellystructure.ravilo.ui.theme.LocalHandset provides true) {
                WithLocale("en") {
                    Box(Modifier.size(411.dp, 914.dp)) {
                        MovieDetailLoaded(
                            detail = film, overlay = mapOf("m1" to dev.jellystructure.shared.tv.CardPlayState(inContinue = true)), onBack = {}, onPlay = {},
                            onMarkPlayed = {}, onMarkFavorite = {}, onRelatedSelect = {}, onCastSelect = null, onGenreSelect = null,
                            displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                        )
                    }
                }
            }
        }
        waitForIdle()
        val play = onNodeWithTag("movie-play").fetchSemanticsNode().boundsInRoot
        val h = with(density) { 914.dp.toPx() }
        assertTrue(kotlin.math.abs(play.bottom - (h - with(density) { 44.dp.toPx() })) <= 1.5f, "Play bottom ${play.bottom} of $h")
    }
}
