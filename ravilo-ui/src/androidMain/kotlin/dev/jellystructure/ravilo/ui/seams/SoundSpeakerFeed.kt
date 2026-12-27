package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.ui.RaviloAppContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * DEB-8494 (FR-1) — the speakers a film's sound can go to: what the TV's own Cast discovery has found that our receiver can run on ([AndroidCastDiscovery.reachable],
 * never a group, never this device), of kind `speaker`. A display (a Nest Hub, another TV) is never offered. [busyApp] is the app another sender left running on it
 * (*Busy · Spotify*); our own receiver's name and Ravilo itself are not busy — a device already running ours is joined, never refused.
 */
internal fun soundSpeakersOf(reachable: List<CastDevice>, ourReceiverName: String?): List<SoundSpeaker> = reachable
    .filter { it.kind == "speaker" }
    .map { d ->
        val app = d.runningApp?.trim()?.takeIf { it.isNotEmpty() && !it.equals("Ravilo", ignoreCase = true) && !it.equals(ourReceiverName?.trim(), ignoreCase = true) }
        SoundSpeaker(d.id, d.name, busyApp = app)
    }

/**
 * DEB-10906 (FR-22) — [reachable] with the speakers it lost in the last 30 s kept, each from its last record, after the others: a row of the picker does not vanish
 * (and take the focus with it) for the 2 s the discovery needs to find the speaker again. [gone] is [RecentDevices.gone] of the same list.
 */
internal fun soundSpeakersWithRecent(reachable: List<CastDevice>, gone: List<CastDevice>, ourReceiverName: String?): List<SoundSpeaker> =
    soundSpeakersOf(reachable, ourReceiverName) + soundSpeakersOf(gone, ourReceiverName)

/** Keeps [TvSpeakerSound.speakers] current from the discovery (which runs only while the app is on screen, R293, so the list empties when it stops). */
internal object SoundSpeakerFeed {
    private var started = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var expiry: Job? = null

    @Synchronized fun ensure() {
        if (started) return
        started = true
        scope.launch { AndroidCastDiscovery.reachable.collect { publish(it) } }
    }

    @Synchronized private fun publish(reachable: List<CastDevice>) {
        val (gone, leftMs) = AndroidCastDiscovery.recent.gone(reachable)
        TvSpeakerSound.setSpeakers(soundSpeakersWithRecent(reachable, gone, AndroidCastDiscovery.ourDisplayName))
        // The last record of a speaker the discovery lost goes at the end of its 30 s, if it has not been found again by then.
        expiry?.cancel()
        expiry = leftMs?.let { ms -> scope.launch { delay(ms + 50); publish(reachable) } }
    }
}

/** FR-9 — the Audio delay kept per speaker (the Cast device id) on this TV. Nothing is sent to the server. */
internal interface SpeakerDelays {
    fun get(castDeviceId: String): Int
    fun set(castDeviceId: String, ms: Int)

    companion object {
        val prefs: SpeakerDelays = object : SpeakerDelays {
            private val p get() = RaviloAppContext.get().getSharedPreferences("ravilo_sound", android.content.Context.MODE_PRIVATE)
            override fun get(castDeviceId: String): Int = runCatching { p.getInt("delay_$castDeviceId", 0) }.getOrDefault(0)
            override fun set(castDeviceId: String, ms: Int) { runCatching { p.edit().putInt("delay_$castDeviceId", ms).apply() } }
        }
    }
}
