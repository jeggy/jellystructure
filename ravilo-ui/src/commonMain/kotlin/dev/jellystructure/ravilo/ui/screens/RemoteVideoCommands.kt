package dev.jellystructure.ravilo.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import dev.jellystructure.ravilo.ui.RemoteControl
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.seams.CastChannelVideo
import dev.jellystructure.ravilo.ui.seams.CastVideoSnapshot
import dev.jellystructure.ravilo.ui.seams.PlayerAudioTrack
import dev.jellystructure.ravilo.ui.seams.PlayerSubtitleTrack
import dev.jellystructure.ravilo.ui.seams.RaviloPlayer
import dev.jellystructure.ravilo.ui.sessions.queueRevOf
import dev.jellystructure.ravilo.ui.seams.TvCastChannel
import dev.jellystructure.shared.tv.CastTrack
import dev.jellystructure.shared.tv.RemotePlayer
import dev.jellystructure.shared.tv.SessionQueueReport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * R354 (FR-R354-3/-4) — while the film player is composed, it is the player remote commands drive (the Jellyfin
 * dashboard, Home Assistant, a phone remote). Each command calls what the player's own control calls: the play button
 * ([togglePlay], only when the state differs — a stale or repeated command is harmless), the scrubber ([seekTo]), the
 * skip buttons ([skip]), Back ([stop]), the next-up card's *Play now* ([next]) and the episode list ([previous]).
 * Its own composable, so `PlayerScreen`'s method stays the size R258's register-count verifier allows.
 */
@Composable
internal fun RemoteVideoCommands(
    player: RaviloPlayer,
    onInput: () -> Unit,
    isPlaying: () -> Boolean,
    togglePlay: () -> Unit,
    seekTo: (Long) -> Unit,
    skip: (Long) -> Unit,
    stop: () -> Unit,
    next: () -> Unit,
    previous: () -> Unit,
) {
    val touched by rememberUpdatedState(onInput)
    val playing by rememberUpdatedState(isPlaying)
    val onToggle by rememberUpdatedState(togglePlay)
    val seek by rememberUpdatedState(seekTo)
    val skipBy by rememberUpdatedState(skip)
    val leave by rememberUpdatedState(stop)
    val forward by rememberUpdatedState(next)
    val back by rememberUpdatedState(previous)
    DisposableEffect(player) {
        val remote = object : RemotePlayer {
            override fun play() { if (!playing()) onToggle() }
            override fun pause() { if (playing()) onToggle() }
            override fun toggle() = onToggle()
            override fun stop() = leave()
            override fun seekTo(positionMs: Long) = seek(positionMs)
            override fun seekBy(deltaMs: Long) = skipBy(deltaMs)
            override fun next() = forward()
            override fun previous() = back()
            override fun setVolume(level: Float, muted: Boolean) = player.setVolume(if (muted) 0f else level)
            // R266 (found live 2026-10-09) — a session remote's *Audio & Subs* (`set_audio` / `set_subtitle`): the same
            // picks a cast remote makes, through the player's own picker door. Indexes are the reported lists'.
            override fun selectAudio(index: Int) { SessionVideoTracks.source?.selectAudioAt(index) }
            override fun selectSubtitle(index: Int) { SessionVideoTracks.source?.selectSubtitleAt(index) }
            // DEB-2961 (one-remote FR-2, FR-14) — the S · M · L the cast road already applies (`bindCastSource.setSubSize`).
            override fun setSubtitleSize(size: String) { SessionVideoTracks.source?.setSubSize?.invoke(size.firstOrNull()?.takeIf { it in "SML" } ?: 'M') }
            // DEB-2667 (one-remote FR-2, FR-14) — *Watch credits* from a session remote: the card's own second button.
            override fun nextUpCancel() { SessionVideoTracks.source?.cancelNextUp?.invoke() }
        }
        val detach = RemoteControl.attachVideo(inputCounting(remote) { touched() })
        onDispose { detach() }
    }
}

/** R380 (FR-R380-7) — one row of the phone's track list: where it sits in the picker's groups. */
internal data class CastPickEntry(val group: PickerLanguage, val version: PickerVersion)

