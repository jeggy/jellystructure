@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package dev.jellystructure.shared.tv

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// ─── Enums ────────────────────────────────────────────────────────────────────

enum class MediaKind { MOVIE, SERIES, MUSIC_VIDEO }
/** Phase 269 — [RECOMMENDED] is configured in the admin but NEVER sent to an app as such: the server
 *  sends that row as [CUSTOM] with [Row.recommendations] (installed apps decode this enum strictly, and a
 *  value they do not know would fail Home and Settings). Only the admin's own config route carries it. */
enum class RowKind { CONTINUE, NEWLY_ADDED, GENRE, CUSTOM, RECOMMENDED }
enum class ChannelStyle { LOGO, TEXT }
/** DEB-11097 (DEB-11072 FR-3, FR-4) — how a collection's page is drawn. An app that does not know a value draws [ROWS]. */
enum class ChannelLayout { ROWS, TIMELINE }
/** DEB-11097 (DEB-11072 FR-3) — a Timeline collection's default Order: the newest band and video first, or the oldest. */
enum class TimelineOrder { NEWEST, OLDEST }
/** DEB-11097 (DEB-11072 FR-3) — a Timeline collection's default Group: bands of one year, five years, a decade, or none. People is the viewer's own choice (FR-15) and is never a default. */
enum class TimelineGroup { YEAR, FIVE_YEARS, DECADE, NONE }
enum class TileShape { POSTER, LANDSCAPE, SQUARE }
enum class Skin { AURORA, MIDNIGHT, NOIR }
/** Join mode for a condition stack (R32 workbench). */
enum class MatchMode { ALL, ANY }

/** Operator-set content size for the TV grids/rows. COMFORTABLE = current sizing. */
enum class UiDensity { COMPACT, COZY, COMFORTABLE }

/** R182 — Skip Intro / Skip Credits behaviour. PROMPT = pill/card shown, viewer presses OK to skip;
 *  AUTO = auto-skips when its countdown elapses (still cancellable); OFF = never shown. */
enum class SkipMode { OFF, PROMPT, AUTO }

/** Multiplier applied to tile dimensions on the TV for the chosen density. */
fun UiDensity.tileScale(): Float = when (this) {
    UiDensity.COMPACT -> 0.82f
    UiDensity.COZY -> 0.91f
    UiDensity.COMFORTABLE -> 1f
}

/** DEB-3966 (FR-1) — the Screen scale options an admin can pick, largest first. */
val UI_SCALE_PCT_OPTIONS: List<Int> = listOf(100, 95, 90, 85)

/** DEB-3966 (FR-1) — snaps a stray value to the nearest of [UI_SCALE_PCT_OPTIONS]; above 100 → 100, below 85 → 85. */
fun snapUiScalePct(v: Int): Int = v.coerceIn(85, 100).let { c -> UI_SCALE_PCT_OPTIONS.minByOrNull { kotlin.math.abs(it - c) } ?: 100 }

// ─── Login ────────────────────────────────────────────────────────────────────

/** Phase 141/R175 — posted to `POST /api/tv/login`. [deviceId] is the device's own stable id
 *  (client-generated, persisted); the Jellyfin credentials are proxied server-side and never stored. */
@Serializable
data class TvLoginRequest(
    val username: String,
    val password: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String? = null,
)

