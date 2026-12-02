package dev.jellystructure.log

import dev.jellystructure.autofetch.autofetchActivity
import dev.jellystructure.io.FileIo
import dev.jellystructure.jobs.WsBroadcaster
import dev.jellystructure.media.ActivityLog
import dev.jellystructure.tv.logCycleSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-7042 — the backend's own log file (FR-1 … FR-6). Stand-in text only. */
class LogFileTest {
    private val root = "/tmp/jellystructure-test-logfile-${getpid()}"
    private var previousFile: LogFile? = null
    private var previousActivity: ActivityLog? = null

    init { SystemFileSystem.createDirectories(Path(root)) }

    @AfterTest fun restore() {
        Logger.logFile = previousFile
        Logger.activityLog = previousActivity
    }

    private fun dir(name: String) = "$root/$name-${platform.posix.rand()}"
    private fun read(path: String): List<String> =
        if (SystemFileSystem.exists(Path(path))) FileIo.readText(Path(path)).lines().filter { it.isNotEmpty() } else emptyList()

    @Test
    fun `a line carries its UTC time and level and category and the text stdout got`() = runBlocking {
        val d = dir("line")
        val file = LogFile(d)
        file.append(LogFile.line(1_796_213_258, "WARN", "tv", "[W#3] Playstate refresh for someone timed out"))
        file.close()
        assertEquals(listOf("2026-12-02T12:07:38Z WARN tv [W#3] Playstate refresh for someone timed out"), read("$d/jellystructure.log"))
    }

    @Test
    fun `a message that spans lines stays one line`() {
        assertEquals("2026-12-02T12:07:38Z ERROR system a\\nb\\nc", LogFile.line(1_796_213_258, "ERROR", "system", "a\nb\r\nc"))
    }

    @Test
    fun `the logger writes the file as well as stdout`() = runBlocking {
        val d = dir("logger")
        previousFile = Logger.logFile
        val file = LogFile(d)
        Logger.logFile = file
        Logger.info("first", "scan")
        Logger.warnNow("second", "tv")
        file.close()
        val lines = read("$d/jellystructure.log")
        assertEquals(2, lines.size)
        assertTrue(Regex("""\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ INFO scan first""").matches(lines[0]), lines[0])
        assertTrue(Regex("""\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ WARN tv second""").matches(lines[1]), lines[1])
    }

    @Test
    fun `past the size limit the file rotates and loses no line and keeps at most the set number of files`() = runBlocking {
        val d = dir("rotate")
        val file = LogFile(d, maxBytes = 200, maxFiles = 3)
        val sent = (1..60).map { "line ${it.toString().padStart(3, '0')} xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx" }
        sent.forEach(file::append)
        file.close()
        val current = read("$d/jellystructure.log")
        val older = read("$d/jellystructure.log.1")
        assertTrue(current.isNotEmpty() && older.isNotEmpty())
        assertTrue(SystemFileSystem.exists(Path("$d/jellystructure.log.2")))
        assertFalse(SystemFileSystem.exists(Path("$d/jellystructure.log.3")), "a third older file is never kept")
        val kept = read("$d/jellystructure.log.2") + older + current
        assertEquals(sent.takeLast(kept.size), kept, "what is kept is the newest lines, in order, none split")
        assertEquals("line 060 xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx", current.last())
    }

    @Test
    fun `a restart appends to the file it finds`() = runBlocking {
        val d = dir("append")
        LogFile(d).also { it.append("before"); it.close() }
        LogFile(d).also { it.append("after"); it.close() }
        assertEquals(listOf("before", "after"), read("$d/jellystructure.log"))
    }

    @Test
    fun `a log directory that cannot be made gives one notice and later calls write nothing and throw nothing`() = runBlocking {
        val blocker = "$root/not-a-directory"
        FileIo.writeText(Path(blocker), "a file where the directory should be")
        val notices = ArrayList<String>()
        val file = LogFile("$blocker/logs", notice = { notices += it })
        file.append("one")
        file.append("two")
        file.close()
        assertEquals(1, notices.size, "$notices")
        assertFalse(file.writing)
        assertFalse(SystemFileSystem.exists(Path("$blocker/logs")))
    }

    @Test
    fun `an auto-fetch activity line reaches the file with an upper-case level`() = runBlocking {
        val d = dir("autofetch")
        previousFile = Logger.logFile
        val file = LogFile(d)
        Logger.logFile = file
        autofetchActivity("warn", "Auto-fetch · a stand-in series · stopped", null)
        autofetchActivity("info", "Auto-fetch · another · 2 placed", "run-1")
        file.close()
        val lines = read("$d/jellystructure.log")
        assertTrue(lines[0].endsWith(" WARN autofetch Auto-fetch · a stand-in series · stopped"), lines[0])
        assertTrue(lines[1].endsWith(" INFO autofetch Auto-fetch · another · 2 placed"), lines[1])
    }

    @Test
    fun `a clean summary reaches the file and not the ring while a failed one reaches both`() = runBlocking {
        val d = dir("summary")
        previousFile = Logger.logFile
        previousActivity = Logger.activityLog
        val file = LogFile(d)
        val ring = ActivityLog("$d/activity.json", WsBroadcaster(), CoroutineScope(Dispatchers.Default))
        Logger.logFile = file
        Logger.activityLog = ring

        logCycleSummary(refreshed = 4, users = 4, failed = 0, ids = 250, skipped = 0)
        assertEquals(0, ring.list(1, 100, "tv", null).entries.size, "a clean cycle stays out of the ring")

        logCycleSummary(refreshed = 3, users = 4, failed = 1, ids = 250, skipped = 0)
        val inRing = ring.list(1, 100, "tv", null).entries
        assertEquals(1, inRing.size)
        assertTrue(inRing[0].message.startsWith("Playstate refresh: 3/4 users refreshed, 1 timed out or failed"), inRing[0].message)

        file.close()
        assertEquals(2, read("$d/jellystructure.log").count { "Playstate refresh:" in it }, "both reached the file")
    }
}
