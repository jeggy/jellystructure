package dev.jellystructure.music

import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicAlbumRow
import dev.jellystructure.model.MusicArt
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicArtistRow
import dev.jellystructure.model.MusicFacet
import dev.jellystructure.model.MusicFacetValue
import dev.jellystructure.model.MusicFormats
import dev.jellystructure.model.MusicGenreRow
import dev.jellystructure.model.MusicLyrics
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicSongRow
import dev.jellystructure.model.MusicTrack
import dev.jellystructure.model.MusicTrackRow
import dev.jellystructure.model.effectiveGenres
import dev.jellystructure.model.originalYear
import dev.jellystructure.model.reencodesOnPhone

/**
 * Phase 278 (FR-278-1..3) — the Music kind's three views and their facets, decided here so the admin page renders
 * rows and counts and derives nothing. A facet value's count is the number of rows that pass every *other* active
 * facet and carry that value (the films workbench's rule): picking a value never makes its own count lie.
 *
 * An album carries a value set per facet; a song inherits its album's (format and lyrics are its own); an artist
 * carries the union of its albums' (match and picture are its own). Missing rows are not in the library.
 */
object MusicBrowse {
    /** FR-276-B2 — an album cell's `match` when the album is marked *Not on MusicBrainz*. */
    const val NOT_ON_MB = "not_on_mb"
    const val ALBUMS = "albums"
    const val ARTISTS = "artists"
    const val SONGS = "songs"
    val VIEWS = setOf(ALBUMS, ARTISTS, SONGS)

    /** The Library's facet keys, in the bar's order. */
    val FACETS = listOf(
        "match" to "Match", "cover" to "Cover", "artimg" to "Artist image", "format" to "Format", "genre" to "Genre",
        // DEB-3704 (DEB-3701 FR-9) — the owner's jellystructure tags; Albums and Songs only, and each view matches its rows'
        // OWN tags: a song does not inherit its album's (FR-6), unlike every other album facet.
        "tag" to "Tag",
        "decade" to "Decade", "type" to "Album type", "lyrics" to "Lyrics", "check" to "Check", "lib" to "Library",
        // Phase 292 (FR-292-11) — offered in Songs only; *Only* rides `f.version=`, *Hide* `x.version=`.
        "version" to "Version",
    )
    const val VERSION = "version"
    const val TAG = "tag"
    private val FIXED: Map<String, List<Pair<String, String>>> = mapOf(
        "match" to listOf("matched" to "matched", MusicMatch.NEEDS_YOU to "needs you", MusicMatch.UNMATCHED to "unmatched", NOT_ON_MB to "not on MusicBrainz", "locked" to "locked"),
        "cover" to listOf("has" to "has a cover", "missing" to "missing"),
        "artimg" to listOf("has" to "has a picture", "missing" to "missing"),
        "format" to listOf("MP3" to "MP3", "WMA" to "WMA", "FLAC" to "FLAC", "AAC" to "AAC", "other" to "other"),
        "type" to listOf("album" to "album", "single" to "single / EP", "compilation" to "compilation", "live" to "live", "soundtrack" to "soundtrack"),
        "lyrics" to listOf("has" to "has lyrics", "missing" to "missing"),
        // Phase 283 (FR-283-3) — what the folder and the songs disagree on.
        "check" to listOf(MusicFlags.SHARED to "one album in several folders", MusicFlags.FOLDER to "folder and songs disagree", "none" to "nothing to check"),
        VERSION to (dev.jellystructure.model.MusicVersions.TYPES.map { it.key to it.name } + (dev.jellystructure.model.MusicVersions.NONE to "No version")),
    )
    private const val WMA_NOTE = "plays on a phone only by re-encoding"
    /** Containers a desktop browser plays as they are — the Tracks tab's ▶ (direct play or nothing). */
    private val BROWSER_CONTAINERS = setOf("mp3", "flac", "m4a", "mp4", "aac", "ogg", "oga", "opus", "wav", "webm")

