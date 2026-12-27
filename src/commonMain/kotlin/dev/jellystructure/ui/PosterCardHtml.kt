package dev.jellystructure.ui

import dev.jellystructure.model.MediaItem

/*
 * DEB-5345 (FR-1, FR-3, FR-4) — a film or series card in the admin Library grid, as one `<a href="#/media/{id}">`.
 * In `commonMain` for the reason `SeasonNameHtml.kt` gives: the markup is the requirement and nothing here may touch
 * the DOM. A link, not a `div` with a click listener, so right-click copies the address and a modified click opens a
 * new tab. It holds only text, an `<img>` and `<span>` badges: an `<a>` may not contain another `<a>` or a `<button>`.
 */

internal const val TMDB_IMG = "https://image.tmdb.org/t/p/w342"

// DEB-7451 (FR-173-A3-1) — the one rule for every admin thumbnail of a library item. A TMDB file_path gives the
// CDN URL (`tmdbPrefix` carries the size, e.g. ".../w185"); null, blank or a Phase 133 "/tv/image/…" sentinel gives
// the on-disk serving route Ravilo itself uses, which 404s when the item has no art at all. [id] is `jellyfinId ?: id`.
internal fun artworkSrc(path: String?, id: String, backdrop: Boolean, tmdbPrefix: String, width: Int): String =
    if (path.isNullOrBlank() || path.startsWith("/tv/image/"))
        "/api/tv/image/$id/${if (backdrop) "backdrop" else "poster"}?w=$width"
    else "$tmdbPrefix$path"

internal fun posterCardHtml(item: MediaItem): String {
    val id = (item.jellyfinId ?: item.id).esc()
    val badge = when {
        item.languageMix  -> """<span class="badge warn" style="font-size:.62rem;">lang mix</span>"""
        item.issueCount > 0 -> """<span class="badge bad" style="font-size:.62rem;">${item.issueCount} issue${if (item.issueCount != 1) "s" else ""}</span>"""
        else              -> """<span class="badge ok" style="font-size:.62rem;">ok</span>"""
    }
    // Phase 184 (FR-184-8) — a small chip on the handful of hand-set titles; the automatic majority
    // stays unmarked (no chip at all when metadataLanguage is null).
    val langChip = item.metadataLanguage?.let {
        """ <span class="badge info lang" style="font-size:.62rem;" title="Metadata language manually set to ${it.esc()}">${it.esc()}</span>"""
    } ?: ""
    // One <img>: posterPath may be a TMDB fragment, a Phase 133 "/tv/image/…" sentinel, or null with art on disk
    // (FR-173-A3-1); artworkSrc picks the source and a genuine miss swaps to the placeholder via the delegated
    // "error" listener wired in renderLibrary() (img error events don't bubble, hence the capture-phase listener).
    val imgContent = """<img class="poster-fallback" src="${artworkSrc(item.posterPath, item.jellyfinId ?: item.id, false, TMDB_IMG, 320).esc()}" alt="${item.title.esc()}" loading="lazy"
             style="width:100%;height:100%;object-fit:cover;border-radius:4px 4px 0 0;">"""
    return """
        <a class="poster" href="#/media/$id" data-id="$id">
          <div class="imgslot">$imgContent</div>
          <div class="ttl">${item.title.esc()}</div>
          <div class="yr">${item.year ?: "—"} · $badge$langChip</div>
        </a>"""
}
