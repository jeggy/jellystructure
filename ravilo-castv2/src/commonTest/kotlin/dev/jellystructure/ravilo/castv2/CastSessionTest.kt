package dev.jellystructure.ravilo.castv2

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val APP = "ABCD1234"

/** A device on the other end of the wire: records what the sender says, answers what [answer] says to. */
private class FakeDevice(var answer: (CastMessage, JsonObject?) -> List<CastMessage> = { _, _ -> emptyList() }) : CastTransport {
    private val toSender = Channel<ByteArray>(Channel.UNLIMITED)
    private val reader = CastFrameReader()
    val heard = mutableListOf<CastMessage>()
    var closed = false
    override val incoming = toSender

    override suspend fun send(bytes: ByteArray) {
        for (m in reader.feed(bytes)) {
            heard += m
            answer(m, parsePayload(m.payloadUtf8)).forEach { say(it) }
        }
    }

    fun say(m: CastMessage) { toSender.trySend(m.frame()) }
    override fun close() { closed = true; toSender.close() }

    fun types(ns: String? = null) = heard.filter { ns == null || it.namespace == ns }.map { parsePayload(it.payloadUtf8)?.let(CastParse::type) }
}

private fun fromDevice(ns: String, body: String, source: String = PLATFORM_RECEIVER) = CastMessage(source, DEFAULT_SENDER, ns, body)
private fun reqId(o: JsonObject?) = o?.get("requestId")?.jsonPrimitive?.int ?: 0

private fun receiverStatus(id: Int, vararg apps: String) = fromDevice(CastNamespaces.RECEIVER,
    """{"type":"RECEIVER_STATUS","requestId":$id,"status":{"applications":[${apps.joinToString(",")}],"volume":{"level":0.4,"muted":false}}}""")

private fun app(appId: String, session: String = "sess-1", transport: String = "web-7", name: String = "Ravilo") =
    """{"appId":"$appId","displayName":"$name","sessionId":"$session","transportId":"$transport","statusText":"","namespaces":[{"name":"${CastNamespaces.RAVILO}"}]}"""

@OptIn(ExperimentalCoroutinesApi::class)
class CastSessionTest {
    private fun TestScope.session(device: FakeDevice): CastSession =
        CastSession(device, APP, CoroutineScope(coroutineContext)).also { it.start(); runCurrent() }