@Serializable
data class TvSession(
    @SerialName("device_id") val deviceId: String,
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("is_admin") val isAdmin: Boolean,
    @SerialName("is_kids") val isKids: Boolean = false,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

/** Returned by `POST /api/tv/login` on a successful sign-in. */
@Serializable
data class PairResult(
    val session: TvSession,
    @SerialName("device_token") val deviceToken: String,
)

// ─── Playback ─────────────────────────────────────────────────────────────────

@Serializable
data class ClientCapabilities(
    val containers: List<String> = emptyList(),
    @SerialName("video_codecs") val videoCodecs: List<String> = emptyList(),
    @SerialName("audio_codecs") val audioCodecs: List<String> = emptyList(),
    @SerialName("max_audio_channels") val maxAudioChannels: Int = 8,
    @SerialName("hls_only") val hlsOnly: Boolean = false,
    /**
     * Phase 253 (FR-253-3) — this client plays **HEVC in fMP4 HLS**. The transcode profile is
     * h264/ts unless a client says this, so an `hls_only` client that lists `hevc` still had every
     * HEVC title re-encoded to h264. Opt-in, default false: a wrong yes is a black screen on a title
     * that plays today, so only a client that has verified it (or probed it) sets this.
     */
    @SerialName("hls_hevc") val hlsHevc: Boolean = false,
    /**
     * R265 (FR-R265-8) — this client shows **in-manifest HLS subtitles** (`EXT-X-MEDIA TYPE=SUBTITLES`),
     * so text subtitles are asked of Jellyfin with `Method: Hls` rather than sideloaded as VTT. Honoured
     * only together with [hlsOnly]. Opt-in, default false: the Chromecast receiver is `hls_only` too and
     * keeps its sideloaded tracks. Today only Safari sets it, because an AirPlay hand-over takes the HLS
     * stream to the TV and a page's own `<track>` elements do not travel with it. Measured on Jellyfin
     * 12.1.0 (2026-09-25): with a `{"Format":"vtt","Method":"Hls"}` profile every embedded SubRip track is
     * listed in `master.m3u8` as a subtitles rendition, and fetching the manifest starts no encode.
     */
    @SerialName("hls_subtitles") val hlsSubtitles: Boolean = false,
    /**
     * R291 (FR-R291-2) — this player switches between HLS **audio renditions** in place (Media3 does), so a
     * transcode with several audio tracks is offered all of them in one master and an audio pick costs
     * one audio-only segment instead of a new ~12 s start. Opt-in: a player that does not declare it keeps
     * R284's restream, exactly as before (FR-R291-4 — the web and the receivers, until each is measured).
     */
    @SerialName("hls_audio_renditions") val hlsAudioRenditions: Boolean = false,
    /**
     * 308 (FR-308-1/-2) — this player switches between HLS **video variants** on its own (Media3's adaptive track
     * selection, hls.js's ABR, Safari/AVPlayer, Shaka on the Cast receiver), so a transcode is offered a ladder of
     * variants in one composed master and the player steps down before its buffer runs dry and back up when the
     * throughput holds. Opt-in, default false: a player that cannot adapt (mpv) keeps one stream, sized to what this
     * device has measured (FR-308-4).
     */
    @SerialName("hls_adaptive") val hlsAdaptive: Boolean = false,
    /**
     * Phase 288 (FR-288-1) — this player cannot seek in a file that has no index: to find a time it would read the file
     * from its start. Set by the Cast receiver (a FLAC without a `SEEKTABLE`, asked to begin at 2:40, ended at once on
     * a TV); the server then negotiates such a file as a conversion, which seeks by segment. Default false: every
     * other player seeks in such a file itself.
     */
    @SerialName("seek_needs_index") val seekNeedsIndex: Boolean = false,
    /**
     * R379 (owner decision 2026-10-08) — the AC-3 family codecs (`ac3`, `eac3`) this device plays with its OWN
     * decoders or HDMI passthrough, i.e. without the FFmpeg extension. FFmpeg's resampler is built once from the first
     * frame, so an AC-3 stream that changes channel count mid-file (5.1 → 2.0, common in TV captures) crashes it. On a
     * device that reports a list here, the server leaves the missing codecs out of the profile, so Jellyfin
     * re-encodes just the audio. Null = an app that does not report it (unchanged negotiation).
     */
    @SerialName("platform_audio_decoders") val platformAudioDecoders: List<String>? = null,
    /**
     * R379 — this player takes HEVC in fMP4 HLS (what `hls_hevc` declares), stated without opting every transcode into
     * it. The server uses it only for an audio-only transcode of an HEVC source on a device that lacks a platform AC-3
     * decoder, so the video is copied instead of re-encoded. Default false.
     */
    @SerialName("hls_hevc_capable") val hlsHevcCapable: Boolean = false,
    /**
     * DEB-5503 (FR-43) — on a direct play this app changes audio only by restreaming, never inside the file. The server negotiates a
     * `tizen` start, prepare, prewarm or restream as `hls_only` unless this is true: an app without the field (the 1.73 `.wgt`) switches
     * audio inside the file and freezes. Opt-in, default false; nothing but the Samsung app reads it.
     */
    @SerialName("audio_by_restream") val audioByRestream: Boolean = false,
    // Bug fix: an HDR10/HDR10+ (PQ) or HLG source used to always direct-play regardless of whether
    // the device could actually display it correctly — Jellyfin's DeviceProfile declared no VideoRange
    // constraint at all, so it never had a reason to tone-map-transcode to SDR. These default to
    // `false` (conservative: assume SDR-only, which forces a correctly tone-mapped transcode) unless
    // the client has verified real display/decoder support (see ravilo-ui's `detectHdrSupport()`).
    @SerialName("supports_hdr10") val supportsHdr10: Boolean = false,
    @SerialName("supports_hlg") val supportsHlg: Boolean = false,
    // R183: Dolby Vision. `supportsDolbyVision` = a real DV decoder (needed for profile 5, which has no
    // HDR10 base layer); `supportsDolbyVisionEl` = dual-layer DV (profile 7's enhancement layer, which
    // additionally needs multi-instance HEVC decode). A DV **profile 8** file carries an HDR10/HDR10+/HLG/
    // SDR base layer, so it plays correctly on any decoder that handles that base range even without DV —
    // which is why `supportsHdr10` alone unlocks it (see `deviceProfile()`), exactly as Jellyfin's own
    // Android TV client decides it.
    @SerialName("supports_dolby_vision") val supportsDolbyVision: Boolean = false,
    @SerialName("supports_dolby_vision_el") val supportsDolbyVisionEl: Boolean = false,
    // R183: the client's real H.264 decode ceiling, used to declare an honest transcode target. Jellyfin
    // advertises the HLS variant's `CODECS`/`RESOLUTION` from what the profile claims — with nothing
    // declared it defaults to **Baseline level 4.1** while still targeting the source's full 4K, and
    // ExoPlayer rejects that variant outright (no decoder accepts 3840x1606 Baseline-L4.1), so playback
    // failed before the first frame. 0 = unknown → the server falls back to a universally-decodable
    // 1080p High/L5.1 declaration.
    @SerialName("max_h264_width") val maxH264Width: Int = 0,
    @SerialName("max_h264_height") val maxH264Height: Int = 0,
    /** H.264 level ×10, Jellyfin's own encoding (e.g. `51` = level 5.1). */
    @SerialName("max_h264_level") val maxH264Level: Int = 0,
    /** Phase 161 / R209 — can this client render an embedded text-or-PGS subtitle natively from the
     *  container on a direct-played file, without the server sideloading it as an extracted VTT / burning
     *  it in via transcode? False (the pre-existing behavior) unless a client actively confirms it — see
     *  `PlaybackService.buildSubtracks()`'s `embedContainerSubs` doc for why this must stay conservative. */
    @SerialName("supports_embedded_text_subs") val supportsEmbeddedTextSubs: Boolean = false,
    /** DEB-11353 (phase 161 amendment, FR-SUB1-3) — can this client also render an embedded *WebVTT* track from the container?
     *  Media3 cannot (it knows `S_TEXT/WEBVTT` only, not ffmpeg's `D_WEBVTT/SUBTITLES`), mpv can; false ⇒ the server sideloads it. */
    @SerialName("supports_embedded_webvtt_subs") val supportsEmbeddedWebvttSubs: Boolean = false,
    // R216/Phase 177 — the client's real video-decode bitrate ceilings (bits/s), from
    // ravilo-ui's detectDecoderLimits() (generalised from the H.264-only detectAvcDecoderLimits()).
    // 0 = unknown — Phase 177's per-codec `VideoBitrate` condition is then never emitted (never invent
    // a ceiling; see JellyfinClient.deviceProfile()'s FR-177-2 doc). Investigation:
    // stue-tv-4k-playback-stutter-2026-08-28.md found the TV's decoders both cap at 60 Mbps while the
    // server never asked, letting a 93 Mbps remux direct-play into them unchanged for two hours.
    @SerialName("max_video_bitrate") val maxVideoBitrate: Int = 0,
    @SerialName("max_hevc_bitrate") val maxHevcBitrate: Int = 0,
    @SerialName("max_h264_bitrate") val maxH264Bitrate: Int = 0,
    // R216/Phase 177 — this device's own network link, sampled once at startPlayback (detectLinkState()).
    // "unknown"/0 ⇒ Phase 177's link-derived MaxStreamingBitrate cap never applies (today's behaviour).
    @SerialName("link_kind") val linkKind: String = "unknown",
    @SerialName("link_mbps") val linkMbps: Int = 0,
    /** Phase 314b (FR-314-6) — this client plays an audio track from a separate file beside the video
     *  ([AudioTrack.externalUrl]) together with a direct-played video. Opt-in: an older client is never handed
     *  an external track on a direct play, since its player could not open it. */
    @SerialName("external_audio") val externalAudio: Boolean = false,
    /**
     * DEB-2205 (FR-2, FR-3) — this client watches its own decode health on a direct play (dropped frames over 10 s, a frozen
     * picture with buffer in hand) and hands over to the ladder before its buffer runs dry. Only a client that says so loses the
     * advertised decoder bitrate as a condition: the server then negotiates its direct play from what the device has *shown* it can
     * decode (the learned ceiling), and treats [maxVideoBitrate] as an explicit cap, never as the advertised value. Default false —
     * an installed client keeps today's rule exactly, advertised ceiling included, because it cannot hand over.
     */
    @SerialName("reports_decode_health") val reportsDecodeHealth: Boolean = false,
)

/**
 * R216/Phase 177 (FR-R216-4/FR-177-5) — one playback-quality report, posted by the client at session end
 * (and on a long-session interval) to `POST /api/tv/playback/qoe`. `deviceId`/`playSessionId` are NOT
 * carried here — the server derives them from the authenticated device + [itemId] (the same
 * `playSessionIdFor()` every other playback call already uses), so a compromised/spoofed report can never
 * claim to be a different device. Fire-and-forget on the client: a failed POST must never affect
 * playback (see the phase's invariant) and is simply dropped, not retried.
 */
@Serializable
data class PlaybackQoeReport(
    @SerialName("item_id") val itemId: String,
    @SerialName("dropped_frames") val droppedFrames: Int = 0,
    @SerialName("rebuffer_count") val rebufferCount: Int = 0,
    @SerialName("rebuffer_ms") val rebufferMs: Long = 0,
    @SerialName("bandwidth_estimate_bps") val bandwidthEstimateBps: Long? = null,
    @SerialName("video_decoder") val videoDecoder: String? = null,
    /** R379 — the audio decoder this item used, when the platform exposes it (Media3's `onAudioDecoderInitialized`:
     *  a platform `c2.*`/`OMX.*` name, or the FFmpeg extension's). Null = passthrough or unknown. Additive. */
    @SerialName("audio_decoder") val audioDecoder: String? = null,
    @SerialName("direct_play") val directPlay: Boolean = false,
    @SerialName("link_kind") val linkKind: String = "unknown",
    @SerialName("link_mbps") val linkMbps: Int = 0,
    /** Phase 179 (FR-179-3) — count of sideloaded text-subtitle load errors this session (e.g. the
     *  `.../Subtitles/{index}/...` sideload racing Jellyfin's own concurrent extraction — see
     *  phase-179's Root cause). Diagnostic only, so a repeat doesn't need another live logcat pull. */
    @SerialName("subtitle_load_errors") val subtitleLoadErrors: Int = 0,
    /** R237 (FR-R237-6) — the HTTP status that ended a start attempt, set ONLY when the session never
     *  reached Ready. Null on every ordinary report. Makes a failed start readable from `playback_qoe`
     *  alone instead of by hand-correlating log lines against row timestamps. */
    @SerialName("start_failure_status") val startFailureStatus: Int? = null,
    /** R292 (FR-R292-11, R220 FR-R220-6 made real) — how many times this session's video-output recovery
     *  ladder fired, the rung that recovered last (0 = none / exhausted into rung 4) and how long from the
     *  ladder's start to the first new frame; plus the counts of returns from the background (FR-R292-3
     *  starts) and of restores after an activity recreation (FR-R292-6). All 0 on every platform without
     *  the signal. Additive. */
    @SerialName("video_output_recoveries") val videoOutputRecoveries: Int = 0,
    @SerialName("video_output_recovery_rung") val videoOutputRecoveryRung: Int = 0,
    @SerialName("video_output_recovery_ms") val videoOutputRecoveryMs: Long = 0,
    @SerialName("background_returns") val backgroundReturns: Int = 0,
    @SerialName("restored_after_recreate") val restoredAfterRecreate: Int = 0,
    /** 308 (FR-308-5) — this session's switches between video variants (down = to a lower bandwidth, up = higher),
     *  and the variant playing at the time of the report (its `BANDWIDTH` and picture height). 0 / null on a
     *  stream with one variant, and on every player without the signal. Additive. */
    @SerialName("variant_switches_down") val variantSwitchesDown: Int = 0,
    @SerialName("variant_switches_up") val variantSwitchesUp: Int = 0,
    @SerialName("variant_bandwidth_bps") val variantBandwidthBps: Long? = null,
    @SerialName("variant_height") val variantHeight: Int? = null,
    /** 309 (FR-309-13) — how many transfers [bandwidthEstimateBps] rests on, and their bytes. A player sends no
     *  estimate (null) when it rests on fewer than 3 transfers or under 2 MB — its meter is still guessing. Null on a
     *  player that does not count them (older apps); the server then rejects known meter defaults. Additive. */
    @SerialName("bandwidth_samples") val bandwidthSamples: Int? = null,
    @SerialName("bandwidth_bytes") val bandwidthBytes: Long? = null,
    /** 309a0 — this item's time from the load request to its first frame, where the player measures it (the Cast
     *  receiver). Additive. */
    @SerialName("first_frame_ms") val firstFrameMs: Long? = null,
    /** 309 (FR-309-11) — the variant this item started on (its BANDWIDTH), where the player knows it. Additive. */
    @SerialName("start_variant_bps") val startVariantBps: Long? = null,
    /** R381 (FR-R381-1) — true when every counter above is THIS item's own (an app with R381). Absent/false = an
     *  older app whose counters were the session's running totals and whose first-start wait of a reused player
     *  was counted as a stall: the backend never reads such a row's rebuffer counts (FR-R381-4). Additive. */
    @SerialName("per_item") val perItem: Boolean = false,
    /** R381 (FR-R381-3) — each counted stall of this item (newest 20): when, where, how much was buffered. */
    val stalls: List<QoeStall> = emptyList(),
    /** R381 (FR-R381-1) — the session's running totals, kept apart from the item's own counts. */
    @SerialName("session_rebuffer_count") val sessionRebufferCount: Int = 0,
    @SerialName("session_rebuffer_ms") val sessionRebufferMs: Long = 0,
    /** R381 (FR-R381-2) — waits that are not stalls, by cause (`start`, `seek`, `track_switch`, `variant_switch`,
     *  `rebuild`, `recovery`, and DEB-10543's `speaker_lock`): counted, never hidden, never a stall. */
    val waits: Map<String, Int> = emptyMap(),
    /** DEB-2205 (FR-1) — the stops after the first frame where the position did not move with buffer in hand (a frozen
     *  picture, `cause: frozen_with_buffer` in [stalls]): how many, and how long in total. [rebufferCount] keeps the
     *  buffer-empty kind. 0 from an older app. Additive. */
    @SerialName("frozen_count") val frozenCount: Int = 0,
    @SerialName("frozen_ms") val frozenMs: Long = 0,
    /** DEB-2205 (FR-3) — frames the video renderer drew this item, beside [droppedFrames] (dropped / rendered is what the 2 %
     *  rule and the lift's 0.1 % rule read). 0 from an older app. Additive. */
    @SerialName("rendered_frames") val renderedFrames: Long = 0,
    /** DEB-2205 (FR-3) — this direct play's decoder failed: the file's video codec family (`hevc`, `h264`, `av1`, `vp9`) and the
     *  video bitrate of the stream that failed (bits/s; null = the server reads it from the file). Sent once, with the hand-over
     *  that follows. Additive. */
    @SerialName("decode_failed_codec") val decodeFailedCodec: String? = null,
    @SerialName("decode_failed_bps") val decodeFailedBps: Long? = null,
    /** DEB-2205 (FR-4) — this direct play was left because its path could not carry it: the file's stream bitrate, which the
     *  server writes as `stalled_bps` (24 h hold, FR-309-1) beside the stall that would otherwise have said so. Additive. */
    @SerialName("stalled_bps") val stalledBps: Long? = null,
    /** DEB-5503 (FR-25) — where the time to this item's first frame went, on the first-frame report only (a Samsung's AVPlay): the
     *  start's request, `open()` to `prepareAsync` success, a direct play's FR-44 seek before `play()` (null = none), and prepared to
     *  the first frame with that seek taken out. Null on every other report and every other client. Additive. */
    @SerialName("start_request_ms") val startRequestMs: Long? = null,
    @SerialName("open_to_prepared_ms") val openToPreparedMs: Long? = null,
    @SerialName("start_seek_ms") val startSeekMs: Long? = null,
    @SerialName("prepared_to_first_frame_ms") val preparedToFirstFrameMs: Long? = null,
    /** DEB-8858 (FR-7) — this play's seek previews: the tiles a scrub drew, the scrubs that ended with no picture, and the last
     *  failure seen (`no_descriptor`, `fetch` or `decode`; null = none). 0 / null from an older app. Additive. */
    @SerialName("scrub_tiles_shown") val scrubTilesShown: Int = 0,
    @SerialName("scrub_tiles_missing") val scrubTilesMissing: Int = 0,
    @SerialName("scrub_tile_failure") val scrubTileFailure: String? = null,
    /** DEB-9201 (FR-1, FR-3) — how the item ended (`viewer`, `end`, `next`, `remote`, `error`, `hidden`, `replaced`,
     *  `still_watching` or `other`), on the final report only. Null from an older app and on every non-final report. Additive. */
    @SerialName("ended_by") val endedBy: String? = null,
    /** DEB-9201 (FR-2, FR-4) — the player's error CODE when the item ended on a player error: a `^[A-Za-z0-9_]{1,64}$` token or
     *  `unknown`, never the raw message (it can carry a URL). Whether FR-63's restream was tried, and the position it ended at. */
    @SerialName("play_error") val playError: String? = null,
    @SerialName("play_error_recovery_tried") val playErrorRecoveryTried: Boolean? = null,
    @SerialName("play_error_position_ms") val playErrorPositionMs: Long? = null,
    /** DEB-11791 (DEB-11787 FR-7) — the viewer seeks that landed this item, the time from each landing's seek call to the first
     *  frame the engine reports at the new position (summed, and the longest). A seek superseded before its picture moved counts
     *  once, as the later one. 0 from an older app. Additive. */
    val seeks: Int = 0,
    @SerialName("seek_to_picture_ms_sum") val seekToPictureMsSum: Long = 0,
    @SerialName("seek_to_picture_ms_max") val seekToPictureMsMax: Long = 0,
)

/** R381 (FR-R381-3) — one counted stall: a wait after this item's first frame that no seek, track switch, variant
 *  switch, engine rebuild or recovery explains. */
@Serializable
data class QoeStall(
    /** Milliseconds after this item's first frame. */
    @SerialName("after_first_frame_ms") val afterFirstFrameMs: Long,
    @SerialName("position_ms") val positionMs: Long,
    /** How far ahead of the playhead the buffer reached when the wait began. */
    @SerialName("buffered_ms") val bufferedMs: Long,
    @SerialName("duration_ms") val durationMs: Long,
    /** `start` within 10 s of the first frame, `mid` after. */
    val phase: String,
    @SerialName("variant_bps") val variantBps: Long? = null,
    /** DEB-2205 (FR-1, FR-8) — why the picture stopped: `buffer_empty`, `frozen_with_buffer`, `decode`, `recovery` or
     *  (DEB-10543) `speaker`. Absent on an older app's entries. Additive. */
    val cause: String? = null,
    /** DEB-2205 (FR-8) — how much was buffered ahead of the playhead when the stop began (same figure as [bufferedMs],
     *  under the name the spec uses). Additive. */
    @SerialName("buffer_ahead_ms") val bufferAheadMs: Long? = null,
    /** DEB-2205 (FR-8) — the rung the player was on: the variant's height and BANDWIDTH. Additive. */
    @SerialName("rung_height") val rungHeight: Int? = null,
    @SerialName("rung_bps") val rungBps: Long? = null,
    /** DEB-2205 (FR-8) — how many app-fed subtitle fetches were still pending when the stop began (FR-6). Additive. */
    @SerialName("pending_subtitle_loads") val pendingSubtitleLoads: Int? = null,
    /** DEB-3103 (FR-8) — why the stream was replaced, on a `recovery` entry: `encoder_failed`, `encoder_stuck`, `frozen`,
     *  `decode_failed`, `handover_now`, `handover_ahead`, `stall_to_ladder` or `step_cap`. Absent on any other entry. Additive. */
    val reason: String? = null,
)

/** DEB-2205 (FR-1) — the [QoeStall.cause] values. Only [BUFFER_EMPTY] is a *delivery* stall: it is the one the path caused. */
object QoeStallCause {
    const val BUFFER_EMPTY = "buffer_empty"
    const val FROZEN_WITH_BUFFER = "frozen_with_buffer"
    const val DECODE = "decode"
    const val RECOVERY = "recovery"
    /** DEB-10543 (DEB-8494 FR-7) — the picture stood because the Cast speaker its clock follows stalled or lost its lock mid-play. */
    const val SPEAKER = "speaker"
}

/** DEB-2205 (FR-1) — true for a stall the delivery path caused: [QoeStallCause.BUFFER_EMPTY], or an older app's entry
 *  with no cause (every entry it sends is one). A frozen picture, a decode signal, a recovery or a Cast speaker's stall
 *  says nothing about what the path can carry, so neither the stream record (FR-309-1) nor [StallRule] counts it. */
val QoeStall.isDeliveryStall: Boolean get() = cause == null || cause == QoeStallCause.BUFFER_EMPTY

/** R381 (FR-R381-7) — the next item's stream, prepared ahead of time with none of a start's side effects: nothing is
 *  reported to Jellyfin, no session moves, no tracker starts, no encode starts. `directPlay` false ⇒ nothing to
 *  prefetch (owner, 2026-10-08: a transcoded next episode is not preloaded until 309/313). */
@Serializable
data class PreparedStream(
    @SerialName("item_id") val itemId: String,
    @SerialName("direct_play") val directPlay: Boolean = false,
    /** The direct-play URL (absolute, carrying its own credential) when [directPlay]; null otherwise. */
    val url: String? = null,
    @SerialName("start_position_ms") val startPositionMs: Long = 0,
    /** When the URL stops being valid (epoch ms); a prefetch after it is dropped. */
    @SerialName("expires_at") val expiresAt: Long = 0,
)

@Serializable
data class PreparePlaybackRequest(
    @SerialName("item_id") val itemId: String,
    val capabilities: ClientCapabilities,
    /** DEB-10059 (FR-3) — Night sound: the TV's switch at the moment of this request (voices up, loud moments down). Absent (every other
     *  client, and an app before the switch) is off, and the stream is today's; an older server ignores it. Additive. */
    @SerialName("night_sound") val nightSound: Boolean = false,
)

/**
 * 309 (FR-309-6, owner 2026-10-07/08) — the viewer has been on a title's detail page for more than 2 s: the server may
 * start the encode Play would start (our own encoder only), so a transcode starts at once. [castDeviceId]: the Google
 * Cast device the phone is casting to (the warm encode is then made for that receiver, as its own device). The request
 * is repeated every 30 s while the page stays open (it keeps the encode from idling out) and cancelled with
 * `prewarm/cancel` the moment the viewer leaves. Additive: an older server answers 404, and the client ignores it.
 */
@Serializable
data class PrewarmRequest(
    @SerialName("item_id") val itemId: String,
    val capabilities: ClientCapabilities,
    @SerialName("audio_language") val audioLanguage: String? = null,
    @SerialName("audio_variant") val audioVariant: String? = null,
    @SerialName("cast_device_id") val castDeviceId: String? = null,
    /** DEB-10059 (FR-3) — Night sound: the TV's switch at the moment of this request (voices up, loud moments down). Absent (every other
     *  client, and an app before the switch) is off, and the stream is today's; an older server ignores it. Additive. */
    @SerialName("night_sound") val nightSound: Boolean = false,
)

/** 309 — what a prewarm did: `warm` (an encode is running), `direct` (the file plays untouched; nothing to warm) or
 *  `none` (the server won't warm it, [reason] says why). */
@Serializable
data class PrewarmResult(val status: String, val reason: String? = null)

@Serializable
data class PrewarmCancel(
    @SerialName("item_id") val itemId: String,
    @SerialName("cast_device_id") val castDeviceId: String? = null,
)

/** 309 (FR-309-3) — the client timed `GET /api/tv/probe`: [bytes] received in [ms] milliseconds. */
@Serializable
data class ProbeResult(val bytes: Long, val ms: Long)

@Serializable
data class SubTrack(
    val index: Int,
    val language: String?,
    val label: String?,
    val forced: Boolean = false,
    @SerialName("is_default") val isDefault: Boolean = false,
    val url: String?,
    /** R56 — "external" (VTT sideload), "embed" (native in-container, VobSub/DVDSub), "encode" (burn-in transcode, PGS). */
    @SerialName("delivery_method") val deliveryMethod: String = "external",
    /** DEB-2205 (FR-6) — the container's own stream index (ffprobe's) of an embedded text track; null for a sidecar, an image
     *  track, or a file the server could not match to its own scan. Unlike [index] (Jellyfin's, which a sidecar shifts) it never
     *  moves. Informational: a client fetches [url]. */
    @SerialName("container_index") val containerIndex: Int? = null,
)

/**
 * Per-audio-track metadata from Jellyfin's MediaStreams (R46), so the player picker can show the
 * human-readable title (e.g. "Synstolkning") instead of a bare language code. `label` is Jellyfin's
 * `DisplayTitle ?: Title`. Order matches the container's audio-stream order (used to map to the
 * player's enumerated audio tracks).
 */
@Serializable
data class AudioTrack(
    val index: Int,
    val language: String?,
    val label: String?,
    val codec: String? = null,
    val channels: Int? = null,
    @SerialName("is_default") val isDefault: Boolean = false,
    /** Phase 314b — the track lives in a separate file beside the video (a `.mka` sidecar), not in the container.
     *  The ticket lists every container track first, in the container's order, and external tracks after them,
     *  so a player that merges the sidecar sees its audio after the container's own. */
    val external: Boolean = false,
    /** Phase 314b — on a direct play to a client that declared [ClientCapabilities.externalAudio], where to fetch
     *  this external track: a path on this server (`/api/tv/stream/sidecar/{id}.mka`), resolved against the
     *  client's own server address. Null on a transcode (Jellyfin's stream carries it) and for container tracks. */
    @SerialName("external_url") val externalUrl: String? = null,
    /** Phase 314b (FR-314-5) — this track is a copy jellystructure added of another track (an AAC *Stereo* or an
     *  E-AC-3 *Surround*): the source's [index]. A picker shows the source and its copy as one row and plays the
     *  copy only on a device that can't decode the source. Null for every original track. */
    @SerialName("copy_of") val copyOf: Int? = null,
    /** DEB-10754 (FR-4) — the owner's label for this track; null when none, when stale, or when the file and Jellyfin's
     *  track list could not be matched. Older clients ignore it. */
    val edition: AudioEdition? = null,
)

/** Phase 314c — one picture version of a film (Jellyfin's media sources: the original and, say, a Dolby Vision
 *  profile 8.1 version beside it). [label] is plain words for the picker; [current] is the one this stream plays. */
@Serializable
data class VideoVersion(
    val id: String,
    val label: String,
    val current: Boolean = false,
)

@Serializable
data class StreamTicket(
    @SerialName("jellyfin_base_url") val jellyfinBaseUrl: String,
    /**
     * R271 (FR-R271-4) — **always the empty string.** The credential is gone; the field is not.
     *
     * It used to carry a raw Jellyfin access token to every client, and after FR-R271-2 it had
     * exactly zero consumers: its only reader in the whole product was `PlayerScreen`'s dead
     * URL-templating fallback. A credential that travels to a client for no reason is a credential
     * that can leak for no reason — so nothing populates it any more.
     *
     * ⚠ **But removing the field outright broke the household TV, and this is why it is still here.**
     * Deleting it from the DTO looked free — no reader left — and it is not: a client built before
     * the change declares `access_token` as **required**, so it cannot deserialize a ticket from a
     * server that stops sending one. Shipped in v1.31 and caught the same morning on the stue TV
     * (running v1.27): the backend negotiated `PlaybackInfo` fine, five times, and the TV showed
     * *"Couldn't reach the server"* — a client-side `MissingFieldException` wearing R237's
     * unreachable copy. Re-signing was not an escape either, since the installed build predates the
     * real upload keystore, so an update would have meant uninstall + re-pair.
     *
     * **No default, deliberately**: the server's `Json` has `encodeDefaults = false`, so a property
     * equal to its default is omitted from the wire — which is exactly the breakage again. It must be
     * present and empty, not absent. (Same trap as phase 238's `never_attempted`.)
     *
     * Removing it for real is a future phase, gated on every installed client being past v1.31 — not
     * on there being no reader, which was never the binding constraint.
     *
     * Not to be confused with Live TV's own `access_token` (`LiveTvModels.kt`), a different field on
     * a different model that this phase did not survey — it stays.
     */
    @SerialName("access_token") val accessToken: String,
    @SerialName("item_id") val itemId: String,
    val container: String,
    @SerialName("direct_play") val directPlay: Boolean,
    @SerialName("hls_url") val hlsUrl: String?,
    @SerialName("start_position_ms") val startPositionMs: Long = 0,
    val subtitles: List<SubTrack> = emptyList(),
    val audio: List<AudioTrack> = emptyList(),
    /** Retired in favour of [scrubPreviews] (DEB-5849, FR-1): no reader, null at every site, absent from the wire. Stays so the DTO keeps its shape. */
    @SerialName("trickplay_url") val trickplayUrl: String? = null,
    @SerialName("expires_at") val expiresAt: Long,
    /**
     * Phase 252 (FR-252-1) — Jellyfin's stream index of the subtitle **encoded into this stream's
     * video**, null when none. Only a burn-in restream sets it. Without it a client cannot know a
     * subtitle is already in the picture, and leaves its own text track rendering on top — the
     * "two subtitles at once" report. Additive with a default on purpose: an older client ignores it,
     * and `encodeDefaults = false` keeps a null off the wire entirely (contrast [accessToken]).
     */
    @SerialName("burned_subtitle_index") val burnedSubtitleIndex: Int? = null,
    /**
     * Phase 253 (FR-253-2) — on a TRANSCODE, Jellyfin's index of the one audio track this stream
     * carries (matches an [AudioTrack.index] in [audio]); a fact read back from Jellyfin's own URL,
     * never an echo of the request. Null on direct play, where the container carries every track and
     * the player selects. It is how a picker shows — and changes — the audio of an HLS session.
     */
    @SerialName("audio_stream_index") val audioStreamIndex: Int? = null,
    /**
     * R291 (FR-R291-2) — this transcode's master lists EVERY audio track as an HLS rendition (the carried
     * one muxed, the others audio-only; see the backend's `AudioRenditions`), so the player switches audio
     * by selecting a rendition instead of asking for a new stream. [hlsUrl] is then a path on this server,
     * `/api/tv/stream/{id}/master.m3u8`, which the client resolves against its own server address. Set
     * only for a client that declared [ClientCapabilities.hlsAudioRenditions]; false everywhere else.
     */
    @SerialName("audio_renditions") val audioRenditions: Boolean = false,
    /** 308 (FR-308-1) — [hlsUrl] is a composed master with a ladder of video variants; the player adapts on its own. */
    @SerialName("adaptive") val adaptive: Boolean = false,
    /**
     * 308 (FR-308-3) — what this device itself measured the path to carry on its recent HLS plays (the median of its
     * last R216 bandwidth estimates), bits/s; null when it has measured nothing yet. A player seeds its own throughput
     * estimate with it, so the first variant is the one the measurements say plays without stopping; from the first
     * segment on, the player's live measurement decides. Never a limit, never a setting.
     */
    @SerialName("measured_bandwidth_bps") val measuredBandwidthBps: Long? = null,
    /** R368 (dev review item 8) — the server's playback session this start belongs to; the client echoes it on its
     *  progress and stop reports. Absent from an older server (and then nothing is echoed). */
    @SerialName("session_id") val sessionId: String? = null,
    /** 313 (FR-313-13) — who makes this stream: `ours` (jellystructure's own encoder: every rung from one job, a switch
     *  never waits for a new encode), `jellyfin` (a Jellyfin transcode) or `direct`. Absent from an older server. A
     *  player relaxes its climb rule on `ours` (309 FR-309-4 / 313 FR-313-14). Additive. */
    val encoder: String? = null,
    /** 309 (FR-309-2) — the variant the server listed first (its BANDWIDTH): where this device should start. Null with
     *  one stream. Diagnostic: the player starts on the first listed variant, seeded with [measuredBandwidthBps]. */
    @SerialName("start_variant_bps") val startVariantBps: Long? = null,
    /** Phase 314c — the film's picture versions when it has more than one; empty otherwise (and from an older
     *  server). The picker offers a *Picture* choice only when there are two or more. */
    val versions: List<VideoVersion> = emptyList(),
    /** Phase 314c — the Jellyfin media source this stream plays (one of [versions]); a restream echoes it to keep
     *  the version, or names another to switch. Null when the film has a single version. */
    @SerialName("media_source_id") val mediaSourceId: String? = null,
    /** DEB-2205 (FR-4) — on a direct play, the file's whole stream bitrate (bits/s: size × 8 / length, what Jellyfin weighs, FR-309-15),
     *  so the player can compare it with its own bandwidth estimate. Null on a transcode and from an older server. Additive. */
    @SerialName("stream_bps") val streamBps: Long? = null,
    /** DEB-5849 (FR-1) — the pictures a scrub can show: where the sheets are and how they are cut. Null when the title has none
     *  (and from an older server); a client then shows the time only. Additive: an older client ignores the key. */
    @SerialName("scrub_previews") val scrubPreviews: ScrubPreviews? = null,
    /** DEB-10059 (FR-3, FR-5) — this stream's sound carries Night sound's filter. False when it was not asked for, or could not be
     *  given (FR-10: the TV then says so), and from an older server. An older client ignores the key. Additive. */
    @SerialName("night_sound") val nightSound: Boolean = false,
)

/**
 * DEB-5849 (FR-1) — a title's preview sheets: grids of [width] x [height] pixel tiles, [columns] x [rows] to a sheet, [count]
 * tiles in all, one every [intervalMs]. [url] is a path on this server with a literal `{sheet}` for the sheet's index
 * (FR-3's route). `ScrubPreviewTile` (FR-5) says which tile a position falls on.
 */
@Serializable
data class ScrubPreviews(
    val url: String,
    val width: Int,
    val height: Int,
    val columns: Int,
    val rows: Int,
    val count: Int,
    @SerialName("interval_ms") val intervalMs: Long,
)

@Serializable
data class PlaybackState(
    val watched: Boolean,
    @SerialName("position_ms") val positionMs: Long,
    @SerialName("duration_ms") val durationMs: Long,
    val pct: Float,
)

// ─── Catalog ──────────────────────────────────────────────────────────────────

@Serializable
data class MediaCard(
    val id: String,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val kind: MediaKind = MediaKind.MOVIE,  // R318 (FR-R318-1) — a default, so an unknown value from a newer server falls back instead of failing the payload
    val title: String,
    val year: Int?,
    val genre: String?,
    val rating: String?,
    @SerialName("poster_url") val posterUrl: String?,
    @SerialName("backdrop_url") val backdropUrl: String?,
    @SerialName("progress_pct") val progressPct: Float? = null,
    @SerialName("next_up_label") val nextUpLabel: String? = null,
    // R113: season/episode of the specific episode this card resumes/queues (Continue Watching),
    // surfaced as a small on-image badge for TV shows. Null for movies / when unknown.
    @SerialName("season_number") val seasonNumber: Int? = null,
    @SerialName("episode_number") val episodeNumber: Int? = null,
    /** R309 (FR-R309-7): the highest episode a multi-episode file holds (Phase 149), so the badge reads
     *  S1:E1–3 and not S1:E1. Present only when the card's file holds more than one episode; [episodeNumber]
     *  stays the lowest. Additive: an app that predates it keeps drawing S1:E1. */
    @SerialName("episode_number_end") val episodeNumberEnd: Int? = null,
    val badge: String? = null,
    val watched: Boolean = false,
    /** R149: true when Sonarr is enabled, the series is continuing, and a next-airing date exists. */
    @SerialName("upcoming_episode") val upcomingEpisode: String? = null,
    /** DEB-1482 (FR-2): Sonarr's airing instant (ISO-8601 UTC) for [upcomingEpisode], present exactly when it is. The app turns it
     *  into the viewer's own weekday; [upcomingEpisode] keeps the bare code because an app that predates this wraps it in "Soon • …". */
    @SerialName("upcoming_air_utc") val upcomingAirUtc: String? = null,
    /** Phase 155 — normalized age 0-18 (CertificationResolver.normalizedAge()); never null, defaults to
     *  18 for an unmapped or uncertified title. A gate value for filtering/kids-gating, not a label —
     *  never render this as "18+" on its own; [rating] is still what R153's regional chip displays. */
    @SerialName("age_rating") val ageRating: Int = 18,
    /** Phase 202 (FR-202-5) — R240's L/J facts, populated only on Home content-row items and only when
     *  the household's resolved [RaviloConfig.focusDetail] isn't "none". Null everywhere else (hero,
     *  channel rail, browse, search, related) — the same additive-field discipline [BrowseCard.genres]/
     *  R164's IMDb-rating precedent already set for this card. */
    @SerialName("focus_detail") val focusDetail: FocusDetailFacts? = null,
    /** R325 (FR-R325-3) — `4K` · `HDR` · `4K HDR`, else null: the only badge a tile carries for picture quality
     *  (a 1080p or SD title has none). Resolved server-side from the file's video track; older apps ignore it. */
    @SerialName("quality_badge") val qualityBadge: String? = null,
    /** DEB-2916 (FR-6) — the air date (`yyyy-MM-dd`) of the episode this Continue Watching card points at. Set only on a
     *  newest-first series' card, and only when the episode has an air date; an app that predates it keeps its code badge. */
    @SerialName("episode_air_date") val episodeAirDate: String? = null,
    /** DEB-5432 (FR-5a) — the `HH:mm` that episode aired at, set exactly where [episodeAirDate] is and only when the episode has a time.
     *  The page's own clock, no time zone. An app that predates it shows the date alone. */
    @SerialName("episode_air_time") val episodeAirTime: String? = null,
    /** DEB-11097 (DEB-11072 FR-4) — the recorded date as `YYYY`, `YYYY-MM` or `YYYY-MM-DD`; null when Undated. Filled on the cards in [TimelineFeed.items], elsewhere null. */
    val recorded: String? = null,
    /** DEB-11097 (DEB-11072 FR-4) — the title's length in seconds, null when unknown. Filled on the cards in [TimelineFeed.items], elsewhere null. */
    @SerialName("runtime_seconds") val runtimeSeconds: Int? = null,
    /** DEB-11111 (DEB-11072 FR-13) — the ids of the people credited on this title, as strings matching [Person.id] (an own person's is negative), in billing order.
     *  Filled on the cards in [TimelineFeed.items], elsewhere empty. An app that predates it ignores it. */
    val people: List<String> = emptyList(),
)

/**
 * Phase 202 (FR-202-5) — the per-title fact set R240's L (foot status line) and J (row-opens) directions
 * render, carried on a Home content-row [MediaCard]. Facts only, no presentation: the client formats
 * these against its own en/da/fo string table (R240 FR-R240-11) rather than being shipped prose.
 * "Where you left off" rides [MediaCard]'s own [MediaCard.progressPct]/[MediaCard.nextUpLabel] — not
 * duplicated here. Deliberately **no artwork of any kind** — dropping round 1's overlay directions took
 * the backdrop/logo fetch back out of this payload (see the phase 202 spec's Current-state note).
 */
@Serializable
data class FocusDetailFacts(
    val year: Int? = null,
    /** Format/quality label, e.g. "4K HDR" / "1080p" (same resolution as [BrowseCard.quality]). */
    val badge: String? = null,
    /** Series only — distinct season count. */
    val seasons: Int? = null,
    /** Series only — total episode count across all seasons. */
    val episodes: Int? = null,
    /** Movie only — null for a series (seasons/episodes stand in for it on the strip). */
    @SerialName("runtime_minutes") val runtimeMinutes: Int? = null,
    @SerialName("rating_badge") val ratingBadge: RatingBadge? = null,
    @SerialName("imdb_rating") val imdbRating: TvImdbRating? = null,
    /** R221 — every genre, in TMDB's own order (the first is primary). */
    val genres: List<String> = emptyList(),
    @SerialName("audio_languages") val audioLanguages: List<String> = emptyList(),
    @SerialName("subtitle_languages") val subtitleLanguages: List<String> = emptyList(),
    val overview: String? = null,
)

/**
 * R187 — one browse-page grid tile: the same [card] every other surface uses, plus the extra per-item
 * facets the browse page's facet bar needs (genre list, audio languages, quality, channel membership).
 * Deliberately NOT folded into [MediaCard] itself — every other card-consuming surface (Home rows,
 * search, Continue Watching) would pay for fields it never uses; R164's decision to keep IMDb rating off
 * MediaCard for the same reason is the precedent this follows. The browse page fetches the FULL
 * seed-matching set in one call ([SeededBrowseResponse] — this project's catalog is a few hundred items,
 * confirmed cheap at that scale) and does all facet counting/filtering/sorting client-side from it, so
 * no further round trip is needed as the viewer toggles facets.
 */
@Serializable
data class BrowseCard(
    val card: MediaCard,
    val genres: List<String> = emptyList(),
    @SerialName("audio_languages") val audioLanguages: List<String> = emptyList(),
    /** DEB-8861 (DEB-8848, FR-3) — the title's subtitle languages (not forced, offered; ISO 639-1 where one exists), distinct, first-seen
     *  order. Additive; empty on an older server. Browse-only, like [audioLanguages]. */
    @SerialName("subtitle_languages") val subtitleLanguages: List<String> = emptyList(),
    /** e.g. "4K HDR" / "1080p" / "720p" / "SD". Null when the item has no probed video track yet. */
    val quality: String? = null,
    /** Ravilo channel ids (`ChannelConfig.id`) this item currently belongs to. */
    val channels: List<String> = emptyList(),
    /** For client-side sort-by-IMDb only (FR-RV-BROWSE1-7) — deliberately NOT added to [MediaCard]
     *  itself, per R164's existing payload-bloat decision to keep it detail-DTO-only; [BrowseCard] is
     *  its own additive wrapper, so this doesn't reopen that decision for every other card surface. */
    @SerialName("imdb_rating") val imdbRating: TvImdbRating? = null,
    /** R253 (FR-R253-3) — Jellyfin's `SortName` (225 FR-225-3); null until the item's next scan. Browse-only, like [imdbRating]. */
    @SerialName("sort_name") val sortName: String? = null,
    /** Phase 271 (FR-271-5) — the TMDB id of each of [genres], aligned; null for a genre added by hand. */
    @SerialName("genre_ids") val genreIds: List<Int?> = emptyList(),
    /** Phase 268 (FR-268-7) — the title's size on disk in bytes (a series: the whole series), for R317's
     *  *Size* sort. Browse-only, like [imdbRating]; absent when unknown. */
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    /** R325 (FR-R325-4) — the TMDB ids of this title's cast and crew (capped), for the *Cast or crew* facet; the
     *  names ride [SeededBrowseResponse.people]. Browse-only, like [imdbRating]. */
    val people: List<Int> = emptyList(),
    /** DEB-2837 (FR-7) — the title's rating (IMDb, else TMDB) when it meets `DEFAULT_MIN_VOTES`, for the *IMDb* sort
     *  so a title only TMDB rates sorts where the row put it. Browse-only, like [imdbRating]; absent when unrated. */
    @SerialName("rating_score") val ratingScore: Double? = null,
    /** DEB-4074 (DEB-4032, FR-4) — the ids of the Jellyfin collections (`BoxSet`) that hold this title, for the *Collection* chip;
     *  the names ride [SeededBrowseResponse.boxSets]. Additive; empty on an older server. Browse-only, like [imdbRating]. */
    @SerialName("box_sets") val boxSets: List<String> = emptyList(),
)

/** Request body for the seeded-browse endpoints — the row's (channel-ANDed) [Row.seedQuery] plus the
 *  page's own [Row.seedMediaKind], re-submitted verbatim by the client. Null query = no additional
 *  filter (the Movies/Series nav case — media kind only). */
@Serializable
data class SeededBrowseRequest(
    val query: ConditionGroup? = null,
    @SerialName("media_kind") val mediaKind: String? = null,
)

@Serializable
data class SeededBrowseResponse(
    val items: List<BrowseCard>,
    val total: Int,
    /** R325 (FR-R325-4) — every person credited on [items], by title count: [FacetItem.id] is the TMDB person
     *  id the cards' [BrowseCard.people] carry, [FacetItem.name] the name. Additive; empty on an older server. */
    val people: List<FacetItem> = emptyList(),
    /** DEB-4074 (DEB-4032, FR-4) — each Jellyfin collection that holds at least one of [items], and only those, so a collection
     *  whose members are all hidden from this viewer is never named to them. [BoxSetFacet.id] is what the cards' [BrowseCard.boxSets]
     *  carry. Additive; empty on an older server. */
    @SerialName("box_sets") val boxSets: List<BoxSetFacet> = emptyList(),
)

/** DEB-4074 (DEB-4032, FR-4) — a Jellyfin collection as the browse page's *Collection* chip names it. */
@Serializable
data class BoxSetFacet(val id: String, val name: String)

@Serializable
data class Person(
    val id: String,
    val name: String,
    val role: String?,
    @SerialName("image_url") val imageUrl: String?,
)

/**
 * DEB-8694 (DEB-8652 FR-3) — `GET /api/tv/browse/person/{tmdbId}/profile`: who a person is, from TMDB's `/person/{id}`. Every field but
 * [id] and [name] may be null. [birthday] and [deathday] are whole ISO dates or null (a bare year is null, FR-2.3). [biography] is null,
 * never "", when TMDB has none, and carries no trailing Wikipedia attribution line (FR-2.4); [biographyLanguage] says which language it is in
 * (the viewer's, or `en` when the server fell back). [imageUrl] is TMDB's `h632` profile picture.
 */
@Serializable
data class PersonProfile(
    val id: Int,
    val name: String,
    @SerialName("image_url") val imageUrl: String? = null,
    val biography: String? = null,
    @SerialName("biography_language") val biographyLanguage: String? = null,
    val birthday: String? = null,
    val deathday: String? = null,
    @SerialName("place_of_birth") val placeOfBirth: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
)

// ─── Home feed ────────────────────────────────────────────────────────────────

@Serializable
data class Hero(
    val item: MediaCard,
    @SerialName("tagline_kicker") val taglineKicker: String?,
    @SerialName("backdrop_url") val backdropUrl: String,
    @SerialName("logo_url") val logoUrl: String?,
    /** Phase 232 (FR-232-6) — `"light"` | `"dark"`: the ink the clearlogo is drawn in; absent = not judged yet. */
    @SerialName("logo_ink") val logoInk: String? = null,
    val badge: String?,
    val synopsis: String? = null,
)

@Serializable
data class Channel(
    val id: String,
    val name: String,
    @SerialName("logo_url") val logoUrl: String?,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val style: ChannelStyle = ChannelStyle.TEXT,  // R318 (FR-R318-1) — a default, so an unknown value from a newer server falls back instead of failing the payload
    @SerialName("brand_color") val brandColor: String?,
    @SerialName("padding_logo") val paddingLogo: ChannelButtonPadding? = null,
    @SerialName("padding_text") val paddingText: ChannelButtonPadding? = null,
    /** DEB-11097 (DEB-11072 FR-4) — how this collection's page is drawn. Known before the collection is opened, because it rides the rail. */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val layout: ChannelLayout = ChannelLayout.ROWS,
)

/**
 * DEB-11097 (DEB-11072 FR-4) — a Timeline collection's own list: its admin defaults and **every** title in it that the viewer may see, in no
 * promised order (the app bands and sorts them, [TimelineBands]). Sent on `GET /api/tv/channel/{id}` only, and only for a collection whose
 * [Channel.layout] is [ChannelLayout.TIMELINE]. Additive: an app that predates it draws [HomeFeed.rows].
 */
@Serializable
data class TimelineFeed(
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val order: TimelineOrder = TimelineOrder.NEWEST,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val group: TimelineGroup = TimelineGroup.FIVE_YEARS,
    val items: List<MediaCard> = emptyList(),
    /** DEB-11111 (DEB-11072 FR-13) — everyone credited on at least one title in [items], own people and TMDB people alike, by how many of those titles credit them, then by name.
     *  An own person's [Person.imageUrl] is signed (FR-12). An app that predates it ignores it. */
    val people: List<Person> = emptyList(),
)

@Serializable
data class Row(
    val id: String,
    val title: String,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val kind: RowKind = RowKind.CUSTOM,  // R318 (FR-R318-1) — a default, so an unknown value from a newer server falls back instead of failing the payload
    val items: List<MediaCard>,
    /** R187 — this row's resolvable seed for a "→ See all" browse page: the same condition tree
     *  (already ANDed with the channel's own query when this row is channel-scoped) the server used to
     *  build [items], re-submittable to the seeded-browse endpoint to get the FULL matching set with
     *  facets. Null for CONTINUE (not condition-tree-representable — needs its own dedicated resolution
     *  path, see the R187 spec's §G-4) and whenever a row was built by legacy code that hasn't been
     *  updated to populate it. [seedMediaKind] ("MOVIE"/"SERIES"/null) is a separate, non-tree filter —
     *  mirrors [RowConfig.mediaKind] / `BrowseService.browse`'s own `kind` param. Whether to actually
     *  show a "→ See all" tile is a client decision: [items] is already capped at 30 and never
     *  truncates below the row's true count when that count is <= 30, so `items.size > 8` is exactly
     *  equivalent to "the full seed has more than 8 items" — no separate total-count field is needed. */
    val seedQuery: ConditionGroup? = null,
    val seedMediaKind: String? = null,
    /** Phase 225 (FR-225-8) — the key [items] is ordered by, so R253's See-all page can open in the same
     *  order with no config round trip. Set on workbench rows with an explicit order; the PIN LIST IS
     *  NEVER SENT (the viewer sees an order, never a reason). */
    @SerialName("sort_by") val sortBy: String? = null,
    @SerialName("sort_descending") val sortDescending: Boolean? = null,
    /** R187 — the seed's TRUE match count, before the [items] cap. [items].size alone undercounts once
     *  a row is actually truncated (ROW_ITEM_LIMIT), which is exactly when a See-all count needs to be
     *  right. Null alongside a null [seedQuery]/[seedMediaKind] (nothing to count beyond [items]). */
    val seedTotalCount: Int? = null,
    /** Phase 269 (FR-269-2) — this row is the viewer's *Recommended* row, sent as [RowKind.CUSTOM] with no
     *  seed so an installed app draws it as a plain row. An app with R318 opens its *See all* from
     *  `GET /api/tv/recommendations` (with `channel=` when the row is on a channel page). */
    val recommendations: Boolean = false,
)

/** R187 / R318 — whether a row offers a "→ See all" tile: a seeded or Continue row past eight titles
 *  (R187's rule), a seeded row whose seed matches more titles than it draws, cut short by its length
 *  (FR-RV-BROWSE1-1a), or a Recommended row whose list holds more than the row shows (FR-R318-2b). */
fun Row.offersSeeAll(): Boolean =
    (items.size > 8 && (kind == RowKind.CONTINUE || seedQuery != null || seedMediaKind != null)) ||
        ((seedQuery != null || seedMediaKind != null) && (seedTotalCount ?: 0) > items.size) ||
        (recommendations && (seedTotalCount ?: 0) > items.size)

@Serializable
data class HomeFeed(
    val heroes: List<Hero>,
    val channels: List<Channel>,
    val rows: List<Row>,
    @SerialName("hero_height_pct") val heroHeightPct: Int = 56,
    @SerialName("auto_advance_seconds") val autoAdvanceSeconds: Int = 7,
    @SerialName("tile_shape") val tileShape: TileShape = TileShape.POSTER,
    // R159 — portrait-only hero height override (20-100); null = no override, portrait uses heroHeightPct.
    @SerialName("portrait_hero_height_pct") val portraitHeroHeightPct: Int? = null,
    // Phase 147/R177 — placement for the Home "On now" row / Live TV collection; null = not configured
    // (Live TV disabled or never placed) — the client renders no Live TV surface at all in that case.
    @SerialName("live_tv_home") val liveTvHome: LiveTvHomePlacement? = null,
    // Phase 202 (FR-202-1/2) — the household's resolved focus-detail mode + delay, mirrored from
    // [RaviloConfig] onto this feed so a client never needs a second round trip to `/api/tv/config`
    // before it can render the first focused tile (FR-202-7). "none"/170 default matches
    // [RaviloConfig]'s own defaults for every pre-202 test/mock HomeFeed construction.
    @SerialName("focus_detail") val focusDetail: String = "none",
    @SerialName("focus_detail_delay_ms") val focusDetailDelayMs: Int = 170,
    /** DEB-11097 (DEB-11072 FR-4) — a Timeline collection's list; null for Home and for a Rows collection. An app that knows it draws this and takes only Continue Watching from [rows]. */
    val timeline: TimelineFeed? = null,
)

// ─── Detail ───────────────────────────────────────────────────────────────────

/** Phase 106: server-resolved age-rating certification badge (region-cascade winner). Null = the item
 *  has no certification data at all. Ravilo never re-runs the cascade — it only renders this (R153). */
@Serializable
data class RatingBadge(
    val region: String,
    val code: String,
    val tier: Int,
    val fallback: Boolean = false,
)

/** R149: Next scheduled unaired episode (Sonarr-sourced, server-pushed). Null = not applicable. */
@Serializable
data class NextAiring(
    val season: Int,
    val episode: Int,
    val title: String? = null,
    /** UTC-pinned ISO date: yyyy-MM-dd. */
    @SerialName("air_date") val airDate: String,
)

/**
 * R83: per-id play-state snapshot, returned by `GET /api/tv/playstate?ids=…`.
 * Null-absent ids are not in the response (item has no user data or was not found).
 */
@Serializable
data class CardPlayState(
    @SerialName("resume_ms") val resumeMs: Long = 0,
    val played: Boolean = false,
    @SerialName("played_pct") val playedPct: Float = 0f,
    // Bug fix — "My List": carried on the same playstate overlay as `played` (same Jellyfin UserData
    // bulk fetch, no extra round trip) so the detail screens' "+ My List" button has real state.
    val favorite: Boolean = false,
    /** R306 (FR-R306-5) — on a series' own entry only: the episode that series' Continue Watching entry
     *  points at (in progress, or next up), so its page resumes what the row shows. Absent otherwise. */
    @SerialName("continue_episode_id") val continueEpisodeId: String? = null,
    /** DEB-5840 (FR-5) — the id is a movie or series in the viewer's own Continue Watching list and is not hidden from it. An app
     *  that predates this never reads it; a backend that predates it never sends `true`, so the More control never appears there. */
    @SerialName("in_continue") val inContinue: Boolean = false,
    /** DEB-5840 (FR-5) — the id is in the viewer's Continue Watching list and the viewer removed it from the row. */
    @SerialName("continue_hidden") val continueHidden: Boolean = false,
)

/** Phase 150: the client-facing mirror of `dev.jellystructure.model.Stinger` — a mid/post-credits
 *  scene TMDB flags. Its mere presence tells the player to never auto-skip past it (R182). */
@Serializable
data class TvStinger(
    @SerialName("at_ms") val atMs: Long? = null,
    val kind: String,
)

/** Phase 150: the client-facing mirror of `dev.jellystructure.model.SegmentMarkers` — where this
 *  title's intro/credits segments start, so Ravilo (R182) can offer Skip Intro / Skip Credits instead
 *  of a fixed end-of-file guess. `source`/`confidence` are read-only display info for a future admin
 *  surface; the player only needs the timestamps + [stinger]. */
@Serializable
data class TvSegmentMarkers(
    @SerialName("intro_start_ms") val introStartMs: Long? = null,
    @SerialName("intro_end_ms") val introEndMs: Long? = null,
    @SerialName("credits_start_ms") val creditsStartMs: Long? = null,
    val stinger: TvStinger? = null,
)

@Serializable
data class Episode(
    val id: String,
    @SerialName("episode_number") val episodeNumber: Int,
    val title: String,
    val runtime: Int,
    val overview: String?,
    @SerialName("still_url") val stillUrl: String?,
    /** R83: null until hydrated from `/api/tv/playstate`; R84 overlays it. */
    val playback: PlaybackState? = null,
    /** R148: episode first-air date (ISO yyyy-MM-dd) from the scanned MediaItem. Null = no date line. */
    @SerialName("air_date") val airDate: String? = null,
    /** DEB-5432 (FR-5a): the `HH:mm` this episode aired at, from the time Auto-fetch wrote into its file name under `datetime` numbering,
     *  read only when the name's date is [airDate]. The page's own clock, no time zone. Null = no time. */
    @SerialName("air_time") val airTime: String? = null,
    /**
     * Phase 149: the shared physical file this episode lives in — episodes sharing this value are a
     * "multi-episode file" (e.g. `S01E01E02E03.mkv`); the client groups by it to render one combined
     * card instead of N. Never parsed by the client (constitution: renders server-pushed state only).
     */
    val file: String = "",
    /** Phase 149: 0-based position within [file]'s group, ordered by episode number. */
    @SerialName("part_index") val partIndex: Int = 0,
    /** Phase 149: size of [file]'s group (1 for a normal single-episode file). */
    @SerialName("part_count") val partCount: Int = 1,
    /** Phase 149: this episode's start offset (ms) within [file], when the container's chapter count
     *  matched the contained-episode count. Null when the file has no usable chapters. */
    @SerialName("chapter_start_ms") val chapterStartMs: Long? = null,
    /** Phase 149: true only when every episode in [file]'s group got a chapter offset. */
    @SerialName("has_chapters") val hasChapters: Boolean = false,
    /** Phase 150: this episode's own intro/credits segments (R182 Skip Intro / Skip Credits). */
    val segments: TvSegmentMarkers = TvSegmentMarkers(),
    /** R222 (Phase 185 FR-185-9): resolved server-side, per file, for the requesting device. Null ⇒
     *  render nothing (FR-R222-1) — never derive, never re-check client-side. A Phase 149 combined file
     *  carries this on every episode in the group, but the value is identical across them (one file, one
     *  note) — R222's client groups them into one card and shows it once, not per episode. */
    @SerialName("playback_note") val playbackNote: PlaybackNote? = null,
)

/**
 * Phase 185 (FR-185-5) — the whole resolved verdict for one (device, file): whether tonight's playback
 * will be slow to start here, and how sure the server is. R222 renders the two sentences this maps to
 * and nothing else — no bitrate, ceiling, margin or delivery method ever crosses to the client (R180
 * FR-RV-ASP1-2, and the constitution's frontend-renders-server-pushed-state-only rule).
 */
@Serializable
data class PlaybackNote(
    /** The user-set device name this note is FOR (e.g. "Bedroom TV") — the server owns this string too,
     *  so a model name never has a path to a viewer (FR-R222-3). */
    val device: String,
    /** `"measured"` (≥3 start samples for this device+file — [seconds] is their median) or `"expected"`
     *  (the predicate fired but there's no history yet — no [seconds]). */
    val basis: String,
    val seconds: Int? = null,
)

@Serializable
data class Season(
    val index: Int,
    val name: String,
    val episodes: List<Episode>,
    /** R194 — this season's own poster URL. The client 404s through to the series' own [MediaCard.posterUrl]
     *  when this season has none on disk (never guaranteed non-null/non-404, unlike other image URLs here). */
    @SerialName("poster_url") val posterUrl: String? = null,
    /** DEB-5321 (FR-3): the admin's own name for this season, null when there is none. [name] already carries it. */
    @SerialName("custom_name") val customName: String? = null,
)

@Serializable
data class SeriesProgress(
    @SerialName("watched_count") val watchedCount: Int,
    @SerialName("total_count") val totalCount: Int,
    @SerialName("resume_episode_id") val resumeEpisodeId: String?,
    @SerialName("resume_label") val resumeLabel: String?,
)

/** Phase 130: one official trailer reference (YouTube/Vimeo) — catalog-only, populated straight from
 *  the stored MediaItem.trailer. Null when the title has none; every consumer (R163) is conditional. */
@Serializable
data class TvTrailer(
    val site: String,   // "youtube" | "vimeo"
    val key: String,
    val name: String? = null,
)

/** Phase 131: IMDb rating — catalog-only, populated straight from the stored MediaItem.imdbRating
 *  (never fetched at detail-read time). Null when the title has no rating yet. R164 renders it. */
@Serializable
data class TvImdbRating(
    @SerialName("aggregate_rating") val aggregateRating: Double,
    @SerialName("vote_count") val voteCount: Long,
    /** R387 (FR-R387-1) — the title's IMDb id (`tt` + digits), null when absent or malformed; [imdbTitleUrl]
     *  turns it into the page the detail chip opens. Additive: an older server sends none. */
    @SerialName("imdb_id") val imdbId: String? = null,
)

/** DEB-10266 (FR-21) — one subtitle language of a title and whether this entry is its SDH track (a language with both kinds is two entries, plain first). */
@Serializable
data class SubtitleVariant(
    val language: String,
    val sdh: Boolean = false,
)

/** DEB-10266 (FR-21) — what *Details* draws under *Subtitles*: the server's entries, or, from an older server that sends none, [languages] with no badge. */
fun subtitleEntriesOf(variants: List<SubtitleVariant>, languages: List<String>): List<SubtitleVariant> =
    variants.ifEmpty { languages.map { SubtitleVariant(it) } }

@Serializable
data class MovieDetail(
    val card: MediaCard,
    val synopsis: String?,
    val runtime: Int,
    val cast: List<Person>,
    val related: List<MediaCard>,
    /** R83: null until hydrated from `/api/tv/playstate`; R84 overlays it. */
    val playback: PlaybackState? = null,
    @SerialName("audio_languages") val audioLanguages: List<String> = emptyList(),
    @SerialName("subtitle_languages") val subtitleLanguages: List<String> = emptyList(),
    /** DEB-10266 (DEB-9839, FR-21) — [subtitleLanguages], split by SDH. Additive; empty on an older server (draw [subtitleLanguages] then). */
    @SerialName("subtitle_variants") val subtitleVariants: List<SubtitleVariant> = emptyList(),
    /** R130: clearlogo proxy URL (always set when the item has a Jellyfin id); the app falls back to
     *  the title as text if it's null or the image 404s. */
    @SerialName("logo_url") val logoUrl: String? = null,
    /** Phase 232 (FR-232-6) — `"light"` | `"dark"`: the ink the clearlogo is drawn in; absent = not judged yet. */
    @SerialName("logo_ink") val logoInk: String? = null,
    /** Phase 106: server-resolved age-rating badge (R153 renders it). Null = no certification data. */
    @SerialName("rating_badge") val ratingBadge: RatingBadge? = null,
    /** Phase 130: null when TMDB has no usable trailer. R163 renders the Play-Trailer button. */
    val trailer: TvTrailer? = null,
    /** Phase 131: null when the title has no IMDb rating yet. R164 renders it. */
    @SerialName("imdb_rating") val imdbRating: TvImdbRating? = null,
    /** R181 — the title's own original-audio language (ISO code), for the player's "Dubbed" badge on
     *  audio tracks in a different language. Null when unknown. */
    @SerialName("original_language") val originalLanguage: String? = null,
    /** Phase 150: this movie's own intro/credits segments (R182 Skip Intro / Skip Credits). */
    val segments: TvSegmentMarkers = TvSegmentMarkers(),
    /** R221 — every genre, in TMDB's own order (the first is "primary" — [MediaCard.genre] is already
     *  `genres.firstOrNull()`, this is the rest). Deliberately on the detail DTO, not [MediaCard] itself —
     *  same reasoning as [BrowseCard.genres]/R164's IMDb-rating precedent: every other card-consuming
     *  surface (Home rows, search, Continue Watching) would pay for a field only the detail page renders. */
    val genres: List<String> = emptyList(),
    /** Phase 271 (FR-271-5) — the TMDB id of each of [genres], aligned; null for a genre added by hand. */
    @SerialName("genre_ids") val genreIds: List<Int?> = emptyList(),
    /** R222 (Phase 185 FR-185-5): resolved server-side, for the requesting device, from this movie's own
     *  file. Null ⇒ render nothing. See [Episode.playbackNote]'s doc — same field, same contract; a
     *  series carries it per-episode instead of here (FR-R222-5: a ceiling is per device, a bitrate is
     *  per file, and a series hero has no single file to speak for). */
    @SerialName("playback_note") val playbackNote: PlaybackNote? = null,
    /** R325 (FR-R325-1/2) — the About section's facts; absent on an older server. */
    val about: AboutFacts? = null,
    /** DEB-11501 (a-title-shows-its-extras FR-6) — this title's extras (featurettes, deleted scenes, a local trailer file), in the order the Extras tab
     *  draws them. Additive: an app that predates it ignores it, and a payload without it decodes to empty. */
    val extras: List<TvExtra> = emptyList(),
    /** DEB-11800 (a-title-in-a-collection-shows-the-collection-on-a-tab FR-2) — the Jellyfin collections that hold this title, smallest first, then by
     *  name. Additive: an app that predates it ignores it, and a payload without it decodes to empty (no Collection tab). */
    val collections: List<TvCollection> = emptyList(),
)

/**
 * DEB-11800 (a-title-in-a-collection-shows-the-collection-on-a-tab FR-2) — one Jellyfin collection as a title page shows it. [id] is the collection's
 * Jellyfin id, used by an app only as a key. [items] are its members this viewer may see, **in release order** (FR-3, never the order they were added),
 * the opened title included in its place, at most 100, hydrated with the viewer's watched state as `related` is.
 */
@Serializable
data class TvCollection(
    val id: String,
    val name: String,
    val items: List<MediaCard> = emptyList(),
)

/**
 * DEB-11501 (a-title-shows-its-extras FR-6) — one extra of a film, music video, home video or series. [id] is the extra's Jellyfin id: every playback
 * route takes it, and refuses it under its title's access. [kind] is a **string**, never an enum, so a kind added later cannot fail an app's decode:
 * `trailer`, `featurette`, `behind_the_scenes`, `deleted_scene`, `interview`, `scene`, `short`, `clip` or `extra`. An app shows any value it does
 * not know as *Extra*. [imageUrl] is Jellyfin's own picture of it through the Ravilo image route, or null. [season] is a series' season number, null
 * for an extra of the whole series. [progress] (0.0–1.0) and [played] are the requesting viewer's own state for this extra.
 */
@Serializable
data class TvExtra(
    val id: String,
    val title: String,
    val kind: String = "extra",
    @SerialName("runtime_ms") val runtimeMs: Long? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    val season: Int? = null,
    val progress: Float = 0f,
    val played: Boolean = false,
)

/**
 * R325 (FR-R325-2) — what a title's About section states, from the facts the server already holds. Every
 * field is optional and the client draws only the rows it has: nothing is invented and nothing says *Unknown*.
 * Dates are `YYYY-MM-DD`, the country is ISO 3166-1 alpha-2 and the language ISO 639-1 — the client names both
 * in the viewer's language. [added] is jellystructure's own first-sighting stamp (epoch seconds), never the
 * file's mtime.
 */
@Serializable
data class AboutFacts(
    @SerialName("runtime_min") val runtimeMin: Int? = null,
    val released: String? = null,
    val director: String? = null,
    val creator: String? = null,
    @SerialName("studio_or_network") val studioOrNetwork: String? = null,
    val country: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    val added: Long? = null,
    val seasons: Int? = null,
    val episodes: Int? = null,
    /** DEB-3711 (FR-1) — the title's size on disk, the admin chip's figure (`MediaItem.sizeBytes()`); null while unknown. */
    @SerialName("size_bytes") val sizeBytes: Long? = null,
)

@Serializable
data class SeriesDetail(
    val card: MediaCard,
    val synopsis: String?,
    val seasons: List<Season>,
    val cast: List<Person>,
    val related: List<MediaCard>,
    /** R83: null until hydrated from `/api/tv/playstate`; R84 overlays it. */
    val progress: SeriesProgress? = null,
    @SerialName("audio_languages") val audioLanguages: List<String> = emptyList(),
    @SerialName("subtitle_languages") val subtitleLanguages: List<String> = emptyList(),
    /** DEB-10266 (DEB-9839, FR-21) — as on [MovieDetail]: the series' languages, split by SDH. Additive; empty on an older server. */
    @SerialName("subtitle_variants") val subtitleVariants: List<SubtitleVariant> = emptyList(),
    /** R130: clearlogo proxy URL; the app falls back to the title as text if null or the image 404s. */
    @SerialName("logo_url") val logoUrl: String? = null,
    /** Phase 232 (FR-232-6) — `"light"` | `"dark"`: the ink the clearlogo is drawn in; absent = not judged yet. */
    @SerialName("logo_ink") val logoInk: String? = null,
    /** R149: next scheduled unaired episode from Sonarr. Null = Sonarr off / ended / no date. */
    @SerialName("next_airing") val nextAiring: NextAiring? = null,
    /** Phase 106: server-resolved age-rating badge (R153 renders it). Null = no certification data. */
    @SerialName("rating_badge") val ratingBadge: RatingBadge? = null,
    /** Phase 130: null when TMDB has no usable trailer (series-level only). R163 renders the button. */
    val trailer: TvTrailer? = null,
    /** Phase 131: null when the title has no IMDb rating yet (the show-level rating). R164 renders it. */
    @SerialName("imdb_rating") val imdbRating: TvImdbRating? = null,
    /** R181 — the series' own original-audio language (ISO code), for the player's "Dubbed" badge on
     *  audio tracks in a different language. Null when unknown. */
    @SerialName("original_language") val originalLanguage: String? = null,
    /** R221 — every genre, in TMDB's own order. See [MovieDetail.genres]'s doc for why this lives here
     *  and not on [MediaCard]. */
    val genres: List<String> = emptyList(),
    /** Phase 271 (FR-271-5) — see [MovieDetail.genreIds]. */
    @SerialName("genre_ids") val genreIds: List<Int?> = emptyList(),
    /** R325 (FR-R325-1/2) — the About section's facts; absent on an older server. */
    val about: AboutFacts? = null,
    /** R343 (FR-R343-10) — this server clears a finished series on *Start over* (FR-R343-4). Absent (an
     *  older server) ⇒ the app labels the button *Play · S01E01* and plays the same episode. */
    @SerialName("start_over") val startOver: Boolean = false,
    /** R343 (FR-R343-5/10) — offer Shuffle: the series has 9 or more counted episodes (seasons ≥ 1 with a
     *  Jellyfin item; specials out) and this server leaves no resume point behind a shuffled play. */
    val shuffle: Boolean = false,
    /** DEB-2916 (FR-3) — the series is *newest first*: Play plays its newest episode and `shuffle` is false. The wire
     *  order of seasons and episodes stays ascending, Specials last; an app that knows this field reverses it. Absent
     *  (an older server) ⇒ false, today's list. */
    @SerialName("newest_first") val newestFirst: Boolean = false,
    /** DEB-11501 (FR-6) — the series' own extras, then each season's by season number; see [MovieDetail.extras]. */
    val extras: List<TvExtra> = emptyList(),
    /** DEB-11800 (FR-2) — the Jellyfin collections that hold this series; see [MovieDetail.collections]. */
    val collections: List<TvCollection> = emptyList(),
)

// ─── Search ───────────────────────────────────────────────────────────────────

@Serializable
data class SearchResults(
    val query: String,
    val items: List<MediaCard>,
    // Bug fix: total matching count, independent of how many `items` this particular page carries --
    // Browse's grid paginates now (R118 follow-up) and needs the true total for its "N titles" count,
    // not just the current page's size. Defaults to items.size for every existing non-paginated caller
    // (search()'s suggestions/results, which already return the full matching set in one response).
    val total: Int = items.size,
    /** R325 (FR-R325-5) — the viewer's genres the query names, as their own result group above the titles. */
    val genres: List<SearchGenreHit> = emptyList(),
    /** DEB-5842 (FR-2) — the actors and directors the query names, as their own result group under the genres. Additive:
     *  an installed app ignores it. Empty for a blank or short query. */
    val people: List<SearchPersonHit> = emptyList(),
)

/** DEB-5842 (FR-2) — one person a search matched. [id] is the TMDB id as a string (the same as [Person.id]), [imageUrl]
 *  the TMDB w185 face, [knownFor] the plain string `"acting"` or `"directing"` (a `String`, not an enum, because
 *  `RaviloWireJson` decodes enums strictly; an app that does not know a value shows no role line) and [count] how many
 *  of this viewer's titles credit them. */
@Serializable
data class SearchPersonHit(
    val id: String,
    val name: String,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("known_for") val knownFor: String? = null,
    val count: Int = 0,
)

/** R325 (FR-R325-5) — one genre a search matched: its TMDB id (null for a hand-added genre), the label in the
 *  viewer's language and how many of this viewer's titles carry it. A chip opens Browse seeded to it (R221). */
@Serializable
data class SearchGenreHit(val id: Int? = null, val label: String, val count: Int = 0)

/** DEB-5842 (FR-10) — `GET|POST|DELETE /api/tv/search/recent`: the viewer's last ten searches, newest first, kept on the
 *  account. Additive: an installed app never calls these routes. */
@Serializable
data class RecentSearches(val items: List<RecentSearch> = emptyList())

@Serializable
data class RecentSearch(
    val query: String = "",
    @SerialName("searched_at") val searchedAt: Long = 0L,
)

/** DEB-5842 (FR-10) — the body of `POST /api/tv/search/recent`. The query travels here, never in a URL (FR-11). */
@Serializable
data class RecentSearchRequest(val query: String = "")

// ─── Live events (R33) ──────────────────────────────────────────────────────────

/**
 * Pushed over the `/api/tv/events` WebSocket to a user's connected devices. `type` is `config_changed`
 * (R33) or `home_changed` (R248 — a stop or played/mark write was folded into the Home feed); `rev` is
 * a per-type monotonic counter the client uses to dedupe/skip redundant refreshes. The event is a
 * signal only — the client re-pulls the authoritative feed/config.
 */
@Serializable
data class TvEvent(val type: String, val rev: Long = 0)

/**
 * Pushed once a live Jellyfin playstate fetch completes for a user — every one of that user's connected
 * devices patches its already-rendered tiles in place (the same `WatchedBus` path R147 uses for a
 * locally-triggered "mark as watched"), so a fetch made to satisfy one device's `/api/tv/home` request
 * keeps every other open screen for that user in sync too, instead of each one needing its own
 * independent live round trip.
 */
@Serializable
data class PlaystateChangedEnvelope(
    val type: String = "",
    val patch: Map<String, CardPlayState> = emptyMap(),
)

/**
 * R152 — a Jellyfin dashboard "send message" relayed device-addressed over `/api/tv/events` (via the
 * Phase 110 session bridge). Payload-bearing, same envelope shape as [dev.jellystructure.shared.tv.AcquisitionChangedEnvelope].
 */
@Serializable
data class ServerMessageEnvelope(
    val type: String = "",
    val text: String = "",
    val header: String? = null,
    @SerialName("timeout_ms") val timeoutMs: Long? = null,
)

/**
 * R155 — a remote "play this" command (Home Assistant via Phase 111, or the Jellyfin dashboard cast
 * menu via the Phase 110 bridge), device-addressed over `/api/tv/events`. `kind` is resolved
 * server-side ("movie" | "series" | "episode") so the app never has to look it up.
 */
@Serializable
data class PlayItemEnvelope(
    val type: String = "",
    @SerialName("jellyfin_id") val jellyfinId: String = "",
    val kind: String = "movie",
    val title: String? = null,
    @SerialName("start_position_ms") val startPositionMs: Long = 0,
    // Phase 236 (FR-236-4) — which of a shared screen's own tokens to play this under; absent on a
    // single-session device (today's TVs), which keeps its one and only behaviour unchanged.
    @SerialName("session_user_id") val sessionUserId: String? = null,
    // R303 (FR-R303-2/7, dev review item 2) — what the player shows top right, resolved server-side so
    // the phone-driven TV play and the receiver-only app fetch nothing. Additive, never removed once
    // shipped. `kicker` is the episode's `S2 · E7` (the TV/phone build it from the detail; a receiver has
    // no detail to build it from); `series_name` is set for an episode only; `logo_url` is the FILM's or
    // the SERIES' clearlogo (never a season's or an episode's) and is absent when the title has none.
    val kicker: String? = null,
    @SerialName("series_name") val seriesName: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("logo_ink") val logoInk: String? = null,
    // R264 (FR-R264-3) — a receiver that fetches nothing still offers Skip Intro and a next-up card: the
    // title's intro/credits markers (the detail payloads' own lookup) and the episode after this one.
    // All optional and additive; an older push simply has neither.
    val segments: TvSegmentMarkers? = null,
    @SerialName("next_id") val nextId: String? = null,
    @SerialName("next_title") val nextTitle: String? = null,
    @SerialName("next_kicker") val nextKicker: String? = null,
    /** R343 (FR-R343-8) — [nextId] is the next entry of a shuffle, not the next episode in order: the
     *  next-up card says *UP NEXT · SHUFFLED*. Additive; a receiver older than this shows *UP NEXT*. */
    val shuffled: Boolean = false,
    /** DEB-7879 (R370 FR-R370-11) — the episode's Jellyfin series id, written for `kind` `episode` only. The app loads that
     *  series and advances by the local road's rules; absent, the push keeps its one hop. Additive; an older app ignores it. */
    @SerialName("series_id") val seriesId: String? = null,
    /** DEB-10314 (DEB-9778 FR-2) — a film's year, for the calm chrome's line under its logo; a pushed play fetches nothing.
     *  Written for a film with a known year only. Additive; an older app ignores it, an older server writes none. */
    val year: Int? = null,
)

/** R155 — a remote playstate command (stop/pause/unpause/seek) for whichever item is currently
 *  playing on this device. Ignored if no player is open. */
@Serializable
data class PlaystateCommandEnvelope(
    val type: String = "",
    val command: String = "",
    @SerialName("seek_position_ms") val seekPositionMs: Long? = null,
)

/** R155 — a remote navigation command ("home" only, this phase). */
@Serializable
data class NavigateEnvelope(
    val type: String = "",
    val destination: String = "",
)

/** Phase 236 (FR-236-3) — everything past the original stop/pause/unpause/home quartet: seek, skip,
 *  next/previous, track selection, subtitle size, next-up, segment skip, volume. [args] is the
 *  command's own field object; a device honouring only some commands simply ignores the rest and
 *  answers via its own next status report (FR-236-11's rule), never silently. */
@Serializable
data class PlayerCommandEnvelope(
    val type: String = "",
    val command: String = "",
    val args: JsonObject? = null,
)

// ─── Config ───────────────────────────────────────────────────────────────────

@Serializable
data class HeroConfig(
    @SerialName("item_id") val itemId: String,
    val enabled: Boolean = true,
    val order: Int = 0,
    val override: Boolean = false,
    // R32 hero-item dressing (optional; null/absent ⇒ defaults).
    val badge: String? = null,
    val tagline: String? = null,
    @SerialName("clearlogo_overlay") val clearlogoOverlay: Boolean = true,
    // Admin display hints — stored so the editor renders without extra lookups.
    // The TV backend resolves the item from itemId alone and ignores these.
    @SerialName("display_title") val displayTitle: String? = null,
    @SerialName("display_meta") val displayMeta: String? = null,
    @SerialName("display_backdrop") val displayBackdrop: String? = null,
)

/**
 * One filter condition (R32 workbench). `facet` is one of: studio, network, genre, tag,
 * audio_language, audio_codec, track_title, hero_item, content_row. `op` is is_any_of | is_none_of
 * for list facets, or contains | not_contains for track_title.
 *
 * R87 — `content_row` facet: membership in another saved filter (a content row). Its referenced rows
 * are carried verbatim in [rows] (RowConfig specs, reused — no parallel taxonomy, no ids to resolve);
 * `values` is unused for this facet. A title matches "is_any_of" iff it matches any listed row's
 * filter; "is_none_of" iff none. Evaluated by the same per-title matcher as every other condition.
 *
 * Phase 140 — also a leaf [QueryNode] (`: QueryNode`, `@SerialName("cond")`) so it can sit inside a
 * [ConditionGroup] tree. This is additive: kotlinx-serialization only injects the `"kind"` class
 * discriminator when serializing *through* the sealed `QueryNode` type (e.g. a `List<QueryNode>`
 * field) — every existing call site that serializes `Condition`/`List<Condition>` directly (batch-
 * count, `/media/facets`, the legacy `conditions=` URL param) keeps producing/expecting the exact
 * same shape as before, unchanged. See `QueryTree.kt` for the tree model + migration/prune helpers.
 */
@Serializable
@SerialName("cond")
data class Condition(
    val facet: String,
    val op: String = "is_any_of",
    val values: List<String> = emptyList(),
    // R87: referenced content rows for the `content_row` facet (empty for all other facets).
    val rows: List<RowConfig> = emptyList(),
) : QueryNode

/** R53 — per-display-mode edge padding for the channel button (0..40 px each side). */
@Serializable
data class ChannelButtonPadding(
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val left: Int = 0,
)

/**
 * R52 — optional hero carousel for a channel/collection page (absent = no hero on that page).
 * R58 — heroHeightPct + autoAdvanceSeconds removed; both now live only at the layout level
 *        (RaviloConfig) and apply to every hero uniformly (Home and all channel pages).
 */
@Serializable
data class PageHeroConfig(
    val enabled: Boolean = false,
    val items: List<HeroConfig> = emptyList(),
)

/**
 * R59 — per-channel content rows. `inherit` (default) = the feed serves the global Home rows
 * scoped to this channel; `custom` = the feed serves [items] scoped to this channel.
 * Reuses [RowConfig] verbatim — no parallel row model.
 */
@Serializable
data class ChannelRowsConfig(
    val mode: String = "inherit",  // "inherit" | "custom"
    val items: List<RowConfig> = emptyList(),
    // R143 — per-channel system rows (Continue Watching, Newly Added). `show`/`merge` only consulted in
    // custom mode; in "inherit" mode the channel keeps inheriting Home's system rows, scoped to the
    // channel per R233 (a system row always shows what is available on the page it's rendered on — not
    // configurable, in either row-list mode; R59's own inherit/custom meaning is otherwise untouched).
    val system: ChannelSystemRows = ChannelSystemRows(),
    /** DEB-2850 (DEB-2848 FR-1) — the order of this Custom collection's rows. Entries are `system:continue`,
     *  `system:newly`, or a filter row's [RowConfig.id]. Empty = the default order (system rows on top, then
     *  [items] in stored sequence). Read only in Custom mode. */
    val order: List<String> = emptyList(),
)

/** DEB-2850 (FR-1) — the [ChannelRowsConfig.order] tokens for the two system rows. The `system:` prefix keeps them
 *  from colliding with a filter row id (the admin mints `row-NNNNNN`). */
const val CHANNEL_ORDER_CONTINUE = "system:continue"
const val CHANNEL_ORDER_NEWLY = "system:newly"

/**
 * DEB-2850 (FR-3) — the resolved order of a Custom collection's rows: the entries of [ChannelRowsConfig.order] that
 * name a system row or an item (a stale id is skipped, a repeat is used once); a system token missing from a
 * non-empty list goes to the head in default order; an item the list does not name is appended in stored sequence
 * ([ChannelRowsConfig.items] sorted by [RowConfig.order], stable). An empty list gives today's order: Continue,
 * Newly Added, then the items. Shared so the editor draws exactly what the server serves.
 */
fun ChannelRowsConfig.resolvedOrder(): List<String> {
    val stored = items.sortedBy { it.order }.map { it.id }.distinct()
    if (order.isEmpty()) return listOf(CHANNEL_ORDER_CONTINUE, CHANNEL_ORDER_NEWLY) + stored
    val known = stored.toSet() + CHANNEL_ORDER_CONTINUE + CHANNEL_ORDER_NEWLY
    val named = order.filter { it in known }.distinct()
    val missingSystem = listOf(CHANNEL_ORDER_CONTINUE, CHANNEL_ORDER_NEWLY).filter { it !in named }
    return missingSystem + named + stored.filter { it !in named }
}

/**
 * R143 — per-channel system-row settings. Both rows shown by default. R233 retired `scope`: a system
 * row is **always** scoped to the channel it's rendered on — there is no supported way to put a
 * library-wide system row on a collection page (the field was a setting that should never have
 * existed, not a currently-misused one — no live config ever set it). `show`/`merge` are unaffected.
 */
@Serializable
data class ChannelSystemRows(
    // `continue` is a Kotlin keyword → property is `cont`, serialized as "continue" to match the mockup.
    @SerialName("continue") val cont: SystemContinue = SystemContinue(),
    val newly: SystemNewly = SystemNewly(),
)

@Serializable
data class SystemContinue(
    val show: Boolean = true,
    /** DEB-1264 (FR-1) — titles carrying one of these tags (whole name, case-insensitive) are left out of this
     *  Custom collection's Continue Watching row and its See all. Home's list does not apply here. */
    @SerialName("hide_tags") val hideTags: List<String> = emptyList(),
)

@Serializable
data class SystemNewly(
    val show: Boolean = true,
    val merge: Boolean = false,
    /** DEB-5003 (FR-1) — titles carrying one of these tags (whole name, case-insensitive) are left out of this
     *  Custom collection's Newly Added rows. Home's list does not apply here. */
    @SerialName("hide_tags") val hideTags: List<String> = emptyList(),
    /** DEB-6513 (FR-1) — the admin's own name for this Custom collection's Newly Added row; `null` = today's titles. */
    @SerialName("title") val title: String? = null,
)

@Serializable
data class ChannelConfig(
    val id: String,
    val name: String = "",
    val style: ChannelStyle = ChannelStyle.TEXT,
    @SerialName("brand_color") val brandColor: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    // Legacy single typed filters — superseded by `conditions` when that is non-empty.
    @SerialName("filter_network") val filterNetwork: String? = null,
    @SerialName("filter_studio") val filterStudio: String? = null,
    @SerialName("filter_genre") val filterGenre: String? = null,
    @SerialName("filter_tag") val filterTag: String? = null,
    val match: MatchMode = MatchMode.ALL,
    val conditions: List<Condition> = emptyList(),
    // Phase 140 — the recursive blocks tree; null = not yet migrated from match/conditions (see
    // ChannelConfig.effectiveQuery() in QueryTree.kt). Additive field — an installed Ravilo TV APK
    // that predates this phase just skips it (ignoreUnknownKeys) since the TV never evaluates
    // filters itself (server-pushed rows only).
    val query: ConditionGroup? = null,
    // DEB-2847 (FR-172-1) — the collection's own Include: "MOVIE", "SERIES", "MUSIC_VIDEO", or null = all
    // kinds (same values as RowConfig.mediaKind; any other string reads as null). Additive — no Ravilo
    // client reads ChannelConfig, and a config saved before this field reads as null.
    @SerialName("media_kind") val mediaKind: String? = null,
    val enabled: Boolean = true,
    val order: Int = 0,
    // R52 — optional per-page hero carousel (null = page has no hero).
    @SerialName("page_hero") val pageHero: PageHeroConfig? = null,
    // R53 — per-display-mode channel-button padding (null = no padding for that mode).
    @SerialName("padding_logo") val paddingLogo: ChannelButtonPadding? = null,
    @SerialName("padding_text") val paddingText: ChannelButtonPadding? = null,
    // R59 — per-channel content rows (null / inherit = use global Home rows).
    val rows: ChannelRowsConfig? = null,
    // DEB-11097 (DEB-11072 FR-3) — rows (absent = today's page) or timeline. A Timeline collection keeps `pageHero` and `rows` in the
    // config, unused, so switching back restores them.
    val layout: ChannelLayout = ChannelLayout.ROWS,
    // DEB-11097 (DEB-11072 FR-3) — a Timeline collection's defaults; read only while `layout` is TIMELINE.
    val timeline: TimelineDefaults = TimelineDefaults(),
)

/** DEB-11097 (DEB-11072 FR-3) — what a viewer sees first on a Timeline collection's page, until they change Order or Group on their own device. */
@Serializable
data class TimelineDefaults(
    val order: TimelineOrder = TimelineOrder.NEWEST,
    val group: TimelineGroup = TimelineGroup.FIVE_YEARS,
    @SerialName("continue_watching") val continueWatching: Boolean = true,
)

/** A server-owned channel-button logo asset (R36 §F), served at `/api/tv/channel-logos/<file>`.
 *  `liveText` (DEB-1511 FR-2): a stored `.svg` whose lettering is `<text>`, which Skia-based clients do not draw.
 *  `usedBy` (DEB-1788 FR-3): who holds this logo's URL — empty means nothing does and the admin may remove it. */
@Serializable
data class ChannelLogo(val url: String, val label: String, val liveText: Boolean = false, val usedBy: List<String> = emptyList())

/** DEB-1788 (FR-1) — the 409 body of `DELETE /api/tv/admin/channel-logos/{name}`: the sentence and the same names. */
@Serializable
data class ChannelLogoInUse(val error: String, val usedBy: List<String>)

/** Upload payload for a channel logo: original filename + base64 file bytes (data-URL prefix tolerated). */
@Serializable
data class ChannelLogoUpload(
    val filename: String,
    @SerialName("data_base64") val dataBase64: String,
)

// ─── Phase 187 — a viewer's own photo + password ──────────────────────────────

/** Upload payload for a viewer's own account photo: base64 image bytes (data-URL prefix tolerated) +
 *  the browser/client-reported content type. The server validates/re-encodes before it ever reaches
 *  Jellyfin (FR-187-6) — this is what the client actually captured, not what gets forwarded. */
@Serializable
data class AccountPhotoUpload(
    @SerialName("data_base64") val dataBase64: String,
    @SerialName("content_type") val contentType: String,
)

/** Response to a photo set/remove: the new avatar URL to repaint everywhere immediately (FR-R234-8) —
 *  already carries Jellyfin's fresh PrimaryImageTag as its cache-busting `?v=`, or is null after a
 *  remove (client falls back to initials, same as any other viewer with no photo). */
@Serializable
data class AccountPhotoResult(
    @SerialName("avatar_url") val avatarUrl: String?,
)

@Serializable
data class AccountPasswordChangeRequest(
    @SerialName("current_password") val currentPassword: String,
    @SerialName("new_password") val newPassword: String,
)

/** FR-187-8 — the route states what actually happened to the caller's own session rather than the
 *  client guessing; [tokenSurvived] is measured per-call (see [dev.jellystructure.auth.JellyfinClient]'s
 *  own doc), never hard-coded to a fixed answer. [wrongCurrentPassword] is the one error the client
 *  renders as its own sentence (FR-187-3/R234 FR-R234-5) rather than a generic failure. */
@Serializable
data class AccountPasswordResult(
    val ok: Boolean,
    @SerialName("wrong_current_password") val wrongCurrentPassword: Boolean = false,
    // DEB-1982 (FR-187-8) — always on the wire: the server's Json does not encode defaults, so without ALWAYS the measured
    // answer `true` was left out of `{"ok":true}`. Decoding is unchanged: an older server's body without it still reads `true`.
    @SerialName("token_survived") @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val tokenSurvived: Boolean = true,
    // DEB-1854 (FR-8) — the account's password is kept by a provider other than Jellyfin's own, so nothing was sent to
    // Jellyfin. A client shows the link (or the one sentence) in place of the form. Omitted when false.
    @SerialName("managed_elsewhere") val managedElsewhere: Boolean = false,
    // DEB-1932 (FR-187-8 rule 5) — true only when a device of the same account could not be signed back in after the
    // change and was signed out (it is told by a `signed_out` event). `token_survived` stays the caller's own token.
    @SerialName("other_devices_signed_out") val otherDevicesSignedOut: Boolean = false,
)

@Serializable
data class RowConfig(
    val id: String,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val kind: RowKind = RowKind.CUSTOM,  // R318 (FR-R318-1) — a default, so an unknown value from a newer server falls back instead of failing the payload
    val title: String? = null,
    val enabled: Boolean = true,
    val order: Int = 0,
    @SerialName("media_kind") val mediaKind: String? = null, // "MOVIE", "SERIES", or null = all
    val match: MatchMode = MatchMode.ALL,
    val conditions: List<Condition> = emptyList(),
    // Phase 140 — see ChannelConfig.query above; same additive/migration story here.
    val query: ConditionGroup? = null,
    // Phase 225 — how this row lines up. ALL THREE absent = today's row, tile for tile (newest first,
    // 30 titles): that is the migration. Ignored by every installed client (the TV never evaluates rows).
    /** null = `RowSort("added", descending = true)` — today's order. */
    val sort: RowSort? = null,
    /** Ordered Jellyfin item ids shown FIRST, in this order, when they match the row (FR-225-4). A stale
     *  id is kept here and skipped when serving (FR-225-5) — the server never edits this list. */
    val pinned: List<String> = emptyList(),
    /** Titles the row shows, 3..30; null = 30 (FR-225-1b). Also the ceiling on [pinned]. */
    val limit: Int? = null,
    /** DEB-1264 (FR-1) — read on a `CONTINUE` row: titles carrying one of these tags (whole name,
     *  case-insensitive) are left out of the row and its See all. DEB-5003 (FR-1) — also read on a `NEWLY_ADDED` row
     *  (the first one in `order` speaks for every Newly Added row of the layout). Ignored on every other kind.
     *  Absent from an older config = empty. */
    @SerialName("hide_tags") val hideTags: List<String> = emptyList(),
    /** DEB-2837 (FR-6.1) — `"franchise"` makes this row a template: the server serves one row per franchise among
     *  its matches. `null` = the row as it is today. Ignored by every installed client (rows reach it as ordinary
     *  rows). */
    @SerialName("split_by") val splitBy: String? = null,
    /** DEB-9684 (FR-9) — the yearly dates this row shows between; `null` = always. Home rows only. */
    val window: RowWindow? = null,
    /** DEB-9684 (FR-11) — the [RowPool.id] this row rotates in; `null` = the row always shows. Home rows only. */
    val pool: String? = null,
)

/** DEB-9684 (FR-9) — [from] and [to] as `MM-DD`, inclusive. `from` after `to` wraps the new year. */
@Serializable
data class RowWindow(val from: String = "", val to: String = "")

/** DEB-9684 (FR-11) — a set of rows of which Home shows [shows] at a time, a different few each period: every [everyDays] days (3 or 7), or the layout's [RaviloConfig.rotationDays] when absent.
 *  [name] is shown only in the admin; a candidate row of fewer than [minTitles] titles is never picked. */
@Serializable
data class RowPool(
    val id: String,
    val name: String = "",
    val shows: Int = 2,
    @SerialName("every_days") val everyDays: Int? = null,
    @SerialName("min_titles") val minTitles: Int = 10,
)

/** Phase 225 — [by] ∈ `added` · `title` · `year`. [descending] = newest first for added/year, Z → A for title. */
@Serializable
data class RowSort(val by: String = "added", val descending: Boolean = true)

/** DEB-3984 (FR-12) — `GET /api/tv/surprise`: the one title picked. A `204` carries no body: nothing is left to show. */
@Serializable
data class SurpriseAnswer(val id: String, val kind: MediaKind)

@Serializable
data class RaviloConfig(
    val heroes: List<HeroConfig> = emptyList(),
    val channels: List<ChannelConfig> = emptyList(),
    val rows: List<RowConfig> = emptyList(),
    /** DEB-9684 (FR-11) — the pools [RowConfig.pool] names. Absent = none, and every row always shows. */
    @SerialName("row_pools") val rowPools: List<RowPool> = emptyList(),
    /** DEB-9684 (FR-1) — how often rotating rows turn: every 3 days (the default) or 7. Any other value is a 400. */
    @SerialName("rotation_days") val rotationDays: Int = 3,
    /** DEB-9684 (FR-13) — how many rotating picks open the hero carousel, 0–5: highly rated titles this viewer has not started, new each rotation period, before the curated heroes. 0 = today's heroes exactly. */
    @SerialName("hero_daily") val heroDaily: Int = 0,
    // Newly Added on Home: true = one combined row (all media); false = split Movies + Series.
    // Channel pages follow this too (R143): inherit-mode channels and custom channels set to
    // "inherit" use it; custom channels can override per-channel (merged/split/none).
    @SerialName("merge_newly_added") val mergeNewlyAdded: Boolean = false,
    @SerialName("default_skin") val defaultSkin: Skin = Skin.AURORA,
    @SerialName("allow_skin_override") val allowSkinOverride: Boolean = true,
    // Per-viewer skin choice, kept separate from the operator's defaultSkin so an operator
    // default change still reaches viewers who never picked a skin. Null = no override.
    @SerialName("viewer_skin_override") val viewerSkinOverride: Skin? = null,
    // R338 — themes by id ([RaviloThemes]), strings so a new theme never breaks an installed app (dev review 1).
    // The four `default_theme*` fields are the global defaults, stored with the global config; the four below them
    // are this viewer's resolved values (viewer → admin → global), overwritten on every per-user read path the way
    // [viewerSkinOverride] is. All absent from an older server: the app then offers the three skins as before.
    // [defaultSkin]/[viewerSkinOverride] stay, written by the server as the mirror older apps draw.
    @SerialName("default_theme") val defaultTheme: String? = null,
    @SerialName("default_theme_follow") val defaultThemeFollow: Boolean? = null,
    @SerialName("default_theme_light") val defaultThemeLight: String? = null,
    @SerialName("default_theme_dark") val defaultThemeDark: String? = null,
    val theme: String? = null,
    @SerialName("theme_follow") val themeFollow: Boolean? = null,
    @SerialName("theme_light") val themeLight: String? = null,
    @SerialName("theme_dark") val themeDark: String? = null,
    @SerialName("show_continue_progress") val showContinueProgress: Boolean = true,
    @SerialName("autoplay_next") val autoplayNext: Boolean = true,
    // R182 — Skip Intro / Skip Credits, global defaults (per-user overrides via BehaviourOverlay).
    @SerialName("skip_intro") val skipIntro: SkipMode = SkipMode.PROMPT,
    @SerialName("skip_credits") val skipCredits: SkipMode = SkipMode.PROMPT,
    @SerialName("skip_secs") val skipSecs: Int = 6, // 4/6/8
    // DEB-8666 (FR-1, FR-2) — how many episodes in a row start by themselves before the next one asks "Are you still
    // watching?": 0 (never) or 1–99 (DEB-8928, FR-1a). The household default here; the viewer's resolved value on a per-user read.
    // An app from before this ignores it and keeps its ten; a server from before it sends none, which reads as 10.
    @SerialName("still_watching_episodes") val stillWatchingEpisodes: Int = 10,
    // DEB-8928 (FR-2a) — the household default, clamped, filled by the server into every resolved config; read-only (the
    // global save ignores what arrives). A client writes it when the viewer turns the ask back on. Absent reads as 10.
    @SerialName("still_watching_default") val stillWatchingDefault: Int = 10,
    @SerialName("tile_shape") val tileShape: TileShape = TileShape.POSTER,
    @SerialName("ui_density") val uiDensity: UiDensity = UiDensity.COMFORTABLE,
    // DEB-3966 (FR-1) — the whole TV screen drawn at 100 / 95 / 90 / 85 %; global only. An app that does not know
    // the field ignores it, a server that does not send it means 100. [snapUiScalePct] is the one place it is snapped.
    @SerialName("ui_scale_pct") val uiScalePct: Int = 100,
    // DEB-3967 (FR-8), DEB-4270 (FR-8, replaced) — no longer a setting. The server sends `standard` always and nothing
    // reads it: the TV bar is Standard at the top of a scrolling page and collapses once the page has scrolled (FR-15).
    // The field stays so a build from DEB-3967 on, which reads it, still decodes; removing it is a later release's call.
    @Deprecated("Not a setting any more (DEB-4270): always `standard`, and nothing reads it.")
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS)
    @SerialName("header_style") val headerStyle: String = "standard",
    // DEB-3984 (FR-13) — a server that has `GET /api/tv/surprise` sends true; an older one never sends the field, so the
    // TV bar's Surprise me pill stays hidden. A capability field only: no admin control, and the server forces it on.
    @SerialName("surprise_me") val surpriseMe: Boolean = false,
    @SerialName("ui_language") val uiLanguage: String = "en",
    @SerialName("hero_height_pct") val heroHeightPct: Int = 56,       // % of screen the hero fills (40..100)
    @SerialName("auto_advance_seconds") val autoAdvanceSeconds: Int = 7, // hero carousel interval seconds; 0 = off (0..120)
    // R174 — items per row in the poster grids (all-movies/series browse + search + request search),
    // landscape/TV. Portrait overrides this via PortraitConfig.gridColumns. Clamped 2..10 server-side.
    @SerialName("grid_columns") val gridColumns: Int = 6,
    val discover: DiscoverConfig = DiscoverConfig(),                   // R48 — Top 10 / Discover tab
    // R159 — optional overrides applied only when the app's viewport is portrait. Null = no overrides
    // (portrait behaves exactly like landscape); the home for future portrait-only settings.
    val portrait: PortraitConfig? = null,
    // Phase 147/148 — where Live TV surfaces on Home (placement only; enabling Live TV itself is the
    // Live TV page's job). Null = not configured — the Layout tab's "Live TV on Home" section only
    // renders once Live TV is enabled there, and defaults apply from that point on.
    @SerialName("live_tv_home") val liveTvHome: LiveTvHomePlacement? = null,
    // Phase 202 — R240's L (foot line) / J (row opens in place). Both booleans stay admin-side state so
    // the config screen can say "On · superseded" (FR-202-6) rather than silently disagreeing with the
    // screen; a client never reads these two directly — see [focusDetail] below. J defaulted to off
    // pending the reflow-cost measurement invariant 11 asked for; that measurement closed 2026-09-13
    // (R240 spec, "the systematic sweep-and-trace invariant 11 asked for, run to closure" — 46 real
    // settled opens on the stue TV, 2.8-3.2% janky frames, 0 missed vsync), so J now defaults on too.
    @SerialName("focus_detail_line") val focusDetailLine: Boolean = true,
    @SerialName("focus_detail_row_open") val focusDetailRowOpen: Boolean = true,
    // FR-202-3 — any non-negative ms value is valid (0 = immediate, no upper bound); RaviloConfigService
    // .normalize() is what resolves a negative/hand-edited value back to the 170 default on save.
    @SerialName("focus_detail_delay_ms") val focusDetailDelayMs: Int = 170,
    // FR-202-2 — the server resolves the mode; no client anywhere re-implements this precedence rule.
    // Deliberately a real (settable) field rather than a getter-only computed property — kotlinx.
    // serialization only serializes properties with a backing field — but callers never set it
    // directly: [resolvedFocusDetail] is the single source of truth and every read path
    // (RaviloConfigService.getConfig/getGlobalConfig, HomeFeedService) overwrites this field with it
    // before the config leaves the server, the same way [viewerSkinOverride] gets overwritten with the
    // resolved behaviour overlay in RaviloConfigService.getConfig.
    @SerialName("focus_detail") val focusDetail: String = "line",
    // Phase 218 (FR-218-3/11) — server-resolved, never stored: present ONLY when the admin has enabled
    // Chromecast and set an application id. Absent means "there is nothing to cast to" and Ravilo draws
    // NO cast button — not a greyed one (R245 FR-R245-1). Same shape as [focusDetail]: one resolved
    // field, overwritten by RaviloConfigService on every read path before the config leaves the server.
    val cast: CastCapability? = null,
    // Phase 236 (dev review item 9) — server-pushed like [cast], so R265's Cast-glyph sheet can draw
    // itself without a request per Home. [ScreensCapability.paired] is this viewer's own device list,
    // never the whole household's — a device token is per (device, user) throughout this codebase.
    val screens: ScreensCapability? = null,
    // 320 (FR-320-1) — server-resolved, never stored, like [cast]: true only while `[support] enabled` is set AND an AI
    // key is. False means no Ravilo app draws a support entry. snake_case on the wire like the rest of this DTO
    // (DEB-1273), and omitted at its default like [cast] and [screens]: no `support_enabled` key reads as false.
    // No @EncodeDefault — the server's Json omits defaults on purpose.
    @SerialName("support_enabled") val supportEnabled: Boolean = false,
    // DEB-1854 (FR-5) — server-resolved per viewer on every read path, never stored, omitted at their defaults (no
    // @EncodeDefault, like [supportEnabled]). True when Jellyfin's own provider does not keep this account's password:
    // the apps then draw the link (or the one sentence) in place of the Change password form. An app that does not know
    // the keys ignores them and keeps drawing the form.
    @SerialName("password_managed_elsewhere") val passwordManagedElsewhere: Boolean = false,
    // The installation's password page, sent only while [passwordManagedElsewhere] is true and only when it is an https URL.
    @SerialName("password_change_url") val passwordChangeUrl: String? = null,
    // DEB-4061 (DEB-3995 FR-2) — server-resolved per viewer, never stored, omitted at its default like [supportEnabled]. True
    // when the server has the download routes AND the operator has not switched this viewer's *allow media downloading* off.
    // An older server never sends it, so the phone's Download control stays hidden.
    @SerialName("downloads") val downloads: Boolean = false,
    // DEB-10206 (DEB-3995 FR-2, amended) — true only when the server has the download routes AND knows the operator switched this viewer's
    // *allow media downloading* off, so the phone can say so at launch. [downloads] false alone also means an older server or an unreadable
    // policy. Omitted at its default like [downloads]; an older app ignores it.
    @SerialName("downloads_off") val downloadsOff: Boolean = false,
) {
    /** The skin actually rendered: the viewer's override when allowed, else the operator default. */
    fun effectiveSkin(): Skin = if (allowSkinOverride) (viewerSkinOverride ?: defaultSkin) else defaultSkin

    /** R338 — the global defaults, with the pre-R338 answer where a field is absent (a server not yet migrated). */
    fun globalTheme(): String = defaultTheme?.takeIf { RaviloThemes.isKnown(it) } ?: RaviloThemes.fromSkin(defaultSkin)
    fun globalThemeFollow(): Boolean = defaultThemeFollow ?: false
    fun globalThemeLight(): String = defaultThemeLight?.takeIf { RaviloThemes.isLight(it) } ?: RaviloThemes.DAYLIGHT
    fun globalThemeDark(): String = defaultThemeDark?.takeIf { RaviloThemes.isDark(it) }
        ?: globalTheme().takeIf { RaviloThemes.isDark(it) } ?: RaviloThemes.AURORA

    /** R338 — whether this config carries the theme settings at all (a server from R338 on). */
    fun hasThemes(): Boolean = themeFollow != null

    /** FR-202-2 — `rowOpen` wins whenever it's on, regardless of [focusDetailLine]. Recompute this
     *  (never trust a stored/round-tripped [focusDetail] value) before a config leaves the server. */
    fun resolvedFocusDetail(): String = when {
        focusDetailRowOpen -> "rowOpen"
        focusDetailLine -> "line"
        else -> "none"
    }
}

