package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.shared.tv.MusicAlbumCard
import dev.jellystructure.shared.tv.MusicAlbumDetail
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-7950 (FR-1, FR-2, FR-5) — where a disc header goes, and that headers change nothing about what plays. Stand-ins only. */
class AlbumDiscsTest {
    private fun tr(id: String, disc: Int?) = MusicTrackItem(id, "Song $id", disc = disc)
    private fun runs(vararg discs: Int?) = discRuns(discs.mapIndexed { i, d -> tr("t$i", d) }).map { it.disc to it.tracks.size }

    @Test fun one_disc_is_one_run() = assertEquals(listOf(1 to 3), runs(1, 1, 1))
    @Test fun discs_1_1_2_2_are_two_runs() = assertEquals(listOf(1 to 2, 2 to 2), runs(1, 1, 2, 2))
    @Test fun a_track_with_no_disc_counts_as_disc_1() = assertEquals(listOf(1 to 2), runs(null, 1))
    @Test fun discs_1_2_1_are_three_runs_in_order() = assertEquals(listOf(1 to 1, 2 to 1, 1 to 1), runs(1, 2, 1))

    @Test fun play_and_tap_queue_the_same_on_a_two_disc_album() {
        val ts = listOf(tr("a", 1), tr("b", 1), tr("c", 2), tr("d", 2))
        val d = MusicAlbumDetail(album = MusicAlbumCard("x", "Two Discs"), tracks = ts)
        val ids = ts.map { it.id }
        assertEquals(ids, albumPlayFor(d, AlbumPlayRow.PLAY).first.map { it.id })
        assertEquals(ids, queueForTap(d, "c").first.map { it.id })
        assertEquals(2, queueForTap(d, "c").second)
    }
}
