package dev.jellystructure.shared.tv

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R368 + R369 — the sessions' wire: additive fields, the events-URL opt-in, the commands and their stale check. */
class SessionWireTest {
    private val lenient = Json { ignoreUnknownKeys = true }

    @Test fun aStreamTicketFromAnOlderServerDecodesWithoutASessionId() {
        val t = lenient.decodeFromString(StreamTicket.serializer(),
            """{"jellyfin_base_url":"http://x","access_token":"","item_id":"i","container":"mkv","direct_play":true,"hls_url":null,"start_position_ms":0,"subtitles":[],"audio":[],"trickplay_url":null,"expires_at":1}""")
        assertNull(t.sessionId)
    }

    // DEB-5849 (FR-1) — the preview descriptor is optional both ways: an older server's ticket has none, and a key the reader does not know inside it is ignored.
    @Test fun aStreamTicketFromAnOlderServerHasNoScrubPreviews() {
        val t = lenient.decodeFromString(StreamTicket.serializer(),
            """{"jellyfin_base_url":"http://x","access_token":"","item_id":"i","container":"mkv","direct_play":true,"hls_url":null,"expires_at":1}""")
        assertNull(t.scrubPreviews)
    }

    // DEB-8864 (DEB-8849 FR-5) — a download ticket carries the descriptor too, additively: an older server's has none.
    @Test fun aDownloadTicketFromAnOlderServerHasNoScrubPreviewsAndANewOneReadsThemBack() {
        val old = lenient.decodeFromString(DownloadTicket.serializer(),
            """{"kind":"file","quality":"original","url":"u","bytes":1,"expires_at":1,"item_kind":"movie","item":{}}""")
        assertNull(old.scrubPreviews)
        val t = lenient.decodeFromString(DownloadTicket.serializer(),
            """{"kind":"file","quality":"original","url":"u","bytes":1,"expires_at":1,"item_kind":"movie","item":{},
               "scrub_previews":{"url":"/api/tv/previews/i/s/320/{sheet}.jpg","width":320,"height":180,"columns":10,"rows":10,"count":19,"interval_ms":10000}}""")
        assertEquals(ScrubPreviews("/api/tv/previews/i/s/320/{sheet}.jpg", 320, 180, 10, 10, 19, 10_000), t.scrubPreviews)
    }

    @Test fun aScrubPreviewsDescriptorDecodesAndIgnoresAnUnknownKeyInsideIt() {
        val t = lenient.decodeFromString(StreamTicket.serializer(),
            """{"jellyfin_base_url":"http://x","access_token":"","item_id":"i","container":"mkv","direct_play":true,"hls_url":null,"expires_at":1,
               "scrub_previews":{"url":"/api/tv/previews/i/s/320/{sheet}.jpg","width":320,"height":180,"columns":10,"rows":10,"count":19,"interval_ms":10000,"future":true}}""")
        assertEquals(ScrubPreviews("/api/tv/previews/i/s/320/{sheet}.jpg", 320, 180, 10, 10, 19, 10_000), t.scrubPreviews)
    }

    @Test fun aRequestWithASessionIdDecodesWhereUnknownKeysAreIgnored() {
        val text = Json.encodeToString(PlaybackProgressRequest.serializer(), PlaybackProgressRequest("i", 5, sessionId = "ps-1"))
        assertTrue("\"session_id\":\"ps-1\"" in text)
        // An older reader without the field: ignored.
        val back = lenient.decodeFromString(PlaybackStopRequest.serializer(), """{"item_id":"i","position_ms":5,"session_id":"ps-1","future":1}""")
        assertEquals("ps-1", back.sessionId)
    }

    @Test fun sessionEventsRoundTripWithServerNowAndReconnecting() {
        val v = SessionView(id = "s", revision = 2, owner = SessionOwner("u", "Anna"), kind = "music", target = SessionTarget("cast", "d", "Office", "speaker"),
            state = "playing", reconnecting = true)
        val text = Json.encodeToString(SessionStateEnvelope.serializer(), SessionStateEnvelope(session = v, serverNowMs = 99))
        val back = lenient.decodeFromString(SessionStateEnvelope.serializer(), text)
        assertTrue(back.session.reconnecting)
        assertEquals(99, back.serverNowMs)
        assertEquals("session_state", back.type)
    }

