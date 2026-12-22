package dev.jellystructure.ravilo.ui

import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.MediaKind
import kotlin.math.PI
import kotlin.math.sin

/** DEB-10079 (the-tv-rests FR-9, Amendment 2026-12-22) — one picture of the resting face: a backdrop and the caption that goes with it. */
data class RestPicture(
    val itemId: String,
    val backdropUrl: String,
    val title: String,
    val year: Int?,
    val kind: MediaKind,
    /** Only a hero carries a logo; a row card shows its name. */
    val logoUrl: String?,
)

/**
 * FR-9 — the pictures, from Home's current feed and nothing else: the heroes first, then the cards of Home's rows in
 * order. A title with no backdrop, one in [failed] (its backdrop did not load), or one already shown is skipped.
 */
fun restPictures(feed: HomeFeed?, failed: Set<String> = emptySet()): List<RestPicture> {
    if (feed == null) return emptyList()
    val seen = HashSet<String>()
    val out = ArrayList<RestPicture>()
    fun add(id: String, backdrop: String?, title: String, year: Int?, kind: MediaKind, logo: String?) {
        if (backdrop.isNullOrBlank() || backdrop in failed || !seen.add(id)) return
        out += RestPicture(id, backdrop, title, year, kind, logo?.takeIf { it.isNotBlank() })
    }
    feed.heroes.forEach { h -> add(h.item.id, h.backdropUrl, h.item.title, h.item.year, h.item.kind, h.logoUrl) }
    feed.rows.forEach { r -> r.items.forEach { c -> add(c.id, c.backdropUrl, c.title, c.year, c.kind, null) } }
    return out
}

const val REST_HOLD_MS = 20_000L
const val REST_FADE_MS = 3_000L
const val REST_CYCLE_MS = REST_HOLD_MS + REST_FADE_MS
const val REST_ZOOM_TO = 1.08f
const val REST_HINT_MS = 5_000L
const val REST_HINT_FADE_MS = 1_000L

/** Where one picture's cycle is: [fade] is the next picture's share (0 while held), [zoom] the current one's push-in. */
data class RestPhase(val fade: Float, val zoom: Float)

/** FR-9 — a picture holds 20 s while it pushes in from 1.00 to 1.08, then the next cross-fades over 3 s. */
fun restPhase(cycleMs: Long): RestPhase {
    val t = cycleMs.coerceIn(0L, REST_CYCLE_MS)
    val held = minOf(t, REST_HOLD_MS)
    val fade = if (t <= REST_HOLD_MS) 0f else (t - REST_HOLD_MS).toFloat() / REST_FADE_MS
    return RestPhase(fade, 1f + (REST_ZOOM_TO - 1f) * held / REST_HOLD_MS)
}

const val REST_DRIFT_LOOP_MS = 20 * 60_000L
const val REST_DRIFT_X_DP = 24f
const val REST_DRIFT_Y_DP = 16f

/**
 * FR-9 (OLED) — the caption-and-clock band's offset in dp, a closed figure-eight over 20 minutes: at most ±24 across and
 * ±16 up and down, back at the start after the loop, and slower than 1 px per 2 s at 1 dp = 2 px.
 */
fun restDrift(elapsedMs: Long): Pair<Float, Float> {
    val a = 2.0 * PI * (elapsedMs % REST_DRIFT_LOOP_MS) / REST_DRIFT_LOOP_MS
    return Pair((REST_DRIFT_X_DP * sin(a)).toFloat(), (REST_DRIFT_Y_DP * sin(2 * a)).toFloat())
}

/** FR-9 — the hint's alpha: full for 5 s, then gone over 1 s. */
fun restHintAlpha(elapsedMs: Long): Float = when {
    elapsedMs <= REST_HINT_MS -> 1f
    elapsedMs >= REST_HINT_MS + REST_HINT_FADE_MS -> 0f
    else -> 1f - (elapsedMs - REST_HINT_MS).toFloat() / REST_HINT_FADE_MS
}

/** The time as the TV's own setting writes it: `21:05`, or `9:05 PM`. */
fun restTimeText(hour: Int, minute: Int, use24h: Boolean): String {
    val mm = minute.toString().padStart(2, '0')
    if (use24h) return "${hour.toString().padStart(2, '0')}:$mm"
    val h12 = if (hour % 12 == 0) 12 else hour % 12
    return "$h12:$mm ${if (hour < 12) "AM" else "PM"}"
}

/**
 * FR-8 — the first key while the face is up only takes the face down. [consume] is asked for each key event, before the
 * idle clock sees it: it is true for the key that finds the face up, and for the rest of that same press (repeats and
 * the release), so nothing of it reaches the page. Volume and mute keys are Android's and are never consumed.
 */
class RestKeyGate {
    private var swallowing: Int? = null

    fun consume(state: IdleState, keyCode: Int, isDown: Boolean, isVolume: Boolean): Boolean {
        if (isVolume) return false
        if (state != IdleState.Awake) {
            swallowing = if (isDown) keyCode else null
            return true
        }
        val s = swallowing ?: return false
        if (s != keyCode) return false
        if (!isDown) swallowing = null
        return true
    }
}
