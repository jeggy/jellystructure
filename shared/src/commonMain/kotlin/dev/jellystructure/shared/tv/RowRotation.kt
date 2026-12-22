package dev.jellystructure.shared.tv

/**
 * DEB-9684 — what makes Home look new each day, as pure functions of `(viewer, dayNumber, ids)`. The server serves with
 * them and the admin editor reads the same rules, so the two cannot disagree. Nothing here reads a clock or `Random`:
 * a restart, a cache rebuild or a second device of the same viewer gives the same Home all day (FR-1).
 */
object RowRotation {
    /** FR-1 — FNV-1a 64 over the UTF-8 bytes of the `|`-joined [parts]. Not `String.hashCode`, which is not specified to be stable. */
    fun fnv(vararg parts: String): ULong {
        var h = 0xcbf29ce484222325UL
        for (b in parts.joinToString("|").encodeToByteArray()) { h = h xor b.toUByte().toULong(); h *= 0x100000001b3UL }
        return h
    }

    /** FR-1 — rotation turns every 3 days (the default) or every 7. */
    val ROTATION_DAYS = listOf(3, 7)
    const val DEFAULT_ROTATION_DAYS = 3
    const val ROTATION_PROBLEM = "Rotation is every 3 or 7 days."

    /** FR-1 — `period = dayNumber / N`: the same morning for every viewer (a Thursday for N = 7). */
    fun period(dayNumber: Long, rotationDays: Int): Long = dayNumber / rotationDays.coerceAtLeast(1)

    /** FR-10 — the seed a `rotating` row orders by; the item id is appended per title by [RowOrder]. */
    fun rotatingSeed(userId: String, rowId: String, period: Long): String = "$userId|$rowId|$period"

    const val MIN_SHOWS = 1; const val MAX_SHOWS = 10
    const val MIN_MIN_TITLES = 1; const val MAX_MIN_TITLES = 30
    const val DEFAULT_POOL_SHOWS = 2

    /** FR-11 — the pick: candidates sorted by `FNV(user | pool | id)`, `shows` of them from position
     *  `(period × shows) mod n`, wrapping. With `n ≤ shows` all `n` are taken from that position, so the order rotates. */
    fun <T> poolPick(candidates: List<T>, id: (T) -> String, userId: String, pool: RowPool, rotationDays: Int, dayNumber: Long): List<T> {
        val n = candidates.size
        if (n == 0) return emptyList()
        val sorted = candidates.sortedWith(compareBy<T> { fnv(userId, pool.id, id(it)) }.thenBy { id(it) })
        val period = period(dayNumber, pool.everyDays ?: rotationDays)
        // With n ≤ shows the spec's `(p × shows) mod n` is 0 every period for n = shows (the weekly genre pool) and for n = 2, shows = 2,
        // so nothing would ever rotate; the start moves one place a period instead, which is what "the order changes" asks for.
        val start = (if (n <= pool.shows) period % n else (period * pool.shows) % n).toInt()
        return List(minOf(pool.shows, n)) { sorted[(start + it) % n] }
    }

    /** FR-13 — rotating hero picks: 0 (none, today's heroes) to 5. A candidate is rated at least [HERO_MIN_RATING]. */
    const val MAX_HERO_PICKS = 5
    const val HERO_MIN_RATING = 7.5
    const val HERO_PICKS_PROBLEM = "Rotating hero picks are 0 to 5."
    /** FR-13 — the pool id the picks are keyed by: `FNV(userId | "hero" | itemId)`. */
    const val HERO_POOL_ID = "hero"

    /** FR-13 — [heroDaily] picks from [candidates] by FR-11's cycle, the layout's [rotationDays] as the period. */
    fun <T> heroPick(candidates: List<T>, id: (T) -> String, userId: String, heroDaily: Int, rotationDays: Int, dayNumber: Long): List<T> =
        if (heroDaily <= 0) emptyList()
        else poolPick(candidates, id, userId, RowPool(HERO_POOL_ID, shows = heroDaily), rotationDays, dayNumber)

    private val DAYS_IN_MONTH = intArrayOf(31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)   // February's 29: `02-29` is a valid date (FR-9)

    /** `MM-DD` as `month × 100 + day`, or null when it is not a date of some year. */
    fun monthDay(text: String): Int? {
        if (text.length != 5 || text[2] != '-') return null
        val m = text.substring(0, 2).toIntOrNull() ?: return null
        val d = text.substring(3, 5).toIntOrNull() ?: return null
        if (m !in 1..12 || d !in 1..DAYS_IN_MONTH[m - 1]) return null
        return m * 100 + d
    }

    /** FR-9 — is the local date (month, day) inside [window]? Absent window = always; `from` after `to` wraps the new year.
     *  `02-29` can only match in a leap year because no other year has that date to ask about. */
    fun inWindow(window: RowWindow?, month: Int, day: Int): Boolean {
        if (window == null) return true
        val from = monthDay(window.from) ?: return true
        val to = monthDay(window.to) ?: return true
        val today = month * 100 + day
        return if (from <= to) today in from..to else today >= from || today <= to
    }

    const val WINDOW_PROBLEM = "Show between needs two dates as MM-DD."
    const val SYSTEM_ROW_PROBLEM = "Continue Watching, Newly Added and Recommended always show; they cannot rotate or have dates."
    const val COLLECTION_ROW_PROBLEM = "Rotation and dates are for Home rows."

    fun usesRotation(row: RowConfig): Boolean = row.pool != null || row.window != null || row.sort?.by == RowOrder.SORT_ROTATING

    /** FR-12 — `null` when fine. [pools] = the layout's pool ids for a Home row, `null` for a row of a collection. */
    fun problem(row: RowConfig, pools: Set<String>?): String? {
        if (!usesRotation(row)) return null
        if (row.kind == RowKind.CONTINUE || row.kind == RowKind.NEWLY_ADDED || row.kind == RowKind.RECOMMENDED) return SYSTEM_ROW_PROBLEM
        if (pools == null) return COLLECTION_ROW_PROBLEM
        row.window?.let { if (monthDay(it.from) == null || monthDay(it.to) == null) return WINDOW_PROBLEM }
        row.pool?.let { if (it !in pools) return "Row '${row.title ?: row.id}' is in pool '$it', which this layout does not have." }
        return null
    }

    /** FR-11 — the limits on a pool. */
    fun problem(pool: RowPool): String? {
        val label = pool.name.ifBlank { pool.id }
        if (pool.id.isBlank()) return "Every pool must have an id."
        if (pool.shows !in MIN_SHOWS..MAX_SHOWS) return "Pool '$label' shows between $MIN_SHOWS and $MAX_SHOWS rows."
        if (pool.everyDays != null && pool.everyDays !in ROTATION_DAYS) return ROTATION_PROBLEM
        if (pool.minTitles !in MIN_MIN_TITLES..MAX_MIN_TITLES) return "Pool '$label' needs a floor of $MIN_MIN_TITLES to $MAX_MIN_TITLES titles."
        return null
    }
}