    /** An album's match as a cell reads it: a locked match is its own state; a cleared-and-locked one is unmatched. */
    fun albumMatch(a: MusicAlbum): String = if (a.matchState == MusicMatch.MATCHED && a.matchLocked) "locked" else if (a.notOnMusicBrainz) NOT_ON_MB else a.matchState
    fun artistMatch(r: MusicArtist): String = if (r.matchState == MusicMatch.MATCHED && r.matchLocked) "locked" else r.matchState

    /** The Artist page's groups and the *Album type* facet: a secondary type (live, compilation) wins over *Album*. */
    fun albumType(a: MusicAlbum): String {
        val sec = a.secondaryTypes.map { it.lowercase() }
        return when {
            "compilation" in sec -> "compilation"
            "live" in sec -> "live"
            "soundtrack" in sec -> "soundtrack"
            a.primaryType.equals("single", true) || a.primaryType.equals("ep", true) -> "single"
            else -> "album"
        }
    }

    fun formatName(t: MusicTrack): String = when (val n = MusicFormats.label(t.container, t.codec, null)) {
        "MP3", "WMA", "FLAC", "AAC" -> n
        else -> "other"
    }

    fun hasLyrics(t: MusicTrack): Boolean = t.lyricsState == MusicLyrics.SYNCED || t.lyricsState == MusicLyrics.PLAIN || t.hasLyrics

    fun browserPlays(t: MusicTrack): Boolean = !t.reencodesOnPhone() && (t.container?.lowercase()?.substringBefore(',') in BROWSER_CONTAINERS)

    private fun decade(y: Int?): String? = y?.let { (it / 10 * 10).toString() }

    class Result(val rowsTotal: Int, val facets: List<MusicFacet>, val albums: List<MusicAlbumRow>, val artists: List<MusicArtistRow>, val songs: List<MusicSongRow>, val sentence: String? = null,
                 /** Phase 305 — Songs: copies folded behind the rows shown, and whether every copy is listed. */
                 val folded: Int = 0, val everyCopy: Boolean = false,
                 /** Phase 278 (FR-278-14) — the Songs window served, echoed back. Null = the whole list. */
                 val page: Int? = null, val pageSize: Int? = null)

    /** The Albums rows for [ids] only, sorted as `browse(ALBUMS, sort = "year")` sorts them (DEB-5847, FR-2). */
    fun albumRows(snap: MusicStore.Snapshot, roots: Set<String>, ids: Set<String>): List<MusicAlbumRow> {
        val ctx = Ctx(snap, roots)
        return ctx.albums.filter { it.id in ids }
            .sortedWith(compareByDescending<MusicAlbum> { it.originalYear() ?: 0 }.thenBy { it.title.lowercase() }).map { ctx.albumRow(it) }
    }

