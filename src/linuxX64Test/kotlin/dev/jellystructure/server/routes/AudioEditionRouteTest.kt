package dev.jellystructure.server.routes

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.SessionData
import dev.jellystructure.auth.SessionKey
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.createDatabase
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.media.AudioEditionStore
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaHistory
import dev.jellystructure.media.MediaJobQueue
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.Episode
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.AudioEdition
import dev.jellystructure.shared.tv.AudioEditionListDto
import dev.jellystructure.shared.tv.AudioEditionsDto
import dev.jellystructure.torrent.QBittorrentClient
import dev.jellystructure.torrent.SeedingGuard
import dev.jellystructure.torrent.SeedingSnapshot
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-10766 (DEB-10754 FR-1, FR-5, FR-6) — `PUT /tracks/edition` validates FR-1 and answers the file's tracks as the editor draws them;
 * `GET /tracks/editions` and `GET /media/health/audio-editions` read the same view. Tracks carry their channel counts, so no file is probed.
 */
class AudioEditionRouteTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = "/tmp/jellystructure-test-10766-${getpid()}"
    private lateinit var db: JellystructureDb
    private lateinit var store: MediaStore
    private lateinit var configStore: ConfigStore
    private lateinit var history: MediaHistory
    private lateinit var queue: MediaJobQueue
    private lateinit var scope: CoroutineScope
    private lateinit var editions: AudioEditionStore

    @BeforeTest
    fun setUp() {
        SystemFileSystem.createDirectories(Path(dir))
        db = createDatabase("$dir/test.db")
        configStore = ConfigStore("$dir/config.toml")
        scope = CoroutineScope(Dispatchers.Default)
        store = MediaStore(db, JsTagStore("$dir/tags.json"), configStore)
        history = MediaHistory(db)
        editions = AudioEditionStore(db)
        queue = MediaJobQueue(
            db, store, WsBroadcaster(), JellyfinClient(), configStore, history,
            SeedingGuard(SeedingSnapshot(configStore, QBittorrentClient())), null, scope, audioEditions = editions,
        )
        val audio = listOf(
            Track(0, "0:v:0", TrackKind.VIDEO, "hevc", null, null, default = true, forced = false),
            Track(1, "0:a:0", TrackKind.AUDIO, "ac3", "dan", "Danish 1962", default = true, forced = false, channels = 2),
            Track(2, "0:a:1", TrackKind.AUDIO, "ac3", "dan", "Danish 1998", default = false, forced = false, channels = 6),
        )
        runBlocking {
            store.addOrUpdate(film("film-1", "Film", audio))
            store.addOrUpdate(
                film("show-1", "Show", emptyList()).copy(
                    kind = MediaKind.TV_SHOW,
                    episodes = listOf(Episode(filename = "e1.mkv", path = "/x/e1.mkv", seasonNumber = 1, episodeNumber = 2, tracks = audio, issueCount = 0)),
                ),
            )
        }
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        dev.jellystructure.db.closeLastDatabaseForTests()
        platform.posix.system("rm -rf '$dir'")
    }

    private fun film(id: String, title: String, tracks: List<Track>) = MediaItem(
        id = id, title = title, year = 2000, kind = MediaKind.MOVIE, path = "/x/$id.mkv", tmdbId = null, originalLanguage = "en",
        posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = tracks,
    )

    private fun run(block: suspend io.ktor.client.HttpClient.() -> Unit) = testApplication {
        application {
            install(ContentNegotiation) { json(json) }
            intercept(ApplicationCallPipeline.Plugins) {
                call.attributes.put(SessionKey, SessionData("t", "u-root", "root", "jf", Long.MAX_VALUE))
            }
            routing {
                route("/api") {
                    trackRoutes(store, configStore, JellyfinClient(), history, SeedingGuard(SeedingSnapshot(configStore, QBittorrentClient())), null, scope, WsBroadcaster(), queue)
                }
            }
        }
        client.block()
    }

    private suspend fun io.ktor.client.HttpClient.putEdition(id: String, body: String) = put("/api/media/$id/tracks/edition") {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    @Test fun `a text of 31 characters is refused and nothing is stored`() = run {
        val r = putEdition("film-1", """{"stream_index":1,"kind":"other","text":"${"x".repeat(31)}"}""")
        assertEquals(HttpStatusCode.BadRequest, r.status)
        assertTrue("30" in r.bodyAsText())
        assertTrue(editions.all("film-1", "", store.get("film-1")!!.tracks).isEmpty())
    }

    @Test fun `a text of 30 characters is kept`() = run {
        val r = putEdition("film-1", """{"stream_index":1,"kind":"other","text":"${"x".repeat(30)}"}""")
        assertEquals(HttpStatusCode.OK, r.status)
        assertEquals("x".repeat(30), json.decodeFromString<AudioEditionsDto>(r.bodyAsText()).tracks.first { it.streamIndex == 1 }.edition?.text)
    }

    @Test fun `the year 1899 is refused`() = run {
        assertEquals(HttpStatusCode.BadRequest, putEdition("film-1", """{"stream_index":1,"kind":"original","year":1899}""").status)
    }

    @Test fun `text without Other is refused`() = run {
        assertEquals(HttpStatusCode.BadRequest, putEdition("film-1", """{"stream_index":1,"kind":"original","text":"Kino"}""").status)
        assertEquals(HttpStatusCode.BadRequest, putEdition("film-1", """{"stream_index":1,"text":"Kino"}""").status)
    }

    @Test fun `Other without text and an unknown kind are refused`() = run {
        assertEquals(HttpStatusCode.BadRequest, putEdition("film-1", """{"stream_index":1,"kind":"other"}""").status)
        assertEquals(HttpStatusCode.BadRequest, putEdition("film-1", """{"stream_index":1,"kind":"director_cut"}""").status)
    }

    @Test fun `a saved edition is answered back and read by GET`() = run {
        val r = putEdition("film-1", """{"stream_index":1,"kind":"original","year":1962}""")
        assertEquals(HttpStatusCode.OK, r.status)
        val put = json.decodeFromString<AudioEditionsDto>(r.bodyAsText())
        assertEquals(AudioEdition("original", 1962), put.tracks.first { it.streamIndex == 1 }.edition)
        assertNull(put.tracks.first { it.streamIndex == 1 }.suggestion, "a labelled track carries no suggestion")
        val got = json.decodeFromString<AudioEditionsDto>(get("/api/media/film-1/tracks/editions").bodyAsText())
        assertEquals(put, got)
        val other = got.tracks.first { it.streamIndex == 2 }
        assertNull(other.edition)
        assertEquals(true, other.needsVersion)
        assertEquals("new", other.suggestion?.kind)
    }

    @Test fun `all three null clears the edition`() = run {
        putEdition("film-1", """{"stream_index":1,"kind":"original","year":1962}""")
        val r = putEdition("film-1", """{"stream_index":1}""")
        assertEquals(HttpStatusCode.OK, r.status)
        assertNull(json.decodeFromString<AudioEditionsDto>(r.bodyAsText()).tracks.first { it.streamIndex == 1 }.edition)
    }

    @Test fun `a video stream and a missing track and a missing title answer 404`() = run {
        assertEquals(HttpStatusCode.NotFound, putEdition("film-1", """{"stream_index":0,"kind":"original"}""").status)
        assertEquals(HttpStatusCode.NotFound, putEdition("film-1", """{"stream_index":9,"kind":"original"}""").status)
        assertEquals(HttpStatusCode.NotFound, putEdition("nope", """{"stream_index":1,"kind":"original"}""").status)
        assertEquals(HttpStatusCode.NotFound, putEdition("film-1", """{"stream_index":1,"kind":"original","episode":"e1.mkv"}""").status)
    }

    @Test fun `an episode file has its own labels`() = run {
        assertEquals(HttpStatusCode.OK, putEdition("show-1", """{"stream_index":2,"kind":"new","year":1998,"episode":"e1.mkv"}""").status)
        val got = json.decodeFromString<AudioEditionsDto>(get("/api/media/show-1/tracks/editions?episode=e1.mkv").bodyAsText())
        assertEquals(AudioEdition("new", 1998), got.tracks.first { it.streamIndex == 2 }.edition)
        assertEquals(HttpStatusCode.NotFound, get("/api/media/show-1/tracks/editions").status, "a series has no file of its own")
    }

    @Test fun `the Audio versions list holds the files that need labels and drops a labelled one`() = run {
        val before = json.decodeFromString<AudioEditionListDto>(get("/api/media/health/audio-editions").bodyAsText())
        assertEquals(2, before.count)
        assertEquals(listOf("Film", "Show"), before.files.map { it.title })
        assertEquals("S01E02", before.files[1].code)
        assertEquals(true, before.files[0].fullySuggested)
        assertEquals(0, json.decodeFromString<AudioEditionListDto>(get("/api/media/health/audio-editions?summary=1").bodyAsText()).files.size)
        putEdition("film-1", """{"stream_index":1,"kind":"original","year":1962}""")
        putEdition("film-1", """{"stream_index":2,"kind":"new","year":1998}""")
        val after = json.decodeFromString<AudioEditionListDto>(get("/api/media/health/audio-editions").bodyAsText())
        assertEquals(listOf("Show"), after.files.map { it.title })
        assertEquals(1, json.decodeFromString<AudioEditionListDto>(get("/api/media/health/audio-editions?summary=1").bodyAsText()).count)
    }
}