/**
 * R162 — field-level per-user behaviour & preferences overlay, independent of [RaviloConfig]'s
 * layout override (R51, full-replace). Each field is sparse: absent = "follow global default".
 * `*Writer` tags who set a present value — `"viewer"` (via `PUT /api/tv/settings`, R161) or
 * `"admin"` (via the config editor). Resolution is always **viewer entry → admin entry → global
 * default**; the editor may only Reset a viewer-tagged entry, never overwrite it (R161's guardrail
 * against silently clobbering a viewer's explicit on-TV choice).
 */
@Serializable
data class BehaviourOverlay(
    @SerialName("ui_language") val uiLanguage: String? = null,
    @SerialName("ui_language_writer") val uiLanguageWriter: String? = null,
    val skin: Skin? = null,
    @SerialName("skin_writer") val skinWriter: String? = null,
    // R338 (FR-R338-3) — the theme settings, beside skin, with the same writer tags and resolution.
    val theme: String? = null,
    @SerialName("theme_writer") val themeWriter: String? = null,
    @SerialName("theme_follow") val themeFollow: Boolean? = null,
    @SerialName("theme_follow_writer") val themeFollowWriter: String? = null,
    @SerialName("theme_light") val themeLight: String? = null,
    @SerialName("theme_light_writer") val themeLightWriter: String? = null,
    @SerialName("theme_dark") val themeDark: String? = null,
    @SerialName("theme_dark_writer") val themeDarkWriter: String? = null,
    @SerialName("tile_shape") val tileShape: TileShape? = null,
    @SerialName("tile_shape_writer") val tileShapeWriter: String? = null,
    @SerialName("show_continue_progress") val showContinueProgress: Boolean? = null,
    @SerialName("show_continue_progress_writer") val showContinueProgressWriter: String? = null,
    @SerialName("autoplay_next") val autoplayNext: Boolean? = null,
    @SerialName("autoplay_next_writer") val autoplayNextWriter: String? = null,
    // R182 — Skip Intro / Skip Credits + countdown length, admin-editor-only (no on-TV Settings control).
    @SerialName("skip_intro") val skipIntro: SkipMode? = null,
    @SerialName("skip_intro_writer") val skipIntroWriter: String? = null,
    @SerialName("skip_credits") val skipCredits: SkipMode? = null,
    @SerialName("skip_credits_writer") val skipCreditsWriter: String? = null,
    @SerialName("skip_secs") val skipSecs: Int? = null,
    @SerialName("skip_secs_writer") val skipSecsWriter: String? = null,
    // DEB-8666 (FR-2) — the viewer's still-watching count (0 / 3 / 5 / 10), viewer-writable from every client's Settings.
    @SerialName("still_watching_episodes") val stillWatchingEpisodes: Int? = null,
    @SerialName("still_watching_episodes_writer") val stillWatchingEpisodesWriter: String? = null,
    // Phase 139 — per-viewer default request-language intent id (e.g. "nordic"). Unlike the other
    // fields above, its "global default" fallback is NOT a RaviloConfig field — it's whichever
    // request-language intent the admin flagged `default = true` in AppConfig (resolved in
    // SeerrDiscoverService, which already has ConfigStore access), so there is no matching field on
    // [RaviloConfig] the way `uiLanguage`/`skin`/etc. have one.
    @SerialName("request_language") val requestLanguage: String? = null,
    @SerialName("request_language_writer") val requestLanguageWriter: String? = null,
)

