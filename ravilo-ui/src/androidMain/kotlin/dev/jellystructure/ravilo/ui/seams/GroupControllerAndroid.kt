package dev.jellystructure.ravilo.ui.seams

import android.media.MediaRoute2Info
import android.media.MediaRouter2
import android.os.Build
import androidx.annotation.RequiresApi
import dev.jellystructure.ravilo.ui.RaviloAppContext
import dev.jellystructure.shared.tv.SessionRoom

/**
 * R371 (review item 2) — Android 11+: the framework's `MediaRouter2.RoutingController` for this app's Cast session (the
 * one androidx creates when media transfer is on). `getSelectableRoutes()` is the *Add a speaker…* list,
 * `selectRoute` / `deselectRoute` add and remove a room — no new LOAD, the receiver moves onto the group alive (R355's
 * effect). A member's level is set on its own speaker over CASTV2 (DEB-1959). Below Android 11 there is none: the app goes through the server.
 *
 * Routes are matched to a Cast device id by the id's tail (the Cast route provider ends a route id with the device's
 * id) or else by name — only a device session on the speakers can confirm which (the build notes say so).
 */
@RequiresApi(Build.VERSION_CODES.R)
private class MediaRouter2GroupController : GroupController {
    private val router: MediaRouter2 get() = MediaRouter2.getInstance(RaviloAppContext.get())

    /** The Cast session's controller: the newest that is not the system's own (local speaker / Bluetooth). */
    private fun controller(): MediaRouter2.RoutingController? =
        runCatching { router.controllers.lastOrNull { !it.isReleased && it != router.systemController } }.getOrNull()

    private fun keyOf(r: MediaRoute2Info): String = r.id.substringAfterLast(':')

    /** What the route itself reports, 0–100; null for a fixed-volume route. */
    private fun routeLevel(r: MediaRoute2Info): Int? {
        val max = r.volumeMax.coerceAtLeast(1)
        return if (r.volumeHandling == MediaRoute2Info.PLAYBACK_VOLUME_FIXED) null else (r.volume * 100 / max).coerceIn(0, 100)
    }

    private fun room(r: MediaRoute2Info): SessionRoom {
        val level = routeLevel(r)
        // DEB-8110 — the speaker's own answer to the last write, not the level that was asked for (see [RoomLevelOverlay]).
        val shown = CastRoomVolume.answered.level(keyOf(r), level)
        return SessionRoom(castDeviceId = keyOf(r), name = r.name.toString(), volume = shown, muted = shown == 0)
    }

    private fun find(list: List<MediaRoute2Info>, castDeviceId: String): MediaRoute2Info? =
        list.firstOrNull { keyOf(it) == castDeviceId || it.id.endsWith(castDeviceId) } ?: list.firstOrNull { it.name.toString() == castDeviceId }

    /** A display (it plays video): never offered as a room — selecting a Nest Hub launched the Default Media Receiver on
     *  it, grouped nothing and lost the session's link (the Pixel 9 Pro, 2026-10-05). Speakers group with speakers. */
    private fun speaker(r: MediaRoute2Info): Boolean = MediaRoute2Info.FEATURE_REMOTE_VIDEO_PLAYBACK !in r.features

    /** R372 audit (bug 15) — every caller is on the main thread (LaunchedEffect); MediaRouter2 is thread-safe, the
     *  androidx MediaRouter is not: said loudly if that ever changes. */
    private fun offMain(op: String) { if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) sessionLog("R371: $op called off the main thread") }

    override fun members(): List<SessionRoom> = controller()?.selectedRoutes.orEmpty().map(::room)
    override fun selectable(): List<SessionRoom> = controller()?.selectableRoutes.orEmpty().filter(::speaker).map(::room)

    override fun add(castDeviceId: String): Boolean {
        offMain("add")
        val c = controller()
        if (c == null) { sessionLog("R371: add $castDeviceId — no routing controller for the Cast session (controllers: ${runCatching { router.controllers.size }.getOrNull()})"); return false }
        val r = find(c.selectableRoutes, castDeviceId)
        if (r == null) { sessionLog("R371: add $castDeviceId — not selectable (selectable: ${c.selectableRoutes.joinToString { "${it.name}/${keyOf(it)}" }})"); return false }
        if (!speaker(r)) { sessionLog("R371: add ${r.name} — a display, not added"); return false }
        val ok = runCatching { c.selectRoute(r) }.onFailure { sessionLog("R371: selectRoute(${r.name}) failed: ${it.message}") }.isSuccess
        sessionLog("R371: add ${r.name} → ${if (ok) "selected" else "failed"}")
        return ok
    }

    override fun remove(castDeviceId: String): Boolean {
        val c = controller() ?: return false.also { sessionLog("R371: remove $castDeviceId — no routing controller") }
        val r = find(c.deselectableRoutes, castDeviceId) ?: return false.also { sessionLog("R371: remove $castDeviceId — not deselectable") }
        val ok = runCatching { c.deselectRoute(r) }.isSuccess
        sessionLog("R371: remove ${r.name} → ${if (ok) "deselected" else "failed"}")
        return ok
    }

    override fun releaseLeftover(): List<String> {
        val left = runCatching { router.controllers.filter { !it.isReleased && it != router.systemController } }.getOrDefault(emptyList())
        return left.map { c ->
            val names = c.selectedRoutes.joinToString { it.name.toString() }
            runCatching { c.release() }.onFailure { sessionLog("R371: releasing the routing session to $names failed: ${it.message}") }
            names
        }
    }

    /** DEB-1959 — `MediaRouter2.setRouteVolume` throws on this app's own router; the speaker is told over CASTV2 ([CastRoomVolume]). */
    override suspend fun setRoomVolume(castDeviceId: String, percent: Int): Boolean {
        val c = controller() ?: return false.also { sessionLog("R371: room $castDeviceId level $percent — no routing controller for the Cast session") }
        val r = find(c.selectedRoutes, castDeviceId)
            ?: return false.also { sessionLog("R371: room $castDeviceId level $percent — not a member (members: ${c.selectedRoutes.joinToString { "${it.name}/${keyOf(it)}" }})") }
        return CastRoomVolume.set(keyOf(r), r.name.toString(), percent) { c.selectedRoutes.firstOrNull { keyOf(it) == keyOf(r) }?.let { routeLevel(it) } }
    }
}

actual fun platformGroupController(): GroupController? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) MediaRouter2GroupController() else null   // owner decision 3: below 11 → the relay

/** R370–R372 — the sessions log: logcat tag `RaviloSessions` (cast starts, relays, room ops, the remote's state). */
actual fun sessionLog(message: String) { runCatching { android.util.Log.i("RaviloSessions", message) } }   // a plain JVM unit test has no Log
