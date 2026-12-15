package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.seams.SoundPlace
import dev.jellystructure.ravilo.ui.seams.SoundSpeaker
import dev.jellystructure.ravilo.ui.seams.SoundVolume
import dev.jellystructure.ravilo.ui.seams.TvVolumeKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-8494 (FR-1, FR-2, FR-9, layout B) — where a film's sound plays: the picker's row and level, the Speakers button and its panel, and the sitting. */
class TvSoundChoiceTest {
    private val stue = SoundSpeaker("c-stue", "Stue")
    private val guest = SoundSpeaker("c-guest", "Gæsteværelse")
    private val bedroom = SoundSpeaker("c-bed", "Soveværelse", busyApp = "Spotify")
    private val onStue = SoundPlace("c-stue", "Stue")

    // ── FR-1: the row ──

    @Test fun `the Sound plays on row shows with a usable speaker and the capability, and not otherwise`() {
        assertTrue(soundRowShown(capable = true, speakers = listOf(stue)))
        assertFalse(soundRowShown(capable = false, speakers = listOf(stue)), "no speaker_sound, no speaker rows")
        assertFalse(soundRowShown(capable = true, speakers = emptyList()), "still looking: no row yet")
    }

    @Test fun `the Speakers button shows only while the sound is on a speaker and names the place`() {
        assertFalse(speakersButtonShown(null))
        assertTrue(speakersButtonShown(onStue))
        assertEquals("Speakers · Stue", speakersButtonLabel("Speakers", onStue))
    }

    // ── FR-1: the level and the busy rule ──

    @Test fun `the level lists This TV first, then the speakers, and marks the place in use`() {
        val onTv = soundChoiceRows(listOf(stue, guest), null, "This TV")
        assertEquals(listOf(null, "c-stue", "c-guest"), onTv.map { it.castDeviceId })
        assertEquals(listOf(true, false, false), onTv.map { it.selected })
        val onS = soundChoiceRows(listOf(stue, guest), onStue, "This TV")
        assertEquals(listOf(false, true, false), onS.map { it.selected })
    }

    @Test fun `a busy speaker is listed but cannot be chosen, with its app as the reason`() {
        val rows = soundChoiceRows(listOf(stue, bedroom), null, "This TV")
        val busy = rows.last()
        assertEquals("Soveværelse", busy.name)
        assertFalse(busy.enabled)
        assertEquals("Spotify", busy.busyApp)
        assertEquals(SoundChoiceAction.Nothing, soundChoiceKey(rows, 2, TvKey.OK), "OK on a busy row does nothing")
        assertEquals(SoundChoiceAction.Choose("c-stue"), soundChoiceKey(rows, 1, TvKey.OK))
        assertEquals(SoundChoiceAction.Choose(null), soundChoiceKey(rows, 0, TvKey.OK), "This TV is id null")
    }

    @Test fun `the speaker the sound is on is not shown as busy even when its record reads busy`() {
        val ours = SoundSpeaker("c-stue", "Stue", busyApp = "Ravilo")
        val row = soundChoiceRows(listOf(ours), onStue, "This TV")[1]
        assertTrue(row.enabled)
        assertNull(row.busyApp)
    }

    @Test fun `the keys of the level`() {
        val rows = soundChoiceRows(listOf(stue, guest), null, "This TV")
        assertEquals(SoundChoiceAction.Focus(1), soundChoiceKey(rows, 0, TvKey.DOWN))
        assertEquals(SoundChoiceAction.Nothing, soundChoiceKey(rows, 0, TvKey.UP), "the top edge")
        assertEquals(SoundChoiceAction.Nothing, soundChoiceKey(rows, 2, TvKey.DOWN), "the bottom edge")
        assertEquals(SoundChoiceAction.Back, soundChoiceKey(rows, 1, TvKey.BACK))
        assertEquals(SoundChoiceAction.Nothing, soundChoiceKey(rows, 1, TvKey.LEFT))
    }

    @Test fun `a speaker found while the level is open is added at the end and focus stays on its row`() {
        val before = soundChoiceRows(listOf(stue), null, "This TV")
        val after = soundChoiceRows(listOf(stue, guest), null, "This TV")
        assertEquals(1, soundChoiceFocusAfter(before, 1, after), "focus is on Stue still")
        assertEquals(listOf(null, "c-stue", "c-guest"), after.map { it.castDeviceId })
        // The row focus was on goes away: the index stays inside the list.
        assertEquals(1, soundChoiceFocusAfter(after, 2, soundChoiceRows(listOf(stue), null, "This TV")))
    }

    // ── FR-9: the delay row ──