/** One resolved behaviour field for the config-editor UI: the effective [value] plus where it came
 *  from — `"global"` (no override), `"admin"` (admin-set per-user override), or `"viewer"` (set by
 *  the viewer on their own TV — reset-only in the editor). */
@Serializable
data class ResolvedBehaviourField<T>(val value: T, val source: String)

@Serializable
data class ResolvedBehaviour(
    @SerialName("ui_language") val uiLanguage: ResolvedBehaviourField<String>,
    val skin: ResolvedBehaviourField<Skin>,
    @SerialName("tile_shape") val tileShape: ResolvedBehaviourField<TileShape>,
    @SerialName("show_continue_progress") val showContinueProgress: ResolvedBehaviourField<Boolean>,
    @SerialName("autoplay_next") val autoplayNext: ResolvedBehaviourField<Boolean>,
    @SerialName("skip_intro") val skipIntro: ResolvedBehaviourField<SkipMode>,
    @SerialName("skip_credits") val skipCredits: ResolvedBehaviourField<SkipMode>,
    @SerialName("skip_secs") val skipSecs: ResolvedBehaviourField<Int>,
    // DEB-8666 (FR-2) — defaulted so an admin page from before this still decodes the answer.
    @SerialName("still_watching_episodes") val stillWatchingEpisodes: ResolvedBehaviourField<Int> = ResolvedBehaviourField(10, "global"),
    // Phase 139 — "global" here means "the catalog's default-flagged intent" (or the kids-default
    // intent for a kids device), resolved server-side since only the backend has the AppConfig catalog.
    @SerialName("request_language") val requestLanguage: ResolvedBehaviourField<String>,
    // R338 — the theme settings; defaulted so an admin page from before R338 still decodes the answer.
    val theme: ResolvedBehaviourField<String> = ResolvedBehaviourField(RaviloThemes.AURORA, "global"),
    @SerialName("theme_follow") val themeFollow: ResolvedBehaviourField<Boolean> = ResolvedBehaviourField(false, "global"),
    @SerialName("theme_light") val themeLight: ResolvedBehaviourField<String> = ResolvedBehaviourField(RaviloThemes.DAYLIGHT, "global"),
    @SerialName("theme_dark") val themeDark: ResolvedBehaviourField<String> = ResolvedBehaviourField(RaviloThemes.AURORA, "global"),
)

