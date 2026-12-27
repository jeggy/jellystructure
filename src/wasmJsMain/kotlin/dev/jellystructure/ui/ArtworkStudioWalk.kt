@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.jellystructure.ui

import dev.jellystructure.media.StyleSpec
import dev.jellystructure.model.MediaItem
import kotlinx.coroutines.CoroutineScope

/**
 * DEB-10848 — *Make every season poster* (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-11.6): the studio opens on each season in order with the
 * last style used in the walk applied. *Skip* moves to the next season, *Stop* ends the walk, and it ends by itself after the last. Each season's poster is
 * saved locked, as a picked season poster is (the `studio` route's own rule), and the tab is redrawn from the server after every save.
 */
internal class StudioWalk(
    private val item: MediaItem,
    val seasons: List<Int>,
    private val scope: CoroutineScope,
    private val redraw: () -> Unit,
) {
    var index = 0
    var style: StyleSpec? = null
    var styleName: String? = null

    fun hasNext() = index + 1 < seasons.size
    fun nextSeason() = seasons.getOrNull(index + 1)
    fun current() = seasons[index]

    fun start() = open()

    private fun open() {
        openSeasonStudio(scope, item, seasons[index], this) { redraw(); advance(scope) }
    }

    /** Skip, or a save that answered 200: on to the next season, or the end. */
    fun advance(@Suppress("UNUSED_PARAMETER") s: CoroutineScope) {
        if (hasNext()) { index++; open() } else stop()
    }

    fun stop() { redraw() }
}

internal fun openSeasonStudio(scope: CoroutineScope, item: MediaItem, season: Int, walk: StudioWalk?, restore: StudioRecipeAnswer? = null, onSaved: () -> Unit) {
    val episodes = item.episodes.filter { it.seasonNumber == season }
    openArtworkStudio(
        scope, item.id, item.title, "season:$season", season,
        episodes.map { it.filename to (it.title?.takeIf { n -> n.isNotBlank() } ?: it.filename) }.distinctBy { it.first },
        hasVideo = true, currentAsset = null,
        year = item.year?.toString(), seasonName = item.seasonNames[season]?.takeIf { it.isNotBlank() },
        walk = walk, restore = restore, onSaved = onSaved,
    )
}

internal fun walkHtml(w: StudioWalk): String {
    val pips = w.seasons.indices.joinToString("") { """<i class="${if (it <= w.index) "on" else ""}"></i>""" }
    return """<div class="as-walk" role="status"><b>Make every season poster</b><span>Season ${w.current()} · ${w.index + 1} of ${w.seasons.size}</span><span class="pips">$pips</span>${w.styleName?.let { """<span class="muted tiny">Style: ${it.esc()}</span>""" } ?: ""}<span class="grow"></span><button type="button" class="btn sm" data-w="skip">Skip season ›</button><button type="button" class="btn sm ghost" data-w="stop">Stop</button></div>"""
}
