package dev.jellystructure.autofetch

import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind

/**
 * DEB-10231 (R346 FR-R346-8) — the stored series a file Auto-fetch has placed sits under, which is the one the single-title ingest runs on.
 * The placed file has no episode row yet, so it is found by its folder, not by its own path. The longest series folder wins, and a sibling folder
 * that only shares a name prefix is not a parent.
 */
object PlacedFileSeries {
    fun of(filePath: String, stored: List<MediaItem>): MediaItem? =
        stored.filter { it.kind == MediaKind.TV_SHOW && it.path.isNotBlank() && filePath.startsWith(it.path.trimEnd('/') + "/") }
            .maxByOrNull { it.path.trimEnd('/').length }
}
