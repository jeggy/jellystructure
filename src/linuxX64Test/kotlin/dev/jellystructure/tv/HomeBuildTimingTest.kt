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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11827 (DEB-11796, FR-2 of home-answers-at-once) — a Home or collection-page build over 1 s writes one line saying where
 * its time went; under 1 s, or answered whole from a cache, it writes nothing; it names no title and no user.
 */
class HomeBuildTimingTest {
    private lateinit var dbPath: String
    private lateinit var home: HomeFeedService
    private lateinit var device: dev.jellystructure.auth.DeviceData
    private var clock = 0L
    private val lines = ArrayList<String>()

    @BeforeTest fun setUp() {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        dbPath = "/tmp/jellystructure-test-buildtiming-${getpid()}.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-buildtiming-${getpid()}.toml")
        val mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-buildtiming-${getpid()}-tags.json"), configStore)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        val configService = RaviloConfigService(db, bus)
        home = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, bus, ArtworkDownloader(TmdbClient(configStore), Screengrabber()))
        device = RaviloDeviceService(db).loginDevice(deviceId = "tv-bt", deviceName = "TV", jellyfinUserId = "bt-user", jellyfinUsername = "bt-user",
            jellyfinUserToken = "t", isAdmin = false, isKids = false, appVersion = null, platform = "tv").first
        PlaystateCache.dropForTest("bt-user")
        runBlocking { for (i in 1..3) mediaStore.addOrUpdate(film("f$i", 2000 + i)) }
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = listOf(RowConfig(id = "fresh", kind = RowKind.CUSTOM, title = "Fresh", order = 0, query =
            ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(Condition(facet = "played", op = "is_any_of", values = listOf("unplayed"))))))))))
        home.continueSourceForTest = { emptyList() }
        home.buildClock = { clock }
        home.buildLogSink = { lines += it }
    }
    @AfterTest fun tearDown() {
        PlaystateCache.dropForTest("bt-user")
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") }
    }

    private fun film(id: String, year: Int) = MediaItem(
        id = id, title = "Secret Film $id", year = year, kind = MediaKind.MOVIE, path = "/lib/$id.mkv", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, jellyfinId = "jf-$id", createdAt = year.toLong(),
    )

    /** A cold viewer's warm-up is one of the build's stages; it is where the test makes the build slow. */
    private fun readWithWarmUpTaking(ms: Long): dev.jellystructure.shared.tv.HomeFeed {
        home.warmSourceForTest = { clock += ms }
        return runBlocking { home.getHomeFeed(device) }
    }

    @Test fun `a build over one second logs one line with its stages and size and no title or user`() {
        val feed = readWithWarmUpTaking(1200)
        val line = assertNotNull(lines.singleOrNull(), "exactly one line: $lines")
        assertTrue(line.startsWith("home built in 1200 ms: "), line)
        for (stage in listOf("warmColdViewer 1200 ms", "config ", "liveItems ", "rows.custom ", "heroes ", "channelRail ", "applyPlaystate ")) assertTrue(stage in line, "$stage in $line")
        val cards = feed.rows.sumOf { it.items.size }
        assertTrue(Regex("— ${feed.rows.size} rows, $cards cards, \\d+ bytes$").containsMatchIn(line), "rows and cards as answered (${feed.rows.size}, $cards): $line")
        assertFalse("Secret" in line || "Fresh" in line || "bt-user" in line, "no title, row name or user: $line")
    }

    @Test fun `the stages add up to the total`() {
        readWithWarmUpTaking(1500)
        val line = lines.single()
        val total = Regex("built in (\\d+) ms").find(line)!!.groupValues[1].toLong()
        val sum = Regex("(\\d+) ms(?:,| —)").findAll(line.substringAfter(": ")).sumOf { it.groupValues[1].toLong() }
        assertTrue(kotlin.math.abs(total - sum) * 10 <= total, "stages $sum ms vs total $total ms in $line")
    }

    @Test fun `a build under one second logs nothing`() {
        readWithWarmUpTaking(900)
        assertEquals(emptyList(), lines)
    }

    @Test fun `exactly one second is not over one second`() {
        readWithWarmUpTaking(1000)
        assertEquals(emptyList(), lines)
    }

    @Test fun `a read answered whole from the cache logs nothing however long it took`() {
        readWithWarmUpTaking(0)   // builds and caches
        home.warmSourceForTest = null
        clock += 5   // nothing
        val timer = HomeBuildTimer("home") { clock }
        clock += 5000
        timer.lap("x")
        assertNull(timer.line(0, 0) { 0 }, "built is false")
    }

    @Test fun `a collection pages line says channel and a stage seen twice adds up`() {
        val t = HomeBuildTimer("channel") { clock }
        t.built = true
        clock += 700; t.lap("rows.custom")
        clock += 600; t.lap("rows.custom")
        clock += 10; t.lap("heroes")
        assertEquals("channel built in 1310 ms: rows.custom 1300 ms, heroes 10 ms — 4 rows, 40 cards, 123 bytes", t.line(4, 40) { 123 })
    }
}
