package dev.jellystructure.tv

import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.Playback_qoe
import dev.jellystructure.log.Logger
import dev.jellystructure.nowEpochSec
import dev.jellystructure.shared.tv.PlaybackQoeReport
import dev.jellystructure.shared.tv.QoeStall
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Phase 177 (FR-177-5) — the admin-facing read model for a `playback_qoe` row. [hasIssue] is the one
 * signal both Activity's per-playback row and the Users & devices per-device summary badge on: a session
 * with any rebuffer or dropped frame is worth flagging, a clean one isn't badged at all (per the spec's
 * own "badged `--warn`; a clean one is not badged at all" wording).
 */
@Serializable
data class QoeSummary(
    @SerialName("device_id") val deviceId: String,
    @SerialName("jellyfin_id") val jellyfinId: String,
    @SerialName("play_session_id") val playSessionId: String,
    @SerialName("dropped_frames") val droppedFrames: Int,
    @SerialName("rebuffer_count") val rebufferCount: Int,
    @SerialName("rebuffer_ms") val rebufferMs: Long,
    @SerialName("bandwidth_estimate_bps") val bandwidthEstimateBps: Long?,
    @SerialName("video_decoder") val videoDecoder: String?,
    // R379 — the audio decoder the item used; null = passthrough, unknown or an older app.
    @SerialName("audio_decoder") val audioDecoder: String? = null,
    @SerialName("direct_play") val directPlay: Boolean,
    @SerialName("link_kind") val linkKind: String,
    @SerialName("link_mbps") val linkMbps: Int,
    // Phase 179 (FR-179-3).
    @SerialName("subtitle_load_errors") val subtitleLoadErrors: Int = 0,
    // R292 (FR-R292-11) — the ladder's count/rung/time and the two return counters; see PlaybackQoe.sq.
    @SerialName("video_output_recoveries") val videoOutputRecoveries: Int = 0,
    @SerialName("video_output_recovery_rung") val videoOutputRecoveryRung: Int = 0,
    @SerialName("video_output_recovery_ms") val videoOutputRecoveryMs: Long = 0,
    @SerialName("background_returns") val backgroundReturns: Int = 0,
    @SerialName("restored_after_recreate") val restoredAfterRecreate: Int = 0,
    // 308 (FR-308-5) — the variant switches and the variant it was on; see PlaybackQoe.sq.
    @SerialName("variant_switches_down") val variantSwitchesDown: Int = 0,
    @SerialName("variant_switches_up") val variantSwitchesUp: Int = 0,
    @SerialName("variant_bandwidth_bps") val variantBandwidthBps: Long? = null,
    @SerialName("variant_height") val variantHeight: Int? = null,
    // 309 (FR-309-13) — the transfers the estimate rests on (null: the player doesn't count them); see PlaybackQoe.sq.
    @SerialName("bandwidth_samples") val bandwidthSamples: Int? = null,
    @SerialName("first_frame_ms") val firstFrameMs: Long? = null,
    // R237 (FR-R237-6) — non-null only when the start never reached the player.
    @SerialName("start_failure_status") val startFailureStatus: Int? = null,
    @SerialName("updated_at") val updatedAt: Long,
    // DEB-9201 (FR-6) — how the play ended, and the player error behind it (a code, never a message); null = an older app or no final report.
    @SerialName("ended_by") val endedBy: String? = null,
    @SerialName("play_error") val playError: String? = null,
    @SerialName("play_error_recovery_tried") val playErrorRecoveryTried: Boolean? = null,
    @SerialName("play_error_position_ms") val playErrorPositionMs: Long? = null,
    // R381 (FR-R381-1/-3/-4) — true when the counters are this item's own. On a legacy row (false) [rebufferCount]
    // and [rebufferMs] are reported as 0: they were session totals or a reused player's next start, never a stall
    // of this item; [legacyRebufferCount] keeps what the old app sent, for the record only.
    @SerialName("per_item") val perItem: Boolean = false,
    val stalls: List<QoeStall> = emptyList(),
    val waits: Map<String, Int> = emptyMap(),
    @SerialName("session_rebuffer_count") val sessionRebufferCount: Int = 0,
    @SerialName("session_rebuffer_ms") val sessionRebufferMs: Long = 0,
    @SerialName("legacy_rebuffer_count") val legacyRebufferCount: Int = 0,
    // 309 (FR-309-11) / 313 (FR-313-13) — the variant the item started on, and who served it (ours/jellyfin/direct).
    @SerialName("start_variant_bps") val startVariantBps: Long? = null,
    val encoder: String? = null,
    // DEB-2205 (FR-8) — the encoder's own record of this play (null: not served by our encoder, or its job had not stopped).
    @SerialName("encoder_summary") val encoderSummary: EncoderSummary? = null,
    // DEB-2205 (FR-1) — the stops where the position did not move with buffer in hand (a frozen picture).
    @SerialName("frozen_count") val frozenCount: Int = 0,
    @SerialName("frozen_ms") val frozenMs: Long = 0,
    // DEB-2205 (FR-3) — frames the renderer drew, beside [droppedFrames] (0: an older app).
    @SerialName("rendered_frames") val renderedFrames: Long = 0,
    // DEB-8858 (FR-7) — this play's seek previews: tiles drawn, scrubs that ended with no picture, the last failure (null: none).
    @SerialName("scrub_tiles_shown") val scrubTilesShown: Int = 0,
    @SerialName("scrub_tiles_missing") val scrubTilesMissing: Int = 0,
    @SerialName("scrub_tile_failure") val scrubTileFailure: String? = null,
    // DEB-11791 (DEB-11787 FR-7) — viewer seeks that landed, and the time from each landing's seek call to its first frame (summed, longest).
    val seeks: Int = 0,
    @SerialName("seek_to_picture_ms_sum") val seekToPictureMsSum: Long = 0,
    @SerialName("seek_to_picture_ms_max") val seekToPictureMsMax: Long = 0,
) {
    // R292 (dev review item 7) — a recovery-ladder firing and a restore after a recreation are worth a second
    // look; a plain return from the background is not (it is what HOME does), so it is carried, not badged.
    // DEB-2205 (FR-1) — a stop of either kind (buffer empty, or frozen with buffer) is worth badging: ≥ 1 stop.
    val hasIssue: Boolean get() = rebufferCount > 0 || frozenCount > 0 || droppedFrames > 0 || subtitleLoadErrors > 0 || startFailureStatus != null ||
        videoOutputRecoveries > 0 || restoredAfterRecreate > 0 || playError != null
}

