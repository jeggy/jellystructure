package dev.jellystructure.shared.tv

/**
 * DEB-5843 (FR-1) — "Are you still watching?": whether a series auto-advance may start the next episode or must ask first.
 * The three players (`ravilo-ui`, the Samsung app, the Chromecast receiver) all call this one rule.
 *
 * It counts unattended auto-advances: next episodes started by a countdown running out since the viewer's last input.
 * The ask is due when this advance would be the n-th unattended one, n being the viewer's `still_watching_episodes`
 * (DEB-8666, FR-1; [STILL_WATCHING_EPISODES], 10, is the household default: episodes 1 to 10 played, the 11th asks).
 * 0 never asks; the count is 0 or 1–99 (DEB-8928, FR-1a). A TV-class player also needs [STILL_WATCHING_TV_MS] since the last input; elsewhere the count alone decides.
 */
const val STILL_WATCHING_EPISODES = 10

/** DEB-8928 (FR-1a) — the largest count a viewer can set: two digits, so no control can make 100. */
const val STILL_WATCHING_MAX = 99

/**
 * DEB-8928 (FR-1a) — the one place a stray count is clamped: below 1 → 0 (never ask), 1–99 as given, above 99 → 99.
 * Replaces DEB-8666's snap onto 0/3/5/10; the stored 0, 3, 5 and 10 are all in range.
 */
fun clampStillWatchingEpisodes(v: Int): Int = when {
    v < 1 -> 0
    v > STILL_WATCHING_MAX -> STILL_WATCHING_MAX
    else -> v
}

/** On a TV-class player the ask also needs this long since the last input: ten short episodes do not ask on a TV. */
const val STILL_WATCHING_TV_MS = 90L * 60_000L

/** An ask nobody answers for this long closes the player as Back would (FR-4). */
const val STILL_WATCHING_CLOSE_MS = 30L * 60_000L

/**
 * The decision as a pure function: [unattended] advances already made since the last input, [sinceInputMs] since it,
 * [episodes] the viewer's count (DEB-8666, FR-3): 0 is never due.
 */
fun stillWatchingDue(unattended: Int, sinceInputMs: Long, tvClass: Boolean, episodes: Int = STILL_WATCHING_EPISODES): Boolean {
    if (episodes <= 0) return false
    if (unattended + 1 < episodes) return false
    return !tvClass || sinceInputMs >= STILL_WATCHING_TV_MS
}

/**
 * The app-run state behind [stillWatchingDue]: one plain `Int` and one plain `Long`, no Compose state, so the input hook
 * (FR-2) costs one write and nothing reads it while composing. [onInput] is any viewer input, including a hand-started
 * play, a rail pick, a cast or a hand-over; [decide] counts the advance when it lets the next
 * episode start by itself.
 */
class StillWatching(private val tvClass: Boolean, startMs: Long = 0L) {
    var unattended: Int = 0
        private set
    var lastInputMs: Long = startMs
        private set

    fun onInput(nowMs: Long) {
        unattended = 0
        lastInputMs = nowMs
    }

    /** True when the countdown running out must ask instead of starting the next episode. Does not change the count. */
    fun askIsDue(nowMs: Long, episodes: Int = STILL_WATCHING_EPISODES): Boolean =
        stillWatchingDue(unattended, nowMs - lastInputMs, tvClass, episodes)

    /** The next episode starts by itself, unattended. */
    fun onAutoAdvance() {
        unattended++
    }

    /** The one call a player makes when its countdown ends: true = ask (do not advance), false = advance, counted. */
    fun decide(nowMs: Long, episodes: Int = STILL_WATCHING_EPISODES): Boolean {
        if (askIsDue(nowMs, episodes)) return true
        onAutoAdvance()
        return false
    }
}
