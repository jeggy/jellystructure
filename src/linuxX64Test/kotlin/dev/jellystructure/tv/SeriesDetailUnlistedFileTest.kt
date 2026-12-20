package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * R346 (FR-R346-6, DEB-6831) — a viewer is never shown an episode that cannot play. A file with no Jellyfin item is left out of
 * `GET /api/tv/series/{id}`, and so is a season with no file left; a multi-episode file stays whole while any part has an item.
 * The store keeps every row (the admin's page lists them all).
 */
class SeriesDetailUnlistedFileTest {
    private lateinit var dbPath: String
    private lateinit var service: DetailService
    private lateinit var mediaStore: MediaStore

    private val device = DeviceData(
        deviceId = "dev1", deviceToken = "tok1", jellyfinUserId = "user1", jellyfinUsername = "user1",
        jellyfinUserToken = "jtok1", isAdmin = false,
    )

    @BeforeTest
    fun setUp() {
        val suffix = getpid()
        dbPath = "/tmp/jellystructure-test-r346-6-$suffix.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-r346-6-$suffix.toml")
        mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-r346-6-$suffix-tags.json"), configStore)
        val artwork = ArtworkDownloader(TmdbClient(configStore), Screengrabber())
        service = DetailService(mediaStore, JellyfinClient(), configStore, artwork, MediaSegmentStore(db), RaviloDeviceService(db), PlaybackStartSampleStore(db))
    }

    @AfterTest
    fun tearDown() { for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") } }

    private fun episode(season: Int, n: Int, path: String, jellyfinId: String?, partIndex: Int = 0, partCount: Int = 1) = Episode(
        filename = path.substringAfterLast('/'), path = path, seasonNumber = season, episodeNumber = n,
        tracks = emptyList(), issueCount = 0, jellyfinId = jellyfinId, runtime = 7, partIndex = partIndex, partCount = partCount,
    )

    private fun series(episodes: List<Episode>) = MediaItem(
        id = "show", title = "Show", year = 1997, kind = MediaKind.TV_SHOW, path = "/tv/Show", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
        scannedAt = 0L, episodes = episodes, jellyfinId = "series-jf",
    )

    @Test
    fun `a file with no Jellyfin item is left out and the listed ones stay`() = runBlocking {
        mediaStore.addOrUpdate(series(listOf(
            episode(1, 1, "/tv/Show/S01E01.mkv", "jf-1"),
            episode(1, 2, "/tv/Show/S01E02.mkv", null),
            episode(1, 3, "/tv/Show/S01E03.mkv", "jf-3"),
        )))
        val eps = service.getSeriesDetail(device, "series-jf")!!.seasons.single().episodes
        assertEquals(listOf(1, 3), eps.map { it.episodeNumber })
        assertEquals(listOf("jf-1", "jf-3"), eps.map { it.id })
        assertEquals(emptyList(), eps.filter { it.id.startsWith("/") || '#' in it.id })
        assertEquals(3, mediaStore.get("show")!!.episodes.size)   // the admin's page still lists every file
    }

    @Test
    fun `a season of only such files is left out and Specials too`() = runBlocking {
        mediaStore.addOrUpdate(series(listOf(
            episode(1, 1, "/tv/Show/S01E01.mkv", "jf-1"),
            episode(2, 1, "/tv/Show/Season 2/S02E01.mkv", null),
            episode(0, 1, "/tv/Show/Specials/S00E01.mkv", null),
        )))
        assertEquals(listOf(1), service.getSeriesDetail(device, "series-jf")!!.seasons.map { it.index })
    }

    @Test
    fun `Specials stay when one of them is listed`() = runBlocking {
        mediaStore.addOrUpdate(series(listOf(
            episode(1, 1, "/tv/Show/S01E01.mkv", "jf-1"),
            episode(0, 1, "/tv/Show/Specials/S00E01.mkv", "jf-sp"),
            episode(0, 2, "/tv/Show/Specials/S00E02.mkv", null),
        )))
        val seasons = service.getSeriesDetail(device, "series-jf")!!.seasons
        assertEquals(listOf(1, 0), seasons.map { it.index })
        assertEquals(listOf(1), seasons.last().episodes.map { it.episodeNumber })
    }

    @Test
    fun `a multi-episode file with one matched part stays whole`() = runBlocking {
        val f = "/tv/Show/S01E01E02E03.mkv"
        mediaStore.addOrUpdate(series(listOf(
            episode(1, 1, f, "jf-a", 0, 3), episode(1, 2, f, null, 1, 3), episode(1, 3, f, null, 2, 3),
        )))
        val eps = service.getSeriesDetail(device, "series-jf")!!.seasons.single().episodes
        assertEquals(listOf(1, 2, 3), eps.map { it.episodeNumber })
        assertEquals(setOf(f), eps.map { it.file }.toSet())
    }

    @Test
    fun `a multi-episode file with no matched part is left out whole`() = runBlocking {
        val f = "/tv/Show/S01E01E02.mkv"
        mediaStore.addOrUpdate(series(listOf(
            episode(1, 1, f, null, 0, 2), episode(1, 2, f, null, 1, 2), episode(1, 3, "/tv/Show/S01E03.mkv", "jf-3"),
        )))
        assertEquals(listOf(3), service.getSeriesDetail(device, "series-jf")!!.seasons.single().episodes.map { it.episodeNumber })
    }
}
