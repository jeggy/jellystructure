package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.seams.SoundPlace
import dev.jellystructure.ravilo.ui.seams.SoundSpeaker
import dev.jellystructure.ravilo.ui.seams.SoundVolume

/*
 * DEB-8494 (FR-1, FR-2, FR-9, FR-11; layout B, owner 2026-12-14) — where a film's sound plays, as the TV's remote draws it. Everything a key or a
 * state decides is a pure function here, as `tvSpeakersKey` is for the music panel, so the D-pad rules are a test and not a hope. The screens
 * only draw what these return.
 */

// ── The row in Audio & Subs, and the level it opens (FR-1) ──

/**
 * *Sound plays on* ends the audio list while the TV sees at least one speaker it can use and the server announced `speaker_sound` (FR-12).
 * Speakers found while the TV is still looking add the row as the first one lands.
 */
fun soundRowShown(capable: Boolean, speakers: List<SoundSpeaker>): Boolean = capable && speakers.isNotEmpty()

/** One row of the picker's second level: *This TV* first (no id), then each speaker by its name. */
data class SoundChoiceRow(
    /** Null is *This TV*. */
    val castDeviceId: String?,
    val name: String,
    /** The row the sound is on now: it carries the tick. */
    val selected: Boolean,
    /** A busy speaker is listed and cannot be chosen. */
    val enabled: Boolean = true,
    /** `cast.busy_with`'s `{app}` — why a disabled row is disabled. */
    val busyApp: String? = null,
)

/** *This TV*, then the speakers in the order the TV found them. A speaker the sound is already on stays choosable-and-marked even if it reads busy (it is ours). */
fun soundChoiceRows(speakers: List<SoundSpeaker>, place: SoundPlace?, thisTv: String): List<SoundChoiceRow> =
    listOf(SoundChoiceRow(null, thisTv, selected = place == null)) + speakers.map { s ->
        val here = place?.castDeviceId == s.castDeviceId
        SoundChoiceRow(s.castDeviceId, s.name, selected = here, enabled = here || s.busyApp == null, busyApp = s.busyApp.takeIf { !here })
    }

/** What a key does on the second level. */
sealed interface SoundChoiceAction {
    data class Focus(val index: Int) : SoundChoiceAction
    /** OK on an enabled row; null is *This TV*. */
    data class Choose(val castDeviceId: String?) : SoundChoiceAction
    /** Back returns to the audio list. */
    data object Back : SoundChoiceAction
    /** Consumed, nothing to do (an edge, a busy row). */
    data object Nothing : SoundChoiceAction
}

fun soundChoiceKey(rows: List<SoundChoiceRow>, focus: Int, key: TvKey): SoundChoiceAction = when (key) {
    TvKey.UP -> if (focus > 0) SoundChoiceAction.Focus(focus - 1) else SoundChoiceAction.Nothing
    TvKey.DOWN -> if (focus < rows.lastIndex) SoundChoiceAction.Focus(focus + 1) else SoundChoiceAction.Nothing
    TvKey.OK -> rows.getOrNull(focus)?.takeIf { it.enabled }?.let { SoundChoiceAction.Choose(it.castDeviceId) } ?: SoundChoiceAction.Nothing
    TvKey.BACK -> SoundChoiceAction.Back
    TvKey.LEFT, TvKey.RIGHT, TvKey.OTHER -> SoundChoiceAction.Nothing
}

/**
 * The speakers list changes while the second level is open (one is found, one goes): the new rows are added at the end and focus stays on the
 * row it is on. Returns the index of the row with [castDeviceId] in the new list, else [fallback] clamped.
 */
fun soundChoiceFocusAfter(oldRows: List<SoundChoiceRow>, focus: Int, newRows: List<SoundChoiceRow>): Int {
    val id = oldRows.getOrNull(focus)?.castDeviceId
    val at = newRows.indexOfFirst { it.castDeviceId == id }
    return if (at >= 0) at else focus.coerceIn(0, (newRows.size - 1).coerceAtLeast(0))
}

// ── The Speakers button and its panel (FR-1, FR-9) ──

/** The button shows only while the sound is on a speaker: its appearing and going is how the viewer sees where the sound is. */
fun speakersButtonShown(place: SoundPlace?): Boolean = place != null

/** *Speakers · Stue*: the button's name and the place. */
fun speakersButtonLabel(speakers: String, place: SoundPlace): String = "$speakers · ${place.name}"

const val SOUND_DELAY_MIN_MS = -300
const val SOUND_DELAY_MAX_MS = 300
const val SOUND_DELAY_STEP_MS = 10

/** ◀▶ on the delay row: 10 ms a step inside −300…+300; null when the key moves nothing (the edge, another key). */
fun soundDelayStep(current: Int, key: TvKey): Int? {
    val next = when (key) {
        TvKey.RIGHT -> current + SOUND_DELAY_STEP_MS
        TvKey.LEFT -> current - SOUND_DELAY_STEP_MS
        else -> return null
    }.coerceIn(SOUND_DELAY_MIN_MS, SOUND_DELAY_MAX_MS)
    return next.takeIf { it != current }
}

