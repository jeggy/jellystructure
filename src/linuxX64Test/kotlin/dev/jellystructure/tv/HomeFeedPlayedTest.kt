package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceIdentityRegistry
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-9689 (DEB-9684, FR-7; FR-14 test 3) — the `played` facet: the viewer's own map through [FeedCtx], the seeded *See all* path, the cold window. */
class HomeFeedPlayedTest {
    private lateinit var dbPath: String
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService
    private lateinit var home: HomeFeedService
    private lateinit var browse: BrowseService
    private lateinit var device: dev.jellystructure.auth.DeviceData

    @BeforeTest fun setUp() {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        dbPath = "/tmp/jellystructure-test-played-${getpid()}.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-played-${getpid()}.toml")
        mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-played-${getpid()}-tags.json"), configStore)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
        val artwork = ArtworkDownloader(TmdbClient(configStore), Screengrabber())
        home = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, bus, artwork)
        browse = BrowseService(mediaStore, JellyfinClient(), configStore, configService, artwork, logoDownloader = null)
        device = RaviloDeviceService(db).loginDevice(deviceId = "tv-pl", deviceName = "TV", jellyfinUserId = "pl-user", jellyfinUsername = "pl-user",
            jellyfinUserToken = "t", isAdmin = false, isKids = false, appVersion = null, platform = "tv").first
        PlaystateCache.dropForTest("pl-user")
        runBlocking {
            for (i in 1..3) mediaStore.addOrUpdate(film("f$i", 2000 + i))
            mediaStore.addOrUpdate(series("s1", "s1e1", "s1e2"))
            mediaStore.addOrUpdate(series("s2", "s2e1"))
        }
    }
    @AfterTest fun tearDown() {
        PlaystateCache.dropForTest("pl-user")
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") }
    }

    private fun film(id: String, year: Int) = MediaItem(
        id = id, title = "Film $id", year = year, kind = MediaKind.MOVIE, path = "/lib/$id.mkv", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, jellyfinId = "jf-$id", createdAt = year.toLong(),
    )
    private fun series(id: String, vararg eps: String) = MediaItem(
        id = id, title = "Series $id", year = 2010, kind = MediaKind.TV_SHOW, path = "/lib/$id", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, jellyfinId = "jf-$id", createdAt = 99,
        episodes = eps.mapIndexed { i, e -> Episode(filename = "$e.mkv", path = "/lib/$id/$e.mkv", seasonNumber = 1, episodeNumber = i + 1, tracks = emptyList(), issueCount = 0, jellyfinId = "jf-$e") },
    )

    private fun played(vararg values: String, op: String = "is_any_of") =
        ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(Condition(facet = "played", op = op, values = values.toList())))))

    private fun rowIds(): List<String> = runBlocking {
        home.dropFeedCaches("pl-user")
        home.getHomeFeed(device).rows.firstOrNull { it.id == "fresh" }?.items?.map { it.id }.orEmpty()
    }
    private fun configure(query: ConditionGroup = played("unplayed")) =
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = listOf(RowConfig(id = "fresh", kind = RowKind.CUSTOM, title = "Fresh", order = 0, query = query))))

    @Test fun `an unplayed row leaves out a film with a resume position and a series with one played episode`() {
        configure()
        PlaystateCache.replaceForTest("pl-user", mapOf("jf-f1" to CardPlayState(resumeMs = 5_000), "jf-s1e2" to CardPlayState(played = true)))
        assertEquals(setOf("jf-f2", "jf-f3", "jf-s2"), rowIds().toSet())
    }

    @Test fun `a title the viewer finishes leaves the unplayed row on the next load`() {
        configure()
        PlaystateCache.replaceForTest("pl-user", emptyMap())
        assertEquals(5, rowIds().size)
        PlaystateCache.patch("pl-user", mapOf("jf-f2" to CardPlayState(played = true)))
        assertFalse("jf-f2" in rowIds())
    }

    @Test fun `started and played are the viewer's own states and is_none_of inverts them`() {
        PlaystateCache.replaceForTest("pl-user", mapOf("jf-f1" to CardPlayState(resumeMs = 5_000), "jf-f2" to CardPlayState(played = true), "jf-s1e1" to CardPlayState(resumeMs = 1)))
        configure(played("started")); assertEquals(setOf("jf-f1", "jf-s1"), rowIds().toSet())
        configure(played("played")); assertEquals(setOf("jf-f2"), rowIds().toSet())
        configure(played("played", "started", op = "is_none_of")); assertEquals(setOf("jf-f3", "jf-s2"), rowIds().toSet())
    }

    @Test fun `a viewer with no map yet gets no row and it comes back once the map is read`() {
        configure()
        assertEquals(emptyList(), rowIds(), "the cold window serves nothing, not every title")
        PlaystateCache.replaceForTest("pl-user", emptyMap())
        runBlocking { home.getHomeFeed(device); home.awaitRebuildsForTest() }   // DEB-11828: the cold feed is answered once more, and rebuilt behind the answer
        assertEquals(5, runBlocking { home.getHomeFeed(device).rows.first { it.id == "fresh" }.items.size }, "a feed cached cold is not served once the map exists")
    }

    @Test fun `the seeded See all page reads the same map as the row`() {
        val seed = played("unplayed")
        PlaystateCache.replaceForTest("pl-user", mapOf("jf-f1" to CardPlayState(played = true)))
        val page = runBlocking { browse.browseByQuery(device, seed, null) }
        assertEquals(setOf("jf-f2", "jf-f3", "jf-s1", "jf-s2"), page.items.map { it.card.id }.toSet())
        PlaystateCache.dropForTest("pl-user")
        assertTrue(runBlocking { browse.browseByQuery(device, seed, null) }.items.isEmpty(), "no map yet: not every title")
    }

    @Test fun `no viewer treats the played condition as true`() {
        val any = ConditionEvaluator.matches(film("x", 2001), played("played"), emptySet())
        assertTrue(any)
        assertFalse(ConditionEvaluator.matches(film("x", 2001), played("played"), emptySet(), playstate = emptyMap()))
    }
}
