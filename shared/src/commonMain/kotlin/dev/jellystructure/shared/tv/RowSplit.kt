package dev.jellystructure.shared.tv

/**
 * DEB-9684 (FR-8) — the rules of a row split by theme or by person, as pure functions: which themes a template names,
 * the id and title of each row it serves, and which rows are served. The server builds the rows with them and the admin
 * editor reads the same rules, so the two cannot disagree.
 */
object RowSplit {
    const val KEYWORD_PROBLEM = "A row split by theme needs a theme condition naming the themes."
    const val NAME = "{name}"
    const val MIN_TITLES = 2      // outside a pool; in a pool the pool's floor decides
    const val MAX_ROWS = 12       // outside a pool; in a pool every qualifying row is a candidate
    const val ACTOR_BILLING = 5   // an actor split reads the first five billed

    /** The themes a keyword split serves a row for: the values of the template's own `keyword` `is_any_of` conditions,
     *  lower-cased and trimmed, in the order they were picked. A condition inside an excluded block names no theme. */
    fun themes(query: ConditionGroup): List<String> {
        val out = LinkedHashSet<String>()
        fun walk(n: QueryNode) {
            when (n) {
                is Condition -> if (n.facet == "keyword" && n.op == "is_any_of") n.values.forEach { v -> v.trim().lowercase().takeIf { it.isNotEmpty() }?.let(out::add) }
                is ConditionGroup -> if (!n.not) n.children.forEach(::walk)
            }
        }
        walk(query)
        return out.toList()
    }

    /** The key of a theme's row: the lower-cased theme with spaces as `-`. */
    fun themeKey(theme: String): String = theme.trim().lowercase().replace(' ', '-')

    /** A theme as a row title says it: first letter upper-cased. */
    fun themeName(theme: String): String = theme.trim().replaceFirstChar { it.uppercase() }

    /** `<template id>~<split>-<key>` — the same on every day, so focus restore and *See all* hold. */
    fun rowId(templateId: String, split: String, key: String): String = "$templateId~$split-$key"

    /** The template's title with `{name}` filled in; a title without it gives the name alone. */
    fun title(template: String?, name: String): String = template?.takeIf { NAME in it }?.replace(NAME, name) ?: name

    /** The split in the editor's words: "theme" for `keyword`, else the value itself. */
    fun word(split: String): String = if (split == RowOrder.SPLIT_KEYWORD) "theme" else split

    /** One row a split template serves: its [key] (a theme's key or a TMDB person id), its [name] and its titles. */
    class Group<T>(val key: String, val name: String, val items: List<T>)

    /**
     * The rows a split serves from the template's [matches]. [keysOf] gives the `(key, name)` pairs a title belongs under.
     * A row needs at least [floor] titles. With a [cap] the rows with the most titles are kept, ties by name; `null` keeps
     * every one (a pool's candidates), in the same order.
     */
    fun <T> groups(matches: List<T>, keysOf: (T) -> Collection<Pair<String, String>>, floor: Int, cap: Int?): List<Group<T>> {
        val names = LinkedHashMap<String, String>()
        val members = LinkedHashMap<String, MutableList<T>>()
        for (m in matches) for ((key, name) in keysOf(m).distinctBy { it.first }) {
            if (key !in names) names[key] = name
            members.getOrPut(key) { mutableListOf() }.add(m)
        }
        val all = members.filterValues { it.size >= floor }.map { (key, items) -> Group(key, names.getValue(key), items) }
            .sortedWith(compareByDescending<Group<T>> { it.items.size }.thenBy { it.name.lowercase() }.thenBy { it.key })
        return if (cap == null) all else all.take(cap)
    }
}
