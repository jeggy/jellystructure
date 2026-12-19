package dev.jellystructure.log

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.db.createDatabase
import dev.jellystructure.io.FileIo
import dev.jellystructure.server.isClientHangUp
import dev.jellystructure.server.logRouteException
import dev.jellystructure.tv.FailedCause
import dev.jellystructure.tv.PlaybackSessions
import dev.jellystructure.tv.RaviloDeviceService
import dev.jellystructure.tv.SESSION_LOAD_TIMEOUT_MS
import dev.jellystructure.tv.SessionControl
import dev.jellystructure.tv.SessionItem
import dev.jellystructure.tv.SessionKind
import dev.jellystructure.tv.SessionOptions
import dev.jellystructure.tv.SessionPublisher
import dev.jellystructure.tv.TvEventBus
import dev.jellystructure.tv.fetchPlaystateRead
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.utils.io.ClosedWriteChannelException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-7047 — a log line is as loud as what happened (FR-1 … FR-3; FR-4 is `PlaybackSubtitleTicketTest`'s failed-start case,
 * which owns the playback rig). Lines are read back from the backend's own log file (DEB-7042), the one sink every level reaches.
 */
class LogLevelTest {
    private val root = "/tmp/jellystructure-test-loglevel-${getpid()}"
    private var previousFile: LogFile? = null
    private var counter = 0
    private lateinit var dbPath: String

    init { SystemFileSystem.createDirectories(Path(root)) }

    @BeforeTest fun setUp() {
        previousFile = Logger.logFile
        dbPath = "$root/db-${getpid()}.db"
    }

    @AfterTest fun restore() {
        Logger.logFile = previousFile
        runCatching { dev.jellystructure.db.closeLastDatabaseForTests() }
        for (suffix in listOf("", "-wal", "-shm")) runCatching { platform.posix.remove("$dbPath$suffix") }
    }

    /** What [block] logged, one entry per line: `<time> <LEVEL> <category> <text>`. */
    private suspend fun captured(block: suspend () -> Unit): List<String> {
        val dir = "$root/log-${counter++}-${platform.posix.rand()}"
        val file = LogFile(dir)
        Logger.logFile = file
        try { block() } finally { file.close(); Logger.logFile = previousFile }
        val path = Path("$dir/jellystructure.log")
        return if (SystemFileSystem.exists(path)) FileIo.readText(path).lines().filter { it.isNotEmpty() } else emptyList()
    }

    private fun List<String>.atLevel(level: String) = filter { " $level " in it }

    // ── FR-1 ─────────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test fun `a client that hung up mid-response is not an ERROR and a real failure still is`() = runBlocking {
        val hangUp = captured { assertTrue(logRouteException("/api/tv/image/:id", ClosedWriteChannelException(IllegalStateException("Response writer has stopped")))) }
        assertTrue(hangUp.atLevel("ERROR").isEmpty(), hangUp.toString())
        assertEquals(1, hangUp.atLevel("INFO").size, hangUp.toString())
        assertTrue("/api/tv/image/:id" in hangUp.single(), hangUp.toString())

        val wrapped = RuntimeException("route failed", ClosedWriteChannelException(IllegalStateException("Response writer has stopped")))
        assertTrue(isClientHangUp(wrapped), "Ktor sometimes wraps the closed-channel throw")

