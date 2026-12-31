package dev.jellystructure.media

import dev.jellystructure.log.Logger
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind

/**
 * DEB-11755 (a-title-shows-its-extras FR-2, amended 2026-12-31) — titles whose extras were never read, from OUTSIDE a run's freshness-filtered
 * working set: the scheduled scan leaves a title that is not due for a recheck out of the run, so [Scanner.scanItem] never read its extras.
 * At most [PER_RUN] a run, the longest-unscanned first.
 */
object ExtrasBackfill {
    const val PER_RUN = 300

    data class Batch(val items: List<MediaItem>, val remaining: Int)

    private val READABLE = setOf(MediaKind.MOVIE, MediaKind.MUSIC_VIDEO, MediaKind.HOME_VIDEO, MediaKind.TV_SHOW)

    /** [libraryJellyfinId] null is every library. A title Jellyfin no longer lists has nothing to read. */
    fun pick(all: List<MediaItem>, libraryJellyfinId: String? = null, limit: Int = PER_RUN): Batch {
        val candidates = all.filter {
            it.extras == null && it.jellyfinId != null && !it.missingFromSource && it.kind in READABLE &&
                (libraryJellyfinId == null || it.libraryId == libraryJellyfinId)
        }.sortedBy { it.scannedAt }
        val batch = candidates.take(limit)
        return Batch(batch, candidates.size - batch.size)
    }

    /** Reads each picked title and writes its extras and nothing else. Returns how many were written. */
    suspend fun run(store: MediaStore, scanner: Scanner, libraryJellyfinId: String?, cancelled: () -> Boolean = { false }): Int {
        val batch = pick(store.allItems(), libraryJellyfinId)
        var written = 0
        for (picked in batch.items) {
            if (cancelled()) break
            val extras = scanner.readExtras(picked) ?: continue
            // Read the row again: the Jellyfin read was slow enough for another writer to have changed it, and only the extras are ours to write.
            val current = store.get(picked.id) ?: continue
            if (current.extras != null) continue
            store.updateOne(current.copy(extras = extras))
            written++
        }
        if (batch.items.isNotEmpty()) {
            Logger.info("extras: read $written of ${batch.items.size} unread title(s), ${batch.remaining} left for the next run", "scan")
        }
        return written
    }
}
