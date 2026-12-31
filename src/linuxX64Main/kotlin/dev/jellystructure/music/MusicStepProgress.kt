package dev.jellystructure.music

import dev.jellystructure.model.MusicAlbum
import kotlin.concurrent.AtomicLong
import kotlin.time.TimeSource

/**
 * DEB-11746 (a-processing-feature-has-its-own-page, FR-5.2) — what a Music part tells the Processing page while it runs:
 * [begin] says how many there are (`StepStarted`'s total), [at] says which one it is on (`StepProgress`: the album or artist,
 * *n of m*). [at] sends at most one event a [minGapMs] — the first one at once, the ones that follow inside the gap are
 * dropped (the closing `StepFinished` carries the end). The sender is a seam so a test counts the events without a broadcaster.
 */
class MusicStepProgress(
    private val started: suspend (total: Int) -> Unit,
    private val progress: suspend (item: String, current: Int, total: Int) -> Unit,
    private val minGapMs: Long = 1000,
    private val clockMs: () -> Long = TimeSource.Monotonic.markNow().let { origin -> { origin.elapsedNow().inWholeMilliseconds } },
) {
    private var total = 0
    private val lastSentAt = AtomicLong(NEVER)   // a part may report from several workers; one wins each gap

    /** The part's real total; [at] counts against it. Sent every time it is called, so a part that learns its total late can say it then. */
    suspend fun begin(total: Int) {
        this.total = total
        started(total)
    }

    /** [current] is the 1-based place of [item] among [total] — the one being read now, as the page's *album 212 of 640* shows it. */
    suspend fun at(item: String, current: Int) {
        val now = clockMs()
        val last = lastSentAt.value
        if (last != NEVER && now - last < minGapMs) return
        if (!lastSentAt.compareAndSet(last, now)) return
        progress(item, current.coerceIn(0, total.coerceAtLeast(1)), total)
    }

    companion object {
        private const val NEVER = Long.MIN_VALUE

        /** *{Album} · {Artist}*, as the Failed block names an album (FR-6.1). */
        fun albumLabel(a: MusicAlbum): String = a.albumArtists.firstOrNull()?.name?.takeIf { it.isNotBlank() }?.let { "${a.title} · $it" } ?: a.title
    }
}
