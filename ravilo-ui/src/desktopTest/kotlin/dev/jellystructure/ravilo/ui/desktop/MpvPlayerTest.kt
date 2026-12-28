package dev.jellystructure.ravilo.ui.desktop

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R335 (FR-R335-11) — the pieces of the Linux engine that need no libmpv. */
class MpvPlayerTest {
    private val trackList = """
        [{"id":1,"type":"video","src-id":0,"codec":"h264","default":true,"selected":true,"image":false},
         {"id":1,"type":"audio","src-id":1,"lang":"eng","codec":"aac","default":true,"demux-channel-count":2,"selected":true},
         {"id":2,"type":"audio","src-id":2,"title":"Kommentar","lang":"dan","codec":"ac3","default":false,"demux-channel-count":6},
         {"id":1,"type":"sub","src-id":3,"lang":"eng","codec":"subrip","default":false,"forced":false},
         {"id":2,"type":"sub","codec":"subrip","lang":"dan","external":true,"external-filename":"/x.srt","forced":true}]
    """.trimIndent()

    @Test
    fun `track-list maps to typed tracks in mpv's order`() {
        val tracks = MpvPlayer.parseTrackList(trackList)
        assertEquals(listOf("video", "audio", "audio", "sub", "sub"), tracks.map { it.type })
        val audio = tracks.filter { it.type == "audio" }.map { it.track }
        assertEquals(listOf(1, 2), audio.map { it.id })
        assertEquals("eng", audio[0].language); assertTrue(audio[0].isDefault); assertEquals(2, audio[0].channels)
        assertEquals("Kommentar", audio[1].title); assertEquals(6, audio[1].channels); assertEquals("ac3", audio[1].codec)
        val subs = tracks.filter { it.type == "sub" }.map { it.track }
        assertFalse(subs[0].external); assertTrue(subs[1].external); assertTrue(subs[1].forced)
        assertNull(subs[0].title)
    }

    @Test
    fun `a broken or empty track-list is no tracks, never an exception`() {
        assertEquals(emptyList(), MpvPlayer.parseTrackList("not json"))
        assertEquals(emptyList(), MpvPlayer.parseTrackList("[]"))
        assertEquals(emptyList(), MpvPlayer.parseTrackList("""[{"type":"audio"}]"""))   // no id
    }

    @Test
    fun `render params are laid out as libmpv reads them`() {
        val a = Mpv.cString("sw")
        val m = Mpv.params(Mpv.RENDER_PARAM_API_TYPE to a, Mpv.RENDER_PARAM_SW_STRIDE to null)
        assertEquals(Mpv.RENDER_PARAM_API_TYPE, m.getInt(0))
        assertEquals(a, m.getPointer(8))
        assertEquals(Mpv.RENDER_PARAM_SW_STRIDE, m.getInt(16))
        assertEquals(Mpv.RENDER_PARAM_INVALID, m.getInt(32))   // the terminator
        assertEquals("sw", a.getString(0))
    }

    @Test
    fun `without libmpv the engine is honestly absent`() {
        if (Mpv.lib != null) return   // a machine with libmpv exercises the bench instead
        val p = MpvPlayer(audioOnly = false)
        assertFalse(p.available)
        p.load("file:///nowhere.mkv")
        assertFalse(p.loaded)
        assertNull(p.takeFrame())
        assertEquals(MacPlayerState.EMPTY, p.state)
        p.release()
    }
    // ── DEB-5764 (FR-R335-12) — libmpv refuses a desktop session's locale, and a player that cannot start says so ──

    /** A session's locale: glibc's built-in `C.UTF-8` is not "C", which is all libmpv's check needs; null where libc has none. */
    private fun asDesktopSession(): String? = listOf("en_US.UTF-8", "de_DE.UTF-8", "C.UTF-8").firstNotNullOfOrNull { l -> Mpv.setNumericLocale(l)?.takeIf { it != "C" } }

    @Test
    fun `the numeric locale is C before libmpv is made, whatever the session set`() {
        if (DesktopPaths.isMac) return
        val before = Mpv.numericLocale() ?: return
        try {
            asDesktopSession() ?: return   // a libc with no such locale installed: nothing to undo
            assertNotEquals("C", Mpv.numericLocale())
            assertEquals("C", Mpv.useCNumericLocale())
            assertEquals("C", Mpv.numericLocale())
        } finally { Mpv.setNumericLocale(before) }
    }

    @Test
    fun `with libmpv present a desktop session's locale still gets a player`() {
        if (DesktopPaths.isMac || Mpv.lib == null) return   // the integration where libmpv exists (the lab, a Linux desktop); elsewhere it skips
        val before = Mpv.numericLocale() ?: return
        val p = MpvPlayer(audioOnly = true)
        try {
            asDesktopSession() ?: return
            p.load("file:///nowhere.mp3")
            assertTrue(p.loaded)
            assertFalse(p.error()?.contains("mpv_create") == true, "mpv_create must not fail under the session's locale: ${p.error()}")
        } finally { p.release(); Mpv.setNumericLocale(before) }
    }

    /** A libmpv whose every call answers nothing: `mpv_create` is NULL, as it is under a locale it refuses. */
    private fun libmpvThatCannotCreate(): MpvLib = Proxy.newProxyInstance(MpvLib::class.java.classLoader, arrayOf(MpvLib::class.java)) { _, m, _ ->
        when (m.returnType) {
            java.lang.Long.TYPE -> 0L
            Integer.TYPE -> 0
            java.lang.Double.TYPE -> 0.0
            java.lang.Boolean.TYPE -> false
            else -> null
        }
    } as MpvLib

