package dev.jellystructure.media

import kotlin.math.roundToInt

/**
 * DEB-10850 (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-15.4) — the collection editor's fill builder: two or three colour stops and an angle,
 * written as the same `linear-gradient(<angle>deg,<colour> <pos>%,…)` string the brand-fill field takes. [parse] reads that string back so the builder opens
 * on what the field already holds; a string it cannot read (a named colour, a radial gradient) gives null and the builder starts from [default].
 */
data class FillStop(val color: String, val pos: Int)

data class CollectionFill(val angle: Int, val stops: List<FillStop>) {
    fun css(): String = "linear-gradient(${angle}deg,${stops.joinToString(",") { "${it.color} ${it.pos}%" }})"

    fun withAngle(a: Int) = copy(angle = a.mod(360))
    fun withStop(i: Int, color: String? = null, pos: Int? = null) =
        copy(stops = stops.mapIndexed { j, s -> if (j == i) FillStop(color ?: s.color, (pos ?: s.pos).coerceIn(0, 100)) else s })
    /** A third stop halfway between the two ends, in the colour of the second. */
    fun withThird() = if (stops.size >= 3) this else copy(stops = listOf(stops[0], FillStop(stops[1].color, 50), stops[1].copy(pos = maxOf(stops[1].pos, 100))))
    fun withoutThird() = if (stops.size <= 2) this else copy(stops = listOf(stops.first(), stops.last()))

    companion object {
        val default = CollectionFill(135, listOf(FillStop("#3b2a78", 0), FillStop("#15102e", 100)))
        private val hex = Regex("#[0-9a-fA-F]{6}")
        private val grad = Regex("^linear-gradient\\(\\s*(-?\\d+(?:\\.\\d+)?)deg\\s*,(.*)\\)$", RegexOption.IGNORE_CASE)
        private val stop = Regex("^\\s*(#[0-9a-fA-F]{6})(?:\\s+(\\d+(?:\\.\\d+)?)%)?\\s*$")

        /** A solid `#rrggbb` becomes a two-stop fill from it to a darker shade of itself; a gradient of two or three `#rrggbb` stops is read as it is. */
        fun parse(text: String?): CollectionFill? {
            val t = text?.trim().orEmpty()
            if (hex.matches(t)) return CollectionFill(135, listOf(FillStop(t.lowercase(), 0), FillStop(darker(t), 100)))
            val m = grad.find(t) ?: return null
            val parts = m.groupValues[2].split(",")
            if (parts.size !in 2..3) return null
            val raw = parts.map { stop.find(it) ?: return null }
            val stops = raw.mapIndexed { i, s ->
                val pos = s.groupValues[2].takeIf { it.isNotEmpty() }?.toDouble()?.roundToInt() ?: (i * 100 / (raw.size - 1))
                FillStop(s.groupValues[1].lowercase(), pos.coerceIn(0, 100))
            }
            return CollectionFill(m.groupValues[1].toDouble().roundToInt().mod(360), stops)
        }

        fun darker(color: String): String {
            val v = color.removePrefix("#").toInt(16)
            fun ch(shift: Int) = (((v shr shift) and 0xFF) * 0.4).roundToInt()
            return "#" + ((ch(16) shl 16) or (ch(8) shl 8) or ch(0)).toString(16).padStart(6, '0')
        }
    }
}

/** FR-15.2: the collection logo's canvas, the tile less the collection's `padding_logo`, at three times. */
object CollectionLogoCanvas {
    const val SCALE = 3
    private const val TILE_W = 224   // ChannelButtonSpec.WIDTH_DP / HEIGHT_DP; checked against them in CollectionFillTest
    private const val TILE_H = 94

    /** Pixels wide and high; a padding that leaves nothing still leaves one dp, so the canvas is never empty. */
    fun size(top: Int, right: Int, bottom: Int, left: Int): Pair<Int, Int> =
        maxOf(1, TILE_W - left - right) * SCALE to maxOf(1, TILE_H - top - bottom) * SCALE
}
