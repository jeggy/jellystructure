package dev.jellystructure.media

import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.model.MediaItem

/**
 * DEB-9433 (FR-1, FR-3) — the one place that reads a library's "No TMDB or Bazarr matching" switch. A library is *kept out of matching*
 * when its mapping says `no_match = true` or its Jellyfin `collection_type` is `homevideos` (whose items are all home videos anyway).
 *
 * The scan ([Scanner.scanItem]) is what turns a kept-out library's items into `HOME_VIDEO` rows; the paths that act on rows already stored
 * ask [keptOut] too, so a row stored as a film before the switch went on is left alone until the next scan replaces it.
 */
object LibraryMatching {
    fun keptOut(lib: LibraryMapping): Boolean = lib.noMatch || lib.collectionType.equals("homevideos", ignoreCase = true)

    /** True when [libraryId] names a configured library that is kept out of matching. A null or unknown id is not kept out. */
    fun keptOut(libraryId: String?, config: AppConfig): Boolean {
        if (libraryId.isNullOrBlank()) return false
        return config.libraries.any { it.jellyfinId == libraryId && keptOut(it) }
    }

    /** The stored row belongs to a library kept out of matching, whatever its kind. */
    fun keptOut(item: MediaItem, config: AppConfig): Boolean = keptOut(item.libraryId, config)

    /**
     * A row still stored as a film, series or music video in a library kept out of matching, waiting for the scan to replace it (FR-3).
     * A home video already is what the switch asks for, and its own re-read (Jellyfin's item, never TMDB) stays allowed.
     */
    fun awaitsReplacement(item: MediaItem, config: AppConfig): Boolean =
        item.kind != dev.jellystructure.model.MediaKind.HOME_VIDEO && keptOut(item, config)

    /** The sentence a refused refresh gives (the route's code is [REFUSAL]). */
    const val REASON = "This library is kept out of matching, so nothing here is looked up on TMDB or Bazarr."

    /** DEB-9433 (FR-3) — the `error` of the 409 a route answers. */
    const val REFUSAL = "library_not_matched"

    // DEB-9433 (FR-2, FR-5) — the Jellyfin ids of the series the scan has left out of each library kept out of matching since this process
    // started, for the library card's "n series here are not indexed". In memory only: the next scan fills it again, and nothing reads it
    // to decide anything.
    private val skippedSeries = HashMap<String, MutableSet<String>>()
    private val skippedLock = dev.jellystructure.ops.SpinLock()

    fun noteSeriesSkipped(libraryId: String?, jellyfinId: String) {
        if (libraryId.isNullOrBlank()) return
        skippedLock.withLock { skippedSeries.getOrPut(libraryId) { HashSet() }.add(jellyfinId) }
    }

    fun seriesSkippedByLibrary(): Map<String, Int> = skippedLock.withLock { skippedSeries.mapValues { it.value.size } }
}
