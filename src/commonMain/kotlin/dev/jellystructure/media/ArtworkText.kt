package dev.jellystructure.media

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * DEB-10848 — the studio's text layers, as pure data and maths (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-4, FR-11):
 * a layer's model, the wrapping that keeps it inside the safe margin (FR-4.5), the snapping (FR-4.3), the undo history (FR-4.4), the missing-glyph
 * check (FR-4.2) and a style's template (FR-11.2). The canvas that draws a layer lives in the admin frontend and only moves pixels.
 * Positions and sizes are shares of the picture, so a layer survives a different output size, and a style is the same on a poster and a season poster.
 */

enum class PosterFont(val key: String, val family: String, val weight: Int, val label: String) {
    SPACE_GROTESK("space-grotesk", "Space Grotesk", 700, "Space Grotesk"),
    BEBAS_NEUE("bebas-neue", "Bebas Neue", 400, "Bebas Neue"),
    ARCHIVO_BLACK("archivo-black", "Archivo Black", 400, "Archivo Black"),
    PLAYFAIR("playfair-display", "Playfair Display", 700, "Playfair Display"),
    CAVEAT("caveat", "Caveat", 700, "Caveat");

    companion object { fun of(key: String): PosterFont = entries.firstOrNull { it.key == key } ?: SPACE_GROTESK }
}

enum class EdgeKind(val key: String, val label: String) {
    NONE("none", "None"), SHADOW("shadow", "Shadow"), OUTLINE("outline", "Outline"), GLOW("glow", "Glow");

    companion object { fun of(key: String): EdgeKind = entries.firstOrNull { it.key == key } ?: NONE }
}

enum class TextAlign(val key: String, val label: String) {
    LEFT("left", "Left"), CENTER("center", "Centre"), RIGHT("right", "Right");

    companion object { fun of(key: String): TextAlign = entries.firstOrNull { it.key == key } ?: CENTER }
}

/** A solid colour (`b` and `angle` unused), or a gradient from `a` to `b` at `angle` degrees. Colours are `0xRRGGBB`. */
@Serializable
data class TextFill(val gradient: Boolean = false, val a: Int = 0xFFFFFF, val b: Int = 0xFFFFFF, val angle: Int = 90) {
    /** FR-10.2: a gradient counts at its worse stop. */
    fun stops(): List<Int> = if (gradient) listOf(a, b) else listOf(a)
}

/** Strength is 0..100 (the panel's one control); the colour is the edge's. */
@Serializable
data class TextEdge(val kind: String = EdgeKind.NONE.key, val color: Int = 0x000000, val strength: Int = DEFAULT_STRENGTH) {
    val edge: EdgeKind get() = EdgeKind.of(kind)
    companion object { const val DEFAULT_STRENGTH = 50 }
}

/** `x` is the anchor: the centre for centred text, the left edge for left, the right edge for right. `y` is the top of the box. */
@Serializable
data class TextLayer(
    val text: String,
    val font: String = PosterFont.SPACE_GROTESK.key,
    val size: Double = 0.09,
    val align: String = TextAlign.CENTER.key,
    val spacing: Double = 0.0,
    val lineHeight: Double = 1.1,
    val fill: TextFill = TextFill(),
    val edge: TextEdge = TextEdge(),
    val x: Double = 0.5,
    val y: Double = 0.8,
) {
    val poster: PosterFont get() = PosterFont.of(font)
    val alignment: TextAlign get() = TextAlign.of(align)
}

/** A style (FR-11.1): the look and the place, with a template in place of the text. The server reads `template` only and stores the rest as given. */
@Serializable
data class StyleSpec(
    val template: String = "{title}",
    val font: String = PosterFont.SPACE_GROTESK.key,
    val size: Double = 0.09,
    val align: String = TextAlign.CENTER.key,
    val spacing: Double = 0.0,
    val lineHeight: Double = 1.1,
    val fill: TextFill = TextFill(),
    val edge: TextEdge = TextEdge(),
    val x: Double = 0.5,
    val y: Double = 0.8,
)

/** A laid-out layer, in canvas pixels: the lines as they wrap, the font size after any shrink, and the box. */
data class TextLayout(
    val lines: List<String>,
    val fontPx: Double,
    val lineStep: Double,
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
    val shrunk: Boolean,
    val lineWidths: List<Double>,
)

enum class SnapGuide { CENTRE, LEFT, RIGHT, TOP, BOTTOM }

data class Snapped(val dx: Double, val dy: Double, val guides: List<SnapGuide>)

object ArtworkText {
    /** The picture's safe margin, on every edge (FR-4.3). */
    const val MARGIN = 0.05

    /** How near a layer's edge or centre has to come before it snaps, as a share of the picture. */
    const val SNAP = 0.015

    const val MIN_SIZE = 0.02
    const val MAX_SIZE = 0.4
    const val MIN_SPACING = -0.05
    const val MAX_SPACING = 0.40

    /** FR-4.1: a new layer's text is the item's title, as stored, verbatim. */
    fun newLayer(title: String, y: Double = 0.8): TextLayer = TextLayer(text = title, y = y)

