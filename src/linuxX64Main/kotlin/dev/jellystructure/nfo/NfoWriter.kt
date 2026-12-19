package dev.jellystructure.nfo

import dev.jellystructure.log.Logger
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Person
import dev.jellystructure.resolver.CertificationResolver
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

object NfoWriter {
    // Phase 106: [ageRatingCascade] resolves item.certifications → a single <mpaa> code; empty
    // cascade or no certifications on the item ⇒ no <mpaa> tag written (feature off / no data).
    fun buildXml(item: MediaItem, ageRatingCascade: List<String> = emptyList()): String = when (item.kind) {
        MediaKind.MOVIE -> buildMovieXml(item, ageRatingCascade)
        MediaKind.TV_SHOW -> buildTvShowXml(item, ageRatingCascade)
        MediaKind.MUSIC_VIDEO -> buildMusicVideoXml(item, ageRatingCascade)
        // DEB-9243 (FR-4/FR-6): a home video has no film NFO. The one write is HomeVideoNfo's tags-only edit.
        MediaKind.HOME_VIDEO -> ""
    }

    // Phase 115: a stable content hash for the item-level NFO — used to tell "we haven't written this
    // change yet" (DB ≠ nfoHash) from "the file on disk isn't ours" (readRaw() ≠ nfoHash) without a
    // byte-for-byte compare at every call site. Not cryptographic — collision risk is irrelevant here,
    // this only ever answers "did the generated XML change since the last write".
    fun contentHash(item: MediaItem, ageRatingCascade: List<String> = emptyList()): String =
        buildXml(item, ageRatingCascade).hashCode().toString()

    /** The hash of what's CURRENTLY on disk, or null if there's no NFO yet. Comparing this against
     *  [MediaItem.nfoHash] tells whether the on-disk file is still the one jellystructure last wrote. */
    fun onDiskHash(item: MediaItem): String? = readRaw(item)?.hashCode()?.toString()

    data class WriteResult(val path: String, val hash: String, val writtenAt: Long)

    /** Like [write] but also returns the content hash + write time, for callers that persist
     *  [MediaItem.nfoWrittenAt]/[MediaItem.nfoHash] (Phase 115 sync-state tracking). */
    suspend fun writeTracked(item: MediaItem, ageRatingCascade: List<String> = emptyList()): Result<WriteResult> {
        if (item.kind == MediaKind.HOME_VIDEO) return writeHomeVideoTags(item)
        val hash = contentHash(item, ageRatingCascade)
        return write(item, ageRatingCascade).map { path -> WriteResult(path, hash, dev.jellystructure.nowEpochSec()) }
    }

    /**
     * DEB-9243 (FR-6) — a home video's one NFO write: only its `<tag>` lines. An existing NFO keeps every other byte; with none, a new
     * one holds only the tags. The hash is of the file as written, so a later read of it matches.
     */
    private suspend fun writeHomeVideoTags(item: MediaItem): Result<WriteResult> = runCatching {
        val path = HomeVideoNfo.resolvePath(item.path)
        val existing = if (SystemFileSystem.exists(Path(path))) SystemFileSystem.source(Path(path)).buffered().use { it.readString() } else null
        val content = if (existing == null) HomeVideoNfo.newNfo(item.tags)
            else HomeVideoNfo.withTags(existing, item.tags) ?: error("the NFO has no root element to put tags in — left as it is")
        if (content != existing) writeAtomically(path, content)
        Logger.info("Home video NFO tags written: $path", "nfo")
        WriteResult(path, content.hashCode().toString(), dev.jellystructure.nowEpochSec())
    }

    suspend fun write(item: MediaItem, ageRatingCascade: List<String> = emptyList()): Result<String> {
        if (item.kind == MediaKind.HOME_VIDEO) return writeHomeVideoTags(item).map { it.path }
        return runCatching {
            val nfoPath = nfoPath(item)
            val dir = nfoPath.substringBeforeLast('/')
            Logger.info("NfoWriter.write: id='${item.id}' kind=${item.kind} item.path='${item.path}' nfoPath='$nfoPath'")
            val dirExists = SystemFileSystem.exists(Path(dir))
            Logger.info("NfoWriter.write: dir exists=$dirExists")
            val xml = buildXml(item, ageRatingCascade)
            writeAtomically(nfoPath, xml)
            Logger.info("Wrote NFO: $nfoPath", "nfo")
            nfoPath
        }
    }

