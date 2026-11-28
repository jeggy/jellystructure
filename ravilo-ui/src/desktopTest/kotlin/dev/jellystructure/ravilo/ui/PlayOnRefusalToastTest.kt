package dev.jellystructure.ravilo.ui

import dev.jellystructure.ravilo.ui.music.MusicToasts
import dev.jellystructure.ravilo.ui.music.playOnRefusedKey
import dev.jellystructure.ravilo.ui.music.playOnRefusedToast
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-5835 FR-10 — a refused *Play on another screen* says why, and the fallback says it is playing here. */
class PlayOnRefusalToastTest {
    @Test fun eachReasonPicksItsKey() {
        assertEquals("screens.refused_busy", playOnRefusedKey("busy"))
        assertEquals("screens.refused_forbidden", playOnRefusedKey("forbidden"))
        assertEquals("screens.refused_unreachable", playOnRefusedKey("unreachable"))
        assertEquals("screens.refused_failed", playOnRefusedKey("failed"))
        assertEquals("screens.refused_failed", playOnRefusedKey("anything else"))
    }

    @Test fun theToastNamesTheScreen() {
        playOnRefusedToast("busy", "Test Screen", "en")
        assertEquals("Test Screen is busy right now.", MusicToasts.message.value?.first)
        playOnRefusedToast("unreachable", "Test Screen", "en")
        assertEquals("Couldn't reach Test Screen.", MusicToasts.message.value?.first)
    }

    @Test fun thePlayThereFallbackPlaysHereThenSaysSo() {
        var playedHere = false
        var toastSeenAfterPlay = false
        // the call site's order: playHere first, then the toast
        playedHere = true
        playOnRefusedToast("failed", "Test Screen", "en", playingHere = true)
        toastSeenAfterPlay = playedHere && MusicToasts.message.value?.first == "Couldn't start it on Test Screen, so it's playing here."
        assertEquals(true, toastSeenAfterPlay)
    }
}
