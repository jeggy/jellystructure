package dev.jellystructure.ravilo.ui.desktop

import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * R337 (dev review 12) — one Ravilo per Linux session. Closing the window while music plays keeps the app running
 * without a window (FR-R337-12), so the next launch from the app grid would otherwise start a second app: two engines,
 * two sessions. The first instance listens on a Unix-domain socket in the session's runtime directory (inside the
 * Flatpak, the app's own); a later launch finds it and asks it to show its window. The JDK's own sockets — nothing to
 * add to the Flatpak. A stale socket (a crashed app) is removed and taken over. Not used on the Mac, where a second
 * `open` reaches the running app through the Dock (R328).
 *
 * DEB-10139 (amendment 2026-12-22 to FR-R337-12) — the hand-off no longer fires and forgets. The running Ravilo
 * answers twice, `ravilo <pid> <instance|-> starting|up` at once and `shown` once its window is showing, and a launch
 * that gets no `shown` in time asks it to quit over the same socket and starts itself ([handOff]). A launch that
 * exits without a window, on every try, is what a stuck first instance used to do to the viewer.
 */
object SingleInstance {
    /** How long a launch waits for `shown`, for a peer that said `starting`, and for a quit to take. */
    data class Timing(val showMs: Long = 2_000, val startingMs: Long = 20_000, val quitWaitMs: Long = 3_000)

    /** What the hand-off came to: the caller exits on [SHOWN] and [LEGACY], and is the instance on the other two. */
    enum class Outcome { SHOWN, LEGACY, TOOK_OVER, NO_PEER }

    @Volatile private var peer: Peer? = null

    internal fun socketFile(): File {
        val runtime = System.getenv("XDG_RUNTIME_DIR")?.takeIf { it.isNotBlank() }
        val flatpakDir = runtime?.let { File(it, "app/net.jebster.Ravilo") }?.takeIf { it.isDirectory }
        return when {
            flatpakDir != null -> File(flatpakDir, "ravilo.sock")
            runtime != null -> File(runtime, "ravilo.sock")
            else -> File(System.getProperty("java.io.tmpdir"), "ravilo-${System.getProperty("user.name")}.sock")
        }
    }

    /**
     * Returns false when another Ravilo is running and has shown its window (or predates the answer; the caller exits),
     * true when this one is the instance. Anything unexpected answers true: a lock that fails must never keep Ravilo
     * from starting.
     */
    fun claim(): Boolean {
        if (DesktopPaths.isMac) return true
        val file = socketFile()
        val outcome = runCatching { handOff(file) }.getOrDefault(Outcome.NO_PEER)
        if (outcome == Outcome.SHOWN || outcome == Outcome.LEGACY) return false
        runCatching { Peer(file, onQuit = ::quitNow).also { it.start(); peer = it } }
        return true
    }

    /** The app's "show the window"; a request that arrived before the window existed runs now. */
    fun onShowRequest(show: () -> Unit) { peer?.onShowRequest(show) }

    /** The window's own report: it is on screen and not minimised. The first such report after a request is its `shown`. */
    fun windowReported(showing: Boolean) { peer?.windowReported(showing) }

    /** Called by the show request once it has raised the window: a window that was already showing has nothing more to report. */
    fun ackIfShowing() { peer?.ackIfShowing() }

    private fun quitNow() {
        Thread({ Thread.sleep(3_000); Runtime.getRuntime().halt(0) }, "ravilo-quit-watchdog").apply { isDaemon = true; start() }
        exitProcess(0)
    }

    // ── the launching side ──────────────────────────────────────────────────────────────────────────────────────