        val real = captured { assertFalse(logRouteException("/api/tv/facets/summary", IllegalStateException("boom"))) }
        assertEquals(1, real.atLevel("ERROR").size, real.toString())
        assertTrue("Unhandled route exception on /api/tv/facets/summary: IllegalStateException: boom" in real.single(), real.toString())
    }

    // ── FR-2 ─────────────────────────────────────────────────────────────────────────────────────────────────────────

    private class Fake(val firstStatus: HttpStatusCode?) {
        val lock = Mutex()
        var requests = 0
    }

    /** 1500 ids is fifteen chunks of 100; a fake Jellyfin answers every `/Items` with [Fake.firstStatus] on the first request it sees and 200 after. */
    private fun chunkedRead(fake: Fake, block: suspend (read: dev.jellystructure.tv.PlaystateRead, lines: List<String>) -> Unit) = runBlocking {
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/Items") {
                    val n = fake.lock.withLock { ++fake.requests }
                    // The refusal answers at once and every other chunk takes longer, so the refusal is always recorded before a
                    // permit frees for a fifth chunk — on a loaded runner a flat delay let a 200 overtake it and five were sent.
                    if (n == 1 && fake.firstStatus != null) return@get call.respondText("no", status = fake.firstStatus)
                    delay(150)
                    call.respondText("""{"Items":[],"TotalRecordCount":0}""", ContentType.Application.Json)
                }
            }
        }.start(wait = false)
        try {
            val base = "http://127.0.0.1:${server.engine.resolvedConnectors().first().port}"
            val ids = (1..1500).map { "id-$it" }
            var read: dev.jellystructure.tv.PlaystateRead? = null
            val lines = captured { read = fetchPlaystateRead(JellyfinClient(), base, "tok", "u-gone", ids) }
            block(read!!, lines)
        } finally {
            server.stop(100, 500)
        }
    }

    @Test fun `a refused chunk stops the chunks not yet sent and the read logs one WARN with both counts`() {
        val fake = Fake(HttpStatusCode.Unauthorized)
        chunkedRead(fake) { read, lines ->
            assertTrue(read.failed)
            assertTrue(fake.requests in 1..4, "only the chunks already in flight were sent: ${fake.requests}")
            val warns = lines.atLevel("WARN")
            assertEquals(1, warns.size, lines.toString())
            val line = warns.single()
            assertTrue("401" in line && "15 chunks" in line && "${15 - fake.requests} not sent" in line, line)
        }
    }

    @Test fun `a refusal by 404 is still a not-found read`() {
        chunkedRead(Fake(HttpStatusCode.NotFound)) { read, lines ->
            assertTrue(read.failed && read.notFound)
            assertEquals(1, lines.atLevel("WARN").size, lines.toString())
        }
    }

    @Test fun `a chunk that fails with a 5xx is not a refusal so all fifteen are sent and one line is logged`() {
        val fake = Fake(HttpStatusCode.ServiceUnavailable)
        chunkedRead(fake) { read, lines ->
            assertTrue(read.failed)
            assertFalse(read.notFound)
            assertEquals(15, fake.requests)
            val warns = lines.atLevel("WARN")
            assertEquals(1, warns.size, lines.toString())
            assertTrue("503" in warns.single() && "1 of 15 chunks" in warns.single(), warns.single())
        }
    }

    @Test fun `a read that comes back whole logs nothing`() {
        chunkedRead(Fake(null)) { read, lines ->
            assertFalse(read.failed)
            assertTrue(lines.isEmpty(), lines.toString())
        }
    }

    // ── FR-3 ─────────────────────────────────────────────────────────────────────────────────────────────────────────

    private var now = 1_000_000L

    private fun rig(block: suspend (PlaybackSessions, RaviloDeviceService, SessionPublisher) -> Unit) = runBlocking {
        val db = createDatabase(dbPath)
        val devices = RaviloDeviceService(db)
        val sessions = PlaybackSessions(db) { now }
        sessions.describe = { id, _ -> SessionKind.FILM to SessionItem(id, "Night Train") }
        val publisher = SessionPublisher(sessions, devices, bus = null, canSee = { _, _, _, _ -> true }, clock = { now })
        publisher.control = SessionControl(db, sessions, devices, TvEventBus(CoroutineScope(SupervisorJob() + Dispatchers.Default)))
        block(sessions, devices, publisher)
    }

    private fun device(devices: RaviloDeviceService, id: String): DeviceData =
        devices.loginDevice(deviceId = id, deviceName = id, jellyfinUserId = "u-anna", jellyfinUsername = "Anna",
            jellyfinUserToken = "jf-anna", isAdmin = false, isKids = false, kind = "tv").first

    private suspend fun starting(sessions: PlaybackSessions, devices: RaviloDeviceService, target: DeviceData) =
        sessions.createStarting(target, "app", target.deviceId, "Den TV", SessionKind.FILM, listOf(SessionItem("film-1", "Night Train")), 0, 0,
            SessionOptions(), target)

    private fun assertOneFailedWarn(lines: List<String>, cause: String, id: String, device: String) {
        val warns = lines.atLevel("WARN")
        assertEquals(1, warns.size, lines.toString())
        assertTrue(cause in warns.single() && "device=$device" in warns.single() && "item=film-1" in warns.single() && id in warns.single(), warns.single())
    }

    @Test fun `a start that timed out says so and ends failed`() = rig { sessions, devices, _ ->
        val tv = device(devices, "tv-timeout")
        val s = starting(sessions, devices, tv)
        now += SESSION_LOAD_TIMEOUT_MS + 1
        val lines = captured { sessions.tick() }
        assertOneFailedWarn(lines, FailedCause.START_TIMED_OUT, s.id, tv.deviceId)
        assertEquals("failed", sessions.get(s.id)!!.endReason)
        assertTrue(sessions.timeline(s.id).any { it.second == "failed_cause" && it.third.second == FailedCause.START_TIMED_OUT })
    }

    @Test fun `a play that never reported says so when its place is reaped`() = rig { sessions, devices, _ ->
        val tv = device(devices, "tv-silent")
        val id = sessions.onStart(tv, "film-1", 0)
        val lines = captured { sessions.onReaped(tv, "film-1") }
        assertOneFailedWarn(lines, FailedCause.NEVER_REPORTED, id, tv.deviceId)
        assertEquals("failed", sessions.get(id)!!.endReason)
        assertTrue(sessions.timeline(id).any { it.second == "failed_cause" && it.third.second == FailedCause.NEVER_REPORTED })
    }

    @Test fun `a place that reports it cannot play the load says so and ends failed`() = rig { sessions, devices, publisher ->
        val tv = device(devices, "tv-refuses")
        val s = starting(sessions, devices, tv)
        val lines = captured { publisher.onSocketMessage("""{"type":"session_load_failed","id":"${s.id}","kind":"film"}""", tv) }
        assertOneFailedWarn(lines, FailedCause.CLIENT_REPORTED, s.id, tv.deviceId)
        assertEquals("failed", sessions.get(s.id)!!.endReason)
        assertTrue(sessions.timeline(s.id).any { it.second == "failed_cause" && it.third.second == FailedCause.CLIENT_REPORTED })
    }
}
