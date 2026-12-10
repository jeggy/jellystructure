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
        val held = read(l.url, l.apiKey) ?: return Outcome("Lidarr could not be read")
        val owned = held.imported.mapNotNull { localPath(libs, it) }.toHashSet()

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
