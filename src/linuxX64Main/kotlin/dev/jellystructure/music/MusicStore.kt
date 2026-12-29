package dev.jellystructure.music

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicArt
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicHealth
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicRecordingFacts
import dev.jellystructure.model.MusicTrack
import dev.jellystructure.model.MusicVersionChoice
import dev.jellystructure.model.MusicVersionTypeInfo
import dev.jellystructure.model.MusicVersions
import dev.jellystructure.model.reencodesOnPhone
import dev.jellystructure.tv.normalizeGuid
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.concurrent.AtomicLong
import kotlin.concurrent.AtomicReference

/**
 * Phase 275 — the music rows, read from one in-memory snapshot (a household library is thousands of rows, not
 * millions) and written through to SQLite. Every write replaces the snapshot, so a reader never sees half a scan.
 */
class MusicStore(private val db: JellystructureDb) {
    private val json = Json { ignoreUnknownKeys = true }
    private val writeLock = Mutex()
    private val cache = AtomicReference<Snapshot?>(null)
    private val versionAtomic = AtomicLong(0L)

    /** Bumped on every write — a cache keyed on it (279's home rows) rebuilds after a scan or a match. */
    val version: Long get() = versionAtomic.value

    data class Snapshot(
        val artists: Map<String, MusicArtist>,
        val albums: Map<String, MusicAlbum>,
        val tracks: Map<String, MusicTrack>,
        /** Phase 292 — MusicBrainz's version facts per recording mbid. */
        val facts: Map<String, MusicRecordingFacts> = emptyMap(),
        /** Phase 292 — the owner's ticks, per recording key (`rec:` / `trk:`), per type. */
        val choices: Map<String, Map<String, MusicVersionChoice>> = emptyMap(),
        /** Phase 292 — the owner's colour and meaning per type (absent = the default). */
        val typeOverrides: Map<String, MusicVersionTypeOverride> = emptyMap(),
        /** Phase 305 (FR-305-4) — *Use as the official album*, per album id. */
        val picks: Map<String, MusicOfficialPick> = emptyMap(),
        /** Phase 305 (FR-305-6 rule 4) — *Move to…*, per single id (album id null = *No album*). */
        val homeOverrides: Map<String, MusicSingleHome.Override> = emptyMap(),
        /** Phase 305 (FR-305-8) — the owner's *same song* / *not the same song*, keyed (a, b) with a < b. */
        val sameSong: Map<Pair<String, String>, String> = emptyMap(),
        /** Phase 305 (FR-305-9) — what `compare_songs` measured. */
        val soundPairs: List<MusicSoundPair> = emptyList(),
        /** DEB-3704 (DEB-3701 FR-5) — the owner's jellystructure tags per subject id (an album, a song, later a book). */
        val jsTags: Map<String, List<MusicJsTagRow>> = emptyMap(),
    ) {
        /** A subject's own jellystructure tags, oldest first. Never inherited: an album's say nothing about its songs (FR-6). */
        fun jsTagsOf(subjectId: String): List<String> = jsTags[subjectId].orEmpty().map { it.tag }

        /** DEB-7166 (FR-6) — folder (no trailing slash) → the artist whose folder it is. */
        private val artistIdByFolder: Map<String, String> by lazy {
            val m = HashMap<String, String>()
            for (r in artists.values) r.path?.trimEnd('/')?.takeIf { it.isNotBlank() }?.let { m.getOrPut(it) { r.id } }
            m
        }

        /** DEB-7166 (FR-6) — the artist whose folder holds [a]'s folder, as Jellyfin's tree has it; null for a loose album or a credit-only artist. */
        fun folderArtistOf(a: MusicAlbum): String? =
            a.path?.trimEnd('/')?.takeIf { it.contains('/') }?.substringBeforeLast('/')?.takeIf { it.isNotBlank() }?.let { artistIdByFolder[it] }

        /** DEB-7166 (FR-6) — what Jellyfin checks for a song: its own tags, its album's and its folder artist's. A tag reaches down. */
        fun tagsOfTrack(t: MusicTrack): List<String> {
            val album = t.albumId?.let { albums[it] }
            return jsTagsOf(t.id) + (album?.let { jsTagsOf(it.id) + folderArtistOf(it)?.let(::jsTagsOf).orEmpty() }.orEmpty())
        }

        /** DEB-10996 — who an artist is (one per MusicBrainz id), computed once per snapshot; its `snapshot` is what a viewer and the admin's Artists tab read. */
        val identity: MusicArtistIdentity by lazy { MusicArtistIdentity(this) }

        /** Phase 305 — official lists, extras, single homes and B-sides, computed once per snapshot. */
        val editions: MusicEditionsIndex by lazy { MusicEditionsIndex(this) }

        /** Phase 305 — one copy of every song, computed once per snapshot (the groups are never stored). */
        val songs: MusicSongIndex by lazy { MusicSongIndex(this) }

        /** Phase 292 — every song's version answer, computed once per snapshot. */
        val versions: MusicVersionIndex by lazy { MusicVersionIndex(this) }

        /** DEB-1487 (FR-305-3a) — what the official-row fill reads about a held file: its shown version types and works. */
        val fill: MusicOfficial.Fill by lazy {
            MusicOfficial.Fill({ versions.of(it).shown }, { t -> t.recordingMbid?.let { facts[it] }?.works })
        }

        /** Phase 292 (FR-292-13) — the ten types with the owner's colour and meaning. */
        val versionTypes: List<MusicVersionTypeInfo> by lazy {
            MusicVersions.TYPES.map { t -> typeOverrides[t.key]?.let { o -> t.copy(color = o.color ?: t.color, meaning = o.meaning ?: t.meaning) } ?: t }
        }

        val tracksByAlbum: Map<String?, List<MusicTrack>> by lazy {
            tracks.values.groupBy { it.albumId }.mapValues { (_, l) -> l.sortedWith(compareBy({ it.disc ?: 1 }, { it.position ?: Int.MAX_VALUE }, { it.title })) }
        }
        /** Albums an artist is credited on as album artist, or on any of its tracks. */
        val albumsByArtist: Map<String, List<MusicAlbum>> by lazy {
            val out = HashMap<String, LinkedHashSet<MusicAlbum>>()
            for (a in albums.values) a.albumArtists.forEach { out.getOrPut(it.artistId) { LinkedHashSet() }.add(a) }
            for (t in tracks.values) {
                val album = t.albumId?.let { albums[it] } ?: continue
                t.artists.forEach { out.getOrPut(it.artistId) { LinkedHashSet() }.add(album) }
            }
            out.mapValues { it.value.toList() }
        }
        /** Each artist's folded song count and own-album count, in one pass over the live tracks and albums (DEB-5847, FR-1). */
        private val artistCounts: Pair<Map<String, Int>, Map<String, Int>> by lazy {
            val songSets = HashMap<String, HashSet<String>>()
            for (t in tracks.values) {
                if (t.missingSince != null) continue
                val song = songs.songOf(t)
                val ids = HashSet<String>()
                t.artists.forEach { ids.add(it.artistId) }
                t.albumId?.let { albums[it] }?.albumArtists?.forEach { ids.add(it.artistId) }
                for (id in ids) songSets.getOrPut(id) { HashSet() }.add(song)
            }
            val own = HashMap<String, Int>()
            for (a in albums.values) {
                if (a.missingSince != null) continue
                a.albumArtists.map { it.artistId }.toSet().forEach { own[it] = (own[it] ?: 0) + 1 }
            }
            songSets.mapValues { it.value.size } to own
        }
        /** Songs an artist is credited on, or that sit on an album they are the album artist of — folded (305 dev review 9). */
        val songCountByArtist: Map<String, Int> get() = artistCounts.first
        val ownAlbumCountByArtist: Map<String, Int> get() = artistCounts.second
    }

