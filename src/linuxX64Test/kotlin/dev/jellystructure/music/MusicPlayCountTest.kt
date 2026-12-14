package dev.jellystructure.music

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.music.EditionsFixture.HL
import dev.jellystructure.music.EditionsFixture.LIB
import dev.jellystructure.shared.tv.MusicAlbumCard
import dev.jellystructure.shared.tv.MusicArtistCard
import dev.jellystructure.shared.tv.MusicTrackItem
import io.ktor.http.ContentType
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * DEB-8542 (FR-1, FR-2, FR-3, Wire; acceptance 1 of a-song-shows-how-often-you-played-it) — the viewer's own play counts
 * on song items and on album and artist cards, and *Most played* sorting by the same numbers.
 *
 * Harbour Lights has two albums. *Tide One* holds "Shore Song" (320 kbps) and "Low Water"; *Tide Two* holds a second
 * copy of "Shore Song" (256 kbps) and "High Water". The viewer played the first copy twice, the second three times and
 * "Low Water" once. Three more artists have one unplayed album each, their ids in the reverse of their A–Z order.
 */
class MusicPlayCountTest {
    private val base = "/tmp/jellystructure-test-play-count-${getpid()}"
    private lateinit var store: MusicStore
    private lateinit var config: ConfigStore
    private lateinit var svc: MusicTvService
    private val viewer = DeviceData("d", "tok", "u1", "viewer", "", isAdmin = false, allowedLibraries = null, kind = "phone")

    @BeforeTest fun setUp() { runBlocking {
        listOf("$base.db", "$base.db-wal", "$base.db-shm").forEach { runCatching { platform.posix.remove(it) } }
        store = MusicStore(createDatabase("$base.db"))
        fun track(id: String, albumId: String, pos: Int, title: String, rec: String, bitrate: Int, credit: MusicCredit = HL) =
            EditionsFixture.track(id, albumId, pos, title, rec, bitrate = bitrate, credit = credit)
        val zeroes = listOf("m" to "Mid Band", "z" to "Alpha Band", "a" to "Zeta Band")
        val artists = listOf(MusicArtist(id = "hl", libraryId = LIB, name = "Harbour Lights", path = "/m/hl")) +
            zeroes.map { (id, name) -> MusicArtist(id = "ar-$id", libraryId = LIB, name = name, path = "/m/$id") }
        val albums = listOf(
            EditionsFixture.album("t1", "Tide One", 2001), EditionsFixture.album("t2", "Tide Two", 2002),
        ) + zeroes.map { (id, name) -> EditionsFixture.album("al-$id", name.replace("Band", "Album"), 2003, credit = MusicCredit("ar-$id", name), mb = null) }
        val tracks = listOf(
            track("t1-1", "t1", 1, "Shore Song", "r-shore", 320_000), track("t1-2", "t1", 2, "Low Water", "r-low", 320_000),
            track("t2-1", "t2", 1, "Shore Song", "r-shore", 256_000), track("t2-2", "t2", 2, "High Water", "r-high", 320_000),
        ) + zeroes.map { (id, name) -> track("z-$id", "al-$id", 1, "Quiet $id", "r-$id", 320_000, MusicCredit("ar-$id", name)) }
        store.replaceLibrary(MusicLibraryRows(LIB, artists, albums, tracks))
        config = ConfigStore("$base.toml").also { it.load() }
        svc = MusicTvService(store, { null }, JellyfinClient(), config)
    } }

    @AfterTest fun tearDown() { listOf("$base.db", "$base.db-wal", "$base.db-shm", "$base.toml").forEach { runCatching { platform.posix.remove(it) } } }