    /**
     * One view. [selected] maps a facet key to the values ticked (OR within a facet, AND across facets); [query]
     * matches titles and names, case-insensitively; [sort] applies to albums (`added` · `title` · `year` · `artist`).
     */
    fun browse(
        snap: MusicStore.Snapshot,
        view: String,
        selected: Map<String, Set<String>>,
        query: String?,
        libraryNames: Map<String, String>,
        sort: String? = null,
        roots: Set<String> = emptySet(),
        triage: String? = null,
        /** Phase 292 (FR-292-11) — hidden values per facet (`x.<key>=`): a row with any of them is dropped. */
        excluded: Map<String, Set<String>> = emptyMap(),
        /** Phase 292 — Songs by this artist: credited on the song, or the album's artist. */
        artist: String? = null,
        /** Phase 305 (FR-305-13) — *Show every copy*. A Dashboard key always lists every file (293's promise). */
        everyCopy: Boolean = false,
        /**
         * Phase 278 (FR-278-14) — the Songs window: [page] is 1-based, [pageSize] its size. Both absent means the
         * whole list, so no caller that never asked changes behaviour. The window is taken on the sorted rows and
         * on nothing else: every count this returns — `rowsTotal`, `folded` and each facet value — is computed over
         * the whole filtered set above it, because the page's numbers describe the library and not the window.
         */
        page: Int? = null,
        pageSize: Int? = null,
        /** DEB-3704 (FR-9) — the defined jellystructure tags with their scopes: the Tag facet lists those whose scope covers Music. */
        definedTags: Map<String, Collection<String>> = emptyMap(),
    ): Result {
        val ctx = Ctx(snap, roots)
        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        fun hit(vararg s: String?) = q == null || s.any { it != null && q in it.lowercase() }
        // Phase 293 (FR-293-2) — a Dashboard row's key narrows the rows before the facets, so the facets narrow within
        // it and their counts stay honest. A key for another view (or an unknown key) narrows nothing.
        val tk = triage?.takeIf { MusicTriage.viewOf(it) == view }
        val tp = tk?.let { MusicTriage.Music(snap, roots) }
        return when (view) {
            ARTISTS -> {
                val all = ctx.artists.filter { hit(it.name, it.sortName) && (tp == null || tp.artist(tk!!, it)) }
                val (shown, counts, universe) = apply(all, ctx::artistValues, selected)
                Result(shown.size, facets(counts, universe, selected, libraryNames, emptyMap(), songs = false, view = ARTISTS, definedTags = definedTags), emptyList(),
                    shown.sortedBy { (it.sortName ?: it.name).lowercase() }.map { ctx.artistRow(it) }, emptyList())
            }
            SONGS -> {
                // Phase 305 (FR-305-13, dev review 9) — one row per song (its shown copy), unless every copy is asked
                // for; a Dashboard key counts files, so it always opens every copy. Facets test the rows listed.
                val every = everyCopy || tk != null
                val songs = snap.songs
                val pool = if (every) ctx.tracks else ctx.tracks.filter { songs.isShown(it) }
                val all = pool.filter { t -> hit(t.title, t.artists.joinToString(" ") { it.name }, t.albumId?.let { snap.albums[it]?.title }) && (tp == null || tp.song(tk!!, t)) &&
                    (artist == null || t.artists.any { it.artistId == artist } || t.albumId?.let { snap.albums[it] }?.albumArtists?.any { it.artistId == artist } == true) }
                val (shown, counts, universe) = apply(all, ctx::songValues, selected, excluded)
                val order = compareBy<MusicTrack>({ it.albumId?.let { a -> snap.albums[a]?.title?.lowercase() } ?: "" }, { it.disc ?: 1 }, { it.position ?: Int.MAX_VALUE }, { it.title.lowercase() })
                val sorted = if (!every) shown.sortedWith(order) else {
                    // The other copies sit under their song's shown copy, in rank order.
                    val rank = shown.associateWith { t -> songs.copies(t).indexOfFirst { it.id == t.id } }
                    shown.sortedWith { x, y ->
                        val sx = songs.shown(x); val sy = songs.shown(y)
                        if (sx.id != sy.id) order.compare(sx, sy) else (rank[x] ?: 0) - (rank[y] ?: 0)
                    }
                }
                val folded = if (every) 0 else shown.sumOf { songs.copies(it).size - 1 }
                // FR-278-14 — last of all, the window: after the comparator, and after every count above it.
                val window = slice(sorted, page, pageSize)
                Result(shown.size, facets(counts, universe, selected, libraryNames, excluded, songs = true, view = SONGS, definedTags = definedTags), emptyList(), emptyList(), window.map { ctx.songRow(it, every) },
                    songsSentence(snap, artist, selected[VERSION].orEmpty(), excluded[VERSION].orEmpty()), folded = folded, everyCopy = every,
                    page = pageOf(page, pageSize), pageSize = sizeOf(pageSize))
            }
            else -> {
                val all = ctx.albums.filter { a -> hit(a.title, a.albumArtists.joinToString(" ") { it.name }) && (tp == null || tp.album(tk!!, a)) }
                val (shown, counts, universe) = apply(all, ctx::albumValues, selected)
                val sorted = when (sort) {
                    "title" -> shown.sortedBy { (it.sortName ?: it.title).lowercase() }
                    "year" -> shown.sortedWith(compareByDescending<MusicAlbum> { it.originalYear() ?: 0 }.thenBy { it.title.lowercase() })
                    "artist" -> shown.sortedWith(compareBy({ it.albumArtists.firstOrNull()?.name?.lowercase() ?: "" }, { it.originalYear() ?: 0 }))
                    else -> shown.sortedWith(compareByDescending<MusicAlbum> { it.addedAt ?: it.createdAt }.thenBy { it.title.lowercase() })
                }
                Result(shown.size, facets(counts, universe, selected, libraryNames, emptyMap(), songs = false, view = ALBUMS, definedTags = definedTags), sorted.map { ctx.albumRow(it) }, emptyList(), emptyList())
            }
        }
    }

