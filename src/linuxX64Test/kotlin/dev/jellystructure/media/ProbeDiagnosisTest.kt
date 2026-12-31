package dev.jellystructure.media

import dev.jellystructure.model.TrackKind
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DEB-11736 (FR-4) — the diagnosis is a function of ffprobe's stdout (the JSON) and its log (stderr), so a
 * healthy file whose log carries the `Input #0` summary is `OK`, never `UNKNOWN`.
 */
class ProbeDiagnosisTest {
    private val summary = "Input #0, matroska,webm, from '/media/file.mkv':\n  Duration: 00:00:01.00, start: 0.000000, bitrate: 300 kb/s"

    private fun streams(vararg codecTypes: String) =
        """{"streams":[${codecTypes.mapIndexed { i, t -> """{"index":$i,"codec_type":"$t"}""" }.joinToString(",")}]}"""

    @Test
    fun healthyMkvWithTheInputSummaryInTheLogIsOk() {
        val d = classifyProbeOutput(streams("video", "audio"), summary)
        assertEquals(ProbeStatus.OK, d.status)
        assertEquals(mapOf(TrackKind.VIDEO to 1, TrackKind.AUDIO to 1), d.streamCounts)
    }

    @Test
    fun aFileWithNoSubtitlesButAudioIsOk() {
        assertEquals(ProbeStatus.OK, classifyProbeOutput(streams("video", "audio"), "").status)
    }

    @Test
    fun aFileWithNoAudioStreamIsNoAudio() {
        assertEquals(ProbeStatus.NO_AUDIO, classifyProbeOutput(streams("video"), summary).status)
    }

    @Test
    fun aMissingMoovAtomIsCorrupt() {
        val d = classifyProbeOutput("", "[mov,mp4 @ 0x1] moov atom not found\n/media/file.mp4: Invalid data found when processing input")
        assertEquals(ProbeStatus.CORRUPT, d.status)
    }

    @Test
    fun aMissingFileIsUnreadable() {
        val d = classifyProbeOutput("", "/media/gone.mkv: No such file or directory")
        assertEquals(ProbeStatus.UNREADABLE, d.status)
    }

    @Test
    fun aMissingFfprobeBinaryIsProbeMissing() {
        assertEquals(ProbeStatus.PROBE_MISSING, classifyProbeOutput("", "sh: 1: ffprobe: not found").status)
    }

    @Test
    fun unmatchedTextIsUnknownAndItsDetailSkipsTheInputSummary() {
        val d = classifyProbeOutput("", "$summary\nSomething nobody has seen before")
        assertEquals(ProbeStatus.UNKNOWN, d.status)
        assertEquals("Duration: 00:00:01.00, start: 0.000000, bitrate: 300 kb/s", d.detail)
    }

    @Test
    fun emptyOutputIsUnknown() {
        val d = classifyProbeOutput("", "")
        assertEquals(ProbeStatus.UNKNOWN, d.status)
        assertEquals("ffprobe produced no output", d.detail)
    }
}
