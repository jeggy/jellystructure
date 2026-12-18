package dev.jellystructure.ravilo.player

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** DEB-9198 (DEB-9197, FR-R379-2) — the decoder choice: a platform audio decoder that failed on a mime is passed over for that mime only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PassedOverAudioDecodersTest {
    private val dolby = "c2.dolby.eac3.decoder"
    private val joc = Format.Builder().setSampleMimeType("audio/eac3-joc").build()
    private val eac3 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3).build()
    private val ac3 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).build()

    private fun info(name: String, mime: String) =
        MediaCodecInfo.newInstance(name, mime, mime, null, true, false, true, false, false)

    /** The device: the Dolby decoder answers for all three mimes, as Media3 asks for a JOC format's `audio/eac3` fallback too. */
    private val device = MediaCodecSelector { mime, _, _ ->
        when (mime) {
            "audio/eac3-joc", MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_AC3 -> listOf(info(dolby, mime), info("c2.android.generic.decoder", mime))
            else -> emptyList()
        }
    }

    /** What the renderer is offered for [format]: its own mime's decoders, then the alternative mime Media3 also asks for (JOC → E-AC-3). */
    private fun offered(format: Format): List<String> {
        val selector = PassedOverAudioDecoders.selectorFor(device, format)
        val alternative = if (format.sampleMimeType == "audio/eac3-joc") MimeTypes.AUDIO_E_AC3 else null
        return listOfNotNull(format.sampleMimeType, alternative)
            .flatMap { selector.getDecoderInfos(it, false, false) }
            .map { it.name }
    }

    @Before @After fun nothingPassedOverBetweenTests() = PassedOverAudioDecoders.clear()

    @Test fun nothingIsDroppedBeforeAFailure() {
        for (f in listOf(joc, eac3, ac3)) assertTrue("${f.sampleMimeType}: $dolby offered", dolby in offered(f))
        assertTrue(PassedOverAudioDecoders.selectorFor(device, joc) === device)
    }

    @Test fun aJocFailureDropsThePlatformDecoderForJocIncludingTheFallbackMimeAskedForIt() {
        PassedOverAudioDecoders.record(dolby, "audio/eac3-joc")
        // Both the JOC query and the audio/eac3 fallback query Media3 makes for a JOC format lose the decoder…
        assertEquals(listOf("c2.android.generic.decoder", "c2.android.generic.decoder"), offered(joc))
    }

    @Test fun plainEac3AndAc3KeepThePlatformDecoderAfterAJocFailure() {
        PassedOverAudioDecoders.record(dolby, "audio/eac3-joc")
        assertEquals(listOf(dolby, "c2.android.generic.decoder"), offered(eac3))
        assertEquals(listOf(dolby, "c2.android.generic.decoder"), offered(ac3))
    }

    @Test fun aFailureIsKeyedOnTheDecoderToo() {
        PassedOverAudioDecoders.record("some.other.decoder", "audio/eac3-joc")
        assertTrue(dolby in offered(joc))
    }
}

/** DEB-9198 — the renderer itself: once the platform decoder is passed over for a mime, it no longer claims a track of that mime (so FFmpeg's renderer gets it), and still claims the others. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PassingOverAudioRendererTest {
    private val dolby = "c2.dolby.eac3.decoder"

    @Before fun deviceWithADolbyDecoder() {
        PassedOverAudioDecoders.clear()
        org.robolectric.shadows.ShadowMediaCodecList.reset()
        for (mime in listOf("audio/eac3-joc", MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_AC3)) {
            org.robolectric.shadows.ShadowMediaCodecList.addCodec(
                org.robolectric.shadows.MediaCodecInfoBuilder.newBuilder()
                    .setName("$dolby.${mime.substringAfter('/')}")
                    .setCapabilities(
                        org.robolectric.shadows.MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                            .setMediaFormat(android.media.MediaFormat.createAudioFormat(mime, 48000, 6))
                            .setIsEncoder(false)
                            .build()
                    )
                    .build()
            )
        }
    }
    @After fun clear() = PassedOverAudioDecoders.clear()

    private fun renderer() = PassingOverAudioRenderer(
        androidx.test.core.app.ApplicationProvider.getApplicationContext(), MediaCodecSelector.DEFAULT, true, null, null,
        androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(androidx.test.core.app.ApplicationProvider.getApplicationContext()).build(),
    )

    private fun supported(mime: String): Boolean {
        val f = Format.Builder().setSampleMimeType(mime).setChannelCount(6).setSampleRate(48000).build()
        return androidx.media3.exoplayer.RendererCapabilities.getFormatSupport(renderer().supportsFormat(f)) == androidx.media3.common.C.FORMAT_HANDLED
    }

    @Test fun beforeAFailureThePlatformRendererClaimsEveryDolbyMime() {
        assertTrue(supported("audio/eac3-joc")); assertTrue(supported(MimeTypes.AUDIO_E_AC3)); assertTrue(supported(MimeTypes.AUDIO_AC3))
    }

    @Test fun afterAJocFailureItNoLongerClaimsJocButStillClaimsEac3AndAc3() {
        PassedOverAudioDecoders.record("$dolby.eac3-joc", "audio/eac3-joc")
        PassedOverAudioDecoders.record("$dolby.eac3", "audio/eac3-joc")
        assertEquals(false, supported("audio/eac3-joc"))
        assertTrue(supported(MimeTypes.AUDIO_E_AC3)); assertTrue(supported(MimeTypes.AUDIO_AC3))
    }
}