    /**
     * Phase 292 (FR-292-16) — the song set a Songs filter stands for. It is the Songs view asked for **with no
     * window**, through this same [browse], so the ids are the rows the admin is looking at by construction; the
     * filter is never reimplemented on the write path. A filter with nothing set is every song in the library,
     * which is what *select all shown* means on an unfiltered Songs tab.
     */
    fun songIdsOf(
        snap: MusicStore.Snapshot,
        f: dev.jellystructure.model.MusicSongFilter,
        libraryNames: Map<String, String> = emptyMap(),
        roots: Set<String> = emptySet(),
    ): List<String> = browse(
        snap, SONGS,
        selected = f.f.mapValues { (_, v) -> v.toSet() }.filterValues { it.isNotEmpty() },
        query = f.q, libraryNames = libraryNames, roots = roots,
        triage = f.filter?.takeIf { it in MusicTriage.MUSIC },
        excluded = f.x.mapValues { (_, v) -> v.toSet() }.filterValues { it.isNotEmpty() },
        artist = f.artist?.takeIf { it.isNotBlank() },
        everyCopy = f.copies == "all",
    ).songs.map { it.id }

    /** Metadata → Music genres (FR-278-13): every genre an album shows, with its albums and their songs. */
    fun genres(snap: MusicStore.Snapshot): List<MusicGenreRow> {
        val ctx = Ctx(snap)
        val albums = HashMap<String, Int>(); val songs = HashMap<String, Int>()
        for (a in ctx.albums) {
            val n = ctx.liveTracks(a).size
            for (g in a.effectiveGenres()) { albums[g] = (albums[g] ?: 0) + 1; songs[g] = (songs[g] ?: 0) + n }
        }
        return albums.map { (g, n) -> MusicGenreRow(g, n, songs[g] ?: 0) }.sortedWith(compareByDescending<MusicGenreRow> { it.albums }.thenBy { it.name.lowercase() })
    }

    /**
     * Phase 292 (FR-292-11) — the Songs filter in words: *Songs by Harbour Lights · without Live, Remix*, *Songs · only
     * Instrumental*. Null when neither an artist nor a version narrows the list.
     */
    fun songsSentence(snap: MusicStore.Snapshot, artist: String?, only: Set<String>, hide: Set<String>): String? {
        if (artist == null && only.isEmpty() && hide.isEmpty()) return null
        fun names(keys: Set<String>) = (dev.jellystructure.model.MusicVersions.KEYS + dev.jellystructure.model.MusicVersions.NONE).filter { it in keys }
            .joinToString(", ") { k -> if (k == dev.jellystructure.model.MusicVersions.NONE) "no version" else dev.jellystructure.model.MusicVersions.info(k)?.name ?: k }
        return buildString {
            append("Songs")
            artist?.let { a -> append(" by ").append(snap.artists[a]?.name ?: "this artist") }
            if (only.isNotEmpty()) append(" · only ").append(names(only))
            if (hide.isNotEmpty()) append(" · without ").append(names(hide))
        }
    }

