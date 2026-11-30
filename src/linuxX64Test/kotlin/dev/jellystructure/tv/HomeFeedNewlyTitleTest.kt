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

/**
 * DEB-6513 (FR-1..FR-5, FR-7) — a Custom collection's Newly Added system row can carry its own name. Merged it is one row
 * titled exactly T, split it is `T — Movies` / `T — Series`, and with no name it is today's titles. Ids and card lists never
 * move, and an Inherit collection, Home and a user's layout ignore a stored name. The stand-in name is `Nýtt`.
 */
class HomeFeedNewlyTitleTest {
    private lateinit var dbPath: String
    private lateinit var service: HomeFeedService
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService

    private val device = DeviceData(
        deviceId = "dev1", deviceToken = "tok1", jellyfinUserId = "user1", jellyfinUsername = "user1",
        jellyfinUserToken = "jtok1", isAdmin = false,
    )

    @BeforeTest
    fun setUp() {
        val suffix = getpid()
        dbPath = "/tmp/jellystructure-test-newlytitle-$suffix.db"
        val db = createDatabase(dbPath)
        val configStore = ConfigStore("/tmp/jellystructure-test-newlytitle-$suffix.toml")
        val jsTagStore = JsTagStore("/tmp/jellystructure-test-newlytitle-$suffix-tags.json")
        mediaStore = MediaStore(db, jsTagStore, configStore, pinnedNowSec = { 1_700_000_000L })
        val tvEventBus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, tvEventBus)
        val artwork = ArtworkDownloader(TmdbClient(configStore), Screengrabber())
        service = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, tvEventBus, artwork)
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

    private fun collection(id: String, custom: Boolean, title: String?, merge: Boolean) = ChannelConfig(
        id = id, filterGenre = "Action",
        rows = if (custom) ChannelRowsConfig(mode = "custom", system = ChannelSystemRows(cont = SystemContinue(show = false), newly = SystemNewly(show = true, merge = merge, title = title))) else null,
    )

    private data class Shown(val id: String, val title: String, val cards: List<String>)

    private fun List<dev.jellystructure.shared.tv.Row>.newly() = filter { it.kind == RowKind.NEWLY_ADDED }.map { Shown(it.id, it.title, it.items.map { c -> c.id }) }
    private suspend fun channel(id: String) = service.getChannelFeed(device, id).rows.newly()
    private suspend fun home() = service.getHomeFeed(device).rows.newly()

    private suspend fun seedAndSave(title: String?, merge: Boolean, custom: Boolean = true) {
        for (i in listOf(item("film"), item("kidfilm"), item("drama", MediaKind.TV_SHOW))) mediaStore.addOrUpdate(i)
        configService.save(GLOBAL_USER_ID, RaviloConfig(
            rows = listOf(RowConfig(id = "newly-all", kind = RowKind.NEWLY_ADDED, order = 0)),
            channels = listOf(collection("c", custom, title, merge)),
        ))
    }

    @Test
    fun `merged row is titled exactly the stored name`() = runBlocking {
        seedAndSave("Nýtt", merge = true)
        assertEquals(listOf(Shown("newly-added", "Nýtt", listOf("drama", "film", "kidfilm"))), channel("c"))
    }

    @Test
    fun `split rows are the name plus Movies and Series`() = runBlocking {
        seedAndSave("Nýtt", merge = false)
        assertEquals(
            listOf(Shown("newly-added-movies", "Nýtt — Movies", listOf("film", "kidfilm")), Shown("newly-added-series", "Nýtt — Series", listOf("drama"))),
            channel("c"),
        )
    }

    @Test
    fun `no name keeps today's three titles and a name changes only the title string`() = runBlocking {
        seedAndSave(null, merge = false)
        val plainSplit = channel("c")
        assertEquals(listOf("Movies — Newly Added", "Series — Newly Added"), plainSplit.map { it.title })

        seedAndSave("Nýtt", merge = false)
        val namedSplit = channel("c")
        assertEquals(plainSplit.map { it.id to it.cards }, namedSplit.map { it.id to it.cards }, "ids and card lists are untouched")

        seedAndSave(null, merge = true)
        val plainMerged = channel("c")
        assertEquals(listOf("Newly Added"), plainMerged.map { it.title })
        seedAndSave("Nýtt", merge = true)
        assertEquals(plainMerged.map { it.id to it.cards }, channel("c").map { it.id to it.cards })
    }

    @Test
    fun `an Inherit collection and Home ignore a stored name`() = runBlocking {
        for (i in listOf(item("film"), item("drama", MediaKind.TV_SHOW))) mediaStore.addOrUpdate(i)
        val inherit = collection("inh", custom = false, title = null, merge = false).copy(
            rows = ChannelRowsConfig(mode = "inherit", system = ChannelSystemRows(newly = SystemNewly(title = "Nýtt"))),
        )
        configService.save(GLOBAL_USER_ID, RaviloConfig(
            rows = listOf(RowConfig(id = "newly-all", kind = RowKind.NEWLY_ADDED, order = 0)),
            channels = listOf(inherit),
        ))

        assertEquals(listOf("newly-all-movies", "newly-all-series"), home().map { it.id })
        assertEquals(false, home().any { it.title.contains("Nýtt") })
        assertEquals(false, channel("inh").any { it.title.contains("Nýtt") }, "Same as Home does not read the Custom block's name")
    }

    @Test
    fun `saving trims then blanks to null and cuts to 60 characters`() {
        fun saved(t: String?) = configService.normalize(RaviloConfig(channels = listOf(collection("c", true, t, false)))).channels.single().rows!!.system.newly.title
        assertEquals("Nýtt", saved("  Nýtt  "))
        assertEquals(null, saved("   "))
        assertEquals(null, saved(null))
        assertEquals("a".repeat(60), saved("a".repeat(70)))
    }
}
