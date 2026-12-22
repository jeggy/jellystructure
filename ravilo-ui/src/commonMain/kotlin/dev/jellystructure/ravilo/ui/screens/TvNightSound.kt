package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.shared.tv.ClientCapabilities
import dev.jellystructure.shared.tv.PrewarmRequest
import dev.jellystructure.shared.tv.RememberedChoice
import dev.jellystructure.shared.tv.StreamTicket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * DEB-10059 (FR-1, FR-2, FR-4, FR-10, FR-11) — Night sound on the Android TV: one switch in the film player's Audio & Subs that asks the
 * server for voices up and loud moments down. Everything a key or a state decides is a pure function here, as DEB-8494's
 * `TvSoundChoice.kt` is for *Sound plays on*; the screen only draws what these return.
 */

// ── FR-1: when the row is there, and where ──

/**
 * The row shows on the Android TV ([tv]) in the film player's Audio & Subs ([filmPlayer]: never live TV, radio or music), and only where the
 * server's `/api/health` listed `night_sound` ([served]). A new app against an old server shows no switch.
 */
fun nightSoundRowShown(tv: Boolean, served: Boolean, filmPlayer: Boolean = true): Boolean = tv && served && filmPlayer

/** The rows after the audio tracks, in order. *Sound plays on* (DEB-8494) stays the row that ends the list. */
enum class AudioTailRow { NIGHT_SOUND, SOUND_PLAYS_ON }

fun audioTailRows(nightSound: Boolean, soundPlaysOn: Boolean): List<AudioTailRow> = buildList {
    if (nightSound) add(AudioTailRow.NIGHT_SOUND)
    if (soundPlaysOn) add(AudioTailRow.SOUND_PLAYS_ON)
}

/** The tail row at the audio list's index [idx], after [groups] language rows; null for a language row or past the end. */
fun audioTailRowAt(tail: List<AudioTailRow>, groups: Int, idx: Int): AudioTailRow? = if (idx < groups) null else tail.getOrNull(idx - groups)

/** `on` / `off`: the existing top-level words, drawn where *Sound plays on* draws the place. */
fun nightSoundValueKey(on: Boolean): String = if (on) "on" else "off"

// ── FR-10: honest when it cannot ──

/** The TV asked for it and the ticket says the stream does not carry it. */
fun nightSoundUnavailable(on: Boolean, ticket: StreamTicket?): Boolean = on && ticket != null && !ticket.nightSound

/** The small line under the label: *Voices up, loud moments down*, or *Not available for this title* (FR-10). */
fun nightSoundHintKey(on: Boolean, ticket: StreamTicket?): String =
    if (nightSoundUnavailable(on, ticket)) "sound.night_unavailable" else "sound.night_hint"

// ── FR-11: OK on the row ──

/** What OK does: the value it stores, and whether the stream is asked for again with it. */
data class NightSoundFlip(val on: Boolean, val restream: Boolean)

/** OK flips the value; it restreams unless the current ticket already says the new value (nothing to change, or no stream to change). */
fun nightSoundFlip(on: Boolean, ticket: StreamTicket?): NightSoundFlip {
    val next = !on
    return NightSoundFlip(next, restream = ticket != null && ticket.nightSound != next)
}

// ── FR-4: what a request carries ──

/** Only the Android TV sends it, only to a server that announced it, and only while it is on: every other client's body is today's. */
fun nightSoundForRequest(tv: Boolean, served: Boolean, on: Boolean): Boolean = tv && served && on

/**
 * 309's early encode for Play. A prewarm made for a Cast device ([castDeviceId]) is the receiver's play, whose start never carries the
 * field (FR-9), so it never carries it either: the server would not adopt a prewarm made with the other value (FR-6).
 */
fun prewarmRequest(itemId: String, capabilities: ClientCapabilities, remembered: RememberedChoice?, castDeviceId: String?, nightSound: Boolean): PrewarmRequest =
    PrewarmRequest(itemId, capabilities, audioLanguage = remembered?.audioLanguage, audioVariant = remembered?.audioVariant,
        castDeviceId = castDeviceId, nightSound = nightSound && castDeviceId == null)

// ── FR-2: the switch, remembered on the TV ──

/**
 * The switch's state: [on] is kept on the device ([load], [save]: beside [PlaybackPrefsStore]'s, for every profile, never sent to the server
 * except as the request field); [served] is what `/api/health` said. A failed read is Off (the default).
 */
open class NightSoundSwitch(private val load: () -> Boolean, private val save: (Boolean) -> Unit, val tv: () -> Boolean) {
    private val _served = MutableStateFlow(false)
    val served: StateFlow<Boolean> = _served.asStateFlow()
    fun setServed(served: Boolean) { _served.value = served }

    private val _on: MutableStateFlow<Boolean> by lazy { MutableStateFlow(runCatching(load).getOrDefault(false)) }
    val on: StateFlow<Boolean> get() = _on

    fun set(on: Boolean) {
        _on.value = on
        runCatching { save(on) }
    }

    /** FR-1 — the row is there (the film player's own). */
    val rowShown: Boolean get() = nightSoundRowShown(tv(), _served.value)

    /** FR-4 — the value a stream request carries now. */
    fun forRequest(): Boolean = nightSoundForRequest(tv(), _served.value, on.value)
}

/** The TV's one switch. */
object NightSound : NightSoundSwitch(
    load = { PlaybackPrefsStore.nightSound() },
    save = { PlaybackPrefsStore.setNightSound(it) },
    tv = { isTvPlatform },
)
