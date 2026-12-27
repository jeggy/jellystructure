package dev.jellystructure.api

import dev.jellystructure.shared.tv.ChannelLogo
import dev.jellystructure.shared.tv.ChannelLogoUpload
import dev.jellystructure.shared.tv.PickerOption
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.ResolvedBehaviour
import dev.jellystructure.shared.tv.ViewerSettingsRequest
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The Ravilo layout DTOs are defined once in `:shared` (`dev.jellystructure.shared.tv`) and reused by
// the backend, the TV client, and this admin frontend (Constitution Invariant 2). This file only
// adds the admin-only transport types that are not part of the shared layout model.

@Serializable
data class JellyfinUser(
    val id: String,
    @SerialName("display_name") val displayName: String,
)

/** R51 — GET /tv/admin/config response envelope. */
@Serializable
data class AdminConfigResponse(
    val config: RaviloConfig,
    @SerialName("hasOverride") val hasOverride: Boolean = false,
    @SerialName("isGlobal") val isGlobal: Boolean = false,
)

// Phase 143 — GET /tv/admin/overview response shapes (Users & devices Settings tab).
@Serializable
data class OverviewDevice(
    @SerialName("device_id") val deviceId: String,
    val name: String,
    val connected: Boolean,
    @SerialName("is_admin") val isAdmin: Boolean,
    @SerialName("is_kids") val isKids: Boolean,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("last_seen") val lastSeen: Long,
    @SerialName("now_playing") val nowPlaying: String? = null,
    // Phase 177 §FR-177-5 — this device's most recent playback-quality report, if any.
    @SerialName("recent_quality") val recentQuality: QoeSummary? = null,
    // Phase 185 (FR-185-8) — this device's persisted decode ceiling (bps). Both null ⇒ "not measured
    // yet" (no Ravilo session since the R216 build).
    @SerialName("decode_max_bitrate_hevc") val decodeMaxBitrateHevc: Long? = null,
    @SerialName("decode_max_bitrate_h264") val decodeMaxBitrateH264: Long? = null,
    @SerialName("decode_measured_at") val decodeMeasuredAt: Long? = null,
    // 309 (FR-309-11) — what the device has shown it can take, and its last stall within 24 h.
    @SerialName("stream_holds_bps") val streamHoldsBps: Long? = null,
    @SerialName("stream_stalled_bps") val streamStalledBps: Long? = null,
    @SerialName("stream_stalled_at") val streamStalledAt: Long? = null,
    // DEB-2205 (FR-3) — per codec family, the video bits/s this device's decode failed at (empty = none).
    @SerialName("stream_decode_failed") val streamDecodeFailed: Map<String, Long> = emptyMap(),
    // Phase 224 (FR-224-5) — the build and platform this device last reported; both null ⇒ never said.
    @SerialName("app_version") val appVersion: String? = null,
    val platform: String? = null,
    // Phase 256 (FR-256-3/5) — present only while the server says so: reconnects above 12/h; ≥ 2 releases
    // behind this backend for ≥ 7 days (with when that was first seen). The row renders the line or nothing.
    @SerialName("reconnects_last_hour") val reconnectsLastHour: Int? = null,
    @SerialName("releases_behind") val releasesBehind: Int? = null,
    @SerialName("behind_since") val behindSince: Long? = null,
    // Phase 259 (FR-259-6) — when the current version was first seen, and the whole history newest first.
    @SerialName("version_since") val versionSince: Long? = null,
    val versions: List<OverviewVersion> = emptyList(),
)

/** Phase 259 (FR-259-6) — one row of a device's version history; `observed = false` is the migration's seed. */
@Serializable
data class OverviewVersion(
    @SerialName("app_version") val appVersion: String,
    @SerialName("first_seen_at") val firstSeenAt: Long,
    val observed: Boolean,
)

/** Phase 259 (FR-259-9) — the page-bar chip's numbers; `release = false` ⇒ hidden. */
@Serializable
data class RaviloVersionSummary(val latest: String, val release: Boolean, val behind: Int, val devices: Int)

/** Phase 177 §FR-177-5 — mirrors the backend's `dev.jellystructure.tv.QoeSummary`. [hasIssue] matches
 *  the backend's own field-for-field so a clean session is never badged, same rule both places. */
