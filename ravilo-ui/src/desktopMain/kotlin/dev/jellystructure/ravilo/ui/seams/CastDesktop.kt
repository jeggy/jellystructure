package dev.jellystructure.ravilo.ui.seams

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.jellystructure.ravilo.ui.desktop.CastAvailability
import dev.jellystructure.ravilo.ui.desktop.CAST_REASK_PERIOD_MS
import dev.jellystructure.ravilo.ui.desktop.CastDiscovery
import dev.jellystructure.ravilo.ui.desktop.CastSenderDesktop
import dev.jellystructure.ravilo.ui.desktop.DesktopPaths
import dev.jellystructure.ravilo.ui.desktop.keepAsking
import dev.jellystructure.shared.tv.TvApiClient

/**
 * R330 (FR-R330-3) — the Mac's own Chromecast sender beside the screen sender (R265), exactly as on the phone:
 * `ActiveCastSender` keeps at most one linked. Also sets what the sheet says that is the Mac's own: *Play on this
 * Mac* (open question 2) and the way to Local Network access (FR-R330-8).
 */
@Composable
actual fun rememberCastSender(api: TvApiClient): ActiveCastSender {
    remember {
        // R337 — "this Mac" only on a Mac; Linux said it too until R337 (dev review 14).
        CastPlatform.playHereKey = if (DesktopPaths.isMac) "cast.play_here_mac" else "cast.play_here_desk"
        // R385 — the way to the Local Network pane is `MacInstall`'s now (it is wanted at sign-in too, long before
        // this). Idempotent, and asked here as well so a sender never finds the seam unset.
        dev.jellystructure.ravilo.ui.desktop.MacInstall.install()
    }
    val screen = remember(api) { ScreenSender(api) }
    return remember(screen) { ActiveCastSender(chromecast = CastSenderDesktop, screen = screen) }
}

/**
 * R330 (FR-R330-2) — the devices that answer for [appId]: browsed only while [discovering] (on screen, R293), each
 * asked once whether our app can run there (D2) and listed only then. The kind comes from the record's capability
 * bits; *busy* is the app another sender left running, never our own.
 */
@Composable
actual fun rememberCastRoutes(appId: String?, discovering: Boolean): List<CastRoute> {
    val active = appId != null && discovering
    DisposableEffect(active) {
        if (active) CastDiscovery.acquire()
        onDispose { if (active) CastDiscovery.release() }
    }
    val devices by CastDiscovery.devices.collectAsState()
    val answered by CastAvailability.changed.collectAsState()
    val connectedId by CastSenderDesktop.connectedDeviceId.collectAsState()
    // FR-R330-2a: a device that gave no answer is asked again while the sheet is open, not only when the list changes.
    LaunchedEffect(devices, active, appId) {
        if (active && appId != null) keepAsking(CAST_REASK_PERIOD_MS, { devices }) { CastAvailability.ask(it, appId) }
    }
    if (appId == null) return emptyList()
    return remember(devices, answered, connectedId, appId) {
        devices.filter { CastAvailability.known(it, appId) == true }.map { d ->
            CastRoute(
                id = d.id, name = d.name, selected = d.id == connectedId,
                select = { CastSenderDesktop.connect(d) },
                kind = d.kind,
                busyWith = d.runningApp?.takeIf { d.id != connectedId && it != CastAvailability.ourDisplayName },
            )
        }
    }
}