    /** A Jellyfin that answers the viewer's played list with the counts above. */
    private fun <T> withPlays(block: suspend () -> T): T = runBlocking {
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/Users/{id}") { call.respondText("""{"Id":"u1","Name":"viewer"}""", ContentType.Application.Json) }
                get("/Items") {
                    val body = when (call.request.queryParameters["Filters"]) {
                        "IsPlayed" -> """{"Items":[{"Id":"t1-1","UserData":{"PlayCount":2,"Played":true}},{"Id":"t2-1","UserData":{"PlayCount":3,"Played":true}},{"Id":"t1-2","UserData":{"PlayCount":1,"Played":true}}]}"""
                        else -> """{"Items":[]}"""
                    }
                    call.respondText(body, ContentType.Application.Json)
                }
            }
        }.start(wait = false)
        val port = server.engine.resolvedConnectors().first().port
        config.update(config.current.copy(apiKeys = config.current.apiKeys.copy(jellyfinUrl = "http://127.0.0.1:$port", jellyfinToken = "server")))
        try { block() } finally { server.stop(100, 500) }
    }

    private fun List<MusicAlbumCard>.plays() = associate { it.id to it.playCount }
    private fun List<MusicArtistCard>.plays() = associate { it.id to it.playCount }

    @Test
    fun a_song_has_the_same_count_on_every_list_whichever_copy_the_list_holds() = withPlays {
        // Browse ▸ Songs folds to the better file: 2 + 3 plays of "Shore Song".
        val browse = svc.browse(viewer, "tracks", null, 0, null).tracks
        assertEquals(5, browse.single { it.title == "Shore Song" }.playCount)
        assertEquals(1, browse.single { it.title == "Low Water" }.playCount)
        assertEquals(0, browse.single { it.title == "High Water" }.playCount)
        // Both albums' pages: each holds its own copy and shows the song's number.
        assertEquals(mapOf("t1-1" to 5, "t1-2" to 1), svc.album(viewer, "t1")!!.tracks.associate { it.id to it.playCount })
        assertEquals(mapOf("t2-1" to 5, "t2-2" to 0), svc.album(viewer, "t2")!!.tracks.associate { it.id to it.playCount })
        assertEquals(5, svc.search(viewer, "shore").songs.single().playCount)
    }

    @Test
    fun an_album_is_the_sum_of_its_tracklist_and_an_artist_the_sum_of_their_folded_songs() = withPlays {
        val albums = svc.browse(viewer, "albums", "added", 0, null).albums
        val t1 = svc.album(viewer, "t1")!!.tracks.sumOf { it.playCount!! }
        val t2 = svc.album(viewer, "t2")!!.tracks.sumOf { it.playCount!! }
        assertEquals(6, t1); assertEquals(5, t2)
        assertEquals(t1, albums.single { it.id == "t1" }.playCount)
        assertEquals(t2, albums.single { it.id == "t2" }.playCount)
        // Shore Song once (5) + Low Water (1) + High Water (0), not the 10 the two tracklists add up to.
        assertEquals(6, svc.browse(viewer, "artists", "added", 0, null).artists.single { it.id == "hl" }.playCount)
    }

    @Test
    fun most_played_sorts_by_the_numbers_the_cards_carry_and_breaks_ties_a_to_z() = withPlays {
        val albums = svc.browse(viewer, "albums", "played", 0, null).albums
        // 6 and 5 lead; the three unplayed albums follow A–Z by title (their ids run the other way).
        assertEquals(listOf("t1", "t2", "al-z", "al-m", "al-a"), albums.map { it.id })
        assertEquals(listOf(6, 5, 0, 0, 0), albums.map { it.playCount })
        val artists = svc.browse(viewer, "artists", "played", 0, null).artists
        assertEquals(listOf("hl", "ar-z", "ar-m", "ar-a"), artists.map { it.id })
        assertEquals(listOf(6, 0, 0, 0), artists.map { it.playCount })
        assertEquals(listOf("Shore Song", "Low Water"), svc.browse(viewer, "tracks", "played", 0, null).tracks.take(2).map { it.title })
    }

    @Test
    fun the_cards_carry_their_counts_in_every_sort_and_only_in_browse() = withPlays {
        for (sort in listOf(null, "added", "title", "year", "played")) {
            assertNotNull(svc.browse(viewer, "albums", sort, 0, null).albums.first().playCount, "albums, sort $sort")
            assertNotNull(svc.browse(viewer, "artists", sort, 0, null).artists.first().playCount, "artists, sort $sort")
        }
        assertNull(svc.album(viewer, "t1")!!.album.playCount)
        assertNull(svc.artist(viewer, "hl", null)!!.artist.playCount)
        assertNull(svc.home(viewer).rows.flatMap { it.albums }.first().playCount)
        // …while every track item in an answer built with the viewer's numbers has one.
        assertEquals(setOf(5, 1, 0), svc.artist(viewer, "hl", null)!!.topTracks.map { it.playCount }.toSet())
    }

    @Test
    fun a_viewer_with_no_plays_gets_zero_never_null() = runBlocking<Unit> {
        // No Jellyfin to ask: the viewer's numbers are empty, and an empty list of plays is 0, not unknown.
        assertEquals(listOf(0, 0, 0), svc.browse(viewer, "tracks", null, 0, null).tracks.filter { it.id.startsWith("z-") }.map { it.playCount })
        assertEquals(setOf(0), svc.browse(viewer, "albums", "played", 0, null).albums.plays().values.toSet())
        assertEquals(setOf(0), svc.browse(viewer, "artists", "played", 0, null).artists.plays().values.toSet())
    }

    @Test
    fun an_answer_without_the_field_still_decodes_as_null() {
        val json = Json { ignoreUnknownKeys = true }
        assertNull(json.decodeFromString<MusicTrackItem>("""{"id":"x","title":"Song"}""").playCount)
        assertNull(json.decodeFromString<MusicAlbumCard>("""{"id":"x","title":"Album"}""").playCount)
        assertNull(json.decodeFromString<MusicArtistCard>("""{"id":"x","name":"Artist"}""").playCount)
        assertEquals(7, json.decodeFromString<MusicTrackItem>("""{"id":"x","title":"Song","play_count":7}""").playCount)
    }
}
