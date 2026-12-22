package dev.jellystructure.shared.tv

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-10059 (FR-3, FR-9, FR-12) — Night sound's one additive field, on the five wire classes that carry it, both ways. */
class NightSoundWireTest {
    private val server = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val caps = RaviloWireJson.encodeToString(ClientCapabilities.serializer(), ClientCapabilities())

    @Test
    fun `an old app's bodies without the key decode as off`() {
        assertFalse(server.decodeFromString(PlaybackStartRequest.serializer(), """{"item_id":"i1","capabilities":$caps}""").nightSound)
        assertFalse(server.decodeFromString(PlaybackRestreamRequest.serializer(), """{"item_id":"i1","subtitle_stream_index":-1,"position_ms":5000}""").nightSound)
        assertFalse(server.decodeFromString(PrewarmRequest.serializer(), """{"item_id":"i1","capabilities":$caps}""").nightSound)
        assertFalse(server.decodeFromString(PreparePlaybackRequest.serializer(), """{"item_id":"i1","capabilities":$caps}""").nightSound)
    }

    @Test
    fun `an old server's ticket without the key decodes as off`() {
        val old = """{"jellyfin_base_url":"","access_token":"","item_id":"i1","container":"mkv","direct_play":true,"hls_url":null,"expires_at":1}"""
        assertFalse(RaviloWireJson.decodeFromString(StreamTicket.serializer(), old).nightSound)
    }

    @Test
    fun `on rides every request as night_sound and off stays off the wire`() {
        val c = ClientCapabilities()
        val on = listOf(
            RaviloWireJson.encodeToString(PlaybackStartRequest.serializer(), PlaybackStartRequest("i1", c, nightSound = true)),
            RaviloWireJson.encodeToString(PlaybackRestreamRequest.serializer(), PlaybackRestreamRequest("i1", -1, 5_000, nightSound = true)),
            RaviloWireJson.encodeToString(PrewarmRequest.serializer(), PrewarmRequest("i1", c, nightSound = true)),
            RaviloWireJson.encodeToString(PreparePlaybackRequest.serializer(), PreparePlaybackRequest("i1", c, nightSound = true)),
        )
        for (body in on) assertTrue(body.contains("\"night_sound\":true"), body)
        assertTrue(server.decodeFromString(PlaybackStartRequest.serializer(), on[0]).nightSound)
        assertTrue(server.decodeFromString(PlaybackRestreamRequest.serializer(), on[1]).nightSound)
        assertTrue(server.decodeFromString(PrewarmRequest.serializer(), on[2]).nightSound)
        assertTrue(server.decodeFromString(PreparePlaybackRequest.serializer(), on[3]).nightSound)
        assertFalse(server.encodeToString(PlaybackStartRequest.serializer(), PlaybackStartRequest("i1", c)).contains("night_sound"))
    }

    @Test
    fun `the ticket says it when the stream carries the filter and an old client ignores the key`() {
        val t = StreamTicket("", "", "i1", "ts", false, "/api/tv/stream/x/master.m3u8", expiresAt = 1, nightSound = true)
        val body = server.encodeToString(StreamTicket.serializer(), t)
        assertTrue(body.contains("\"night_sound\":true"), body)
        assertTrue(RaviloWireJson.decodeFromString(StreamTicket.serializer(), body).nightSound)
        assertFalse(server.encodeToString(StreamTicket.serializer(), t.copy(nightSound = false)).contains("night_sound"))
        // An old client's model has no such property: ignoreUnknownKeys keeps the rest of the ticket.
        assertEquals("i1", RaviloWireJson.decodeFromString(StreamTicket.serializer(), body).itemId)
    }

    @Test
    fun `the health feature has its name`() {
        assertEquals("night_sound", SERVER_FEATURE_NIGHT_SOUND)
    }
}
