package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.shared.tv.AudioTrack
import dev.jellystructure.shared.tv.SubTrack

data class PlayerAudioTrack(
    val index: Int,
    val label: String,
    val language: String?,
    /** R180 — channel count, for the picker's Surround 5.1 / Stereo badge. Null when unknown. */
    val channels: Int? = null,
    /** R180 — the source's own "pick this automatically" track, for the Default badge. */
    val isDefault: Boolean = false,
    /** Phase 314b — this track is a copy jellystructure added of the track at this flat index (its source): the
     *  picker shows the two as one row, and plays the copy only where the source can't be decoded. */
    val copyOf: Int? = null,
    /** Phase 314b — the device can decode this track (Media3's renderer support); true where the player can't tell. */
    val supported: Boolean = true,
    /** DEB-10754 (FR-4) — the owner's label for this track, from the ticket's audio list; null when none. */
    val edition: dev.jellystructure.shared.tv.AudioEdition? = null,
)
data class PlayerSubtitleTrack(
    val index: Int,
    val label: String,
    val language: String?,
    val forced: Boolean = false,
    val isDefault: Boolean = false,
    /** R56 — "external" (sideloaded VTT), "embed" (native in-container), "encode" (burn-in transcode). */
    val deliveryMethod: String = "external",
    /** R56 — Jellyfin stream index; only meaningful when deliveryMethod == "encode". */
    val jellyfinStreamIndex: Int = -1,
)

/**
 * Platform-specific video player seam.
 *
 * Android actual: ExoPlayer/Media3 (stub for R14; full forked jellyfin-androidtv engine in R14 final).
 * Web actual: browser-native <video> + hls.js.
 *
 * Control plane (start/stop/progress) stays in PlayerStore/TvApiClient; only the byte stream is here.
 */
