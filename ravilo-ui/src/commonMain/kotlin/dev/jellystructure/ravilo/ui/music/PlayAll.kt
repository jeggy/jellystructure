package dev.jellystructure.ravilo.ui.music

import dev.jellystructure.shared.tv.MusicSelection
import dev.jellystructure.shared.tv.MusicTrackItem
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/*
 * R388 (DEB-1300) — *Play all* / *Shuffle all* on a music list. One split control, the route resolves the selection
 * (`GET /tv/music/selection`), and the queue takes what comes back. This file is the part with no pixels: what each
 * surface asks for, what the queue is told it came from, and the press itself — so the unit tests hold all of it.
 */

/** What one surface sends the selection route (FR-R388-2); the amendment of 2026-10-22 holds the table. */
data class PlayAllRequest(
    val scope: String,
    val sort: String? = null,
    val genre: String? = null,
    val query: String? = null,
    val artist: String? = null,
) {
    /** FR-R388-7 — *Playing from …*. [libraryLabel] is *Your library*; [searchLabel] is *Search “{q}”*. */
    fun context(libraryLabel: String, searchLabel: String): MusicContext = when (scope) {
        "genre" -> MusicContext("genre", genre.orEmpty())
        "search" -> MusicContext("search", searchLabel)
        else -> MusicContext("library", libraryLabel)
    }
}

/** Listen's request: everything, in Recently added order (FR-R388-3). */
val LISTEN_PLAY_ALL = PlayAllRequest("library")

/**
 * The request for the Browse page as it stands, or null where the page has no pair (Genres' own list, Playlists,
 * Audiobooks). A query makes it a search whatever chip is behind it; the chip's sort goes on the wire as the browse
 * route takes it (`added` is the route's default); a genre has no sort pill, so it sends none.
 */
fun browsePlayAllRequest(chip: String, sorts: Map<String, String>, genre: String?, query: String): PlayAllRequest? = when {
    query.isNotBlank() -> PlayAllRequest("search", query = query)
    chip == "albums" && genre != null -> PlayAllRequest("genre", genre = genre)
    chip == "albums" -> PlayAllRequest("albums", sort = sorts["albums"] ?: "added")
    chip == "artists" -> PlayAllRequest("artists", sort = sorts["artists"] ?: "title")
    chip == "songs" -> PlayAllRequest("tracks", sort = sorts["songs"] ?: "added")
    else -> null
}

/**
 * DEB-3619 (FR-2) — what the artist page's *Play all ▾* plays. [NEWEST] is the main half; [OLDEST] and [MOST_PLAYED] are the
 * ▾ menu's two rows. The first two ask the selection route for the artist's release order; [MOST_PLAYED] plays the page's
 * `topTracks` locally. DEB-8599 (FR-1, D5) adds [SHUFFLE], the ▾ menu's last row: `topTracks`, shuffled as the *Shuffle* pill does.
 */
enum class ArtistPlayOrder(val sort: String?) { NEWEST("newest"), OLDEST("oldest"), MOST_PLAYED(null), SHUFFLE(null) }

/** The route's request for an artist in a release order (FR-4); [ArtistPlayOrder.MOST_PLAYED] and [ArtistPlayOrder.SHUFFLE] have none. */
fun artistPlayAllRequest(artistId: String, order: ArtistPlayOrder): PlayAllRequest? =
    order.sort?.let { PlayAllRequest("artist", sort = it, artist = artistId) }

/** Which half the viewer pressed — FR-R388-8's busy ring replaces that half's glyph. */
enum class PlayAllHalf { PLAY, SHUFFLE }

/** The capped toast's numbers in the locale's grouping (FR-R388-6): `1,000` in English, `1.000` in Danish and Faroese. */
fun groupedCount(n: Int, lang: String): String {
    val sep = if (lang == "en") "," else "."
    val digits = n.toString().removePrefix("-")
    val grouped = digits.reversed().chunked(3).joinToString(sep).reversed()
    return if (n < 0) "-$grouped" else grouped
}

