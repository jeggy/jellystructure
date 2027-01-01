package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.tv.ChannelConfig
import dev.jellystructure.shared.tv.ChannelRowsConfig
import dev.jellystructure.shared.tv.ChannelSystemRows
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.SystemContinue
import dev.jellystructure.shared.tv.SystemNewly
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-5840 slice 2 (FR-2, FR-3) — what a viewer took out of their own Continue Watching row leaves it: on Home, on a collection
 * and on See all, before the cap, and comes back once a play moves the entry's activity past the later of `activity_at` and
 * `hidden_at`. Entirely offline: the canonical list is seeded through [HomeFeedService.continueSourceForTest]. The store's clock
 * stands at 1 000 and an entry's activity is `100 - position` until a test moves it.
 */
class HomeFeedContinueHiddenTest {
    private lateinit var dbPath: String
    private lateinit var db: JellystructureDb
    private lateinit var service: HomeFeedService
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService
    private lateinit var hidden: ContinueHiddenStore
    private val activity = mutableMapOf<String, Long>()

    private val device = DeviceData(
        deviceId = "dev1", deviceToken = "tok1", jellyfinUserId = "user1", jellyfinUsername = "user1",
        jellyfinUserToken = "jtok1", isAdmin = false,
    )
    private val other = device.copy(deviceId = "dev2", jellyfinUserId = "user2", jellyfinUsername = "user2")

