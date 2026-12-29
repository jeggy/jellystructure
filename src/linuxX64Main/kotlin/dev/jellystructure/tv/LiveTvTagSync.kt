package dev.jellystructure.tv

import dev.jellystructure.auth.ItemTagsResult
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.log.Logger
import dev.jellystructure.nowEpochSec
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * DEB-11491 (FR-5, FR-6) — a live channel's or station's jellystructure tags reach Jellyfin, so an account's allowed and blocked tag
 * lists decide who sees it. The record is `livetv.json` (`js_tags`); this only sends a copy, and a failed send never undoes a tag.
 *
 * - **How** (FR-5). [JellyfinClient.updateItemTags] with `MusicTagSync`'s rule, `had.filter { it !in ours } + wanted`: only the names
 *   `js-tags.json` defines (plus the names a removal names, which are no longer defined once a definition is deleted) are ours to change.
 *   Jellyfin's own `Kids` and a tag set by hand in Jellyfin stay exactly as they are. Nothing is locked.
 * - **Never to an unavailable channel** (it has no item in Jellyfin), and an unknown id is nothing to send.
 * - **Checked** (FR-6). [pass] reads every available channel and sends where the record and Jellyfin differ in our names. It runs after a
 *   channel sync and at most hourly otherwise; a send that failed is found there again, never retried in a loop.
 * - **A viewer sees it at once** (FR-7). A send that answers *updated* calls [onUpdated], which drops the per-account channel cache.
 */
class LiveTvTagSync(
    private val store: LiveTvStore,
    private val jellyfin: JellyfinClient,
    private val configStore: ConfigStore,
    /** The names `js-tags.json` defines: the only tags on a Jellyfin channel that are jellystructure's to change. */
    private val definedTags: () -> Collection<String>,
    /** FR-7 — told once after any send that changed a channel in Jellyfin. */
    private val onUpdated: () -> Unit,
    private val clock: () -> Long = { nowEpochSec() * 1000L },
) {
    /** One pass at a time. A send does not wait for it: both write the same record, so what they send agrees. */
    private val mutex = Mutex()
    private var lastPassAt: Long? = null

    private class Target(val url: String, val token: String, val userId: String)

    /** Where to send, or null while Jellyfin is not configured or answers no account: the next pass finds the difference. The read is made as an account that sees every channel. */
    private suspend fun target(): Target? {
        val keys = configStore.current.apiKeys
        if (keys.jellyfinUrl.isBlank() || keys.jellyfinToken.isBlank()) return null
        val users = jellyfin.getUsersOrNull(keys.jellyfinUrl, keys.jellyfinToken) ?: return null
        val user = users.firstOrNull { it.policy.isAdministrator && it.policy.allowedTags.isEmpty() && it.policy.blockedTags.isEmpty() }
            ?: users.firstOrNull { it.policy.isAdministrator } ?: users.firstOrNull() ?: return null
        return Target(keys.jellyfinUrl, keys.jellyfinToken, user.id)
    }

    /**
     * FR-5 — send each of [channelIds] its record. [removed] are names a caller took off (or whose definition is gone) that must leave
     * Jellyfin's copy too. Returns how many channels Jellyfin has right afterwards, or that are not Jellyfin's to have.
     */
    suspend fun send(channelIds: Collection<String>, removed: Set<String> = emptySet()): Int {
        val ids = channelIds.distinct()
        if (ids.isEmpty()) return 0
        val t = target() ?: return 0
        var changed = false
        var ok = 0
        var gone = 0
        for (id in ids) {
            when (sendOne(t, id, removed)) {
                Outcome.UPDATED -> { ok++; changed = true }
                Outcome.RIGHT -> ok++
                Outcome.NOT_FOUND -> gone++
                Outcome.FAILED -> {}
            }
        }
        if (ok < ids.size) Logger.warn("live tv tags: ${ids.size - ok} of ${ids.size} channel(s) were not sent${notFoundNote(gone)}; the next pass tries again", "livetv")
        if (changed) onUpdated()
        return ok
    }

    private enum class Outcome { UPDATED, RIGHT, NOT_FOUND, FAILED }

    private suspend fun sendOne(t: Target, id: String, removed: Set<String>): Outcome {
        val ov = store.override(id) ?: return Outcome.RIGHT        // not a channel of ours: nothing to send
        if (ov.unavailable) return Outcome.RIGHT                    // no item in Jellyfin (FR-5); the tags stay in the record
        val wanted = ov.jsTags
        val ours = definedTags().toHashSet().also { it += removed; it += wanted }
        return when (jellyfin.updateItemTags(t.url, t.token, t.userId, id) { had -> had.filter { it !in ours } + wanted }) {
            ItemTagsResult.UPDATED -> Outcome.UPDATED
            ItemTagsResult.UNCHANGED -> Outcome.RIGHT
            ItemTagsResult.NOT_FOUND -> Outcome.NOT_FOUND   // counted, said once per pass; the next pass looks again
            ItemTagsResult.FAILED -> Outcome.FAILED
        }
    }

    private fun notFoundNote(n: Int) = if (n > 0) " ($n answered 404: not a channel the checking account can see now)" else ""

    /** FR-6 — the hourly look: a no-op until an hour has passed since the last pass. Returns how many channels it sent to. */
    suspend fun pass(): Int = mutex.withLock {
        val last = lastPassAt
        if (last != null && clock() - last < INTERVAL_MS) 0 else runPass()
    }

    /** FR-6 — the look that follows a channel sync. A sync is cheap and an admin page load makes one, so a pass within [AFTER_SYNC_GAP_MS] of the last is skipped. */
    suspend fun passAfterSync(): Int = mutex.withLock {
        val last = lastPassAt
        if (last != null && clock() - last < AFTER_SYNC_GAP_MS) 0 else runPass()
    }

    private suspend fun runPass(): Int {
        lastPassAt = clock()
        val t = target() ?: return 0
        val channels = store.overridesByChannelId().values.filter { !it.unavailable }
        if (channels.isEmpty()) return 0
        var repaired = 0
        var failed = 0
        var gone = 0
        var changed = false
        for (ov in channels) {
            when (sendOne(t, ov.channelId, emptySet())) {
                Outcome.UPDATED -> { repaired++; changed = true }
                Outcome.RIGHT -> {}
                Outcome.NOT_FOUND -> { gone++; failed++ }
                Outcome.FAILED -> failed++
            }
        }
        // One line for the whole pass, and none when nothing differed (DEB-7316).
        if (repaired > 0 || failed > 0) Logger.info("live tv tags: ${repaired + failed} channel(s) differed from Jellyfin, $repaired repaired${notFoundNote(gone)}", "livetv")
        if (changed) onUpdated()
        return repaired
    }

    companion object {
        const val INTERVAL_MS = 60 * 60 * 1000L
        const val AFTER_SYNC_GAP_MS = 60 * 1000L
    }
}