@Serializable
data class QoeSummary(
    @SerialName("device_id") val deviceId: String = "",
    @SerialName("jellyfin_id") val jellyfinId: String,
    @SerialName("play_session_id") val playSessionId: String,
    @SerialName("dropped_frames") val droppedFrames: Int,
    @SerialName("rebuffer_count") val rebufferCount: Int,
    @SerialName("rebuffer_ms") val rebufferMs: Long,
    @SerialName("bandwidth_estimate_bps") val bandwidthEstimateBps: Long? = null,
    @SerialName("video_decoder") val videoDecoder: String? = null,
    @SerialName("direct_play") val directPlay: Boolean = false,
    @SerialName("link_kind") val linkKind: String = "unknown",
    @SerialName("link_mbps") val linkMbps: Int = 0,
    // Phase 179 (FR-179-3).
    @SerialName("subtitle_load_errors") val subtitleLoadErrors: Int = 0,
    // R292 (FR-R292-11) — mirrors the backend field-for-field.
    @SerialName("video_output_recoveries") val videoOutputRecoveries: Int = 0,
    @SerialName("video_output_recovery_rung") val videoOutputRecoveryRung: Int = 0,
    @SerialName("video_output_recovery_ms") val videoOutputRecoveryMs: Long = 0,
    @SerialName("background_returns") val backgroundReturns: Int = 0,
    @SerialName("restored_after_recreate") val restoredAfterRecreate: Int = 0,
    // DEB-2205 (FR-1) — the stops where the position did not move with buffer in hand.
    @SerialName("frozen_count") val frozenCount: Int = 0,
    @SerialName("frozen_ms") val frozenMs: Long = 0,
    @SerialName("updated_at") val updatedAt: Long,
    // DEB-9201 (FR-7) — the player error's code when the play ended on one.
    @SerialName("play_error") val playError: String? = null,
) {
    val hasIssue: Boolean get() = rebufferCount > 0 || frozenCount > 0 || droppedFrames > 0 || subtitleLoadErrors > 0 || videoOutputRecoveries > 0 || restoredAfterRecreate > 0 || playError != null
}

/** Phase 177 §FR-177-5 — mirrors the backend's `QoeActivityRow` (device/title already resolved). */
@Serializable
data class QoeActivityRow(
    @SerialName("device_name") val deviceName: String,
    val title: String,
    @SerialName("dropped_frames") val droppedFrames: Int,
    @SerialName("rebuffer_count") val rebufferCount: Int,
    @SerialName("rebuffer_ms") val rebufferMs: Long,
    @SerialName("frozen_count") val frozenCount: Int = 0,
    @SerialName("frozen_ms") val frozenMs: Long = 0,
    @SerialName("direct_play") val directPlay: Boolean,
    @SerialName("link_kind") val linkKind: String,
    @SerialName("link_mbps") val linkMbps: Int,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("play_error") val playError: String? = null,
)

@Serializable
data class OverviewSession(
    val id: String,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("last_used_at") val lastUsedAt: Long,
    @SerialName("expires_at") val expiresAt: Long,
    @SerialName("is_current") val isCurrent: Boolean,
)

@Serializable
data class OverviewPolicy(
    @SerialName("is_admin") val isAdmin: Boolean,
    @SerialName("all_folders") val allFolders: Boolean,
    @SerialName("library_count") val libraryCount: Int? = null,
    @SerialName("total_libraries") val totalLibraries: Int = 0,
    @SerialName("allowed_tags") val allowedTags: List<String> = emptyList(),
    @SerialName("blocked_tags") val blockedTags: List<String> = emptyList(),
    @SerialName("max_rating") val maxRating: Int? = null,
    /** Phase 258 — false when Jellyfin did not answer; the line then reads *policy unknown*. */
    @SerialName("known") val known: Boolean = true,
    /** Phase 258 (FR-258-6) — a device row still carries an older policy than Jellyfin's live one. */
    @SerialName("stale") val stale: Boolean = false,
    /** Phase 275 (FR-275-7) — `yes` / `no_access`; null when no music library is mapped. */
    @SerialName("music") val music: String? = null,
    /** DEB-2675 (FR-6, FR-9) — the last complete `/Users` read lacked this user; they are removed at the next check if still absent. */
    @SerialName("absent") val absent: Boolean = false,
)

/** DEB-2675 (FR-6, FR-9) — a user the server removed in the last seven days because Jellyfin no longer lists them. */
@Serializable
data class RemovedUser(
    val username: String,
    @SerialName("removed_at") val removedAt: Long,
    @SerialName("device_count") val deviceCount: Int,
)