/** R159 — portrait-only display overrides. Each field null = that override is off; the block itself
 *  being null means no portrait overrides at all (both are equivalent, but `heroHeightPct == null`
 *  lets the section keep the toggle's on/off state independent of future sibling fields). */
@Serializable
data class PortraitConfig(
    @SerialName("hero_height_pct") val heroHeightPct: Int? = null, // % of screen the hero fills in portrait (20..100)
    // R174 — items per row in the poster grids when the viewport is portrait. null = the built-in
    // portrait default (2, far fewer than the landscape count). Clamped 1..4 server-side.
    @SerialName("grid_columns") val gridColumns: Int? = null,
)

/**
 * R48/Phase 137 — per-user Request (formerly Discover/Top-10) selection (server-owned, synced).
 * `canRequest` gates whether a non-admin may place a request (admins always may). `feeds` are the
 * ordered Seerr discover feeds shown on this user's Request tab (Phase 136 retired the chart backend
 * this used to select from — `lists`/`source`/`sources`/`region` are gone, replaced by `feeds`).
 */
@Serializable
data class DiscoverConfig(
    val enabled: Boolean = false,
    @SerialName("can_request") val canRequest: Boolean = false,
    val feeds: List<SeerrFeed> = emptyList(),
)

/** Phase 137 — one configured Seerr discover feed row (order + visibility live in [DiscoverConfig.feeds]). */
@Serializable
data class SeerrFeed(
    val id: String,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val kind: SeerrFeedKind = SeerrFeedKind.MIXED,  // R318 (FR-R318-1) — a default, so an unknown value from a newer server falls back instead of failing the payload
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val endpoint: SeerrDiscoverEndpoint = SeerrDiscoverEndpoint.MOVIES_POPULAR,
    val param: String? = null,   // genre id / studio id / network id / ISO-639-1 language code
    val name: String,
    val visible: Boolean = true,
    /** R320 (dev review 1) — *Suggested for you*: the viewer's own suggestions (274), served from the last build instead
     *  of calling Seerr. Additive with a default, so no installed app meets a new enum value: the feed travels as an
     *  existing [endpoint] and this flag, and resolves to an ordinary Request row. */
    val suggested: Boolean = false,
)

