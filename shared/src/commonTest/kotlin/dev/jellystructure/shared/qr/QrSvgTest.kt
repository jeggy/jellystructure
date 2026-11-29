package dev.jellystructure.shared.qr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-5850 (FR-2) — the invite sheet's drawer sizes its modules from the matrix it is given, and paints exactly the matrix's dark modules. */
class QrSvgTest {
    /** The cells the path paints, read back out of its `M x y h<run> v1 h-<run> z` segments. */
    private fun painted(svg: String, quiet: Int): Set<Pair<Int, Int>> {
        val d = svg.substringAfter("""d="""").substringBefore('"')
        val cells = mutableSetOf<Pair<Int, Int>>()
        for (seg in d.split('M').filter { it.isNotEmpty() }) {
            val (x, y) = seg.substringBefore('h').split(' ').map { it.toInt() }
            val run = seg.substringAfter('h').substringBefore('v').toInt()
            for (i in 0 until run) cells += (x - quiet + i) to (y - quiet)
        }
        return cells
    }

    @Test fun `it paints exactly the dark modules and a four module quiet zone`() {
        val m = QrEncoder.encode("https://media.example.org/join")
        val svg = QrSvg.svg(m)
        val darks = buildSet { for (y in 0 until m.size) for (x in 0 until m.size) if (m.isDark(x, y)) add(x to y) }
        assertEquals(darks, painted(svg, 4))
        val cells = m.size + 8
        assertTrue("""viewBox="0 0 $cells $cells"""" in svg)
        assertTrue("""width="${cells * 4}"""" in svg)
    }

    @Test fun `a sixty character host draws in a larger version and never fails`() {
        val host = "a-very-long-server-name-for-a-household-media-library.example.org".take(60)
        assertEquals(60, host.length)
        val link = "https://$host/join"
        val short = QrEncoder.encode("https://media.example.org/join")
        val m = QrEncoder.encode(link)
        assertTrue(m.size > short.size, "a longer link is a larger version, never a failure")
        val svg = QrSvg.svg(m)
        assertTrue("""viewBox="0 0 ${m.size + 8} ${m.size + 8}"""" in svg)
        assertTrue(painted(svg, 4).isNotEmpty())
    }
}