    fun snapshot(): Snapshot = cache.value ?: load().also { cache.value = it }

    private fun load(): Snapshot {
        val q = db.musicQueries
        val artists = q.allArtists().executeAsList().mapNotNull { runCatching { json.decodeFromString(MusicArtist.serializer(), it) }.getOrNull() }
        val albums = q.allAlbums().executeAsList().mapNotNull { runCatching { json.decodeFromString(MusicAlbum.serializer(), it) }.getOrNull() }
        val tracks = q.allTracks().executeAsList().mapNotNull { runCatching { json.decodeFromString(MusicTrack.serializer(), it) }.getOrNull() }
        val v = db.musicVersionsQueries
        val facts = v.allFacts().executeAsList().mapNotNull { runCatching { json.decodeFromString(MusicRecordingFacts.serializer(), it) }.getOrNull() }
        val choices = v.allChoices().executeAsList().groupBy { it.recording_key }
            .mapValues { (_, rows) -> rows.associate { it.type to MusicVersionChoice(it.type, it.state == STATE_ON, it.set_at) } }
        val types = v.allTypes().executeAsList().associate { it.key to MusicVersionTypeOverride(it.color, it.meaning) }
        val e = db.musicEditionsQueries
        val picks = e.allPicks().executeAsList().associate { it.album_id to MusicOfficialPick(it.album_id, it.release_mbid, it.release_group_mbid, it.set_at) }
        val homes = e.allHomes().executeAsList().associate { it.album_id to MusicSingleHome.Override(it.home_album_id, it.set_at) }
        val same = e.allSameSong().executeAsList().associate { (it.track_a to it.track_b) to it.state }
        val sound = e.allSoundPairs().executeAsList().map { MusicSoundPair(it.track_a, it.track_b, it.ber, it.coverage, it.offset_ms, it.measured_at) }
        val jsTags = db.musicJsTagQueries.allJsTags().executeAsList().map { MusicJsTagRow(it.subject_id, it.subject_kind, it.tag, it.set_at) }
            .sortedWith(compareBy({ it.setAt }, { it.tag })).groupBy { it.subjectId }
        return Snapshot(artists.associateBy { it.id }, albums.associateBy { it.id }, tracks.associateBy { it.id }, facts.associateBy { it.recordingMbid }, choices, types,
            picks, homes, same, sound, jsTags)
    }

