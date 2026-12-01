package dev.jellystructure.ravilo.ui.focus

import kotlin.time.TimeSource

/**
 * DEB-6771 (DEB-5839, FR-1) — one physical Back pops once. The TV has two entrances for the same press: the key event the
 * root handles and the platform dispatcher's callback behind `PlatformBackHandler`. When both run for one press, a page
 * three deep (Home › film › person) loses its middle page: Back landed on Home and the film page's return target stayed
 * unread. A press an entrance has already acted on shuts the other one for [windowMs], and a second press inside it is
 * the same press.
 *
 * Never consulted off the TV: the phone has one entrance (the dispatcher) and the desktop's Back is the toolbar's.
 */
class BackPressGate(
    private val windowMs: Long = 300,
    private val nowMs: () -> Long = TimeSource.Monotonic.markNow().let { origin -> { origin.elapsedNow().inWholeMilliseconds } },
) {
    private var lastAt: Long? = null
    private var lastEntrance: String? = null

    /** True when this Back may pop; the press is then spent for [windowMs]. */
    fun accept(entrance: String): Boolean {
        val now = nowMs()
        val prev = lastAt
        if (prev != null && now - prev < windowMs) {
            println("RaviloBack: $entrance swallowed, ${now - prev} ms after $lastEntrance")
            return false
        }
        lastAt = now
        lastEntrance = entrance
        return true
    }
}