expect class RaviloPlayer() {
    /**
     * Load a stream URL starting at [startPositionMs]. Subtitle tracks may be added as external
     * tracks. [audio] carries server-derived per-track metadata (R46) so the picker can show the
     * Jellyfin DisplayTitle (e.g. "Synstolkning") rather than a bare code.
     *
     * R192 — [title]/[subtitle]/[artworkUrl] feed the OS-level media session's metadata (e.g. what a
     * TV's household member sees on their phone's system Cast/media card): [title] is the movie or
     * episode title, [subtitle] the existing "S1 · E3"-style kicker text (already computed by
     * callers for on-screen chrome — reused as-is, since Media3 has no separate numeric
     * season/episode fields), and [artworkUrl] a poster/still image URL. All three are cosmetic —
     * never required for playback to work.
     *
     * DEB-2627 (FR-3) — [live] is set only for a live channel's ticket: the stream is played as HLS whatever its URL looks
     * like, and it starts from no film ladder state (see [LiveLoad]). Null for every film.
     */
    fun load(streamUrl: String, startPositionMs: Long, subtitles: List<SubTrack>, audio: List<AudioTrack>, title: String, subtitle: String? = null, artworkUrl: String? = null, live: LiveLoad? = null)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)

    /** R354 (FR-R354-6) — the player's output level, 0–1 (a remote command's volume); kept across an engine rebuild. */
    fun setVolume(level: Float)

    /**
     * 308 (FR-308-3) — before [load]: what this device measured its path to carry on its recent plays
     * (`StreamTicket.measuredBandwidthBps`), so an adaptive stream starts on the variant those measurements say plays
     * without stopping; the player's own live measurement takes over from its first segments. Null leaves the
     * player's own default. No-op where the player does not adapt.
     */
    fun seedBandwidthEstimate(bps: Long?)

    /**
     * Select an audio track by its index in [audioTracks]. R376 (FR-R376-3) — returns whether the player switched
     * (or holds the pick until the stream lists its tracks); false when it cannot switch at all, and the caller then
     * restreams (R284) instead of doing nothing. Android and the desktop select in their engines and answer true.
     */
    fun selectAudioTrack(index: Int): Boolean

    /** Select a subtitle track by its index in [subtitleTracks], or -1 to disable subtitles. */
    fun selectSubtitleTrack(index: Int)

    fun release()

    /**
     * R292 (FR-R292-1/10) — release the ENGINE (decoders, audio track, buffers, network source, the TV's
     * media session, the surface binding) while this seam object stays: the next [load] builds a new
     * engine and re-binds everything to it from one place. Called by the lifecycle effect on `ON_STOP`/
     * screen-off. A released engine is gone: [play], [pause], [seekTo] on it are no-ops, every read
     * answers "nothing" — no code path can touch a stream whose session was stopped (FR-R292-4). Web:
     * a `<video>` element holds no decoder to leak — pauses only.
     */
    fun releaseEngine()

    /** R292 (FR-R292-6/11) — the screen restarted this player from saved state after an activity recreation;
     *  counted into [qoeSnapshot]. No-op where there is no such thing. */
    fun recordRestoredAfterRecreate()

    /**
     * R192 — toggle the OS-level media session's visibility (e.g. Android's `MediaSession.isActive`)
     * without releasing the underlying player/session objects. Android backgrounding (TV sleep,
     * remote/HDMI-CEC power-off) should deactivate the session so it stops being advertised to other
     * devices signed into the same account, while still allowing an in-app foreground return to
     * resume without a full player rebuild. No-op on platforms with no such OS concept (web).
     */
    fun setSessionActive(active: Boolean)

    /** R244 (FR-R244-10) — the handset picker sheet's Subtitle size row (S · M · L ⇒ 0.85 / 1.0 / 1.25),
     *  applied live to the caption renderer. Phone-local: nothing is sent to the server, nothing is
     *  remembered across titles. The TV never calls this. */
    fun setSubtitleScale(scale: Float)

    val positionMs: Long
    val durationMs: Long
    val bufferedMs: Long
    /** R306 (FR-R306-4) — the viewer wants it playing: true through a buffer, false once paused, ended or
     *  failed. Every player surface reads this as "not paused" (the glyph, OK, the paused report). */
    val isPlaying: Boolean
    val isEnded: Boolean

    /** R306 (FR-R306-3) — the engine hit a fatal error on the current load (reset by every [load]); the
     *  session store turns it into R237's error card instead of leaving R218's spinner up forever. */
    val playbackFailed: Boolean

    /** R218 (FR-R218-1) — false from [load] until the first frame of THIS item actually renders; resets
     *  on every [load] call (unlike [qoeSnapshot]'s counters, which deliberately persist across a
     *  binge's episode-to-episode player reuse). Distinguishes moment B (cold start) from moment C
     *  (mid-playback stall) — the wait before this is B, any wait after it is C or D. */
    val hasRenderedFirstFrame: Boolean

    /** R218 (FR-R218-1) — true while the player is buffering for any reason. Combine with
     *  [hasRenderedFirstFrame] and [isSeeking] to pick a presentation; never render straight off this
     *  alone (a seek's buffering must show moment D, not C). */
    val isBuffering: Boolean

    /** R218 (FR-R218-1) — true from a seek's `DISCONTINUITY_REASON_SEEK` until playback is ready again,
     *  so a seek's own buffering reads as moment D ("the scrub tile carries a spinner") rather than
     *  moment C ("the chrome comes up on its own") — "a seek is an answer to the viewer's own input, not
     *  an interruption of it." Reuses the same signal [qoeSnapshot]'s rebuffer counting already consumes
     *  for the analogous suppression, per this phase's "do not add a second listener" instruction — see
     *  the Android actual's single `qoeListener`. */
    val isSeeking: Boolean

    /** DEB-5055 (FR-4) — how many viewer seeks this player has taken (Media3's `DISCONTINUITY_REASON_SEEK`): only ever up, so a
     *  reader tells a seek from the count changing. Android only; 0 elsewhere (honest "nothing observed"). */
    val seekCount: Long

    /**
     * R376 (2026-10-08, found on Safari) — true while a browser refused to play with sound because the play did not
     * come from a real click, tap or key (Safari's autoplay rule: a play pushed by the server, or started after an
     * async fetch, is not a user gesture). The player then plays muted and unmutes on the viewer's next real
     * interaction; the chrome says so ([dev.jellystructure.ravilo.ui.screens.BrowserSoundHint]). Always false where the
     * platform has no such rule (Android, desktop).
     */
    val soundBlockedByBrowser: Boolean

    /** Audio track list, discovered from the stream after load. May be empty until media is ready. */
    val audioTracks: List<PlayerAudioTrack>

    /** Subtitle track list, discovered from the stream after load (embedded + sideloaded externals). */
    val subtitleTracks: List<PlayerSubtitleTrack>

    /** R216 (FR-R216-4) — this session's accumulated playback-quality counters so far. Cheap/synchronous
     *  (a snapshot of counters the player already maintains, not a fresh measurement) — callable from
     *  PlayerStore's existing 10s heartbeat tick and at session end with no extra cost. Every field
     *  defaults to "nothing observed" on a platform/state with no real signal (see [PlayerQoeSnapshot]). */
    fun qoeSnapshot(): PlayerQoeSnapshot

    /** R381 (FR-R381-1) — the item the next [load] belongs to. A new key resets every per-item counter in
     *  [qoeSnapshot]; the same key again (a restream of the same item) keeps them. Called before [load]. */
    fun beginQoeItem(itemKey: String)
}

/**
 * R216 (FR-R216-4) — one player's accumulated playback-quality counters for the current session, read by
 * [RaviloPlayer.qoeSnapshot] and posted via `TvApiClient.postPlaybackQoe`. Nothing here is ever surfaced
 * in the Ravilo UI (the product principle: viewers never see bitrates/buffers/quality) — this exists
 * purely so `POST /api/tv/playback/qoe` (Phase 177 §FR-177-5) has real evidence instead of yet another
 * after-the-fact forensic reconstruction from router/Jellyfin logs.
 */
