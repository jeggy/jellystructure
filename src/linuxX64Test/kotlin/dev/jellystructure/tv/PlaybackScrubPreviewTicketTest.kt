package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinItemDetail
import dev.jellystructure.auth.JellyfinMediaSourceInfo
import dev.jellystructure.auth.JellyfinTrickplayInfo
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.shared.tv.ClientCapabilities
import dev.jellystructure.shared.tv.ScrubPreviews
import dev.jellystructure.shared.tv.StreamTicket
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-5849 (FR-1, FR-2) — the ticket carries the preview descriptor read off the item detail the play already fetches: the
 * entry of the ticket's own media source at width 320 (else the nearest), nothing when the item has none, and a restream
 * (an audio, subtitle or version switch) keeps it.
 */
class PlaybackScrubPreviewTicketTest {
    private fun info(w: Int = 320, h: Int = 180, tiles: Int = 10, count: Int = 19, interval: Long = 10_000) =
        JellyfinTrickplayInfo(width = w, height = h, tileWidth = tiles, tileHeight = tiles, thumbnailCount = count, interval = interval)

    private fun detail(sources: List<String>, trickplay: Map<String, Map<String, JellyfinTrickplayInfo>>?) = JellyfinItemDetail(
        id = "i", name = "n", mediaSources = sources.map { JellyfinMediaSourceInfo(id = it) }, trickplay = trickplay,
    )

    private fun previews(d: JellyfinItemDetail?, source: String? = null) = scrubPreviewsOf(d, "i", source)

    @Test
    fun `an item with sheets gets the descriptor for its own source at 320`() {
        val got = previews(detail(listOf("s1"), mapOf("s1" to mapOf("320" to info()))))
        assertEquals(ScrubPreviews("/api/tv/previews/i/s1/320/{sheet}.jpg", 320, 180, 10, 10, 19, 10_000), got)
    }

    @Test
    fun `no sheets or no entry for the source or a zero count or a zero interval is no descriptor`() {
        assertNull(previews(null))
        assertNull(previews(detail(listOf("s1"), null)))
        assertNull(previews(detail(listOf("s1"), emptyMap())))
        assertNull(previews(detail(listOf("s1", "s2"), mapOf("s2" to mapOf("320" to info())))), "the default source has no entry; another cut's is never borrowed")
        assertNull(previews(detail(listOf("s1"), mapOf("s1" to mapOf("320" to info(count = 0))))))
        assertNull(previews(detail(listOf("s1"), mapOf("s1" to mapOf("320" to info(interval = 0))))))
        assertNull(previews(detail(listOf("s1"), mapOf("s1" to mapOf("320" to info(tiles = 0))))))
    }

    @Test
    fun `the width is 320 when offered or else the largest below it or else the smallest`() {
        fun widthOf(vararg widths: Int) = previews(detail(listOf("s"), mapOf("s" to widths.associate { it.toString() to info(w = it, h = it / 2) })))?.width
        assertEquals(320, widthOf(160, 320, 640))
        assertEquals(240, widthOf(160, 240, 480, 640))
        assertEquals(480, widthOf(640, 480))
        assertEquals(160, widthOf(160))
    }

    @Test
    fun `two cuts each get their own sheets and the ticket's source decides`() {
        val d = detail(listOf("a", "b"), mapOf("a" to mapOf("320" to info(count = 19)), "b" to mapOf("320" to info(count = 99))))
        assertEquals(19, previews(d, "a")?.count)
        assertEquals(99, previews(d, "b")?.count)
        assertTrue(previews(d, "b")!!.url.contains("/b/320/"))
    }

    @Test
    fun `a ticket with none leaves the key off the wire and one with it writes snake case`() {
        val json = Json { encodeDefaults = false }
        val none = json.encodeToString(StreamTicket(jellyfinBaseUrl = "", accessToken = "", itemId = "i", container = "mkv", directPlay = true, hlsUrl = null, expiresAt = 1))
        assertFalse("scrub_previews" in none, none)
        val with = json.encodeToString(StreamTicket(jellyfinBaseUrl = "", accessToken = "", itemId = "i", container = "mkv", directPlay = true, hlsUrl = null, expiresAt = 1,
            scrubPreviews = ScrubPreviews("/u/{sheet}.jpg", 320, 180, 10, 10, 19, 10_000)))
        assertTrue(""""scrub_previews":{"url":"/u/{sheet}.jpg","width":320,"height":180,"columns":10,"rows":10,"count":19,"interval_ms":10000}""" in with, with)
    }

    // ─── DEB-8858 (FR-7): the outcome of an offer, in the words the log keeps ─────────

    private fun outcome(d: JellyfinItemDetail?, source: String? = null) = scrubOutcomeOf(d, pickScrubPreview(d, source))

