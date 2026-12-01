package dev.jellystructure.ravilo.ui.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.io.File

/**
 * R328 (FR-R328-4) — the one place the Mac app loads its Swift library, `libravilo-mac.dylib`, whose C exports
 * (`@_cdecl`) are called through JNA. Absent on Linux, and absent on a Mac when the library was not built
 * (a `gradle run` without Xcode): then [lib] is null, one line says so, and every caller takes its fallback —
 * never a crash. The packaged app finds the library in Compose's resources directory; `-Dravilo.native.lib` points
 * at a specific file.
 *
 * [ABI] is bumped whenever an export changes shape, so a stale library is refused rather than called wrongly.
 */
object MacNative {
    const val ABI = 4
    const val LIBRARY_FILE = "libravilo-mac.dylib"

    @Suppress("FunctionName")
    interface Lib : Library {
        fun ravilo_abi(): Int
        fun ravilo_free(p: Pointer?)

        // ── R328 — the Keychain and the Computer Name ──
        /** The generic password for (service, account), UTF-8; null when there is none. Free with [ravilo_free]. */
        fun ravilo_keychain_get(service: String, account: String): Pointer?
        /** Creates or replaces; 0 on success, else the `OSStatus`. */
        fun ravilo_keychain_set(service: String, account: String, value: String): Int
        /** 0 on success or when there was nothing to delete, else the `OSStatus`. */
        fun ravilo_keychain_delete(service: String, account: String): Int
        fun ravilo_computer_name(): Pointer?

        // ── R329 — the player (Player.swift; see MacPlayer) ──
        fun ravilo_player_create(): Long
        fun ravilo_player_load(h: Long, url: String, mime: String, startMs: Long, audioOnly: Int)
        fun ravilo_player_play(h: Long)
        fun ravilo_player_pause(h: Long)
        fun ravilo_player_seek(h: Long, ms: Long)
        fun ravilo_player_set_rate(h: Long, rate: Float)
        fun ravilo_player_set_volume(h: Long, volume: Float)
        fun ravilo_player_select_audio(h: Long, index: Int)
        /** 309 (FR-309-9) — added with 309; an older library throws `UnsatisfiedLinkError` here (caught by the caller). */
        fun ravilo_player_set_peak_bitrate(h: Long, bps: Double)
        fun ravilo_player_tick(h: Long)
        fun ravilo_player_state(h: Long, out: LongArray, count: Int)
        fun ravilo_player_error(h: Long): Pointer?
        /** DEB-3400 (FR-5) — the failure's `NSError` domain (the first `NSURLErrorDomain` one in its chain, else the outer one) and code. Added without an ABI bump: a library without them throws, and MacPlayer catches. */
        fun ravilo_player_error_domain(h: Long): Pointer?
        fun ravilo_player_error_code(h: Long): Long
        fun ravilo_player_audio_options(h: Long): Pointer?
        fun ravilo_player_debug(h: Long): Pointer?
        fun ravilo_player_copy_frame(h: Long, dst: Pointer?, capacity: Long, dims: IntArray): Int
        fun ravilo_player_release(h: Long)
        fun ravilo_caps_playable(mime: String): Int
        /** R329 (found live 2026-10-09) — `AVPlayer.eligibleForHDRPlayback`; an older library throws (caller catches). */
        fun ravilo_caps_hdr_eligible(): Int

        // ── R329 — Now Playing and the media keys (NowPlaying.swift), display sleep (Power.swift) ──
        fun ravilo_nowplaying_set_handler(cb: RemoteCallback?)
        fun ravilo_nowplaying_set_mode(mode: Int)
        fun ravilo_nowplaying_update(title: String, artist: String, album: String, durationMs: Long, positionMs: Long, rate: Double, playing: Int, video: Int)
        fun ravilo_nowplaying_artwork(bytes: ByteArray?, length: Long)
        fun ravilo_nowplaying_clear()
        fun ravilo_display_keep_awake(on: Int)
        /** DEB-3670 (FR-R330-3d) — a process activity against App Nap while a cast is joined or rejoining; added without an ABI bump, a library without it throws (caller catches). */
        fun ravilo_cast_activity(on: Int)
        // R338 — 1 when the system is in Dark mode. Added without an ABI bump (no existing export changed shape);
        // a library from before it has no such symbol and the call throws, which DesktopAppearance catches.
        fun ravilo_appearance_dark(): Int

        // ── R337 — the window (Window.swift). Added the same way: a library without them throws, and MacWindow catches. ──
        fun ravilo_window_lights(x: Double, y: Double)
        fun ravilo_window_lights_titled(title: String, x: Double, y: Double)
        fun ravilo_window_drag()
        fun ravilo_window_debug(): Pointer?
        /** R383 (FR-R383-3) — 1 when the app is hidden (`open -j`, ⌘H); added without an ABI bump, a library without it throws. */
        fun ravilo_app_hidden(): Int
        /**
         * R383 (FR-R383-6) — fills [out] with this process's footprint (bytes), CPU time (ns) and idle wakeups (cumulative);
         * 0 on success. Added without an ABI bump, a library without it throws.
         */
        fun ravilo_resource_usage(out: LongArray, count: Int): Int

