package dev.jellystructure.ravilo.ui.desktop

import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.ui.DesktopApp
import dev.jellystructure.ravilo.ui.castown.OwnCastHost
import dev.jellystructure.ravilo.ui.castown.OwnCastSender
import dev.jellystructure.ravilo.ui.seams.CastRemoteStatus
import dev.jellystructure.shared.tv.CastCommand
import dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** The Mac's (and Linux's) own Chromecast sender: the shared [OwnCastSender] on the desktop's prefs, discovery and Mac extras. */
internal object CastSenderDesktop : OwnCastSender(DesktopCastHost)

private object DesktopCastHost : OwnCastHost {
    override fun log(line: String) = println("${DesktopLog.stamp()} $line")
    override fun getPref(key: String): String? = DesktopApp.prefs.get(key)
    override fun putPref(key: String, value: String?) = DesktopApp.prefs.put(key, value)
    override val devices: StateFlow<List<CastDevice>> get() = CastDiscovery.devices
    override fun acquire() = CastDiscovery.acquire()
    override fun release() = CastDiscovery.release()
    override val shown: Flow<Boolean> get() = DesktopWindow.shown
    private var activityHeld = false

    override fun holdActivity(on: Boolean) {
        val lib = MacNative.lib ?: return
        if (on == activityHeld) return
        runCatching { lib.ravilo_cast_activity(if (on) 1 else 0) }
            .onSuccess { activityHeld = on; log("cast: activity ${if (on) "held" else "released"}") }
            .onFailure { log("cast: activity unavailable (${it::class.simpleName})") }   // a library from before it
    }

    override fun nowPlaying(st: CastRemoteStatus?) = CastNowPlaying.update(st)
    override fun nowPlayingEnded() = CastNowPlaying.end()
}

/**
 * R330 (FR-R330-7, D4) — while the Mac casts, its Now Playing card is the speaker's (or the TV's): the song, the
 * position, and the media keys going to the receiver — play, pause, next and previous for music, seeking for both.
 */
internal object CastNowPlaying {
    private val json = RaviloWireJsonWithDefaults
    private val target = MacNowPlaying.Target { command, seconds ->
        val sender = CastSenderDesktop
        val st = sender.status.value
        when (command) {
            MacNowPlaying.Command.PLAY -> sender.play()
            MacNowPlaying.Command.PAUSE, MacNowPlaying.Command.STOP -> sender.pause()
            MacNowPlaying.Command.TOGGLE -> if (st?.playing == true) sender.pause() else sender.play()
            MacNowPlaying.Command.NEXT -> sender.send(json.encodeToString(CastCommand.serializer(), CastCommand("next")))
            MacNowPlaying.Command.PREVIOUS -> sender.send(json.encodeToString(CastCommand.serializer(), CastCommand("prev")))
            MacNowPlaying.Command.SEEK_TO -> sender.seekTo((seconds * 1000).toLong())
            MacNowPlaying.Command.SKIP_FORWARD -> sender.seekTo((st?.positionMs ?: 0L) + (seconds * 1000).toLong())
            MacNowPlaying.Command.SKIP_BACK -> sender.seekTo((st?.positionMs ?: 0L) - (seconds * 1000).toLong())
        }
    }
    private var mode: MacNowPlaying.Mode? = null

    fun update(st: CastRemoteStatus?) {
        if (st == null || !st.loaded) { end(); return }
        val wanted = if (st.music) MacNowPlaying.Mode.MUSIC else MacNowPlaying.Mode.FILM
        if (mode != wanted || !MacNowPlaying.owns(target)) { MacNowPlaying.claim(target, wanted); mode = wanted }
        val song = st.queue.getOrNull(st.queueIndex)
        MacNowPlaying.artwork(target, song?.coverUrl?.takeIf { it.startsWith("http") } ?: st.artUrl)
        MacNowPlaying.update(target, song?.title ?: st.title.orEmpty(), song?.artist ?: st.kicker, song?.album,
            st.durationMs.takeIf { it > 0 } ?: -1L, st.positionMs, 1.0, st.playing, video = !st.music)
    }

    fun end() {
        if (mode == null) return
        mode = null
        MacNowPlaying.release(target)
    }
}