    @BeforeTest
    fun setUp() {
        val suffix = getpid()
        dbPath = "/tmp/jellystructure-test-continuehidden-$suffix.db"
        db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-continuehidden-$suffix.toml")
        val jsTagStore = JsTagStore("/tmp/jellystructure-test-continuehidden-$suffix-tags.json")
        mediaStore = MediaStore(db, jsTagStore, configStore)
        val tvEventBus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, tvEventBus)
        val artwork = ArtworkDownloader(TmdbClient(configStore), Screengrabber())
        service = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, tvEventBus, artwork)
        hidden = ContinueHiddenStore(db, clock = { 1_000L })
        service.continueHidden = hidden
    }

    @AfterTest
    fun tearDown() {
        for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$suffix") }
    }

    private fun item(id: String, kind: MediaKind = MediaKind.MOVIE) = MediaItem(
        id = id, title = id, year = 2020, kind = kind, path = "/lib/$id", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
        scannedAt = 0L, episodes = emptyList(), genres = listOf("Action"), tags = emptyList(), jellyfinId = id,
    )

    private fun cont() = RowConfig(id = "continue", kind = RowKind.CONTINUE, title = "Continue Watching")

    private fun collection(id: String, custom: Boolean = false) = ChannelConfig(
        id = id, filterGenre = "Action",
        rows = if (custom) ChannelRowsConfig(mode = "custom", system = ChannelSystemRows(cont = SystemContinue(show = true))) else null,
    )

    /** Seeds the library and the canonical Continue list for [device] in the order given, each at `100 - position` unless moved. */
    private suspend fun seed(vararg items: MediaItem, as_: DeviceData = device) {
        for (i in items) mediaStore.addOrUpdate(i)
        items.forEachIndexed { n, mi -> if (mi.id !in activity) activity[mi.id] = 100L - n }
        service.continueSourceForTest = { items.map { mi -> Triple(mi, 10f, activity.getValue(mi.id)) } }
        service.refreshContinueListFor(as_)
    }

    private suspend fun rebuild(vararg items: MediaItem) {
        service.continueSourceForTest = { items.map { mi -> Triple(mi, 10f, activity.getValue(mi.id)) } }
        service.refreshContinueListFor(device)
    }

    private suspend fun homeIds(d: DeviceData = device) = service.getHomeFeed(d).rows.firstOrNull { it.kind == RowKind.CONTINUE }?.items?.map { it.id }
    private suspend fun channelIds(id: String) = service.getChannelFeed(device, id).rows.firstOrNull { it.kind == RowKind.CONTINUE }?.items?.map { it.id }
    private suspend fun seeAll(channelId: String? = null) = service.continueWatchingAll(device, channelId).map { it.id }

    @Test
    fun `Home and See all leave a hidden film out and the count follows`() = runBlocking {
        seed(item("a"), item("b"), item("c"))
        hidden.hide("user1", "b", activityAt = 99L)

        assertEquals(listOf("a", "c"), homeIds())
        assertEquals(listOf("a", "c"), seeAll())
        assertEquals(2, service.getHomeFeed(device).rows.first { it.kind == RowKind.CONTINUE }.seedTotalCount, "the See all tile counts what is left")
    }

    @Test
    fun `a hidden series leaves whether its card shows resume or next-up`() = runBlocking {
        val series = item("show", MediaKind.TV_SHOW)
        seed(item("film"), series)
        hidden.hide("user1", "show", activityAt = 99L)
        assertEquals(listOf("film"), homeIds())

        // The next-up card is the same entry with the episode that follows; the hide is on the series.
        rebuild(item("film"), series)
        assertEquals(listOf("film"), seeAll())
    }

    @Test
    fun `a hidden series' own page still resumes the episode its entry points at`() = runBlocking {
        service.continueEpisodeForTest = { id -> if (id == "show") "show-s01e02" else null }
        seed(item("film"), item("show", MediaKind.TV_SHOW))
        assertEquals(mapOf("show" to "show-s01e02"), service.continueEpisodes(device), "control: the pointer is there before the hide")
        hidden.hide("user1", "show", activityAt = 99L)

        assertEquals(listOf("film"), seeAll())
        // R306 reads the canonical list, not the filtered one: the page resumes what the row no longer shows.
        assertEquals(mapOf("show" to "show-s01e02"), service.continueEpisodes(device))
    }

    @Test
    fun `a Same as Home and a Custom collection leave a hidden title out too`() = runBlocking {
        seed(item("a"), item("b"))
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = listOf(cont()), channels = listOf(collection("inh"), collection("cust", custom = true))))
        hidden.hide("user1", "a", activityAt = 100L)

        assertEquals(listOf("b"), channelIds("inh"))
        assertEquals(listOf("b"), channelIds("cust"))
        assertEquals(listOf("b"), seeAll("inh"))
        assertEquals(listOf("b"), seeAll("cust"))
    }

    @Test
    fun `the cap counts after the viewer's filter`() = runBlocking {
        val five = (1..5).map { item("h$it") }
        val shown = (1..25).map { item("s$it") }
        seed(*(five + shown).toTypedArray())  // the hidden five are the newest
        for (h in five) hidden.hide("user1", h.id, activityAt = activity.getValue(h.id))

        val row = service.getHomeFeed(device).rows.first { it.kind == RowKind.CONTINUE }
        assertEquals((1..20).map { "s$it" }, row.items.map { it.id }, "a hidden title takes no slot")
        assertEquals(25, row.seedTotalCount)
        assertEquals(25, seeAll().size)
    }

    @Test
    fun `a list that hides every entry omits the row and a collection is not non-empty because of it`() = runBlocking {
        seed(item("only"))
        fun onlyContinue() = ChannelConfig(
            id = "only", filterGenre = "Action",
            rows = ChannelRowsConfig(mode = "custom", system = ChannelSystemRows(cont = SystemContinue(show = true), newly = SystemNewly(show = false))),
        )
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = listOf(cont()), channels = listOf(onlyContinue())))
        assertEquals(listOf("only"), service.getChannels(device).map { it.id }, "control: the Continue title is what keeps the collection on the rail")

        hidden.hide("user1", "only", activityAt = 100L)
        service.dropFeedCaches("user1")
        assertNull(homeIds(), "the row and its header are omitted")
        assertTrue(seeAll().isEmpty())
        assertTrue(service.getChannels(device).isEmpty())
    }

    @Test
    fun `another user of the same library still sees the title`() = runBlocking {
        seed(item("a"), item("b"))
        hidden.hide("user1", "a", activityAt = 100L)
        assertEquals(listOf("b"), homeIds())

        seed(item("a"), item("b"), as_ = other)
        assertEquals(listOf("a", "b"), homeIds(other))
    }

    @Test
    fun `a play that moves the activity past the threshold brings the title back and the rebuild deletes the row`() = runBlocking {
        seed(item("a"), item("b"))
        hidden.hide("user1", "b", activityAt = 99L)   // threshold = max(99, 1 000) = 1 000
        assertEquals(listOf("a"), homeIds())

        activity["b"] = 1_000L   // a progress report stamped at the hide: not a return
        rebuild(item("b"), item("a"))
        assertEquals(listOf("a"), seeAll().filter { it == "a" })
        assertEquals(1, db.continueHiddenQueries.forUser("user1").executeAsList().size, "the row is kept")

        activity["b"] = 1_001L   // a real play
        rebuild(item("b"), item("a"))
        assertEquals(listOf("b", "a"), seeAll(), "back at its true place, first")
        homeIds(); service.awaitRebuildsForTest()   // DEB-11828: the stale Home is answered at once and rebuilt behind the answer
        assertEquals(listOf("b", "a"), homeIds())
        assertEquals(0, db.continueHiddenQueries.forUser("user1").executeAsList().size, "FR-3: the rebuild deletes the row")
    }

    @Test
    fun `a progress report that lands just after the hide does not bring the title straight back`() = runBlocking {
        seed(item("a"), item("b"))
        hidden.hide("user1", "b", activityAt = 50L)
        activity["b"] = 900L   // later than activity_at, still not later than hidden_at (1 000)
        rebuild(item("a"), item("b"))
        assertEquals(listOf("a"), seeAll())
    }

    @Test
    fun `a row whose title left the list is kept and a later play brings it back`() = runBlocking {
        seed(item("a"), item("b"))
        hidden.hide("user1", "b", activityAt = 99L)

        rebuild(item("a"))   // b finished, or fell off at day 8
        assertEquals(1, db.continueHiddenQueries.forUser("user1").executeAsList().size, "kept")

        activity["b"] = 5_000L
        rebuild(item("b"), item("a"))
        assertEquals(listOf("b", "a"), seeAll())
        assertEquals(0, db.continueHiddenQueries.forUser("user1").executeAsList().size)
    }

    @Test
    fun `restoring a title shows it again at its true place`() = runBlocking {
        seed(item("a"), item("b"), item("c"))
        hidden.hide("user1", "a", activityAt = 100L)
        assertEquals(listOf("b", "c"), seeAll())
        hidden.restore("user1", "a")
        assertEquals(listOf("a", "b", "c"), seeAll())
    }
}
