@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ravilo.ui.screens

private fun jsGetSnapshot(key: String): String? = js("localStorage.getItem(key)")
private fun jsSetSnapshot(key: String, value: String): Unit = js("localStorage.setItem(key, value)")
private fun jsRemoveSnapshot(key: String): Unit = js("localStorage.removeItem(key)")

actual object HomeSnapshotCache {
    // DEB-9824 — the cold start's second read of the same profile is the first one's copy, not the storage again.
    private val coldStart = ColdStartRead<HomeSnapshot>()

    actual fun load(userId: String): HomeSnapshot? {
        val snapshot = coldStart.read(userId, ::stored) ?: return null
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        return snapshot.takeIf { isSnapshotFresh(it, now) }
    }

    private fun stored(userId: String): HomeSnapshot? {
        val raw = jsGetSnapshot("ravilo_home_snapshot_$userId") ?: return null
        return runCatching { homeSnapshotJson.decodeFromString<HomeSnapshot>(raw) }.getOrNull()
    }

    actual fun save(userId: String, snapshot: HomeSnapshot) {
        coldStart.written()
        val json = runCatching { encodeTrimmed(snapshot, { homeSnapshotJson.encodeToString(it) }, { println("Ravilo: home snapshot: $it") }) }.getOrNull()
        if (json == null) {
            jsRemoveSnapshot("ravilo_home_snapshot_$userId")
            return
        }
        jsSetSnapshot("ravilo_home_snapshot_$userId", json)
    }

    actual fun clear(userId: String) {
        coldStart.written()
        jsRemoveSnapshot("ravilo_home_snapshot_$userId")
    }
}