    fun artist(id: String): MusicArtist? = snapshot().artists[id]
    fun album(id: String): MusicAlbum? = snapshot().albums[id]
    fun track(id: String): MusicTrack? = snapshot().tracks[id]

    /** Replace everything the scan of one library produced (present and missing rows), in one transaction. */
    suspend fun replaceLibrary(rows: MusicLibraryRows) = writeLock.withLock {
        db.transaction {
            rows.artists.forEach { writeArtist(it) }
            rows.albums.forEach { writeAlbum(it) }
            rows.tracks.forEach { writeTrack(it) }
        }
        val prev = snapshot()
        cache.value = prev.copy(
            artists = prev.artists + rows.artists.associateBy { it.id },
            albums = prev.albums + rows.albums.associateBy { it.id },
            tracks = prev.tracks + rows.tracks.associateBy { it.id },
        )
        versionAtomic.incrementAndGet()
    }

    suspend fun putAlbum(album: MusicAlbum) = writeLock.withLock {
        db.transaction { writeAlbum(album) }
        val prev = snapshot(); cache.value = prev.copy(albums = prev.albums + (album.id to album)); versionAtomic.incrementAndGet()
    }

    /**
     * DEB-11114 (FR-276-A8) — read-modify-write of one album under the write lock: [change] gets the album as it is *now*,
     * and returns the album to store, or null to store nothing. A `store.album(id)` read, then a `putAlbum` that waits for the
     * lock, can write a copy that is already a newer save behind (the follow pass writing the first pick's group back over
     * the second). False when the album is gone or [change] stored nothing.
     */
    suspend fun updateAlbum(id: String, change: (MusicAlbum) -> MusicAlbum?): Boolean = writeLock.withLock {
        val cur = snapshot().albums[id] ?: return@withLock false
        val next = change(cur) ?: return@withLock false
        db.transaction { writeAlbum(next) }
        val prev = snapshot(); cache.value = prev.copy(albums = prev.albums + (next.id to next)); versionAtomic.incrementAndGet()
        true
    }

    suspend fun putArtist(artist: MusicArtist) = writeLock.withLock {
        db.transaction { writeArtist(artist) }
        val prev = snapshot(); cache.value = prev.copy(artists = prev.artists + (artist.id to artist)); versionAtomic.incrementAndGet()
    }

    /**
     * DEB-11030 (`one-person-is-one-artist` FR-8.1/8.2) — the stored rows of the `mb-` artists, brought in line with the view: a row for each
     * `mb-{mbid}` the view makes that has none (or has one marked missing), and a row the view no longer makes marked missing. Never touches a
     * Jellyfin row. Returns how many rows were written.
     */
    suspend fun syncMusicBrainzArtists(now: Long): Int = writeLock.withLock {
        val snap = snapshot()
        val made = snap.identity
        val stored = snap.artists.filterKeys { it.startsWith(MusicArtistIdentity.SYNTHETIC) }
        val write = ArrayList<MusicArtist>()
        for (id in made.synthetic) {
            val row = stored[id]
            if (row == null) write += made.snapshot.artists.getValue(id).copy(createdAt = now, updatedAt = now)
            else if (row.missingSince != null) write += row.copy(missingSince = null, updatedAt = now, name = made.snapshot.artists.getValue(id).name)
            // FR-11.3 — MusicBrainz's name replaces a printed one; everything else, `updatedAt` too, stays.
            else made.snapshot.artists.getValue(id).name.takeIf { it != row.name }?.let { write += row.copy(name = it) }
        }
        for (row in stored.values) if (row.id !in made.synthetic && row.missingSince == null) write += row.copy(missingSince = now)
        if (write.isEmpty()) return@withLock 0
        db.transaction { write.forEach { writeArtist(it) } }
        val prev = snapshot(); cache.value = prev.copy(artists = prev.artists + write.associateBy { it.id }); versionAtomic.incrementAndGet()
        write.size
    }

    suspend fun putTracks(tracks: List<MusicTrack>) = writeLock.withLock {
        if (tracks.isEmpty()) return@withLock
        db.transaction { tracks.forEach { writeTrack(it) } }
        val prev = snapshot(); cache.value = prev.copy(tracks = prev.tracks + tracks.associateBy { it.id }); versionAtomic.incrementAndGet()
    }

