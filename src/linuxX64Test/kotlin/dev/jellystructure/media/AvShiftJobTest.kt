package dev.jellystructure.media

import dev.jellystructure.db.File_av_sync
import dev.jellystructure.filefix.FileFixShell
import dev.jellystructure.filefix.FixOutcome
import dev.jellystructure.filefix.ShellResult
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import dev.jellystructure.torrent.SeedingCheckResult
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * DEB-11781 (DEB-11779, acceptance 1–5) — the `av_shift` job against a fake shell that holds files as packet lists and a
 * fake sidecar that reads the copy as it is told to: the write, the proof, the measurement and the swap in their order;
 * what a refused copy, a double press and a torrent do; and what is left on disk each time.
 */
class AvShiftJobTest {
    private val path = "/mnt/media/Series/S01/e01.mkv"
    private val mp4 = "/mnt/media/Series/S01/e01.mp4"
    private val moved = listOf("0:a:0", "0:a:1")
    private val tracks = listOf(AvShiftTrack("0:a:0", 2), AvShiftTrack("0:a:1", 3), AvShiftTrack("0:a:2", 4))

    private class FakeFile(var size: Long, var mtime: Long, var probe: AvProbed)

    private inner class Shell : FileFixShell {
        val files = HashMap<String, FakeFile>()
        val ran = ArrayList<String>()
        var free = 100_000_000_000L
        var make: (String, FakeFile) -> AvProbed = { _, o -> AvShiftFixtures.shifted(setOf(1, 2), 160, tag = (o.probe.tag ?: 0L) + 160) }
        var onSwap: () -> Unit = {}
        private fun lastQuoted(cmd: String) = Regex("'([^']+)'").findAll(cmd).last().groupValues[1]
        override suspend fun run(cmd: String): ShellResult {
            ran += cmd
            return when {
                cmd.startsWith("ffprobe -v error -print_format json") -> files[lastQuoted(cmd)]?.let { ShellResult(0, AvShiftFixtures.probeJson(it.probe.streams, it.probe.tag)) } ?: ShellResult(1, "")
                cmd.startsWith("df ") -> ShellResult(0, "$free")
                cmd.contains("mv -f") -> {
                    onSwap()
                    val q = Regex("'([^']+)'").findAll(cmd).map { it.groupValues[1] }.toList()
                    val (from, to) = q[q.size - 2] to q.last()
                    val f = files.remove(from) ?: return ShellResult(1, "no such file")
                    f.mtime += 1; files[to] = f
                    ShellResult(0, "")
                }
                else -> ShellResult(0, "")
            }
        }
        override suspend fun runLines(cmd: String, onLine: (String) -> Unit): ShellResult {
            ran += cmd
            val f = files[lastQuoted(cmd.substringBefore(" 2>/dev/null"))] ?: return ShellResult(1, "")
            AvShiftFixtures.packetLines(f.probe).forEach(onLine)
            return ShellResult(0, "")
        }
        override suspend fun runStoppable(cmd: String, marker: String, shouldStop: () -> Boolean): ShellResult? {
            ran += cmd
            val original = files[WorkFiles.libraryPathOf(marker)!!]!!
            files[marker] = FakeFile(original.size + 40_000, 5_000, make(marker, original))
            return ShellResult(0, "")
        }
        override fun writeText(path: String, text: String) = true
        override fun exists(path: String) = files.containsKey(path)
        override fun remove(path: String) { files.remove(path) }
        override fun stat(path: String): Pair<Long, Long>? = files[path]?.let { it.size to it.mtime }
        override fun listDir(dir: String): List<String> = files.keys.filter { it.substringBeforeLast('/') == dir }
    }