    @Test
    fun `starting connects to the platform receiver`() = runTest {
        val device = FakeDevice()
        val s = session(device)
        assertEquals(CastSession.State.CONNECTED, s.state.value)
        assertEquals(listOf<String?>("CONNECT"), device.types())
        assertEquals(PLATFORM_RECEIVER, device.heard.first().destinationId)
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `setVolume sends SET_VOLUME with the level to the platform receiver`() = runTest {
        val device = FakeDevice()
        val s = session(device)
        s.setVolume(0.35); runCurrent()
        val set = device.heard.single { parsePayload(it.payloadUtf8)?.let(CastParse::type) == "SET_VOLUME" }
        assertEquals(CastNamespaces.RECEIVER, set.namespace)
        assertEquals(PLATFORM_RECEIVER, set.destinationId)
        assertEquals("0.35", parsePayload(set.payloadUtf8)!!["volume"]!!.let { (it as JsonObject)["level"]!!.jsonPrimitive.content })
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `setMuted sends only the muted flag to the platform receiver, the level stays`() = runTest {
        val device = FakeDevice()
        val s = session(device)
        s.setMuted(true); runCurrent()
        val set = device.heard.single { parsePayload(it.payloadUtf8)?.let(CastParse::type) == "SET_VOLUME" }
        assertEquals(PLATFORM_RECEIVER, set.destinationId)
        val volume = parsePayload(set.payloadUtf8)!!["volume"] as JsonObject
        assertEquals("true", volume["muted"]!!.jsonPrimitive.content)
        assertEquals(null, volume["level"])
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `setVolumeConfirmed returns the level the device answers with`() = runTest {
        val device = FakeDevice { _, body ->
            if (body?.let(CastParse::type) == "SET_VOLUME") listOf(receiverStatus(reqId(body))) else emptyList()
        }
        val s = session(device)
        val answer = async { s.setVolumeConfirmed(0.4) }
        runCurrent()
        assertEquals(0.4, answer.await())
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `an app that is not running is launched then joined`() = runTest {
        val device = FakeDevice { m, body ->
            when (body?.let(CastParse::type)) {
                "GET_STATUS" -> if (m.namespace == CastNamespaces.RECEIVER) listOf(receiverStatus(reqId(body), app("CC1AD845", "other", "web-1", "Spotify"))) else emptyList()
                "LAUNCH" -> listOf(receiverStatus(reqId(body), app(APP)))
                else -> emptyList()
            }
        }
        val s = session(device)
        val joined = async { s.launchOrJoin() }
        runCurrent()
        assertTrue(joined.await())
        assertEquals(CastSession.State.JOINED, s.state.value)
        assertEquals("web-7", s.app?.transportId)
        val launch = device.heard.first { parsePayload(it.payloadUtf8)?.let(CastParse::type) == "LAUNCH" }
        assertEquals(APP, parsePayload(launch.payloadUtf8)!!["appId"]!!.jsonPrimitive.content)
        // then CONNECT to the app's transport and ask its media channel where it is
        assertTrue(device.heard.any { it.destinationId == "web-7" && it.namespace == CastNamespaces.CONNECTION })
        assertTrue(device.heard.any { it.destinationId == "web-7" && it.namespace == CastNamespaces.MEDIA })
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `a TV that wakes for the launch is asked again until the app is up`() = runTest {
        // A BRAVIA asleep (2026-09-30): LAUNCH is answered with a LAUNCH_STATUS and no app; the app shows up in the
        // receiver's status a few seconds later.
        var asked = 0
        val device = FakeDevice { m, body ->
            when (body?.let(CastParse::type)) {
                "GET_STATUS" -> if (m.namespace == CastNamespaces.RECEIVER) listOf(if (asked++ < 2) receiverStatus(reqId(body)) else receiverStatus(reqId(body), app(APP))) else emptyList()
                "LAUNCH" -> listOf(fromDevice(CastNamespaces.RECEIVER, """{"type":"LAUNCH_STATUS","launchRequestId":${reqId(body)},"requestId":${reqId(body)},"status":"USER_ALLOWED"}"""))
                else -> emptyList()
            }
        }
        val s = session(device)
        val joined = async { s.launchOrJoin() }
        advanceTimeBy(4_500); runCurrent()   // two polls, 2 s apart
        assertTrue(joined.await())
        assertEquals(CastSession.State.JOINED, s.state.value)
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `a launch the device refuses is not waited for`() = runTest {
        val device = FakeDevice { m, body ->
            when (body?.let(CastParse::type)) {
                "GET_STATUS" -> if (m.namespace == CastNamespaces.RECEIVER) listOf(receiverStatus(reqId(body))) else emptyList()
                "LAUNCH" -> listOf(fromDevice(CastNamespaces.RECEIVER, """{"type":"LAUNCH_ERROR","requestId":${reqId(body)},"reason":"NOT_FOUND"}"""))
                else -> emptyList()
            }
        }
        val s = session(device)
        val joined = async { s.launchOrJoin() }
        runCurrent()
        assertFalse(joined.await())
        assertEquals(1, device.types(CastNamespaces.RECEIVER).count { it == "GET_STATUS" })
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `an app that already runs is joined without a launch`() = runTest {
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS") listOf(receiverStatus(reqId(body), app(APP))) else emptyList()
        }
        val s = session(device)
        val joined = async { s.joinIfRunning() }
        runCurrent()
        assertTrue(joined.await())
        assertFalse("LAUNCH" in device.types(CastNamespaces.RECEIVER))
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `a load says the size of the frame it sent`() = runTest {
        // R359 (FR-R359-7) — the sender logs the LOAD's size; it is the frame the device reads, request id and all.
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS") listOf(receiverStatus(reqId(body), app(APP))) else emptyList()
        }
        val s = session(device)
        val joined = async { s.joinIfRunning() }
        runCurrent()
        assertTrue(joined.await())
        val media = obj("contentId" to "ravilo://song", "metadata" to obj("title" to "A song"))
        val said = s.load(media, 30.0, autoplay = true, customData = obj("item_id" to "song", "tracks" to List(50) { "t$it" }))
        runCurrent()
        val load = device.heard.single { parsePayload(it.payloadUtf8)?.let(CastParse::type) == "LOAD" }
        // The same size give or take the request id's digits (the estimate counts the largest).
        assertTrue(said >= load.frame().size && said - load.frame().size < 12, "said $said, sent ${load.frame().size}")
        assertEquals("sess-1", parsePayload(load.payloadUtf8)!!["sessionId"]!!.jsonPrimitive.content)
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `joinIfRunning never launches`() = runTest {
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS") listOf(receiverStatus(reqId(body))) else emptyList()
        }
        val s = session(device)
        val joined = async { s.joinIfRunning() }
        runCurrent()
        assertFalse(joined.await())
        assertFalse("LAUNCH" in device.types(CastNamespaces.RECEIVER))
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `app availability is read for our app id`() = runTest {
        val device = FakeDevice { _, body ->
            if (body?.let(CastParse::type) == "GET_APP_AVAILABILITY") listOf(fromDevice(CastNamespaces.RECEIVER,
                """{"responseType":"GET_APP_AVAILABILITY","requestId":${reqId(body)},"availability":{"$APP":"APP_AVAILABLE"}}""")) else emptyList()
        }
        val s = session(device)
        val available = async { s.appAvailable() }
        runCurrent()
        assertTrue(available.await())
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `an unanswered question gives up after the timeout`() = runTest {
        val s = session(FakeDevice())
        val available = async { s.appAvailable() }
        advanceTimeBy(10_001)
        runCurrent()
        assertFalse(available.await())
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `three unanswered pings close the session and an answer resets the count`() = runTest {
        val silent = FakeDevice()
        val s = session(silent)
        advanceTimeBy(15_001); runCurrent()
        assertEquals(3, silent.types(CastNamespaces.HEARTBEAT).count { it == "PING" })
        assertEquals(CastSession.State.CONNECTED, s.state.value, "three pings out, none answered yet — still open")
        advanceTimeBy(5_000); runCurrent()
        assertEquals(CastSession.State.CLOSED, s.state.value)
        advanceUntilIdle()
        assertTrue(silent.closed)

        val alive = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.HEARTBEAT && body?.let(CastParse::type) == "PING") listOf(fromDevice(CastNamespaces.HEARTBEAT, """{"type":"PONG"}""")) else emptyList()
        }
        val t = session(alive)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(CastSession.State.CONNECTED, t.state.value)
        t.close(); advanceUntilIdle()
    }

    @Test
    fun `the device's ping is answered`() = runTest {
        val device = FakeDevice()
        val s = session(device)
        device.say(fromDevice(CastNamespaces.HEARTBEAT, """{"type":"PING"}"""))
        runCurrent()
        assertTrue("PONG" in device.types(CastNamespaces.HEARTBEAT))
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `asking for the media status sends one GET_STATUS to the app and its reply moves the status`() = runTest {
        val device = FakeDevice { m, body ->
            when {
                m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS" -> listOf(receiverStatus(reqId(body), app(APP)))
                // The app, asked for its status, answers with the song playing.
                m.namespace == CastNamespaces.MEDIA && body?.let(CastParse::type) == "GET_STATUS" -> listOf(fromDevice(CastNamespaces.MEDIA,
                    """{"type":"MEDIA_STATUS","requestId":${reqId(body)},"status":[{"mediaSessionId":9,"playerState":"PLAYING","currentTime":75,"playbackRate":1}]}""", source = "web-7"))
                else -> emptyList()
            }
        }
        val s = session(device)
        val joined = async { s.joinIfRunning() }
        runCurrent(); joined.await()
        // The join asked once; the song was left at BUFFERING, 0:00.
        assertEquals(1, device.types(CastNamespaces.MEDIA).count { it == "GET_STATUS" })
        device.say(fromDevice(CastNamespaces.MEDIA, """{"type":"MEDIA_STATUS","requestId":0,"status":[{"mediaSessionId":9,"playerState":"BUFFERING","currentTime":0}]}""", source = "web-7"))
        runCurrent()
        assertEquals("BUFFERING", s.media.value?.playerState)
        s.requestMediaStatus(); runCurrent()
        assertEquals(2, device.types(CastNamespaces.MEDIA).count { it == "GET_STATUS" })
        val ask = device.heard.last { it.namespace == CastNamespaces.MEDIA }
        assertEquals("web-7", ask.destinationId)
        assertEquals("PLAYING", s.media.value?.playerState)
        assertTrue(s.media.value!!.positionMs() >= 75_000)
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `a media frame with no media session is passed on for the log and a status with one is not`() = runTest {
        val device = FakeDevice()
        val s = session(device)
        val frames = mutableListOf<String>()
        val job = launch { s.mediaFrames.collect { frames += it } }
        runCurrent()
        device.say(fromDevice(CastNamespaces.MEDIA, """{"type":"MEDIA_STATUS","requestId":0,"status":[]}""", source = "web-7"))
        device.say(fromDevice(CastNamespaces.MEDIA, """{"type":"INVALID_REQUEST","requestId":4,"reason":"INVALID_MEDIA_SESSION_ID"}""", source = "web-7"))
        device.say(fromDevice(CastNamespaces.MEDIA, """{"type":"LOAD_FAILED","requestId":5}""", source = "web-7"))
        device.say(fromDevice(CastNamespaces.MEDIA, """{"type":"MEDIA_STATUS","requestId":0,"status":[{"mediaSessionId":9,"playerState":"PLAYING","currentTime":3}]}""", source = "web-7"))
        runCurrent()
        assertEquals(listOf("MEDIA_STATUS", "INVALID_REQUEST", "LOAD_FAILED"), frames.map { it.substringBefore(' ') })
        assertTrue("INVALID_MEDIA_SESSION_ID" in frames[1], frames[1])
        // The status with a session moved the media as before; the empty one before it had cleared it.
        assertEquals("PLAYING", s.media.value?.playerState)
        job.cancel(); s.close(); advanceUntilIdle()
    }

    @Test
    fun `asking for the media status before an app is joined sends nothing`() = runTest {
        val device = FakeDevice()
        val s = session(device)
        s.requestMediaStatus(); runCurrent()
        assertTrue(device.types(CastNamespaces.MEDIA).isEmpty())
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `media commands carry the last media session and our channel goes both ways`() = runTest {
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS") listOf(receiverStatus(reqId(body), app(APP))) else emptyList()
        }
        val s = session(device)
        val joined = async { s.joinIfRunning() }
        runCurrent(); joined.await()
        device.say(fromDevice(CastNamespaces.MEDIA,
            """{"type":"MEDIA_STATUS","requestId":0,"status":[{"mediaSessionId":42,"playerState":"PLAYING","currentTime":61.5,"playbackRate":1,""" +
                """"media":{"duration":200,"metadata":{"title":"A song","artist":"Someone","images":[{"url":"http://x/c.jpg"}]},"tracks":[{"trackId":1}]},"activeTrackIds":[1]}]}""",
            source = "web-7"))
        runCurrent()
        val media = assertNotNull(s.media.value)
        assertEquals(42, media.mediaSessionId); assertEquals("A song", media.title); assertEquals("Someone", media.subtitle)
        assertEquals(listOf(1L), media.trackIds); assertEquals(61_500, media.positionMs().coerceAtMost(61_500))
        s.pause(); s.seek(90_000); runCurrent()
        val sent = device.heard.filter { it.namespace == CastNamespaces.MEDIA }.mapNotNull { parsePayload(it.payloadUtf8) }
        val pause = sent.first { CastParse.type(it) == "PAUSE" }
        assertEquals(42, pause["mediaSessionId"]!!.jsonPrimitive.int)
        assertEquals("90.0", sent.first { CastParse.type(it) == "SEEK" }["currentTime"]!!.jsonPrimitive.content)

        val heard = async { s.custom.first() }
        runCurrent()
        device.say(CastMessage("web-7", "*", CastNamespaces.RAVILO, """{"type":"status"}"""))
        runCurrent()
        assertEquals("""{"type":"status"}""", heard.await())
        s.sendCustom("""{"type":"next"}"""); runCurrent()
        assertTrue(device.heard.any { it.namespace == CastNamespaces.RAVILO && it.destinationId == "web-7" && it.payloadUtf8 == """{"type":"next"}""" })
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `another sender's app replacing ours ends the session`() = runTest {
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS") listOf(receiverStatus(reqId(body), app(APP))) else emptyList()
        }
        val s = session(device)
        val joined = async { s.joinIfRunning() }
        runCurrent(); joined.await()
        device.say(receiverStatus(0, app("CC1AD845", "sess-9", "web-9", "Spotify")))
        runCurrent()
        assertEquals(CastSession.State.CLOSED, s.state.value)
        assertEquals("replaced by another app", s.closedReason)
        advanceUntilIdle()
    }

    @Test
    fun `the app ending on its own is not a replacement`() = runTest {
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS") listOf(receiverStatus(reqId(body), app(APP))) else emptyList()
        }
        val s = session(device)
        val joined = async { s.joinIfRunning() }
        runCurrent(); joined.await()
        device.say(receiverStatus(0, app(BACKDROP_APP_ID, "sess-b", "web-b", "Backdrop")))
        runCurrent()
        assertEquals(CastSession.State.CLOSED, s.state.value)
        assertEquals("the app ended", s.closedReason)
        advanceUntilIdle()
    }

    @Test
    fun `stopping the app sends STOP for its session and closes`() = runTest {
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS") listOf(receiverStatus(reqId(body), app(APP))) else emptyList()
        }
        val s = session(device)
        launch { s.joinIfRunning() }
        runCurrent()
        s.stopApp()
        advanceTimeBy(301); runCurrent()
        val stop = device.heard.mapNotNull { parsePayload(it.payloadUtf8) }.first { CastParse.type(it) == "STOP" }
        assertEquals("sess-1", stop["sessionId"]!!.jsonPrimitive.content)
        assertEquals(CastSession.State.CLOSED, s.state.value)
        advanceUntilIdle()
    }

    private fun TestScope.joined(): Pair<FakeDevice, CastSession> {
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS") listOf(receiverStatus(reqId(body), app(APP))) else emptyList()
        }
        val s = session(device)
        launch { s.joinIfRunning() }
        runCurrent()
        assertEquals(CastSession.State.JOINED, s.state.value)
        return device to s
    }

    // DEB-3670 (FR-R330-3a) — a CLOSE is the device dropping THIS connection, not our app ending.
    @Test
    fun `a CLOSE from the platform receiver closes the session as a drop, not as the app ending`() = runTest {
        val (device, s) = joined()
        device.say(fromDevice(CastNamespaces.CONNECTION, """{"type":"CLOSE","reasonCode":2}"""))
        runCurrent()
        assertEquals(CastSession.State.CLOSED, s.state.value)
        assertEquals("the device closed the connection (CLOSE from $PLATFORM_RECEIVER, reasonCode 2)", s.closedReason)
        assertFalse(s.appGone)
        advanceUntilIdle()
    }

    @Test
    fun `a CLOSE from our app's transport closes the session as a drop with its source`() = runTest {
        val (device, s) = joined()
        device.say(fromDevice(CastNamespaces.CONNECTION, """{"type":"CLOSE"}""", source = "web-7"))
        runCurrent()
        assertEquals(CastSession.State.CLOSED, s.state.value)
        assertEquals("the device closed the connection (CLOSE from transport)", s.closedReason)
        assertFalse(s.appGone)
        advanceUntilIdle()
    }

    @Test
    fun `a CLOSE from somebody else's transport ends nothing`() = runTest {
        val (device, s) = joined()
        device.say(fromDevice(CastNamespaces.CONNECTION, """{"type":"CLOSE"}""", source = "web-99"))
        runCurrent()
        assertEquals(CastSession.State.JOINED, s.state.value)
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `a receiver status without applications leaves the session joined and still updates the volume`() = runTest {
        val (device, s) = joined()
        device.say(fromDevice(CastNamespaces.RECEIVER, """{"type":"RECEIVER_STATUS","requestId":0,"status":{"volume":{"level":0.7,"muted":false}}}"""))
        runCurrent()
        assertEquals(CastSession.State.JOINED, s.state.value)
        assertEquals(0.7, s.receiver.value?.volumeLevel)
        assertFalse(s.receiver.value!!.appsListed)
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `a status that lists applications without ours still ends the session, and says the app is gone`() = runTest {
        val (device, s) = joined()
        device.say(receiverStatus(0, app("CC1AD845", "sess-9", "web-9", "Spotify")))
        runCurrent()
        assertEquals("replaced by another app", s.closedReason)
        assertTrue(s.appGone)
        advanceUntilIdle()

        val (device2, s2) = joined()
        device2.say(receiverStatus(0))   // an empty LIST is the device's word: nothing runs
        runCurrent()
        assertEquals("the app ended", s2.closedReason)
        assertTrue(s2.appGone)
        advanceUntilIdle()
    }

    @Test
    fun `an answer to our own GET_STATUS with no application list reads as not running, and as answered`() = runTest {
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS")
                listOf(fromDevice(CastNamespaces.RECEIVER, """{"type":"RECEIVER_STATUS","requestId":${reqId(body)},"status":{"volume":{"level":0.4}}}"""))
            else emptyList()
        }
        val s = session(device)
        assertFalse(s.statusAnswered)
        val joined = async { s.joinIfRunning() }
        runCurrent()
        assertFalse(joined.await())
        assertTrue(s.statusAnswered)
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `a device that never answers GET_STATUS is not an answer`() = runTest {
        val s = session(FakeDevice())
        val joined = async { s.joinIfRunning() }
        advanceTimeBy(10_001); runCurrent()
        assertFalse(joined.await())
        assertFalse(s.statusAnswered)
        s.close(); advanceUntilIdle()
    }

    // DEB-3670 (FR-R330-3f) — what shows a heartbeat that was napped.
    @Test
    fun `the silence note says how long ago the last ping went out and the last frame came in`() = runTest {
        val (device, s) = joined()
        assertTrue(Regex("""last ping never · last frame [0-9.]+ s ago""").matches(s.silenceNote()), s.silenceNote())
        advanceTimeBy(5_001); runCurrent()
        assertTrue(device.types(CastNamespaces.HEARTBEAT).contains("PING"))
        assertTrue(Regex("""last ping [0-9.]+ s ago · last frame [0-9.]+ s ago""").matches(s.silenceNote()), s.silenceNote())
        s.close(); advanceUntilIdle()
    }

    @Test
    fun `the sync namespace goes both ways, stamped at send time, and sends nothing before an app is joined`() = runTest {
        val device = FakeDevice { m, body ->
            if (m.namespace == CastNamespaces.RECEIVER && body?.let(CastParse::type) == "GET_STATUS") listOf(receiverStatus(reqId(body), app(APP))) else emptyList()
        }
        val s = session(device)
        s.sendSync { """{"type":"ping","seq":0,"t1":1.0}""" }; runCurrent()
        assertTrue(device.heard.none { it.namespace == CastNamespaces.RAVILO_SYNC })
        val joined = async { s.joinIfRunning() }
        runCurrent(); joined.await()

        // the payload is built when the frame goes to the socket, not when it was queued
        var stamp = 0
        s.sendSync { """{"type":"ping","seq":${++stamp},"t1":2.5}""" }; runCurrent()
        val sent = device.heard.single { it.namespace == CastNamespaces.RAVILO_SYNC }
        assertEquals("web-7", sent.destinationId)
        assertEquals("""{"type":"ping","seq":1,"t1":2.5}""", sent.payloadUtf8)

        val got = mutableListOf<String>()
        s.syncSink = { got += it }
        val pong = """{"type":"pong","seq":1,"t1":2.5,"t2":10.0,"t3":10.5}"""
        device.say(CastMessage("web-7", "*", CastNamespaces.RAVILO_SYNC, pong)); runCurrent()
        assertEquals(listOf(pong), got)
        // the Ravilo channel is not the sync channel
        device.say(CastMessage("web-7", "*", CastNamespaces.RAVILO, """{"type":"status"}""")); runCurrent()
        assertEquals(1, got.size)
        s.close(); advanceUntilIdle()
    }

    // DEB-10590 (DEB-8494 FR-4, FR-6) — the LOAD was queued from a job of its own and the sync frame by the call itself, so the `pause` a TV
    // sends after the LOAD of a paused film could reach the speaker first, and the LOAD then played by itself.
    @Test
    fun `a frame asked for after a LOAD goes out after it, and requests go out in the order they were asked for`() = runTest {
        val (device, s) = joined()
        device.heard.clear()
        s.load(obj("contentId" to "http://x/sound.m3u8"), 786.091, autoplay = true, customData = null)
        s.sendSync { """{"type":"pause"}""" }
        s.setVolume(0.35)
        s.sendSync { """{"type":"seek","pos":786.091}""" }
        s.setVolume(0.4)
        runCurrent()
        val sent = device.heard.map { m ->
            val body = parsePayload(m.payloadUtf8)!!
            CastParse.type(body)!!.lowercase() + ((body["volume"] as? JsonObject)?.get("level")?.jsonPrimitive?.content?.let { " $it" } ?: "")
        }
        assertEquals(listOf("load", "pause", "set_volume 0.35", "seek", "set_volume 0.4"), sent)
        val ids = device.heard.map { reqId(parsePayload(it.payloadUtf8)) }.filter { it != 0 }
        assertEquals(ids.sorted().distinct(), ids, "each request has an id of its own, rising in the order asked")
        s.close(); advanceUntilIdle()
    }

    /** DEB-8996 (FR-R372-2a) — only a LOAD_FAILED / INVALID_REQUEST that answers the latest LOAD is a refusal. */
    @Test fun `a refusal is the latest LOAD's own failure, never a cancel or an older request`() {
        fun body(s: String) = kotlinx.serialization.json.Json.parseToJsonElement(s) as kotlinx.serialization.json.JsonObject
        assertTrue(castLoadRefusal(body("""{"type":"LOAD_FAILED","requestId":5}"""), 5))
        assertTrue(castLoadRefusal(body("""{"type":"INVALID_REQUEST","requestId":5,"reason":"INVALID_COMMAND"}"""), 5))
        assertFalse(castLoadRefusal(body("""{"type":"LOAD_CANCELLED","requestId":5}"""), 5))
        assertFalse(castLoadRefusal(body("""{"type":"LOAD_FAILED","requestId":4}"""), 5))
        assertFalse(castLoadRefusal(body("""{"type":"LOAD_FAILED"}"""), 5))
        assertFalse(castLoadRefusal(body("""{"type":"LOAD_FAILED","requestId":0}"""), 0))
    }
}