    // ── Phase 292: versions ──

    /** MusicBrainz's facts for some recordings (a match, the catch-up); replaces what was known for each. */
    suspend fun putFacts(facts: List<MusicRecordingFacts>) = writeLock.withLock {
        if (facts.isEmpty()) return@withLock
        db.transaction { facts.forEach { db.musicVersionsQueries.putFacts(it.recordingMbid, json.encodeToString(MusicRecordingFacts.serializer(), it), it.fetchedAt) } }
        val prev = snapshot(); cache.value = prev.copy(facts = prev.facts + facts.associateBy { it.recordingMbid }); versionAtomic.incrementAndGet()
    }

    /**
     * The owner's ticks: for every key in [keys], each type in [changes] becomes on (`true`), removed (`false`) or
     * goes back to automatic (`null`). One transaction for the whole selection.
     */
    suspend fun setChoices(keys: Collection<String>, changes: Map<String, Boolean?>, now: Long) = setChoices(keys.associateWith { changes }, now)

    /** Per key, its own changes (*Set version…* on a selection: each recording once, one transaction). */
    suspend fun setChoices(plans: Map<String, Map<String, Boolean?>>, now: Long) = writeLock.withLock {
        if (plans.isEmpty()) return@withLock
        val q = db.musicVersionsQueries
        db.transaction {
            for ((k, changes) in plans) for ((type, on) in changes) {
                if (on == null) q.deleteChoice(k, type) else q.putChoice(k, type, if (on) STATE_ON else STATE_REMOVED, now)
            }
        }
        val prev = snapshot()
        val next = prev.choices.toMutableMap()
        for ((k, changes) in plans) {
            val m = next[k].orEmpty().toMutableMap()
            for ((type, on) in changes) if (on == null) m.remove(type) else m[type] = MusicVersionChoice(type, on, now)
            if (m.isEmpty()) next.remove(k) else next[k] = m
        }
        cache.value = prev.copy(choices = next); versionAtomic.incrementAndGet()
    }

    /** *Back to automatic* (FR-292-7): every tick on these keys goes. */
    suspend fun clearChoices(keys: Collection<String>) = writeLock.withLock {
        db.transaction { keys.forEach { db.musicVersionsQueries.deleteChoices(it) } }
        val prev = snapshot(); cache.value = prev.copy(choices = prev.choices - keys.toSet()); versionAtomic.incrementAndGet()
    }

    /**
     * Dev review 6 — an unmatched song gained its recording: its `trk:` ticks move to [to]. Where both carry a tick
     * for one type, the newer wins. [copyOnly] keeps the source (a converted file is a new item, the old one goes).
     */
    suspend fun moveChoices(from: String, to: String, copyOnly: Boolean = false) = writeLock.withLock {
        val prev = snapshot()
        val src = prev.choices[from].orEmpty()
        if (src.isEmpty() || from == to) return@withLock
        val merged = prev.choices[to].orEmpty().toMutableMap()
        for ((type, c) in src) { val had = merged[type]; if (had == null || c.setAt >= had.setAt) merged[type] = c }
        val q = db.musicVersionsQueries
        db.transaction {
            merged.values.forEach { q.putChoice(to, it.type, if (it.on) STATE_ON else STATE_REMOVED, it.setAt) }
            if (!copyOnly) q.deleteChoices(from)
        }
        val next = prev.choices.toMutableMap()
        next[to] = merged
        if (!copyOnly) next.remove(from)
        cache.value = prev.copy(choices = next); versionAtomic.incrementAndGet()
    }

    /** FR-292-13 — a type's colour and meaning; null leaves that half as it is. */
    suspend fun putVersionType(key: String, color: String?, meaning: String?) = writeLock.withLock {
        val prev = snapshot()
        val had = prev.typeOverrides[key]
        val next = MusicVersionTypeOverride(color ?: had?.color, meaning ?: had?.meaning)
        db.transaction { db.musicVersionsQueries.putType(key, next.color, next.meaning) }
        cache.value = prev.copy(typeOverrides = prev.typeOverrides + (key to next)); versionAtomic.incrementAndGet()
    }

    /**
     * DEB-7166 (FR-3) — told, after every write to `music_js_tag`, which subjects changed and which tags went off each. One
     * place for all six writers, so no call site can forget to tell Jellyfin. It must not block or throw: [MusicTagSync.note] only
     * queues. A failed send never undoes the tag (FR-4): the database is the record.
     */
    var onJsTagsChanged: ((List<MusicJsTagChange>) -> Unit)? = null
    private fun told(changes: List<MusicJsTagChange>) {
        if (changes.isEmpty()) return
        runCatching { onJsTagsChanged?.invoke(changes) }
    }

