package dev.jellystructure.ravilo.ui.seams

import androidx.compose.ui.graphics.ImageBitmap
import org.jetbrains.compose.resources.decodeToImageBitmap

/**
 * DEB-5849 (FR-4, FR-6) — a preview sheet's JPEG as a bitmap, decoded once per sheet by the platform's own decoder (Android's
 * `BitmapFactory`, Skia on desktop and in the browser: Compose Multiplatform's `decodeToImageBitmap` is that seam). Null on bytes it
 * cannot read. The result is held by [ScrubPreviewSheets], not by the shared image cache: a full sheet is about 23 MB decoded.
 */
fun decodeScrubSheet(bytes: ByteArray): ImageBitmap? = runCatching { bytes.decodeToImageBitmap() }.getOrNull()