enum class SeerrFeedKind { MOVIE, TV, MIXED }

/** Phase 137 — the Seerr discover-endpoint catalogue the "+ Add row" popover offers. [needsParam] is
 *  the single source of truth for which endpoints require a value (genre/studio/network id, or an
 *  ISO-639-1 language code) — both the admin editor's add-row UI and RaviloConfigService.validate()
 *  read it, so they can never drift apart on which endpoints are parameterised. */
enum class SeerrDiscoverEndpoint(val needsParam: Boolean) {
    MOVIES_POPULAR(false), MOVIES_GENRE(true), MOVIES_LANGUAGE(true), MOVIES_STUDIO(true), MOVIES_UPCOMING(false),
    TV_POPULAR(false), TV_GENRE(true), TV_LANGUAGE(true), TV_NETWORK(true), TV_UPCOMING(false),
    TRENDING(false),
}

/** One choice in the add-row popover's genre/studio/network picker — `logoPath` is a TMDB `/t/p/...`
 *  path (null for genres, which have no logo) so the admin editor can show a recognizable brand mark
 *  instead of a bare id. */
@Serializable
data class PickerOption(
    val id: Int,
    val name: String,
    val logoPath: String? = null,
)

// ─── Request bodies ───────────────────────────────────────────────────────────

