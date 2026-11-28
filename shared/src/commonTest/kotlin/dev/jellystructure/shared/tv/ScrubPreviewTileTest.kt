package dev.jellystructure.shared.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScrubPreviewTileTest {
    // 10 s interval, 100 tiles of 160x90, 10 columns x 5 rows => 50 per sheet, 2 sheets.
    private fun at(ms: Long, interval: Long = 10_000, count: Int = 100) =
        scrubPreviewTile(ms, interval, count, 10, 5, 160, 90)

    @Test fun zeroMs() = assertEquals(ScrubPreviewTile(0, 0, 0, 160, 90), at(0))
    @Test fun justBeforeSecondTile() = assertEquals(ScrubPreviewTile(0, 0, 0, 160, 90), at(9_999))
    @Test fun secondTile() = assertEquals(ScrubPreviewTile(0, 160, 0, 160, 90), at(10_000))
    @Test fun secondSheetStart() = assertEquals(ScrubPreviewTile(1, 0, 0, 160, 90), at(500_000))
    @Test fun tile99() = assertEquals(ScrubPreviewTile(1, 1440, 360, 160, 90), at(990_000))
    @Test fun pastEndClamps() = assertEquals(ScrubPreviewTile(1, 1440, 360, 160, 90), at(1_000_000))
    @Test fun farPastEndClamps() = assertEquals(at(990_000), at(9_000_000))
    @Test fun shortLastSheet() = assertEquals(ScrubPreviewTile(1, 160, 0, 160, 90), at(1_000_000, count = 52))
    @Test fun zeroInterval() = assertNull(at(5_000, interval = 0))
    @Test fun zeroCount() = assertNull(at(5_000, count = 0))
}