    @Test fun theFeaturesQueryIsAbsentWithoutFeatures() {
        assertNull(eventsFeaturesQuery(emptySet()))
        assertEquals("session_control,sessions", eventsFeaturesQuery(setOf("sessions", "session_control")))
    }

    @Test fun sessionCommandsReadAsThePlayersOwnControls() {
        assertEquals(RemoteCommand.Pause, sessionRemoteCommand(SessionCommandRequest(op = "pause")))
        assertEquals(RemoteCommand.SeekTo(30_000), sessionRemoteCommand(SessionCommandRequest(op = "seek", positionMs = 30_000)))
        assertEquals(RemoteCommand.Jump(3), sessionRemoteCommand(SessionCommandRequest(op = "jump", index = 3)))
        assertEquals(RemoteCommand.SetShuffle(true), sessionRemoteCommand(SessionCommandRequest(op = "set_shuffle", on = true)))
        assertEquals(RemoteCommand.SetRepeat("one"), sessionRemoteCommand(SessionCommandRequest(op = "set_repeat", mode = "one")))
        assertEquals(RemoteCommand.SelectAudio(1), sessionRemoteCommand(SessionCommandRequest(op = "set_audio", index = 1)))
        assertEquals(RemoteCommand.QueueMove(1, 4), sessionRemoteCommand(SessionCommandRequest(op = "queue_move", index = 1, to = 4)))
        assertEquals(RemoteCommand.SetVolume(40), sessionRemoteCommand(SessionCommandRequest(op = "set_volume", level = 40)))
    }

    // DEB-2961 (one-remote FR-2, FR-14) — the caption size is an op, mapped for an app's player and for the receiver.
    @Test fun aSubtitleSizeReadsAsThePlayersOwnControlAndTheReceiversSubsize() {
        assertEquals(RemoteCommand.SetSubtitleSize("L"), sessionRemoteCommand(SessionCommandRequest(op = "set_subtitle_size", size = "L")))
        assertEquals("subsize", castCommandForSession(SessionCommandRequest(op = "set_subtitle_size", size = "S"), music = false)?.type)
        assertEquals("S", castCommandForSession(SessionCommandRequest(op = "set_subtitle_size", size = "S"), music = false)?.size)
        assertTrue("set_subtitle_size" in SESSION_OPS_CONTROL)
        assertFalse("set_subtitle_size" in SESSION_OPS_LEGACY)
    }

    @Test fun aSubtitleSizeOtherThanSMLReadsAsNothing() {
        assertNull(sessionRemoteCommand(SessionCommandRequest(op = "set_subtitle_size", size = "XL")))
        assertNull(sessionRemoteCommand(SessionCommandRequest(op = "set_subtitle_size")))
        assertNull(castCommandForSession(SessionCommandRequest(op = "set_subtitle_size", size = "huge"), music = false))
    }

    @Test fun theSubtitleSizeFieldsAreOptionalOnTheWire() {
        val v = SessionView(id = "s", revision = 1, owner = SessionOwner("u", "Anna"), kind = "film", target = SessionTarget("app", "d", "TV", "tv"), state = "playing")
        // An older server's detail has no `sub_size`; an older app's request has no `size`.
        val old = lenient.decodeFromString(SessionDetail.serializer(), Json.encodeToString(SessionView.serializer(), v).let { """{"session":$it}""" })
        assertNull(old.subSize)
        assertNull(lenient.decodeFromString(SessionCommandRequest.serializer(), """{"op":"pause"}""").size)
        val withSize = Json.encodeToString(SessionDetail.serializer(), SessionDetail(session = v, subSize = "L"))
        assertTrue("\"sub_size\":\"L\"" in withSize)
        assertEquals("L", lenient.decodeFromString(SessionQueueReport.serializer(), """{"item_id":"i","sub_size":"L"}""").subSize)
    }

