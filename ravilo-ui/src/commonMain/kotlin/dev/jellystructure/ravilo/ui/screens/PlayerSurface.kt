package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.music.MusicDeviceStore
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LayoutFamily

/**
 * DEB-11092 (DEB-9778 FR-19) — the device-store keys the video player's switches once used. v1.88 shipped *Old video player* (`old_video_player`, FR-18)
 * for one release and v1.89 removes it; the experiment's own `new_video_player` went in v1.88 (FR-17). Neither is read any more, and the app's first start
 * takes both out of the store, so a device that had the fallback on plays in the new player at its first play and carries no trace of the switch. A
 * viewer who skipped v1.88 (the experiment key still there) is cleaned the same way. A store that throws is left alone.
 */
internal val RETIRED_VIDEO_PLAYER_KEYS = listOf("new_video_player", "old_video_player")

internal fun forgetRetiredVideoPlayerKeys(put: (String, String?) -> Unit = { k, v -> MusicDeviceStore.put(k, v) }) {
    for (key in RETIRED_VIDEO_PLAYER_KEYS) runCatching { put(key, null) }
}

/**
 * FR-17 — which surface a play draws on: the phone's player (`handset`), the TV, and every other window — Ravilo Web, the Mac and Linux, at any width — the desktop's.
 * There is no client of this spec the new chrome does not exist on, so a surface is always found.
 */
internal fun calmSurfaceFor(handset: Boolean, family: LayoutFamily, tvPlatform: Boolean): CalmSurface = when {
    handset -> CalmSurface.PHONE
    // Ravilo Web is in LayoutFamily.TV at a wide window (it is not a desktop platform) but is never a TV: it draws the desktop's chrome.
    family == LayoutFamily.TV && tvPlatform -> CalmSurface.TV
    else -> CalmSurface.DESKTOP
}

/** FR-17 — the screen's one read of its surface: at the start of the play, kept for its life. */
@Composable
internal fun rememberCalmSurface(handset: Boolean): CalmSurface {
    val family = LocalLayoutFamily.current
    return remember { calmSurfaceFor(handset, family, isTvPlatform) }
}
