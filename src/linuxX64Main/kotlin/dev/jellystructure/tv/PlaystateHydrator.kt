package dev.jellystructure.tv

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinRead
import dev.jellystructure.log.Logger
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.MediaCard
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.concurrent.AtomicInt

private const val HYDRATE_TICKS_PER_MS = 10_000L
private const val HYDRATE_CHUNK = 100

// R142: bound the UserData read fan-out (Kotlin/Native CIO select() crashes on FD ≥ 1024).
private val hydrateGate = Semaphore(4)

/** DEB-2675 (FR-7) — what [fetchPlaystateRead] got: the states read, whether any read failed, and whether one of them was a 404. */
internal class PlaystateRead(val states: Map<String, CardPlayState>, val failed: Boolean = false, val notFound: Boolean = false)

/**
 * R142 — fetch Jellyfin played/in-progress state for [ids] so poster tiles can show a ✓ / progress sliver.
 * Mirrors DetailService.getPlaystate but lives here so the feed / browse / search / related services can
 * hydrate their cards without depending on DetailService. Path-based ids (no Jellyfin id at scan time) are
 * skipped. Returns an empty map on any failure — callers treat absent entries as "unwatched".
 */
internal suspend fun fetchPlaystate(
    jellyfinClient: JellyfinClient,
    base: String,
    token: String,
    userId: String,
    ids: List<String>,
): Map<String, CardPlayState> = fetchPlaystateRead(jellyfinClient, base, token, userId, ids).states

/**
 * DEB-2675 (FR-7) — [fetchPlaystate] that says when a read failed, and with which status, so the background refresher can count
 * the user as failed and keep their previous map (R231) rather than merge an empty one over it as a success.
 */
internal suspend fun fetchPlaystateRead(
    jellyfinClient: JellyfinClient,
    base: String,
    token: String,
    userId: String,
    ids: List<String>,
): PlaystateRead = coroutineScope {
    val realIds = ids.filterNot { it.startsWith('/') }.distinct()
    if (realIds.isEmpty()) return@coroutineScope PlaystateRead(emptyMap())
    // Bug fix: chunks used to be fetched one at a time in a plain for-loop, so N chunks cost N sequential
    // Jellyfin round trips even though hydrateGate has room for 4 concurrent holders — the semaphore's
    // capacity was going unused by this, its own primary caller. Fan the chunks out concurrently (still
    // gated by the same semaphore, so overall fan-out across every fetchPlaystate caller stays capped).
    val out = mutableMapOf<String, CardPlayState>()
    var failed = false
    var notFound = false
    // DEB-7047 (FR-2) — Jellyfin refusing one chunk (an account that is gone) refuses them all: the chunks not yet
    // sent are not sent, and the read says so once, below, rather than once per chunk.
    val refusedWith = AtomicInt(0)
    val chunks = realIds.chunked(HYDRATE_CHUNK)
    val reads = chunks.map { chunk ->
        async {
            hydrateGate.withPermit {
                if (refusedWith.value != 0) null
                else jellyfinClient.getUserDataBulkRead(base, token, userId, chunk, logFailure = false).also { r ->
                    if (r.status in REFUSED_STATUSES) refusedWith.compareAndSet(0, r.status!!)
                }
            }
        }
    }.awaitAll()
    val notSent = reads.count { it == null }
    reads.forEach { read ->
        if (read == null) return@forEach
        if (read.failed) failed = true
        if (read.notFound) notFound = true
        read.value.forEach { jf ->
            val ud = jf.userData ?: return@forEach
            out[jf.id] = CardPlayState(
                resumeMs  = ud.playbackPositionTicks / HYDRATE_TICKS_PER_MS,
                // A series whose Jellyfin child rollup is empty (RecursiveItemCount == 0) reports
                // Played=true vacuously (0 unplayed of 0) — even when episodes exist but the series
                // aggregation is stale (verified: Unanimous). Don't paint a false ✓ on the tile.
                played    = ud.played && !(jf.type == "Series" && jf.recursiveItemCount == 0),
                playedPct = (ud.playedPercentage?.toFloat() ?: 0f) / 100f,
                favorite  = ud.isFavorite,
            )
        }
    }
    logChunkedRead(userId, chunks.size, notSent, refusedWith.value, reads.filterNotNull().filter { it.failed })
    PlaystateRead(out, failed, notFound)
}

/** Jellyfin saying no to this user — their account or token is gone — as opposed to a timeout or a 5xx, which the next chunk may not share. */
private val REFUSED_STATUSES = setOf(401, 403, 404)

/** DEB-7047 (FR-2) — the one line a chunked read writes: nothing when it came back whole, else the call, the status, and the chunk counts. */
private suspend fun logChunkedRead(userId: String, chunks: Int, notSent: Int, refused: Int, failedReads: List<JellyfinRead<*>>) {
    if (refused != 0) {
        Logger.warn("Jellyfin getUserDataBulk failed: $refused for user $userId — $chunks chunks, $notSent not sent")
    } else if (failedReads.isNotEmpty()) {
        val how = failedReads.firstNotNullOfOrNull { it.status }?.toString() ?: "no answer"
        Logger.warn("Jellyfin getUserDataBulk failed: $how for user $userId — ${failedReads.size} of $chunks chunks")
    }
}

/**
 * R142 — overlay played / in-progress state onto a card. A card that already carries [progressPct] (the
 * episode-level Continue Watching progress) keeps it; otherwise an in-progress (0 < pct < 100, unplayed)
 * item gets the resume sliver. `watched` is set from the authoritative played flag.
 */
internal fun MediaCard.withPlaystate(ps: Map<String, CardPlayState>): MediaCard {
    val s = ps[id] ?: return this
    return copy(
        watched = s.played,
        progressPct = progressPct ?: s.playedPct.takeIf { it > 0.001f && it < 0.999f && !s.played },
    )
}
