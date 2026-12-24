package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.castv2.CastDevice
import dev.jellystructure.ravilo.castv2.CastSession
import dev.jellystructure.ravilo.castv2.openCastTransport
import dev.jellystructure.shared.tv.SoundForTvMark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * DEB-8494 (FR-6) — [SoundLink] over `:ravilo-castv2` (R378's road): TLS to the speaker's port 8009, our receiver launched or joined, the
 * LOAD of FR-3's stream carrying the sound-for-a-TV mark. One link lasts a sitting: a re-start (a track change, the next episode) reuses it.
 */
internal class CastSoundLink(
    private val device: CastDevice,
    private val appId: String,
    private val scope: CoroutineScope,
) : SoundLink {
    @Volatile private var session: CastSession? = null
    @Volatile private var sink: ((String) -> Unit)? = null

    override suspend fun open(): Boolean {
        session?.takeIf { it.state.value == CastSession.State.JOINED }?.let { return true }
        session?.close("reopened")
        val s = runCatching { CastSession(openCastTransport(device.host, device.port), appId, scope) }.getOrNull() ?: return false
        s.syncSink = { text -> sink?.invoke(text) }
        s.start()
        // The engine bounds this call: a launch that is given up on closes its connection rather than leaving it to the heartbeat.
        val joined = try { s.launchOrJoin() } catch (e: CancellationException) { s.close("launch timed out"); throw e }
        if (!joined) { s.close("not launched"); return false }
        session = s
        return true
    }

    override fun load(url: String, startSec: Double, sessionId: String) {
        val media = buildJsonObject {
            put("contentId", url)
            put("contentType", "application/x-mpegURL")
            put("streamType", "BUFFERED")
        }
        val custom = Json.parseToJsonElement(SoundForTvMark.customData(sessionId, url)) as JsonObject
        session?.load(media, startSec, autoplay = true, customData = custom)
    }

    override fun sendSync(payload: () -> String) { session?.sendSync(payload) }

    override fun onSync(sink: ((String) -> Unit)?) { this.sink = sink }

    override fun lost(): LinkLoss? {
        val s = session ?: return null
        return if (s.state.value == CastSession.State.CLOSED) LinkLoss(s.closedReason ?: "closed", s.appGone) else null
    }

    override fun volumeLevel(): Double? = session?.receiver?.value?.volumeLevel
    override fun volumeMuted(): Boolean? = session?.receiver?.value?.muted
    override fun setVolume(level: Double) { session?.setVolume(level) }
    override fun setMuted(muted: Boolean) { session?.setMuted(muted) }

    override fun stopApp() { session?.stopApp() }
    override fun close() { session?.close("closed") }
}
