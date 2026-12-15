package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.seams.SoundPlace
import dev.jellystructure.ravilo.ui.seams.SoundSpeaker
import dev.jellystructure.ravilo.ui.seams.SoundVolume
import dev.jellystructure.ravilo.ui.seams.RoomRemoval
import dev.jellystructure.ravilo.ui.seams.TvVolumeKey
import dev.jellystructure.ravilo.ui.seams.removeRoomPlan
import dev.jellystructure.shared.tv.SessionCommandRequest
import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionRoom
import dev.jellystructure.shared.tv.SessionSound
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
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

    // ── FR-10: a second speaker through a phone gateway ──

    private val stueRoom = SessionRoom("c-stue", "Stue", 40)
    private val guestRoom = SessionRoom("c-guest", "Gæsteværelse", 55)

    @Test fun `Add a speaker is enabled only with a gateway and the list shows only while it is open`() {
        fun add(gateway: Boolean) = filmSoundRows(null, 0, gateway, addOpen = true, candidates = listOf(guest)).filterIsInstance<FilmSoundRow.AddSpeaker>().single()
        assertFalse(add(false).enabled)
        assertEquals("group.needs_phone", add(false).reason)
        assertTrue(add(true).enabled)
        assertEquals(0, filmSoundRows(null, 0, gatewayOnline = false, addOpen = true, candidates = listOf(guest)).count { it is FilmSoundRow.Candidate }, "no gateway, no list")
        assertEquals(0, filmSoundRows(null, 0, gatewayOnline = true, addOpen = false, candidates = listOf(guest)).count { it is FilmSoundRow.Candidate })
        assertEquals(listOf("c-guest"), filmSoundRows(null, 0, gatewayOnline = true, addOpen = true, candidates = listOf(guest)).filterIsInstance<FilmSoundRow.Candidate>().map { it.castDeviceId })
    }

    @Test fun `room rows come from the gateway's members - one speaker has none, a group has one each between Volume and the delay`() {
        assertEquals(0, filmSoundRows(null, 0, true, rooms = listOf(stueRoom)).count { it is FilmSoundRow.Room }, "a group of one is one speaker")
        val rows = filmSoundRows(SoundVolume(35, false), 40, true, rooms = listOf(stueRoom, guestRoom))
        assertEquals(listOf("Volume", "Room:c-stue", "Room:c-guest", "Delay", "Add"), rows.map {
            when (it) { is FilmSoundRow.Volume -> "Volume"; is FilmSoundRow.Room -> "Room:${it.castDeviceId}"; is FilmSoundRow.Delay -> "Delay"; is FilmSoundRow.AddSpeaker -> "Add"; is FilmSoundRow.Candidate -> "C" }
        })
        assertEquals(FilmSoundRow.Room("c-guest", "Gæsteværelse", 55, false), rows[2])
        assertEquals(FilmSoundRow.Room("c-x", "X", 0, true), filmSoundRows(null, 0, true, rooms = listOf(stueRoom, SessionRoom("c-x", "X", 0))).filterIsInstance<FilmSoundRow.Room>().last(), "a level of 0 reads as muted")
    }

    @Test fun `a room's level and mute go through the server and the master's through the engine`() {
        val rows = filmSoundRows(SoundVolume(35, false), 40, true, rooms = listOf(stueRoom, guestRoom))
        assertEquals(FilmSoundAction.Send(SessionCommandRequest(op = "set_volume", level = 60, castDeviceId = "c-guest")), filmSoundKey(rows, 2, TvKey.RIGHT, 40))
        assertEquals(FilmSoundAction.Send(SessionCommandRequest(op = "set_volume", level = 35, castDeviceId = "c-stue")), filmSoundKey(rows, 1, TvKey.LEFT, 40))
        assertEquals(FilmSoundAction.Send(SessionCommandRequest(op = "set_mute", muted = true, castDeviceId = "c-guest")), filmSoundKey(rows, 2, TvKey.OK, 40))
        assertEquals(FilmSoundAction.Volume(TvVolumeKey.UP), filmSoundKey(rows, 0, TvKey.RIGHT, 40))
    }

    @Test fun `OK on Add a speaker opens the list and OK on a speaker in it adds that one room and nothing else`() {
        val rows = filmSoundRows(null, 0, true, addOpen = true, candidates = listOf(guest, bedroom))
        val add = rows.indexOfFirst { it is FilmSoundRow.AddSpeaker }
        assertEquals(FilmSoundAction.ToggleAdd, filmSoundKey(rows, add, TvKey.OK, 0))
        assertEquals(FilmSoundAction.Send(SessionCommandRequest(op = "add_room", castDeviceId = "c-guest")), filmSoundKey(rows, add + 1, TvKey.OK, 0), "one press, one room, no confirm")
        assertEquals(FilmSoundAction.Nothing, filmSoundKey(rows, add + 2, TvKey.OK, 0), "a busy speaker is listed and cannot be chosen")
        assertEquals(FilmSoundAction.Nothing, filmSoundKey(filmSoundRows(null, 0, false), 2, TvKey.OK, 0), "disabled without a gateway")
    }

    @Test fun `the speakers offered are those the TV found that are not in the group, and only the ones the gateway can group`() {
        assertEquals(listOf(guest, bedroom), filmAddCandidates(listOf(stue, guest, bedroom), onStue, emptyList(), null))
        assertEquals(listOf(bedroom), filmAddCandidates(listOf(stue, guest, bedroom), onStue, listOf(stueRoom, guestRoom), null), "a room already in is not offered")
        assertEquals(listOf(guest), filmAddCandidates(listOf(stue, guest, bedroom), onStue, emptyList(), listOf(SessionRoom("c-guest", "Gæsteværelse"))), "the gateway's own list narrows it")
    }

    @Test fun `the place line is R371's and the TV's own film is the session the rooms belong to`() {
        assertEquals("Stue", filmSoundPlaceLine(onStue, emptyList()))
        assertEquals("Stue + Gæsteværelse", filmSoundPlaceLine(onStue, listOf(stueRoom, guestRoom)))
        assertEquals("Stue + 2", filmSoundPlaceLine(onStue, listOf(stueRoom, guestRoom, SessionRoom("c-bed", "Soveværelse"))))
        fun view(id: String, kind: String, here: Boolean, sound: SessionSound?, state: String = "playing") = SessionView(
            id = id, revision = 1, owner = SessionOwner("u", "Anna"), kind = kind, target = SessionTarget("app", "tv", "Stue TV", "tv"), state = state, here = here, sound = sound)
        val sound = SessionSound("c-stue", "Stue")
        assertEquals("a", filmSoundSession(listOf(view("m", "music", true, null), view("x", "film", false, sound), view("a", "episode", true, sound)))?.id)
        assertNull(filmSoundSession(listOf(view("b", "film", true, null))), "on This TV there is no sound session")
        assertNull(filmSoundSession(listOf(view("c", "film", true, sound, state = "ended"))))
    }

    @Test fun `removing a film's first room is a deselect like any other, never a move or a stop of the film`() {
        val rooms = listOf(stueRoom, guestRoom)
        assertEquals(RoomRemoval.Deselect("c-stue"), removeRoomPlan(rooms, "c-stue", filmSound = true))
        assertEquals(RoomRemoval.MoveTo("c-guest"), removeRoomPlan(rooms, "c-stue"), "music's own rule is unchanged")
    }
}
