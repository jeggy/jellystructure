package dev.jellystructure.shared.tv

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Phase 147 — Live TV surfaced from Jellyfin. jellystructure organizes presentation (lineup
// show/number/order/logo/category overrides + guide refresh cadence); Jellyfin stays the source of
// truth for tuners/provider and the program guide itself. Live TV is never a Ravilo top-nav tab
// (Phase 148/R177) — it surfaces via the Home "On now" row and/or a Live TV collection.

@Serializable
data class LiveTvProgramInfo(
    val name: String,
    @SerialName("start_ms") val startMs: Long,
    @SerialName("end_ms") val endMs: Long,
    @SerialName("is_series") val isSeries: Boolean = false,
)

/** One row of the admin lineup table / the TV-facing channel list — Jellyfin facts + jellystructure's
 *  override, already merged server-side. */
@Serializable
data class LiveTvChannel(
    @SerialName("channel_id") val channelId: String,
    val name: String,
    val number: Int,
    val order: Int,
    val shown: Boolean,
    @SerialName("logo_url") val logoUrl: String?,
    val category: String,
    @SerialName("has_guide") val hasGuide: Boolean,
    @SerialName("is_new") val isNew: Boolean = false,
    val unavailable: Boolean = false,
    @SerialName("current_program") val currentProgram: LiveTvProgramInfo? = null,
    @SerialName("next_program") val nextProgram: LiveTvProgramInfo? = null,
    /** DEB-2655 (FR-1) — `tv` or `radio`. A plain string: `RaviloWireJson` decodes enums strictly, so a future kind must not break a client. */
    val kind: String = "tv",
    /** DEB-11491 (FR-3) — the jellystructure tags on the channel. The admin's lineup only: `/api/tv` sends none, so a client never sees the key. */
    @SerialName("js_tags") val jsTags: List<String> = emptyList(),
)

@Serializable
data class LiveTvOverview(
    val enabled: Boolean,
    val reachable: Boolean,
    @SerialName("channels_discovered") val channelsDiscovered: Int,
    @SerialName("channels_shown") val channelsShown: Int,
    @SerialName("new_count") val newCount: Int,
    @SerialName("unavailable_count") val unavailableCount: Int,
    @SerialName("epg_cadence_minutes") val epgCadenceMinutes: Int,
    @SerialName("last_synced_at") val lastSyncedAt: Long,
    /** DEB-4387 (FR-5.1) — the guide refresh's schedule (cron or `every:`). Added; `epg_cadence_minutes` is still sent for one release. */
    @SerialName("epg_schedule") val epgSchedule: String = "",
)

@Serializable
data class LiveTvChannelUpdate(
    val shown: Boolean? = null,
    val number: Int? = null,
    val category: String? = null,
    @SerialName("logo_override_url") val logoOverrideUrl: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    /** DEB-3039 (DEB-2628 FR-1) — `tv` or `radio`, the operator's choice; kept across syncs. Anything else is a 400. */
    val kind: String? = null,
)

@Serializable
data class LiveTvSettingsUpdate(
    val enabled: Boolean? = null,
    @SerialName("epg_cadence_minutes") val epgCadenceMinutes: Int? = null,
    /** DEB-4387 (FR-5.1) — wins over [epgCadenceMinutes] when both come. Refused with 422 when blank, unparsable or under the 15-minute floor. */
    @SerialName("epg_schedule") val epgSchedule: String? = null,
)

@Serializable
data class LiveTvTuneRequest(
    @SerialName("channel_id") val channelId: String,
    val capabilities: ClientCapabilities,
    /** DEB-2627 FR-2/FR-4 — `null` (the source as Jellyfin opened it) or `"jellyfin"` (Jellyfin's own remux). Anything else is read as `null`. */
    val via: String? = null,
)

@Serializable
data class LiveTvStopRequest(
    @SerialName("live_stream_id") val liveStreamId: String,
)

/**
 * DEB-2627 FR-5 — the optional body of `POST /api/tv/livetv/heartbeat`. Every field is optional and a body-less heartbeat
 * is still valid (an installed client sends none). [channelId] + [liveStreamId] let the backend re-register a stream it
 * has lost (a restart); [variantBandwidthBps] / [height] are the rung on screen; [delivery] is `source` or `jellyfin`
 * (the `via` of the ticket being played). Additive.
 */
@Serializable
data class LiveTvHeartbeatRequest(
    @SerialName("channel_id") val channelId: String? = null,
    @SerialName("live_stream_id") val liveStreamId: String? = null,
    @SerialName("variant_bandwidth_bps") val variantBandwidthBps: Long? = null,
    val height: Int? = null,
    val delivery: String? = null,
)

@Serializable
data class LiveTvReorderRequest(
    @SerialName("channel_ids") val channelIds: List<String>,
)

/** One guide slot for a channel — the full-schedule grid (R177 §C); "On now"/next comes from
 *  [LiveTvChannel.currentProgram] instead (embedded on the channel, no separate fetch — addendum C). */
@Serializable
data class LiveTvGuideProgram(
    @SerialName("channel_id") val channelId: String,
    val name: String,
    @SerialName("start_ms") val startMs: Long,
    @SerialName("end_ms") val endMs: Long,
    @SerialName("is_series") val isSeries: Boolean = false,
)

/** DEB-2627 FR-2 — one rung of a source's master playlist. [width]/[height] are null when the master states no `RESOLUTION`. */
@Serializable
data class LiveTvLadderRung(
    @SerialName("bandwidth_bps") val bandwidthBps: Long,
    val width: Int? = null,
    val height: Int? = null,
)

/** Returned by a channel tune — a sibling of [StreamTicket] for the infinite/open-close Live TV
 *  lifecycle (dev-review addendum D): no resume position, no fixed duration, and a [liveStreamId]
 *  that must be passed back on stop so the tuner/provider stream is explicitly closed. */
@Serializable
data class LiveTvStreamTicket(
    @SerialName("jellyfin_base_url") val jellyfinBaseUrl: String,
    @SerialName("access_token") val accessToken: String,
    @SerialName("channel_id") val channelId: String,
    @SerialName("live_stream_id") val liveStreamId: String,
    @SerialName("hls_url") val hlsUrl: String,
    @SerialName("expires_at") val expiresAt: Long,
    /** DEB-2627 FR-1/FR-2 — what [hlsUrl] is: `hls_ladder` · `hls` · `other`; DEB-2628 FR-4 adds `audio` (a station through the radio relay). A plain string, never an enum: a future value must not break a decode. */
    @SerialName("stream_kind") val streamKind: String = "other",
    /** DEB-2627 FR-2 — the master's rungs, highest first; non-empty only for `hls_ladder`. */
    val ladder: List<LiveTvLadderRung> = emptyList(),
    /** DEB-2656 (DEB-2628 FR-4) — the upstream's audio type (`audio/mpeg`, `audio/aac`, …), filled for `stream_kind = "audio"`; null when the backend could not read it. */
    @SerialName("content_type") val contentType: String? = null,
    /** DEB-2656 (DEB-2628 FR-4) — `tv` or `radio`. A plain string, like [LiveTvChannel.kind]. */
    @SerialName("channel_kind") val channelKind: String = "tv",
)

/** Phase 148 §B1 "Live TV on Home" — placement only, shown in the Layout tab only when Live TV is
 *  enabled on the Live TV page; that page owns connection + lineup, this owns where it sits on Home. */
@Serializable
data class LiveTvHomePlacement(
    @SerialName("show_on_now_row") val showOnNowRow: Boolean = true,
    @SerialName("on_now_row_position") val onNowRowPosition: Int = 0,
    @SerialName("show_collection") val showCollection: Boolean = false,
)
