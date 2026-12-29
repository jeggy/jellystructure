package dev.jellystructure.music

import dev.jellystructure.model.MusicArt
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicMbCredit

/**
 * DEB-10996 (`one-person-is-one-artist`, FR-1..FR-6) — who an artist is, derived from a snapshot and never stored.
 *
 * Jellyfin makes one artist per distinct credit *text*, so one person is several rows. MusicBrainz's credit on an
 * album or a song (`mbArtists`, already stored by the matcher) names each person by id, so the music view reads
 * credits through it: one artist per MusicBrainz id ([chosenId], FR-1), an album's and a song's artists in that
 * credit's order ([snapshot], FR-2). A Jellyfin row that was credited on something and now is credited on nothing is
 * *retired* ([retired], FR-3): out of every list, page and search, its row, folder and files untouched. An old id
 * still answers the person ([target], FR-4), and an artist tag on a retired row goes to what it was credited on
 * (FR-6), and a tag on an `mb-` artist goes onto everything credited to them (FR-10). Nothing here writes: [snapshot] is a copy, the stored Jellyfin credits stay as the scan wrote them.
 */
class MusicArtistIdentity(private val raw: MusicStore.Snapshot) {
    /** A MusicBrainz artist id → the id of the artist it is (FR-1). */
    val chosenId: Map<String, String>

    /** A retired Jellyfin artist id → the id of the first person it now names (FR-4). */
    val retired: Map<String, String>

    /** The ids FR-1 made up (`mb-{mbid}`): no Jellyfin row behind them. FR-8 stores a row for each. */
    val synthetic: Set<String>

    /** [raw] with credits read through MusicBrainz, the synthetic artists added, the retired rows dropped and the retired rows' tags carried. */
    val snapshot: MusicStore.Snapshot

    /** FR-4 — the artist [id] opens: itself, or the person a retired id now names (FR-11.4: or the one now holding the id an `mb-` row stood for); null for an id that was never an artist. */
    fun target(id: String): String? = if (id in snapshot.artists) id else retired[id]
        ?: if (id.startsWith(SYNTHETIC)) chosenId[id.removePrefix(SYNTHETIC)] else null   // FR-11.4 — an `mb-` id the person no longer has

