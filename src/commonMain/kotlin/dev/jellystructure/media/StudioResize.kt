package dev.jellystructure.media

/**
 * DEB-11283 — whether the artwork studio redraws on a window `resize`
 * (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-6.7). A phone's soft keyboard fires `resize` with the
 * width unchanged; redrawing then replaces the text box being typed in, so focus and the keyboard are lost.
 */
object StudioResize {
    fun shouldRedraw(fieldFocused: Boolean, lastWidth: Int, width: Int): Boolean = !fieldFocused || width != lastWidth
}
