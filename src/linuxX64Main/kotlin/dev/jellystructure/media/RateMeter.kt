package dev.jellystructure.media

/**
 * DEB-11744 (DEB-11476, FR-12.6) — a measured pace for the work a job does one unit at a time (Intro & credits' episodes), so its page can say *about 14 min left*.
 * The first sample of a phase is the starting line; the pace is the units finished since it over the time since it, so one sample says nothing and the
 * page shows no estimate. A phase that starts over (the count falls, or the total changes: the heuristic pass ends and the fingerprint pass begins) starts
 * a new line. Pure, with the clock passed in, so the arithmetic is tested rather than hoped for.
 */
class RateMeter {
    private class Line(val startMs: Long, val startDone: Int, var total: Int, var done: Int, var nowMs: Long)

    private val lines = HashMap<String, Line>()

    /** Notes that [done] of [total] units were finished at [nowMs]; returns the seconds left when a pace is measured, else null. */
    fun note(key: String, done: Int, total: Int, nowMs: Long): Long? {
        val cur = lines[key]
        val line = if (cur == null || done < cur.done || total != cur.total) Line(nowMs, done, total, done, nowMs).also { lines[key] = it }
        else cur.also { it.done = done; it.nowMs = nowMs }
        return eta(line)
    }

    /** The last measured seconds left for [key], or null while there is none. */
    fun etaSeconds(key: String): Long? = lines[key]?.let { eta(it) }

    /** Seconds one unit has taken on average since the line began; null until a unit has finished since it. */
    fun secondsPerUnit(key: String): Long? {
        val l = lines[key] ?: return null
        val units = l.done - l.startDone
        val elapsed = l.nowMs - l.startMs
        return if (units > 0 && elapsed > 0) (elapsed / 1000.0 / units).toLong().coerceAtLeast(1) else null
    }

    fun forget(key: String) { lines.remove(key) }

    private fun eta(l: Line): Long? {
        val units = l.done - l.startDone
        val elapsed = l.nowMs - l.startMs
        if (units <= 0 || elapsed <= 0 || l.done >= l.total) return null
        return ((l.total - l.done) * (elapsed / 1000.0) / units).toLong().coerceAtLeast(1)
    }
}

/** DEB-11744 — what Intro & credits' fingerprint passes write as their live detail, read back for the episode count (*fingerprinting Show S01E04 (3/10)*). */
object SegmentDetail {
    private val POSITION = Regex("""\((\d+)/(\d+)\)\s*$""")

    /** The (i, n) a detail line ends with, or null for one that names no episode count (*correlating 2/9 (A × B)* ends with a pair of names). */
    fun position(detail: String?): Pair<Int, Int>? = detail?.let { POSITION.find(it) }?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }?.takeIf { (i, n) -> i in 1..n }
}
