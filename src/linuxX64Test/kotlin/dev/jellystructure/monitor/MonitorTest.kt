package dev.jellystructure.monitor

import dev.jellystructure.model.AdminSessionRow
import dev.jellystructure.model.MonitorBatch
import dev.jellystructure.model.MonitorFrame
import dev.jellystructure.model.MonitorScan
import dev.jellystructure.model.MonitorServer
import dev.jellystructure.model.MonitorSessionChanged
import dev.jellystructure.model.MonitorSessionEnded
import dev.jellystructure.model.MonitorSessionStarted
import dev.jellystructure.model.MonitorSnapshot
import dev.jellystructure.model.MonitorSummaryChanged
import dev.jellystructure.server.routes.MONITOR_JSON
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-8533 (FR-7–FR-14) — the monitor's state: what a Jellyfin `Sessions` read leaves of the other clients, FR-9's mapping of a
 * Ravilo play, the diff that decides which frames go out, and the hub that numbers, coalesces and drops them. The sockets and the
 * fence are in [dev.jellystructure.auth.MonitorSocketTest].
 */
class MonitorTest {
    private val parse = Json { ignoreUnknownKeys = true }
    private val now = 1_800_000_000L

    // ── Jellyfin sessions → counts (FR-7 (2), FR-10, FR-11; acceptance 1–3) ─────────────────────────────────────────────

    private fun iso(agoSec: Long): String = kotlin.time.Instant.fromEpochSeconds(now - agoSec).toString()

    private fun jf(device: String, user: String, playing: Boolean = false, transcoding: Boolean = false, agoSec: Long = 5, title: String = "A Secret Film"): String =
        """{"DeviceId":"$device","DeviceName":"$device's box","UserName":"$user","Client":"Jellyfin Web","LastActivityDate":"${iso(agoSec)}"""" +
            (if (playing) ""","NowPlayingItem":{"Name":"$title"},"PlayState":{"IsPaused":false}""" else "") +
            (if (transcoding) ""","TranscodingInfo":{"Bitrate":4000000}""" else "") + "}"

    private val isRavilo: (String) -> Boolean = { it.startsWith("ravilo-") }

    @Test fun pausedCountsIdleDoesNotLiveTvIsRaviloAndARaviloDevicesJellyfinSessionCountsOnce() {
        val body = "[" + listOf(
            jf("web-1", "mallory", playing = true),
            jf("tv-2", "mallory", playing = true, transcoding = true),
            jf("phone-3", "trent", agoSec = 20),                     // idle: a client, not a play
            jf("ravilo-d1-u1", "anna", playing = true),              // a Ravilo device: already one of the Ravilo plays
            jf("ravilo-d1-u1", "anna", playing = true),              // two Jellyfin sessions of it still count none here
            jf("old-4", "oscar", agoSec = 4_000),                    // not active for over 10 minutes: not a client
        ).joinToString(",") + "]"
        val c = countSessionsBody(body, isRavilo, now)!!
        assertEquals(2, c.playing)
        assertEquals(1, c.transcoding)
        assertEquals(3, c.clients, "web-1, tv-2 and phone-3 — each device once")
        assertEquals(setOf("ravilo-d1-u1"), c.raviloActive, "a Ravilo device is one entry however many sessions it holds")
        assertNull(countSessionsBody("not json", isRavilo, now))
    }

    @Test fun aQaUsersSessionChangesNothingAndNeitherDoesTheMonitorsOwnDevice() {
        val base = "[" + jf("web-1", "mallory", playing = true) + "]"
        val withQa = "[" + listOf(jf("web-1", "mallory", playing = true), jf("qa-box", "QA-viewer", playing = true, transcoding = true), jf("qa2", "qa-viewer-sso"), jf(MONITOR_JELLYFIN_DEVICE_ID, "api")).joinToString(",") + "]"
        assertEquals(countSessionsBody(base, isRavilo, now), countSessionsBody(withQa, isRavilo, now))
    }

    @Test fun aSocketMessageIsReadOnlyWhenItIsSessions() {
        val msg = """{"MessageType":"Sessions","Data":[${jf("web-1", "mallory", playing = true)}]}"""
        assertEquals(1, countSessionsMessage(msg, isRavilo, now)!!.playing)
        assertNull(countSessionsMessage("""{"MessageType":"KeepAlive"}""", isRavilo, now))
        assertNull(countSessionsMessage("""{"MessageType":"Sessions"}""", isRavilo, now))
    }

