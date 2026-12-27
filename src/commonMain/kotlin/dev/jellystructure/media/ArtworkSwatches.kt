package dev.jellystructure.media

/**
 * The colour picker's swatches (the-admin-makes-a-poster-or-backdrop-from-the-video.md FR-10.1): [count] colours by median cut
 * from a small copy of the picture, then white and black. Colours are packed `0xRRGGBB`.
 */
object ArtworkSwatches {
    fun medianCut(pixels: IntArray, count: Int = 6): List<Int> {
        if (pixels.isEmpty() || count <= 0) return emptyList()
        val boxes = mutableListOf(pixels.toList())
        while (boxes.size < count) {
            val i = boxes.indices.filter { boxes[it].size > 1 }.maxByOrNull { range(boxes[it]).second } ?: break
            val box = boxes.removeAt(i)
            val ch = range(box).first
            val sorted = box.sortedBy { channel(it, ch) }
            val mid = sorted.size / 2
            boxes.add(sorted.subList(0, mid)); boxes.add(sorted.subList(mid, sorted.size))
        }
        return boxes.sortedByDescending { it.size }.map { average(it) }.distinct()
    }

    /** The picker's list: the picture's colours, then white and black. */
    fun withNeutrals(pixels: IntArray, count: Int = 6): List<Int> = (medianCut(pixels, count) + 0xFFFFFF + 0x000000).distinct()

    fun hex(rgb: Int): String = "#" + (rgb and 0xFFFFFF).toString(16).padStart(6, '0')

    private fun channel(p: Int, c: Int) = (p shr (16 - 8 * c)) and 0xFF

    /** The channel with the widest spread, and that spread. */
    private fun range(box: List<Int>): Pair<Int, Int> =
        (0..2).map { c -> c to (box.maxOf { channel(it, c) } - box.minOf { channel(it, c) }) }.maxByOrNull { it.second }!!

    private fun average(box: List<Int>): Int {
        val r = box.sumOf { channel(it, 0) } / box.size
        val g = box.sumOf { channel(it, 1) } / box.size
        val b = box.sumOf { channel(it, 2) } / box.size
        return (r shl 16) or (g shl 8) or b
    }
}
