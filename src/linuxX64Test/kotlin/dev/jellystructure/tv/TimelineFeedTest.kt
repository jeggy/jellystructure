package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.ChannelConfig
import dev.jellystructure.shared.tv.ChannelLayout
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.HomeFeed
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.TimelineDefaults
import dev.jellystructure.shared.tv.TimelineGroup
import dev.jellystructure.shared.tv.TimelineOrder
import dev.jellystructure.shared.tv.effectiveQuery
import dev.jellystructure.shared.tv.offersSeeAll
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
 * DEB-11097 (DEB-11072 FR-3, FR-4) — a Timeline collection's feed: `timeline` holds every title the viewer may see with its recorded date and
 * runtime, the rows an app that predates Timeline draws are Continue Watching, one row per band and an uncapped Undated row, the collection is off
 * the rail for a viewer with nothing in it, and a Rows collection is exactly what it was. Stand-in titles only.
 */
class TimelineFeedTest {
    private lateinit var dbPath: String
    private lateinit var service: HomeFeedService
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService

    private val device = DeviceData(
        deviceId = "dev1", deviceToken = "tok1", jellyfinUserId = "user1", jellyfinUsername = "user1",
        jellyfinUserToken = "jtok1", isAdmin = false,
    )
    private val wire = Json { ignoreUnknownKeys = true }

