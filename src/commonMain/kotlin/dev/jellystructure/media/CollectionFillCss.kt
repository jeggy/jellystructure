package dev.jellystructure.media

/**
 * Convert a channel brandColor (solid hex or linear-gradient) to a CSS background value at the authored angle, as Ravilo's `ChannelCard` draws it
 * (DEB-11448, the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-15.4). No angle token means 180deg, the CSS default, which is what Ravilo reads too;
 * a `to <side>` token is dropped, as Ravilo drops it.
 */
fun channelFillCss(brandColor: String?): String {
    val t = brandColor?.trim()?.takeIf { it.isNotBlank() }
        ?: return "linear-gradient(135deg,#3b2a78,#15102e)"
    if (t.startsWith("linear-gradient", ignoreCase = true)) {
        val tokens = t.substringAfter('(').substringBeforeLast(')').split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val angle = tokens.firstOrNull { it.endsWith("deg") }?.removeSuffix("deg")?.trim()?.toFloatOrNull() ?: 180f
        val stops = tokens.filter { !it.endsWith("deg") && !it.startsWith("to ", ignoreCase = true) }
        if (stops.isNotEmpty()) return "linear-gradient(${angle}deg,${stops.joinToString(",")})"
    }
    return t // solid hex passes through
}

/** A server refusal as a sentence of its own: capitalised, with one full stop, so a line can carry it mid-message (DEB-11448). */
fun refusalSentence(error: String): String {
    val t = error.trim().trimEnd('.', '!', ' ')
    if (t.isEmpty()) return "The upload failed."
    return t.replaceFirstChar { it.uppercase() } + "."
}