    @Test
    fun `the outcome names the width and count when offered and which of the two Nones otherwise`() {
        assertEquals("offered 320 19", outcome(detail(listOf("s1"), mapOf("s1" to mapOf("320" to info())))))
        assertEquals("none: no sheets for this item", outcome(null))
        assertEquals("none: no sheets for this item", outcome(detail(listOf("s1"), null)))
        assertEquals("none: no sheets for this item", outcome(detail(listOf("s1"), emptyMap())))
        assertEquals("none: no sheets for this source", outcome(detail(listOf("s1", "s2"), mapOf("s2" to mapOf("320" to info())))), "the item has sheets, the ticket's cut has none")
        assertEquals("none: no sheets for this source", outcome(detail(listOf("s1"), mapOf("s1" to mapOf("320" to info(count = 0))))), "an entry that is unusable is no sheets for its source")
    }

    // ─── Through the service ──────────────────────────────────────────────────

    private fun sheets(count: Int) = """{"320":{"Width":320,"Height":180,"TileWidth":10,"TileHeight":10,"ThumbnailCount":$count,"Interval":10000,"Bandwidth":2638}}"""

    private fun rig(name: String, block: suspend (PlaybackService) -> Unit) = runBlocking {
        val run = "${getpid()}-$name"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/Users/{id}") { call.respondText("{}", ContentType.Application.Json) }
                get("/Items/{id}") {
                    val id = call.parameters["id"]!!
                    val body = when (id) {
                        "film-sheets" -> """"MediaSources":[{"Id":"film-sheets"}],"Trickplay":{"film-sheets":${sheets(19)}}"""
                        "film-cuts" -> """"MediaSources":[{"Id":"cut-a","Name":"Original"},{"Id":"cut-b","Name":"Extended"}],"Trickplay":{"cut-a":${sheets(19)},"cut-b":${sheets(99)}}"""
                        else -> """"MediaSources":[{"Id":"$id"}]"""
                    }
                    call.respondText("""{"Id":"$id","Name":"Film","RunTimeTicks":${90 * 60_000L * 10_000},"UserData":{"PlaybackPositionTicks":0,"Played":false},"MediaStreams":[
                        {"Type":"Video","Index":0,"Codec":"hevc"},{"Type":"Audio","Index":1,"Codec":"dts","Language":"eng","Channels":6}],$body}""", ContentType.Application.Json)
                }
                post("/Items/{id}/PlaybackInfo") {
                    val id = call.parameters["id"]!!
                    call.respondText("""{"MediaSources":[{"Id":"$id","Container":"mkv","SupportsDirectPlay":true}],"PlaySessionId":"psid-$id-${call.hashCode()}"}""", ContentType.Application.Json)
                }
                get("/Videos/{id}/Trickplay/{w}/{n}") { call.respondBytes(byteArrayOf(1, 2, 3, 4), ContentType.Image.JPEG) }
                post("/Sessions/Playing") { call.receiveText(); call.respond(HttpStatusCode.NoContent) }
                post("/Sessions/Playing/Progress") { call.receiveText(); call.respond(HttpStatusCode.NoContent) }
                post("/Sessions/Playing/Stopped") { call.receiveText(); call.respond(HttpStatusCode.NoContent) }
                post("/UserItems/{id}/UserData") { call.receiveText(); call.respondText("{}", ContentType.Application.Json) }
                delete("/Videos/ActiveEncodings") { call.respond(HttpStatusCode.NoContent) }
                post("/Sessions/Capabilities/Full") { call.respond(HttpStatusCode.NoContent) }
            }
        }.start(wait = false)
        val base = "http://127.0.0.1:${server.engine.resolvedConnectors().first().port}"
        val configStore = ConfigStore("/tmp/jellystructure-test-deb5849-$run.toml")
        configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "server-token-$run")))
        val db = createDatabase("/tmp/jellystructure-test-deb5849-$run.db")
        val mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-deb5849-$run-tags.json"), configStore)
        for (id in listOf("film-sheets", "film-cuts", "film-bare")) mediaStore.addOrUpdate(MediaItem(
            id = id, title = "Film", year = 2026, kind = MediaKind.MOVIE, path = "/tmp/$id.mkv", tmdbId = null, imdbId = null,
            originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, jellyfinId = id, tracks = emptyList(),
        ))
        val service = PlaybackService(mediaStore, JellyfinClient(), configStore, PlaybackQoeStore(db), PlaybackStartSampleStore(db), RaviloDeviceService(db),
            writerScope = scope, playbackOutbox = SqlPlaybackOutbox(db, { _, _ -> null }))
        service.scrubPreviews = ScrubPreviewService("/tmp/jellystructure-test-deb5849-$run-data", configStore)
        try {
            block(service)
        } finally {
            scope.cancel()
            server.stop(100, 500)
            platform.posix.unlink("/tmp/jellystructure-test-deb5849-$run.db")
        }
    }

    private fun device(id: String) = DeviceData(
        deviceId = "$id-${getpid()}", deviceToken = "dt-$id", jellyfinUserId = "u-$id", jellyfinUsername = "viewer",
        jellyfinUserToken = "jt-$id", isAdmin = false,
    )

    @Test
    fun `a play of an item with sheets carries the descriptor and one without carries none`() = rig("start") { service ->
        val tv = device("tv-start")
        val with = service.startPlayback(tv, "film-sheets", ClientCapabilities())
        assertEquals(ScrubPreviews("/api/tv/previews/film-sheets/film-sheets/320/{sheet}.jpg", 320, 180, 10, 10, 19, 10_000), with.scrubPreviews)
        assertNull(with.trickplayUrl)
        assertNull(service.startPlayback(tv, "film-bare", ClientCapabilities()).scrubPreviews)
    }

    @Test
    fun `every start keeps its outcome on the play and a restream updates it but keeps the sheets counted`() = rig("outcome") { service ->
        val tv = device("tv-outcome")
        assertNull(service.scrubSessionOf(tv, "film-sheets"), "nothing before a ticket")
        service.startPlayback(tv, "film-sheets", ClientCapabilities())
        assertEquals("offered 320 19", service.scrubSessionOf(tv, "film-sheets")?.outcome)
        assertEquals(0, service.scrubSessionOf(tv, "film-sheets")?.sheets)
        // DEB-8865 (DEB-8849 FR-6) — the cut the ticket carried is what the session row of that place reads back.
        assertEquals(19, service.scrubPreviewsOfPlay(tv.deviceId, "film-sheets")?.count)
        service.startPlayback(tv, "film-bare", ClientCapabilities())
        assertEquals("none: no sheets for this item", service.scrubSessionOf(tv, "film-bare")?.outcome)
        service.startPlayback(tv, "film-cuts", ClientCapabilities())
        service.restream(tv, "film-cuts", -1, 60_000, ClientCapabilities(), mediaSourceId = "cut-b")
        assertEquals("offered 320 99", service.scrubSessionOf(tv, "film-cuts")?.outcome)
        assertEquals(99, service.scrubPreviewsOfPlay(tv.deviceId, "film-cuts")?.count, "a restream to another cut replaces the row's picture with that cut's")
        assertTrue(service.scrubPreviewsOfPlay(tv.deviceId, "film-cuts")!!.url.contains("/cut-b/"))
        assertNull(service.scrubPreviewsOfPlay(tv.deviceId, "film-bare"), "a title with no sheets has none")
        assertNull(service.scrubPreviewsOfPlay("another-place", "film-sheets"), "another place's play of it is not this one's")
    }

    @Test
    fun `a restream keeps the picture and a version switch takes the other cut's`() = rig("restream") { service ->
        val tv = device("tv-restream")
        val first = service.startPlayback(tv, "film-cuts", ClientCapabilities())
        assertEquals("cut-a", first.mediaSourceId)
        assertEquals(19, first.scrubPreviews?.count)
        val audio = service.restream(tv, "film-cuts", -1, 60_000, ClientCapabilities(), audioStreamIndex = 1, mediaSourceId = "cut-a")
        assertEquals(19, audio.scrubPreviews?.count, "an audio switch keeps the picture")
        val other = service.restream(tv, "film-cuts", -1, 60_000, ClientCapabilities(), mediaSourceId = "cut-b")
        assertEquals(99, other.scrubPreviews?.count, "the other version has its own sheets")
        assertTrue(other.scrubPreviews!!.url.contains("/cut-b/"), other.scrubPreviews!!.url)
    }

    @Test
    fun `the sheets a play is served are counted and a sheet past the last is not and a new start counts from nothing`() = rig("sheets") { service ->
        val tv = device("tv-sheets")
        service.startPlayback(tv, "film-sheets", ClientCapabilities())
        assertEquals(0, service.scrubSessionOf(tv, "film-sheets")?.sheets)
        assertTrue(service.scrubPreviewSheet(tv, "film-sheets", "film-sheets", 320, 0) != null)
        assertTrue(service.scrubPreviewSheet(tv, "film-sheets", "film-sheets", 320, 0) != null, "a second ask is a cache read and is served again")
        assertNull(service.scrubPreviewSheet(tv, "film-sheets", "film-sheets", 320, 1), "19 tiles are one sheet")
        assertEquals(2, service.scrubSessionOf(tv, "film-sheets")?.sheets)
        service.startPlayback(tv, "film-sheets", ClientCapabilities())
        assertEquals(0, service.scrubSessionOf(tv, "film-sheets")?.sheets, "a new play starts again")
    }
}
