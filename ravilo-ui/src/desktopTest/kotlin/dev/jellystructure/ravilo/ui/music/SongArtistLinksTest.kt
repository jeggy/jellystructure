package dev.jellystructure.ravilo.ui.music

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.semantics.SemanticsActions
import dev.jellystructure.ravilo.ui.screens.RemoteArtistLine
import dev.jellystructure.shared.tv.MusicArtistRef
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** DEB-10996 (FR-7) — every named artist opens from a song: the sheet's rows and the player's artist line. */
@OptIn(ExperimentalTestApi::class)
class SongArtistLinksTest {
    private val a = MusicArtistRef("id-a", "Artist A")
    private val b = MusicArtistRef("id-b", "Artist B")
    private fun track(vararg artists: MusicArtistRef) = MusicTrackItem(id = "t1", title = "A Song", artists = artists.toList())

    private fun androidx.compose.ui.test.ComposeUiTest.sheet(t: MusicTrackItem, opened: MutableList<String>) = setContent {
        TrackActionsSheet(TrackSheetRequest(t), onDismiss = {}, onGoAlbum = {}, onGoArtist = { opened += it }, onFavorite = { _, _ -> })
    }

    @Test fun `a song with one artist keeps Go to artist`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        sheet(track(a), opened)
        onNodeWithText("Go to artist").performClick()
        assertEquals(listOf("id-a"), opened)
    }

    @Test fun `a song with two artists has one row each and no plain Go to artist`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        sheet(track(a, b), opened)
        onAllNodesWithText("Go to artist").assertCountEquals(0)
        onNodeWithText("Go to Artist A").performClick()
        onNodeWithText("Go to Artist B").performClick()
        assertEquals(listOf("id-a", "id-b"), opened)
    }

    @Test fun `the player line with one artist opens it`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        setContent { RemoteArtistLine(listOf(a), { opened += it }) }
        onNodeWithTag("remote-artist").performClick()
        assertEquals(listOf("id-a"), opened)
    }

    @Test fun `the player line with two artists opens whichever is tapped`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        setContent { RemoteArtistLine(listOf(a, b), { opened += it }) }
        onNodeWithTag("remote-artist-1").performClick()
        onNodeWithTag("remote-artist-0").performClick()
        assertEquals(listOf("id-b", "id-a"), opened)
    }

    @Test fun `without a handler nothing is tappable`() = runComposeUiTest {
        setContent { RemoteArtistLine(listOf(a, b), null); RemoteArtistLine(listOf(a), null) }
        assertFalse(SemanticsActions.OnClick in onNodeWithTag("remote-artist-0").fetchSemanticsNode().config)
        assertFalse(SemanticsActions.OnClick in onNodeWithTag("remote-artist").fetchSemanticsNode().config)
    }
}
