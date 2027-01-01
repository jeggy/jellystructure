package dev.jellystructure.shared.tv

/**
 * DEB-11791 (DEB-11787 FR-7) — how long a viewer's seek takes to show a picture, for the QoE report. [called] is the seek call; [pictureMoved] is
 * the first frame the engine reports at the new position. A seek counts when its picture moved, at the time between the two. A seek that is
 * followed by another before its picture moved is superseded: it counts once, as the later one, timed from the later call. A seek whose picture
 * never moves (the item ends, the engine is rebuilt: [cancel]) counts nothing.
 *
 * A pure state machine with no clock of its own (every event carries `nowMs`, any monotonic millisecond clock) and no lock: the player that
 * owns it calls it under the lock its other QoE counters already use. One per item, [reset] when a new item begins.
 */
class SeekMeter {
    /** Viewer seeks that landed this item. */
    var seeks = 0; private set
    /** The times from each landing's seek call to its picture, summed and the longest. */
    var sumMs = 0L; private set
    var maxMs = 0L; private set

    private var calledAtMs = -1L
    private var targetMs = -1L

    /** The viewer's seek was called; [target] is the position it asked for (-1 = unknown). Replaces a seek still waiting for its picture. */
    fun called(nowMs: Long, target: Long = -1L) { calledAtMs = nowMs; targetMs = target }

    /** A seek is waiting for its picture. */
    val pending: Boolean get() = calledAtMs >= 0
    /** The position the waiting seek asked for, or -1. */
    val pendingTargetMs: Long get() = if (pending) targetMs else -1L

    /** The engine reports its first frame at the new position: the waiting seek lands. Nothing waiting counts nothing. */
    fun pictureMoved(nowMs: Long) {
        if (!pending) return
        val took = (nowMs - calledAtMs).coerceAtLeast(0)
        calledAtMs = -1L
        targetMs = -1L
        seeks++
        sumMs += took
        if (took > maxMs) maxMs = took
    }

    /** The waiting seek will never show a picture of its own (a new stream or a rebuilt engine): it counts nothing. */
    fun cancel() { calledAtMs = -1L; targetMs = -1L }

    /** A new item: the counts start over. */
    fun reset() { seeks = 0; sumMs = 0L; maxMs = 0L; cancel() }
}

/**
 * DEB-11791 (DEB-11787 FR-7) — [SeekMeter] for a player that says only that a seek *completed* and then reports the playhead (Samsung's AVPlay):
 * the seek's picture is the first advance of the playhead after the completion callback. A paused player draws the seek's frame and advances
 * nothing, so its seek lands on the completion. Same counts as [SeekMeter]; no clock of its own, no lock.
 */
class AvPlaySeekMeter {
    private val meter = SeekMeter()
    private var completed = false
    private var baseMs = -1L

    val seeks: Int get() = meter.seeks
    val sumMs: Long get() = meter.sumMs
    val maxMs: Long get() = meter.maxMs

    /** The viewer's seek was called; it replaces one still waiting for its picture. */
    fun asked(nowMs: Long, targetMs: Long) { meter.called(nowMs, targetMs); completed = false; baseMs = -1L }

    /** AVPlay answered that the seek finished (success or error callback). */
    fun completed(nowMs: Long, paused: Boolean) {
        if (!meter.pending) return
        if (paused) { meter.pictureMoved(nowMs); return }
        completed = true; baseMs = -1L
    }

    /** A playhead reading [positionMs]: the first after the completion is the new position, the first that is later than it is the picture. */
    fun playTime(nowMs: Long, positionMs: Long) {
        if (!meter.pending || !completed) return
        if (baseMs < 0) baseMs = positionMs
        else if (positionMs > baseMs) { meter.pictureMoved(nowMs); completed = false }
    }

    /** A new stream or a new item: the waiting seek counts nothing. */
    fun cancel() { meter.cancel(); completed = false; baseMs = -1L }
    fun reset() { meter.reset(); completed = false; baseMs = -1L }
}