/** R380 — the picker's groups as the phone's remote lists them (R285's shape), and what each position picks. */
internal data class CastVideoLists(
    val audio: List<CastTrack>,
    val subtitles: List<CastTrack>,
    val audioEntries: List<CastPickEntry>,
    val subtitleEntries: List<CastPickEntry>,
    val selectedAudio: Int,
    val selectedSub: Int,
    val subtitleOff: CastPickEntry?,
)

/**
 * R380 — flattens the picker's two-level groups into the flat lists a cast remote shows: every version of every
 * language, in the picker's order. Subtitle *Off* is not a row (the phone's own picker adds it; `subtitle -1` picks it).
 * [selectedAudioFlat]/[selectedSubFlat] are the picker's flat indexes (-1 = subtitles off). Track ids follow the web
 * receiver's scheme (100 + position for subtitles, 200 + position for audio) so the phone can address them.
 */
internal fun castVideoLists(
    audioGroups: List<PickerLanguage>,
    subGroupsWithOff: List<PickerLanguage>,
    audioTracks: List<PlayerAudioTrack>,
    subOptions: List<PlayerSubtitleTrack>,
    selectedAudioFlat: Int,
    selectedSubFlat: Int,
): CastVideoLists {
    val audioEntries = audioGroups.flatMap { g -> g.versions.map { CastPickEntry(g, it) } }
    val subEntries = subGroupsWithOff.filter { !it.isOff }.flatMap { g -> g.versions.map { CastPickEntry(g, it) } }
    val off = subGroupsWithOff.firstOrNull { it.isOff }?.let { g -> g.versions.firstOrNull()?.let { CastPickEntry(g, it) } }
    val audio = audioEntries.mapIndexed { i, e ->
        CastTrack(index = i, label = audioTracks.getOrNull(e.version.flatIndex)?.label, language = e.group.language,
            isDefault = e.version.isDefault, trackId = 200L + i, edition = audioTracks.getOrNull(e.version.flatIndex)?.edition)   // DEB-10754 (FR-4)
    }
    val subs = subEntries.mapIndexed { i, e ->
        CastTrack(index = i, label = subOptions.getOrNull(e.version.flatIndex)?.label, language = e.group.language,
            forced = e.version.forced, isDefault = e.version.isDefault, trackId = 100L + i)
    }
    return CastVideoLists(
        audio = audio, subtitles = subs, audioEntries = audioEntries, subtitleEntries = subEntries,
        selectedAudio = audioEntries.indexOfFirst { it.version.flatIndex == selectedAudioFlat }.coerceAtLeast(0),
        selectedSub = if (selectedSubFlat < 0) -1 else subEntries.indexOfFirst { it.version.flatIndex == selectedSubFlat },
        subtitleOff = off,
    )
}

/**
 * R380 (FR-R380-7) — what the film player hands the cast channel, as fields the player fills one statement at a time.
 * A holder, not ten parameters: PlayerScreen's dex method sits near ART's register limit (R258,
 * `scripts/check-player-dex.sh`), and a ten-lambda call keeps ten values live at once; a field write keeps two.
 */
internal class CastVideoSource {
    var title: () -> String = { "" }
    var kicker: () -> String? = { null }
    /** DEB-9681 — the series an episode belongs to; the phone's remote draws *Series · S01E08* from it. */
    var seriesName: () -> String? = { null }
    var lists: () -> CastVideoLists? = { null }
    var subSize: () -> Char = { 'M' }
    var hasNext: () -> Boolean = { false }
    var applyPick: (Int, PickerLanguage, PickerVersion) -> Unit = { _, _, _ -> }
    var setSubSize: (Char) -> Unit = {}
    var next: () -> Unit = {}
    /** DEB-2667 — the next-up card the player is showing right now, as a remote mirrors it; null while none is. */
    var nextUp: () -> dev.jellystructure.shared.tv.SessionNextUp? = { null }
    /** DEB-2667 — *Watch credits*, as the card's own button. */
    var cancelNextUp: () -> Unit = {}
}

/** R380 — the audio track at [index] of the flat list a remote shows, picked as the picker's OK picks it. */
internal fun CastVideoSource.selectAudioAt(index: Int) {
    val e = lists()?.audioEntries?.getOrNull(index) ?: return
    applyPick(0, e.group, e.version)
}

