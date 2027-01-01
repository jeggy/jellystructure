package dev.jellystructure.music

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.model.MediaExtra
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.MusicArtist
import dev.jellystructure.music.EditionsFixture.LIB
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-11677 (DEB-11501, a-title-shows-its-extras FR-6, FR-8) — the artist's *Videos* row carries each concert's extra count, so the phone and the
 * desktop can draw *+ n extras ›* before the concert is opened. The count is the length of the list `MovieDetail.extras` sends for the same title;
 * the rows `videos` returns are already the viewer's visible ones (FR-3). The names are invented.
 */
class MusicVideoExtraCountTest {
    private val base = "/tmp/jellystructure-test-video-extra-count-${getpid()}"
    private lateinit var svc: MusicTvService
    private val open = DeviceData("d", "tok", "u1", "viewer", "", isAdmin = false, kind = "phone")

    private fun concert(id: String, title: String, artist: String, extras: List<MediaExtra>?) = MediaItem(
        id = id, title = title, year = 2010, kind = MediaKind.MUSIC_VIDEO, path = "/mnt/mv/$id.mkv", tmdbId = null, originalLanguage = null,
        posterPath = null, overview = null, director = artist, tracks = emptyList(), issueCount = 0, scannedAt = 0, jellyfinId = "jf-$id", extras = extras,
    )
    private fun extra(id: String) = MediaExtra("x-$id", "Extra $id", "extra", 60_000L, "/mnt/mv/extras/$id.mkv")

    @BeforeTest fun setUp() = runBlocking {
        listOf("$base.db", "$base.db-wal", "$base.db-shm").forEach { runCatching { platform.posix.remove(it) } }
        val store = MusicStore(createDatabase("$base.db"))
        store.replaceLibrary(MusicLibraryRows(LIB, listOf(MusicArtist(id = "hl", libraryId = LIB, name = "Harbour Lights", path = "/m/hl")),
            listOf(EditionsFixture.album("al1", "First Light", 2001)), listOf(EditionsFixture.track("al1-1", "al1", 1, "One", "r1"))))
        val library = listOf(
            concert("c1", "Live at the Quay", "Harbour Lights", listOf(extra("1"), extra("2"))),
            concert("c2", "Unplugged", "Harbour Lights", emptyList()),
            concert("c3", "Never Read", "Harbour Lights", null),
            concert("c4", "Someone Else's Night", "Lighthouse Keepers", listOf(extra("9"))),
        )
        svc = MusicTvService(store, { null }, JellyfinClient(), ConfigStore("$base.toml").also { it.load() }, videos = { library })
    }

    @AfterTest fun tearDown() { listOf("$base.db", "$base.db-wal", "$base.db-shm", "$base.toml").forEach { runCatching { platform.posix.remove(it) } } }

    @Test
    fun a_concert_carries_the_number_of_its_extras_and_one_with_none_or_never_read_carries_zero() = runBlocking<Unit> {
        val videos = svc.artist(open, "hl", null)!!.videos
        assertEquals(listOf("jf-c1", "jf-c3", "jf-c2"), videos.map { it.id })   // the other artist's concert is not in the row
        assertEquals(listOf(2, 0, 0), videos.map { it.extraCount })   // the row's order is year, then title
    }
}
