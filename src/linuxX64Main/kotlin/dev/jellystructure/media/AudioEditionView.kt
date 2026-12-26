package dev.jellystructure.media

import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.AudioEdition
import dev.jellystructure.shared.tv.AudioEditionFileDto
import dev.jellystructure.shared.tv.AudioEditionListDto
import dev.jellystructure.shared.tv.AudioEditionListTrackDto
import dev.jellystructure.shared.tv.AudioEditionTrackDto
import dev.jellystructure.shared.tv.AudioEditionsDto
import dev.jellystructure.shared.tv.VariantKind
import dev.jellystructure.shared.tv.VersionInput
import dev.jellystructure.shared.tv.groupVersions
import dev.jellystructure.shared.tv.orNone
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * DEB-10766 (DEB-10754 FR-5, FR-6, FR-8) — what the Tracks editor's Version cell and the Audio versions list show for a file: the live
 * edition, the stale one, the title's suggestion, and whether the track sits in an ambiguous cluster without a label.
 *
 * *Ambiguous* is the picker's own test (`!group.isUnnamed && clusterSize > 1`, FR-7), computed with `:shared`'s [groupVersions] over the
 * file's embedded audio tracks, so the list names exactly the rows Ravilo would draw as `Dansk · 1/2` today.
 */
object AudioEditionView {
    /** Next year: the latest year an edition may carry (FR-1). */
    fun latestYear(): Int = Clock.System.now().toLocalDateTime(TimeZone.UTC).year + 1

    /** The picker's `isUnnamed`: more than one version, and every one of them plain, region-less and without any title text. */
    private fun unnamed(versions: List<dev.jellystructure.shared.tv.VersionCore>) =
        versions.size > 1 && versions.all { it.kind == VariantKind.PLAIN && it.region == null && !it.hadTitleText }

    /** The scanned stream indexes of [tracks]' embedded audio that are in an ambiguous cluster, given each track's live [editions] (by stream index). */
    fun ambiguousStreams(tracks: List<Track>, editions: Map<Int, AudioEdition>): Set<Int> {
        val audio = tracks.filter { it.kind == TrackKind.AUDIO && !it.external }
        if (audio.size < 2) return emptySet()
        val groups = groupVersions(audio.map { VersionInput(it.language, it.title, it.forced, it.default, editions[it.streamIndex].orNone()) })
        return groups.filter { !unnamed(it.versions) }.flatMap { g -> g.versions.filter { it.clusterSize > 1 }.map { audio[it.flatIndex].streamIndex } }.toSet()
    }

    /** One entry per embedded audio track of [tracks], in scanned order. [stored] is [AudioEditionStore.all] for the file (stale ones already marked). */
    fun tracksOf(tracks: List<Track>, stored: List<AudioEditionStore.Stored>, latestYear: Int = latestYear()): List<AudioEditionTrackDto> {
        val audio = tracks.filter { it.kind == TrackKind.AUDIO && !it.external }
        val live = stored.filter { !it.stale && it.edition.orNone() != null }.associate { it.streamIndex to it.edition }
        val stale = stored.filter { it.stale && it.edition.orNone() != null }.associate { it.streamIndex to it.edition }
        val ambiguous = ambiguousStreams(tracks, live)
        val suggestions = AudioEditionSuggest.suggest(audio.map { AudioEditionSuggest.In(it.title, it.language, it.forced, it.default, live[it.streamIndex]) }, latestYear)
        return audio.mapIndexed { i, t ->
            val edition = live[t.streamIndex]
            AudioEditionTrackDto(
                streamIndex = t.streamIndex,
                edition = edition,
                stale = stale[t.streamIndex],
                suggestion = suggestions[i],
                needsVersion = edition == null && t.streamIndex in ambiguous,
            )
        }
    }

    fun dtoOf(tracks: List<Track>, stored: List<AudioEditionStore.Stored>, latestYear: Int = latestYear()) = AudioEditionsDto(tracksOf(tracks, stored, latestYear))

    /**
     * FR-6 — the file's entry of the Audio versions list, or null when it has none: no ambiguous cluster, or every member of every one has a
     * live edition. The tracks listed are those of the ambiguous clusters.
     */
    fun fileEntry(mediaId: String, episode: String, title: String, code: String?, tracks: List<Track>, stored: List<AudioEditionStore.Stored>, latestYear: Int = latestYear()): AudioEditionFileDto? {
        val views = tracksOf(tracks, stored, latestYear)
        val live = views.mapNotNull { v -> v.edition?.let { v.streamIndex to it } }.toMap()
        val ambiguous = ambiguousStreams(tracks, live)
        val inClusters = views.filter { it.streamIndex in ambiguous }
        if (inClusters.none { it.edition == null }) return null
        val byIndex = tracks.filter { it.kind == TrackKind.AUDIO && !it.external }.associateBy { it.streamIndex }
        val needing = inClusters.filter { it.edition == null }
        return AudioEditionFileDto(
            mediaId = mediaId, episode = episode, title = title, code = code,
            stale = inClusters.any { it.stale != null },
            fullySuggested = needing.all { it.suggestion != null },
            tracks = inClusters.map { v ->
                val t = byIndex.getValue(v.streamIndex)
                AudioEditionListTrackDto(v.streamIndex, t.language, t.codec, t.channels, t.title, v.edition, v.stale, v.suggestion, v.needsVersion)
            },
        )
    }

    /** FR-6's order: stale entries first, then those with a suggestion for every track, then the rest, each by title (then episode code). */
    fun order(files: List<AudioEditionFileDto>): List<AudioEditionFileDto> = files.sortedWith(
        compareBy<AudioEditionFileDto>({ if (it.stale) 0 else if (it.fullySuggested) 1 else 2 }, { it.title.lowercase() }, { it.code ?: "" }),
    )

    /** `S01E02` for an episode with both numbers, null otherwise. */
    fun codeOf(season: Int?, episode: Int?): String? =
        if (season == null || episode == null) null else "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"

    /**
     * FR-6 — the whole list over [items]. [storedFor] reads a file's labels (`mediaId`, `episode` → [AudioEditionStore.all]); [includeFiles] false answers the count only.
     * A file with fewer than two embedded audio tracks is skipped without a store read.
     */
    fun list(items: List<MediaItem>, storedFor: (String, String, List<Track>) -> List<AudioEditionStore.Stored>, includeFiles: Boolean = true, latestYear: Int = latestYear()): AudioEditionListDto {
        val out = ArrayList<AudioEditionFileDto>()
        fun consider(mediaId: String, episode: String, title: String, code: String?, tracks: List<Track>) {
            if (tracks.count { it.kind == TrackKind.AUDIO && !it.external } < 2) return
            fileEntry(mediaId, episode, title, code, tracks, storedFor(mediaId, episode, tracks), latestYear)?.let { out += it }
        }
        for (item in items) {
            if (item.kind == MediaKind.TV_SHOW) item.episodes.forEach { consider(item.id, it.filename, item.title, codeOf(it.seasonNumber, it.episodeNumber), it.tracks) }
            else consider(item.id, "", item.title, null, item.tracks)
        }
        return AudioEditionListDto(out.size, if (includeFiles) order(out) else emptyList())
    }
}