/** R380 — the subtitle at [index] of the flat list a remote shows; -1 is *Off*. */
internal fun CastVideoSource.selectSubtitleAt(index: Int) {
    val l = lists() ?: return
    val e = if (index < 0) l.subtitleOff else l.subtitleEntries.getOrNull(index)
    if (e != null) applyPick(1, e.group, e.version)
}

/**
 * R266 (found live 2026-10-09) — the film player's tracks for the playback session it is the place of: the server
 * keeps them on the session ([SessionQueueReport] with no queue — a film has none), and the session remote shows
 * *Audio & Subs* from them. Null while the player has no track lists yet and no queue to report.
 *
 * R370 (FR-R370-7, DEB-781) — a video player that IS playing a handed-over queue has one, and reports it under the
 * session's own id, so the session's place moves with the play (the entry advancing is not a new session) and a
 * remote lists the queue it is actually in. A player with no hand-over reports no queue, exactly as before.
 */
internal fun sessionTracksReport(
    itemId: String, l: CastVideoLists?, subSize: Char? = null, nextUp: dev.jellystructure.shared.tv.SessionNextUp? = null,
    sound: dev.jellystructure.shared.tv.SessionSound? = null,   // DEB-8494 (FR-11) — where the film's sound plays; null is This TV
    soundDelayVote: dev.jellystructure.shared.tv.SoundDelayVote? = null,   // DEB-9814 (FR-17) — the Audio delay on that speaker once it has settled
): SessionQueueReport? {
    val place = SessionVideoTracks.place?.takeIf { it.ids.getOrNull(it.at) == itemId }
    if (l == null || (l.audio.isEmpty() && l.subtitles.isEmpty())) {
        if (place == null && nextUp == null && sound == null) return null
        return SessionQueueReport(
            sessionId = place?.sessionId, itemId = itemId, queue = place?.ids ?: emptyList(),
            queueRev = place?.let { queueRevOf(it.ids) } ?: 0, queueIndex = place?.at ?: 0, nextUp = nextUp, sound = sound,
            soundDelayVote = soundDelayVote.takeIf { sound != null },
        )
    }
    return SessionQueueReport(
        sessionId = place?.sessionId, itemId = itemId,
        queue = place?.ids ?: emptyList(), queueRev = place?.let { queueRevOf(it.ids) } ?: 0, queueIndex = place?.at ?: 0,
        audioTracks = l.audio, subtitleTracks = l.subtitles, audioIndex = l.selectedAudio, subtitleIndex = l.selectedSub,
        subSize = subSize?.toString(), nextUp = nextUp, sound = sound,
        soundDelayVote = soundDelayVote.takeIf { sound != null },
    )
}

/**
 * R266 — the film player a session's track commands reach (the TV's, while [CastChannelVideoHost] is composed), and the
 * loop that tells the server its tracks: on change, checked every 2 s, an unchanged report re-sent every 30 s (a first
 * report can come before the session exists; the server drops one that changes nothing). A coroutine started from the
 * host's effect, not a `LaunchedEffect` in its body: R8 inlines the host into `PlayerScreen` (R258's register budget).
 */
internal object SessionVideoTracks {
    var source: CastVideoSource? = null

    /** R370 (FR-R370-7) — the handed-over queue the composed player is playing, and where in it; null on every
     *  other road. Set from the player's destination (which carries it), cleared when that player goes. */
    data class QueuePlace(val sessionId: String, val ids: List<String>, val at: Int)
    var place: QueuePlace? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private const val CHECK_MS = 2_000L
    private const val RESEND_MS = 30_000L

    fun report(itemId: String, source: CastVideoSource): Job = scope.launch {
        var last: SessionQueueReport? = null
        var sentAt = 0L
        while (true) {
            val r = sessionTracksReport(itemId, source.lists(), source.subSize(), source.nextUp(),
                dev.jellystructure.ravilo.ui.seams.TvSpeakerSound.place.value?.let { dev.jellystructure.shared.tv.SessionSound(it.castDeviceId, it.name) },
                dev.jellystructure.ravilo.ui.seams.TvSpeakerSound.delayVote.value)
            val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
            if (r != null && (r != last || now - sentAt >= RESEND_MS)) {
                dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportQueue(r)
                last = r; sentAt = now
            }
            delay(CHECK_MS)
        }
    }
}

