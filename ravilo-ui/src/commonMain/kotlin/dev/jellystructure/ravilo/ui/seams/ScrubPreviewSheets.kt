package dev.jellystructure.ravilo.ui.seams

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import dev.jellystructure.shared.tv.ScrubPreviewTile
import dev.jellystructure.shared.tv.ScrubPreviews
import dev.jellystructure.shared.tv.scrubPreviewTile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What the tile above the bar shows for a position (DEB-5849, FR-6). */
sealed interface ScrubPreviewFrame<out T> {
    /** No picture to show — no descriptor, or its sheet failed: the time label alone, as before. */
    data object None : ScrubPreviewFrame<Nothing>
    /** The sheet holding this position is on its way: the tile shows R218's spinner and the time. */
    data object Loading : ScrubPreviewFrame<Nothing>
    /** [sheet] is decoded; draw [tile]'s rectangle of it. */
    data class Ready<T>(val sheet: T, val tile: ScrubPreviewTile) : ScrubPreviewFrame<T>
}

/**
 * DEB-5849 (FR-4) — the decoded preview sheets of ONE play, fetched as the viewer scrubs and never before:
 * - nothing is fetched until [aim] is first called (the first scrub step or drag movement);
 * - [aim] fetches the one sheet holding the position, and a neighbour once the position is within [EDGE_TILES] tiles of a
 *   sheet edge; one fetch is in flight at a time (a newer target replaces a waiting one, never a running fetch);
 * - at most [MAX_HELD] decoded sheets are kept, the older dropped (a full sheet is about 23 MB decoded, so they live
 *   here, outside the shared image cache);
 * - [release] frees them all, and cancels a fetch: the chrome hiding;
 * - a sheet that failed is not asked for again until [release].
 *
 * [load] fetches and decodes sheet N (null on any failure). Generic in the decoded type so the rule is testable without a decoder.
 */
class ScrubPreviewSheets<T : Any>(
    val previews: ScrubPreviews,
    private val scope: CoroutineScope,
    private val load: suspend (sheet: Int) -> T?,
) {
    private val perSheet = (previews.columns * previews.rows).coerceAtLeast(1)
    private val sheetCount = (previews.count + perSheet - 1) / perSheet
    private val held = LinkedHashMap<Int, T>()   // oldest first
    private val failed = HashSet<Int>()
    private var inFlight: Int? = null
    private var waiting: Int? = null
    private var job: Job? = null
    private var lastAim: Long? = null

    /** Bumped whenever [held] or [failed] changes, so a composable that read [frameAt] redraws. */
    private var revision by mutableIntStateOf(0)

    private fun tileAt(positionMs: Long) = scrubPreviewTile(positionMs, previews.intervalMs, previews.count, previews.columns, previews.rows, previews.width, previews.height)

    /** The viewer moved the scrub target to [positionMs]: make sure the sheet it needs (and, near an edge, the next one) is coming. */
    fun aim(positionMs: Long) {
        val tile = tileAt(positionMs) ?: return
        lastAim = positionMs
        want(tile.sheet)
        val k = (positionMs.coerceAtLeast(0L) / previews.intervalMs).coerceAtMost((previews.count - 1).toLong()).toInt() % perSheet
        if (tile.sheet in held || tile.sheet in failed) {
            if (k >= perSheet - EDGE_TILES && tile.sheet + 1 < sheetCount) want(tile.sheet + 1)
            else if (k < EDGE_TILES && tile.sheet > 0) want(tile.sheet - 1)
        }
    }

    /** What to draw for [positionMs] right now. Reads state, so a composable calling it redraws when a sheet lands or fails. */
    fun frameAt(positionMs: Long): ScrubPreviewFrame<T> {
        @Suppress("UNUSED_VARIABLE") val observed = revision
        val tile = tileAt(positionMs) ?: return ScrubPreviewFrame.None
        held[tile.sheet]?.let { return ScrubPreviewFrame.Ready(it, tile) }
        return if (tile.sheet in failed) ScrubPreviewFrame.None else ScrubPreviewFrame.Loading
    }

    /** The chrome hid: free every decoded sheet, stop a fetch, forget what failed. */
    fun release() {
        job?.cancel()
        job = null
        inFlight = null
        waiting = null
        lastAim = null
        held.clear()
        failed.clear()
        revision++
    }

    private fun want(sheet: Int) {
        if (sheet in held || sheet in failed || sheet == inFlight) return
        if (inFlight != null) { waiting = sheet; return }
        start(sheet)
    }

    private fun start(sheet: Int) {
        inFlight = sheet
        job = scope.launch {
            val got = try { load(sheet) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
            if (inFlight != sheet) return@launch   // released while it loaded
            inFlight = null
            if (got == null) failed += sheet else {
                held.remove(sheet)
                held[sheet] = got
                while (held.size > MAX_HELD) held.remove(held.keys.first())
            }
            revision++
            val next = waiting
            waiting = null
            // The sheet the viewer is on has landed: if they are near its edge, the neighbour is next.
            if (next != null) want(next) else lastAim?.let { aim(it) }
        }
    }

    companion object {
        /** FR-4.3 — within this many tiles of a sheet's edge the neighbour is fetched too. */
        const val EDGE_TILES = 3
        /** FR-4.4 — decoded sheets kept at once. */
        const val MAX_HELD = 2
    }
}
