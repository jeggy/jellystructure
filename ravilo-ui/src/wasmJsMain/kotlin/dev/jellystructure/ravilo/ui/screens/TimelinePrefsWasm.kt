@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ravilo.ui.screens

// Wasm-safe helpers: every js() call has to be a top-level function (the MultiTokenStoreWasm rule).
private fun timelineLsGet(key: String): String? = js("localStorage.getItem(key)")
private fun timelineLsSet(key: String, value: String): Unit = js("localStorage.setItem(key, value)")
private fun timelineLsRemove(key: String): Unit = js("localStorage.removeItem(key)")

/** DEB-11098 — localStorage; private browsing makes it throw, and a forgotten choice only means the admin's default. */
actual object TimelinePrefs {
    private fun key(id: String) = "ravilo.timeline.view.$id"
    actual fun get(collectionId: String): String? = runCatching { timelineLsGet(key(collectionId)) }.getOrNull()
    actual fun set(collectionId: String, value: String?) {
        runCatching { if (value == null) timelineLsRemove(key(collectionId)) else timelineLsSet(key(collectionId), value) }
    }
}
