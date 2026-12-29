package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.SeriesDetail
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-6729 (DEB-5835 FR-9), DEB-11497 (FR-30) — a series with no episode draws no Play, says so, and focus lands on More, whose first row is My List. */
@OptIn(ExperimentalTestApi::class)
class SeriesNoEpisodesTest {
    private val detail = SeriesDetail(
        card = MediaCard(id = "s1", kind = MediaKind.SERIES, title = "Invented Series", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null),
        synopsis = "An invented synopsis.",
        seasons = emptyList(),
        genres = emptyList(), audioLanguages = emptyList(), subtitleLanguages = emptyList(),
        cast = emptyList(), related = emptyList(), startOver = false, shuffle = false,
    )

    @Test fun `a series with no episodes draws the line, no Play, and focuses More, which holds My List`() = runSkikoComposeUiTest {
        val favorites = mutableListOf<Boolean>()
        setContent {
            WithLocale("en") {
                Box(Modifier.size(1280.dp, 720.dp)) {
                    SeriesDetailLoaded(
                        wireDetail = detail, overlay = emptyMap(), onBack = {}, onPlay = {},
                        onMarkEpisode = { _, _ -> }, onMarkFavorite = { favorites += it }, onRelatedSelect = {},
                        onCastSelect = null, onGenreSelect = null,
                        displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null,
                    )
                }
            }
        }
        waitForIdle()
        onNodeWithTag(SeriesDetailTags.NO_EPISODES).assertExists()
        onNodeWithTag(SeriesDetailTags.PLAY).assertDoesNotExist()
        onNodeWithText("+ My List").assertDoesNotExist()   // FR-30: not a button
        onNodeWithTag(TitleTabsTags.MORE).assertIsFocused()
        onNodeWithTag(TitleTabsTags.MORE).performClick()
        waitForIdle()
        onNodeWithText("+ My List").performClick()
        waitForIdle()
        assertEquals(listOf(true), favorites)
    }
}
