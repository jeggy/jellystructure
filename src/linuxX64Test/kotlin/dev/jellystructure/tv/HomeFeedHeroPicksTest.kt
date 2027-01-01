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
import dev.jellystructure.model.ImdbRating
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.HeroConfig
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RowRotation
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.io.files.Path
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-9691 (DEB-9684, FR-13; FR-14 tests 7 and 9) — rotating hero picks: rated, unstarted, backdropped titles before the curated heroes. */
class HomeFeedHeroPicksTest {
    private lateinit var dbPath: String
    private lateinit var root: String
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService
    private lateinit var home: HomeFeedService
    private lateinit var device: dev.jellystructure.auth.DeviceData
    private lateinit var other: dev.jellystructure.auth.DeviceData

    @BeforeTest fun setUp() {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        dbPath = "/tmp/jellystructure-test-heropicks-${getpid()}.db"
        root = "/tmp/jellystructure-test-heropicks-${getpid()}-lib"
        platform.posix.mkdir(root, 0b111111111u)
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-heropicks-${getpid()}.toml")
        runBlocking { configStore.update(configStore.current.copy(general = configStore.current.general.copy(timezone = "UTC"))) }
        mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-heropicks-${getpid()}-tags.json"), configStore)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
        home = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, bus, ArtworkDownloader(TmdbClient(configStore), Screengrabber()))
        val devices = RaviloDeviceService(db)
        fun login(user: String) = devices.loginDevice(deviceId = "tv-$user", deviceName = "TV", jellyfinUserId = user, jellyfinUsername = user,
            jellyfinUserToken = "t", isAdmin = false, isKids = false, appVersion = null, platform = "tv").first
        device = login("hp-u1"); other = login("hp-u2")
        for (u in listOf("hp-u1", "hp-u2")) PlaystateCache.replaceForTest(u, emptyMap())
        runBlocking {
            // Eight rated films with a backdrop, so a pick of two has four periods before it repeats.
            for (i in 1..8) mediaStore.addOrUpdate(film("r$i", rating = 8.0 + i / 100.0, backdrop = true))
        }
    }
    @AfterTest fun tearDown() {
        for (u in listOf("hp-u1", "hp-u2")) PlaystateCache.dropForTest(u)
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") }
        platform.posix.system("rm -rf $root")
    }

    private fun film(id: String, rating: Double? = 8.0, votes: Long = 5_000, backdrop: Boolean = true, kind: MediaKind = MediaKind.MOVIE): MediaItem {
        platform.posix.mkdir("$root/$id", 0b111111111u)
        if (backdrop) dev.jellystructure.io.FileIo.writeBytes(Path("$root/$id/fanart.jpg"), byteArrayOf(1, 2, 3))
        val path = if (kind == MediaKind.TV_SHOW) "$root/$id" else "$root/$id/$id.mkv"
        return MediaItem(
            id = id, title = "Film $id", year = 2001, kind = kind, path = path, tmdbId = null,
            originalLanguage = "en", posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L,
            jellyfinId = "jf-$id", createdAt = 1L, imdbRating = rating?.let { ImdbRating(it, votes, 0L) },
        )
    }
    private fun series(id: String, rating: Double = 8.5) = film(id, rating, kind = MediaKind.TV_SHOW).copy(
        episodes = listOf(Episode(filename = "$id-e1.mkv", path = "$root/$id/$id-e1.mkv", seasonNumber = 1, episodeNumber = 1, tracks = emptyList(), issueCount = 0, jellyfinId = "jf-$id-e1")),
    )

    private fun at(date: String) = LocalDate.parse(date).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() + 12 * 3_600_000L
    /** The first morning of rotation period [k] (counted from an arbitrary base); [offset] moves inside it. */
    private fun pday(k: Int, n: Int = 3, offset: Int = 0): String {
        val base = (LocalDate.parse("2026-12-01").toEpochDays() / n + 1) * n
        return LocalDate.fromEpochDays(base + k * n + offset).toString()
    }

    private fun configure(daily: Int, heroes: List<String> = emptyList(), rotationDays: Int = 3) =
        configService.save(GLOBAL_USER_ID, RaviloConfig(heroes = heroes.mapIndexed { i, id -> HeroConfig(itemId = id, order = i, tagline = "curated") }, heroDaily = daily, rotationDays = rotationDays))

    private fun heroes(date: String, who: dev.jellystructure.auth.DeviceData = device) = runBlocking {
        home.dayClockMs = { at(date) }
        home.dropFeedCaches(who.jellyfinUserId)
        home.getHomeFeed(who).heroes
    }
    private fun heroIds(date: String, who: dev.jellystructure.auth.DeviceData = device) = heroes(date, who).map { it.item.id }

    @Test fun `hero_daily 3 puts three rated unstarted titles before the curated ones and they change with the period`() {   // test 7
        configure(3, heroes = listOf("jf-r1"))
        val first = heroes(pday(0))
        assertEquals(4, first.size)
        assertEquals("jf-r1", first.last().item.id, "the curated hero follows the picks")
        assertEquals("curated", first.last().taglineKicker)
        val picks = first.take(3)
        assertEquals(3, picks.map { it.item.id }.toSet().size)
        assertTrue(picks.none { it.item.id == "jf-r1" }, "a curated title is not also a pick")
        assertTrue(picks.all { it.badge == null && it.taglineKicker == null && it.logoUrl != null }, "a pick is dressed like the auto mode")
        for (d in 1..2) assertEquals(first.map { it.item.id }, heroIds(pday(0, offset = d)), "the picks stay for the whole period")
        assertNotEquals(picks.map { it.item.id }, heroIds(pday(1)).take(3), "the next period turns them")
    }

    @Test fun `with no curated heroes the picks stand alone and the auto mode is not used`() {
        configure(2)
        assertEquals(2, heroes(pday(0)).size)
        assertTrue(heroes(pday(0)).all { it.badge == null })
    }

    @Test fun `four periods cover the candidates and two viewers get different picks`() {
        configure(2)
        val seen = (0..3).flatMap { heroIds(pday(it)) }
        assertEquals(8, seen.toSet().size, "four periods of two cover all eight before any repeats")
        assertNotEquals((0..3).map { heroIds(pday(it)) }, (0..3).map { heroIds(pday(it), other) })
    }

    @Test fun `a weekly layout holds the picks for seven days`() {
        configure(2, rotationDays = 7)
        val first = heroIds(pday(0, 7))
        for (d in 1..6) assertEquals(first, heroIds(pday(0, 7, d)))
        assertNotEquals(first, heroIds(pday(1, 7)))
    }

    @Test fun `a started or played title is never a pick and a series with one played episode is left out`() {
        runBlocking { mediaStore.addOrUpdate(series("s1")); mediaStore.addOrUpdate(series("s2")) }
        PlaystateCache.replaceForTest("hp-u1", mapOf("jf-r1" to CardPlayState(resumeMs = 5_000), "jf-r2" to CardPlayState(played = true), "jf-s1-e1" to CardPlayState(played = true)))
        configure(5)
        val all = (0..5).flatMap { heroIds(pday(it)) }.toSet()
        assertTrue("jf-r1" !in all && "jf-r2" !in all && "jf-s1" !in all, all.toString())
        assertTrue("jf-s2" in all, "an untouched series is a candidate")
        assertTrue("jf-r1" in (0..5).flatMap { heroIds(pday(it), other) }, "another viewer has not started it")
    }

    @Test fun `a title the rule leaves out is never a pick`() {
        runBlocking {
            mediaStore.addOrUpdate(film("low", rating = 7.4)); mediaStore.addOrUpdate(film("edge", rating = 7.5))
            mediaStore.addOrUpdate(film("thin", rating = 9.0, votes = 199)); mediaStore.addOrUpdate(film("unrated", rating = null))
            mediaStore.addOrUpdate(film("nobackdrop", backdrop = false))
            mediaStore.addOrUpdate(film("homevid", kind = MediaKind.HOME_VIDEO)); mediaStore.addOrUpdate(film("mv", kind = MediaKind.MUSIC_VIDEO))
        }
        configure(5)
        val all = (0..12).flatMap { heroIds(pday(it)) }.toSet()
        assertTrue("jf-edge" in all, "7.5 is rated well enough")
        for (id in listOf("low", "thin", "unrated", "nobackdrop", "homevid", "mv")) assertTrue("jf-$id" !in all, "$id is not a candidate")
    }

    @Test fun `no playstate map means no picks and the heroes are served as today`() {
        PlaystateCache.dropForTest("hp-u1")
        configure(3, heroes = listOf("jf-r1"))
        assertEquals(listOf("jf-r1"), heroIds(pday(0)))
        configure(3)
        assertEquals(5, heroIds(pday(0)).size, "no curated heroes and no map: the auto mode")
        PlaystateCache.replaceForTest("hp-u1", emptyMap())
        runBlocking { home.getHomeFeed(device); home.awaitRebuildsForTest() }   // DEB-11828: the cold feed is answered once more, and rebuilt behind the answer
        assertEquals(3, runBlocking { home.getHomeFeed(device).heroes.size }, "a feed cached cold is not served once the map exists")
    }

    @Test fun `hero_daily 0 serves exactly today's heroes and the key is not saved`() {   // test 7
        configure(0, heroes = listOf("jf-r1", "jf-r2"))
        assertEquals(listOf("jf-r1", "jf-r2"), heroIds(pday(0)))
        configure(0)
        assertEquals(5, heroIds(pday(0)).size)
        val stored = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.encodeToString(RaviloConfig.serializer(), configService.normalize(RaviloConfig()))
        assertTrue("hero_daily" !in stored, stored)
    }

    @Test fun `the count is 0 to 5 and any other is a 400 with its sentence`() {
        assertEquals("Rotating hero picks are 0 to 5.", configService.validate(RaviloConfig(heroDaily = 6)))
        assertEquals("Rotating hero picks are 0 to 5.", configService.validate(RaviloConfig(heroDaily = -1)))
        for (k in 0..5) assertNull(configService.validate(RaviloConfig(heroDaily = k)))
        assertEquals(5, RowRotation.MAX_HERO_PICKS)
    }

    @Test fun `a served pick decodes as an ordinary hero in the floor app's DTOs`() {   // test 9 — the wire is unchanged
        configure(2)
        val wire = kotlinx.serialization.json.Json { encodeDefaults = true }.encodeToString(dev.jellystructure.shared.tv.HomeFeed.serializer(), runBlocking {
            home.dayClockMs = { at(pday(0)) }; home.dropFeedCaches("hp-u1"); home.getHomeFeed(device)
        })
        val decoded = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(dev.jellystructure.shared.tv.HomeFeed.serializer(), wire)
        assertEquals(2, decoded.heroes.size)
        assertTrue(decoded.heroes.all { it.item.id.startsWith("jf-") && it.backdropUrl.isNotBlank() })
    }
}
