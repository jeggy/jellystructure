package dev.jellystructure.ravilo.ui.focus

import kotlin.time.TimeSource

/**
 * DEB-6821 (DEB-6411, FR-R260-1) — the player's two Back entrances on a phone, de-duplicated per physical press. A Back
 * *key* (a Bluetooth remote, a gamepad's B, a keyboard's Escape) reaches Compose's key entrance and then the platform
 * dispatcher's callback; the callback runs on the key's *up* stroke, after Compose has already seen the `KeyUp`. A flag
 * cleared on `KeyUp` was therefore false by the time the callback ran, and one press hid the chrome and left the player.
 * The key entrance now stamps every Back key stroke ([keyStroke]) and the dispatcher entrance asks [dispatcherMayAct]: it
 * does not act inside [windowMs] of a stroke. A nav-bar tap or the edge gesture sends no key, so it never meets a stamp.
 * Nothing is left set between presses, so a key press whose callback never comes cannot swallow a later gesture.
 */
class BackKeyEcho(
    private val windowMs: Long = 400,
    private val nowMs: () -> Long = TimeSource.Monotonic.markNow().let { origin -> { origin.elapsedNow().inWholeMilliseconds } },
) {
    private var lastStrokeAt: Long? = null

    /** A Back or Escape key stroke (down or up) reached the key entrance. */
    fun keyStroke() { lastStrokeAt = nowMs() }

    /** True when the dispatcher's callback is a press of its own (a gesture, the nav-bar), not the echo of a key. */
    fun dispatcherMayAct(): Boolean {
        val at = lastStrokeAt ?: return true
        return nowMs() - at >= windowMs
    }
}
