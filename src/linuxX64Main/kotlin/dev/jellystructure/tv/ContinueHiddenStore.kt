package dev.jellystructure.tv

import dev.jellystructure.db.JellystructureDb

/**
 * DEB-5840 (FR-1, FR-3) — the titles a viewer took out of their own Continue Watching row, per Jellyfin user.
 *
 * Each user's rows are read from `continue_hidden` once and then held in memory, written through, so a feed build never reads the
 * database (FR-1). Users and item ids are keyed in their normalised form (32 hex digits), so a row stored from a dashed id is found by
 * a bare one. The table holds a viewer's choice, never playstate: nothing here reaches Jellyfin.
 */
class ContinueHiddenStore(
    private val db: JellystructureDb,
    private val clock: () -> Long = ::nowMs,
) {
    /** One hidden title: the entry's `lastActivityAt` when it was hidden, and the server clock then. */
    data class Hidden(val activityAt: Long, val hiddenAt: Long) {
        /** FR-3 — a play must move the entry's activity past this to bring the title back. */
        val threshold: Long get() = maxOf(activityAt, hiddenAt)
    }

    private val queries get() = db.continueHiddenQueries
    private val cache = dev.jellystructure.ops.LockedMap<String, Map<String, Hidden>>()

    /** The user's rows, item id (normalised) → [Hidden]. Read from the database on the first ask for a user. */
    fun rowsFor(userId: String): Map<String, Hidden> {
        val user = normalizeGuid(userId)
        cache[user]?.let { return it }
        val read = queries.forUser(user) { item, activityAt, hiddenAt -> item to Hidden(activityAt, hiddenAt) }.executeAsList().toMap()
        // A write that landed while this read ran wins: getOrPut keeps what is already there.
        return cache.getOrPut(user) { read }
    }

    /** FR-2 — the viewer hid [itemId] and its [lastActivityAt] has not moved past the threshold since. */
    fun isHidden(userId: String, itemId: String, lastActivityAt: Long): Boolean {
        val row = rowsFor(userId)[normalizeGuid(itemId)] ?: return false
        return lastActivityAt <= row.threshold
    }

    /** FR-1 — hides [itemId], recording [activityAt] (the entry's `lastActivityAt` now) and the server clock. Idempotent. */
    fun hide(userId: String, itemId: String, activityAt: Long) {
        val user = normalizeGuid(userId)
        val item = normalizeGuid(itemId)
        val row = Hidden(activityAt, clock())
        rowsFor(user)
        queries.put(user, item, row.activityAt, row.hiddenAt)
        cache.update(user) { (it ?: emptyMap()) + (item to row) }
    }

    /** FR-4 — `hidden: false`, and FR-3's delete once a play has brought the title back. Idempotent. */
    fun restore(userId: String, itemId: String) {
        val user = normalizeGuid(userId)
        val item = normalizeGuid(itemId)
        rowsFor(user)
        queries.remove(user, item)
        cache.update(user) { (it ?: emptyMap()) - item }
    }

    /** DEB-2675 — a removed user's rows are gone from the database; this drops what memory holds. */
    fun forget(normalisedUserId: String) {
        cache.removeIf { k, _ -> normalizeGuid(k) == normalisedUserId }
    }
}

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
private fun nowMs(): Long = platform.posix.time(null) * 1000L
