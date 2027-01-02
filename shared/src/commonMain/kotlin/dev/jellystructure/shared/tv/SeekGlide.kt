package dev.jellystructure.shared.tv

import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow

/** Which way a seek moves. */
enum class SeekDir { BACK, FORWARD }

/**
 * DEB-11787 (FR-1) — the five values of a glide, in one place so a QA tuning is a constant change. A glide starts at [startSpeed]× real
 * time when the press becomes a hold, doubles every [doublingMs] without steps, and stops rising at the top speed
 * `max(topFloor, runtime ÷ topDivisorMs)`: at top speed the whole title passes in [topDivisorMs]. On release the target takes back the
 * last [takeBackMs] of travel.
 */
data class SeekGlideTuning(
    val startSpeed: Double = 30.0,
    val doublingMs: Long = 800L,
    val topFloor: Double = 240.0,
    val topDivisorMs: Long = 5_000L,
    val takeBackMs: Long = 200L,
) {
    companion object {
        /** DEB-12097 (FR-6) — the speed at which the mark gains its third chevron. */
        const val MARK_THREE_AT = 100
    }

    fun topSpeed(durationMs: Long): Double = maxOf(topFloor, durationMs.coerceAtLeast(0L).toDouble() / topDivisorMs)

    /**
     * DEB-11794 (FR-6, DEB-12097) — how many chevrons the speed mark shows for a glide at [speedX]× (its absolute value; 0 is no glide and no mark): two from the
     * start of a glide, three from [MARK_THREE_AT]× (ten preview pictures a second, past which a viewer cannot see each one go by), four only at the top speed.
     */
    fun chevrons(speedX: Int, durationMs: Long): Int {
        val x = kotlin.math.abs(speedX)
        return when {
            x <= 0 -> 0
            x >= topSpeed(durationMs).toInt() -> 4
            x >= MARK_THREE_AT -> 3
            else -> 2
        }
    }

    /** The speed [glideMs] into a glide (0 = the moment the press became a hold). */
    fun speedAt(glideMs: Long, durationMs: Long): Double =
        minOf(startSpeed * 2.0.pow(glideMs.coerceAtLeast(0L).toDouble() / doublingMs), topSpeed(durationMs))

    /** How far a glide has travelled [glideMs] after it began: the exponential ramp, then the top speed. */
    fun distanceMs(glideMs: Long, durationMs: Long): Long {
        if (glideMs <= 0L) return 0L
        val top = topSpeed(durationMs)
        val rampMs = if (top <= startSpeed) 0.0 else doublingMs * log2(top / startSpeed)
        val t = glideMs.toDouble()
        val ramp = minOf(t, rampMs)
        val rampDistance = startSpeed * doublingMs / ln(2.0) * (2.0.pow(ramp / doublingMs) - 1.0)
        return (rampDistance + top * (t - ramp)).toLong()
    }
}

/**
 * DEB-11787 (FR-1) — the one seek model: a tap jumps, a hold glides. It holds the pending target and says when it lands; it knows no
 * keys and no pixels, and it reads no clock: every call carries [nowMs], so a test drives it with a fake one and the TV, desktop, web
 * and Samsung clients share it.
 *
 * - [tap]: one step ([TAP_BACK_MS] / [TAP_FWD_MS]) — a −10 s / +30 s button, a double-tap. Taps add up and land [LAND_MS] after the last.
 * - [holdStart] / [holdEnd]: a key going down and up. Down is a tap step at once; still down [HOLD_MS] later it glides
 *   ([glideSpeed], [SeekGlideTuning]) and lands [LAND_MS] after the release; the release takes back the last 0.2 s of travel. The client never sends key repeats (Android `repeatCount > 0`, a desktop
 *   key-pressed with no release between, Tizen `KeyboardEvent.repeat`).
 * - A press of the same key within [CONTINUE_MS] of its release continues the press (an IR remote sends a hold as down/up pairs). Until
 *   the next press arrives, the target rests at the release, and the take-back waits until no press has come.
 * - The other direction during a glide ends it and is a tap from the target it reached.
 * - [land] is OK / Play (lands at once), [cancel] is Back; [landingDue] is the timer's landing.
 */
class SeekGlide(private val tuning: SeekGlideTuning = SeekGlideTuning()) {
    private var pending = false
    private var base = 0L               // the target before the running press's glide, after every tap so far
    private var durationMs = 0L
    private var restartAtMs = 0L        // the wait of [LAND_MS] counts from here: the last tap, or the release of a glide
    private var pressDir: SeekDir? = null
    private var pressStartMs = 0L
    private var down = false
    private var releasedAtMs = 0L

    /** The direction of the press the model is running, kept until it ends (a tap, the other direction, the landing); null with none. The speed mark points the way of travel. */
    val direction: SeekDir? get() = pressDir

