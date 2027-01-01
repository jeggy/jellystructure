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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-10433 (DEB-9684, FR-7 amendment 2026-12-23) — a viewer's first Home read waits, once and for a bounded time, for the
 * play-state map and the Continue Watching list instead of being built without them; and a title just marked leaves the
 * cached feed before the route responds.
 */
class HomeFeedColdViewerTest {
    private lateinit var dbPath: String
    private lateinit var configService: RaviloConfigService
    private lateinit var home: HomeFeedService
    private lateinit var device: dev.jellystructure.auth.DeviceData

    @BeforeTest fun setUp() {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        dbPath = "/tmp/jellystructure-test-coldviewer-${getpid()}.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-coldviewer-${getpid()}.toml")
        val mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-coldviewer-${getpid()}-tags.json"), configStore)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
        home = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, bus, ArtworkDownloader(TmdbClient(configStore), Screengrabber()))
        device = RaviloDeviceService(db).loginDevice(deviceId = "tv-cv", deviceName = "TV", jellyfinUserId = "cv-user", jellyfinUsername = "cv-user",
            jellyfinUserToken = "t", isAdmin = false, isKids = false, appVersion = null, platform = "tv").first
        PlaystateCache.dropForTest("cv-user")
        runBlocking { for (i in 1..3) mediaStore.addOrUpdate(film("f$i", 2000 + i)) }
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = listOf(RowConfig(id = "fresh", kind = RowKind.CUSTOM, title = "Fresh", order = 0, query =
            ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(Condition(facet = "played", op = "is_any_of", values = listOf("unplayed"))))))))))
        home.continueSourceForTest = { emptyList() }
    }
    @AfterTest fun tearDown() {
        PlaystateCache.dropForTest("cv-user")
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") }
    }

    private fun film(id: String, year: Int) = MediaItem(
        id = id, title = "Film $id", year = year, kind = MediaKind.MOVIE, path = "/lib/$id.mkv", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, jellyfinId = "jf-$id", createdAt = year.toLong(),
    )

    private fun fresh() = runBlocking { home.getHomeFeed(device).rows.firstOrNull { it.id == "fresh" }?.items?.map { it.id } }

    @Test fun `the first read of a cold viewer waits for the maps and serves the played row`() {
        home.warmSourceForTest = { d -> delay(150); PlaystateCache.replaceForTest("cv-user", mapOf("jf-f1" to CardPlayState(played = true))); home.refreshContinueListFor(d) }
        assertEquals(listOf("jf-f2", "jf-f3"), fresh(), "built after the map landed, not cold")
    }

    @Test fun `a refresh that outlasts the wait is not waited for again for 30 s`() {
        var starts = 0
        home.coldWaitMs = 100
        home.warmSourceForTest = { starts++; delay(5_000) }
        assertEquals(null, fresh(), "the wait ended with no map: FR-7's cold rule stands")
        assertEquals(null, fresh())
        assertEquals(1, starts, "the second read neither started nor awaited another refresh")
    }

    @Test fun `the default wait is 3000 ms`() { assertEquals(3_000L, home.coldWaitMs) }

    @Test fun `a warm-up inside the wait sends no push`() {
        val pushes = mutableListOf<String>()
        home.homeChangedSink = { pushes += it }
        home.warmSourceForTest = { d -> delay(50); PlaystateCache.replaceForTest("cv-user", emptyMap()); home.refreshContinueListFor(d) }
        fresh()
        runBlocking { delay(200) }
        assertEquals(emptyList<String>(), pushes)
    }

    @Test fun `a warm-up that outlasts the wait pushes home_changed once even with three reads waiting`() {
        val pushes = mutableListOf<String>()
        home.homeChangedSink = { pushes += it }
        home.coldWaitMs = 100
        home.warmSourceForTest = { delay(600) }
        runBlocking { coroutineScope { repeat(3) { launch { home.getHomeFeed(device) } } } }
        assertEquals(emptyList<String>(), pushes, "no push before the warm-up lands")
        runBlocking { delay(900) }
        assertEquals(listOf("cv-user"), pushes)
    }

    @Test fun `reads that arrive together share one refresh`() {
        var starts = 0
        home.warmSourceForTest = { d -> starts++; delay(150); PlaystateCache.replaceForTest("cv-user", emptyMap()); home.refreshContinueListFor(d) }
        val results = runBlocking { coroutineScope { (1..4).map { async { home.getHomeFeed(device).rows.first { it.id == "fresh" }.items.size } }.awaitAll() } }
        assertEquals(listOf(3, 3, 3, 3), results)
        assertEquals(1, starts)
    }

    @Test fun `a warm viewer is never waited for`() {
        PlaystateCache.replaceForTest("cv-user", emptyMap())
        runBlocking { home.refreshContinueListFor(device) }
        home.warmSourceForTest = { error("no refresh for a viewer with both maps") }
        assertEquals(3, fresh()?.size)
    }

    @Test fun `a title marked played is off the very next read once the caches are dropped`() {
        PlaystateCache.replaceForTest("cv-user", emptyMap())
        runBlocking { home.refreshContinueListFor(device) }
        assertTrue("jf-f2" in fresh().orEmpty())
        PlaystateCache.patch("cv-user", mapOf("jf-f2" to CardPlayState(played = true)))   // what setPlayed does before the route responds
        home.dropFeedCaches("cv-user")                                                    // and what the route now does next
        assertFalse("jf-f2" in fresh().orEmpty())
    }
}
