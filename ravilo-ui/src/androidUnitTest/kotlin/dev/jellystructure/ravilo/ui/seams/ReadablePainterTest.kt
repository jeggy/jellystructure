package dev.jellystructure.ravilo.ui.seams

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import coil3.asImage
import dev.jellystructure.ravilo.ui.components.LogoInk
import dev.jellystructure.ravilo.ui.components.PictureBand
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * DEB-11986 (DEB-11324, FR-7): on Android the band of a white-edged poster must read light. Coil's default bitmap is hardware-backed, and a software canvas refuses to
 * draw one, so [PictureBand.luminance] came back null and every poster kept `focusRing`. These tests draw Coil's image through [readablePainter] under Robolectric's
 * native graphics and read real pixels. They cannot reproduce the refusal itself: Robolectric answers `copy(HARDWARE)` with an ARGB_8888 bitmap, so the hardware
 * path is proved on the device (QA DEB-11738), not here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ReadablePainterTest {
    private fun bitmapOf(argb: Int): Bitmap = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(argb) }

    @Test fun `a near-white bitmap reads light through its readable painter`() {
        val bitmap = bitmapOf(0xFFEBE7DD.toInt())
        val painter = BitmapPainter(bitmap.asImageBitmap())
        val band = assertNotNull(PictureBand.luminance(readablePainter(bitmap.asImage(), painter)))
        assertTrue(band > 0.7f, "a near-white edge reads $band")
    }

    @Test fun `a near-black bitmap reads dark through its readable painter`() {
        val bitmap = bitmapOf(0xFF101218.toInt())
        val band = assertNotNull(PictureBand.luminance(readablePainter(bitmap.asImage(), BitmapPainter(bitmap.asImageBitmap()))))
        assertTrue(band < 0.05f, "a near-black edge reads $band")
    }

    @Test fun `a logo's transparent ground is seen through the readable painter too`() {
        val clear = bitmapOf(0x00000000)
        assertTrue(LogoInk.isMark(readablePainter(clear.asImage(), BitmapPainter(clear.asImageBitmap()))))
        val solid = bitmapOf(0xFFCC2222.toInt())
        assertEquals(false, LogoInk.isMark(readablePainter(solid.asImage(), BitmapPainter(solid.asImageBitmap()))))
    }

    @Test fun `a software bitmap keeps its own painter`() {
        val soft = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val painter = BitmapPainter(soft.asImageBitmap())
        assertSame(painter, readablePainter(soft.asImage(), painter))
    }
}
