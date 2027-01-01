package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.io.FileIo
import dev.jellystructure.log.Logger
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.ArtworkFetch
import dev.jellystructure.media.KnownFailures
import dev.jellystructure.media.FfmpegRunner
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.SniffedImage
import dev.jellystructure.media.sniffImageSignature
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicArt
import dev.jellystructure.model.MusicArtCandidate
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.LrcText
import dev.jellystructure.model.MusicLyrics
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicTrack
import dev.jellystructure.nowEpochSec
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

data class MusicStepSummary(val parts: List<String>) {
    fun sentence(): String = parts.filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "nothing to do" }
}

/**
 * Phase 277 — the music library's files: covers and artist pictures (FR-277-1/2), biographies (FR-277-6), lyrics
 * sidecars (FR-277-8) and `album.nfo` / `artist.nfo` (FR-277-4), with Jellyfin told about each album that changed
 * (FR-277-5). Every automatic write respects a lock (`.manual`, 133/151's marker) and never replaces a file the
 * folder already has on a `missing`-scope run.
 */
class MusicMediaService(
    private val store: MusicStore,
    private val artwork: ArtworkDownloader,
    private val configStore: ConfigStore,
    private val jellyfin: JellyfinClient,
    val fanart: FanartTvClient,
    private val history: MediaHistory? = null,
    // DEB-5537 (FR-1) — a cover the Cover Art Archive answered 404 for is not asked for again by the scheduled pass.
    private val knownFailures: KnownFailures? = null,
    // DEB-7916 (FR-277-1c) — Discogs, the last source; it reaches an album through MusicBrainz's own release link.
    val discogs: DiscogsClient = DiscogsClient { "" },
    private val mb: MusicBrainzClient? = null,
    // DEB-11030 (`one-person-is-one-artist` FR-8.3) — jellystructure's data folder; an `mb-` artist's pictures live in `{dataDir}/music-artists/mb-{mbid}/`.
    private val dataDir: String? = null,
) {
    /** Seams for the covers' tests: the download, and whether the Archive lists no front image for an album. */
    internal var fetchCover: suspend (url: String, dest: String) -> ArtworkFetch = { url, dest -> artwork.downloadResult(url, dest) }
    /** Seam for the artist pictures' tests: the Wikimedia Commons file behind an `image` link. */
    internal var commonsPicture: suspend (filePageUrl: String) -> MusicArtCandidate? = { WikimediaCommons.picture(it) }
    internal var caaImages: suspend (releaseMbid: String?, releaseGroupMbid: String?) -> List<MusicArtCandidate>? = { r, g -> CoverArtArchive.images(r, g) }
    internal var noFrontOnCaa: suspend (MusicAlbum) -> Boolean = { a -> caaImages(a.releaseMbid, a.releaseGroupMbid)?.none { it.kind == "front" } == true }

    companion object {
        private val COVER_FILES = listOf("cover.jpg", "cover.jpeg", "cover.png", "folder.jpg", "folder.jpeg", "folder.png", "front.jpg", "front.png")
        private val THUMB_FILES = listOf("folder.jpg", "folder.jpeg", "folder.png", "artist.jpg", "artist.png", "thumb.jpg", "poster.jpg")
        private val BACKDROP_FILES = listOf("backdrop.jpg", "fanart.jpg", "background.jpg")
        private val LOGO_FILES = listOf("logo.png", "clearlogo.png")
        val BIO_LANGUAGES = listOf("en", "da", "fo")
        private const val LYRICS_RETRY_SEC = 30L * 86_400
    }

    private fun exists(p: String) = SystemFileSystem.exists(Path(p))
    private fun dir(p: String) = p.trimEnd('/')

    // ── paths ──

    fun coverPath(a: MusicAlbum): String? = a.path?.let { "${dir(it)}/cover.jpg" }
    /** The folder an artist's pictures are in: its own in the library, or (FR-8.3) the data folder's for an `mb-` artist; null for a credit-only Jellyfin row. */
    fun artistFolder(a: MusicArtist): String? = a.path?.let { dir(it) }
        ?: if (a.id.startsWith(MusicArtistIdentity.SYNTHETIC)) dataDir?.let { "${dir(it)}/music-artists/${a.id}" } else null
    fun artistImagePath(a: MusicArtist, kind: String): String? = artistFolder(a)?.let { p ->
        when (kind) { "thumb" -> "$p/folder.jpg"; "background" -> "$p/backdrop.jpg"; "logo" -> "$p/logo.png"; else -> null }
    }
    /** The file a viewer or the admin is shown: whatever cover the folder has, not only the one written here. */
    fun existingCover(a: MusicAlbum): String? = a.path?.let { p -> COVER_FILES.map { "${dir(p)}/$it" }.firstOrNull { exists(it) } }
    fun existingArtistImage(a: MusicArtist, kind: String): String? = artistFolder(a)?.let { p ->
        val names = when (kind) { "thumb" -> THUMB_FILES; "background" -> BACKDROP_FILES; "logo" -> LOGO_FILES; else -> emptyList() }
        names.map { "$p/$it" }.firstOrNull { exists(it) }
    }
    /** A data-folder artist's folder is made when its first picture is written. */
    private fun ensureFolderOf(dest: String) { runCatching { SystemFileSystem.createDirectories(Path(dest.substringBeforeLast('/'))) } }
    fun isLocked(path: String?): Boolean = path != null && artwork.isManual(path)

    private fun lyricsSidecar(t: MusicTrack): Pair<String, String>? {
        val base = t.path?.substringBeforeLast('.') ?: return null
        listOf("lrc" to MusicLyrics.SYNCED, "elrc" to MusicLyrics.SYNCED, "txt" to MusicLyrics.PLAIN).forEach { (ext, state) ->
            if (exists("$base.$ext")) return "$base.$ext" to state
        }
        return null
    }

    /** FR-277-8 — where a track's lyrics stand now: a sidecar on disk wins over the last lookup's memory. */
    fun lyricsStateOf(t: MusicTrack): String? = if (t.lyricsState == MusicLyrics.BLOCKED) MusicLyrics.BLOCKED
        else lyricsSidecar(t)?.second ?: t.lyricsState?.takeIf { it == MusicLyrics.INSTRUMENTAL || it == MusicLyrics.NONE }
    fun lyricsFile(t: MusicTrack): String? = lyricsSidecar(t)?.first

    // ── Jellyfin ──

    private suspend fun refreshInJellyfin(albums: Collection<MusicAlbum>, artists: Collection<MusicArtist>) {
        val cfg = configStore.current
        if (cfg.apiKeys.jellyfinUrl.isBlank() || cfg.apiKeys.jellyfinToken.isBlank()) return
        for (a in albums) jellyfin.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, a.id, full = true, recursive = true)
        for (a in artists.filter { it.path != null }) jellyfin.refreshItem(cfg.apiKeys.jellyfinUrl, cfg.apiKeys.jellyfinToken, a.id, full = true)
    }

    suspend fun syncAlbum(albumId: String) {
        val a = store.album(albumId) ?: return
        refreshInJellyfin(listOf(a), a.albumArtists.mapNotNull { store.artist(it.artistId) })
    }

    // ── fetch_music_artwork (FR-277-1, FR-277-6) ──

    /** Phase 278 — the Library's *Fetch covers* on a selection: those albums and their album artists, re-fetched. */
    suspend fun fetchArtworkFor(albumIds: Set<String>): MusicStepSummary = fetchArtwork(scopeAll = true, albumIds = albumIds)

    suspend fun fetchArtwork(scopeAll: Boolean, albumIds: Set<String>? = null, scheduled: Boolean = false, progress: MusicStepProgress? = null): MusicStepSummary {
        // DEB-11030 (FR-8.1) — the `mb-` artists' rows are stored before the run looks at the artists.
        store.syncMusicBrainzArtists(nowEpochSec())
        val snap = store.snapshot()
        // A selection's artists are read through MusicBrainz's credit too (FR-1/FR-2), so an `mb-` artist of a chosen album is fetched with it.
        val artistIds = albumIds?.let { ids ->
            (ids.mapNotNull { snap.albums[it] } + ids.mapNotNull { snap.identity.snapshot.albums[it] }).flatMap { a -> a.albumArtists.map { it.artistId } }.toSet()
        }
        // FR-9.2 — an `mb-` artist is in the Artists list (FR-5) with an album of their own or a song they are credited first on.
        val listed: Set<String> by lazy {
            val v = snap.identity.snapshot
            HashSet<String>().apply {
                v.albums.values.filter { it.missingSince == null }.forEach { a -> a.albumArtists.forEach { add(it.artistId) } }
                v.tracks.values.filter { it.missingSince == null }.forEach { t -> t.artists.firstOrNull()?.let { add(it.artistId) } }
            }
        }
        var covers = 0; var noCover = 0; var pictures = 0; var bios = 0
        val changedAlbums = mutableListOf<MusicAlbum>()
        val notOnCaa = knownFailures?.pass(KnownFailures.COVER_ART, "covers the Cover Art Archive does not have")
        val notOnDiscogs = knownFailures?.pass(KnownFailures.DISCOGS_ART, "pictures Discogs does not have")
        var fromDiscogs = 0
        discogs.newPass()
        // DEB-11746 (FR-5.2) — the count is the albums looked at, then the artists; each is named as its turn comes.
        val albumList = snap.albums.values.filter { it.missingSince == null && it.matchState == MusicMatch.MATCHED && it.releaseGroupMbid != null && (albumIds == null || it.id in albumIds) }
        val artistList = snap.artists.values.filter { it.missingSince == null && it.matchState == MusicMatch.MATCHED && it.mbid != null && (artistIds == null || it.id in artistIds) }
        progress?.begin(albumList.size + artistList.size)
        for ((i, a) in albumList.withIndex()) {
            progress?.at(MusicStepProgress.albumLabel(a), i + 1)
            val dest = coverPath(a) ?: continue
            if (isLocked(dest)) continue
            // FR-277-1c.5 — a cover that came from Discogs counts as missing to the sources before it.
            val discogsFile = a.coverState == MusicArt.FILE && a.coverSource == "discogs"
            if (!scopeAll && a.coverState == MusicArt.FILE && !discogsFile) continue
            val url = CoverArtArchive.frontUrl(a.releaseGroupMbid!!)
            // FR-1 — only the scheduled pass leaves a known 404 alone; the Library's Fetch covers is an operator action and asks again.
            val knownOnCaa = scheduled && knownFailures?.skip(KnownFailures.COVER_ART, url, 0, 0, notOnCaa) == true
            val noFront: Boolean
            if (knownOnCaa) noFront = a.coverMissingOnCaa
            else {
                val fetched = fetchCover(url, dest)
                if (fetched == ArtworkFetch.OK) {
                    knownFailures?.forget(KnownFailures.COVER_ART, url)
                    covers++
                    store.putAlbum(a.copy(coverState = MusicArt.FILE, coverSource = "caa", coverMissingOnCaa = false, updatedAt = nowEpochSec()))
                    changedAlbums += a
                    history?.record(a.id, "music_cover", "Cover from the Cover Art Archive")
                    continue
                }
                // FR-1 — the Archive's own answer that the image is not there will not change by asking again; the downloader's WARN is the one line.
                if (fetched == ArtworkFetch.NOT_FOUND) knownFailures?.record(KnownFailures.COVER_ART, url, 0, 0, "HTTP 404")
                noFront = noFrontOnCaa(a)
                if (noFront && !a.coverMissingOnCaa) store.putAlbum(a.copy(coverMissingOnCaa = true))
            }
            if (!noFront) continue
            // FR-277-1c — Discogs, only when the Archive has no front, and never over a file another source wrote.
            if (discogs.available && !discogs.stopped && (a.coverState != MusicArt.FILE || (discogsFile && scopeAll))) {
                if (discogsCover(store.album(a.id) ?: a, dest, scheduled, notOnDiscogs)) {
                    covers++; fromDiscogs++; changedAlbums += a
                    continue
                }
            }
            noCover++
        }
        notOnCaa?.log()   // FR-4 — one line for the pass, counts only
        notOnDiscogs?.log()
        val changedArtists = mutableListOf<MusicArtist>()
        for ((i, stored) in artistList.withIndex()) {
            progress?.at(stored.name, albumList.size + i + 1)
            val mbOnly = stored.id.startsWith(MusicArtistIdentity.SYNTHETIC)
            // FR-9 — an `mb-` row is made by the scan from a credit, so MusicBrainz's own page of the person is read once for its links.
            var mbFailed = false
            val ar = if (mbOnly && stored.urls.isEmpty() && (stored.bioFetchedAt == null || scopeAll) && mb != null && configStore.current.musicbrainz.enabled)
                mb.artist(stored.mbid!!)?.let { stored.withMusicBrainz(it) } ?: stored.also { mbFailed = true } else stored
            var updated = ar
            if (artistFolder(ar) != null) {
                val fa = if (fanart.available) fanart.artist(ar.mbid!!) else null
                // FR-9.2 — fanart.tv's backdrop and logo only for an `mb-` artist who is in the Artists list; a guest gets a picture and a biography.
                val wide = !mbOnly || ar.id in listed
                // FR-277-1c.5 — a picture that came from Discogs counts as missing to the sources before it.
                val discogsFile = ar.imageState == MusicArt.FILE && ar.imageSource == "discogs"
                val thumbState = if (discogsFile) MusicArt.NONE else ar.imageState
                suspend fun put(kind: String, url: String?, state: String): Boolean {
                    val dest = artistImagePath(ar, kind) ?: return false
                    if (url == null || isLocked(dest) || (!scopeAll && state == MusicArt.FILE)) return false
                    ensureFolderOf(dest)
                    return fetchCover(url, dest) == ArtworkFetch.OK
                }
                var gotThumb = false
                if (fa != null) {
                    if (put("thumb", fa.thumbs.firstOrNull()?.url, thumbState)) { gotThumb = true; updated = updated.copy(imageState = MusicArt.FILE, imageSource = "fanart.tv", imageCredit = null, updatedAt = nowEpochSec()); pictures++ }
                    if (wide && put("background", fa.backgrounds.firstOrNull()?.url, ar.backdropState)) updated = updated.copy(backdropState = MusicArt.FILE, updatedAt = nowEpochSec())
                    if (wide && put("logo", fa.logos.firstOrNull()?.url, ar.logoState)) updated = updated.copy(logoState = MusicArt.FILE, updatedAt = nowEpochSec())
                }
                // FR-277-1b — fanart.tv's thumb, then Commons (with a fanart.tv key too), then Discogs.
                val thumbDest = artistImagePath(ar, "thumb")
                val thumbWanted = !gotThumb && thumbDest != null && !isLocked(thumbDest) && (scopeAll || thumbState != MusicArt.FILE)
                if (thumbWanted) {
                    ar.urls["image"]?.let { commonsPicture(it) }?.let { pic ->
                        if (put("thumb", pic.url, thumbState)) { gotThumb = true; updated = updated.copy(imageState = MusicArt.FILE, imageSource = "commons", imageCredit = pic.credit, updatedAt = nowEpochSec()); pictures++ }
                    }
                }
                if (thumbWanted && !gotThumb && discogs.available && !discogs.stopped && !MusicBrainzSpecialArtists.isSpecial(ar.mbid) &&
                    (ar.imageState != MusicArt.FILE || (discogsFile && scopeAll))) {
                    if (discogsArtistPicture(ar, thumbDest!!, scheduled, notOnDiscogs)) {
                        updated = updated.copy(imageState = MusicArt.FILE, imageSource = "discogs", imageCredit = null, updatedAt = nowEpochSec())
                        pictures++; fromDiscogs++
                    }
                }
            }
            if (ar.biographyEdited == null && (ar.bioFetchedAt == null || scopeAll) && !mbFailed) {
                val (leads, source) = WikipediaBio.leads(ar.urls, BIO_LANGUAGES)
                updated = updated.copy(biographies = leads.ifEmpty { ar.biographies }, biographySource = source ?: ar.biographySource, bioFetchedAt = nowEpochSec())
                if (leads.isNotEmpty()) bios++
            }
            if (updated != stored) { store.putArtist(updated); if (updated.imageState != ar.imageState || updated.backdropState != ar.backdropState || updated.logoState != ar.logoState) changedArtists += updated }
        }
        refreshInJellyfin(changedAlbums, changedArtists)
        return MusicStepSummary(listOf(
            if (covers > 0) "$covers covers fetched" else "",
            if (noCover > 0) "$noCover without a cover on the Cover Art Archive" else "",
            if (pictures > 0) "$pictures artist pictures" else "",
            if (bios > 0) "$bios biographies" else "",
            if (fromDiscogs > 0) "$fromDiscogs from Discogs" else "",
        ))
    }

    /** What MusicBrainz knows of the person, as the artist match stores it (`MusicMatchService.withMb`) — for an `mb-` row that no match has read. */
    private fun MusicArtist.withMusicBrainz(a: MbArtist) = copy(
        mbid = a.id, matchState = MusicMatch.MATCHED, type = a.type, country = a.country,
        lifeSpan = MusicScoring.lifeSpan(a.lifeSpan), disambiguation = a.disambiguation?.takeIf { it.isNotBlank() },
        mbSortName = a.sortName, aliases = a.aliases.map { it.name }.filter { it.isNotBlank() }.distinct().take(12),
        mbGenres = MusicScoring.votes(a.genres), urls = MusicScoring.urls(a.relations),
    )

    // ── Discogs (DEB-7916, FR-277-1c) ──

    private class DiscogsTarget(val album: MusicAlbum, val ref: DiscogsUrl.Ref?)

    /**
     * The Discogs page of a matched album, through MusicBrainz only: the release id kept on the album, else the release's own
     * `discogs` URL relationship (read once, and kept), else the `discogs` master link of the release-group. Null ref = MusicBrainz
     * links no Discogs page. [persist] false reads without writing the album (the Artwork tab's GET).
     */
    private suspend fun discogsTargetOf(a: MusicAlbum, persist: Boolean): DiscogsTarget {
        val mbid = a.releaseMbid
        if (a.discogsReleaseId != null && a.discogsForRelease == mbid) return DiscogsTarget(a, DiscogsUrl.Ref(DiscogsUrl.Kind.RELEASE, a.discogsReleaseId))
        var cur = a
        if (mbid != null && mb != null && configStore.current.musicbrainz.enabled) {
            val link = mb.releaseUrlRels(mbid)?.let { MusicScoring.urls(it.relations)["discogs"] }?.let { DiscogsUrl.parse(it) }?.takeIf { it.kind == DiscogsUrl.Kind.RELEASE }
            if (link != null) {
                cur = a.copy(discogsReleaseId = link.id, discogsForRelease = mbid)
                if (persist) store.putAlbum(cur)
                return DiscogsTarget(cur, link)
            }
        }
        return DiscogsTarget(cur, DiscogsUrl.parse(a.urls["discogs"])?.takeIf { it.kind == DiscogsUrl.Kind.MASTER })
    }

    /** One Discogs lookup for an album's cover: true = `cover.jpg` was written from Discogs's `primary` image (else the first). */
    private suspend fun discogsCover(a: MusicAlbum, dest: String, scheduled: Boolean, pass: KnownFailures.Pass?): Boolean {
        // MusicBrainz links no Discogs page: asked again after a week, or by the operator's Fetch covers.
        val none = "no-link/${a.releaseMbid ?: a.releaseGroupMbid}"
        if (scheduled && knownFailures?.skip(KnownFailures.DISCOGS_ART, none, 0, 0, pass) == true) return false
        val target = discogsTargetOf(a, persist = true)
        val ref = target.ref
        if (ref == null) {
            knownFailures?.record(KnownFailures.DISCOGS_ART, none, 0, 0, "no Discogs link on MusicBrainz")
            return false
        }
        val cur = target.album
        if (!discogsImage(ref, "front", "other", scheduled, pass, dest)) return false
        store.putAlbum(cur.copy(coverState = MusicArt.FILE, coverSource = "discogs", updatedAt = nowEpochSec()))
        history?.record(a.id, "music_cover", "Cover from Discogs")
        return true
    }

    /** One Discogs lookup for an artist's picture: true = `folder.jpg` was written from Discogs's `primary` image (else the first). */
    private suspend fun discogsArtistPicture(ar: MusicArtist, dest: String, scheduled: Boolean, pass: KnownFailures.Pass?): Boolean {
        val ref = DiscogsUrl.parse(ar.urls["discogs"])?.takeIf { it.kind == DiscogsUrl.Kind.ARTIST } ?: return false
        return discogsImage(ref, "thumb", "thumb", scheduled, pass, dest)
    }

    /** Ask Discogs for [ref]'s images and download the first to [dest]. False = nothing written (a 404 or an empty page is a known failure). */
    private suspend fun discogsImage(ref: DiscogsUrl.Ref, primaryKind: String, otherKind: String, scheduled: Boolean, pass: KnownFailures.Pass?, dest: String): Boolean {
        val input = ref.input
        if (scheduled && knownFailures?.skip(KnownFailures.DISCOGS_ART, input, 0, 0, pass) == true) return false
        val answer = discogs.images(ref, primaryKind, otherKind)
        when (answer.outcome) {
            DiscogsClient.Outcome.NOT_FOUND -> { knownFailures?.record(KnownFailures.DISCOGS_ART, input, 0, 0, "HTTP 404"); return false }
            DiscogsClient.Outcome.NO_IMAGE -> { knownFailures?.record(KnownFailures.DISCOGS_ART, input, 0, 0, "no image"); return false }
            DiscogsClient.Outcome.OK -> Unit
            else -> return false
        }
        val first = answer.images.first()
        discogs.pace()
        // one-person-is-one-artist FR-8.3 — an `mb-` artist's folder is made when its first picture is written, and Discogs can be the first.
        ensureFolderOf(dest)
        val fetched = fetchCover(first.url, dest)
        if (fetched == ArtworkFetch.OK) { knownFailures?.forget(KnownFailures.DISCOGS_ART, input); return true }
        if (fetched == ArtworkFetch.NOT_FOUND) knownFailures?.record(KnownFailures.DISCOGS_ART, input, 0, 0, "HTTP 404")
        return false
    }

    // ── fetch_lyrics (FR-277-8) ──

    suspend fun fetchLyrics(scopeAll: Boolean, albumIds: Set<String>? = null, force: Boolean = false, progress: MusicStepProgress? = null): MusicStepSummary {
        val snap = store.snapshot()
        val now = nowEpochSec()
        var found = 0; var none = 0
        val touched = LinkedHashSet<String>()
        val converted = LinkedHashMap<String, Int>()
        val updates = mutableListOf<MusicTrack>()
        var skipped = 0
        // DEB-11746 (FR-5.2) — the count is the songs looked at; each is named with its album as its turn comes.
        val songs = snap.tracks.values.filter { it.missingSince == null && it.path != null && (albumIds == null || it.albumId in albumIds) }
        progress?.begin(songs.size)
        for ((i, t) in songs.withIndex()) {
            progress?.at(t.albumId?.let { snap.albums[it] }?.let(MusicStepProgress::albumLabel) ?: t.title, i + 1)
            // Phase 292 (dev review 8b/8c) — *Remove the lyrics* is final; a song with no singing is never asked about.
            if (t.lyricsState == MusicLyrics.BLOCKED) continue
            val answer by lazy { snap.versions.of(t) }
            val sidecar = lyricsSidecar(t)
            if (sidecar != null) {
                val (file, state) = sidecar
                // Dev review 8a — backfill: a sidecar no newer than the last lookup was there before we looked.
                val source = t.lyricsSource ?: run {
                    val mtime = dev.jellystructure.media.FileIntegrityService.stampOf(file)?.mtime
                    if (t.lyricsCheckedAt != null && mtime != null && mtime >= t.lyricsCheckedAt) dev.jellystructure.model.MusicLyricsSource.LRCLIB else dev.jellystructure.model.MusicLyricsSource.FOUND
                }
                val hash = t.lyricsHash ?: if (source == dev.jellystructure.model.MusicLyricsSource.LRCLIB) fileHash(file) else null
                val ours = source == dev.jellystructure.model.MusicLyricsSource.LRCLIB && hash != null && fileHash(file) == hash
                // FR-277-8a item 2 — a live song's timing that jellystructure wrote is removed; the words stay.
                if (state == MusicLyrics.SYNCED && ours && answer.wordsOnly) {
                    val c = timingRemoved(t, file, now)
                    if (c != null) { updates += c; t.albumId?.let { converted[it] = (converted[it] ?: 0) + 1 }; continue }
                }
                // Item 4 — the way back: a song that is no longer live is asked again, and our words-only `.txt` goes.
                if (state == MusicLyrics.PLAIN && t.lyricsWordsOnly && ours && !answer.wordsOnly && !answer.blocksLyrics) {
                    val c = timingBack(t, file, now)
                    if (c != null) { updates += c.first; if (c.second) { found++; t.albumId?.let { touched += it } }; continue }
                }
                if (t.lyricsState != state || t.lyricsSource != source || t.lyricsHash != hash)
                    updates += t.copy(lyricsState = state, lyricsCheckedAt = if (t.lyricsState != state) now else t.lyricsCheckedAt, lyricsSource = source, lyricsHash = hash)
                continue
            }
            if (answer.blocksLyrics) { skipped++; continue }
            val due = force || scopeAll || t.lyricsCheckedAt == null || now - t.lyricsCheckedAt >= LYRICS_RETRY_SEC
            if (!due) continue
            val artist = t.artists.firstOrNull()?.name ?: continue
            val album = t.albumId?.let { snap.albums[it]?.title }
            val l = lrclibFind(artist, t.title, album, t.durationMs?.let { (it / 1000).toInt() }) ?: continue   // no answer: next time
            val base = t.path!!.substringBeforeLast('.')
            // FR-277-8a — a live song gets the words of a synced answer, never its timing.
            val wordsOnly = answer.wordsOnly && l.synced != null
            val plainText = if (wordsOnly) (l.plain ?: LrcText.strip(l.synced!!)).takeIf { it.isNotBlank() } else l.plain
            val written = when {
                wordsOnly -> plainText
                l.synced != null -> l.synced
                else -> plainText
            }
            val state = when {
                wordsOnly -> plainText?.let { if (writeText("$base.txt", it)) MusicLyrics.PLAIN else null }
                l.synced != null -> if (writeText("$base.lrc", l.synced)) MusicLyrics.SYNCED else null
                plainText != null -> if (writeText("$base.txt", plainText)) MusicLyrics.PLAIN else null
                l.instrumental -> MusicLyrics.INSTRUMENTAL
                else -> MusicLyrics.NONE
            } ?: continue
            if (state == MusicLyrics.SYNCED || state == MusicLyrics.PLAIN) { found++; t.albumId?.let { touched += it } } else none++
            // Dev review 8a — what was written, so only our own file is ever removed.
            updates += if (written != null) t.copy(lyricsState = state, lyricsCheckedAt = now, lyricsSource = dev.jellystructure.model.MusicLyricsSource.LRCLIB, lyricsLrclibId = l.id, lyricsHash = dev.jellystructure.auth.sha256Hex(written), lyricsWordsOnly = wordsOnly)
                else t.copy(lyricsState = state, lyricsCheckedAt = now)
        }
        store.putTracks(updates)
        refreshInJellyfin((touched + converted.keys).mapNotNull { snap.albums[it] }, emptyList())
        touched.forEach { history?.record(it, "music_lyrics", "Lyrics fetched from LRCLIB") }
        converted.forEach { (id, n) -> history?.record(id, "music_lyrics", "Timing removed from $n live song${if (n == 1) "" else "s"} — the words are kept") }
        val timing = converted.values.sum()
        return MusicStepSummary(listOf(if (found > 0) "$found songs got lyrics" else "", if (none > 0) "$none without" else "",
            if (timing > 0) "$timing live songs lost their timing" else "",
            if (skipped > 0) "$skipped not looked up (no singing)" else ""))
    }

    /** Seam for the lyrics tests: LRCLIB's answer for one song. */
    internal var lrclibFind: suspend (artist: String, title: String, album: String?, durationSec: Int?) -> Lrclib.Lyrics? =
        { artist, title, album, dur -> Lrclib.find(artist, title, album, dur) }

    /**
     * FR-277-8a item 2 — [t]'s `.lrc`/`.elrc` at [file] is ours (the caller checked the hash) and the song is live:
     * write `{track}.txt` from it, delete [file]. A `.txt` that is not ours already there is kept, and only [file]
     * goes. Null = nothing changed (the words could not be written).
     */
    private suspend fun timingRemoved(t: MusicTrack, file: String, now: Long): MusicTrack? {
        val base = t.path!!.substringBeforeLast('.')
        val txt = "$base.txt"
        if (exists(txt)) {
            if (platform.posix.remove(file) != 0) return null
            return t.copy(lyricsState = MusicLyrics.PLAIN, lyricsSource = dev.jellystructure.model.MusicLyricsSource.FOUND, lyricsHash = null, lyricsWordsOnly = false)
        }
        val words = runCatching { LrcText.strip(FileIo.readText(Path(file))) }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        if (!writeText(txt, words)) return null
        platform.posix.remove(file)
        return t.copy(lyricsState = MusicLyrics.PLAIN, lyricsCheckedAt = now, lyricsSource = dev.jellystructure.model.MusicLyricsSource.LRCLIB,
            lyricsHash = dev.jellystructure.auth.sha256Hex(words), lyricsWordsOnly = true)
    }

    /**
     * FR-277-8a item 4 — the song is no longer live and [file] is the words-only `.txt` we wrote: ask LRCLIB again.
     * Synced: write `.lrc` and delete [file]. Plain only (or nothing): keep [file]. No answer = null, so the song is
     * asked again on the next run. The flag says whether a file was written.
     */
    private suspend fun timingBack(t: MusicTrack, file: String, now: Long): Pair<MusicTrack, Boolean>? {
        val snap = store.snapshot()
        val artist = t.artists.firstOrNull()?.name ?: return null
        val album = t.albumId?.let { snap.albums[it]?.title }
        val l = lrclibFind(artist, t.title, album, t.durationMs?.let { (it / 1000).toInt() }) ?: return null
        val synced = l.synced
        if (synced != null) {
            if (!writeText("${t.path!!.substringBeforeLast('.')}.lrc", synced)) return null
            platform.posix.remove(file)
            return t.copy(lyricsState = MusicLyrics.SYNCED, lyricsCheckedAt = now, lyricsSource = dev.jellystructure.model.MusicLyricsSource.LRCLIB,
                lyricsLrclibId = l.id, lyricsHash = dev.jellystructure.auth.sha256Hex(synced), lyricsWordsOnly = false) to true
        }
        return t.copy(lyricsCheckedAt = now, lyricsWordsOnly = false) to false
    }

    private fun fileHash(path: String): String? = runCatching { FileIo.readText(Path(path)) }.getOrNull()?.let { dev.jellystructure.auth.sha256Hex(it) }

    /**
     * Phase 292 (FR-292-15 action 1, dev review 8) — *Remove the lyrics*, pressed by the admin, never run on its own:
     * every song of the Dashboard row loses the sidecar **jellystructure wrote** (and only while the file is still
     * what was written), keeps any embedded lyric and any file someone else put there, and is marked [MusicLyrics.BLOCKED]
     * so no run gives it lyrics again. The albums are refreshed in Jellyfin.
     */
    suspend fun removeLyricsOnNoSinging(trackIds: Collection<String>? = null): String {
        val snap = store.snapshot()
        val songs = snap.tracks.values.filter { it.missingSince == null && (trackIds == null || it.id in trackIds) && snap.versions.lyricsOnNoSinging(it) }
        if (songs.isEmpty()) return "Nothing to remove"
        var deleted = 0; var kept = 0
        val now = nowEpochSec()
        val updates = songs.map { t ->
            val file = lyricsFile(t)
            if (file != null) {
                val ours = t.lyricsSource == dev.jellystructure.model.MusicLyricsSource.LRCLIB && t.lyricsHash != null && fileHash(file) == t.lyricsHash
                if (ours && platform.posix.remove(file) == 0) deleted++ else kept++
            }
            t.copy(lyricsState = MusicLyrics.BLOCKED, lyricsCheckedAt = now)
        }
        store.putTracks(updates)
        val albums = songs.mapNotNull { it.albumId }.distinct()
        refreshInJellyfin(albums.mapNotNull { snap.albums[it] }, emptyList())
        val sentence = buildString {
            append("Lyrics removed from ${updates.size} song${if (updates.size == 1) "" else "s"} with no singing")
            if (deleted > 0) append(" · $deleted file${if (deleted == 1) "" else "s"} jellystructure wrote deleted")
            if (kept > 0) append(" · $kept file${if (kept == 1) "" else "s"} not ours kept (hidden from viewers)")
        }
        albums.forEach { runCatching { history?.record(it, "music_lyrics", sentence) } }
        return sentence
    }

    /**
     * Phase 292 (FR-292-15 action 2), amended by 307 (FR-307-2) — the songs LRCLIB could be told are instrumental:
     * no singing, and lyrics beside them now or removed by *Remove the lyrics*. **The one selection rule** — the
     * route's count and the queued set both come from here (292 counted one way and sent another).
     */
    fun lrclibInstrumentalSongs(snap: MusicStore.Snapshot, trackIds: Collection<String>? = null): List<MusicTrack> =
        snap.tracks.values.filter { t ->
            t.missingSince == null && (trackIds == null || t.id in trackIds) && snap.versions.of(t).blocksLyrics &&
                (snap.versions.hasLyrics(t) || t.lyricsState == MusicLyrics.BLOCKED)
        }.sortedWith(compareBy({ it.albumId }, { it.disc }, { it.position }, { it.title }))

    /**
     * 307 (FR-307-2) — *Queue for LRCLIB*: one proposal per song of [lrclibInstrumentalSongs], with the exact body
     * that would be sent ([Lrclib.instrumentalPayload], frozen by the queue). Nothing is sent from here; a song
     * with no artist, album or length cannot be described to LRCLIB and is left out ([skipped]).
     */
    data class LrclibProposals(val proposals: List<dev.jellystructure.publish.PublishProposal>, val skipped: List<String>)

    fun lrclibInstrumentalProposals(trackIds: Collection<String>? = null): LrclibProposals {
        val snap = store.snapshot()
        val out = ArrayList<dev.jellystructure.publish.PublishProposal>()
        val skipped = ArrayList<String>()
        for (t in lrclibInstrumentalSongs(snap, trackIds)) {
            val artist = t.artists.firstOrNull()?.name
            val album = t.albumId?.let { snap.albums[it]?.title }
            val dur = t.durationMs?.let { (it / 1000).toInt() }
            if (artist == null || album == null || dur == null) { skipped += t.title; continue }
            val reason = if (snap.versions.of(t).noWords) "MusicBrainz says this recording has no words"
                else "Its version is Instrumental, so it has no singing"
            out += dev.jellystructure.publish.PublishProposal(
                target = dev.jellystructure.publish.PublishQueue.LRCLIB, kind = dev.jellystructure.publish.PublishQueue.INSTRUMENTAL,
                subject = t.id, label = "${t.title} — $artist · $album", payload = Lrclib.instrumentalPayload(artist, t.title, album, dur), reason = reason,
            )
        }
        return LrclibProposals(out, skipped)
    }

    /** 307 (FR-307-4) — a publish writes the album's History as 292 did (`music_lyrics`), one line per song. */
    suspend fun recordLrclibOutcome(trackId: String, label: String, error: String?) {
        val albumId = store.snapshot().tracks[trackId]?.albumId ?: return
        val title = store.snapshot().tracks[trackId]?.title ?: label
        runCatching {
            history?.record(albumId, "music_lyrics", if (error == null) "Told LRCLIB “$title” is instrumental" else "LRCLIB was not told “$title” is instrumental: $error")
        }
    }

    private suspend fun writeText(path: String, text: String): Boolean = runCatching {
        val tmp = "$path.tmp"; FileIo.writeText(Path(tmp), text); platform.posix.rename(tmp, path) == 0
    }.getOrElse { Logger.warn("Could not write $path: ${it.message}", "music"); false }

    // ── write_music_nfo (FR-277-4, FR-277-7) ──

    data class NfoOutcome(val album: MusicNfo.Outcome?, val artists: Int)

    private suspend fun writeAlbumNfo(a: MusicAlbum, overwrite: Boolean): MusicNfo.Result {
        val snap = store.snapshot()
        val xml = MusicNfo.albumXml(a, snap.tracksByAlbum[a.id].orEmpty(), snap.artists, snap.identity.snapshot.jsTagsOf(a.id))
        val r = MusicNfo.write(MusicNfo.albumPath(a), xml, a.nfoHash, overwrite)
        val now = nowEpochSec()
        when (r.outcome) {
            MusicNfo.Outcome.WRITTEN -> {
                store.putAlbum(a.copy(nfoHash = r.hash, nfoWrittenAt = now, nfoDriftAt = if (r.driftFields > 0) now else a.nfoDriftAt, nfoDriftFields = if (r.driftFields > 0) r.driftFields else a.nfoDriftFields))
                history?.record(a.id, "music_nfo", if (r.driftFields > 0) "album.nfo re-asserted — ${r.driftFields} fields had been changed by someone else" else "album.nfo written")
            }
            MusicNfo.Outcome.FOREIGN_SKIPPED -> if (a.nfoDriftAt == null || a.nfoDriftFields != r.driftFields)
                store.putAlbum(a.copy(nfoDriftAt = now, nfoDriftFields = r.driftFields))
            else -> Unit
        }
        return r
    }

    private suspend fun writeArtistNfo(ar: MusicArtist, overwrite: Boolean): MusicNfo.Result {
        val albums = store.snapshot().albumsByArtist[ar.id].orEmpty().filter { a -> a.albumArtists.any { it.artistId == ar.id } }
        val r = MusicNfo.write(MusicNfo.artistPath(ar), MusicNfo.artistXml(ar, albums, store.snapshot().jsTagsOf(ar.id)), ar.nfoHash, overwrite)
        if (r.outcome == MusicNfo.Outcome.WRITTEN) store.putArtist(ar.copy(nfoHash = r.hash, nfoWrittenAt = nowEpochSec()))
        return r
    }

    /** The step: every matched album and every artist with a folder and something to say. Unmatched albums get no
     *  NFO (FR-277-4). Jellyfin re-reads each album (and its tracks) and artist that was written. */
    suspend fun writeNfos(progress: MusicStepProgress? = null): MusicStepSummary {
        val overwrite = configStore.current.behavior.overwriteNfo
        val snap = store.snapshot()
        val albums = snap.albums.values.filter { it.missingSince == null && it.matchState == MusicMatch.MATCHED && it.path != null }
        val artists = snap.artists.values.filter {
            it.id !in snap.identity.retired && it.missingSince == null && it.path != null && (it.matchState == MusicMatch.MATCHED || it.biographyEdited != null)
        }
        // DEB-11746 (FR-5.2) — the count is the albums then the artists whose NFO is looked at; each is named as its turn comes.
        progress?.begin(albums.size + artists.size)
        val written = mutableListOf<MusicAlbum>(); var skipped = 0
        for ((i, a) in albums.withIndex()) {
            progress?.at(MusicStepProgress.albumLabel(a), i + 1)
            when (writeAlbumNfo(a, overwrite).outcome) {
                MusicNfo.Outcome.WRITTEN -> written += a
                MusicNfo.Outcome.FOREIGN_SKIPPED -> skipped++
                else -> Unit
            }
        }
        val writtenArtists = mutableListOf<MusicArtist>()
        for ((i, ar) in artists.withIndex()) {
            progress?.at(ar.name, albums.size + i + 1)
            if (writeArtistNfo(ar, overwrite).outcome == MusicNfo.Outcome.WRITTEN) writtenArtists += ar
        }
        refreshInJellyfin(written, writtenArtists)
        return MusicStepSummary(listOf(
            if (written.isNotEmpty()) "${written.size} album.nfo written" else "",
            if (writtenArtists.isNotEmpty()) "${writtenArtists.size} artist.nfo written" else "",
            if (skipped > 0) "$skipped not overwritten (another tool's NFO; overwrite is off)" else "",
        ))
    }

    /**
     * DEB-7166 (FR-2) — put an album's jellystructure tags into its `album.nfo`, under the NFO rules that apply to every write
     * here: only a matched album with a folder has an NFO (FR-277-4), and a file that is not the one written here is replaced only
     * when `overwrite_nfo` is on. [MusicNfo.Outcome.WRITTEN] means the file changed, so Jellyfin has something to re-read; anything
     * else but [MusicNfo.Outcome.UNCHANGED] means the tags cannot go this way and the caller sends them through the item update.
     */
    suspend fun writeAlbumTagsNfo(albumId: String): MusicNfo.Outcome {
        val a = store.album(albumId) ?: return MusicNfo.Outcome.NO_FOLDER
        if (a.matchState != MusicMatch.MATCHED || a.path == null) return MusicNfo.Outcome.NO_FOLDER
        return writeAlbumNfo(a, configStore.current.behavior.overwriteNfo).outcome
    }

    /**
     * DEB-7166 (FR-2, FR-5) — an artist's jellystructure tags into its `artist.nfo`, under the rule [writeNfos] applies to every artist:
     * a folder, and a match or an edited biography to say. Same outcomes as [writeAlbumTagsNfo]: anything but WRITTEN or UNCHANGED means the
     * tags go through the item update.
     */
    suspend fun writeArtistTagsNfo(artistId: String): MusicNfo.Outcome {
        val ar = store.artist(artistId) ?: return MusicNfo.Outcome.NO_FOLDER
        if (ar.path == null || (ar.matchState != MusicMatch.MATCHED && ar.biographyEdited == null)) return MusicNfo.Outcome.NO_FOLDER
        return writeArtistNfo(ar, configStore.current.behavior.overwriteNfo).outcome
    }

    /** FR-276-B1 — *Clear match* rewrites `album.nfo` from the cleared album, but only a file that is still the one jellystructure
     *  last wrote ([MusicAlbum.nfoHash]); a drifted file, or an album that never had one, is left byte for byte. */
    suspend fun rewriteClearedNfo(albumId: String) {
        val a = store.album(albumId) ?: return
        if (a.nfoHash == null || a.path == null) return
        writeAlbumNfo(a, overwrite = false)
    }

    /** Save → NFO / Re-assert: one album (and its album artists), overwriting whatever is there — the admin asked. */
    suspend fun saveAlbum(albumId: String, sync: Boolean): MusicNfo.Outcome? {
        val a = store.album(albumId) ?: return null
        if (a.matchState != MusicMatch.MATCHED) return MusicNfo.Outcome.NO_FOLDER
        val r = writeAlbumNfo(a, overwrite = true)
        val arts = a.albumArtists.mapNotNull { store.artist(it.artistId) }.filter { it.path != null }
        arts.forEach { writeArtistNfo(it, overwrite = true) }
        if (sync) refreshInJellyfin(listOfNotNull(store.album(albumId)), arts)
        return r.outcome
    }

    suspend fun saveArtist(artistId: String, sync: Boolean): MusicNfo.Outcome? {
        val ar = store.artist(artistId) ?: return null
        val r = writeArtistNfo(ar, overwrite = true)
        if (sync) refreshInJellyfin(emptyList(), listOfNotNull(store.artist(artistId)))
        return r.outcome
    }

    /** FR-277-7 — the drift banner's question, asked on read: is the NFO on disk still the one written here? */
    fun albumDrift(a: MusicAlbum): Int? {
        val path = MusicNfo.albumPath(a) ?: return null
        val onDisk = MusicNfo.read(path) ?: return null
        if (a.nfoHash == null || MusicNfo.hash(onDisk) == a.nfoHash) return null
        val snap = store.snapshot()
        return MusicNfo.differingFields(onDisk, MusicNfo.albumXml(a, snap.tracksByAlbum[a.id].orEmpty(), snap.artists, snap.identity.snapshot.jsTagsOf(a.id))).coerceAtLeast(1)
    }

    // ── the admin's own picks (FR-277-2) ──

    /** What an Artwork tab shows: every source's pictures, and what the *Candidates · Discogs* group says when it has none (FR-277-2a). */
    data class Candidates(val candidates: List<MusicArtCandidate>, val discogsToken: Boolean = false, val discogsLinked: Boolean = false)

    suspend fun albumCandidates(albumId: String): List<MusicArtCandidate>? = albumArtwork(albumId)?.candidates

    /** Null = the Cover Art Archive did not answer. Discogs images follow fanart.tv's, with `source = "Discogs"`. */
    suspend fun albumArtwork(albumId: String): Candidates? {
        val a = store.album(albumId) ?: return Candidates(emptyList())
        if (a.releaseGroupMbid == null) return Candidates(emptyList())
        val caa = caaImages(a.releaseMbid, a.releaseGroupMbid) ?: return null
        val fa = a.albumArtists.firstNotNullOfOrNull { store.artist(it.artistId)?.mbid }?.let { if (fanart.available) fanart.artist(it) else null }
        var linked = false
        val dg = if (discogs.available) {
            val ref = discogsTargetOf(a, persist = false).ref
            linked = ref != null
            ref?.let { discogs.images(it, "front", "other").images }.orEmpty()
        } else emptyList()
        return Candidates(caa + fa?.albums?.get(a.releaseGroupMbid).orEmpty() + dg, discogs.available, linked)
    }

    suspend fun artistCandidates(artistId: String): List<MusicArtCandidate>? = artistArtwork(artistId).candidates

    suspend fun artistArtwork(artistId: String): Candidates {
        val ar = store.artist(artistId) ?: return Candidates(emptyList())
        val out = mutableListOf<MusicArtCandidate>()
        ar.mbid?.let { if (fanart.available) fanart.artist(it) else null }?.let { out += it.thumbs + it.backgrounds + it.logos }
        ar.urls["image"]?.let { commonsPicture(it) }?.let { out += it }
        val ref = DiscogsUrl.parse(ar.urls["discogs"])?.takeIf { it.kind == DiscogsUrl.Kind.ARTIST && !MusicBrainzSpecialArtists.isSpecial(ar.mbid) }
        if (discogs.available && ref != null) out += discogs.images(ref, "thumb", "thumb").images
        return Candidates(out, discogs.available, ref != null)
    }

    suspend fun useAlbumCover(albumId: String, url: String, source: String): Boolean {
        val a = store.album(albumId) ?: return false
        val dest = coverPath(a) ?: return false
        if (fetchCover(url, dest) != ArtworkFetch.OK) return false
        artwork.markManual(dest)
        store.putAlbum(a.copy(coverState = MusicArt.FILE, coverSource = pickedSource(source), coverMissingOnCaa = false, updatedAt = nowEpochSec()))
        history?.record(a.id, "music_cover", "Cover chosen by hand ($source)")
        refreshInJellyfin(listOf(a), emptyList())
        return true
    }

    suspend fun useArtistImage(artistId: String, kind: String, url: String, source: String, credit: String?): Boolean {
        val ar = store.artist(artistId) ?: return false
        val dest = artistImagePath(ar, kind) ?: return false
        ensureFolderOf(dest)
        if (fetchCover(url, dest) != ArtworkFetch.OK) return false
        artwork.markManual(dest)
        store.putArtist(withArt(ar, kind, MusicArt.FILE, pickedSource(source), credit))
        refreshInJellyfin(emptyList(), listOf(ar))
        return true
    }

    /** DEB-7916 (FR-277-2a) — *Use* on a Discogs tile records `discogs`, the same word the automatic pass writes. */
    private fun pickedSource(source: String) = if (source == "Discogs") "discogs" else source

    // DEB-5847 (FR-4) — a replaced picture moves `updatedAt`, which is the `?v=` of every grid and page URL, so a
    // day-long cache on a versioned URL never shows the old bytes.
    private fun withArt(ar: MusicArtist, kind: String, state: String, source: String?, credit: String?) = when (kind) {
        "thumb" -> ar.copy(imageState = state, imageSource = source, imageCredit = credit, updatedAt = nowEpochSec())
        "background" -> ar.copy(backdropState = state, updatedAt = nowEpochSec())
        else -> ar.copy(logoState = state, updatedAt = nowEpochSec())
    }

    /** An upload: validated as an image by its bytes, written as the folder's own file, and locked. */
    suspend fun uploadAlbumCover(albumId: String, bytes: ByteArray): Boolean {
        val a = store.album(albumId) ?: return false
        val dest = coverPath(a) ?: return false
        if (!writeImage(dest, bytes)) return false
        store.putAlbum(a.copy(coverState = MusicArt.FILE, coverSource = "upload", coverMissingOnCaa = false, updatedAt = nowEpochSec()))
        history?.record(a.id, "music_cover", "Cover uploaded")
        refreshInJellyfin(listOf(a), emptyList())
        return true
    }

    suspend fun uploadArtistImage(artistId: String, kind: String, bytes: ByteArray): Boolean {
        val ar = store.artist(artistId) ?: return false
        val dest = artistImagePath(ar, kind) ?: return false
        if (!writeImage(dest, bytes)) return false
        store.putArtist(withArt(ar, kind, MusicArt.FILE, "upload", null))
        refreshInJellyfin(emptyList(), listOf(ar))
        return true
    }

    /** FR-277-U1 — JPEG, PNG and WebP only; the file holds the format its name says (`.png` a PNG, every other name a
     *  JPEG). A picture already in that format is written byte for byte, any other is converted first; a failed
     *  conversion leaves the file already at [dest] as it was. */
    private suspend fun writeImage(dest: String, bytes: ByteArray): Boolean {
        val format = bytes.takeIf { it.isNotEmpty() }?.let { sniffImageSignature(it) }
        val want = if (dest.endsWith(".png", true)) SniffedImage.PNG else SniffedImage.JPEG
        if (format != SniffedImage.JPEG && format != SniffedImage.PNG && format != SniffedImage.WEBP) return false
        ensureFolderOf(dest)
        val tmp = "$dest.tmp"
        val ok = runCatching {
            if (format == want) {
                FileIo.writeBytes(Path(tmp), bytes)
            } else {
                val ext = if (want == SniffedImage.PNG) "png" else "jpg"
                val src = "$dest.src.${format.name.lowercase()}"
                val out = "$dest.conv.$ext"
                try {
                    FileIo.writeBytes(Path(src), bytes)
                    val r = FfmpegRunner.convertImageResult(src, out)
                    val made = if (r.ok) runCatching { FileIo.readBytes(Path(out)) }.getOrNull() else null
                    if (made == null || sniffImageSignature(made) != want) {
                        Logger.warn("Music: upload for $dest not converted from $format: ${r.error ?: "ffmpeg produced no ${want.name}"}", "music")
                        return@runCatching false
                    }
                    FileIo.writeBytes(Path(tmp), made)
                } finally {
                    for (leftover in listOf(src, out)) runCatching { if (SystemFileSystem.exists(Path(leftover))) SystemFileSystem.delete(Path(leftover)) }
                }
            }
            platform.posix.rename(tmp, dest) == 0
        }.getOrDefault(false)
        if (!ok) runCatching { if (SystemFileSystem.exists(Path(tmp))) SystemFileSystem.delete(Path(tmp)) }
        if (ok) artwork.markManual(dest)
        return ok
    }

    suspend fun clearAlbumCover(albumId: String): Boolean {
        val a = store.album(albumId) ?: return false
        val dest = coverPath(a) ?: return false
        artwork.removeImage(dest)
        store.putAlbum(a.copy(coverState = if (existingCover(a) != null) MusicArt.FILE else MusicArt.NONE, coverSource = null, updatedAt = nowEpochSec()))
        refreshInJellyfin(listOf(a), emptyList())
        return true
    }

    suspend fun clearArtistImage(artistId: String, kind: String): Boolean {
        val ar = store.artist(artistId) ?: return false
        val dest = artistImagePath(ar, kind) ?: return false
        artwork.removeImage(dest)
        val still = if (existingArtistImage(ar, kind) != null) MusicArt.FILE else MusicArt.NONE
        store.putArtist(withArt(ar, kind, still, null, null))
        refreshInJellyfin(emptyList(), listOf(ar))
        return true
    }

    fun setLock(path: String?, locked: Boolean) {
        path ?: return
        if (locked) artwork.markManual(path) else artwork.unmarkManual(path)
    }

    /** FR-277-6 — the admin's own biography (null = back to the fetched lead). Written into `artist.nfo` next run. */
    suspend fun setBiography(artistId: String, text: String?): MusicArtist? {
        val ar = store.artist(artistId) ?: return null
        return ar.copy(biographyEdited = text?.trim()?.takeIf { it.isNotBlank() }).also { store.putArtist(it) }
    }
}
