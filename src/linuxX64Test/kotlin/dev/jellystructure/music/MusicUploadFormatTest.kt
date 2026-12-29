package dev.jellystructure.music

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.FfmpegRunner
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.media.SniffedImage
import dev.jellystructure.media.sniffImageSignature
import dev.jellystructure.model.MusicAlbum
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-11492 (phase 277 FR-277-U1) — an upload takes JPEG, PNG and WebP, and the file holds the format its name says:
 * `cover.jpg`, `folder.jpg` and `backdrop.jpg` a JPEG, `logo.png` a PNG. Pictures are made by ffmpeg in `setUp`; every name is invented.
 */
class MusicUploadFormatTest {
    private val dir = "/tmp/jellystructure-test-upload-format-${getpid()}"
    private val albumDir = "$dir/lib/Lead Singer/First Album"
    private val artistDir = "$dir/lib/Lead Singer"
    private lateinit var store: MusicStore
    private lateinit var svc: MusicMediaService

    private val artist = MusicArtist(id = "lead", libraryId = "l", name = "Lead Singer", path = artistDir)
    private val album = MusicAlbum(id = "first", libraryId = "l", title = "First Album", path = albumDir)

    private fun make(name: String, lavfi: String) {
        val rc = platform.posix.system("ffmpeg -y -hide_banner -v error -f lavfi -i '$lavfi' -frames:v 1 '$dir/fix/$name' 2>&1")
        assertEquals(0, rc, "could not make fixture $name")
    }
    private fun fixture(name: String) = FileIo.readBytes(Path("$dir/fix/$name"))
    private fun file(path: String) = FileIo.readBytes(Path(path))
    private val cover get() = "$albumDir/cover.jpg"

    @BeforeTest fun setUp() { runBlocking {
        platform.posix.system("rm -rf '$dir'")
        SystemFileSystem.createDirectories(Path("$dir/fix"))
        SystemFileSystem.createDirectories(Path(albumDir))
        // 45x33: odd on both sides, so a scaler that rounds to even shows
        make("pic.webp", "testsrc=s=45x33")
        make("pic.png", "testsrc=s=45x33")
        make("pic.jpg", "testsrc=s=45x33")
        make("logo.webp", "color=c=red@0.5:s=40x30,format=rgba")
        make("logo.png", "color=c=red@0.5:s=40x30,format=rgba")
        val config = ConfigStore("$dir/config.toml").also { it.load() }
        store = MusicStore(createDatabase("$dir/test.db"))
        store.replaceLibrary(MusicLibraryRows("l", listOf(artist), listOf(album), emptyList()))
        svc = MusicMediaService(store, ArtworkDownloader(TmdbClient(config), Screengrabber()), config, JellyfinClient(), FanartTvClient { "" }, null, null, DiscogsClient { "" }, null, dir)
    } }

    @AfterTest fun tearDown() {
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    @Test
    fun a_webp_and_a_png_upload_to_an_album_leave_a_jpeg_cover_at_the_sources_size() = runBlocking {
        for (name in listOf("pic.webp", "pic.png")) {
            assertTrue(svc.uploadAlbumCover("first", fixture(name)), name)
            assertEquals(SniffedImage.JPEG, sniffImageSignature(file(cover)), name)
            assertEquals(45 to 33, FfmpegRunner.probeImageSize(cover), name)
        }
    }

    @Test
    fun a_jpeg_upload_is_written_byte_for_byte() = runBlocking {
        val jpg = fixture("pic.jpg")
        assertTrue(svc.uploadAlbumCover("first", jpg))
        assertContentEquals(jpg, file(cover))
    }

    @Test
    fun a_webp_logo_becomes_a_png_with_its_alpha_kept() = runBlocking {
        assertTrue(svc.uploadArtistImage("lead", "logo", fixture("logo.webp")))
        val logo = "$artistDir/logo.png"
        assertEquals(SniffedImage.PNG, sniffImageSignature(file(logo)))
        assertEquals(40 to 30, FfmpegRunner.probeImageSize(logo))
        val raw = "$dir/fix/logo.rgba"
        assertTrue(FfmpegRunner.rawRgbaThumb(logo, raw, size = 1))
        val alpha = file(raw)[3].toInt() and 0xFF
        assertTrue(alpha in 100..160, "alpha was $alpha")
    }

    @Test
    fun a_png_logo_is_written_byte_for_byte_and_a_webp_backdrop_becomes_a_jpeg() = runBlocking {
        val png = fixture("logo.png")
        assertTrue(svc.uploadArtistImage("lead", "logo", png))
        assertContentEquals(png, file("$artistDir/logo.png"))
        assertTrue(svc.uploadArtistImage("lead", "background", fixture("pic.webp")))
        assertEquals(SniffedImage.JPEG, sniffImageSignature(file("$artistDir/backdrop.jpg")))
    }

    @Test
    fun a_gif_an_svg_and_a_truncated_webp_are_refused_and_the_cover_stays_as_it_was() = runBlocking {
        val jpg = fixture("pic.jpg")
        assertTrue(svc.uploadAlbumCover("first", jpg))
        val webp = fixture("pic.webp")
        val gif = "GIF89a".encodeToByteArray() + ByteArray(40)
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="8" height="8"><rect width="8" height="8"/></svg>""".encodeToByteArray()
        for ((what, bytes) in listOf("gif" to gif, "svg" to svg, "truncated webp" to webp.copyOf(20), "empty" to ByteArray(0))) {
            assertFalse(svc.uploadAlbumCover("first", bytes), what)
            assertContentEquals(jpg, file(cover), what)
        }
        // no half-written sibling is left behind
        assertEquals(listOf("cover.jpg", "cover.jpg.manual"), SystemFileSystem.list(Path(albumDir)).map { it.name }.sorted())
    }
}