    @BeforeTest
    fun setUp() {
        val suffix = getpid()
        dbPath = "/tmp/jellystructure-test-timeline-$suffix.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-timeline-$suffix.toml")
        val jsTagStore = JsTagStore("/tmp/jellystructure-test-timeline-$suffix-tags.json")
        mediaStore = MediaStore(db, jsTagStore, configStore)
        val tvEventBus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, tvEventBus)
        val artwork = ArtworkDownloader(TmdbClient(configStore), Screengrabber())
        service = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, tvEventBus, artwork)
    }

    @AfterTest
    fun tearDown() {
        for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$suffix") }
    }

    private fun home(id: String, recorded: String?, runtime: Int? = null, tags: List<String> = listOf("family"), durationMs: Long? = null) = MediaItem(
        id = id, title = id, year = recorded?.take(4)?.toInt(), kind = MediaKind.HOME_VIDEO, path = "/home/$id.mp4", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null,
        tracks = durationMs?.let { listOf(Track(0, "0:v:0", TrackKind.VIDEO, "h264", null, null, true, false, durationMs = it)) } ?: emptyList(),
        issueCount = 0, scannedAt = 0L, episodes = emptyList(), tags = tags, jellyfinId = id, runtime = runtime, recorded = recorded,
    )

    private fun film(id: String, year: Int) = MediaItem(
        id = id, title = id, year = year, kind = MediaKind.MOVIE, path = "/movies/$id.mkv", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
        scannedAt = 0L, episodes = emptyList(), tags = listOf("family"), jellyfinId = id, runtime = 100,
    )

    private fun collection(id: String, layout: ChannelLayout, defaults: TimelineDefaults = TimelineDefaults(), cont: Boolean = true) =
        ChannelConfig(id = id, name = "Home movies", filterTag = "family", layout = layout, timeline = defaults.copy(continueWatching = cont))

    private suspend fun save(vararg channels: ChannelConfig) = configService.save(GLOBAL_USER_ID, RaviloConfig(channels = channels.toList()))
    private suspend fun feed(id: String) = service.getChannelFeed(device, id)
    private fun encode(feed: HomeFeed) = wire.encodeToString(feed)

    @Test
    fun `a Timeline collection's feed carries every visible title with its recorded date and runtime`() = runBlocking {
        mediaStore.addOrUpdate(home("beach", "2019-07-14", durationMs = 754_000))
        mediaStore.addOrUpdate(home("steps", "2019-03", runtime = 2))
        mediaStore.addOrUpdate(home("tape", null))
        mediaStore.addOrUpdate(film("pic", 2004))
        mediaStore.addOrUpdate(home("elsewhere", "2010", tags = listOf("other")))
        save(collection("tl", ChannelLayout.TIMELINE, TimelineDefaults(TimelineOrder.OLDEST, TimelineGroup.DECADE)))

        val f = feed("tl")
        val t = assertNotNull(f.timeline)
        assertEquals(TimelineOrder.OLDEST, t.order)
        assertEquals(TimelineGroup.DECADE, t.group)
        assertEquals(setOf("beach", "steps", "tape", "pic"), t.items.map { it.id }.toSet(), "a title outside the collection's filter is not in it")
        val byId = t.items.associateBy { it.id }
        assertEquals("2019-07-14", byId.getValue("beach").recorded)
        assertEquals(754, byId.getValue("beach").runtimeSeconds, "the file's own length wins")
        assertEquals(120, byId.getValue("steps").runtimeSeconds, "the scanned runtime in minutes, as seconds")
        assertNull(byId.getValue("tape").recorded, "an undated home video has no recorded date")
        assertEquals("2004", byId.getValue("pic").recorded, "a film is placed by its year, at year precision")
        assertTrue(f.heroes.isEmpty(), "a Timeline collection has no hero")
        assertTrue(f.rows.none { it.kind == RowKind.NEWLY_ADDED || it.recommendations }, "no Newly added and no Recommended")
    }

    @Test
    fun `the rows for an app that predates Timeline are one row per band in the default order and group then Undated`() = runBlocking {
        for (id in listOf("a", "b")) mediaStore.addOrUpdate(home(id, "2019-0${if (id == "a") 5 else 6}-01"))
        mediaStore.addOrUpdate(home("c", "2016"))
        mediaStore.addOrUpdate(home("d", "1998"))
        mediaStore.addOrUpdate(home("u1", null))
        mediaStore.addOrUpdate(home("u2", null))
        save(collection("tl", ChannelLayout.TIMELINE, TimelineDefaults(TimelineOrder.NEWEST, TimelineGroup.FIVE_YEARS)))

        val f = feed("tl")
        assertEquals(listOf("2015–2019", "1995–1999", "Undated"), f.rows.map { it.title })
        assertEquals(listOf("b", "a", "c"), f.rows[0].items.map { it.id }, "newest first inside a band")
        assertNull(f.rows[0].seedQuery, "a band within the cap has no See all")
        assertEquals(listOf("u1", "u2"), f.rows[2].items.map { it.id })
        assertNull(f.rows[2].seedQuery, "the Undated row has no See all")
        assertTrue(f.rows.none { it.kind == RowKind.CONTINUE }, "nothing in progress, so no Continue Watching")
    }

    @Test
    fun `a band over 30 videos carries 30 and offers See all seeded by the collection's query and the band's year range`() = runBlocking {
        for (i in 1..32) mediaStore.addOrUpdate(home("v$i", "2016-${(i % 12 + 1).toString().padStart(2, '0')}-${(i % 27 + 1).toString().padStart(2, '0')}"))
        for (i in 1..35) mediaStore.addOrUpdate(home("u$i", null))
        save(collection("tl", ChannelLayout.TIMELINE))

        val f = feed("tl")
        val band = f.rows.first { it.title == "2015–2019" }
        assertEquals(30, band.items.size)
        assertEquals(32, band.seedTotalCount, "the See all tile counts the whole band")
        val seed = assertNotNull(band.seedQuery)
        val own = collection("tl", ChannelLayout.TIMELINE).effectiveQuery()
        val years = ConditionGroup(QueryJoin.AND, children = listOf(Condition("year", "is_any_of", listOf("2015", "2019"))))
        assertEquals(ConditionGroup(QueryJoin.AND, children = listOf(own, years)), seed)
        assertTrue(band.offersSeeAll())
        assertEquals(35, f.rows.first { it.title == "Undated" }.items.size, "the Undated row is uncapped")
    }

    @Test
    fun `Group None gives one row titled with the collection's name then Undated`() = runBlocking {
        mediaStore.addOrUpdate(home("a", "2019")); mediaStore.addOrUpdate(home("b", null))
        save(collection("tl", ChannelLayout.TIMELINE, TimelineDefaults(group = TimelineGroup.NONE)))

        assertEquals(listOf("Home movies", "Undated"), feed("tl").rows.map { it.title })
    }

    @Test
    fun `Continue Watching is the first row when it is on and the viewer has something in the collection`() = runBlocking {
        val a = home("a", "2019"); val b = home("b", "2016")
        mediaStore.addOrUpdate(a); mediaStore.addOrUpdate(b)
        service.continueSourceForTest = { listOf(Triple(b, 10f, 100L)) }
        service.refreshContinueListFor(device)

        save(collection("on", ChannelLayout.TIMELINE), collection("off", ChannelLayout.TIMELINE, cont = false))
        assertEquals(listOf("continue", "timeline-f2015"), feed("on").rows.map { it.id })
        assertEquals(RowKind.CONTINUE, feed("on").rows[0].kind)
        assertEquals(listOf("b"), feed("on").rows[0].items.map { it.id })
        assertEquals(listOf("timeline-f2015"), feed("off").rows.map { it.id }, "Continue Watching off")
    }

    @Test
    fun `the band titles are in the viewer's language`() = runBlocking {
        mediaStore.addOrUpdate(home("a", "2013")); mediaStore.addOrUpdate(home("b", null))
        save(collection("tl", ChannelLayout.TIMELINE, TimelineDefaults(group = TimelineGroup.DECADE)))

        assertEquals(listOf("2010s", "Undated"), feed("tl").rows.map { it.title })
        val da = device.copy(appLanguage = "da")
        assertEquals(listOf("2010'erne", "Udateret"), service.getChannelFeed(da, "tl").rows.map { it.title })
    }

    @Test
    fun `the rail carries each collection's layout and hides a Timeline collection from a viewer who may see none of it`() = runBlocking {
        mediaStore.addOrUpdate(home("a", "2019"))
        // A Rows collection is on the rail only while it has a row to show: Newly Added gives it one.
        configService.save(GLOBAL_USER_ID, RaviloConfig(
            rows = listOf(RowConfig(id = "newly", kind = RowKind.NEWLY_ADDED)),
            channels = listOf(collection("tl", ChannelLayout.TIMELINE), collection("rows", ChannelLayout.ROWS)),
        ))

        assertEquals(mapOf("tl" to ChannelLayout.TIMELINE, "rows" to ChannelLayout.ROWS), service.getChannels(device).associate { it.id to it.layout })
        val blocked = device.copy(deviceId = "dev2", jellyfinUserId = "user2", blockedTags = setOf("family"))
        assertTrue(service.getChannels(blocked).none { it.id == "tl" }, "R228: a collection with nothing the viewer may see is not on the rail")
        assertTrue(service.getChannelFeed(blocked, "tl").timeline?.items.orEmpty().isEmpty())
    }

    @Test
    fun `a Rows collection's feed is what it was - no timeline and no new field on a card`() = runBlocking {
        mediaStore.addOrUpdate(home("a", "2019")); mediaStore.addOrUpdate(film("pic", 2004))
        save(collection("rows", ChannelLayout.ROWS))

        val f = feed("rows")
        assertNull(f.timeline)
        val json = encode(f)
        for (key in listOf("\"timeline\"", "\"recorded\"", "\"runtime_seconds\"", "\"people\"")) assertFalse(key in json, "$key must not appear in a Rows collection's feed: $json")
        // The one addition on the wire a Rows collection carries is its own `"layout":"ROWS"` on the rail.
        assertEquals(json, encode(f.copy(timeline = null)))
    }

    @Test
    fun `an old-shape client model decodes a Timeline feed and its channels`() = runBlocking {
        mediaStore.addOrUpdate(home("a", "2019", durationMs = 60_000)); mediaStore.addOrUpdate(home("u", null))
        save(collection("tl", ChannelLayout.TIMELINE))

        val json = encode(feed("tl"))
        val old = wire.decodeFromString<OldHomeFeed>(json)
        assertEquals(listOf("2015–2019", "Undated"), old.rows.map { it.title })
        assertEquals(listOf("a"), old.rows[0].items.map { it.id })
        assertEquals(listOf("tl"), old.channels.map { it.id })
        // …and the current model reads its own output back through the app-side decoder.
        val back = RaviloWireJson.decodeFromString<HomeFeed>(json)
        assertEquals(2, assertNotNull(back.timeline).items.size)
        assertEquals(ChannelLayout.TIMELINE, back.channels.single().layout)
    }

    @Test
    fun `a layout value an app does not know is read as Rows`() {
        val ch = RaviloWireJson.decodeFromString<dev.jellystructure.shared.tv.Channel>("""{"id":"x","name":"X","logo_url":null,"brand_color":null,"layout":"CAROUSEL"}""")
        assertEquals(ChannelLayout.ROWS, ch.layout)
    }

    @Test
    fun `a collection saved before layouts existed is Rows`() {
        val ch = Json { ignoreUnknownKeys = true }.decodeFromString<ChannelConfig>("""{"id":"old","name":"Old"}""")
        assertEquals(ChannelLayout.ROWS, ch.layout)
        assertEquals(TimelineDefaults(TimelineOrder.NEWEST, TimelineGroup.FIVE_YEARS, true), ch.timeline)
    }

    @Test
    fun `the admin's undated count counts a collection's titles with no recorded date`() = runBlocking {
        mediaStore.addOrUpdate(home("a", "2019")); mediaStore.addOrUpdate(home("u1", null)); mediaStore.addOrUpdate(home("u2", null))
        mediaStore.addOrUpdate(home("elsewhere", null, tags = listOf("other")))
        val cfg = RaviloConfig(channels = listOf(collection("tl", ChannelLayout.TIMELINE)))
        assertEquals(2, service.undatedCount(cfg, GLOBAL_USER_ID, "tl"))
        assertNull(service.undatedCount(cfg, GLOBAL_USER_ID, "missing"))
    }

    // The old app's own shape: only what Phase-R318-era builds read, so an additive field that broke it would fail here.
    @Serializable private data class OldCard(val id: String, val title: String, val year: Int?)
    @Serializable private data class OldRow(val id: String, val title: String, val kind: String = "CUSTOM", val items: List<OldCard>)
    @Serializable private data class OldChannel(val id: String, val name: String, @SerialName("brand_color") val brandColor: String?, val style: String = "TEXT")
    @Serializable private data class OldHomeFeed(val heroes: List<kotlinx.serialization.json.JsonElement>, val channels: List<OldChannel>, val rows: List<OldRow>)
}