    @Test fun `the delay moves 10 ms a step and stops at plus and minus 300`() {
        assertEquals(10, soundDelayStep(0, TvKey.RIGHT))
        assertEquals(-10, soundDelayStep(0, TvKey.LEFT))
        assertEquals(300, soundDelayStep(290, TvKey.RIGHT))
        assertNull(soundDelayStep(300, TvKey.RIGHT), "the upper limit")
        assertEquals(-300, soundDelayStep(-290, TvKey.LEFT))
        assertNull(soundDelayStep(-300, TvKey.LEFT), "the lower limit")
        assertNull(soundDelayStep(0, TvKey.OK))
    }

    @Test fun `the delay reads plus zero when untouched`() {
        assertEquals("+0 ms", soundDelayLabel(0))
        assertEquals("+40 ms", soundDelayLabel(40))
        assertEquals("−20 ms", soundDelayLabel(-20))
    }

    @Test fun `the panel is Volume, Audio delay and Add a speaker with no This TV row`() {
        val rows = filmSoundRows(SoundVolume(35, false), 40)
        assertEquals(3, rows.size)
        assertEquals(FilmSoundRow.Volume(35, false), rows[0])
        assertEquals(FilmSoundRow.Delay(40), rows[1])
        assertTrue(rows[2] is FilmSoundRow.AddSpeaker)
    }

    @Test fun `Add a speaker is disabled with its reason until a phone is the gateway`() {
        val add = filmSoundRows(null, 0).last() as FilmSoundRow.AddSpeaker
        assertFalse(add.enabled)
        assertEquals("group.needs_phone", add.reason)
        val on = filmSoundRows(null, 0, gatewayOnline = true).last() as FilmSoundRow.AddSpeaker
        assertTrue(on.enabled)
        assertNull(on.reason)
        // OK on a disabled row does nothing.
        assertEquals(FilmSoundAction.Nothing, filmSoundKey(filmSoundRows(null, 0), 2, TvKey.OK, 0))
    }

    @Test fun `OK on the delay row does nothing and the hint follows the focused row`() {
        val rows = filmSoundRows(SoundVolume(35, false), 40)
        assertEquals(FilmSoundAction.Nothing, filmSoundKey(rows, 1, TvKey.OK, 40), "OK is mute on Volume and nothing on the delay")
        assertEquals(FilmSoundAction.Volume(TvVolumeKey.MUTE), filmSoundKey(rows, 0, TvKey.OK, 40))
        assertEquals("sound.keys_delay", filmSoundHintKey(rows[1]))
        assertEquals("tv.speakers_keys", filmSoundHintKey(rows[0]))
        assertEquals("tv.speakers_keys", filmSoundHintKey(rows[2]))
    }

    @Test fun `the arrows move the focused level by 5 or the delay by 10 and the volume keys stay the engine's`() {
        val rows = filmSoundRows(SoundVolume(35, false), 40)
        assertEquals(FilmSoundAction.Volume(TvVolumeKey.UP), filmSoundKey(rows, 0, TvKey.RIGHT, 40))
        assertEquals(FilmSoundAction.Volume(TvVolumeKey.DOWN), filmSoundKey(rows, 0, TvKey.LEFT, 40))
        assertEquals(FilmSoundAction.SetDelay(50), filmSoundKey(rows, 1, TvKey.RIGHT, 40))
        assertEquals(FilmSoundAction.SetDelay(30), filmSoundKey(rows, 1, TvKey.LEFT, 40))
        assertEquals(FilmSoundAction.Nothing, filmSoundKey(filmSoundRows(null, 300), 1, TvKey.RIGHT, 300), "no step past the limit")
        assertEquals(FilmSoundAction.Nothing, filmSoundKey(filmSoundRows(null, 0), 0, TvKey.RIGHT, 0), "a speaker that has not reported its level")
        assertEquals(FilmSoundAction.NotConsumed, filmSoundKey(rows, 0, TvKey.OTHER, 40), "the TV's own keys pass on")
        assertEquals(FilmSoundAction.Close, filmSoundKey(rows, 0, TvKey.BACK, 40))
    }

    // ── FR-2: chosen for each film ──

    @Test fun `a new title starts on This TV whatever the last one used`() {
        assertNull(soundForOpening(onStue, FilmOpening.NEW_TITLE))
        assertNull(soundForOpening(null, FilmOpening.NEW_TITLE))
    }

    @Test fun `the next episode in a sitting keeps the speaker`() {
        assertEquals(onStue, soundForOpening(onStue, FilmOpening.NEXT_IN_SITTING))
        assertNull(soundForOpening(null, FilmOpening.NEXT_IN_SITTING), "a sitting on the TV stays on the TV")
    }

    @Test fun `a speaker not PLAYING within 8 s falls back and the line shows 5 s`() {
        assertFalse(soundStartFellBack(7_999, playing = false))
        assertTrue(soundStartFellBack(8_000, playing = false))
        assertFalse(soundStartFellBack(30_000, playing = true), "a speaker that is playing never falls back")
        assertEquals(5_000L, SOUND_NOTICE_MS)
    }
}
