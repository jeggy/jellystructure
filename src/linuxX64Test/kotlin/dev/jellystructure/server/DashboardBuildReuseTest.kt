package dev.jellystructure.server

import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.closeLastDatabaseForTests
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.posterArtworkExists
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.server.routes.NamePool
import dev.jellystructure.server.routes.heldTriageCount
import dev.jellystructure.server.routes.resetTriageCountForTests
import dev.jellystructure.server.routes.triagePasses
import dev.jellystructure.server.routes.triageRoutes
import dev.jellystructure.server.routes.triageSnapshotFor
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * DEB-7043 — FR-285-21 (the library is walked once per version key: two builds over an unchanged store walk it once, a write between them walks it
 * again, and the count's film/series split and the rows' names come from that one walk) and FR-285-22 (`GET /api/triage/count` answers what the
 * last build held and never starts a computation). Stand-in titles only.
 */
class DashboardBuildReuseTest {
    private val dir = "/tmp/jellystructure-test-build-reuse-${getpid()}"
    private lateinit var store: MediaStore
    private lateinit var configStore: ConfigStore
    private lateinit var segments: MediaSegmentStore
    private lateinit var db: dev.jellystructure.db.JellystructureDb

    @BeforeTest
    fun setUp() {
        platform.posix.system("rm -rf '$dir'; mkdir -p '$dir'")
        db = createDatabase("$dir/test.db")
        configStore = ConfigStore("$dir/config.toml")
        store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        segments = MediaSegmentStore(db)
        resetTriageCountForTests()
        runBlocking {
            for (n in 1..4) store.addOrUpdate(item("m-$n", "Film $n", MediaKind.MOVIE, gone = n % 2 == 0))
            for (n in 1..3) store.addOrUpdate(item("s-$n", "Series $n", MediaKind.TV_SHOW, gone = n == 3))
        }
    }

    @AfterTest
    fun tearDown() {
        resetTriageCountForTests()
        closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun item(id: String, title: String, kind: MediaKind, gone: Boolean = false) = MediaItem(
        id = id, title = title, year = 2020, kind = kind, path = "$dir/$id", jellyfinId = "jf-$id", tmdbId = null,
        originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList(), missingFromSource = gone,
    )

    private fun snapshot() = runBlocking { triageSnapshotFor(store, configStore, segments, null) }

    @Test
    fun `two builds over an unchanged store walk the library once and a write between them walks it again`() {
        val before = triagePasses.value
        val first = snapshot()
        val second = snapshot()
        assertEquals(before + 1, triagePasses.value, "the second build reuses the held walk")
        assertSame(first, second)
        runBlocking { store.addOrUpdate(item("m-5", "Film 5", MediaKind.MOVIE)) }
        val third = snapshot()
        assertEquals(before + 2, triagePasses.value, "a library write moves the version key")
        assertTrue(third !== first)
        assertTrue(third.count.total > first.count.total, "the new film is in the new count")
    }

    @Test
    fun `the film and series split comes from the one walk and agrees with the predicates`() {
        val all = runBlocking { store.allItems() }
        val count = snapshot().count
        val art = count.types.single { it.key == "missing_artwork" }
        val films = all.filter { it.kind == MediaKind.MOVIE }
        val series = all.filter { it.kind == MediaKind.TV_SHOW }
        assertEquals(all.count { !posterArtworkExists(it) }, art.titles)
        assertEquals(films.count { !posterArtworkExists(it) }, art.movies)
        assertEquals(series.count { !posterArtworkExists(it) }, art.series)
        assertEquals(films.count { !posterArtworkExists(it) }, art.movieTitles)
        assertEquals(series.count { !posterArtworkExists(it) }, art.seriesTitles)
        val gone = count.types.single { it.key == "missing_from_source" }
        assertEquals(listOf(3, 2, 1), listOf(gone.titles, gone.movies, gone.series))
        assertEquals(count.types.sumOf { it.instances }, count.total)
    }

    @Test
    fun `row names are the first three flagged titles of the pool in library order from the held walk`() {
        val snap = snapshot()
        val all = runBlocking { store.allItems() }
        fun expected(kinds: Set<MediaKind>) = all.filter { it.kind in kinds && it.missingFromSource }.map { it.title }.take(3)
        assertEquals(expected(setOf(MediaKind.MOVIE)), snap.namesFor("missing_from_source", NamePool.FILMS))
        assertEquals(expected(setOf(MediaKind.TV_SHOW)), snap.namesFor("missing_from_source", NamePool.SERIES))
        assertEquals(expected(setOf(MediaKind.MOVIE, MediaKind.TV_SHOW)), snap.namesFor("missing_from_source", NamePool.ALL))
        assertEquals(3, snap.namesFor("missing_artwork", NamePool.ALL).size, "three names out of seven flagged titles")
        assertEquals(emptyList(), snap.namesFor("duplicate", NamePool.ALL), "a type with no title list names none, as before")
    }

    private fun routes(awaitFirst: suspend () -> Unit = {}, block: suspend io.ktor.client.HttpClient.() -> Unit) = testApplication {
        application {
            install(ContentNegotiation) { json(Json) }
            intercept(ApplicationCallPipeline.Plugins) { call.attributes.put(SessionKey, SessionData("t", "u-root", "root", "jf", Long.MAX_VALUE)) }
            routing {
                route("/api") {
                    triageRoutes(store, dev.jellystructure.auth.JellyfinClient(), configStore, dev.jellystructure.media.MediaHistory(db),
                        dev.jellystructure.torrent.SeedingGuard(dev.jellystructure.torrent.SeedingSnapshot(configStore, dev.jellystructure.torrent.QBittorrentClient())), segments, null, awaitFirst)
                }
            }
        }
        runBlocking { client.block() }
    }

    @Test
    fun `the count request answers the held count and never computes`() = routes {
        val before = triagePasses.value
        val unbuilt = get("/api/triage/count")
        assertEquals(HttpStatusCode.ServiceUnavailable, unbuilt.status, "before the first build there is nothing held")
        assertEquals(before, triagePasses.value, "and the request did not count the library itself")
        assertNull(heldTriageCount())

        snapshot()   // the build
        val built = triagePasses.value
        repeat(10) { assertEquals(HttpStatusCode.OK, get("/api/triage/count").status) }
        assertEquals(built, triagePasses.value, "ten requests walked nothing")

        runBlocking { store.addOrUpdate(item("m-9", "Film 9", MediaKind.MOVIE)) }   // a write the next build has not seen yet
        val stale = get("/api/triage/count")
        assertEquals(HttpStatusCode.OK, stale.status, stale.bodyAsText())
        assertEquals(built, triagePasses.value, "a request after a write is one build behind, and still computes nothing")
        assertNotNull(heldTriageCount())
    }

    @Test
    fun `a count request before the first build waits for that build and then answers`() = routes(awaitFirst = { snapshot() }) {
        val before = triagePasses.value
        assertEquals(HttpStatusCode.OK, get("/api/triage/count").status)
        assertEquals(before + 1, triagePasses.value, "the build the request waited for ran once")
    }
}
