package dev.jellystructure.server.routes

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.DeviceKey
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinTrickplayInfo
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.tv.PlaybackQoeStore
import dev.jellystructure.tv.PlaybackService
import dev.jellystructure.tv.PlaybackStartSampleStore
import dev.jellystructure.tv.RaviloDeviceService
import dev.jellystructure.tv.ScrubPreviewService
import dev.jellystructure.tv.SqlPlaybackOutbox
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * DEB-5849 (FR-3) — the preview-sheet route: private like the title itself, nothing asked of the media server past the last
 * sheet, only a real picture kept, a second look from disk, and a 304 on a matching ETag.
 */
class ScrubPreviewRouteTest {
    /** 19 tiles at 10 x 10 per sheet is ONE sheet; 250 tiles is three. */
    private fun info(count: Int = 19) = JellyfinTrickplayInfo(width = 320, height = 180, tileWidth = 10, tileHeight = 10, thumbnailCount = count, interval = 10_000)

    private class Rig(val service: PlaybackService, val dir: String, val device: DeviceData, val config: ConfigStore, val hits: MutableList<String>, val headers: MutableList<String?>)

    private fun rig(name: String, upstream: suspend (id: String, sheet: String) -> Pair<ContentType, ByteArray>?, block: suspend (Rig) -> Unit) = runBlocking {
        val run = "${getpid()}-$name"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val hits = mutableListOf<String>()
        val headers = mutableListOf<String?>()
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/Videos/{id}/Trickplay/{w}/{n}") {
                    hits += "${call.parameters["id"]}/${call.parameters["w"]}/${call.parameters["n"]}"
                    headers += call.request.headers[HttpHeaders.Authorization]
                    val answer = upstream(call.parameters["id"]!!, call.parameters["n"]!!)
                    if (answer == null) call.respondText("{}", ContentType.Application.Json, HttpStatusCode.NotFound)
                    else call.respondBytes(answer.second, answer.first)
                }
                get("/Items/{id}") {
                    call.respondText("""{"Id":"${call.parameters["id"]}","Name":"Film","MediaSources":[{"Id":"src"}],
                        "Trickplay":{"src":{"320":{"Width":320,"Height":180,"TileWidth":10,"TileHeight":10,"ThumbnailCount":19,"Interval":10000}}}}""", ContentType.Application.Json)
                }
            }
        }.start(wait = false)
        val base = "http://127.0.0.1:${server.engine.resolvedConnectors().first().port}"
        val configStore = ConfigStore("/tmp/jellystructure-test-deb5849r-$run.toml")
        configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "server-token-$run")))
        val db = createDatabase("/tmp/jellystructure-test-deb5849r-$run.db")
        val mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-deb5849r-$run-tags.json"), configStore)
        mediaStore.addOrUpdate(MediaItem(
            id = "film", title = "Film", year = 2026, kind = MediaKind.MOVIE, path = "/tmp/film.mkv", tmdbId = null, imdbId = null,
            originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, jellyfinId = "film", tracks = emptyList(),
        ))
        val service = PlaybackService(mediaStore, JellyfinClient(), configStore, PlaybackQoeStore(db), PlaybackStartSampleStore(db), RaviloDeviceService(db),
            writerScope = scope, playbackOutbox = SqlPlaybackOutbox(db, { _, _ -> null }))
        val dir = "/tmp/jellystructure-test-deb5849r-$run-data"
        val device = DeviceData(deviceId = "tv-$run", deviceToken = "dt", jellyfinUserId = "u", jellyfinUsername = "viewer", jellyfinUserToken = "jt", isAdmin = false)
        try {
            block(Rig(service, dir, device, configStore, hits, headers))
        } finally {
            scope.cancel()
            server.stop(100, 500)
            platform.posix.unlink("/tmp/jellystructure-test-deb5849r-$run.db")
            platform.posix.system("rm -rf $dir")
        }
    }

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 5, 0xFF.toByte(), 0xD9.toByte())
    private val okay: suspend (String, String) -> Pair<ContentType, ByteArray>? = { _, _ -> ContentType.Image.JPEG to jpeg }

    private fun io.ktor.server.testing.ApplicationTestBuilder.mount(r: Rig) = application {
        intercept(ApplicationCallPipeline.Plugins) { call.attributes.put(DeviceKey, r.device) }
        routing { scrubPreviewRoute(r.service) }
    }

    @Test
    fun `a visible title gets its sheet with the server's credential in a header and a second look comes from disk`() = rig("hit", okay) { r ->
        r.service.scrubPreviews = ScrubPreviewService(r.dir, r.config).also { it.note("film", "src", 320, info()) }
        testApplication {
            mount(r)
            val first = client.get("/tv/previews/film/src/320/0.jpg")
            assertEquals(HttpStatusCode.OK, first.status)
            assertContentEquals(jpeg, first.bodyAsBytes())
            assertTrue(r.headers.single()!!.contains("Token=\"server-token-"), "the credential is a header: ${r.headers}")
            // A fresh service over the same directory: the file is on disk, so no second upstream call.
            r.service.scrubPreviews = ScrubPreviewService(r.dir, r.config).also { it.note("film", "src", 320, info()) }
            assertEquals(HttpStatusCode.OK, client.get("/tv/previews/film/src/320/0.jpg").status)
            assertEquals(1, r.hits.size, "second hit from disk: ${r.hits}")
        }
    }

    @Test
    fun `a matching ETag answers 304`() = rig("etag", okay) { r ->
        r.service.scrubPreviews = ScrubPreviewService(r.dir, r.config).also { it.note("film", "src", 320, info()) }
        testApplication {
            mount(r)
            val etag = assertNotNull(client.get("/tv/previews/film/src/320/0.jpg").headers[HttpHeaders.ETag])
            assertEquals(HttpStatusCode.NotModified, client.get("/tv/previews/film/src/320/0.jpg") { header(HttpHeaders.IfNoneMatch, etag) }.status)
        }
    }

    @Test
    fun `a sheet past the last one is 404 with no call to the media server`() = rig("past", okay) { r ->
        r.service.scrubPreviews = ScrubPreviewService(r.dir, r.config).also { it.note("film", "src", 320, info(19)); it.note("film", "src", 160, info(250)) }
        testApplication {
            mount(r)
            assertEquals(HttpStatusCode.NotFound, client.get("/tv/previews/film/src/320/1.jpg").status)
            assertEquals(HttpStatusCode.NotFound, client.get("/tv/previews/film/src/320/99.jpg").status)
            assertEquals(HttpStatusCode.NotFound, client.get("/tv/previews/film/src/320/x.jpg").status)
            assertEquals(0, r.hits.size, "nothing asked upstream: ${r.hits}")
            assertEquals(HttpStatusCode.OK, client.get("/tv/previews/film/src/160/2.jpg").status, "250 tiles at 100 a sheet is sheets 0..2")
            assertEquals(HttpStatusCode.NotFound, client.get("/tv/previews/film/src/160/3.jpg").status)
            assertEquals(1, r.hits.size)
        }
    }

    @Test
    fun `a title the viewer cannot see is 404 and asks the media server nothing`() = rig("hidden", okay) { r ->
        r.service.scrubPreviews = ScrubPreviewService(r.dir, r.config).also { it.note("stranger", "src", 320, info()) }
        testApplication {
            mount(r)
            assertEquals(HttpStatusCode.NotFound, client.get("/tv/previews/stranger/src/320/0.jpg").status)
            assertEquals(0, r.hits.size)
        }
    }

    @Test
    fun `an upstream 404 or a non image is answered 404 and never cached`() = rig("refused", { _, sheet -> if (sheet == "0.jpg") null else ContentType.Application.Json to "{}".encodeToByteArray() }) { r ->
        val cache = ScrubPreviewService(r.dir, r.config).also { it.note("film", "src", 320, info(250)) }
        r.service.scrubPreviews = cache
        testApplication {
            mount(r)
            assertEquals(HttpStatusCode.NotFound, client.get("/tv/previews/film/src/320/0.jpg").status)
            assertEquals(HttpStatusCode.NotFound, client.get("/tv/previews/film/src/320/1.jpg").status)
            assertEquals(0 to 0L, cache.held())
            client.get("/tv/previews/film/src/320/0.jpg")
            assertEquals(3, r.hits.size, "nothing was kept, so each ask goes upstream again: ${r.hits}")
        }
    }

    @Test
    fun `a ticket from before a restart is answered by reading the item once`() = rig("cold", okay) { r ->
        r.service.scrubPreviews = ScrubPreviewService(r.dir, r.config)   // nothing noted
        testApplication {
            mount(r)
            assertEquals(HttpStatusCode.OK, client.get("/tv/previews/film/src/320/0.jpg").status)
            assertEquals(HttpStatusCode.NotFound, client.get("/tv/previews/film/other/320/0.jpg").status, "a source the item has no sheets for")
        }
    }

    @Test
    fun `past its cap the oldest sheets go first`() = rig("cap", okay) { r ->
        val cache = ScrubPreviewService(r.dir, r.config, capBytes = jpeg.size * 3L).also { it.note("film", "src", 320, info(450)) }
        r.service.scrubPreviews = cache
        testApplication {
            mount(r)
            for (n in 0..3) assertEquals(HttpStatusCode.OK, client.get("/tv/previews/film/src/320/$n.jpg").status)
            val (files, bytes) = cache.held()
            assertTrue(files < 4 && bytes <= jpeg.size * 3L, "evicted down: $files files, $bytes bytes")
            client.get("/tv/previews/film/src/320/3.jpg")
            assertEquals(4, r.hits.size, "the newest is still on disk")
            client.get("/tv/previews/film/src/320/0.jpg")
            assertEquals(5, r.hits.size, "the oldest went")
        }
    }
}
