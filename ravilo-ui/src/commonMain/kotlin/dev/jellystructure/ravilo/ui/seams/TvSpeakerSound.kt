package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.SoundStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** DEB-8494 (FR-8) — a sound key of the TV's remote. */
enum class TvVolumeKey { UP, DOWN, MUTE }

/** DEB-8494 (FR-7) — the question after a speaker dropped: the film is paused where the speaker reached. */
data class SpeakerDrop(val speaker: String)

/** DEB-8494 (FR-1, FR-11) — the speaker a film's sound plays on; absent (null) is *This TV*. */
data class SoundPlace(val castDeviceId: String, val name: String)

/** DEB-9814 (FR-17) — the two models a sound request names so the answer can carry the correction viewers have taught for that pair: the TV's `Build.MODEL` and the speaker's TXT `md`. */
data class SoundModels(val tvModel: String, val speakerModel: String)

/** DEB-8494 (FR-1) — a speaker the TV can put the sound on: a Cast device of kind speaker with our receiver available. [busyApp] is the app another sender left running on it. */
data class SoundSpeaker(val castDeviceId: String, val name: String, val busyApp: String? = null)

/**
 * DEB-10906 (DEB-8494 FR-20) — why a start of the sound on a speaker did not get going. [word] is what FR-21's report and the logs carry; [group] is the one line the
 * viewer reads for it (the speaker can't be reached or launched, didn't answer, the server couldn't make the sound, didn't start playing, isn't in the list).
 */
enum class SoundFailureCause(val word: String, val group: SoundFailureGroup) {
    LAUNCH_FAILED("launch_failed", SoundFailureGroup.UNREACHABLE),
    NO_PONG("no_pong", SoundFailureGroup.NO_ANSWER),
    NO_APP_ID("no_app_id", SoundFailureGroup.SERVER),
    NO_SOURCE("no_source", SoundFailureGroup.SERVER),
    STREAM_REQUEST_FAILED("stream_request_failed", SoundFailureGroup.SERVER),
    NO_STREAM("no_stream", SoundFailureGroup.SERVER),
    NOT_PLAYING("not_playing", SoundFailureGroup.NOT_PLAYING),
    NO_LOCK("no_lock", SoundFailureGroup.NOT_PLAYING),
    NOT_LISTED("not_listed", SoundFailureGroup.NOT_LISTED),
    ROOM_NOT_SEEN("room_not_seen", SoundFailureGroup.NOT_LISTED),
}

/** DEB-10906 (FR-20) — the viewer's lines, one string key each (FR-23). */
enum class SoundFailureGroup(val key: String) {
    UNREACHABLE("sound.fail_unreachable"),
    NO_ANSWER("sound.fail_no_answer"),
    SERVER("sound.fail_server"),
    NOT_PLAYING("sound.fail_not_playing"),
    NOT_LISTED("sound.fail_not_listed"),
}

/**
 * DEB-8494 (FR-2) — the 5-second line when a speaker did not start. DEB-10906 (FR-20): the line is the [cause]'s group's; a notice with no cause (an older caller)
 * is the shipped *{speaker} isn't available — sound is on the TV*, which is never retyped.
 */
data class SpeakerNotice(val speaker: String, val cause: SoundFailureCause? = null) {
    val key: String get() = cause?.group?.key ?: "sound.speaker_unavailable"
}

/** DEB-8494 (FR-8) — the speaker's level as the engine last set it; [muted] is the speaker's own flag. */
data class SoundVolume(val percent: Int, val muted: Boolean)

/**
 * DEB-10281 (FR-8) — what the player draws under a volume key (frame `shared-07`): the speaker's name and its level. [revision] counts the keys, so a key
 * that changes nothing (up at 100 %) still shows the readout again.
 */
data class VolumeReadout(val speaker: String, val volume: SoundVolume, val revision: Int)

/** The readout's line for the level: the percent, or *Muted* when the speaker's own flag is on (the Speakers panel's wording). */
fun volumeReadoutPercent(v: SoundVolume, mutedLabel: String): String = if (v.muted) mutedLabel else "${v.percent} %"

/** DEB-10445 (FR-13) — the log line of a readout the player drew, so a test can time a key's `SOUND: volume|mute|unmute` line against the picture. */
fun volumeReadoutLine(r: VolumeReadout): String = "SOUND: readout drawn for ${r.speaker}: ${if (r.volume.muted) "muted" else "${r.volume.percent}%"}"

/**
 * DEB-8494 (FR-6..FR-8) — where the player screen meets the engine that plays a film's sound on a Cast speaker. Only Android TV has an
 * engine ([controls] stays null elsewhere), so every other platform sees nothing here.
 */
object TvSpeakerSound {
    /** What the engine calls when it needs the stream for the picked track of the film now playing (the screen sets it per film). */
    @kotlin.concurrent.Volatile var source: (suspend (audioStreamIndex: Int?) -> SoundStream?)? = null

    /** DEB-9814 (FR-17) — the models [source]'s request names; the host sets them just before it asks, and null (a group, a speaker with no model) names none. */
    @kotlin.concurrent.Volatile var soundModels: SoundModels? = null

    /** DEB-10906 (FR-21) — where a failed start, a drop, a fall-back and a lock are told to the server (the screen sets it per film); null = nowhere (a play from a download). */
    @kotlin.concurrent.Volatile var reporter: (suspend (dev.jellystructure.shared.tv.SoundReport) -> Unit)? = null

