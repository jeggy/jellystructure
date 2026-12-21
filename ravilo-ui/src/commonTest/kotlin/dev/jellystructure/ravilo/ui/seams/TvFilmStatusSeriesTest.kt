package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.CastReceiverMessage
import dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-9681 (`one-remote-for-every-playback.md`, FR-2 / FR-14) — an episode the TV app plays for a Cast Connect LOAD says which
 * series it is in its `status`, so the phone's remote draws *Series · S02E05* and not the bare code.
 */
class TvFilmStatusSeriesTest {
    private fun video(series: String?) = object : CastChannelVideo {
        override fun snapshot() = CastVideoSnapshot(
            itemId = "ep1", title = "An episode", kicker = "S02E05", seriesName = series, audioTracks = emptyList(), subtitleTracks = emptyList(),
            selectedAudio = 0, selectedSub = -1, subSize = "M", hasNext = false, transcoding = null,
        )
        override fun selectAudio(index: Int) = Unit
        override fun selectSubtitle(index: Int) = Unit
        override fun setSubSize(size: String) = Unit
        override fun nextEpisode() = Unit
    }

    private fun statusFor(series: String?): CastReceiverMessage {
        val sent = mutableListOf<String>()
        val before = TvCastChannel.send
        TvCastChannel.send = { sent += it }
        TvCastChannel.startFilm()
        val detach = TvCastChannel.attachVideo(video(series))
        try {
            return RaviloWireJsonWithDefaults.decodeFromString(CastReceiverMessage.serializer(), sent.last())
        } finally { detach(); TvCastChannel.send = before }
    }

    @Test fun `an episode's status names its series`() {
        val st = statusFor("Tidewater")
        assertEquals("status", st.type)
        assertEquals("Tidewater", st.seriesName)
        assertEquals("S02E05", st.kicker)
    }

    @Test fun `a film's status names none`() {
        assertNull(statusFor(null).seriesName)
    }
}
