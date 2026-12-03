package dev.jellystructure.music

import dev.jellystructure.auth.ItemTagsResult
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.log.Logger
import dev.jellystructure.nowEpochSec
import dev.jellystructure.tv.normalizeGuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.AtomicReference

/**
 * DEB-7166 (FR-1 to FR-4) — a song's or an album's jellystructure tags reach Jellyfin, so an account's allowed and blocked lists
 * decide who can find and play it. The record is `music_js_tag`; this only sends a copy, and a failed send never undoes a tag.
 *
 * - **How** (FR-2). An album gets its `<tag>`s in `album.nfo` and one refresh, which is the films' pattern. A song has no NFO in
 *   Jellyfin, so its `Tags` go through the item update ([JellyfinClient.updateItemTags], a read-modify-write that locks nothing).
 *   An album whose NFO is not ours to write (another tool's file with `overwrite_nfo` off, or no matched folder) goes through the
 *   item update too, and the file stays as it is. A tag on the Jellyfin item that is not one of `js-tags.json`'s names is kept.
 * - **When** (FR-3). [note] is told by [MusicStore.onJsTagsChanged] after every writer's change and sends at once, one update per
 *   item however many tags a bulk change put on it. [afterScan] sends for what the scan made new. Nothing refreshes the library.
 * - **Checked** (FR-4). [pass] compares the record with what Jellyfin answers for each tag and repairs a difference the same
 *   way. It runs at most hourly and after each `scan_music`; a send that failed is found there again, never retried in a loop.
 */
