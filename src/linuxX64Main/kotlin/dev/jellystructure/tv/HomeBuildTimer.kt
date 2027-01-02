package dev.jellystructure.tv

import kotlin.time.TimeSource

/** DEB-11827 (DEB-11796, FR-2) — a Home or collection-page build over this many milliseconds writes its stage line. */
internal const val HOME_BUILD_LOG_MS = 1000L

/** DEB-12208 (DEB-11796, FR-7a) — a row, a pool or a collection that took over this many milliseconds is named in the line. */
internal const val HOME_BUILD_ROW_LOG_MS = 100L

/**
 * DEB-11827 (DEB-11796, FR-2) — where one Home / collection-page read spent its time, in the dashboard build's shape
 * (`DashboardRoutes.StepLog`). Each [lap] closes the stage that just ended, so the stages run back to back and add up to the
 * total; a stage name seen twice (a row kind that appears in several rows) accumulates. Stage names are code names — never a
 * title, a row's configured name or a user — so the line can be quoted in a finding.
 *
 * DEB-12208 (FR-7a) — [slow] also names every row, pool and collection that took over [HOME_BUILD_ROW_LOG_MS], after the stages:
 * `row <row id> <ms> ms`, with ` split <n>` (a split template made n rows) or ` pool <n>` (a pool built n candidates) after it,
 * and `collection <id> <ms> ms` in the collection rail. The id is the config's id, never a title. These nest inside the stages
 * (a row's time is already in `rows.custom`), so they are not part of the sum that adds up to the total.
 *
 * [now] is the monotonic clock in milliseconds; a test replaces it.
 */
internal class HomeBuildTimer(private val kind: String, private val now: () -> Long = monotonicMs) {
    private val started = now()
    private var last = started
    private val stages = LinkedHashMap<String, Long>()
    /** True once the read built something (a cache miss); a read answered whole from a cache writes no line, however long it took. */
    var built = false
    private val slowEntries = ArrayList<String>()

    /** The stage that just ended: the time since the previous [lap] (or the start). */
    fun lap(stage: String) {
        val t = now()
        stages[stage] = (stages[stage] ?: 0L) + (t - last)
        last = t
    }

    /**
     * DEB-12208 (FR-7a) — runs [block] and, when it took over [HOME_BUILD_ROW_LOG_MS], records `<what> <id> <ms> ms` plus whatever
     * [detail] says about the result (`split 4`, `pool 12`). Does not touch the stage laps.
     */
    fun <T> slow(what: String, id: String, detail: (T) -> String? = { null }, block: () -> T): T {
        val t0 = now()
        val result = block()
        val ms = now() - t0
        if (ms > HOME_BUILD_ROW_LOG_MS) slowEntries += "$what $id $ms ms" + (detail(result)?.let { " $it" } ?: "")
        return result
    }

    /** `home built in 1234 ms: liveItems 40 ms, … — 9 rows, 180 cards, 52000 bytes`, or null under [HOME_BUILD_LOG_MS] or with nothing built. */
    fun line(rows: Int, cards: Int, bytes: () -> Int): String? {
        val total = last - started
        if (!built || total <= HOME_BUILD_LOG_MS) return null
        return "$kind built in $total ms: " + (stages.entries.map { "${it.key} ${it.value} ms" } + slowEntries).joinToString(", ") + " — $rows rows, $cards cards, ${bytes()} bytes"
    }

    companion object {
        private val mark = TimeSource.Monotonic.markNow()
        val monotonicMs: () -> Long = { mark.elapsedNow().inWholeMilliseconds }
    }
}
