package dev.jellystructure.shared.tv

/**
 * R212 / DEB-5697 (FR-61) — the rules a saved Home feed is kept by, shared by Android TV's `HomeSnapshotCache` and the Samsung's
 * `ScreenHomeSnapshot`: a snapshot older than this is treated as absent (phase-R212 FR-RV-R212-4) — a starting point, not load-bearing.
 */
const val SNAPSHOT_STALE_AFTER_MS: Long = 7L * 24 * 60 * 60 * 1000

/** Defensive backstop (phase-R212 "Storage guardrails"): a realistic Home feed encodes to well under this, and a larger one is not saved. */
const val SNAPSHOT_MAX_BYTES: Long = 2L * 1024 * 1024

/**
 * Pure staleness check (FR-RV-R212-4). `nowEpochMs` is a parameter so tests can pin "now"; callers pass the real time. A negative age
 * (clock skew) is stale, not fresh.
 */
fun isSnapshotFresh(savedAtEpochMs: Long, nowEpochMs: Long): Boolean = (nowEpochMs - savedAtEpochMs) in 0..SNAPSHOT_STALE_AFTER_MS

/** The size guard: an encoded snapshot over [SNAPSHOT_MAX_BYTES] is not written. */
fun exceedsSnapshotSizeCap(json: String): Boolean = json.length.toLong() > SNAPSHOT_MAX_BYTES

/** DEB-11831 (FR-4) — the most cards a saved row keeps when the feed is over the cap. */
const val SNAPSHOT_TRIM_ROW_CARDS: Int = 20

/**
 * An over-cap feed is trimmed, never skipped: the heroes and the rows stay in order, each row cut to its first [SNAPSHOT_TRIM_ROW_CARDS]
 * cards; if that is still over [maxBytes], rows drop from the end until it fits. A feed that fits is returned as it is. Null when even an empty
 * row list does not fit. [encode] is the caller's own encoding, so the size is the size that would be written.
 */
fun trimToFit(feed: HomeFeed, encode: (HomeFeed) -> String, maxBytes: Long = SNAPSHOT_MAX_BYTES): HomeFeed? {
    fun fits(f: HomeFeed) = encode(f).length.toLong() <= maxBytes
    if (fits(feed)) return feed
    var trimmed = feed.copy(rows = feed.rows.map { it.copy(items = it.items.take(SNAPSHOT_TRIM_ROW_CARDS)) })
    while (!fits(trimmed)) {
        if (trimmed.rows.isEmpty()) return null
        trimmed = trimmed.copy(rows = trimmed.rows.dropLast(1))
    }
    return trimmed
}
