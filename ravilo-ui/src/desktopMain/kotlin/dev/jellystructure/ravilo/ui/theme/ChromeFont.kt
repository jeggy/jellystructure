package dev.jellystructure.ravilo.ui.theme

/**
 * DEB-9791 (R337, FR-R337-5, Q9) — which family the Linux chrome is set in, as one pure decision. The portal's answers
 * come in as the GVariant text they were printed with, and [isInstalled] is fontconfig's yes or no for a name.
 *
 * The order: GNOME's `org.gnome.desktop.interface font-name` (`'Adwaita Sans 11'`), then KDE's
 * `org.kde.kdeglobals.General font` (`'Noto Sans,10,-1,5,400,0,0,0,0,0,0,0,0,0,0,1'`, its first comma-separated field).
 * On Plasma (`XDG_CURRENT_DESKTOP` contains `KDE`) an absent KDE key means the viewer never changed it, so the family is
 * Plasma's default, Noto Sans. The first of those that is installed wins; none installed is null, which the caller
 * turns into Sora — never fontconfig's generic `sans-serif`, which is DejaVu Sans inside the Flatpak runtime.
 */
internal fun chromeFontFamily(gnomeFont: String?, kdeFont: String?, currentDesktop: String?, isInstalled: (String) -> Boolean): String? {
    val onKde = currentDesktop?.split(':')?.any { it.equals("KDE", ignoreCase = true) } == true
    return listOfNotNull(
        gnomeFamily(gnomeFont),
        kdeFamily(kdeFont) ?: if (onKde) PLASMA_DEFAULT_FONT else null,
    ).firstOrNull(isInstalled)
}

internal const val PLASMA_DEFAULT_FONT = "Noto Sans"

private fun quoted(text: String?): String? = text?.let { Regex("'([^']+)'").find(it)?.groupValues?.get(1) }

/** `Adwaita Sans 11` ⇒ `Adwaita Sans`: the trailing size is dropped. */
internal fun gnomeFamily(text: String?): String? = quoted(text)?.trim()?.split(' ')
    ?.let { parts -> if (parts.size > 1 && parts.last().toDoubleOrNull() != null) parts.dropLast(1) else parts }
    ?.joinToString(" ")?.ifBlank { null }

/** `Noto Sans,10,-1,5,400,…` ⇒ `Noto Sans`: the first comma-separated field of Qt's font string, Qt 5 and Qt 6 alike. */
internal fun kdeFamily(text: String?): String? = quoted(text)?.substringBefore(',')?.trim()?.ifBlank { null }
