package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.shared.tv.MusicArtistRef
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test
import androidx.compose.ui.geometry.Rect
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-8544 (FR-4, FR-5) — the song row's count: in the phone's meta line (never cut, the title keeps its width) and in the desktop's column. */
@OptIn(ExperimentalTestApi::class)
class TrackRowPlaysTest {
    private fun song(plays: Int?, vararg artists: String) = MusicTrackItem(
        id = "t1", title = "Stand-in Song", durationMs = 200_000L, playCount = plays,
        artists = artists.mapIndexed { i, n -> MusicArtistRef("a$i", n) },
    )

    private fun androidx.compose.ui.test.ComposeUiTest.row(t: MusicTrackItem, family: LayoutFamily, wide: Int = 400, lang: String = "en", sub: String? = null) {
        setContent {
            CompositionLocalProvider(LocalLayoutFamily provides family, LocalLang provides lang) {
                Box(Modifier.width(wide.dp)) { TrackRow(t, onPlay = {}, onMore = {}, number = "", subtitle = sub) }
            }
        }
    }

    /** Renders one row in its own composition and reads where each of [texts] landed (nothing for a text that is not drawn). */
    private fun place(t: MusicTrackItem, family: LayoutFamily, wide: Int, vararg texts: String, lang: String = "en", sub: String? = null): Map<String, Rect> {
        var found = emptyMap<String, Rect>()
        runComposeUiTest {
            row(t, family, wide, lang, sub)
            // The row is one clickable, so its merged node carries every text: read the Text leaves, and take the narrowest match.
            found = texts.mapNotNull { x -> onAllNodes(hasText(x), useUnmergedTree = true).fetchSemanticsNodes().minByOrNull { it.boundsInRoot.width }?.let { x to it.boundsInRoot } }.toMap()
        }
        return found
    }

    @Test fun `a phone row with a credit shows the count after it`() = runComposeUiTest {
        row(song(214, "Lena Vík"), LayoutFamily.PHONE)
        onNode(hasText("Lena Vík")).assertExists()
        onNode(hasText(" · 214 plays")).assertExists()
    }

    @Test fun `a phone row with no credit shows the count alone as its line`() = runComposeUiTest {
        row(song(1204), LayoutFamily.PHONE, lang = "da")
        onNode(hasText("1.204 afspilninger")).assertExists()
        assertTrue(onAllNodes(hasText("·", substring = true)).fetchSemanticsNodes().isEmpty(), "no separator without a text")
    }

    @Test fun `a phone row with 0 or null plays has no count`() = runComposeUiTest {
        row(song(0, "Lena Vík"), LayoutFamily.PHONE)
        assertTrue(onAllNodes(hasText("plays", substring = true)).fetchSemanticsNodes().isEmpty())
        onNode(hasText("Lena Vík")).assertExists()
    }

    @Test fun `a long credit ellipsizes and the count and the title keep their whole width`() {
        val long = "A very long credited name that cannot possibly fit the meta line of a narrow phone row"
        val count = " · 214 plays"
        val narrow = place(song(214, long), LayoutFamily.PHONE, 300, count, "Stand-in Song", long)
        val roomy = place(song(214, long), LayoutFamily.PHONE, 1200, count, "Stand-in Song", long)
        assertEquals(roomy.getValue(count).width, narrow.getValue(count).width, 0.5f, "the count is never cut")
        assertEquals(roomy.getValue("Stand-in Song").width, narrow.getValue("Stand-in Song").width, 0.5f, "the title keeps its width")
        assertTrue(roomy.getValue(long).width > narrow.getValue(long).width, "today's text is what gives way")
    }

    @Test fun `a desktop row carries the word in its own column before the length`() {
        val at = place(song(214, "Lena Vík"), LayoutFamily.DESKTOP, 900, "214 plays", "3:20")
        assertTrue(at.getValue("214 plays").right <= at.getValue("3:20").left, "the count sits before the length")
    }

    @Test fun `a desktop column has one width, so every cell right-aligns and an empty one keeps it`() {
        val five = place(song(5, "A"), LayoutFamily.DESKTOP, 900, "5 plays", "3:20")
        val big = place(song(9_999, "A"), LayoutFamily.DESKTOP, 900, "9,999 plays", "3:20")
        val none = place(song(0, "A"), LayoutFamily.DESKTOP, 900, "3:20")
        assertEquals(five.getValue("5 plays").right, big.getValue("9,999 plays").right, 0.5f, "figures line up on their right edge")
        assertEquals(five.getValue("3:20").left, big.getValue("3:20").left, 0.5f, "the length does not move with the count")
        assertEquals(five.getValue("3:20").left, none.getValue("3:20").left, 0.5f, "an empty cell keeps the column's width")
    }

    @Test fun `a desktop row with the lyrics mark and one without end their figures on the same right edge`() {
        val marked = place(song(25, "A").copy(hasLyrics = true), LayoutFamily.DESKTOP, 900, "25 plays", "3:20")
        val plain = place(song(14, "A"), LayoutFamily.DESKTOP, 900, "14 plays", "3:20")
        assertEquals(marked.getValue("25 plays").right, plain.getValue("14 plays").right, 0.5f, "DEB-9166: the mark's slot is kept, the column does not move")
        assertEquals(marked.getValue("3:20").left, plain.getValue("3:20").left, 0.5f, "the length does not move either")
    }
}
