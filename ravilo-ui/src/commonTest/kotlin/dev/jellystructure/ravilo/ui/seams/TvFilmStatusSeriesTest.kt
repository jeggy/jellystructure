package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CastReceiverMessage
import dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-9681 (`one-remote-for-every-playback.md`, FR-2 / FR-14) — an episode the TV app plays for a Cast Connect LOAD says which
 * series it is in its `status`, so the phone's remote draws *Series · S02E05* and not the bare code. [filmStatus] is the pure part
 * of `TvCastChannel.pushStatus`, so no dispatcher is needed.
 */
class TvFilmStatusSeriesTest {
    private fun snapshot(series: String?) = CastVideoSnapshot(
        itemId = "ep1", title = "An episode", kicker = "S02E05", seriesName = series, audioTracks = emptyList(), subtitleTracks = emptyList(),
        selectedAudio = 0, selectedSub = -1, subSize = "M", hasNext = false, transcoding = null,
    )

    private fun onTheWire(series: String?): CastReceiverMessage {
        val text = RaviloWireJsonWithDefaults.encodeToString(CastReceiverMessage.serializer(), filmStatus(snapshot(series)))
        return RaviloWireJsonWithDefaults.decodeFromString(CastReceiverMessage.serializer(), text)
    }

    @Test fun `an episode's status names its series`() {
        val st = onTheWire("Tidewater")
        assertEquals("status", st.type)
        assertEquals("Tidewater", st.seriesName)
        assertEquals("S02E05", st.kicker)
    }

    @Test fun `a film's status names none`() {
        assertNull(onTheWire(null).seriesName)
    }
}
