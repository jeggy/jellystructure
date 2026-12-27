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
 * DEB-7166 (FR-1 to FR-4) — a song's, an album's or an artist's jellystructure tags reach Jellyfin, so an account's allowed and blocked lists
 * decide who can find and play it. The record is `music_js_tag`; this only sends a copy, and a failed send never undoes a tag.
 *
 * - **How** (FR-2). An album gets its `<tag>`s in `album.nfo` and one refresh, which is the films' pattern. A song has no NFO in
 *   Jellyfin, so its `Tags` go through the item update ([JellyfinClient.updateItemTags], a read-modify-write that locks nothing).
 *   An artist's `<tag>`s go into `artist.nfo` the same way (FR-5).
 *   An album whose NFO is not ours to write (another tool's file with `overwrite_nfo` off, or no matched folder) goes through the
 *   item update too, and the file stays as it is. A tag on the Jellyfin item that is not one of `js-tags.json`'s names is kept.
 * - **When** (FR-3). [note] is told by [MusicStore.onJsTagsChanged] after every writer's change and sends at once, one update per
 *   item however many tags a bulk change put on it. [afterScan] sends for what the scan made new. Nothing refreshes the library.
 * - **An `mb-` artist's tag** (one-person-is-one-artist FR-10). Jellyfin has no item for the artist, so what is sent is the same tag on each
 *   album and song credited to them: [effective] is the record read through the identity view, and a change on an `mb-` artist is
 *   [expand]ed to those items before it is sent. Nothing is sent for the artist itself.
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

    /** DEB-7316 — items whose read answered 404 since the last [takeNotFound]. Touched only under [mutex]. */
    private var notFound = 0
    private fun takeNotFound(): Int = notFound.also { notFound = 0 }

    /** FR-10 — the record as Jellyfin should have it: each item's own tags plus those carried (FR-6) and derived from its `mb-` artists. */
    private fun effective(snap: MusicStore.Snapshot): MusicStore.Snapshot = snap.identity.snapshot

    /**
     * FR-10 — a change on an `mb-` artist is a change on every album and song credited to them (an album's credit covers its songs). The
     * artist's own entry goes: Jellyfin has no item for it. Anything else passes through.
     */
    private fun expand(items: Map<String, Set<String>>, snap: MusicStore.Snapshot): Map<String, Set<String>> {
        val mb = items.filterKeys { it.startsWith(MusicArtistIdentity.SYNTHETIC) && snap.artists.containsKey(it) }
        if (mb.isEmpty()) return items
        val view = effective(snap)
        val out = LinkedHashMap<String, Set<String>>()
        for ((id, removed) in items) if (id !in mb) out[id] = removed
        fun add(id: String, removed: Set<String>) { out[id] = out[id]?.let { it + removed } ?: removed }
        for ((artist, removed) in mb) {
            for (a in view.albums.values) if (a.missingSince == null && a.albumArtists.any { it.artistId == artist }) {
                add(a.id, removed)
                view.tracksByAlbum[a.id].orEmpty().forEach { if (it.missingSince == null) add(it.id, removed) }
            }
            for (t in view.tracks.values) if (t.missingSince == null && t.artists.any { it.artistId == artist }) add(t.id, removed)
        }
        return out
    }

    /** Start listening to the store. */
    fun attach() { store.onJsTagsChanged = ::note }

    /** FR-3 — queue what a writer changed, and send it. Never blocks: the store calls this under its write lock. */
    fun note(changes: List<MusicJsTagChange>) {
        val music = changes.filter { it.kind == MusicJsTagRow.ALBUM || it.kind == MusicJsTagRow.TRACK || it.kind == MusicJsTagRow.ARTIST }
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

    /** Where to send, or null while Jellyfin is not configured or answers no account: the next pass finds the difference. The account is one that sees every item. */
    private suspend fun target(): Target? {
        val keys = configStore.current.apiKeys
        if (keys.jellyfinUrl.isBlank() || keys.jellyfinToken.isBlank()) return null
        val users = jellyfin.getUsersOrNull(keys.jellyfinUrl, keys.jellyfinToken) ?: return null
        // DEB-7316 — the read is made as this account, and Jellyfin answers 404 for an item the account's tag lists hide. An administrator
        // with allowed tags cannot see a song that has none of them, so it could never be given its first one: the first administrator
        // is only the pick when no account sees everything.
        val user = users.firstOrNull { it.policy.isAdministrator && it.policy.allowedTags.isEmpty() && it.policy.blockedTags.isEmpty() }
            ?: users.firstOrNull { it.policy.isAdministrator } ?: users.firstOrNull() ?: return null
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
        val view = effective(snap)
        for (id in newIds) if (id !in ids && view.jsTagsOf(id).isNotEmpty()) ids[id] = emptySet()
        send(ids)
        runPass()
    }

    /** FR-4 — the hourly look: a no-op until an hour has passed since the last pass. Returns how many items it repaired. */
    suspend fun pass(): Int = mutex.withLock {
        val last = lastPassAt
        if (last != null && clock() - last < INTERVAL_MS) 0 else runPass()
    }

    private suspend fun send(queued: Map<String, Set<String>>): Int {
        if (queued.isEmpty()) return 0
        val t = target() ?: return 0
        val items = expand(queued, store.snapshot())
        var ok = 0
        for ((id, removed) in items) if (sendOne(t, id, removed)) ok++
        val gone = takeNotFound()
        if (ok < items.size) Logger.warn("music tags: ${items.size - ok} of ${items.size} item(s) were not sent${notFoundNote(gone)}; the next pass tries again", "music")
        return ok
    }

    /** One item: its album's NFO when that is ours to write, else the item update. True when Jellyfin has the tags, or the item is not Jellyfin's to have (missing here, a credit-only artist). A 404 from Jellyfin is false and counted. */
    private suspend fun sendOne(t: Target, id: String, removed: Set<String>): Boolean {
        val snap = store.snapshot()
        val album = snap.albums[id]
        val track = snap.tracks[id]
        val artist = snap.artists[id]
        if (album == null && track == null && artist == null) return true
        if ((album?.missingSince ?: track?.missingSince ?: artist?.missingSince) != null) return true   // a missing item is not in Jellyfin to tag
        if (artist != null && id in snap.identity.retired) return true   // DEB-10996 (FR-3) — a retired row is sent nothing
        if (artist != null && artist.path == null) return true   // a credit-only artist has no item in Jellyfin's tree (FR-5)
        if (album != null && media.writeAlbumTagsNfo(id) == MusicNfo.Outcome.WRITTEN)
            return jellyfin.refreshItem(t.url, t.token, id, full = true)   // the film pattern: Jellyfin re-reads the one album, not its songs
        if (artist != null && media.writeArtistTagsNfo(id) == MusicNfo.Outcome.WRITTEN)
            return jellyfin.refreshItem(t.url, t.token, id, full = true)   // …and the one artist
        val wanted = effective(snap).jsTagsOf(id)   // FR-10 — an album's or a song's own tags, those carried, and its `mb-` artists'
        val ours = definedTags().toHashSet().also { it += removed; it += wanted }
        val result = jellyfin.updateItemTags(t.url, t.token, t.userId, id) { had -> had.filter { it !in ours } + wanted }
        if (result == ItemTagsResult.NOT_FOUND) notFound++   // counted, said once per pass (DEB-7316); the next pass looks again
        return result == ItemTagsResult.UPDATED || result == ItemTagsResult.UNCHANGED
    }

    private fun notFoundNote(n: Int) = if (n > 0) " ($n answered 404: not an item the checking account can see now)" else ""

    /** DEB-7166 (FR-7) — one present album or song, as a finding names it. */
    class Subject(val id: String, val title: String)

    /** DEB-7166 (FR-7) — where the record and Jellyfin disagree on one tag: the items the record has it on and Jellyfin does not, and the reverse. */
    class Diff(val missingInJellyfin: List<Subject>, val missingHere: List<Subject>) {
        val all: List<Subject> get() = missingInJellyfin + missingHere
        companion object { val NONE = Diff(emptyList(), emptyList()) }
    }

    /** What is present, keyed by Jellyfin's id as Jellyfin writes it (normalized) → the item's title. Albums, songs and artists that have a folder (FR-5). */
    private fun present(snap: MusicStore.Snapshot): Map<String, Subject> {
        val out = HashMap<String, Subject>()
        snap.albums.values.filter { it.missingSince == null }.forEach { out[normalizeGuid(it.id)] = Subject(it.id, it.title) }
        snap.tracks.values.filter { it.missingSince == null }.forEach { out[normalizeGuid(it.id)] = Subject(it.id, it.title) }
        snap.artists.values.filter { it.missingSince == null && it.path != null }.forEach { out[normalizeGuid(it.id)] = Subject(it.id, it.name) }
        return out
    }

    /** The present items that carry [tag] in the record, by normalized id. */
    private fun recordOf(snap: MusicStore.Snapshot, present: Map<String, Subject>): Map<String, Set<String>> {
        val record = HashMap<String, MutableSet<String>>()
        for ((id, rows) in effective(snap).jsTags) {
            val n = normalizeGuid(id).takeIf { it in present } ?: continue
            for (r in rows) record.getOrPut(r.tag) { HashSet() } += n
        }
        return record
    }

    private suspend fun diffOf(keys: dev.jellystructure.config.ApiKeys, tag: String, present: Map<String, Subject>, record: Map<String, Set<String>>, ours: Boolean): Diff? {
        val inJellyfin = jellyfin.getItemIdsByTag(keys.jellyfinUrl, keys.jellyfinToken, tag, MUSIC_TYPES)?.map { normalizeGuid(it) }?.toSet() ?: return null   // a failed read says nothing
        val inRecord = record[tag].orEmpty()
        return Diff(
            missingInJellyfin = (inRecord - inJellyfin).mapNotNull { present[it] },
            // A tag on a Jellyfin item that is not one of jellystructure's names is not ours to count or to take off (FR-2).
            missingHere = if (ours) (inJellyfin - inRecord).mapNotNull { present[it] } else emptyList(),
        )
    }

    /** FR-7 — [tag]'s disagreement now, or null when Jellyfin could not be read (nothing is then known). */
    suspend fun diff(tag: String): Diff? {
        val keys = configStore.current.apiKeys
        if (keys.jellyfinUrl.isBlank() || keys.jellyfinToken.isBlank()) return null
        val snap = store.snapshot()
        val present = present(snap)
        val record = recordOf(snap, present)
        val lower = tag.lowercase()
        val actual = (definedTags().toSet() + record.keys).firstOrNull { it.equals(lower, ignoreCase = true) }
        return diffOf(keys, actual ?: tag, present, record, ours = actual != null)
    }

    /** FR-7 — *Save to Jellyfin*: FR-4's repair for exactly [diff]'s items, [tag] being what the record lacks on [Diff.missingHere]. */
    suspend fun repair(tag: String, diff: Diff): Int = mutex.withLock {
        val t = target() ?: return 0
        val actual = definedTags().firstOrNull { it.equals(tag, ignoreCase = true) } ?: tag
        val items = LinkedHashMap<String, Set<String>>()
        diff.missingInJellyfin.forEach { items[it.id] = emptySet() }
        diff.missingHere.forEach { items[it.id] = setOf(actual) }
        items.count { (id, removed) -> sendOne(t, id, removed) }.also { takeNotFound() }
    }

    private suspend fun runPass(): Int {
        lastPassAt = clock()
        val keys = configStore.current.apiKeys
        val t = target() ?: return 0
        val snap = store.snapshot()
        val present = present(snap)
        val record = recordOf(snap, present)
        val problems = LinkedHashMap<String, MutableSet<String>>()   // item -> the tags Jellyfin has and the record does not
        for (tag in definedTags().toSet() + record.keys) {
            val d = diffOf(keys, tag, present, record, ours = true) ?: continue
            for (s in d.missingInJellyfin) problems.getOrPut(s.id) { HashSet() }
            for (s in d.missingHere) problems.getOrPut(s.id) { HashSet() } += tag
        }
        if (problems.isEmpty()) return 0
        val sent = problems.count { (id, extra) -> sendOne(t, id, extra) }
        // One line for the whole pass: a 404 per item filled 63 % of the Activity ring after the first pass (DEB-7316).
        Logger.info("music tags: ${problems.size} item(s) differed from Jellyfin, $sent repaired${notFoundNote(takeNotFound())}", "music")
        return sent
    }

    companion object {
        const val INTERVAL_MS = 60 * 60 * 1000L
        const val MUSIC_TYPES = "MusicAlbum,Audio,MusicArtist"
    }
}