    /** On-disk path of the item-level NFO (movie.nfo / tvshow.nfo / `<basename>.nfo` for a music
     *  video — FR-168-4: same-basename-as-video-file, not a fixed `musicvideo.nfo` name). Display only. */
    fun nfoPath(item: MediaItem): String = when (item.kind) {
        MediaKind.MOVIE -> "${item.path.substringBeforeLast('/')}/movie.nfo"
        MediaKind.TV_SHOW -> "${item.path}/tvshow.nfo"
        MediaKind.MUSIC_VIDEO -> "${item.path.substringBeforeLast('.')}.nfo"
        MediaKind.HOME_VIDEO -> HomeVideoNfo.resolvePath(item.path)   // DEB-9243 (FR-6): the NFO Jellyfin reads for it
    }

    /** On-disk path of an episode's `episodedetails.nfo` (basename.nfo next to the video). */
    fun episodeNfoPath(episode: Episode): String {
        val dir = episode.path.substringBeforeLast('/')
        val baseName = episode.filename.substringBeforeLast('.')
        return "$dir/$baseName.nfo"
    }

    fun exists(item: MediaItem): Boolean = SystemFileSystem.exists(Path(nfoPath(item)))

    fun readRaw(item: MediaItem): String? {
        val path = Path(nfoPath(item))
        if (!SystemFileSystem.exists(path)) return null
        return runCatching {
            SystemFileSystem.source(path).buffered().use { it.readString() }
        }.getOrNull()
    }

    suspend fun writeEpisode(episode: Episode, inheritedCast: List<Person> = emptyList()): Result<String> = runCatching {
        val dir = episode.path.substringBeforeLast('/')
        val baseName = episode.filename.substringBeforeLast('.')
        val nfoPath = "$dir/$baseName.nfo"
        writeAtomically(nfoPath, buildEpisodeXml(episode, inheritedCast))
        Logger.info("Wrote episode NFO: $nfoPath", "nfo")
        nfoPath
    }

    /**
     * Phase 149: [episodes] must all share the same physical file (same `path`/`filename` — the caller
     * groups; this doesn't re-check). Writes the Jellyfin/Kodi multi-episode convention: N stacked
     * `<episodedetails>` blocks in ONE `.nfo`, ordered by [Episode.partIndex].
     *
     * Bug fix (dev-review addendum §5): the pre-149 call sites looped `writeEpisode` once per episode —
     * for a multi-episode file every episode resolves to the SAME nfoPath, so each iteration overwrote
     * the last, silently dropping every earlier episode's block. Callers should use [writeEpisodeNfos]
     * (which groups automatically) rather than calling this directly.
     */
    suspend fun writeEpisodeGroup(episodes: List<Episode>, inheritedCast: List<Person> = emptyList()): Result<String> = runCatching {
        require(episodes.isNotEmpty()) { "writeEpisodeGroup called with no episodes" }
        val ordered = episodes.sortedBy { it.partIndex }
        val first = ordered.first()
        val dir = first.path.substringBeforeLast('/')
        val baseName = first.filename.substringBeforeLast('.')
        val nfoPath = "$dir/$baseName.nfo"
        val xml = buildString {
            appendLine("""<?xml version="1.0" encoding="utf-8" standalone="yes"?>""")
            for (ep in ordered) append(buildEpisodeDetailsBlock(ep, inheritedCast))
        }
        writeAtomically(nfoPath, xml)
        Logger.info("Wrote multi-episode NFO (${ordered.size} episodes): $nfoPath", "nfo")
        nfoPath
    }

    /**
     * Phase 149 — the entry point every caller that writes a series' episode NFOs should use instead of
     * looping [writeEpisode] per episode: groups [episodes] by shared `path` first, so a multi-episode
     * file's contained episodes get ONE combined NFO instead of overwriting each other. A lone episode
     * (the overwhelming majority) writes exactly as [writeEpisode] always did. Returns each group
     * alongside its write [Result] (not just the result) so callers can count/log per-episode, not just
     * per-file, without redoing the grouping themselves.
     */
    suspend fun writeEpisodeNfos(episodes: List<Episode>, inheritedCast: List<Person> = emptyList()): List<Pair<List<Episode>, Result<String>>> =
        episodes.groupBy { it.path }.values.map { group ->
            group to (if (group.size > 1) writeEpisodeGroup(group, inheritedCast) else writeEpisode(group.first(), inheritedCast))
        }

