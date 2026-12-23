package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.SoundDelayVote
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-9814 (DEB-8494 FR-17) — a fine-tune counts after 20 min of play on the speaker with no further change. */
class SoundDelaySettleTest {
    private val min = 60_000L
    private val step = SoundDelaySettle.TICK_MS

    private fun reading(fine: Int = 30, playing: Boolean = true, speaker: String = "Nest Wifi point") =
        SoundDelaySettle.Reading("BRAVIA_4K_VH21", speaker, autoMs = 187, fineTuneMs = fine, playing = playing)

    /** Ticks every [step] from [from] for [forMs] with [r]; returns the clock after the last tick and the last answer. */
    private fun SoundDelaySettle.run(from: Long, forMs: Long, r: SoundDelaySettle.Reading?): Pair<Long, SoundDelayVote?> {
        var t = from; var v: SoundDelayVote? = null
        while (t < from + forMs) { t += step; v = tick(t, r) }
        return t to v
    }

    @Test fun `20 minutes of play with no change settles, 19 do not`() {
        val s = SoundDelaySettle()
        val (t, early) = s.run(0, 19 * min, reading())
        assertNull(early, "19 min")
        val (_, late) = s.run(t, 2 * min, reading())
        assertEquals(SoundDelayVote("BRAVIA_4K_VH21", "Nest Wifi point", 187, 30), late)
    }

    @Test fun `a change of the delay starts the count again`() {
        val s = SoundDelaySettle()
        val (t1, _) = s.run(0, 19 * min, reading(fine = 30))
        val (t2, afterChange) = s.run(t1, 5 * min, reading(fine = 40))
        assertNull(afterChange, "19 min + 5 min, but the delay moved in between")
        val (t3, v) = s.run(t2, 16 * min, reading(fine = 40))
        assertEquals(40, v?.fineTuneMs, "20 min since the change")
        assertEquals(187, v?.autoMs)
        // And a vote that has settled is dropped the moment the viewer moves it again: the server keeps the old one until the new one settles.
        assertNull(s.tick(t3 + step, reading(fine = 50)))
    }

    @Test fun `a viewer who never touched it settles at 0 as well`() {
        val s = SoundDelaySettle()
        val (_, v) = s.run(0, 21 * min, reading(fine = 0))
        assertEquals(0, v?.fineTuneMs)
    }

    @Test fun `only play counts, not a pause, a stall or a gap in the ticks`() {
        val s = SoundDelaySettle()
        val (t1, _) = s.run(0, 15 * min, reading())
        val (t2, paused) = s.run(t1, 30 * min, reading(playing = false))
        assertNull(paused, "30 min paused is not 30 min watched")
        assertEquals(15 * min - step, s.settledForMs, "the pause added nothing: 15 min of ticks, the first of which only starts the clock")
        // The app slept for an hour between two ticks: that is not an hour of watching.
        assertNull(s.tick(t2 + 60 * min, reading()))
        val (_, v) = s.run(t2 + 60 * min, 4 * min, reading())
        assertNull(v, "15 min + the 4 min after the gap")
        val (_, settled) = s.run(t2 + 64 * min, 2 * min, reading())
        assertEquals(30, settled?.fineTuneMs)
    }

    @Test fun `the sound back on the TV, a group or another speaker ends the count`() {
        val s = SoundDelaySettle()
        val (t1, _) = s.run(0, 19 * min, reading())
        assertNull(s.tick(t1 + step, null), "no reading: This TV, or a group")
        val (t2, v1) = s.run(t1 + step, 2 * min, reading())
        assertNull(v1, "the 19 min before were not carried over")
        val (t3, _) = s.run(t2, 15 * min, reading(speaker = "Google Home Mini"))
        val (_, v2) = s.run(t3, 6 * min, reading(speaker = "Google Home Mini"))
        assertEquals("Google Home Mini", v2?.speakerModel, "the count restarted on the new speaker")
    }

    @Test fun `no model, no vote`() {
        val s = SoundDelaySettle()
        assertNull(s.run(0, 25 * min, reading(speaker = " ")).second)
    }
}
