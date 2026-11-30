package dev.jellystructure.media

import dev.jellystructure.model.MediaItem

/**
 * DEB-6462 (FR-4) — the [MediaItem.ageSetHere] equivalent of [preserveNewestFirst], applied at both store write choke
 * points. A TMDB re-sync, a rescan, a re-pull, a Jellyfin re-import and a webhook ingest all rewrite `certifications`
 * from a freshly built item whose `ageSetHere` is at its `null` default (an operator's age is never something a scan
 * discovers); without this guard the next one would drop it. Same shape as phase 191's metadata-language guard.
 *
 * Only ever carries the value forward. The age-rating routes (set, clear) write with `respectAgeSetHere = false`, and
 * deleting the title removes it with the row.
 */
internal fun preserveAgeSetHere(fresh: MediaItem, existing: MediaItem?): MediaItem {
    val stored = existing?.ageSetHere ?: return fresh
    return fresh.copy(ageSetHere = stored)
}