    // DEB-6646 (one-remote FR-14) — *Playing from* is optional both ways, and the reorder is the op that already exists.
    @Test fun playingFromIsOptionalOnTheReportAndTheDetailAndReorderIsQueueMove() {
        val v = SessionView(id = "s", revision = 1, owner = SessionOwner("u", "Anna"), kind = "music", target = SessionTarget("app", "d", "Mac", "computer"), state = "playing")
        assertNull(lenient.decodeFromString(SessionQueueReport.serializer(), """{"item_id":"i","queue":["i","j"]}""").playingFrom, "an older app reports none")
        assertNull(lenient.decodeFromString(SessionDetail.serializer(), Json.encodeToString(SessionView.serializer(), v).let { """{"session":$it}""" }).playingFrom, "an older server sends none")
        assertEquals("Harbour Lights", lenient.decodeFromString(SessionQueueReport.serializer(), """{"item_id":"i","playing_from":"Harbour Lights"}""").playingFrom)
        val sent = Json.encodeToString(SessionDetail.serializer(), SessionDetail(session = v, playingFrom = "Harbour Lights"))
        assertTrue("\"playing_from\":\"Harbour Lights\"" in sent, sent)
        assertEquals("Harbour Lights", lenient.decodeFromString(SessionDetail.serializer(), sent).playingFrom)
        // The reorder: no second op, the one every holder already obeys.
        assertTrue("queue_move" in SESSION_OPS_CONTROL)
        assertEquals(RemoteCommand.QueueMove(3, 5), sessionRemoteCommand(SessionCommandRequest(op = "queue_move", index = 3, to = 5)))
    }

    // DEB-2667 (one-remote FR-2, FR-14) — next-up and the series name are additive, and the cancel is an op like the rest.
    @Test fun aNextUpCancelReadsAsThePlayersOwnControlAndTheReceiversNextupCancel() {
        assertEquals(RemoteCommand.NextUpCancel, sessionRemoteCommand(SessionCommandRequest(op = "nextup_cancel")))
        assertEquals("nextup_cancel", castCommandForSession(SessionCommandRequest(op = "nextup_cancel"), music = false)?.type)
        assertTrue("nextup_cancel" in SESSION_OPS_CONTROL)
        assertFalse("nextup_cancel" in SESSION_OPS_LEGACY)
    }

    @Test fun theNextUpAndSeriesFieldsAreOptionalOnTheWire() {
        val v = SessionView(id = "s", revision = 1, owner = SessionOwner("u", "Anna"), kind = "episode", target = SessionTarget("app", "d", "TV", "tv"), state = "playing")
        val old = lenient.decodeFromString(SessionDetail.serializer(), Json.encodeToString(SessionView.serializer(), v).let { """{"session":$it}""" })
        assertNull(old.nextUp)
        assertNull(old.session.seriesName)
        assertNull(lenient.decodeFromString(SessionQueueReport.serializer(), """{"item_id":"i"}""").nextUp)
        val sent = Json.encodeToString(SessionDetail.serializer(), SessionDetail(session = v.copy(seriesName = "Tidewater"), nextUp = SessionNextUp(secs = 9, title = "Low Water", at = 5)))
        assertTrue("\"series_name\":\"Tidewater\"" in sent)
        assertTrue("\"next_up\":{" in sent && "\"secs\":9" in sent)
        val report = lenient.decodeFromString(SessionQueueReport.serializer(), """{"item_id":"i","next_up":{"secs":4,"asking":true}}""")
        assertEquals(SessionNextUp(secs = 4, asking = true), report.nextUp)
        assertEquals(EVENTS_FEATURE_NEXT_UP, "next_up")
    }

    @Test fun anUnknownOpReadsAsNothing() = assertNull(sessionRemoteCommand(SessionCommandRequest(op = "teleport")))

    @Test fun aRoomsVolumeIsNotThePlayersOwn() = assertNull(sessionRemoteCommand(SessionCommandRequest(op = "set_volume", level = 40, castDeviceId = "room-1")))

    @Test fun aSessionCommandMapsOntoTheSendersCastCommandHandlers() {
        assertEquals("play_at", castCommandForSession(SessionCommandRequest(op = "jump", index = 2), music = true)?.type)
        assertEquals(2, castCommandForSession(SessionCommandRequest(op = "jump", index = 2), music = true)?.index)
        assertEquals("prev", castCommandForSession(SessionCommandRequest(op = "previous"), music = true)?.type)
        assertEquals("shuffle", castCommandForSession(SessionCommandRequest(op = "set_shuffle", on = true), music = true)?.type)
        assertEquals("subtitle", castCommandForSession(SessionCommandRequest(op = "set_subtitle", index = -1), music = false)?.type)
        assertNull(castCommandForSession(SessionCommandRequest(op = "pause"), music = true))
    }

