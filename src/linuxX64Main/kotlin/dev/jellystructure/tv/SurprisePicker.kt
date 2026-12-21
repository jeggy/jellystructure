package dev.jellystructure.tv

import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.QueryNode
import dev.jellystructure.shared.tv.anyCondition
import dev.jellystructure.shared.tv.SurpriseAnswer
import kotlin.random.Random

/**
 * DEB-3984 (FR-12) — Surprise me's pick. One title, uniformly at random, from what [items] holds (the caller passes only
 * what the viewer can see): a movie the viewer has never played, or a series none of whose episodes they have played.
 * A title counts as played once it is marked played or carries a resume position, so a film left half-watched is not
 * offered as a surprise. [exclude] holds the ids this run has already shown, as the card id the app knows them by (the
 * Jellyfin id, else ours). `null` when nothing is left, which the route answers as a `204`.
 */
internal object SurprisePicker {
    fun pick(items: List<MediaItem>, playstate: Map<String, CardPlayState>, exclude: Set<String>, random: Random = Random.Default): SurpriseAnswer? {
        val pool = pool(items, playstate, exclude)
        if (pool.isEmpty()) return null
        return pool[random.nextInt(pool.size)]
    }

    internal fun pool(items: List<MediaItem>, playstate: Map<String, CardPlayState>, exclude: Set<String>): List<SurpriseAnswer> =
        items.mapNotNull { item ->
            val id = item.jellyfinId ?: item.id
            if (id in exclude) return@mapNotNull null
            when (item.kind) {
                MediaKind.MOVIE -> if (PlayedRule.touched(item, playstate)) null else SurpriseAnswer(id, dev.jellystructure.shared.tv.MediaKind.MOVIE)
                MediaKind.TV_SHOW ->
                    if (PlayedRule.touched(item, playstate)) null
                    else SurpriseAnswer(id, dev.jellystructure.shared.tv.MediaKind.SERIES)
                MediaKind.MUSIC_VIDEO, MediaKind.HOME_VIDEO -> null   // DEB-9243 (FR-3): never picked for the viewer (FR-8)
            }
        }
}

/**
 * DEB-9684 (FR-7) — the viewer's own state of a title, read from their [CardPlayState] map and never from Jellyfin.
 * One rule for *Surprise me* ([SurprisePicker.pool]) and the `played` row facet: a title is *touched* once it is marked
 * played, carries a resume position or a Continue episode; a series is touched when any of its episodes is.
 */
internal object PlayedRule {
    const val UNPLAYED = "unplayed"
    const val STARTED = "started"
    const val PLAYED = "played"

    private fun touched(s: CardPlayState?): Boolean = s != null && (s.played || s.resumeMs > 0 || s.continueEpisodeId != null)

    /** FR-7 `unplayed`'s complement: untouched titles are the ones this is false for. */
    fun touched(item: MediaItem, playstate: Map<String, CardPlayState>): Boolean {
        if (touched(playstate[item.jellyfinId ?: item.id])) return true
        return item.kind == MediaKind.TV_SHOW && item.episodes.any { ep -> ep.jellyfinId?.let { touched(playstate[it]) } == true }
    }

    /** `played` when the title's own entry says so, else `started` when touched, else `unplayed`. */
    fun statusOf(item: MediaItem, playstate: Map<String, CardPlayState>): String = when {
        playstate[item.jellyfinId ?: item.id]?.played == true -> PLAYED
        touched(item, playstate) -> STARTED
        else -> UNPLAYED
    }
}

/** DEB-9684 (FR-7) — does this query read the viewer's own state? */
internal fun QueryNode.usesPlayed(): Boolean = anyCondition { it.facet == "played" && it.values.isNotEmpty() }
