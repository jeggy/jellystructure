package dev.jellystructure.ravilo.ui.seams

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/**
 * DEB-4396 (DEB-4390, FR-1) — when a [RemoteImage] load fails, it is tried again after 1, 2, 4, 8 and 16 s,
 * then every 30 s for as long as the tile stays composed. The first load that fails because a TV woke from
 * standby before its Wi-Fi was back used to stay an empty tile until the viewer left the screen.
 */
object ArtworkRetry {
    private val BACKOFF_MS = longArrayOf(1_000, 2_000, 4_000, 8_000, 16_000)
    const val STEADY_MS = 30_000L

    /** The wait before retry number [failures] (1 = the first failure just happened). */
    fun delayMs(failures: Int): Long = BACKOFF_MS.getOrNull(failures - 1) ?: STEADY_MS

    /**
     * DEB-6761 (FR-1, 2026-12-01 am. 1) — the wait for a retry now: 1 s inside [wake]'s window, [schedule] otherwise.
     * [schedule] is injectable so a page's test can shrink the schedule.
     */
    internal fun waitMs(failures: Int, wake: ArtworkWake, schedule: (Int) -> Long = ::delayMs): Long =
        if (wake.inWindow()) schedule(1) else schedule(maxOf(failures, 1))   // 0 = only failures inside the window so far

    /**
     * DEB-6761 (FR-1, am. 1 + 2) — the failure count after one more failure. A retry that a nudge started goes back
     * to the first step; a failure inside the wake window is not counted at all.
     */
    internal fun failuresAfter(failures: Int, nudged: Boolean, wake: ArtworkWake): Int = when {
        wake.inWindow() -> failures
        nudged -> 1
        else -> failures + 1
    }

    /**
     * Waits [delayMs] for [failures] (1 s inside the wake window), or until [ArtworkRetrySignal.nudge] is called —
     * whichever comes first — and returns whether the wait ended by a nudge. A wait that ends off screen is held
     * until the app is back on screen (FR-R293-2: no requests of its own while backgrounded); that return counts as a
     * nudge, since it nudges. Cancelling the caller (the tile left the screen) cancels the wait; nothing retries after it.
     */
    suspend fun waitForRetry(
        failures: Int,
        signal: StateFlow<Int> = ArtworkRetrySignal.nudges,
        wake: ArtworkWake = ArtworkWake.process,
    ): Boolean {
        val seen = signal.value
        var nudged = withTimeoutOrNull(waitMs(failures, wake)) { signal.first { it != seen }; true } ?: false
        if (!wake.onScreen.value) { wake.onScreen.first { it }; nudged = true }
        return nudged
    }
}

/**
 * DEB-4396 (FR-1) — "retry now": the device's network became available, or the app came back to the foreground.
 * Every failed tile waiting out its backoff hears it and tries at once. Platform code calls [nudge]; tiles never do.
 */
object ArtworkRetrySignal {
    private val _nudges = MutableStateFlow(0)
    val nudges: StateFlow<Int> = _nudges

    fun nudge() { _nudges.value += 1 }
}

/**
 * DEB-6761 (DEB-4390, FR-1, 2026-12-01) — whether the app is on screen, and whether it has just woken. The platform
 * clocks it in ([setOnScreen]); the retry schedules ask. [woke] opens a 10 s window ([WINDOW_MS]) in which a failed
 * load is retried 1 s after it fails and does not count towards the schedule: a network that has only just woken
 * fails the first attempts at once, and the schedule's own 1 + 2 + 4 s was the 7.9 s QA saw. A pure clock-in,
 * answer-out rule like [ForegroundEvictGate]; the process-wide one is [process], on screen until told otherwise
 * (only Android reports it; a browser tab and a desktop window never leave).
 */
class ArtworkWake(private val nowMs: () -> Long = Companion::monotonicMs) {
    private val _onScreen = MutableStateFlow(true)
    val onScreen: StateFlow<Boolean> = _onScreen
    private var windowEndsAt = Long.MIN_VALUE
    private var onScreenAt = nowMs()

    /**
     * The app came on screen ([on] true, [woke] when [ForegroundEvictGate.shouldEvict] said it was away a minute or more)
     * or left it. Returns whether the flag changed: several composables each report the same lifecycle, and only the first
     * to report a change opens the window.
     */
    fun setOnScreen(on: Boolean, woke: Boolean = false): Boolean {
        if (on == _onScreen.value) return false
        val now = nowMs()
        if (on) { onScreenAt = now; if (woke) windowEndsAt = now + WINDOW_MS }
        _onScreen.value = on
        return true
    }

