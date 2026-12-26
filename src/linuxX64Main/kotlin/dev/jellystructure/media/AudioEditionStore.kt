package dev.jellystructure.media

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.log.Logger
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.resolver.LanguageResolver
import dev.jellystructure.shared.tv.AudioEdition
import dev.jellystructure.shared.tv.AudioEditionRules
import dev.jellystructure.shared.tv.orNone
import dev.jellystructure.tv.sameAudioCodec
import kotlin.time.Clock

/**
 * DEB-10765 (DEB-10754 FR-2, FR-3) — the owner's edition labels for audio tracks, tied to a track by a fingerprint.
 *
 * A row is (file, stream index) → the edition, plus the track's language, codec and channel count **as scanned when the
 * label was saved**. A file is a film's (`episode` = "") or one episode file of a series ([episode] = its filename).
 * Nothing here writes a file or tells Jellyfin.
 *
 * **A label never sits on the wrong track.** Every read ([served], [all]) checks the fingerprint against the file's
 * current scan; a track that is missing, or whose language, codec or channel count differs, marks the row `stale`, and a
 * stale row is never served again. It is kept (the editor offers it back as a suggestion) until the track is labelled or
 * cleared again. The Tracks editor's own rewrites call [rewrite], which moves each label to the track's new stream index.
 */