    // ── FR-9 ─────────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test fun progressIsRoundedDownToAStepOfFive() {
        assertEquals(0, progressStep(0, 1000))
        assertEquals(0, progressStep(49, 1000))      // 4.9 %
        assertEquals(5, progressStep(50, 1000))
        assertEquals(5, progressStep(99, 1000))      // 9.9 %
        assertEquals(10, progressStep(100, 1000))
        assertEquals(100, progressStep(5_000, 1000)) // past the end
        assertEquals(0, progressStep(500, null))
        assertEquals(0, progressStep(500, 0))
    }

    private fun row(
        id: String, kind: String = "film", title: String? = "A Film", subtitle: String? = null, state: String = "playing", positionMs: Long = 0, durationMs: Long? = 1_000_000,
        owner: String = "Anna", target: String = "Stue TV", icon: String = "tv", targetKind: String = "app", encoder: String? = null, createdAt: Long = 1_000, endedAt: Long? = null,
    ) = AdminSessionRow(
        id = id, revision = 1, ownerId = "u-$owner", ownerName = owner, kind = kind, title = title, subtitle = subtitle, targetKind = targetKind, targetId = "dev-$id",
        targetName = target, targetIcon = icon, state = state, positionMs = positionMs, durationMs = durationMs, createdAt = createdAt, encoder = encoder, endedAt = endedAt,
    )

    @Test fun aRowIsMappedFieldByField() {
        val film = row("s1", positionMs = 420_000, encoder = "ours").toMonitorDetail("android-tv")
        assertEquals("s1", film.id); assertEquals("Anna", film.user); assertEquals("Stue TV", film.device)
        assertEquals("tv", film.deviceKind); assertEquals("movie", film.kind); assertEquals("A Film", film.title)
        assertEquals("playing", film.state); assertEquals(40, film.progressPct); assertTrue(film.transcoding)
        assertEquals(420_000L, film.positionMs); assertEquals(1_000_000L, film.durationMs)
        assertEquals("1970-01-01T00:00:01Z", film.startedAt)

        assertEquals("The Show · S2E5", row("e", "episode", "The Show", "S2E5").toMonitorDetail(null).title)
        assertEquals("An Artist · A Song", row("m", "music", "A Song", "An Artist · An Album").toMonitorDetail(null).title)
        assertEquals("speaker", row("sp", icon = "speaker", targetKind = "cast").toMonitorDetail(null).deviceKind)
        assertEquals("cast", row("c", icon = "tv", targetKind = "cast").toMonitorDetail(null).deviceKind)
        assertEquals("phone", row("p", icon = "phone").toMonitorDetail(null).deviceKind)
        assertEquals("web", row("w", icon = "computer").toMonitorDetail("web").deviceKind)
        assertEquals("desktop", row("d", icon = "computer").toMonitorDetail("mac").deviceKind)
        assertEquals("buffering", row("b", state = "starting").toMonitorDetail(null).state)
        assertFalse(row("j", encoder = "jellyfin").toMonitorDetail(null).transcoding)

        val live = row("live:d", "live", "A Channel", "A Programme", durationMs = null).toMonitorDetail(null)
        assertEquals("live_tv", live.kind); assertEquals("A Channel", live.title); assertNull(live.progressPct)
        assertNull(live.positionMs)
    }

    // ── FR-14: the diff ──────────────────────────────────────────────────────────────────────────────────────────────

    private fun summaryOf(playing: Int, other: Int = 0) = dev.jellystructure.model.MonitorSummary(
        rev = 0, server = MonitorServer("ok", "1.0", "12.1", true), playing = playing, raviloPlaying = playing - other, raviloPaused = 0, otherPlaying = other,
        transcoding = 0, otherTranscoding = 0, clients = 1, scan = MonitorScan(false),
    )

    private fun stateOf(vararg rows: AdminSessionRow, other: Int = 0) = MonitorState(summaryOf(rows.size + other, other), rows.map { it.toMonitorDetail(null) })

    @Test fun aPositionInsideOneStepIsNoChangeAndCrossingItIsOneSessionChanged() {
        val a = stateOf(row("s1", positionMs = 10_000))
        val inside = stateOf(row("s1", positionMs = 49_000))
        val crossed = stateOf(row("s1", positionMs = 51_000))
        assertEquals(emptyList(), diffMonitor(a, inside, 7).first)
        val (events, rev) = diffMonitor(a, crossed, 7)
        assertEquals(8L, rev)
        val e = assertIs<MonitorSessionChanged>(events.single())
        assertEquals(8L, e.rev); assertEquals("s1", e.id)
        assertEquals(setOf("progress_pct"), e.changes.keys)
        assertEquals("5", e.changes["progress_pct"]!!.jsonPrimitive.content)
    }

    @Test fun aPauseATitleAndTheEncoderEachSendOneChangeWithOnlyWhatMoved() {
        val a = stateOf(row("s1"))
        assertEquals(setOf("state"), assertIs<MonitorSessionChanged>(diffMonitor(a, stateOf(row("s1", state = "paused")), 0).first.single()).changes.keys)
        assertEquals(setOf("title"), assertIs<MonitorSessionChanged>(diffMonitor(a, stateOf(row("s1", title = "Other")), 0).first.single()).changes.keys)
        assertEquals(setOf("transcoding"), assertIs<MonitorSessionChanged>(diffMonitor(a, stateOf(row("s1", encoder = "ours")), 0).first.single()).changes.keys)
    }

    @Test fun startedEndedAndSummaryFramesAreNumberedInOrder() {
        val old = stateOf(row("s1", createdAt = 1))
        val new = stateOf(row("s2", createdAt = 3), row("s3", createdAt = 2), other = 1)
        val (events, rev) = diffMonitor(old, new, 10)
        assertEquals(listOf("s3", "s2"), events.filterIsInstance<MonitorSessionStarted>().map { it.session.id }, "oldest first")
        assertEquals("s1", events.filterIsInstance<MonitorSessionEnded>().single().id)
        val summary = events.last()
        assertIs<MonitorSummaryChanged>(summary)
        assertEquals(rev, summary.rev); assertEquals(rev, summary.summary.rev)
        assertEquals((11L..rev).toList(), events.map { it.rev })
    }

    // ── the hub ─────────────────────────────────────────────────────────────────────────────────────────────────────

    private class Rig(val scope: CoroutineScope) {
        @kotlin.concurrent.Volatile var rows: List<AdminSessionRow> = emptyList()
        @kotlin.concurrent.Volatile var other = OtherPlays()
        val sources = MonitorSources(ravilo = { rows }, other = { other }, server = { MonitorServer("ok", "1.0", "12.1", true) }, scan = { MonitorScan(false) })
        val hub = MonitorHub(scope, sources, windowMs = 200, minRefreshMs = 0, tickMs = 60_000)
    }

    private fun hub(body: suspend Rig.() -> Unit) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try { withTimeout(30_000) { Rig(scope).body() } } finally { scope.cancel() }
    }

    private suspend fun MonitorSubscription.frame(ms: Long = 3_000): MonitorFrame? = withTimeoutOrNull(ms) { nextFrame() }

    @Test fun theFirstFrameIsASnapshotAndAMoveInsideAStepSendsNothingButCrossingItSendsOne() = hub {
        rows = listOf(row("s1", positionMs = 10_000))
        val opened = hub.subscribe("t1")!!
        assertEquals(1, opened.snapshot.sessions.size)
        assertEquals("s1", opened.snapshot.sessions.single().id)
        val sub = opened.subscription

        rows = listOf(row("s1", positionMs = 40_000))   // 4 %: still the 0 step
        hub.summary()
        assertNull(sub.frame(600), "a move inside a 5 % step sends nothing")

        rows = listOf(row("s1", positionMs = 60_000))
        hub.summary()
        val f = assertIs<MonitorSessionChanged>(sub.frame())
        assertEquals("5", f.changes["progress_pct"]!!.jsonPrimitive.content)
        assertEquals(opened.snapshot.rev + 1, f.rev)
        assertNull(sub.frame(600), "exactly one")
    }

    @Test fun aPauseSendsOneSessionChanged() = hub {
        rows = listOf(row("s1"))
        val sub = hub.subscribe("t1")!!.subscription
        rows = listOf(row("s1", state = "paused"))
        hub.summary()
        // The pause also moves ravilo_paused, so the window holds the change and the summary: one batch.
        val b = assertIs<MonitorBatch>(sub.frame())
        assertEquals(1, b.events.filterIsInstance<MonitorSessionChanged>().size)
        assertEquals("paused", b.events.filterIsInstance<MonitorSessionChanged>().single().changes["state"]!!.jsonPrimitive.content)
    }

    @Test fun threeChangesInOneWindowArriveAsOneBatchAndALoneChangeAsItself() = hub {
        val sub = hub.subscribe("t1")!!.subscription
        rows = listOf(row("s1"))
        hub.summary()
        rows = listOf(row("s1", state = "paused"))
        hub.summary()
        other = OtherPlays(playing = 2, transcoding = 1, clients = 2)
        hub.summary()
        val b = assertIs<MonitorBatch>(sub.frame())
        assertTrue(b.events.size >= 3, "started, paused and the other clients' numbers: ${b.events}")
        assertEquals(b.events.last().rev, b.rev)
        assertNull(sub.frame(600), "one frame for the window")

        rows = listOf(row("s1", state = "paused", title = "Renamed"))
        hub.summary()
        assertIs<MonitorSessionChanged>(sub.frame(), "a single change goes out as itself, not wrapped")
    }

    @Test fun aClientMoreThanThreeFramesBehindIsSentASnapshotNotTheBacklog() = hub {
        rows = listOf(row("s1"))
        val sub = hub.subscribe("t1")!!.subscription
        // Five windows nobody reads: the queue holds 3, the 4th drops it for a snapshot marker.
        for (i in 1..5) {
            rows = listOf(row("s1", title = "Title $i"))
            hub.summary()
            delay(350)
        }
        val first = sub.frame()
        assertIs<MonitorSnapshot>(first)
        assertEquals("Title 5", first.sessions.single().title)
        assertNull(sub.frame(600), "nothing older follows the snapshot")
    }

    @Test fun theFifthSocketOfATokenIsRefusedAndAnotherTokenIsNot() = hub {
        repeat(4) { assertTrue(hub.subscribe("t1") != null) }
        assertTrue(hub.socketsFull("t1"))
        assertNull(hub.subscribe("t1"))
        assertFalse(hub.socketsFull("t2"))
        assertTrue(hub.subscribe("t2") != null)
    }

    @Test fun closingATokenEndsItsFeedsAtOnceWithTheCode() = hub {
        val a = hub.subscribe("t1")!!.subscription
        val b = hub.subscribe("t2")!!.subscription
        hub.closeToken("t1", MONITOR_CLOSE_REVOKED, "token_revoked")
        assertNull(a.frame(500))
        assertEquals(MONITOR_CLOSE_REVOKED to "token_revoked", a.closeReason())
        assertFalse(hub.socketsFull("t1"))
        rows = listOf(row("s1"))
        hub.summary()
        assertTrue(b.frame() != null, "another token's feed is untouched")
    }

    // ── acceptance 2: nothing of another client's reaches the wire ──────────────────────────────────────────────────

    @Test fun noRouteOrFrameNamesANonRaviloUserDeviceOrTitle() = hub {
        val body = "[" + listOf(
            jf("web-1", "Mallory", playing = true, title = "Quiet Hours Of A Secret Film"),
            jf("tv-2", "Trent", playing = true, transcoding = true, title = "Another Secret Film"),
            jf("phone-3", "Oscar"),
        ).joinToString(",") + "]"
        val counts = countSessionsBody(body, isRavilo, now)!!
        other = OtherPlays(counts.playing, counts.transcoding, counts.clients)
        rows = listOf(row("s1", positionMs = 500_000))
        val sub = hub.subscribe("t1")!!.subscription
        rows = listOf(row("s1", positionMs = 600_000, state = "paused"))
        hub.summary()
        val summaryJson = MONITOR_JSON.encodeToString(dev.jellystructure.model.MonitorSummary.serializer(), hub.summary())
        val sessionsJson = MONITOR_JSON.encodeToString(dev.jellystructure.model.MonitorSessions.serializer(), hub.sessions())
        val pushed = buildList {
            add(MONITOR_JSON.encodeToString(MonitorFrame.serializer(), hub.subscribe("t2")!!.snapshot))
            sub.frame()?.let { add(MONITOR_JSON.encodeToString(MonitorFrame.serializer(), it)) }
        }
        val wire = (listOf(summaryJson, sessionsJson) + pushed).joinToString("\n")
        for (leak in listOf("Mallory", "Trent", "Oscar", "web-1", "tv-2", "phone-3", "Secret Film", "box")) assertFalse(leak in wire, "the monitor's output names '$leak'")
        assertTrue("\"other_playing\":2" in summaryJson && "\"other_transcoding\":1" in summaryJson, summaryJson)
        assertTrue("Anna" in sessionsJson, "the Ravilo play is named in full")
        // Exact positions are the sessions route's alone, never a frame's.
        assertTrue(pushed.none { "position_ms" in it || "duration_ms" in it }, "a pushed frame never carries an exact position: $pushed")
        assertTrue("\"position_ms\":600000" in sessionsJson, "GET /api/monitor/sessions does")
    }

    @Test fun summaryNumbersAddUpAndAnEndedPlayIsNotLive() = hub {
        rows = listOf(row("s1", encoder = "ours"), row("s2", state = "paused"), row("s3", endedAt = 99))
        other = OtherPlays(playing = 2, transcoding = 1, clients = 3)
        val s = hub.summary()
        assertEquals(4, s.playing); assertEquals(2, s.raviloPlaying); assertEquals(1, s.raviloPaused); assertEquals(2, s.otherPlaying)
        assertEquals(2, s.transcoding); assertEquals(1, s.otherTranscoding); assertEquals(3, s.clients)
        assertEquals(2, hub.sessions().sessions.size)
        assertEquals(2, hub.sessions().otherPlaying)
    }
}