private const val QOE_RETENTION_DAYS = 90L

/** DEB-9201 (FR-2) — the player error codes the store keeps: a plain token, else `unknown` (a URL, a path or a title has a character outside it). */
private val PLAY_ERROR_CODE = Regex("^[A-Za-z0-9_]{1,64}$")
/** DEB-9201 (FR-3) — how an item may end; anything else is stored as `other`. */
private val ENDED_BY = setOf("viewer", "end", "next", "remote", "error", "hidden", "replaced", "still_watching", "other")

/** DEB-8858 (FR-7) — the only causes a report may name; anything else is stored as none. */
private val SCRUB_TILE_FAILURES = setOf("no_descriptor", "fetch", "decode")

/** Phase 177 (FR-177-5) — "this is the requirement that pays for the other four": the first place any
 *  jellystructure playback session's actual delivery quality (dropped frames, rebuffers, bandwidth) is
 *  ever recorded, closing the gap that made three separate stutter investigations a forensic
 *  reconstruction from router/Jellyfin logs days later. */
class PlaybackQoeStore(
    private val db: JellystructureDb,
    /** DEB-9201 (FR-6) — one WARN line (the `tv` log) when a play's row first gets a player error. */
    private val warn: (String) -> Unit = { Logger.warnNow(it, "tv") },
) {
    private val queries get() = db.playbackQoeQueries

    /** DEB-2205 (FR-8) — a summary that arrived before its play's first QoE report: kept (bounded) and written with the row. */
    private val pendingSummaries = kotlin.concurrent.AtomicReference<Map<String, EncoderSummary>>(emptyMap())
    private fun pendingKey(deviceId: String, itemId: String, playKey: String) = "$deviceId\u0000$itemId\u0000$playKey"

    /** [deviceId]/[playSessionId] are server-resolved (never client-supplied) — see the route doc in
     *  TvRoutes.kt for why. Upserts: [report]'s counters are the session's running totals (R216 —
     *  PlayerStore never resets them between posts), so a later post for the same session just advances
     *  this row to its latest cumulative state. */
    fun record(deviceId: String, playSessionId: String, report: PlaybackQoeReport, encoder: String? = null) {
        // DEB-10001 (DEB-9201, FR-6) — one transaction: what is read back to keep and the row that keeps it are one step. Each request
        // has its own thread, and a report in flight beside the play's final one wrote back the nulls it had read before that one landed.
        var warning: String? = null
        db.transaction { warning = write(deviceId, playSessionId, report, encoder) }
        warning?.let(warn)
    }

    /** [record]'s read-back and upsert; the WARN line for a play's first player error, or null. */
    private fun write(deviceId: String, playSessionId: String, report: PlaybackQoeReport, encoder: String?): String? {
        // INSERT OR REPLACE rewrites the whole row: the encoder's summary, written when its job stopped, is read back and kept.
        val summaryJson = queries.encoderSummaryOf(deviceId, report.itemId, playSessionId).executeAsOneOrNull()?.encoder_summary
            ?: takePending(pendingKey(deviceId, report.itemId, playSessionId))?.toJson()
        // DEB-5503 (FR-25) — the spans ride the first-frame report only; the rewrite a later report (a stall, the last one) makes keeps
        // what an earlier one stored, a field it does carry wins, and a play that never sent them stays null.
        val spans = queries.startSpansOf(deviceId, report.itemId, playSessionId).executeAsOneOrNull()
        // DEB-9201 (FR-2, FR-6) — validated here whatever the client sent; once written the four stay (a late interval report carries nulls).
        val before = queries.endOf(deviceId, report.itemId, playSessionId).executeAsOneOrNull()
        val endedBy = report.endedBy?.let { if (it in ENDED_BY) it else "other" } ?: before?.ended_by
        val playError = report.playError?.let { if (PLAY_ERROR_CODE.matches(it)) it else "unknown" } ?: before?.play_error
        val recoveryTried = report.playErrorRecoveryTried?.let { if (it) 1L else 0L } ?: before?.play_error_recovery_tried
        val errorPositionMs = report.playErrorPositionMs?.coerceAtLeast(0L) ?: before?.play_error_position_ms
        queries.upsertQoe(
            device_id = deviceId,
            jellyfin_id = report.itemId,
            play_session_id = playSessionId,
            dropped_frames = report.droppedFrames.toLong(),
            rebuffer_count = report.rebufferCount.toLong(),
            rebuffer_ms = report.rebufferMs,
            bandwidth_estimate_bps = report.bandwidthEstimateBps,
            video_decoder = report.videoDecoder,
            direct_play = if (report.directPlay) 1L else 0L,
            link_kind = report.linkKind,
            link_mbps = report.linkMbps.toLong(),
            subtitle_load_errors = report.subtitleLoadErrors.toLong(),
            start_failure_status = report.startFailureStatus?.toLong(),
            video_output_recoveries = report.videoOutputRecoveries.toLong(),
            video_output_recovery_rung = report.videoOutputRecoveryRung.toLong(),
            video_output_recovery_ms = report.videoOutputRecoveryMs,
            background_returns = report.backgroundReturns.toLong(),
            restored_after_recreate = report.restoredAfterRecreate.toLong(),
            variant_switches_down = report.variantSwitchesDown.toLong(),
            variant_switches_up = report.variantSwitchesUp.toLong(),
            variant_bandwidth_bps = report.variantBandwidthBps,
            variant_height = report.variantHeight?.toLong(),
            bandwidth_samples = report.bandwidthSamples?.toLong(),
            bandwidth_bytes = report.bandwidthBytes,
            first_frame_ms = report.firstFrameMs,
            updated_at = nowEpochSec(),
            per_item = if (report.perItem) 1L else 0L,
            stalls_json = report.stalls.takeIf { it.isNotEmpty() }?.let { qoeJson.encodeToString(STALLS, it.takeLast(20)) },
            waits_json = report.waits.takeIf { it.isNotEmpty() }?.let { qoeJson.encodeToString(WAITS, it) },
            session_rebuffer_count = report.sessionRebufferCount.toLong(),
            session_rebuffer_ms = report.sessionRebufferMs,
            audio_decoder = report.audioDecoder,
            start_variant_bps = report.startVariantBps,
            encoder = encoder,
            encoder_summary = summaryJson,
            frozen_count = report.frozenCount.toLong(),
            frozen_ms = report.frozenMs,
            rendered_frames = report.renderedFrames,
            start_request_ms = report.startRequestMs ?: spans?.start_request_ms,
            open_to_prepared_ms = report.openToPreparedMs ?: spans?.open_to_prepared_ms,
            start_seek_ms = report.startSeekMs ?: spans?.start_seek_ms,
            prepared_to_first_frame_ms = report.preparedToFirstFrameMs ?: spans?.prepared_to_first_frame_ms,
            scrub_tiles_shown = report.scrubTilesShown.toLong(),
            scrub_tiles_missing = report.scrubTilesMissing.toLong(),
            scrub_tile_failure = report.scrubTileFailure?.takeIf { it in SCRUB_TILE_FAILURES },
            ended_by = endedBy,
            play_error = playError,
            play_error_recovery_tried = recoveryTried,
            play_error_position_ms = errorPositionMs,
            seeks = report.seeks.coerceAtLeast(0).toLong(),
            seek_to_picture_ms_sum = report.seekToPictureMsSum.coerceAtLeast(0L),
            seek_to_picture_ms_max = report.seekToPictureMsMax.coerceAtLeast(0L),
        )
        if (playError == null || before?.play_error != null) return null
        return "Playback QoE: device=$deviceId item=${report.itemId} ended on a player error code=$playError recovery_tried=${recoveryTried == 1L} " +
            "position_ms=${errorPositionMs ?: 0L} direct_play=${report.directPlay} encoder=${encoder ?: "none"}"
    }

    /**
     * DEB-2205 (FR-8) — files [summary] on the play's row; when the play's first report has not arrived (the job stops with
     * the play, and a client posts its last report around then), it waits and [record] writes it. A play with a second stream
     * (a restream) merges the two.
     */
    fun attachEncoderSummary(deviceId: String, itemId: String, playKey: String, summary: EncoderSummary) {
        val rows = queries.encoderSummaryOf(deviceId, itemId, playKey).executeAsList()
        if (rows.isNotEmpty()) {
            val merged = rows.first().encoder_summary?.let { EncoderSummary.fromJson(it) }?.let { it + summary } ?: summary
            queries.setEncoderSummary(merged.toJson(), deviceId, itemId, playKey)
            return
        }
        val k = pendingKey(deviceId, itemId, playKey)
        while (true) {
            val old = pendingSummaries.value
            val next = (old + (k to (old[k]?.let { it + summary } ?: summary))).let { m -> if (m.size > 50) m.entries.drop(m.size - 50).associate { it.toPair() } else m }
            if (pendingSummaries.compareAndSet(old, next)) return
        }
    }

    private fun takePending(k: String): EncoderSummary? {
        while (true) {
            val old = pendingSummaries.value
            val hit = old[k] ?: return null
            if (pendingSummaries.compareAndSet(old, old - k)) return hit
        }
    }

    /** DEB-3187 (FR-7) — when (epoch seconds) this play's row was last written; null = no earlier report. Read before [record] rewrites it. */
    fun updatedAtOf(deviceId: String, itemId: String, playSessionId: String): Long? =
        queries.updatedAtOf(deviceId, itemId, playSessionId).executeAsOneOrNull()

    fun recentForDevice(deviceId: String, limit: Int = 10): List<QoeSummary> =
        queries.recentForDevice(deviceId, limit.toLong()).executeAsList().map { it.toSummary() }

    fun recent(limit: Int = 50): List<QoeSummary> =
        queries.recent(limit.toLong()).executeAsList().map { it.toSummary() }

    /** Diagnostic table, not a ledger — pruned so it can't grow unbounded (called on a periodic tick,
     *  see Main.kt). */
    fun pruneOld() {
        queries.deleteOlderThan(nowEpochSec() - QOE_RETENTION_DAYS * 86_400L)
    }
}