class MusicTagSync(
    private val store: MusicStore,
    private val media: MusicMediaService,
    private val configStore: ConfigStore,
    private val jellyfin: JellyfinClient,
    /** The names `js-tags.json` defines: the only tags on a Jellyfin item that are jellystructure's to change. */
    private val definedTags: () -> Collection<String>,
    /** Where [note] sends from. Null queues only, and a test calls [drain]. */
    private val scope: CoroutineScope? = null,
    private val clock: () -> Long = { nowEpochSec() * 1000L },
) {
    private val pending = AtomicReference<Map<String, MusicJsTagChange>>(emptyMap())
    private val mutex = Mutex()
    private var lastPassAt: Long? = null

    /** Start listening to the store. */
    fun attach() { store.onJsTagsChanged = ::note }

    /** FR-3 — queue what a writer changed, and send it. Never blocks: the store calls this under its write lock. */
    fun note(changes: List<MusicJsTagChange>) {
        val music = changes.filter { it.kind == MusicJsTagRow.ALBUM || it.kind == MusicJsTagRow.TRACK }
        if (music.isEmpty()) return
        while (true) {
            val before = pending.value
            val after = HashMap(before)
            for (c in music) after[c.subjectId] = after[c.subjectId]?.let { it.copy(removed = it.removed + c.removed) } ?: c
            if (pending.compareAndSet(before, after)) break
        }
        scope?.launch {
            try { drain() } catch (e: Throwable) { if (e is CancellationException && !isActive) throw e; Logger.warn("music tags: the send failed — ${e.message}", "music") }
        }
    }

    private fun takePending(): Map<String, MusicJsTagChange> {
        while (true) {
            val before = pending.value
            if (before.isEmpty()) return before
            if (pending.compareAndSet(before, emptyMap())) return before
        }
    }

    private class Target(val url: String, val token: String, val userId: String)

    /** Where to send, or null while Jellyfin is not configured or answers no account: the next pass finds the difference. */
    private suspend fun target(): Target? {
        val keys = configStore.current.apiKeys
        if (keys.jellyfinUrl.isBlank() || keys.jellyfinToken.isBlank()) return null
        val users = jellyfin.getUsersOrNull(keys.jellyfinUrl, keys.jellyfinToken) ?: return null
        val user = users.firstOrNull { it.policy.isAdministrator } ?: users.firstOrNull() ?: return null
        return Target(keys.jellyfinUrl, keys.jellyfinToken, user.id)
    }

    /** Send what the writers have queued. Returns how many items were sent or already right. */
    suspend fun drain(): Int = mutex.withLock { send(takePending().values.associate { it.subjectId to it.removed }) }

    /**
     * FR-3 — the end of a `scan_music`: send for every present song or album that is new in the scan and carries a tag (so a tag
     * the carry gave a Lidarr upgrade's new item reaches it), then FR-4's pass.
     */
    suspend fun afterScan(newIds: Collection<String>) = mutex.withLock {
        val snap = store.snapshot()
        val ids = LinkedHashMap<String, Set<String>>()
        takePending().values.forEach { ids[it.subjectId] = it.removed }
        for (id in newIds) if (id !in ids && snap.jsTagsOf(id).isNotEmpty()) ids[id] = emptySet()
        send(ids)
        runPass()
    }

    /** FR-4 — the hourly look: a no-op until an hour has passed since the last pass. Returns how many items it repaired. */
    suspend fun pass(): Int = mutex.withLock {
        val last = lastPassAt
        if (last != null && clock() - last < INTERVAL_MS) 0 else runPass()
    }

    private suspend fun send(items: Map<String, Set<String>>): Int {
        if (items.isEmpty()) return 0
        val t = target() ?: return 0
        var ok = 0
        for ((id, removed) in items) if (sendOne(t, id, removed)) ok++
        if (ok < items.size) Logger.warn("music tags: ${items.size - ok} of ${items.size} item(s) were not sent; the next pass tries again", "music")
        return ok
    }

    /** One item: its album's NFO when that is ours to write, else the item update. True when Jellyfin has the tags, or the item is not Jellyfin's to have. */
    private suspend fun sendOne(t: Target, id: String, removed: Set<String>): Boolean {
        val snap = store.snapshot()
        val album = snap.albums[id]
        val track = snap.tracks[id]
        if (album == null && track == null) return true
        if ((album?.missingSince ?: track?.missingSince) != null) return true   // a missing item is not in Jellyfin to tag
        if (album != null && media.writeAlbumTagsNfo(id) == MusicNfo.Outcome.WRITTEN)
            return jellyfin.refreshItem(t.url, t.token, id, full = true)   // the film pattern: Jellyfin re-reads the one album, not its songs
        val wanted = snap.jsTagsOf(id)
        val ours = definedTags().toHashSet().also { it += removed; it += wanted }
        return jellyfin.updateItemTags(t.url, t.token, t.userId, id) { had -> had.filter { it !in ours } + wanted } != ItemTagsResult.FAILED
    }

    private suspend fun runPass(): Int {
        lastPassAt = clock()
        val keys = configStore.current.apiKeys
        val t = target() ?: return 0
        val snap = store.snapshot()
        val present = HashMap<String, String>()   // Jellyfin's id, normalized -> ours
        snap.albums.values.filter { it.missingSince == null }.forEach { present[normalizeGuid(it.id)] = it.id }
        snap.tracks.values.filter { it.missingSince == null }.forEach { present[normalizeGuid(it.id)] = it.id }
        val record = HashMap<String, MutableSet<String>>()   // tag -> the present items that carry it
        for ((id, rows) in snap.jsTags) {
            val ours = present[normalizeGuid(id)] ?: continue
            for (r in rows) record.getOrPut(r.tag) { HashSet() } += normalizeGuid(ours)
        }
        val problems = LinkedHashMap<String, MutableSet<String>>()   // item -> the tags Jellyfin has and the record does not
        for (tag in definedTags().toSet() + record.keys) {
            val inJellyfin = jellyfin.getItemIdsByTag(keys.jellyfinUrl, keys.jellyfinToken, tag, MUSIC_TYPES)?.map { normalizeGuid(it) }?.toSet() ?: continue   // a failed read says nothing
            val inRecord = record[tag].orEmpty()
            for (n in inRecord - inJellyfin) problems.getOrPut(present.getValue(n)) { HashSet() }
            for (n in inJellyfin - inRecord) present[n]?.let { problems.getOrPut(it) { HashSet() } += tag }
        }
        if (problems.isEmpty()) return 0
        val sent = problems.count { (id, extra) -> sendOne(t, id, extra) }
        Logger.info("music tags: ${problems.size} item(s) differed from Jellyfin, $sent repaired", "music")
        return sent
    }

    companion object {
        const val INTERVAL_MS = 60 * 60 * 1000L
        const val MUSIC_TYPES = "MusicAlbum,Audio"
    }
}
