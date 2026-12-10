package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.shared.tv.MusicArtistRef
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.Test
import kotlin.test.assertEquals

class SongCreditLineTest {
    private fun song(vararg ids: String) = MusicTrackItem("s", "Song", artists = ids.map { MusicArtistRef(it, it.uppercase()) })
    private fun line(t: MusicTrackItem, album: Set<String>, compilation: Boolean = false) =
        songCreditLine(t, album, compilation) { "feat. $it" }

    @Test fun compilationListsEveryArtist() = assertEquals("A, B", line(song("a", "b"), emptySet(), compilation = true))
    @Test fun albumArtistAloneIsBlank() = assertEquals("", line(song("a"), setOf("a")))
    @Test fun guestReadsFeat() = assertEquals("feat. B", line(song("a", "b"), setOf("a")))
    @Test fun albumWithNoArtistNeverReadsFeat() = assertEquals("A", line(song("a"), emptySet()))
    @Test fun someoneElsesSongIsListedPlainly() = assertEquals("C", line(song("c"), setOf("a")))
    @Test fun firstArtistNotTheAlbumsIsListedPlainly() = assertEquals("C, A", line(song("c", "a"), setOf("a")))
}