    private fun env(op: String, item: String? = null, index: Int? = null, rev: Int? = null) =
        SessionCommandEnvelope(sessionId = "s", command = SessionCommandRequest(op = op), expectItem = item, expectIndex = index, queueRev = rev)

    @Test fun aMismatchedExpectedItemOrIndexIsStale() {
        assertTrue(sessionCommandIsStale(env("next", item = "song-1"), currentItemId = "song-2", currentIndex = 1, queueRev = 0))
        assertTrue(sessionCommandIsStale(env("next", index = 0), "song-1", 1, 0))
        assertFalse(sessionCommandIsStale(env("next", item = "song-1", index = 0), "song-1", 0, 0))
    }

    @Test fun aMismatchedQueueRevIsStale() {
        assertTrue(sessionCommandIsStale(env("queue_move", rev = 3), "a", 0, 4))
        assertFalse(sessionCommandIsStale(env("queue_move", rev = 4), "a", 0, 4))
    }

    @Test fun noExpectationBehavesAsToday() {
        assertFalse(sessionCommandIsStale(env("next"), "a", 0, 4))
        assertFalse(sessionCommandIsStale(env("pause", item = "zzz"), "a", 0, 4), "play and pause are never stale")
    }

    @Test fun castCommandWithoutExpectIndexDecodesAsTodayAndAnOlderReaderIgnoresIt() {
        val old = lenient.decodeFromString(CastCommand.serializer(), """{"type":"next"}""")
        assertNull(old.expectIndex)
        val text = Json.encodeToString(CastCommand.serializer(), CastCommand("next", expectIndex = 4, expectItem = "song-5"))
        assertTrue("\"expect_index\":4" in text)
        val read = lenient.decodeFromString(CastCommand.serializer(), text)
        assertEquals(4, read.expectIndex)
    }

    // DEB-8858 (FR-7) — the seek-preview counts are additive both ways: an older app's report has none, and a newer one's round-trips.
    @Test fun aQoeReportWithoutTheScrubFieldsDecodesToTheDefaults() {
        val r = lenient.decodeFromString(PlaybackQoeReport.serializer(), """{"item_id":"i","dropped_frames":2}""")
        assertEquals(0, r.scrubTilesShown); assertEquals(0, r.scrubTilesMissing); assertNull(r.scrubTileFailure)
    }

    @Test fun aQoeReportWithTheScrubFieldsWritesSnakeCaseAndReadsBack() {
        val text = Json { encodeDefaults = true }.encodeToString(PlaybackQoeReport.serializer(),
            PlaybackQoeReport(itemId = "i", scrubTilesShown = 4, scrubTilesMissing = 1, scrubTileFailure = "decode"))
        assertTrue("\"scrub_tiles_shown\":4" in text && "\"scrub_tiles_missing\":1" in text && "\"scrub_tile_failure\":\"decode\"" in text, text)
        val back = lenient.decodeFromString(PlaybackQoeReport.serializer(), text)
        assertEquals(4, back.scrubTilesShown); assertEquals("decode", back.scrubTileFailure)
    }

    // DEB-11791 (DEB-11787 FR-7) — the seek measure is additive both ways: an older app's report has none (0), a newer one's round-trips under its snake_case names.
    @Test fun aQoeReportWithoutTheSeekFieldsDecodesToZero() {
        val r = lenient.decodeFromString(PlaybackQoeReport.serializer(), """{"item_id":"i","dropped_frames":2}""")
        assertEquals(0, r.seeks); assertEquals(0L, r.seekToPictureMsSum); assertEquals(0L, r.seekToPictureMsMax)
    }

