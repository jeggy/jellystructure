package dev.jellystructure.server.routes

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.OwnPeopleStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Person
import dev.jellystructure.shared.tv.ChannelConfig
import dev.jellystructure.shared.tv.ChannelLayout
import dev.jellystructure.shared.tv.PersonProfile
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.TimelineDefaults
import dev.jellystructure.tmdb.TmdbClient
import dev.jellystructure.tv.HomeFeedService
import dev.jellystructure.tv.RaviloConfigService
import dev.jellystructure.tv.TvEventBus
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11111 (DEB-11072 FR-12) — an own person's photo is served only to a valid, unexpired signature; the URL is put in a response only for a viewer who can
 * see a title crediting the person; their profile route answers 404 to a viewer who cannot. Stand-in people and invented titles only.
 */
class OwnPersonImageTest {
    private val base = "/tmp/jellystructure-test-ownperson-image-${getpid()}"
    private val photo = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
    private var nowMs = 1_800_000_000_000L
    private lateinit var people: OwnPeopleStore
    private lateinit var mediaStore: MediaStore
    private lateinit var db: dev.jellystructure.db.JellystructureDb
    private lateinit var configStore: ConfigStore

    private val wire = Json { ignoreUnknownKeys = true }
    private fun device(id: String, blocked: Set<String> = emptySet()) = DeviceData(
        deviceId = id, deviceToken = "tok-$id", jellyfinUserId = id, jellyfinUsername = id, jellyfinUserToken = "jtok", isAdmin = false, blockedTags = blocked,
    )
    private val viewer = device("viewer")
    private val outsider = device("outsider", blocked = setOf("family", "private"))

    @BeforeTest
    fun setUp() {
        cleanUp()
        db = createDatabase("$base.db")
        configStore = ConfigStore("$base.toml")
        people = OwnPeopleStore("$base-own-people.json", "$base-photos", clock = { nowMs }).also { it.load() }
        mediaStore = MediaStore(db, JsTagStore("$base-tags.json"), configStore, ownPeople = people)
    }

    @AfterTest
    fun tearDown() = cleanUp()

    private fun cleanUp() {
        for (s in listOf(".db", ".db-wal", ".db-shm", "-own-people.json", "-own-people.json.tmp", "-photos/-1.jpg")) runCatching { platform.posix.remove("$base$s") }
    }

    private fun home(id: String, cast: List<Person> = emptyList(), tags: List<String> = listOf("family")) = MediaItem(
        id = id, title = id, year = 2019, kind = MediaKind.HOME_VIDEO, path = "/home/$id.mp4", tmdbId = null,
        originalLanguage = null, posterPath = null, overview = null, tracks = emptyList(), issueCount = 0,
        scannedAt = 0L, episodes = emptyList(), tags = tags, jellyfinId = id, recorded = "2019", cast = cast,
    )

    /** A path the way an app would request it: the signed URL a response carried. */
    private fun signedUrl(id: Int) = assertNotNull(people.signedPhotoUrl(id)).removePrefix("/api")

