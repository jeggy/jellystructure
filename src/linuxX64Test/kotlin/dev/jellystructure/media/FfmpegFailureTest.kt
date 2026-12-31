package dev.jellystructure.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** DEB-11734 (FR-4) — the one line a failed remux reports. */
class FfmpegFailureTest {

    @Test fun `the last meaningful line wins over progress key=value lines and blanks`() {
        val output = """
            Stream mapping:
              Stream #0:2 -> #0:2 (copy)
            [ipod @ 0x55d] Tag text incompatible with output codec id '98314' ([0][0][0][0])
            Could not write header for output file #0 (incorrect codec parameters ?)
            out_time_ms=0
            progress=end

        """.trimIndent() + "\n\n"
        assertEquals("Could not write header for output file #0 (incorrect codec parameters ?)", FfmpegFailure.detailOf(output))
    }

    @Test fun `a carriage-return stats line is not the detail`() {
        val output = "Error writing trailer\nframe=  12 fps=0.0 q=-1.0 size=       0kB time=00:00:00.50\rsize=     256kB time=00:00:01.00 speed=2x\r"
        assertEquals("Error writing trailer", FfmpegFailure.detailOf(output))
    }

    @Test fun `a long line is cut at 300 characters`() {
        assertEquals(300, FfmpegFailure.detailOf("x".repeat(500))!!.length)
    }

    @Test fun `no line at all gives null`() {
        assertNull(FfmpegFailure.detailOf(""))
        assertNull(FfmpegFailure.detailOf("\n  \nprogress=end\nspeed=1.2x\n"))
    }
}
