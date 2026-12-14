package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.db.createDatabase
import dev.jellystructure.media.JsTagStore
import dev.jellystructure.media.MediaStore
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.model.Track
import dev.jellystructure.model.TrackKind
import dev.jellystructure.shared.tv.ClientCapabilities
import dev.jellystructure.shared.tv.PlaybackQoeReport
import dev.jellystructure.shared.tv.QoeStall
import dev.jellystructure.shared.tv.QoeStallCause
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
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
import platform.posix.getpid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-2205 (FR-2, FR-3, FR-4) — the negotiation end to end against a fake Jellyfin: what a client that reports decode health is asked
 * of (nothing, until its decode has failed), what a failure the client reports does to the next start, an installed client's unchanged
 * rule, and a hand-over's ticket starting where the player will switch.
 */
class DecodeHealthNegotiationTest {
    private class Fake { val playbackInfoBodies = mutableListOf<String>() }

    private fun rig(name: String, block: suspend (PlaybackService, Fake, StreamRecordStore) -> Unit) = runBlocking {
        val run = "${getpid()}-$name"
        val fake = Fake()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/Users/{id}") { call.respondText("{}", ContentType.Application.Json) }
                get("/Items/{id}") {
                    val id = call.parameters["id"]!!
                    call.respondText("""{"Id":"$id","Name":"Film $id","RunTimeTicks":${100 * 60_000L * 10_000},"UserData":{"PlaybackPositionTicks":0,"Played":false}}""", ContentType.Application.Json)
                }
                post("/Items/{id}/PlaybackInfo") {
                    val id = call.parameters["id"]!!
                    fake.playbackInfoBodies += call.receiveText()
                    val body = if (id.startsWith("transcode")) """{"MediaSources":[{"Id":"$id","Container":"mkv","SupportsDirectPlay":false,"TranscodingUrl":"/videos/$id/master.m3u8?ApiKey=x&TranscodeReasons=VideoBitrateNotSupported&VideoCodec=h264"}],"PlaySessionId":"psid-$id"}"""
                        else """{"MediaSources":[{"Id":"$id","Container":"mkv","SupportsDirectPlay":true}],"PlaySessionId":"psid-$id"}"""
                    call.respondText(body, ContentType.Application.Json)
                }
                post("/Sessions/Playing") { call.receiveText(); call.respond(HttpStatusCode.NoContent) }
                post("/Sessions/Playing/Progress") { call.receiveText(); call.respond(HttpStatusCode.NoContent) }
                post("/Sessions/Playing/Stopped") { call.receiveText(); call.respond(HttpStatusCode.NoContent) }
                post("/UserItems/{id}/UserData") { call.receiveText(); call.respondText("{}", ContentType.Application.Json) }
                delete("/Videos/ActiveEncodings") { call.respond(HttpStatusCode.NoContent) }
                post("/Sessions/Capabilities/Full") { call.respond(HttpStatusCode.NoContent) }
            }
        }.start(wait = false)
        val base = "http://127.0.0.1:${server.engine.resolvedConnectors().first().port}"
        val configStore = ConfigStore("/tmp/jellystructure-test-2205n-$run.toml")
        configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "server-token-$run")))
        val db = createDatabase("/tmp/jellystructure-test-2205n-$run.db")
        val mediaStore = MediaStore(db, JsTagStore("/tmp/jellystructure-test-2205n-$run-tags.json"), configStore)
        // A 2160p HDR10 HEVC file of 69.6 Mbps video, not on this disk: its stream bitrate is the scan's video bitrate (+5 %, +256 kb/s).
        val video = Track(0, "0:v:0", TrackKind.VIDEO, "hevc", null, null, default = true, forced = false, width = 3840, height = 2160, videoRange = "HDR",
            videoBitrate = 69_600_000, videoBitrateSource = "stream")
        for (id in listOf("film", "transcode-film")) mediaStore.addOrUpdate(MediaItem(
            id = id, title = id, year = 2026, kind = MediaKind.MOVIE, path = "/tmp/jellystructure-test-2205n-$id.mkv", tmdbId = null, imdbId = null,
            originalLanguage = "en", posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = listOf(video), jellyfinId = id,
        ))
        val records = StreamRecordStore(db)
        val service = PlaybackService(mediaStore, JellyfinClient(), configStore, PlaybackQoeStore(db), PlaybackStartSampleStore(db), RaviloDeviceService(db),
            writerScope = scope, playbackOutbox = SqlPlaybackOutbox(db, { _, _ -> null }), streamRecords = records)
        try {
            block(service, fake, records)
        } finally {
            scope.cancel()
            server.stop(100, 500)
            platform.posix.unlink("/tmp/jellystructure-test-2205n-$run.db")
        }
    }

    private fun device(id: String) = DeviceData(
        deviceId = "$id-${getpid()}", deviceToken = "dt-$id", jellyfinUserId = "u-$id", jellyfinUsername = "viewer",
        jellyfinUserToken = "jt-$id", isAdmin = false, platform = "tv", kind = "tv",
    )

    private val stueTv = ClientCapabilities(
        hlsAdaptive = true, supportsHdr10 = true, maxHevcBitrate = 60_000_000, maxH264Bitrate = 60_000_000, linkKind = "ethernet", linkMbps = 1000,
    )

    @Test fun `a client that reports decode health is asked no decode ceiling until its decode has failed`() = rig("learn") { service, fake, records ->
        val tv = device("tv-learn")
        val caps = stueTv.copy(reportsDecodeHealth = true)
        val ticket = service.startPlayback(tv, "film", caps)
        assertTrue(ticket.directPlay, "the reported film direct-plays")
        val streamBps = assertNotNull(ticket.streamBps, "a direct play of a client that reports decode health says how big its stream is")
        assertEquals(73_336_000L, streamBps, "69.6 Mbps of picture, +5 %, +256 kb/s (the scan has no file on this disk)")
        assertFalse("VideoBitrate" in fake.playbackInfoBodies.single(), "the advertised 60 Mbps is not a condition: ${fake.playbackInfoBodies.single()}")

        // Its decode fails: the client says so with the post that precedes its hand-over; the file's own video bitrate is the figure.
        service.recordHandoverFacts(tv, PlaybackQoeReport(itemId = "film", perItem = true, directPlay = true, droppedFrames = 400, renderedFrames = 9_000, decodeFailedCodec = "hevc"))
        assertEquals(69_600_000L, records.get(tv.deviceId)!!.decodeFailed["hevc"]?.bps)

        // The next start of the same file goes to the ladder: Jellyfin is told hevc above 0.9 × 69.6 Mbps does not play.
        service.startPlayback(tv, "film", caps)
        val second = fake.playbackInfoBodies.last()
        assertTrue(""""Codec":"hevc","Conditions":[{"Condition":"LessThanEqual","Property":"VideoBitrate","Value":"62640000"""" in second, second)
        assertFalse("54000000" in second, "and nothing is advertised")
    }

    @Test fun `an installed client keeps the advertised gate whatever is learned about it`() = rig("installed") { service, fake, records ->
        val tv = device("tv-installed")
        records.put(tv.deviceId, StreamRecord(decodeFailed = mapOf("hevc" to DecodeFailure(50_000_000, 10))), now = 10)
        service.startPlayback(tv, "film", stueTv.copy(maxVideoBitrate = 60_000_000))
        val body = fake.playbackInfoBodies.single()
        assertTrue(""""Codec":"hevc","Conditions":[{"Condition":"LessThanEqual","Property":"VideoBitrate","Value":"54000000"""" in body, body)
        assertFalse("45000000" in body, "a learned figure it never reported does not apply to a client that cannot hand over")
        assertEquals(null, service.startPlayback(device("tv-installed-2"), "film", stueTv).streamBps, "and its ticket is the one it always got")
    }

    @Test fun `a direct play left because its path could not carry it is held for 24 hours`() = rig("stalled") { service, _, records ->
        val tv = device("tv-stalled")
        service.recordHandoverFacts(tv, PlaybackQoeReport(itemId = "film", perItem = true, directPlay = true, stalledBps = 73_336_000))
        val rec = assertNotNull(records.get(tv.deviceId))
        assertEquals(73_336_000L, rec.stalledBps)
        assertTrue((service.takeOf(tv) ?: Long.MAX_VALUE) < 73_336_000L, "the file is no longer under what the device can take")
        // A repeat of the same fact does not restart the hold.
        val at = rec.stalledAt
        service.recordHandoverFacts(tv, PlaybackQoeReport(itemId = "film", perItem = true, directPlay = true, stalledBps = 73_336_000))
        assertEquals(at, records.get(tv.deviceId)!!.stalledAt)
        // Facts that are not a hand-over's change nothing.
        service.recordHandoverFacts(tv, PlaybackQoeReport(itemId = "film", perItem = true, directPlay = true))
        assertNull(records.get(tv.deviceId)!!.decodeFailed["hevc"])
    }

    /**
     * DEB-5364 (DEB-4541 FR-1, FR-27) — the second hazard (the first is the fold's, see StreamRecordTest): the route answers a QoE post before its fold has written the stall, and the Samsung's
     * restream follows its report at once, so the restream's negotiation read a record with no hold and a proven take got its copy back.
     * No wait between the post and the read here, as on the wire: the read must still see the hold.
     */
    @Test fun `a restream right after a report of two buffer_empty stalls sees the stall hold and goes to our ladder`() = rig("stallrace") { service, _, records ->
        val tv = device("tv-stallrace")
        service.serverFaults = ServerFaults(0)   // a stall within 2 min of this service's start is the server's (DEB-3104 FR-7): not what is tested here
        val now = kotlin.time.Clock.System.now().epochSeconds
        records.put(tv.deviceId, StreamRecord(provenBps = 50_000_000, provenAt = now, measuredBps = 60_000_000, measuredAt = now), now)
        val copy = 2_600_000L
        assertFalse(videoCopyRoute(service.takeOf(tv), copy, stallHold = service.stallHoldAfterReports(tv)).toLadder, "the proven path keeps its copy before any stall")
        val stalls = listOf(
            QoeStall(afterFirstFrameMs = 43_800, positionMs = 43_800, bufferedMs = 0, durationMs = 2_500, phase = "mid", variantBps = 600_000, cause = QoeStallCause.BUFFER_EMPTY),
            // The 4.4 s stall's own variant is null, as AVPlay answered nothing: the report's rung stands for it.
            QoeStall(afterFirstFrameMs = 80_000, positionMs = 80_000, bufferedMs = 0, durationMs = 4_400, phase = "mid", variantBps = null, cause = QoeStallCause.BUFFER_EMPTY),
        )
        service.recordQoe(tv, PlaybackQoeReport(itemId = "transcode-film", perItem = true, variantBandwidthBps = 600_000, rebufferCount = 2, stalls = stalls))
        val route = videoCopyRoute(service.takeOf(tv), copy, stallHold = service.stallHoldAfterReports(tv))
        assertTrue(route.toLadder, "the stall hold sends even a proven take to our ladder")
        assertEquals("video copy → our ladder (stall hold)", route.text)
        assertEquals(600_000L, records.get(tv.deviceId)!!.stalledBps)
    }

    /**
     * DEB-8550 (DEB-4541 FR-8) — the lab's case: a device proven at home (6.19 Mb/s, measured 82.8 Mb/s since) posts a start that failed with -1.
     * The route's write is made before it answers: the next start's copy goes to our ladder, and no 4xx/5xx report does.
     */
    @Test fun `a failed start writes the stall hold before the post answers and the copy then goes to our ladder`() = rig("startfail") { service, _, records ->
        val tv = device("tv-startfail")
        service.serverFaults = ServerFaults(0)
        val now = kotlin.time.Clock.System.now().epochSeconds
        records.put(tv.deviceId, StreamRecord(provenBps = 6_190_000, provenAt = now - 900, measuredBps = 82_800_000, measuredAt = now - 800), now - 800)
        val copy = 24_426_000L
        assertFalse(videoCopyRoute(service.takeOf(tv), copy, stallHold = service.stallHoldAfterReports(tv)).toLadder, "the home measurement sends the copy as it did")
        for (status in listOf(404, 503))
            service.recordStartFailure(tv, PlaybackQoeReport(itemId = "film", perItem = true, startFailureStatus = status, variantBandwidthBps = copy))
        assertNull(records.get(tv.deviceId)!!.startFailedAt, "a 4xx or a 5xx is no thin path")
        service.recordStartFailure(tv, PlaybackQoeReport(itemId = "film", perItem = true, startFailureStatus = -1, variantBandwidthBps = copy))
        val rec = records.get(tv.deviceId)!!
        assertEquals(copy, rec.stalledBps)
        assertEquals(rec.stalledAt, rec.startFailedAt)
        val route = videoCopyRoute(service.takeOf(tv), copy, stallHold = service.stallHoldAfterReports(tv))
        assertEquals("video copy → our ladder (stall hold)", route.text)
        assertEquals(FAILED_START_FLOOR_BPS, failedStartBudget(rec, rec.stalledAt!! + 300), "no measurement taken since: the floor starts")
    }

    @Test fun `a failed start inside the server-fault window writes nothing`() = rig("startfaulted") { service, _, records ->
        val tv = device("tv-startfaulted")
        service.serverFaults = ServerFaults(0)
        service.serverFaults.note(tv.deviceId, kotlin.time.Clock.System.now().epochSeconds - 30)
        service.recordStartFailure(tv, PlaybackQoeReport(itemId = "film", perItem = true, startFailureStatus = -1, variantBandwidthBps = 24_000_000))
        assertNull(records.get(tv.deviceId))
    }

    @Test fun `a hand-over ticket starts where the player will switch and an ordinary restream where it is`() = rig("handover") { service, _, _ ->
        val tv = device("tv-handover")
        val caps = stueTv.copy(reportsDecodeHealth = true)
        service.startPlayback(tv, "transcode-film", caps)
        val ahead = service.restream(tv, "transcode-film", -1, positionMs = 100_000, capabilities = caps, handoverAtMs = 112_000)
        assertEquals(112_000L, ahead.startPositionMs, "H, so our encoder starts at H's segment and the player cuts over there")
        assertFalse(ahead.directPlay)
        val now = service.restream(tv, "transcode-film", -1, positionMs = 100_000, capabilities = caps)
        assertEquals(100_000L, now.startPositionMs)
        val behind = service.restream(tv, "transcode-film", -1, positionMs = 100_000, capabilities = caps, handoverAtMs = 90_000)
        assertEquals(100_000L, behind.startPositionMs, "an H before the playhead is no hand-over at all")
    }
}
