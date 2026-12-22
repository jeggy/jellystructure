package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.DeviceKey
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionService
import dev.jellystructure.auth.appLanguageOf
import dev.jellystructure.auth.installAuthPlugin
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.closeLastDatabaseForTests
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.ArtworkDownloader
import dev.jellystructure.media.GenreCatalog
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaSegmentStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.Screengrabber
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.RaviloHeaders
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.tmdb.TmdbClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-9863 (271's amendment of 2026-12-22; `ravilo-on-a-samsung-tv-is-a-full-app.md` FR-68) — an app that names the language it is drawn
 * in (`X-Ravilo-Language`) is answered in it, whatever the viewer's own `ui_language` says. The viewer here is Danish, as the lab viewer
 * of the report was; the app is in English. No header, or one that is not a language tag, is the viewer's language as before.
 */
class AppLanguageHeaderTest {
    private val dir = "/tmp/jellystructure-test-deb9863-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var mediaStore: MediaStore
    private lateinit var configService: RaviloConfigService
    private lateinit var browse: BrowseService
    private lateinit var detail: DetailService
    private lateinit var home: HomeFeedService

    private val device = DeviceData(deviceId = "dev1", deviceToken = "tok1", jellyfinUserId = "user1", jellyfinUsername = "user1", jellyfinUserToken = "jtok1", isAdmin = false)
    private val english = device.copy(appLanguage = "en")

    @BeforeTest
    fun setUp() {
        GenreCatalog.replaceForTest(mapOf(
            35 to mapOf("en" to "Comedy", "da" to "Komedie"),
            27 to mapOf("en" to "Horror", "da" to "Gyser"),
        ))
        platform.posix.system("mkdir -p '$dir'")
        db = createDatabase("$dir/test.db")
        val config = ConfigStore("$dir/config.toml")
        mediaStore = MediaStore(db, JsTagStore("$dir/tags.json"), config)
        val bus = TvEventBus(CoroutineScope(SupervisorJob()))
        configService = RaviloConfigService(db, bus)
        val artwork = ArtworkDownloader(TmdbClient(config), Screengrabber())
        browse = BrowseService(mediaStore, JellyfinClient(), config, configService, artwork, logoDownloader = null)
        // The wiring Main gives it.
        detail = DetailService(mediaStore, JellyfinClient(), config, artwork, MediaSegmentStore(db), RaviloDeviceService(db), PlaybackStartSampleStore(db),
            appLanguage = configService::appLanguage)
        home = HomeFeedService(mediaStore, configService, JellyfinClient(), config, bus, artwork)
        configService.setAdminUiLanguage(device.jellyfinUserId, "da")
    }

    @AfterTest
    fun tearDown() {
        GenreCatalog.replaceForTest(emptyMap())
        closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun item(id: String, genres: List<String>, resolved: String) = MediaItem(
        id = id, title = id, year = 2020, kind = MediaKind.MOVIE, path = "/lib/$id.mkv", tmdbId = null,
        originalLanguage = resolved, resolvedLanguage = resolved, posterPath = null, overview = null,
        tracks = emptyList(), issueCount = 0, scannedAt = 0L, jellyfinId = id, genres = genres,
    )

    @Test
    fun `the header's language is its primary subtag and anything that is not a tag is no header`() {
        assertEquals("en", appLanguageOf("en"))
        assertEquals("en", appLanguageOf("en-GB"))
        assertEquals("da", appLanguageOf(" DA "))
        assertEquals("fo", appLanguageOf("fo-FO"))
        for (bad in listOf(null, "", " ", "e", "english", "en_GB", "en,da;q=0.8", "*", "12", "en-", "da\r\nX-Evil: 1", "en-" + "a".repeat(9)))
            assertNull(appLanguageOf(bad), "<$bad>")
    }

    @Test
    fun `the language an answer is worded in is the app's when it names one and the viewer's when it does not`() {
        assertEquals("da", configService.appLanguage(device))
        assertEquals("en", configService.appLanguage(english))
        assertEquals("en", configService.appLanguage(device.copy(jellyfinUserId = "nobody")), "the household's default")
        assertEquals("da", configService.getConfig(device.jellyfinUserId).uiLanguage, "the viewer's own setting is not written")
    }

    @Test
    fun `the Genres wall and the browse cards follow the app's language over the viewer's`() = runBlocking {
        mediaStore.addOrUpdate(item("da1", listOf("Komedie", "Gyser"), "da"))
        assertEquals(listOf("Komedie", "Gyser"), browse.facets(device, null).genres.map { it.name }.sortedDescending())
        assertEquals(listOf("Horror", "Comedy"), browse.facets(english, null).genres.map { it.name }.sortedDescending(), "the cached facets, worded for this request")
        assertEquals(listOf("Komedie", "Gyser"), browse.browseByQuery(device, null, null).items.single().genres)
        val card = browse.browseByQuery(english, null, null).items.single()
        assertEquals(listOf("Comedy", "Horror"), card.genres)
        assertEquals("Comedy", card.card.genre)
        assertEquals("Comedy", browse.search(english, "da1").items.single().genre)
        assertEquals("Komedie", browse.search(device, "da1").items.single().genre)
        // TMDB has no Faroese names: a grid skips the title's language and reads English (FR-271-3).
        assertEquals(listOf("Comedy", "Horror"), browse.browseByQuery(device.copy(appLanguage = "fo"), null, null).items.single().genres)
    }

    @Test
    fun `a title's page follows the app's language and a language with no names falls to the title's own`() = runBlocking {
        mediaStore.addOrUpdate(item("da1", listOf("Komedie", "Gyser"), "da"))
        mediaStore.addOrUpdate(item("en1", listOf("Comedy"), "en"))
        assertEquals(listOf("Komedie", "Gyser"), detail.getMovieDetail(device, "da1")?.genres, "no header: the viewer's Danish, as before")
        assertEquals(listOf("Comedy", "Horror"), detail.getMovieDetail(english, "da1")?.genres, "the report: an English app on a Danish viewer")
        assertEquals(listOf("Komedie"), detail.getMovieDetail(device, "en1")?.genres)
        assertEquals(listOf("Komedie", "Gyser"), detail.getMovieDetail(device.copy(appLanguage = "fo"), "da1")?.genres)
        assertEquals(listOf("Comedy"), detail.getMovieDetail(device.copy(appLanguage = "fo"), "en1")?.genres)
    }

    @Test
    fun `Home's cards follow the app's language`() = runBlocking {
        val film = item("en1", listOf("Comedy"), "en")
        mediaStore.addOrUpdate(film)
        home.continueSourceForTest = { listOf(Triple(film, 10f, 100L)) }
        home.refreshContinueListFor(device)
        suspend fun genre(d: DeviceData) = home.getHomeFeed(d).rows.first { it.kind == RowKind.CONTINUE }.items.single().genre
        assertEquals("Komedie", genre(device))
        assertEquals("Comedy", genre(english), "the same cached feed, worded for this request")
        assertEquals("Komedie", genre(device))
    }

    @Test
    fun `the auth plugin puts the header's language on the request's device and never on the stored one`() = testApplication {
        application {
            install(ContentNegotiation) { json() }
            installAuthPlugin(SessionService(db), validateDeviceToken = { token, _, _ -> device.takeIf { token == device.deviceToken } })
            routing {
                get("/api/tv/lang") { call.respondText(call.attributes[DeviceKey].appLanguage ?: "none") }
                get("/api/remote/lang") { call.respondText(call.attributes[DeviceKey].appLanguage ?: "none") }
            }
        }
        for (path in listOf("/api/tv/lang", "/api/remote/lang")) {
            suspend fun ask(language: String?) = client.get(path) {
                header(HttpHeaders.Authorization, "Bearer ${device.deviceToken}")
                language?.let { header(RaviloHeaders.LANGUAGE, it) }
            }.bodyAsText()
            assertEquals("none", ask(null), "$path: an app from before the header, and every app that draws the viewer's language")
            assertEquals("en", ask("en"), path)
            assertEquals("en", ask("en-GB"), path)
            assertEquals("da", ask("DA"), path)
            assertEquals("none", ask("english, please"), path)
        }
        assertNull(device.appLanguage)
    }
}