    /**
     * The new launch's half, against the socket at [file]. [Outcome.NO_PEER]: nothing there (or a stale file, removed).
     * [Outcome.SHOWN]: the running one put its window on screen. [Outcome.LEGACY]: it closed without a word, so it
     * predates the answer and is left alone. [Outcome.TOOK_OVER]: it did not show in time; it has been asked to quit and
     * the socket path is free to bind.
     */
    fun handOff(file: File, timing: Timing = Timing(), say: (String) -> Unit = DesktopLog::note): Outcome {
        if (!file.exists()) return Outcome.NO_PEER
        val address = UnixDomainSocketAddress.of(file.toPath())
        val start = System.nanoTime()
        fun since() = (System.nanoTime() - start) / 1_000_000
        val ch = try {
            connect(address, timing.showMs)
        } catch (_: ConnectTimeout) {
            say("single-instance: the running Ravilo did not take the connection in ${timing.showMs} ms, taking over")
            return takeOver(file, address, peerAnswered = false, timing, say)
        } catch (_: IOException) {
            file.delete()   // no process behind it
            return Outcome.NO_PEER
        }
        ch.use {
            runCatching { ch.write(ByteBuffer.wrap("show\n".toByteArray())) }
            val lines = LineReader(ch)
            var hello: Hello? = null
            var deadline = start + timing.showMs * 1_000_000
            while (true) {
                when (val got = lines.next(deadline)) {
                    LineReader.Eof -> {
                        if (hello == null) {
                            say("single-instance: the running Ravilo closed without an answer (it predates it), leaving it")
                            return Outcome.LEGACY
                        }
                        say("single-instance: ${hello.who} went away before showing, taking over")
                        return takeOver(file, address, peerAnswered = true, timing, say)
                    }
                    LineReader.Timeout -> {
                        say(
                            if (hello == null) "single-instance: no answer in ${since()} ms, taking over"
                            else "single-instance: ${hello.who} did not show in ${since()} ms, taking over",
                        )
                        return takeOver(file, address, peerAnswered = hello != null, timing, say)
                    }
                    is LineReader.Text -> {
                        val text = got.value.trim()
                        if (text == "shown") {
                            say("single-instance: ${hello?.who ?: "the running Ravilo"} shown after ${since()} ms")
                            return Outcome.SHOWN
                        }
                        Hello.parse(text)?.let {
                            hello = it
                            say("single-instance: asked ${it.who} to show (${it.state})")
                            if (it.state == "starting") deadline = start + timing.startingMs * 1_000_000
                        }
                    }
                }
            }
        }
    }

    private class Hello(val pid: String, val instance: String, val state: String) {
        val who: String get() = "pid $pid" + if (instance != "-") " (flatpak instance $instance)" else ""
        companion object {
            fun parse(line: String): Hello? {
                val p = line.split(' ')
                return if (p.size == 4 && p[0] == "ravilo") Hello(p[1], p[2], p[3]) else null
            }
        }
    }

    /** Asks the peer to quit, waits for its socket to go quiet when it was answering, and frees the path. */
    private fun takeOver(file: File, address: UnixDomainSocketAddress, peerAnswered: Boolean, timing: Timing, say: (String) -> Unit): Outcome {
        runCatching { connect(address, 500).use { it.write(ByteBuffer.wrap("quit\n".toByteArray())) } }
        if (peerAnswered) {
            val limit = System.nanoTime() + timing.quitWaitMs * 1_000_000
            var quiet = false
            while (System.nanoTime() < limit) {
                if (!file.exists() || runCatching { connect(address, 200).close() }.isFailure) { quiet = true; break }
                Thread.sleep(50)
            }
            say(if (quiet) "single-instance: peer quit" else "single-instance: peer did not quit, starting anyway")
        } else {
            say("single-instance: peer did not answer, starting anyway")
        }
        file.delete()
        return Outcome.TOOK_OVER
    }

    private class ConnectTimeout : IOException("connect timed out")

    private fun connect(address: UnixDomainSocketAddress, timeoutMs: Long): SocketChannel {
        val ch = SocketChannel.open(StandardProtocolFamily.UNIX)
        try {
            ch.configureBlocking(false)
            val limit = System.nanoTime() + timeoutMs * 1_000_000
            var done = ch.connect(address)
            while (!done) {
                if (System.nanoTime() >= limit) throw ConnectTimeout()
                Thread.sleep(10)
                done = ch.finishConnect()
            }
            return ch
        } catch (e: Throwable) {
            runCatching { ch.close() }
            throw e
        }
    }

    /** Lines from a non-blocking channel, each wait bounded by a deadline (`System.nanoTime()`). */
    private class LineReader(private val ch: SocketChannel) {
        sealed interface Next
        data class Text(val value: String) : Next
        data object Eof : Next
        data object Timeout : Next

        private val pending = StringBuilder()
        private val buf = ByteBuffer.allocate(256)

