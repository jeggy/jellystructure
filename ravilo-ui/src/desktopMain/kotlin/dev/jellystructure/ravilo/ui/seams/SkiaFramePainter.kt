package dev.jellystructure.ravilo.ui.seams

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect

/**
 * DEB-10156 (restores FR-R335-3, FR-R329-1) — draws the engine's frame as it is: a Skia image over the ring's memory.
 * `Image.toComposeImageBitmap()` would copy it into a fresh native bitmap of the picture's size on every frame, which only
 * the garbage collector frees. The engine owns the image and closes it a few frames on; a frame that is already closed
 * draws nothing.
 */
internal class SkiaFramePainter(private val image: org.jetbrains.skia.Image) : Painter() {
    private val w = image.width
    private val h = image.height
    override val intrinsicSize: Size = Size(w.toFloat(), h.toFloat())

    override fun DrawScope.onDraw() {
        if (image.isClosed) return
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawImageRect(
                image, Rect.makeWH(w.toFloat(), h.toFloat()), Rect.makeWH(size.width, size.height),
                FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE), null, true,
            )
        }
    }
}
