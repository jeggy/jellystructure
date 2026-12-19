package dev.jellystructure.ravilo.ui.seams

/**
 * DEB-8110 (FR-R371-4, one-remote FR-11.5) — what a room's speaker said it has, held over what the route reports.
 *
 * A room's level is written to its speaker over CASTV2 (DEB-1959), and the speaker rounds to its own steps: `SET_VOLUME 0.16
 * → device says 0.29`. The route's volume does not follow that write, so the page drew the level it had asked for. The
 * speaker's answer is the level the room has: it is held until the route reports something it has not shown around the
 * write, because then the room moved on its own and the route is the fresher read.
 *
 * DEB-9270 (restores FR-R371-5, *a room's mute sets the level to 0*) — "around the write" is every level the route showed
 * before it ([routeBefore]) and right after it, not only the one read after. A route that never follows the write keeps
 * its old level or flickers through another one, and it settled back on the old level some 40 s later: a muted room was
 * drawn at its stale 4 % with the speaker silent, and its button offered *mute* again.
 * Plain Kotlin, main thread only.
 */
class RoomLevelOverlay {
    private class Held(val answered: Int, val stale: Set<Int>)
    private val held = HashMap<String, Held>()

    /**
     * The speaker answered [answered] to a write of [requested]; [routeBefore] is what the route read when the write began
     * and [routeNow] what it read right after.
     */
    fun record(castDeviceId: String, requested: Int, answered: Int, routeNow: Int?, routeBefore: Int? = null) {
        val a = answered.coerceIn(0, 100)
        held[castDeviceId] = Held(a, setOfNotNull(routeNow, routeBefore, requested.coerceIn(0, 100), a))
    }

    /** The level to draw for a room whose route reports [route]. */
    fun level(castDeviceId: String, route: Int?): Int? {
        val h = held[castDeviceId] ?: return route
        if (route in h.stale) return h.answered
        held.remove(castDeviceId)
        sessionLog("R371: room $castDeviceId — route reports $route, not around the write (${h.stale.sorted()}); the held ${h.answered} is dropped")
        return route
    }

    fun forget(castDeviceId: String) { held.remove(castDeviceId) }
}
