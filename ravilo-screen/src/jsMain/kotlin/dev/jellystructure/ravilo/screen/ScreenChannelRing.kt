package dev.jellystructure.ravilo.screen

/**
 * DEB-11936 (DEB-11932, FR-14, Samsung bullet) — which shade a Home channel card's focus line is drawn in. The card keeps its brand fill in focus and takes the tiles' `::after`
 * line; on a light fill that line is aurora's `ringDeep` (`.ring-deep`, `#6b5cff`). The fill is known from `brandColor` before the card can take focus, so the choice is made once
 * when the rail is built, with [ScreenPictureEdge.deep]'s rule on the fill's mean relative luminance: the mean over a gradient's stops, and no read of the logo or a canvas.
 * A card with no (or an unparseable) `brandColor` is `screen.css`'s dark `#202431` and keeps `#8e82ff`.
 */
internal object ScreenChannelRing {
    private const val CARD = 0x202431

    /** Whether the card whose inline fill is [brandColor] takes `.ring-deep`. */
    fun deep(brandColor: String?): Boolean = ScreenPictureEdge.deep(luminance(brandColor))

    /** The mean relative luminance of [brandColor]'s stops (a solid hex is its own one stop), each laid over the card's own `#202431` by its alpha; null when nothing parses. */
    fun luminance(brandColor: String?): Double? {
        val text = brandColor?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val tokens = if (text.startsWith("linear-gradient(", ignoreCase = true)) {
            text.substringAfter('(').substringBeforeLast(')').split(',').map { it.trim() }
        } else listOf(text)
        val stops = tokens.mapNotNull { stop(it) }
        return if (stops.isEmpty()) null else stops.sum() / stops.size
    }

    /** One stop (`#rgb`, `#rrggbb`, `#rrggbbaa`, each with an optional trailing position) to its luminance over the card; null for the angle token or anything unparseable. */
    private fun stop(token: String): Double? {
        val hex = token.split(' ', '\t').firstOrNull { it.isNotEmpty() }?.takeIf { it.startsWith("#") }?.substring(1) ?: return null
        val full = when (hex.length) {
            3 -> hex.map { "$it$it" }.joinToString("")
            6, 8 -> hex
            else -> return null
        }
        val rgb = full.substring(0, 6).toIntOrNull(16) ?: return null
        val alpha = if (full.length == 8) (full.substring(6).toIntOrNull(16) ?: return null) / 255.0 else 1.0
        fun mix(shift: Int) = (((rgb shr shift) and 0xFF) * alpha + ((CARD shr shift) and 0xFF) * (1 - alpha)).toInt()
        return ScreenPictureEdge.luminance(mix(16), mix(8), mix(0))
    }
}
