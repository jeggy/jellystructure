package dev.jellystructure.ravilo.ui.focus

import kotlin.time.TimeSource

/**
 * DEB-6771 (DEB-5839, FR-1) — one physical Back pops once. The TV has two entrances for the same press: the key event the
 * root handles and the platform dispatcher's callback behind `PlatformBackHandler`. When both run for one press, a page
 * three deep (Home › film › person) loses its middle page: Back landed on Home and the film page's return target stayed
 * unread.
 *
 * DEB-6901 (search-finds-actors-and-directors FR-4, R295 FR-R295-1) — the first cut shut the second entrance for a fixed
 * 300 ms after the first. A page that composes slowly (Search, back from a result or a person's page, on the lab TV's
 * emulator) lets the second entrance arrive after that, and Back went to Home. The press is now paired, not timed: the
 * entrance that acts first leaves a token, and the *other* entrance's next Back spends it instead of popping. A token
 * nobody spends (a press that only one entrance saw) expires after [expiryMs], so a later press is never lost for good.
 * A second press of the same entrance never spends its own token: two real presses in quick succession both pop.
 *
 * Never consulted off the TV: the phone has one entrance (the dispatcher) and the desktop's Back is the toolbar's.
 */
class BackPressGate(
    private val expiryMs: Long = 1_500,
    private val nowMs: () -> Long = TimeSource.Monotonic.markNow().let { origin -> { origin.elapsedNow().inWholeMilliseconds } },
) {
    private class Token(val entrance: String, val at: Long)

    private val tokens = ArrayDeque<Token>()

    /** True when this Back may pop. False when it is the other entrance's echo of a press that already popped. */
    fun accept(entrance: String): Boolean {
        val now = nowMs()
        while (tokens.isNotEmpty() && now - tokens.first().at >= expiryMs) tokens.removeFirst()
        val echo = tokens.firstOrNull { it.entrance != entrance }
        if (echo != null) {
            tokens.remove(echo)
            println("RaviloBack: $entrance swallowed, ${now - echo.at} ms after ${echo.entrance}")
            return false
        }
        tokens.addLast(Token(entrance, now))
        return true
    }
}
