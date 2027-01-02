package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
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
import dev.jellystructure.shared.tv.ChannelConfig
import dev.jellystructure.shared.tv.ChannelRowsConfig
import dev.jellystructure.shared.tv.ChannelSystemRows
import dev.jellystructure.shared.tv.Condition
import dev.jellystructure.shared.tv.ConditionGroup
import dev.jellystructure.shared.tv.QueryJoin
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.SystemContinue
import dev.jellystructure.shared.tv.SystemNewly
import dev.jellystructure.tmdb.TmdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-11828 (DEB-11796, FR-1 of home-answers-at-once) — a cached Home or collection page that is stale only by age, library version, day or the
 * play-state map is answered at once and rebuilt behind the answer, one rebuild per viewer, with `home_changed` when the rebuilt feed differs; a feed
 * built under other access or config, and one an explicit drop removed, is built before answering.
 */
class HomeFeedStaleWhileRebuildTest {
    private lateinit var dbPath: String
    private lateinit var configService: RaviloConfigService
    private lateinit var mediaStore: MediaStore
    private lateinit var home: HomeFeedService
    private lateinit var device: DeviceData
    private var clock = 1_000_000_000_000L
    private val pushes = mutableListOf<String>()
    private var rebuilds = 0

    @BeforeTest fun setUp() {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        dbPath = "/tmp/jellystructure-test-stalerebuild-${getpid()}.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-stalerebuild-${getpid()}.toml")
        mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-stalerebuild-${getpid()}-tags.json"), configStore)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
        home = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, bus, ArtworkDownloader(TmdbClient(configStore), Screengrabber()))
        device = RaviloDeviceService(db).loginDevice(deviceId = "tv-sr", deviceName = "TV", jellyfinUserId = "sr-user", jellyfinUsername = "sr-user",
            jellyfinUserToken = "t", isAdmin = false, isKids = false, appVersion = null, platform = "tv").first
        PlaystateCache.dropForTest("sr-user")
        PlaystateCache.replaceForTest("sr-user", emptyMap())
        runBlocking { for (i in 1..3) mediaStore.addOrUpdate(film("f$i", 2000 + i)) }
        configService.save(GLOBAL_USER_ID, config(title = "Fresh"))
        home.continueSourceForTest = { emptyList() }
        runBlocking { home.refreshContinueListFor(device) }
        home.clockMs = { clock }
        home.homeChangedSink = { pushes += it }
        home.rebuildHookForTest = { rebuilds++ }
    }
    @AfterTest fun tearDown() {
        PlaystateCache.dropForTest("sr-user")
        for (s in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$s") }
    }

    private fun film(id: String, year: Int) = MediaItem(
        id = id, title = "Film $id", year = year, kind = MediaKind.MOVIE, path = "/lib/$id.mkv", tmdbId = null, genres = listOf("Action"),
        originalLanguage = "en", posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, jellyfinId = "jf-$id", createdAt = year.toLong(),
    )

    private fun unplayed() = ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(Condition(facet = "played", op = "is_any_of", values = listOf("unplayed"))))))
    private fun config(title: String, channels: List<ChannelConfig> = emptyList()) =
        RaviloConfig(rows = listOf(RowConfig(id = "fresh", kind = RowKind.CUSTOM, title = title, order = 0, query = unplayed())), channels = channels)
    private fun channel() = ChannelConfig(id = "ch", name = "Ch", filterGenre = "Action", rows = ChannelRowsConfig(mode = "custom",
        items = listOf(RowConfig(id = "ch-row", kind = RowKind.GENRE, title = "")), system = ChannelSystemRows(cont = SystemContinue(show = false), newly = SystemNewly(show = false))))

    private fun ids() = runBlocking { home.getHomeFeed(device).rows.first { it.id == "fresh" }.items.map { it.id }.sorted() }
    private fun channelIds() = runBlocking { home.getChannelFeed(device, "ch").rows.first { it.id == "ch-row" }.items.map { it.id }.sorted() }
    private fun settle() = runBlocking { home.awaitRebuildsForTest(); delay(20) }
    private fun addFilm() = runBlocking { mediaStore.addOrUpdate(film("f4", 2004)) }
    private fun age() { clock += 6 * 60_000L }   // past FEED_TTL_MS

    @Test fun `a feed stale by library version is answered at once and the rebuild pushes once`() {
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3"), ids())
        addFilm()
        home.rebuildHookForTest = { rebuilds++; delay(300) }
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3"), ids(), "the cached feed, answered before the rebuild lands")
        assertTrue(pushes.isEmpty(), "nothing is pushed until the rebuild lands")
        settle()
        assertEquals(listOf("sr-user"), pushes)
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3", "jf-f4"), ids(), "the next read is the rebuilt feed")
        assertEquals(1, rebuilds)
    }

    @Test fun `a feed stale by age alone is answered at once and an equal rebuild sends no push`() {
        ids(); age()
        home.rebuildHookForTest = { rebuilds++; delay(100) }
        ids(); settle()
        assertEquals(1, rebuilds)
        assertTrue(pushes.isEmpty(), "the rebuilt feed equals the one served")
        assertEquals(1, rebuilds, "the rebuilt entry is fresh: the next read starts nothing")
        ids(); settle()
        assertEquals(1, rebuilds)
    }

    @Test fun `a feed stale by the day is answered at once`() {
        ids()
        home.dayClockMs = { clock + 2 * 86_400_000L }
        home.rebuildHookForTest = { rebuilds++; delay(100) }
        ids(); settle()
        assertEquals(1, rebuilds)
    }

    @Test fun `a feed built before the play-state map appeared is answered at once`() {
        PlaystateCache.dropForTest("sr-user")
        val cold = runBlocking { home.getHomeFeed(device) }   // built without the map: the played-facet row is not drawn
        assertTrue(cold.rows.none { it.id == "fresh" })
        PlaystateCache.replaceForTest("sr-user", mapOf("jf-f1" to CardPlayState(played = true)))
        home.rebuildHookForTest = { rebuilds++; delay(100) }
        assertTrue(runBlocking { home.getHomeFeed(device) }.rows.none { it.id == "fresh" }, "the cold feed, answered before the rebuild lands")
        settle()
        assertEquals(1, rebuilds)
        assertEquals(1, pushes.size)
        assertEquals(listOf("jf-f2", "jf-f3"), ids())
    }

    @Test fun `ten reads during one rebuild start one rebuild and send one push`() {
        ids(); addFilm()
        home.rebuildHookForTest = { rebuilds++; delay(300) }
        val answers = runBlocking { coroutineScope { (1..10).map { async { home.getHomeFeed(device).rows.first { it.id == "fresh" }.items.size } }.awaitAll() } }
        assertEquals(List(10) { 3 }, answers)
        settle()
        assertEquals(1, rebuilds)
        assertEquals(1, pushes.size)
    }

    @Test fun `a change of access is built before answering`() {
        ids(); addFilm()
        val restricted = device.copy(blockedTags = setOf("nothing-here"))
        val r = runBlocking { home.getHomeFeed(restricted).rows.first { it.id == "fresh" }.items.map { it.id }.sorted() }
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3", "jf-f4"), r, "built under the new access, not the cached feed")
        assertEquals(0, rebuilds); assertTrue(pushes.isEmpty())
    }

    @Test fun `a change of config is built before answering`() {
        ids()
        configService.save(GLOBAL_USER_ID, config(title = "Renamed"))
        val titles = runBlocking { home.getHomeFeed(device).rows.map { it.title } }
        assertTrue("Renamed" in titles && "Fresh" !in titles)
        assertEquals(0, rebuilds); assertTrue(pushes.isEmpty())
    }

    @Test fun `an explicit drop still builds before answering`() {
        ids(); addFilm()
        home.dropFeedCaches("sr-user")
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3", "jf-f4"), ids())
        assertEquals(0, rebuilds); assertTrue(pushes.isEmpty())
    }

    @Test fun `a stop during a rebuild is not overwritten by the rebuild's older feed`() {
        ids(); addFilm()
        home.rebuildHookForTest = { rebuilds++; delay(300) }
        ids()                                          // stale by version: the rebuild starts and waits
        home.dropFeedCaches("sr-user")                 // a stop lands meanwhile
        PlaystateCache.patch("sr-user", mapOf("jf-f1" to CardPlayState(played = true)))
        home.dropFeedCaches("sr-user")
        assertEquals(listOf("jf-f2", "jf-f3", "jf-f4"), ids(), "built after the drop, with the post-stop map")
        settle()
        assertEquals(listOf("jf-f2", "jf-f3", "jf-f4"), ids(), "the older rebuild did not store over it")
        assertTrue(pushes.isEmpty())
    }

    @Test fun `a failed rebuild leaves the cached feed standing and is not retried inside 30 s`() {
        ids(); addFilm()
        home.rebuildHookForTest = { rebuilds++; error("boom") }
        assertEquals(3, ids().size); settle()
        assertEquals(3, ids().size); settle()
        assertEquals(1, rebuilds, "the second read came inside the 30 s")
        assertTrue(pushes.isEmpty())
    }

    @Test fun `a collection page stale by library version is answered at once and pushes once`() {
        configService.save(GLOBAL_USER_ID, config("Fresh", listOf(channel())))
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3"), channelIds())
        addFilm()
        home.rebuildHookForTest = { rebuilds++; delay(300) }
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3"), channelIds(), "the cached page")
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3"), channelIds())
        settle()
        assertEquals(1, rebuilds)
        assertEquals(listOf("sr-user"), pushes)
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3", "jf-f4"), channelIds())
    }

    @Test fun `a collection page stale by age alone pushes nothing when it is unchanged`() {
        configService.save(GLOBAL_USER_ID, config("Fresh", listOf(channel())))
        channelIds(); age()
        home.rebuildHookForTest = { rebuilds++; delay(50) }
        channelIds(); settle()
        assertEquals(1, rebuilds)
        assertFalse(pushes.isNotEmpty())
    }

    // ── DEB-12207 (DEB-11796, FR-5 and FR-6; Acceptance 9 and 10) ───────────────────────────────────────────────

    private fun freshCards() = runBlocking { home.getHomeFeed(device).rows.first { it.id == "fresh" }.items.associate { it.id to it.watched } }

    @Test fun `a stop answers at once with the pre-stop rows and the new card state then pushes once then serves the post-stop row`() {
        assertEquals(mapOf("jf-f1" to false, "jf-f2" to false, "jf-f3" to false), freshCards())
        home.rebuildHookForTest = { rebuilds++; delay(300) }
        PlaystateCache.patch("sr-user", mapOf("jf-f1" to CardPlayState(played = true)))
        runBlocking { home.invalidatePlaystate(device, "jf-f1") }
        assertTrue(pushes.isEmpty(), "the push waits for the rebuilt feed")
        assertEquals(mapOf("jf-f1" to true, "jf-f2" to false, "jf-f3" to false), freshCards(), "the pre-stop rows, the card already marked")
        settle()
        assertEquals(listOf("sr-user"), pushes, "one push, once the rebuilt feed is cached")
        assertEquals(listOf("jf-f2", "jf-f3"), ids(), "the re-pull is the post-stop row")
        assertEquals(1, rebuilds)
    }

    @Test fun `a stop rebuilds the cached collection pages too and pushes once`() {
        configService.save(GLOBAL_USER_ID, config("Fresh", listOf(channel())))
        ids(); channelIds()
        addFilm()
        home.rebuildHookForTest = { delay(100) }
        runBlocking { home.invalidatePlaystate(device, "jf-f1") }
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3"), channelIds(), "the cached page until the rebuild lands")
        settle()
        assertEquals(listOf("sr-user"), pushes)
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3", "jf-f4"), channelIds())
        assertEquals(listOf("jf-f1", "jf-f2", "jf-f3", "jf-f4"), ids())
    }

    @Test fun `a stop whose rebuild fails keeps the old feed and still pushes`() {
        ids(); addFilm()
        home.rebuildHookForTest = { error("boom") }
        runBlocking { home.invalidatePlaystate(device, "jf-f1") }
        settle()
        assertEquals(listOf("sr-user"), pushes)
        assertEquals(3, ids().size)
    }

    @Test fun `a stop for a viewer with nothing cached pushes at once`() {
        runBlocking { home.invalidatePlaystate(device, "jf-f1") }
        assertEquals(listOf("sr-user"), pushes)
        assertEquals(0, rebuilds)
    }

    @Test fun `a second stop during a rebuild supersedes it and the two send one push`() {
        ids()
        home.rebuildHookForTest = { rebuilds++; delay(300) }
        PlaystateCache.patch("sr-user", mapOf("jf-f1" to CardPlayState(played = true)))
        runBlocking { home.invalidatePlaystate(device, "jf-f1") }
        delay100()
        PlaystateCache.patch("sr-user", mapOf("jf-f2" to CardPlayState(played = true)))
        runBlocking { home.invalidatePlaystate(device, "jf-f2") }
        settle()
        assertEquals(listOf("sr-user"), pushes, "the older rebuild's store was refused and it sent nothing")
        assertEquals(listOf("jf-f3"), ids(), "the newer rebuild is what stands")
        assertEquals(2, rebuilds)
    }

    private fun delay100() = runBlocking { delay(100) }

    /** Every build that was read over 1 s writes one FR-2 line; a clock that moves 2 s per reading makes every build one, so the lines are the builds. */
    private fun countBuildLines(kind: String): () -> Int {
        var t = 0L
        home.buildClock = { t += 2_000; t }
        val lines = dev.jellystructure.ops.LockedMap<String, Int>()   // the sink runs on the build's own thread
        home.buildLogSink = { if (it.startsWith("$kind built in")) lines.update("n") { n -> (n ?: 0) + 1 } }
        return { lines["n"] ?: 0 }
    }

    @Test fun `three reads that must build share one build`() {
        val builds = countBuildLines("home")
        val answers = runBlocking { coroutineScope { (1..3).map { async { home.getHomeFeed(device).rows.first { it.id == "fresh" }.items.size } }.awaitAll() } }
        assertEquals(List(3) { 3 }, answers)
        assertEquals(1, builds(), "one build, and one FR-2 line, for the viewer's Home, not three")
    }

    @Test fun `three reads of a collection page that must build share one build`() {
        configService.save(GLOBAL_USER_ID, config("Fresh", listOf(channel())))
        val builds = countBuildLines("channel")
        val answers = runBlocking { coroutineScope { (1..3).map { async { home.getChannelFeed(device, "ch").rows.first { it.id == "ch-row" }.items.size } }.awaitAll() } }
        assertEquals(List(3) { 3 }, answers)
        assertEquals(2, builds(), "one build of the page's content and one of the rail, each with one FR-2 line; three reads would write six")
    }
}
