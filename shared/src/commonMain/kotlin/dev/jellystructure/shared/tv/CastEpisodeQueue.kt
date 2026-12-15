package dev.jellystructure.shared.tv

/**
 * DEB-8622 (FR-7) — what Google's previous and next do on a cast of an episode. CAF's own queue holds the one item, so left alone
 * the controls are greyed out: the receiver advertises `QUEUE_NEXT` / `QUEUE_PREV` itself while its episode list has an entry in
 * that direction, and takes the request as the Ravilo remote's next and previous (`loadEpisode(±1)`, R354).
 */
const val CAST_QUEUE_NEXT = "QUEUE_NEXT"
const val CAST_QUEUE_PREV = "QUEUE_PREV"

/**
 * The command names a film or an episode advertises: [base] and, for an episode with an entry after it, `QUEUE_NEXT`, with one
 * before it, `QUEUE_PREV`. A film, or an episode with no list, has neither and so is [base] — the controls stay greyed out.
 * Recomputed on every episode change, so the last episode loses `QUEUE_NEXT` and the first has no `QUEUE_PREV`.
 */
fun castEpisodeCommands(base: List<String>, hasNext: Boolean, hasPrevious: Boolean): List<String> =
    base.filter { it != CAST_QUEUE_NEXT && it != CAST_QUEUE_PREV } +
        listOfNotNull(CAST_QUEUE_NEXT.takeIf { hasNext }, CAST_QUEUE_PREV.takeIf { hasPrevious })

/** What the receiver does with a queue request that arrives while a film or an episode plays. */
enum class CastEpisodeQueueRoute {
    /** Not ours: CAF takes it as it always did (a repeat or shuffle change, a jump with nothing to jump to). */
    PassThrough,
    /** `loadEpisode(+1)`: the request is answered by the receiver and never reaches CAF. */
    Next,
    /** `loadEpisode(-1)`. */
    Previous,
}

/**
 * The route of a request of [type] (`QUEUE_UPDATE`, `QUEUE_NEXT`, `QUEUE_PREV`) with [jump] (`QUEUE_UPDATE`'s relative step) while
 * an episode plays. A direction with no entry is [CastEpisodeQueueRoute.PassThrough], which is what it was before: a film and an
 * episode with no list never route, and nothing but a step is ever taken from `QUEUE_UPDATE`.
 */
fun castEpisodeQueueRoute(type: String?, jump: Int?, hasNext: Boolean, hasPrevious: Boolean): CastEpisodeQueueRoute {
    val step = when (type) {
        CAST_QUEUE_NEXT -> 1
        CAST_QUEUE_PREV -> -1
        "QUEUE_UPDATE" -> jump ?: 0
        else -> 0
    }
    return when {
        step > 0 && hasNext -> CastEpisodeQueueRoute.Next
        step < 0 && hasPrevious -> CastEpisodeQueueRoute.Previous
        else -> CastEpisodeQueueRoute.PassThrough
    }
}