class AudioEditionStore(
    private val db: JellystructureDb,
    private val clock: () -> Long = { Clock.System.now().epochSeconds },
) {
    private val queries get() = db.audioEditionQueries

    /** The track's identity as scanned: what a label is tied to. */
    data class Fingerprint(val language: String?, val codec: String, val channels: Int)

    /** One stored label as the editor and the list read it. [stale] labels are never served to a client. */
    data class Stored(val streamIndex: Int, val edition: AudioEdition, val stale: Boolean, val fingerprint: Fingerprint, val updatedAt: Long)

    sealed interface SaveResult {
        data class Saved(val stored: Stored) : SaveResult
        /** All three fields empty: the track's label (stale or not) is gone. */
        data object Cleared : SaveResult
        data class Invalid(val reason: String) : SaveResult
        /** No embedded audio track at that stream index in the scan. */
        data object NoSuchTrack : SaveResult
        /** The scan has no channel count for the track yet: the caller probes the file first, so a stored fingerprint has all three fields. */
        data object NeedsChannels : SaveResult
    }

    /**
     * Saves ([kind], [year], [text]) on the audio track at [streamIndex] of [tracks] (the file's current scan), after FR-1's checks;
     * all three null clears the track's label. [latestYear] is next year.
     */
    fun save(mediaId: String, episode: String, tracks: List<Track>, streamIndex: Int, kind: String?, year: Int?, text: String?, latestYear: Int): SaveResult {
        val clean = AudioEditionRules.cleanText(text)
        if (kind == null && year == null && clean == null) {
            queries.clear(mediaId, episode, streamIndex.toLong())
            return SaveResult.Cleared
        }
        AudioEditionRules.problem(kind, year, clean, latestYear)?.let { return SaveResult.Invalid(it) }
        val track = audioAt(tracks, streamIndex) ?: return SaveResult.NoSuchTrack
        val channels = track.channels ?: return SaveResult.NeedsChannels
        val now = clock()
        queries.put(mediaId, episode, streamIndex.toLong(), track.language.orEmpty(), track.codec, channels.toLong(), kind, year?.toLong(), clean, now)
        return SaveResult.Saved(Stored(streamIndex, AudioEdition(kind, year, clean), false, Fingerprint(track.language, track.codec, channels), now))
    }

    /** Whether any label is live at all — the playback path skips its file lookup when none is. */
    fun hasAny(): Boolean = runCatching { queries.anyLive().executeAsOneOrNull() != null }.getOrDefault(false)

    /** Removes the label (stale or not) of the track at [streamIndex]. */
    fun clear(mediaId: String, episode: String, streamIndex: Int) = queries.clear(mediaId, episode, streamIndex.toLong())

    /** Drops every label of a file (the item is gone). */
    fun clearFile(mediaId: String, episode: String) = queries.clearFile(mediaId, episode)

    /**
     * Every label of the file, after the fingerprint check against [tracks]: a mismatch is marked stale (and returned as stale).
     * A label that was already stale stays stale whatever the file now holds.
     */
    fun all(mediaId: String, episode: String, tracks: List<Track>): List<Stored> =
        runCatching { check(mediaId, episode, tracks) }
            .onFailure { Logger.warnNow("audio editions not read for $mediaId: ${it.message}", "media") }
            .getOrDefault(emptyList())

    /** The labels a client may be told about — the file's current, matching ones, by stream index. Never a stale one. */
    fun served(mediaId: String, episode: String, tracks: List<Track>): Map<Int, AudioEdition> =
        all(mediaId, episode, tracks).filter { !it.stale && it.edition.orNone() != null }.associate { it.streamIndex to it.edition }

    private fun check(mediaId: String, episode: String, tracks: List<Track>): List<Stored> =
        queries.forFile(mediaId, episode).executeAsList().map { row ->
            val stored = Stored(
                row.stream_index.toInt(), AudioEdition(row.kind, row.year?.toInt(), row.text), row.stale != 0L,
                Fingerprint(row.language.ifBlank { null }, row.codec, row.channels.toInt()), row.updated_at,
            )
            if (stored.stale) return@map stored
            if (matches(stored.fingerprint, audioAt(tracks, stored.streamIndex))) stored
            else {
                queries.markStale(mediaId, episode, row.stream_index)
                Logger.infoNow("audio edition on stream ${stored.streamIndex} of $mediaId${if (episode.isEmpty()) "" else " / $episode"} no longer matches the file's track — marked stale (DEB-10754 FR-3)", "media", inActivity = false)
                stored.copy(stale = true)
            }
        }

    /**
     * FR-3 — the Tracks editor changed the file's audio tracks; carry the labels to where their tracks went, in the same request that
     * reports the change done. [newOrder] is the OLD stream index of each audio track, in the order the file's audio tracks now are
     * (a reorder: its ordered list; a removal: the old list without the removed track; a language change or a subtitle edit: the old
     * order). [newTracks] is the fresh scan. [languageChanged] are old indexes whose language the edit set, so their fingerprint takes the new tag.
     *
     * A label whose track the change deleted is dropped. When the file's new audio count does not equal [newOrder]'s, nothing can be
     * placed and every label goes stale. A moved label is verified against the track it landed on (codec, channels, language): a
     * mismatch means the mapping was wrong, and the label goes stale where it was. **Never moved by guesswork.**
     */
    fun rewrite(mediaId: String, episode: String, newOrder: List<Int>, newTracks: List<Track>, languageChanged: Set<Int> = emptySet()) {
        runCatching {
            val rows = queries.forFile(mediaId, episode).executeAsList()
            if (rows.isEmpty()) return
            val audio = newTracks.filter { it.kind == TrackKind.AUDIO && !it.external }.sortedBy { it.streamIndex }
            val placeable = audio.size == newOrder.size
            val out = LinkedHashMap<Int, Row>()
            val staleLeft = mutableListOf<Row>()
            for (r in rows) {
                val old = r.stream_index.toInt()
                val row = Row(old, r.kind, r.year, r.text, r.stale != 0L, r.language, r.codec, r.channels, r.updated_at)
                val position = newOrder.indexOf(old)
                if (position < 0 && placeable) continue   // the change deleted this track
                if (!placeable || position < 0 || row.stale) { staleLeft += row.copy(stale = true); continue }
                val landed = audio[position]
                val language = if (old in languageChanged) landed.language.orEmpty() else row.language
                val fp = Fingerprint(language.ifBlank { null }, row.codec, row.channels.toInt())
                if (matches(fp, landed)) out[landed.streamIndex] = row.copy(index = landed.streamIndex, language = language)
                else staleLeft += row.copy(stale = true)
            }
            queries.clearFile(mediaId, episode)
            for ((index, row) in out) put(mediaId, episode, index, row)
            // A stale label stays where it was unless a live one now sits there.
            for (row in staleLeft) if (row.index !in out) put(mediaId, episode, row.index, row)
        }.onFailure { Logger.warnNow("audio editions not carried for $mediaId: ${it.message}", "media") }
    }

    /** The language of the track at [streamIndex] was changed by the editor; every other audio track is where it was. */
    fun languageChanged(mediaId: String, episode: String, oldTracks: List<Track>, newTracks: List<Track>, streamIndex: Int) =
        rewrite(mediaId, episode, audioOrderOf(oldTracks), newTracks, setOf(streamIndex))

    private data class Row(
        val index: Int, val kind: String?, val year: Long?, val text: String?, val stale: Boolean,
        val language: String, val codec: String, val channels: Long, val updatedAt: Long,
    )

    private fun put(mediaId: String, episode: String, index: Int, r: Row) {
        queries.put(mediaId, episode, index.toLong(), r.language, r.codec, r.channels, r.kind, r.year, r.text, r.updatedAt)
        if (r.stale) queries.markStale(mediaId, episode, index.toLong())
    }

    companion object {
        /** The stream indexes of a scan's embedded audio tracks, in file order — the identity [rewrite] order. */
        fun audioOrderOf(tracks: List<Track>): List<Int> =
            tracks.filter { it.kind == TrackKind.AUDIO && !it.external }.map { it.streamIndex }.sorted()

        /** The embedded audio track at [streamIndex] of a scan, or null. A sidecar is never labelled. */
        internal fun audioAt(tracks: List<Track>, streamIndex: Int): Track? =
            tracks.firstOrNull { it.kind == TrackKind.AUDIO && !it.external && it.streamIndex == streamIndex }

        /**
         * FR-2 — whether [track] is still the track [fp] was taken from: the language by [LanguageResolver.sameLanguage] (so `fre` and `fra`
         * match; two untagged tracks match each other), the codec as R382 compares them, the channel count exactly. A scan that has no channel
         * count for the track yet (not examined since the field existed) cannot disprove it, so the other two decide.
         */
        internal fun matches(fp: Fingerprint, track: Track?): Boolean {
            if (track == null) return false
            val a = fp.language?.takeIf { it.isNotBlank() }
            val b = track.language?.takeIf { it.isNotBlank() }
            val sameLanguage = if (a == null || b == null) a == b else LanguageResolver.sameLanguage(a, b)
            return sameLanguage && sameAudioCodec(fp.codec, track.codec) && (track.channels == null || track.channels == fp.channels)
        }
    }
}