/**
 * The press (FR-R388-5, -6, -8). One request in flight at a time: a press while [busy] is ignored. *Shuffle all* starts
 * on a random song and turns the queue's shuffle on; *Play all* starts at the first with it off. A failure, an empty
 * answer and no connection are one outcome — [onFailure] — and the queue is left as it was.
 */
class PlayAll(
    private val fetch: suspend (PlayAllRequest, Boolean) -> MusicSelection,
    private val play: (List<MusicTrackItem>, Int, MusicContext, Boolean) -> Unit = { tracks, index, context, shuffle -> MusicPlayback.playQueue(tracks, index, context, shuffle) },
    private val pick: (Int) -> Int = { size -> (0 until size).random() },
) {
    constructor(api: TvApiClient) : this({ request, shuffle -> api.musicSelection(request.scope, request.sort, request.genre, request.query, shuffle, request.artist) })

    private val _busy = MutableStateFlow<PlayAllHalf?>(null)
    val busy: StateFlow<PlayAllHalf?> = _busy

    /**
     * DEB-3619 (FR-2, FR-5) — the artist page's press. [ArtistPlayOrder.MOST_PLAYED] plays [topTracks] from the first with no
     * request and is never busy; [ArtistPlayOrder.SHUFFLE] plays them shuffled from a random song (DEB-8599, D5); the other two are
     * R388's press on the main half, whichever row was picked.
     */
    suspend fun runArtist(
        order: ArtistPlayOrder,
        artistId: String,
        context: MusicContext,
        topTracks: List<MusicTrackItem>,
        onFailure: () -> Unit,
        onCapped: (shown: Int, total: Int) -> Unit,
    ): Boolean {
        val request = artistPlayAllRequest(artistId, order)
        if (request == null) {
            playArtistSet(order, topTracks, context)
            return true
        }
        return run(request, PlayAllHalf.PLAY, context, onFailure, onCapped)
    }

    /**
     * DEB-8599 (FR-2, FR-3) — the songs a row plays, for the *choose songs* popup: the same request the row makes (no busy mark, no
     * toast: the popup shows the wait and the caller says the failure). A local row answers at once with [topTracks]. Null on a
     * failure, an empty answer and no connection, as [run] counts them.
     */
    suspend fun artistSet(order: ArtistPlayOrder, artistId: String, topTracks: List<MusicTrackItem>): MusicSelection? {
        val request = artistPlayAllRequest(artistId, order) ?: return MusicSelection(topTracks, topTracks.size, false)
        val answer = try { fetch(request, false) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        return answer?.takeIf { it.tracks.isNotEmpty() }
    }

    /** DEB-8599 (FR-6) — plays [songs] as the row's own press does: queue replaced, from the first song, or from a random one with shuffle on for a shuffle row. */
    fun playArtistSet(order: ArtistPlayOrder, songs: List<MusicTrackItem>, context: MusicContext) {
        if (songs.isEmpty()) return
        if (order == ArtistPlayOrder.SHUFFLE) play(songs, pick(songs.size), context, true) else play(songs, 0, context, false)
    }

    /** True when the press was taken; false when one was already in flight. */
    suspend fun run(
        request: PlayAllRequest,
        half: PlayAllHalf,
        context: MusicContext,
        onFailure: () -> Unit,
        onCapped: (shown: Int, total: Int) -> Unit,
    ): Boolean {
        if (!_busy.compareAndSet(null, half)) return false
        try {
            val shuffle = half == PlayAllHalf.SHUFFLE
            val answer = try { fetch(request, shuffle) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (answer == null || answer.tracks.isEmpty()) { onFailure(); return true }
            play(answer.tracks, if (shuffle) pick(answer.tracks.size) else 0, context, shuffle)
            if (answer.capped) onCapped(answer.tracks.size, answer.total)
        } finally {
            _busy.value = null
        }
        return true
    }
}