    /** The Tracks tab's rows; [lyricsOf] answers from the files beside each track, [versions] each song's version. */
    fun trackRows(tracks: List<MusicTrack>, versions: MusicVersionIndex? = null, tagsOf: (String) -> List<String> = { emptyList() }, lyricsOf: (MusicTrack) -> String?): List<MusicTrackRow> = tracks.map { t ->
        val v = versions?.of(t)
        MusicTrackRow(
            id = t.id, disc = t.disc, position = t.position, title = t.title, artists = t.artists, lengthMs = t.durationMs,
            format = MusicFormats.label(t.container, t.codec, t.bitrate), sampleRate = t.sampleRate, reencodes = t.reencodesOnPhone(),
            browser = browserPlays(t), recording = t.recordingState, mbTitle = t.mbTitle, mbLengthMs = t.mbLengthMs,
            lyrics = lyricsOf(t), gainDb = t.trackGainDb,
            versions = v?.shown.orEmpty(), noWords = v?.noWords == true, jsTags = tagsOf(t.id),
        )
    }

    // ── internals ──

    /** FR-278-14 — a `page_size` of zero or less is not a window; anything else is taken as asked. */
    private fun sizeOf(pageSize: Int?): Int? = pageSize?.takeIf { it > 0 }

    /** The page served: 1-based and never below 1, and absent whenever the whole list was. */
    private fun pageOf(page: Int?, pageSize: Int?): Int? = if (sizeOf(pageSize) == null) null else (page ?: 1).coerceAtLeast(1)

    /**
     * [page] of [rows], [pageSize] long. A page past the end is empty rather than an error — the admin's scroller
     * reads an empty page as the end of the sequence. Arithmetic in `Long`, so a large `page` cannot wrap.
     */
    private fun <T> slice(rows: List<T>, page: Int?, pageSize: Int?): List<T> {
        val size = sizeOf(pageSize) ?: return rows
        val from = ((pageOf(page, pageSize)!! - 1).toLong() * size).coerceAtMost(rows.size.toLong()).toInt()
        val to = (from.toLong() + size).coerceAtMost(rows.size.toLong()).toInt()
        return rows.subList(from, to)
    }

    private class Ctx(val snap: MusicStore.Snapshot, val roots: Set<String> = emptySet()) {
        val albums = snap.albums.values.filter { it.missingSince == null }
        /** Phase 283 — every album's flags, once per request. */
        val flags: Map<String, List<dev.jellystructure.model.MusicFlagDto>> by lazy { MusicFlags.of(albums, roots) }
        val tracks = snap.tracks.values.filter { it.missingSince == null }
        val artists = snap.artists.values.filter { it.missingSince == null }
        private val albumCache = HashMap<String, Map<String, Set<String>>>()

        fun liveTracks(a: MusicAlbum) = snap.tracksByAlbum[a.id].orEmpty().filter { it.missingSince == null }

        fun albumValues(a: MusicAlbum): Map<String, Set<String>> = albumCache.getOrPut(a.id) {
            val ts = liveTracks(a)
            val artist = a.albumArtists.firstOrNull()?.let { snap.artists[it.artistId] }
            mapOf(
                "match" to setOf(albumMatch(a)),
                "cover" to setOf(if (a.coverState != MusicArt.NONE) "has" else "missing"),
                "artimg" to setOf(if (artist != null && artist.imageState != MusicArt.NONE) "has" else "missing"),
                "format" to ts.map { formatName(it) }.toSet(),
                "genre" to a.effectiveGenres().toSet(),
                TAG to snap.jsTagsOf(a.id).toSet(),
                "decade" to setOfNotNull(decade(a.originalYear())),
                "type" to setOf(albumType(a)),
                "lyrics" to ts.map { if (hasLyrics(it)) "has" else "missing" }.toSet(),
                "check" to flags[a.id].orEmpty().map { it.kind }.toSet().ifEmpty { setOf("none") },
                "lib" to setOfNotNull(a.libraryId),
            )
        }

