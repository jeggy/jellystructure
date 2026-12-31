@file:OptIn(androidx.media3.common.util.UnstableApi::class)
@file:Suppress("DEPRECATION")

package dev.jellystructure.ravilo.ui.seams

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer.DecoderInitializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEB-9242 (FR-R379-2, FR-R379-2a) — which failures send the video player to its FFmpeg-preferring rebuild. A start
 * after an Atmos failure is mapped on the container's plain `audio/eac3`, so the platform audio renderer is still
 * handed the track and fails at init with no decoder to build; that must reach the retry like a codec failure does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlatformDecoderFailureTest {
    private fun rendererError(cause: Throwable, mime: String): ExoPlaybackException = ExoPlaybackException.createForRenderer(
        cause, "MediaCodecAudioRenderer", 1, Format.Builder().setSampleMimeType(mime).build(),
        C.FORMAT_UNSUPPORTED_TYPE, false, PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    )

    private fun noDecoder(mime: String) =
        DecoderInitializationException(Format.Builder().setSampleMimeType(mime).build(), null, false, -49999)

    @Test fun anAudioRendererThatFoundNoDecoderForAJocTrackIsAPlatformFailure() {
        val error = rendererError(noDecoder("audio/eac3-joc"), "audio/eac3-joc")
        assertTrue(isPlatformDecoderFailure(error))
        assertNull(failedDecoderName(error))   // no decoder was built, so there is nothing new to record
    }

    @Test fun aVideoRendererThatFoundNoDecoderIsNot() {
        val error = rendererError(noDecoder("video/hevc"), "video/hevc")
        assertFalse(isPlatformDecoderFailure(error))
    }

    @Test fun anUnrelatedCauseIsNot() {
        assertFalse(isPlatformDecoderFailure(rendererError(IllegalStateException("x"), "audio/eac3-joc")))
        assertEquals(false, isAudioDecoderInitFailure(PlaybackException("x", null, PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)))
    }

    private fun sinkError(cause: Throwable, mime: String, renderer: String) = ExoPlaybackException.createForRenderer(
        cause, renderer, 1, Format.Builder().setSampleMimeType(mime).build(),
        C.FORMAT_HANDLED, false, PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
    )
    private val fmt = Format.Builder().setSampleMimeType("audio/vnd.dts").build()
    private val init = AudioSink.InitializationException("passthrough refused", 0, fmt, false, null)
    private val write = AudioSink.WriteException(-1, fmt, true)

    @Test fun anAudioRendererWithASinkInitializationExceptionIsASinkFailure() {
        val error = sinkError(init, "audio/vnd.dts", "MediaCodecAudioRenderer")
        assertTrue(isAudioSinkFailure(error))
        assertNull(failedDecoderName(error))
    }

    @Test fun anAudioRendererWithASinkWriteExceptionIsASinkFailure() =
        assertTrue(isAudioSinkFailure(sinkError(write, "audio/true-hd", "MediaCodecAudioRenderer")))

    @Test fun aVideoRendererWithEitherSinkExceptionIsNot() {
        assertFalse(isAudioSinkFailure(sinkError(init, "video/hevc", "MediaCodecVideoRenderer")))
        assertFalse(isAudioSinkFailure(sinkError(write, "video/hevc", "MediaCodecVideoRenderer")))
    }
}