    private class Ports(val item: MediaItem) : AvShiftPorts {
        var basis: AvSyncService.ShiftBasis? = null
        var copyOffsetFrames: Int = -1          // the zero is −1 frame: this reads in step
        var copyConfident = true
        val stored = ArrayList<List<Any?>>()
        var measuredPath: String? = null
        override fun basis(item: MediaItem, path: String) = basis
        override suspend fun runtimeOf(path: String) = 6.0 * 600
        override suspend fun measure(path: String, job: AvShiftJob, runtimeS: Double, cancelled: () -> Boolean): Result<AvSyncMeasured> {
            measuredPath = path
            val w = job.windowStarts.map { AvSyncWindow(it, if (copyConfident) copyOffsetFrames else null, if (copyConfident) 3.0 else 0.0, if (copyConfident) 300 else 0) }
            return Result.success(AvSyncMeasured(w, emptyList()))
        }
        override fun verdict(measured: AvSyncMeasured, runtimeS: Double) = AvSyncVerdict.of(measured.windows, -1, runtimeS, null)
        override suspend fun mkvIds(path: String) = mapOf("0:a:0" to 2, "0:a:1" to 3, "0:a:2" to 4)
        override fun store(path: String, size: Long, mtime: Long, audio: String, measured: AvSyncMeasured, reading: AvSyncReading, mkvIds: Map<String, Int>, shiftTag: Long) {
            stored += listOf(path, size, mtime, audio, reading.state)
            storedTags += shiftTag
        }
        val storedTags = ArrayList<Long>()
        var undo: AvSyncService.UndoBasis? = null
        override fun undoBasis(item: MediaItem, path: String) = undo
    }

    private val item = MediaItem(id = "series", title = "Series", year = 2020, kind = MediaKind.TV_SHOW, path = "/mnt/media/Series", tmdbId = null, originalLanguage = null, posterPath = null, overview = null, issueCount = 0, scannedAt = 0L, tracks = emptyList())
    private val shell = Shell()
    private val ports = Ports(item)
    private var seedingAnswer: () -> SeedingCheckResult = { SeedingCheckResult.Allowed }
    private var seedingCalls = 0
    private val checksQueued = ArrayList<String>()
    private val measuresQueued = ArrayList<String>()
    private var afterWrites = 0
    private var n = 0
    private lateinit var db: dev.jellystructure.db.JellystructureDb
    private lateinit var history: MediaHistory

    private fun service(): AvShiftService {
        db = dev.jellystructure.db.createDatabase("/tmp/jellystructure-test-avshift-${platform.posix.getpid()}-${++n}.db")
        history = MediaHistory(db)
        return AvShiftService(
            ports, { id -> if (id == item.id) item else null }, history,
            seeding = { seedingCalls++; seedingAnswer() },
            afterWrite = { _, nudge -> if (nudge) afterWrites++ },
            queueChecks = { _, p -> checksQueued += p },
            queueMeasure = { _, p -> measuresQueued += p },
            shell = shell,
        )
    }

    private fun basisFor(p: String, delay: Long, size: Long = 5_000_000, mtime: Long = 1_000): AvSyncService.ShiftBasis {
        val reading = AvSyncReading(AvSyncState.OFFSET, offsetMs = delay, medianFrames = (delay / 40).toInt(), confidentWindows = 3)
        val fix = AvSyncAdvice.advise(reading, p, AvSyncTrack("0:a:0", "a", 2), listOf(AvSyncTrack("0:a:1", "b", 3, 0, 0.9), AvSyncTrack("0:a:2", "c", 4, 20, 0.1)))
        val row = File_av_sync(p, size, mtime, 1, "m", "0:a:0", null, "[]", "[]", null, 5, null)
        return AvSyncService.ShiftBasis(reading, fix, row)
    }

    private fun jobFor(p: String, delay: Long = 160) = AvShiftJob(p, 5_000_000, 1_000, delay, tracks, moved, "0:a:0", emptyList(), listOf(1_200.0, 3_000.0, 4_800.0))

    private fun arrange(p: String = path, delay: Long = 160, tag: Long? = null) {
        shell.files[p] = FakeFile(5_000_000, 1_000, AvShiftFixtures.original(tag))
        ports.basis = basisFor(p, delay)
    }

    private fun run(job: AvShiftJob, steps: MutableList<String> = ArrayList(), stop: () -> Boolean = { false }): FixOutcome =
        runBlocking { service().run(item.id, job, stop) { steps += it } }

