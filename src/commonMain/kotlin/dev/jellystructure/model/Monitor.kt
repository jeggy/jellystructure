package dev.jellystructure.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// DEB-8533 (FR-15) — the monitor API's wire: `GET /api/monitor/summary`, `GET /api/monitor/sessions` and the frames of the
// `GET /api/monitor/events` socket. snake_case, additive once shipped; the Home Assistant client ignores unknown keys. The
// output is encoded with `encodeDefaults = true` (a `null` is written, not left out) except `changes`, which carries only what moved.
//
// Nothing here can carry another client's user, device or title (FR-7): an other-client play is `other_playing` and
// `other_transcoding`, two numbers, and there is no field to put anything else in.

/** FR-12 — `server.status` is `ok` · `degraded` (a gate is shedding load, or Jellyfin is unreachable) · `down` (never answered by this server itself). */
@Serializable
data class MonitorServer(
    val status: String,
    val version: String,
    @SerialName("jellyfin_version") val jellyfinVersion: String? = null,
    @SerialName("jellyfin_reachable") val jellyfinReachable: Boolean,
)

/** FR-12 — [nextRun] is an ISO time; [step] is the running step's id, null when nothing runs. */
@Serializable
data class MonitorScan(
    val running: Boolean,
    val step: String? = null,
    @SerialName("next_run") val nextRun: String? = null,
)

/** FR-12 — `GET /api/monitor/summary`, and the `summary` of a snapshot and of a `summary` frame. */
@Serializable
data class MonitorSummary(
    val rev: Long,
    val server: MonitorServer,
    /** [ravilo] + [otherPlaying], paused included. */
    val playing: Int,
    @SerialName("ravilo_playing") val raviloPlaying: Int,
    /** The paused part of [raviloPlaying]. */
    @SerialName("ravilo_paused") val raviloPaused: Int,
    @SerialName("other_playing") val otherPlaying: Int,
    /** Both kinds. */
    val transcoding: Int,
    @SerialName("other_transcoding") val otherTranscoding: Int,
    val clients: Int,
    val scan: MonitorScan,
)

/**
 * DEB-9226 (FR-32) — the picture of a play, by what the server would be asked for it: [type] is `poster` · `album` · `audiobook` ·
 * `channel`, [id] the item's id, [v] the version the apps' `?v=` carries (null when there is none). Never a file name or a URL.
 */
@Serializable
data class MonitorImage(val type: String, val id: String, val v: String? = null)

/**
 * FR-9 — one Ravilo play, as a pushed frame carries it: [progressPct] in steps of 5 (null for Live TV), never an exact position.
 * [deviceKind] is `tv` · `phone` · `web` · `desktop` · `cast` · `speaker`; [kind] is `movie` · `episode` · `music` · `audiobook` ·
 * `live_tv` · `other`; [state] is `playing` · `paused` · `buffering`; [startedAt] is an ISO time.
 */
@Serializable
data class MonitorSession(
    val id: String,
    val user: String,
    val device: String,
    @SerialName("device_kind") val deviceKind: String,
    val kind: String,
    val title: String,
    val state: String,
    @SerialName("progress_pct") val progressPct: Int? = null,
    val transcoding: Boolean,
    @SerialName("started_at") val startedAt: String,
    /** DEB-9226 (FR-32) — null when the play has no picture. */
    val image: MonitorImage? = null,
)

/** FR-13 — [MonitorSession] plus the exact position, which only `GET /api/monitor/sessions` carries (never a frame). */
@Serializable
data class MonitorSessionDetail(
    val id: String,
    val user: String,
    val device: String,
    @SerialName("device_kind") val deviceKind: String,
    val kind: String,
    val title: String,
    val state: String,
    @SerialName("progress_pct") val progressPct: Int? = null,
    val transcoding: Boolean,
    @SerialName("started_at") val startedAt: String,
    @SerialName("position_ms") val positionMs: Long? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    /** DEB-9226 (FR-32) — null when the play has no picture. */
    val image: MonitorImage? = null,
) {
    fun toSession() = MonitorSession(id, user, device, deviceKind, kind, title, state, progressPct, transcoding, startedAt, image)
}

/** FR-13 — `GET /api/monitor/sessions`: Ravilo plays newest first; other clients are the count. */
@Serializable
data class MonitorSessions(
    val rev: Long,
    val sessions: List<MonitorSessionDetail>,
    @SerialName("other_playing") val otherPlaying: Int,
)

/** FR-14 — a frame of `/api/monitor/events`. Discriminated by `type`. */
@Serializable
sealed interface MonitorFrame {
    val rev: Long
}

/** FR-14 — one change; each carries the `rev` it made. A [MonitorBatch] holds several. */
@Serializable
sealed interface MonitorEvent : MonitorFrame

/** The first frame on connect, and what a client more than 3 frames behind is sent instead of the backlog. */
@Serializable
@SerialName("snapshot")
data class MonitorSnapshot(override val rev: Long, val summary: MonitorSummary, val sessions: List<MonitorSession>) : MonitorFrame

/** The changes of one 1-second window, when there are several. */
@Serializable
@SerialName("batch")
data class MonitorBatch(override val rev: Long, val events: List<MonitorEvent>) : MonitorFrame

@Serializable
@SerialName("session_started")
data class MonitorSessionStarted(override val rev: Long, val session: MonitorSession) : MonitorEvent

/** [changes] holds only the FR-9 fields that moved: `progress_pct` (crossing a 5 % step), `state`, `title`, `transcoding`, `image` (FR-34). */
@Serializable
@SerialName("session_changed")
data class MonitorSessionChanged(override val rev: Long, val id: String, val changes: JsonObject) : MonitorEvent

@Serializable
@SerialName("session_ended")
data class MonitorSessionEnded(override val rev: Long, val id: String) : MonitorEvent

/** Any summary field changed — the only way other clients' plays show. */
@Serializable
@SerialName("summary")
data class MonitorSummaryChanged(override val rev: Long, val summary: MonitorSummary) : MonitorEvent