    /**
     * DEB-5458 (FR-4) — [writeEpisodeNfos] for the bulk `write_nfo` step: each shared-file group is built, compared with the
     * file at its path, and written only when none exists or its bytes differ. Returns the number of files written. A group
     * whose write fails is logged and not counted. The manual "Write NFO" routes keep [writeEpisodeNfos], which is unconditional.
     */
    suspend fun writeEpisodeNfosIfChanged(episodes: List<Episode>, inheritedCast: List<Person> = emptyList()): Int {
        var written = 0
        for (group in episodes.groupBy { it.path }.values) {
            val ordered = group.sortedBy { it.partIndex }
            val first = ordered.first()
            val nfoPath = "${first.path.substringBeforeLast('/')}/${first.filename.substringBeforeLast('.')}.nfo"
            val xml = buildString {
                appendLine("""<?xml version="1.0" encoding="utf-8" standalone="yes"?>""")
                for (ep in ordered) append(buildEpisodeDetailsBlock(ep, inheritedCast))
            }
            if (readRawEpisode(first) == xml) continue
            runCatching { writeAtomically(nfoPath, xml) }
                .onSuccess { written++; Logger.info("Wrote episode NFO: $nfoPath", "nfo") }
                .onFailure { Logger.warn("Episode NFO write failed: $nfoPath: ${it.message}", "nfo") }
        }
        return written
    }

    fun episodeNfoExists(episode: Episode): Boolean {
        val dir = episode.path.substringBeforeLast('/')
        val baseName = episode.filename.substringBeforeLast('.')
        return SystemFileSystem.exists(Path("$dir/$baseName.nfo"))
    }

    fun readRawEpisode(episode: Episode): String? {
        val dir = episode.path.substringBeforeLast('/')
        val baseName = episode.filename.substringBeforeLast('.')
        val path = Path("$dir/$baseName.nfo")
        if (!SystemFileSystem.exists(path)) return null
        return runCatching {
            SystemFileSystem.source(path).buffered().use { it.readString() }
        }.getOrNull()
    }

