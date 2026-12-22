package dev.jellystructure.ravilo.ui.desktop

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.sun.jna.Memory
import dev.jellystructure.ravilo.ui.seams.SkiaFramePainter
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-10156 (restores FR-R335-3, FR-R329-1) — the ring allocates once per picture size and frees on [FrameRing.close]; no native memory per frame. */
class FrameRingTest {
    private val allocated = mutableListOf<Memory>()
    private val freed = mutableListOf<Memory>()
    private fun ring() = FrameRing(allocate = { Memory(it).also(allocated::add) }, free = { freed += it })
    private fun info(w: Int, h: Int) = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)

    @Test
    fun `100 frames allocate three buffers and keep at most three images open`() {
        val ring = ring()
        ring.resize(8L * 8 * 4)
        val handed = mutableListOf<Image>()
        repeat(100) { n ->
            ring.slot()!!.setInt(0, n)
            handed += ring.publish(info(8, 8))!!
            assertTrue(handed.count { !it.isClosed } <= 3, "frame $n: more than three images open")
        }
        assertEquals(3, allocated.size, "the ring is the three buffers and nothing per frame")
        assertEquals(3, allocated.map { System.identityHashCode(it) }.toSet().size)
        assertTrue(freed.isEmpty(), "nothing is freed while the ring plays")
        ring.close()
        assertTrue(handed.all { it.isClosed }, "close() closes every image")
        assertEquals(allocated.toSet(), freed.toSet(), "close() frees the ring's memory")
    }

    @Test
    fun `an image reads the slot it was written into, with no copy`() {
        val ring = ring()
        ring.resize(2L * 2 * 4)
        val slot = ring.slot()!!
        slot.setInt(0, 0xFF112233.toInt())
        val image = ring.publish(info(2, 2))!!
        val px = image.peekPixels()!!
        assertEquals(0xFF112233.toInt(), px.buffer.bytes.let { java.nio.ByteBuffer.wrap(it).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(0) })
        ring.close()
    }

    @Test
    fun `a new picture size frees the old ring first and a repeat size does not`() {
        val ring = ring()
        ring.resize(4L * 4 * 4)
        val first = ring.publish(info(4, 4))!!
        assertEquals(4L * 4 * 4, ring.bytes)
        ring.resize(6L * 6 * 4)
        assertTrue(first.isClosed)
        assertEquals(3, freed.size)
        assertEquals(6, allocated.size)
        ring.close(); ring.close()
        assertEquals(6, freed.size, "close() twice frees each buffer once")
        assertNull(ring.slot())
        assertEquals(0L, ring.bytes)
        assertNull(ring.publish(info(6, 6)))
    }

    @Test
    fun `the painter draws the frame and skips one that is closed`() {
        val ring = ring()
        ring.resize(2L * 2 * 4)
        val slot = ring.slot()!!
        for (i in 0 until 4) slot.setInt(i * 4L, 0xFF00FF00.toInt())   // opaque green, BGRA or not
        val image = ring.publish(info(2, 2))!!
        fun render(): ImageBitmap {
            val bmp = ImageBitmap(4, 4)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(4f, 4f)) { with(SkiaFramePainter(image)) { draw(size) } }
            return bmp
        }
        assertEquals(0xFF, (render().toPixelMap()[3, 3].green * 255).toInt() and 0xFF)
        ring.close()
        assertTrue(image.isClosed)
        assertEquals(0f, render().toPixelMap()[3, 3].alpha, "a closed frame is skipped, not drawn")
    }
}
