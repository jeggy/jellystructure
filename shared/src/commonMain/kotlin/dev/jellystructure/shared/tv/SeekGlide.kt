package dev.jellystructure.shared.tv

/** Which way a seek moves. */
enum class SeekDir { BACK, FORWARD }

/**
 * DEB-11787 (FR-1) — the one seek model: a tap jumps, a hold glides. It holds the pending target and says when it lands; it knows no
 * keys and no pixels, and it reads no clock: every call carries [nowMs], so a test drives it with a fake one and the TV, desktop, web
 * and Samsung clients share it.
 *
 * - [tap]: one step ([TAP_BACK_MS] / [TAP_FWD_MS]) — a −10 s / +30 s button, a double-tap. Taps add up and land [LAND_MS] after the last.
 * - [holdStart] / [holdEnd]: a key going down and up. Down is a tap step at once; still down [HOLD_MS] later it glides
 *   ([glideSpeed]) and lands [LAND_MS] after the release. The client never sends key repeats (Android `repeatCount > 0`, a desktop
 *   key-pressed with no release between, Tizen `KeyboardEvent.repeat`).
 * - A press of the same key within [CONTINUE_MS] of its release continues the press (an IR remote sends a hold as down/up pairs). Until
 *   the next press arrives, the target rests at the release; nothing is ever taken back.
 * - The other direction during a glide ends it and is a tap from the target it reached.
 * - [land] is OK / Play (lands at once), [cancel] is Back; [landingDue] is the timer's landing.
 */
class SeekGlide {
    private var pending = false
    private var base = 0L               // the target before the running press's glide, after every tap so far
    private var durationMs = 0L
    private var restartAtMs = 0L        // the wait of [LAND_MS] counts from here: the last tap, or the release of a glide
    private var pressDir: SeekDir? = null
    private var pressStartMs = 0L
    private var down = false
    private var releasedAtMs = 0L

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
    fun targetMs(nowMs: Long): Long? {
        if (!pending) return null
        val dir = pressDir ?: return base
        // While the key is up the glide rests at the release: a remote's next down/up pair continues it from there.
        val held = (if (down) nowMs else releasedAtMs) - pressStartMs
        val d = glideDistanceMs(held)
        return (if (dir == SeekDir.FORWARD) base + d else base - d).coerceIn(0L, durationMs.coerceAtLeast(0L))
    }

    /** 20, 60 or 180 while a glide runs (a release is not a stop until [CONTINUE_MS] has passed without a press), else 0. */
    fun glideSpeed(nowMs: Long): Int {
        if (!pending || pressDir == null) return 0
        if (!down && nowMs - releasedAtMs > CONTINUE_MS) return 0
        return speedAt(((if (down) nowMs else releasedAtMs) - pressStartMs))
    }

    /** When the pending seek lands by itself, or null while a key is held or nothing is pending. */
    fun landAtMs(): Long? = if (!pending || down) null else restartAtMs + LAND_MS

    /** True when [LAND_MS] has passed since the last tap, or since the release of a glide: the client calls [land] and seeks. */
    fun landingDue(nowMs: Long): Boolean = landAtMs()?.let { nowMs >= it } ?: false

    /** Lands at once (OK, Play/Pause, or the timer): the target to seek to, and nothing is pending afterwards. Null with nothing pending. */
    fun land(nowMs: Long): Long? {
        val t = targetMs(nowMs)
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
        base = targetMs(nowMs) ?: base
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
        private const val STEP2_MS = 2_000L
        private const val STEP3_MS = 4_000L

        /** How far a key held for [heldMs] has glided: 20× from 0.4 s, 60× from 2 s, 180× from 4 s. */
        fun glideDistanceMs(heldMs: Long): Long =
            (minOf(heldMs, STEP2_MS) - HOLD_MS).coerceAtLeast(0L) * 20 +
                (minOf(heldMs, STEP3_MS) - STEP2_MS).coerceAtLeast(0L) * 60 +
                (heldMs - STEP3_MS).coerceAtLeast(0L) * 180

        private fun speedAt(heldMs: Long): Int = when {
            heldMs >= STEP3_MS -> 180
            heldMs >= STEP2_MS -> 60
            heldMs >= HOLD_MS -> 20
            else -> 0
        }
    }
}
