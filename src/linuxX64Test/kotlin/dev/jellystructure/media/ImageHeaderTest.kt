package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10843 (DEB-10826 FR-12.2, FR-12.5) — a picture's size is read from its header, and the poster shape is judged to 5 % of 2 : 3. */
class ImageHeaderTest {
    private fun be32(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())
    private fun ascii(s: String) = s.encodeToByteArray()

    private fun png(w: Int, h: Int) = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A) +
        be32(13) + ascii("IHDR") + be32(w) + be32(h) + byteArrayOf(8, 6, 0, 0, 0)

    /** An APP1 block of [exif] bytes, then a DHT block (whose marker is not a frame), then the SOF [marker] with the size. */
    private fun jpeg(w: Int, h: Int, exif: Int = 0, marker: Int = 0xc0): ByteArray {
        val app = if (exif == 0) byteArrayOf() else byteArrayOf(0xff.toByte(), 0xe1.toByte(), ((exif + 2) ushr 8).toByte(), (exif + 2).toByte()) + ByteArray(exif)
        val dht = byteArrayOf(0xff.toByte(), 0xc4.toByte(), 0, 4, 0, 0)
        val sof = byteArrayOf(0xff.toByte(), marker.toByte(), 0, 17, 8, (h ushr 8).toByte(), h.toByte(), (w ushr 8).toByte(), w.toByte(), 3) + ByteArray(9)
        return byteArrayOf(0xff.toByte(), 0xd8.toByte()) + app + dht + sof
    }

    private fun le24(n: Int) = byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte())

    @Test fun `a png's size is its IHDR`() = assertEquals(ImageHeader.Size(1000, 1500), ImageHeader.sizeOf(png(1000, 1500)))

    @Test fun `a jpeg's size is its frame header after an exif block and a table`() {
        assertEquals(ImageHeader.Size(1600, 900), ImageHeader.sizeOf(jpeg(1600, 900)))
        assertEquals(ImageHeader.Size(2000, 3000), ImageHeader.sizeOf(jpeg(2000, 3000, exif = 40_000)))
        assertEquals(ImageHeader.Size(800, 1200), ImageHeader.sizeOf(jpeg(800, 1200, marker = 0xc2)), "a progressive frame is read too")
    }

    @Test fun `a webp's size is read from its lossless lossy and extended header`() {
        val riff = ascii("RIFF") + byteArrayOf(0, 0, 0, 0) + ascii("WEBP")
        val x = riff + ascii("VP8X") + byteArrayOf(10, 0, 0, 0, 0, 0, 0, 0) + le24(999) + le24(1499)
        assertEquals(ImageHeader.Size(1000, 1500), ImageHeader.sizeOf(x))
        val bits = (1000 - 1) or ((1500 - 1) shl 14)
        val l = riff + ascii("VP8L") + byteArrayOf(5, 0, 0, 0, 0x2f, bits.toByte(), (bits ushr 8).toByte(), (bits ushr 16).toByte(), (bits ushr 24).toByte(), 0, 0, 0)
        assertEquals(ImageHeader.Size(1000, 1500), ImageHeader.sizeOf(l))
        val lossy = riff + ascii("VP8 ") + byteArrayOf(10, 0, 0, 0, 0, 0, 0, 0x9d.toByte(), 0x01, 0x2a, 0xe8.toByte(), 0x03, 0xdc.toByte(), 0x05)
        assertEquals(ImageHeader.Size(1000, 1500), ImageHeader.sizeOf(lossy))
    }

    @Test fun `bytes that are no picture or cut short have no size`() {
        assertNull(ImageHeader.sizeOf(ByteArray(0)))
        assertNull(ImageHeader.sizeOf(ascii("not a picture at all, just text....")))
        assertNull(ImageHeader.sizeOf(png(10, 10).copyOf(18)))
        assertNull(ImageHeader.sizeOf(jpeg(10, 10).copyOf(12)))
        assertNull(ImageHeader.sizeOf(png(0, 10)))
    }

    @Test fun `a poster is 2 to 3 within 5 percent`() {
        assertTrue(ArtworkMissing.isPosterShaped(1000, 1500))
        assertTrue(ArtworkMissing.isPosterShaped(680, 1000), "2% wide")
        assertTrue(ArtworkMissing.isPosterShaped(700, 1000), "5% wide, exactly at the limit")
        assertFalse(ArtworkMissing.isPosterShaped(701, 1000), "just past 5%")
        assertTrue(ArtworkMissing.isPosterShaped(634, 1000), "5% narrow")
        assertFalse(ArtworkMissing.isPosterShaped(633, 1000), "just past 5% narrow")
        assertFalse(ArtworkMissing.isPosterShaped(1600, 900), "a 16:9 frame")
        assertFalse(ArtworkMissing.isPosterShaped(1000, 1000))
    }
}