    private fun noWorkLeft() = assertTrue(shell.files.keys.none { it.contains("/.jellystructure/") }, "work files left: ${shell.files.keys}")

    @Test
    fun `acceptance 1 — MKV audio early — the file is replaced with the sound 160 ms later and the page is right at once`() {
        arrange()
        val steps = ArrayList<String>()
        val out = run(jobFor(path), steps)
        assertIs<FixOutcome.Done>(out)
        // Written by the one builder the page's command text comes from: tag 160, ids 2 and 3 moved, 4 left.
        val write = shell.ran.first { it.contains("mkvmerge") }
        assertTrue(write.contains("--sync 2:160") && write.contains("--sync 3:160") && !write.contains("--sync 4:"), write)
        assertTrue(write.contains("<String>160</String>") && !write.contains("--no-global-tags"), write)
        assertEquals(listOf("Writing the shifted copy", "Checking the copy", "Measuring the copy", "Swapping it in"), steps)
        // Swapped in by FileFix's mover (owner and mode from the original), the copy measured at its work path.
        assertTrue(shell.ran.any { it.startsWith("{ chown --reference='$path'") && it.contains("mv -f") }, shell.ran.toString())
        assertEquals("/mnt/media/Series/S01/.jellystructure/avshift_e01.mkv", ports.measuredPath)
        assertEquals(160L, shell.files[path]!!.probe.tag)
        assertNotEquals(1_000L, shell.files[path]!!.mtime)
        // The copy's reading is stored for the library path with the swapped file's size and mtime.
        assertEquals(listOf<Any?>(path, 5_040_000L, shell.files[path]!!.mtime, "0:a:0", AvSyncState.IN_SYNC), ports.stored.single())
        assertEquals(listOf(160L), ports.storedTags, "the copy's reading is stored with the tag it carries")
        assertEquals(listOf(path), checksQueued)
        assertEquals(1, afterWrites)
        assertTrue(history.recent(50).any { it.action == "av_shifted" && it.detail.contains("160 ms later") })
        noWorkLeft()
    }

    @Test
    fun `acceptance 1 — a copy that reads can't-tell is a pass the same as one that reads in step`() {
        arrange()
        ports.copyConfident = false
        assertIs<FixOutcome.Done>(run(jobFor(path)))
        assertEquals(AvSyncState.UNKNOWN, ports.stored.single()[4])
    }

    @Test
    fun `acceptance 2 — MP4 audio late -200 — ffmpeg keeps the packets below zero and that passes too`() {
        arrange(mp4, -200)
        shell.make = { _, o -> AvShiftFixtures.shifted(setOf(1, 2), -200, tag = -200, dropBelowZero = false) }
        assertIs<FixOutcome.Done>(run(jobFor(mp4, -200)))
        val write = shell.ran.first { it.contains("ffmpeg") }
        assertTrue(write.contains("-itsoffset -0.200") && write.contains("-metadata JELLYSTRUCTURE_AV_SHIFT=-200"), write)
        assertEquals(-200L, shell.files[mp4]!!.probe.tag)
        noWorkLeft()
    }

    @Test
    fun `acceptance 2 — an MKV shifted earlier loses only the packets below zero and that passes`() {
        arrange(delay = -200)
        shell.make = { _, _ -> AvShiftFixtures.shifted(setOf(1, 2), -200, tag = -200) }
        assertIs<FixOutcome.Done>(run(jobFor(path, -200)))
    }

    @Test
    fun `a file shifted once already is written with the running total and with its old tags cleared`() {
        arrange(tag = 160)
        shell.make = { _, _ -> AvShiftFixtures.shifted(setOf(1, 2), 160, tag = 320) }
        assertIs<FixOutcome.Done>(run(jobFor(path)))
        val write = shell.ran.first { it.contains("mkvmerge") }
        assertTrue(write.contains("<String>320</String>") && write.contains("--no-global-tags --global-tags"), write)
        assertEquals(320L, shell.files[path]!!.probe.tag)
    }

