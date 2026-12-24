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

    // ── DEB-10445 (FR-8, am. 2026-12-24) ──
    private fun key(): VolumeReadout { TvSpeakerSound.noteVolumeKey(); return TvSpeakerSound.readout.value!! }

    @Test fun `a key's timer hides its own readout and never a later key's`() {
        TvSpeakerSound.setPlace(SoundPlace("dev-1", "Stue"))
        TvSpeakerSound.setVolumeShown(SoundVolume(35, false))
        val first = key()
        val second = key()
        TvSpeakerSound.readoutTimedOut(first.revision)   // the first key's 2.5 s run out just after the second key landed
        assertEquals(second, TvSpeakerSound.readout.value)
        TvSpeakerSound.readoutTimedOut(second.revision)
        assertNull(TvSpeakerSound.readout.value)
    }

    @Test fun `a key after the readout went is a readout no earlier timer can hide`() {
        TvSpeakerSound.setPlace(SoundPlace("dev-1", "Stue"))
        TvSpeakerSound.setVolumeShown(SoundVolume(35, false))
        val first = key()
        TvSpeakerSound.readoutTimedOut(first.revision)
        val next = key()
        assertTrue(next.revision > first.revision, "a revision is never used twice: ${first.revision} then ${next.revision}")
        TvSpeakerSound.readoutTimedOut(first.revision)
        assertEquals(next, TvSpeakerSound.readout.value)
    }

    @Test fun `the line of a drawn readout names the speaker and its level, or muted`() {
        assertEquals("SOUND: readout drawn for Stue: 35%", volumeReadoutLine(VolumeReadout("Stue", SoundVolume(35, false), 7)))
        assertEquals("SOUND: readout drawn for Stue: muted", volumeReadoutLine(VolumeReadout("Stue", SoundVolume(35, true), 8)))
    }
}
