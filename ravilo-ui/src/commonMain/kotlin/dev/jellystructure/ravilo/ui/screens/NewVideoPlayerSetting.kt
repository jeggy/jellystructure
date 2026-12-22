package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
 * FR-1 — where the new chrome exists. Today the TV only (DEB-10068, piece 1 of 5): the phone held sideways and the desktop and web follow in
 * piece 5, and until then a switch there would change nothing a viewer sees, so Settings does not draw it there either.
 */
internal fun calmChromeAvailable(handset: Boolean, family: LayoutFamily): Boolean = !handset && family == LayoutFamily.TV

/**
 * FR-1 — which chrome a play opens with. Read once, **at the start of a play**: a player already open keeps the chrome it opened with, so a
 * change in Settings takes effect at the next play. Off draws the shipped player, unchanged.
 */
internal fun calmChromeFor(settingOn: Boolean, handset: Boolean, family: LayoutFamily): Boolean = settingOn && calmChromeAvailable(handset, family)

/** FR-1 — the screen's one read of the setting: at the start of the play, kept for its life. */
@Composable
internal fun rememberCalmTv(handset: Boolean): Boolean {
    val family = LocalLayoutFamily.current
    return remember { calmChromeFor(NewVideoPlayer.setting.enabled, handset, family) }
}
