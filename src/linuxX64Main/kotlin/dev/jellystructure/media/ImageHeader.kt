package dev.jellystructure.media

/**
 * DEB-10843 (DEB-10826 FR-12.5) — the pixel size of a JPEG, PNG or WebP read from its header, never decoded. Null when the bytes are none of those or the
 * header is cut short. A JPEG's size is in its start-of-frame marker, which sits after the file's APPn blocks, so the caller gives it the file's first
 * [HEAD_BYTES].
 */
object ImageHeader {
    const val HEAD_BYTES = 1_048_576

    data class Size(val width: Int, val height: Int)

    fun sizeOf(b: ByteArray): Size? = png(b) ?: jpeg(b) ?: webp(b)

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xff
    private fun be16(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
    private fun be32(b: ByteArray, i: Int) = (u8(b, i) shl 24) or (u8(b, i + 1) shl 16) or (u8(b, i + 2) shl 8) or u8(b, i + 3)
    private fun le16(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8)
    private fun le24(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8) or (u8(b, i + 2) shl 16)
    private fun ascii(b: ByteArray, i: Int, s: String) = i + s.length <= b.size && s.indices.all { b[i + it].toInt() == s[it].code }
    private fun sized(w: Int, h: Int) = if (w > 0 && h > 0) Size(w, h) else null

    /** 8-byte signature, then the IHDR chunk: length, `IHDR`, width, height. */
    private fun png(b: ByteArray): Size? {
        if (b.size < 24 || u8(b, 0) != 0x89 || !ascii(b, 1, "PNG") || !ascii(b, 12, "IHDR")) return null
        return sized(be32(b, 16), be32(b, 20))
    }

    private fun jpeg(b: ByteArray): Size? {
        if (b.size < 4 || u8(b, 0) != 0xff || u8(b, 1) != 0xd8) return null
        var i = 2
        while (i + 4 <= b.size) {
            if (u8(b, i) != 0xff) { i++; continue }       // not at a marker: step to the next byte
            val marker = u8(b, i + 1)
            if (marker == 0xff) { i++; continue }          // fill byte
            if (marker == 0x01 || marker in 0xd0..0xd8) { i += 2; continue }   // markers with no length
            if (marker == 0xd9 || marker == 0xda) return null                  // end of image / start of scan with no frame header before it
            val len = be16(b, i + 2)
            // SOF0..SOF15 carry the frame size, except DHT (c4), JPG (c8) and DAC (cc).
            if (marker in 0xc0..0xcf && marker != 0xc4 && marker != 0xc8 && marker != 0xcc) {
                if (i + 9 > b.size) return null
                return sized(be16(b, i + 7), be16(b, i + 5))
            }
            if (len < 2) return null
            i += 2 + len
        }
        return null
    }

    /** RIFF/WEBP with a lossy (`VP8 `), lossless (`VP8L`) or extended (`VP8X`) first chunk. */
    private fun webp(b: ByteArray): Size? {
        if (b.size < 25 || !ascii(b, 0, "RIFF") || !ascii(b, 8, "WEBP")) return null
        return when {
            ascii(b, 12, "VP8X") -> if (b.size < 30) null else sized(le24(b, 24) + 1, le24(b, 27) + 1)
            ascii(b, 12, "VP8L") -> {
                if (u8(b, 20) != 0x2f) return null
                val bits = u8(b, 21) or (u8(b, 22) shl 8) or (u8(b, 23) shl 16) or (u8(b, 24) shl 24)
                sized((bits and 0x3fff) + 1, ((bits ushr 14) and 0x3fff) + 1)
            }
            ascii(b, 12, "VP8 ") -> if (b.size < 30) null else if (u8(b, 23) == 0x9d && u8(b, 24) == 0x01 && u8(b, 25) == 0x2a) sized(le16(b, 26) and 0x3fff, le16(b, 28) and 0x3fff) else null
            else -> null
        }
    }
}
