package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.ArtworkFetch
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicArt
import dev.jellystructure.model.MusicArtCandidate
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.model.MusicCredit
import dev.jellystructure.model.MusicMatch
import dev.jellystructure.model.MusicMbCredit
import dev.jellystructure.model.MusicTrack
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11030 (`one-person-is-one-artist` FR-8, FR-9) — a MusicBrainz-only (`mb-`) artist is stored, keeps its pictures in the
 * data folder, and gets a picture and a biography from `fetch_music_artwork`. Fake downloads and a fake fanart.tv / MusicBrainz:
 * no network. Every name below is invented.
 */
class MusicBrainzOnlyArtistArtworkTest {
    private val dir = "/tmp/jellystructure-test-mb-only-artist-${getpid()}"
    private lateinit var store: MusicStore
    private lateinit var config: ConfigStore
    private val downloads = mutableListOf<String>()
    private val mbAsked = mutableListOf<String>()
    private var mbAnswers = true

    private fun jf(id: String, name: String) = MusicCredit(id, name)
    private fun mb(id: String, name: String) = MusicMbCredit(id, name, "")

    // Lead sings a duo album with Dee (no Jellyfin row of her own: `mb-m-dee`) and guests on Gus's song (`mb-m-gus`).
    private val lead = MusicArtist(id = "lead", libraryId = "l", name = "Lead Singer", path = "$dir/lib/Lead Singer", mbid = "m-lead", matchState = MusicMatch.MATCHED, bioFetchedAt = 1)
    private val duo = MusicAlbum(id = "duo", libraryId = "l", title = "Duo", albumArtists = listOf(jf("joined", "Lead Singer & Dee Marsh")),
        mbArtists = listOf(mb("m-lead", "Lead Singer"), mb("m-dee", "Dee Marsh")))
    private val joined = MusicArtist(id = "joined", libraryId = "l", name = "Lead Singer & Dee Marsh")
    private val song = MusicTrack(id = "t1", albumId = "duo", libraryId = "l", title = "One", position = 1, artists = listOf(jf("joined", "Lead Singer & Dee Marsh")),
        mbArtists = listOf(mb("m-lead", "Lead Singer"), mb("m-dee", "Dee Marsh")))
    // a song of Lead's own album with a guest: the guest leads nothing and owns no album
    private val solo = MusicAlbum(id = "solo", libraryId = "l", title = "Solo", albumArtists = listOf(jf("lead", "Lead Singer")), mbArtists = listOf(mb("m-lead", "Lead Singer")))
    private val guestSong = MusicTrack(id = "t2", albumId = "solo", libraryId = "l", title = "Two", position = 1, artists = listOf(jf("lead", "Lead Singer")),
        mbArtists = listOf(mb("m-lead", "Lead Singer"), mb("m-gus", "Gus Reed")))

    private fun service(fanart: FanartTvClient): MusicMediaService {
        val brainz = object : MusicBrainzClient(config) {
            override suspend fun artist(mbid: String): MbArtist? {
                mbAsked += mbid
                return if (mbAnswers) MbArtist(id = mbid, name = mbid, type = "Person", relations = listOf(MbRelation(type = "image", url = MbUrl("https://commons.test/File:$mbid.jpg")))) else null
            }
        }
        val svc = MusicMediaService(store, ArtworkDownloader(TmdbClient(config), Screengrabber()), config, JellyfinClient(), fanart, null, null, DiscogsClient { "" }, brainz, dir)
        svc.fetchCover = { url, dest -> downloads += "$url -> $dest"; FileIo.writeText(Path(dest), "image:$url"); ArtworkFetch.OK }
        svc.commonsPicture = { null }
        return svc
    }

    private fun fanart(withBackdrop: Boolean = true) = object : FanartTvClient({ "key" }) {
        override suspend fun artist(artistMbid: String) = Artist(
            thumbs = listOf(MusicArtCandidate("thumb", "https://fanart.test/$artistMbid/thumb.jpg", source = "fanart.tv")),
            backgrounds = if (withBackdrop) listOf(MusicArtCandidate("background", "https://fanart.test/$artistMbid/bg.jpg", source = "fanart.tv")) else emptyList(),
            logos = if (withBackdrop) listOf(MusicArtCandidate("logo", "https://fanart.test/$artistMbid/logo.png", source = "fanart.tv")) else emptyList(),
            albums = emptyMap(),
        )
    }

    private val folderOf = { id: String -> "$dir/music-artists/mb-$id" }

    @BeforeTest fun setUp() { runBlocking {
        platform.posix.system("rm -rf '$dir'")
        SystemFileSystem.createDirectories(Path("$dir/lib/Lead Singer"))
        config = ConfigStore("$dir/config.toml").also { it.load() }
        store = MusicStore(createDatabase("$dir/test.db"))
        store.replaceLibrary(MusicLibraryRows("l", listOf(lead, joined), listOf(duo, solo), listOf(song, guestSong)))
    } }

    @AfterTest fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun row(id: String) = store.snapshot().artists.getValue(id)

