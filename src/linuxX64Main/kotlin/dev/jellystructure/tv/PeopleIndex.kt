package dev.jellystructure.tv

import dev.jellystructure.model.MediaItem
import dev.jellystructure.shared.tv.SearchPersonHit

/**
 * DEB-5842 (FR-1, FR-8) — the people a viewer's search can find: every billed actor and every director of the library,
 * one entry per TMDB id, with the titles they are credited on and their name already reduced for [SearchQuery].
 *
 * Built once per library change by `MediaStore.peopleIndex()` and never on a request. A request only filters the
 * matches by the viewer's visible titles ([match]), so a person whose titles are all hidden from this viewer is never
 * returned and their count never holds a hidden title.
 */
internal class PeopleIndex private constructor(private val entries: List<Entry>) {

    // The two prefilters. [SearchQuery]'s rules are (1) a substring of the name, (2) the same on the words joined by a
    // space, (3) the same with the spaces dropped, (4) every query word a prefix of one of the name's words. Rules 1–3
    // all imply that the query with its spaces dropped is a substring of the name with its spaces dropped, so a trigram
    // posting list over those narrows them; rule 4 is a word-prefix lookup. Both only choose candidates: each one is
    // then verified with the real [SearchQuery.matches], so the rules stay in one place.
    private val trigrams: LongArray = buildTrigramPostings(entries)
    private val wordRefs: Array<WordRef> = entries.flatMapIndexed { i, e -> e.text.words.distinct().map { WordRef(it, i) } }
        .sortedBy { it.word }.toTypedArray()

    private class WordRef(val word: String, val entry: Int)

    internal class Entry(
        val id: Int,
        val name: String,
        val profilePath: String?,
        val text: SearchText,
        /** Ids of the titles this person is billed in as an actor, and of those they directed. A title may be in both. */
        val actingIn: List<String>,
        val directingIn: List<String>,
    )

    /** One person a query found, with what this viewer can see of them. */
    internal class Match(val entry: Entry, val actingIn: List<String>, val directingIn: List<String>, val exact: Boolean) {
        /** The visible titles, each once, whichever way the person is credited on it. */
        val titleIds: Set<String> by lazy { LinkedHashSet<String>(actingIn.size + directingIn.size).also { it += actingIn; it += directingIn } }
        val count: Int get() = titleIds.size

        fun toHit(): SearchPersonHit = SearchPersonHit(
            id = entry.id.toString(),
            name = entry.name,
            imageUrl = entry.profilePath?.takeIf { it.isNotBlank() }?.let { "$TMDB_PROFILE_W185$it" },
            // The credit kind on most of the viewer's titles; acting on a tie (FR-2).
            knownFor = if (directingIn.size > actingIn.size) KNOWN_FOR_DIRECTING else KNOWN_FOR_ACTING,
            count = count,
        )
    }

    /** The people [q] names whom [visibleIds] (the ids of the titles this viewer may see; called at most once, and not
     *  at all when nobody matches) holds at least one credit of, ranked: the whole name first, then more of the
     *  viewer's titles, then A–Z. At most [limit]. */
    fun match(q: SearchQuery, visibleIds: () -> Set<String>, limit: Int = PEOPLE_LIMIT): List<Match> {
        val normalized = q.normalized
        val found = ArrayList<Match>()
        var visible: Set<String>? = null
        for (i in candidates(q)) {
            val e = entries[i]
            if (!q.matches(e.text)) continue
            val v = visible ?: visibleIds().also { visible = it }
            val acting = e.actingIn.filter { it in v }
            val directing = e.directingIn.filter { it in v }
            if (acting.isEmpty() && directing.isEmpty()) continue
            found += Match(e, acting, directing, exact = normalized.isNotEmpty() && e.text.joined == normalized)
        }
        return found.sortedWith(
            compareByDescending<Match> { it.exact }.thenByDescending { it.count }.thenBy { it.entry.text.lower }.thenBy { it.entry.id },
        ).take(limit)
    }