/** `+40 ms`, `−20 ms`, `+0 ms` when untouched (FR-9). */
fun soundDelayLabel(ms: Int): String = (if (ms < 0) "−" else "+") + kotlin.math.abs(ms) + " ms"

/**
 * The panel for a film's sound on a speaker (frame `tv-sound-b-04`): *Volume*, then one row per room once the sound is on a group (R371's rooms, as the gateway
 * reported them), *Audio delay* and *Add a speaker…* — and, while that row is open, the speakers that can join. There is no *This TV* row in it.
 */
sealed interface FilmSoundRow {
    /** [percent] null = the speaker has not said yet. */
    data class Volume(val percent: Int?, val muted: Boolean) : FilmSoundRow
    /** DEB-8494 (FR-10) — one room of the group: its own level and mute go through the server to the gateway, as music's do (R371). */
    data class Room(val castDeviceId: String, val name: String, val percent: Int?, val muted: Boolean) : FilmSoundRow
    data class Delay(val ms: Int) : FilmSoundRow
    /** Disabled with `group.needs_phone` until a gateway phone is online (FR-10, slice 5). */
    data class AddSpeaker(val enabled: Boolean, val reason: String?) : FilmSoundRow
    /** A speaker the open *Add a speaker…* offers; a busy one is listed and cannot be chosen. */
    data class Candidate(val castDeviceId: String, val name: String, val enabled: Boolean, val busyApp: String? = null) : FilmSoundRow
}

/**
 * [gatewayOnline] is the server's word that an app can reach the speakers (`add_room` among the session's ops, FR-10): the row is enabled only with it.
 * [rooms] are the group's members; fewer than two is one speaker and no room rows. [candidates] are drawn only while the add row is open ([addOpen]).
 */
fun filmSoundRows(
    volume: SoundVolume?, delayMs: Int, gatewayOnline: Boolean = false,
    rooms: List<dev.jellystructure.shared.tv.SessionRoom> = emptyList(), addOpen: Boolean = false, candidates: List<SoundSpeaker> = emptyList(),
): List<FilmSoundRow> = buildList {
    add(FilmSoundRow.Volume(volume?.percent, volume?.muted == true))
    if (rooms.size > 1) rooms.forEach { add(FilmSoundRow.Room(it.castDeviceId, it.name, it.volume, it.muted || it.volume == 0)) }
    add(FilmSoundRow.Delay(delayMs))
    add(FilmSoundRow.AddSpeaker(enabled = gatewayOnline, reason = if (gatewayOnline) null else "group.needs_phone"))
    if (addOpen && gatewayOnline) candidates.forEach { add(FilmSoundRow.Candidate(it.castDeviceId, it.name, enabled = it.busyApp == null, busyApp = it.busyApp)) }
}

/** The TV's own film or episode whose sound is on a speaker: the session *Add a speaker…* and the rooms belong to. */
fun filmSoundSession(sessions: List<dev.jellystructure.shared.tv.SessionView>): dev.jellystructure.shared.tv.SessionView? =
    sessions.firstOrNull { it.here && (it.kind == "film" || it.kind == "episode") && it.sound != null && it.state in setOf("starting", "playing", "paused", "buffering") }

/**
 * The speakers *Add a speaker…* offers (FR-10): those this TV found that are not the place or a room already, and — when the gateway said which speakers it
 * can group ([addable], R371) — only those. A busy one stays in the list, disabled.
 */
fun filmAddCandidates(
    speakers: List<SoundSpeaker>, place: SoundPlace?, rooms: List<dev.jellystructure.shared.tv.SessionRoom>, addable: List<dev.jellystructure.shared.tv.SessionRoom>?,
): List<SoundSpeaker> {
    val inGroup = rooms.map { it.castDeviceId }.toSet() + setOfNotNull(place?.castDeviceId)
    val reachable = addable?.map { it.castDeviceId }?.toSet()
    return speakers.filter { it.castDeviceId !in inGroup && (reachable == null || it.castDeviceId in reachable) }
}

/** The hint line under the panel: the delay row has its own, every other row the shipped one. */
fun filmSoundHintKey(row: FilmSoundRow?): String = if (row is FilmSoundRow.Delay) "sound.keys_delay" else "tv.speakers_keys"

const val FILM_SOUND_VOLUME_STEP = 5

sealed interface FilmSoundAction {
    data class Focus(val index: Int) : FilmSoundAction
    /** The speaker's volume or mute, through the engine (the same road as the remote's volume keys, FR-8). */
    data class Volume(val key: dev.jellystructure.ravilo.ui.seams.TvVolumeKey) : FilmSoundAction
    data class SetDelay(val ms: Int) : FilmSoundAction
    /** A room's level or mute, or an added room: through the server, to the gateway (R371). */
    data class Send(val command: dev.jellystructure.shared.tv.SessionCommandRequest) : FilmSoundAction
    /** OK on an enabled *Add a speaker…*: opens (or closes) the list of speakers that can join. */
    data object ToggleAdd : FilmSoundAction
    data object Close : FilmSoundAction
    data object Nothing : FilmSoundAction
    data object NotConsumed : FilmSoundAction
}

