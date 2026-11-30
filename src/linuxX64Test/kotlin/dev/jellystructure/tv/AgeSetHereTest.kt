package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.DeviceIdentityRegistry
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.closeLastDatabaseForTests
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.AgeSetHere
import dev.jellystructure.model.AgeSetKind
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.server.routes.ageRatingBulkRoute
import dev.jellystructure.server.routes.ageRatingItemRoutes
import dev.jellystructure.server.routes.noRatingRows
import dev.jellystructure.server.routes.setHereRows
import dev.jellystructure.server.routes.withAgeRating
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.RowConfig
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.client.request.delete
import io.ktor.client.request.put
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-6462 (FR-1 – FR-9, FR-11) — an age set in jellystructure: stored with the kind the server decides, carried through
 * every store write, read by every age reader through the one resolver, and set, cleared and bulk-set by the routes.
 * Stand-in titles only. Cascade DK → US; the age map has A, 7 and PG-13.
 */
class AgeSetHereTest {
    private val dir = "/tmp/jellystructure-test-deb6462-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var store: MediaStore
    private lateinit var configStore: ConfigStore
    private lateinit var history: MediaHistory
    private lateinit var detail: DetailService
    private lateinit var browse: BrowseService
    private lateinit var home: HomeFeedService
    private lateinit var configService: RaviloConfigService
    private val json = Json { ignoreUnknownKeys = true }
    private var homeChanged = 0

    private lateinit var device: DeviceData

    @BeforeTest
    fun setUp() = runBlocking {
        GenreCatalog.replaceForTest(emptyMap()); DeviceIdentityRegistry.clear()
        platform.posix.system("mkdir -p '$dir'")
        db = createDatabase("$dir/test.db")
        configStore = ConfigStore("$dir/config.toml")
        configStore.update(configStore.current.copy(metadata = configStore.current.metadata.copy(
            ageRatingCascade = listOf("DK", "US"), ageRatingMap = mapOf("A" to 0, "7" to 7, "PG-13" to 13),
        )))
        store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        history = MediaHistory(db)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
        val artwork = ArtworkDownloader(TmdbClient(configStore), Screengrabber())
        detail = DetailService(store, JellyfinClient(), configStore, artwork, MediaSegmentStore(db), RaviloDeviceService(db), PlaybackStartSampleStore(db))
        browse = BrowseService(store, JellyfinClient(), configStore, configService, artwork, logoDownloader = null)
        home = HomeFeedService(store, configService, JellyfinClient(), configStore, bus, artwork)
        device = RaviloDeviceService(db).loginDevice(deviceId = "tv", deviceName = "TV", jellyfinUserId = "u1", jellyfinUsername = "u1",
            jellyfinUserToken = "t", isAdmin = false, isKids = false, appVersion = null, platform = "tv").first
        homeChanged = 0
    }

