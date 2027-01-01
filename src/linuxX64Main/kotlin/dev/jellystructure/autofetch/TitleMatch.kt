package dev.jellystructure.autofetch

/**
 * FR-4.3 *A title TMDB names exactly* (DEB-11810) — the pure part: which TMDB episode, if exactly one, an item's listed title names.
 * Both sides are compared after NFC, case folding and collapsing each whitespace run to one space, ends trimmed, and nothing else.
 */
object TitleMatch {
    /** A name made only of a number, or of one word and a number of one to three digits (*Episode 16*, *Part 2*). A four-digit year is not one. */
    private val placeholder = Regex("""^(\p{L}+ )?\d{1,3}$""")

    // Kotlin/Native has no normaliser: a base Latin letter and one combining mark compose to the precomposed letter (table generated from Unicode; Latin only).
    private val composed: Map<String, String> = mapOf(
        "A\u0300" to "\u00C0", "A\u0301" to "\u00C1", "A\u0302" to "\u00C2", "A\u0303" to "\u00C3", "A\u0308" to "\u00C4", "A\u030A" to "\u00C5",
        "A\u030C" to "\u01CD", "E\u0300" to "\u00C8", "E\u0301" to "\u00C9", "E\u0302" to "\u00CA", "E\u0303" to "\u1EBC", "E\u0308" to "\u00CB",
        "E\u030C" to "\u011A", "E\u0327" to "\u0228", "I\u0300" to "\u00CC", "I\u0301" to "\u00CD", "I\u0302" to "\u00CE", "I\u0303" to "\u0128",
        "I\u0308" to "\u00CF", "I\u030C" to "\u01CF", "O\u0300" to "\u00D2", "O\u0301" to "\u00D3", "O\u0302" to "\u00D4", "O\u0303" to "\u00D5",
        "O\u0308" to "\u00D6", "O\u030C" to "\u01D1", "U\u0300" to "\u00D9", "U\u0301" to "\u00DA", "U\u0302" to "\u00DB", "U\u0303" to "\u0168",
        "U\u0308" to "\u00DC", "U\u030A" to "\u016E", "U\u030C" to "\u01D3", "Y\u0300" to "\u1EF2", "Y\u0301" to "\u00DD", "Y\u0302" to "\u0176",
        "Y\u0303" to "\u1EF8", "Y\u0308" to "\u0178", "C\u0301" to "\u0106", "C\u0302" to "\u0108", "C\u030C" to "\u010C", "C\u0327" to "\u00C7",
        "S\u0301" to "\u015A", "S\u0302" to "\u015C", "S\u030C" to "\u0160", "S\u0327" to "\u015E", "Z\u0301" to "\u0179", "Z\u0302" to "\u1E90",
        "Z\u030C" to "\u017D", "N\u0300" to "\u01F8", "N\u0301" to "\u0143", "N\u0303" to "\u00D1", "N\u030C" to "\u0147", "N\u0327" to "\u0145",
        "R\u0301" to "\u0154", "R\u030C" to "\u0158", "R\u0327" to "\u0156", "a\u0300" to "\u00E0", "a\u0301" to "\u00E1", "a\u0302" to "\u00E2",
        "a\u0303" to "\u00E3", "a\u0308" to "\u00E4", "a\u030A" to "\u00E5", "a\u030C" to "\u01CE", "e\u0300" to "\u00E8", "e\u0301" to "\u00E9",
        "e\u0302" to "\u00EA", "e\u0303" to "\u1EBD", "e\u0308" to "\u00EB", "e\u030C" to "\u011B", "e\u0327" to "\u0229", "i\u0300" to "\u00EC",
        "i\u0301" to "\u00ED", "i\u0302" to "\u00EE", "i\u0303" to "\u0129", "i\u0308" to "\u00EF", "i\u030C" to "\u01D0", "o\u0300" to "\u00F2",
        "o\u0301" to "\u00F3", "o\u0302" to "\u00F4", "o\u0303" to "\u00F5", "o\u0308" to "\u00F6", "o\u030C" to "\u01D2", "u\u0300" to "\u00F9",
        "u\u0301" to "\u00FA", "u\u0302" to "\u00FB", "u\u0303" to "\u0169", "u\u0308" to "\u00FC", "u\u030A" to "\u016F", "u\u030C" to "\u01D4",
        "y\u0300" to "\u1EF3", "y\u0301" to "\u00FD", "y\u0302" to "\u0177", "y\u0303" to "\u1EF9", "y\u0308" to "\u00FF", "y\u030A" to "\u1E99",
        "c\u0301" to "\u0107", "c\u0302" to "\u0109", "c\u030C" to "\u010D", "c\u0327" to "\u00E7", "s\u0301" to "\u015B", "s\u0302" to "\u015D",
        "s\u030C" to "\u0161", "s\u0327" to "\u015F", "z\u0301" to "\u017A", "z\u0302" to "\u1E91", "z\u030C" to "\u017E", "n\u0300" to "\u01F9",
        "n\u0301" to "\u0144", "n\u0303" to "\u00F1", "n\u030C" to "\u0148", "n\u0327" to "\u0146", "r\u0301" to "\u0155", "r\u030C" to "\u0159",
        "r\u0327" to "\u0157"
    )

    private fun nfc(s: String): String = composed.entries.fold(s) { acc, (k, v) -> if (k in acc) acc.replace(k, v) else acc }

    fun normalise(s: String): String = nfc(s).lowercase().trim().replace(Regex("""\s+"""), " ")

    fun isPlaceholder(name: String): Boolean = placeholder.matches(normalise(name))

    /** The one episode named [title], or null for no match, two episodes with that name, or a placeholder name. */
    fun exact(title: String?, facts: List<TmdbEpisodeFact>): SeasonEpisode? {
        val t = title?.let(::normalise)?.takeIf { it.isNotEmpty() } ?: return null
        val hits = facts.filter { normalise(it.name) == t }
        if (hits.size != 1 || isPlaceholder(hits[0].name)) return null
        return SeasonEpisode(hits[0].season, hits[0].episode)
    }
}
