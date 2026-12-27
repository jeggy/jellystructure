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
    /** The park the app began and has not released, kept on disk so a start after a crash can put the level back (DEB-11123); null when none. */
    fun recorded(): ParkedLevel? = null
    /** Keep [parked] on disk before the stream is moved, or forget it (null) once it is put back. */
    fun record(parked: ParkedLevel?) {}
}

/** The level the TV had before the park ([saved], [muted]) and where the app parked it ([park]). */
internal data class ParkedLevel(val saved: Int, val muted: Boolean, val park: Int)

/**
 * DEB-8494 (FR-8, amended 2026-12-22, DEB-10089) — the remote's volume keys while the sound is on a speaker. On a BRAVIA they reach neither the
 * app nor the media session: the window manager hands them to the audio service, which moves the TV's own `STREAM_MUSIC`. So the stream is
 * *parked* low, unmuted, and every move away from the park level is a key: above is up, below is down, muted is mute. The key goes to
 * [onKey] (the speaker's), and the stream is put back at the park level at once so the next key has room both ways.
 *
 * DEB-11123 (FR-8, amended 2026-12-27): the park level is low ([parkLevel]), never the middle, and the level before the park is kept on disk
 * until [release], so an app that ends without one is put right by [restoreLeftover] on its next start.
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
        restoreLeftover(stream, log)   // a park an earlier run left: put it back first, so the level kept below is the viewer's
        // A muted stream reads 0; unmuted, it brings its own level back (the BRAVIAs, QA DEB-10092): that is the level to keep.
        savedMuted = stream.muted()
        if (savedMuted) stream.setMuted(false)
        savedIndex = stream.index()
        park = parkLevel(max, savedIndex)
        stream.record(ParkedLevel(savedIndex, savedMuted, park))   // before the stream moves: a kill from here on is put right at the next start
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
        stream.record(null)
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

        /**
         * Where the stream is parked: 5 % of its range (5 of 100), at least 2 and never above the level the TV had, so it is never left louder than
         * it was. 2 is the floor because a *down* from the park must still land on a level above 0, which a TV may read as mute. A TV that was at
         * 0 or 1 is therefore left at 2 by a kill. Never the top step, so an *up* has room.
         */
        internal fun parkLevel(max: Int, saved: Int): Int {
            val floor = minOf(2, max - 1)
            return minOf(saved, maxOf(floor, max / 20)).coerceIn(floor, max - 1)
        }

        /**
         * An earlier run began a park and never released it (killed, crashed, power lost): if the TV is still at the park level the app left,
         * put the level and the mute back. A level the viewer has moved since is theirs and stays. Either way the record goes.
         */
        internal fun restoreLeftover(stream: MusicStream, log: (String) -> Unit = ::sessionLog) {
            val left = stream.recorded() ?: return
            if (!stream.fixed() && !stream.muted() && stream.index() == left.park) {
                stream.setIndex(left.saved)
                if (left.muted) stream.setMuted(true)
                log("SOUND: the TV's volume was left at ${left.park} by a run that did not release it: put back at ${left.saved}${if (left.muted) ", muted" else ""}")
            }
            stream.record(null)
        }

        /** The stream is parked: the TV's level is not the viewer's, so it is not reported to the remotes (R357, *—*). */
        @Volatile var parked = false
            private set
    }
}

/** DEB-11123 — on the app's start: put a park an earlier run never released back. Nothing while this process holds a park of its own. */
fun restoreTvVolumeLeftover(context: Context) {
    if (TvVolumeKeyBridge.parked) return
    TvVolumeKeyBridge.restoreLeftover(AudioMusicStream(context))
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

    private val prefs get() = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun recorded(): ParkedLevel? = runCatching {
        val p = prefs
        if (!p.contains(KEY_PARK)) null else ParkedLevel(p.getInt(KEY_SAVED, 0), p.getBoolean(KEY_MUTED, false), p.getInt(KEY_PARK, 0))
    }.getOrNull()

    /** `commit()`, not `apply()`: the write has to be on disk before the stream moves, for a kill that comes right after. */
    override fun record(parked: ParkedLevel?) {
        runCatching {
            prefs.edit().apply {
                if (parked == null) clear() else { putInt(KEY_SAVED, parked.saved); putBoolean(KEY_MUTED, parked.muted); putInt(KEY_PARK, parked.park) }
            }.commit()
        }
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

    private companion object {
        const val STREAM_MUTE_CHANGED_ACTION = "android.media.STREAM_MUTE_CHANGED_ACTION"
        const val PREFS = "ravilo_tv_park"
        const val KEY_SAVED = "saved"
        const val KEY_MUTED = "muted"
        const val KEY_PARK = "park"
    }
}
