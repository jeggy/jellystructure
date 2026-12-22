package dev.jellystructure.ravilo.ui.seams

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import kotlin.math.abs

/** What the bridge needs of the TV's `STREAM_MUSIC`: a test fakes it. */
internal interface MusicStream {
    /** The platform hands the volume to a soundbar or receiver (HDMI-CEC): there is no level to park. */
    fun fixed(): Boolean
    fun max(): Int
    fun index(): Int
    fun muted(): Boolean
    fun setIndex(index: Int)
    fun setMuted(muted: Boolean)
    /** [onChange] on every change of the stream (any thread); returns the stop. */
    fun listen(onChange: () -> Unit): () -> Unit
}

/**
 * DEB-8494 (FR-8, amended 2026-12-22, DEB-10089) — the remote's volume keys while the sound is on a speaker. On a BRAVIA they reach neither the
 * app nor the media session: the window manager hands them to the audio service, which moves the TV's own `STREAM_MUSIC`. So the stream is
 * *parked* in the middle, unmuted, and every move away from the middle is a key: above is up, below is down, muted is mute. The key goes to
 * [onKey] (the speaker's), and the stream is put back in the middle at once so the next key has room both ways.
 *
 * [release] puts the level and the mute back as they were. Everything runs on [handler]'s thread.
 */
internal class TvVolumeKeyBridge(
    private val stream: MusicStream,
    private val handler: Handler,
    private val onKey: (TvVolumeKey) -> Unit,
    private val log: (String) -> Unit = ::sessionLog,
) {
    private var stop: (() -> Unit)? = null
    private var park = 0
    private var savedIndex = 0
    private var savedMuted = false

    /** Park the stream. No-op when parked, when the volume is fixed, or when the stream has no room for both directions. */
    fun engage() {
        if (parked) return
        if (stream.fixed()) { log("SOUND: the TV's volume is fixed (HDMI-CEC): the volume keys are not read from its stream"); return }
        val max = stream.max()
        if (max < 2) return
        // A muted stream reads 0; unmuted, it brings its own level back (the BRAVIAs, QA DEB-10092): that is the level to keep.
        savedMuted = stream.muted()
        if (savedMuted) stream.setMuted(false)
        savedIndex = stream.index()
        park = max / 2
        stream.setIndex(park)
        parked = true
        stop = stream.listen { handler.post(::changed) }
        log("SOUND: the TV's volume keys are the speaker's: the stream is parked at $park of $max (was $savedIndex${if (savedMuted) ", muted" else ""})")
    }

    /** Put the stream back as it was. */
    fun release() {
        if (!parked) return
        stop?.invoke(); stop = null
        parked = false
        if (!stream.fixed()) {
            stream.setIndex(savedIndex)
            if (savedMuted) stream.setMuted(true)
        }
        log("SOUND: the TV's volume is back at $savedIndex${if (savedMuted) ", muted" else ""}")
    }

    private fun changed() {
        if (!parked) return
        if (stream.muted()) {
            stream.setMuted(false)
            stream.setIndex(park)
            onKey(TvVolumeKey.MUTE)
            return
        }
        val delta = stream.index() - park
        if (delta == 0) return   // the echo of our own put-back
        repeat(minOf(abs(delta), MAX_STEPS_AT_ONCE)) { onKey(if (delta > 0) TvVolumeKey.UP else TvVolumeKey.DOWN) }
        stream.setIndex(park)
    }

    companion object {
        private const val MAX_STEPS_AT_ONCE = 4

        /** The stream is parked: the TV's level is not the viewer's, so it is not reported to the remotes (R357, *—*). */
        @Volatile var parked = false
            private set
    }
}

/** The TV's real `STREAM_MUSIC`. */
internal class AudioMusicStream(private val context: Context) : MusicStream {
    private val audio: AudioManager? = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    override fun fixed(): Boolean { val a = audio ?: return true; return runCatching { a.isVolumeFixed }.getOrDefault(false) }
    override fun max() = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
    override fun index() = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
    override fun muted() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && runCatching { audio?.isStreamMute(AudioManager.STREAM_MUSIC) }.getOrNull() == true
    override fun setIndex(index: Int) { runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0) } }
    override fun setMuted(muted: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        runCatching { audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0) }
    }

    override fun listen(onChange: () -> Unit): () -> Unit {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val stream = intent?.getIntExtra(TvStreamVolume.EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_MUSIC) ?: return
                if (stream == AudioManager.STREAM_MUSIC) onChange()
            }
        }
        val filter = IntentFilter().apply { addAction(TvStreamVolume.VOLUME_CHANGED_ACTION); addAction(STREAM_MUTE_CHANGED_ACTION) }
        val ok = runCatching { context.registerReceiver(receiver, filter) }.isSuccess
        return { if (ok) runCatching { context.unregisterReceiver(receiver) } }
    }

    private companion object { const val STREAM_MUTE_CHANGED_ACTION = "android.media.STREAM_MUTE_CHANGED_ACTION" }
}
