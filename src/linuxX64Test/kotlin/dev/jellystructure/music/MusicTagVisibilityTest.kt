package dev.jellystructure.music

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.model.MusicTrack
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-7166 (FR-6, Acceptance 6) — Ravilo decides each song as Jellyfin does (its own, its album's and its folder artist's tags), and
 * shows an album or an artist when it holds a playable song, holding only those. The stand-in library is the spec's:
 * `ArtistA/AlbumA`, `ArtistA/AlbumB` and `ArtistB/AlbumC`, laid out the way Lidarr lays music out.
 */
class MusicTagVisibilityTest {
    private val base = "/tmp/jellystructure-test-musictags-${getpid()}"
    private lateinit var store: MusicStore
    private lateinit var svc: MusicTvService

    private val artistA = MusicCredit("artistA", "Artist A")
    private val artistB = MusicCredit("artistB", "Artist B")

    private fun device(allowedTags: Set<String> = emptySet(), blockedTags: Set<String> = emptySet()) =
        DeviceData("d", "tok", "u1", "viewer", "", isAdmin = false, allowedTags = allowedTags, blockedTags = blockedTags, kind = "phone")

    private val allowed = device(allowedTags = setOf("paid"))
    private val blocked = device(blockedTags = setOf("paid"))
    private val open = device()

    private suspend fun tag(id: String, kind: String, tag: String = "paid") =
        store.addJsTags(MusicJsTagWriter.ADMIN, listOf(MusicJsTagRow(id, kind, tag, 1)))

    @BeforeTest fun setUp() = runBlocking {
        runCatching { platform.posix.remove("$base.db") }
        store = MusicStore(createDatabase("$base.db"))
        fun album(id: String, folder: String, by: MusicCredit) = MusicAlbum(id = id, libraryId = "lib", title = id, path = "/m/$folder/$id", albumArtists = listOf(by), trackCount = 2)
        fun song(album: String, n: Int, by: MusicCredit) = MusicTrack(id = "$album-s$n", albumId = album, libraryId = "lib", title = "Song $album $n", position = n, artists = listOf(by))
        store.replaceLibrary(MusicLibraryRows("lib",
            listOf(MusicArtist(id = "artistA", libraryId = "lib", name = "Artist A", path = "/m/ArtistA"), MusicArtist(id = "artistB", libraryId = "lib", name = "Artist B", path = "/m/ArtistB")),
            listOf(album("AlbumA", "ArtistA", artistA), album("AlbumB", "ArtistA", artistA), album("AlbumC", "ArtistB", artistB)),
            listOf(song("AlbumA", 1, artistA), song("AlbumA", 2, artistA), song("AlbumB", 1, artistA), song("AlbumB", 2, artistA), song("AlbumC", 1, artistB), song("AlbumC", 2, artistB))))
        svc = MusicTvService(store, { null }, JellyfinClient(), ConfigStore("$base.toml").also { it.load() })
    }

    @AfterTest fun tearDown() { listOf("$base.db", "$base.toml").forEach { runCatching { platform.posix.remove(it) } } }

    private suspend fun albums(d: DeviceData) = svc.browse(d, "albums", "title", 0, null).albums.map { it.id }
    private suspend fun artists(d: DeviceData) = svc.browse(d, "artists", "title", 0, null).artists.map { it.id }
    private suspend fun songs(d: DeviceData) = svc.browse(d, "tracks", "title", 0, null).tracks.map { it.id }.sorted()

    @Test
    fun a_tagged_song_shows_inside_its_album_and_under_its_artist_and_nothing_else() = runBlocking {
        tag("AlbumA-s1", MusicJsTagRow.TRACK)
        assertEquals(listOf("AlbumA"), albums(allowed))
        assertEquals(listOf("artistA"), artists(allowed))
        assertEquals(listOf("AlbumA-s1"), songs(allowed))
        val page = svc.album(allowed, "AlbumA")!!
        assertEquals(listOf("AlbumA-s1"), page.tracks.map { it.id })
        assertEquals(1, page.album.trackCount)
        assertNull(svc.album(allowed, "AlbumB")); assertNull(svc.album(allowed, "AlbumC"))
        val artist = svc.artist(allowed, "artistA", null)!!
        assertEquals(listOf("AlbumA"), artist.groups.flatMap { g -> g.albums.map { it.id } })
        assertEquals(listOf("AlbumA-s1"), artist.topTracks.map { it.id })
        assertEquals(1, artist.artist.trackCount); assertEquals(1, artist.artist.albumCount)
        assertNull(svc.artist(allowed, "artistB", null))
        // search, every surface
        assertEquals(listOf("AlbumA-s1"), svc.search(allowed, "song").songs.map { it.id })
        assertTrue(svc.search(allowed, "albumb").albums.isEmpty()); assertTrue(svc.search(allowed, "artist b").artists.isEmpty())
        assertEquals(listOf("AlbumA"), svc.search(allowed, "albuma").albums.map { it.id })
        val home = svc.home(allowed)
        assertEquals(listOf("AlbumA"), home.rows.first { it.key == "recent" }.albums.map { it.id })
        assertEquals(listOf("AlbumA-s1"), svc.selection(allowed, "library", null, null, null, false)!!.tracks.map { it.id })
        assertEquals(listOf("AlbumA-s1"), svc.selection(allowed, "artist", "newest", null, null, false, artist = "artistA")!!.tracks.map { it.id })
        // the play and favourite routes' check, lyrics, copies
        assertTrue(svc.visible(allowed, "AlbumA-s1")); assertFalse(svc.visible(allowed, "AlbumA-s2")); assertTrue(svc.visible(allowed, "AlbumA"))
        assertNull(svc.track(allowed, "AlbumA-s2")); assertNull(svc.copies(allowed, "AlbumA-s2")); assertNull(svc.lyrics(allowed, "AlbumA-s2"))
    }

