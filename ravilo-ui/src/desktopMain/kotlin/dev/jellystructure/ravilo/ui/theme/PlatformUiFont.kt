package dev.jellystructure.ravilo.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import dev.jellystructure.ravilo.ui.desktop.DesktopPaths
import dev.jellystructure.ravilo.ui.desktop.LinuxPortal
import org.jetbrains.skia.FontMgr

/**
 * R337 (FR-R337-5, Q9, dev review 13) — macOS's system UI font, or the Linux desktop's interface font read through the
 * Settings portal: GNOME's, then KDE's ([chromeFontFamily]; the Flatpak's runtime ships neither Adwaita Sans nor Noto Sans,
 * and fontconfig inside the sandbox sees the host's fonts). A name is used only if fontconfig has that family installed.
 * Otherwise null — [SystemUiFont] falls back to Sora, never to fontconfig's `sans-serif` (DejaVu Sans in the Flatpak, DEB-9791).
 */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
actual val platformUiFontFamily: FontFamily? by lazy {
    val name = if (DesktopPaths.isMac) ".AppleSystemUIFont" else chromeFontFamily(
        gnomeFont = LinuxPortal.interfaceFontSetting(),
        kdeFont = LinuxPortal.kdeFontSetting(),
        currentDesktop = System.getenv("XDG_CURRENT_DESKTOP"),
        isInstalled = { runCatching { FontMgr.default.matchFamily(it).count() > 0 }.getOrDefault(false) },
    )
    if (name == null) null else runCatching {
        FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { SystemFont(name, it) })
    }.getOrNull()
}
