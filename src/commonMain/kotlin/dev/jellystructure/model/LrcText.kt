package dev.jellystructure.model

/**
 * 277 (FR-277-8a, DEB-7427) — the words of an LRC file, with the timing removed. One pure function so the lyrics
 * step and its tests share it.
 */
object LrcText {
    private val ID_TAG = Regex("""^\[(ar|ti|al|au|by|length|offset|re|ve|#):[^\]]*]$""", RegexOption.IGNORE_CASE)
    private val LINE_TAG = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d+))?]""")
    private val WORD_TAG = Regex("""<\d+:\d{1,2}(?:[.:]\d+)?>""")

    /** The tag's time in hundredths of a second (a fraction of any length counts as a fraction of a second). */
    private fun timeOf(m: MatchResult): Long {
        val frac = m.groupValues[3]
        val cs = if (frac.isEmpty()) 0L else (frac + "00").take(2).toLong()
        return (m.groupValues[1].toLong() * 60 + m.groupValues[2].toLong()) * 100 + cs
    }

    /**
     * ID-tag lines are dropped, `[mm:ss.xx]` line tags and `<mm:ss.xx>` word tags are removed, a line carrying several
     * line tags appears once per tag in time order, verse gaps stay, and the leading and trailing blank lines go.
     * A text with no tags comes back as it was (less those blank edges).
     */
    fun strip(lrc: String): String {
        val entries = ArrayList<Pair<Long, String>>()
        var last = 0L
        for (raw in lrc.replace("\r\n", "\n").replace('\r', '\n').trim('\n').split('\n')) {
            val line = raw.trim()
            if (ID_TAG.matches(line)) continue
            // The tags that open the line; whatever follows is the text.
            var rest = line
            val times = ArrayList<Long>()
            while (true) {
                val m = LINE_TAG.find(rest)
                if (m == null || m.range.first != 0) break
                times += timeOf(m)
                rest = rest.substring(m.range.last + 1).trimStart()
            }
            if (times.isEmpty()) { entries += last to withoutWordTags(raw.trimEnd()); continue }
            val text = withoutWordTags(rest)
            for (t in times) entries += t to text
            last = times.last()
        }
        return entries.sortedBy { it.first }.map { it.second }.joinToString("\n").trim('\n')
    }

    private fun withoutWordTags(s: String): String =
        if (WORD_TAG.containsMatchIn(s)) WORD_TAG.replace(s, "").replace(Regex(" {2,}"), " ").trim() else s
}