    /** Something is pending: a tap or a glide has moved the target and nothing has landed or cancelled it. */
    val isPending: Boolean get() = pending

    /** A tap step in [dir] from the target (from [positionMs] when nothing is pending). It ends any glide at the target it reached. */
    fun tap(dir: SeekDir, nowMs: Long, positionMs: Long, durationMs: Long) {
        start(nowMs, positionMs, durationMs)
        freeze(nowMs)
        step(dir, nowMs)
    }

    /**
     * A key in [dir] went down: a tap step at once, and a glide if it stays down. A press of the same key within [CONTINUE_MS] of its
     * release continues the press instead of stepping again. A second key held under the first ends the first's glide.
     */
    fun holdStart(dir: SeekDir, nowMs: Long, positionMs: Long, durationMs: Long) {
        start(nowMs, positionMs, durationMs)
        if (pressDir == dir) {
            if (down) return                                          // a repeat: never a step
            if (nowMs - releasedAtMs <= CONTINUE_MS) { down = true; return }
        }
        freeze(nowMs)
        step(dir, nowMs)
        pressDir = dir; pressStartMs = nowMs; down = true
    }

    /** The key in [dir] went up. A release of a key that is no longer the press (another direction took over) is ignored. */
    fun holdEnd(dir: SeekDir, nowMs: Long) {
        if (!pending || pressDir != dir || !down) return
        down = false; releasedAtMs = nowMs
        if (nowMs - pressStartMs >= HOLD_MS) restartAtMs = nowMs
    }

    /** The target now, or null with nothing pending. Clamped to 0 and the duration; a glide that reaches a bound waits there. */
    fun targetMs(nowMs: Long): Long? = target(nowMs, final = false)

    /**
     * [final] is a release that no next press will continue: the take-back applies. Between a remote's down/up pairs it does not, or the
     * target would step back and forth on every pair.
     */
    private fun target(nowMs: Long, final: Boolean): Long? {
        if (!pending) return null
        val dir = pressDir ?: return base
        // While the key is up the glide rests at the release: a remote's next down/up pair continues it from there.
        var glideMs = (if (down) nowMs else releasedAtMs) - pressStartMs - HOLD_MS
        if (!down && (final || nowMs - releasedAtMs > CONTINUE_MS)) glideMs -= tuning.takeBackMs
        val d = tuning.distanceMs(glideMs, durationMs)
        return (if (dir == SeekDir.FORWARD) base + d else base - d).coerceIn(0L, durationMs.coerceAtLeast(0L))
    }

    /** The speed of a running glide in × real time (30 rising to the top speed), or 0 when none runs (a release is not a stop until [CONTINUE_MS] has passed without a press). */
    fun glideSpeed(nowMs: Long): Int {
        if (!pending || pressDir == null) return 0
        if (!down && nowMs - releasedAtMs > CONTINUE_MS) return 0
        val glideMs = (if (down) nowMs else releasedAtMs) - pressStartMs - HOLD_MS
        return if (glideMs < 0L) 0 else tuning.speedAt(glideMs, durationMs).toInt()
    }

    /** When the pending seek lands by itself, or null while a key is held or nothing is pending. */
    fun landAtMs(): Long? = if (!pending || down) null else restartAtMs + LAND_MS

    /** True when [LAND_MS] has passed since the last tap, or since the release of a glide: the client calls [land] and seeks. */
    fun landingDue(nowMs: Long): Boolean = landAtMs()?.let { nowMs >= it } ?: false

    /** Lands at once (OK, Play/Pause, or the timer): the target to seek to, and nothing is pending afterwards. Null with nothing pending. */
    fun land(nowMs: Long): Long? {
        val t = target(nowMs, final = true)
        reset()
        return t
    }

    /** Back: drops the pending seek. Playback stays where it was. */
    fun cancel() = reset()

    private fun start(nowMs: Long, positionMs: Long, durationMs: Long) {
        if (!pending) {
            pending = true
            base = positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
            pressDir = null; down = false
            restartAtMs = nowMs
        }
        this.durationMs = durationMs
    }

    /** Ends the running press's glide where it stands; the key that was held is no longer a press. */
    private fun freeze(nowMs: Long) {
        base = target(nowMs, final = true) ?: base
        pressDir = null; down = false
    }

    private fun step(dir: SeekDir, nowMs: Long) {
        base = (base + if (dir == SeekDir.FORWARD) TAP_FWD_MS else -TAP_BACK_MS).coerceIn(0L, durationMs.coerceAtLeast(0L))
        restartAtMs = nowMs
    }

    private fun reset() {
        pending = false; pressDir = null; down = false
    }

    companion object {
        const val TAP_BACK_MS = 10_000L
        const val TAP_FWD_MS = 30_000L
        const val LAND_MS = 800L
        const val HOLD_MS = 400L
        const val CONTINUE_MS = 150L
    }
}