    @Test
    fun an_mb_artists_pictures_are_under_the_data_folder_and_a_jellyfin_artists_stay_in_its_folder() = runBlocking {
        val svc = service(fanart())
        store.syncMusicBrainzArtists(10)
        assertEquals("${folderOf("m-dee")}/folder.jpg", svc.artistImagePath(row("mb-m-dee"), "thumb"))
        assertEquals("${folderOf("m-dee")}/backdrop.jpg", svc.artistImagePath(row("mb-m-dee"), "background"))
        assertEquals("${folderOf("m-dee")}/logo.png", svc.artistImagePath(row("mb-m-dee"), "logo"))
        assertEquals("$dir/lib/Lead Singer/folder.jpg", svc.artistImagePath(row("lead"), "thumb"))
        // no data folder known: nowhere to put it, as for a folderless Jellyfin row
        assertNull(MusicMediaService(store, ArtworkDownloader(TmdbClient(config), Screengrabber()), config, JellyfinClient(), FanartTvClient { "" }).artistImagePath(row("mb-m-dee"), "thumb"))
    }

    @Test
    fun fetch_artwork_downloads_a_thumb_into_the_data_folder_and_sets_the_image_state() = runBlocking {
        val svc = service(fanart())
        svc.fetchArtwork(scopeAll = false)
        val dee = row("mb-m-dee")
        assertEquals(MusicArt.FILE, dee.imageState)
        assertEquals("fanart.tv", dee.imageSource)
        assertTrue("https://fanart.test/m-dee/thumb.jpg -> ${folderOf("m-dee")}/folder.jpg" in downloads)
        assertEquals("${folderOf("m-dee")}/folder.jpg", svc.existingArtistImage(dee, "thumb"))
        // MusicBrainz was read once for the links the row never had
        assertEquals(listOf("m-dee", "m-gus"), mbAsked.sorted())
        assertEquals("https://commons.test/File:m-dee.jpg", dee.urls["image"])
    }

    @Test
    fun a_guest_gets_no_backdrop_and_no_logo_and_a_listed_artist_does() = runBlocking {
        val svc = service(fanart())
        svc.fetchArtwork(scopeAll = false)
        // Dee has an album of her own (the duo) and so is in the Artists list; Gus only guests on a song
        val dee = row("mb-m-dee"); val gus = row("mb-m-gus")
        assertEquals(MusicArt.FILE, dee.backdropState); assertEquals(MusicArt.FILE, dee.logoState)
        assertEquals(MusicArt.FILE, gus.imageState)
        assertEquals(MusicArt.NONE, gus.backdropState); assertEquals(MusicArt.NONE, gus.logoState)
        assertTrue(downloads.none { "m-gus/bg.jpg" in it || "m-gus/logo.png" in it })
        assertTrue(downloads.any { "m-dee/bg.jpg -> ${folderOf("m-dee")}/backdrop.jpg" in it })
    }

    @Test
    fun an_mb_artist_is_not_counted_as_missing_work_and_the_scan_counts_do_not_move() = runBlocking {
        val before = store.health()
        val triageBefore = MusicTriage.Music(store.snapshot(), emptySet()).count("music_no_picture")
        service(FanartTvClient { "" }).fetchArtwork(scopeAll = false)   // no key: no picture, rows still stored
        assertEquals(MusicArt.NONE, row("mb-m-dee").imageState)
        assertEquals(before.artistImagesMissing, store.health().artistImagesMissing)
        assertEquals(before.artists, store.health().artists)
        assertEquals(triageBefore, MusicTriage.Music(store.snapshot(), emptySet()).count("music_no_picture"))
        assertTrue(store.snapshot().artists.values.filter { it.id.startsWith("mb-") }.none { it.path != null })
    }

    @Test
    fun musicbrainz_that_does_not_answer_leaves_the_biography_to_the_next_run() = runBlocking {
        mbAnswers = false
        val svc = service(FanartTvClient { "" })
        svc.fetchArtwork(scopeAll = false)
        assertNull(row("mb-m-dee").bioFetchedAt)
        mbAnswers = true
        svc.fetchArtwork(scopeAll = false)
        assertNotNull(row("mb-m-dee").bioFetchedAt)
        assertFalse(row("mb-m-dee").urls.isEmpty())
    }

    @Test
    fun an_upload_for_an_mb_artist_writes_to_the_data_folder_and_the_row_follows() = runBlocking {
        val svc = service(FanartTvClient { "" })
        store.syncMusicBrainzArtists(10)
        // FR-277-U1: folder.jpg holds a JPEG, so this takes a real picture (a bare signature cannot be converted)
        val jpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0, 0, 0)
        assertTrue(svc.uploadArtistImage("mb-m-gus", "thumb", jpg))
        assertTrue(SystemFileSystem.exists(Path("${folderOf("m-gus")}/folder.jpg")))
        assertEquals(MusicArt.FILE, row("mb-m-gus").imageState)
        assertEquals("upload", row("mb-m-gus").imageSource)
    }
}