        // ── R342 — the running Dock icon (Dock.swift; see DesktopDock). Added without an ABI bump, like R338's call:
        // a library without them throws, and DesktopDock / DesktopAppearance catch it. ──
        /** The music icon's style as one line (`tinted-dark #4F8EF0 (TintedAutomatic)`); a change key. Free it. */
        fun ravilo_dock_style(): Pointer?
        /** Music mode: the folder of music pictures; films mode: null (the installed icon). 1 when set, 0 when missing. */
        fun ravilo_dock_icon(dir: String?): Int
        /** What was handed to the Dock last, and that image written to [path] as a PNG (the test driver's `dock`). */
        fun ravilo_dock_snapshot(path: String): Pointer?

        // ── R330 — Bonjour (Bonjour.swift; see MacBonjour) ──
        fun ravilo_bonjour_start()
        fun ravilo_bonjour_stop()
        fun ravilo_bonjour_snapshot(): Pointer?

        // ── R386 — Sparkle (Update.swift; see MacUpdater). Added without an ABI bump: a library from before it throws
        // `UnsatisfiedLinkError` and MacUpdater reports the updater unavailable. ──
        fun ravilo_update_start()
        fun ravilo_update_set_auto_download(on: Int)
        /** A background check against [feedUrl]: no Sparkle window. */
        fun ravilo_update_check_background(feedUrl: String)
        /** A user-initiated check: Sparkle's own window takes over (R386 D9). */
        fun ravilo_update_check_window(feedUrl: String)
        /** Installs the downloaded update and relaunches. */
        fun ravilo_update_install()
        /** FR-R386-9 — adds (or retitles) *Check for Updates…* under *About Ravilo*; a choice shows up in the snapshot's `menu=`. */
        fun ravilo_update_menu_item(title: String)
        /** The test driver's `appmenu` — the item's title as the menu shows it, null when it is not there. Free it. */
        fun ravilo_update_menu_title(): Pointer?
        /** The test driver's `appmenu press` — performs the item through AppKit; its title, null when it is not there. Free it. */
        fun ravilo_update_menu_press(): Pointer?
        /** `key=value` lines — see [SparkleSnapshot.parse]. Free it. */
        fun ravilo_update_snapshot(): Pointer?
    }

    /** A media key or Control Center: `command` as NowPlaying.swift numbers them, `value` in seconds. */
    fun interface RemoteCallback : com.sun.jna.Callback {
        fun invoke(command: Int, value: Double)
    }

    /** Why the library is absent, for `--self-test` and the log; null when it loaded. */
    @Volatile var loadError: String? = null
        private set

    val lib: Lib? by lazy { load() }

    /** The library's path, or null where it is not expected (Linux) or not found. */
    fun locate(): File? {
        System.getProperty("ravilo.native.lib")?.trim()?.ifBlank { null }?.let { return File(it).takeIf(File::isFile) }
        val resources = System.getProperty("compose.application.resources.dir")?.ifBlank { null } ?: return null
        return File(resources, LIBRARY_FILE).takeIf(File::isFile)
    }

    private fun load(): Lib? {
        if (!DesktopPaths.isMac) { loadError = "not a Mac"; return null }
        val file = locate() ?: return absent("$LIBRARY_FILE not found")
        val loaded = runCatching {
            Native.load(file.absolutePath, Lib::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8"))
        }.getOrElse { return absent("$LIBRARY_FILE did not load: ${it.message}") }
        val abi = runCatching { loaded.ravilo_abi() }.getOrElse { return absent("$LIBRARY_FILE answered no ABI: ${it.message}") }
        if (abi != ABI) return absent("$LIBRARY_FILE is ABI $abi, this app needs $ABI")
        return loaded
    }

    private fun absent(why: String): Lib? {
        loadError = why
        println("Ravilo: the Mac library is absent ($why) — no playback, tokens in a file")
        return null
    }

    /** R383 (FR-R383-3) — the Mac has the app hidden; false off a Mac, without the library, or with one from before the export. */
    fun appHidden(): Boolean = runCatching { lib?.ravilo_app_hidden() == 1 }.getOrDefault(false)

    /** R383 (FR-R383-6) — `[footprint bytes, CPU ns, idle wakeups]` for this process; null off a Mac, without the library, or with one from before the export. */
    fun resourceUsage(): LongArray? = runCatching {
        val out = LongArray(3)
        out.takeIf { lib?.ravilo_resource_usage(it, it.size) == 0 }
    }.getOrNull()

    /** Reads and frees a string the library allocated. */
    fun take(p: Pointer?): String? {
        if (p == null) return null
        return try { p.getString(0, "UTF-8") } finally { lib?.ravilo_free(p) }
    }
}