    /** What the round's files share (FR-4.2): Latin-1, Latin Extended-A, and the typographic punctuation the round kept. */
    private fun inRound(c: Char): Boolean = c.code in 0x20..0x7E || c.code in 0xA0..0x17F ||
        c.code in 0x2013..0x2014 || c.code in 0x2018..0x201A || c.code in 0x201C..0x201E || c.code == 0x2026 || c.code == 0x20AC

    /** The few code points of [inRound] a shipped file lacks, read from each font's cmap (DEB-11137). A new file or a re-subset updates this list. */
    private fun lacks(font: PosterFont): Set<Int> = when (font) {
        PosterFont.SPACE_GROTESK -> emptySet()
        PosterFont.BEBAS_NEUE, PosterFont.CAVEAT -> setOf(0x17F, 0x201E)
        PosterFont.ARCHIVO_BLACK -> setOf(0x201E)
        PosterFont.PLAYFAIR -> setOf(0xB5, 0x201E)
    }

    private fun covered(font: PosterFont, c: Char): Boolean = inRound(c) && c.code !in lacks(font)

    /** The characters of [text] that [font] cannot draw, in order of first appearance. A newline is a break, not a glyph. */
    fun missingGlyphs(font: PosterFont, text: String): List<Char> = text.filter { it != '\n' && it != '\r' && !covered(font, it) }.toList().distinct()

    /** [measure] gives the width of one line at the given font size, in pixels. */
    fun layout(layer: TextLayer, canvasW: Double, canvasH: Double, measure: (String, Double) -> Double): TextLayout {
        val maxW = canvasW * (1 - 2 * MARGIN)
        var px = layer.size * canvasH
        var shrunk = false
        var lines = wrapLines(layer.text, maxW) { measure(it, px) }
        // A single word that is still wider than the margin shrinks the whole layer until it fits (FR-4.5).
        val widestWord = layer.text.split(Regex("\\s+")).filter { it.isNotEmpty() }.maxOfOrNull { measure(it, px) } ?: 0.0
        if (widestWord > maxW && widestWord > 0) {
            px *= maxW / widestWord
            shrunk = true
            lines = wrapLines(layer.text, maxW) { measure(it, px) }
        }
        val widths = lines.map { measure(it, px) }
        val w = widths.maxOrNull() ?: 0.0
        val step = px * layer.lineHeight
        val h = if (lines.isEmpty()) 0.0 else px + step * (lines.size - 1)
        val ax = layer.x * canvasW
        val left = when (layer.alignment) { TextAlign.LEFT -> ax; TextAlign.CENTER -> ax - w / 2; TextAlign.RIGHT -> ax - w }
        return TextLayout(lines, px, step, left, layer.y * canvasH, w, h, shrunk, widths)
    }

    /** Breaks at words only; a line already within [maxW] is kept as typed. Explicit newlines stay. */
    fun wrapLines(text: String, maxW: Double, width: (String) -> Double): List<String> {
        val out = mutableListOf<String>()
        for (para in text.split('\n')) {
            if (para.isEmpty() || width(para) <= maxW) { out.add(para); continue }
            var cur = ""
            for (word in para.split(' ').filter { it.isNotEmpty() }) {
                val next = if (cur.isEmpty()) word else "$cur $word"
                if (cur.isNotEmpty() && width(next) > maxW) { out.add(cur); cur = word } else cur = next
            }
            if (cur.isNotEmpty()) out.add(cur)
        }
        return out
    }

    /**
     * FR-4.3: the offset that snaps a laid-out box to the horizontal centre and to the safe margin, if within [SNAP]. The box is given as shares of the
     * picture. Each axis snaps to the nearest candidate, and the guide for it is returned so the stage can show it while it holds.
     */
    fun snap(left: Double, top: Double, width: Double, height: Double): Snapped {
        var dx = 0.0; var dy = 0.0
        val guides = mutableListOf<SnapGuide>()
        val xs = listOf(SnapGuide.CENTRE to (0.5 - (left + width / 2)), SnapGuide.LEFT to (MARGIN - left), SnapGuide.RIGHT to ((1 - MARGIN) - (left + width)))
        xs.filter { abs(it.second) <= SNAP }.minByOrNull { abs(it.second) }?.let { dx = it.second; guides.add(it.first) }
        val ys = listOf(SnapGuide.TOP to (MARGIN - top), SnapGuide.BOTTOM to ((1 - MARGIN) - (top + height)))
        ys.filter { abs(it.second) <= SNAP }.minByOrNull { abs(it.second) }?.let { dy = it.second; guides.add(it.first) }
        return Snapped(dx, dy, guides)
    }

    /** Arrow-key nudge: 1 % of the picture, 5 % with Shift. */
    fun nudge(layer: TextLayer, dx: Int, dy: Int, far: Boolean): TextLayer {
        val s = if (far) 0.05 else 0.01
        return layer.copy(x = (layer.x + dx * s).coerceIn(0.0, 1.0), y = (layer.y + dy * s).coerceIn(0.0, 1.0))
    }

