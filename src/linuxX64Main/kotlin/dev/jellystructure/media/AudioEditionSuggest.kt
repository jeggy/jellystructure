package dev.jellystructure.media

import dev.jellystructure.shared.tv.AudioEdition
import dev.jellystructure.shared.tv.AudioEditionRules
import dev.jellystructure.shared.tv.VersionInput
import dev.jellystructure.shared.tv.groupVersions
import dev.jellystructure.shared.tv.orNone

/**
 * DEB-10766 (DEB-10754 FR-8) — suggestions read from a file's own audio track titles. Pure: titles, languages and scanned order in,
 * an edition (or none) per track out, so it is tested without a file. The result only ever pre-fills the Tracks editor and the Audio
 * versions list: it is never served to Ravilo and never stored until the owner confirms it. Nothing is invented from the codec or the
 * channel count.
 */
object AudioEditionSuggest {
    /** One audio track as the suggestion reads it, in scanned order. [edition] is the track's live label, if the owner gave one. */
    data class In(val title: String?, val language: String?, val forced: Boolean = false, val isDefault: Boolean = false, val edition: AudioEdition? = null)

    /** Rule 2, in order: `re-dub` and `new dub` first, `original` second, … The first rule that matches wins. */
    private val KIND_RULES: List<Pair<Regex, String>> = listOf(
        Regex("""\bre-?dub\w*|\bnew dub\b|\bre-?record(?:ed|ing)?\b|\bny (?:tale|dubbing)\b|\bnyindspil\w*|\bnýggj talsetan\b""", RegexOption.IGNORE_CASE) to "new",
        Regex("""\boriginal\b""", RegexOption.IGNORE_CASE) to "original",
        Regex("""\btheatrical\b|\bcinema\b|\bbiograf\w*""", RegexOption.IGNORE_CASE) to "theatrical",
        Regex("""\btv[- ]?version\b|\bbroadcast\b|\btv[- ]?mix\b""", RegexOption.IGNORE_CASE) to "tv",
        Regex("""\brestor\w*|\brestaur\w*""", RegexOption.IGNORE_CASE) to "restored",
        Regex("""\bremaster\w*""", RegexOption.IGNORE_CASE) to "remastered",
    )

    private val NUMBER = Regex("""\d+""")
    private val UNIT_AFTER = Regex("""^\s*(?:kbps|kb/s|kbit|khz|hz)""", RegexOption.IGNORE_CASE)

    /**
     * Rule 1 — the first 4-digit number from 1900 to [latestYear] in [title] (a `~`, `ca.`, `c.`, `from`, `fra` or `frá` before it is just
     * words around it). A number is skipped when it is part of a longer word or number, or a resolution (`1920x1080`, `x1920`, `1080p`, `1080i`),
     * a bitrate (`1920 kbps`, `1920 kb/s`) or a sample rate (`1920 Hz`, `1920 kHz`) sits right next to it.
     */
    fun yearOf(title: String?, latestYear: Int): Int? {
        if (title.isNullOrBlank()) return null
        for (m in NUMBER.findAll(title)) {
            if (m.value.length != 4) continue
            val year = m.value.toInt()
            if (year < AudioEditionRules.MIN_YEAR || year > latestYear) continue
            val before = title.getOrNull(m.range.first - 1)
            val after = title.getOrNull(m.range.last + 1)
            // A letter or digit stuck to the number makes it part of something else: `x1920`, `1920x`, `1080p`, `1080i`, `h1962`.
            if (before != null && before.isLetterOrDigit()) continue
            if (after != null && after.isLetterOrDigit()) continue
            if (UNIT_AFTER.containsMatchIn(title.substring(m.range.last + 1))) continue
            return year
        }
        return null
    }

    /** Rule 2 — the first kind rule that matches [title]. VHS, DVD, Blu-ray and LaserDisc name where a track was taken from, not which dub it is: they match nothing. */
    fun kindOf(title: String?): String? {
        if (title.isNullOrBlank()) return null
        for ((re, kind) in KIND_RULES) if (re.containsMatchIn(title)) return kind
        return null
    }

    /**
     * One suggestion per track of [tracks] (index-aligned; null = nothing to suggest, and always null for a track that already has a live
     * edition). [latestYear] is next year. Rule 3: in an ambiguous cluster where every member has a year, a member no kind rule matched gets
     * `original` when its year is the cluster's earliest, `new` otherwise.
     */
    fun suggest(tracks: List<In>, latestYear: Int): List<AudioEdition?> {
        val years = tracks.map { it.edition?.year ?: yearOf(it.title, latestYear) }
        val kinds = tracks.map { it.edition?.kind ?: kindOf(it.title) }
        val byRule = kinds.toMutableList()
        // Rule 3 — a cluster is (language, kind, region) as the picker groups it, after FR-10's collapse: the very function Ravilo draws with.
        val groups = groupVersions(tracks.map { VersionInput(it.language, it.title, it.forced, it.isDefault, it.edition) })
        for (group in groups) {
            for (cluster in group.versions.groupBy { it.kind to it.region?.code }.values) {
                if (cluster.size < 2) continue
                val members = cluster.map { it.flatIndex }
                if (members.any { years[it] == null }) continue
                val earliest = members.minOf { years[it]!! }
                for (i in members) if (byRule[i] == null) byRule[i] = if (years[i] == earliest) "original" else "new"
            }
        }
        return tracks.mapIndexed { i, t ->
            if (t.edition.orNone() != null) null
            else AudioEdition(kind = byRule[i], year = years[i]).orNone()
        }
    }
}
