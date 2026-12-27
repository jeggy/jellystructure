package dev.jellystructure.music

import dev.jellystructure.arr.LidarrClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.config.LibraryMapping
import dev.jellystructure.log.Logger
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.model.TagScope
import dev.jellystructure.nowEpochSec

/**
 * DEB-7162 (`lidarr-imported-music-gets-the-lidarr-tag.md`) — every album and song whose files Lidarr imported carries the
 * jellystructure tag `lidarr`. *Imported* means Lidarr holds a track file at that path (FR-1). The pass only ever adds, through
 * [MusicJsTagWriter.LIDARR] and a ledger that remembers a removal by hand (FR-2, FR-4); a Lidarr that cannot be read ends it
 * with nothing changed (FR-3); nothing is sent to Jellyfin or to Lidarr (FR-5).
 *
 * [read] is the Lidarr read (`LidarrClient.trackFilePaths`), [scan] the music scan, [busy] whether a pipeline run is in progress.
 */
class MusicLidarrTags(
    private val store: MusicStore,
    private val configStore: ConfigStore,
    private val defined: JsTagStore,
    private val read: suspend (url: String, apiKey: String) -> LidarrClient.LidarrHoldings?,
    private val scan: suspend () -> Unit = {},
    private val busy: () -> Boolean = { false },
) {
    /** [skipped] is why nothing ran, or null. [lidarrFiles] counts what Lidarr holds under a music library, [foundOnDisk] those Lidarr found rather than imported (DEB-8074), [unknown] imported ones no present song has. */
    data class Outcome(val skipped: String?, val albums: Int = 0, val songs: Int = 0, val lidarrFiles: Int = 0, val unknown: Int = 0, val foundOnDisk: Int = 0) {
        fun sentence(): String = skipped?.let { "Lidarr tag skipped — $it" }
            ?: "Lidarr tag: $albums album${if (albums == 1) "" else "s"} and $songs song${if (songs == 1) "" else "s"} tagged · Lidarr holds $lidarrFiles file${if (lidarrFiles == 1) "" else "s"}, $foundOnDisk found on disk, not imported, $unknown not in the library yet"
    }

    /** A file Lidarr holds that no present song has: how many times a scan was run for it (FR-6: twice at most). */
    private val scanned = HashMap<String, Int>()

    suspend fun run(): Outcome {
        val cfg = configStore.current
        val l = cfg.lidarr?.takeIf { it.enabled && it.url.isNotBlank() } ?: return Outcome("Lidarr is not connected")
        val def = defined.get(TAG) ?: return Outcome("the tag '$TAG' is not defined")
        if (!TagScope.applies(def.scopes, TagScope.MUSIC)) return Outcome("the tag '$TAG' is not used for Music")
        val libs = MusicScanner.musicLibraries(cfg)
        if (libs.isEmpty()) return Outcome("no music library is mapped")
        val (held, owned) = readOwned(l.url, l.apiKey, libs) ?: return Outcome("Lidarr could not be read")

        var unknown = unknownOf(owned)
        if (unknown.isNotEmpty() && !busy() && unknown.any { (scanned[it] ?: 0) < MAX_SCANS_PER_FILE }) {
            unknown.forEach { scanned[it] = (scanned[it] ?: 0) + 1 }
            runCatching { scan() }.onFailure { Logger.warn("Lidarr tag: the music scan failed: ${it.message}", "music") }
            unknown = unknownOf(owned)
        }
        scanned.keys.retainAll(unknown)

        val (albums, songs) = store.addJsTagsOnce(MusicJsTagWriter.LIDARR, TAG, plan(store.snapshot(), owned), nowEpochSec())
        return Outcome(null, albums, songs, owned.size + held.foundOnDisk, unknown.size, held.foundOnDisk)
    }

    /** FR-1 — one Lidarr read, and the paths it imported as jellystructure's. Null when Lidarr cannot be read (FR-3). */
    private suspend fun readOwned(url: String, apiKey: String, libs: List<LibraryMapping>): Pair<LidarrClient.LidarrHoldings, Set<String>>? {
        val held = read(url, apiKey) ?: return null
        return held to held.imported.mapNotNull { localPath(libs, it) }.toHashSet()
    }

    /** DEB-11055 (DEB-7162 FR-7) — the albums and songs carrying the tag that Lidarr did not import. */
    class NotImported(val albums: List<MusicStore.LidarrSubject>, val songs: List<MusicStore.LidarrSubject>)

    /**
     * FR-7 — present songs carrying [TAG] whose path is not one Lidarr imported, and present albums carrying it none of whose
     * present songs is. Null when Lidarr cannot be read: a failed read, an unconnected Lidarr, or no import event at all
     * while it holds files (a history read that went wrong). Never partial.
     */
    suspend fun notImported(): NotImported? {
        val cfg = configStore.current
        val l = cfg.lidarr?.takeIf { it.enabled && it.url.isNotBlank() } ?: return null
        val libs = MusicScanner.musicLibraries(cfg)
        if (libs.isEmpty()) return null
        val (held, owned) = readOwned(l.url, l.apiKey, libs) ?: return null
        if (held.imported.isEmpty() && held.foundOnDisk > 0) return null
        val snap = store.snapshot()
        val songs = snap.tracks.values.filter { t -> t.missingSince == null && TAG in snap.jsTagsOf(t.id) && t.path?.let { it !in owned } != false }
            .map { MusicStore.LidarrSubject(it.id, MusicJsTagRow.TRACK, it.path?.let(::trackKey) ?: "track:${it.id}") }
        val albums = snap.albums.values.filter { a ->
            a.missingSince == null && TAG in snap.jsTagsOf(a.id) &&
                snap.tracksByAlbum[a.id].orEmpty().none { t -> t.missingSince == null && t.path?.let { it in owned } == true }
        }.map { MusicStore.LidarrSubject(it.id, MusicJsTagRow.ALBUM, albumKey(it)) }
        return NotImported(albums, songs)
    }

    /** FR-7 — the removal: recomputed here, never the count the admin showed. Returns (albums, songs) removed, or null when Lidarr cannot be read. */
    suspend fun removeNotImported(): Pair<Int, Int>? {
        val n = notImported() ?: return null
        val (albums, songs) = store.removeJsTagsForgetting(MusicJsTagWriter.LIDARR_NOT_IMPORTED, TAG, n.albums + n.songs)
        Logger.info("Lidarr tag: removed by hand from $albums album${if (albums == 1) "" else "s"} and $songs song${if (songs == 1) "" else "s"} that Lidarr did not import", "music")
        return albums to songs
    }

    private fun unknownOf(owned: Set<String>): Set<String> {
        val present = store.snapshot().tracks.values.filter { it.missingSince == null }.mapNotNullTo(HashSet()) { it.path }
        return owned.filterTo(HashSet()) { it !in present }
    }

    companion object {
        /** The owner's tag (DEB-7154). This build never creates, renames or edits its definition. */
        const val TAG = "lidarr"
        const val MAX_SCANS_PER_FILE = 2

        /**
         * FR-1 — Lidarr's path (Jellyfin's, one container view) as jellystructure's, through the library's `jellyfin_path` →
         * `local_path` swap; a library with no `jellyfin_path` sees one path in both, so the path must already be local.
         * Null for a path under no music library.
         */
        fun localPath(libs: List<LibraryMapping>, path: String): String? = libs.firstNotNullOfOrNull { lib ->
            val j = lib.jellyfinPath.trimEnd('/')
            val loc = lib.localPath.trimEnd('/')
            when {
                j.isNotBlank() && path.startsWith("$j/") -> MusicIngest.localPath(lib, path)
                j.isBlank() && loc.isNotBlank() && path.startsWith("$loc/") -> path
                else -> null
            }
        }

        /** FR-4 — a song is remembered by its path without the extension (MP3 → FLAC keeps it), an album by its folder. */
        fun trackKey(path: String): String = "track:" + path.substringBeforeLast('.')
        fun albumKey(album: dev.jellystructure.model.MusicAlbum): String = "album:" + (album.path?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: album.id)

        /**
         * FR-1 — the present songs whose path Lidarr holds, and the present albums with at least one such song. A song that
         * Lidarr does not hold is not tagged, even when its album is.
         */
        fun plan(snap: MusicStore.Snapshot, owned: Set<String>): List<MusicStore.LidarrSubject> {
            val out = ArrayList<MusicStore.LidarrSubject>()
            val albums = LinkedHashSet<String>()
            for (t in snap.tracks.values) {
                val p = t.path ?: continue
                if (t.missingSince != null || p !in owned) continue
                out += MusicStore.LidarrSubject(t.id, MusicJsTagRow.TRACK, trackKey(p))
                t.albumId?.let { albums += it }
            }
            for (id in albums) {
                val a = snap.albums[id]?.takeIf { it.missingSince == null } ?: continue
                out += MusicStore.LidarrSubject(a.id, MusicJsTagRow.ALBUM, albumKey(a))
            }
            return out
        }
    }
}
