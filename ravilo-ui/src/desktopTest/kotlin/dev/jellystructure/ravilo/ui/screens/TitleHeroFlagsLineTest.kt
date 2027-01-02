package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-10870 (DEB-10830 FR-22; acceptance 23) — the flags line in the hero of the wide page: a film with audio and subtitle languages has it under its
 * meta line, read as one sentence; a film with no language at all has none. The counting (at most 5 a group, the honest +N) is R239's, held in
 * `AudioFlagStripTest`; here is what the page draws and says.
 */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class TitleHeroFlagsLineTest {
    private fun film(audio: List<String>, subtitles: List<String>) = MovieDetail(
        card = MediaCard(id = "m1", kind = MediaKind.MOVIE, title = "Invented", year = 2020, genre = null, rating = null, posterUrl = null, backdropUrl = null),
        synopsis = "An invented synopsis.", runtime = 100, cast = emptyList(), related = emptyList(),
        genres = listOf("Drama"), audioLanguages = audio, subtitleLanguages = subtitles,
    )

    private fun SkikoComposeUiTest.show(d: MovieDetail, lang: String = "en") = setContent {
        CompositionLocalProvider(LocalCompact provides false, LocalHandset provides false) {
            WithLocale(lang) {
                Box(Modifier.size(1920.dp, 1080.dp)) {
                    MovieDetailLoaded(
                        detail = d, overlay = emptyMap(), onBack = {}, onPlay = {}, onMarkPlayed = {}, onMarkFavorite = {}, onRelatedSelect = {},
                        onCastSelect = null, onGenreSelect = null, displayName = "Olivar", onNavSelect = {}, onProfile = null, onSearch = null, onAnother = null,
                    )
                }
            }
        }
    }

    private fun SkikoComposeUiTest.flags() = onAllNodes(hasTestTag(TitleTabsTags.FLAGS), useUnmergedTree = true).fetchSemanticsNodes()

    private fun sentence(d: MovieDetail, lang: String = "en"): String? {
        var out: String? = null
        runSkikoComposeUiTest(size = Size(1920f, 1080f), density = Density(1f)) {
            show(d, lang)
            waitForIdle()
            out = flags().singleOrNull()?.config?.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
        }
        return out
    }

    @Test fun `two audio and three subtitle languages are one sentence`() {
        assertEquals("Audio: English, Danish. Subtitles: English, Danish, Swedish.", sentence(film(listOf("en", "da"), listOf("en", "da", "sv"))))
    }

    @Test fun `fourteen subtitle languages draw five and say the rest as and 9 more`() {
        val subs = listOf("en", "da", "no", "sv", "fi", "de", "fr", "es", "it", "nl", "pl", "pt", "ru", "ja")
        val said = sentence(film(listOf("en", "da", "de"), subs))
        assertTrue(said != null && said.startsWith("Audio: English, Danish, German. Subtitles: English, Danish, Norwegian, Swedish, Finnish and 9 more."), said)
    }

    @Test fun `one audio track and no subtitles is one group and a title with no language has no line`() {
        assertEquals("Audio: English.", sentence(film(listOf("en"), emptyList())))
        assertEquals(null, sentence(film(emptyList(), emptyList())))
    }

    @Test fun `the rest is spoken in the viewer's language`() {
        val said = sentence(film(listOf("en"), listOf("en", "da", "no", "sv", "fi", "de", "fr")), lang = "da")
        assertTrue(said != null && said.endsWith("og 2 mere."), said)
    }

    @Test fun `the names are spoken in the viewer's language, the words Details reads (DEB-12127, FR-22)`() {
        val d = film(listOf("en"), listOf("en", "da", "cs"))
        assertEquals("Lyd: Engelsk. Undertekster: Engelsk, Dansk, Tjekkisk.", sentence(d, lang = "da"))
        assertEquals("Ljóð: Enskt. Undirtekstir: Enskt, Danskt, Kekkiskt.", sentence(d, lang = "fo"))
        assertEquals("Audio: English. Subtitles: English, Danish, Czech.", sentence(d, lang = "en"))
    }
}
