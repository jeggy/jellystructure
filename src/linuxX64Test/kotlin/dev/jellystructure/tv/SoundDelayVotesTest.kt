package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.db.createDatabase
import dev.jellystructure.shared.tv.RaviloWireJson
import dev.jellystructure.shared.tv.SessionQueueReport
import dev.jellystructure.shared.tv.SoundDelayVote
import dev.jellystructure.shared.tv.SoundStream
import dev.jellystructure.shared.tv.SoundStreamRequest
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-9814 (DEB-8494 FR-17) — viewers' settled fine-tunes teach the default delay per TV model and speaker model. */
class SoundDelayVotesTest {
    private val dbPath = "/tmp/jellystructure-test-9814-votes-${getpid()}.db"
    private val db = createDatabase(dbPath)
    private var now = 1_000_000L
    private val votes = SoundDelayVotes(db) { now++ }

    @AfterTest fun cleanup() { platform.posix.unlink(dbPath) }

    private fun vote(fine: Int, auto: Int = 187, tv: String = "BRAVIA_4K_VH21", speaker: String = "Nest Wifi point") = SoundDelayVote(tv, speaker, auto, fine)

    // ── the median ─────────────────────────────────────────────────────────

    @Test fun `the median of an odd count is the middle one and of an even count the middle two's mean`() {
        assertEquals(20, SoundDelayVotes.median(listOf(90, -10, 20)))
        assertEquals(30, SoundDelayVotes.median(listOf(10, 20, 40, 100)))
        assertEquals(-5, SoundDelayVotes.median(listOf(-5)))
        assertEquals(-5, SoundDelayVotes.median(listOf(-10, 0)))
    }

    // ── 3 TVs before anything is served ─────────────────────────────────────