    // ── DEB-3704 (DEB-3701 FR-5): jellystructure tags on albums and songs ──
    //
    // The ONLY code that writes `music_js_tag`. Every mutator names its [MusicJsTagWriter] and refuses one that FR-5 does
    // not list for that kind of change, and `MusicJsTagWritersTest` fails on a call site outside the list. A scan, a
    // match, a MusicBrainz re-pull, `write_tags`, a Convert or a Jellyfin refresh never reaches here.

    /** Add-only: a subject that already has a tag keeps its `set_at`. Returns how many rows were new. */
    suspend fun addJsTags(writer: MusicJsTagWriter, rows: Collection<MusicJsTagRow>): Int = writeLock.withLock {
        require(writer in MusicJsTagWriter.ADDERS) { "$writer may not add a music tag" }
        val prev = snapshot()
        val fresh = rows.distinctBy { it.subjectId to it.tag }.filter { r -> prev.jsTags[r.subjectId].orEmpty().none { it.tag == r.tag } }
        if (fresh.isEmpty()) return@withLock 0
        db.transaction { fresh.forEach { db.musicJsTagQueries.addJsTag(it.subjectId, it.kind, it.tag, it.setAt) } }
        val next = prev.jsTags.toMutableMap()
        for (r in fresh) next[r.subjectId] = (next[r.subjectId].orEmpty() + r).sortedWith(compareBy({ it.setAt }, { it.tag }))
        cache.value = prev.copy(jsTags = next); versionAtomic.incrementAndGet()
        told(fresh.map { MusicJsTagChange(it.subjectId, it.kind, emptySet()) })
        fresh.size
    }

    /** DEB-7162 — one subject the Lidarr pass would tag: [key] is what the ledger remembers it by (it survives a new Jellyfin id). */
    class LidarrSubject(val subjectId: String, val kind: String, val key: String)

    /**
     * DEB-7162 (FR-2, FR-4) — the Lidarr pass's one mutator. For each subject whose [LidarrSubject.key] is not in the ledger
     * yet: the key goes into the ledger, and the tag is added when the subject does not have it. A subject already in the
     * ledger is left exactly as it is, so a tag the owner removed does not come back. Add-only: nothing here removes a row.
     * Returns the rows added as (albums, songs).
     */
    suspend fun addJsTagsOnce(writer: MusicJsTagWriter, tag: String, subjects: Collection<LidarrSubject>, now: Long): Pair<Int, Int> = writeLock.withLock {
        require(writer == MusicJsTagWriter.LIDARR) { "$writer may not use the Lidarr ledger" }
        val prev = snapshot()
        val seen = db.musicLidarrTagQueries.keysFor(tag).executeAsList().toHashSet()
        val fresh = subjects.distinctBy { it.key }.filter { it.key !in seen }
        if (fresh.isEmpty()) return@withLock 0 to 0
        val rows = fresh.filter { s -> prev.jsTags[s.subjectId].orEmpty().none { it.tag == tag } }.map { MusicJsTagRow(it.subjectId, it.kind, tag, now) }
        db.transaction {
            fresh.forEach { db.musicLidarrTagQueries.remember(it.key, tag, now) }
            rows.forEach { db.musicJsTagQueries.addJsTag(it.subjectId, it.kind, it.tag, it.setAt) }
        }
        if (rows.isNotEmpty()) {
            val next = prev.jsTags.toMutableMap()
            for (r in rows) next[r.subjectId] = (next[r.subjectId].orEmpty() + r).sortedWith(compareBy({ it.setAt }, { it.tag }))
            cache.value = prev.copy(jsTags = next); versionAtomic.incrementAndGet()
            told(rows.map { MusicJsTagChange(it.subjectId, it.kind, emptySet()) })
        }
        rows.count { it.kind == MusicJsTagRow.ALBUM } to rows.count { it.kind == MusicJsTagRow.TRACK }
    }

    /** The owner removing a tag from a subject, by hand. [pairs] are (subject id, tag). Returns how many rows went. */
    suspend fun removeJsTags(writer: MusicJsTagWriter, pairs: Collection<Pair<String, String>>): Int = writeLock.withLock {
        require(writer in MusicJsTagWriter.REMOVERS) { "$writer may not remove a music tag" }
        val prev = snapshot()
        val gone = pairs.distinct().filter { (id, tag) -> prev.jsTags[id].orEmpty().any { it.tag == tag } }
        if (gone.isEmpty()) return@withLock 0
        db.transaction { gone.forEach { (id, tag) -> db.musicJsTagQueries.removeJsTag(id, tag) } }
        val next = prev.jsTags.toMutableMap()
        for ((id, tag) in gone) {
            val left = next[id].orEmpty().filter { it.tag != tag }
            if (left.isEmpty()) next.remove(id) else next[id] = left
        }
        cache.value = prev.copy(jsTags = next); versionAtomic.incrementAndGet()
        told(gone.groupBy({ it.first }, { it.second }).map { (id, tags) -> MusicJsTagChange(id, prev.jsTags[id]?.firstOrNull()?.kind ?: MusicJsTagRow.TRACK, tags.toSet()) })
        gone.size
    }