    @Test
    fun `acceptance 3 — a copy that still reads offset is refused the original is byte-identical and no work file is left`() {
        arrange()
        val before = shell.files[path]!!
        val (size, mtime, probe) = Triple(before.size, before.mtime, before.probe)
        ports.copyOffsetFrames = 1      // +80 ms against the library's zero of −1 frame
        val out = run(jobFor(path))
        assertIs<FixOutcome.Failed>(out)
        assertEquals("The shifted copy still measured 80 ms early, so the file was left as it was.", out.reason)
        assertTrue(AvShiftText.isMeasurementRefusal(out.reason))
        assertEquals(Triple(size, mtime, probe), Triple(shell.files[path]!!.size, shell.files[path]!!.mtime, shell.files[path]!!.probe))
        assertTrue(shell.ran.none { it.contains("mv -f") })
        assertTrue(ports.stored.isEmpty() && checksQueued.isEmpty() && afterWrites == 0)
        noWorkLeft()
    }

    @Test
    fun `a copy that reads late by the wrong sign is refused the same way`() {
        arrange()
        ports.copyOffsetFrames = -6
        assertEquals("The shifted copy still measured 200 ms late, so the file was left as it was.", (run(jobFor(path)) as FixOutcome.Failed).reason)
    }

    @Test
    fun `acceptance 4 — a second press of the same reading is refused on the changed stamp and the tag reads 160 not 320`() {
        arrange()
        assertIs<FixOutcome.Done>(run(jobFor(path)))
        val writesBefore = shell.ran.count { it.contains("mkvmerge") }
        val again = run(jobFor(path))       // a stale page, a second Shift all, a re-run: the same job as before
        assertEquals(AvShiftText.FILE_CHANGED, (again as FixOutcome.Failed).reason)
        assertEquals(writesBefore, shell.ran.count { it.contains("mkvmerge") })
        assertEquals(160L, shell.files[path]!!.probe.tag)
    }

    @Test
    fun `acceptance 4 — and when the stored reading has moved on the job says so before writing anything`() {
        arrange()
        ports.basis = null
        assertEquals(AvShiftText.READING_GONE, (run(jobFor(path)) as FixOutcome.Failed).reason)
        ports.basis = basisFor(path, 200)
        assertEquals(AvShiftText.READING_GONE, (run(jobFor(path)) as FixOutcome.Failed).reason)
        assertTrue(shell.ran.none { it.contains("mkvmerge") })
    }

    @Test
    fun `acceptance 5 — a seeded file is not written at all`() {
        arrange()
        seedingAnswer = { SeedingCheckResult.Blocked("Some.Torrent", hardLink = true) }
        assertEquals(AvShiftText.SEEDED, (run(jobFor(path)) as FixOutcome.Failed).reason)
        assertTrue(shell.ran.none { it.contains("mkvmerge") })
    }

    @Test
    fun `acceptance 5 — qBittorrent unreachable counts as seeded`() {
        arrange()
        seedingAnswer = { SeedingCheckResult.Unreachable("connection refused") }
        assertEquals(AvShiftText.SEEDED, (run(jobFor(path)) as FixOutcome.Failed).reason)
    }

    @Test
    fun `acceptance 5 — a file that becomes linked between the start and the swap is left untouched`() {
        arrange()
        seedingAnswer = { if (seedingCalls >= 2) SeedingCheckResult.Blocked("Late.Torrent", hardLink = true) else SeedingCheckResult.Allowed }
        val before = shell.files[path]!!.mtime
        assertEquals(AvShiftText.SEEDED, (run(jobFor(path)) as FixOutcome.Failed).reason)
        assertTrue(shell.ran.none { it.contains("mv -f") })
        assertEquals(before, shell.files[path]!!.mtime)
        noWorkLeft()
    }

    @Test
    fun `a file changed since it was measured is refused before anything is written`() {
        arrange()
        shell.files[path]!!.mtime = 2_000
        assertEquals(AvShiftText.FILE_CHANGED, (run(jobFor(path)) as FixOutcome.Failed).reason)
        assertTrue(shell.ran.none { it.contains("mkvmerge") })
    }

