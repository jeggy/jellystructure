package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.RaviloAppContext

/** DEB-11098 — its own SharedPreferences file, so signing out (which clears `ravilo_sessions`) keeps it. */
actual object TimelinePrefs {
    private const val PREFS = "ravilo_timeline"
    private val prefs get() = RaviloAppContext.get().getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    actual fun get(collectionId: String): String? = runCatching { prefs.getString(collectionId, null) }.getOrNull()
    actual fun set(collectionId: String, value: String?) {
        runCatching { val e = prefs.edit(); if (value == null) e.remove(collectionId) else e.putString(collectionId, value); e.apply() }
    }
}
