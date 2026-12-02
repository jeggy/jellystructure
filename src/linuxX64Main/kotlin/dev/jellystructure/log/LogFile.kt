package dev.jellystructure.log

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.CloseableCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.datetime.Instant
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.concurrent.AtomicInt

/**
 * DEB-7042 — the backend's own log: `jellystructure.log` in [dir], one line per [append], rotated at [maxBytes]
 * into `jellystructure.log.1` … `.(maxFiles-1)` (FR-1, FR-2).
 *
 * One background thread owns the file. [append] hands the line over and returns — it never touches the disk, never
 * blocks and never throws (FR-3). The writer flushes whenever it has drained what was handed to it, so a line is on
 * disk well inside two seconds; [close] drains the rest and flushes, for a clean shutdown.
 *
 * If [dir] cannot be created, or a write or a rotation fails, [notice] is told once, the file stops being written
 * until the next start, and every later [append] is a no-op. The queue is bounded: if the writer ever falls
 * [QUEUE_LIMIT] lines behind (a stalled disk), the oldest waiting lines are dropped rather than the caller waited on.
 *
 * Kept off `SystemFileSystem.sink()`: a handle held for the life of the process is the shape `check-fd-hygiene.sh`
 * exists to keep out of the tree, and a plain `fopen` here is one descriptor, opened and closed in this file only.
 */
@OptIn(ExperimentalForeignApi::class, DelicateCoroutinesApi::class)
class LogFile(
    private val dir: String,
    private val maxBytes: Long = MAX_BYTES,
    private val maxFiles: Int = MAX_FILES,
    private val notice: (String) -> Unit = ::printNotice,
) {
    private val base = "$dir/$NAME"
    private val queue = Channel<String>(QUEUE_LIMIT, BufferOverflow.DROP_OLDEST)
    private val disabled = AtomicInt(0)
    private var handle: kotlinx.cinterop.CPointer<platform.posix.FILE>? = null   // writer thread only, once started
    private var size = 0L                                                          // writer thread only, once started
    private val thread: CloseableCoroutineDispatcher = newSingleThreadContext("log-writer")
    private val writer: kotlinx.coroutines.Job

    init {
        require(maxFiles >= 2) { "a rotated log needs at least the current file and one older" }
        runCatching {
            SystemFileSystem.createDirectories(Path(dir))
            open()
        }.onFailure { disable("could not open $base: ${it.message}") }
        writer = CoroutineScope(thread).launch {
            for (first in queue) {
                put(first)
                while (true) put(queue.tryReceive().getOrNull() ?: break)
                flush()
            }
            runCatching { flush(); handle?.let { platform.posix.fclose(it) }; handle = null }
        }
    }

    /** Hands [line] (no trailing newline) to the writer. Returns at once; never throws. */
    fun append(line: String) {
        if (disabled.value != 0) return
        runCatching { queue.trySend(line) }
    }

    /** True while the file is being written; false after [close] or after a failure turned it off. */
    val writing: Boolean get() = disabled.value == 0

    /** Writes everything handed over, flushes, closes the file and stops the writer. */
    suspend fun close() {
        queue.close()
        writer.join()
        thread.close()
    }

    private fun open() {
        val existing = SystemFileSystem.metadataOrNull(Path(base))?.size ?: 0L
        handle = platform.posix.fopen(base, "ab") ?: error("fopen failed (errno ${platform.posix.errno})")
        size = existing
    }

    private fun put(line: String?) {
        if (line == null || disabled.value != 0) return
        runCatching {
            val bytes = "$line\n".encodeToByteArray()
            if (size > 0 && size + bytes.size > maxBytes) rotate()
            val fp = handle ?: error("the log file is not open")
            val written = bytes.usePinned { platform.posix.fwrite(it.addressOf(0), 1.convert(), bytes.size.convert(), fp) }
            if (written.toLong() != bytes.size.toLong()) error("short write (errno ${platform.posix.errno})")
            size += bytes.size
        }.onFailure { disable("could not write $base: ${it.message}") }
    }

    private fun flush() {
        if (disabled.value != 0) return
        val fp = handle ?: return
        if (platform.posix.fflush(fp) != 0) disable("could not flush $base (errno ${platform.posix.errno})")
    }

    /** `jellystructure.log` → `.1`, `.1` → `.2` …, and the file that would become `.maxFiles` is deleted. Between lines, so no line is split. */
    private fun rotate() {
        handle?.let { platform.posix.fclose(it) }
        handle = null
        val fs = SystemFileSystem
        fs.delete(Path("$base.${maxFiles - 1}"), mustExist = false)
        for (i in maxFiles - 2 downTo 1) if (fs.exists(Path("$base.$i"))) fs.atomicMove(Path("$base.$i"), Path("$base.${i + 1}"))
        fs.atomicMove(Path(base), Path("$base.1"))
        open()
        size = 0L
    }

    private fun disable(why: String) {
        if (disabled.compareAndSet(0, 1)) runCatching { notice("[WARN] log file off until the next start: $why") }
    }

    companion object {
        const val NAME = "jellystructure.log"
        const val MAX_BYTES = 10L * 1024 * 1024
        const val MAX_FILES = 10
        const val QUEUE_LIMIT = 100_000

        /** FR-1 — `2026-12-02T12:07:38Z WARN tv Playstate refresh for … timed out …`. A message that spans lines keeps its breaks as `\n`, so a call stays one line. */
        fun line(epochSeconds: Long, level: String, category: String, message: String): String =
            "${Instant.fromEpochSeconds(epochSeconds)} $level $category ${message.replace("\r\n", "\n").replace("\n", "\\n")}"

        private fun printNotice(text: String) {
            platform.posix.fputs(text + "\n", platform.posix.stdout)
            platform.posix.fflush(platform.posix.stdout)
        }
    }
}
