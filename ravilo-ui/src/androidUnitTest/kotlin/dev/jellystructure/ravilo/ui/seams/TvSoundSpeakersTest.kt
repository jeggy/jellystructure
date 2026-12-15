package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.castv2.CastDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-8494 (FR-1) — which of the TV's discovered Cast devices a film's sound is offered: speakers only, with the app another sender left running as the busy reason. */
class TvSoundSpeakersTest {
    private fun dev(id: String, name: String, caps: Int, app: String? = null) = CastDevice(id, name, "Model", "10.0.0.2", 8009, caps, app)

    @Test fun `a display is never offered, a speaker is`() {
        val list = soundSpeakersOf(listOf(dev("a", "Stue", 4), dev("b", "Nest Hub", 5 or 1)), null)
        assertEquals(listOf("a"), list.map { it.castDeviceId })
    }

    @Test fun `a speaker running another app is busy with it, one running ours or Ravilo is not`() {
        val list = soundSpeakersOf(listOf(dev("a", "Stue", 4, "Spotify"), dev("b", "Gæsteværelse", 4, "Ravilo TV"), dev("c", "Køkken", 4, "Ravilo"), dev("d", "Kontor", 4, " ")), "Ravilo TV")
        assertEquals("Spotify", list[0].busyApp)
        assertNull(list[1].busyApp)
        assertNull(list[2].busyApp)
        assertNull(list[3].busyApp)
    }
}
