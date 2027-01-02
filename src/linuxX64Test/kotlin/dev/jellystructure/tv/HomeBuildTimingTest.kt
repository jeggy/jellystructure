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
import dev.jellystructure.shared.tv.ChannelConfig
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.RowPool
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
 * DEB-12208 (FR-7a) — the same line names every row, pool and collection over 100 ms by its config id.
 */
class HomeBuildTimingTest {
    private lateinit var dbPath: String
    private lateinit var home: HomeFeedService
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService
    private lateinit var device: dev.jellystructure.auth.DeviceData
    private var clock = 0L
    private val lines = ArrayList<String>()

    @BeforeTest fun setUp() {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        dbPath = "/tmp/jellystructure-test-buildtiming-${getpid()}.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-buildtiming-${getpid()}.toml")
        mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-buildtiming-${getpid()}-tags.json"), configStore)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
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

    // ─── DEB-12208 (DEB-11796, FR-7a) — the slow rows, named ───────────────────────────────────────────────

    private val playedAny = ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(Condition(facet = "played", op = "is_any_of", values = listOf("unplayed"))))))
    private fun custom(id: String, order: Int, title: String = "Title of $id") = RowConfig(id = id, kind = RowKind.CUSTOM, title = title, order = order, query = playedAny)

    /** The build reads a row, pool or collection in [slow]'s ms when its config id is in it; the rest take no time. [slow] adds up to over 1 s, so the build writes its line. The viewer has a play-state map, so rows are really built. */
    private fun buildWith(config: RaviloConfig, slow: Map<String, Long>): String {
        runBlocking { configService.save(GLOBAL_USER_ID, config) }
        PlaystateCache.replaceForTest("bt-user", emptyMap())
        home.rowBuildingForTest = { id -> clock += slow[id] ?: 0L }
        runBlocking { home.getHomeFeed(device) }
        return lines.single()
    }

    @Test fun `a row over 100 ms is named by its id with its time and a row under 100 ms is not`() {
        val line = buildWith(RaviloConfig(rows = listOf(custom("slowrow", 0), custom("quickrow", 1), custom("edgerow", 2))), mapOf("slowrow" to 4900, "quickrow" to 99, "edgerow" to 100))
        assertTrue("row slowrow 4900 ms" in line, line)
        assertFalse("quickrow" in line || "edgerow" in line, "a row at or under 100 ms is not named: $line")
        assertFalse("Title of" in line || "Secret" in line || "bt-user" in line, "no title: $line")
    }

    @Test fun `a row of 101 ms is named`() {
        val line = buildWith(RaviloConfig(rows = listOf(custom("justover", 0), custom("padrow", 1))), mapOf("justover" to 101, "padrow" to 1000))
        assertTrue("row justover 101 ms" in line, line)
    }

    @Test fun `a split template reports how many rows it made`() {
        runBlocking { for (i in 1..2) mediaStore.addOrUpdate(film("fr$i", 2010 + i).copy(collectionId = 11, collectionName = "Alpha Collection")) }
        val line = buildWith(RaviloConfig(rows = listOf(custom("sagas", 0).copy(splitBy = "franchise"))), mapOf("sagas" to 1300))
        assertTrue("row sagas 1300 ms split 1" in line, line)
        assertFalse("Alpha" in line, "no franchise name: $line")
    }

    @Test fun `a pool is named with how many candidates it built and its members by their own ids`() {
        runBlocking { for (i in 1..2) mediaStore.addOrUpdate(film("fr$i", 2010 + i).copy(collectionId = 11, collectionName = "Alpha Collection")) }
        val config = RaviloConfig(
            rows = listOf(custom("pa", 0).copy(pool = "decades"), custom("pb", 1).copy(pool = "decades")),
            rowPools = listOf(RowPool(id = "decades", name = "Decades pool", shows = 1, minTitles = 1)),
        )
        val line = buildWith(config, mapOf("decades" to 1200, "pa" to 150))
        assertTrue("row decades 1350 ms pool 2" in line, line)
        assertTrue("row pa 150 ms" in line, line)
        assertFalse("pb" in line || "Decades pool" in line, line)
    }

    @Test fun `a collection over 100 ms is named by its id`() {
        val line = buildWith(RaviloConfig(rows = listOf(custom("r", 0)), channels = listOf(ChannelConfig(id = "coll-a", name = "Secret Collection", mediaKind = "MOVIE"))), mapOf("coll-a" to 1700))
        assertTrue("collection coll-a 1700 ms" in line, line)
        assertFalse("Secret Collection" in line, line)
    }

    @Test fun `the slow rows come after the stages and a row under 100 ms in a slow build is not named`() {
        val line = buildWith(RaviloConfig(rows = listOf(custom("slowrow", 0))), mapOf("slowrow" to 1250))
        assertTrue(line.indexOf("row slowrow") > line.indexOf("applyPlaystate "), line)
        lines.clear()
        home.rowBuildingForTest = { id -> clock += if (id == "padrow") 1200 else 90 }
        runBlocking { configService.save(GLOBAL_USER_ID, RaviloConfig(rows = listOf(custom("slowrow", 0), custom("padrow", 1)))) }
        runBlocking { home.getHomeFeed(device) }
        assertFalse(lines.any { "row slowrow" in it }, "a 90 ms row is not named: $lines")
        assertTrue(lines.single().contains("row padrow 1200 ms"), lines.toString())
    }
}