/**
 * R380 (FR-R380-7) — while a cast drives this film player (R266, the TV app), the phone's remote reads its tracks and
 * picks them through the player's own `applyPick` door (persistence, restreams and burn-ins as a picker OK). Its own
 * composable, beside [RemoteVideoCommands], for the same register-count reason (R258). TV only.
 */
@Composable
internal fun CastChannelVideoHost(itemId: String, source: CastVideoSource) {
    if (!isTvPlatform) return
    DisposableEffect(itemId, source) {
        val host = object : CastChannelVideo {
            override fun snapshot(): CastVideoSnapshot? {
                val l = source.lists() ?: return null
                return CastVideoSnapshot(
                    itemId = itemId, title = source.title(), kicker = source.kicker(), seriesName = source.seriesName(), audioTracks = l.audio, subtitleTracks = l.subtitles,
                    selectedAudio = l.selectedAudio, selectedSub = l.selectedSub, subSize = source.subSize().toString(),
                    hasNext = source.hasNext(), transcoding = null,
                )
            }
            override fun selectAudio(index: Int) = source.selectAudioAt(index)
            override fun selectSubtitle(index: Int) = source.selectSubtitleAt(index)
            override fun setSubSize(size: String) { source.setSubSize(size.firstOrNull()?.takeIf { it in "SML" } ?: 'M') }
            override fun nextEpisode() = source.next()
        }
        val detach = TvCastChannel.attachVideo(host)
        // R266 (found live 2026-10-09) — the server road: a film the server started here has a session remote whose
        // *Audio & Subs* reads the tracks from the session, and picks through this same source.
        SessionVideoTracks.source = source
        val reporting = SessionVideoTracks.report(itemId, source)
        onDispose { detach(); reporting.cancel(); if (SessionVideoTracks.source === source) SessionVideoTracks.source = null }
    }
}

/**
 * DEB-5843 (FR-2) — a remote command is input: a person sent it (a phone remote, the Jellyfin dashboard, Home Assistant),
 * so every command the player obeys first calls [onInput]. A wrapper rather than a line in each method, so a command added
 * to [RemotePlayer] later is counted without anyone remembering to.
 */
internal fun inputCounting(inner: RemotePlayer, onInput: () -> Unit): RemotePlayer = object : RemotePlayer by inner {
    override fun play() { onInput(); inner.play() }
    override fun pause() { onInput(); inner.pause() }
    override fun toggle() { onInput(); inner.toggle() }
    override fun stop() { onInput(); inner.stop() }
    override fun seekTo(positionMs: Long) { onInput(); inner.seekTo(positionMs) }
    override fun seekBy(deltaMs: Long) { onInput(); inner.seekBy(deltaMs) }
    override fun next() { onInput(); inner.next() }
    override fun previous() { onInput(); inner.previous() }
    override fun setVolume(level: Float, muted: Boolean) { onInput(); inner.setVolume(level, muted) }
    override fun jump(index: Int) { onInput(); inner.jump(index) }
    override fun setShuffle(on: Boolean) { onInput(); inner.setShuffle(on) }
    override fun setRepeat(mode: String) { onInput(); inner.setRepeat(mode) }
    override fun selectAudio(index: Int) { onInput(); inner.selectAudio(index) }
    override fun selectSubtitle(index: Int) { onInput(); inner.selectSubtitle(index) }
    override fun setSubtitleSize(size: String) { onInput(); inner.setSubtitleSize(size) }
    override fun nextUpCancel() { onInput(); inner.nextUpCancel() }
    override fun queueAdd(trackId: String) { onInput(); inner.queueAdd(trackId) }
    override fun queuePlayNext(trackId: String) { onInput(); inner.queuePlayNext(trackId) }
    override fun queueMove(index: Int, to: Int) { onInput(); inner.queueMove(index, to) }
    override fun queueRemove(index: Int) { onInput(); inner.queueRemove(index) }
}
