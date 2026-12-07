package dev.jellystructure.ravilo.ui.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTextExactly
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import dev.jellystructure.shared.tv.MusicAlbumCard
import dev.jellystructure.shared.tv.MusicAlbumDetail
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test

/** DEB-7950 (FR-1, FR-3) — a two-disc album shows Disc 1 and Disc 2 with numbering restarting; a one-disc album shows none. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AlbumDiscHeadersTest {
    private fun tr(id: String, disc: Int, pos: Int) = MusicTrackItem(id, "Song $id", disc = disc, position = pos, durationMs = 200_000L)
    private val two = listOf(tr("a", 1, 1), tr("b", 1, 2), tr("c", 2, 1), tr("d", 2, 2))
    private val one = two.mapIndexed { i, t -> t.copy(disc = 1, position = i + 1) }

    private fun detail(ts: List<MusicTrackItem>, matched: Boolean) = MusicAlbumDetail(
        album = MusicAlbumCard("x", "Two Discs"), tracks = ts, officialIds = if (matched) ts.map { it.id } else null)

    private fun check(d: MusicAlbumDetail, headers: Int) = runComposeUiTest {
        val loader = MusicLoader<MusicAlbumDetail>(seed = d) { d }
        // The page's hero is tall; a tall window keeps every row composed.
        setContent { Box(Modifier.requiredSize(1024.dp, 6000.dp)) { MusicAlbumScreen(loader, onBack = {}, onOpenArtist = {}, onOpenAlbum = {}, onTrackMore = {}) } }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Song a").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithText("Disc 1").assertCountEquals(headers)
        onAllNodesWithText("Disc 2").assertCountEquals(headers)
        onAllNodes(hasTextExactly("1"), useUnmergedTree = true).assertCountEquals(if (headers > 0) 2 else 1)
    }

    @Test fun unmatched_two_disc_album_shows_both_headers() = check(detail(two, matched = false), 1)
    @Test fun matched_two_disc_album_shows_both_headers() = check(detail(two, matched = true), 1)
    @Test fun one_disc_album_shows_no_disc_text() = check(detail(one, matched = false), 0)
}
