package dev.jellystructure.ui

import dev.jellystructure.model.MediaItem
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLImageElement
import org.w3c.dom.events.Event

/*
 * DEB-7451 (FR-173-A3-1, FR-173-A3-2) — a library item's poster as an `<img>` on the admin Layout screens. The source
 * is `artworkSrc`; when the item has no art at all the route 404s and the `<img>` is replaced by the placeholder it
 * carried in `data-ph*`, never left as a broken-image icon. `error` events don't bubble, so one capture-phase listener on
 * the document sees every such image, whichever screen drew it.
 */

private var artFallbackWired = false

private fun wireArtFallback() {
    if (artFallbackWired) return
    artFallbackWired = true
    document.addEventListener("error", { ev: Event ->
        val img = ev.target as? HTMLImageElement ?: return@addEventListener
        if (!img.classList.contains("art-fb")) return@addEventListener
        // Only the on-disk route's miss is a "no artwork" answer; a TMDB CDN failure keeps the image as it always did.
        if (img.getAttribute("src")?.startsWith("/api/tv/image/") != true) return@addEventListener
        val ph = document.createElement("div") as HTMLElement
        ph.className = img.getAttribute("data-ph-class") ?: ""
        img.getAttribute("data-ph-style")?.let { ph.style.cssText = it }
        ph.textContent = img.getAttribute("data-ph") ?: ""
        img.replaceWith(ph)
    }, true)
}

/** The poster `<img>` of [m] at [tmdbPrefix] (a TMDB size URL) / [width]; [imgStyle] is its inline style, if any. */
internal fun posterImgHtml(
    m: MediaItem, tmdbPrefix: String, width: Int, phClass: String = "", phStyle: String = "", imgStyle: String = "",
): String {
    wireArtFallback()
    val src = artworkSrc(m.posterPath, m.jellyfinId ?: m.id, backdrop = false, tmdbPrefix = tmdbPrefix, width = width)
    val style = if (imgStyle.isEmpty()) "" else """ style="${imgStyle.esc()}""""
    return """<img class="art-fb" src="${src.esc()}" alt="" data-ph="${m.title.take(2).esc()}" data-ph-class="${phClass.esc()}" data-ph-style="${phStyle.esc()}"$style>"""
}
