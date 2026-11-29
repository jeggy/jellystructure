package dev.jellystructure.shared.qr

/**
 * DEB-5850 (FR-2) — a [QrMatrix] as one self-contained `<svg>` for the admin's invite sheet. The module size is a parameter and the matrix decides how many
 * there are, so a longer link — which [QrEncoder.encode] answers with a larger version, never a failure — is a larger picture and never an error.
 *
 * The quiet zone (four modules, the standard's minimum) is drawn inside the picture in the light colour. The dark modules are one path of row runs:
 * a version-6 code is a few hundred short segments, not a thousand elements.
 */
object QrSvg {
    fun svg(matrix: QrMatrix, modulePx: Int = 4, quiet: Int = 4, dark: String = "#0a0c13", light: String = "#ffffff"): String {
        val cells = matrix.size + 2 * quiet
        val path = StringBuilder()
        for (y in 0 until matrix.size) {
            var x = 0
            while (x < matrix.size) {
                if (!matrix.isDark(x, y)) { x++; continue }
                val start = x
                while (x < matrix.size && matrix.isDark(x, y)) x++
                path.append('M').append(start + quiet).append(' ').append(y + quiet).append('h').append(x - start).append("v1h-").append(x - start).append('z')
            }
        }
        val px = cells * modulePx
        return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $cells $cells" width="$px" height="$px" shape-rendering="crispEdges" role="img" aria-label="QR code"><rect width="$cells" height="$cells" fill="$light"/><path fill="$dark" d="$path"/></svg>"""
    }
}