    @Test fun `nothing is served until three TVs have voted`() {
        assertNull(votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"))
        votes.record("tv-1", vote(40))
        votes.record("tv-2", vote(60))
        assertNull(votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "two TVs")
        votes.record("tv-3", vote(50))
        assertEquals(50, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "three TVs: the median")
        votes.record("tv-4", vote(100))
        assertEquals(55, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "four TVs: the middle two's mean")
    }

    // ── one vote per TV device ──────────────────────────────────────────────

    @Test fun `one vote per device for a pair of models and the latest replaces the earlier`() {
        repeat(5) { votes.record("tv-1", vote(40 + it)) }
        votes.record("tv-2", vote(60))
        assertNull(votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "one TV voting five times is one vote, and two TVs are not three")
        votes.record("tv-3", vote(50))
        assertEquals(50, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "tv-1's last vote (44) is its one: 44, 50, 60")
        votes.record("tv-1", vote(-80))
        assertEquals(50, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "-80, 50, 60: the replaced vote leaves the median where it was")
        votes.record("tv-3", vote(-100))
        assertEquals(-80, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "-100, -80, 60")
    }

    @Test fun `the same device on another speaker model is another pair and an unchanged vote is not a write`() {
        assertTrue(votes.record("tv-1", vote(40)))
        assertFalse(votes.record("tv-1", vote(40)), "re-sent with the report: nothing changes")
        assertTrue(votes.record("tv-1", vote(40, speaker = "Google Home Mini")))
        votes.record("tv-2", vote(40)); votes.record("tv-3", vote(40))
        assertEquals(40, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"))
        assertNull(votes.correction("BRAVIA_4K_VH21", "Google Home Mini"), "tv-1 alone")
    }

    // ── the clamp ───────────────────────────────────────────────────────────

    @Test fun `the correction is clamped to plus or minus 150 ms`() {
        listOf("tv-1", "tv-2", "tv-3").forEach { votes.record(it, vote(300)) }
        assertEquals(150, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"))
        listOf("tv-1", "tv-2", "tv-3").forEach { votes.record(it, vote(-260, speaker = "Other")) }
        assertEquals(-150, votes.correction("BRAVIA_4K_VH21", "Other"))
        listOf("tv-1", "tv-2", "tv-3").forEach { votes.record(it, vote(150, speaker = "Edge")) }
        assertEquals(150, votes.correction("BRAVIA_4K_VH21", "Edge"), "at the clamp, not past it")
    }

    // ── what is a vote, and which are counted ───────────────────────────────

    @Test fun `models match without case or outer space or underscores and a vote with no model or out of range is not a vote`() {
        assertTrue(votes.record("tv-1", vote(10, tv = " bravia 4k vh21 ", speaker = "NEST  WIFI POINT")))
        votes.record("tv-2", vote(20)); votes.record("tv-3", vote(30))
        assertEquals(20, votes.correction("Bravia_4K_VH21", " nest wifi point"))
        assertFalse(votes.record("tv-4", vote(10, tv = " ")), "no TV model")
        assertFalse(votes.record("tv-4", vote(10, speaker = "")), "no speaker model")
        assertFalse(votes.record("tv-4", vote(451)), "past the panel's range and the correction")
        assertFalse(votes.record("tv-4", vote(10, auto = -451)))
        assertFalse(votes.record("", vote(10)), "no device")
        assertNull(votes.correction(null, "Nest Wifi point"))
        assertNull(votes.correction("BRAVIA_4K_VH21", null))
        assertEquals(20, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "none of the refused ones was counted")
    }

    @Test fun `a vote measured from another automatic delay than the newest is not counted`() {
        votes.record("tv-1", vote(40, auto = 187)); votes.record("tv-2", vote(40, auto = 187)); votes.record("tv-3", vote(40, auto = 187))
        assertEquals(40, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"))
        votes.record("tv-4", vote(-60, auto = 207))   // the table changed: only the newest build's vote is against 207
        assertNull(votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "one vote against the new value")
        votes.record("tv-1", vote(-50, auto = 207)); votes.record("tv-2", vote(-70, auto = 207))
        assertEquals(-60, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"), "tv-3's old vote (auto 187) is out")
    }

    // ── the wire ────────────────────────────────────────────────────────────

    @Test fun `the new fields are optional on every message and an old body decodes as before`() {
        val v = vote(40)
        val report = SessionQueueReport(itemId = "film-1", soundDelayVote = v)
        val text = RaviloWireJson.encodeToString(SessionQueueReport.serializer(), report)
        assertTrue("\"sound_delay_vote\"" in text && "\"fine_tune_ms\":40" in text && "\"auto_ms\":187" in text, text)
        assertEquals(v, RaviloWireJson.decodeFromString<SessionQueueReport>(text).soundDelayVote)
        assertNull(RaviloWireJson.decodeFromString<SessionQueueReport>("""{"item_id":"film-1"}""").soundDelayVote, "an older TV sends none")
        assertEquals(SoundStreamRequest("film-1", 2, "BRAVIA_4K_VH21", "Nest Wifi point"),
            RaviloWireJson.decodeFromString<SoundStreamRequest>("""{"item_id":"film-1","audio_stream_index":2,"tv_model":"BRAVIA_4K_VH21","speaker_model":"Nest Wifi point"}"""))
        assertNull(RaviloWireJson.decodeFromString<SoundStreamRequest>("""{"item_id":"film-1"}""").tvModel)
        val old = """{"url":"/api/tv/stream/x/sound/main.m3u8","duration_ms":7201500,"audio_stream_index":3}"""
        assertNull(RaviloWireJson.decodeFromString<SoundStream>(old).delayCorrectionMs, "an older server answers none")
        val served = RaviloWireJson.encodeToString(SoundStream.serializer(), SoundStream("/x", 1, 3, delayCorrectionMs = -35))
        assertTrue("\"delay_correction_ms\":-35" in served, served)
    }

    // ── on the server's report door ─────────────────────────────────────────

    @Test fun `a vote on a queue report is kept for the device that sent it with no session to hold it`() = runBlocking {
        val sessions = PlaybackSessions(db) { now }
        fun tv(id: String) = DeviceData(id, "tok", "u1", "viewer", "", isAdmin = false, allowedLibraries = null, kind = "tv")
        listOf("tv-1" to 10, "tv-2" to 20, "tv-3" to 30).forEach { (id, fine) ->
            sessions.onQueueReport(tv(id), SessionQueueReport(itemId = "film-1", soundDelayVote = vote(fine)))
        }
        sessions.onQueueReport(tv("tv-3"), SessionQueueReport(itemId = "film-1", soundDelayVote = vote(30)))   // the 30 s resend
        assertEquals(20, votes.correction("BRAVIA_4K_VH21", "Nest Wifi point"))
    }
}
