package dev.jellystructure.shared.tv

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R380 (FR-R380-7) — the one reading of the phone's Cast commands, for the web receiver and the Android TV app alike. */
class CastChannelTest {
    private fun t(id: String) = CastTrackItem(id = id, title = id.uppercase())
    private val queue = listOf(t("a"), t("b"), t("c"), t("d"))
    private val music = CastChannelMusic(queue, currentIndex = 1, currentItemId = "b")

    @Test fun `music next and previous`() {
        assertEquals(CastChannelStep.MusicNext, castChannelStep(CastCommand("next"), music))
        assertEquals(CastChannelStep.MusicPrevious, castChannelStep(CastCommand("prev"), music))
        assertEquals(CastChannelStep.PlayAt(3), castChannelStep(CastCommand("play_at", index = 3), music))
        assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand("play_at"), music))
    }

    @Test fun `a command that names a song no longer playing is stale`() {
        assertEquals(CastChannelStep.Stale, castChannelStep(CastCommand("next", expectItem = "a"), music))
        assertEquals(CastChannelStep.Stale, castChannelStep(CastCommand("next", expectIndex = 0), music))
        assertEquals(CastChannelStep.MusicNext, castChannelStep(CastCommand("next", expectItem = "b", expectIndex = 1), music))
        // R359 — the index is the whole queue's: a window that starts at 10 plays song 11.
        val window = music.copy(queueStart = 10)
        assertEquals(CastChannelStep.MusicNext, castChannelStep(CastCommand("next", expectIndex = 11), window))
        assertEquals(CastChannelStep.Stale, castChannelStep(CastCommand("next", expectIndex = 1), window))
    }

    @Test fun `queue edits keep the playing song`() {
        val moved = castChannelStep(CastCommand("queue_move", index = 0, to = 3), music) as CastChannelStep.QueueEdited
        assertEquals(listOf("b", "c", "d", "a"), moved.tracks.map { it.id })
        assertEquals(0, moved.currentIndex)
        val removed = castChannelStep(CastCommand("queue_remove", index = 0), music) as CastChannelStep.QueueEdited
        assertEquals(listOf("b", "c", "d"), removed.tracks.map { it.id })
        assertEquals(0, removed.currentIndex)
        // The playing song is never removed; a place outside the queue does nothing.
        assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand("queue_remove", index = 1), music))
        assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand("queue_move", index = 0, to = 9), music))
        val added = castChannelStep(CastCommand("queue_add", track = t("e")), music) as CastChannelStep.QueueEdited
        assertEquals("e", added.tracks.last().id)
        val next = castChannelStep(CastCommand("queue_play_next", track = t("e")), music) as CastChannelStep.QueueEdited
        assertEquals(listOf("a", "b", "e", "c", "d"), next.tracks.map { it.id })
        assertEquals(1, next.currentIndex)
    }

    @Test fun `repeat shuffle lyrics and asking for the queue`() {
        assertEquals(CastChannelStep.Repeat("one"), castChannelStep(CastCommand("repeat", mode = "one"), music))
        assertEquals(CastChannelStep.Repeat("off"), castChannelStep(CastCommand("repeat", mode = "sometimes"), music))
        assertEquals(CastChannelStep.Shuffle(true), castChannelStep(CastCommand("shuffle", on = true), music))
        assertEquals(CastChannelStep.Lyrics(false), castChannelStep(CastCommand("lyrics", on = false), music))
        assertEquals(CastChannelStep.Status(full = true), castChannelStep(CastCommand("status"), music))
        assertEquals(CastChannelStep.Status(full = true), castChannelStep(CastCommand("get_queue"), music))
        // A film's command means nothing to a song.
        assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand("subtitle", index = 2), music))
    }

    @Test fun `a film's commands`() {
        assertEquals(CastChannelStep.Subtitle(2), castChannelStep(CastCommand("subtitle", index = 2), null))
        assertEquals(CastChannelStep.Subtitle(-1), castChannelStep(CastCommand("subtitle"), null))
        assertEquals(CastChannelStep.Audio(1), castChannelStep(CastCommand("audio", index = 1), null))
        assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand("audio"), null))
        assertEquals(CastChannelStep.SubSize("L"), castChannelStep(CastCommand("subsize", size = "L"), null))
        assertEquals(CastChannelStep.EpisodeNext, castChannelStep(CastCommand("next"), null))
        assertEquals(CastChannelStep.NextUpCancel, castChannelStep(CastCommand("nextup_cancel"), null))
        assertEquals(CastChannelStep.NextUpPlay, castChannelStep(CastCommand("nextup_play"), null))
        assertEquals(CastChannelStep.Status(full = false), castChannelStep(CastCommand("status"), null))
        assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand("queue_move", index = 0, to = 1), null))
    }

    // ── DEB-4768 (DEB-2205 FR-5, 2026-11-16 amendment) — the QA clock hold ──

    @Test fun `the QA commands are dropped unless a LOAD armed the receiver`() {
        for (type in listOf("qa_hold", "qa_release", "qa_probe")) {
            assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand(type), null), type)
            assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand(type), null, qaArmed = false), type)
            assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand(type), music, qaArmed = false), type)
        }
    }

    @Test fun `an armed film receiver accepts the three QA commands`() {
        assertEquals(CastChannelStep.QaHold, castChannelStep(CastCommand("qa_hold"), null, qaArmed = true))
        assertEquals(CastChannelStep.QaRelease, castChannelStep(CastCommand("qa_release"), null, qaArmed = true))
        assertEquals(CastChannelStep.QaProbe, castChannelStep(CastCommand("qa_probe"), null, qaArmed = true))
    }

    @Test fun `a music cast drops the QA commands even when armed`() {
        for (type in listOf("qa_hold", "qa_release", "qa_probe"))
            assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand(type), music, qaArmed = true), type)
    }

    @Test fun `arming changes no other command`() {
        assertEquals(CastChannelStep.Subtitle(2), castChannelStep(CastCommand("subtitle", index = 2), null, qaArmed = true))
        assertEquals(CastChannelStep.MusicNext, castChannelStep(CastCommand("next"), music, qaArmed = true))
        assertEquals(CastChannelStep.Ignore, castChannelStep(CastCommand("nonsense"), null, qaArmed = true))
    }

    private val lenient = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val load = """{"server_url":"https://s","code":"c","item_id":"i","title":"t"}"""

    @Test fun `a LOAD without qa_hold decodes disarmed and one with unknown fields still decodes`() {
        assertFalse(lenient.decodeFromString(CastLoadData.serializer(), load).qaHold)
        assertTrue(lenient.decodeFromString(CastLoadData.serializer(), load.dropLast(1) + ""","qa_hold":true,"from_the_future":1}""").qaHold)
        assertFalse(lenient.decodeFromString(CastLoadData.serializer(), load.dropLast(1) + ""","qa_hold":false}""").qaHold)
    }

    @Test fun `a transfer and a resumed session start disarmed and the receiver's own loads keep the arming`() {
        val armed = lenient.decodeFromString(CastLoadData.serializer(), load.dropLast(1) + ""","qa_hold":true}""")
        assertFalse(castTransferState(armed, 5_000).qaHold)
        assertFalse(castResumedLoad(armed, 12.0)!!.qaHold)
        assertFalse(castResumedLoad(armed, null)!!.qaHold)
        // The receiver builds its next load with `copy`, which carries the field.
        assertTrue(armed.copy(code = "", positionMs = 9L).qaHold)
    }

    @Test fun `the reading goes out under its wire names`() {
        val text = Json { encodeDefaults = true }.encodeToString(CastQaClock.serializer(),
            CastQaClock(held = true, paused = false, seeking = false, playerState = "PLAYING", currentTimeMs = 61_000, bufferedAheadMs = 4_200, playbackRate = 0.0, at = 7L))
        assertEquals(
            """{"type":"qa_clock","held":true,"paused":false,"seeking":false,"player_state":"PLAYING","current_time_ms":61000,"buffered_ahead_ms":4200,"playback_rate":0.0,"at":7}""",
            text)
    }

    @Test fun `a queue part is the receiver's to assemble`() {
        val part = CastCommand("queue_part", queueId = "q", offset = 4, tracks = listOf(t("x")))
        assertEquals(CastChannelStep.QueuePart(part), castChannelStep(part, music))
        assertEquals(CastChannelStep.QueuePart(part), castChannelStep(part, null))
    }

    @Test fun `the queue goes out whole only when it changed or was asked for`() {
        val r = CastQueueRevision()
        assertTrue(r.next(queue))            // first status after connecting
        assertFalse(r.next(queue))           // nothing changed
        assertFalse(r.next(queue))
        r.askedForQueue()
        assertTrue(r.next(queue))            // asked
        assertTrue(r.next(queue.reversed())) // the order changed
        assertEquals(2, r.rev)
        assertFalse(r.next(queue.reversed()))
    }

    @Test fun `an edit outside the queue returns null`() {
        assertNull(castQueueEdit(CastCommand("queue_move", index = -1, to = 0), queue, 1, "b"))
        assertNull(castQueueEdit(CastCommand("queue_add"), queue, 1, "b"))
    }
}