data class PlayerQoeSnapshot(
    val droppedFrames: Int = 0,
    val rebufferCount: Int = 0,
    val rebufferMs: Long = 0,
    /** The player's own live bandwidth estimate, when the platform exposes one. Null = unknown. */
    val bandwidthEstimateBps: Long? = null,
    /** The selected video decoder's name, when the platform exposes one (diagnostic only). */
    val videoDecoder: String? = null,
    /** R379 — the audio decoder the item used (a platform name or the FFmpeg extension's), when the platform exposes
     *  it; null for passthrough or elsewhere (diagnostic only). */
    val audioDecoder: String? = null,
    /** Phase 179 (FR-179-3) — count of sideloaded text-subtitle load errors this session. Always 0 on a
     *  platform with no equivalent signal (honest "nothing observed", matching this class's own rule). */
    val subtitleLoadErrors: Int = 0,
    /** Phase R220 (FR-R220-6) — count of times this session's video-output-loss recovery ladder fired
     *  (any rung). Android-only signal; always 0 elsewhere (honest "nothing observed", same rule as
     *  every other field here). A nonzero count on a title is itself the useful signal — if this stays
     *  at 0 across the fleet, the recovery ladder was never needed and phase-R220's rungs 1-3 are dead
     *  weight; if it's never 0, rung 4 (or prevention, FR-R220-4) needs another look. */
    val videoOutputRecoveries: Int = 0,
    /** R292 (FR-R292-11) — the rung that recovered last (0 = none), and the ladder's time to a new frame. */
    val videoOutputRecoveryRung: Int = 0,
    val videoOutputRecoveryMs: Long = 0,
    /** R292 (FR-R292-3) — engines rebuilt after a background release this session. */
    val backgroundReturns: Int = 0,
    /** R292 (FR-R292-6) — starts from saved state after an activity recreation this session. */
    val restoredAfterRecreate: Int = 0,
    /** 308 (FR-308-5) — switches between video variants this session (to a lower / a higher bandwidth), and the
     *  variant playing now (its `BANDWIDTH` and picture height); 0 / null with one variant or no signal. */
    val variantSwitchesDown: Int = 0,
    val variantSwitchesUp: Int = 0,
    val variantBandwidthBps: Long? = null,
    val variantHeight: Int? = null,
    /** R381 (FR-R381-1) — true when every counter above is the current item's own (see [QoeCounter]); false on a
     *  platform still reporting session totals. */
    val perItem: Boolean = false,
    /** R381 (FR-R381-3) — this item's counted stalls (newest 20). */
    val stalls: List<dev.jellystructure.shared.tv.QoeStall> = emptyList(),
    /** R381 (FR-R381-1) — the session's running totals, apart from the item's own. */
    val sessionRebufferCount: Int = 0,
    val sessionRebufferMs: Long = 0,
    /** R381 (FR-R381-2) — waits that are not stalls, by cause. */
    val waits: Map<String, Int> = emptyMap(),
    /** 309 (FR-309-13) — the transfers (and bytes) the estimate rests on, this item's; null where unknown. */
    val bandwidthSamples: Int? = null,
    val bandwidthBytes: Long? = null,
    /** 309 (FR-309-11) — this load's time from the start of loading to its first frame (ms); null before it. */
    val firstFrameMs: Long? = null,
    /** DEB-2205 (FR-5.2) — the video family of the variant playing now (`hevc`, `h264`, `av1`, `vp9`), where the player
     *  can tell; null = unknown. Names the codec a freeze recovery leaves. */
    val variantCodec: String? = null,
    /** DEB-2205 (FR-3) — frames the video renderer drew for this item (across decoder re-inits), beside [droppedFrames]; 0 = unknown. */
    val renderedFrames: Long = 0,
    /** DEB-10947 (DEB-2205 FR-3) — frames dropped reaching a Cast speaker's clock after the picture waited: the clock's, so never in
     *  [droppedFrames]. 0 wherever the player's own clock times the picture. */
    val clockDroppedFrames: Int = 0,
    /** DEB-10947 — the picture is reaching a speaker's clock right now: the decode watch's window starts when it has. */
    val clockCatchUp: Boolean = false,
    /** DEB-11791 (DEB-11787 FR-7) — this item's viewer seeks that showed a picture, the time from each seek call to the first frame at the
     *  new position (summed, and the longest), on the engine's own signal. 0 where the player does not measure it. */
    val seeks: Int = 0,
    val seekToPictureMsSum: Long = 0,
    val seekToPictureMsMax: Long = 0,
    /** DEB-11766 (FR-9) — the engine's token for the fatal error it raised (Android: Media3's code name and the cause's class); null = none. */
    val playError: String? = null,
    /** DEB-11766 (FR-10) — R379 rebuilt this item's engine after a failure. */
    val engineRebuiltForError: Boolean = false,
)

// R247 — `languageName()` and its table live in LanguageIdentity.kt (one table, keyed by canonical code).
