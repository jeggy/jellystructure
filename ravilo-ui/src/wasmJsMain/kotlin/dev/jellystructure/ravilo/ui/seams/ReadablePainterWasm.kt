package dev.jellystructure.ravilo.ui.seams

import androidx.compose.ui.graphics.painter.Painter
import coil3.Image

/** Skia's bitmaps are readable as they are (DEB-11986). */
actual fun readablePainter(image: Image, painter: Painter): Painter = painter
