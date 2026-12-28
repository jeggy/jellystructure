package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.DesktopApp

/** DEB-11098 — the desktop's own preferences file. */
actual object TimelinePrefs {
    private fun key(id: String) = "timeline.view.$id"
    actual fun get(collectionId: String): String? = runCatching { DesktopApp.prefs.get(key(collectionId)) }.getOrNull()
    actual fun set(collectionId: String, value: String?) { runCatching { DesktopApp.prefs.put(key(collectionId), value) } }
}