    private fun buildEpisodeXml(episode: Episode, inheritedCast: List<Person> = emptyList()): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8" standalone="yes"?>""")
        append(buildEpisodeDetailsBlock(episode, inheritedCast))
    }

    /** The `<episodedetails>...</episodedetails>` block only, no XML declaration — [buildEpisodeXml]
     *  wraps one with a declaration for the single-episode case; [writeEpisodeGroup] stacks several
     *  under one shared declaration for a multi-episode file. */
    private fun buildEpisodeDetailsBlock(episode: Episode, inheritedCast: List<Person> = emptyList()): String = buildString {
        appendLine("<episodedetails>")
        if (!episode.title.isNullOrBlank()) {
            appendLine("  <title>${episode.title.esc()}</title>")
        }
        if (episode.seasonNumber != null) appendLine("  <season>${episode.seasonNumber}</season>")
        if (episode.episodeNumber != null) appendLine("  <episode>${episode.episodeNumber}</episode>")
        if (!episode.overview.isNullOrBlank()) {
            appendLine("  <plot>${episode.overview.esc()}</plot>")
        }
        // DEB-5440 (FR-1): the release date. Jellyfin reads <aired> for an episode; <premiered> carries the same value.
        isoDate(episode.airDate)?.let {
            appendLine("  <aired>$it</aired>")
            appendLine("  <premiered>$it</premiered>")
        }
        if (episode.tmdbEpisodeId != null) {
            appendLine("""  <uniqueid type="tmdb">${episode.tmdbEpisodeId}</uniqueid>""")
        }
        // Phase 76: episode crew — director/writer tags
        for (p in episode.crew) {
            when (p.type) {
                "Director" -> appendLine("  <director>${p.name.esc()}</director>")
                "Writer" -> appendLine("  <credits>${p.name.esc()}</credits>")
            }
        }
        // Phase 80: inherit main cast by real season presence. An explicit per-episode override wins;
        // otherwise a season member (TMDB seasonEpisodeCounts) is written to every episode of that season.
        // Items with no presence data yet (pre-Phase-80, not re-pulled) inherit all (back-compat).
        val sn = episode.seasonNumber?.toString()
        val en = episode.episodeNumber
        // DEB-5458 (FR-5): the actor `<order>` below is the list index, so the list is put in the series' own order first.
        val presentMainCast = inheritedCast.sortedWith(compareBy({ it.order }, { it.tmdbId })).filter { p ->
            if (sn == null || en == null) return@filter true
            val override = p.episodePresence[sn]
            when {
                override != null -> override.contains(en)
                p.seasonEpisodeCounts.containsKey(sn) -> true
                p.seasonEpisodeCounts.isEmpty() && p.episodePresence.isEmpty() -> true
                else -> false
            }
        }
        val allActors = presentMainCast + episode.guestStars
        for ((order, p) in allActors.withIndex()) {
            appendLine("  <actor>")
            appendLine("    <name>${p.name.esc()}</name>")
            val charOrRole = (p.character ?: p.role)?.takeIf { it.isNotBlank() }
            if (charOrRole != null) appendLine("    <role>${charOrRole.esc()}</role>")
            appendLine("    <order>$order</order>")
            appendActorThumb(p)
            appendLine("  </actor>")
        }
        appendLine("</episodedetails>")
    }

    private fun buildMovieXml(item: MediaItem, ageRatingCascade: List<String> = emptyList()): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8" standalone="yes"?>""")
        appendLine("<movie>")
        appendLine("  <title>${item.title.esc()}</title>")
        if (!item.originalTitle.isNullOrBlank()) {
            appendLine("  <originaltitle>${item.originalTitle.esc()}</originaltitle>")
        }
        if (item.year != null) appendLine("  <year>${item.year}</year>")
        // DEB-5440 (FR-2): the release date, from the same TMDB `release_date` the year comes from.
        isoDate(item.releaseDate)?.let {
            appendLine("  <premiered>$it</premiered>")
            appendLine("  <releasedate>$it</releasedate>")
        }
        if (!item.overview.isNullOrBlank()) {
            appendLine("  <plot>${item.overview.esc()}</plot>")
        }
        CertificationResolver.resolve(ageRatingCascade, item.certifications)?.let {
            check(!it.fallback) { "Phase 119: resolve() must never return a fallback certification" }
            appendLine("  <mpaa>${it.code.esc()}</mpaa>")
        }
        if (item.tmdbId != null) {
            appendLine("  <tmdbid>${item.tmdbId}</tmdbid>")
            appendLine("""  <uniqueid type="tmdb" default="true">${item.tmdbId}</uniqueid>""")
        }
        if (!item.imdbId.isNullOrBlank()) {
            appendLine("  <imdbid>${item.imdbId.esc()}</imdbid>")
            appendLine("""  <uniqueid type="imdb">${item.imdbId.esc()}</uniqueid>""")
        }
        if (!item.originalLanguage.isNullOrBlank()) {
            appendLine("  <originallanguage>${item.originalLanguage.esc()}</originallanguage>")
        }
        for (genre in item.genres) {
            appendLine("  <genre>${genre.esc()}</genre>")
        }
        for (tag in item.tags) {
            appendLine("  <tag>${tag.esc()}</tag>")
        }
        if (!item.director.isNullOrBlank()) {
            appendLine("  <director>${item.director.esc()}</director>")
        }
        for (p in item.crew.filter { it.department?.lowercase() == "directing" && it.job?.lowercase() == "director" }) {
            appendLine("  <director>${p.name.esc()}</director>")
        }
        for (p in item.crew.filter { it.department?.lowercase() == "writing" }) {
            appendLine("  <writer>${p.name.esc()}</writer>")
        }
        if (!item.studio.isNullOrBlank()) {
            appendLine("  <studio>${item.studio.esc()}</studio>")
        }
        for (p in item.cast.sortedBy { it.order }) {
            appendLine("  <actor>")
            appendLine("    <name>${p.name.esc()}</name>")
            val roleText = p.role?.takeIf { it.isNotBlank() } ?: p.character?.takeIf { it.isNotBlank() }
            if (!roleText.isNullOrBlank()) appendLine("    <role>${roleText.esc()}</role>")
            appendLine("    <order>${p.order}</order>")
            appendLine("    <type>${p.type.esc()}</type>")
            appendActorThumb(p)
            appendLine("  </actor>")
        }
        appendLine("</movie>")
    }

    private fun buildTvShowXml(item: MediaItem, ageRatingCascade: List<String> = emptyList()): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8" standalone="yes"?>""")
        appendLine("<tvshow>")
        appendLine("  <title>${item.title.esc()}</title>")
        if (!item.originalTitle.isNullOrBlank()) {
            appendLine("  <originaltitle>${item.originalTitle.esc()}</originaltitle>")
        }
        if (item.year != null) appendLine("  <year>${item.year}</year>")
        // DEB-5440 (FR-2): the first-air date (`MediaItem.releaseDate` holds TMDB's `first_air_date` for a show).
        isoDate(item.releaseDate)?.let { appendLine("  <premiered>$it</premiered>") }
        if (!item.overview.isNullOrBlank()) {
            appendLine("  <plot>${item.overview.esc()}</plot>")
        }
        CertificationResolver.resolve(ageRatingCascade, item.certifications)?.let {
            check(!it.fallback) { "Phase 119: resolve() must never return a fallback certification" }
            appendLine("  <mpaa>${it.code.esc()}</mpaa>")
        }
        if (item.tmdbId != null) {
            appendLine("  <tmdbid>${item.tmdbId}</tmdbid>")
            appendLine("""  <uniqueid type="tmdb" default="true">${item.tmdbId}</uniqueid>""")
        }
        if (!item.imdbId.isNullOrBlank()) {
            appendLine("  <imdbid>${item.imdbId.esc()}</imdbid>")
            appendLine("""  <uniqueid type="imdb">${item.imdbId.esc()}</uniqueid>""")
        }
        if (item.tvdbId != null) {
            appendLine("""  <uniqueid type="tvdb">${item.tvdbId}</uniqueid>""")
        }
        if (!item.originalLanguage.isNullOrBlank()) {
            appendLine("  <originallanguage>${item.originalLanguage.esc()}</originallanguage>")
        }
        for (genre in item.genres) {
            appendLine("  <genre>${genre.esc()}</genre>")
        }
        for (tag in item.tags) {
            appendLine("  <tag>${tag.esc()}</tag>")
        }
        if (!item.studio.isNullOrBlank()) {
            appendLine("  <studio>${item.studio.esc()}</studio>")
        }
        if (!item.network.isNullOrBlank()) {
            appendLine("  <tvstudio>${item.network.esc()}</tvstudio>")
        }
        for (p in item.crew.filter { it.department?.lowercase() == "directing" && it.job?.lowercase() == "director" }) {
            appendLine("  <director>${p.name.esc()}</director>")
        }
        for (p in item.crew.filter { it.department?.lowercase() == "writing" }) {
            appendLine("  <writer>${p.name.esc()}</writer>")
        }
        // DEB-5458 (FR-5): ties on `order` (TMDB hands out duplicates) break on the person id, so the file does not depend on list order.
        for (p in item.cast.sortedWith(compareBy({ it.order }, { it.tmdbId }))) {
            appendLine("  <actor>")
            appendLine("    <name>${p.name.esc()}</name>")
            val roleText = p.role?.takeIf { it.isNotBlank() } ?: p.character?.takeIf { it.isNotBlank() }
            if (!roleText.isNullOrBlank()) appendLine("    <role>${roleText.esc()}</role>")
            appendLine("    <order>${p.order}</order>")
            appendLine("    <type>${p.type.esc()}</type>")
            appendActorThumb(p)
            appendLine("  </actor>")
        }
        appendLine("</tvshow>")
    }

    /** FR-168-4, extended by Phase 171: the real Kodi/Jellyfin `<musicvideo>` schema. `<title>` +
     *  `<artist>` always come from the filename parse (FR-168-1's `director` reuse — never
     *  overwritten by a TMDB match, since "who performs" isn't TMDB's own director/crew credit for
     *  the film). Everything else — `<tmdbid>`/`<uniqueid>`, `<plot>`, `<mpaa>`, `<genre>`, `<tag>`,
     *  `<studio>`, `<director>`/`<writer>` (the film's own crew, a different concept from `<artist>`),
     *  `<actor>` — mirrors `buildMovieXml` exactly and is written only when Phase 171's TMDB match
     *  actually found something (still deliberately no `<album>`/`<track>` — not TMDB fields either).
     */
    private fun buildMusicVideoXml(item: MediaItem, ageRatingCascade: List<String> = emptyList()): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8" standalone="yes"?>""")
        appendLine("<musicvideo>")
        appendLine("  <title>${item.title.esc()}</title>")
        if (!item.director.isNullOrBlank()) {
            appendLine("  <artist>${item.director.esc()}</artist>")
        }
        if (item.year != null) appendLine("  <year>${item.year}</year>")
        if (!item.overview.isNullOrBlank()) {
            appendLine("  <plot>${item.overview.esc()}</plot>")
        }
        CertificationResolver.resolve(ageRatingCascade, item.certifications)?.let {
            check(!it.fallback) { "Phase 119: resolve() must never return a fallback certification" }
            appendLine("  <mpaa>${it.code.esc()}</mpaa>")
        }
        if (item.tmdbId != null) {
            appendLine("  <tmdbid>${item.tmdbId}</tmdbid>")
            appendLine("""  <uniqueid type="tmdb" default="true">${item.tmdbId}</uniqueid>""")
        }
        if (!item.imdbId.isNullOrBlank()) {
            appendLine("  <imdbid>${item.imdbId.esc()}</imdbid>")
            appendLine("""  <uniqueid type="imdb">${item.imdbId.esc()}</uniqueid>""")
        }
        if (!item.originalLanguage.isNullOrBlank()) {
            appendLine("  <originallanguage>${item.originalLanguage.esc()}</originallanguage>")
        }
        for (genre in item.genres) {
            appendLine("  <genre>${genre.esc()}</genre>")
        }
        for (tag in item.tags) {
            appendLine("  <tag>${tag.esc()}</tag>")
        }
        for (p in item.crew.filter { it.department?.lowercase() == "directing" && it.job?.lowercase() == "director" }) {
            appendLine("  <director>${p.name.esc()}</director>")
        }
        for (p in item.crew.filter { it.department?.lowercase() == "writing" }) {
            appendLine("  <writer>${p.name.esc()}</writer>")
        }
        if (!item.studio.isNullOrBlank()) {
            appendLine("  <studio>${item.studio.esc()}</studio>")
        }
        for (p in item.cast.sortedBy { it.order }) {
            appendLine("  <actor>")
            appendLine("    <name>${p.name.esc()}</name>")
            val roleText = p.role?.takeIf { it.isNotBlank() } ?: p.character?.takeIf { it.isNotBlank() }
            if (!roleText.isNullOrBlank()) appendLine("    <role>${roleText.esc()}</role>")
            appendLine("    <order>${p.order}</order>")
            appendLine("    <type>${p.type.esc()}</type>")
            appendActorThumb(p)
            appendLine("  </actor>")
        }
        appendLine("</musicvideo>")
    }

    /** DEB-5440: [raw] as `yyyy-MM-dd`, or null when it is absent or not a date — the tag is then omitted, never written empty. */
    private fun isoDate(raw: String?): String? = raw?.trim()?.takeIf { ISO_DATE.matches(it) }

    private val ISO_DATE = Regex("""\d{4}-\d{2}-\d{2}""")

    // DEB-5534 (FR-1/FR-2/FR-3): the photo is TMDB's own CDN, which Jellyfin can fetch; nothing here depends on a configured address.
    private fun StringBuilder.appendActorThumb(p: Person) {
        val path = p.profilePath?.takeIf { it.isNotBlank() } ?: return
        appendLine("    <thumb>${ACTOR_THUMB_BASE}${path.esc()}</thumb>")
    }

    private const val ACTOR_THUMB_BASE = "https://image.tmdb.org/t/p/h632"

    private fun String.esc() =
        replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