    @Test
    fun `a player that cannot be made is a failed item with a line in the log, never silence`() {
        val log = ByteArrayOutputStream()
        val out = System.out
        System.setOut(PrintStream(log, true))
        try {
            val p = MpvPlayer(audioOnly = true, lib = libmpvThatCannotCreate())
            p.load("https://example.invalid/song.mp3")
            assertTrue(p.loaded, "the caller's monitor keeps reading until it sees the failure")
            assertTrue(p.state.failed)
            assertTrue(p.error()?.contains("mpv_create failed") == true, p.error())
            assertFalse(p.networkFailure(), "not the network: the song is not retried as one")
            val line = log.toString().lines().single { it.isNotBlank() }
            assertTrue("mpv: could not start the player (mpv_create failed" in line && "song" in line, line)
            p.release()
            assertFalse(p.loaded)
        } finally { System.setOut(out) }
    }

    /** DEB-11308 (FR-R335-13) — a libmpv that makes a handle, records every option, and refuses to initialise. */
    private fun recordingLibmpv(options: MutableList<Pair<String, String>>): MpvLib = Proxy.newProxyInstance(MpvLib::class.java.classLoader, arrayOf(MpvLib::class.java)) { _, m, args ->
        when (m.name) {
            "mpv_create" -> com.sun.jna.Pointer(1)
            "mpv_set_option_string" -> { options += (args[1] as String) to (args[2] as String); 0 }
            "mpv_initialize" -> -1
            else -> when (m.returnType) {
                java.lang.Long.TYPE -> 0L
                Integer.TYPE -> 0
                java.lang.Double.TYPE -> 0.0
                java.lang.Boolean.TYPE -> false
                else -> null
            }
        }
    } as MpvLib

    @Test
    fun `a film and a song both fall back to the null audio output when no sound device opens`() {
        for (audioOnly in listOf(false, true)) {
            val options = mutableListOf<Pair<String, String>>()
            val p = MpvPlayer(audioOnly = audioOnly, lib = recordingLibmpv(options))
            p.load("https://example.invalid/x")
            p.release()
            assertTrue("audio-fallback-to-null" to "yes" in options, "audioOnly=$audioOnly: $options")
        }
    }

    /**
     * DEB-11349 — a libmpv that counts the property reads in flight and notes how many there were when the handle was destroyed
     * (the real one aborts with `queue_dtor: Assertion '!queue->lock_requests' failed`), and any call that comes after.
     */
    private class WatchedLibmpv {
        val inFlight = java.util.concurrent.atomic.AtomicInteger()
        @Volatile var inFlightAtDestroy = -1
        @Volatile var destroyed = false
        val callsAfterDestroy = java.util.concurrent.atomic.AtomicInteger()
        val reading = java.util.concurrent.CountDownLatch(1)
        private val event = com.sun.jna.Memory(64).also { it.clear() }

        val lib: MpvLib = Proxy.newProxyInstance(MpvLib::class.java.classLoader, arrayOf(MpvLib::class.java)) { _, m, args ->
            if (destroyed && m.name != "mpv_wakeup") callsAfterDestroy.incrementAndGet()
            when (m.name) {
                "mpv_create" -> com.sun.jna.Pointer(1)
                "mpv_wait_event" -> { Thread.sleep(20); event }
                "mpv_get_property", "mpv_get_property_string" -> {
                    inFlight.incrementAndGet(); reading.countDown()
                    try { Thread.sleep(5) } finally { inFlight.decrementAndGet() }
                    if (m.returnType == Integer.TYPE) -1 else null
                }
                "mpv_terminate_destroy" -> { inFlightAtDestroy = inFlight.get(); destroyed = true; null }
                else -> when (m.returnType) {
                    java.lang.Long.TYPE -> 0L
                    Integer.TYPE -> 0
                    java.lang.Double.TYPE -> 0.0
                    java.lang.Boolean.TYPE -> false
                    else -> null
                }
            }
        } as MpvLib
    }

    @Test
    fun `leaving the player waits for a store poll on another thread and never reads a destroyed handle`() {
        val watched = WatchedLibmpv()
        val p = MpvPlayer(audioOnly = true, lib = watched.lib)
        p.load("https://example.invalid/song.mp3")
        val polling = java.util.concurrent.atomic.AtomicBoolean(true)
        val poll = Thread {
            while (polling.get()) { p.state; p.audioTracks(); p.demuxedBytes(); Thread.sleep(1) }
        }.apply { isDaemon = true; start() }
        try {
            assertTrue(watched.reading.await(5, java.util.concurrent.TimeUnit.SECONDS), "the poll reached libmpv")
            p.release()
            assertTrue(watched.destroyed)
            assertEquals(0, watched.inFlightAtDestroy, "a property read was still in flight when the handle was destroyed")
            Thread.sleep(200)   // the poll keeps going after the release: a null handle is its answer, never a call
            assertEquals(0, watched.callsAfterDestroy.get(), "libmpv was called after its handle was destroyed")
            assertEquals(MacPlayerState.EMPTY, p.state)
        } finally { polling.set(false); poll.join(2_000) }
    }
}
