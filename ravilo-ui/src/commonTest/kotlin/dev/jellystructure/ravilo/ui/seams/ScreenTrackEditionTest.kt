package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.AudioEdition
import dev.jellystructure.shared.tv.ScreenTrack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-10765 (DEB-10754 FR-4) — a screen's audio track keeps its edition when the remote re-reads it as a cast track. */
class ScreenTrackEditionTest {
    @Test fun `a screen track's edition reaches the remote's cast track`() {
        val e = AudioEdition("new", 1998, null)
        val c = ScreenTrack(index = 1, label = "Dansk", language = "dan", edition = e).toCastTrack()
        assertEquals(e, c.edition)
        assertEquals(1L, c.trackId)
    }

    @Test fun `a screen track without one stays without`() {
        assertNull(ScreenTrack(index = 0, label = "English", language = "eng").toCastTrack().edition)
    }
}