private val qoeJson = Json { ignoreUnknownKeys = true }
private val STALLS = ListSerializer(QoeStall.serializer())
private val WAITS = MapSerializer(String.serializer(), Int.serializer())

private fun Playback_qoe.toSummary() = QoeSummary(
    deviceId = device_id,
    jellyfinId = jellyfin_id,
    playSessionId = play_session_id,
    droppedFrames = dropped_frames.toInt(),
    // R381 (FR-R381-4) — a legacy row's rebuffer counts are never read.
    rebufferCount = if (per_item == 1L) rebuffer_count.toInt() else 0,
    rebufferMs = if (per_item == 1L) rebuffer_ms else 0L,
    bandwidthEstimateBps = bandwidth_estimate_bps,
    videoDecoder = video_decoder,
    audioDecoder = audio_decoder,
    directPlay = direct_play == 1L,
    linkKind = link_kind,
    linkMbps = link_mbps.toInt(),
    subtitleLoadErrors = subtitle_load_errors.toInt(),
    startFailureStatus = start_failure_status?.toInt(),
    videoOutputRecoveries = video_output_recoveries.toInt(),
    videoOutputRecoveryRung = video_output_recovery_rung.toInt(),
    videoOutputRecoveryMs = video_output_recovery_ms,
    backgroundReturns = background_returns.toInt(),
    restoredAfterRecreate = restored_after_recreate.toInt(),
    variantSwitchesDown = variant_switches_down.toInt(),
    variantSwitchesUp = variant_switches_up.toInt(),
    variantBandwidthBps = variant_bandwidth_bps,
    variantHeight = variant_height?.toInt(),
    bandwidthSamples = bandwidth_samples?.toInt(),
    firstFrameMs = first_frame_ms,
    updatedAt = updated_at,
    perItem = per_item == 1L,
    stalls = stalls_json?.let { runCatching { qoeJson.decodeFromString(STALLS, it) }.getOrNull() } ?: emptyList(),
    waits = waits_json?.let { runCatching { qoeJson.decodeFromString(WAITS, it) }.getOrNull() } ?: emptyMap(),
    sessionRebufferCount = session_rebuffer_count.toInt(),
    sessionRebufferMs = session_rebuffer_ms,
    legacyRebufferCount = if (per_item == 1L) 0 else rebuffer_count.toInt(),
    startVariantBps = start_variant_bps,
    encoder = encoder,
    encoderSummary = encoder_summary?.let { EncoderSummary.fromJson(it) },
    frozenCount = frozen_count.toInt(),
    frozenMs = frozen_ms,
    renderedFrames = rendered_frames,
    scrubTilesShown = scrub_tiles_shown.toInt(),
    scrubTilesMissing = scrub_tiles_missing.toInt(),
    scrubTileFailure = scrub_tile_failure,
    endedBy = ended_by,
    playError = play_error,
    playErrorRecoveryTried = play_error_recovery_tried?.let { it == 1L },
    playErrorPositionMs = play_error_position_ms,
    seeks = seeks.toInt(),
    seekToPictureMsSum = seek_to_picture_ms_sum,
    seekToPictureMsMax = seek_to_picture_ms_max,
)
