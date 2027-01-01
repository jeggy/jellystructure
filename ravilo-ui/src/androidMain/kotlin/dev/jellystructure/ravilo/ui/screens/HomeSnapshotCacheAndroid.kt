package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.RaviloAppContext
import java.io.File

private fun snapshotFile(userId: String): File =
    File(RaviloAppContext.get().filesDir, "home_snapshot_$userId.json")

actual object HomeSnapshotCache {
    // DEB-9824 — the cold start's second read of the same profile is the first one's copy, not the file again.
    private val coldStart = ColdStartRead<HomeSnapshot>()

    actual fun load(userId: String): HomeSnapshot? {
        val snapshot = coldStart.read(userId, ::stored) ?: return null
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        return snapshot.takeIf {
            isSnapshotFresh(it, now).also { fresh -> if (!fresh) android.util.Log.w("HomeSnapshot", "stale ${(now - it.savedAtEpochMs) / 60_000} min") }
        }
    }

    private fun stored(userId: String): HomeSnapshot? {
        val file = snapshotFile(userId)
        if (!file.exists()) {
            android.util.Log.w("HomeSnapshot", "absent")
            return null
        }
        return runCatching { homeSnapshotJson.decodeFromString<HomeSnapshot>(file.readText()) }
            .onFailure { android.util.Log.w("HomeSnapshot", "undecodable") }.getOrNull()
    }

    // DEB-5839 (FR-5) — the encode and the write run on a background coroutine; a newer save replaces a pending one.
    private val writer = LatestWinsWriter<String, HomeSnapshot> { userId, snapshot ->
        if (snapshot == null) snapshotFile(userId).delete() else writeNow(userId, snapshot)
    }

    actual fun save(userId: String, snapshot: HomeSnapshot) {
        coldStart.written()
        writer.submit(userId, snapshot)
    }

    private fun writeNow(userId: String, snapshot: HomeSnapshot) {
        val file = snapshotFile(userId)
        val json = runCatching { encodeTrimmed(snapshot, { homeSnapshotJson.encodeToString(it) }, { android.util.Log.w("HomeSnapshot", it) }) }.getOrNull()
        if (json == null) {
            file.delete()
            return
        }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        // Write-then-rename: an atomic overwrite, never a partially-written file left behind by a
        // crash mid-write.
        runCatching {
            tmp.writeText(json)
            tmp.renameTo(file)
        }
    }

    actual fun clear(userId: String) {
        coldStart.written()
        writer.submit(userId, null)
    }
}
