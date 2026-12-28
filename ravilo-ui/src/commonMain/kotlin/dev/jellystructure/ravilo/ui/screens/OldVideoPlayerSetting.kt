package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.music.MusicDeviceStore
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LayoutFamily

/**
 * DEB-11091 (DEB-9778 FR-18) — *Old video player*: one switch, **on the device**, off until turned on. v1.88's only fallback; v1.89 deletes it (FR-19).
 *
 * It is kept the way [dev.jellystructure.ravilo.ui.music.ListeningMode] is: in the device store, never in the viewer's server settings, so it
 * does not follow a viewer to another device. A sign-out leaves it alone (it is the device's, not the viewer's). A store that throws reads as off.
 * The key is new on purpose: no device carries the experiment's `new_video_player` value into it.
 *
 * Over a plain key-value pair so a test can hold the store: [OldVideoPlayer] is the one wired to the device.
 */
internal class OldVideoPlayerSetting(private val get: (String) -> String?, private val put: (String, String?) -> Unit) {
    var enabled: Boolean
        get() = runCatching { get(KEY) }.getOrNull() == ON
        set(on) { runCatching { put(KEY, if (on) ON else null) } }

    /** FR-17 — v1.88 no longer reads `new_video_player`; the first start removes it from the store. */
    fun forgetExperimentKey() { runCatching { put(EXPERIMENT_KEY, null) } }

    companion object {
        const val KEY = "old_video_player"
        const val EXPERIMENT_KEY = "new_video_player"
        private const val ON = "1"
    }
}

internal object OldVideoPlayer {
    val setting = OldVideoPlayerSetting({ k -> MusicDeviceStore.get(k) }, { k, v -> MusicDeviceStore.put(k, v) })
}

/** FR-17 — the app's first start in v1.88 removes the experiment's key from the device store (idempotent; a store that throws is left alone). */
internal fun forgetNewVideoPlayerExperiment() = OldVideoPlayer.setting.forgetExperimentKey()

/**
 * FR-17 — which surface a play draws on: the phone's player (`handset`), the TV, and every other window — Ravilo Web, the Mac and Linux, at any width — the desktop's.
 * There is no client of this spec the new chrome does not exist on, so the setting shows everywhere and a surface is always found.
 */
internal fun calmSurfaceFor(handset: Boolean, family: LayoutFamily, tvPlatform: Boolean): CalmSurface = when {
    handset -> CalmSurface.PHONE
    // Ravilo Web is in LayoutFamily.TV at a wide window (it is not a desktop platform) but is never a TV: it draws the desktop's chrome.
    family == LayoutFamily.TV && tvPlatform -> CalmSurface.TV
    else -> CalmSurface.DESKTOP
}

/**
 * FR-17 — which chrome a play opens with. Read once, **at the start of a play**: a player already open keeps the chrome it opened with, so a
 * change in Settings takes effect at the next play. Off (the default) draws the surface of [calmSurfaceFor]; FR-18's *Old video player* draws the shipped player.
 */
internal fun calmChromeFor(oldPlayerOn: Boolean, handset: Boolean, family: LayoutFamily, tvPlatform: Boolean): CalmSurface? =
    if (oldPlayerOn) null else calmSurfaceFor(handset, family, tvPlatform)

/** FR-17 — the screen's one read of the fallback switch: at the start of the play, kept for its life. Null draws the shipped player. */
@Composable
internal fun rememberCalmSurface(handset: Boolean): CalmSurface? {
    val family = LocalLayoutFamily.current
    return remember { calmChromeFor(OldVideoPlayer.setting.enabled, handset, family, isTvPlatform) }
}