    @Test
    fun a_tagged_album_brings_all_its_songs_and_its_artist_holding_that_album() = runBlocking {
        tag("AlbumB", MusicJsTagRow.ALBUM)
        assertEquals(listOf("AlbumB"), albums(allowed))
        assertEquals(listOf("artistA"), artists(allowed))
        assertEquals(listOf("AlbumB-s1", "AlbumB-s2"), songs(allowed))
        assertEquals(2, svc.album(allowed, "AlbumB")!!.album.trackCount)
        assertEquals(listOf("AlbumB"), svc.artist(allowed, "artistA", null)!!.groups.flatMap { g -> g.albums.map { it.id } })
        assertNull(svc.album(allowed, "AlbumA"))
    }

    @Test
    fun a_tagged_artist_brings_everything_in_their_folder() = runBlocking {
        tag("artistB", "artist")
        assertEquals(listOf("AlbumC"), albums(allowed))
        assertEquals(listOf("artistB"), artists(allowed))
        assertEquals(listOf("AlbumC-s1", "AlbumC-s2"), songs(allowed))
        assertEquals(listOf("AlbumC"), svc.artist(allowed, "artistB", null)!!.groups.flatMap { g -> g.albums.map { it.id } })
        assertNull(svc.artist(allowed, "artistA", null))
    }

    @Test
    fun a_blocked_list_loses_the_tagged_song_and_keeps_its_album_and_an_album_whose_every_song_is_blocked_disappears() = runBlocking {
        tag("AlbumA-s1", MusicJsTagRow.TRACK)
        assertEquals(listOf("AlbumA", "AlbumB", "AlbumC"), albums(blocked))
        assertEquals(listOf("AlbumA-s2"), svc.album(blocked, "AlbumA")!!.tracks.map { it.id })
        assertFalse("AlbumA-s1" in songs(blocked)); assertFalse(svc.visible(blocked, "AlbumA-s1"))
        tag("AlbumA", MusicJsTagRow.ALBUM)
        assertEquals(listOf("AlbumB", "AlbumC"), albums(blocked))
        assertNull(svc.album(blocked, "AlbumA"))
        assertEquals(listOf("artistA", "artistB"), artists(blocked))   // ArtistA still holds AlbumB
        tag("artistA", "artist")
        assertEquals(listOf("artistB"), artists(blocked))
    }

    @Test
    fun a_song_blocked_and_allowed_at_once_is_blocked_and_a_device_with_no_lists_sees_everything() = runBlocking {
        tag("AlbumA-s1", MusicJsTagRow.TRACK)
        val both = device(allowedTags = setOf("paid"), blockedTags = setOf("paid"))
        assertTrue(albums(both).isEmpty())
        assertEquals(listOf("AlbumA", "AlbumB", "AlbumC"), albums(open))
        assertEquals(listOf("artistA", "artistB"), artists(open))
        assertEquals(6, svc.browse(open, "tracks", null, 0, null).total)
        assertEquals(2, svc.album(open, "AlbumA")!!.tracks.size)
    }

    @Test
    fun a_tag_change_shows_on_the_next_read_and_an_untagged_library_gives_an_allowed_list_no_music() = runBlocking {
        assertTrue(albums(allowed).isEmpty()); assertTrue(svc.home(allowed).rows.isEmpty())
        tag("AlbumA-s2", MusicJsTagRow.TRACK)
        assertEquals(listOf("AlbumA-s2"), songs(allowed))
        store.removeJsTags(MusicJsTagWriter.ADMIN, listOf("AlbumA-s2" to "paid"))
        assertTrue(songs(allowed).isEmpty())
    }

    @Test
    fun a_viewer_who_can_play_a_tagged_song_is_not_refused_a_playlist_write_as_if_they_had_no_music() = runBlocking {
        tag("AlbumA-s1", MusicJsTagRow.TRACK)
        // No Jellyfin configured: the write gets as far as Jellyfin (FAILED); a viewer with no song at all is refused earlier (NOT_FOUND).
        assertEquals(PlaylistRefusal.FAILED, (svc.createPlaylist(allowed, "Mine", listOf("AlbumA-s1")) as PlaylistWrite.Refused).why)
        assertEquals(PlaylistRefusal.NOT_FOUND, (svc.createPlaylist(device(allowedTags = setOf("none")), "Mine", emptyList()) as PlaylistWrite.Refused).why)
    }

    @Test
    fun a_song_a_tag_on_its_album_or_artist_reaches_is_read_as_jellyfin_reads_it() = runBlocking {
        tag("AlbumA", MusicJsTagRow.ALBUM); tag("artistB", "artist", "other")
        val snap = store.snapshot()
        assertEquals(listOf("paid"), snap.tagsOfTrack(snap.tracks.getValue("AlbumA-s1")))
        assertEquals(listOf("other"), snap.tagsOfTrack(snap.tracks.getValue("AlbumC-s2")))
        assertTrue(snap.tagsOfTrack(snap.tracks.getValue("AlbumB-s1")).isEmpty())
    }
}