    /**
     * DEB-11055 (DEB-7162 FR-7) — the owner's *Remove from the ‹n› Lidarr did not import*. For each of [subjects] that still
     * carries [tag]: the tag goes, and its [LidarrSubject.key] leaves the ledger in the same transaction, so a later real
     * import tags it again. Ledger rows of any subject that did not lose the tag are left alone. Returns the rows removed as
     * (albums, songs).
     */
    suspend fun removeJsTagsForgetting(writer: MusicJsTagWriter, tag: String, subjects: Collection<LidarrSubject>): Pair<Int, Int> = writeLock.withLock {
        require(writer == MusicJsTagWriter.LIDARR_NOT_IMPORTED) { "$writer may not remove from the Lidarr ledger" }
        val prev = snapshot()
        val gone = subjects.distinctBy { it.subjectId }.filter { s -> prev.jsTags[s.subjectId].orEmpty().any { it.tag == tag } }
        if (gone.isEmpty()) return@withLock 0 to 0
        db.transaction {
            gone.forEach { db.musicJsTagQueries.removeJsTag(it.subjectId, tag); db.musicLidarrTagQueries.forgetKey(it.key, tag) }
        }
        val next = prev.jsTags.toMutableMap()
        for (s in gone) {
            val left = next[s.subjectId].orEmpty().filter { it.tag != tag }
            if (left.isEmpty()) next.remove(s.subjectId) else next[s.subjectId] = left
        }
        cache.value = prev.copy(jsTags = next); versionAtomic.incrementAndGet()
        told(gone.map { MusicJsTagChange(it.subjectId, it.kind, setOf(tag)) })
        gone.count { it.kind == MusicJsTagRow.ALBUM } to gone.count { it.kind == MusicJsTagRow.TRACK }
    }

    /** A tag's deletion on the tags page (FR-199-7 for music): the tag goes from every subject. Returns how many rows. */
    suspend fun stripJsTag(writer: MusicJsTagWriter, tag: String): Int = writeLock.withLock {
        require(writer == MusicJsTagWriter.TAG_DELETE) { "$writer may not strip a tag from every subject" }
        val prev = snapshot()
        val n = prev.jsTags.values.sumOf { l -> l.count { it.tag == tag } }
        // DEB-7162 (FR-4) — a deleted tag starts again if it is defined anew, so the Lidarr ledger forgets it too, rows or not.
        db.transaction { db.musicLidarrTagQueries.forgetTag(tag) }
        if (n == 0) return@withLock 0
        db.transaction { db.musicJsTagQueries.stripJsTag(tag) }
        cache.value = prev.copy(jsTags = prev.jsTags.mapValues { (_, l) -> l.filter { it.tag != tag } }.filterValues { it.isNotEmpty() })
        versionAtomic.incrementAndGet()
        told(prev.jsTags.filterValues { l -> l.any { it.tag == tag } }.map { (id, l) -> MusicJsTagChange(id, l.first().kind, setOf(tag)) })
        n
    }

    // ── Phase 305: the owner's decisions and the sound measurements ──

    /** FR-305-4 — *Use as the official album*: the row, and the picked tracklist on the album's JSON, in one write. */
    suspend fun putPick(pick: MusicOfficialPick, album: MusicAlbum) = writeLock.withLock {
        db.transaction {
            db.musicEditionsQueries.putPick(pick.albumId, pick.releaseMbid, pick.releaseGroupMbid, pick.setAt)
            writeAlbum(album)
        }
        val prev = snapshot(); cache.value = prev.copy(picks = prev.picks + (pick.albumId to pick), albums = prev.albums + (album.id to album)); versionAtomic.incrementAndGet()
    }

    /** *Back to automatic*, and a re-match to another group or *Clear match* (dev review 3). */
    suspend fun deletePick(album: MusicAlbum) = writeLock.withLock {
        db.transaction {
            db.musicEditionsQueries.deletePick(album.id)
            writeAlbum(album)
        }
        val prev = snapshot(); cache.value = prev.copy(picks = prev.picks - album.id, albums = prev.albums + (album.id to album)); versionAtomic.incrementAndGet()
    }

    /** FR-305-6 rule 4 — *Move to…* ([home] null = *No album*); [clear] = *Back to automatic*. */
    suspend fun putHome(singleId: String, home: String?, now: Long, clear: Boolean = false) = writeLock.withLock {
        db.transaction { if (clear) db.musicEditionsQueries.deleteHome(singleId) else db.musicEditionsQueries.putHome(singleId, home, now) }
        val prev = snapshot()
        cache.value = prev.copy(homeOverrides = if (clear) prev.homeOverrides - singleId else prev.homeOverrides + (singleId to MusicSingleHome.Override(home, now)))
        versionAtomic.incrementAndGet()
    }