    init {
        val liveAlbums = raw.albums.values.filter { it.missingSince == null }.sortedBy { it.id }
        val liveTracks = raw.tracks.values.filter { it.missingSince == null }.sortedBy { it.id }
        // FR-8.2 — rung 1 picks among Jellyfin's rows only; a stored `mb-` row is never taken over a Jellyfin row.
        val rows = raw.artists.values.filter { it.missingSince == null && !it.id.startsWith(SYNTHETIC) }

        // ── FR-1: the MusicBrainz artists the library names, and the artist each one is ──
        // FR-11.1 — each id keeps the artist's own MusicBrainz name and every name a credit prints for it, in library order.
        val printed = LinkedHashMap<String, MutableList<String>>()
        val own = HashMap<String, String>()
        val mbLibrary = HashMap<String, String?>()
        fun note(credits: List<MusicMbCredit>, libraryId: String?) = credits.forEach { c ->
            if (c.mbid !in printed) mbLibrary[c.mbid] = libraryId
            printed.getOrPut(c.mbid) { ArrayList() } += c.name
            if (c.artistName.isNotBlank() && c.mbid !in own) own[c.mbid] = c.artistName
        }
        liveAlbums.forEach { note(it.mbArtists, it.libraryId) }
        liveTracks.forEach { note(it.mbArtists, it.libraryId) }
        // FR-11.3 — MusicBrainz's name; with none stored yet, the printed name most of the credits share (a tie goes to the first seen).
        val mbNames = LinkedHashMap<String, String>()
        for ((mbid, names) in printed) mbNames[mbid] = own[mbid] ?: names.groupingBy { it }.eachCount().let { n -> names.maxByOrNull { n.getValue(it) }!! }

        val byName = rows.groupBy { key(it.name) }
        val order = compareByDescending<MusicArtist> { it.path != null }.thenBy { it.id }
        val taken = HashSet<String>()
        val chosen = LinkedHashMap<String, String>()
        // FR-11.2 — the names a row without the id may carry: the artist's own, its aliases (any stored row holding the id knows them), and every
        // printed name. A printed name finds a folder-backed row only: a credit-only row named by a members' text is the defect, not the person.
        // A credit stored before FR-11 has none of the first two kept, and reads as FR-1 did: its first printed name, any row.
        val aliases = HashMap<String, List<String>>()
        for (r in raw.artists.values) r.mbid?.let { aliases[it] = aliases[it].orEmpty() + r.aliases }
        fun candidates(mbid: String): List<MusicArtist> {
            val free = { r: MusicArtist -> (r.mbid == null || r.mbid == mbid) && r.id !in taken }
            val found = if (mbid in own) {
                val named = (listOf(own.getValue(mbid)) + aliases[mbid].orEmpty()).map { key(it) }.distinct().flatMap { byName[it].orEmpty() }
                val printedNames = printed.getValue(mbid).map { key(it) }.distinct().flatMap { byName[it].orEmpty() }.filter { it.path != null }
                named + printedNames
            } else byName[key(printed.getValue(mbid).first())].orEmpty()
            return found.distinct().filter(free).sortedWith(order)
        }
        // The row that already carries the id wins it first, so a second person of the same name cannot take it; for an id whose own name is
        // known (FR-11.2) it wins whatever its name is.
        for (mbid in printed.keys) {
            val carrying = if (mbid in own) rows.filter { it.mbid == mbid && it.id !in taken }.sortedWith(order) else candidates(mbid).filter { it.mbid == mbid }
            carrying.firstOrNull()?.let { chosen[mbid] = it.id; taken += it.id }
        }
        for (mbid in printed.keys.sorted()) if (mbid !in chosen) {
            chosen[mbid] = candidates(mbid).firstOrNull()?.also { taken += it.id }?.id ?: (SYNTHETIC + mbid)
        }
        chosenId = chosen
        synthetic = chosen.values.filterTo(LinkedHashSet()) { it.startsWith(SYNTHETIC) }

        val artists = HashMap<String, MusicArtist>(raw.artists)
        for ((mbid, id) in chosen) {
            val row = raw.artists[id]
            // FR-8.2 — a stored `mb-` row keeps its picture states, biography and `updatedAt`; one the last sync marked missing is made again.
            // FR-11.3 — and it is named by MusicBrainz, whatever name it was stored under.
            artists[id] = if (row == null) MusicArtist(
                id = id, libraryId = mbLibrary[mbid], name = mbNames.getValue(mbid), mbid = mbid, matchState = MusicMatch.MATCHED, imageState = MusicArt.NONE,
            ) else if (id.startsWith(SYNTHETIC)) row.copy(missingSince = null, name = mbNames.getValue(mbid))
            else if (row.mbid == null) row.copy(mbid = mbid, matchState = MusicMatch.MATCHED) else row
        }
        fun credit(list: List<MusicMbCredit>): List<MusicCredit> =
            list.mapNotNull { chosen[it.mbid] }.distinct().map { id -> MusicCredit(id, artists.getValue(id).name) }

        // ── FR-2: an album's and a song's artists ──
        val tracks = HashMap(raw.tracks)
        for (t in liveTracks) if (t.mbArtists.isNotEmpty()) credit(t.mbArtists).takeIf { it != t.artists }?.let { tracks[t.id] = t.copy(artists = it) }
        val liveByAlbum = liveTracks.groupBy { it.albumId }
        val albums = HashMap(raw.albums)
        for (a in liveAlbums) {
            val own = liveByAlbum[a.id].orEmpty()
            val credited = when {
                a.mbArtists.isNotEmpty() -> credit(a.mbArtists)
                // The 2026-12-10 amendment of 275: an album Jellyfin names no artist for takes the one every song credits
                // first — now read through each song's own credit. A stored single credit every song also leads with is
                // that same fallback (the scan leaves no mark), so it is read the same way.
                own.isNotEmpty() && (a.albumArtists.isEmpty() || a.albumArtists.size == 1 && own.all { it.artists.firstOrNull()?.artistId == a.albumArtists[0].artistId }) ->
                    own.map { tracks.getValue(it.id).artists.firstOrNull() }.let { firsts -> firsts.first()?.takeIf { f -> firsts.all { it?.artistId == f.artistId } }?.let { listOf(it) } ?: a.albumArtists }
                else -> a.albumArtists
            }
            if (credited != a.albumArtists) albums[a.id] = a.copy(albumArtists = credited)
        }

        // ── FR-3: a row that was credited on something and now is credited on nothing ──
        val before = HashMap<String, MutableList<Pair<Boolean, String>>>()   // artist id → (is an album, item id), albums first
        for (a in liveAlbums) a.albumArtists.map { it.artistId }.distinct().forEach { before.getOrPut(it) { ArrayList() } += true to a.id }
        for (t in liveTracks) t.artists.map { it.artistId }.distinct().forEach { before.getOrPut(it) { ArrayList() } += false to t.id }
        val after = HashSet<String>()
        for (a in liveAlbums) albums.getValue(a.id).albumArtists.forEach { after += it.artistId }
        for (t in liveTracks) tracks.getValue(t.id).artists.forEach { after += it.artistId }
        val gone = rows.filter { it.id in before && it.id !in after }.map { it.id }.toSet()

        // ── FR-4: the first person a retired id's songs and albums are now credited to (the one most of them lead with) ──
        val targets = LinkedHashMap<String, String>()
        for (id in gone) {
            val leads = before.getValue(id).mapNotNull { (isAlbum, item) ->
                if (isAlbum) albums.getValue(item).albumArtists.firstOrNull()?.artistId else tracks.getValue(item).artists.firstOrNull()?.artistId
            }.filter { it !in gone }
            leads.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key?.let { targets[id] = it }
        }
        retired = targets

        // ── FR-6: an artist tag on a retired row, as the same tag on each album and song it was credited on ──
        val jsTags = HashMap(raw.jsTags)
        for (id in gone) for (row in raw.jsTags[id].orEmpty().filter { it.kind == MusicJsTagRow.ARTIST }) for ((isAlbum, item) in before.getValue(id)) {
            val add = MusicJsTagRow(item, if (isAlbum) MusicJsTagRow.ALBUM else MusicJsTagRow.TRACK, row.tag, row.setAt)
            jsTags[item] = jsTags[item].orEmpty().let { held -> if (held.any { it.tag == add.tag }) held else held + add }
        }

        // ── FR-10: a tag on an `mb-` artist, as the same tag on each album and song credited to them (derived, never stored) ──
        val mbTags = synthetic.associateWith { id -> raw.jsTags[id].orEmpty().filter { it.kind == MusicJsTagRow.ARTIST } }.filterValues { it.isNotEmpty() }
        if (mbTags.isNotEmpty()) {
            fun derive(item: String, kind: String, credited: Collection<String>) {
                for (id in credited) for (row in mbTags[id].orEmpty()) {
                    val held = jsTags[item].orEmpty()
                    if (held.none { it.tag == row.tag }) jsTags[item] = (held + MusicJsTagRow(item, kind, row.tag, row.setAt)).sortedWith(compareBy({ it.setAt }, { it.tag }))
                }
            }
            for (a in liveAlbums) {
                val credited = albums.getValue(a.id).albumArtists.map { it.artistId }
                derive(a.id, MusicJsTagRow.ALBUM, credited)
                for (t in liveByAlbum[a.id].orEmpty()) derive(t.id, MusicJsTagRow.TRACK, credited)   // an album's credit covers all its songs
            }
            for (t in liveTracks) derive(t.id, MusicJsTagRow.TRACK, tracks.getValue(t.id).artists.map { it.artistId })
        }

        // A stored `mb-` row the view no longer makes is not an artist anywhere (FR-8.2); the next sync marks it missing.
        val unmade = artists.keys.filter { it.startsWith(SYNTHETIC) && it !in synthetic }
        snapshot = raw.copy(artists = artists - gone - unmade, albums = albums, tracks = tracks, jsTags = jsTags)
    }

    companion object {
        /** FR-1 — the id of an artist only MusicBrainz names. Not `mb:` (the song index's own key, MusicSongs.kt) so the two never meet. */
        const val SYNTHETIC = "mb-"

        private val FOLD: Map<Char, Char> = buildMap {
            for ((to, from) in listOf('a' to "àáâãäåāăą", 'c' to "çćč", 'd' to "ďđ", 'e' to "èéêëēėęě", 'g' to "ğ", 'i' to "ìíîïīįı", 'l' to "ł", 'n' to "ńňñ",
                'o' to "òóôõöøōő", 'r' to "ŕř", 's' to "śšş", 't' to "ťţ", 'u' to "ùúûüūůűų", 'y' to "ýÿ", 'z' to "źżž")) from.forEach { put(it, to) }
        }

        /** A name as FR-1 compares it: case, accents and a leading *The* ignored, only letters and digits kept. */
        fun key(name: String): String {
            val folded = name.trim().lowercase().map { FOLD[it] ?: it }.joinToString("")
            return folded.removePrefix("the ").filter { it.isLetterOrDigit() }
        }
    }
}
