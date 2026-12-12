package dev.jellystructure.ravilo.ui.desktop

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference

/**
 * R333 (FR-R333-8, DEB-8302) — `Xft.dpi` from the X server, read through `libX11` and JNA (which the app already
 * carries for mpv and the portals; no new artefact for the Flatpak's offline sources, no `finish-args` permission:
 * AWT already holds the X socket).
 *
 * Two places, in this order: the root window's `RESOURCE_MANAGER` (what `xrdb -query` prints), then the XSETTINGS
 * manager's `Xft/DPI`. GNOME writes the second, and Plasma on X11 the first. Best-effort: no display, no `libX11` or no
 * answer ⇒ null, and the scale stays 1.0.
 */
object X11Scale {
    /** Xlib's default error handler ends the process; this one says "handled" and is held so it is not collected. */
    private interface ErrorHandler : Callback { fun invoke(display: Pointer?, event: Pointer?): Int }
    private val ignoreErrors = object : ErrorHandler { override fun invoke(display: Pointer?, event: Pointer?): Int = 0 }

    @Suppress("FunctionName")
    private interface Xlib : Library {
        fun XSetErrorHandler(handler: ErrorHandler?): Pointer?
        fun XSync(display: Pointer, discard: Int): Int
        fun XOpenDisplay(name: String?): Pointer?
        fun XCloseDisplay(display: Pointer): Int
        fun XResourceManagerString(display: Pointer): String?
        fun XDefaultRootWindow(display: Pointer): NativeLong
        fun XInternAtom(display: Pointer, name: String, onlyIfExists: Int): NativeLong
        fun XGetSelectionOwner(display: Pointer, selection: NativeLong): NativeLong
        fun XGetWindowProperty(
            display: Pointer, window: NativeLong, property: NativeLong, offset: NativeLong, length: NativeLong, delete: Int,
            requestType: NativeLong, actualType: NativeLongByReference, actualFormat: IntByReference,
            items: NativeLongByReference, bytesAfter: NativeLongByReference, data: PointerByReference,
        ): Int
        fun XFree(data: Pointer?): Int
    }

    private fun load(): Xlib? = listOf("X11", "libX11.so.6").firstNotNullOfOrNull { runCatching { Native.load(it, Xlib::class.java) }.getOrNull() }

    /** `Xft.dpi` as the text the server holds, or null. */
    fun xftDpi(): String? {
        if (System.getenv("DISPLAY").isNullOrBlank()) return null
        val x = load() ?: return null
        val display = x.XOpenDisplay(null) ?: return null
        // A reply to a request on a window that has just gone is an X error, which would end the app: ignored here.
        x.XSetErrorHandler(ignoreErrors)
        try {
            x.XResourceManagerString(display)?.let { xrmDpi(it) }?.let { return it }
            return xsettingsDpi(x, display)?.let { dpiText(it) }
        } finally {
            x.XSync(display, 0)
            x.XSetErrorHandler(null)
            x.XCloseDisplay(display)
        }
    }

    private fun xsettingsDpi(x: Xlib, display: Pointer): ByteArray? {
        // `onlyIfExists = 0`: an absent atom comes back as 0 (None), and a request with None is a BadAtom.
        val selection = x.XInternAtom(display, "_XSETTINGS_S0", 0)
        val settings = x.XInternAtom(display, "_XSETTINGS_SETTINGS", 0)
        if (selection.toLong() == 0L || settings.toLong() == 0L) return null
        val owner = x.XGetSelectionOwner(display, selection)
        if (owner.toLong() == 0L) return null
        val type = NativeLongByReference(); val format = IntByReference()
        val items = NativeLongByReference(); val after = NativeLongByReference(); val data = PointerByReference()
        val ok = x.XGetWindowProperty(
            display, owner, settings, NativeLong(0), NativeLong(16384), 0,
            NativeLong(0), type, format, items, after, data,
        )
        val p = data.value
        try {
            if (ok != 0 || p == null || format.value != 8) return null
            return p.getByteArray(0, items.value.toInt())
        } finally {
            if (p != null) x.XFree(p)
        }
    }

    private fun dpiText(bytes: ByteArray): String? = xsettingsXftDpi(bytes)?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }

    /** The value of `Xft.dpi` in an `xrdb` database text (`Xft.dpi:\t163`), or null. */
    fun xrmDpi(text: String): String? =
        text.lineSequence().mapNotNull { line ->
            val i = line.indexOf(':')
            if (i < 0 || line.substring(0, i).trim() != "Xft.dpi") null else line.substring(i + 1).trim()
        }.lastOrNull()

    /**
     * `Xft/DPI` from an XSETTINGS property (the freedesktop XSETTINGS 0.5 wire format), in dpi — the property carries it
     * ×1024 — or null when the setting is absent or the data is not well-formed.
     */
    fun xsettingsXftDpi(b: ByteArray): Double? {
        if (b.size < 12) return null
        val msb = b[0].toInt() == 1
        fun u16(at: Int): Int = if (msb) ((b[at].toInt() and 255) shl 8) or (b[at + 1].toInt() and 255) else ((b[at + 1].toInt() and 255) shl 8) or (b[at].toInt() and 255)
        fun i32(at: Int): Long {
            val v = if (msb) (u16(at).toLong() shl 16) or u16(at + 2).toLong() else (u16(at + 2).toLong() shl 16) or u16(at).toLong()
            return v.toInt().toLong()
        }
        fun pad(n: Int) = (n + 3) and 3.inv()
        val count = i32(8)
        var at = 12
        for (n in 0 until count) {
            if (at + 4 > b.size) return null
            val type = b[at].toInt()
            val nameLen = u16(at + 2)
            at += 4
            if (at + pad(nameLen) + 4 > b.size) return null
            val name = String(b, at, nameLen, Charsets.UTF_8)
            at += pad(nameLen) + 4   // …the name, then the setting's last-change serial
            when (type) {
                0 -> { if (at + 4 > b.size) return null; if (name == "Xft/DPI") return i32(at) / 1024.0; at += 4 }
                1 -> { if (at + 4 > b.size) return null; at += 4 + pad(i32(at).toInt().coerceAtLeast(0)) }
                2 -> at += 8
                else -> return null
            }
        }
        return null
    }
}
