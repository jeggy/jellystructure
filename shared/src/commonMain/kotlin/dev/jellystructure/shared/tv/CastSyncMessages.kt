package dev.jellystructure.shared.tv

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * DEB-8494 (FR-4) — the sync channel between a Ravilo TV and the receiver playing its film's sound on a Cast speaker:
 * the shapes and their parsing, used by both ends (the sender in `:ravilo-castv2`'s callers, the receiver's JS glue).
 * The receiver's clock is `performance.now()` (ms) everywhere on this channel; the TV's own is whatever monotonic
 * clock it stamps `t1` with.
 */
const val CAST_SYNC_NAMESPACE = "urn:x-cast:dev.jellystructure.ravilo.sync"

/** The media element's state as the receiver reports it on a `pos`. */
enum class SyncState {
    PLAYING, PAUSED, BUFFERING, SEEKED, FINISHED;

    companion object {
        /** CAF's `getPlayerState()` text as a state of this channel; null for `IDLE` and anything else (nothing to report). */
        fun ofCaf(player: String?): SyncState? = when (player) {
            "PLAYING" -> PLAYING
            "PAUSED" -> PAUSED
            "BUFFERING" -> BUFFERING
            else -> null
        }

        /**
         * What CAF's `MEDIA_FINISHED` is on this channel: [FINISHED], except for `INTERRUPTED` — the finish of the media a new LOAD took
         * the player from, which arrives after the new LOAD armed the channel and is not the new stream's end (DEB-9284).
         * Compared as text: a reason this framework build lacks is `undefined`, and equal to none.
         */
        fun ofCafFinished(endedReason: String?): SyncState? = if (endedReason == "INTERRUPTED") null else FINISHED
    }
}

sealed interface SyncMessage {
    /** TV → receiver. */
    data class Ping(val seq: Int, val t1: Double) : SyncMessage
    /** Receiver → TV: [t2] the receiver's clock on arrival, [t3] on the answer's way out. */
    data class Pong(val seq: Int, val t1: Double, val t2: Double, val t3: Double) : SyncMessage
    /** Receiver → TV: the media element's `currentTime` ([pos], seconds) at receiver time [rx]. */
    data class Pos(val seq: Int, val pos: Double, val rx: Double, val state: SyncState) : SyncMessage
    /** TV → receiver commands. */
    data object Play : SyncMessage
    data object Pause : SyncMessage
    data class Seek(val pos: Double) : SyncMessage
    data object Stop : SyncMessage

    fun encode(): String = buildJsonObject {
        when (val m = this@SyncMessage) {
            is Ping -> { put("type", "ping"); put("seq", m.seq); put("t1", m.t1) }
            is Pong -> { put("type", "pong"); put("seq", m.seq); put("t1", m.t1); put("t2", m.t2); put("t3", m.t3) }
            is Pos -> { put("type", "pos"); put("seq", m.seq); put("pos", m.pos); put("rx", m.rx); put("state", m.state.name) }
            Play -> put("type", "play")
            Pause -> put("type", "pause")
            is Seek -> { put("type", "seek"); put("pos", m.pos) }
            Stop -> put("type", "stop")
        }
    }.toString()

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The message a frame carries, or null when it is not one: unknown type, a missing or non-numeric field (a `pos` without `rx`), not JSON. */
        fun parse(text: String): SyncMessage? {
            val o = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            fun d(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
            fun i(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            return when ((o["type"] as? JsonPrimitive)?.contentOrNull) {
                "ping" -> Ping(i("seq") ?: return null, d("t1") ?: return null)
                "pong" -> Pong(i("seq") ?: return null, d("t1") ?: return null, d("t2") ?: return null, d("t3") ?: return null)
                "pos" -> {
                    val state = (o["state"] as? JsonPrimitive)?.contentOrNull?.let { s -> SyncState.entries.firstOrNull { it.name == s } }
                    Pos(i("seq") ?: return null, d("pos") ?: return null, d("rx") ?: return null, state ?: return null)
                }
                "play" -> Play
                "pause" -> Pause
                "seek" -> Seek(d("pos") ?: return null)
                "stop" -> Stop
                else -> null
            }
        }
    }
}

/**
 * DEB-8494 (FR-4) — what a LOAD's `customData` carries to mark the stream as the sound of a film playing on a TV: the TV's
 * session id and the stream the speaker plays. A LOAD without it is not ours to treat; the receiver stays inert for it.
 */
object SoundForTvMark {
    const val KEY = "sound_for_tv"

    /** The `customData` object for a LOAD of [url] (FR-3's stream) for the TV's session [sessionId]. */
    fun customData(sessionId: String, url: String, contentType: String = "application/x-mpegURL"): String = buildJsonObject {
        put(KEY, buildJsonObject { put("session_id", sessionId); put("url", url); put("content_type", contentType) })
    }.toString()

    data class Mark(val sessionId: String, val url: String, val contentType: String)

    /** The mark in a `customData` JSON text, or null when it carries none (or an unusable one: no session id, no url). */
    fun parse(customData: String?): Mark? {
        val o = runCatching { Json.parseToJsonElement(customData ?: return null) as? JsonObject }.getOrNull() ?: return null
        val m = o[KEY] as? JsonObject ?: return null
        fun s(k: String) = (m[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotEmpty() }
        return Mark(s("session_id") ?: return null, s("url") ?: return null, s("content_type") ?: "application/x-mpegURL")
    }

    /**
     * The mark of a LOAD, wherever the sender put it: the media's `customData` (what every other sender of ours uses) or the LOAD
     * request's own (where `:ravilo-castv2`'s `castLoadBody` puts the one a TV sends, DEB-9678). The media's wins when both carry one.
     */
    fun parseLoad(mediaCustomData: String?, requestCustomData: String?): Mark? = parse(mediaCustomData) ?: parse(requestCustomData)
}