        fun songValues(t: MusicTrack): Map<String, Set<String>> {
            // Phase 292 (FR-292-4/11) — the filter's reading: Session counts as Live; a song with none is *No version*.
            val a = snap.versions.of(t)
            val version = (dev.jellystructure.model.MusicVersions.KEYS + dev.jellystructure.model.MusicVersions.NONE).filter { a.matches(it) }.toSet()
            // DEB-3704 (FR-6) — `tag` is the song's OWN: it overrides the album's value that `albumValues` brings.
            val own = mapOf("format" to setOf(formatName(t)), "lyrics" to setOf(if (hasLyrics(t)) "has" else "missing"), VERSION to version, TAG to snap.jsTagsOf(t.id).toSet())
            val album = t.albumId?.let { snap.albums[it] } ?: return own + ("lib" to setOfNotNull(t.libraryId))
            return albumValues(album) + own
        }

        fun artistValues(r: MusicArtist): Map<String, Set<String>> {
            val out = HashMap<String, MutableSet<String>>()
            for (a in snap.albumsByArtist[r.id].orEmpty().filter { it.missingSince == null })
                for ((k, v) in albumValues(a)) out.getOrPut(k) { HashSet() }.addAll(v)
            // DEB-7166 (FR-5) — the Tag facet on Artists is the artist's OWN tags: a tag on an album is not the artist's.
            out[TAG] = snap.jsTagsOf(r.id).toMutableSet()
            out["match"] = mutableSetOf(artistMatch(r))
            out["artimg"] = mutableSetOf(if (r.imageState != MusicArt.NONE) "has" else "missing")
            return out
        }

        fun albumRow(a: MusicAlbum): MusicAlbumRow {
            // Phase 305 (dev review 9) — an album row keeps its own tracks: *11 songs + 1 extra*.
            val live = liveTracks(a)
            val layout = MusicOfficial.layout(a, live, snap.fill)
            val extras = if (layout.official == null) 0 else layout.extras.size
            return MusicAlbumRow(
            id = a.id, title = a.title, artist = a.albumArtists.joinToString(" & ") { it.name }, artistId = a.albumArtists.firstOrNull()?.artistId,
            year = a.originalYear(), songs = live.size - extras, extras = extras, match = albumMatch(a), cover = a.coverState != MusicArt.NONE,
            v = a.updatedAt, type = albumType(a),
            folder = MusicFlags.folders(a.path, roots)?.album, flags = flags[a.id].orEmpty().map { it.kind },
            note = a.matchNote.takeIf { a.matchState != MusicMatch.MATCHED },
            jsTags = snap.jsTagsOf(a.id),
        )
        }

        fun artistRow(r: MusicArtist): MusicArtistRow = MusicArtistRow(
            id = r.id, name = r.name, albums = snap.ownAlbumCountByArtist[r.id] ?: 0, songs = snap.songCountByArtist[r.id] ?: 0, match = artistMatch(r),
            picture = r.imageState != MusicArt.NONE, folder = r.path != null, v = r.updatedAt,
        )

        fun songRow(t: MusicTrack, every: Boolean = false): MusicSongRow {
            val album = t.albumId?.let { snap.albums[it] }
            val songs = snap.songs
            return MusicSongRow(
                id = t.id, albumId = t.albumId, album = album?.title, disc = t.disc, position = t.position, title = t.title,
                artists = t.artists, lengthMs = t.durationMs, format = MusicFormats.label(t.container, t.codec, t.bitrate),
                // `jellyfin` — Jellyfin found lyrics we did not fetch (embedded in the file, or a sidecar of its own).
                reencodes = t.reencodesOnPhone(), lyrics = t.lyricsState?.takeIf { it == MusicLyrics.SYNCED || it == MusicLyrics.PLAIN }
                    ?: if (t.hasLyrics) "jellyfin" else null,
                recording = t.recordingState, albumMatched = album?.matchState == MusicMatch.MATCHED,
                versions = snap.versions.of(t).shown, noWords = snap.versions.of(t).noWords,
                // Phase 305 (FR-305-13, owner decision 1) — folded: the song's other copies and *Bonus* when it is official
                // nowhere; every copy: this copy's own *Bonus*, and which song it sits under, and why.
                alsoOn = if (every) 0 else songs.copies(t).size - 1,
                bonus = if (every) snap.editions.isExtra(t) else songs.bonus(t),
                copyOf = if (every) songs.shown(t).id.takeIf { it != t.id } else null,
                reason = if (every) MusicSongIndex.reasonText(songs.reason(t)) else null,
                jsTags = snap.jsTagsOf(t.id),
            )
        }
    }

