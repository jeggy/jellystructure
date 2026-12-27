package dev.jellystructure.ravilo.ui.music

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-2236 (FR-R337-6) — what the desktop bar's title and artist open. */
class DesktopBarTextTargetTest {
    @Test fun a_song_with_an_album_opens_that_album() = assertEquals("alb1", barTextAlbumId("alb1", isBook = false))
    @Test fun a_song_with_no_album_id_falls_back_to_playing() {
        assertNull(barTextAlbumId(null, isBook = false))
        assertNull(barTextAlbumId("", isBook = false))
    }
    @Test fun a_book_keeps_today_s_tap() = assertNull(barTextAlbumId("alb1", isBook = true))
    @Test fun a_track_with_its_album_id_never_asks_the_server() = runTest {
        assertEquals("alb1", barTextAlbumTarget("alb1", "t1", false) { error("no call") })
    }
    @Test fun a_track_that_lost_its_album_id_gets_it_from_the_server() = runTest {
        assertEquals("alb9", barTextAlbumTarget(null, "t1", false) { if (it == "t1") "alb9" else null })
    }
    @Test fun an_old_server_or_a_failed_lookup_falls_back_to_playing() = runTest {
        assertNull(barTextAlbumTarget(null, "t1", false) { null })
        assertNull(barTextAlbumTarget(null, "t1", false) { error("boom") })
    }
    @Test fun a_book_never_looks_up() = runTest {
        assertNull(barTextAlbumTarget("alb1", "t1", true) { error("no call") })
    }
}
