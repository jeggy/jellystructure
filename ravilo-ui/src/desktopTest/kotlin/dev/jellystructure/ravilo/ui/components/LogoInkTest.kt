package dev.jellystructure.ravilo.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DEB-11472 (DEB-11330 FR-5, am.) — a logo is re-inked only when it is a mark on a transparent ground. */
class LogoInkTest {
    private class Fill(private val color: Color, private val share: Float) : Painter() {
        override val intrinsicSize: Size = Size.Unspecified
        override fun DrawScope.onDraw() {
            // A centred block covering [share] of the area, the rest left transparent.
            val w = size.width * share
            val h = size.height * share
            drawRect(color, topLeft = Offset((size.width - w) / 2, (size.height - h) / 2), size = Size(w, h))
        }
    }

    @Test fun an_opaque_red_tile_is_not_a_mark() = assertFalse(LogoInk.isMark(Fill(Color.Red, 1f)))

    @Test fun a_disc_sized_fill_is_not_a_mark() = assertFalse(LogoInk.isMark(Fill(Color.Red, 0.89f))) // 21 % clear, like a disc's corners

    @Test fun a_wordmark_on_a_clear_ground_is_a_mark() = assertTrue(LogoInk.isMark(Fill(Color.White, 0.5f)))

    @Test fun a_fully_clear_picture_counts_as_a_mark() = assertTrue(LogoInk.isMark(Fill(Color.White, 0f)))

    @Test fun the_pixel_rule_reads_only_alpha() {
        assertTrue(LogoInk.isMark(intArrayOf(0x00ffffff, 0x00000000, 0xff112233.toInt(), 0xff112233.toInt())))
        assertFalse(LogoInk.isMark(intArrayOf(0xff112233.toInt(), 0xff112233.toInt(), 0xff112233.toInt(), 0x00000000)))
        assertFalse(LogoInk.isMark(IntArray(0)))
    }
}