        fun next(deadline: Long): Next {
            while (true) {
                val nl = pending.indexOf("\n")
                if (nl >= 0) return Text(pending.substring(0, nl)).also { pending.delete(0, nl + 1) }
                buf.clear()
                val n = try { ch.read(buf) } catch (_: IOException) { -1 }
                when {
                    n < 0 -> return Eof
                    n > 0 -> pending.append(String(buf.array(), 0, n))
                    System.nanoTime() >= deadline -> return Timeout
                    else -> Thread.sleep(10)
                }
            }
        }
    }

    // ── the running side ────────────────────────────────────────────────────────────────────────────────────────

    /**
     * The first instance's socket. Each request is served on its own thread, so a window that never answers blocks
     * nothing here: `quit` still gets through, which is the point (the new launch cannot see this process to kill it).
     */
    internal class Peer(
        private val file: File,
        private val onQuit: () -> Unit,
        private val say: (String) -> Unit = DesktopLog::note,
        private val pid: Long = ProcessHandle.current().pid(),
        private val instance: String = flatpakInstance(),
    ) {
        @Volatile private var onShow: (() -> Unit)? = null
        @Volatile private var showPending = false
        @Volatile private var showing = false
        private val waiters = CopyOnWriteArrayList<CompletableFuture<Unit>>()
        private var server: ServerSocketChannel? = null

        fun start() {
            val address = UnixDomainSocketAddress.of(file.toPath())
            val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX).apply { bind(address) }
            this.server = server
            // A path another launch has taken over is not ours to remove on the way out.
            val key = fileKey()
            Runtime.getRuntime().addShutdownHook(Thread({ if (key != null && fileKey() == key) file.delete() }, "ravilo-single-instance-cleanup"))
            Thread({
                while (true) {
                    val client = runCatching { server.accept() }.getOrNull() ?: continue
                    Thread({ serve(client) }, "ravilo-single-instance-client").apply { isDaemon = true; start() }
                }
            }, "ravilo-single-instance").apply { isDaemon = true; start() }
        }

        fun stop() { runCatching { server?.close() }; file.delete() }

        private fun fileKey(): Any? = runCatching { Files.readAttributes(file.toPath(), BasicFileAttributes::class.java).fileKey() }.getOrNull()

        private fun serve(client: SocketChannel) {
            client.use {
                val request = runCatching { readRequest(client) }.getOrDefault("")
                when (request) {
                    "quit" -> { say("single-instance: quit requested by a new launch"); onQuit() }
                    "show" -> show(client)
                    else -> {}   // an unknown line, or a probe that only connected
                }
            }
        }

        private fun readRequest(client: SocketChannel): String {
            val sb = StringBuilder()
            val buf = ByteBuffer.allocate(64)
            while (sb.length < 64 && !sb.contains('\n')) {
                buf.clear()
                val n = client.read(buf)
                if (n < 0) break
                sb.append(String(buf.array(), 0, n))
            }
            return sb.toString().trim()
        }

        private fun show(client: SocketChannel) {
            val started = System.nanoTime()
            val state = if (onShow != null) "up" else "starting"
            say("single-instance: show request received ($state)")
            val done = CompletableFuture<Unit>()
            waiters += done
            // An old launch has already gone: the reply finds a closed connection, and the window is still shown.
            runCatching { client.write(ByteBuffer.wrap("ravilo $pid ${instance.ifEmpty { "-" }} $state\n".toByteArray())) }
            val handler = onShow
            if (handler != null) handler() else showPending = true
            val acked = runCatching { done.get(120, TimeUnit.SECONDS) }.isSuccess
            waiters -= done
            if (!acked) return
            say("single-instance: window showing after ${(System.nanoTime() - started) / 1_000_000} ms")
            runCatching { client.write(ByteBuffer.wrap("shown\n".toByteArray())) }
        }

        fun onShowRequest(show: () -> Unit) {
            onShow = show
            if (showPending) { showPending = false; show() }
        }

        fun windowReported(isShowing: Boolean) {
            showing = isShowing
            if (isShowing) ackAll()
        }

        fun ackIfShowing() { if (showing) ackAll() }

        private fun ackAll() { for (w in waiters) w.complete(Unit) }

        companion object {
            /** Inside a Flatpak, the sandbox's instance id: pids alone name nothing across two sandboxes. */
            fun flatpakInstance(): String = runCatching {
                File("/.flatpak-info").takeIf { it.isFile }?.readLines()
                    ?.firstOrNull { it.startsWith("instance-id=") }?.substringAfter('=')?.trim()
            }.getOrNull().orEmpty()
        }
    }
}