    /** A superset of the entries [q] matches, in index order, each once. */
    private fun candidates(q: SearchQuery): List<Int> {
        val words = q.queryWords
        val compact = words.joinToString("")
        // Fewer than three letters once the spaces are gone (`"a b"`) has no trigram: look at everyone. Rare, and the
        // verification below is the same.
        if (words.isEmpty() || compact.length < 3) return entries.indices.toList()
        val mark = BooleanArray(entries.size)
        // Rules 1–3: the rarest trigram of the query holds every entry that can match.
        var best: IntArray? = null
        for (k in 0..compact.length - 3) {
            val key = trigramKey(compact[k], compact[k + 1], compact[k + 2])
            val lo = lowerBound(trigrams, key.toLong() shl 32)
            val hi = lowerBound(trigrams, (key.toLong() + 1) shl 32)
            if (best == null || hi - lo < best.size) best = IntArray(hi - lo) { (trigrams[lo + it] and 0xFFFFFFFFL).toInt() }
            if (hi == lo) break
        }
        best!!.forEach { mark[it] = true }
        // Rule 4: every query word is a prefix of a name word, so the rarest word's prefix range holds every entry.
        var rare: IntRange? = null
        for (w in words) {
            val lo = firstWordAtLeast(w)
            val hi = firstWordAtLeast(w + '\uFFFF')
            if (rare == null || hi - lo < rare.last - rare.first + 1) rare = lo until hi
        }
        rare?.forEach { mark[wordRefs[it].entry] = true }
        val out = ArrayList<Int>()
        for (i in mark.indices) if (mark[i]) out += i
        return out
    }

    private fun firstWordAtLeast(w: String): Int {
        var lo = 0
        var hi = wordRefs.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (wordRefs[mid].word < w) lo = mid + 1 else hi = mid
        }
        return lo
    }

    companion object {
        const val KNOWN_FOR_ACTING = "acting"
        const val KNOWN_FOR_DIRECTING = "directing"
        const val PEOPLE_LIMIT = 12
        /** The shortest query that looks for people (FR-1). Titles keep their 2. */
        const val MIN_PEOPLE_QUERY_LEN = 3
        private const val DIRECTOR = "Director"
        private const val TMDB_PROFILE_W185 = "https://image.tmdb.org/t/p/w185"

        /** Three characters as one Int. Two trigrams may share a key; that only widens the candidates, which are verified. */
        private fun trigramKey(a: Char, b: Char, c: Char): Int = (a.code * 31 + b.code) * 31 + c.code

        /** Every (trigram of an entry's space-less name, entry index) as `key shl 32 or index`, sorted and distinct. */
        private fun buildTrigramPostings(entries: List<Entry>): LongArray {
            var n = 0
            for (e in entries) n += maxOf(0, e.text.compact.length - 2)
            val all = LongArray(n)
            var at = 0
            for ((i, e) in entries.withIndex()) {
                val c = e.text.compact
                for (k in 0..c.length - 3) all[at++] = (trigramKey(c[k], c[k + 1], c[k + 2]).toLong() shl 32) or i.toLong()
            }
            all.sort()
            var out = 0
            for (k in all.indices) if (k == 0 || all[k] != all[k - 1]) all[out++] = all[k]
            return all.copyOf(out)
        }

        private fun lowerBound(a: LongArray, key: Long): Int {
            var lo = 0
            var hi = a.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (a[mid] < key) lo = mid + 1 else hi = mid
            }
            return lo
        }

        fun build(items: List<MediaItem>): PeopleIndex {
            class Acc(val id: Int, var name: String, var profilePath: String?) {
                val acting = LinkedHashSet<String>()
                val directing = LinkedHashSet<String>()
            }
            val byId = LinkedHashMap<Int, Acc>()
            fun acc(p: dev.jellystructure.model.Person): Acc? {
                if (p.tmdbId == 0 || p.name.isBlank()) return null
                val a = byId.getOrPut(p.tmdbId) { Acc(p.tmdbId, p.name, null) }
                if (a.profilePath.isNullOrBlank()) a.profilePath = p.profilePath
                return a
            }
            for (item in items) {
                for (p in item.cast) acc(p)?.acting?.add(item.id)
                for (p in item.crew) if (p.type == DIRECTOR) acc(p)?.directing?.add(item.id)
            }
            return PeopleIndex(byId.values.map { a ->
                Entry(a.id, a.name, a.profilePath, SearchText(a.name), a.acting.toList(), a.directing.toList())
            })
        }
    }
}