    /** Is a failure now inside the wake window? */
    fun inWindow(): Boolean = nowMs() < windowEndsAt

    /** Milliseconds since the app last came on screen — for the `RaviloArtwork` log line. */
    fun sinceOnScreenMs(): Long = nowMs() - onScreenAt

    companion object {
        const val WINDOW_MS = 10_000L
        private val origin = TimeSource.Monotonic.markNow()
        internal fun monotonicMs(): Long = origin.elapsedNow().inWholeMilliseconds
        val process = ArtworkWake()
    }
}

/**
 * DEB-4396 (FR-3) — a TV that slept for a while holds pooled sockets the network has already dropped; the first
 * requests after waking would wait those out. [shouldEvict] says when the app came back after [THRESHOLD_MS] or
 * more: the platform then drops its idle connections before anything refreshes. A pure clock-in, answer-out rule,
 * so the threshold is tested without a device.
 */
class ForegroundEvictGate {
    private var backgroundedAt: Long? = null

    fun onBackground(nowMs: Long) { if (backgroundedAt == null) backgroundedAt = nowMs }

    /** The app is on screen again at [nowMs]: true when it was away for [THRESHOLD_MS] or more. */
    fun shouldEvict(nowMs: Long): Boolean {
        val since = backgroundedAt ?: return false
        backgroundedAt = null
        return nowMs - since >= THRESHOLD_MS
    }

    companion object { const val THRESHOLD_MS = 60_000L }
}

/** DEB-6552 (DEB-4390, FR-7) — what one quiet attempt at a failed page came to. */
internal enum class PageAttempt {
    /** The page loaded: the loop is over. */
    LOADED,
    /** No answer, 408, 429 or 5xx: try again on the schedule. */
    RETRY,
    /** A verdict (REAUTH, 403, 404, other 4xx): never retried by itself. */
    VERDICT,
}

/**
 * DEB-6552 (DEB-4390, FR-7) — a kept page store whose own load failed is tried again, quietly, on FR-1's schedule
 * (1, 2, 4, 8, 16 s, then every 30) and at once on [ArtworkRetrySignal]; a nudge restarts the schedule from its first
 * step. The store says whether its page is in the navigation stack ([update]), whether the failure it holds can be
 * retried, and how to make one attempt; the loop runs only while all three hold and the store [isError].
 * The error view is the store's state and is never touched here — [attempt] writes only a success.
 */
internal class PageRetry(
    private val scope: CoroutineScope,
    private val isError: () -> Boolean,
    private val attempt: suspend () -> PageAttempt,
    private val signal: StateFlow<Int> = ArtworkRetrySignal.nudges,
    private val delayMs: (Int) -> Long = ArtworkRetry::delayMs,
    private val wake: ArtworkWake = ArtworkWake.process,
) {
    private var job: Job? = null
    private var inStack = false

    /** The page entered or left the stack, or a load just ended: start the loop when it is wanted, stop it when not. */
    fun update(inStack: Boolean = this.inStack, retryable: Boolean) {
        this.inStack = inStack
        if (!inStack || !retryable || !isError()) { cancel(); return }
        if (job?.isActive == true) return
        job = scope.launch { run() }
    }

    /** A load started (the Retry press, a new id): the schedule is over; a failure of that load starts it afresh. */
    fun cancel() { job?.cancel(); job = null }

    private suspend fun run() {
        // The page's own failed load is the first step; inside the wake window it does not count (FR-1, am. 1).
        var failures = if (wake.inWindow()) 0 else 1
        var seen = signal.value
        while (scope.isActive && isError()) {
            var nudged = withTimeoutOrNull(ArtworkRetry.waitMs(failures, wake, delayMs)) { signal.first { it != seen }; true } ?: false
            // DEB-6761 (FR-1, am. 4) — a wait that ends off screen holds for the app's return, which nudges.
            if (!wake.onScreen.value) { wake.onScreen.first { it }; nudged = true }
            seen = signal.value
            if (!isError()) return
            when (attempt()) {
                PageAttempt.LOADED, PageAttempt.VERDICT -> return
                PageAttempt.RETRY -> failures = ArtworkRetry.failuresAfter(failures, nudged, wake)
            }
        }
    }
}
