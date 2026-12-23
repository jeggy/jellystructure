package dev.jellystructure.ravilo.ui

import dev.jellystructure.ravilo.ui.screens.buildEpisodeContext
import dev.jellystructure.ravilo.ui.sessions.ServerQueueHandover
import dev.jellystructure.shared.tv.PlayItemEnvelope
import dev.jellystructure.shared.tv.SessionLoadEnvelope
import dev.jellystructure.shared.tv.TvSegmentMarkers

/**
 * DEB-7879 (R370 FR-R370-11) — the push road's player destination for a `play_item`, and the series that fills it in.
 * Pulled out of the collector so a test reads the mapping: the push opens with its own one hop (FR-R370-8), and once the
 * series lands every advance picks its next episode from it, as the local road's does.
 */
internal fun playerDestForPush(env: PlayItemEnvelope, handover: ServerQueueHandover.Claim?, displayName: String): Dest.Player {
    // R370 (FR-R370-7, DEB-781) — a `session_load` hand-over's queue, claimed by the item it opened for. The queue's own
    // next entry stands in for a push that carries no `next_id`.
    val queueNext = handover?.queue?.getOrNull(handover.at + 1)
    return Dest.Player(
        itemId = env.jellyfinId,
        title = env.title.orEmpty(),
        // R303 — the push carries the S·E kicker for an episode; a hand-over's comes off the session's own queue entry
        // (a `session_load` has no kicker field to carry it in).
        kicker = env.kicker ?: handover?.queue?.getOrNull(handover.at)?.subtitle,
        // R370 (FR-R370-8) / R264 (FR-R264-3, DEB-781) — the push's own next-up and markers were read by the receiver
        // only: every push road into THIS player opened with no next item, so a `play_item` carrying `next_id` read *End
        // of film* exactly as the hand-over did. One mapping, every push road. The push's `shuffled` lands on
        // [Dest.Player.shuffledNextUp] (the card's wording), never on `shuffled` (the start's own rule — see that field).
        nextEpId = env.nextId ?: queueNext?.id,
        nextEpLabel = env.nextKicker ?: queueNext?.subtitle,
        nextEpTitle = env.nextTitle ?: queueNext?.title,
        segments = env.segments ?: TvSegmentMarkers(),
        displayName = displayName,
        // R181 — a movie is its own remembered bucket; an episode buckets under its series, as on the local road (FR-R370-11).
        seriesId = env.seriesId?.takeIf { env.kind == "episode" && it.isNotBlank() } ?: env.jellyfinId,
        logoUrl = env.logoUrl, logoInk = env.logoInk, seriesName = env.seriesName,   // R303 (FR-R303-2)
        startAtMs = env.startPositionMs.takeIf { it > 0 },
        serverQueue = handover?.queue ?: emptyList(),
        serverQueueAt = handover?.at ?: 0,
        serverSessionId = handover?.sessionId,
        shuffledNextUp = env.shuffled,
        isFilm = env.kind == "movie",   // DEB-5841 (FR-1) — a session hand-over of a film
        year = env.year.takeIf { env.kind == "movie" },   // DEB-10314 (DEB-9778 FR-2) — the calm chrome's line under the film's logo
    )
}

/**
 * R370 (review item 8, FR-R370-7/-13/-14) — the `play_item` a video `session_load` opens the player with. [id] is the entry
 * being opened and [next] the hand-over claimed for it. The envelope's own markers go on to the player (DEB-10345): the
 * `session_load` is the only thing a start from another app tells this app, so a Skip Intro it does not carry is one the
 * viewer never gets.
 */
internal fun playItemForSessionLoad(env: SessionLoadEnvelope, id: String, next: ServerQueueHandover.Claim?): PlayItemEnvelope = PlayItemEnvelope(
    type = "play_item", jellyfinId = id, kind = if (env.kind == "episode") "episode" else "movie", title = env.title, startPositionMs = env.startMs,
    nextId = next?.queue?.getOrNull(next.at + 1)?.id,
    // DEB-9339 (R370 FR-R370-13) — an episode picked on its own names its series, so the push road loads it and the binge
    // goes on past the one entry; a queue with a next entry chains itself.
    seriesId = env.seriesId.takeIf { env.kind == "episode" && next?.queue?.getOrNull(next.at + 1) == null },
    // R370 (FR-R370-8) — a handed-over shuffle's card says *UP NEXT · SHUFFLED*: the entry after this one is the shuffle's,
    // not the next episode in order (R343 FR-R343-8).
    shuffled = env.shuffle,
    // DEB-10345 (R370 FR-R370-14) — Skip Intro and the credits card: the markers of the entry opened; null from an older server.
    segments = env.segments,
)

/**
 * The series this push asks the app to load, or null when it asks for none (FR-R370-11): an episode with a `series_id`.
 * Not a shuffle (R343 FR-R343-8: the server picks each entry, so the app does not invent an order), and not a hand-over's
 * queue, which keeps chaining through `serverQueue` (FR-R370-7). An older server writes no `series_id`: today's one hop.
 */
internal fun seriesToLoadForPush(env: PlayItemEnvelope, handover: ServerQueueHandover.Claim?): String? =
    env.seriesId?.takeIf { it.isNotBlank() && env.kind == "episode" && !env.shuffled && handover.isNothingAfterOpened() }

/** DEB-9339 (R370 FR-R370-13) — no hand-over, or one whose queue has no entry after the one it opened: an episode picked on its own. */
private fun ServerQueueHandover.Claim?.isNothingAfterOpened(): Boolean = this == null || queue.getOrNull(at + 1) == null

/**
 * [seriesId]'s loaded [detail] given to the player in front of the viewer, or null when it no longer applies: the top is not
 * a player of that series, it already holds a series order, it is a download, a shuffle or a hand-over's queue. The episode
 * is the one playing NOW, so a series that lands after the first hop fills the second episode in, not the first.
 *
 * What the local road hands the player is filled in — the rail, the series order, the original language, the poster — and a
 * next-up the push or an earlier hop already named stays as it was; only a missing one is taken from the series.
 */
internal fun withLoadedSeries(top: Dest?, seriesId: String, detail: dev.jellystructure.shared.tv.SeriesDetail, lang: String): Dest.Player? {
    val dest = top as? Dest.Player ?: return null
    if (dest.seriesId != seriesId || dest.seriesEpisodes.isNotEmpty()) return null
    if (dest.fromDownload || dest.shufflePlan != null || dest.shuffled || dest.serverQueue.size > dest.serverQueueAt + 1) return null
    val seasonIdx = detail.seasons.indexOfFirst { s -> s.episodes.any { it.id == dest.itemId } }
    if (seasonIdx < 0) return null
    val ctx = buildEpisodeContext(detail, seasonIdx, detail.seasons[seasonIdx].episodes, dest.itemId, emptyMap(), lang)
    if (ctx.seriesEpisodes.none { it.id == dest.itemId }) return null
    val keepNext = dest.nextEpId != null && !ctx.nothingFollows
    return dest.copy(
        nextEpId = if (keepNext) dest.nextEpId else ctx.nextEpId,
        nextEpLabel = if (keepNext) dest.nextEpLabel else ctx.nextEpLabel,
        nextEpTitle = if (keepNext) dest.nextEpTitle else ctx.nextEpTitle,
        episodes = ctx.episodes,
        currentEpIndex = ctx.currentEpIndex,
        seriesEpisodes = ctx.seriesEpisodes,
        originalLanguage = ctx.originalLanguage,
        posterUrl = dest.posterUrl ?: ctx.seriesPosterUrl,
        nothingFollows = ctx.nothingFollows,
    )
}