    @AfterTest
    fun tearDown() {
        closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun film(
        id: String, certs: Map<String, String> = emptyMap(), setHere: AgeSetHere? = null, kind: MediaKind = MediaKind.MOVIE,
        title: String = "Film $id",
    ) = MediaItem(
        id = id, title = title, year = 2020, kind = kind, path = "/lib/$id.mkv", tmdbId = null, originalLanguage = "en",
        posterPath = null, overview = null, tracks = emptyList(), issueCount = 0, scannedAt = 0L, jellyfinId = "jf-$id",
        certifications = certs, ageSetHere = setHere,
    )

    private fun until(age: Int, at: Long = 1_700_000_000) = AgeSetHere(age, AgeSetKind.UNTIL_TMDB, "admin", at)

    private fun route(block: suspend io.ktor.client.HttpClient.() -> Unit) = testApplication {
        application {
            install(ContentNegotiation) { json(json) }
            routing {
                route("/api/media") {
                    ageRatingBulkRoute(store, history, configStore) { homeChanged++ }
                    route("/{id}") { ageRatingItemRoutes(store, history, configStore) { homeChanged++ } }
                }
            }
        }
        client.block()
    }

    private suspend fun io.ktor.client.HttpClient.setAge(id: String, age: Int) =
        put("/api/media/$id/age-rating") { contentType(ContentType.Application.Json); setBody("""{"age":$age}""") }

    private fun bodyOf(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

    private fun stored(id: String) = runBlocking { store.get(id)!! }

    /** Every FR-3 reader's age for [id], by its own path: the TV detail, the browse card and the home feed card. */
    private fun readers(id: String): Triple<Int, Int, Int> = runBlocking {
        val d = detail.getMovieDetail(device, "jf-$id")!!.card.ageRating
        val b = browse.browseByQuery(device, null, "MOVIE").items.single { it.card.id == "jf-$id" }.card.ageRating
        configService.save(GLOBAL_USER_ID, RaviloConfig(rows = listOf(RowConfig(id = "all", kind = RowKind.CUSTOM, title = "All"))))
        val h = home.getHomeFeed(device).rows.filter { it.id.startsWith("all") }.flatMap { it.items }.single { it.id == "jf-$id" }.ageRating
        Triple(d, b, h)
    }

    // ── FR-1 — the route stores the age with the kind the server decides ──────────────────────────────────────

    @Test fun `FR-1 - a set on a title with no TMDB rating stores until TMDB rates it and the answer says so`() {
        runBlocking { store.addOrUpdate(film("a")) }
        route {
            val r = setAge("a", 0)
            assertEquals(HttpStatusCode.OK, r.status)
            val o = bodyOf(r.bodyAsText())
            assertEquals(0, o["age"]!!.jsonPrimitive.int); assertEquals("set_here", o["source"]!!.jsonPrimitive.content)
            assertEquals("until_tmdb", o["set_here"]!!.jsonObject["kind"]!!.jsonPrimitive.content)
        }
        assertEquals(AgeSetKind.UNTIL_TMDB, stored("a").ageSetHere!!.kind)
        assertEquals(0, stored("a").ageSetHere!!.age)
        assertTrue(history.forItem("a").any { it.action == "age_rating_set" })
        assertEquals(1, homeChanged, "FR-3: devices are told to re-pull Home")
    }

    @Test fun `FR-1 - a set on a title TMDB rates stores replaces TMDB and the comparison fields carry TMDB's code and age`() {
        runBlocking { store.addOrUpdate(film("a", certs = mapOf("US" to "PG-13"))) }
        route {
            val o = bodyOf(setAge("a", 7).bodyAsText())
            assertEquals(7, o["age"]!!.jsonPrimitive.int); assertEquals("replaces_tmdb", o["set_here"]!!.jsonObject["kind"]!!.jsonPrimitive.content)
            assertEquals("PG-13", o["tmdb_code"]!!.jsonPrimitive.content); assertEquals(13, o["tmdb_age"]!!.jsonPrimitive.int)
            assertEquals("US", o["tmdb_region"]!!.jsonPrimitive.content)
        }
        assertEquals(AgeSetKind.REPLACES_TMDB, stored("a").ageSetHere!!.kind)
    }

    @Test fun `FR-1 - setting again decides the kind afresh - Use mine instead after TMDB took over becomes replaces TMDB`() {
        runBlocking { store.addOrUpdate(film("a")) }
        route { setAge("a", 0) }
        assertEquals(AgeSetKind.UNTIL_TMDB, stored("a").ageSetHere!!.kind)
        // TMDB gains a mapped rating (a re-sync writes certifications; the age set here is carried).
        runBlocking { store.addOrUpdate(film("a", certs = mapOf("DK" to "7"))) }
        val tookOver = runBlocking { withAgeRating(Json.encodeToJsonElement(MediaItem.serializer(), stored("a")), stored("a"), configStore.current) }.jsonObject["age_rating"]!!.jsonObject
        assertEquals(7, tookOver["age"]!!.jsonPrimitive.int); assertEquals("tmdb", tookOver["source"]!!.jsonPrimitive.content)
        assertEquals(true, tookOver["tmdb_took_over"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(0, tookOver["set_here"]!!.jsonObject["age"]!!.jsonPrimitive.int, "the stored age is still there to show")
        // Use mine instead = save the stored age again.
        route { setAge("a", 0) }
        assertEquals(AgeSetKind.REPLACES_TMDB, stored("a").ageSetHere!!.kind)
        assertEquals(0, readers("a").first)
        // …and it stays 0 through every later re-sync, whatever TMDB says.
        runBlocking { store.addOrUpdate(film("a", certs = mapOf("DK" to "A", "US" to "PG-13"))) }
        assertEquals(Triple(0, 0, 0), readers("a"))
    }

    @Test fun `FR-1 - the route refuses an age outside 0 to 18 an unknown title a bad body and a title that is not a film or series`() {
        runBlocking { store.addOrUpdate(film("a")); store.addOrUpdate(film("mv", kind = MediaKind.MUSIC_VIDEO)) }
        route {
            assertEquals(HttpStatusCode.BadRequest, setAge("a", 19).status)
            assertEquals(HttpStatusCode.BadRequest, setAge("a", -1).status)
            assertEquals(HttpStatusCode.NotFound, setAge("nope", 5).status)
            assertEquals(HttpStatusCode.BadRequest, setAge("mv", 5).status)
            assertEquals(HttpStatusCode.BadRequest, put("/api/media/a/age-rating") { contentType(ContentType.Application.Json); setBody("""{"years":5}""") }.status)
            assertEquals(HttpStatusCode.OK, setAge("a", 18).status)
        }
        assertEquals(18, stored("a").ageSetHere!!.age)
    }

    // ── FR-5 — clear ─────────────────────────────────────────────────────────────────────────────────────────

    @Test fun `FR-5 - clear removes the age at once and the title is back at what TMDB gives it`() {
        runBlocking { store.addOrUpdate(film("a", certs = mapOf("US" to "PG-13"), setHere = AgeSetHere(7, AgeSetKind.REPLACES_TMDB, "admin", 1))) }
        route {
            val r = delete("/api/media/a/age-rating")
            assertEquals(HttpStatusCode.OK, r.status)
            val o = bodyOf(r.bodyAsText())
            assertEquals(13, o["age"]!!.jsonPrimitive.int); assertEquals("tmdb", o["source"]!!.jsonPrimitive.content)
            assertNull(o["set_here"])
        }
        assertNull(stored("a").ageSetHere)
        assertTrue(history.forItem("a").any { it.action == "age_rating_cleared" })
        assertEquals(1, homeChanged)
    }

    @Test fun `FR-5 - clearing a title that holds none changes nothing and sends no home_changed`() {
        runBlocking { store.addOrUpdate(film("a")) }
        route { assertEquals(HttpStatusCode.OK, delete("/api/media/a/age-rating").status); assertEquals(HttpStatusCode.NotFound, delete("/api/media/nope/age-rating").status) }
        assertEquals(0, homeChanged)
    }

    // ── FR-4 — survives every write ─────────────────────────────────────────────────────────────────────────

    @Test fun `FR-4 - a rescan through addOrUpdate and a plain updateOne both keep the age and the re-sync's certifications land`() = runBlocking {
        store.addOrUpdate(film("a", setHere = until(0)))
        store.addOrUpdate(film("a", certs = mapOf("DK" to "7")))             // a scan / TMDB re-sync builds the item with the default
        assertEquals(until(0), store.get("a")!!.ageSetHere)
        assertEquals(mapOf("DK" to "7"), store.get("a")!!.certifications)
        store.updateOne(film("a", certs = mapOf("US" to "PG-13")))            // re-pull, Jellyfin re-import, webhook ingest
        assertEquals(until(0), store.get("a")!!.ageSetHere)
        assertEquals(mapOf("US" to "PG-13"), store.get("a")!!.certifications)
    }

    @Test fun `FR-4 - a slug rename keeps the age too - the guard is keyed off the stored predecessor`() = runBlocking {
        store.addOrUpdate(film("a", setHere = until(3)))
        store.addOrUpdate(film("a", certs = mapOf("DK" to "A")).copy(title = "Renamed"))
        assertEquals(3, store.get("a")!!.ageSetHere!!.age)
    }

    @Test fun `FR-4 - only the route's own write changes it with the guard off`() = runBlocking {
        store.addOrUpdate(film("a", setHere = until(3)))
        store.updateOne(film("a").copy(ageSetHere = null), respectAgeSetHere = false)
        assertNull(store.get("a")!!.ageSetHere)
    }

    // ── FR-3 — every reader ─────────────────────────────────────────────────────────────────────────────────

    @Test fun `FR-3 - the detail the browse card and the home feed card all carry the age set here`() = runBlocking {
        store.addOrUpdate(film("a", setHere = until(0)))
        store.addOrUpdate(film("b"))
        assertEquals(Triple(0, 0, 0), readers("a"))
        assertEquals(Triple(18, 18, 18), readers("b"), "a title with nothing set is still the 18 gate")
    }

    @Test fun `FR-3 - after TMDB gains a mapped rating the same readers say TMDB's age`() = runBlocking {
        store.addOrUpdate(film("a", setHere = until(0)))
        store.addOrUpdate(film("a", certs = mapOf("DK" to "7")))
        assertEquals(Triple(7, 7, 7), readers("a"))
    }

    @Test fun `FR-3 - a change to the age bumps the feed version so a cached feed or rail is dropped`() = runBlocking {
        store.addOrUpdate(film("a"))
        val before = store.feedVersion
        route { setAge("a", 0) }
        assertTrue(store.feedVersion > before)
    }

    // ── FR-7 — no file, no Jellyfin ─────────────────────────────────────────────────────────────────────────

    @Test fun `FR-7 - a save and a clear leave the NFO bookkeeping and the Jellyfin sync stamp as they were`() {
        // addOrUpdate carries these three forward from the stored row, so a fresh one has them null; updateOne writes them as given.
        val seeded = film("a").copy(nfoWrittenAt = 5, nfoHash = "h", jfSyncedAt = 6, certifications = mapOf("DK" to "7"))
        runBlocking { store.addOrUpdate(seeded); store.updateOne(seeded) }
        route { setAge("a", 0); delete("/api/media/a/age-rating") }
        val a = stored("a")
        assertEquals(Triple(5L, "h", 6L), Triple(a.nfoWrittenAt, a.nfoHash, a.jfSyncedAt))
        assertEquals(mapOf("DK" to "7"), a.certifications, "the NFO's <mpaa> source is TMDB's map, untouched")
    }

    // ── FR-9 — bulk ─────────────────────────────────────────────────────────────────────────────────────────

    @Test fun `FR-9 - one request sets every ticked title decides each kind separately names the ones it skipped and sends one home_changed`() {
        runBlocking {
            store.addOrUpdate(film("a")); store.addOrUpdate(film("b", certs = mapOf("US" to "PG-13"))); store.addOrUpdate(film("c", kind = MediaKind.TV_SHOW))
            store.addOrUpdate(film("mv", kind = MediaKind.MUSIC_VIDEO))
        }
        route {
            val r = post("/api/media/age-rating-bulk") { contentType(ContentType.Application.Json); setBody("""{"ids":["a","b","c","mv","nope"],"age":0}""") }
            assertEquals(HttpStatusCode.OK, r.status)
            val o = bodyOf(r.bodyAsText())
            assertEquals(listOf("a", "b", "c"), o["set"]!!.toString().trim('[', ']').split(",").map { it.trim('"') })
            assertEquals(listOf("mv", "nope"), o["skipped"]!!.toString().trim('[', ']').split(",").map { it.trim('"') })
            assertEquals(HttpStatusCode.BadRequest, post("/api/media/age-rating-bulk") { contentType(ContentType.Application.Json); setBody("""{"ids":[],"age":0}""") }.status)
            assertEquals(HttpStatusCode.BadRequest, post("/api/media/age-rating-bulk") { contentType(ContentType.Application.Json); setBody("""{"ids":["a"],"age":40}""") }.status)
        }
        assertEquals(AgeSetKind.UNTIL_TMDB, stored("a").ageSetHere!!.kind)
        assertEquals(AgeSetKind.REPLACES_TMDB, stored("b").ageSetHere!!.kind)
        assertEquals(AgeSetKind.UNTIL_TMDB, stored("c").ageSetHere!!.kind)
        assertNull(stored("mv").ageSetHere)
        assertEquals(1, homeChanged)
    }

    // ── FR-8 — the two lists ────────────────────────────────────────────────────────────────────────────────

    @Test fun `FR-8 - No rating lists a title the cascade resolves nothing for with the reason and leaves out the rest`() {
        val items = listOf(
            film("none", title = "Bare"),
            film("outside", certs = mapOf("FR" to "U"), title = "Elsewhere"),
            film("unmapped", certs = mapOf("DK" to "NEW"), title = "Unmapped code"),      // Unmapped certifications' job
            film("rated", certs = mapOf("US" to "PG-13")),
            film("held", setHere = until(0)),                                               // an age set here is in use
            film("heldout", certs = mapOf("FR" to "U"), setHere = until(0)),
            film("mv", kind = MediaKind.MUSIC_VIDEO),
        )
        val rows = noRatingRows(items, configStore.current)
        assertEquals(listOf("jf-outside" to "outside_cascade", "jf-none" to "none").sortedBy { it.first }, rows.map { it.title.id to it.reason }.sortedBy { it.first })
        assertEquals(listOf("FR U"), rows.single { it.title.id == "jf-outside" }.outside)
        assertEquals("movie", rows.first().title.kind)
    }

    @Test fun `FR-8 - once an age set until TMDB rates it is no longer used the title is not in No rating either - TMDB rates it`() {
        val rows = noRatingRows(listOf(film("a", certs = mapOf("DK" to "7"), setHere = until(0))), configStore.current)
        assertTrue(rows.isEmpty())
    }

    @Test fun `FR-8 - Set here lists TMDB took over first and then newest first with the age kind who and when`() {
        val items = listOf(
            film("old", setHere = until(0, at = 100)),
            film("new", setHere = until(3, at = 300)),
            film("took", certs = mapOf("DK" to "7"), setHere = until(0, at = 50)),
            film("repl", certs = mapOf("US" to "PG-13"), setHere = AgeSetHere(7, AgeSetKind.REPLACES_TMDB, "admin", 200)),
            film("plain"),
        )
        val rows = setHereRows(items, configStore.current)
        assertEquals(listOf("jf-took", "jf-new", "jf-repl", "jf-old"), rows.map { it.title.id })
        assertEquals(true, rows[0].tookOver); assertEquals(7, rows[0].tmdbAge)
        assertEquals("replaces_tmdb", rows[2].kind); assertEquals("admin", rows[2].setBy); assertEquals(200L, rows[2].setAt)
    }
}
