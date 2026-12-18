package dev.jellystructure.ravilo.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.Format
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import java.util.concurrent.ConcurrentHashMap

/**
 * DEB-9198 (DEB-9197, FR-R379-2) — platform audio decoders that failed on a track's own sample mime, for this app
 * process only (never persisted: a firmware update can fix a decoder, and one transient failure must not demote it).
 *
 * The video player records a failure when its FR-R379-2 retry fires because a platform audio decoder failed; every
 * later video player in the process then does not offer that decoder for a track with that mime, and FFmpeg takes the
 * track under the unchanged `EXTENSION_RENDERER_MODE_ON`. The key is the **track's own** mime as Media3 reports it
 * for its [Format] (an Atmos track is `audio/eac3-joc`), so a failure on one never touches plain `audio/eac3` or
 * `audio/ac3`. Media3 also asks the selector for a JOC format's fallback mime (`audio/eac3`), so a selector keyed on
 * the mime string it is given could not tell them apart: [selectorFor] closes over the [Format] instead.
 */
object PassedOverAudioDecoders {
    private val passedOver: MutableSet<Pair<String, String>> = ConcurrentHashMap.newKeySet()

    fun record(decoderName: String, sampleMimeType: String) {
        passedOver.add(decoderName to sampleMimeType)
    }

    fun isPassedOver(decoderName: String, sampleMimeType: String?): Boolean =
        sampleMimeType != null && (decoderName to sampleMimeType) in passedOver

    /** [base] without the decoders passed over for [format]'s own mime; [base] itself while nothing is recorded. */
    fun selectorFor(base: MediaCodecSelector, format: Format): MediaCodecSelector {
        val mime = format.sampleMimeType
        if (mime == null || passedOver.isEmpty()) return base
        return MediaCodecSelector { mimeType, secure, tunneling ->
            base.getDecoderInfos(mimeType, secure, tunneling).filterNot { isPassedOver(it.name, mime) }
        }
    }

    /** For tests: a process starts with nothing passed over. */
    internal fun clear() = passedOver.clear()
}

/**
 * The platform audio renderer with [PassedOverAudioDecoders] applied where the [Format] is known: both for the
 * capability question (`supportsFormat`, which decides whether FFmpeg's renderer is the one that gets the track) and
 * for the codec the renderer then creates.
 */
internal class PassingOverAudioRenderer(
    context: Context,
    selector: MediaCodecSelector,
    enableDecoderFallback: Boolean,
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink,
) : MediaCodecAudioRenderer(context, selector, enableDecoderFallback, eventHandler, eventListener, audioSink) {
    override fun supportsFormat(mediaCodecSelector: MediaCodecSelector, format: Format): Int =
        super.supportsFormat(PassedOverAudioDecoders.selectorFor(mediaCodecSelector, format), format)

    override fun getDecoderInfos(
        mediaCodecSelector: MediaCodecSelector,
        format: Format,
        requiresSecureDecoder: Boolean,
    ): MutableList<MediaCodecInfo> =
        super.getDecoderInfos(PassedOverAudioDecoders.selectorFor(mediaCodecSelector, format), format, requiresSecureDecoder)
}
