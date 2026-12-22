package dev.jellystructure.tv

import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.Person
import dev.jellystructure.model.splitActors
import dev.jellystructure.model.splitDirectors
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.RowOrder
import dev.jellystructure.shared.tv.RowSplit

/**
 * DEB-9684 (FR-8) — the rows a template split by theme, director or actor serves, from the template's matches. The feed
 * builds its rows from this and the admin's row editor previews the same answer, so the two cannot disagree.
 */
internal object SplitRows {
    /** One row: its [key] and [name] (FR-8), its titles in no particular order, the condition that is ANDed onto the
     *  template's seed, and [total] — how many of the template's matches that seed returns, which is what *See all* opens. */
    class SplitRow(val key: String, val name: String, val items: List<MediaItem>, val seed: Condition, val total: Int)

    /**
     * [themes] is [RowSplit.themes] of the template's own query and is read by a `keyword` split only. [poolFloor] is the
     * floor of the pool the template is in: every row with that many titles is then a candidate, uncapped. `null` is a
     * template outside a pool: rows of two or more titles, the twelve with the most titles.
     */
    fun of(split: String?, matched: List<MediaItem>, themes: List<String>, poolFloor: Int?): List<SplitRow> {
        val floor = poolFloor ?: RowSplit.MIN_TITLES
        val cap = if (poolFloor == null) RowSplit.MAX_ROWS else null
        return when (split) {
            RowOrder.SPLIT_KEYWORD -> {
                // Two themes that give one key would give one row id twice: the first one named keeps it.
                val named = themes.distinctBy { RowSplit.themeKey(it) }
                val byKey = named.associateBy { RowSplit.themeKey(it) }
                RowSplit.groups(matched, { item ->
                    val has = ThemeIndex.of(item)
                    named.filter { it in has }.map { RowSplit.themeKey(it) to RowSplit.themeName(it) }
                }, floor, cap).map { g ->
                    SplitRow(g.key, g.name, g.items, Condition(facet = "keyword", op = "is_any_of", values = listOf(byKey.getValue(g.key))), g.items.size)
                }
            }
            RowOrder.SPLIT_DIRECTOR, RowOrder.SPLIT_ACTOR -> {
                val people: (MediaItem) -> List<Person> =
                    if (split == RowOrder.SPLIT_DIRECTOR) { item -> item.splitDirectors() } else { item -> item.splitActors(RowSplit.ACTOR_BILLING) }
                val groups = RowSplit.groups(matched, { item -> people(item).map { it.tmdbId.toString() to it.name } }, floor, cap)
                // The seed is a `cast_crew` condition, which finds a person anywhere in a title's cast and crew: count what it returns.
                val wanted = groups.mapNotNullTo(HashSet()) { it.key.toIntOrNull() }
                val anywhere = HashMap<Int, Int>()
                if (wanted.isNotEmpty()) for (item in matched) {
                    val seen = HashSet<Int>()
                    for (p in item.cast) if (p.tmdbId in wanted) seen.add(p.tmdbId)
                    for (p in item.crew) if (p.tmdbId in wanted) seen.add(p.tmdbId)
                    for (id in seen) anywhere[id] = (anywhere[id] ?: 0) + 1
                }
                groups.map { g -> SplitRow(g.key, g.name, g.items, Condition(facet = "cast_crew", op = "is_any_of", values = listOf(g.key)), anywhere[g.key.toIntOrNull()] ?: g.items.size) }
            }
            else -> emptyList()
        }
    }
}
