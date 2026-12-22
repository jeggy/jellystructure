package dev.jellystructure.shared.tv

/**
 * Phase 225 — THE resolver for how a content row lines up. One function, used by the server to build the
 * row and by the admin editor to preview it, so the two cannot disagree. No comparator exists anywhere
 * else (FR-225-2).
 *
 *     pinsInOrder(pinned ∩ matches)  ++  (matches \ pins) sorted by (sort.by, sort.descending) then name
 *
 * then `take(limit)`. An absent [RowSort] is TODAY'S order exactly — newest first, ties by plain title —
 * which is what makes an untouched config produce the identical row (acceptance 1). An explicit sort
 * breaks ties on the sort name (Jellyfin's `SortName`, falling back to the title — FR-225-3).
 */
object RowOrder {
    const val DEFAULT_LIMIT = 30
    const val MIN_LIMIT = 3
    const val SPLIT_FRANCHISE = "franchise"   // DEB-2837 (FR-6.1)
    const val SPLIT_KEYWORD = "keyword"; const val SPLIT_DIRECTOR = "director"; const val SPLIT_ACTOR = "actor"   // DEB-9684 (FR-8)
    val SPLITS = listOf(SPLIT_FRANCHISE, SPLIT_KEYWORD, SPLIT_DIRECTOR, SPLIT_ACTOR)   // RowConfig.splitBy's values
    const val SORT_ROTATING = "rotating"   // DEB-9684 (FR-10) — a fresh order each rotation period for each viewer
    val KEYS = listOf("added", "title", "year", "size", "rating", SORT_ROTATING)   // Phase 268 (FR-268-6) — size; DEB-2837 (FR-4) — rating

    fun effectiveLimit(limit: Int?): Int = limit?.takeIf { it in MIN_LIMIT..DEFAULT_LIMIT } ?: DEFAULT_LIMIT

    fun <T> resolve(
        matches: List<T>,
        sort: RowSort?,
        pinned: List<String>,
        limit: Int?,
        id: (T) -> String?,
        added: (T) -> Long,
        year: (T) -> Int?,
        title: (T) -> String,
        sortName: (T) -> String?,
        size: (T) -> Long? = { null },   // Phase 268 — the title's size on disk (its `sizeBytes()`)
        rating: (T) -> Double? = { null },   // DEB-2837 (FR-4) — the title's `ratingScore()`
        rotatingSeed: String? = null,   // DEB-9684 (FR-10) — [RowRotation.rotatingSeed]; read by the `rotating` key only
    ): List<T> = resolveAll(matches, sort, pinned, id, added, year, title, sortName, size, rating, rotatingSeed).take(effectiveLimit(limit))

    /** The whole match set in the row's order, UNCAPPED — what the editor previews and picks from, and what
     *  [resolve] takes its first `limit` of. */
    fun <T> resolveAll(
        matches: List<T>,
        sort: RowSort?,
        pinned: List<String>,
        id: (T) -> String?,
        added: (T) -> Long,
        year: (T) -> Int?,
        title: (T) -> String,
        sortName: (T) -> String?,
        size: (T) -> Long? = { null },
        rating: (T) -> Double? = { null },
        rotatingSeed: String? = null,
    ): List<T> {
        val name: (T) -> String = { (sortName(it)?.takeIf { s -> s.isNotBlank() } ?: title(it)).lowercase() }
        val comparator: Comparator<T> = when {
            sort == null -> compareByDescending<T> { added(it) }.thenBy { title(it) }          // today, byte for byte
            sort.by == "title" -> if (sort.descending) compareByDescending<T> { name(it) } else compareBy<T> { name(it) }
            sort.by == "year" -> (if (sort.descending) compareByDescending<T> { year(it) ?: 0 } else compareBy<T> { year(it) ?: 0 }).thenBy { name(it) }
            // Phase 268 (FR-268-6) — unknown sizes last in either direction, then by name.
            sort.by == "size" -> compareBy<T> { size(it) == null }
                .then(Comparator { a, b -> val x = size(a) ?: 0L; val y = size(b) ?: 0L; if (sort.descending) y.compareTo(x) else x.compareTo(y) })
                .thenBy { name(it) }
            // DEB-2837 (FR-4) — unrated (or too thinly voted) titles last in either direction, then by name.
            sort.by == "rating" -> compareBy<T> { rating(it) == null }
                .then(Comparator { a, b -> val x = rating(a) ?: 0.0; val y = rating(b) ?: 0.0; if (sort.descending) y.compareTo(x) else x.compareTo(y) })
                .thenBy { name(it) }
            // DEB-9684 (FR-10) — FNV(user | row | period | item), `descending` ignored. Without a seed (no viewer) it is today's order.
            sort.by == SORT_ROTATING && rotatingSeed != null -> compareBy<T> { RowRotation.fnv(rotatingSeed, id(it) ?: "") }.thenBy { name(it) }
            sort.by == SORT_ROTATING -> compareByDescending<T> { added(it) }.thenBy { name(it) }
            else -> (if (sort.descending) compareByDescending<T> { added(it) } else compareBy<T> { added(it) }).thenBy { name(it) }
        }
        if (pinned.isEmpty()) return matches.sortedWith(comparator)
        val byId = HashMap<String, T>()
        for (m in matches) id(m)?.let { if (it !in byId) byId[it] = m }
        val pins = pinned.distinct().mapNotNull { byId[it] }              // FR-225-5: a stale id is simply absent here
        val pinnedIds = pins.mapNotNull(id).toSet()
        return pins + matches.filter { id(it) !in pinnedIds }.sortedWith(comparator)
    }

