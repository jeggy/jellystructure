package dev.jellystructure.ravilo.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.jellystructure.ravilo.ui.theme.AuroraColors
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.theme.GraphiteColors
import dev.jellystructure.ravilo.ui.theme.MidnightColors
import dev.jellystructure.ravilo.ui.theme.NoirColors
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DEB-9340 (DEB-5837 FR-4): the busy ring on a remote's play/pause circle takes the glyph's tint, at 3 : 1 or better on the circle in every skin. */
class WaitIndicatorCircleContrastTest {
    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }

    @Test fun `the glyph tint reads 3 to 1 on the circle in every skin and textSecondary does not`() {
        for ((name, c) in listOf("aurora" to AuroraColors, "midnight" to MidnightColors, "noir" to NoirColors, "graphite" to GraphiteColors, "daylight" to DaylightColors)) {
            val ring = contrast(c.background, c.text)
            assertTrue(ring >= 3f, "$name: the ring on the circle is $ring")
            assertTrue(ring > contrast(c.textSecondary, c.text), "$name: the glyph tint must beat textSecondary")
        }
    }

    @Test fun `both play-pause circles draw the ring in the glyph tint`() {
        val dir = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "ravilo-ui/src/commonMain/kotlin/dev/jellystructure/ravilo/ui/screens") }.first { it.isDirectory }
        // DEB-11424: both remotes share RemotePlayCircle; off the TV its busy mark is the glyph's tint (`background`), on the TV `onAccentDim`.
        val circle = File(dir, "OneRemoteScreen.kt").readLines().filter { "WaitIndicator(WaitSize.Alone" in it && "buffering" in it && "nabled" in it }
        assertEquals(2, circle.size, "RemotePlayCircle: the busy mark off and on the TV")
        assertEquals(1, circle.count { "color = colors.background" in it }, "off the TV the busy mark is background: $circle")
        assertEquals(1, circle.count { "color = colors.onAccentDim" in it }, "on the TV the busy mark is onAccentDim: $circle")
        for (f in listOf("OneRemoteMusic.kt", "OneRemoteScreen.kt")) assertTrue("RemotePlayCircle(" in File(dir, f).readText(), "$f draws the shared circle")
    }
}
