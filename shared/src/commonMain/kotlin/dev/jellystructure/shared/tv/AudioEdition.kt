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