@Serializable
data class PlaybackStartRequest(
    @SerialName("item_id") val itemId: String,
    val capabilities: ClientCapabilities,
    /** R292 (FR-R292-2/3, dev review item 2) — the position the client wants the stream cut at. Present on
     *  a return from the background (the position the engine held at `ON_STOP`, the same value the stop
     *  reported) so the start can never disagree with a stop that has not landed in Jellyfin yet; absent
     *  on an ordinary start, where Jellyfin's user data decides as before. Additive — never removed. */
    @SerialName("start_position_ms") val startPositionMs: Long? = null,
    /** R291 (FR-R291-1) — the audio the viewer will get: R181's remembered choice (series, else global) as
     *  `{language, variant signature}`. The server resolves it against the file's own track list with the
     *  picker's grouping (`TrackVariants.kt`) and asks Jellyfin for that stream on the FIRST negotiation, so
     *  R284's automatic restream only runs when the server could not honour it. The remembered choice stays
     *  client-local (R181); the request carries the answer, not the store. Absent = Jellyfin's default. */
    @SerialName("audio_language") val audioLanguage: String? = null,
    @SerialName("audio_variant") val audioVariant: String? = null,
    /** R343 (FR-R343-4) — this start is a finished series' *Start over*: once 5 % of the item has played the
     *  server marks every episode of its series unwatched for this viewer and writes the live position
     *  back. Sent only from *Start over* (and a cast of it). Additive; an older server ignores it. */
    @SerialName("start_over") val startOver: Boolean = false,
    /** R343 (FR-R343-5, dev review item 9) — this start is one entry of a shuffle: an unfinished stop
     *  restores the position the episode had before, so a shuffled play leaves no resume point. Not
     *  music's `shuffle` (286), which reorders a queue. Additive; an older server ignores it. */
    val shuffle: Boolean = false,
    /** DEB-10059 (FR-3) — Night sound: the TV's switch at the moment of this request (voices up, loud moments down). Absent (every other
     *  client, and an app before the switch) is off, and the stream is today's; an older server ignores it. Additive. */
    @SerialName("night_sound") val nightSound: Boolean = false,
)

@Serializable
data class PlaybackProgressRequest(
    @SerialName("item_id") val itemId: String,
    @SerialName("position_ms") val positionMs: Long,
    @SerialName("is_paused") val isPaused: Boolean = false,
    /** R357 (FR-R357-1) — the player's own level, 0–100, the one the dashboard's `SetVolume` moves. Absent when
     *  the player cannot know it (FR-R357-5) and from an app older than R357; an older server ignores it (its
     *  ContentNegotiation decodes with unknown keys ignored). */
    @SerialName("volume_percent") val volumePercent: Int? = null,
    /** R357 (FR-R357-1) — the player is muted. Absent exactly when [volumePercent] is. */
    val muted: Boolean? = null,
    /** R368 (FR-R368-3, dev review item 8) — the server's playback session this report belongs to ([StreamTicket.sessionId]).
     *  Absent (an older app) or unknown ⇒ matched by (device, item) as before. An older server ignores it. */
    @SerialName("session_id") val sessionId: String? = null,
    /** DEB-3034 (FR-3) — a song's player has had no data to play for 2 s or more, and is still waiting. Songs on the local
     *  engine only. Absent (an older app) is "not waiting"; an older server ignores it (its ContentNegotiation decodes
     *  with unknown keys ignored). Written to the session's timeline, never to `playback_qoe` (FR-6). */
    val waiting: Boolean? = null,
    /** DEB-3034 (FR-2) — `phase=<start|seek|mid> pos=<ms> buffered=<ms> observed=<bps>` (+ `why=…` on the Mac), at most
     *  120 characters, sent with [waiting] = true. */
    @SerialName("wait_detail") val waitDetail: String? = null,
    /** DEB-3034 (FR-7) — what sent a pause (`screen`, `keyboard`, `dock`, `now_playing_pause`, `now_playing_toggle`,
     *  `now_playing_stop`, `remote`, `engine`, Android's `media_session` and `audio_focus`), on the report that first
     *  says [isPaused]. Anything else omits it. The detail of the session timeline's `paused` event. */
    @SerialName("pause_by") val pauseBy: String? = null,
)

@Serializable
data class PlaybackStopRequest(
    @SerialName("item_id") val itemId: String,
    @SerialName("position_ms") val positionMs: Long,
    /** Phase 185 (FR-185-4) — negotiation-to-first-frame, as the client itself measured it for THIS
     *  session. Null whenever the client can't honestly report one: first frame never rendered (an
     *  abandoned/failed start), or the session ended some other way the client didn't instrument. Never
     *  guessed or backfilled server-side — an absent value here simply means no sample is recorded. */
    @SerialName("startup_ms") val startupMs: Long? = null,
    /** R368 (dev review item 8) — see [PlaybackProgressRequest.sessionId]. */
    @SerialName("session_id") val sessionId: String? = null,
)

/** R56 — Re-request a stream ticket with a subtitle burned in (encode / PGS path). */
@Serializable
data class PlaybackRestreamRequest(
    @SerialName("item_id") val itemId: String,
    /** Phase 252 (FR-252-2) — negative = "this stream at [positionMs], with NO burn-in" (how a
     *  burn-in is undone). `-1` rather than a nullable so the wire type never changed: a backend that
     *  predates 252 forwards it to Jellyfin, where -1 already means "no subtitle". */
    @SerialName("subtitle_stream_index") val subtitleStreamIndex: Int,
    @SerialName("position_ms") val positionMs: Long = 0,
    /** Phase 252 (FR-252-3) — the session's own capabilities, so an un-burn negotiates as the real
     *  device (it may well direct-play). Absent from a pre-252 client ⇒ conservative defaults. */
    val capabilities: ClientCapabilities? = null,
    /** Phase 253 (FR-253-1) — Jellyfin's index of the audio track the restreamed session must carry;
     *  null ⇒ Jellyfin's default. Composes with [subtitleStreamIndex]: a subtitle pick keeps the
     *  audio, an audio pick keeps the burn-in. */
    @SerialName("audio_stream_index") val audioStreamIndex: Int? = null,
    /** Phase 314c — the picture version (a [StreamTicket.versions] id) the restreamed session must play; null keeps
     *  the server's own choice for this device. */
    @SerialName("media_source_id") val mediaSourceId: String? = null,
    /** 313 (found live 2026-10-09, evening) — the player could not play our encoder's stream: answer with Jellyfin's.
     *  Only this restream of this device's play; a server from before the field ignores it. */
    @SerialName("not_our_encoder") val notOurEncoder: Boolean = false,
    /** DEB-2205 (FR-5.2) — a freeze recovery: serve only our encoder's rungs whose `BANDWIDTH` is under this (the frozen
     *  rung's), keeping the lowest when none is. Never a rung at or above the one that froze. Null = no bound; a server
     *  from before the field ignores it (and a client that never sends it is unchanged). */
    @SerialName("below_bandwidth_bps") val belowBandwidthBps: Long? = null,
    /** DEB-2205 (FR-4) — a hand-over ahead of time: the playhead position the player will switch at (H = position + buffered −
     *  2 s). The server prewarms our encoder at the segment containing H, waits (bounded) until that segment exists, and answers
     *  with the ladder's ticket starting at H; the player keeps its direct stream until H. Null = a restream at [positionMs] at
     *  once. A server from before the field ignores it (and the ticket then starts at [positionMs]). */
    @SerialName("handover_at_ms") val handoverAtMs: Long? = null,
    /** DEB-10059 (FR-3) — Night sound: the TV's switch at the moment of this request (voices up, loud moments down). Absent (every other
     *  client, and an app before the switch) is off, and the stream is today's; an older server ignores it. Additive. */
    @SerialName("night_sound") val nightSound: Boolean = false,
)

/** On-device viewer-tweakable settings (PUT /api/tv/settings). All fields optional = unchanged. */
@Serializable
data class ViewerSettingsRequest(
    val skin: Skin? = null,
    @SerialName("show_continue_progress") val showContinueProgress: Boolean? = null,
    @SerialName("autoplay_next") val autoplayNext: Boolean? = null,
    @SerialName("tile_shape") val tileShape: TileShape? = null,
    // R162: joins the other four in the field-level behaviour overlay (R161 will be the first UI to
    // actually send it — the field/plumbing lands now so that phase is a pure UI change).
    @SerialName("ui_language") val uiLanguage: String? = null,
    // Phase 139 — admin-editor-only for now (no on-TV Settings control yet); same overlay mechanism.
    @SerialName("request_language") val requestLanguage: String? = null,
    // R182 — admin-editor-only (no on-TV Settings control); same overlay mechanism.
    @SerialName("skip_intro") val skipIntro: SkipMode? = null,
    @SerialName("skip_credits") val skipCredits: SkipMode? = null,
    @SerialName("skip_secs") val skipSecs: Int? = null,
    // DEB-8666 (FR-2) — viewer-writable (every client's Settings) and admin-writable; the server snaps it to 0/3/5/10.
    @SerialName("still_watching_episodes") val stillWatchingEpisodes: Int? = null,
    // R338 (FR-R338-3) — theme ids ([RaviloThemes]); a light id in theme_dark (or the reverse) is refused with a 400.
    val theme: String? = null,
    @SerialName("theme_follow") val themeFollow: Boolean? = null,
    @SerialName("theme_light") val themeLight: String? = null,
    @SerialName("theme_dark") val themeDark: String? = null,
)

@Serializable
data class MarkRequest(
    @SerialName("item_id") val itemId: String,
    val watched: Boolean,
)

/**
 * R142 — played/unplayed write-through. [itemId] is a movie / episode / series jellyfin id; for a series
 * the server fans the flag out to every child episode. [episodeIds] (optional) targets a specific set —
 * a season's episodes (Mark all played) — instead of letting the server derive them.
 */
@Serializable
data class PlayedRequest(
    @SerialName("item_id") val itemId: String,
    val played: Boolean,
    @SerialName("episode_ids") val episodeIds: List<String> = emptyList(),
)

/** DEB-5840 (FR-4) — the body of `PUT /api/tv/continue/hidden`: take a movie or series out of the viewer's Continue Watching row
 *  ([hidden] true) or put it back (false). The answer is the item's [CardPlayState]. Progress is untouched either way. */
@Serializable
data class ContinueHiddenRequest(
    @SerialName("item_id") val itemId: String,
    val hidden: Boolean,
)

// Bug fix — Ravilo's "My List" write-through (the button existed on both detail screens with no
// backend call behind it at all).
@Serializable
data class FavoriteRequest(
    @SerialName("item_id") val itemId: String,
    val favorite: Boolean,
)

// ─── Chromecast (Phase 218 / R245) ────────────────────────────────────────────

/** Phase 218 (FR-218-11) — the per-installation Cast application id, delivered at runtime on the config
 *  snapshot rather than in any manifest. [receiverUrl] is informational (the receiver is resolved by
 *  Google from the app id); null when the admin has not set a public address. */
@Serializable
data class CastCapability(
    @SerialName("app_id") val appId: String,
    @SerialName("receiver_url") val receiverUrl: String? = null,
    /** 286 (dev review 10) — this server's receiver plays music queues; R324 offers the music-mode sheet only then. */
    val music: Boolean = false,
)

/** Phase 218 (FR-218-9) — what `POST /api/tv/cast/handoff` returns to the phone: a short-lived,
 *  single-use code the phone puts in its LOAD so the receiver can enrol as its own Ravilo device. */
@Serializable
data class CastHandoffResponse(
    val code: String,
    @SerialName("expires_at") val expiresAt: Long,
    /** Seconds the code stays valid, for a client that wants to show or time it. */
    @SerialName("ttl_seconds") val ttlSeconds: Int,
)

/** Phase 218 (FR-218-9) — the receiver redeems the code for its own device token (a [PairResult], exactly
 *  what `/tv/login` returns to a TV). [receiverId] is the receiver's persisted device id when its storage
 *  survived since the last cast, so the same `ravilo_device` row is reused; absent ⇒ a new row. */
@Serializable
data class CastRedeemRequest(
    val code: String,
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("receiver_id") val receiverId: String? = null,
)

// ─── Screens (Phase 236) — the backend drives a TV for a phone ────────────────
//
// The Chromecast receiver model (218 / R245) with Google removed from the middle: a receiver-only TV
// app (R264) holds its own device identity and plays what the backend pushes; the phone (R265) lists its
// TVs, starts a title, and drives it, entirely through the server. Everything here is shared between the
// backend, the phone (Compose) and the receiver (Kotlin/JS) so the three cannot drift — the R245 lesson
// (dev notes) where a receiver declared fields the backend never read.

/** Phase 236 (dev review item 9) — server-pushed like [CastCapability], so the phone can draw the Cast
 *  glyph without a request per Home. [paired] is scoped to the viewer THIS config was resolved for, not
 *  the whole household — a device token is per (device, user) throughout this codebase. */
@Serializable
data class ScreensCapability(
    val enabled: Boolean,
    val paired: Boolean,
)

/** Phase 236 (FR-236-3) — one track the phone's picker (or an API caller) can select by index, same
 *  shape the local player already uses (R180/R195). */
@Serializable
data class ScreenTrack(
    val index: Int,
    val label: String? = null,
    val language: String? = null,
    val forced: Boolean = false,
    @SerialName("is_default") val isDefault: Boolean = false,
    /** DEB-10754 (FR-4) — the audio track's edition, for the remote and receiver surfaces that draw the same version rows. */
    val edition: AudioEdition? = null,
)

/**
 * Phase 236 (FR-236-5, dev review item 6) — what a receiver posts to `POST /api/tv/playback/status` and
 * what a subscriber (a phone's remote, an API caller) receives as `device_status`. Moved here from
 * `ravilo-ui`'s `CastRemoteStatus` (dev review item 6): [subSize] is a string (a Char doesn't serialise
 * cleanly), and `receiverId` is dropped — the route already carries the device id, so the field would
 * just be the same value restated.
 */
