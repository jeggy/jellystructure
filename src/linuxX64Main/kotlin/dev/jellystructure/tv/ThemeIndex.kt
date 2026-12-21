package dev.jellystructure.tv

import dev.jellystructure.model.MediaItem
import kotlin.time.TimeSource

/**
 * DEB-9688 (FR-4) — a title's themes: the `name` of each TMDB keyword plus each `ai_theme` theme, lower-cased and trimmed.
 * The `ai_theme` map is read once and held in memory, then re-read after [TTL_SECONDS] (so the *Theme tags* job's themes
 * join on the next catalog load), never per request or per title.
 */
object ThemeIndex {
    /** The credit-stinger keywords describe the film's credits, not its story: never in the picker (FR-4). */
    val CREDIT_KEYWORDS = setOf("duringcreditsstinger", "aftercreditsstinger")
    const val MIN_TITLES = 3
    private const val TTL_SECONDS = 300

    /** Set once at start-up to `AiJobs.themes()`; unset reads as no AI themes. */
    @kotlin.concurrent.Volatile var aiSource: () -> Map<String, List<String>> = { emptyMap() }
    @kotlin.concurrent.Volatile private var ai: Map<String, List<String>>? = null
    @kotlin.concurrent.Volatile private var loadedAt = TimeSource.Monotonic.markNow()

    private fun aiThemes(): Map<String, List<String>> {
        val have = ai
        if (have != null && loadedAt.elapsedNow().inWholeSeconds < TTL_SECONDS) return have
        val fresh = runCatching { aiSource() }.getOrDefault(have ?: emptyMap())
        ai = fresh; loadedAt = TimeSource.Monotonic.markNow()
        return fresh
    }

    /** Drops the held `ai_theme` map; the next read loads it again. */
    fun reset() { ai = null }

    fun of(item: MediaItem): Set<String> {
        val out = HashSet<String>()
        item.keywords?.forEach { k -> k.name.trim().lowercase().takeIf { it.isNotEmpty() }?.let(out::add) }
        item.jellyfinId?.let { id -> aiThemes()[id]?.forEach { t -> t.trim().lowercase().takeIf { it.isNotEmpty() }?.let(out::add) } }
        return out
    }

    /** The picker's list: every theme on at least [MIN_TITLES] of [items], most frequent first (ties by name), credit keywords left out. */
    fun picker(items: List<MediaItem>): List<Pair<String, Int>> {
        val counts = HashMap<String, Int>()
        for (it in items) for (t in of(it)) if (t !in CREDIT_KEYWORDS) counts[t] = (counts[t] ?: 0) + 1
        return counts.filterValues { it >= MIN_TITLES }.toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    }
}
