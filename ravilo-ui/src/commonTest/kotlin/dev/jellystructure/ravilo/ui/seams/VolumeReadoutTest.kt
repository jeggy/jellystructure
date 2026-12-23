package dev.jellystructure.ravilo.ui.seams

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10281 (FR-8) — the in-app readout of the speaker's level under the remote's volume keys (frame `shared-07`). */
class VolumeReadoutTest {
    @AfterTest fun reset() { TvSpeakerSound.setPlace(null); TvSpeakerSound.setVolumeShown(null); TvSpeakerSound.hideReadout() }

    @Test fun `the percent is the speaker's level, or Muted when the speaker's own flag is on`() {
        assertEquals("35 %", volumeReadoutPercent(SoundVolume(35, false), "Muted"))
        assertEquals("Muted", volumeReadoutPercent(SoundVolume(35, true), "Muted"))
    }

    @Test fun `a key on This TV draws nothing`() {
        TvSpeakerSound.setVolumeShown(SoundVolume(50, false))
        TvSpeakerSound.noteVolumeKey()
        assertNull(TvSpeakerSound.readout.value)
    }

    @Test fun `a key on a speaker draws that speaker's level, and each key is a new readout even when the level did not move`() {
        TvSpeakerSound.setPlace(SoundPlace("dev-1", "Stue"))
        TvSpeakerSound.setVolumeShown(SoundVolume(100, false))
        TvSpeakerSound.noteVolumeKey()
        val first = TvSpeakerSound.readout.value!!
        assertEquals("Stue", first.speaker)
        assertEquals(SoundVolume(100, false), first.volume)
        TvSpeakerSound.noteVolumeKey()
        assertTrue(TvSpeakerSound.readout.value!!.revision > first.revision)
        TvSpeakerSound.hideReadout()
        assertNull(TvSpeakerSound.readout.value)
    }
}
