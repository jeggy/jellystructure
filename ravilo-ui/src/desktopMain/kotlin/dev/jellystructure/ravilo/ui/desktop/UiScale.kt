package dev.jellystructure.ravilo.ui.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * R333 (FR-R333-8, DEB-8302) — the one scale a Linux window is drawn at.
 *
 * The scale is chosen once, at start-up, from the first of these that is set and valid: the user's own
 * `sun.java2d.uiScale` (used as given), `GDK_SCALE` (a whole number ≥ 1), `Xft.dpi` ÷ 96 (1.0–4.0), else 1.0. The Mac
 * is not asked: AppKit gives AWT the Retina scale itself.
 *
 * **Why Compose's density and not the JDK's `sun.java2d.uiScale`.** The X11 toolkit of stock OpenJDK 21 (the Flatpak's)
 * truncates that property to a whole number: 1.7 and 1.25 both gave 1.0 under Xvfb (DEB-8302), so 163 dpi would not
 * draw at 1.70. So the JDK is pinned at 1 — which also stops its own `GDK_SCALE` / `Xft.dpi` reading from applying on
 * top of ours — and the scale is applied here: [Scaled] gives a window's content `density × scale`, and the window's
 * own size, in AWT units (device pixels, with the JDK at 1), is the logical size times [scale] ([units], [window]).
 */
object UiScale {
    /** The chosen scale; 1.0 until [applyAtStartup] has run, and for ever on the Mac. */
    @Volatile var scale: Double = 1.0
        private set

    /** Where [scale] came from, for the start-up line. */
    @Volatile var source: String = "default"
        private set

    class Choice(val scale: Double, val source: String)

    /**
     * The choice as a pure function of the three sources. [xftDpi] is asked only when the two above it say nothing, so
     * a session with an override never opens an X connection. Empty, zero, negative and malformed values fall through.
     */
    fun choose(override: String?, gdkScale: String?, xftDpi: () -> String?): Choice {
        override.positive()?.let { return Choice(it, "sun.java2d.uiScale") }
        gdkScale?.trim()?.toIntOrNull()?.takeIf { it >= 1 }?.let { return Choice(it.toDouble(), "GDK_SCALE") }
        xftDpi().positive()?.let { return Choice((it / 96.0).coerceIn(1.0, 4.0), "Xft.dpi") }
        return Choice(1.0, "default")
    }

    private fun String?.positive(): Double? = this?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    /**
     * Before AWT loads (a `GraphicsEnvironment` call is the first thing that would start it). Linux only; any failure
     * to read the X server leaves the scale at 1.0, which is what the app did before.
     */
    fun applyAtStartup() {
        if (!System.getProperty("os.name").orEmpty().lowercase().startsWith("linux")) return
        val choice = runCatching {
            choose(System.getProperty("sun.java2d.uiScale"), System.getenv("GDK_SCALE")) { X11Scale.xftDpi() }
        }.getOrDefault(Choice(1.0, "default"))
        scale = choice.scale
        source = choice.source
        // The JDK stays at 1 whatever it would have detected: two sources are never multiplied.
        System.setProperty("sun.java2d.uiScale", "1")
    }

    /** A logical length in AWT units — what a window's width or height is, at [scale]. */
    fun units(logical: Float): Float = (logical * scale).toFloat()

    fun window(logical: Dp): Dp = units(logical.value).dp

    fun window(logical: DpSize): DpSize = DpSize(window(logical.width), window(logical.height))

    /** The content of a window drawn at [scale]: one density for the whole of it. */
    @Composable
    fun Scaled(content: @Composable () -> Unit) {
        if (scale == 1.0) { content(); return }
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density * scale.toFloat(), base.fontScale), content = content)
    }
}