/**
 * Write [content] to [destPath] as safely as possible.
 *
 * Strategy:
 * 1. Write to a sibling .tmp file in the same directory.
 * 2. Atomically rename .tmp → dest (works when both are on the same filesystem).
 * 3. If rename fails (e.g. EXDEV cross-device error in Docker), fall back to a direct
 *    overwrite of the destination file.  This is less atomic but still correct for
 *    our use case (single-writer, single-reader, small files).
 *
 * Throws if neither strategy succeeds.
 */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
private suspend fun writeAtomically(destPath: String, content: String) {
    val tmp = "$destPath.tmp"
    // Phase 129 (FR-OPS1 §C) — use{} so a mid-write throw (ENOSPC/EIO/corrupt target) still closes the
    // sink instead of leaking the FD.
    SystemFileSystem.sink(Path(tmp)).buffered().use { sink ->
        sink.writeString(content)
        sink.flush()
    }

    // Try atomic rename first
    val rc = platform.posix.rename(tmp, destPath)
    if (rc == 0) return

    // Rename failed — clean up .tmp and fall back to direct write
    val renameErrno = platform.posix.errno
    runCatching { SystemFileSystem.delete(Path(tmp)) }
    Logger.warn("writeAtomically: rename failed (errno=$renameErrno), falling back to direct write for '$destPath'")

    // Direct overwrite
    SystemFileSystem.sink(Path(destPath)).buffered().use { sink ->
        sink.writeString(content)
        sink.flush()
    }
}

private fun kotlinx.io.Source.readString(): String {
    val sb = StringBuilder()
    val buf = ByteArray(8192)
    while (true) {
        val n = readAtMostTo(buf, 0, buf.size)
        if (n == -1) break
        sb.append(buf.decodeToString(0, n))
    }
    return sb.toString()
}
