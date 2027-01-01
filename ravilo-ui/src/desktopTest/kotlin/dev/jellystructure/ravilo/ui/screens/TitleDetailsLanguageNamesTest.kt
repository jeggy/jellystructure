package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import dev.jellystructure.ravilo.i18n.t
import dev.jellystructure.shared.tv.LANGUAGE_TABLE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * DEB-11437 (FR-9) — *Details* → *Audio* and *Subtitles* name each language in the viewer's language (`langname.<code>`), the English
 * table when that language has no key, and the upper-case code when no table knows it.
 */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class TitleDetailsLanguageNamesTest {
    private fun card() = MediaCard(id = "m1", kind = MediaKind.MOVIE, title = "Invented", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null)

    private fun film(audio: List<String>, subs: List<String>) = MovieDetail(
        card = card(), synopsis = "An invented synopsis.", runtime = 100, cast = emptyList(), related = emptyList(),
        genres = listOf("Drama"), audioLanguages = audio, subtitleLanguages = subs,
    )

    private fun names(locale: String, d: MovieDetail, probe: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(size = Size(412 * 2.625f, 900 * 2.625f), density = Density(2.625f)) {
        setContent {
            CompositionLocalProvider(LocalCompact provides true, LocalHandset provides true) {
                WithLocale(locale) {
                    Box(Modifier.size(412.dp, 900.dp)) {
                        MovieDetailLoaded(
                            detail = d, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {}, onRelatedSelect = {},
                            onCastSelect = null, onGenreSelect = null, displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                        )
                    }
                }
            }
        }
        waitForIdle()
        onNodeWithTag(TitleTabsTags.tab(TitleTab.DETAILS)).performClick()
        waitForIdle()
        probe()
    }

    private fun SkikoComposeUiTest.entries(text: String) =
        onAllNodes(hasTestTag(TitleTabsTags.LANGUAGE_ENTRY) and hasText(text)).fetchSemanticsNodes().size

    @Test fun `in Danish English audio reads Engelsk and not English`() = names("da", film(listOf("en"), listOf("da"))) {
        assertEquals(1, entries("Engelsk"))
        assertEquals(0, entries("English"))
    }

    @Test fun `in English it still reads English`() = names("en", film(listOf("en"), listOf("da"))) {
        assertEquals(1, entries("English"))
        assertEquals(0, entries("Engelsk"))
    }

    @Test fun `Afrikaans reads Afrikaans in Danish and an unknown code shows the code`() = names("da", film(listOf("af"), listOf("xx"))) {
        assertEquals(1, entries("Afrikaans"))
        assertEquals(1, entries("XX"))
    }

    @Test fun `in Danish Croatian audio reads Kroatisk and not Croatian`() = names("da", film(listOf("hr"), listOf("da"))) {
        assertEquals(1, entries("Kroatisk"))
        assertEquals(0, entries("Croatian"))
    }

    @Test fun `every language the English table knows has a name in en, da and fo`() {
        for (code in LANGUAGE_TABLE.keys) for (lang in listOf("en", "da", "fo")) {
            assertNotEquals("langname.$code", t("langname.$code", lang), "langname.$code in $lang")
        }
    }
}