    /** The engine's side of the question and of the remote's sound keys; set by the Android player while it holds an engine. */
    interface Controls {
        /** True when the key was the speaker's: handled, and the player consumes it. False on *This TV*: the key passes through untouched. */
        fun volumeKey(key: TvVolumeKey): Boolean
        /** The sound is on a speaker now (a key's release is consumed with its press). */
        fun holdsSound(): Boolean
        fun playOnTv()
        fun tryAgain()
        fun dismissDrop()
    }
    @kotlin.concurrent.Volatile var controls: Controls? = null

    /** The choice's door (slice 4): Audio & Subs' *Sound plays on* and the Speakers panel's *Audio delay* act through it. Set by the Android TV's player. */
    interface Chooser {
        /** The sound goes to [castDeviceId] from where the film is now; null puts it back on the TV. */
        fun chooseSpeaker(castDeviceId: String?)
        /** The delay on top of the automatic value, −300…+300 ms in 10 ms steps (FR-9), kept per speaker on this TV. */
        fun setDelay(ms: Int)
        /** DEB-8494 (FR-10) — the panel sent *add_room* or *remove_room*: the receiver is about to move onto (or off) a group, and the engine follows it. */
        fun roomOpSent()
    }
    @kotlin.concurrent.Volatile var chooser: Chooser? = null

    private val _place = MutableStateFlow<SoundPlace?>(null)
    /** Where the film's sound is now: a speaker, or null for *This TV*. The Speakers button, the picker's row and the session's `sound` all read this. */
    val place: StateFlow<SoundPlace?> = _place.asStateFlow()
    fun setPlace(p: SoundPlace?) { _place.value = p }

    private val _speakers = MutableStateFlow<List<SoundSpeaker>>(emptyList())
    /** The speakers the TV's own discovery finds that our receiver can run on (FR-1). */
    val speakers: StateFlow<List<SoundSpeaker>> = _speakers.asStateFlow()
    fun setSpeakers(list: List<SoundSpeaker>) { _speakers.value = list }

    private val _capable = MutableStateFlow(false)
    /** The server announced `speaker_sound` (FR-12). Without it the TV shows no speaker rows. */
    val capable: StateFlow<Boolean> = _capable.asStateFlow()
    fun setCapable(on: Boolean) { _capable.value = on }

    private val _rooms = MutableStateFlow<List<dev.jellystructure.shared.tv.SessionRoom>>(emptyList())
    /** DEB-8494 (FR-10) — the rooms of the group the sound is on, as the gateway reported them to the server (the TV's own session's `rooms`); empty on one speaker. */
    val rooms: StateFlow<List<dev.jellystructure.shared.tv.SessionRoom>> = _rooms.asStateFlow()
    fun setRooms(list: List<dev.jellystructure.shared.tv.SessionRoom>) { _rooms.value = list }

    private val _notice = MutableStateFlow<SpeakerNotice?>(null)
    val notice: StateFlow<SpeakerNotice?> = _notice.asStateFlow()
    fun showNotice(n: SpeakerNotice?) { _notice.value = n }

    private val _delayMs = MutableStateFlow(0)
    /** The Audio delay of the speaker the sound is on (0 on *This TV*). */
    val delayMs: StateFlow<Int> = _delayMs.asStateFlow()
    fun setDelayShown(ms: Int) { _delayMs.value = ms }

    private val _delayVote = MutableStateFlow<dev.jellystructure.shared.tv.SoundDelayVote?>(null)
    /** DEB-9814 (FR-17) — this sitting's Audio delay once it has settled (20 min of play, no further change); the film's session report carries it. Null before and after any change. */
    val delayVote: StateFlow<dev.jellystructure.shared.tv.SoundDelayVote?> = _delayVote.asStateFlow()
    fun setDelayVote(v: dev.jellystructure.shared.tv.SoundDelayVote?) { _delayVote.value = v }

    private val _volume = MutableStateFlow<SoundVolume?>(null)
    val volume: StateFlow<SoundVolume?> = _volume.asStateFlow()
    fun setVolumeShown(v: SoundVolume?) { _volume.value = v }

    private val _readout = MutableStateFlow<VolumeReadout?>(null)
    /** DEB-10281 (FR-8) — non-null from a volume key while the sound is on a speaker, until its 2.5 s are over ([readoutTimedOut]) or the sound is back on the TV ([hideReadout]). */
    val readout: StateFlow<VolumeReadout?> = _readout.asStateFlow()
    /** The keys counted, across hides: a readout's revision is never used twice, so a timer can tell its own readout from a later key's. */
    @kotlin.concurrent.Volatile private var readoutKeys = 0
    /** The engine took a volume key as the speaker's: the readout shows the level [volume] now holds, under the speaker's name. */
    fun noteVolumeKey() {
        val place = _place.value ?: return
        val v = _volume.value ?: return
        _readout.value = VolumeReadout(place.name, v, ++readoutKeys)
    }
    fun hideReadout() { _readout.value = null }
    /**
     * DEB-10445 (FR-8, am. 2026-12-24) — the 2.5 s of the key numbered [revision] are over: its readout goes. A later key's stays; its own timer
     * hides it. (The old timer hid whatever was showing, so a key that landed as the timer ran out lost its readout at once.)
     */
    fun readoutTimedOut(revision: Int) {
        val r = _readout.value ?: return
        if (r.revision == revision) _readout.compareAndSet(r, null)
    }

    private val _drop = MutableStateFlow<SpeakerDrop?>(null)
    /** Non-null while the film is paused on the drop question (FR-7). */
    val drop: StateFlow<SpeakerDrop?> = _drop.asStateFlow()
    fun showDrop(d: SpeakerDrop?) { _drop.value = d }
}