    @Test
    fun `not enough free space for the copy plus five percent is refused with the sentence`() {
        arrange()
        shell.free = 5_100_000
        val why = (run(jobFor(path)) as FixOutcome.Failed).reason
        assertEquals("Not enough free space on /mnt/media/Series/S01 for the shifted copy (5 MB needed).", why)
        assertTrue(shell.ran.none { it.contains("mkvmerge") })
    }

    @Test
    fun `acceptance 6 — a copy that fails the proof is not swapped and no work file is left`() {
        arrange()
        shell.make = { _, _ -> AvShiftFixtures.shifted(setOf(1, 2), 160, edit = { s, i, t, h -> if (s == 0 && i == 10) t to (h + 1) else t to h }) }
        val why = (run(jobFor(path)) as FixOutcome.Failed).reason
        assertTrue(why.startsWith("The shifted copy did not match the original") && why.endsWith("so the file was left as it was."), why)
        assertTrue(shell.ran.none { it.contains("mv -f") })
        assertTrue(ports.measuredPath == null, "a copy that fails the proof is not even measured")
        noWorkLeft()
    }

    @Test
    fun `playback stops the job before it swaps — the original is untouched and the work is gone`() {
        arrange()
        var calls = 0
        val out = run(jobFor(path), stop = { ++calls > 3 })
        assertIs<FixOutcome.Stopped>(out)
        assertTrue(shell.ran.none { it.contains("mv -f") })
        assertEquals(1_000L, shell.files[path]!!.mtime)
        noWorkLeft()
    }

    @Test
    fun `a title that is gone from the library is a failure with a sentence not a crash`() {
        arrange()
        val out = runBlocking { service().run("nope", jobFor(path), { false }) { } }
        assertIs<FixOutcome.Failed>(out)
        assertFalse(out.reason.isBlank())
        assertNotNull(shell.files[path])
    }

    // ── DEB-11782 (FR-7, acceptance 8) — Undo ────────────────────────────────────────────────────────────────────

    private fun undoBasisFor(p: String, total: Long, size: Long = 5_000_000, mtime: Long = 1_000): AvSyncService.UndoBasis {
        val row = File_av_sync(p, size, mtime, 1, "m", "0:a:0", null, "[]", "[]", null, 5, total)
        val fix = AvSyncAdvice.advise(AvSyncReading(AvSyncState.OFFSET, offsetMs = -total), p, AvSyncTrack("0:a:0", "a", 2), listOf(AvSyncTrack("0:a:1", "b", 3, 0, 0.9), AvSyncTrack("0:a:2", "c", 4, 20, 0.1)))
        return AvSyncService.UndoBasis(row, total, fix)
    }

    private fun undoJob(p: String, total: Long = 160) = jobFor(p, -total).copy(undo = true, others = emptyList(), windowStarts = emptyList())

    /** A file carrying the tag [total], whose Undo is computed from its stored row. */
    private fun arrangeUndo(p: String = path, total: Long = 160) {
        shell.files[p] = FakeFile(5_000_000, 1_000, AvShiftFixtures.original(total))
        ports.undo = undoBasisFor(p, total)
        shell.make = { _, _ -> AvShiftFixtures.shifted(setOf(1, 2), -total, tag = null) }
    }

    @Test
    fun `acceptance 8 — Undo of an MKV moves the tracks back from the tag and drops it and measures nothing and queues a re-measure`() {
        arrangeUndo()
        val steps = ArrayList<String>()
        assertIs<FixOutcome.Done>(run(undoJob(path), steps))
        val write = shell.ran.first { it.contains("mkvmerge") }
        assertTrue(write.contains("--sync 2:-160") && write.contains("--sync 3:-160") && !write.contains("--sync 4:"), write)
        assertTrue(write.contains("--no-global-tags") && !write.contains("--global-tags") && !write.contains("<Tags>"), write)
        assertEquals(listOf("Writing the shifted copy", "Checking the copy", "Swapping it in"), steps, "no Measuring step")
        assertNull(ports.measuredPath, "the copy is not measured")
        assertTrue(ports.stored.isEmpty(), "and no reading is stored for it")
        assertNull(shell.files[path]!!.probe.tag, "the tag is gone")
        assertEquals(listOf(path), measuresQueued, "a normal re-measure is queued instead")
        assertEquals(listOf(path), checksQueued)
        assertEquals(1, afterWrites)
        assertTrue(history.recent(50).any { it.action == "av_shifted" && it.detail.contains("undone") && it.detail.contains("160 ms earlier") })
        noWorkLeft()
    }

