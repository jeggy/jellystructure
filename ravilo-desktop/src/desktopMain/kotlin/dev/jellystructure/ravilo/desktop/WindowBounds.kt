package dev.jellystructure.ravilo.desktop

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.WindowPosition
import dev.jellystructure.ravilo.ui.desktop.PrefsFile
import dev.jellystructure.ravilo.ui.desktop.UiScale
import java.awt.GraphicsConfiguration
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit

/**
 * FR-R328-5 — the window opens where it was left, at the size it was left. A position that is no longer on any
 * display (a monitor was unplugged) opens centred instead; a full-screen or minimised window saves nothing.
 *
 * FR-R333-8 — sizes and positions are kept **logical** (what the window is at a scale of 1), and the window gets them
 * times [UiScale.scale] in AWT units. Whichever size it opens at is shrunk to fit the work area of its screen
 * ([fit]): a window left maximised at 1.0 would otherwise open larger than the screen once the desktop is at 1.7.
 */
internal object WindowBounds {
    private val file by lazy { PrefsFile("ravilo_window") }
    private val DEFAULT_SIZE = DpSize(1280.dp, 800.dp)

    private const val MIN_W = 360f   // R337 FR-R337-11 — the minimum is 360 × 600
    private const val MIN_H = 600f

    /** The window's [position] and [size] in AWT units, i.e. already times the scale. */
    class Bounds(val position: WindowPosition, val size: DpSize)

    /**
     * FR-R333-8 — [wantedW] × [wantedH] shrunk to a [workW] × [workH] work area (all logical), and never below the
     * 360 × 600 minimum, which holds even on a work area smaller than it.
     */
    fun fit(wantedW: Float, wantedH: Float, workW: Float, workH: Float): Pair<Float, Float> =
        minOf(wantedW, workW).coerceAtLeast(MIN_W) to minOf(wantedH, workH).coerceAtLeast(MIN_H)

    fun load(): Bounds {
        val x = file.get("x")?.toFloatOrNull()
        val y = file.get("y")?.toFloatOrNull()
        val w = file.get("w")?.toFloatOrNull()?.coerceAtLeast(MIN_W)
        val h = file.get("h")?.toFloatOrNull()?.coerceAtLeast(MIN_H)
        val wanted = if (w != null && h != null) DpSize(w.dp, h.dp) else DEFAULT_SIZE
        val s = UiScale.scale.toFloat()
        val onDisplay = x != null && y != null && onSomeDisplay((x * s).toInt(), (y * s).toInt())
        val work = workArea(if (onDisplay) (x * s).toInt() else null, if (onDisplay) (y * s).toInt() else null)
        val (fw, fh) = if (work != null) fit(wanted.width.value, wanted.height.value, work.width / s, work.height / s)
            else wanted.width.value to wanted.height.value
        val size = UiScale.window(DpSize(fw.dp, fh.dp))
        val position = when {
            onDisplay -> WindowPosition(UiScale.window(x.dp), UiScale.window(y.dp))
            // A session with no display yet (a remote desktop nobody is connected to — seen in GNOME's remote login,
            // 2026-09-30): centred on a 0 × 0 screen the window sat at −640, −376, its header off the display that
            // appeared later. Near the origin it is on that display when it comes.
            !anyDisplay() -> WindowPosition(48.dp, 48.dp)
            else -> WindowPosition(Alignment.Center)
        }
        return Bounds(position, size)
    }

    fun save(position: WindowPosition, size: DpSize) {
        if (!position.isSpecified || !size.isSpecified) return
        val s = UiScale.scale.toFloat()
        file.put("x", (position.x.value / s).toString())
        file.put("y", (position.y.value / s).toString())
        file.put("w", (size.width.value / s).toString())
        file.put("h", (size.height.value / s).toString())
    }

    /**
     * The work area (the screen less panels and docks) of the display holding ([x], [y]), or of the default one, in AWT
     * units; null when AWT cannot say (no display yet).
     */
    private fun workArea(x: Int?, y: Int?): Rectangle? = runCatching {
        val env = GraphicsEnvironment.getLocalGraphicsEnvironment()
        val configs: List<GraphicsConfiguration> = env.screenDevices.map { it.defaultConfiguration }
        val gc = (if (x != null && y != null) configs.firstOrNull { it.bounds.contains(x, y) } else null)
            ?: env.defaultScreenDevice.defaultConfiguration
        val b = gc.bounds
        val i = Toolkit.getDefaultToolkit().getScreenInsets(gc)
        Rectangle(b.x + i.left, b.y + i.top, b.width - i.left - i.right, b.height - i.top - i.bottom).takeUnless { it.isEmpty }
    }.getOrNull()

    private fun anyDisplay(): Boolean = runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { !it.defaultConfiguration.bounds.isEmpty }
    }.getOrDefault(true)

    /** The title bar's top-left 100 × 30 must be on a display, or the window could not be dragged back. */
    private fun onSomeDisplay(x: Int, y: Int): Boolean = runCatching {
        val grip = Rectangle(x, y, 100, 30)
        GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { it.defaultConfiguration.bounds.intersects(grip) }
    }.getOrDefault(false)
}