    /** FR-225-11 — `null` when fine, else the sentence the config route answers 400 with. */
    fun problem(row: RowConfig): String? {
        // DEB-2837 (FR-6.1, FR-8), DEB-9684 (FR-8) — a split is by franchise, theme, director or actor, and a system row cannot be split.
        row.splitBy?.let {
            val system = row.kind == RowKind.CONTINUE || row.kind == RowKind.NEWLY_ADDED
            if (it !in SPLITS || system) return "Row '${row.title ?: row.id}': " +
                if (system) "a system row cannot be split into one row per ${RowSplit.word(it.takeIf { s -> s in SPLITS } ?: SPLIT_FRANCHISE)}."
                else "split_by must be one of ${SPLITS.joinToString(", ")}, or absent."
            if (it == SPLIT_KEYWORD && RowSplit.themes(row.effectiveQuery()).isEmpty()) return RowSplit.KEYWORD_PROBLEM
        }
        RowRotation.problem(row, null)?.takeIf { row.kind == RowKind.CONTINUE || row.kind == RowKind.NEWLY_ADDED || row.kind == RowKind.RECOMMENDED }?.let { return it }   // DEB-9684 (FR-12)
        val touched = row.sort != null || row.pinned.isNotEmpty() || row.limit != null
        if (!touched) return null
        val label = row.title ?: row.id
        if (row.kind == RowKind.CONTINUE || row.kind == RowKind.NEWLY_ADDED) return "Row '$label' is a system row and cannot be given an order."   // FR-225-7
        row.sort?.let { if (it.by !in KEYS) return "Row '$label': sort must be one of ${KEYS.joinToString(", ")}." }
        row.limit?.let { if (it !in MIN_LIMIT..DEFAULT_LIMIT) return "Row '$label': a row shows between $MIN_LIMIT and $DEFAULT_LIMIT titles." }
        if (row.pinned.distinct().size > effectiveLimit(row.limit)) return "Row '$label': more hand-picks than the row shows (${effectiveLimit(row.limit)})."
        return null
    }

    /** The order in words — never "asc"/"desc" (FR-225-9/10). */
    fun directionWords(by: String, descending: Boolean, rotationDays: Int = 3): String = when (by) {
        "title" -> if (descending) "Z → A" else "A → Z"
        "year" -> if (descending) "newest release first" else "oldest release first"
        "size" -> if (descending) "largest first" else "smallest first"
        "rating" -> if (descending) "best-rated first" else "lowest-rated first"
        SORT_ROTATING -> if (rotationDays == 7) "a new order every week" else "a new order every $rotationDays days"
        else -> if (descending) "newest first" else "oldest first"
    }

    /** FR-225-10 — the row-list suffix; empty for the default order and count. */
    fun summary(row: RowConfig, rotationDays: Int = 3): String {
        // DEB-2837 (FR-6.6) — a split row has no sort or hand-picks to describe; the franchise count is added by the caller.
        if (row.splitBy == SPLIT_FRANCHISE) return listOf("One row per franchise", row.limit?.takeIf { it != DEFAULT_LIMIT }?.let { "shows $it" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
        // DEB-9684 (FR-8) — a row split by theme or person keeps its sort; its hand-picks are ignored, so they are not described.
        val split = row.splitBy?.takeIf { it in SPLITS }
        val sort = row.sort ?: RowSort()
        val pins = if (split != null) 0 else row.pinned.distinct().size
        val order = when {
            pins > 0 -> "$pins hand-picked, then " + (if (sort.by == "title") "title " else "") + directionWords(sort.by, sort.descending, rotationDays)
            sort == RowSort() -> ""
            sort.by == "title" -> "title " + directionWords(sort.by, sort.descending, rotationDays)
            else -> directionWords(sort.by, sort.descending, rotationDays)
        }
        val shows = row.limit?.takeIf { it != DEFAULT_LIMIT }?.let { "shows $it" }.orEmpty()
        return listOf(split?.let { "One row per ${RowSplit.word(it)}" }.orEmpty(), order, shows).filter { it.isNotEmpty() }.joinToString(" · ")
    }
}