    /** FR-305-8/14 — the owner's decision on a pair, kept with a < b whatever order it is given; null clears it. */
    suspend fun putSameSong(x: String, y: String, state: String?, now: Long) = writeLock.withLock {
        val k = MusicSameSong.key(x, y)
        db.transaction { if (state == null) db.musicEditionsQueries.deleteSameSong(k.first, k.second) else db.musicEditionsQueries.putSameSong(k.first, k.second, state, now) }
        val prev = snapshot()
        cache.value = prev.copy(sameSong = if (state == null) prev.sameSong - k else prev.sameSong + (k to state))
        versionAtomic.incrementAndGet()
    }

    /** FR-305-9 — `compare_songs`' measurements; replaces each pair's earlier one. */
    suspend fun putSoundPairs(pairs: List<MusicSoundPair>) = writeLock.withLock {
        if (pairs.isEmpty()) return@withLock
        val norm = pairs.map { p -> if (p.a < p.b) p else p.copy(a = p.b, b = p.a, offsetMs = -p.offsetMs) }
        db.transaction { norm.forEach { db.musicEditionsQueries.putSoundPair(it.a, it.b, it.ber, it.coverage, it.offsetMs, it.measuredAt) } }
        val prev = snapshot()
        val keys = norm.mapTo(HashSet()) { it.a to it.b }
        cache.value = prev.copy(soundPairs = prev.soundPairs.filter { (it.a to it.b) !in keys } + norm)
        versionAtomic.incrementAndGet()
    }

    private fun writeArtist(a: MusicArtist) {
        db.musicQueries.putArtist(
            id = a.id, library_id = a.libraryId, json = json.encodeToString(MusicArtist.serializer(), a),
            name = a.name, sort_name = a.sortName, mbid = a.mbid, match_state = a.matchState,
            match_locked = if (a.matchLocked) 1L else 0L, search_text = searchText(a.name, a.sortName),
            missing_since = a.missingSince, updated_at = a.updatedAt,
        )
    }

    private fun writeAlbum(a: MusicAlbum) {
        db.musicQueries.putAlbum(
            id = a.id, library_id = a.libraryId, json = json.encodeToString(MusicAlbum.serializer(), a),
            title = a.title, sort_name = a.sortName, year = a.year?.toLong(),
            release_group_mbid = a.releaseGroupMbid, release_mbid = a.releaseMbid, match_state = a.matchState,
            match_locked = if (a.matchLocked) 1L else 0L, cover_state = a.coverState,
            search_text = searchText(a.title, a.sortName, *a.albumArtists.map { it.name }.toTypedArray()),
            missing_since = a.missingSince, updated_at = a.updatedAt,
        )
        db.musicQueries.deleteCreditsFor(a.id)
        a.albumArtists.forEachIndexed { i, c -> db.musicQueries.putCredit(a.id, c.artistId, "album_artist", i.toLong()) }
    }

    private fun writeTrack(t: MusicTrack) {
        db.musicQueries.putTrack(
            id = t.id, album_id = t.albumId, library_id = t.libraryId, json = json.encodeToString(MusicTrack.serializer(), t),
            title = t.title, disc = t.disc?.toLong(), position = t.position?.toLong(), duration_ms = t.durationMs,
            codec = t.codec, container = t.container, recording_mbid = t.recordingMbid,
            search_text = searchText(t.title, *t.artists.map { it.name }.toTypedArray()),
            missing_since = t.missingSince, updated_at = t.updatedAt,
        )
        db.musicQueries.deleteCreditsFor(t.id)
        t.artists.forEachIndexed { i, c -> db.musicQueries.putCredit(t.id, c.artistId, "artist", i.toLong()) }
    }

    /** FR-275-6 — the `/api/health` block. [countMarked] false (the admin's tile and status line, FR-276-B2) leaves out the albums marked *Not on MusicBrainz*. Missing rows are not counted: they are not in the library. */
    fun health(countMarked: Boolean = true): MusicHealth {
        val s = snapshot()
        val albums = s.albums.values.filter { it.missingSince == null }
        // DEB-11030 (FR-8) — the stored `mb-` rows are not Jellyfin's artists: the count, and the scan's sentence, stay what Jellyfin reports.
        val artists = s.artists.values.filter { it.missingSince == null && !it.id.startsWith(MusicArtistIdentity.SYNTHETIC) }
        val tracks = s.tracks.values.filter { it.missingSince == null }
        return MusicHealth(
            artists = artists.size, albums = albums.size, tracks = tracks.size,
            matched = albums.count { it.matchState == MusicMatch.MATCHED },
            needsYou = albums.count { it.matchState == MusicMatch.NEEDS_YOU && (countMarked || !it.notOnMusicBrainz) },
            unmatched = albums.count { it.matchState == MusicMatch.UNMATCHED && (countMarked || !it.notOnMusicBrainz) },
            coversMissing = albums.count { it.coverState == MusicArt.NONE },
            // An artist known only as a credit has no folder to put a picture in — not a work item.
            artistImagesMissing = artists.count { it.path != null && it.imageState == MusicArt.NONE },
            reencodes = tracks.count { it.reencodesOnPhone() },
        )
    }

