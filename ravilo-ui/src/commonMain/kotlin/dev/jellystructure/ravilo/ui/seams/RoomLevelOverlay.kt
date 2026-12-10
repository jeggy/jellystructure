package dev.jellystructure.ravilo.ui.seams

/**
 * DEB-8110 (FR-R371-4, one-remote FR-11.5) — what a room's speaker said it has, held over what the route reports.
 *
 * A room's level is written to its speaker over CASTV2 (DEB-1959), and the speaker rounds to its own steps: `SET_VOLUME 0.16
 * → device says 0.29`. The route's volume does not follow that write, so the page drew the level it had asked for. The
 * speaker's answer is the level the room has: it is held until the route reports something other than what it said when the
 * answer came in (or the request), because then the room moved on its own and the route is the fresher read.
 * Plain Kotlin, main thread only.
 */
class RoomLevelOverlay {
    private class Held(val answered: Int, val routeThen: Int?, val requested: Int)
    private val held = HashMap<String, Held>()

    /** The speaker answered [answered] to a write of [requested]; [routeNow] is what the route read right then. */
    fun record(castDeviceId: String, requested: Int, answered: Int, routeNow: Int?) {
        held[castDeviceId] = Held(answered.coerceIn(0, 100), routeNow, requested.coerceIn(0, 100))
    }

    /** The level to draw for a room whose route reports [route]. */
    fun level(castDeviceId: String, route: Int?): Int? {
        val h = held[castDeviceId] ?: return route
        if (route == h.routeThen || route == h.requested || route == h.answered) return h.answered
        held.remove(castDeviceId)
        return route
    }

    fun forget(castDeviceId: String) { held.remove(castDeviceId) }
}
