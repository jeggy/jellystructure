package dev.jellystructure.ravilo.ui.desktop

import dev.jellystructure.ravilo.ui.desktop.SingleInstance.Outcome
import dev.jellystructure.ravilo.ui.desktop.SingleInstance.Timing
import java.io.File
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-10139 (FR-R337-12, amendment 2026-12-22) — a second launch exits only when the running Ravilo says its window is
 * showing; a peer that does not is asked to quit and replaced. The socket is a temp-dir one, the timeouts are short,
 * and the peers are a real [SingleInstance.Peer] (healthy, starting, stuck) or a fake that speaks as the cases need
 * (old, frozen).
 */
class SingleInstanceTest {
    private val dir: File = Files.createTempDirectory("ravilo-si").toFile()
    private val sock = File(dir, "r.sock")
    private val log = CopyOnWriteArrayList<String>()
    private val closers = mutableListOf<() -> Unit>()
    private val timing = Timing(showMs = 400, startingMs = 2_500, quitWaitMs = 600)

    @AfterTest fun cleanUp() {
        closers.forEach { runCatching { it() } }
        dir.deleteRecursively()
    }

    private fun peer(onQuit: () -> Unit = {}): SingleInstance.Peer =
        SingleInstance.Peer(sock, onQuit = onQuit, say = { log += it }, pid = 4242, instance = "777").also { it.start(); closers += { it.stop() } }

    private fun handOff() = SingleInstance.handOff(sock, timing) { log += it }

    /** A listener that runs [serve] for each connection; stands in for a Ravilo that is not one of ours. */
    private fun fake(serve: (SocketChannel) -> Unit) {
        val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX).apply { bind(UnixDomainSocketAddress.of(sock.toPath())) }
        closers += { server.close() }
        Thread({
            while (true) {
                val c = runCatching { server.accept() }.getOrNull() ?: break
                Thread({ runCatching { serve(c) } }, "fake-peer").apply { isDaemon = true; start() }
            }
        }, "fake-accept").apply { isDaemon = true; start() }
    }

    private fun read(c: SocketChannel): String { val b = ByteBuffer.allocate(64); c.read(b); return String(b.array(), 0, b.position()).trim() }
    private fun write(c: SocketChannel, s: String) { c.write(ByteBuffer.wrap(s.toByteArray())) }

    @Test fun `no socket means nobody to hand off to`() {
        assertEquals(Outcome.NO_PEER, handOff())
    }

    @Test fun `a socket with no process behind it is removed and the launch starts`() {
        ServerSocketChannel.open(StandardProtocolFamily.UNIX).apply { bind(UnixDomainSocketAddress.of(sock.toPath())) }.close()
        assertTrue(sock.exists())
        assertEquals(Outcome.NO_PEER, handOff())
        assertFalse(sock.exists())
    }

    @Test fun `healthy - the window shows, the launch exits, both sides log it`() {
        val p = peer()
        p.onShowRequest { p.windowReported(true) }   // the app's handler: window already on screen, answered at once
        assertEquals(Outcome.SHOWN, handOff())
        assertTrue(log.any { "asked pid 4242 (flatpak instance 777) to show (up)" in it }, log.toString())
        assertTrue(log.any { "shown after" in it }, log.toString())
        assertTrue(log.any { "show request received (up)" in it }, log.toString())
        assertTrue(log.any { "window showing after" in it }, log.toString())
    }

    @Test fun `stuck - answers up, never shows, is asked to quit and the launch takes over`() {
        val quit = CountDownLatch(1)
        val p = peer(onQuit = { quit.countDown(); sock.delete() })
        p.onShowRequest { /* the Swing thread is wedged: nothing ever reports a window */ }
        assertEquals(Outcome.TOOK_OVER, handOff())
        assertTrue(quit.await(2, TimeUnit.SECONDS), "the peer was asked to quit")
        assertFalse(sock.exists(), "the path is free to bind")
        assertTrue(log.any { "did not show" in it && "taking over" in it }, log.toString())
        assertTrue(log.any { "peer quit" in it }, log.toString())
        assertTrue(log.any { "quit requested by a new launch" in it }, log.toString())
    }

    @Test fun `a peer that will not quit is left and the launch still starts`() {
        val p = peer()   // quit does nothing, the listener stays
        p.onShowRequest { }
        assertEquals(Outcome.TOOK_OVER, handOff())
        assertTrue(log.any { "peer did not quit, starting anyway" in it }, log.toString())
        assertFalse(sock.exists())
    }

    @Test fun `starting - a window that appears within the long wait is not replaced`() {
        val p = peer()   // no onShowRequest yet: the app is still starting
        Thread { Thread.sleep(1_200); p.onShowRequest { }; p.windowReported(true) }.apply { isDaemon = true; start() }
        assertEquals(Outcome.SHOWN, handOff())
        assertTrue(log.any { "(starting)" in it }, log.toString())
    }

    @Test fun `starting - a window that never appears is replaced after the long wait`() {
        peer()
        val t = System.nanoTime()
        assertEquals(Outcome.TOOK_OVER, handOff())
        assertTrue((System.nanoTime() - t) / 1_000_000 >= timing.startingMs, "waited the starting timeout, not the short one")
    }

    @Test fun `old peer - closes with no reply, the launch exits and says so`() {
        fake { c -> read(c); c.close() }
        assertEquals(Outcome.LEGACY, handOff())
        assertTrue(log.any { "predates" in it }, log.toString())
        assertTrue(sock.exists(), "an old instance is left as it is")
    }

    @Test fun `frozen - accepts and sends nothing, ever, the launch takes over`() {
        val quit = CountDownLatch(1)
        fake { c -> if (read(c) == "quit") quit.countDown() else Thread.sleep(30_000) }
        val t = System.nanoTime()
        assertEquals(Outcome.TOOK_OVER, handOff())
        assertTrue((System.nanoTime() - t) / 1_000_000 < 2_000, "does not wait out the quit window for a peer that never answered")
        assertTrue(quit.await(2, TimeUnit.SECONDS), "it is still asked to quit")
        assertTrue(log.any { "no answer in" in it && "taking over" in it }, log.toString())
        assertFalse(sock.exists())
    }

    @Test fun `an old launch's bare show still brings a new instance's window`() {
        val shown = CountDownLatch(1)
        val p = peer()
        p.onShowRequest { shown.countDown(); p.windowReported(true) }
        SocketChannel.open(StandardProtocolFamily.UNIX).use { c ->
            c.connect(UnixDomainSocketAddress.of(sock.toPath()))
            write(c, "show\n")
        }
        assertTrue(shown.await(2, TimeUnit.SECONDS))
    }

    @Test fun `a request before the window exists runs when the app registers its handler`() {
        val p = peer()
        SocketChannel.open(StandardProtocolFamily.UNIX).use { c ->
            c.connect(UnixDomainSocketAddress.of(sock.toPath()))
            write(c, "show\n")
            Thread.sleep(150)
            var ran = false
            p.onShowRequest { ran = true }
            assertTrue(ran)
        }
    }
}
