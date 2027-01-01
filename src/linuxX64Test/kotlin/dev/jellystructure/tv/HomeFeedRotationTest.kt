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
import dev.jellystructure.shared.tv.ChannelConfig
import dev.jellystructure.shared.tv.ChannelRowsConfig
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.RowPool
import dev.jellystructure.shared.tv.RowRotation
import dev.jellystructure.shared.tv.RowSort
import dev.jellystructure.shared.tv.RowWindow
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-9684 piece 1 (FR-1, FR-2, FR-9–FR-12; FR-14 tests 1, 2, 5, 6, 8) — the viewer's day, the rotation period, rotating order, yearly windows and row pools. */
class HomeFeedRotationTest {
    private lateinit var dbPath: String
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService
    private lateinit var home: HomeFeedService
    private lateinit var configStore: ConfigStore
    private lateinit var device: dev.jellystructure.auth.DeviceData
    private lateinit var other: dev.jellystructure.auth.DeviceData

    @BeforeTest fun setUp() {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        dbPath = "/tmp/jellystructure-test-rotation-${getpid()}.db"
        val db = createDatabase(dbPath)
        configStore = ConfigStore("/tmp/jellystructure-test-rotation-${getpid()}.toml")
        runBlocking { configStore.update(configStore.current.copy(general = configStore.current.general.copy(timezone = "UTC"))) }
        mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-rotation-${getpid()}-tags.json"), configStore)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
        home = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, bus, ArtworkDownloader(TmdbClient(configStore), Screengrabber()))
        val devices = RaviloDeviceService(db)
        fun login(user: String) = devices.loginDevice(deviceId = "tv-$user", deviceName = "TV", jellyfinUserId = user, jellyfinUsername = user,
            jellyfinUserToken = "t", isAdmin = false, isKids = false, appVersion = null, platform = "tv").first
        device = login("u1"); other = login("u2")
        runBlocking {
            // Five decades of three films each, so five year rows of three titles.
            for ((i, decade) in listOf(1960, 1970, 1980, 1990, 2000).withIndex()) for (k in 0 until 3)
                mediaStore.addOrUpdate(film("d$i$k", decade + k, added = 1_000L * (i * 3 + k)))
        }
    }
    @AfterTest fun tearDown() { for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") } }

    private fun film(id: String, year: Int, added: Long) = MediaItem(
        id = id, title = "Film $id", year = year, kind = MediaKind.MOVIE, path = "/lib/$id.mkv", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L,
        jellyfinId = "jf-$id", createdAt = added,
    )

    private fun at(date: String, hour: Int = 12, minute: Int = 0): Long =
        LocalDate.parse(date).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() + (hour * 60L + minute) * 60_000L
    private fun day(n: Int) = "2026-12-" + n.toString().padStart(2, '0')
    /** The first morning of rotation period [k] (counted from an arbitrary base): the dayNumber is a multiple of [n]. [offset] moves inside it. */
    private fun pday(k: Int, n: Int = 3, offset: Int = 0): String {
        val base = (LocalDate.parse("2026-12-01").toEpochDays() / n + 1) * n
        return LocalDate.fromEpochDays(base + k * n + offset).toString()
    }

    private fun decade(i: Int, extra: RowConfig.() -> RowConfig = { this }) = RowConfig(
        id = "dec$i", kind = RowKind.CUSTOM, title = "Row $i", order = i, pool = "p", sort = RowSort("rotating"),
        query = ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(
            Condition(facet = "year", op = "between", values = listOf("${1960 + i * 10}", "${1969 + i * 10}")))))),
    ).extra()

    private fun configure(rows: List<RowConfig>, pool: RowPool? = RowPool("p", shows = 2, everyDays = null, minTitles = 1)) {
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = rows, rowPools = listOfNotNull(pool)))
    }

    private fun feed(date: String, who: dev.jellystructure.auth.DeviceData = device, hour: Int = 12, minute: Int = 0) = runBlocking {
        home.dayClockMs = { at(date, hour, minute) }
        home.dropFeedCaches(who.jellyfinUserId)
        home.getHomeFeed(who)
    }
    private fun ids(date: String, who: dev.jellystructure.auth.DeviceData = device) = feed(date, who).rows.map { it.id }

    @Test fun `the day turns at 0400 local not at midnight`() {   // test 1
        assertEquals(HomeDay.of(at("2026-12-21", 3, 59), TimeZone.UTC).number + 1, HomeDay.of(at("2026-12-21", 4, 0), TimeZone.UTC).number)
        assertEquals(HomeDay.of(at("2026-12-20", 23, 59), TimeZone.UTC).number, HomeDay.of(at("2026-12-21", 3, 59), TimeZone.UTC).number)
        assertEquals(LocalDate.parse("2026-12-21").toEpochDays().toLong(), HomeDay.of(at("2026-12-21", 4, 0), TimeZone.UTC).number)
        val reykjavik = TimeZone.of("Atlantic/Reykjavik"); val nyc = TimeZone.of("America/New_York")
        assertNotEquals(HomeDay.of(at("2026-12-21", 3, 30), reykjavik).number, HomeDay.of(at("2026-12-21", 3, 30), TimeZone.of("Asia/Tokyo")).number)
        assertEquals(HomeDay.of(at("2026-12-21", 8, 59), nyc).number + 1, HomeDay.of(at("2026-12-21", 9, 0), nyc).number, "04:00 in New York is 09:00 UTC")
    }

    @Test fun `two builds on one day agree and the next day picks differently`() {   // test 1, 2
        configure((0..4).map { decade(it) })
        val first = feed(pday(0)); val again = feed(pday(0))
        assertEquals(first.rows.map { it.id to it.items.map { c -> c.id } }, again.rows.map { it.id to it.items.map { c -> c.id } })
        assertEquals(2, first.rows.size)
        val inside = (1..2).map { feed(pday(0, offset = it)) }
        inside.forEach { assertEquals(first.rows.map { r -> r.id to r.items.map { c -> c.id } }, it.rows.map { r -> r.id to r.items.map { c -> c.id } }, "the same Home for the whole period") }
        assertNotEquals(first.rows.map { it.id }, feed(pday(1)).rows.map { it.id })
        assertTrue(first.rows.all { it.kind == RowKind.CUSTOM && it.sortBy == "rotating" })
    }

    @Test fun `the cache is a miss on a new day and a hit within one`() {   // FR-2
        configure((0..4).map { decade(it) })
        runBlocking {
            home.dayClockMs = { at(pday(0), 5) }; home.dropFeedCaches("u1")
            val a = home.getHomeFeed(device).rows.map { it.id }
            home.dayClockMs = { at(pday(0), 23) }
            assertEquals(a, home.getHomeFeed(device).rows.map { it.id })
            home.awaitRebuildsForTest()   // DEB-11828: a later day inside the period is answered at once and rebuilt behind the answer
            home.dayClockMs = { at(pday(1), 3, 59) }
            assertEquals(a, home.getHomeFeed(device).rows.map { it.id }, "still the last morning of the period at 03:59")
            home.awaitRebuildsForTest()
            home.dayClockMs = { at(pday(1), 4, 0) }
            assertEquals(a, home.getHomeFeed(device).rows.map { it.id }, "04:00 answers the last period's feed at once (DEB-11828)")
            home.awaitRebuildsForTest()
            assertNotEquals(a, home.getHomeFeed(device).rows.map { it.id }, "04:00 rebuilds without anyone dropping the cache")
        }
    }

    @Test fun `five days show every candidate and never the same pair twice running`() {   // test 2
        configure((0..4).map { decade(it) })
        val days = (0..4).map { ids(pday(it)).toSet() }
        assertEquals((0..4).map { "dec$it" }.toSet(), days.flatten().toSet())
        days.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
        assertTrue(days.all { it.size == 2 })
    }

    @Test fun `with no more candidates than it shows every one shows and the order rotates`() {
        configure((0..1).map { decade(it) })
        val orders = (0..3).map { ids(pday(it)) }
        assertTrue(orders.all { it.toSet() == setOf("dec0", "dec1") })
        assertTrue(orders.toSet().size == 2, "the order alternates: $orders")
    }

    @Test fun `a candidate under the floor is never picked`() {
        configure((0..4).map { decade(it) }, RowPool("p", shows = 5, everyDays = null, minTitles = 4))
        assertTrue(ids(pday(0)).isEmpty(), "every row has three titles")
        configure((0..4).map { decade(it) }, RowPool("p", shows = 5, everyDays = null, minTitles = 3))
        assertEquals(5, ids(pday(0)).size)
    }

    @Test fun `two viewers get different picks`() {
        configure((0..4).map { decade(it) })
        val differing = (0..9).count { ids(pday(it)).toSet() != ids(pday(it), other).toSet() }
        assertTrue(differing >= 3, "different mixes in $differing of 10 periods")
        assertEquals(ids(pday(0), other), ids(pday(0), other), "and each is stable")
    }

    @Test fun `the pool sits at its lowest order member and the other members take no place`() {
        val plain = RowConfig(id = "plain", kind = RowKind.CUSTOM, order = 0, title = "Plain", query = decade(0).query)
        val tail = RowConfig(id = "tail", kind = RowKind.CUSTOM, order = 9, title = "Tail", query = decade(1).query)
        configure(listOf(plain) + (2..4).map { decade(it).copy(order = it + 1) } + tail, RowPool("p", shows = 2, everyDays = null, minTitles = 1))
        val r = ids(pday(0))
        assertEquals("plain", r.first()); assertEquals("tail", r.last()); assertEquals(4, r.size)
    }

    @Test fun `a rotating sort is fixed for the period and new the next`() {
        configure(listOf(decade(0).copy(pool = null, limit = 3)), pool = null)
        fun order(d: String) = feed(d).rows.single().items.map { it.id }
        assertEquals(order(pday(0)), order(pday(0)))
        assertEquals(3, order(pday(0)).size)
        assertTrue((1..9).any { order(pday(it)) != order(pday(0)) })
    }

    @Test fun `a layout that uses none of it serves the same rows every day`() {   // test 8
        configure(listOf(decade(0).copy(pool = null, sort = null), decade(1).copy(pool = null, sort = null)), pool = null)
        val a = feed(pday(0)).rows; val b = feed(pday(3)).rows; val c = feed(pday(0), other).rows
        assertEquals(a, b); assertEquals(a, c)
        assertEquals(listOf("dec0", "dec1"), a.map { it.id })
        assertTrue(a.all { it.sortBy == null })
    }

    private fun configureWith(rotationDays: Int, rows: List<RowConfig>, pool: RowPool) {
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = rows, rowPools = listOf(pool), rotationDays = rotationDays))
    }

    @Test fun `a week layout holds seven days and a 3 day layout holds three`() {   // test 1 — 3 vs 7
        val rows = (0..4).map { decade(it) }; val pool = RowPool("p", shows = 2, minTitles = 1)
        configureWith(7, rows, pool)
        val week = (0..6).map { ids(pday(0, 7, it)) }
        assertEquals(1, week.toSet().size, "seven mornings, one Home")
        assertNotEquals(week.first(), ids(pday(1, 7)))
        configureWith(3, rows, pool)
        assertEquals(1, (0..2).map { ids(pday(0, 3, it)) }.toSet().size)
        assertNotEquals(ids(pday(0, 3)), ids(pday(1, 3)))
    }

    @Test fun `a weekly pool turns weekly under a 3 day layout`() {
        val weekly = RowPool("p", shows = 1, everyDays = 7, minTitles = 1)
        configureWith(3, (0..4).map { decade(it) }, weekly)
        val days = (0..6).map { ids(pday(0, 7, it)) }
        assertEquals(1, days.toSet().size, "one pick all week although the layout turns every 3 days")
        assertTrue((1..5).any { ids(pday(it, 7)) != days.first() })
    }

    @Test fun `a window wraps the new year and a windowed row is not a candidate outside it`() {   // test 5
        val w = RowWindow("12-15", "01-06")
        assertTrue(RowRotation.inWindow(w, 12, 31)); assertTrue(RowRotation.inWindow(w, 1, 2)); assertTrue(!RowRotation.inWindow(w, 1, 7))
        assertTrue(RowRotation.inWindow(w, 12, 15) && RowRotation.inWindow(w, 1, 6) && !RowRotation.inWindow(w, 12, 14))
        assertTrue(RowRotation.inWindow(null, 7, 1))
        configure(listOf(decade(0).copy(pool = null, window = w)), pool = null)
        assertEquals(listOf("dec0"), ids("2026-12-31")); assertEquals(listOf("dec0"), ids("2027-01-02")); assertTrue(ids("2027-01-07").isEmpty())
        assertEquals(listOf("dec0"), ids("2027-01-06").also { assertTrue(feed("2027-01-07", hour = 3).rows.isNotEmpty(), "03:00 on the 7th is still the 6th") })
        configure(listOf(decade(0).copy(window = w), decade(1)), RowPool("p", shows = 1, everyDays = null, minTitles = 1))
        assertTrue((10..20).all { ids("2027-01-" + it.toString().padStart(2, '0')) == listOf("dec1") }, "the closed-window row is never picked")
    }

    @Test fun `02-29 matches only in a leap year`() {
        val w = RowWindow("02-29", "02-29")
        assertTrue(RowRotation.inWindow(w, 2, 29)); assertTrue(!RowRotation.inWindow(w, 2, 28)); assertTrue(!RowRotation.inWindow(w, 3, 1))
        assertNull(RowRotation.monthDay("02-30")); assertNull(RowRotation.monthDay("2-1")); assertNull(RowRotation.monthDay("13-01"))
    }

    private fun problem(config: RaviloConfig) = configService.validate(config)

    @Test fun `every rejection gives its sentence`() {   // test 6
        val pools = listOf(RowPool("p"))
        fun sys(kind: RowKind, extra: RowConfig.() -> RowConfig) = RaviloConfig(rows = listOf(RowConfig(id = "s", kind = kind).extra()), rowPools = pools)
        for (kind in listOf(RowKind.CONTINUE, RowKind.NEWLY_ADDED, RowKind.RECOMMENDED)) {
            assertEquals(RowRotation.SYSTEM_ROW_PROBLEM, problem(sys(kind) { copy(pool = "p") }), "$kind pool")
            assertEquals(RowRotation.SYSTEM_ROW_PROBLEM, problem(sys(kind) { copy(window = RowWindow("01-01", "01-02")) }), "$kind window")
            assertEquals(RowRotation.SYSTEM_ROW_PROBLEM, problem(sys(kind) { copy(sort = RowSort("rotating")) }), "$kind rotating")
        }
        assertTrue(RowRotation.SYSTEM_ROW_PROBLEM.startsWith("Continue Watching, Newly Added and Recommended always show"))
        assertTrue(problem(RaviloConfig(rows = listOf(RowConfig(id = "c", kind = RowKind.CUSTOM, pool = "gone")), rowPools = pools))!!.contains("pool 'gone'"))
        assertEquals("Show between needs two dates as MM-DD.", problem(RaviloConfig(rows = listOf(RowConfig(id = "c", kind = RowKind.CUSTOM, window = RowWindow("1-1", "02-30"))))))
        val inCollection = RaviloConfig(channels = listOf(ChannelConfig(id = "ch", name = "Ch", rows = ChannelRowsConfig(mode = "custom",
            items = listOf(RowConfig(id = "x", kind = RowKind.CUSTOM, sort = RowSort("rotating")))))))
        assertEquals("Rotation and dates are for Home rows.", problem(inCollection))
        assertEquals("Rotation is every 3 or 7 days.", problem(RaviloConfig(rotationDays = 5)))
        assertEquals("Rotation is every 3 or 7 days.", problem(RaviloConfig(rowPools = listOf(RowPool("p", everyDays = 5)))))
        assertNull(problem(RaviloConfig(rotationDays = 7, rowPools = listOf(RowPool("p", everyDays = 3)))))
        assertEquals("Pool 'p' shows between 1 and 10 rows.", problem(RaviloConfig(rowPools = listOf(RowPool("p", name = "p", shows = 11)))))
        assertEquals("Pool ids must be unique.", problem(RaviloConfig(rowPools = listOf(RowPool("p"), RowPool("p")))))
        assertNull(problem(RaviloConfig(rows = listOf(RowConfig(id = "c", kind = RowKind.CUSTOM, pool = "p", window = RowWindow("12-15", "01-06"), sort = RowSort("rotating"))), rowPools = pools)))
    }

    @Test fun `a layout that never uses any of it saves without the new keys`() {   // FR-12 — cfgHash and the stored bytes hold
        val stored = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.encodeToString(RaviloConfig.serializer(), configService.normalize(RaviloConfig(rows = listOf(RowConfig(id = "c", kind = RowKind.CUSTOM)))))
        assertTrue("row_pools" !in stored && "rotation_days" !in stored && "\"pool\"" !in stored && "\"window\"" !in stored, stored)
    }
}
