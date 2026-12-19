package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.ravilo.ui.seams.CastRemoteStatus
import dev.jellystructure.shared.tv.CastTrackItem
import dev.jellystructure.shared.tv.MusicTrackItem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-9374 (DEB-2185 FR-3, the 2026-12-01 amendment) — a song moved from this phone to a speaker keeps its lyrics flag and its
 * *Playing from* context on the phone's remote, and takes them back with it on Stop. The move's LOAD carries bare cast items, and the
 * receiver echoes those, so the full items have to be remembered when the move is made.
 */
class MoveKeepsTheSongsFactsTest {
    private val held = MusicPlayerState(
        queue = listOf(
            MusicTrackItem(id = "t1", title = "Invented Song", album = "Invented Album", hasLyrics = true),
            MusicTrackItem(id = "t2", title = "Other Song", album = "Invented Album"),
        ),
        index = 0, context = MusicContext("album", "Invented Album", "al-1"),
    )
    private val echoed = CastRemoteStatus(
        music = true, queueIndex = 0, queue = listOf(CastTrackItem("t1", "Invented Song"), CastTrackItem("t2", "Other Song")),
    )

    @AfterTest fun tearDown() { MusicCast.adoptMove(own = false, held = MusicPlayerState()) }

    @Test fun `a move of this phone's own song keeps the lyrics flag, the album and the context in the cast state`() {
        MusicCast.adoptMove(own = true, held = held)
        val s = MusicCast.state(echoed)
        assertTrue(s.current!!.hasLyrics)
        assertEquals("Invented Album", s.current!!.album)
        assertEquals(MusicContext("album", "Invented Album", "al-1"), s.context)
        assertFalse(s.queue[1].hasLyrics)
    }

    @Test fun `a move of someone else's playback brings no context of ours`() {
        MusicCast.adoptMove(own = true, held = held)
        MusicCast.adoptMove(own = false, held = MusicPlayerState())
        assertNull(MusicCast.state(echoed).context)
    }
}
