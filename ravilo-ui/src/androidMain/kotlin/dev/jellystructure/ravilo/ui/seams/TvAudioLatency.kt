package dev.jellystructure.ravilo.ui.seams

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack

/**
 * DEB-8494 (FR-16, FR-18) — the TV's own output latency for its built-in sound, ms: what the TV says lies between a sample
 * leaving the mixer and being heard. Null when the audio output gives no timestamp. It blocks for up to [SilentTrackLatency]'s
 * probe time, so it is never called on the application thread.
 */
internal fun interface TvAudioLatency {
    fun measureMs(): Int?
}

/**
 * A silent `AudioTrack`, played just long enough for `getTimestamp()` to settle: the latency is how far the frames the mixer has
 * taken (`playbackHeadPosition`) are ahead of the frame the output says is being presented now. Nothing is heard, and the track
 * is closed again. Whether the number follows the picture mode is QA leg A′'s to find; nothing uses it until then.
 */
internal object SilentTrackLatency : TvAudioLatency {
    private const val RATE = 48_000
    private const val FRAME_BYTES = 4          // 16-bit stereo
    private const val PROBE_NS = 1_500_000_000L
    private const val MAX_WRITES = 400         // a write is 10 ms: the bound holds where a write does not block
    private const val READINGS = 21

    override fun measureMs(): Int? = runCatching { measure() }.getOrNull()

    private fun measure(): Int? {
        val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return null
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(min)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            val silence = ByteArray(RATE / 100 * FRAME_BYTES)
            val stamp = AudioTimestamp()
            val readings = ArrayList<Double>()
            track.play()
            val until = System.nanoTime() + PROBE_NS
            var writes = 0
            while (System.nanoTime() < until && writes++ < MAX_WRITES && readings.size < READINGS) {
                if (track.write(silence, 0, silence.size) < 0) return null
                // A timestamp from the first tenth of a second is the output still starting.
                if (!track.getTimestamp(stamp) || stamp.framePosition < RATE / 10) continue
                val presented = stamp.framePosition + (System.nanoTime() - stamp.nanoTime) * RATE / 1e9
                val taken = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                readings += (taken - presented) * 1000.0 / RATE
            }
            if (readings.isEmpty()) return null
            return Math.round(readings.sorted()[readings.size / 2]).toInt()
        } finally {
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }
}
