package dev.jellystructure.tv

import dev.jellystructure.auth.deviceProfile
import dev.jellystructure.shared.tv.ClientCapabilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * R379 (owner decision 2026-10-08) — a device without a platform AC-3/E-AC-3 decoder has that audio re-encoded by the
 * server, never decoded by the app's FFmpeg extension (whose resampler crashes on a mid-file channel-count change).
 */
class PlatformAudioTest {

    /** What the Android app declares today: the base list + TrueHD/DTS through the FFmpeg extension. */
    private val android = ClientCapabilities(
        containers = listOf("mkv", "mp4", "avi", "mov"),
        audioCodecs = listOf("aac", "mp3", "flac", "opus", "ac3", "eac3", "truehd", "dts"),
        hlsAdaptive = true,
        hlsAudioRenditions = true,
    )

    private fun directPlayAudio(profile: String): List<String> =
        Regex("\"Type\":\"Video\",\"VideoCodec\":\"[^\"]*\",\"AudioCodec\":\"([^\"]*)\"").find(profile)!!.groupValues[1].split(',')

    @Test
    fun anOlderAppThatReportsNothingIsNegotiatedExactlyAsBefore() {
        assertSame(android, forPlatformAudio(android))
        assertTrue(missingPlatformAudio(android).isEmpty())
    }

    @Test
    fun aDeviceWithBothDecodersKeepsEverything() {
        val withDolby = android.copy(platformAudioDecoders = listOf("ac3", "eac3"))
        assertSame(withDolby, forPlatformAudio(withDolby))
    }

    @Test
    fun aDeviceWithNoAc3DecoderLeavesBothOutOfItsProfile() {
        val noDolby = android.copy(platformAudioDecoders = emptyList(), hlsHevcCapable = true)
        val narrowed = forPlatformAudio(noDolby)
        assertEquals(listOf("aac", "mp3", "flac", "opus", "truehd", "dts"), narrowed.audioCodecs)
        assertFalse(narrowed.hlsHevc)
        val profile = deviceProfile(narrowed)
        assertFalse("ac3" in directPlayAudio(profile))
        assertFalse("eac3" in directPlayAudio(profile))
        // R297's transcode audio is the segment's list ∩ the declared one, so AC-3 is never copied into a stream either.
        assertFalse(Regex("\"TranscodingProfiles\":\\[[^\\]]*\"AudioCodec\":\"[^\"]*ac3").containsMatchIn(profile))
    }

    @Test
    fun onlyTheMissingOneLeaves() {
        val ac3Only = android.copy(platformAudioDecoders = listOf("ac3"))
        val narrowed = forPlatformAudio(ac3Only)
        assertTrue("ac3" in narrowed.audioCodecs)
        assertFalse("eac3" in narrowed.audioCodecs)
    }

    @Test
    fun anAc3DeviceOnAnHevcCapableAppStaysOnTheTsProfileBecauseJellyfinsFmp4StartsAtMinus2048() {
        // DEB-10047 — Jellyfin's fMP4 with a re-encoded AAC track starts its audio at tfdt -2048 and Media3 refuses the
        // first segment of a play from 0:00. The audio-only re-encode is MPEG-TS, whatever the picture's codec.
        val noDolby = android.copy(platformAudioDecoders = emptyList(), hlsHevcCapable = true)
        val narrowed = forPlatformAudio(noDolby)
        assertFalse(narrowed.hlsHevc)
        val profile = deviceProfile(narrowed)
        assertTrue(profile.contains("\"Container\":\"ts\""))
        assertFalse(profile.contains("\"Container\":\"mp4\""))
    }

    @Test
    fun aClientThatSetHlsHevcItselfKeepsIt() {
        // The Mac's player and the Cast receiver ask for fMP4 themselves; narrowing the audio list never clears it.
        val noDolby = android.copy(platformAudioDecoders = emptyList(), hlsHevcCapable = true, hlsHevc = true)
        assertTrue(forPlatformAudio(noDolby).hlsHevc)
    }

    @Test
    fun anAc3PlayOnADeviceThatCannotTakeHevcInHlsStaysOnTheTsProfile() {
        val noDolby = android.copy(platformAudioDecoders = emptyList(), hlsHevcCapable = false)
        assertFalse(forPlatformAudio(noDolby).hlsHevc)
    }

    @Test
    fun theDeclaredNothingGuardIsKept() {
        val declaresNothing = ClientCapabilities(platformAudioDecoders = emptyList())
        assertTrue(forPlatformAudio(declaresNothing).audioCodecs.isEmpty())
    }

    @Test
    fun aDeviceWithoutDolbyPicks314sAddedAacCopyAndNeedsNoEncodeAtAll() {
        // An AC-3 5.1 film that phase 314 gave an AAC "Stereo" copy: the narrowed list makes the original undecodable,
        // so 314's choice lands on the copy, which the device plays directly.
        val noDolby = android.copy(platformAudioDecoders = emptyList(), hlsHevcCapable = true)
        val audio = listOf(
            dev.jellystructure.filefix.JellyfinAudio(1, "ac3", "eng", null, isDefault = true),
            dev.jellystructure.filefix.JellyfinAudio(2, "aac", "eng", dev.jellystructure.filefix.STEREO_NAME, isDefault = false),
        )
        val copy = dev.jellystructure.filefix.copyForDevice(audio, null, forPlatformAudio(noDolby).audioCodecs)
        assertEquals(2, copy)
        // On a device WITH Dolby the original plays and no copy is picked.
        assertEquals(null, dev.jellystructure.filefix.copyForDevice(audio, null, forPlatformAudio(noDolby.copy(platformAudioDecoders = listOf("ac3", "eac3"))).audioCodecs))
    }
}
