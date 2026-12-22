package dev.jellystructure.ravilo.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** DEB-10063 (the-tv-rests FR-2) — what the TV app is doing about idleness. Piece B draws on [Resting]. */
enum class IdleState { Awake, Resting, Released }

/** FR-2 — the two owner-picked thresholds. A change is a dated amendment to the spec, not a setting. */
const val TV_REST_AFTER_MS: Long = 5 * 60_000L
const val TV_RELEASE_AFTER_MS: Long = 30 * 60_000L

/** FR-2 — a pure function of the idle time; a busy app (FR-1) is never idle. */
fun idleStateFor(idleMs: Long, busy: Boolean): IdleState = when {
    busy -> IdleState.Awake
    idleMs >= TV_RELEASE_AFTER_MS -> IdleState.Released
    idleMs >= TV_REST_AFTER_MS -> IdleState.Resting
    else -> IdleState.Awake
}

/**
 * FR-1 — the idle clock. The idle time runs from the last activity: a key, the activity's `onStart`, or the app
 * ceasing to be busy (the player or Live TV left the screen, or music on this device stopped). Main thread only.
 */
class IdleClock(private val now: () -> Long) {
    private var lastActivityAt = now()
    private var busy = false

    fun activity() { lastActivityAt = now() }

    fun setBusy(value: Boolean) {
        if (value == busy) return
        busy = value
        if (!value) lastActivityAt = now()
    }

    fun state(): IdleState = idleStateFor(now() - lastActivityAt, busy)
}

/**
 * FR-7 — the TV app's one idle state, readable from common code. The Android activity feeds it keys and `onStart`,
 * [RaviloApp] feeds it the busy signal, and a ticker calls [refresh]; the activity holds `FLAG_KEEP_SCREEN_ON` unless
 * the state is [IdleState.Released] (FR-3).
 */
object TvIdle {
    private val origin = kotlin.time.TimeSource.Monotonic.markNow()
    private var clock = IdleClock { origin.elapsedNow().inWholeMilliseconds }
    private val _state = MutableStateFlow(IdleState.Awake)
    val state: StateFlow<IdleState> = _state

    /** FR-1 / FR-5 — a key reached the window, or the activity came to the foreground. Returns to Awake at once. */
    fun activity() { clock.activity(); refresh() }

    /** FR-1 — the player or Live TV is on screen, or music plays on this device. */
    fun setBusy(busy: Boolean) { clock.setBusy(busy); refresh() }

    fun refresh() { _state.value = clock.state() }

    internal fun resetForTest(now: () -> Long) { clock = IdleClock(now); _state.value = IdleState.Awake }
}
