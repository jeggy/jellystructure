package dev.jellystructure.ravilo.ui.seams

/** DEB-10947 — after the picture starts again on a speaker's clock, the frames it drops for this long are the clock's. */
internal const val CLOCK_CATCH_UP_MS = 3_000L

/**
 * DEB-10947 (DEB-2205 FR-3, DEB-8494 FR-5) — which of the player's dropped frames are a Cast speaker's clock's, and not the decoder's.
 *
 * While a film's sound is on a speaker the picture is released against the speaker's clock, and that clock does not wait for the picture:
 * whenever the picture waits (for the lock at a start of the sound, after a play, a seek or a re-lock, or for its own buffer) the clock is
 * ahead of it by the wait's length when it starts again, and the renderer drops the frames in between. On a BRAVIA that was about 30 after
 * every play, and the decode watch read them as a decoder that cannot keep up.
 *
 * Media3 tells of dropped frames late and in one piece — when 50 have gathered, or when the renderer stops — so the frames of one lock
 * arrive with the next pause. They are therefore measured where they happen, from the decoder's own counters ([live]): from the count
 * while the picture waited to the count [CLOCK_CATCH_UP_MS] after it started again, and [notified] takes them off the notification
 * that carries them, whenever that comes.
 *
 * Every call is made on the player's application thread; [catchingUp] is read from anywhere.
 */
internal class SpeakerClockDrops(
    /** The frames the live video decoder has dropped so far. */
    private val live: () -> Long,
    /** The speaker's clock times the picture now. */
    private val onSpeakerClock: () -> Boolean,
    private val later: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
    private val log: (String) -> Unit = {},
) {
    /** [live] as it was while the picture last waited: nothing is dropped during a wait, so the catch-up after it starts from here. */
    private var held = 0L
    /** [live] where the open catch-up began; negative = the picture is not reaching the clock. */
    private var base = -1L
    /** The open catch-up's frames a notification has carried already. */
    private var takenOfOpen = 0L
    /** The frames of finished catch-ups no notification has carried yet. */
    private var owed = 0L
    private val over = Runnable { close(live()) }

    /** The picture is reaching the speaker's clock: the decode watch's window does not run. */
    @Volatile var catchingUp = false
        private set

    /** The player went to its buffering state: the picture waits. */
    fun waiting() {
        val n = live()
        close(n)
        held = n
    }

    /** The player is ready again: on a speaker's clock the picture now drops its way to where the clock went meanwhile. */
    fun started() {
        val n = live()
        close(n)
        if (!onSpeakerClock()) return
        base = minOf(held, n)   // the first drops can be ahead of this call; a count below the wait's is a new decoder's
        catchingUp = true
        later(over, CLOCK_CATCH_UP_MS)
    }

    /** The video decoder went away with [dropped] frames in its counters, every one of them notified: the next one counts from 0. */
    fun decoderGone(dropped: Long) {
        close(dropped)
        held = 0
        owed = 0
    }

    /** A new engine: nothing of the last one's is kept. */
    fun reset() {
        cancel(over)
        held = 0; base = -1; takenOfOpen = 0; owed = 0
        catchingUp = false
    }

    /** Media3 tells of [count] dropped frames: how many of them were the clock's. */
    fun notified(count: Int): Int {
        val open = if (base >= 0) ((live() - base).coerceAtLeast(0L) - takenOfOpen).coerceAtLeast(0L) else 0L
        val mine = minOf(count.toLong(), owed + open)
        val fromOwed = minOf(mine, owed)
        owed -= fromOwed
        takenOfOpen += mine - fromOwed
        return mine.toInt()
    }

    private fun close(liveNow: Long) {
        if (base < 0) return
        val dropped = (liveNow - base).coerceAtLeast(0L)
        owed += (dropped - takenOfOpen).coerceAtLeast(0L)
        base = -1; takenOfOpen = 0
        catchingUp = false
        cancel(over)
        if (dropped > 0) log("SOUND: the picture dropped $dropped frames reaching the speaker's clock (not the decoder's: out of the decode watch's count)")
    }
}
