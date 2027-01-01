package dev.jellystructure.ravilo.ui.seams

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import dev.jellystructure.shared.tv.ScrubPreviewFrame
import dev.jellystructure.shared.tv.ScrubPreviews
import dev.jellystructure.shared.tv.ScrubSheetHolder
import dev.jellystructure.shared.tv.ScrubTileStats
import kotlinx.coroutines.CoroutineScope

/**
 * DEB-5849 (FR-4) — [ScrubSheetHolder] (the one rule every client follows: nothing before the first step, one sheet in flight, the
 * neighbour near an edge, two held, freed on hide) for Compose: [frameAt] reads state, so a composable that calls it redraws when a
 * sheet lands or fails.
 */
class ScrubPreviewSheets<T : Any>(
    val previews: ScrubPreviews,
    scope: CoroutineScope,
    /** DEB-8858 (FR-7) — the play's scrub counts; the player store's, so a restream's new holder adds to the same ones. */
    stats: ScrubTileStats = ScrubTileStats(),
    load: suspend (sheet: Int) -> T?,
) {
    private var revision by mutableIntStateOf(0)
    private val holder = ScrubSheetHolder(previews, scope, stats = stats, load = load).also { it.onChange = { revision++ } }

    /** DEB-11787 (FR-5) — [speedX] is a running glide's signed speed, [landing] the seek about to land here: see [ScrubSheetHolder.aim]. */
    fun aim(positionMs: Long, speedX: Int = 0, landing: Boolean = false) = holder.aim(positionMs, speedX, landing)

    fun frameAt(positionMs: Long, gliding: Boolean = false): ScrubPreviewFrame<T> {
        @Suppress("UNUSED_VARIABLE") val observed = revision
        return holder.frameAt(positionMs, gliding)
    }

    fun release() = holder.release()
}
