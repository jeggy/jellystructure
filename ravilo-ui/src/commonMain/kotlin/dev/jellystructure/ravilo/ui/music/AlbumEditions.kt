package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.ravilo.ui.i18n.t
import dev.jellystructure.shared.tv.MusicAlbumDetail
import dev.jellystructure.shared.tv.MusicTrackItem

/*
 * R373 (FR-R373-2, dev review 3) — what the album page plays. The order is the wire's contract (`official_ids` →
 * `extra_ids` → `bside_tracks`); this file only resolves the ids against the items the payload carries. An unmatched
 * album (no `official_ids`) plays its tracks in the files' order.
 */

/** An album the server matched to an official tracklist (else it is today's page). */
fun hasEditions(d: MusicAlbumDetail): Boolean = d.officialIds != null

private fun resolve(d: MusicAlbumDetail, ids: List<String>): List<MusicTrackItem> {
    val byId = d.tracks.associateBy { it.id }
    return ids.mapNotNull { byId[it] }   // an id missing from the payload is skipped
}

fun officialTracks(d: MusicAlbumDetail): List<MusicTrackItem> = d.officialIds?.let { resolve(d, it) } ?: d.tracks
fun extraTracks(d: MusicAlbumDetail): List<MusicTrackItem> = if (hasEditions(d)) resolve(d, d.extraIds) else emptyList()

/**
 * FR-R373-2 point 3 (amended 2026-10-23) — *Play album* is the official order; with [withExtras] it is official → extras →
 * B-sides. An unmatched album has one order, whatever is asked.
 */
fun albumQueue(d: MusicAlbumDetail, withExtras: Boolean): List<MusicTrackItem> {
    if (!hasEditions(d)) return d.tracks
    val official = officialTracks(d)
    return if (!withExtras) official else official + extraTracks(d) + d.bsideTracks
}

/** A row of the split button's ▾ menu. Nothing is remembered: what a row does never depends on the last one picked. */
enum class AlbumPlayRow { PLAY, SHUFFLE, PLAY_OFFICIAL, SHUFFLE_OFFICIAL }

/** The ▾ menu's rows, top to bottom. The "– without extras" group, after a separator, exists only when the album has a resolved extra or a B-side (FR-R373-2, 2026-12-10). */
fun albumPlayRows(d: MusicAlbumDetail): List<AlbumPlayRow> =
    if (hasEditions(d) && (extraTracks(d).isNotEmpty() || d.bsideTracks.isNotEmpty())) listOf(AlbumPlayRow.PLAY, AlbumPlayRow.SHUFFLE, AlbumPlayRow.PLAY_OFFICIAL, AlbumPlayRow.SHUFFLE_OFFICIAL)
    else listOf(AlbumPlayRow.PLAY, AlbumPlayRow.SHUFFLE)

/**
 * What a menu row (or the button's main part, which is [AlbumPlayRow.PLAY]) queues, and whether it shuffles it. *Play album* and
 * *Shuffle* play the extended order; the "– without extras" rows play the official songs only (FR-R373-2, amended 2026-12-17, DEB-8904).
 */
fun albumPlayFor(d: MusicAlbumDetail, row: AlbumPlayRow): Pair<List<MusicTrackItem>, Boolean> = when (row) {
    AlbumPlayRow.PLAY -> albumQueue(d, withExtras = true) to false
    AlbumPlayRow.SHUFFLE -> albumQueue(d, withExtras = true) to true
    AlbumPlayRow.PLAY_OFFICIAL -> albumQueue(d, withExtras = false) to false
    AlbumPlayRow.SHUFFLE_OFFICIAL -> albumQueue(d, withExtras = false) to true
}

/**
 * A tap on a row plays the extended order from that row, an official song included (FR-R373-2, amended 2026-12-17, DEB-8904).
 * On an unmatched album the extended queue is its tracks. Returns the queue and the index to start at.
 */
fun queueForTap(d: MusicAlbumDetail, trackId: String): Pair<List<MusicTrackItem>, Int> {
    val extended = albumQueue(d, withExtras = true)
    return extended to extended.indexOfFirst { it.id == trackId }.coerceAtLeast(0)
}

/** DEB-2254 (FR-6) — what the album's ⋯ adds to a playlist: the official album's songs, in the order *Play album* plays them. */
fun albumPlaylistIds(d: MusicAlbumDetail): List<String> = officialTracks(d).map { it.id }

/** The header's length: the official album's (as today's header sums `tracks`). */
fun headerLengthMs(d: MusicAlbumDetail): Long = officialTracks(d).sumOf { it.durationMs ?: 0L }

/**
 * 305 owner decision 3 (dev review 8) — the extras section's name: MusicBrainz's own title or disambiguation as it is
 * (*20th Anniversary*, *super deluxe*); else the country in the viewer's language (*Extras · Japan*); else *Extras*.
 */
fun editionLabel(title: String?, country: String?, lang: String): String {
    title?.trim()?.takeIf { it.isNotEmpty() }?.let { return t("ed.edition", lang, mapOf("edition" to it)) }
    val code = country?.trim()?.uppercase()?.takeIf { it.length == 2 }
    if (code != null) {
        val key = "country.$code"
        val name = t(key, lang)
        if (name != key && name.isNotBlank()) return t("ed.edition", lang, mapOf("edition" to name))
    }
    return t("ed.extras", lang)
}

/** One run of tracks on the same disc (DEB-7950). [firstIndex] is the run's first place in the list it was cut from. */
data class DiscRun(val disc: Int, val tracks: List<MusicTrackItem>, val firstIndex: Int)

/**
 * DEB-7950 (FR-1, FR-2) — cuts [tracks] into runs wherever the disc changes from the row above; a track with no disc is
 * disc 1. Nothing is re-sorted: the runs concatenate back to [tracks].
 */
fun discRuns(tracks: List<MusicTrackItem>): List<DiscRun> {
    val runs = ArrayList<DiscRun>()
    var disc = 0
    var cur = ArrayList<MusicTrackItem>()
    var start = 0
    tracks.forEachIndexed { i, t ->
        val d = t.disc ?: 1
        if (cur.isNotEmpty() && d != disc) { runs.add(DiscRun(disc, cur, start)); cur = ArrayList(); start = i }
        disc = d
        cur.add(t)
    }
    if (cur.isNotEmpty()) runs.add(DiscRun(disc, cur, start))
    return runs
}
