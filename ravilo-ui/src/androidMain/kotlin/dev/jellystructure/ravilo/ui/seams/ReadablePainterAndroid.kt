package dev.jellystructure.ravilo.ui.seams

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import coil3.BitmapImage
import coil3.Image

actual fun readablePainter(image: Image, painter: Painter): Painter {
    val bitmap = (image as? BitmapImage)?.bitmap ?: return painter
    if (bitmap.config != Bitmap.Config.HARDWARE) return painter
    // Null when the copy is refused (out of memory, a recycled bitmap): the read then comes back empty, as it did before.
    val copy = runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return painter
    return BitmapPainter(copy.asImageBitmap())
}