    /**
     * FR-4.5 (2026-12-27 amendment): a change of alignment moves the anchor to the matching place, the horizontal centre or the left or right safe margin,
     * so the box (never wider than the margins allow) stays on the picture. The same alignment again leaves the layer where it is.
     */
    fun withAlign(layer: TextLayer, align: TextAlign): TextLayer {
        if (layer.alignment == align && layer.align == align.key) return layer
        val x = when (align) { TextAlign.LEFT -> MARGIN; TextAlign.CENTER -> 0.5; TextAlign.RIGHT -> 1 - MARGIN }
        return layer.copy(align = align.key, x = x)
    }

    fun withSize(layer: TextLayer, size: Double) = layer.copy(size = size.coerceIn(MIN_SIZE, MAX_SIZE))
    fun withSpacing(layer: TextLayer, spacing: Double) = layer.copy(spacing = spacing.coerceIn(MIN_SPACING, MAX_SPACING))

    /** FR-10.2: *Add shadow* sets a shadow at the default strength. */
    fun withShadow(layer: TextLayer) = layer.copy(edge = TextEdge(EdgeKind.SHADOW.key, 0x000000, TextEdge.DEFAULT_STRENGTH))

    // Styles (FR-11) ────────────────────────────────────────────────────────────────────────────────────────────────────────────────

    /** The tokens a template may carry (FR-11.2). The server refuses any other. */
    val TOKENS = listOf("title", "year", "season", "season_name")

    class Filled(val text: String, val missing: List<String>)

    /** FR-11.2: a token with no stored value is left empty, and named. [values] hold only stored data; a blank value counts as none. */
    fun fillTemplate(template: String, values: Map<String, String?>): Filled {
        val missing = mutableListOf<String>()
        val text = Regex("\\{([a-z_]+)}").replace(template) { m ->
            val token = m.groupValues[1]
            val v = if (token in TOKENS) values[token]?.takeIf { it.isNotBlank() } else null
            if (v == null && token in TOKENS && token !in missing) missing.add(token)
            v ?: ""
        }
        return Filled(text, missing)
    }

    /** *Save style* (FR-11.1): the look and the place of [layer], and its text as a template. */
    fun styleOf(layer: TextLayer, template: String) = StyleSpec(template, layer.font, layer.size, layer.align, layer.spacing, layer.lineHeight, layer.fill, layer.edge, layer.x, layer.y)

    /** *Apply style* (FR-11.3) adding a layer: the look and place, with the template filled from stored data. */
    fun fromStyle(style: StyleSpec, values: Map<String, String?>): Pair<TextLayer, List<String>> {
        val f = fillTemplate(style.template, values)
        return TextLayer(f.text, style.font, style.size, style.align, style.spacing, style.lineHeight, style.fill, style.edge, style.x, style.y) to f.missing
    }

    /** *Apply style* restyling the selected layer: the look and place, but the layer's own text kept. */
    fun restyle(layer: TextLayer, style: StyleSpec) =
        layer.copy(font = style.font, size = style.size, align = style.align, spacing = style.spacing, lineHeight = style.lineHeight, fill = style.fill, edge = style.edge, x = style.x, y = style.y)

    /** The bounds of several laid-out layers as shares-free pixels, plus [pad] of the larger side on every edge (FR-8.2's 4 %). Null with nothing to bound. */
    fun bounds(layouts: List<TextLayout>, pad: Double): CropBox? {
        if (layouts.isEmpty()) return null
        val l = layouts.minOf { it.left }; val t = layouts.minOf { it.top }
        val r = layouts.maxOf { it.left + it.width }; val b = layouts.maxOf { it.top + it.height }
        val p = max(r - l, b - t) * pad
        return CropBox(l - p, t - p, (r - l) + 2 * p, (b - t) + 2 * p)
    }

    /** FR-8.2: a logo is drawn at a scale that makes it at least 800 px wide. Text is redrawn from the font, never enlarged from pixels. */
    fun logoScale(boxW: Double, minWidth: Double = 800.0): Double = if (boxW <= 0) 1.0 else max(1.0, minWidth / boxW)

    /** For a share-based box nudge, keeping it inside the picture. */
    fun clampShare(v: Double) = min(1.0, max(0.0, v))
}

/** FR-4.4: *Undo* steps back through the Text step's changes, at least 20 deep. The oldest drops once [limit] is passed. */
class UndoHistory<T>(private val limit: Int = 50) {
    private val past = ArrayDeque<T>()
    private val future = ArrayDeque<T>()

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()
    val depth: Int get() = past.size

    /** Call with the state *before* a change. A new change clears what could be redone. */
    fun record(before: T) {
        past.addLast(before)
        if (past.size > limit) past.removeFirst()
        future.clear()
    }

    fun undo(current: T): T? {
        val prev = past.removeLastOrNull() ?: return null
        future.addLast(current)
        return prev
    }

    fun redo(current: T): T? {
        val next = future.removeLastOrNull() ?: return null
        past.addLast(current)
        return next
    }
}
