package dev.jellystructure.ravilo.ui.seams

import androidx.compose.ui.graphics.painter.Painter
import coil3.Image

/**
 * DEB-11986 (DEB-11324, FR-7 and FR-5) — the painter a picture's own pixels are read from. [PictureBand] and [LogoInk][dev.jellystructure.ravilo.ui.components.LogoInk]
 * draw a painter into a software bitmap and read it back; on Android Coil's default bitmap is hardware-backed, which a software canvas refuses, so the read came back
 * empty and every picture kept `focusRing` on white artwork. Where [image] is such a bitmap this answers a painter over a software copy of it, and
 * otherwise it answers [painter] itself. Only the reads use it; what the tile draws is untouched.
 */
expect fun readablePainter(image: Image, painter: Painter): Painter
