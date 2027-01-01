package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.log.Logger
import dev.jellystructure.nowEpochSec
import kotlinx.coroutines.isActive
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** The outcome of one `scan_music` step, as Activity's run summary says it. */
data class MusicScanSummary(
    val libraries: Int,
    val artists: Int,
    val albums: Int,
    val tracks: Int,
    val missing: Int,
    val failed: List<String>,
) {
    fun sentence(): String = when {
        libraries == 0 -> "no music library mapped"
        else -> buildString {
            append("$albums albums · $tracks songs · $artists artists")
            if (missing > 0) append(" · $missing no longer in Jellyfin")
            if (failed.isNotEmpty()) append(" · Jellyfin didn't answer for ${failed.joinToString()}")
        }
    }
}

/**
 * Phase 275 (FR-275-2) — `scan_music`: read each mapped music library from Jellyfin and store it. No ffprobe per
 * track — Jellyfin's `MediaStreams` already carry codec, bitrate and sample rate, and an audio file has one stream.
 */
class MusicScanner(
    private val configStore: ConfigStore,
    private val jellyfinClient: JellyfinClient,
    private val store: MusicStore,
    private val exists: (String) -> Boolean = { SystemFileSystem.exists(Path(it)) },
    /** DEB-3704 (FR-7) — the carry writes one line on the album. Null where a site keeps no History. */
    private val history: dev.jellystructure.media.MediaHistory? = null,
) {
    /** Phase 278 — when a scan last read a library (the Library's *mapped, not yet scanned* state). Since boot. */
    var lastScanAt: Long? = null
        private set

    /**
     * DEB-7166 (FR-3, FR-4) — told at the end of a scan with the songs and albums it made new, after the carry: the sender puts their
     * tags on the new Jellyfin items and runs the comparison with Jellyfin. A failure here never fails the scan.
     */
    var onScanned: (suspend (Set<String>) -> Unit)? = null

    /** FR-276-B3 — told with the albums whose leftover match fields a scan dropped: the media service rewrites their own `album.nfo`. */
    var onHealed: (suspend (Set<String>) -> Unit)? = null

    /** [onlyLibraryId] — a run scoped to one library scans music only when that library is a music one. */
    suspend fun scan(onlyLibraryId: String? = null, progress: MusicStepProgress? = null): MusicScanSummary {
        val cfg = configStore.current
        val libs = musicLibraries(cfg).filter { onlyLibraryId == null || it.jellyfinId == onlyLibraryId }
        if (libs.isEmpty() || cfg.apiKeys.jellyfinUrl.isBlank() || cfg.apiKeys.jellyfinToken.isBlank())
            return MusicScanSummary(0, 0, 0, 0, 0, emptyList())
        val failed = mutableListOf<String>()
        val made = HashSet<String>()
        // DEB-11746 (FR-5.2) — the scan reads Jellyfin one library at a time (three paged reads each), so the count is the libraries.
        progress?.begin(libs.size)
        for ((i, lib) in libs.withIndex()) {
            progress?.at(lib.name.ifBlank { lib.jellyfinId }, i + 1)
            val jf = jellyfinClient.getMusicLibrary(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, lib.jellyfinId)
            if (jf == null) {
                // Nothing is marked missing on a failed fetch — the next run tries again.
                failed += lib.name.ifBlank { lib.jellyfinId }
                continue
            }
            val prev = store.snapshot()
            val rows = MusicIngest.build(lib, jf, prev.artists, prev.albums, prev.tracks, nowEpochSec(), exists)
            store.replaceLibrary(rows)
            if (rows.healedAlbums.isNotEmpty()) onHealed?.let { heal -> runCatching { heal(rows.healedAlbums) }.onFailure {
                if (it is kotlinx.coroutines.CancellationException && !kotlinx.coroutines.currentCoroutineContext().isActive) throw it
                Logger.warn("scan_music: rewriting the healed albums' album.nfo failed — ${it.message}", "music")
            } }
            carryVersionChoices(prev, rows)
            carryJsTags(prev, rows)
            rows.albums.filter { it.missingSince == null && it.id !in prev.albums }.mapTo(made) { it.id }
            rows.tracks.filter { it.missingSince == null && it.id !in prev.tracks }.mapTo(made) { it.id }
            rows.artists.filter { it.missingSince == null && it.id !in prev.artists }.mapTo(made) { it.id }
            lastScanAt = nowEpochSec()
            Logger.info("scan_music: ${lib.name} — ${jf.albums.size} albums, ${jf.tracks.size} tracks, ${rows.artists.size} artists", "music")
        }
        // DEB-11030 (FR-8.1) — each `mb-` artist the view now names has a stored row, one the view no longer makes is marked missing.
        if (failed.size < libs.size) runCatching { store.syncMusicBrainzArtists(nowEpochSec()) }.onFailure {
            if (it is kotlinx.coroutines.CancellationException && !kotlinx.coroutines.currentCoroutineContext().isActive) throw it
            Logger.warn("scan_music: storing the MusicBrainz-only artists failed — ${it.message}", "music")
        }
        onScanned?.let { send -> runCatching { send(made) }.onFailure { if (it is kotlinx.coroutines.CancellationException && !kotlinx.coroutines.currentCoroutineContext().isActive) throw it; Logger.warn("scan_music: the tag send failed — ${it.message}", "music") } }
        val h = store.health()
        val missing = store.snapshot().let { s ->
            val ids = libs.map { it.jellyfinId }.toSet()
            s.albums.values.count { it.libraryId in ids && it.missingSince != null } +
                s.tracks.values.count { it.libraryId in ids && it.missingSince != null }
        }
        return MusicScanSummary(libs.size, h.artists, h.albums, h.tracks, missing, failed)
    }

    /**
     * Phase 292 (dev review 6) — *Convert…* writes a new file beside the old one (same name, `.m4a`), and Jellyfin
     * gives it a new item id. A song that is new in this scan and has the same base name, in the same folder, as a
     * song that just went missing takes over that song's `trk:` version ticks. A file moved or renamed by hand loses
     * them (accepted, and said in 292's build notes).
     */
    private suspend fun carryVersionChoices(prev: MusicStore.Snapshot, rows: MusicLibraryRows) {
        if (prev.choices.keys.none { it.startsWith("trk:") }) return
        fun base(p: String?) = p?.substringBeforeLast('.')
        val gone = rows.tracks.filter { it.missingSince != null && prev.tracks[it.id]?.missingSince == null && "trk:${it.id}" in prev.choices }
            .associateBy { base(it.path) }
        if (gone.isEmpty()) return
        for (t in rows.tracks.filter { it.missingSince == null && it.id !in prev.tracks }) {
            val old = gone[base(t.path)] ?: continue
            store.moveChoices("trk:${old.id}", "trk:${t.id}", copyOnly = true)
        }
    }

    /**
     * DEB-3704 (DEB-3701 FR-7) — a tag follows its song or album to a new Jellyfin id (a Convert, a Lidarr upgrade, a
     * re-import, a folder rename). [MusicTagCarry] finds the pairs, this adds the missing tags with the one writer that
     * may ([MusicJsTagWriter.CARRY]: copy only, never a move, never a removal) and says so on the album's History.
     * Only pairs where a row is new or newly missing in *this* scan are carried, so a tag the owner took off the new
     * file is not put back by the scan after.
     */
    internal suspend fun carryJsTags(prev: MusicStore.Snapshot, rows: MusicLibraryRows) {
        val snap = store.snapshot()
        if (snap.jsTags.isEmpty()) return
        val changed = HashSet<String>()
        for (t in rows.tracks) if ((t.missingSince == null && t.id !in prev.tracks) || (t.missingSince != null && prev.tracks[t.id]?.missingSince == null)) changed += t.id
        for (a in rows.albums) if ((a.missingSince == null && a.id !in prev.albums) || (a.missingSince != null && prev.albums[a.id]?.missingSince == null)) changed += a.id
        for (a in rows.artists) if ((a.missingSince == null && a.id !in prev.artists) || (a.missingSince != null && prev.artists[a.id]?.missingSince == null)) changed += a.id
        if (changed.isEmpty()) return
        val carries = MusicTagCarry.plan(snap, changed)
        if (carries.isEmpty()) return
        store.addJsTags(MusicJsTagWriter.CARRY, carries.flatMap { it.rows })
        // One line per album: the tags that came over, and for songs how many songs they came to.
        val byAlbum = LinkedHashMap<String, MutableList<MusicTagCarry.Carry>>()
        for (c in carries) {
            val album = when (c.kind) { MusicJsTagRow.ALBUM, MusicJsTagRow.ARTIST -> c.to; else -> snap.tracks[c.to]?.albumId ?: continue }
            byAlbum.getOrPut(album) { ArrayList() } += c
        }
        for ((album, cs) in byAlbum) {
            val tags = cs.flatMap { c -> c.rows.map { it.tag } }.distinct().joinToString(", ")
            val songs = cs.count { it.kind == MusicJsTagRow.TRACK }
            runCatching { history?.record(album, "music_js_tags", "tags carried from the replaced ${if (cs.all { it.kind == MusicJsTagRow.ARTIST }) "folder" else "file"}: $tags" + if (songs > 1) " ($songs songs)" else "") }
        }
    }

    companion object {
        /** The libraries this product manages as music: mapped, not skipped, and named `music` by Jellyfin. */
        fun musicLibraries(cfg: AppConfig): List<LibraryMapping> =
            cfg.libraries.filter { it.collectionType.equals("music", ignoreCase = true) && !it.skip && it.jellyfinId.isNotBlank() }
    }
}
