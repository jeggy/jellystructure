package dev.jellystructure.shared.tv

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
    /**
     * DEB-11787 (FR-5) — a glide is past the sheets held: draw [tile] of the held [sheet] nearest the target, under the spinner, rather than a blank.
     * Only a caller that asks for it ([ScrubSheetHolder.frameAt]'s `gliding`) ever gets one.
     */
    data class Stale<T>(val sheet: T, val tile: ScrubPreviewTile) : ScrubPreviewFrame<T>
}

/** A sheet's bytes arrived and could not be read as a picture: [ScrubSheetHolder] counts it as `decode`, any other failure as `fetch`. */
class ScrubSheetDecodeError : RuntimeException("scrub sheet is not a readable picture")

/**
 * DEB-8858 (FR-7) — what a play's scrubs showed, for the QoE report. A scrub is a run of steps or drag movement ended by [endScrub]:
 * it counts as [shown] when at least one picture was drawn for it, as [missing] when it ended with none. [failure] is the last cause
 * seen (`no_descriptor`, `fetch` or `decode`), kept for the rest of the play.
 */
class ScrubTileStats {
    var shown = 0; private set
    var missing = 0; private set
    var failure: String? = null; private set
    private var stepped = false
    private var drew = false

    /** The viewer moved the scrub target (every step or drag movement; once per scrub is what counts). */
    fun stepped() { stepped = true }
    /** A picture is on the tile for the current scrub. */
    fun drew() { if (stepped) drew = true }
    fun failed(cause: String) { failure = cause }
    /** A scrub with no descriptor to draw from: counted as missing at its end. */
    fun noDescriptor() { stepped = true; failure = NO_DESCRIPTOR }

    /** The scrub landed, was cancelled or the chrome hid: count it. A call with no scrub since the last one counts nothing. */
    fun endScrub() {
        if (!stepped) return
        if (drew) shown++ else missing++
        stepped = false
        drew = false
    }

    companion object {
        const val NO_DESCRIPTOR = "no_descriptor"
        const val FETCH = "fetch"
        const val DECODE = "decode"
    }
}

/**
 * DEB-5849 (FR-4) — the decoded preview sheets of ONE play, fetched as the viewer scrubs and never before:
 * - nothing is fetched until [aim] is first called (the first scrub step or drag movement);
 * - [aim] fetches the one sheet holding the position, and a neighbour once the position is within [EDGE_TILES] tiles of a
 *   sheet edge; one fetch is in flight at a time (a newer target replaces a waiting one, never a running fetch);
 * - at most [MAX_HELD] decoded sheets are kept, the older dropped (a full sheet is about 23 MB decoded, so they live
 *   here, outside the shared image cache);
 * - DEB-11787 (FR-5): during a glide ([aim]'s `speedX`) the sheet fetched is the one the target will be in 1 s from now at that speed, in the
 *   direction of travel; a sheet the target passes before a fetch could land is skipped, never queued; a landing fetches its own sheet first;
 * - [release] frees them all, and cancels a fetch: the chrome hiding;
 * - a sheet that failed is not asked for again until [release].
 *
 * [load] fetches and decodes sheet N (null on any failure). Generic in the decoded type so the rule is testable without a decoder.
 */
