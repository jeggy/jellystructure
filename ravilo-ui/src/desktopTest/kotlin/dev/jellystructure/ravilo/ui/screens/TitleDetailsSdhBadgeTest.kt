package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.SubtitleVariant
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-9839 (DEB-10266; FR-21, acceptance 22) — *Details* → *Subtitles* draws each `subtitle_variants` entry, an SDH one with the badge
 * (`player.badge_sdh`) after its name, and from an empty field draws `subtitle_languages` with no badge. Drawn as the phone and as the
 * wide page, both of which read the same list.
 */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class TitleDetailsSdhBadgeTest {
    private fun card() = MediaCard(id = "m1", kind = MediaKind.MOVIE, title = "Invented", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private fun film(variants: List<SubtitleVariant>) = MovieDetail(
        card = card(), synopsis = "An invented synopsis.", runtime = 100, cast = emptyList(), related = emptyList(),
        genres = listOf("Drama"), audioLanguages = listOf("en"), subtitleLanguages = listOf("en", "da"), subtitleVariants = variants,
    )

    private fun SkikoComposeUiTest.show(handset: Boolean, d: MovieDetail) = setContent {
        CompositionLocalProvider(LocalCompact provides handset, LocalHandset provides handset) {
            WithLocale("en") {
                Box(Modifier.size(if (handset) 412.dp else 1920.dp, if (handset) 900.dp else 1080.dp)) {
                    MovieDetailLoaded(
                        detail = d, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {}, onRelatedSelect = {},
                        onCastSelect = null, onGenreSelect = null, displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                    )
                }
            }
        }
    }

    private fun SkikoComposeUiTest.count(tag: String) = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun check(handset: Boolean) {
        val scale = if (handset) 2.625f else 1f
        val size = if (handset) Size(412 * scale, 900 * scale) else Size(1920f, 1080f)
        // Both kinds of English, then Danish: English twice, the second with the badge, and nothing else badged.
        runSkikoComposeUiTest(size = size, density = Density(scale)) {
            show(handset, film(listOf(SubtitleVariant("en"), SubtitleVariant("en", sdh = true), SubtitleVariant("da"))))
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS)).performClick()
            waitForIdle()
            // Audio's English is one entry too, so: 1 audio + 3 subtitle entries.
            assertEquals(4, count(TitleTabsTags.LANGUAGE_ENTRY), "audio's English and the three subtitle entries")
            assertEquals(1, count(TitleTabsTags.SDH_BADGE), "only the SDH entry carries the badge")
        }
        // An older server: the field is empty, so today's list, no badge.
        runSkikoComposeUiTest(size = size, density = Density(scale)) {
            show(handset, film(emptyList()))
            waitForIdle()
            onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS)).performClick()
            waitForIdle()
            assertEquals(3, count(TitleTabsTags.LANGUAGE_ENTRY), "audio's English, then subtitles' English and Danish")
            assertEquals(0, count(TitleTabsTags.SDH_BADGE), "no badge from an empty field")
        }
    }

    @Test fun `Details on the phone draws English then English with the SDH badge and from an empty field draws the plain list`() = check(handset = true)

    @Test fun `Details on the wide page draws English then English with the SDH badge and from an empty field draws the plain list`() = check(handset = false)
}