    private data class Applied<T>(val shown: List<T>, val counts: Map<String, Map<String, Int>>, val universe: Map<String, Set<String>>)

    private fun <T> apply(items: List<T>, values: (T) -> Map<String, Set<String>>, selected: Map<String, Set<String>>, excluded: Map<String, Set<String>> = emptyMap()): Applied<T> {
        val vs = items.map { it to values(it) }
        val active = selected.filterValues { it.isNotEmpty() }
        val hidden = excluded.filterValues { it.isNotEmpty() }
        // Phase 292 (FR-292-11) — *Only* keeps rows with any of its values; *Hide* drops rows with any of its values,
        // and wins over *Only*. A facet's own values are counted against every *other* facet.
        fun passes(v: Map<String, Set<String>>, skip: String?) = active.all { (k, want) -> k == skip || v[k].orEmpty().any { it in want } } &&
            hidden.all { (k, no) -> k == skip || v[k].orEmpty().none { it in no } }
        val shown = vs.filter { passes(it.second, null) }.map { it.first }
        val counts = HashMap<String, Map<String, Int>>()
        val universe = HashMap<String, MutableSet<String>>()
        for ((key, _) in FACETS) {
            val m = HashMap<String, Int>()
            for ((_, v) in vs) {
                val own = v[key].orEmpty()
                universe.getOrPut(key) { HashSet() }.addAll(own)
                if (passes(v, key)) own.forEach { m[it] = (m[it] ?: 0) + 1 }
            }
            counts[key] = m
        }
        return Applied(shown, counts, universe)
    }

    private fun facets(counts: Map<String, Map<String, Int>>, universe: Map<String, Set<String>>, selected: Map<String, Set<String>>, libraryNames: Map<String, String>, excluded: Map<String, Set<String>>, songs: Boolean,
                       view: String, definedTags: Map<String, Collection<String>>): List<MusicFacet> =
        FACETS.filter { songs || it.first != VERSION }.map { (key, label) ->
            val c = counts[key].orEmpty()
            val on = selected[key].orEmpty()
            val off = excluded[key].orEmpty()
            val values = FIXED[key]?.map { (v, l) ->
                MusicFacetValue(v, l, c[v] ?: 0, v in on, WMA_NOTE.takeIf { v == "WMA" } ?: "the originals".takeIf { key == VERSION && v == dev.jellystructure.model.MusicVersions.NONE }, off = v in off)
            }
                ?: (universe[key].orEmpty() + on + if (key == TAG) definedTags.filter { (_, scopes) -> dev.jellystructure.model.TagScope.applies(scopes, dev.jellystructure.model.TagScope.MUSIC) }.keys else emptySet()).let { all ->
                    when (key) {
                        "decade" -> all.sortedBy { it }.map { MusicFacetValue(it, "${it}s", c[it] ?: 0, it in on) }
                        "lib" -> all.sortedBy { libraryNames[it] ?: it }.map { MusicFacetValue(it, libraryNames[it] ?: it, c[it] ?: 0, it in on) }
                        else -> all.sortedWith(compareByDescending<String> { c[it] ?: 0 }.thenBy { it.lowercase() }).map { MusicFacetValue(it, it, c[it] ?: 0, it in on) }
                    }
                }
            MusicFacet(key, label, values)
        }
}