class ScrubSheetHolder<T : Any>(
    val previews: ScrubPreviews,
    private val scope: CoroutineScope,
    /** A held sheet is let go (evicted, or the chrome hid): a Samsung blob URL is revoked here. */
    private val dispose: (T) -> Unit = {},
    /** DEB-8858 (FR-7) — what this play's scrubs showed; the client's report reads it. Shared across restreams when the client passes its own. */
    val stats: ScrubTileStats = ScrubTileStats(),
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
    private var lastSpeedX = 0

    /** Called whenever what [frameAt] answers may have changed (a sheet landed or failed, or everything was freed). */
    var onChange: () -> Unit = {}

    private fun tileAt(positionMs: Long) = scrubPreviewTile(positionMs, previews.intervalMs, previews.count, previews.columns, previews.rows, previews.width, previews.height)

    /**
     * The viewer moved the scrub target to [positionMs]: make sure the sheet it needs (and, near an edge, the next one) is coming.
     * [speedX] is a running glide's speed in × real time, negative backwards (0 outside a glide): the sheet wanted is then the one the target
     * will be in [AHEAD_MS] from now, and the sheets between are skipped. [landing] is the seek about to land at [positionMs]: a fetch for a
     * sheet the landing does not need is let go so the landing's own sheet is not kept waiting behind it.
     */
    fun aim(positionMs: Long, speedX: Int = 0, landing: Boolean = false) {
        val tile = tileAt(positionMs) ?: return
        stats.stepped()
        lastAim = positionMs
        lastSpeedX = if (landing) 0 else speedX
        if (landing && inFlight != null && inFlight != tile.sheet && tile.sheet !in held && tile.sheet !in failed) {
            job?.cancel(); job = null; inFlight = null; waiting = null
        }
        val ahead = if (speedX == 0 || landing) tile else tileAt(positionMs + speedX * AHEAD_MS) ?: tile
        if (ahead.sheet != tile.sheet) { want(ahead.sheet); return }
        want(tile.sheet)
        val k = (positionMs.coerceAtLeast(0L) / previews.intervalMs).coerceAtMost((previews.count - 1).toLong()).toInt() % perSheet
        if (tile.sheet in held || tile.sheet in failed) {
            if (k >= perSheet - EDGE_TILES && tile.sheet + 1 < sheetCount) want(tile.sheet + 1)
            else if (k < EDGE_TILES && tile.sheet > 0) want(tile.sheet - 1)
        }
    }

    /**
     * What to draw for [positionMs] right now. With [gliding], a target whose sheet is not decoded yet draws the nearest held sheet's tile
     * ([ScrubPreviewFrame.Stale]) instead of the spinner alone: nothing is held past [MAX_HELD], so it is never the last picture kept on its own.
     */
    fun frameAt(positionMs: Long, gliding: Boolean = false): ScrubPreviewFrame<T> {
        val tile = tileAt(positionMs) ?: return ScrubPreviewFrame.None
        held[tile.sheet]?.let { stats.drew(); return ScrubPreviewFrame.Ready(it, tile) }
        if (tile.sheet in failed) return ScrubPreviewFrame.None
        if (gliding) nearestHeld(tile.sheet)?.let { (sheet, index) ->
            val near = tileAt(index * previews.intervalMs)
            if (near != null) { stats.drew(); return ScrubPreviewFrame.Stale(sheet, near) }
        }
        return ScrubPreviewFrame.Loading
    }

    /** The held sheet closest to [target] and the tile of it that sits nearest [target]. */
    private fun nearestHeld(target: Int): Pair<T, Long>? {
        val n = held.keys.minByOrNull { kotlin.math.abs(it - target) } ?: return null
        val index = if (n < target) minOf((n + 1) * perSheet - 1, previews.count - 1) else n * perSheet
        return held.getValue(n) to index.toLong()
    }

    /** The chrome hid: free every decoded sheet, stop a fetch, forget what failed. */
    fun release() {
        stats.endScrub()
        job?.cancel()
        job = null
        inFlight = null
        waiting = null
        lastAim = null
        lastSpeedX = 0
        val dropped = held.values.toList()
        held.clear()
        failed.clear()
        dropped.forEach(dispose)
        onChange()
    }

    private fun want(sheet: Int) {
        if (sheet in held || sheet in failed || sheet == inFlight) return
        if (inFlight != null) { waiting = sheet; return }
        start(sheet)
    }

    private fun start(sheet: Int) {
        inFlight = sheet
        job = scope.launch {
            var cause = ScrubTileStats.FETCH
            val got = try { load(sheet) } catch (e: CancellationException) { throw e } catch (e: Throwable) { if (e is ScrubSheetDecodeError) cause = ScrubTileStats.DECODE; null }
            if (inFlight != sheet) { got?.let(dispose); return@launch }   // released while it loaded
            inFlight = null
            if (got == null) { failed += sheet; stats.failed(cause) } else {
                held.remove(sheet)?.let(dispose)
                held[sheet] = got
                while (held.size > MAX_HELD) held.remove(held.keys.first())?.let(dispose)
            }
            onChange()
            val next = waiting
            waiting = null
            // The sheet the viewer is on has landed: if they are near its edge, the neighbour is next.
            if (next != null) want(next) else lastAim?.let { aim(it, lastSpeedX) }
        }
    }

    companion object {
        /** FR-4.3 — within this many tiles of a sheet's edge the neighbour is fetched too. */
        const val EDGE_TILES = 3
        /** DEB-11787 (FR-5) — a glide fetches the sheet the target will be in this far ahead, at its current speed. */
        const val AHEAD_MS = 1_000L
        /** FR-4.4 — decoded sheets kept at once. */
        const val MAX_HELD = 2
    }
}
