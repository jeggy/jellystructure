package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** DEB-3506 (R300 FR-R300-2, R251 FR-R251-4) — captions rise to the 28 dp floor plus the band while the chrome shows, on a phone and a TV alike. */
class SubtitleInsetTest {
    @Test
    fun `chrome up lifts the caption by the band on top of the floor`() {
        assertEquals(28.dp + 96.dp, subtitleInsetFor(chromeUp = true, transportBand = 96.dp))
    }

    @Test
    fun `chrome hidden drops the caption back to the floor whatever the last band was`() {
        assertEquals(28.dp, subtitleInsetFor(chromeUp = false, transportBand = 96.dp))
    }

    @Test
    fun `a band not yet measured leaves the floor`() {
        assertEquals(28.dp, subtitleInsetFor(chromeUp = true, transportBand = 0.dp))
    }

    // DEB-11169 (DEB-11168 FR-23) — the captions clear a low Skip Intro / Next-up slot.
    @Test
    fun `a low slot lifts the caption to its foot plus its height plus 8 dp`() {
        assertEquals(27.dp + 150.dp + 8.dp, subtitleInsetFor(chromeUp = false, transportBand = 96.dp, lowSlotFoot = 27.dp, lowSlotHeight = 150.dp))
    }

    @Test
    fun `a low slot never takes the caption below the 28 dp floor`() {
        assertEquals(28.dp, subtitleInsetFor(chromeUp = false, transportBand = 0.dp, lowSlotFoot = 8.dp, lowSlotHeight = 10.dp))
    }

    @Test
    fun `no slot leaves the floor, and the controls up leave R251's value whatever the slot`() {
        assertEquals(28.dp, subtitleInsetFor(chromeUp = false, transportBand = 96.dp, lowSlotFoot = 27.dp, lowSlotHeight = 0.dp))
        assertEquals(28.dp + 96.dp, subtitleInsetFor(chromeUp = true, transportBand = 96.dp, lowSlotFoot = 27.dp, lowSlotHeight = 150.dp))
    }
}
