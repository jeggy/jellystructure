package dev.jellystructure.ravilo.ui.seams

import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer.DecoderInitializationException

/**
 * R379 (FR-R379-2, FR-R379-2a, DEB-9242) — what counts as "a platform decoder failed" for the retry that rebuilds the
 * engine preferring FFmpeg: a codec that was created and then failed ([MediaCodecDecoderException]), or an **audio**
 * renderer that could not create one ([DecoderInitializationException]). The second is what a start gets once the
 * platform decoder has been passed over for the track's mime: Media3 maps a Matroska E-AC-3 track to a renderer by the
 * `audio/eac3` the container header declares, and the track only turns out to be `audio/eac3-joc` at its first sample,
 * so the platform audio renderer is still handed it and finds no decoder to build. Video is left out: its renderers
 * never use FFmpeg, so a rebuild would not change anything.
 */
internal fun isPlatformDecoderFailure(error: PlaybackException): Boolean =
    error.cause is MediaCodecDecoderException || isAudioDecoderInitFailure(error)

internal fun isAudioDecoderInitFailure(error: PlaybackException): Boolean =
    error.cause is DecoderInitializationException &&
        (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType?.let(MimeTypes::isAudio) == true

/** The platform decoder's name when the failure names one (an init failure with no decoder built has none). */
internal fun failedDecoderName(error: PlaybackException): String? =
    (error.cause as? MediaCodecDecoderException)?.codecInfo?.name
        ?: (error.cause as? DecoderInitializationException)?.codecInfo?.name

/**
 * R379 (FR-R379-2b, DEB-11765) — an **audio** renderer whose output refused the track: the sink could not be configured
 * ([AudioSink.InitializationException], e.g. a passthrough the TV's audio output rejects) or refused a write
 * ([AudioSink.WriteException]). No platform decoder failed, so there is no decoder to record; the retry is the same one.
 */
internal fun isAudioSinkFailure(error: PlaybackException): Boolean =
    (error.cause is AudioSink.InitializationException || error.cause is AudioSink.WriteException) &&
        (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType?.let(MimeTypes::isAudio) == true