    private fun app(block: suspend io.ktor.server.testing.ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            routing {
                route("/api") {
                    ownPersonImageRoute(mediaStore)
                    // the profile route as TvRoutes registers it for a negative id; the viewer is named by a header, as the device auth would
                    get("/tv/browse/person/{id}/profile") {
                        val d = if (call.request.headers["X-Viewer"] == "outsider") outsider else viewer
                        respondOwnPersonProfile(call, mediaStore, d, call.parameters["id"]!!.toInt())
                    }
                    get("/people/{id}/image") { respondOwnPersonAdminImage(call, mediaStore, call.parameters["id"]!!.toInt()) }
                }
            }
        }
        block()
    }

    @Test
    fun `a signed URL serves the photo and an expired or forged or unsigned one gets 404`() = app {
        val anna = people.create("Anna")!!
        people.setPhoto(anna.id, photo)
        val url = people.signedPhotoUrl(anna.id)!!
        assertTrue(url.startsWith("/api/tv/image/own-person/${anna.id}?exp="), url)

        val ok = client.get(url)
        assertEquals(HttpStatusCode.OK, ok.status)
        assertEquals(ContentType.Image.JPEG, ok.contentType()?.withoutParameters())
        assertContentEquals(photo, ok.bodyAsBytes())

        val exp = Regex("exp=(\\d+)").find(url)!!.groupValues[1]
        val sig = Regex("sig=([0-9a-f]+)").find(url)!!.groupValues[1]
        val path = "/api/tv/image/own-person/${anna.id}"
        assertEquals(HttpStatusCode.NotFound, client.get(path).status, "no signature")
        assertEquals(HttpStatusCode.NotFound, client.get("$path?exp=$exp").status, "no sig")
        assertEquals(HttpStatusCode.NotFound, client.get("$path?sig=$sig").status, "no exp")
        assertEquals(HttpStatusCode.NotFound, client.get("$path?exp=$exp&sig=${sig.reversed()}").status, "a forged sig")
        assertEquals(HttpStatusCode.NotFound, client.get("$path?exp=${exp.toLong() + 1}&sig=$sig").status, "a later expiry with the old sig")
        val other = people.create("Ben")!!.also { people.setPhoto(it.id, photo) }
        assertEquals(HttpStatusCode.NotFound, client.get("/api/tv/image/own-person/${other.id}?exp=$exp&sig=$sig").status, "another person's id with this sig")
        assertEquals(HttpStatusCode.NotFound, client.get("/api/tv/image/own-person/12345?exp=$exp&sig=$sig").status, "a TMDB-style id")

        nowMs += 7L * 24 * 3600 * 1000 - 1_000   // one second before the week is out
        assertEquals(HttpStatusCode.OK, client.get(url).status)
        nowMs += 1_000
        assertEquals(HttpStatusCode.NotFound, client.get(url).status, "7 days after it was issued, it has expired")
    }

    @Test
    fun `a person with no photo has no URL and a removed photo stops serving`() = app {
        val clara = people.create("Clara")!!
        assertNull(people.signedPhotoUrl(clara.id))
        people.setPhoto(clara.id, photo)
        val url = people.signedPhotoUrl(clara.id)!!
        people.removePhoto(clara.id)
        assertEquals(HttpStatusCode.NotFound, client.get(url).status)
        assertNull(people.signedPhotoUrl(clara.id))
    }

    @Test
    fun `the profile answers a viewer who can see a crediting title and 404s everyone else`() = app {
        val anna = people.create("Anna")!!
        people.setPhoto(anna.id, photo)
        val nobody = people.create("Clara")!!   // on no video at all
        runBlocking { mediaStore.addOrUpdate(home("beach", cast = listOf(Person(tmdbId = anna.id, name = "Anna")))) }

        val shown = client.get("/api/tv/browse/person/${anna.id}/profile")
        assertEquals(HttpStatusCode.OK, shown.status)
        val profile = wire.decodeFromString(PersonProfile.serializer(), shown.bodyAsText())
        assertEquals("Anna", profile.name)
        assertEquals(anna.id, profile.id)
        assertTrue(profile.imageUrl!!.startsWith("/api/tv/image/own-person/${anna.id}?exp="))
        assertNull(profile.biography); assertNull(profile.birthday); assertNull(profile.deathday); assertNull(profile.placeOfBirth); assertNull(profile.knownForDepartment)

        val hidden = client.get("/api/tv/browse/person/${anna.id}/profile") { headers.append("X-Viewer", "outsider") }
        assertEquals(HttpStatusCode.NotFound, hidden.status, "a viewer who may not see the video gets neither the name nor the photo")
        assertTrue("Anna" !in hidden.bodyAsText())
        assertEquals(HttpStatusCode.NotFound, client.get("/api/tv/browse/person/${nobody.id}/profile").status, "no title credits them")
        assertEquals(HttpStatusCode.NotFound, client.get("/api/tv/browse/person/-77/profile").status, "no such person")
    }

    @Test
    fun `the admin image of a negative id is read from the file and a missing one is 404`() = app {
        val anna = people.create("Anna")!!
        assertEquals(HttpStatusCode.NotFound, client.get("/api/people/${anna.id}/image").status)
        people.setPhoto(anna.id, photo)
        assertContentEquals(photo, client.get("/api/people/${anna.id}/image").bodyAsBytes())
    }

    // ── the URL is put in a response only for a viewer who can see a crediting title ─────────────────────────────────

    @Test
    fun `timeline people carry a signed photo only for a viewer who can see a crediting title`() = runBlocking {
        val anna = people.create("Anna")!!; people.setPhoto(anna.id, photo)
        val ben = people.create("Ben")!!
        runBlocking {
            mediaStore.addOrUpdate(home("beach", cast = listOf(Person(tmdbId = anna.id, name = "Anna", order = 0), Person(tmdbId = ben.id, name = "Ben", order = 1))))
            mediaStore.addOrUpdate(home("lake", cast = listOf(Person(tmdbId = anna.id, name = "Anna"))))
            mediaStore.addOrUpdate(home("snow", cast = listOf(Person(tmdbId = ben.id, name = "Ben"), Person(tmdbId = anna.id, name = "Anna")), tags = listOf("private")))
        }
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        val configService = RaviloConfigService(db, bus)
        val feeds = HomeFeedService(mediaStore, configService, JellyfinClient(), configStore, bus, ArtworkDownloader(TmdbClient(configStore), Screengrabber()))
        configService.save(
            dev.jellystructure.tv.GLOBAL_USER_ID,
            RaviloConfig(channels = listOf(ChannelConfig(id = "tl", name = "Home movies", filterTag = "family", layout = ChannelLayout.TIMELINE, timeline = TimelineDefaults()))),
        )

        val seen = feeds.getChannelFeed(viewer, "tl").timeline!!
        // Anna is on both family videos, Ben on one: by count, then by name. "snow" is not in the collection.
        assertEquals(listOf(anna.id.toString(), ben.id.toString()), seen.people.map { it.id })
        assertEquals(listOf("Anna", "Ben"), seen.people.map { it.name })
        assertTrue(seen.people[0].imageUrl!!.startsWith("/api/tv/image/own-person/${anna.id}?exp="))
        assertNull(seen.people[1].imageUrl, "Ben has no photo")
        assertEquals(listOf(anna.id.toString(), ben.id.toString()), seen.items.single { it.id == "beach" }.people)

        val none = feeds.getChannelFeed(outsider, "tl").timeline
        assertTrue(none?.items.orEmpty().isEmpty() && none?.people.orEmpty().isEmpty(), "a viewer who may see none of them is told nobody")
        assertTrue(!mediaStore.ownPersonVisibleTo(outsider, anna.id))
    }
}