    @Test
    fun `acceptance 8 — Undo of an MP4 writes an empty tag value and the packets keep their hashes`() {
        arrangeUndo(mp4, 200)
        assertIs<FixOutcome.Done>(run(undoJob(mp4, 200)))
        val write = shell.ran.first { it.contains("ffmpeg") }
        assertTrue(write.contains("-itsoffset -0.200") && write.contains("-metadata JELLYSTRUCTURE_AV_SHIFT= "), write)
        assertNull(shell.files[mp4]!!.probe.tag)
        noWorkLeft()
    }

    @Test
    fun `Undo of a file shifted earlier puts back what the proof allows — the leading packets that fell below zero may be missing`() {
        arrangeUndo(total = -200)
        shell.make = { _, _ -> AvShiftFixtures.shifted(setOf(1, 2), 200, tag = null) }
        assertIs<FixOutcome.Done>(run(undoJob(path, -200)))
    }

    @Test
    fun `Undo is refused and touches nothing when the file's own tag is not what it was computed from`() {
        arrangeUndo()
        shell.files[path]!!.probe = AvShiftFixtures.original(320)       // shifted again since the page was drawn
        assertEquals(AvShiftText.UNDO_GONE, (run(undoJob(path)) as FixOutcome.Failed).reason)
        assertTrue(shell.ran.none { it.contains("mkvmerge") })
        assertTrue(measuresQueued.isEmpty())
    }

    @Test
    fun `Undo is refused when the stored row no longer describes the file or says another total`() {
        arrangeUndo()
        ports.undo = null
        assertEquals(AvShiftText.UNDO_GONE, (run(undoJob(path)) as FixOutcome.Failed).reason)
        ports.undo = undoBasisFor(path, 80)
        assertEquals(AvShiftText.UNDO_GONE, (run(undoJob(path)) as FixOutcome.Failed).reason)
        ports.undo = undoBasisFor(path, 160, mtime = 9)
        assertEquals(AvShiftText.UNDO_GONE, (run(undoJob(path)) as FixOutcome.Failed).reason)
        assertTrue(shell.ran.none { it.contains("mkvmerge") })
    }

    @Test
    fun `Undo twice is one undo — the second finds the file changed`() {
        arrangeUndo()
        assertIs<FixOutcome.Done>(run(undoJob(path)))
        val writes = shell.ran.count { it.contains("mkvmerge") }
        assertEquals(AvShiftText.FILE_CHANGED, (run(undoJob(path)) as FixOutcome.Failed).reason)
        assertEquals(writes, shell.ran.count { it.contains("mkvmerge") })
    }

    @Test
    fun `Undo of a seeded file is not written at all`() {
        arrangeUndo()
        seedingAnswer = { SeedingCheckResult.Blocked("Some.Torrent", hardLink = true) }
        assertEquals(AvShiftText.SEEDED, (run(undoJob(path)) as FixOutcome.Failed).reason)
        assertTrue(shell.ran.none { it.contains("mkvmerge") })
    }

    @Test
    fun `an Undo whose copy still carries the tag fails the proof and is not swapped`() {
        arrangeUndo()
        shell.make = { _, _ -> AvShiftFixtures.shifted(setOf(1, 2), -160, tag = 160) }
        val why = (run(undoJob(path)) as FixOutcome.Failed).reason
        assertTrue(why.contains("its tag reads 160 where 0 belongs"), why)
        assertTrue(shell.ran.none { it.contains("mv -f") })
        assertEquals(160L, shell.files[path]!!.probe.tag)
        noWorkLeft()
    }
}
