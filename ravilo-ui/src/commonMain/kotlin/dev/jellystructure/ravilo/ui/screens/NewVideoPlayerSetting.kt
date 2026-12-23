package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.music.MusicDeviceStore
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LayoutFamily

/**
 * DEB-10068 (DEB-9778 FR-1) — *New video player · Experimental*: one switch, **on the device**, off until turned on.
 *
 * It is kept the way [dev.jellystructure.ravilo.ui.music.ListeningMode] is: in the device store, never in the viewer's server settings, so it
 * does not follow a viewer to another device. A sign-out leaves it alone (it is the device's, not the viewer's). A store that throws reads as off.
 *
 * Over a plain key-value pair so a test can hold the store: [NewVideoPlayer] is the one wired to the device.
 */
internal class NewVideoPlayerSetting(private val get: (String) -> String?, private val put: (String, String?) -> Unit) {
    var enabled: Boolean
        get() = runCatching { get(KEY) }.getOrNull() == ON
        set(on) { runCatching { put(KEY, if (on) ON else null) } }

    companion object {
        const val KEY = "new_video_player"
        private const val ON = "1"
    }
}

internal object NewVideoPlayer {
    val setting = NewVideoPlayerSetting({ k -> MusicDeviceStore.get(k) }, { k, v -> MusicDeviceStore.put(k, v) })
}

/**
 * FR-1 — which surface a play draws on: the phone's player (`handset`), the TV, and every other window — Ravilo Web, the Mac and Linux, at any width — the desktop's.
 * There is no client of this spec the new chrome does not exist on, so the setting shows everywhere and a surface is always found.
 */
internal fun calmSurfaceFor(handset: Boolean, family: LayoutFamily, tvPlatform: Boolean = isTvPlatform): CalmSurface = when {
    handset -> CalmSurface.PHONE
    // Ravilo Web is in LayoutFamily.TV at a wide window (it is not a desktop platform) but is never a TV: it draws the desktop's chrome.
    family == LayoutFamily.TV && tvPlatform -> CalmSurface.TV
    else -> CalmSurface.DESKTOP
}

/**
 * FR-1 — which chrome a play opens with. Read once, **at the start of a play**: a player already open keeps the chrome it opened with, so a
 * change in Settings takes effect at the next play. Off draws the shipped player, unchanged; on, the surface of [calmSurfaceFor].
 */
internal fun calmChromeFor(settingOn: Boolean, handset: Boolean, family: LayoutFamily, tvPlatform: Boolean = isTvPlatform): CalmSurface? =
    if (settingOn) calmSurfaceFor(handset, family, tvPlatform) else null

/** FR-1 — the screen's one read of the setting: at the start of the play, kept for its life. Null draws today's player. */
@Composable
internal fun rememberCalmSurface(handset: Boolean): CalmSurface? {
    val family = LocalLayoutFamily.current
    return remember { calmChromeFor(NewVideoPlayer.setting.enabled, handset, family) }
}
