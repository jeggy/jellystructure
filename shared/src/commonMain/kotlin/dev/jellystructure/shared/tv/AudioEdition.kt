package dev.jellystructure.shared.tv

import kotlinx.serialization.Serializable

/**
 * DEB-10754 (FR-1, FR-4) — the owner's label for one audio track: which of a language's dubs it is.
 *
 * [kind] is one of [AudioEditionRules.KINDS] (a string, so a kind a later server adds still decodes — a client that
 * does not know it draws the year only), [year] an optional integer, [text] the owner's own words and only with kind
 * `other`. Every field is optional on the wire; an edition that carries none of them says nothing ([isEmpty]).
 */
@Serializable
data class AudioEdition(val kind: String? = null, val year: Int? = null, val text: String? = null) {
    /** Nothing to tell a track apart by — a signature and a duplicate test treat it as no edition at all. */
    val isEmpty: Boolean get() = kind == null && year == null && text.isNullOrEmpty()
}

/** The edition to read, or null for none — an empty edition is none. */
fun AudioEdition?.orNone(): AudioEdition? = this?.takeUnless { it.isEmpty }

/** FR-1 — the fixed list, the year range and the free text's limits, one definition for the server and every client. */
object AudioEditionRules {
    const val OTHER = "other"
    const val MAX_TEXT = 30
    const val MIN_YEAR = 1900

    /** The kinds in the order the editor lists them. Their words are the i18n keys `audio.edition.<kind>`. */
    val KINDS: List<String> = listOf("original", "new", "theatrical", "tv", "home_video", "restored", "remastered", OTHER)

    /** Number of Unicode code points in [s] (a surrogate pair is one). */
    fun codePoints(s: String): Int {
        var n = 0
        var i = 0
        while (i < s.length) {
            i += if (s[i].isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) 2 else 1
            n++
        }
        return n
    }

    /** The text as it is stored: trimmed. Null for blank. */
    fun cleanText(text: String?): String? = text?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Why ([kind], [year], [text]) is not a valid edition, or null when it is. [latestYear] is next year, inclusive.
     * All three null is valid (it clears an edition); the caller decides what that means.
     */
    fun problem(kind: String?, year: Int?, text: String?, latestYear: Int): String? {
        if (kind != null && kind !in KINDS) return "unknown kind '$kind'"
        if (year != null && year !in MIN_YEAR..latestYear) return "year must be between $MIN_YEAR and $latestYear"
        val t = cleanText(text)
        if (kind == OTHER) {
            if (t == null) return "Other needs a text"
        } else if (t != null) {
            return "a text is only for Other"
        }
        if (t != null) {
            if (t.any { it.isISOControl() }) return "the text must be one line without control characters"
            if (codePoints(t) > MAX_TEXT) return "the text is at most $MAX_TEXT characters"
        }
        return null
    }
}

/** One version of an ambiguous cluster, as [editionRowWords] reads it: the picker's flat [id], the cluster it sits in, its edition. */
class EditionSlot(val id: Int, val cluster: String, val edition: AudioEdition?)

/**
 * What an edition adds to its version row (DEB-10754, FR-7). [detail] is what follows the language in the row's name
 * (`Dansk · 1962`) — null when the row falls back to today's `{n}/{total}`. [chip] is the first badge, kept either way.
 */
class EditionRowWords(val detail: String?, val chip: String?)

/**
 * FR-7 — the words the picker and the TV-drawn picker put on the versions of one language that sit in an ambiguous
 * cluster ([slots]: only those). A labelled version gets its year as the detail and its kind word (or the `other` text)
 * as the chip; with no year the kind word or the text is the detail and there is no chip. An edition that says nothing
 * a client can draw (no year, and a kind it does not know) gets no entry, so its row keeps `{n}/{total}`. Two slots of
 * one cluster that would draw the same detail and chip both fall back to `{n}/{total}`, keeping the chip. [kindWord] is
 * the i18n word of one of the seven listed kinds.
 */
fun editionRowWords(slots: List<EditionSlot>, kindWord: (String) -> String): Map<Int, EditionRowWords> {
    val drawn = LinkedHashMap<Int, Pair<String, EditionRowWords>>()
    for (s in slots) {
        val e = s.edition.orNone() ?: continue
        val word = when {
            e.kind == AudioEditionRules.OTHER -> AudioEditionRules.cleanText(e.text)
            e.kind != null && e.kind in AudioEditionRules.KINDS -> kindWord(e.kind)
            else -> null
        }
        val year = e.year?.toString()
        drawn[s.id] = s.cluster to when {
            year != null -> EditionRowWords(year, word)
            word != null -> EditionRowWords(word, null)
            else -> continue
        }
    }
    val seen = drawn.values.groupingBy { (cluster, w) -> Triple(cluster, w.detail, w.chip) }.eachCount()
    return drawn.mapValues { (_, v) ->
        val (cluster, w) = v
        if ((seen[Triple(cluster, w.detail, w.chip)] ?: 0) > 1) EditionRowWords(null, w.chip) else w
    }
}