    @Test fun aQoeReportWithTheSeekFieldsWritesSnakeCaseAndReadsBack() {
        val text = Json { encodeDefaults = true }.encodeToString(PlaybackQoeReport.serializer(),
            PlaybackQoeReport(itemId = "i", seeks = 3, seekToPictureMsSum = 1_450, seekToPictureMsMax = 900))
        assertTrue("\"seeks\":3" in text && "\"seek_to_picture_ms_sum\":1450" in text && "\"seek_to_picture_ms_max\":900" in text, text)
        val back = lenient.decodeFromString(PlaybackQoeReport.serializer(), text)
        assertEquals(3, back.seeks); assertEquals(1_450L, back.seekToPictureMsSum); assertEquals(900L, back.seekToPictureMsMax)
    }

    // DEB-9201 (FR-1) — how a play ended is additive both ways: an older app's report has none, a newer one's round-trips, and a key a future client adds is ignored.
    @Test fun aQoeReportWithoutTheEndFieldsDecodesToNulls() {
        val r = lenient.decodeFromString(PlaybackQoeReport.serializer(), """{"item_id":"i","a_future_field":1}""")
        assertNull(r.endedBy); assertNull(r.playError); assertNull(r.playErrorRecoveryTried); assertNull(r.playErrorPositionMs)
    }

    @Test fun aQoeReportWithTheEndFieldsWritesSnakeCaseAndReadsBack() {
        val text = Json { encodeDefaults = true }.encodeToString(PlaybackQoeReport.serializer(),
            PlaybackQoeReport(itemId = "i", endedBy = "error", playError = "PLAYER_ERROR_CONNECTION_FAILED", playErrorRecoveryTried = true, playErrorPositionMs = 2900))
        assertTrue("\"ended_by\":\"error\"" in text && "\"play_error\":\"PLAYER_ERROR_CONNECTION_FAILED\"" in text &&
            "\"play_error_recovery_tried\":true" in text && "\"play_error_position_ms\":2900" in text, text)
        val back = lenient.decodeFromString(PlaybackQoeReport.serializer(), text)
        assertEquals("error", back.endedBy); assertEquals(true, back.playErrorRecoveryTried); assertEquals(2900L, back.playErrorPositionMs)
    }

    // DEB-8865 (DEB-8849 FR-6) — the remote's picture of a scrub rides on the session row, additive both ways.
    @Test fun aSessionRowCarriesTheScrubPreviewsAndAnOlderRowHasNone() {
        val cut = ScrubPreviews("/api/tv/previews/i/s/320/{sheet}.jpg", 320, 180, 10, 10, 19, 10_000)
        val v = SessionView(id = "s", revision = 1, owner = SessionOwner("u", "Anna"), kind = "film", target = SessionTarget("cast", "d", "TV", "tv"), state = "playing", scrubPreviews = cut)
        val text = Json.encodeToString(SessionView.serializer(), v)
        assertTrue("\"scrub_previews\":{\"url\":\"/api/tv/previews/i/s/320/{sheet}.jpg\"" in text, text)
        assertEquals(cut, lenient.decodeFromString(SessionView.serializer(), text).scrubPreviews)
        val old = """{"id":"s","revision":1,"owner":{"id":"u","name":"Anna"},"kind":"film","target":{"kind":"cast","id":"d","name":"TV","icon":"tv"},"state":"playing"}"""
        assertNull(lenient.decodeFromString(SessionView.serializer(), old).scrubPreviews)
        // An older app ignores the key it does not know.
        assertNull(lenient.decodeFromString(SessionView.serializer(), old.dropLast(1) + ""","future":1}""").scrubPreviews)
    }

    // DEB-10345 (R370 FR-R370-14) — a session_load's markers are optional both ways.
    @Test fun aSessionLoadCarriesItsItemsMarkersAndAnOlderServersHasNone() {
        val old = lenient.decodeFromString(SessionLoadEnvelope.serializer(), """{"session_id":"s","kind":"episode","items":["e"],"start_ms":30000}""")
        assertNull(old.segments)
        val withMarkers = lenient.decodeFromString(SessionLoadEnvelope.serializer(),
            """{"session_id":"s","kind":"episode","items":["e"],"segments":{"intro_start_ms":2600,"intro_end_ms":129500}}""")
        assertEquals(TvSegmentMarkers(introStartMs = 2_600, introEndMs = 129_500), withMarkers.segments)
    }
}
