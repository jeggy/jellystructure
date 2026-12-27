package dev.jellystructure.model

/** DEB-11095 (DEB-11072 FR-1) — where a home video's recorded date came from, as [MediaItem.recordedSource] stores it. */
enum class RecordedSource(val key: String) {
    OWNER("owner"), FILE("file"), JELLYFIN("jellyfin");
    companion object { fun ofKey(key: String?): RecordedSource? = entries.firstOrNull { it.key == key } }
}

/** A resolved recorded date: [value] is `YYYY`, `YYYY-MM` or `YYYY-MM-DD`. */
data class Recorded(val value: String, val source: RecordedSource) {
    val year: Int get() = value.take(4).toInt()
}

/**
 * DEB-11095 (DEB-11072 FR-1, FR-2) — a home video's recorded date: parsing what the owner types, reading the file's own tags, and the one
 * resolution order (owner, file with Jellyfin's year, Jellyfin's year, none). Pure, so the admin page validates with the same rule the server does.
 */
object RecordedDate {
    /** The tags the file's date is read from, in order (`ffprobe -show_format`'s `format.tags`). */
    val FILE_TAGS = listOf("creation_time", "com.apple.quicktime.creationdate", "date")

    private val placeholders = setOf("1904-01-01", "1970-01-01")
    private val typed = Regex("""^(\d{4})(?:-(\d{2})(?:-(\d{2}))?)?$""")

    /** What the owner typed, trimmed, when it is a real `YYYY`, `YYYY-MM` or `YYYY-MM-DD` from 1900 on; null otherwise. */
    fun parse(text: String): String? {
        val m = typed.matchEntire(text.trim()) ?: return null
        val y = m.groupValues[1].toInt()
        val mo = m.groupValues[2].takeIf { it.isNotEmpty() }?.toInt()
        val d = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()
        if (y < 1900) return null
        if (mo != null && mo !in 1..12) return null
        if (d != null && d !in 1..daysIn(y, mo!!)) return null
        return text.trim()
    }

    /**
     * The file's date: the UTC calendar day of the first of [FILE_TAGS] that parses to a real day, as `YYYY-MM-DD`. A stamp before 1900, the
     * QuickTime or Unix epoch day or a day after [today] (`YYYY-MM-DD`, the scan's own date) is a placeholder and is passed over for the next tag.
     */
    fun fileDay(tags: Map<String, String>, today: String): String? {
        val byName = tags.mapKeys { it.key.lowercase() }
        for (name in FILE_TAGS) {
            val day = byName[name]?.let(::utcDay) ?: continue
            if (day.take(4).toInt() < 1900 || day in placeholders || day > today) continue
            return day
        }
        return null
    }

    /** FR-1's order. [owner] is the owner's value as stored (already valid); [fileDay] is [fileDay]'s answer; [jellyfinYear] Jellyfin's `ProductionYear`. */
    fun resolve(owner: String?, fileDay: String?, jellyfinYear: Int?): Recorded? {
        owner?.let(::parse)?.let { return Recorded(it, RecordedSource.OWNER) }
        if (fileDay != null && (jellyfinYear == null || fileDay.take(4).toInt() == jellyfinYear)) return Recorded(fileDay, RecordedSource.FILE)
        return jellyfinYear?.let { Recorded(it.toString().padStart(4, '0'), RecordedSource.JELLYFIN) }
    }

    private val stamp = Regex("""^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2})(?:[.,]\d+)?)?\s*(Z|[+-]\d{2}(?::?\d{2})?)?)?$""")

    /** `YYYY-MM-DD` of the stamp in UTC, or null when it is not a full date. A stamp with no time of day is taken as the day it names. */
    internal fun utcDay(raw: String): String? {
        val m = stamp.matchEntire(raw.trim()) ?: return null
        val y = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt(); val d = m.groupValues[3].toInt()
        if (mo !in 1..12 || d !in 1..daysIn(y, mo)) return null
        var days = daysFromCivil(y, mo, d)
        if (m.groupValues[4].isNotEmpty()) {
            val minutes = m.groupValues[4].toInt() * 60 + m.groupValues[5].toInt()
            val zone = m.groupValues[7]
            val offset = if (zone.isEmpty() || zone == "Z") 0 else {
                val digits = zone.drop(1).replace(":", "")
                (digits.take(2).toInt() * 60 + (digits.drop(2).toIntOrNull() ?: 0)) * (if (zone[0] == '-') -1 else 1)
            }
            days += (minutes - offset).floorDiv(1440)
        }
        return civilFromDays(days)
    }

    private fun daysIn(y: Int, m: Int): Int = when (m) {
        2 -> if (y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    // Hinnant's days-from-civil and its inverse, as util/IsoDate.kt has them for the linuxX64 side.
    private fun daysFromCivil(y: Int, m: Int, d: Int): Long {
        val yy = if (m <= 2) y - 1 else y
        val era = (if (yy >= 0) yy else yy - 399) / 400
        val yoe = yy - era * 400
        val doy = (153 * (if (m > 2) m - 3 else m + 9) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era.toLong() * 146097L + doe - 719468L
    }

    private fun civilFromDays(days: Long): String {
        val z = days + 719_468L
        val era = z.floorDiv(146_097L)
        val doe = z - era * 146_097L
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        val y = yoe + era * 400 + (if (m <= 2) 1 else 0)
        return "${y.toString().padStart(4, '0')}-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
    }
}