@Serializable
data class OverviewUser(
    @SerialName("user_id") val userId: String,
    val username: String,
    val policy: OverviewPolicy,
    val devices: List<OverviewDevice>,
    val sessions: List<OverviewSession>,
    // Phase 187 (FR-187-9) — read-only; the admin gets no ability to set/clear another user's photo.
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

// Phase 143 (design addendum) — "Recently watched" lazy history. Timestamps are epoch **seconds**
// (Jellyfin ISO DatePlayed), unlike the millis-based timestamps above — see formatHistoryTs in Settings.kt.
@Serializable
data class WatchHistoryEntry(
    val title: String,
    @SerialName("episode_label") val episodeLabel: String? = null,
    @SerialName("episode_count") val episodeCount: Int = 1,
    @SerialName("first_played_at") val firstPlayedAt: Long,
    @SerialName("last_played_at") val lastPlayedAt: Long,
    val finished: Boolean = true,
    @SerialName("progress_pct") val progressPct: Int? = null,
)

@Serializable
data class WatchHistoryPage(
    val entries: List<WatchHistoryEntry>,
    @SerialName("has_more") val hasMore: Boolean,
)

object RaviloApi {
    suspend fun getUsers(): List<JellyfinUser> =
        httpClient.get("/api/jellyfin/users").body()

    suspend fun getConfig(userId: String): RaviloConfig =
        httpClient.get("/api/tv/admin/config?userId=$userId").body<AdminConfigResponse>().config

    suspend fun getConfigWithMeta(scope: String? = null, userId: String? = null): AdminConfigResponse {
        val q = when {
            scope == "global" -> "?scope=global"
            userId != null -> "?userId=$userId"
            else -> ""
        }
        return httpClient.get("/api/tv/admin/config$q").body()
    }

    suspend fun removeUserConfig(userId: String) {
        val r = httpClient.delete("/api/tv/admin/config?userId=$userId")
        if (!r.status.isSuccess()) throw Exception(r.body<String>())
    }

    // R162 — the field-level behaviour & preferences overlay, independent of the layout config above.
    suspend fun getBehaviour(userId: String): ResolvedBehaviour =
        httpClient.get("/api/tv/admin/behaviour?userId=$userId").body()

    suspend fun setBehaviour(userId: String, req: ViewerSettingsRequest): ResolvedBehaviour {
        val r = httpClient.put("/api/tv/admin/behaviour?userId=$userId") {
            contentType(ContentType.Application.Json)
            setBody(req)
        }
        if (!r.status.isSuccess()) throw Exception(r.body<String>())
        return r.body()
    }

    suspend fun resetBehaviourField(userId: String, field: String): ResolvedBehaviour {
        val r = httpClient.delete("/api/tv/admin/behaviour?userId=$userId&field=$field")
        if (!r.status.isSuccess()) throw Exception(r.body<String>())
        return r.body()
    }

    suspend fun putConfig(userId: String, config: RaviloConfig) {
        val r = httpClient.put("/api/tv/admin/config?userId=$userId") {
            contentType(ContentType.Application.Json)
            setBody(config)
        }
        if (!r.status.isSuccess()) throw Exception(r.body<String>())
    }

    suspend fun putGlobalConfig(config: RaviloConfig) {
        val r = httpClient.put("/api/tv/admin/config?scope=global") {
            contentType(ContentType.Application.Json)
            setBody(config)
        }
        if (!r.status.isSuccess()) throw Exception(r.body<String>())
    }

    // Phase 138 — Request tab add-row pickers (genre/studio/network dropdowns instead of raw TMDB ids).
    suspend fun getSeerrGenres(kind: String): List<PickerOption> =
        httpClient.get("/api/config/seerr/genres") { parameter("kind", kind) }.body()

    suspend fun getSeerrStudios(q: String = ""): List<PickerOption> =
        httpClient.get("/api/config/seerr/studios") { if (q.isNotBlank()) parameter("q", q) }.body()

    suspend fun getSeerrNetworks(): List<PickerOption> =
        httpClient.get("/api/config/seerr/networks").body()

    /** DEB-11097 (DEB-11072 FR-5) — how many titles of a saved collection have no recorded date; null when the server has no such collection (not saved yet). */
    suspend fun getUndatedCount(channelId: String, global: Boolean, userId: String): Int? {
        val r = httpClient.get("/api/tv/admin/channels/$channelId/undated-count") { if (global) parameter("scope", "global") else parameter("userId", userId) }
        return if (r.status.isSuccess()) r.body<UndatedCount>().count else null
    }

    suspend fun listChannelLogos(): List<ChannelLogo> =
        httpClient.get("/api/tv/admin/channel-logos").body()

    suspend fun uploadChannelLogo(filename: String, dataBase64: String): ChannelLogo {
        val r = httpClient.post("/api/tv/admin/channel-logos") {
            contentType(ContentType.Application.Json)
            setBody(ChannelLogoUpload(filename, dataBase64))
        }
        // DEB-1511 FR-1 — show the server's `error` field ("outline the text…"), not the raw `{"error":…}` body.
        if (!r.status.isSuccess()) error(runCatching { r.body<Map<String, String>>()["error"] }.getOrNull() ?: "HTTP ${r.status.value}")
        return r.body()
    }

    /** DEB-1788 (FR-1) — remove a stored logo nothing uses; throws with the server's sentence on a 404/409. */
    suspend fun removeChannelLogo(storedName: String) {
        val r = httpClient.delete("/api/tv/admin/channel-logos/$storedName")
        if (!r.status.isSuccess()) error(runCatching { r.body<Map<String, kotlinx.serialization.json.JsonElement>>()["error"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } }.getOrNull() ?: "HTTP ${r.status.value}")
    }


    // Phase 143 — Users & Devices Settings tab.
    suspend fun getOverview(): List<OverviewUser> =
        httpClient.get("/api/tv/admin/overview").body()

    /** DEB-2675 (FR-6) — the users removed in the last seven days. */
    suspend fun getRemovedUsers(): List<RemovedUser> =
        httpClient.get("/api/tv/admin/removed-users").body()

    /** Phase 259 (FR-259-9). */
    suspend fun getRaviloVersionSummary(): RaviloVersionSummary =
        httpClient.get("/api/tv/admin/ravilo-version").body()

    /** Phase 177 §FR-177-5 — the Activity page's "Playback quality" card. */
    suspend fun getRecentPlaybackQuality(): List<QoeActivityRow>? = runCatching {
        httpClient.get("/api/tv/admin/playback-qoe/recent").body<List<QoeActivityRow>>()
    }.getOrNull()

    suspend fun revokeDevice(deviceId: String, userId: String) {
        httpClient.delete("/api/tv/admin/devices/$deviceId") { parameter("userId", userId) }
    }

    suspend fun revokeSession(id: String) {
        httpClient.delete("/api/tv/admin/sessions/$id")
    }

    suspend fun signOutAll(userId: String) {
        httpClient.post("/api/tv/admin/users/$userId/signout-all")
    }

    suspend fun getHistory(userId: String, offset: Int = 0): WatchHistoryPage =
        httpClient.get("/api/tv/admin/users/$userId/history") { parameter("offset", offset) }.body()

    /** Phase 269 (FR-269-9) — one viewer's stored Recommended list, with reasons. */
    suspend fun getRecommendations(userId: String): RecommendationsView =
        httpClient.get("/api/tv/admin/users/$userId/recommendations").body()

    /** Phase 269 — rebuild one viewer's list now; answers the rebuilt list. Throws on a non-2xx. */
    suspend fun rebuildRecommendations(userId: String): RecommendationsView {
        val r = httpClient.post("/api/tv/admin/users/$userId/recommendations/rebuild")
        if (!r.status.isSuccess()) error(runCatching { r.body<Map<String, String>>()["error"] }.getOrNull() ?: "HTTP ${r.status.value}")
        return r.body()
    }

}

/** Phase 269 (FR-269-9) — mirrors the server's view of one viewer's stored list. */
@kotlinx.serialization.Serializable
data class RecommendationsView(
    val builtAt: Long? = null,
    val source: String? = null,
    val lastFullBuild: Long? = null,
    val items: List<RecommendationEntryDto> = emptyList(),
    val aiPending: AiViewerPending? = null,   // Phase 272 (FR-272-12)
)

/** Phase 272 — this viewer's AI re-rank still `waiting` (queued) or `out` (at Anthropic), since when. */
@kotlinx.serialization.Serializable
data class AiViewerPending(val state: String = "", val since: Long = 0)

@kotlinx.serialization.Serializable
data class RecommendationEntryDto(val rank: Int, val title: String, val year: Int? = null, val kind: String = "", val reason: String = "")

@Serializable
private data class UndatedCount(val count: Int)
