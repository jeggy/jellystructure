package dev.jellystructure.tv

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.shared.tv.RecentSearch
import dev.jellystructure.shared.tv.RecentSearches

/**
 * DEB-5842 (FR-6, FR-10, FR-11) — a viewer's last ten searches, kept on the account so every device signed in to that
 * profile shows the same list.
 *
 * The user is always the caller's own Jellyfin user id from the device token, in its normalised form, so a profile only ever
 * reads, writes or clears its own list. A query is never logged here, not even on a failure (FR-11): nothing in this class
 * names one in a message.
 */
class RecentSearchStore(
    private val db: JellystructureDb,
    private val clock: () -> Long = ::nowMs,
) {
    private val queries get() = db.recentSearchQueries

    /** The user's list, newest first, at most [KEEP]. */
    fun list(userId: String): RecentSearches = RecentSearches(
        queries.newest(normalizeGuid(userId)) { query, at -> RecentSearch(query = query, searchedAt = at) }.executeAsList(),
    )

    /**
     * Records [raw] for the user and answers the updated list. A repeat (same text, ignoring case) is the same row, so it
     * moves to the top. The write and the trim to [KEEP] run in one transaction, so there is never an eleventh row. A query
     * that is empty, or longer than [MAX_LENGTH] after trimming, is not stored and the list comes back unchanged.
     */
    fun record(userId: String, raw: String): RecentSearches {
        val user = normalizeGuid(userId)
        val query = raw.trim()
        if (query.isEmpty() || query.length > MAX_LENGTH) return list(userId)
        db.transaction {
            queries.put(user, query.lowercase(), query, clock())
            queries.trim(user)
        }
        return list(userId)
    }

    /** Deletes every row the user has. Idempotent. */
    fun clear(userId: String): RecentSearches {
        queries.clear(normalizeGuid(userId))
        return RecentSearches()
    }

    companion object {
        const val KEEP = 10
        const val MAX_LENGTH = 100
    }
}

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
private fun nowMs(): Long = platform.posix.time(null) * 1000L