@Serializable
data class ScreenStatus(
    @SerialName("item_id") val itemId: String? = null,
    val title: String? = null,
    val kicker: String? = null,
    @SerialName("art_url") val artUrl: String? = null,
    @SerialName("position_ms") val positionMs: Long = 0L,
    @SerialName("duration_ms") val durationMs: Long = 0L,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    /** Media is loaded on the receiver (the mini bar and the remote have something to show). */
    val loaded: Boolean = false,
    /** The receiver reported the item finished (FR-R245-9 · Ended). */
    val ended: Boolean = false,
    @SerialName("has_next") val hasNext: Boolean = false,
    @SerialName("next_up_secs") val nextUpSecs: Int? = null,
    @SerialName("next_title") val nextTitle: String? = null,
    /** Phase 182's 503 as the receiver saw it, with when it started waiting. */
    @SerialName("busy_retry_after") val busyRetryAfter: Int? = null,
    @SerialName("busy_since_ms") val busySinceMs: Long? = null,
    @SerialName("no_server") val noServer: Boolean = false,
    @SerialName("audio_tracks") val audioTracks: List<ScreenTrack> = emptyList(),
    @SerialName("subtitle_tracks") val subtitleTracks: List<ScreenTrack> = emptyList(),
    @SerialName("selected_audio") val selectedAudio: Int = 0,
    @SerialName("selected_sub") val selectedSub: Int = -1,
    @SerialName("sub_size") val subSize: String = "M",
    /** FR-R245-19 — the receiver's stream is a server-side conversion, not the file itself. */
    val transcoding: Boolean = false,
    /** FR-236-4 — which of the receiver's own tokens this status describes; absent on a single-session
     *  device (today's TVs and receivers, unchanged). */
    @SerialName("session_user_id") val sessionUserId: String? = null,
    /** R266 (dev review item 2) — a *launch observation*: the Android TV app reports that Cast Connect launched it
     *  and it took the load. Not an enrolment (the TV is already a device) and not a now-playing report — a status
     *  that carries only this ([isLaunchObservationOnly]) is recorded and never fanned out to a remote. */
    @SerialName("cast_connect_launch") val castConnectLaunch: Boolean = false,
)

/** R266 — a status that only reports a Cast Connect launch: nothing is loaded, so a subscriber must not read it as
 *  "this screen stopped playing". The route records it and answers; the tracker and the fan-out never see it. */
fun isLaunchObservationOnly(status: ScreenStatus): Boolean = status.castConnectLaunch && !status.loaded && status.itemId == null

/** Phase 236 (FR-236-1) — a device kind, not a name prefix; `cast`/`screen` behave alike except at the
 *  two sites that still care which is which (218's session ceiling, the Jellyfin dashboard identity). */
@Serializable
enum class DeviceKind {
    @SerialName("tv") TV,
    @SerialName("phone") PHONE,
    @SerialName("web") WEB,
    @SerialName("cast") CAST,
    @SerialName("screen") SCREEN,
}

/** The backend stores `kind` as the DB's raw TEXT column (`dev.jellystructure.auth.DeviceData.kind`);
 *  this is the one place that string becomes the wire enum. Unknown/legacy values read as TV — the
 *  historical default every row had before this phase. */
fun deviceKindOf(raw: String): DeviceKind = when (raw) {
    "phone" -> DeviceKind.PHONE
    "web" -> DeviceKind.WEB
    "cast" -> DeviceKind.CAST
    "screen" -> DeviceKind.SCREEN
    else -> DeviceKind.TV
}

/** Phase 236 (FR-236-3) — `GET /api/remote/devices`, extended in place (phase 111's original
 *  [nowPlayingTitle] stays for compatibility; a caller that only ever read that field keeps working). */
@Serializable
data class RemoteDevice(
    @SerialName("device_id") val deviceId: String,
    val name: String,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS) val kind: DeviceKind = DeviceKind.TV,  // R318 (FR-R318-1) — a default, so an unknown value from a newer server falls back instead of failing the payload
    val platform: String? = null,
    /** Renamed from `connected` (FR-236-3) — kept as the same boolean a Home Assistant integration
     *  written against phase 111 already reads under the old name via [connected]. */
    val online: Boolean,
    @SerialName("last_seen") val lastSeen: Long,
    /** FR-236-6 — "on the same network as the caller"; the phone renders this as its first tier and
     *  never computes it itself. */
    val nearby: Boolean = false,
    /** Household display names of every user paired to this device (FR-236-10, dev review item 8d). */
    @SerialName("paired_users") val pairedUsers: List<String> = emptyList(),
    @SerialName("now_playing_title") val nowPlayingTitle: String? = null,
    @SerialName("now_playing") val nowPlaying: ScreenStatus? = null,
    /**
     * R270 (FR-R270-3) — the household display name of **the person actually watching**, resolved
     * server-side, or null when it cannot be resolved.
     *
     * This is not [pairedUsers]. The client used to render `pairedUsers.firstOrNull()`, which is the
     * first user *paired to the TV* — on a set two people have paired with, that named the wrong
     * household member roughly half the time, and it was empty for `kind = "tv"` (where `pairedUsers`
     * is never populated at all), producing *"Busy · is watching"*. The only identity the screen
     * itself reports is [ScreenStatus.sessionUserId], a Jellyfin user **id**, which FR-R270-3 forbids
     * showing.
     *
     * Resolved in ONE place on the server (FR-R270-5): busy and offline are one disclosure decision,
     * so if a future guest mode ever needs anonymity, this field stops being emitted and **both** rows
     * lose their detail together — one flag, not two client branches that can drift. A null here means
     * the client says *"In use"*, never *"Busy · is watching"* with a hole in it.
     */
    @SerialName("now_playing_user") val nowPlayingUser: String? = null,
) {
    /** Phase 111 compatibility name — an existing Home Assistant `media_player` built against the
     *  original shape reads `connected`, not `online`. */
    val connected: Boolean get() = online
}

/**
 * R270 (FR-R270-3) — the body of `POST /api/remote/play`'s 409.
 *
 * It used to be the bare [ScreenStatus], whose only identity is a user id — so the list and the
 * refusal could not possibly name the same person, and the acceptance criterion "the list and the 409
 * agree" was satisfied vacuously. One resolution, both surfaces.
 */
@Serializable
data class ScreenBusy(
    val status: ScreenStatus,
    /** Same value, same rules, same null meaning as [RemoteDevice.nowPlayingUser]. */
    val user: String? = null,
)

/** R265 — the envelope `POST /api/tv/playback/status` fans out over `/api/remote/events` (and
 *  `/api/tv/events`) via `TvEventBus.notifyDeviceStatus`; see that function's own doc for the wire shape
 *  this mirrors (`{"type":"device_status","device_id":…,"status":…}`). */
@Serializable
data class DeviceStatusEnvelope(
    val type: String = "",
    @SerialName("device_id") val deviceId: String = "",
    val status: ScreenStatus = ScreenStatus(),
)

@Serializable
data class RemotePlayRequest(
    @SerialName("device_id") val deviceId: String,
    @SerialName("jellyfin_item_id") val jellyfinItemId: String,
    @SerialName("start_position_ms") val startPositionMs: Long = 0,
    /** R343 (FR-R343-8, dev review item 11) — a shuffle carried to a screen: the entries to play AFTER this
     *  one, in play order. The server keeps them for that screen's session and names the head as the push's
     *  next. Empty = an ordinary play (and, from the screen itself, the next step of a running shuffle). */
    @SerialName("shuffle_queue") val shuffleQueue: List<String> = emptyList(),
    /** R343 (FR-R343-8) — this play is a *Start over*; the screen's start for it counts as one. */
    @SerialName("start_over") val startOver: Boolean = false,
)

/** Phase 236 (FR-236-3) — every command `POST /api/remote/command` accepts. Only the fields a given
 *  [command] uses are read; the rest are ignored (never validated as "must be absent"), so an API caller
 *  can send one shape without a command-specific request type. */
@Serializable
data class RemoteCommandRequest(
    @SerialName("device_id") val deviceId: String,
    /** stop | pause | unpause | home | seek | skip | next | previous | set_audio | set_subtitle |
     *  set_subtitle_size | cancel_next_up | skip_segment | set_volume | mute */
    val command: String,
    @SerialName("position_ms") val positionMs: Long? = null,
    @SerialName("delta_ms") val deltaMs: Long? = null,
    val index: Int? = null,
    /** set_subtitle_size: S | M | L. */
    val size: String? = null,
    /** set_volume: 0–100. */
    val volume: Int? = null,
)

/** Phase 236 (FR-236-2, dev review item 1) — `POST /api/tv/screen/code` mints this for an unpaired
 *  receiver; open path, rate-limited like `/tv/login`. */
@Serializable
data class ScreenCodeRequest(
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String? = null,
    val platform: String? = null,
)

@Serializable
data class ScreenCodeResponse(
    val code: String,
    @SerialName("expires_at") val expiresAt: Long,
    @SerialName("claim_secret") val claimSecret: String,
)

/** Phase 236 (FR-236-2) — `POST /api/remote/pair`, device token only (an API key has no Jellyfin user
 *  token to copy onto the receiver's row, and is refused with 403). */
@Serializable
data class RemotePairRequest(val code: String)

@Serializable
data class RemotePairResponse(
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String,
)

/** Phase 236 (FR-236-2) — the receiver polls `POST /api/tv/screen/claim` with this; open path,
 *  rate-limited. The secret never appears on screen (dev review item 1) — only the six-character code
 *  does, and the code alone can't retrieve a token. */
@Serializable
data class ScreenClaimRequest(
    val code: String,
    @SerialName("claim_secret") val claimSecret: String,
)

// ─── DEB-2233: a TV signs in from another device ─────────────────────────────
// Field names are the spec's (camelCase) — `a-tv-signs-in-from-your-phone-and-sso-signs-in-everywhere.md` FR-2/FR-3.

/** DEB-2233 (FR-2) — `POST /api/tv/signin/code`, open path. */
@Serializable
data class TvSignInCodeRequest(
    val deviceId: String,
    val deviceName: String? = null,
    val platform: String? = null,
)

/** DEB-2233 (FR-2) — [available] is false (and everything else null) when the server cannot sign a TV in this way; the TV then
 *  shows only the password form. [linkUrl] is null when `ravilo_web_url` is blank. [available] has no default so it is always sent. */
@Serializable
data class TvSignInCodeResponse(
    val available: Boolean,
    val code: String? = null,
    val expiresAt: Long? = null,
    val secret: String? = null,
    val linkUrl: String? = null,
    /** DEB-6523 (FR-2) — false while the server signs in with single sign-on only: the TV draws no password form. Sent on an
     *  `available: false` answer too. An older client ignores it, and an older server's answer reads `true`. */
    val passwordSignIn: Boolean = true,
)

/** DEB-2233 (FR-2) — `POST /api/tv/signin/poll`, open path. */
@Serializable
data class TvSignInPollRequest(
    val code: String,
    val secret: String,
)

/** DEB-2233 (FR-2) — the 202 body of a poll: `waiting`, or `approving` with the approver's display name. */
@Serializable
data class TvSignInPollWaiting(
    val state: String,
    val approverName: String? = null,
)

/** DEB-2233 (FR-2) — what one poll answered. [Done] is the 200 (the code is spent and the TV is signed in), [Invalid] the 401 (an unknown, expired or used
 *  code, or a wrong secret). Any other status is a [TvApiError.Http]. */
sealed class TvSignInPoll {
    data class Waiting(val approving: Boolean, val approverName: String?) : TvSignInPoll()
    data class Done(val result: PairResult) : TvSignInPoll()
    data object Invalid : TvSignInPoll()
}

/** DEB-2233 (FR-3) — `GET /api/tv/signin/preview?code=`, device token: what the approving viewer is asked to confirm. */
@Serializable
data class TvSignInPreview(
    val deviceName: String,
    val platform: String? = null,
)

/** DEB-2233 (FR-3) — `POST /api/tv/signin/approve`, device token. The route takes no user parameter: the caller is the user. */
@Serializable
data class TvSignInApproveRequest(
    val code: String,
)

/** DEB-2233 (FR-3) — the 503 body of an approve, and the only reason any of these routes gives for one. */
@Serializable
data class TvSignInUnavailable(
    val reason: String,
)

/** DEB-2233 (FR-8) — `GET /api/tv/login/providers` and `GET /api/auth/providers`: the names the server's single sign-on lists, each shown
 *  verbatim as *Sign in with ‹name›*. `[]` when there is none, or it cannot be asked. No default, so the empty list is always sent. */
@Serializable
data class SsoProviders(
    val providers: List<String>,
    /** DEB-6523 (FR-2) — false while the server signs in with single sign-on only (`sign_in_sso_only`): no password form. Read from the
     *  live config on every answer, though [providers] keeps its minute's cache. */
    val passwordSignIn: Boolean = true,
)

/** DEB-2233 (FR-9) — `POST /api/tv/login/sso/start`, open path. [returnTo] is `"app"`, `"web"`, or (desktop) a loopback address
 *  `http://127.0.0.1:<port>/signin` the app is listening on. */
@Serializable
data class SsoStartRequest(
    val provider: String,
    val deviceId: String,
    val deviceName: String? = null,
    val platform: String? = null,
    val returnTo: String,
)

/** DEB-2233 (FR-9) — what a start answers: where to send the viewer, and the two values the client keeps to finish (FR-11). The
 *  [secret] lives in memory only. */
@Serializable
data class SsoStartResponse(
    val authorizeUrl: String,
    val attemptId: String,
    val secret: String,
)

/** DEB-2233 (FR-9) — `POST /api/auth/sso/start`, the admin's own: the secret rides the `js_sso` cookie, not the body. */
@Serializable
data class AdminSsoStartRequest(
    val provider: String,
)

/** DEB-2233 (FR-9) — the admin's start answer. */
@Serializable
data class AdminSsoStartResponse(
    val authorizeUrl: String,
)

/** DEB-2233 (FR-11) — `POST /api/tv/login/sso/claim`: 200 [PairResult], or 401. [handoff] is what the success page delivered by redirect. */
@Serializable
data class SsoClaimRequest(
    val attemptId: String,
    val secret: String,
    val handoff: String,
)

// ─── Browse facets ────────────────────────────────────────────────────────────

/**
 * Phase 216 (FR-216-5) — [logoUrl] is present ONLY when a logo was really captured for this value
 * (the server's `LogoDownloader.hasLogo` predicate); there is no placeholder, no sentinel and no
 * on-demand fetch, so an absent key is the normal, permanent state for most networks and for every
 * genre and tag. R243 renders the name as a wordmark in that case and never says "no logo".
 */
@Serializable
data class FacetItem(
    val name: String,
    val count: Int,
    val logoUrl: String? = null,
    /** Phase 232 — `"light"` | `"dark"`: the ink the logo is drawn in, so the client can pick a ground it
     *  is visible on (R259). Present only with [logoUrl] and only once judged; absent = unknown. */
    @kotlinx.serialization.SerialName("logo_ink") val logoInk: String? = null,
    /** Phase 271 (FR-271-4) — genres only: the TMDB genre id this entry counts, whose [name] is its label
     *  in the viewer's app language. Absent for a genre added by hand and for every other facet. Additive:
     *  an installed app ignores it and keeps sending [name], which the server resolves in any language. */
    val id: Int? = null,
    /** R308 (FR-R308-5) — `true` only on a studio/network logo the server judged invisible on the light
     *  plate unless re-inked (the client then tints it in one dark ink); absent = draw it as it is. Additive:
     *  an installed app ignores it and keeps reading [logoInk]. */
    @kotlinx.serialization.SerialName("logo_reink") val logoReink: Boolean? = null,
)

/**
 * R310 (FR-R310-3) — `GET /api/tv/facets/summary`: how many values each Discover library wall holds for
 * this viewer. The client shows a wall's chip when its count is above zero and does no other arithmetic.
 */
@Serializable
data class FacetsSummary(
    val networks: Int = 0,
    val studios: Int = 0,
    val genres: Int = 0,
)

/** R310 — the summary of these facets: the sizes of the three wall lists, nothing else. */
fun BrowseFacets.wallSummary(): FacetsSummary = FacetsSummary(networks = networks.size, studios = studios.size, genres = genres.size)

/**
 * Phase 216 (FR-216-1) — the browse facet bar's counts, now also the Discover wall's index (R243).
 * Every list is per-viewer (counted over what this device can see), count-descending with the
 * display name as tie-break, normalised so two spellings of one value cannot both appear.
 *
 * [library] = titles visible to this profile; [titles] = per list ("studios"/"networks"/"genres"/
 * "tags"), the number of DISTINCT titles carrying at least one value of that kind — never the sum
 * of the counts, since a film with two studios counts once here and once under each studio.
 * [scoped] = this profile sees less than the whole library (a library allow-list or a Jellyfin tag
 * policy narrows it), so a header can say the counts are narrowed rather than under-report silently.
 */
@Serializable
data class BrowseFacets(
    val genres: List<FacetItem> = emptyList(),
    val studios: List<FacetItem> = emptyList(),
    val networks: List<FacetItem> = emptyList(),
    val tags: List<FacetItem> = emptyList(),
    val library: Int = 0,
    val titles: Map<String, Int> = emptyMap(),
    val scoped: Boolean = false,
    /**
     * R267 (FR-R267-5c) — one count per browse kind (`"all"`, `"movie"`, `"series"`, `"musicvideo"`),
     * for this profile, in **one** response.
     *
     * The phone's Library type dropdown shows all four at once. `facets(kind)` answers for a single
     * slice per call, so four counts would otherwise be four round trips — four chances to disagree,
     * on a page whose whole point is that the count and the grid agree. The client may not sum them
     * itself either (render-never-compute). The server builds all four accumulators anyway.
     *
     * Defaulted, so a client reading an older server simply shows no counts rather than failing.
     */
    @SerialName("kind_counts") val kindCounts: Map<String, Int> = emptyMap(),
)

/** R267 (FR-R267-5c) — the wire keys for [BrowseFacets.kindCounts] and the `kind` query parameter,
 *  declared once so the server's slices and the client's dropdown cannot spell them differently. */
const val ALL_KIND = "all"
const val MUSIC_KIND = "musicvideo"

// ─── Errors ───────────────────────────────────────────────────────────────────

sealed class TvApiError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /**
     * R237 — [status] was always here and never consulted: the player retried a deterministic 409 on
     * the same 1/2/4/8 s schedule as a dropped packet, so a precise server-side diagnosis spent ~15 s
     * behind a spinner and was never rendered. [retryAfterSeconds] carries the server's own
     * `Retry-After` (Phase 182 FR-182-8 sends it with every 503) so a busy server is waited on for as
     * long as it asked for, rather than a guess.
     */
    class Http(
        val status: Int,
        override val message: String,
        val retryAfterSeconds: Int? = null,
    ) : TvApiError("HTTP $status: $message") {
        /** DEB-6523 (FR-3, FR-5) — the server refuses a password because it signs in with single sign-on only: a 403 whose body is `{"reason":"sso_only"}`.
         *  Any other 403, and an empty-body one, is not this. */
        val isSsoOnly: Boolean
            get() = status == 403 && runCatching {
                kotlinx.serialization.json.Json.parseToJsonElement(message).let { it as? JsonObject }?.get("reason")
                    ?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.content == "sso_only"
            }.getOrDefault(false)
    }
}
