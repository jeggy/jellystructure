package dev.jellystructure.ravilo.ui.screens

/**
 * DEB-11098 (DEB-11072 FR-6) — the viewer's Order and Group for one Timeline collection, kept on this device, keyed by collection id.
 * Written only once the viewer has changed one of them, so a viewer who never does follows the admin's default, later changes included.
 * Its own storage, apart from the session store, so a sign-out does not reset it. `null` = never chosen here.
 */
expect object TimelinePrefs {
    fun get(collectionId: String): String?
    fun set(collectionId: String, value: String?)
}
