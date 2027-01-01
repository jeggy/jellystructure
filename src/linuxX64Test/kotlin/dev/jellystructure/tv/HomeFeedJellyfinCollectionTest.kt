package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.DeviceIdentityRegistry
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.FakeJellyfinCollections
import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.media.JellyfinCollections
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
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
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * DEB-7144 (FR-1..FR-5; Acceptance 2, 3, 4) — a row in a Ravilo collection built from a Jellyfin collection: it serves only the members of
 * the Jellyfin collection that are inside the Ravilo collection, its *See all* opens the same titles, a membership change shows on the next
 * request without waiting out the feed TTL, and a refresh that changes nothing leaves the cached feed alone. Stand-in names only.
 */
class HomeFeedJellyfinCollectionTest {
    private val dir = "/tmp/jellystructure-test-home-jf-collection-${getpid()}"
    private val fake = FakeJellyfinCollections()
    private lateinit var home: HomeFeedService
    private lateinit var browse: BrowseService
    private lateinit var collections: JellyfinCollections
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService
    private lateinit var device: DeviceData

    @BeforeTest fun setUp() = runBlocking {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        platform.posix.system("mkdir -p '$dir'")
        val db = createDatabase("$dir/test.db")
        val configStore = ConfigStore("$dir/config.toml")
        configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = fake.url, jellyfinToken = "tok")))
        mediaStore = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        collections = JellyfinCollections(JellyfinClient(), configStore, mediaStore)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
        val artwork = ArtworkDownloader(TmdbClient(configStore), Screengrabber())
        home = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, bus, artwork)
        browse = BrowseService(mediaStore, JellyfinClient(), configStore, configService, artwork, logoDownloader = null, jellyfinCollections = collections)
        device = RaviloDeviceService(db).loginDevice(deviceId = "tv", deviceName = "TV", jellyfinUserId = "u1", jellyfinUsername = "u1",
            jellyfinUserToken = "t", isAdmin = false, isKids = false, appVersion = null, platform = "tv").first
        // Film F1 and F2 are in Ravilo collection R's scope (tag "inr"); Film F3 and Series S1 are not. Collection A holds F1, F3 and S1.
        for (id in listOf("f1", "f2", "f3")) fake.film("jf-$id")
        fake.series("jf-s1")
        fake.collection("box-a", "Collection A", "jf-f1", "jf-f3", "jf-s1")
        mediaStore.addOrUpdate(title("f1", MediaKind.MOVIE, listOf("inr")))
        mediaStore.addOrUpdate(title("f2", MediaKind.MOVIE, listOf("inr")))
        mediaStore.addOrUpdate(title("f3", MediaKind.MOVIE, emptyList()))
        mediaStore.addOrUpdate(title("s1", MediaKind.TV_SHOW, emptyList()))
        collections.refresh()
        Unit
    }

    @AfterTest fun tearDown() {
        fake.stop()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun title(id: String, kind: MediaKind, tags: List<String>) = MediaItem(
        id = id, title = "Title $id", year = 2020, kind = kind, path = "/lib/$id", tmdbId = null, originalLanguage = "en", posterPath = null,
        overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, jellyfinId = "jf-$id", tags = tags,
        episodes = emptyList(),
    )

    private fun one(c: Condition) = ConditionGroup(QueryJoin.AND, children = listOf(ConditionGroup(QueryJoin.OR, children = listOf(c))))
    private fun anyOf(vararg ids: String, op: String = "is_any_of") = one(Condition(facet = "jellyfin_collection", op = op, values = ids.toList()))

    private suspend fun rowIn(rowQuery: ConditionGroup): dev.jellystructure.shared.tv.Row? {
        val rows = ChannelRowsConfig(
            mode = "custom", items = listOf(RowConfig(id = "row-a", kind = RowKind.CUSTOM, title = "From A", query = rowQuery)),
            system = ChannelSystemRows(cont = SystemContinue(show = false), newly = SystemNewly(show = false)),
        )
        val scope = one(Condition(facet = "tag", op = "is_any_of", values = listOf("inr")))
        configService.save(GLOBAL_USER_ID, RaviloConfig(channels = listOf(ChannelConfig(id = "r", query = scope, rows = rows))))
        home.getChannelFeed(device, "r"); home.awaitRebuildsForTest()   // DEB-11828: a page stale by the collections version is answered at once, then rebuilt
        return home.getChannelFeed(device, "r").rows.firstOrNull { it.id == "row-a" }
    }

    @Test
    fun `a row in a Ravilo collection serves only the Jellyfin collection's members inside that scope and See all opens the same titles`() = runBlocking {   // Acceptance 2
        val row = rowIn(anyOf("box-a"))!!
        assertEquals(listOf("jf-f1"), row.items.map { it.id }, "F3 and S1 are in Collection A but outside R")
        val seeAll = browse.browseByQuery(device, row.seedQuery, row.seedMediaKind)
        assertEquals(listOf("jf-f1"), seeAll.items.map { it.card.id })
    }

    @Test
    fun `is none of serves the rest of the scope and an id written with dashes matches`() = runBlocking {
        assertEquals(listOf("jf-f2"), rowIn(anyOf("box-a", op = "is_none_of"))!!.items.map { it.id })
        assertEquals(listOf("jf-f1"), rowIn(anyOf("BOXA"))!!.items.map { it.id }, "box-a as the cache keys it: no dash, any case")
    }

    @Test
    fun `a deleted collection serves no row for is any of and the whole scope for is none of and the config is untouched`() = runBlocking {   // Acceptance 3
        assertTrue(rowIn(anyOf("box-a")) != null)
        collections.delete("box-a")
        assertEquals(null, rowIn(anyOf("box-a")), "an empty custom row is not served")
        assertEquals(setOf("jf-f1", "jf-f2"), rowIn(anyOf("box-a", op = "is_none_of"))!!.items.map { it.id }.toSet())
        assertEquals(listOf("box-a"), configService.getConfig(GLOBAL_USER_ID).channels.single().rows!!.items.single().query!!.let { g ->
            ((g.children.single() as ConditionGroup).children.single() as Condition).values
        }, "the list is never rewritten")
    }

    @Test
    fun `a title added in Jellyfin shows on the next feed request and a refresh that changes nothing leaves the cached feed in place`() = runBlocking {   // Acceptance 4
        rowIn(anyOf("box-a"))
        val first = home.getChannelFeed(device, "r")
        assertEquals(listOf("jf-f1"), first.rows.single { it.id == "row-a" }.items.map { it.id })
        val version = collections.current().membershipVersion

        fake.collection("box-b", "Collection B", "jf-f2")   // a new collection nobody's row names is still a membership change
        assertTrue(collections.refresh())
        assertNotEquals(version, collections.current().membershipVersion)
        home.getChannelFeed(device, "r"); home.awaitRebuildsForTest()
        val afterNew = home.getChannelFeed(device, "r")
        assertNotSame(first.rows, afterNew.rows, "the cached build was dropped")

        val settled = collections.current().membershipVersion
        assertTrue(collections.refresh())   // nothing changed in Jellyfin
        assertEquals(settled, collections.current().membershipVersion)
        val again = home.getChannelFeed(device, "r")
        assertSame(afterNew.rows, again.rows, "an unchanged refresh invalidates nothing")

        fake.setMembers("box-a", "jf-f1", "jf-f2", "jf-f3", "jf-s1")   // added in Jellyfin's dashboard
        assertTrue(collections.refresh())
        home.getChannelFeed(device, "r"); home.awaitRebuildsForTest()
        assertEquals(listOf("jf-f1", "jf-f2"), home.getChannelFeed(device, "r").rows.single { it.id == "row-a" }.items.map { it.id }.sorted())
    }

    @Test
    fun `a rename alone does not drop the cached feed`() = runBlocking {
        rowIn(anyOf("box-a"))
        val cached = home.getChannelFeed(device, "r")
        val version = collections.current().membershipVersion
        assertTrue(collections.rename("box-a", "u1", "Collection A, renamed"))
        assertEquals("Collection A, renamed", collections.current().get("box-a")!!.name)
        assertEquals(version, collections.current().membershipVersion)
        assertSame(cached.rows, home.getChannelFeed(device, "r").rows)
    }

    @Test
    fun `the facets list each collection with a mapped member in the set counted and narrow to a scope`() = runBlocking {   // FR-5
        fake.collection("box-b", "Collection B", "jf-f2", "jf-f1")
        fake.collection("box-c", "Collection C")   // nothing mapped: not offered
        collections.refresh()
        val all = mediaStore.metaFacets().jellyfinCollections
        assertEquals(listOf("box-a" to 3, "box-b" to 2), all.map { it.value to it.count })
        assertEquals(listOf("Collection A", "Collection B"), all.map { it.label })
        val inScope = mediaStore.facetsNarrowed(one(Condition(facet = "tag", op = "is_any_of", values = listOf("inr")))).first.jellyfinCollections
        assertEquals(listOf("box-b" to 2, "box-a" to 1), inScope.map { it.value to it.count })
        assertEquals(2, mediaStore.countBatch(listOf(anyOf("box-b"))).single())
    }
}