    companion object {
        const val STATE_ON = "on"
        const val STATE_REMOVED = "removed"

        /** Lower-cased words for the admin's search (FR-275-8). */
        fun searchText(vararg parts: String?): String =
            parts.filterNotNull().joinToString(" ").lowercase().replace(Regex("\\s+"), " ").trim()
    }
}

/** DEB-7166 (FR-3) — one subject whose tags changed: its kind and the tags a writer took off it (none, for an add). */
data class MusicJsTagChange(val subjectId: String, val kind: String, val removed: Set<String>)

/** DEB-3704 (FR-5) — one jellystructure tag on one album, song or book. */
data class MusicJsTagRow(val subjectId: String, val kind: String, val tag: String, val setAt: Long) {
    companion object {
        const val ALBUM = "album"
        const val ARTIST = "artist"
        const val TRACK = "track"
        const val BOOK = "book"
    }
}

/**
 * DEB-3704 (DEB-3701 FR-5) — the closed list of writers of `music_js_tag`. Invariant #6 for music, by construction:
 * the table is written by these seven and by nothing else. FR-6's apply button and FR-7's carry only ever **add**.
 */
enum class MusicJsTagWriter {
    /** The admin's add-tag and remove-tag routes, and the bulk *Tag…* / *Untag…* (FR-9). */
    ADMIN,
    /** A tag's deletion on the tags page. */
    TAG_DELETE,
    /** FR-4's *Remove from the ‹n› outside its scope*. */
    OUTSIDE_SCOPE,
    /** FR-6's *Apply to all songs in album*. */
    APPLY_TO_SONGS,
    /** FR-7's carry to a new id. */
    CARRY,
    /** DEB-7162 — the Lidarr pass: adds the tag `lidarr`, once per subject (the ledger), and nothing else. */
    LIDARR,
    /** DEB-11055 (DEB-7162 FR-7) — *Remove from the ‹n› Lidarr did not import*: takes `lidarr` off and its ledger key out, nothing else. */
    LIDARR_NOT_IMPORTED;

    companion object {
        val ADDERS = setOf(ADMIN, APPLY_TO_SONGS, CARRY)
        val REMOVERS = setOf(ADMIN, OUTSIDE_SCOPE, LIDARR_NOT_IMPORTED)
    }
}

/** Phase 305 (FR-305-4) — the owner's pick of one pressing as an album's official tracklist. */
data class MusicOfficialPick(val albumId: String, val releaseMbid: String, val releaseGroupMbid: String?, val setAt: Long)

/** Phase 292 — the owner's colour and meaning for one type; null = the default. */
data class MusicVersionTypeOverride(val color: String?, val meaning: String?)

/**
 * FR-275-4 — the films' visibility rule for a music row: a restricted Jellyfin user sees it only when its library
 * is in their `EnabledFolders`; an unrestricted user (`allowed == null`) sees everything. Fail-closed on a row
 * with no library.
 *
 * DEB-7166 (FR-6) — and then Jellyfin's own rule for a song's tags ([tags]: its own, its album's and its folder
 * artist's, see [MusicStore.Snapshot.tagsOfTrack]): none of them on [blockedTags], and [allowedTags] either empty or
 * sharing at least one. A device with no lists is decided by the grant alone, as before. An album or an artist is
 * never decided here: it is shown when it holds a song this says yes to. Audiobooks and other rows that carry no
 * tags pass `emptyList()` and no blocked list, which keeps DEB-2518's reading (an allowed list matches nothing).
 * Every caller passes the device's lists: a second predicate would drift.
 */
fun musicVisible(libraryId: String?, allowed: Set<String>?, allowedTags: Set<String>, blockedTags: Set<String>, tags: Collection<String>): Boolean {
    if (allowed != null && (libraryId == null || normalizeGuid(libraryId) !in allowed)) return false
    if (allowedTags.isEmpty() && blockedTags.isEmpty()) return true
    val own = tags.mapTo(HashSet()) { it.lowercase() }
    if (blockedTags.any { it.lowercase() in own }) return false
    return allowedTags.isEmpty() || allowedTags.any { it.lowercase() in own }
}