/**
 * What a key does on the film-sound panel. **OK on the delay row does nothing**: the panel's standing OK is mute, and a mute fired from the delay row would
 * surprise (FR-9). OK on a disabled *Add a speaker…* does nothing too; on an enabled one it opens the list, and on a speaker in it adds that one room (FR-10).
 */
fun filmSoundKey(rows: List<FilmSoundRow>, focus: Int, key: TvKey, delayMs: Int): FilmSoundAction {
    val row = rows.getOrNull(focus)
    return when (key) {
        TvKey.UP -> if (focus > 0) FilmSoundAction.Focus(focus - 1) else FilmSoundAction.Nothing
        TvKey.DOWN -> if (focus < rows.lastIndex) FilmSoundAction.Focus(focus + 1) else FilmSoundAction.Nothing
        TvKey.LEFT, TvKey.RIGHT -> when (row) {
            is FilmSoundRow.Volume -> if (row.percent == null) FilmSoundAction.Nothing
                else FilmSoundAction.Volume(if (key == TvKey.RIGHT) dev.jellystructure.ravilo.ui.seams.TvVolumeKey.UP else dev.jellystructure.ravilo.ui.seams.TvVolumeKey.DOWN)
            is FilmSoundRow.Room -> row.percent?.let { level ->
                val next = (level + if (key == TvKey.RIGHT) TV_SPEAKERS_STEP else -TV_SPEAKERS_STEP).coerceIn(0, 100)
                if (next == level) null
                else FilmSoundAction.Send(dev.jellystructure.shared.tv.SessionCommandRequest(op = "set_volume", level = next, castDeviceId = row.castDeviceId))
            } ?: FilmSoundAction.Nothing
            is FilmSoundRow.Delay -> soundDelayStep(delayMs, key)?.let { FilmSoundAction.SetDelay(it) } ?: FilmSoundAction.Nothing
            else -> FilmSoundAction.Nothing
        }
        TvKey.OK -> when (row) {
            is FilmSoundRow.Volume -> FilmSoundAction.Volume(dev.jellystructure.ravilo.ui.seams.TvVolumeKey.MUTE)
            is FilmSoundRow.Room -> FilmSoundAction.Send(dev.jellystructure.shared.tv.SessionCommandRequest(op = "set_mute", muted = !row.muted, castDeviceId = row.castDeviceId))
            is FilmSoundRow.AddSpeaker -> if (row.enabled) FilmSoundAction.ToggleAdd else FilmSoundAction.Nothing
            is FilmSoundRow.Candidate -> if (row.enabled) FilmSoundAction.Send(dev.jellystructure.shared.tv.SessionCommandRequest(op = "add_room", castDeviceId = row.castDeviceId)) else FilmSoundAction.Nothing
            else -> FilmSoundAction.Nothing
        }
        TvKey.BACK -> FilmSoundAction.Close
        TvKey.OTHER -> FilmSoundAction.NotConsumed
    }
}

/** FR-10 — a group's place line for the panel's header: *Stue*, *Stue + Gæsteværelse*, *Stue + 2* (R371's [dev.jellystructure.ravilo.ui.seams.placeLine]). */
fun filmSoundPlaceLine(place: SoundPlace, rooms: List<dev.jellystructure.shared.tv.SessionRoom>): String =
    dev.jellystructure.ravilo.ui.seams.placeLine(
        if (rooms.size > 1) listOf(place.name) + rooms.filter { it.castDeviceId != place.castDeviceId }.map { it.name } else listOf(place.name), null, null, 0L,
    ).first

// ── Chosen for each film (FR-2) ──

/** A speaker that is not PLAYING this long after the start gives the film back to the TV (the engine's `notPlayingMs`), and the line shows this long. */
const val SOUND_START_FALLBACK_MS = 8_000L
const val SOUND_NOTICE_MS = 5_000L

/** How a film opens, for FR-2. */
enum class FilmOpening {
    /** Opened from anywhere: a title card, Home, a search, Continue watching, a remote's start. A new title. */
    NEW_TITLE,
    /** The next episode that plays on from the end of the last one (the countdown, or *Next episode*): the same viewing. */
    NEXT_IN_SITTING,
}

/** Every new title starts on *This TV*; the next episode in a sitting keeps its speaker. Nothing is stored and nothing goes on the wire. */
fun soundForOpening(current: SoundPlace?, opening: FilmOpening): SoundPlace? = when (opening) {
    FilmOpening.NEW_TITLE -> null
    FilmOpening.NEXT_IN_SITTING -> current
}

/** A speaker the sound was started on that has not reached PLAYING [elapsedMs] after the start: the film plays on with the TV's sound. */
fun soundStartFellBack(elapsedMs: Long, playing: Boolean): Boolean = !playing && elapsedMs >= SOUND_START_FALLBACK_MS
