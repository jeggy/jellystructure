package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JellyfinCollection
import dev.jellystructure.media.JellyfinCollectionsSnapshot
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.tv.MovieDetail
import dev.jellystructure.shared.tv.SeriesDetail
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * DEB-11800 (a-title-in-a-collection-shows-the-collection-on-a-tab, FR-1..FR-3, Acceptance 1 and 2) — a title's detail carries the Jellyfin
 * collections that hold it, read from the cache's last good copy, members in release order (never the order they were added), the opened title
 * kept in its place. Stand-in names only.
 */
class DetailCollectionsTest {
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
        dbPath = "/tmp/jellystructure-test-deb11800-$suffix.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-deb11800-$suffix.toml")
        mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-deb11800-$suffix-tags.json"), configStore)
        val artwork = ArtworkDownloader(TmdbClient(configStore), Screengrabber())
        service = DetailService(mediaStore, JellyfinClient(), configStore, artwork, MediaSegmentStore(db), RaviloDeviceService(db), PlaybackStartSampleStore(db))
    }

    @AfterTest
    fun tearDown() {
        mediaStore.jellyfinCollectionsProvider = null
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") }
    }

    private fun film(n: Int, year: Int?, tags: List<String> = emptyList(), releaseDate: String? = null) = MediaItem(
        id = "film-$n", title = "Film $n", year = year, kind = MediaKind.MOVIE, path = "/movies/Film $n", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
        scannedAt = 0L, jellyfinId = "jf-film-$n", tags = tags, releaseDate = releaseDate,
    )

    private fun series(n: Int, year: Int?) = MediaItem(
        id = "show-$n", title = "Show $n", year = year, kind = MediaKind.TV_SHOW, path = "/tv/Show $n", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
        scannedAt = 0L, jellyfinId = "jf-show-$n",
    )

    private fun collection(id: String, name: String, vararg titleIds: String) = JellyfinCollection(id, name, titleIds.toList(), 0)

    private fun cache(vararg collections: JellyfinCollection) {
        val snapshot = JellyfinCollectionsSnapshot(collections.toList())
        mediaStore.jellyfinCollectionsProvider = { snapshot }
    }

    private suspend fun movie(n: Int, asDevice: DeviceData = device): MovieDetail = service.getMovieDetail(asDevice, "jf-film-$n")!!

    @Test
    fun `members are in release order - the opened title in its place - even when the oldest was added last`() = runBlocking {
        // Added in the order 3, 1, 2: film 2 is the most recently added, film 1 the oldest release, and the list is by release.
        mediaStore.addOrUpdate(film(3, 2010)); mediaStore.addOrUpdate(film(2, 2005)); mediaStore.addOrUpdate(film(1, 1999))
        cache(collection("box-a", "Collection A", "film-3", "film-2", "film-1"))
        val c = movie(2).collections.single()
        assertEquals("box-a", c.id)
        assertEquals("Collection A", c.name)
        assertEquals(listOf("jf-film-1", "jf-film-2", "jf-film-3"), c.items.map { it.id }, "release order, the opened title (film 2) in its place")
        assertEquals(c.items, movie(1).collections.single().items, "the same list from any member's page")
    }

    @Test
    fun `two members of one year are ordered by release date - then name`() = runBlocking {
        mediaStore.addOrUpdate(film(1, 2001, releaseDate = "2001-09-01")); mediaStore.addOrUpdate(film(2, 2001, releaseDate = "2001-03-01"))
        mediaStore.addOrUpdate(film(3, null))
        cache(collection("box-a", "Collection A", "film-3", "film-1", "film-2"))
        assertEquals(listOf("jf-film-2", "jf-film-1", "jf-film-3"), movie(1).collections.single().items.map { it.id }, "no year last")
    }

    @Test
    fun `two collections - the smaller first - then by name`() = runBlocking {
        for (n in 1..4) mediaStore.addOrUpdate(film(n, 2000 + n))
        cache(
            collection("box-b", "Collection B", "film-1", "film-2", "film-3", "film-4"),
            collection("box-a", "Collection A", "film-1", "film-2"),
        )
        assertEquals(listOf("Collection A", "Collection B"), movie(1).collections.map { it.name })
        assertEquals(listOf(2, 4), movie(1).collections.map { it.items.size })

        cache(collection("box-z", "Zed", "film-1", "film-2"), collection("box-y", "Yankee", "film-1", "film-3"))
        assertEquals(listOf("Yankee", "Zed"), movie(1).collections.map { it.name }, "equal size falls back to the name")
    }

    @Test
    fun `a collection whose other members this viewer may not see is absent - and present for a viewer who may`() = runBlocking {
        mediaStore.addOrUpdate(film(1, 2000)); mediaStore.addOrUpdate(film(2, 2001, tags = listOf("Hidden")))
        cache(collection("box-a", "Collection A", "film-1", "film-2"))
        val restricted = device.copy(blockedTags = setOf("hidden"))
        assertEquals(emptyList(), movie(1, restricted).collections)
        assertEquals(listOf("jf-film-1", "jf-film-2"), movie(1).collections.single().items.map { it.id })
    }

    @Test
    fun `a hidden member is dropped from a collection that still has another visible one`() = runBlocking {
        mediaStore.addOrUpdate(film(1, 2000)); mediaStore.addOrUpdate(film(2, 2001, tags = listOf("Hidden"))); mediaStore.addOrUpdate(film(3, 2002))
        cache(collection("box-a", "Collection A", "film-1", "film-2", "film-3"))
        val restricted = device.copy(blockedTags = setOf("hidden"))
        assertEquals(listOf("jf-film-1", "jf-film-3"), movie(1, restricted).collections.single().items.map { it.id })
    }

    @Test
    fun `a collection of the opened title alone is dropped - and a member the library does not hold is ignored`() = runBlocking {
        mediaStore.addOrUpdate(film(1, 2000))
        cache(collection("box-a", "Collection A", "film-1"), collection("box-b", "Collection B", "film-1", "film-gone"), collection("box-c", "Collection C"))
        assertEquals(emptyList(), movie(1).collections)
    }

    @Test
    fun `a film in no collection - and a detail before the first refresh - carry none`() = runBlocking {
        mediaStore.addOrUpdate(film(1, 2000)); mediaStore.addOrUpdate(film(2, 2001))
        assertEquals(emptyList(), movie(1).collections, "no cache at all")
        cache(collection("box-a", "Collection A", "film-2"))
        assertEquals(emptyList(), movie(1).collections)
        mediaStore.jellyfinCollectionsProvider = { JellyfinCollectionsSnapshot.EMPTY }
        assertEquals(emptyList(), movie(1).collections, "the snapshot before the first refresh")
    }

    @Test
    fun `a series in a collection gets the same`() = runBlocking {
        mediaStore.addOrUpdate(series(1, 2008)); mediaStore.addOrUpdate(film(1, 2003)); mediaStore.addOrUpdate(series(2, 2015))
        cache(collection("box-a", "Collection A", "show-2", "show-1", "film-1"))
        val detail: SeriesDetail = service.getSeriesDetail(device, "jf-show-1")!!
        assertEquals(listOf("jf-film-1", "jf-show-1", "jf-show-2"), detail.collections.single().items.map { it.id })
    }

    @Test
    fun `at most 100 members are sent - the first 100 in release order`() = runBlocking {
        for (n in 1..105) mediaStore.addOrUpdate(film(n, 1900 + n))
        cache(collection("box-a", "Collection A", *(105 downTo 1).map { "film-$it" }.toTypedArray()))
        val items = movie(50).collections.single().items
        assertEquals(COLLECTION_MEMBER_LIMIT, items.size)
        assertEquals("jf-film-1", items.first().id)
        assertEquals("jf-film-100", items.last().id)
    }

    @Test
    fun `the wire - an older payload decodes to none - and an older app ignores the field`() = runBlocking {
        mediaStore.addOrUpdate(film(1, 2000)); mediaStore.addOrUpdate(film(2, 2001))
        cache(collection("box-a", "Collection A", "film-1", "film-2"))
        val wire = Json { ignoreUnknownKeys = true }
        val text = wire.encodeToString(MovieDetail.serializer(), movie(1))
        assertTrue("\"collections\"" in text)
        val withoutField = wire.parseToJsonElement(text).let { el ->
            kotlinx.serialization.json.JsonObject((el as kotlinx.serialization.json.JsonObject).filterKeys { it != "collections" })
        }
        assertEquals(emptyList(), wire.decodeFromJsonElement(MovieDetail.serializer(), withoutField).collections)
    }
}
