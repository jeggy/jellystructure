package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.auth.JellyfinDeviceIdentity
import dev.jellystructure.config.ConfigStore
import dev.jellystructure.model.fileDurationMs
import dev.jellystructure.auth.JellyfinItemDetail
import dev.jellystructure.auth.TokenCheck
import dev.jellystructure.auth.TokenCheckResult
import dev.jellystructure.log.Logger
import dev.jellystructure.media.MediaStore
import dev.jellystructure.media.visibleTo
import dev.jellystructure.shared.tv.AudioTrack
import dev.jellystructure.shared.tv.CardPlayState
import dev.jellystructure.shared.tv.ClientCapabilities
import dev.jellystructure.shared.tv.PlaybackQoeReport
import dev.jellystructure.shared.tv.isDeliveryStall
import dev.jellystructure.shared.tv.playbackFinished
import dev.jellystructure.shared.tv.ScrubPreviews
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.SubTrack
import dev.jellystructure.auth.withJellyfinToken
import dev.jellystructure.auth.withChannelLimit
import dev.jellystructure.auth.channelLimit
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import platform.posix.CLOCK_REALTIME
import platform.posix.clock_gettime
import platform.posix.timespec

/** DEB-5364 — a restream's negotiation waits this long for the folds of the device's earlier QoE posts. */
private const val FOLD_WAIT_MS = 2_000L
private const val TICKET_TTL_MS = 4 * 60 * 60 * 1000L // 4 hours
// R381 (FR-R381-7, dev review item 8) — a prepared next item is valid for at most five minutes.
private const val PREPARED_TTL_MS = 5 * 60 * 1000L
// 309 (FR-309-6) — a prewarm's stream id lives as long as a ticket (its job idles out after 60 s with no request).
private const val PREWARM_TTL_MS = 4 * 60 * 60 * 1000L

// Cache token validity so we don't make a live Jellyfin round-trip on every API request.
// Key = jellyfinUserToken; value = expiry timestamp (ms). On cache hit tvToken() returns instantly.
private val tokenValidUntil = HashMap<String, Long>()
private val tokenCacheMutex = Mutex()
private const val TOKEN_VALID_TTL_MS = 5 * 60_000L // 5 minutes

// Phase 110 (FR E) — a rejected token used to be dropped from the cache entirely, so the very next TV
// request re-triggered the slow isTokenValid() round-trip unconditionally — every request, forever,
// for every device sharing that dead token. Negative-cache it instead, and log the rejection once per
// transition (not once per request).
private val tokenInvalidUntil = HashMap<String, Long>()
private val tokenRejectionLogged = HashSet<String>()
private const val TOKEN_NEGATIVE_TTL_MS = 10 * 60_000L // ~10 minutes, per spec FR E.1
// Phase 205 (FR-205-4) — checkToken's own client is configured requestTimeoutMillis = 120_000; on a
// cache miss (every 5 min per token) that is not a timeout, it is the absence of one. A wedged Jellyfin
// could otherwise hold a TV request for two minutes with nothing in between to stop it.
internal const val TOKEN_CHECK_TIMEOUT_MS = 5_000L
// Phase 300 (FR-300-10) — when a token was last forgotten or rejected, as a ticket from [tokenTicket] taken under
// [tokenCacheMutex]. A probe takes a ticket at its cache miss; its VALID verdict is stored only if no event for that
// token carries a later one. The timestamp is only for pruning: no probe outlives two bounded checks and FR-194-5's
// pause, so an event older than that (plus a second's slack) can no longer be racing anything.
private var tokenTicket = 0L
private val tokenEventTicket = HashMap<String, Pair<Long, Long>>() // token -> (ticket, atMs)
private const val TOKEN_EVENT_RETAIN_MS = 2 * TOKEN_CHECK_TIMEOUT_MS + 500L + 1_000L
private const val TICKS_PER_MS = 10_000L

/** 308 — query keys a logged stream URL never shows (credentials and Jellyfin's cache tag), compared by name. */
private val LOG_REDACTED_QUERY_KEYS = setOf("api_key", "apikey", "tag")

// R142: bound the played write-through fan-out (a series mark-all can be dozens of episode calls).
// Kotlin/Native CIO select() crashes on FD ≥ 1024, so every fan-out MUST be Semaphore-capped.
private val playedGate = Semaphore(4)

// Phase 110 (FR B.2) — stop watchdog: a playback the client hasn't heartbeated (progress report, ~every
// 10s) in STOP_WATCHDOG_MS is force-stopped server-side, so an app kill / network drop / HDMI-off
// doesn't leave "Now Playing" lingering in the Jellyfin dashboard until its own 5-minute timeout.
//
// Bug fix: this used to be keyed by deviceId alone ("one active playback per device"), but the Jellyfin
// play-session id is per ITEM (see playSessionIdFor), so a device can legitimately hold more than one
// Jellyfin session at a time — which is exactly what a leaking client produced. Starting episode 2 then
// overwrote episode 1's entry, leaving episode 1's Jellyfin session untracked and therefore unreapable
// by the watchdog (a phantom "Now Playing" forever), and a late stop for episode 1 wiped the tracking
// for the episode actually playing. Keyed by (deviceId, jellyfinId) the watchdog reaps every stale
// session, not just the last one.
internal data class PlaybackKey(val deviceId: String, val jellyfinId: String)

/** See [PlaybackTracker.started]'s doc. [superseded] is the full still-active earlier entry for the
 *  same key, if any, so the caller can run it through the same complete teardown (stop report + encode
 *  release) as any other exit path, not just release its encode. */
internal data class StartResult(
    val stopAlreadyArrived: Boolean,
    val superseded: TrackedPlayback?,
    /** Phase 312 — the position the viewer's own early stop carried (when [stopAlreadyArrived]), so the abandoned
     *  start re-sends THAT stop, never one at its own start position (which is 0 for a play from the beginning). */
    val stoppedAtMs: Long? = null,
)

internal class TrackedPlayback(
    val device: DeviceData,
    val jellyfinId: String,
    val positionMs: Long,
    val heartbeatMs: Long,
    // Phase 180 — Jellyfin's OWN play-session id (JellyfinPlaybackInfoResponse.playSessionId), the one
    // its transcode manager actually keys an active encode on. Distinct from playSessionIdFor()'s
    // deterministic bookkeeping id used for /Sessions/Playing* — see stopActiveEncoding's doc. Null when
    // PlaybackInfo was unavailable and startPlayback fell back to a plain direct-play URL (no encode to
    // ever release).
    val jellyfinPlaySessionId: String? = null,
    /** 286 (FR-286-8) — the ticket was a direct play: for a cast receiver, not a session against the ceiling. */
    val directPlay: Boolean = false,
    /** R372 (FR-R372-12) — when this entry began, so the socket test can wait the same [STOP_WATCHDOG_MS] the
     *  heartbeat test does: a play whose events socket is not up yet is not yet evidence of a dead place. */
    val startedMs: Long = heartbeatMs,
    /** R372 (FR-R372-12) — this entry was created by a progress report rather than by a start (a report ahead of its
     *  start, a session re-tracked after a restart, or one the watchdog reaped that its place reported again). A
     *  report is proof the place is playing, so such an entry is judged by heartbeat alone from then on: a flapping
     *  socket must not reap a place that is still reporting. */
    val fromReport: Boolean = false,
    /** DEB-3036 (trouble-never-reaches-the-viewer FR-1) — when the place last REPORTED progress; null for an entry no
     *  report has reached yet ([heartbeatMs] starts at the start, which proves nothing about the place). A report in
     *  the last [FRESH_REPORT_MS] is proof the place is playing, so the socket test never reaps it, on any tick. */
    val reportedMs: Long? = null,
) {
    /** 306 (FR-306-1) — a progress report moves the position and the heartbeat time and nothing else, so every
     *  field the start recorded (and any field added later — add it here too) survives the first report. */
    fun withProgress(positionMs: Long, heartbeatMs: Long) =
        TrackedPlayback(device, jellyfinId, positionMs, heartbeatMs, jellyfinPlaySessionId, directPlay, startedMs, fromReport, reportedMs = heartbeatMs)
}

private val repairJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

private const val STOP_WATCHDOG_MS = 90_000L

/** DEB-3036 (FR-1) — how long a replaced stream waits for the new stream's first segment before it is released anyway. */
internal const val SUPERSEDE_RELEASE_MS = 60_000L

/** DEB-3036 (FR-1) — a progress report this recent keeps the socket test from reaping a place, abrupt close or not. */
internal const val FRESH_REPORT_MS = 30_000L

/** R372 (FR-R372-11, amended 2026-10-30, DEB-3036) — how long an abruptly ended events socket must stay gone before the place
 *  reads as gone: a Caddy reload's 1001 looks like a tab's, and the longest reload gap on record is 9.9 s. */
internal const val SOCKET_GONE_MS = 15_000L

/** Phase 312 (FR-312-1) — the `reason` the stop watchdog's own force-stop carries. */
internal const val STOP_REASON_WATCHDOG = "watchdog"

// Phase 312 (FR-312-3) — how long after our stop's user-data write the backend reads it back, and how far the place
// Jellyfin holds may differ from ours before it writes it again.
private const val READ_BACK_DELAY_MS = 3_000L
private const val READ_BACK_TOLERANCE_MS = 2_000L

// R343 (dev review item 3) — how long a stop waits for a running Start over clear before it queues its own write.
private const val START_OVER_CLEAR_WAIT_MS = 15_000L

// A stopped playback stays "stopped" for this long so a progress tick that was already in flight when
// the stop landed can't resurrect the session. Comfortably longer than the client's 10s tick.
private const val STOP_GRACE_MS = 60_000L

// Phase 180 (FR-180-3) — a stop that arrives for a key startPlayback hasn't reached started() for yet is
// held this long, not discarded as "unknown". Bounded well past the ~15s worst-case client retry backoff
// (PlayerStore.startSession: 1+2+4+8s between 5 attempts) so a late-succeeding retry still finds its
// abandonment recorded, but well short of STOP_WATCHDOG_MS — this is bridging one in-flight request pair,
// not covering a dead client.
private const val PENDING_STOP_TTL_MS = 30_000L

/**
 * DEB-4541 (found on DEB-8639) — a stop that reached the server this long before a start's own request did is the *previous* play's
 * (its failed start's trailing stop), not the viewer leaving during this negotiation (FR-180-3). Wide enough for a stop and a start
 * posted together to arrive in either order.
 */
private const val PENDING_STOP_REORDER_SLACK_MS = 5_000L

/**
 * The in-memory register of what is playing where, backing the Phase 110 (FR B.2) stop watchdog and the
 * Phase 111 (FR B.1) "now playing" device list. Extracted from loose top-level HashMaps so the exact
 * bugs below are unit-testable (see PlaybackTrackerTest); [clock] is injectable for the same reason.
 *
 * Bug fix: the maps used to be mutated from concurrent request coroutines with no synchronisation at
 * all, unlike tokenCacheMutex right above — a concurrent HashMap rehash is a data race and a crash risk
 * on Kotlin/Native. Every mutation now happens under [mutex].
 */
internal class PlaybackTracker(private val clock: () -> Long = ::nowMs) {
    private val mutex = Mutex()
    private val active = HashMap<PlaybackKey, TrackedPlayback>()
    private val stoppedUntilMs = HashMap<PlaybackKey, Long>()

    // Phase 180 (FR-180-3) — key -> when the stop was requested. Present only while a stop has arrived
    // for a key that startPlayback hasn't called started() for yet (the abandon-during-negotiation race
    // R218 introduces real traffic for). Pruned by TTL alongside stoppedUntilMs in tracked().
    private val pendingStops = HashMap<PlaybackKey, Long>()
    private val pendingStopPositions = HashMap<PlaybackKey, Long>()

    // R372 (FR-R372-12) — key -> when the stop watchdog force-stopped it. [stoppedUntilMs]'s grace exists to stop an
    // in-flight tick resurrecting the viewer's OWN stop; a watchdog stop is the server's guess that the place is gone,
    // and a progress report after it is proof that guess was wrong, so such a report resurrects the entry at once
    // (FR-R372-12's "brings that session back online and back under tracking") instead of being swallowed for a
    // minute and then re-creating an entry the next tick reaps. Pruned with the grace window in [tracked].
    private val reapedAtMs = HashMap<PlaybackKey, Long>()

    // DEB-3036 (FR-1) — the play-session id of an entry the watchdog reaped, kept beside [reapedAtMs] so a report that
    // brings the play back under tracking carries it: the stream is spared by a reap, and the viewer's own stop later
    // still has to be able to release it.
    private val reapedPlaySessions = HashMap<PlaybackKey, String>()

    // Non-suspend readers (nowPlaying, called from route handlers) can't take the mutex, so they read an
    // immutable snapshot republished on every mutation instead of iterating the live map.
    @Volatile
    private var snapshot: Map<PlaybackKey, TrackedPlayback> = emptyMap()

    // Phase 178 §FR-178-1 — when each key was last seen playing (started/heartbeated) OR stopped, kept
    // (not removed) for PLAYBACK_DEFER_GRACE_MS so [anyActive] bridges a between-episode gap or a brief
    // pause without immediately unleashing a deferred background job the next episode then has to fight.
    // A distinct grace window from stoppedUntilMs above — that one guards a race (a late in-flight
    // progress tick resurrecting an already-stopped session) and is tuned for that, not for this.
    private val lastSeen = HashMap<PlaybackKey, Pair<DeviceData, Long>>()
    @Volatile
    private var lastSeenSnapshot: Map<PlaybackKey, Pair<DeviceData, Long>> = emptyMap()

    /**
     * DEB-6454 (FR-279-13) — a start for [jellyfinId] would join a play this device already has live: [started] ran for it and
     * no [stopped] came since. An entry a progress report created is not one: no start of ours stands behind it.
     */
    suspend fun hasLiveStart(device: DeviceData, jellyfinId: String): Boolean = mutex.withLock {
        active[PlaybackKey(device.deviceId, jellyfinId)]?.let { !it.fromReport } ?: false
    }

    /**
     * Phase 180 — [jellyfinPlaySessionId] is Jellyfin's own play-session id for this start (carried
     * through to [stopped] so a later teardown can release the right encode). Returns a [StartResult]:
     * [StartResult.stopAlreadyArrived] is true when a stop for this exact key was already recorded by
     * [stopped] before this start finished negotiating (FR-180-3) — the caller must tear the session it
     * just minted down immediately, since the viewer already left. [StartResult.supersededPlaySessionId]
     * carries a still-active EARLIER session's own play-session id when one existed for this exact key
     * (FR-180-1's "a new session for the same device superseding an older one") — the caller must
     * release that one too, since a second start for the same key without an intervening stop otherwise
     * leaks the first session's encode forever.
     */
    /** This tracker's clock, for a caller that stamps a request before it negotiates ([started]'s `requestedAtMs`). */
    fun currentMs(): Long = clock()

    suspend fun started(
        device: DeviceData,
        jellyfinId: String,
        positionMs: Long,
        jellyfinPlaySessionId: String? = null,
        directPlay: Boolean = false,
        /**
         * DEB-4541 — when this start's request arrived ([currentMs]). A pending stop older than that (less [PENDING_STOP_REORDER_SLACK_MS])
         * is an earlier play's: it is dropped and the start goes on. Null = any pending stop counts, as before.
         */
        requestedAtMs: Long? = null,
    ): StartResult {
        val key = PlaybackKey(device.deviceId, jellyfinId)
        return mutex.withLock {
            stoppedUntilMs.remove(key)  // an explicit new start ends the post-stop grace window
            val stopAt = pendingStops.remove(key)
            val stopAlreadyArrived = stopAt != null && (requestedAtMs == null || stopAt >= requestedAtMs - PENDING_STOP_REORDER_SLACK_MS)
            val stoppedAt = pendingStopPositions.remove(key)
            val superseded = active[key]
            reapedAtMs.remove(key)      // R372 (FR-R372-12) — an explicit new start is not a reaped play reporting back
            reapedPlaySessions.remove(key)
            active[key] = TrackedPlayback(device, jellyfinId, positionMs, clock(), jellyfinPlaySessionId, directPlay, startedMs = clock())
            lastSeen[key] = device to clock()
            publish()
            StartResult(stopAlreadyArrived, superseded, stoppedAt.takeIf { stopAlreadyArrived })
        }
    }

    /**
     * Records a heartbeat. Returns false when this is a late tick for a playback that already reported a
     * stop — bug fix: such a tick used to re-register the playback AND get pushed to Jellyfin,
     * resurrecting a finished session and overwriting the final resume position we had just written.
     */
    /**
     * Phase 180 bug fix — found live 2026-08-29: this used to construct a fresh [TrackedPlayback] with
     * [TrackedPlayback.jellyfinPlaySessionId] defaulting to null, silently wiping out whatever [started]
     * had recorded. Every real session's first progress heartbeat (~10s in, see PlayerStore's poll
     * interval) erased the id [stopped] needs to release the encode — confirmed live: a real NVENC
     * transcode survived 40+ seconds after an explicit stop because this was the only path in the whole
     * request lifecycle that touched the tracked entry between [started] and [stopped], and it dropped
     * the one field FR-180-2 exists for. A trivial test that stops immediately after starting (no
     * heartbeat in between) never hit this — which is exactly why it looked like it worked at first.
     */
    suspend fun heartbeat(device: DeviceData, jellyfinId: String, positionMs: Long): Boolean {
        val key = PlaybackKey(device.deviceId, jellyfinId)
        return mutex.withLock {
            // R372 (FR-R372-12) — a report for a play the WATCHDOG stopped comes back under tracking at once: see
            // [reapedAtMs]. A report for the viewer's own stop is still swallowed by the grace window.
            val reaped = reapedAtMs.remove(key) != null
            if (!reaped && (stoppedUntilMs[key] ?: 0L) > clock()) {
                false
            } else {
                if (reaped) stoppedUntilMs.remove(key)
                // 306 — keep what the start recorded (directPlay, the play-session id); no entry (restart, or a
                // report ahead of its start) stays conservative: directPlay = false counts against the ceiling.
                // R372 (FR-R372-12) — and such an entry carries fromReport: its existence is owed to a live report,
                // so the socket test never reaps it (a flapping socket used to reap a reporting place every tick).
                active[key] = active[key]?.withProgress(positionMs, clock())
                    ?: TrackedPlayback(device, jellyfinId, positionMs, clock(), reapedPlaySessions.remove(key), startedMs = clock(), fromReport = true, reportedMs = clock())
                lastSeen[key] = device to clock()
                publish()
                true
            }
        }
    }

    /**
     * Bug fix: the entry used to be removed by deviceId regardless of which item stopped, so a late stop
     * for episode 1 dropped the tracking for the episode actually playing.
     *
     * Phase 180 — returns the removed entry's `jellyfinPlaySessionId` (null if there was nothing active
     * for this key, or the active entry never got one) so the caller can release the right encode. When
     * nothing was active, records a [pendingStops] entry instead (FR-180-3) — a stop for a key that
     * hasn't reached [started] yet is a real race ([R218]'s abandon-during-negotiation case), not proof
     * there was nothing to stop.
     */
    suspend fun stopped(device: DeviceData, jellyfinId: String, positionMs: Long? = null,
                        /** R372 (FR-R372-12) — this stop is the watchdog's, not the viewer's: see [reapedAtMs]. */
                        reaped: Boolean = false): String? {
        val key = PlaybackKey(device.deviceId, jellyfinId)
        return mutex.withLock {
            val existing = active.remove(key)
            stoppedUntilMs[key] = clock() + STOP_GRACE_MS
            if (reaped) {
                reapedAtMs[key] = clock()
                existing?.jellyfinPlaySessionId?.let { reapedPlaySessions[key] = it }
            } else { reapedAtMs.remove(key); reapedPlaySessions.remove(key) }
            lastSeen[key] = device to clock()  // Phase 178 — keeps this stop visible to anyActive()'s grace window
            if (existing == null) { pendingStops[key] = clock(); positionMs?.let { pendingStopPositions[key] = it } }
            publish()
            existing?.jellyfinPlaySessionId
        }
    }

    // DEB-2205 (FR-7) — key -> when this client's own last stop of the item finished landing. Memory only: after a
    // restart nothing is known, and a start then keeps the client's own position (today's behaviour).
    private val lastStopLandedMs = HashMap<PlaybackKey, Long>()

    /** DEB-2205 (FR-7) — called once a stop's write to Jellyfin has returned; Jellyfin's own date for that write is
     *  at or before this instant. Bounded: entries older than a day go when the map passes 256. */
    suspend fun stopLanded(device: DeviceData, jellyfinId: String) = mutex.withLock {
        val now = clock()
        if (lastStopLandedMs.size > 256) lastStopLandedMs.entries.removeAll { now - it.value > 24 * 60 * 60 * 1000L }
        lastStopLandedMs[PlaybackKey(device.deviceId, jellyfinId)] = now
    }

    /** DEB-2205 (FR-7) — the instant this device's last stop of [jellyfinId] landed, or null when none is known. */
    suspend fun lastStopLandedAt(device: DeviceData, jellyfinId: String): Long? = mutex.withLock {
        lastStopLandedMs[PlaybackKey(device.deviceId, jellyfinId)]
    }

    /** Everything currently tracked, snapshotted so callers can suspend while walking it. Also prunes
     *  expired post-stop grace entries — the watchdog tick is the natural janitor. */
    suspend fun tracked(): List<TrackedPlayback> = mutex.withLock {
        val now = clock()
        stoppedUntilMs.entries.removeAll { it.value <= now }
        reapedAtMs.entries.removeAll { (_, at) -> now - at > STOP_GRACE_MS }   // R372 — a place that never reported back
        reapedPlaySessions.keys.retainAll(reapedAtMs.keys)
        pendingStops.entries.removeAll { (_, requestedAt) -> now - requestedAt > PENDING_STOP_TTL_MS }
        pendingStopPositions.keys.retainAll(pendingStops.keys)
        lastSeen.entries.removeAll { (_, v) -> now - v.second > PLAYBACK_DEFER_GRACE_MS }
        active.values.toList()
    }

    /** Phase 178 §FR-178-1 — true while any device is actively playing, or was within the last
     *  [PLAYBACK_DEFER_GRACE_MS] (bridges a between-episode auto-advance gap or a brief pause so a
     *  deferred background job doesn't immediately unleash a burst the next episode then has to fight).
     *  Non-suspend — reads the same published snapshots [nowPlaying] does, so it's cheap to poll from
     *  anywhere (the pipeline step loop, the segments-lane worker, the `GET /api/playback/active` route). */
    fun anyActive(): Boolean {
        if (snapshot.isNotEmpty()) return true
        val now = clock()
        return lastSeenSnapshot.values.any { (_, ts) -> now - ts <= PLAYBACK_DEFER_GRACE_MS }
    }

    /** The display names of every device [anyActive] currently covers (active + within grace) — for a
     *  "Paused — TV is watching {name}" UI (FR-178-4) without a second device-store lookup. */
    fun activeDevices(): List<String> = activeDeviceObjects().map { it.displayName.ifBlank { it.deviceId } }

    /** Phase 236 (FR-236-9) — the ceiling and the cast status card need to filter by [DeviceData.kind],
     *  which a display-name string throws away; everything else keeps calling [activeDevices]. */
    fun activeDeviceObjects(): List<DeviceData> {
        val now = clock()
        val active = snapshot.values.map { it.device }
        val grace = lastSeenSnapshot.values.filter { (_, ts) -> now - ts <= PLAYBACK_DEFER_GRACE_MS }.map { it.first }
        return (active + grace).distinctBy { it.deviceId }
    }

    /** DEB-8494 (FR-3) — Jellyfin's play-session id of [deviceId]'s live play of [jellyfinId], when it holds one. */
    fun playSessionOf(deviceId: String, jellyfinId: String): String? = snapshot[PlaybackKey(deviceId, jellyfinId)]?.jellyfinPlaySessionId

    /** 286 (FR-286-8) — the devices whose every active playback is a direct play (nothing converting for them). */
    fun activeDirectDeviceIds(): Set<String> {
        val byDevice = snapshot.values.groupBy { it.device.deviceId }
        return byDevice.filterValues { list -> list.all { it.directPlay } }.keys
    }

    /** Has [playback] gone [STOP_WATCHDOG_MS] without a heartbeat (app kill / network drop / HDMI-off)? */
    fun isHeartbeatStale(playback: TrackedPlayback): Boolean =
        clock() - playback.heartbeatMs > STOP_WATCHDOG_MS

    /**
     * R372 (FR-R372-12) — is the socket test held for [playback]? Two cases, both measured on prod on 2026-10-12:
     *  - a play younger than [STOP_WATCHDOG_MS]: its events socket may not be up yet (the socket test used to wait
     *    for nothing, and one row was force-stopped 1.2 s after it started);
     *  - [TrackedPlayback.fromReport]: a progress report put this entry here, which is proof the place is playing,
     *    so only the heartbeat may end it (a flapping socket logged 112 reaps in one evening).
     * Either way the heartbeat test still reaps a place that falls silent, 90 s after its last report.
     */
    fun inSocketGrace(playback: TrackedPlayback): Boolean =
        playback.fromReport || clock() - playback.startedMs <= STOP_WATCHDOG_MS

    /** R372 (FR-R372-12) — the watchdog's whole per-entry test, in one place so [PlaybackService.stopWatchdogTick]
     *  and PlaybackWatchdogTest judge by the same rule. [socketOpen] is the caller's own socket lookup (it suspends,
     *  and is worth skipping for a kind that holds no socket — see [needsEventsSocket]).
     *
     *  R372 (FR-R372-11) — [socketEndedAbruptly] is this play's own events socket having *ended abruptly*
     *  ([EventsCloseCause.isAbrupt]) after the play began ([abruptEndCounts]), which is evidence the place itself is gone
     *  rather than a guess from silence. It therefore goes past [inSocketGrace]'s two holds: a browser tab closed two
     *  seconds into a film is gone, and so is one whose entry a progress report happened to create. Nothing else
     *  overrides the grace — a clean R293 `background` close never reaches here as abrupt, so a minimised desktop keeps
     *  its film.
     *
     *  DEB-3036 (FR-1) — except a report in the last [FRESH_REPORT_MS]: a place that spoke that recently is playing,
     *  whatever its socket did, so the abrupt path does not override THAT hold either. (The 15 s the socket must stay
     *  gone is the caller's — [PlaybackService.stopWatchdogTick]'s `isDeviceConnected` answers true inside it. The close
     *  schedules one read at that mark and a periodic tick reads every 30 s, so a place that was reporting is read as
     *  gone at the first tick 15 s after the close and 30 s after its last report: 20 to 60 s after the close.) */
    fun shouldReap(playback: TrackedPlayback, socketOpen: Boolean, reconnecting: Boolean,
                   socketEndedAbruptly: Boolean = false): Boolean =
        shouldForceStop(isHeartbeatStale(playback), needsEventsSocket(playback.device), socketOpen, reconnecting,
            socketGrace = hasFreshReport(playback) || (!socketEndedAbruptly && inSocketGrace(playback)))

    /** DEB-3137 (FR-R372-11, amended 2026-10-31) — does a socket that ended abruptly at [endedAtMs] count against [playback]?
     *  Only if it ended at or after the play began: the start grace is for a socket that is not up yet, and an end before
     *  the play says nothing about it. A report that revives a reaped play begins a new entry, so the old end cannot reap it. */
    fun abruptEndCounts(playback: TrackedPlayback, endedAtMs: Long?): Boolean = endedAtMs != null && endedAtMs >= playback.startedMs

    /** DEB-3036 (FR-1) — has the place itself reported progress within [FRESH_REPORT_MS]? */
    fun hasFreshReport(playback: TrackedPlayback): Boolean =
        playback.reportedMs?.let { clock() - it <= FRESH_REPORT_MS } == true

    companion object {
        /** 218 amendment (FR-218-11), extended by Phase 236 (FR-236-8) — which devices the watchdog may
         *  judge by their TV-events socket. A Ravilo TV or phone holds that socket for as long as the app
         *  is open, so "socket gone" means "app gone". A Chromecast receiver never opens one — it is a
         *  receiver page, driven by the phone over the Cast channel — so for it the socket test read as
         *  "disconnected" 11 s into every cast, the playback was force-stopped, Jellyfin was told so (an
         *  empty Now Playing card while the TV kept playing), and every later progress report was
         *  ignored. FR-236-8 extends the same reasoning to a Tizen/webOS screen: it is driven entirely by
         *  the backend's own push, not by holding this socket open, so the events socket closing must not
         *  end its play either. Both kinds are judged by heartbeat alone (reported every 10 s, well
         *  inside [STOP_WATCHDOG_MS]) — checked via [DeviceData.kind], not `platform` (kind is the field
         *  47.sqm's migration and every enrolment path since keep authoritative; a receiver's own
         *  X-Ravilo-Platform report was never guaranteed to be this exact string). */
        fun needsEventsSocket(device: DeviceData): Boolean = device.kind !in NO_SOCKET_KINDS
        private val NO_SOCKET_KINDS = setOf("cast", "screen")
    }

    /** With per-item keying a device can briefly hold several entries (an overlapping stop/start), so
     *  report the most recently heartbeated one — that is the one actually on screen. */
    fun nowPlaying(deviceId: String): String? =
        snapshot.values
            .filter { it.device.deviceId == deviceId }
            .maxByOrNull { it.heartbeatMs }
            ?.jellyfinId

    /** Must be called while holding [mutex]. */
    private fun publish() {
        snapshot = active.toMap()
        lastSeenSnapshot = lastSeen.toMap()
    }
}

// Phase 178 §FR-178-1 — 120s: long enough to bridge a between-episode auto-advance gap or a brief pause,
// short enough that an evening of viewing doesn't starve deferred background work indefinitely.
private const val PLAYBACK_DEFER_GRACE_MS = 120_000L

internal val playbackTracker = PlaybackTracker()

/** Phase 111 (FR B.1) — the Jellyfin item id this device is actively playing, or null. Used by the
 *  remote-control device list; reads the same tracking the stop watchdog does, no separate state. */
fun nowPlayingItem(deviceId: String): String? = playbackTracker.nowPlaying(deviceId)

/** Phase 178 §FR-178-1 — is any device actively playing right now (or within its grace window)? The one
 *  signal every deferral check (pipeline steps, the segments-lane worker, `GET /api/playback/active`)
 *  consults — see [PlaybackTracker.anyActive]'s doc. */
fun isPlaybackActive(): Boolean = playbackTracker.anyActive() || LiveViewing.anyActive()

/** The display names behind [isPlaybackActive] — for naming the device in a "Paused — TV is watching"
 *  UI state (FR-178-4). */
fun activePlaybackDeviceNames(): List<String> = (playbackTracker.activeDevices() + LiveViewing.names()).distinct()

/**
 * DEB-2627 (FR-5) — what [isPlaybackActive] asks besides the film tracker: whether a device holds a live stream open. Set
 * once at start-up to [LiveTvService]'s own table; a live viewer defers background work as a film does, and no longer
 * than they are watching (a stop or the watchdog removes the stream).
 */
internal object LiveViewing {
    internal var anyActive: () -> Boolean = { false }
    internal var names: () -> List<String> = { emptyList() }
}

/** Phase 236 (FR-236-9) — same live set as [activePlaybackDeviceNames], as full [DeviceData] so a
 *  [kind]-based filter (the cast ceiling, the cast status card) doesn't have to guess from a name. */
fun activePlaybackDevices(): List<DeviceData> = playbackTracker.activeDeviceObjects()

private fun playSessionIdFor(device: DeviceData, jellyfinId: String): String = "${device.deviceId}-$jellyfinId"

/** DEB-2205 (FR-6) — an [EncoderSubtitle.sourceUrl] that names one of OUR extracted tracks: `js-sub:<jellyfinId>:<containerIndex>`. */
internal const val LOCAL_SUBTITLE_SCHEME = "js-sub:"

/**
 * DEB-2205 (FR-8) — the key of one PLAY's QoE row: the play's own `playback_session` id and the time its start was served.
 * [playSessionIdFor] is the device-and-item pair, so a retry (or a re-watch of the same title) wrote over the row of the
 * play before it: the 2026-10-22 play that never passed 0:02 left no evidence because a retry one second later replaced
 * it. A start that joins the live session keeps that session's id, so the start time is part of the key; a start with no
 * session (tests, or a viewer who left during the negotiation) falls back to [fallback].
 */
internal fun qoePlayKey(sessionId: String?, fallback: String, startedAtMs: Long): String = "${sessionId ?: fallback}@$startedAtMs"

/** Security fix (2026-08-02 review, finding H2) — thrown by [PlaybackService.startPlayback] /
 *  [PlaybackService.restream] instead of falling back to (and leaking) the server admin token when a
 *  device's paired Jellyfin token has gone stale. Routes catch this and respond with a clear
 *  re-authentication error instead of a raw 500. */
class JellyfinReauthRequiredException(message: String) : Exception(message)

/** Security fix (2026-08-02 review, finding M4) — thrown when a device tries to act on an item its
 *  own library-allowlist / AllowedTags-BlockedTags policy hides. Routes catch this and respond 403. */
class PlaybackForbiddenException(message: String) : Exception(message)

class PlaybackService(
    private val mediaStore: MediaStore,
    private val jellyfinClient: JellyfinClient,
    private val configStore: ConfigStore,
    private val playbackQoeStore: PlaybackQoeStore,
    // Phase 185 (FR-185-4) — written from stopPlayback only, on a real client-reported startupMs.
    private val playbackStartSampleStore: PlaybackStartSampleStore,
    // Phase 185 (FR-185-1) — persists the decode ceiling reported on every negotiation.
    private val raviloDeviceService: RaviloDeviceService,
    // Phase 218 (FR-218-8) — the concurrent-cast ceiling; null in tests that never cast.
    private val castService: CastService? = null,
    // Phase 219 (FR-219-2) — when given a scope, progress/stop writes are queued on a PlaybackWriter
    // running there and retried until Jellyfin acks; null (tests) keeps the direct inline path.
    writerScope: kotlinx.coroutines.CoroutineScope? = null,
    // Phase 310 (owner decision 2) — queued STOPs kept in SQLite until Jellyfin has them; null in tests.
    playbackOutbox: PlaybackOutbox? = null,
    // 309 (FR-309-1) — what each device has shown it can take; null in tests that never look at it.
    private val streamRecords: StreamRecordStore? = null,
    /** DEB-3100 (trouble-never-reaches-the-viewer FR-2) — where our own streams' plans are kept, so a restart does not end a play. */
    private val streamPlans: StreamPlanStore? = null,
    /** DEB-9814 (DEB-8494 FR-17) — what viewers' settled Audio delay fine-tunes have taught; null in tests that never look at it. */
    val soundDelayVotes: SoundDelayVotes? = null,
    /** DEB-10765 (DEB-10754 FR-4) — the owner's labels for same-language audio tracks; null in tests that never look at them. */
    private val audioEditions: dev.jellystructure.media.AudioEditionStore? = null,
) {
    private val writer: PlaybackWriter? = writerScope?.let { PlaybackWriter(it, JellyfinSink(), outbox = playbackOutbox) }

    /** R343 — where Start over's clear and R347's tick run without holding a request (null in tests: inline). */
    private val backgroundScope: kotlinx.coroutines.CoroutineScope? = writerScope

    /** R347 (FR-R347-2) — the detail payloads' own intro/credits lookup ([DetailService.segmentsFor]), so the
     *  stop judges "finished" by the same credits marker the player's next-up card fires at. Null in tests. */
    var segmentsFor: ((itemId: String, episodeKey: String, episodeNumber: Int, legacyStinger: dev.jellystructure.model.Stinger?) -> dev.jellystructure.shared.tv.TvSegmentMarkers)? = null

    /** R343 (FR-R343-4) — after Start over's clear: the same invalidation `PUT /tv/played` runs (the Continue
     *  list rebuilt, `home_changed` and `playstate_changed` pushed). Main wires it to `invalidatePlaystate`. */
    var onSeriesCleared: (suspend (DeviceData, String) -> Unit)? = null

    /** R375 (FR-R375-6) — (user, series Jellyfin id) → that series' last finished episode's date as the last Continue
     *  build saw it. Main wires it to `HomeFeedService.anchorDate`; null in tests (no anchor ⇒ Jellyfin's date stays). */
    var anchorDateFor: ((String, String) -> String?)? = null

    // R343 / R347 — per-session plans (see SessionPlan), the Start over latch, and a running clear per session.
    private val plansMutex = Mutex()
    private val plans = HashMap<PlaybackKey, SessionPlan>()
    private val clearLatched = HashSet<PlaybackKey>()
    private val clearJobs = HashMap<PlaybackKey, kotlinx.coroutines.Job>()

    /** R291 (FR-R291-2) — the composed masters behind `/api/tv/stream/{id}/master.m3u8`, this server's own
     *  audio renditions beside them, and the jobs phase 180's teardown stops with the playback. */
    val audioRenditions = AudioRenditions(streamPlans, fetchPlaylist = jellyfinClient::fetchPlaylist)

    /** Phase 313 — our own encoder (every quality from one ffmpeg per play); Jellyfin's transcode is the fallback. */
    val encoder = Encoder({ configStore.current.encoder }, fetchText = ::fetchSubtitleSource, plans = streamPlans).also { enc ->
        // DEB-3036 (FR-1) — the first segment a new stream answers releases the stream it replaced.
        // Off the segment's own response: the release talks to Jellyfin.
        enc.onServerFault = { deviceId -> serverFaults.note(deviceId, nowMs() / 1000) }
        // DEB-3642 (FR-5) — a first job FR-313-12 refused sends its file to the head of the check queue.
        enc.onRefusedFile = { path ->
            val scope = backgroundScope
            if (scope != null) scope.launch { runCatching { rescueVerify(path) } } else kotlinx.coroutines.runBlocking { runCatching { rescueVerify(path) } }
        }
        enc.onSegmentServed = { playSessionId -> if (pendingAny) { val scope = backgroundScope; if (scope != null) scope.launch { releasePending(playSessionId) } else releasePending(playSessionId) } }
        // DEB-2205 (FR-8) — when a play's job stops, its summary goes to the play's QoE row (or waits for the row).
        enc.onSummary = { deviceId, itemId, qoeKey, summary ->
            runCatching { playbackQoeStore.attachEncoderSummary(deviceId, itemId, qoeKey.ifBlank { "$deviceId-$itemId" }, summary) }
                .onFailure { Logger.warn("encoder: summary not filed: ${it.message}", "tv") }
        }
    }

    /**
     * DEB-4062 / DEB-4256 (DEB-3995 FR-6) — the smaller copies a phone saves are download streams: no play, but admitted by the budget a
     * play is, one per phone, and ended by no play (see [DownloadStreams]). Whether anyone is playing is not asked.
     */
    val downloads = DownloadStreams(encoder).also { d -> backgroundScope?.let { d.startReaper(it) } }

    /** Is a play live (the process-wide tracker's, with its grace)? Without a reader since DEB-4256: a download stream no longer asks. */
    internal var playingProbe: () -> Boolean = { playbackTracker.anyActive() }

    /** Phase 180 + R291 — releases the encode AND this server's audio rendition jobs for it. */
    private suspend fun releaseEncodes(jellyfinBase: String, token: String, identity: JellyfinDeviceIdentity, jellyfinPlaySessionId: String) {
        // Phase 313 (dev review item 13) — a play our encoder serves has no Jellyfin job: stop ours. Jellyfin's stop is
        // still sent (it is a no-op for a play session with no job) so a fallback play is always released.
        encoder.stopFor(jellyfinPlaySessionId)
        jellyfinClient.stopActiveEncoding(jellyfinBase, token, identity, jellyfinPlaySessionId)
        // 308 (FR-308-1) — every ladder variant is a job under its own play session: each is stopped by its own id.
        audioRenditions.stopFor(jellyfinPlaySessionId).forEach { jellyfinClient.stopActiveEncoding(jellyfinBase, token, identity, it) }
        sounds.stopFor(jellyfinPlaySessionId)   // DEB-8494 — a speaker's copy of the sound ends with its play
    }

    /**
     * 308 (FR-308-3/-4) — what this device has measured its path to carry (median of its latest HLS bandwidth
     * estimates, R216), or null when it has measured nothing yet. A measurement, never a location.
     */
    private fun measuredThroughputOf(device: DeviceData): Long? = qoeMeasurementOf(device)?.first

    /** 308/309 (FR-309-13) — the QoE rows' real measurement and when its newest sample was taken (seconds), or null. */
    private fun qoeMeasurementOf(device: DeviceData): Pair<Long, Long>? = qoeMeasurementOf(device.deviceId)

    private fun qoeMeasurementOf(deviceId: String): Pair<Long, Long>? = runCatching {
        val samples = playbackQoeStore.recentForDevice(deviceId, 20).map { ThroughputSample(it.bandwidthEstimateBps, it.directPlay, it.updatedAt, it.bandwidthSamples) }
        val now = nowMs() / 1000
        val bps = measuredThroughput(samples, now) ?: return@runCatching null
        val at = samples.filter { isRealMeasurement(it) && now - it.updatedAtSec <= RECORD_MAX_AGE_SEC }.maxOfOrNull { it.updatedAtSec } ?: now
        bps to at
    }.getOrNull()

    /** 309 (FR-309-1) — this device's record (null without the store, or with no row yet). */
    private fun recordOf(device: DeviceData): StreamRecord? = runCatching { streamRecords?.get(device.deviceId) }.getOrNull()

    /** DEB-2205 (FR-3) — per codec family, the video bits/s this device's decode failed at; what a client that reports decode health is held to (a failure 7 days old or more is not one). */
    private fun decodeFailedOf(device: DeviceData): Map<String, Long> = decodeFailedBps(recordOf(device), nowMs() / 1000)

    /**
     * 309 (FR-309-1) — what [device] can take now (its proof, its newest measurement × 0.7, a recent stall's cap), in the
     * master's own units; null = it has shown nothing yet. One decision for the negotiation's cap, the start rung and
     * the seed, so they never disagree.
     */
    internal fun takeOf(device: DeviceData): Long? = takeOf(device.deviceId)

    /** 309 (FR-309-11) — the same, by device id (the admin's device row: *holds 8 Mbps*). */
    fun takeOf(deviceId: String): Long? {
        val q = qoeMeasurementOf(deviceId)
        return canTake(runCatching { streamRecords?.get(deviceId) }.getOrNull(), nowMs() / 1000, q?.first, q?.second)
    }

    /** 309 (FR-309-3) — true when [device] should measure its path again (nothing fresh within 24 h). */
    fun probeNeeded(device: DeviceData): Boolean = probeNeeded(recordOf(device), nowMs() / 1000, qoeMeasurementOf(device)?.second)

    /**
     * 309 (FR-309-3) — the client timed [bytes] from `GET /api/tv/probe` in [ms]: that is a measurement of its path (the
     * same Caddy route the segments take). Too small or too fast to mean anything (< 1 MB or < 50 ms) is ignored.
     */
    suspend fun recordProbe(device: DeviceData, bytes: Long, ms: Long): Long? {
        val store = streamRecords ?: return null
        if (bytes < 1_000_000L || ms < 50L) return null
        val bps = bytes * 8_000L / ms
        val now = nowMs() / 1000
        val rec = (store.get(device.deviceId) ?: StreamRecord()).copy(measuredBps = bps, measuredAt = now)
        store.put(device.deviceId, rec, now)
        Logger.info("probe: device=${device.deviceId} ${bytes / 1000} kB in $ms ms → ${bps / 1000}k (309)", "tv")
        return bps
    }

    /** 309 (FR-309-1) — the hold between two QoE posts of one play (in memory: a restart only delays a proof). */
    private val holds = kotlin.concurrent.AtomicReference<Map<String, HoldState>>(emptyMap())

    /** 313 (FR-313-13) — who served each (device, item)'s current play: `ours`, `jellyfin` or `direct`. */
    private val servedBy = kotlin.concurrent.AtomicReference<Map<PlaybackKey, ServedNow>>(emptyMap())

    /** DEB-2205 (FR-8) — each (device, item)'s current play's QoE key ([qoePlayKey]); kept after the stop, a last report follows it. */
    private val qoePlayKeys = kotlin.concurrent.AtomicReference<Map<PlaybackKey, String>>(emptyMap())

    private fun noteQoePlayKey(key: PlaybackKey, value: String) {
        while (true) {
            val old = qoePlayKeys.value
            val next = (old + (key to value)).let { m -> if (m.size > 400) m.entries.drop(m.size - 400).associate { it.toPair() } else m }
            if (qoePlayKeys.compareAndSet(old, next)) return
        }
    }

    private fun qoeKeyOf(device: DeviceData, jellyfinId: String): String? = qoePlayKeys.value[PlaybackKey(device.deviceId, jellyfinId)]

    private fun noteServed(device: DeviceData, jellyfinId: String, how: String, detail: String? = null) {
        while (true) {
            val old = servedBy.value
            val next = (old + (PlaybackKey(device.deviceId, jellyfinId) to ServedNow(how, detail))).let { m -> if (m.size > 400) m.entries.drop(m.size - 400).associate { it.toPair() } else m }
            if (servedBy.compareAndSet(old, next)) return
        }
    }

    /** 313 (FR-313-13) — who serves [itemId] on [deviceId] now (null: unknown, e.g. after a restart). */
    fun servedByOf(deviceId: String, itemId: String): String? = servedBy.value[PlaybackKey(deviceId, itemId)]?.how

    /** 313 (FR-313-13) — who serves it and, for ours, *4 qualities · HEVC HDR* (the admin's *Playing now*). */
    fun servedOf(deviceId: String, itemId: String): ServedNow? = servedBy.value[PlaybackKey(deviceId, itemId)]

    /** 309 (FR-309-1, FR-309-15) — a direct play's stream is its whole file: what Jellyfin weighs against the cap. */
    private suspend fun fileStreamBpsOf(jellyfinId: String): Long? {
        val file = localFileOf(jellyfinId) ?: return null
        val size = runCatching { kotlinx.io.files.SystemFileSystem.metadataOrNull(kotlinx.io.files.Path(file.first))?.size }.getOrNull()
        val video = file.tracks.firstOrNull { it.kind == dev.jellystructure.model.TrackKind.VIDEO }?.videoBitrate?.toLong()
        return directPlayStreamBps(size, file.second, video)
    }

    /** DEB-2205 (FR-3) — the file's video codec family and its video bitrate (bits/s), from our scan; null parts when it has none. */
    private suspend fun fileVideoOf(jellyfinId: String): Pair<String?, Long?> {
        val video = localFileOf(jellyfinId)?.tracks?.firstOrNull { it.kind == dev.jellystructure.model.TrackKind.VIDEO } ?: return null to null
        return videoFamilyOf(video.codec) to video.videoBitrate?.toLong()?.takeIf { it > 0 }
    }

    /** DEB-3104 (FR-7) — the stalls this server itself caused (see [ServerFaults]); a backend start counts for every device. */
    internal var serverFaults = ServerFaults(nowMs() / 1000)

    /** DEB-3104 (FR-7) — the stall's cap is what holds [device]'s start under what its measurements allow (an encoder summary's `held_by`). */
    private fun stallCappedOf(device: DeviceData?): Boolean {
        device ?: return false
        val q = qoeMeasurementOf(device.deviceId)
        return heldByStallCap(recordOf(device), nowMs() / 1000, q?.first, q?.second)
    }

    /** DEB-4541 (FR-1, FR-2) — a stall hold (DEB-3093 FR-7) is live for [device]: a recent stall's cap, not yet lifted by a newer measurement's own take. */
    private fun stallHoldOf(device: DeviceData?): Boolean {
        device ?: return false
        val q = qoeMeasurementOf(device.deviceId)
        return stallCapOf(recordOf(device), nowMs() / 1000, q?.first, q?.second) != null
    }

    /**
     * DEB-5364 (DEB-4541 FR-1) — the folds of a device's QoE posts still running. The route answers a post before its fold has written, and
     * a restream follows a stall's report within milliseconds (FR-27, FR-32): without this the restream's negotiation could read the record
     * before the stall's `stalled_bps` landed, see no hold, and hand a proven take its copy again. [stallHoldAfterReports] waits for them.
     */
    private val pendingFolds = kotlin.concurrent.AtomicReference<Map<String, List<kotlinx.coroutines.Job>>>(emptyMap())

    private fun trackFold(deviceId: String, job: kotlinx.coroutines.Job) {
        while (true) {
            val old = pendingFolds.value
            val next = old + (deviceId to (old[deviceId].orEmpty().filter { it.isActive } + job))
            if (pendingFolds.compareAndSet(old, next)) break
        }
        job.invokeOnCompletion {
            while (true) {
                val old = pendingFolds.value
                val left = old[deviceId].orEmpty().filter { it !== job }
                if (pendingFolds.compareAndSet(old, if (left.isEmpty()) old - deviceId else old + (deviceId to left))) break
            }
        }
    }

    /** DEB-5364 — [stallHoldOf] once every fold of [device]'s earlier QoE posts has written (at most [FOLD_WAIT_MS] of waiting). */
    internal suspend fun stallHoldAfterReports(device: DeviceData?): Boolean {
        device ?: return false
        val jobs = pendingFolds.value[device.deviceId].orEmpty()
        if (jobs.isNotEmpty()) dev.jellystructure.ops.boundedOrNull(FOLD_WAIT_MS, "a QoE fold") { jobs.forEach { it.join() } }
        return stallHoldOf(device)
    }

    /** DEB-2205 — the record is read, changed and written whole: one writer at a time, or a hand-over's facts could be overwritten by a fold that read the row first. */
    private val recordMutex = Mutex()

    /**
     * DEB-2205 (FR-3, FR-4) — the writes a hand-over's restream depends on, made **before** the route answers the QoE post (the client
     * waits for that answer, then restreams, and the restream's negotiation must see them):
     *  - `stalled_bps` — a direct play left because its path could not carry it: the file's stream bitrate is the stalled one (1 h
     *    hold, FR-309-1), written beside the stall that would otherwise have said so. Idempotent: a repeat never restarts the hold.
     *  - `decode_failed_*` — a direct play whose picture dropped frames or froze with buffer in hand: this codec family does not decode
     *    this bitrate. The family is the client's (else the file's own), the bitrate the client's when it knows it (else the file's video bitrate).
     */
    suspend fun recordHandoverFacts(device: DeviceData, report: PlaybackQoeReport) {
        val store = streamRecords ?: return
        if (!report.perItem || (report.stalledBps == null && report.decodeFailedCodec == null)) return
        val file = if (report.decodeFailedCodec != null) fileVideoOf(report.itemId) else null to null
        val now = nowMs() / 1000
        recordMutex.withLock {
            val before = store.get(device.deviceId) ?: StreamRecord()
            var after = before
            report.stalledBps?.takeIf { it > 0 }?.let { bps ->
                if (after.stalledBps != bps || !fresh(after.stalledAt, now, STALL_HOLD_SEC)) after = after.copy(stalledBps = bps, stalledAt = now, startFailedAt = null)
            }
            report.decodeFailedCodec?.let { named ->
                val family = videoFamilyOf(named) ?: file.first
                val bps = report.decodeFailedBps?.takeIf { it > 0 } ?: file.second
                if (family != null && bps != null) after = noteDecodeFailed(after, family, bps, now)
            }
            if (after != before) {
                store.put(device.deviceId, after, now)
                logRecordChange(device, before, after)
            }
        }
    }

    /**
     * DEB-8550 (DEB-4541 FR-8) — a start that never reached a frame (`start_failure_status = -1`) holds the device to the floor: its stall hold
     * is written **before the route answers the post**, as a hand-over's facts are, so a restream that follows within milliseconds sees it.
     * The stream the start was on is the report's own `variant_bandwidth_bps`, else its `start_variant_bps`, else the stream this server served
     * for that start ([servedStreams]: a copy's bitrate or the start rung's `BANDWIDTH`), else the device's take. The failure's time is kept on the
     * record (`start_failed_at`, 108.sqm), not read back from the QoE rows: a later report of the same play rewrites its row.
     */
    suspend fun recordStartFailure(device: DeviceData, report: PlaybackQoeReport) {
        if (report.startFailureStatus != -1) return
        val store = streamRecords ?: return
        val now = nowMs() / 1000
        val fault = serverFaults.lastFor(device.deviceId)
        recordMutex.withLock {
            val before = store.get(device.deviceId) ?: StreamRecord()
            val on = report.variantBandwidthBps?.takeIf { it > 0 } ?: report.startVariantBps?.takeIf { it > 0 }
                ?: servedStreams.value[PlaybackKey(device.deviceId, report.itemId)] ?: takeOf(device)
            val after = foldStartFailure(before, report.startFailureStatus, on, fault, now)
            if (after != before) {
                store.put(device.deviceId, after, now)
                logRecordChange(device, before, after)
            }
        }
    }

    /** DEB-8550 (FR-8) — the stream (`BANDWIDTH` units) this server last served each (device, item) start: a video copy's bitrate, or our ladder's start rung. */
    private val servedStreams = kotlin.concurrent.AtomicReference<Map<PlaybackKey, Long>>(emptyMap())

    private fun noteServedStream(device: DeviceData?, itemId: String, bps: Long?) {
        device ?: return
        val key = PlaybackKey(device.deviceId, itemId)
        while (true) {
            val old = servedStreams.value
            val next = (if (bps != null && bps > 0) old + (key to bps) else old - key).let { m -> if (m.size > 200) m.entries.drop(m.size - 200).associate { it.toPair() } else m }
            if (servedStreams.compareAndSet(old, next)) return
        }
    }

    /** DEB-8550 (FR-8) — the start budget while [device]'s live stall hold comes from a failed start (see [failedStartBudget]); null otherwise. */
    private fun failedStartBudgetOf(device: DeviceData?): Long? {
        device ?: return null
        val q = qoeMeasurementOf(device.deviceId)
        return failedStartBudget(recordOf(device), nowMs() / 1000, q?.first, q?.second)
    }

    private suspend fun logRecordChange(device: DeviceData, before: StreamRecord, after: StreamRecord) {
        if (after.startFailedAt != before.startFailedAt && after.startFailedAt != null && after.stalledBps != null)
            Logger.info("record: device=${device.deviceId} start failed on ${after.stalledBps / 1000}k → stall hold, floor start (DEB-8548 FR-8)", "tv")
        else if (after.stalledAt != before.stalledAt && after.stalledBps != null)
            Logger.info("record: device=${device.deviceId} stalled on ${after.stalledBps / 1000}k — holds ×0.8 for 1 h (309, DEB-3104)", "tv")
        if (after.provenBps != before.provenBps && after.provenBps != null)
            Logger.info("record: device=${device.deviceId} proved ${after.provenBps / 1000}k (309)", "tv")
        for ((family, f) in after.decodeFailed)
            if (before.decodeFailed[family] != f)
                Logger.info("record: device=${device.deviceId} $family decode failed at ${f.bps / 1000}k of video — files above ${(f.bps * DECODE_FAILED_HEADROOM).toLong() / 1000}k go to the ladder (DEB-2205 FR-3)", "tv")
        for (family in before.decodeFailed.keys - after.decodeFailed.keys)
            Logger.info("record: device=${device.deviceId} $family decode ceiling lifted — a clean direct play above ${before.decodeFailed[family]!!.bps / 1000}k (DEB-2205 FR-3)", "tv")
    }

    /** 309 (FR-309-1) — [report] folded into its device's record (only an R381 per-item report is read). */
    private suspend fun foldIntoRecord(device: DeviceData, report: PlaybackQoeReport, previousReportAt: Long?) {
        val store = streamRecords ?: return
        if (!report.perItem) return
        val variant = report.variantBandwidthBps?.takeIf { it > 0 } ?: if (report.directPlay) fileStreamBpsOf(report.itemId) else null
        val holdKey = "${device.deviceId}|${report.itemId}"
        // DEB-2205 (FR-3) — the file behind a direct play that may be clean enough to lift a ceiling, looked up before the record is held.
        val lifting = report.directPlay && report.renderedFrames > 0 && report.stalls.isEmpty() && report.frozenCount == 0 && report.droppedFrames.toLong() * 1000 < report.renderedFrames
        val played = if (lifting) fileVideoOf(report.itemId) else null to null
        val now = nowMs() / 1000
        recordMutex.withLock {
            val before = store.get(device.deviceId) ?: StreamRecord()
            val (folded, hold) = foldRecord(before, holds.value[holdKey], RecordSample(variant, report.stalls.filter { it.isDeliveryStall }, true, serverFaults.lastFor(device.deviceId), previousReportAt), now)
            var after = folded
            // A clean direct play of a family at a bitrate above the one its decode failed at lifts that ceiling.
            if (lifting && hold != null && after.decodeFailed.isNotEmpty() &&
                cleanDirectPlay(now - hold.sinceSec, report.droppedFrames.toLong(), report.renderedFrames, report.stalls.size, report.frozenCount)) {
                val (family, videoBps) = played
                // DEB-2508 — only a hold that began after the failure can lift it; the previous play's hold on this file is older evidence.
                val failedAt = family?.let { after.decodeFailed[it]?.at }
                if (family != null && videoBps != null && failedAt != null && hold.sinceSec >= failedAt) after = liftDecodeFailed(after, family, videoBps)
            }
            while (true) {
                val old = holds.value
                val next = (if (hold != null) old + (holdKey to hold) else old - holdKey).let { m -> if (m.size > 200) m.entries.drop(m.size - 200).associate { it.toPair() } else m }
                if (holds.compareAndSet(old, next)) break
            }
            if (after != before) {
                store.put(device.deviceId, after, now)
                logRecordChange(device, before, after)
            }
        }
    }

    /** 309 (FR-309-11) — the admin's device line: what a device holds and when it last stalled (null: no record). */
    fun recordSummary(deviceId: String): StreamRecord? = runCatching { streamRecords?.get(deviceId) }.getOrNull()

    /** 308 (FR-308-5) — the variant each (device, item) last reported playing, for the admin's *Playing now*. */
    private val variantsNow = kotlin.concurrent.AtomicReference<Map<PlaybackKey, VariantNow>>(emptyMap())

    /** 308 (FR-308-5) — the variant [deviceId] last reported for [itemId] (null: one stream, or nothing reported). */
    fun variantOf(deviceId: String, itemId: String): VariantNow? = variantsNow.value[PlaybackKey(deviceId, itemId)]

    /**
     * R291 (FR-R291-2) — for a player that switches HLS audio renditions in place (it said so), a
     * transcode's ticket points at the composed master instead of Jellyfin's own: every audio track, the
     * carried one muxed. Untouched for direct play (the container already has every track), for one audio
     * track, for a player that did not ask, and for a start the viewer has already abandoned (FR-180-3).
     */
    private suspend fun withRenditions(
        ticket: StreamTicket, capabilities: ClientCapabilities?, jellyfinBase: String, jellyfinId: String,
        token: String, identity: JellyfinDeviceIdentity, jellyfinPlaySessionId: String?, abandoned: Boolean,
        // 308 — the source's own video bitrate (from PlaybackInfo) and this device's measured throughput.
        sourceVideoBps: Long? = null,
        measuredBps: Long? = null,
        sourceVideoCodec: String? = null,
        sourceVideoRange: String? = null,
        /** DEB-3338 (FR-313-18) — the source's picture size, for a source larger than the URL's size cap. */
        sourceWidth: Int? = null,
        sourceHeight: Int? = null,
        /** DEB-5988 (FR-313-28) — the source's frames per second, for each rung's level. */
        sourceFrameRate: Double? = null,
        /** Phase 313 — the device (`cast` gets MPEG-TS segments until fMP4 is verified on the receiver). */
        device: DeviceData? = null,
        /** 309 (FR-309-1) — what the device can take (null: no record). */
        take: Long? = null,
        /** 313d — the picked image subtitle's place among the file's subtitle streams (null: none/unmapped). */
        burnSubtitleOrder: Int? = null,
        burnRequested: Boolean = false,
        /** 313 (found live 2026-10-09, evening) — the player could not play our stream: Jellyfin's, for this restream. */
        notOurEncoder: Boolean = false,
        /** DEB-2205 (FR-5.2) — a freeze recovery: our rungs whose BANDWIDTH is under this only. */
        belowBandwidthBps: Long? = null,
        /** DEB-2205 (FR-4) — a hand-over ahead of time: our encoder's job starts at the ticket's position now, and the answer waits (bounded) for its first segment. */
        handover: Boolean = false,
        /** DEB-3101 (FR-313-5c) — Jellyfin's `BitRate` of each audio stream by stream index, for a copied Dolby track. */
        audioBps: Map<Int, Long> = emptyMap(),
        /** DEB-10059 (FR-5) — Night sound can apply to this play ([nightSoundFor]): our plan and R291's renditions carry the filter, and the ticket says so. */
        nightSound: Boolean = false,
    ): StreamTicket {
        val deviceKind = device?.kind ?: "tv"
        // DEB-3642 (FR-2, FR-3) — the streams of this file that hold no packet are no track of the ticket: the client never lists one.
        // The plan below still gets the whole list, so it can place each real track among the file's own audio streams.
        val localFile = if (ticket.directPlay || fileChecks == null) null else localFileOf(jellyfinId)
        val ghosts = localFile?.let { ghostFactsFor(it).empty }.orEmpty()
        val measured = ticket.copy(measuredBandwidthBps = measuredBps,
            encoder = if (ticket.directPlay) "direct" else "jellyfin",
            audio = if (ghosts.isEmpty()) ticket.audio else ticket.audio.filter { it.index !in ghosts })
        device?.let { noteServed(it, jellyfinId, measured.encoder ?: "jellyfin") }
        if (ticket.directPlay || capabilities == null || jellyfinPlaySessionId == null || abandoned) return measured
        val master = ticket.hlsUrl ?: return measured
        // Phase 313 (FR-313-10/-12) — our own encoder serves the transcode when it can: one job, every rung, no
        // Jellyfin transcode job (Jellyfin's URL is never handed out, so it never starts one). Otherwise, Jellyfin's.
        val reencodes = reencodesVideo(master, sourceVideoCodec, sourceVideoRange, sourceWidth, sourceHeight, sourceHasVideoBitrate = sourceVideoBps != null)   // DEB-10253
        // DEB-4541 (FR-1) — a copied picture goes to our ladder too, for a player that adapts, unless its path is proven.
        val stallHold = stallHoldAfterReports(device)
        var copyToLadder = false
        if (!reencodes && capabilities.hlsAdaptive && !notOurEncoder && configStore.current.encoder.enabled) {
            val copyAudioBps = queryParam(master, "AudioBitrate")?.toLongOrNull() ?: ticket.audioStreamIndex?.let { audioBps[it] } ?: 192_000L
            val copyVideoBps = sourceVideoBps ?: localFile?.tracks?.firstOrNull { it.kind == dev.jellystructure.model.TrackKind.VIDEO }?.videoBitrate?.toLong()
            val route = videoCopyRoute(take, copyVideoBps?.let { it + copyAudioBps }, stallHold, belowBandwidthBps)
            noteServedStream(device, jellyfinId, copyVideoBps?.let { it + copyAudioBps })   // DEB-8550 (FR-8) — what a failed start of this play was on
            Logger.info("playback: item=$jellyfinId ${route.text} (DEB-4541 FR-1)", "tv")
            copyToLadder = route.toLadder
        }
        if (reencodes || copyToLadder) {
            val file = localFile ?: localFileOf(jellyfinId)
            // DEB-3338 (FR-313-18) — a play that reaches us only because the source is larger than the URL's size cap, on a device
            // that declared a picture ceiling, gets no rung above it; a device that declared none gets its family's rungs.
            val boxLimit = sizeCapRungBox(master, sourceVideoCodec, sourceVideoRange, sourceWidth, sourceHeight,
                capabilities.maxH264Width, capabilities.maxH264Height)
            // R291 (FR-R291-13) — a cast receiver is offered renditions on our own master (video-only variants) and
            // never on Jellyfin's; see withReceiverRenditions. Every other device keeps what it declared.
            val ourCaps = withReceiverRenditions(deviceKind, capabilities)
            val (plan, why) = if (notOurEncoder) null to "the player could not play ours"
            else if (file == null) null to "file not on this server's disk"
            else encoder.planFor(ourCaps, deviceKind, file.first, file.encoderMs, file.tracks, ticket.audio, ticket.audioStreamIndex,
                // DEB-8550 (DEB-4541 FR-8) — while the stall hold comes from a failed start, the start is the floor or 0.7 × a measurement taken since.
                takeBps = failedStartBudgetOf(device) ?: take, noRecord = take == null, sourceVideoRange = sourceVideoRange,
                burnSubtitleOrder = burnSubtitleOrder, burnRequested = burnRequested || (ticket.burnedSubtitleIndex != null && burnSubtitleOrder == null),
                subtitles = encoderSubtitlesOf(ticket, jellyfinBase, jellyfinId, token), platform = device?.platform,
                forDevice = device?.deviceId, forItem = jellyfinId,
                belowBandwidthBps = belowBandwidthBps, audioBps = audioBps, stallCapped = stallCappedOf(device), boxLimit = boxLimit, stallHold = stallHold, emptyStreams = ghosts, sourceFrameRate = sourceFrameRate,
                nightSound = nightSound)
            if (plan != null) {
                val startSegment = (ticket.startPositionMs / ENCODER_SEGMENT_MS).toInt()
                // 309 (FR-309-6, owner) — the early encode on the detail page becomes this play's own job when it matches.
                val qoeKey = device?.let { qoeKeyOf(it, jellyfinId) } ?: ""
                val adopted = device?.let { encoder.adoptPrewarm(it.deviceId, jellyfinId, plan, startSegment, jellyfinPlaySessionId, ticket.expiresAt, qoeKey) }
                val id = adopted ?: encoder.register(plan, jellyfinPlaySessionId, ticket.expiresAt, device?.deviceId ?: "", jellyfinId, startMs = ticket.startPositionMs, qoeKey = qoeKey)
                // DEB-5646 (FR-313-19) — the first job starts with the ticket, at its start; an adopted prewarm already has it, unless it went
                // idle or was stopped for the budget with its entry still there (DEB-5685 FR-313-22).
                if (!handover) { if (adopted == null) encoder.startWithTicket(id, startSegment) else encoder.startAdoptedIfGone(id, startSegment) }
                // DEB-2205 (FR-4) — the player is still on its direct stream and switches at H: the job starts at H's segment now, and
                // this answer waits for that segment, so a ticket that arrives means the first segment the player reads is made.
                if (handover) {
                    val ready = encoder.warmAndWait(id, startSegment, HANDOVER_SEGMENT_WAIT_MS)
                    Logger.info("playback: item=$jellyfinId hand-over to ours at ${ticket.startPositionMs}ms (segment $startSegment) — ${if (ready) "its first segment is made" else "its first segment is not made yet, the player waits for it"} (DEB-2205 FR-4)", "tv")
                }
                val audioPeak = plan.audio.maxOfOrNull { audioBitrate(it) } ?: 0L
                val startStream = rungBandwidth(plan.rungs[plan.startRung], audioPeak)
                noteServedStream(device, jellyfinId, startStream)   // DEB-8550 (FR-8)
                Logger.info("playback: item=$jellyfinId encoder=ours ${plan.codec}${if (plan.keepsHdr) " HDR" else ""} " +
                    "rungs=${plan.rungs.joinToString("/") { "${it.height}p@${it.videoBps / 1000}k" }} start=${plan.startRung} " +
                    "audio=${plan.audio.size} subs=${plan.subtitles.size}${if (plan.burnSubtitleOrder != null) " burn-in" else ""} ${plan.mux} card=${plan.cudaDevice}" +
                    "${if (adopted != null) " prewarmed" else ""} (313/309)", "tv")
                device?.let { noteServed(it, jellyfinId, "ours", encoderWords(plan)) }
                // R291 (FR-R291-13) — the receiver's offer is the server's decision, so say when it was made.
                if (deviceKind.equals("cast", ignoreCase = true) && ourCaps.hlsAudioRenditions && plan.audio.size >= 2)
                    Logger.info("playback: item=$jellyfinId cast receiver offered ${plan.audio.size} audio renditions on our own encoder (R291)", "tv")
                return measured.copy(hlsUrl = "/api/tv/stream/$id/master.m3u8",
                    audioRenditions = ourCaps.hlsAudioRenditions && plan.audio.size >= 2, adaptive = plan.rungs.size > 1,
                    nightSound = plan.audio.isNotEmpty() && plan.audio.all { it.nightSound },   // DEB-10059 (FR-5, FR-6)
                    encoder = "ours", startVariantBps = startStream.takeIf { plan.rungs.size > 1 },
                    // 309 (FR-309-2) — the player's estimate seeded so its own rule (× 0.7) lands on the start rung.
                    measuredBandwidthBps = if (plan.rungs.size > 1) (startStream / THROUGHPUT_HEADROOM).toLong() else measuredBps)
            }
            if (configStore.current.encoder.enabled) {
                encoder.recordFallback(why)
                Logger.info("encoder: fallback to Jellyfin — $why item=$jellyfinId (313)", "tv")
            }
        }
        // 308 (FR-308-1) — a ladder for a player that adapts, on a transcode that re-encodes the picture.
        val ceiling = decodeCeiling(capabilities, master, device?.let { decodeFailedOf(it) } ?: emptyMap())
        // 309 (FR-309-2) — Jellyfin's own ladder starts where the record says too: what the device can take, else the
        // 4 Mbps rung (never the top first).
        val startBudget = take ?: NO_RECORD_START_STREAM_BPS
        val ladder = if (capabilities.hlsAdaptive && reencodes) {
            topVideoBps(queryParam(master, "VideoBitrate")?.toLongOrNull(), sourceVideoBps, ceiling)
                ?.let { AudioRenditions.LadderPlan(master, jellyfinPlaySessionId, it, ceiling, startBudget) }
        } else null
        // 308 — when a transcode gets no ladder, say why (found 2026-10-06: a Chromecast's cast streamed at the
        // source's 80.9 Mbps with no ladder and nothing in the log to tell which condition said no).
        if (ladder == null) Logger.info("playback: item=$jellyfinId no ladder: adaptive=${capabilities.hlsAdaptive} " +
            "reencodes=$reencodes reasons=${queryParam(master, "TranscodeReasons")} codec=${queryParam(master, "VideoCodec")}/$sourceVideoCodec range=$sourceVideoRange " +
            "negotiated=${queryParam(master, "VideoBitrate")} source=$sourceVideoBps ceiling=$ceiling " +
            "url=${master.substringAfter('?').split('&').filterNot { it.substringBefore('=').lowercase() in LOG_REDACTED_QUERY_KEYS }.joinToString("&")} (308)", "tv")
        // The renditions are made from the file on THIS server's disk (see AudioRenditions): none without it.
        // R291 (FR-R291-13) — the device's own declaration, never withReceiverRenditions: on Jellyfin's master a
        // variant carries muxed audio beside the group, which Shaka fails outright, so a cast is offered nothing here.
        val file = if (capabilities.hlsAudioRenditions) localFileOf(jellyfinId) else null
        if (file == null && ladder == null) return measured
        val id = audioRenditions.register(
            jellyfinPlaySessionId = jellyfinPlaySessionId, jellyfinMasterUrl = master,
            audio = measured.audio, carriedIndex = ticket.audioStreamIndex, expiresAt = ticket.expiresAt,
            filePath = file?.first ?: "", durationMs = file?.second ?: 0L,
            withRenditions = file != null, ladder = ladder, fileTracks = file?.tracks, emptyStreams = ghosts,
            nightSound = nightSound && file != null,
        ) ?: return measured
        // DEB-10059 (FR-7) — the ticket says what the composition holds: night-sound renditions only when every track could be placed in the file.
        val night = nightSound && audioRenditions.isNightSound(id)
        if (night) Logger.info("playback: item=$jellyfinId night sound on ${measured.audio.size} audio renditions over Jellyfin's ${if (reencodes) "transcode" else "picture copy"} (DEB-10059 FR-7)", "tv")
        val renditions = file != null && measured.audio.size >= 2 && ticket.audioStreamIndex != null && (file.second ?: 0L) > 0L &&
            measured.audio.any { it.index == ticket.audioStreamIndex }
        if (renditions) Logger.info("playback: item=$jellyfinId audio renditions=${measured.audio.size} (R291)", "tv")
        if (ladder != null) Logger.info(
            "playback: item=$jellyfinId ladder top=${ladder.topBps / 1000}k ceiling=${ceiling?.let { "${it / 1000}k" } ?: "-"} " +
                "measured=${measuredBps?.let { "${it / 1000}k" } ?: "none"} (308)", "tv",
        )
        return measured.copy(hlsUrl = "/api/tv/stream/$id/master.m3u8", audioRenditions = renditions || night, adaptive = ladder != null, nightSound = night,
            startVariantBps = if (ladder != null) startBudget else null,
            measuredBandwidthBps = if (ladder != null) (startBudget / THROUGHPUT_HEADROOM).toLong() else measuredBps)
    }

    /**
     * 313d (FR-313-6) — the text subtitles a player that reads them from the manifest gets as WebVTT renditions: the
     * ticket's `hls` subtitles in their order, each from Jellyfin's own VTT conversion (fetched server-side once; the
     * tokened URL never reaches the player).
     */
    private fun encoderSubtitlesOf(ticket: StreamTicket, jellyfinBase: String, jellyfinId: String, token: String): List<EncoderSubtitle> =
        ticket.subtitles.filter { it.deliveryMethod == "hls" }.map { t ->
            EncoderSubtitle(
                name = t.label ?: t.language ?: "Subtitles", language = t.language, forced = t.forced, default = t.isDefault,
                // DEB-2205 (FR-6) — an embedded track is read from our own extraction (keyed by the container's index), never
                // from Jellyfin's index-keyed cache; a sidecar, or a file we could not match, keeps Jellyfin's conversion.
                sourceUrl = t.containerIndex?.takeIf { embeddedSubtitles != null }?.let { "$LOCAL_SUBTITLE_SCHEME$jellyfinId:$it" }
                    ?: withJellyfinToken("$jellyfinBase/Videos/$jellyfinId/$jellyfinId/Subtitles/${t.index}/0/Stream.vtt", token),
            )
        }

    /** 308 — the decode ceiling (bits/s) for the codec [transcodingUrl] encodes to, or null when the device gave none. */
    private fun decodeCeiling(c: ClientCapabilities, transcodingUrl: String, decodeFailed: Map<String, Long> = emptyMap()): Long? {
        val codec = queryParam(transcodingUrl, "VideoCodec")?.substringBefore(',')?.lowercase()
        // DEB-2205 (FR-2) — a client that reports decode health is held to what its decode has failed at (0.9 ×), not to what it advertises.
        val perCodec = if (c.reportsDecodeHealth) (videoFamilyOf(codec)?.let { decodeFailed[it] }?.let { (it * DECODE_FAILED_HEADROOM).toLong() } ?: 0L)
        else (if (codec == "hevc" || codec == "h265") c.maxHevcBitrate else c.maxH264Bitrate).toLong()
        return listOf(perCodec, c.maxVideoBitrate.toLong()).filter { it > 0 }.minOrNull()
    }

    /** R291 — the file on this server's disk behind a Jellyfin id (a movie, or one series' episode), and its
     *  length; the same top-level-or-episode lookup [requireVisible] does. */
    /** The file on this server's disk for [jellyfinId]: its path, length and our scan's tracks (R382 maps by them). */
    internal data class LocalFile(
        val first: String, val second: Long?, val tracks: List<dev.jellystructure.model.Track>, val contentEndMs: Long? = null,
        /** DEB-10765 (FR-4) — the jellystructure item and, for an episode, its file's name: what an audio edition is stored under. */
        val mediaId: String? = null, val episode: String = "",
    ) {
        /** DEB-3642 (FR-7) — the length our encoder's playlist has: where the content ends when the header claims more. */
        val encoderMs: Long? get() = contentLimited(second, contentEndMs)
    }

    /**
     * DEB-3642 (a-damaged-file-still-plays FR-2–FR-4) — what the file checks say about the file behind [jellyfinId]: the streams
     * that hold no packet, and whether its header is broken (so Jellyfin is asked with direct play and direct stream off).
     * Per file and per negotiation, never kept on the device's record. A file with no current check is [GhostFacts.NONE]:
     * negotiated as today.
     */
    internal var fileChecks: PlaybackFileChecks? = null

    private fun ghostFactsFor(file: LocalFile): GhostFacts {
        val checks = fileChecks ?: return GhostFacts.NONE
        return ghostFactsFrom(file.tracks, checks.emptyStreams(file.first), checks.damagedBeforeFirstCluster(file.first), checks.coverage(file.first))
    }

    private suspend fun ghostFactsOf(jellyfinId: String): GhostFacts {
        if (fileChecks == null) return GhostFacts.NONE
        return ghostFactsFor(localFileOf(jellyfinId) ?: return GhostFacts.NONE)
    }

    /** FR-3 — the audio track a negotiation asks Jellyfin for: never one that holds no packets. Said once, where the swap is made. */
    private suspend fun realAudioFor(jellyfinId: String, ghosts: GhostFacts, wantedIndex: Int?, audio: () -> List<AudioTrack>): Int? {
        // DEB-3642 (FR-6) — no choice of this viewer's: a short track is not the server's pick when a complete one says the same thing.
        val (avoided, short) = avoidShortAudio(if (ghosts.shortAudio.isEmpty()) emptyList() else audio(), wantedIndex, ghosts.shortAudio)
        if (short != null) Logger.info("playback: item=$jellyfinId audio $short ends early — carrying $avoided, the complete track (DEB-3642 FR-6)", "tv")
        val wanted = avoided ?: wantedIndex
        if (ghosts.empty.isEmpty()) return wanted
        val pick = pickRealAudio(audio(), wanted, ghosts.empty)
        pick.logLine?.let { Logger.info("$it (item=$jellyfinId, DEB-3642 FR-3)", "tv") }
        if (ghosts.noDirect) Logger.info("playback: item=$jellyfinId header-damaged — direct play and direct stream off (DEB-3642 FR-4)", "tv")
        return pick.index
    }

    /** FR-5 — a start the bounds had to rescue (FR-313-12 refused the job, or a client moved on at FR-R218-7): check the file now. */
    private suspend fun rescueVerify(path: String) {
        val checks = fileChecks ?: return
        if (checks.hasCurrentDeepCheck(path)) return
        checks.verifyFirst(path)
        Logger.info("playback: $path has no current deep check — its verify job goes first (DEB-3642 FR-5)", "tv")
    }

    internal suspend fun localFileOf(jellyfinId: String): LocalFile? {
        mediaStore.resolveByJellyfinId(jellyfinId)?.takeIf { it.episodes.isEmpty() }?.let { return LocalFile(it.path, it.tracks.fileDurationMs(), it.tracks, contentEndOf(it.path), it.id) }
        val (series, ep) = mediaStore.allItems().firstNotNullOfOrNull { s -> s.episodes.firstOrNull { it.jellyfinId == jellyfinId }?.let { s to it } }
            // DEB-11501 (FR-3) — an extra is a file of its own: our encoder plays it as it plays a film. We never probed it, so it has no tracks.
            ?: return mediaStore.resolveExtra(jellyfinId)?.second?.takeIf { it.path.isNotBlank() }?.let { LocalFile(it.path, it.runtimeMs, emptyList(), contentEndOf(it.path)) }
        return LocalFile(ep.path, ep.tracks.fileDurationMs(), ep.tracks, contentEndOf(ep.path), series.id, ep.filename)
    }

    /**
     * DEB-10059 (Night sound, FR-5) — whether a request that carries `night_sound` can have the filter: a film or an episode whose file is
     * on this server's disk, for a player that takes audio renditions. Null when it was not asked for, else the reason it cannot (null
     * reason = it can). Decided before the negotiation, which it turns direct play off for; logged once per request.
     */
    private suspend fun nightSoundFor(asked: Boolean, what: String, device: DeviceData, jellyfinId: String, capabilities: ClientCapabilities?): Boolean {
        if (!asked) return false
        val why = nightSoundWhyNot(jellyfinId, capabilities)
        Logger.info("$what: device=${device.deviceId} item=$jellyfinId ${nightSoundWords(true, why)} (DEB-10059 FR-5)", "tv")
        return why == null
    }

    /**
     * FR-5 — why the filter cannot apply, or null when it can. A start, a restream, a prewarm and a prepare are a film's or an episode's:
     * live TV, radio and music have their own routes, which never read the field. [localFileOf] finds a film or one series' episode in our
     * store and nothing else.
     */
    private suspend fun nightSoundWhyNot(jellyfinId: String, capabilities: ClientCapabilities?): String? =
        nightSoundUnavailable(filmOrEpisode = true, localFile = localFileOf(jellyfinId) != null, hlsAudioRenditions = capabilities?.hlsAudioRenditions == true)

    /** DEB-3642 (FR-7) — where the file's content ends, when its current coverage check found the header claims more (kind E). */
    private fun contentEndOf(path: String): Long? = fileChecks?.coverage(path)?.contentEndMs

    /** R248 — true when stops are queued on the [PlaybackWriter] (production): the Home-feed
     *  invalidation then runs from [onStopLanded] once Jellyfin has acknowledged the stop, not from the
     *  route right after it responds — before this the route's own invalidation raced the queued write
     *  and could rebuild Continue Watching from Jellyfin's *pre-stop* state. */
    val queuesStops: Boolean get() = writer != null

    /** Phase 236 (FR-236-8) — called with a device id every time [stopWatchdogTick] reaps a stale
     *  playback, so a screen's last-known status doesn't linger as "playing" once the backend itself
     *  has decided otherwise. Main wires this to clear [screenStatusTracker] and fan out the resulting
     *  `loaded=false` status to subscribers. */
    var onDeviceReaped: (suspend (String) -> Unit)? = null

    /** R248 (FR-R248-2) — called with the device once a queued STOP has landed in Jellyfin (Main wires
     *  it to `HomeFeedService.invalidatePlaystate`, which ends with the `home_changed` push). Never
     *  called for a stop that was abandoned; a throw here never turns the landed stop into a retry. */
    /** R368 — the playback sessions above the tracker (null in tests that never look at sessions). */
    var sessions: PlaybackSessions? = null

    /** DEB-2205 (FR-6) — our own WebVTT of every embedded text subtitle (null in tests that never serve one). */
    var embeddedSubtitles: EmbeddedSubtitleCache? = null

    /** DEB-5849 (FR-3) — the preview-sheet cache behind `GET /api/tv/previews/…`; null (tests) answers 404 to every sheet. */
    var scrubPreviews: ScrubPreviewService? = null

    /** DEB-8858 (FR-7) — what a play's ticket offered (`outcome`) and how many sheets its device has fetched since (`sheets`), per (device, item). */
    internal data class ScrubSession(val outcome: String, val sheets: Int = 0, val previews: ScrubPreviews? = null)
    private val scrubSessions = kotlin.concurrent.AtomicReference<Map<PlaybackKey, ScrubSession>>(emptyMap())

    private fun updateScrubSession(key: PlaybackKey, f: (ScrubSession?) -> ScrubSession) {
        while (true) {
            val old = scrubSessions.value
            val made = f(old[key])
            val next = (old + (key to made)).let { m -> if (m.size > 400) m.entries.drop(m.size - 400).associate { it.toPair() } else m }
            if (scrubSessions.compareAndSet(old, next)) return
        }
    }

    /** What this device's current play of [jellyfinId] was offered and has fetched (null: no ticket was built here since the start). */
    internal fun scrubSessionOf(device: DeviceData, jellyfinId: String): ScrubSession? = scrubSessions.value[PlaybackKey(device.deviceId, jellyfinId)]

    /**
     * DEB-8865 (DEB-8849 FR-6) — the descriptor the ticket of [deviceId]'s current play of [jellyfinId] carried (its own media source's cut), for the
     * session row a remote draws its scrubber's picture from. Null: no ticket was built here since the start (a restart forgets it), or it offered none.
     */
    internal fun scrubPreviewsOfPlay(deviceId: String, jellyfinId: String): ScrubPreviews? = scrubSessions.value[PlaybackKey(deviceId, jellyfinId)]?.previews

    /**
     * DEB-5849 (FR-2) — [scrubPreviewsOf] for a ticket, remembering the cut it chose so the sheet route knows its count and interval.
     * DEB-8858 (FR-7) — and, for a ticket a [device] will play (null: a warm-up, which is no offer), one log line with the item, the
     * source and the outcome, kept on the play. A [restart] (a new play, not a restream of the same one) begins its sheet count again.
     */
    private fun scrubPreviewsFor(detail: JellyfinItemDetail?, jellyfinId: String, mediaSourceId: String?, device: DeviceData? = null, restart: Boolean = false): ScrubPreviews? {
        val pick = pickScrubPreview(detail, mediaSourceId)
        if (device != null) {
            val outcome = scrubOutcomeOf(detail, pick)
            Logger.infoNow("scrub previews: item=$jellyfinId source=${pick?.source ?: mediaSourceId ?: "-"} device=${device.deviceId} $outcome", "tv", inActivity = false)
            val wire = pick?.toWire(jellyfinId)
            updateScrubSession(PlaybackKey(device.deviceId, jellyfinId)) { ScrubSession(outcome, if (restart) 0 else it?.sheets ?: 0, wire) }   // DEB-8865 (FR-6): kept for the session row
        }
        if (pick == null) return null
        scrubPreviews?.note(jellyfinId, pick.source, pick.width, pick.info)
        return pick.toWire(jellyfinId)
    }

    /**
     * DEB-8864 (DEB-8849 FR-5) — the descriptor a download ticket carries: the cut a play of the same source would be offered, so the phone
     * can save its sheets. A download is no play: nothing is logged and no scrub session is opened. The cut is remembered for the sheet route.
     */
    fun scrubPreviewsForDownload(detail: JellyfinItemDetail?, jellyfinId: String, mediaSourceId: String?): ScrubPreviews? {
        val pick = pickScrubPreview(detail, mediaSourceId) ?: return null
        scrubPreviews?.note(jellyfinId, pick.source, pick.width, pick.info)
        return pick.toWire(jellyfinId)
    }

    /**
     * DEB-5849 (FR-3) — one preview sheet of [jellyfinId]'s [source] at [width], or null (the route answers 404): the title is not
     * visible to [device], the media server made no such sheets, or [sheet] is past the last one. The same visibility gate as a start.
     */
    suspend fun scrubPreviewSheet(device: DeviceData, jellyfinId: String, source: String, width: Int, sheet: Int): Pair<ByteArray, String>? {
        try { requireVisible(device, jellyfinId) } catch (_: PlaybackForbiddenException) { return null }
        val cache = scrubPreviews ?: return null
        val info = cache.known(jellyfinId, source, width) ?: run {
            // A ticket from before a restart: read the sheets' shape off the item once, as a start would.
            val base = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
            val token = jellyfinClient.tvTokenForClient(base, device) ?: return null
            val found = jellyfinClient.getItemDetail(base, token, device.jellyfinUserId, jellyfinId)?.trickplay?.get(source)?.get(width.toString()) ?: return null
            cache.note(jellyfinId, source, width, found)
            found
        }
        val served = cache.sheet(jellyfinId, source, width, sheet, info)
        if (served == null) {
            Logger.warn("scrub previews: item=$jellyfinId source=$source sheet $sheet not served to device=${device.deviceId}", "tv")
        } else {
            updateScrubSession(PlaybackKey(device.deviceId, jellyfinId)) { (it ?: ScrubSession("no ticket since a restart")).let { s -> s.copy(sheets = s.sheets + 1) } }
        }
        return served
    }

    /**
     * DEB-2205 (FR-6) — `GET /api/tv/subtitles/{item}/{containerIndex}.vtt`: the cached WebVTT of one embedded text track, or
     * [EmbeddedSubtitleCache.Lookup.Pending] after starting that file's pass. The same visibility gate as a start.
     */
    suspend fun embeddedSubtitle(device: DeviceData, jellyfinId: String, containerIndex: Int): EmbeddedSubtitleCache.Lookup {
        requireVisible(device, jellyfinId)
        val cache = embeddedSubtitles ?: return EmbeddedSubtitleCache.Lookup.Unavailable
        val file = localFileOf(jellyfinId) ?: return EmbeddedSubtitleCache.Lookup.Unavailable
        return cache.lookup(file.first, file.tracks, containerIndex)
    }

    /** What the encoder's [Encoder.fetchText] reads: our own cached WebVTT for a `js-sub:` source, Jellyfin's text otherwise. */
    private suspend fun fetchSubtitleSource(url: String): String? {
        if (!url.startsWith(LOCAL_SUBTITLE_SCHEME)) return jellyfinClient.fetchPlaylist(url)
        val (id, index) = url.removePrefix(LOCAL_SUBTITLE_SCHEME).split(':').let { it.getOrNull(0) to it.getOrNull(1)?.toIntOrNull() }
        if (id == null || index == null) return null
        val cache = embeddedSubtitles ?: return null
        val file = localFileOf(id) ?: return null
        if (!cache.ensure(file.first, file.tracks)) return null
        return cache.cachedFile(file.first, index)?.let { runCatching { dev.jellystructure.io.FileIo.readText(kotlinx.io.files.Path(it)) }.getOrNull() }
    }

    /**
     * R368 (FR-R368-4, dev review item 12 b/c) — after a restart: every session that wasn't ended comes back
     * *reconnecting*, and the tracker entry and R343's plan of its current item are rebuilt from the row — with
     * Jellyfin's own play-session id, so phase 180 can still release a transcode started before the restart, and a
     * shuffle or a Start over still reports the right resume point at its stop.
     */
    suspend fun restoreSessions(deviceOf: (deviceId: String, userId: String) -> DeviceData?) {
        val restored = sessions?.restore() ?: return
        for (s in restored) {
            val device = deviceOf(s.targetId, s.ownerUserId) ?: continue
            if (s.itemId.isBlank()) continue
            playbackTracker.started(device, s.itemId, s.positionMs, s.jellyfinPlaySessionId, directPlay = s.options.directPlay)
            s.options.plan()?.let { plan -> plansMutex.withLock { plans[PlaybackKey(device.deviceId, s.itemId)] = plan } }
        }
    }

    var onStopLanded: (suspend (DeviceData, String) -> Unit)? = null  // Phase 230 — (device, stopped Jellyfin id)

    /** Phase 219 — what one queued write does: the same token + identity + ids the inline path used. */
    private inner class JellyfinSink : PlaybackSink {
        override suspend fun progress(w: PlaybackWriter.PendingWrite): Boolean {
            val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
            val token = jellyfinClient.tvToken(jellyfinBase, w.device, configStore.current.apiKeys.jellyfinToken)
            return jellyfinClient.postPlaybackProgress(
                jellyfinBase, token, w.jellyfinId, w.positionMs * TICKS_PER_MS, w.isPaused, w.jellyfinId,
                JellyfinDeviceIdentity.forDevice(w.device), playSessionIdFor(w.device, w.jellyfinId),
                volumePercent = w.volumePercent, muted = w.muted,   // R357 (FR-R357-2)
            )
        }

        /** Phase 310 (FR-310-2) — the stop itself and nothing else; what it starts is [afterStop], off the writer's line. */
        override suspend fun stop(w: PlaybackWriter.PendingWrite): Boolean {
            val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
            val token = jellyfinClient.tvToken(jellyfinBase, w.device, configStore.current.apiKeys.jellyfinToken)
            return jellyfinClient.postPlaybackStopped(
                jellyfinBase, token, w.jellyfinId, w.positionMs * TICKS_PER_MS, w.jellyfinId,
                JellyfinDeviceIdentity.forDevice(w.device), playSessionIdFor(w.device, w.jellyfinId),
            )
        }

        /**
         * Phase 310 (FR-310-2) — what a landed stop starts, in its order, under the writer's follow-up deadline:
         * phase 180's encode release; the one user-data write (dev review item 7, folding R347's tick, R343's unwatched
         * write-back and R375's date restore) and phase 312's read-back of it; then the refresh the page needs.
         */
        override suspend fun afterStop(w: PlaybackWriter.PendingWrite) {
            val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
            val token = jellyfinClient.tvToken(jellyfinBase, w.device, configStore.current.apiKeys.jellyfinToken)
            val identity = JellyfinDeviceIdentity.forDevice(w.device)
            // Phase 180 — release the encode once the stop has landed (idempotent; a release for a
            // session that never transcoded or already ended is a success, not an error).
            if (w.jellyfinPlaySessionId != null) releaseEncodes(jellyfinBase, token, identity, w.jellyfinPlaySessionId)
            val written = w.userData?.let { writeStopUserData(jellyfinBase, token, w.device, w.jellyfinId, it, "stop") } ?: false
            if (written) ExtraHolds.release(w.device.jellyfinUserId, w.jellyfinId)   // DEB-11899 — Jellyfin's own word is the stop's now
            // R343 (FR-R343-11) — a cleared Start over: exactly what the played route refreshes (the clear's own hook),
            // in place of the stop's ordinary refresh below.
            if (w.startOverUnplayed) {
                if (written) patchUnwatched(w.device, w.jellyfinId, w.userData!!.positionMs, factsOf(w.jellyfinId)?.durationMs ?: 0L)
                afterStartOverWriteBack(w.device, w.jellyfinId, written)
            } else {
                // R248 — Jellyfin has the stop: now (and only now) the Home feed can be rebuilt to show it.
                onStopLanded?.let { hook -> runCatching { hook(w.device, w.jellyfinId) }.onFailure { Logger.warn("Home refresh after stop failed for ${w.jellyfinId}: ${it.message}", "tv") } }
            }
            // Phase 312 (FR-312-3) — read it back once Jellyfin has settled: a stray stop landing just after ours (a stop
            // at 0 resets the place) must not have the last word. Skipped when the item is playing again anywhere.
            val expected = w.userData ?: return
            val landedAtMs = nowMs()
            kotlinx.coroutines.delay(READ_BACK_DELAY_MS)
            if (playbackTracker.tracked().any { it.jellyfinId == w.jellyfinId }) return
            // Found live 2026-10-09: a *mark watched* pressed within the delay was undone by this read-back (the stop's
            // place written over the viewer's). The viewer's own word after the stop wins.
            if (!readBackStillOurs(landedAtMs, viewerMarkedAt(w.device.jellyfinUserId, w.jellyfinId))) {
                Logger.info("playback stop: item=${w.jellyfinId} read-back skipped — the viewer marked it since the stop (312)", "tv")
                return
            }
            val now = jellyfinClient.getItemDetail(jellyfinBase, token, w.device.jellyfinUserId, w.jellyfinId)?.userData ?: return
            val placeNow = now.playbackPositionTicks / TICKS_PER_MS
            val drifted = (expected.played != null && now.played != expected.played) || kotlin.math.abs(placeNow - expected.positionMs) > READ_BACK_TOLERANCE_MS
            if (!drifted) return
            Logger.warn("playback stop: item=${w.jellyfinId} read back played=${now.played} at ${placeNow}ms, expected played=${expected.played} at ${expected.positionMs}ms — writing it again (312)", "tv")
            if (writeStopUserData(jellyfinBase, token, w.device, w.jellyfinId, expected, "read-back")) onStopLanded?.let { hook -> runCatching { hook(w.device, w.jellyfinId) } }
        }
    }

    /** 312 — when each (user, item) was last marked watched/unwatched by the viewer (in memory; the read-back's window is 3 s). */
    private val viewerMarks = kotlin.concurrent.AtomicReference<Map<Pair<String, String>, Long>>(emptyMap())

    private fun noteViewerMarked(userId: String, jellyfinId: String) {
        val now = nowMs()
        while (true) {
            val old = viewerMarks.value
            val next = (old + ((userId to jellyfinId) to now)).filterValues { now - it < 60_000L }
            if (viewerMarks.compareAndSet(old, next)) return
        }
    }

    private fun viewerMarkedAt(userId: String, jellyfinId: String): Long? = viewerMarks.value[userId to jellyfinId]

    /** Phase 310 (dev review item 7) — the one user-data write after a stop. A failure only logs. */
    private suspend fun writeStopUserData(jellyfinBase: String, token: String, device: DeviceData, jellyfinId: String, u: StopUserData, why: String): Boolean =
        runCatching { jellyfinClient.setUserData(jellyfinBase, token, device.jellyfinUserId, jellyfinId, played = u.played, positionTicks = u.positionMs * TICKS_PER_MS, lastPlayedDate = u.lastPlayedDate) }
            .onSuccess { Logger.info("playback stop: item=$jellyfinId user data played=${u.played ?: "kept"} at ${u.positionMs}ms${u.lastPlayedDate?.let { " last played $it" } ?: ""} ($why, 310)", "tv") }
            .onFailure { Logger.warn("playback stop: user-data write failed for item=$jellyfinId ($why): ${it.message}", "tv") }
            .isSuccess

    /** Phase 310 (FR-310-7) / 312 (FR-312-5) — the candidates file next to the database (Main sets it); null: no repair. */
    var repairCandidatesFile: String? = null
    private val repairMutex = Mutex()
    private var repairCache: Pair<Long, List<RepairAction>>? = null

    /** The dry run: what *Put them back* would change, computed against Jellyfin's state now (cached 5 min). */
    suspend fun repairPlan(): List<RepairAction> = repairMutex.withLock {
        repairCache?.takeIf { nowMs() - it.first < 5 * 60_000L }?.let { return@withLock it.second }
        val path = repairCandidatesFile ?: return@withLock emptyList()
        val text = runCatching { dev.jellystructure.io.FileIo.readText(kotlinx.io.files.Path(path)) }.getOrNull() ?: return@withLock emptyList()
        val candidates = runCatching { repairJson.decodeFromString<List<RepairCandidate>>(text) }
            .onFailure { Logger.warn("playback repair: could not read $path: ${it.message}", "tv") }.getOrNull() ?: return@withLock emptyList()
        val base = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = configStore.current.apiKeys.jellyfinToken
        val plan = planRepair(candidates) { c ->
            val facts = factsOf(c.jellyfinId) ?: return@planRepair null
            val detail = jellyfinClient.getItemDetail(base, token, c.userId, c.jellyfinId) ?: return@planRepair null
            val u = detail.userData
            RepairItemNow(detail.name.ifBlank { c.jellyfinId }, facts.durationMs, facts.creditsStartMs, u?.played == true,
                (u?.playbackPositionTicks ?: 0L) / TICKS_PER_MS, u?.lastPlayedDate)
        }
        repairCache = nowMs() to plan
        plan
    }

    /** The owner's *Put them back*: writes each planned place, then retires the candidates file. Returns how many landed. */
    suspend fun applyRepair(): Int {
        val plan = repairMutex.withLock { repairCache = null }.let { repairPlan() }
        val base = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = configStore.current.apiKeys.jellyfinToken
        var ok = 0
        for (a in plan) {
            val landed = runCatching { jellyfinClient.setUserData(base, token, a.userId, a.jellyfinId, played = false, positionTicks = a.positionMs * TICKS_PER_MS, lastPlayedDate = a.lastPlayed) }
                .onFailure { Logger.warn("playback repair: ${a.jellyfinId} failed: ${it.message}", "tv") }.isSuccess
            if (landed) { ok++; Logger.info("playback repair: item=${a.jellyfinId} put back at ${a.positionMs}ms, unwatched (${a.source})", "tv") }
        }
        repairCandidatesFile?.let { p -> runCatching { platform.posix.rename(p, "$p.applied") } }
        repairMutex.withLock { repairCache = null }
        Logger.info("playback repair: $ok of ${plan.size} places put back (310/312)", "tv")
        return ok
    }

    /** Phase 219 (FR-219-4) — for `/api/health`. */
    suspend fun writerStats(): PlaybackWriter.Stats? = writer?.stats()

    /**
     * Security fix (2026-08-02 review, finding M4) — Detail/Browse/Home all gate on
     * `MediaItem.visibleTo(device)` (library allow-list + Jellyfin AllowedTags/BlockedTags), but
     * playback never did: every function below took the caller-supplied `jellyfinId` straight to
     * Jellyfin. Normally the device's own Jellyfin user token is the backstop, but [tvToken] can fall
     * back to the server admin token when that token is stale — so a Kids/library-restricted device
     * could, in that window, start/stop/mark-played *any* item in the library. Fail closed: an id
     * outside jellystructure's own catalog (nothing to check a policy against) is rejected too.
     */
    private suspend fun requireVisible(device: DeviceData, jellyfinId: String) {
        // resolveByJellyfinId only indexes top-level (movie/series) ids — playing an EPISODE is the
        // common case and needs the same series-episode scan MediaStore.resolvePlayTarget already
        // uses, or every episode play would be wrongly rejected as "not found".
        // DEB-11501 (FR-3) — an extra is seen exactly when its title is: it resolves to its title, and the title's `visibleTo` decides.
        val item = mediaStore.resolveByJellyfinId(jellyfinId)
            ?: mediaStore.allItems().firstOrNull { series -> series.episodes.any { it.jellyfinId == jellyfinId } }
            ?: mediaStore.resolveExtra(jellyfinId)?.first
        if (item == null || !item.visibleTo(device)) {
            throw PlaybackForbiddenException("Item not visible to this device")
        }
    }

    /**
     * Resolves a stream ticket for [jellyfinId]. Starts a Jellyfin playback session and
     * returns all the data the Ravilo player needs to stream directly from Jellyfin.
     *
     * R56: delivery is negotiated via Jellyfin PlaybackInfo with a DeviceProfile — Jellyfin decides
     * direct-play vs a server TranscodingUrl (e.g. for a burned-in image subtitle). Falls back to a
     * direct-play URL if PlaybackInfo is unavailable.
     */
    suspend fun startPlayback(
        device: DeviceData,
        jellyfinId: String,
        capabilities: ClientCapabilities,
        // R292 (FR-R292-2, dev review item 2) — the client's own position wins over Jellyfin's user data
        // when present: a return from the background must start where the engine stopped, not where a
        // stop that has not landed yet says. Null = an ordinary start.
        startPositionMsOverride: Long? = null,
        // R291 (FR-R291-1) — the viewer's remembered audio choice, resolved below against this file's own
        // track list (the one the ticket carries) and asked of Jellyfin on the FIRST negotiation.
        audioLanguage: String? = null,
        audioVariant: String? = null,
        // R343 (FR-R343-4/5) — this start is a finished series' Start over / one entry of a shuffle.
        startOver: Boolean = false,
        shuffle: Boolean = false,
        /** DEB-10059 (FR-3, FR-5) — the TV's Night sound switch. */
        nightSound: Boolean = false,
    ): StreamTicket {
        val requestedAtMs = playbackTracker.currentMs()   // DEB-4541 — a stop older than this request is an earlier play's
        var capabilities = capabilitiesForPlatform(capabilities, device.platform, configStore.current.ravilo.samsungDirectPlay)   // DEB-5506 (FR-46)
        requireVisible(device, jellyfinId)
        rememberCapabilities(device, capabilities)   // 309 (FR-309-6) — a phone can prewarm for this device later
        // Phase 218 (FR-218-8) — a receiver past `max_sessions` gets phase 182's 503 + Retry-After
        // (CastCeilingException → Server.kt StatusPages), never a spinner forever. A TV is never gated.
        castService?.checkCeiling(device, playbackTracker.activeDeviceObjects(), playbackTracker.activeDirectDeviceIds())
        // Phase 185 (FR-185-1) — every negotiation that reports at least one decode ceiling persists it,
        // regardless of what this particular file needs (ClientCapabilities always reports both
        // hevc/h264 ceilings together, not just the one this session happens to select).
        raviloDeviceService.recordDecodeCapabilities(
            device.deviceId, device.jellyfinUserId,
            capabilities.maxHevcBitrate.takeIf { it > 0 }?.toLong(),
            capabilities.maxH264Bitrate.takeIf { it > 0 }?.toLong(),
        )
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvTokenForClient(jellyfinBase, device)
            ?: throw JellyfinReauthRequiredException("This device's Jellyfin sign-in has expired — re-pair it to continue watching.")
        // Phase 110: this device's own Jellyfin identity — every call below presents it, so the
        // dashboard shows one correctly-named session per TV instead of one shared "Jellystructure"
        // session for all playback everywhere.
        val identity = JellyfinDeviceIdentity.forDevice(device)
        val playSessionId = playSessionIdFor(device, jellyfinId)

        // Resolve resume position from Jellyfin user-data
        val itemDetail = jellyfinClient.getItemDetail(jellyfinBase, token, device.jellyfinUserId, jellyfinId)
        // R306 (FR-R306-2) — a Played item starts at 0: the detail page says *Play Again* for it, and R185
        // already rules that Played wins over whatever position Jellyfin left on it. The client's own
        // position (R292's return from the background) still wins over both.
        val saved = itemDetail?.userData
        // R343 (FR-R343-8) — a screen's own start for the id a carried shuffle / Start over named counts as one.
        val screenCtx = if (!startOver && !shuffle) screenShuffles.forStart(device.deviceId, jellyfinId) else null
        val asShuffle = shuffle || screenCtx?.shuffled == true
        val asStartOver = startOver || screenCtx?.startOver == true
        // R343 — a shuffled entry and Start over start at 0:00 on any client (a return from the background still
        // carries its own position).
        // DEB-2205 (FR-7) — the client's own position yields to Jellyfin's when another app wrote the record since this
        // client's last stop. A Start over / shuffled start writes its own record, so it never takes this arm.
        val jellyfinWins = startPositionMsOverride != null && !asShuffle && !asStartOver &&
            jellyfinIsNewerThanClientStop(saved, playbackTracker.lastStopLandedAt(device, jellyfinId))
        val clientPositionMs = startPositionMsOverride.takeUnless { jellyfinWins }
        val startPositionTicks = resolveStartPositionTicks(clientPositionMs ?: (if (asShuffle || asStartOver) 0L else null), saved)
        val startPositionMs = startPositionTicks / TICKS_PER_MS
        val ignoredPositionTicks = saved?.takeIf { it.played }?.playbackPositionTicks?.takeIf { it > 0 }
        if (jellyfinWins)
            Logger.info("playback start: device=${device.deviceId} item=$jellyfinId Jellyfin's position ${startPositionMs}ms is newer than the client's (${startPositionMsOverride}ms) — Jellyfin's wins (DEB-2205 FR-7)", "tv")
        if (startPositionMsOverride == null && ignoredPositionTicks != null)
            Logger.info("playback start: device=${device.deviceId} item=$jellyfinId from 0 — played, so Jellyfin's ${ignoredPositionTicks / TICKS_PER_MS}ms is not a resume point (R306)", "tv")
        // R292 — one line per return, so a return that landed at the wrong place is readable from the log.
        if (clientPositionMs != null) Logger.info("playback start: device=${device.deviceId} item=$jellyfinId cut at ${startPositionMs}ms (the client's own position; Jellyfin held ${(itemDetail?.userData?.playbackPositionTicks ?: 0L) / TICKS_PER_MS}ms)", "tv")

        // DEB-11899 (a-title-shows-its-extras FR-10) — Jellyfin marks an extra played the moment this start reaches it; until the stop's write
        // lands, its card says what the viewer had before the play. Set before the start is sent, so no read sees the mark.
        mediaStore.resolveExtra(jellyfinId)?.second?.let { extra ->
            ExtraHolds.hold(device.jellyfinUserId, jellyfinId, played = saved?.played == true,
                positionMs = (saved?.playbackPositionTicks ?: 0L) / TICKS_PER_MS, durationMs = extra.runtimeMs ?: ((itemDetail?.runTimeTicks ?: 0L) / TICKS_PER_MS))
        }

        // Start a Jellyfin playback session so the server tracks Now Playing + resume
        jellyfinClient.startPlaybackSession(jellyfinBase, token, jellyfinId, startPositionTicks, jellyfinId, identity, playSessionId)

        // R56: negotiate delivery via PlaybackInfo + DeviceProfile. Jellyfin tells us whether the item
        // can direct-play; if not, it hands back a TranscodingUrl. Fall back to a direct-play URL.
        // Bug fix: [capabilities] used to be discarded here — an HDR10/HLG source always direct-played
        // regardless of what the device could actually display correctly (see deviceProfile()'s doc).
        // Phase 161: moved before buildSubtracks() below — it now needs to know `needsTranscode`.
        // R291 (FR-R291-1) — one resolver, the picker's own (TrackVariants.kt in :shared), on the list the
        // ticket will carry; a match becomes the negotiation's AudioStreamIndex exactly as a restream's does.
        // Phase 314c (FR-314-5) — the picture version: a device without dual-layer Dolby Vision gets the 8.1 version.
        val mediaSourceId = chooseMediaSource(itemDetail?.mediaSources.orEmpty(), null, decodesDolbyVisionEl(capabilities))
            ?.also { Logger.info("playback start: device=${device.deviceId} item=$jellyfinId version $it of ${itemDetail?.mediaSources?.size} (314)", "tv") }
        val wantedAudioIndex = audioLanguage?.let { lang ->
            val tracks = withEditionsOf(jellyfinId, buildAudioTracks(itemDetail, mediaSourceId))
            dev.jellystructure.shared.tv.resolveAudioChoice(lang, audioVariant, tracks.map { it.toVersionInput() })
                ?.let { tracks[it].index }
                ?.also { Logger.info("playback start: device=${device.deviceId} item=$jellyfinId audio $lang/${audioVariant ?: "-"} → stream $it (R291)", "tv") }
        }
        // R379 (owner, 2026-10-08) — on a device without a platform AC-3/E-AC-3 decoder those codecs leave the declared
        // list. 314's added copy is chosen against that narrowed list (an AAC copy then plays directly, no encode at all).
        val platformAudio = forPlatformAudio(capabilities)
        // Phase 314 (FR-314-5) — a track jellystructure added is the same audio as its source: a device that can't decode
        // the stream that would play gets the added copy of the same language (a cast becomes a copy, not an audio
        // encode). Nothing changes for a file without one, nor for a device that decodes the original.
        val copyIndex = dev.jellystructure.filefix.copyForDevice(
            itemDetail?.mediaStreams.orEmpty().filter { it.type.equals("Audio", ignoreCase = true) }
                .map { dev.jellystructure.filefix.JellyfinAudio(it.index, it.codec, it.language, it.title, it.isDefault) },
            wantedAudioIndex, platformAudio.audioCodecs,
        )?.also { Logger.info("playback start: device=${device.deviceId} item=$jellyfinId audio → stream $it, the added copy this device plays (314)", "tv") }
        // R379 — an AC-3 track it can't decode is re-encoded, in MPEG-TS as every other transcode for this app (DEB-10047:
        // Jellyfin's fMP4 does not start on Media3); every use below sees the same narrowed capabilities.
        // DEB-3642 (FR-3, FR-4) — the file's own checks: an audio track that holds no packets is never asked for, and a broken header is never direct-played.
        val ghosts = ghostFactsOf(jellyfinId)
        val (pickedCaps, askedAudio) = forAudioPick(capabilities, device, itemDetail, mediaSourceId, ghosts,
            realAudioFor(jellyfinId, ghosts, copyIndex ?: wantedAudioIndex) { buildAudioTracks(itemDetail, mediaSourceId) })   // DEB-5916, DEB-6101 (FR-44)
        capabilities = pickedCaps
        val negotiatedCaps = forPlatformAudio(capabilities)
        if (negotiatedCaps !== capabilities) Logger.info("playback start: device=${device.deviceId} item=$jellyfinId no platform ${missingPlatformAudio(capabilities).joinToString("/")} decoder — those are re-encoded (R379)", "tv")
        // 308 (FR-308-4) — direct play only when the file fits what this device has measured its path to carry: the
        // measured budget joins Phase 177's MaxStreamingBitrate, so a file above it is transcoded (and gets the ladder).
        val measuredBps = measuredThroughputOf(device)
        // 309 (FR-309-1/-8, owner decisions 3/4) — what this device has shown it can take caps the negotiation: a file
        // above it is transcoded (and gets the ladder; an audio-only transcode's picture is re-encoded), one under it
        // direct-plays. No record: a player that climbs takes files up to 8 Mbps directly; one that can't is not capped.
        val take = takeOf(device)
        val cap = negotiationCap(capabilities.hlsAdaptive, take, device.isTvApp)
        // DEB-10059 (FR-5) — Night sound that can apply turns direct play off, the DEB-3642 FR-4 lever: Jellyfin then copies the picture where it can.
        val nightWhyNot = if (nightSound) nightSoundWhyNot(jellyfinId, negotiatedCaps) else null
        val night = nightSound && nightWhyNot == null
        val playbackInfo = jellyfinClient.getPlaybackInfo(jellyfinBase, token, device.jellyfinUserId, jellyfinId, capabilities = negotiatedCaps, identity = identity, mediaSourceId = mediaSourceId ?: jellyfinId, audioStreamIndex = askedAudio, throughputCapBps = cap, decodeFailed = decodeFailedOf(device), noDirect = ghosts.noDirect || night)
        val source = playbackInfo?.mediaSources?.firstOrNull()
        val needsTranscode = source != null && !source.supportsDirectPlay && source.transcodingUrl != null
        Logger.info("playback start: device=${device.deviceId} item=$jellyfinId takes ${take?.let { "${it / 1000}k" } ?: "no record"}" +
            "${measuredBps?.let { " (measured ${it / 1000}k)" } ?: ""} → cap ${cap?.let { "${it / 1000}k" } ?: "none"} (309) ${nightSoundWords(nightSound, nightWhyNot)} (DEB-10059 FR-5)", "tv")
        // Phase 180 (FR-180-2) — Jellyfin's OWN play-session id, distinct from playSessionIdFor()'s
        // bookkeeping id below; this is the one stopActiveEncoding needs. Null when PlaybackInfo itself
        // was unavailable (source == null, plain direct-play-URL fallback) — nothing to ever release.
        val jellyfinPlaySessionId = playbackInfo?.playSessionId
        Logger.info(
            "PlaybackInfo: item=$jellyfinId directPlay=${source?.supportsDirectPlay} transcode=$needsTranscode" +
                (channelLimit(negotiatedCaps)?.let { " maxAudioChannels=$it" } ?: ""),
            "tv",
        )

        // Build the subtitle list from Jellyfin's MediaStreams for THIS playable item. Phase 161 / R209:
        // only sideload/burn a text-or-PGS subtitle when the file is actually transcoding OR the client
        // hasn't confirmed it can render embedded container subs — on a direct-played file, a client
        // that CAN (embedContainerSubs=true) already gets that exact stream natively from the container
        // (MatroskaExtractor), so sideloading/burning it too used to double-deliver it (see
        // buildSubtracks' own doc).
        val embedContainerSubs = !needsTranscode && negotiatedCaps.supportsEmbeddedTextSubs
        val subtitles = buildSubtracks(itemDetail, jellyfinId, jellyfinBase, token, embedContainerSubs, embedWebvttSubs = negotiatedCaps.supportsEmbeddedWebvttSubs, hlsSubtitles = negotiatedCaps.hlsOnly && negotiatedCaps.hlsSubtitles)

        // Audio-track metadata (R46): the player labels embedded audio from the container, which often
        // lacks a track title — so carry Jellyfin's rich DisplayTitle (e.g. "Synstolkning") through the
        // ticket. Order matches the container's audio-stream order so the player can map by index; phase 314's
        // sidecars come after the container's tracks, with their URL for a client that opens them.
        val audio = ticketAudio(itemDetail, jellyfinId, needsTranscode, capabilities, mediaSourceId)

        // Phase 239 (FR-239-5) — on a transcode this is **Jellyfin's own** URL, verbatim from
        // PlaybackInfo's `TranscodingUrl`. Measured from a real PlaybackInfo on 12.1.0 (2026-09-20):
        // Jellyfin templates `ApiKey=`, the same parameter `withJellyfinToken` emits (matched
        // case-insensitively, no underscore) — so the server is not handing out URLs it will refuse to
        // authenticate. See [streamUrlFor].
        val streamUrl = streamUrlFor(jellyfinBase, jellyfinId, token, identity, source?.transcodingUrl?.takeIf { needsTranscode }, negotiatedCaps, mediaSourceId)

        // R343 / R347 — what the stop and the 5 % trigger need about this item, kept for the session. The
        // position before a shuffle is Jellyfin's as it stood (a Played item has no resume point: 0, R306).
        val facts = factsOf(jellyfinId)
        val plan = SessionPlan(
            startOverSeriesId = facts?.seriesJellyfinId?.takeIf { asStartOver },
            durationMs = facts?.finishMs?.takeIf { it > 0 } ?: ((itemDetail?.runTimeTicks ?: 0L) / TICKS_PER_MS),   // DEB-3642 (FR-7) — 90 % of where the content ends
            creditsStartMs = facts?.creditsStartMs,
            shuffle = asShuffle,
            priorPositionMs = if (saved?.played == true) 0L else (saved?.playbackPositionTicks ?: 0L) / TICKS_PER_MS,
            // R375 (FR-R375-6) — an episode's date and watched flag before this play, and a shuffle's series anchor.
            priorLastPlayed = saved?.lastPlayedDate?.takeIf { facts?.seriesJellyfinId != null },
            watchedAtStart = saved?.played == true && facts?.seriesJellyfinId != null,
            playedAtStart = saved?.played,   // 310 (dev review item 7) — null when Jellyfin's user data was unavailable
            anchorLastPlayed = facts?.seriesJellyfinId?.takeIf { asShuffle }?.let { sid -> anchorDateFor?.invoke(device.jellyfinUserId, sid) },
        )
        val key = PlaybackKey(device.deviceId, jellyfinId)
        plansMutex.withLock { plans[key] = plan; clearLatched.remove(key); clearJobs.remove(key) }
        if (asStartOver || asShuffle) Logger.info("playback start: device=${device.deviceId} item=$jellyfinId startOver=$asStartOver shuffle=$asShuffle prior=${plan.priorPositionMs}ms (R343)", "tv")

        val startResult = playbackTracker.started(device, jellyfinId, startPositionMs, jellyfinPlaySessionId, requestedAtMs = requestedAtMs)
        // DEB-5647 (FR-313-21) — a start of another item ends the stream the device's last stop kept warm.
        encoder.stopKeptWarmExcept(device.deviceId, jellyfinId)

        // Phase 180 (FR-180-1) — a still-active earlier session for this exact (device, item) key is
        // being replaced without an intervening stop; release it too, or its encode leaks forever (this
        // is the "new session superseding an older one" convergence path). NonCancellable: this request's
        // own connection is alive and its response doesn't depend on this, but it must still complete
        // even if something upstream tears the request coroutine down before we return.
        startResult.superseded?.let { old ->
            withContext(NonCancellable) {
                // Phase 312 — the same item keeps playing here: free the old encode, send Jellyfin no stop.
                if (old.jellyfinPlaySessionId != jellyfinPlaySessionId) deferSupersededRelease(device, jellyfinId, old.jellyfinPlaySessionId, jellyfinPlaySessionId, "supersede")
            }
        }

        // R368 (FR-R368-2) — the session: joins the one on this (device, lane) or starts one; its id rides the ticket.
        val sessionId = if (startResult.stopAlreadyArrived) null else runCatching {
            sessions?.onStart(device, jellyfinId, startPositionMs, jellyfinPlaySessionId, plan = plan, directPlay = !needsTranscode)
        }.onFailure { Logger.warn("Playback sessions: start failed: ${it.message}", "tv") }.getOrNull()
        // DEB-2205 (FR-8) — this play's own QoE row, from here on (the encoder's summary is filed under it too).
        if (!startResult.stopAlreadyArrived) noteQoePlayKey(key, qoePlayKey(sessionId, playSessionIdFor(device, jellyfinId), nowMs()))

        if (startResult.stopAlreadyArrived) {
            // Phase 180 (FR-180-3) — a stop for this exact key already arrived while we were still
            // negotiating (R218's abandon-during-negotiation case): the viewer already left. Tear down
            // what we just minted immediately rather than leaving it live for however long it takes
            // something else to notice. NonCancellable because the client that would have awaited this
            // response is, by definition, already gone — its connection may already be closing.
            //
            // FR-180-4 — started() above already wrote this session into `active` (that write is what
            // lets a LATER started() call detect a genuine supersede); undo it via the same stopped()
            // every other exit path uses, or the abandoned session would briefly read as live to
            // anyActive()/nowPlaying() despite already being known-abandoned.
            withContext(NonCancellable) {
                playbackTracker.stopped(device, jellyfinId)
                releaseAbandoned(device, jellyfinId, jellyfinPlaySessionId, startResult.stoppedAtMs, "abandoned")
            }
        }

        return withRenditions(StreamTicket(
            jellyfinBaseUrl = jellyfinBase,
            // R271 — empty, never the token. See StreamTicket.accessToken's own doc for why the field
            // still exists at all.
            accessToken = "",
            itemId = jellyfinId,
            container = "mkv", // conservative; Jellyfin transcodes if needed
            directPlay = !needsTranscode,
            hlsUrl = streamUrl, // direct-play URL or a Jellyfin TranscodingUrl per PlaybackInfo
            startPositionMs = startPositionMs,
            subtitles = subtitles,
            audio = audio,
            trickplayUrl = null,
            expiresAt = nowMs() + TICKET_TTL_MS,
            // Phase 253 (FR-253-2) — which audio a single-audio (transcoded) stream carries.
            audioStreamIndex = if (needsTranscode) carriedAudioIndex(source?.transcodingUrl, null) else null,
            sessionId = sessionId,   // R368 (dev review item 8)
            versions = ticketVersions(itemDetail?.mediaSources.orEmpty(), mediaSourceId),   // phase 314c
            mediaSourceId = mediaSourceId,
            // DEB-2205 (FR-4) — a direct play tells a client that watches its own decode health how big its stream is.
            streamBps = if (!needsTranscode && capabilities.reportsDecodeHealth) fileStreamBpsOf(jellyfinId) else null,
            scrubPreviews = scrubPreviewsFor(itemDetail, jellyfinId, mediaSourceId, device, restart = true),   // DEB-5849 (FR-2), DEB-8858 (FR-7)
        ), negotiatedCaps, jellyfinBase, jellyfinId, token, identity, jellyfinPlaySessionId, abandoned = startResult.stopAlreadyArrived, device = device,
            sourceVideoBps = source?.videoBitrate(), measuredBps = measuredBps, take = take,
            sourceVideoCodec = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.codec,
            sourceVideoRange = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.videoRangeType,
            sourceWidth = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.width,
            sourceHeight = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.height,
            sourceFrameRate = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.frameRate,
            audioBps = audioBitratesOf(itemDetail, mediaSourceId), nightSound = night)
    }

    /**
     * R381 (FR-R381-7) — the next item's stream, prepared ahead of time (the player prefetches its first seconds at the
     * credits) with **none** of a start's side effects: nothing is reported to Jellyfin (no `/Sessions/Playing`, so its
     * *now playing* never switches while the current item still plays, and no stop can follow from it), no R368 session
     * moves, no tracker or heartbeat, no plan, no encode, no composed master. The real start, with all of them, is the
     * ordinary [startPlayback] when the item actually begins.
     *
     * The same gate as a start ([requireVisible]: library ACL and kids rules), the same negotiation (PlaybackInfo with the
     * device's capabilities and 308's measured budget), so a direct play here is a direct play at the start. A transcode
     * is answered `directPlay = false`, no URL: a transcoded next item is not preloaded until 309's early encode or 313's
     * encoder exists (owner, 2026-10-08).
     */
    suspend fun preparePlayback(device: DeviceData, jellyfinId: String, capabilities: ClientCapabilities, nightSound: Boolean = false): dev.jellystructure.shared.tv.PreparedStream {
        val capabilities = capabilitiesForPlatform(capabilities, device.platform, configStore.current.ravilo.samsungDirectPlay)   // DEB-5506 (FR-46)
        requireVisible(device, jellyfinId)
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvTokenForClient(jellyfinBase, device)
            ?: throw JellyfinReauthRequiredException("This device's Jellyfin sign-in has expired — re-pair it to continue watching.")
        val identity = JellyfinDeviceIdentity.forDevice(device)
        val itemDetail = jellyfinClient.getItemDetail(jellyfinBase, token, device.jellyfinUserId, jellyfinId)
        val startPositionMs = resolveStartPositionTicks(null, itemDetail?.userData) / TICKS_PER_MS
        // R379 — the same narrowing as a start: an AC-3 episode on a device without the decoder is a transcode, so it is
        // not preloaded (R381's owner decision 2).
        val ghosts = ghostFactsOf(jellyfinId)   // DEB-3642 (FR-3, FR-4) — a broken header is not preloaded as a direct play either
        val (pickedCaps, askedAudio) = forAudioPick(capabilities, device, itemDetail, null, ghosts, realAudioFor(jellyfinId, ghosts, null) { buildAudioTracks(itemDetail) })   // DEB-5916, DEB-6101 (FR-44)
        val negotiatedCaps = forPlatformAudio(pickedCaps)
        // DEB-10059 (FR-4, FR-5) — the start will be negotiated with Night sound's lever, so the preparation is too: a play that becomes a transcode is not preloaded.
        val night = nightSoundFor(nightSound, "playback prepare", device, jellyfinId, negotiatedCaps)
        val playbackInfo = jellyfinClient.getPlaybackInfo(jellyfinBase, token, device.jellyfinUserId, jellyfinId, capabilities = negotiatedCaps,
            identity = identity, audioStreamIndex = askedAudio, throughputCapBps = negotiationCap(capabilities.hlsAdaptive, takeOf(device), device.isTvApp), decodeFailed = decodeFailedOf(device),   // 309 — the start's own cap
            noDirect = ghosts.noDirect || night)
        val source = playbackInfo?.mediaSources?.firstOrNull()
        val direct = source != null && (source.supportsDirectPlay || source.transcodingUrl == null)
        Logger.info("playback prepare: device=${device.deviceId} item=$jellyfinId directPlay=$direct from ${startPositionMs}ms (R381, nothing reported)", "tv")
        return dev.jellystructure.shared.tv.PreparedStream(
            itemId = jellyfinId,
            directPlay = direct,
            url = if (direct) streamUrlFor(jellyfinBase, jellyfinId, token, identity, null, negotiatedCaps) else null,
            startPositionMs = startPositionMs,
            expiresAt = nowMs() + PREPARED_TTL_MS,
        )
    }

    /** 309 (FR-309-6) — each device's capabilities from its last start, so a phone can prewarm for its Cast receiver. */
    private val lastCapabilities = kotlin.concurrent.AtomicReference<Map<String, ClientCapabilities>>(emptyMap())

    /** DEB-4061 (DEB-3995 FR-4) — what this device declared at its last start, for the download options. Null before any. */
    internal fun capabilitiesOf(device: DeviceData): ClientCapabilities? = lastCapabilities.value[device.deviceId]

    /**
     * DEB-4061 (DEB-3995 FR-4) — a title's text subtitle tracks as WebVTT URLs, the ones a start would sideload (the same offer
     * filter, the same extraction of an embedded track), for a download to save. Nothing is reported to anyone.
     */
    internal suspend fun textSubtitleTracks(itemDetail: JellyfinItemDetail?, jellyfinId: String, jellyfinBase: String, token: String): List<SubTrack> =
        buildSubtracks(itemDetail, jellyfinId, jellyfinBase, token, embedContainerSubs = false, hlsSubtitles = false)
            .filter { it.deliveryMethod == "external" && it.url != null }

    /**
     * DEB-4062 (DEB-3995 FR-4) — the smaller copies of [jellyfinId] this server offers a phone that declared [caps]: the encoder's 1080p /
     * 720p / 480p rung for its codec family, each only when the encoder would serve the file, the file is that tall and the estimate is
     * under [CLEARLY_SMALLER] of the choice above it (the original, then the last copy listed) (null: Jellyfin gave no size, nothing to compare, nothing offered). Asks nobody and
     * places nothing: what is playing now never hides a choice.
     */
    internal suspend fun downloadCopies(
        device: DeviceData, itemDetail: JellyfinItemDetail?, mediaSourceId: String?, jellyfinId: String, caps: ClientCapabilities, originalBytes: Long?,
    ): List<dev.jellystructure.shared.tv.DownloadOption> {
        originalBytes ?: return emptyList()
        val file = localFileOf(jellyfinId) ?: return emptyList()
        val durationMs = file.encoderMs?.takeIf { it > 0 } ?: return emptyList()
        val ghosts = ghostFactsOf(jellyfinId)
        val video = streamsOf(itemDetail, mediaSourceId).firstOrNull { it.type.equals("Video", ignoreCase = true) }
        val range = video?.videoRangeType
        val source = encoderSourceOf(file.first, durationMs, file.tracks, range, ghosts.empty, video?.frameRate) ?: return emptyList()
        if (encoder.reasonNotServed(source, device.kind) != null) return emptyList()
        // The one audio a copy carries: the file's default real track, in the family a play would give it.
        val real = buildAudioTracks(itemDetail, mediaSourceId).filter { it.index !in ghosts.empty }
        val carried = real.firstOrNull { it.isDefault } ?: real.firstOrNull()
        val audioBps = carried?.let {
            audioBitrate(audioRenditionFor(0, 0, audioFamilyFor(it.codec, caps.platformAudioDecoders), it.codec, it.channels, caps.maxAudioChannels,
                audioBitratesOf(itemDetail, mediaSourceId)[it.index], it.language, it.label, true))
        } ?: 0L
        val estimates = DOWNLOAD_COPIES.mapNotNull { (quality, box) ->
            val (_, rung) = downloadRung(caps, source, box) ?: return@mapNotNull null
            Triple(quality, box, downloadEstimateBytes(rung.videoBps, audioBps, durationMs))
        }
        return clearlySmallerCopies(estimates, originalBytes).map { (quality, box, bytes) ->
            dev.jellystructure.shared.tv.DownloadOption(quality = quality, height = box, bytes = bytes, exact = false)
        }
    }

    /**
     * DEB-4062 / DEB-4256 (DEB-3995 FR-4, FR-6) — the plan of one smaller copy: [box]'s rung and one audio, the one a play would pick (the
     * viewer's remembered [audioLanguage] / [audioVariant], else the file's default), placed on a card by a play's budget, the cards tried
     * in the reverse of a play's order. Null with the reason when the encoder cannot make it now (`no encoder slot free…` is the
     * `encoder_full` wait, anything else `unavailable`).
     */
    internal suspend fun downloadPlanFor(
        device: DeviceData, itemDetail: JellyfinItemDetail?, mediaSourceId: String?, jellyfinId: String, caps: ClientCapabilities, box: Int,
        audioLanguage: String?, audioVariant: String?,
    ): Pair<EncoderPlan?, String> {
        val file = localFileOf(jellyfinId) ?: return null to "file not on this server's disk"
        val audio = withEditionsOf(jellyfinId, buildAudioTracks(itemDetail, mediaSourceId))
        val wanted = audioLanguage?.let { lang ->
            dev.jellystructure.shared.tv.resolveAudioChoice(lang, audioVariant, audio.map { it.toVersionInput() })
                ?.let { audio[it].index }
        }
        val ghosts = ghostFactsOf(jellyfinId)
        val asked = realAudioFor(jellyfinId, ghosts, wanted) { audio }
        val video = streamsOf(itemDetail, mediaSourceId).firstOrNull { it.type.equals("Video", ignoreCase = true) }
        val range = video?.videoRangeType
        return encoder.planFor(downloadCaps(caps), device.kind, file.first, file.encoderMs, file.tracks, audio, asked,
            takeBps = null, noRecord = false, sourceVideoRange = range, platform = device.platform,
            audioBps = audioBitratesOf(itemDetail, mediaSourceId), boxLimit = box, emptyStreams = ghosts.empty, cardsLastFirst = true, sourceFrameRate = video?.frameRate)
    }

    /**
     * DEB-5916 (DEB-5503, FR-44) — a Samsung whose chosen audio is not the file's default track is negotiated as `hls_only`: its in-file
     * audio switch is unreliable, so the answer is our ladder carrying that audio. [asked] is the track the negotiation asks Jellyfin for.
     * Every other platform, and a Samsung on its default track, keeps [caps].
     */
    private fun forAudioPick(caps: ClientCapabilities, device: DeviceData, itemDetail: JellyfinItemDetail?, mediaSourceId: String?, ghosts: GhostFacts, asked: Int?): Pair<ClientCapabilities, Int?> {
        if (device.platform != "tizen" || caps.hlsOnly) return caps to asked
        val tracks = buildAudioTracks(itemDetail, mediaSourceId)
        val negotiated = capabilitiesForPlatform(caps, device.platform, true, audioIsOffDefault(tracks, ghosts.empty, asked))
        // DEB-6101 (FR-44) — a direct ticket carries the default track: an added copy of it asks for the default itself.
        return negotiated to if (negotiated.hlsOnly) asked else directAudioIndex(tracks, ghosts.empty, asked)
    }

    private fun rememberCapabilities(device: DeviceData, caps: ClientCapabilities) {
        while (true) {
            val old = lastCapabilities.value
            val next = (old + (device.deviceId to caps)).let { m -> if (m.size > 100) m.entries.drop(m.size - 100).associate { it.toPair() } else m }
            if (lastCapabilities.compareAndSet(old, next)) return
        }
    }

    /**
     * 309 (FR-309-6, owner 2026-10-07/08) — the viewer has been on [jellyfinId]'s detail page for more than 2 s: start
     * the encode Play would start, so a transcode's first frame is there at once. Only our own encoder warms (one job,
     * every rung, adopted by Play when it matches; Jellyfin's per-rung jobs never do). Nothing is reported to Jellyfin
     * (no `/Sessions/Playing`, no transcode job), no R368 session, no tracker, no R291 rendition job. A direct play has
     * nothing to warm. With [castDeviceId] the encode is made for that Cast device's receiver (its own capabilities,
     * its own record), the one that will play it.
     */
    suspend fun prewarmPlayback(
        device: DeviceData, jellyfinId: String, capabilities: ClientCapabilities,
        audioLanguage: String? = null, audioVariant: String? = null, castDeviceId: String? = null,
        /** DEB-10059 (FR-4, FR-6) — the warm plan is the play's: with Night sound, its renditions carry the filter, or Play would not adopt it. */
        nightSound: Boolean = false,
    ): dev.jellystructure.shared.tv.PrewarmResult {
        fun none(why: String) = dev.jellystructure.shared.tv.PrewarmResult("none", why)
        val capabilities = capabilitiesForPlatform(capabilities, device.platform, configStore.current.ravilo.samsungDirectPlay)   // DEB-5506 (FR-46)
        requireVisible(device, jellyfinId)
        if (!configStore.current.encoder.enabled) return none("encoder off")
        // The device that will play: this one, or the receiver the phone casts to.
        val target = if (castDeviceId == null) device else {
            val receiverId = sessions?.receiversByCastDevice()?.get(castDeviceId) ?: return none("no receiver known for that Cast device yet")
            raviloDeviceService.listSessions(receiverId).firstOrNull { it.jellyfinUserId == device.jellyfinUserId } ?: return none("receiver not signed in")
        }
        val baseCaps = if (castDeviceId == null) capabilities else lastCapabilities.value[target.deviceId] ?: return none("receiver capabilities not known yet")
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvTokenForClient(jellyfinBase, target) ?: return none("sign-in expired")
        val identity = JellyfinDeviceIdentity.forDevice(target)
        val itemDetail = jellyfinClient.getItemDetail(jellyfinBase, token, target.jellyfinUserId, jellyfinId)
        val startPositionMs = resolveStartPositionTicks(null, itemDetail?.userData) / TICKS_PER_MS
        val audio = withEditionsOf(jellyfinId, buildAudioTracks(itemDetail))
        val wantedAudioIndex = audioLanguage?.let { lang ->
            dev.jellystructure.shared.tv.resolveAudioChoice(lang, audioVariant, audio.map { it.toVersionInput() })
                ?.let { audio[it].index }
        }
        val take = takeOf(target)
        val ghosts = ghostFactsOf(jellyfinId)   // DEB-3642 — the warm plan must be the play's: the same real tracks, the same route
        val (caps, askedAudio) = forAudioPick(baseCaps, target, itemDetail, null, ghosts, realAudioFor(jellyfinId, ghosts, wantedAudioIndex) { audio })   // DEB-5916, DEB-6101 (FR-44)
        val night = nightSoundFor(nightSound && castDeviceId == null, "playback prewarm", target, jellyfinId, caps)   // DEB-10059 (FR-5) — a cast never carries it
        val playbackInfo = jellyfinClient.getPlaybackInfo(jellyfinBase, token, target.jellyfinUserId, jellyfinId, capabilities = caps, identity = identity,
            audioStreamIndex = askedAudio, throughputCapBps = negotiationCap(caps.hlsAdaptive, take, target.isTvApp), decodeFailed = decodeFailedOf(target), noDirect = ghosts.noDirect || night)
        val source = playbackInfo?.mediaSources?.firstOrNull() ?: return none("no PlaybackInfo")
        if (source.supportsDirectPlay || source.transcodingUrl == null) return dev.jellystructure.shared.tv.PrewarmResult("direct")
        val master = source.transcodingUrl
        val video = source.mediaStreams.firstOrNull { it.type.equals("Video", ignoreCase = true) }
        if (!reencodesVideo(master, video?.codec, video?.videoRangeType, video?.width, video?.height, sourceHasVideoBitrate = source.videoBitrate() != null)) {   // DEB-10253
            // DEB-4541 (FR-1) — a copied picture the play would send to our ladder is warmed like any other; a proven path keeps Jellyfin's copy.
            val copyAudioBps = queryParam(master, "AudioBitrate")?.toLongOrNull() ?: 192_000L
            val copy = source.videoBitrate()?.let { it + copyAudioBps }
            if (!caps.hlsAdaptive || !videoCopyRoute(take, copy, stallHoldOf(target)).toLadder) return none("the picture is copied (no encode to warm)")
        }
        val file = localFileOf(jellyfinId) ?: return none("file not on this server's disk")
        val subs = buildSubtracks(itemDetail, jellyfinId, jellyfinBase, token, embedContainerSubs = false, hlsSubtitles = caps.hlsOnly && caps.hlsSubtitles)
        val ticketLike = StreamTicket(jellyfinBaseUrl = jellyfinBase, accessToken = "", itemId = jellyfinId, container = "mkv", directPlay = false,
            hlsUrl = master, startPositionMs = startPositionMs, subtitles = subs, audio = audio, trickplayUrl = null, expiresAt = nowMs() + TICKET_TTL_MS,
            scrubPreviews = scrubPreviewsFor(itemDetail, jellyfinId, chooseMediaSource(itemDetail?.mediaSources.orEmpty(), null, decodesDolbyVisionEl(caps))))   // DEB-5849 (FR-2)
        // R291 (FR-R291-13) — the same offer the play will make, or the warm plan would differ from the play's and
        // adoptPrewarm would throw the warm encode away on every cast.
        val (plan, why) = encoder.planFor(withReceiverRenditions(target.kind, caps), target.kind, file.first, file.encoderMs, file.tracks, audio, carriedAudioIndex(master, askedAudio),
            takeBps = take, noRecord = take == null, sourceVideoRange = video?.videoRangeType, emptyStreams = ghosts.empty,
            subtitles = encoderSubtitlesOf(ticketLike, jellyfinBase, jellyfinId, token), platform = target.platform,
            audioBps = audioBitratesOf(itemDetail, null), stallCapped = stallCappedOf(target), stallHold = stallHoldOf(target),
            boxLimit = sizeCapRungBox(master, video?.codec, video?.videoRangeType, video?.width, video?.height, caps.maxH264Width, caps.maxH264Height),
            evict = false, forDevice = target.deviceId, forItem = jellyfinId, sourceFrameRate = video?.frameRate,   // DEB-5685 (FR-313-23) — a prewarm stops nothing and is never trimmed
            nightSound = night)
        plan ?: return none(why)
        encoder.prewarm(plan, target.deviceId, jellyfinId, (startPositionMs / ENCODER_SEGMENT_MS).toInt(), nowMs() + PREWARM_TTL_MS)
        return dev.jellystructure.shared.tv.PrewarmResult("warm")
    }

    /** 309 — the viewer left the detail page without pressing Play: the warm encode stops at once (owner). */
    suspend fun cancelPrewarm(device: DeviceData, jellyfinId: String, castDeviceId: String? = null) {
        val targetId = if (castDeviceId == null) device.deviceId else sessions?.receiversByCastDevice()?.get(castDeviceId) ?: return
        val n = encoder.cancelPrewarm(targetId, jellyfinId)
        if (n > 0) Logger.info("encoder: prewarm cancelled device=$targetId item=$jellyfinId — the viewer left the page (309)", "tv")
    }

    /**
     * Phase 279 (FR-279-6) — one song. The same session machinery as a film (Jellyfin's Now Playing, progress, stop,
     * `PlayCount` / `LastPlayedDate`, phase 180's teardown), negotiated with [audioDeviceProfile]: direct play for what
     * the phone declared, else an HLS/AAC stream (WMA). The caller has already checked the viewer may see the song
     * (275's library rule — [requireVisible] only knows films). Not gated by 218's ceiling: that is cast-only by
     * construction (dev review 3). A song always starts at 0 unless the phone says where (Jellyfin keeps no music
     * position; a resumed queue carries its own).
     */
    private val songLineFigure = SongLineFigure()

    suspend fun startMusicPlayback(device: DeviceData, trackId: String, capabilities: ClientCapabilities, startPositionMs: Long? = null,
                                   /** R368 (dev review item 4) — the book this part belongs to: the session's kind is `audiobook`. */
                                   bookId: String? = null,
                                   /** DEB-5531 (FR-279-12) — the caller's address; a song's line figure counts only from the same one. */
                                   clientAddress: String? = null): StreamTicket {
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvTokenForClient(jellyfinBase, device)
            ?: throw JellyfinReauthRequiredException("This device's Jellyfin sign-in has expired — sign in again to continue listening.")
        val identity = JellyfinDeviceIdentity.forDevice(device)
        val playSessionId = playSessionIdFor(device, trackId)
        val startMs = (startPositionMs ?: 0L).coerceAtLeast(0L)
        // DEB-6454 (FR-279-13) — a start that joins the device's live play of this item (a reload the engine made itself, or a
        // re-ask) is the same Jellyfin play: it posts no second start, and the /Sessions/Playing* id stays the one Jellyfin holds.
        if (!playbackTracker.hasLiveStart(device, trackId)) {
            jellyfinClient.startPlaybackSession(jellyfinBase, token, trackId, startMs * TICKS_PER_MS, trackId, identity, playSessionId)
        }
        val info = jellyfinClient.getPlaybackInfo(jellyfinBase, token, device.jellyfinUserId, trackId, capabilities = capabilities, identity = identity, audio = true,
            audioMaxBps = if (bookId == null && clientAddress != null) songLineFigure.capFor(device.deviceId, clientAddress, nowMs()) else null)
        val source = info?.mediaSources?.firstOrNull()
        val needsTranscode = source != null && !source.supportsDirectPlay && source.transcodingUrl != null
        val jellyfinPlaySessionId = info?.playSessionId
        Logger.info("PlaybackInfo (music): item=$trackId directPlay=${source?.supportsDirectPlay} transcode=$needsTranscode", "tv")
        // 286 (FR-286-8) — a speaker counts against the cast ceiling only while it converts (a WMA); a direct-played
        // MP3 is a file download and never does.
        if (needsTranscode) castService?.checkCeiling(device, playbackTracker.activeDeviceObjects(), playbackTracker.activeDirectDeviceIds())
        val url = if (needsTranscode) source?.transcodingUrl!!.let { withChannelLimit(if (it.startsWith("http")) it else "$jellyfinBase$it", capabilities) }
            else withJellyfinToken("$jellyfinBase/Audio/$trackId/stream?Static=true&MediaSourceId=$trackId&DeviceId=${identity.deviceId}", token)
        val startResult = playbackTracker.started(device, trackId, startMs, jellyfinPlaySessionId, directPlay = !needsTranscode)
        startResult.superseded?.let { old -> withContext(NonCancellable) {
            if (old.jellyfinPlaySessionId != jellyfinPlaySessionId) deferSupersededRelease(device, trackId, old.jellyfinPlaySessionId, jellyfinPlaySessionId, "music-supersede")
        } }
        if (startResult.stopAlreadyArrived) withContext(NonCancellable) {
            playbackTracker.stopped(device, trackId)
            releaseAbandoned(device, trackId, jellyfinPlaySessionId, startResult.stoppedAtMs, "music-abandoned")
        }
        // R368 (FR-R368-2) — one session per queue: a song boundary joins the session the last song left held.
        val sessionId = if (startResult.stopAlreadyArrived) null else runCatching {
            sessions?.onStart(device, trackId, startMs, jellyfinPlaySessionId, bookId = bookId, directPlay = !needsTranscode,
                kindHint = if (bookId != null) SessionKind.AUDIOBOOK else SessionKind.MUSIC)
        }.onFailure { Logger.warn("Playback sessions: start failed: ${it.message}", "tv") }.getOrNull()
        return StreamTicket(
            jellyfinBaseUrl = jellyfinBase,
            accessToken = "",   // R271 — present and empty, never the token
            itemId = trackId,
            container = source?.container ?: "audio",
            directPlay = !needsTranscode,
            hlsUrl = url,
            startPositionMs = startMs,
            expiresAt = nowMs() + TICKET_TTL_MS,
            sessionId = sessionId,
        )
    }

    /** [volumePercent]/[muted] — R357 (FR-R357-2): the player's volume as its report carried it, forwarded to
     *  Jellyfin's session (`PlayState.VolumeLevel`/`IsMuted`); null leaves Jellyfin's body as it always was. */
    suspend fun reportProgress(device: DeviceData, jellyfinId: String, positionMs: Long, isPaused: Boolean,
                               volumePercent: Int? = null, muted: Boolean? = null,
                               /** R368 (dev review item 8) — the ticket's session; absent ⇒ matched by (device, item). */
                               sessionId: String? = null,
                               /** R368 (FR-R368-12) — the book, when [jellyfinId] is one of its parts: the session is
                                *  then found by the book whatever part it is on, never minted beside it. */
                               bookId: String? = null,
                               /** DEB-3034 (FR-3, FR-7) — a song's wait and what sent a pause: the session's timeline only. */
                               waiting: Boolean? = null, waitDetail: String? = null, pauseBy: String? = null,
                               /** DEB-5531 (FR-279-12) — the caller's address, kept with a song's line figure. */
                               clientAddress: String? = null) {
        if (waiting == true && clientAddress != null) songLineFigure.record(device.deviceId, clientAddress, waitDetail, nowMs())
        // No requireVisible() here deliberately — this is a heartbeat for a session startPlayback
        // already gated; failing a heartbeat because a policy/library edit drifted mid-playback would
        // only strand a phantom "Now Playing" in Jellyfin, the exact bug class the watchdog above
        // exists to prevent. A straggling tick for an item that already reported a stop must not be
        // forwarded either — see PlaybackTracker.heartbeat.
        if (!playbackTracker.heartbeat(device, jellyfinId, positionMs)) {
            Logger.info("Ignoring progress for already-stopped playback item=$jellyfinId device=${device.deviceId}", "tv")
            return
        }
        // R368 (FR-R368-3) — the session stores the position; only a change is pushed (review item 9).
        runCatching { sessions?.onProgress(device, jellyfinId, positionMs, isPaused, sessionId, volumePercent?.coerceIn(0, 100), muted, bookId, waiting, waitDetail, pauseBy) }
            .onFailure { Logger.warn("Playback sessions: progress failed: ${it.message}", "tv") }
        // R343 (FR-R343-4) — a Start over past 5 %: clear the series in the background (never awaited here).
        maybeStartOverClear(device, jellyfinId, positionMs)
        StartOverHolds.move(device.jellyfinUserId, jellyfinId, positionMs)   // FR-R343-13 — only if a hold stands
        ExtraHolds.move(device.jellyfinUserId, jellyfinId, positionMs)   // DEB-11962 (a-title-shows-its-extras FR-10) — only if an extra's hold stands
        // Phase 219 (FR-219-2) — queued and retried by the writer; the route answers at once.
        val w = writer
        val volume = volumePercent?.coerceIn(0, 100)   // FR-R357-2 — clamped server-side
        if (w != null) { w.enqueueProgress(device, jellyfinId, positionMs, isPaused, volume, muted); return }
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvToken(jellyfinBase, device, configStore.current.apiKeys.jellyfinToken)
        jellyfinClient.reportPlaybackProgress(
            jellyfinBase, token, jellyfinId,
            positionMs * TICKS_PER_MS, isPaused, jellyfinId,
            JellyfinDeviceIdentity.forDevice(device), playSessionIdFor(device, jellyfinId),
            volumePercent = volume, muted = muted,
        )
    }

    suspend fun stopPlayback(device: DeviceData, jellyfinId: String, positionMs: Long, startupMs: Long? = null,
                             /** R368 (dev review item 8) — the ticket's session; absent ⇒ matched by (device, item). */
                             sessionId: String? = null,
                             /** Phase 312 (FR-312-1) — who asked for this stop: `user` (the app's own stop) or `watchdog`. */
                             reason: String = "user") {
        // No requireVisible() here deliberately — same reasoning as reportProgress above: this is
        // cleanup for a session startPlayback already gated, and it's also called from the stop
        // watchdog for stale/disconnected devices. Blocking it would risk leaving a phantom "Now
        // Playing" in Jellyfin forever, which is worse than the (already access-gated-at-start) cost
        // of letting an in-flight stop go through.
        val key = PlaybackKey(device.deviceId, jellyfinId)
        // R343 (FR-R343-4) — a stop past 5 % that no heartbeat reported yet still clears; and the stop's own
        // write always lands after a running clear (bounded), so the stop's position is the last word.
        maybeStartOverClear(device, jellyfinId, positionMs)
        val clear = plansMutex.withLock { clearJobs.remove(key) }
        if (clear != null) dev.jellystructure.ops.boundedOrNull(START_OVER_CLEAR_WAIT_MS, "Start over clear") { clear.join() }
            ?: run { if (clear.isActive) Logger.warn("Start over: clear still running after ${START_OVER_CLEAR_WAIT_MS}ms; stopping item=$jellyfinId anyway", "tv") }
        // R347 / R343 — what the stop reports: the playhead, the end of the file for an item finished at its
        // credits (and a tick through mark), or a shuffled entry's position from before the shuffle.
        var cleared = false
        val plan = plansMutex.withLock { plans.remove(key).also { cleared = clearLatched.remove(key) } } ?: factsOf(jellyfinId)?.let { SessionPlan(durationMs = it.finishMs, creditsStartMs = it.creditsStartMs) }
        val decision = resolveStop(positionMs, plan)
        // R372 (FR-R372-12) — the watchdog's own stop is marked as such: a progress report after it brings the play
        // straight back under tracking, rather than being swallowed by the post-stop grace.
        val trackedPlaySessionId = playbackTracker.stopped(device, jellyfinId, positionMs, reaped = reason == STOP_REASON_WATCHDOG)
        // DEB-3036 (trouble-never-reaches-the-viewer FR-1) — a watchdog reap is bookkeeping: Jellyfin is told the play
        // stopped and the session is marked, but the stream is not released. Its own 60 s idle sweep frees an unread
        // job, and the place's next request restarts it. (Null here skips every release below.)
        val reapedStream = reason == STOP_REASON_WATCHDOG && trackedPlaySessionId != null
        val jellyfinPlaySessionId = if (reason == STOP_REASON_WATCHDOG) null else trackedPlaySessionId
        if (reapedStream) Logger.info("Stop watchdog: stream kept item=$jellyfinId device=${device.deviceId} session=$trackedPlaySessionId (reaped; the idle sweep frees an unread job)", "tv")
        // The viewer's own stop ends a replacement's wait too: what the new stream was to replace goes now.
        if (reason != STOP_REASON_WATCHDOG) releasePendingFor(device, jellyfinId)
        // R368 (review item 6) — the session is held 15 s for the next song, part or episode.
        runCatching { sessions?.onStop(device, jellyfinId, positionMs, sessionId) }
            .onFailure { Logger.warn("Playback sessions: stop failed: ${it.message}", "tv") }
        Logger.info("playback stop: device=${device.deviceId} item=$jellyfinId at ${positionMs}ms" +
            (if (decision.reportMs != positionMs) " (reported ${decision.reportMs}ms: ${if (decision.markPlayed) "finished at its credits, R347" else "shuffled, R343"})" else ""), "tv")   // R292 — the number the resume record carries
        // R343 — a cleared Start over episode that did not finish stays unwatched at its position (see the sink).
        val startOverUnplayed = cleared && !playbackFinished(decision.reportMs, plan?.durationMs ?: 0L, plan?.creditsStartMs)
        // R343 (FR-R343-11) — a page read the moment the player closes sees the episode as it is about to be, not the
        // watched flag Jellyfin's own stop is about to write back.
        if (startOverUnplayed) {
            patchUnwatched(device, jellyfinId, decision.reportMs, plan?.durationMs ?: 0L)
            plan?.startOverSeriesId?.let { StartOverHolds.hold(device.jellyfinUserId, it, jellyfinId, decision.reportMs, plan.durationMs) }
        } else {
            // FR-R343-13 — a Start over that finished its episode: Jellyfin's own word (watched) stands from now.
            StartOverHolds.release(device.jellyfinUserId, jellyfinId)
        }
        // R375 (FR-R375-6) — a shuffled play, or a replay that did not finish, puts the episode's date back.
        val restoreLastPlayed = if (startOverUnplayed) null
            else lastPlayedRestore(plan, playbackFinished(positionMs, plan?.durationMs ?: 0L, plan?.creditsStartMs))
        // Phase 310 (dev review item 7) — the ONE user-data write the landed stop is followed by (and phase 312 reads
        // back): it folds R347's tick (previously a separate `mark` that sent its own stop at 0 and raced this one),
        // R343's unwatched write-back and R375's date. None for a song or an id outside the library (no plan).
        val userData = plan?.let { stopUserData(positionMs, it, startOverUnplayed) }
        // DEB-11899 — an extra's card, read the moment the player closes, says what this stop is about to write (its place, or watched when finished),
        // not the played mark Jellyfin set at the start. The sink releases the hold once the write has landed.
        ExtraHolds.get(device.jellyfinUserId, jellyfinId)?.let { before ->
            if (userData == null) ExtraHolds.release(device.jellyfinUserId, jellyfinId)   // nothing will be written: Jellyfin's word stands
            else ExtraHolds.hold(device.jellyfinUserId, jellyfinId, played = userData.played ?: before.played, positionMs = userData.positionMs, durationMs = plan?.durationMs?.takeIf { it > 0 } ?: before.durationMs)
        }
        // DEB-5647 (FR-313-21) — a stop that leaves a resume point keeps our encode warm as the device's prewarm; releaseSession's stop then finds nothing to delete.
        // A finished item, and the watchdog's reap (no session id here), are not kept.
        if (jellyfinPlaySessionId != null && stopLeavesResumePoint(positionMs, plan, decision))
            runCatching { encoder.keepWarm(jellyfinPlaySessionId, positionMs) }.onFailure { Logger.warn("encoder: keeping the stream warm failed: ${it.message}", "tv") }
        releaseSession(device, jellyfinId, decision.reportMs, jellyfinPlaySessionId, startOverUnplayed = startOverUnplayed, restoreLastPlayed = restoreLastPlayed,
            reason = reason, userData = userData)
        // Phase 185 (FR-185-4) — session genuinely completed (this IS the stop path, not a mid-session
        // heartbeat) and the client reported a real startup duration: record one sample. The watchdog's
        // own forced stop (stopWatchdogTick) never supplies startupMs, so a device that vanished
        // mid-session correctly contributes nothing here.
        if (startupMs != null) recordStartSample(device, jellyfinId, startupMs)
        // DEB-2205 (FR-7) — Jellyfin's record is as new as this stop now; anything dated later is another app's.
        if (reason != STOP_REASON_WATCHDOG) playbackTracker.stopLanded(device, jellyfinId)
    }

    /** R347 / R343 — what a stop needs about one playable id: the file's length, its trusted-or-not credits
     *  marker (the player's own lookup), and the series it belongs to (null for a film). Null when the id is
     *  not in this library (music, a stale id). A multi-episode file's credits are its LAST part's, as the
     *  player's episode entry takes them (`g.last().segments`). */
    private data class ItemFacts(val durationMs: Long, val creditsStartMs: Long?, val seriesJellyfinId: String?, val contentEndMs: Long? = null) {
        /** DEB-3642 (FR-7) — the length a stop measures 90 % of: where the content ends when the header claims more. */
        val finishMs: Long get() = contentLimited(durationMs, contentEndMs) ?: durationMs
    }

    private suspend fun factsOf(jellyfinId: String): ItemFacts? {
        mediaStore.resolveByJellyfinId(jellyfinId)?.takeIf { it.episodes.isEmpty() }?.let { film ->
            val credits = runCatching { segmentsFor?.invoke(film.id, "", 0, film.segments.stinger)?.creditsStartMs }.getOrNull()
            return ItemFacts(film.tracks.fileDurationMs() ?: 0L, credits, null, contentEndOf(film.path))
        }
        for (series in mediaStore.allItems()) {
            val ep = series.episodes.firstOrNull { it.jellyfinId == jellyfinId } ?: continue
            val last = series.episodes.filter { it.jellyfinId == jellyfinId && it.path == ep.path }.maxByOrNull { it.episodeNumber ?: 0 } ?: ep
            val credits = runCatching { segmentsFor?.invoke(series.id, last.filename, last.episodeNumber ?: 0, last.segments.stinger)?.creditsStartMs }.getOrNull()
            return ItemFacts(ep.tracks.fileDurationMs() ?: 0L, credits, series.jellyfinId, contentEndOf(ep.path))
        }
        // DEB-11501 (FR-10) — an extra has its own length and no credits segment, and no series to hand on to.
        return mediaStore.resolveExtra(jellyfinId)?.second?.let { ItemFacts(it.runtimeMs ?: 0L, null, null, it.path.takeIf { p -> p.isNotBlank() }?.let(::contentEndOf)) }
    }

    /**
     * R343 (FR-R343-4, dev review item 3) — once a Start over session reaches 5 % of its file, latch (once per
     * session) and clear: every episode of the series unwatched for this viewer through [setPlayed] (the
     * `PUT /tv/played` fan-out — specials included, a multi-episode file's parts deduped), then the playing
     * episode's live position written back at once (the clear unmarked it too, which is intended: it becomes an
     * ordinary in-progress episode), then the same invalidation `/tv/played` runs. Never awaited by a heartbeat;
     * a failure only logs, and the page reads playstate again on return, so a partial clear shows as it is.
     */
    private suspend fun maybeStartOverClear(device: DeviceData, jellyfinId: String, positionMs: Long) {
        val key = PlaybackKey(device.deviceId, jellyfinId)
        val scope = backgroundScope
        var seriesId = ""
        var durationMs = 0L
        val work: suspend () -> Unit = {
            val clearedOk = runCatching { setPlayed(device, seriesId, played = false) }
                .onFailure { Logger.warn("Start over: clear failed for series=$seriesId: ${it.message}", "tv") }
                .isSuccess
            // The live position, not the trigger's: a heartbeat may have moved on while the fan-out ran.
            val live = playbackTracker.tracked().firstOrNull { it.device.deviceId == device.deviceId && it.jellyfinId == jellyfinId }?.positionMs ?: positionMs
            // R343 (FR-R343-13) — from here until the stop's write-back has been refreshed, the server says this
            // episode is unwatched at its position, whatever Jellyfin's own session writes back meanwhile.
            if (clearedOk) StartOverHolds.hold(device.jellyfinUserId, seriesId, jellyfinId, live, durationMs)
            runCatching { writeProgressNow(device, jellyfinId, live) }
                .onFailure { Logger.warn("Start over: position write-back failed for item=$jellyfinId: ${it.message}", "tv") }
            runCatching { onSeriesCleared?.invoke(device, seriesId) }
                .onFailure { Logger.warn("Start over: refresh after the clear failed: ${it.message}", "tv") }
        }
        // Latched and registered under one lock, so a stop arriving at the same moment always finds the job.
        val job = plansMutex.withLock {
            val plan = plans[key] ?: return
            val sid = plan.startOverSeriesId ?: return
            if (key in clearLatched || positionMs < startOverThresholdMs(plan.durationMs)) return
            clearLatched.add(key)
            seriesId = sid
            durationMs = plan.durationMs
            scope?.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { work() }?.also { clearJobs[key] = it }
        }
        Logger.info("Start over: device=${device.deviceId} item=$jellyfinId at ${positionMs}ms — clearing series=$seriesId for this viewer (R343)", "tv")
        if (job == null) work() else job.start()
    }

    /** The playing episode's position, written straight away (not at the next 10 s heartbeat). */
    private suspend fun writeProgressNow(device: DeviceData, jellyfinId: String, positionMs: Long) {
        val w = writer
        if (w != null) { w.enqueueProgress(device, jellyfinId, positionMs, false); return }
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvToken(jellyfinBase, device, configStore.current.apiKeys.jellyfinToken)
        jellyfinClient.reportPlaybackProgress(
            jellyfinBase, token, jellyfinId, positionMs * TICKS_PER_MS, false, jellyfinId,
            JellyfinDeviceIdentity.forDevice(device), playSessionIdFor(device, jellyfinId),
        )
    }

    /**
     * R343 (FR-R343-4) — after the stop of a *Start over* session that cleared its series: the playing episode
     * back to unwatched at the stop's position. Jellyfin's session holds the user data it read at start (the
     * episode was watched) and its stop writes that back over the clear; this write comes after it. A failure
     * only logs — the episode then shows as watched, which a viewer can untick.
     */
    private suspend fun writeStartOverUnplayed(jellyfinBase: String, token: String, device: DeviceData, jellyfinId: String, positionMs: Long): Boolean =
        runCatching { jellyfinClient.setUserData(jellyfinBase, token, device.jellyfinUserId, jellyfinId, played = false, positionTicks = positionMs * TICKS_PER_MS) }
            .onSuccess { Logger.info("Start over: item=$jellyfinId left unwatched at ${positionMs}ms after its stop (R343)", "tv") }
            .onFailure { Logger.warn("Start over: unwatched write-back failed for item=$jellyfinId: ${it.message}", "tv") }
            .onSuccess { patchUnwatched(device, jellyfinId, positionMs, factsOf(jellyfinId)?.durationMs ?: 0L) }
            .isSuccess

    /** R375 (FR-R375-6) — the episode's `LastPlayedDate` alone (nothing else moves), after its stop has landed. A
     *  failure only logs: the episode then reads as the last one played until the next play. */
    private suspend fun writeLastPlayedBack(jellyfinBase: String, token: String, device: DeviceData, jellyfinId: String, lastPlayed: String) {
        runCatching { jellyfinClient.setUserData(jellyfinBase, token, device.jellyfinUserId, jellyfinId, played = null, positionTicks = null, lastPlayedDate = lastPlayed) }
            .onSuccess { Logger.info("playback stop: item=$jellyfinId last played put back to $lastPlayed (R375)", "tv") }
            .onFailure { Logger.warn("playback stop: last-played write-back failed for item=$jellyfinId: ${it.message}", "tv") }
    }

    /**
     * R343 (FR-R343-11) — after the write-back, the clear's own invalidation (the series re-read, the Continue list
     * rebuilt, `playstate_changed` + `home_changed` pushed): what the played route runs. On a failed write-back it still
     * runs, so the page shows Jellyfin's honest state.
     */
    private suspend fun afterStartOverWriteBack(device: DeviceData, jellyfinId: String, written: Boolean = true) {
        // R343 (FR-R343-13) — the hold ends once Jellyfin says the same (after the refresh, so the rebuilt Continue
        // list and the pushes already carry it); a failed write-back ends it first, so the refresh shows Jellyfin's
        // honest state.
        if (!written) StartOverHolds.release(device.jellyfinUserId, jellyfinId)
        val hook = onSeriesCleared ?: onStopLanded
        if (hook != null) runCatching { hook(device, jellyfinId) }
            .onFailure { Logger.warn("Start over: refresh after the write-back failed for item=$jellyfinId: ${it.message}", "tv") }
        StartOverHolds.release(device.jellyfinUserId, jellyfinId)
    }

    /** R343 (FR-R343-11) — the cache entry for an episode left unwatched at [positionMs] (its favourite flag kept). */
    private fun patchUnwatched(device: DeviceData, jellyfinId: String, positionMs: Long, durationMs: Long) {
        val old = PlaystateCache.get(device.jellyfinUserId)[jellyfinId]
        val pct = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        PlaystateCache.patch(device.jellyfinUserId, mapOf(jellyfinId to (old ?: dev.jellystructure.shared.tv.CardPlayState()).copy(played = false, resumeMs = positionMs, playedPct = pct)))
    }

    /** Work a stop starts but never waits for (R347's tick): on the service's scope, inline in tests. */
    private suspend fun runInBackground(what: String, work: suspend () -> Unit) {
        val scope = backgroundScope
        val guarded: suspend () -> Unit = { runCatching { work() }.onFailure { Logger.warn("$what failed: ${it.message}", "tv") } }
        if (scope == null) guarded() else scope.launch { guarded() }
    }

    private suspend fun recordStartSample(device: DeviceData, jellyfinId: String, startupMs: Long) {
        // Same top-level-or-episode lookup requireVisible() already does — a jellyfinId is either a
        // movie/series' own id or one of a series' episode ids; FR-185-9 keys by the FILE (Phase 149's
        // own multi-episode grouping key, R179), never the item id, so a combined S01E01-E03 file's
        // three episodes share one history.
        val fileId = mediaStore.resolveByJellyfinId(jellyfinId)?.path
            ?: mediaStore.allItems().firstOrNull { series -> series.episodes.any { it.jellyfinId == jellyfinId } }
                ?.episodes?.firstOrNull { it.jellyfinId == jellyfinId }?.path
            ?: return
        val seconds = ((startupMs + 500) / 1000L).toInt().coerceAtLeast(0)
        playbackStartSampleStore.record(device.deviceId, jellyfinId, fileId, seconds, mediaStore.nowMs())
    }

    /**
     * Phase 180 (FR-180-1/FR-180-2) — the one teardown routine every exit path converges on: the
     * existing Jellyfin stop report, now followed by releasing the encode (idempotent and
     * failure-tolerant per [dev.jellystructure.auth.JellyfinClient.stopActiveEncoding]'s own doc — a
     * release for a session that was never transcoding, or already ended, is a success, not an error).
     * [jellyfinPlaySessionId] is Jellyfin's own id (from [getPlaybackInfo]'s response), not
     * [playSessionIdFor]'s bookkeeping id — null skips the release outright (nothing was ever minted to
     * release, e.g. PlaybackInfo was unavailable at start time).
     */
    private suspend fun releaseSession(
        device: DeviceData,
        jellyfinId: String,
        positionMs: Long,
        jellyfinPlaySessionId: String?,
        startOverUnplayed: Boolean = false,
        restoreLastPlayed: String? = null,
        reason: String = "user",
        userData: StopUserData? = null,
    ) {
        // Phase 219 (FR-219-2) — the stop is the write that must land: queued, retried past the
        // client's disconnect, and the encode released once it has (JellyfinSink.stop).
        val w = writer
        if (w != null) { w.enqueueStop(device, jellyfinId, positionMs, jellyfinPlaySessionId, startOverUnplayed, restoreLastPlayed, reason = reason, userData = userData); return }
        Logger.info("stop write: item=$jellyfinId device=${device.deviceId} at=${positionMs}ms reason=$reason inline (312)", "tv")
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvToken(jellyfinBase, device, configStore.current.apiKeys.jellyfinToken)
        val identity = JellyfinDeviceIdentity.forDevice(device)
        jellyfinClient.stopPlaybackSession(
            jellyfinBase, token, jellyfinId,
            positionMs * TICKS_PER_MS, jellyfinId, identity, playSessionIdFor(device, jellyfinId),
        )
        if (jellyfinPlaySessionId != null) {
            releaseEncodes(jellyfinBase, token, identity, jellyfinPlaySessionId)
        }
        if (userData != null) {
            // Phase 310 (dev review item 7) — the same single write the writer's sink makes.
            val written = writeStopUserData(jellyfinBase, token, device, jellyfinId, userData, "stop")
            if (written) ExtraHolds.release(device.jellyfinUserId, jellyfinId)   // DEB-11899
            if (startOverUnplayed) afterStartOverWriteBack(device, jellyfinId, written)
            return
        }
        if (restoreLastPlayed != null) writeLastPlayedBack(jellyfinBase, token, device, jellyfinId, restoreLastPlayed)
        if (startOverUnplayed) {
            val written = writeStartOverUnplayed(jellyfinBase, token, device, jellyfinId, positionMs)
            afterStartOverWriteBack(device, jellyfinId, written)
        }
    }

    /**
     * Phase 312 (dev review item 4) — free an encode without telling Jellyfin the play stopped. Used where the same play
     * goes on (a start or a restream superseding the tracker's entry for this exact device and item) and where the
     * viewer's own stop has already been queued (an abandoned start re-sends THAT stop's position, never its own start
     * position). Before this phase each of these queued a STOP: a superseded entry's at its old position (ending
     * Jellyfin's session while the play went on), an abandoned start's at its start position — 0 for a play from the
     * beginning, which reset the place after the real stop (24 cases in four days).
     */
    private suspend fun releaseEncodesOnly(device: DeviceData, jellyfinId: String, jellyfinPlaySessionId: String?, why: String) {
        Logger.info("stop write: item=$jellyfinId device=${device.deviceId} reason=$why — encodes only, no stop (312)", "tv")
        jellyfinPlaySessionId ?: return
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvToken(jellyfinBase, device, configStore.current.apiKeys.jellyfinToken)
        runCatching { releaseEncodes(jellyfinBase, token, JellyfinDeviceIdentity.forDevice(device), jellyfinPlaySessionId) }
            .onFailure { Logger.warn("releasing encodes failed for item=$jellyfinId ($why): ${it.message}", "tv") }
    }

    // ── DEB-3036 (trouble-never-reaches-the-viewer FR-1) — a replaced stream is released behind the new one ─────────

    /** What a replacement still owes: the streams it replaced, released once the new stream's first segment is read. */
    private class PendingRelease(val device: DeviceData, val jellyfinId: String, val oldIds: MutableList<String>, val why: String, val dueMs: Long)

    private val pendingMutex = Mutex()
    private val pendingReleases = HashMap<String, PendingRelease>()   // the NEW stream's play-session id → what it replaced

    /** How long a replaced stream waits for the new one's first segment before it is released anyway. */
    internal var supersedeReleaseDelayMs = SUPERSEDE_RELEASE_MS

    /**
     * A new stream replacing an old one ([old] and [replacement] are Jellyfin play-session ids) releases the old one only
     * when the new one's first segment is read ([Encoder.onSegmentServed]) or [supersedeReleaseDelayMs] after, whichever
     * is first. A restream that fails therefore still leaves the old stream answering. The viewer's own stop releases both.
     */
    private suspend fun deferSupersededRelease(device: DeviceData, jellyfinId: String, old: String?, replacement: String?, why: String) {
        if (old == null) { releaseEncodesOnly(device, jellyfinId, null, why); return }
        // DEB-10088 — the play goes on under [replacement]: a speaker's sound for it must not end with the stream that is being replaced.
        if (replacement != null) sounds.adopt(old, replacement)
        val key = replacement ?: "none:${device.deviceId}:$jellyfinId"
        val due = nowMs() + supersedeReleaseDelayMs
        pendingMutex.withLock {
            // A chain (A replaced by B, B by C before B was read) keeps A waiting for C as well.
            val chained = pendingReleases.remove(old)
            val p = pendingReleases[key]?.also { it.oldIds.add(old) } ?: PendingRelease(device, jellyfinId, mutableListOf(old), why, due).also { pendingReleases[key] = it }
            chained?.oldIds?.let { p.oldIds.addAll(it) }
            pendingAny = true
        }
        Logger.info("stream kept: item=$jellyfinId device=${device.deviceId} reason=$why — the replaced stream is released when the new one's first segment is read, or after ${supersedeReleaseDelayMs / 1000}s", "tv")
        backgroundScope?.launch { delay(supersedeReleaseDelayMs); releasePending(key) }
    }

    @kotlin.concurrent.Volatile private var pendingAny = false

    /** The new stream behind [replacementPlaySessionId] answered its first segment (or [supersedeReleaseDelayMs] is up). */
    internal suspend fun releasePending(replacementPlaySessionId: String) {
        if (!pendingAny) return
        val p = pendingMutex.withLock { pendingReleases.remove(replacementPlaySessionId).also { pendingAny = pendingReleases.isNotEmpty() } } ?: return
        p.oldIds.distinct().forEach { releaseEncodesOnly(p.device, p.jellyfinId, it, p.why) }
    }

    private suspend fun releasePendingFor(device: DeviceData, jellyfinId: String) {
        if (!pendingAny) return
        val due = pendingMutex.withLock {
            val keys = pendingReleases.filterValues { it.device.deviceId == device.deviceId && it.jellyfinId == jellyfinId }.keys.toList()
            keys.mapNotNull { pendingReleases.remove(it) }.also { pendingAny = pendingReleases.isNotEmpty() }
        }
        due.forEach { p -> p.oldIds.distinct().forEach { releaseEncodesOnly(p.device, p.jellyfinId, it, p.why) } }
    }

    /** The backstop for [releasePending]'s timer (a test with no scope, or a timer lost to a restart of nothing): the tick sweeps what is due. */
    internal suspend fun releaseDuePending() {
        if (!pendingAny) return
        val now = nowMs()
        val due = pendingMutex.withLock {
            pendingReleases.filterValues { it.dueMs <= now }.keys.toList().mapNotNull { pendingReleases.remove(it) }.also { pendingAny = pendingReleases.isNotEmpty() }
        }
        due.forEach { p -> p.oldIds.distinct().forEach { releaseEncodesOnly(p.device, p.jellyfinId, it, p.why) } }
    }

    internal suspend fun pendingReleaseCount(): Int = pendingMutex.withLock { pendingReleases.size }

    /** Phase 312 — an abandoned start: free what it minted, and re-send the viewer's own stop (the position their stop
     *  carried, which the tracker kept) so Jellyfin's session that this start re-opened is closed at the right place. */
    private suspend fun releaseAbandoned(device: DeviceData, jellyfinId: String, jellyfinPlaySessionId: String?, stoppedAtMs: Long?, why: String) {
        releaseEncodesOnly(device, jellyfinId, jellyfinPlaySessionId, why)
        if (stoppedAtMs != null) releaseSession(device, jellyfinId, stoppedAtMs, null, reason = "$why-resend")
    }

    /**
     * Phase 177 §FR-177-5 / R216 §FR-R216-4 — record one playback-quality report. `deviceId` and
     * `playSessionId` are both server-resolved (never taken from the request body) — [device] comes from
     * the caller's own Bearer token and [playSessionIdFor] is the exact same derivation every other
     * playback call uses, so a report can never claim to be a different device or session.
     *
     * No [requireVisible] check here deliberately, same reasoning as [reportProgress]/[stopPlayback]:
     * this is diagnostics for a session `startPlayback` already gated, and per the phase's own invariant
     * a QoE report must never affect playback — failing it closed would only risk losing the one signal
     * that explains a stutter, for no real security benefit (the row is keyed to the caller's own
     * authenticated device id regardless).
     */
    fun recordQoe(device: DeviceData, report: PlaybackQoeReport) {
        report.startFailureStatus?.let { status ->
            kotlinx.coroutines.runBlocking {
                // DEB-7047 (FR-4) — a viewer pressed play and nothing came: a warning, not a routine event.
                Logger.warn("playback: start failed device=${device.deviceId} item=${report.itemId} status=$status segments=${report.bandwidthSamples ?: 0} (DEB-4569 FR-6)", "tv")
            }
        }
        val playKey = qoeKeyOf(device, report.itemId) ?: playSessionIdFor(device, report.itemId)
        // DEB-3187 (FR-7) — read before record() rewrites the row, or it always reads as now.
        val previousReportAt = playbackQoeStore.updatedAtOf(device.deviceId, report.itemId, playKey)
        playbackQoeStore.record(device.deviceId, playKey, report, encoder = servedByOf(device.deviceId, report.itemId))
        // DEB-3642 (FR-5) — a leg that moved on at FR-R218-7's bound (start_failure_status = -1) sends its file to the head of the check queue.
        if (report.startFailureStatus == -1 && fileChecks != null) {
            val rescue: suspend () -> Unit = { localFileOf(report.itemId)?.let { rescueVerify(it.first) } }
            val scope = backgroundScope
            if (scope != null) scope.launch { runCatching { rescue() } } else kotlinx.coroutines.runBlocking { runCatching { rescue() } }
        }
        // 309 (FR-309-1) — the device's record learns from every post (a stall, a hold); never awaited by the route.
        val scope = backgroundScope
        if (scope != null) trackFold(device.deviceId, scope.launch { runCatching { foldIntoRecord(device, report, previousReportAt) }.onFailure { Logger.warn("record: fold failed: ${it.message}", "tv") } })
        else kotlinx.coroutines.runBlocking { runCatching { foldIntoRecord(device, report, previousReportAt) } }
        // 308 (FR-308-5) — the variant it is on now, for the admin's *Playing now*.
        val key = PlaybackKey(device.deviceId, report.itemId)
        val bps = report.variantBandwidthBps
        val now = bps?.takeIf { it > 0 }?.let { VariantNow(it, report.variantHeight, report.variantSwitchesDown, report.variantSwitchesUp,
            startBps = report.startVariantBps ?: variantsNow.value[key]?.startBps) }
        while (true) {
            val old = variantsNow.value
            if (old[key] == now) return
            val next = (if (now != null) old + (key to now) else old - key).let { m -> if (m.size > 200) m.entries.drop(m.size - 200).associate { it.toPair() } else m }
            if (variantsNow.compareAndSet(old, next)) break
        }
        onVariantReported?.invoke()
    }

    /** 308 (FR-308-5) — a QoE report changed what *Playing now* shows (Main re-publishes the admin list). */
    var onVariantReported: (() -> Unit)? = null

    /** Phase 110 (FR B.2) — force-stops any playback whose last heartbeat is older than
     *  [STOP_WATCHDOG_MS] (an app kill / dropped network / HDMI-off never sent an explicit stop), and
     *  anything for a device whose TV-events socket has disconnected (checked via [isDeviceConnected]).
     *  Called on a periodic tick from Main.kt; also callable immediately on a TV disconnect.
     *
     *  R372 (FR-R372-11, amended 2026-10-31, DEB-3137) — [abruptEndedAt] says when a device's events socket *ended
     *  abruptly* ([EventsCloseCause.isAbrupt]), null if it did not or is back. It is asked on EVERY read, the periodic tick
     *  and the close's own alike, and counts only against a play that began before it ([PlaybackTracker.abruptEndCounts]):
     *  an abrupt end is evidence the place is gone rather than a guess from silence, so for that play the socket test goes
     *  past FR-R372-12's grace. A tab closed two seconds into a film is read at once instead of hanging on as *playing* for
     *  90 s, and so is one closed 40 s in. A clean R293 `background` close is not abrupt, so the grace stands and a
     *  minimised desktop keeps its film. [isDeviceConnected] is still consulted either way, so a newer socket of the same
     *  device (a reconnect, a `replaced` slot) stops the reap. It stays the LAST parameter so the periodic caller keeps its
     *  trailing lambda. */
    suspend fun stopWatchdogTick(abruptEndedAt: suspend (String) -> Long? = { null }, isDeviceConnected: suspend (String) -> Boolean) {
        releaseDuePending()   // DEB-3036 (FR-1) — a replaced stream whose 60 s are up
        // Snapshot first: isDeviceConnected suspends, and stopPlayback below takes the tracker's own
        // (non-reentrant) mutex.
        val tracked = playbackTracker.tracked()
        // buildList's lambda is inline, so the suspend isDeviceConnected() call is allowed here —
        // a plain `.filter { }` lambda is not inline and can't call a suspend function.
        val stale = buildList {
            for (p in tracked) {
                // R368 (review item 12 a) — a session still reconnecting after a restart is judged by heartbeat alone:
                // its progress may arrive before its events socket comes back.
                val reconnecting = sessions?.isReconnecting(p.device.deviceId) == true
                val needsSocket = PlaybackTracker.needsEventsSocket(p.device)
                // R372 (FR-R372-12) — the socket test now waits too (PlaybackTracker.inSocketGrace); the whole test
                // lives in shouldReap so the tick and its test cannot drift apart. (FR-R372-11) — and an abrupt end
                // of THIS device's socket, after the play began, goes past that wait.
                val abrupt = needsSocket && playbackTracker.abruptEndCounts(p, abruptEndedAt(p.device.deviceId))
                if (playbackTracker.shouldReap(p, !needsSocket || isDeviceConnected(p.device.deviceId), reconnecting,
                        socketEndedAbruptly = abrupt)) add(p)
            }
        }
        for (p in stale) {
            Logger.info("Stop watchdog: force-stopping stale playback item=${p.jellyfinId} device=${p.device.deviceId}", "tv")
            runCatching { stopPlayback(p.device, p.jellyfinId, p.positionMs, reason = STOP_REASON_WATCHDOG) }
                .onFailure { Logger.warn("Stop watchdog: force-stop failed: ${it.message}", "tv") }
            // R372 (FR-R372-4, amends FR-R368-2) — the session is left paused and offline, not ended; FR-R372-8's
            // 10 min then runs from this first `offline`, and a re-reap of an already-offline row does nothing.
            runCatching { sessions?.onReaped(p.device, p.jellyfinId) }
            // Phase 236 (FR-236-8) — a screen's status is display state, not tied to the Jellyfin stop
            // call's own success; clear it regardless of whether the stop above landed.
            runCatching { onDeviceReaped?.invoke(p.device.deviceId) }
                .onFailure { Logger.warn("Stop watchdog: onDeviceReaped failed: ${it.message}", "tv") }
            screenShuffles.clear(p.device.deviceId)   // R343 (FR-R343-8) — a reaped screen's carried shuffle ends
        }
    }

    /** 312 / R185 — a watched item's resume position set to 0 by a user-data write (`setUserData`, position only), never by a
     *  `/Sessions/Playing/Stopped` at 0 ms. A failure only logs: the played mark already landed. */
    private suspend fun zeroPosition(base: String, token: String, userId: String, jellyfinId: String) {
        runCatching { jellyfinClient.setUserData(base, token, userId, jellyfinId, played = null, positionTicks = 0L) }
            .onFailure { e -> if (e is kotlinx.coroutines.CancellationException && !kotlinx.coroutines.currentCoroutineContext().isActive) throw e
                Logger.warn("mark watched: position zeroing failed for item=$jellyfinId: ${e.message}", "tv") }
    }

    suspend fun mark(device: DeviceData, jellyfinId: String, watched: Boolean) {
        requireVisible(device, jellyfinId)
        StartOverHolds.release(device.jellyfinUserId, jellyfinId)   // R343 (FR-R343-13) — the viewer's word wins
        noteViewerMarked(device.jellyfinUserId, jellyfinId)         // 312 — and a pending stop read-back stands down
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvToken(jellyfinBase, device, configStore.current.apiKeys.jellyfinToken)
        if (watched) {
            // R185 — markPlayed alone never touches PlaybackPositionTicks, so a stale/leaked resume
            // position can outlive the played flag and keep this item showing as "in progress" in
            // Continue Watching. Zero it explicitly at the same choke point every "mark watched" path
            // goes through, rather than relying on whichever caller happens to also report a stop.
            // 312 (found live 2026-10-08) — the zeroing used to be a `/Sessions/Playing/Stopped` at 0 ms, a stop Jellyfin
            // logs and treats as a playback stop; it is now a user-data write, after the played mark, so no stop at 0 is
            // ever sent for a watched item.
            jellyfinClient.markPlayed(jellyfinBase, token, device.jellyfinUserId, jellyfinId)
            zeroPosition(jellyfinBase, token, device.jellyfinUserId, jellyfinId)
        } else {
            jellyfinClient.markUnplayed(jellyfinBase, token, device.jellyfinUserId, jellyfinId)
        }
        // DEB-3955 (FR-230-7, FR-230-9) — the state just written is the cache's answer now, and a refresh whose read began
        // before this write landed may not put the old one back.
        val uid = device.jellyfinUserId
        val was = PlaystateCache.get(uid)[jellyfinId] ?: dev.jellystructure.shared.tv.CardPlayState()
        PlaystateCache.patch(uid, mapOf(jellyfinId to was.copy(played = watched, resumeMs = 0, playedPct = if (watched) 1f else 0f)))
        PlaystateCache.noteMarkLanded(uid, listOf(jellyfinId))
    }

    /**
     * R142 — played/unplayed write-through. Writes Jellyfin user-data only (never library metadata).
     * For a series [itemId] (or an explicit [episodeIds] season set) the flag fans out to every child
     * episode (bounded by [playedGate] — FD_SETSIZE-safe). Returns the authoritative play-state for the
     * item + all affected episodes, re-read from Jellyfin, so the client renders from the server result.
     */
    suspend fun setPlayed(
        device: DeviceData,
        itemId: String,
        played: Boolean,
        episodeIds: List<String> = emptyList(),
    ): Map<String, CardPlayState> {
        requireVisible(device, itemId)
        val base = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvToken(base, device, configStore.current.apiKeys.jellyfinToken)
        val uid = device.jellyfinUserId

        // Leaf ids to write: an explicit season set, else a series → all its episodes, else the item itself.
        val targets: List<String> = episodeIds.ifEmpty {
            val mi = mediaStore.resolveByJellyfinId(itemId)
            if (mi != null && mi.episodes.isNotEmpty()) mi.episodes.mapNotNull { it.jellyfinId } else listOf(itemId)
        }.filterNot { it.startsWith('/') }.distinct()
        // R343 (FR-R343-13) — a viewer's own tick or untick ends any Start over hold on these episodes (the clear's
        // own call comes before its hold is set).
        targets.forEach { StartOverHolds.release(uid, it); noteViewerMarked(uid, it) }   // 312 — the read-back stands down

        coroutineScope {
            targets.map { id ->
                async {
                    playedGate.withPermit {
                        if (played) {
                            // R185 — same gap as mark() above: the manual watched-toggle had NO position
                            // handling at all, so a partially-watched item flipped to "watched" here kept
                            // its stale nonzero PlaybackPositionTicks forever. Zero it alongside markPlayed.
                            Logger.info("stop write: item=$id device=${device.deviceId} at=0ms reason=set-played direct (312)", "tv")
                            jellyfinClient.markPlayed(base, token, uid, id)
                            zeroPosition(base, token, uid, id)   // 312 — a user-data write, never a stop at 0
                        } else {
                            jellyfinClient.markUnplayed(base, token, uid, id)
                        }
                    }
                }
            }.awaitAll()
        }
        PlaystateCache.noteMarkLanded(uid, targets + itemId)   // DEB-3955 (FR-230-9) — after the writes, not before

        // Re-read authoritative state for the parent item + every affected episode.
        val readIds = (listOf(itemId) + targets).filterNot { it.startsWith('/') }.distinct()
        val out = mutableMapOf<String, CardPlayState>()
        for (chunk in readIds.chunked(100)) {
            playedGate.withPermit {
                jellyfinClient.getUserDataBulk(base, token, uid, chunk).forEach { jf ->
                    val ud = jf.userData ?: return@forEach
                    out[jf.id] = CardPlayState(
                        resumeMs  = ud.playbackPositionTicks / TICKS_PER_MS,
                        // Skip a vacuous series ✓ (empty Jellyfin child rollup → Played=true of 0). See PlaystateHydrator.
                        played    = ud.played && !(jf.type == "Series" && jf.recursiveItemCount == 0),
                        playedPct = (ud.playedPercentage?.toFloat() ?: 0f) / 100f,
                        favorite  = ud.isFavorite,
                    )
                }
            }
        }
        PlaystateCache.patch(uid, out)   // DEB-3955 (FR-230-7) — before invalidatePlaystate and any push
        return out
    }

    /**
     * Bug fix — Ravilo's "My List": mirrors [mark] exactly (single item, write then done — no episode
     * fan-out needed since My List/Favorite is a per-title toggle, unlike watched state). Returns the
     * re-read authoritative CardPlayState so the client renders from the server result, matching every
     * other write-through in this file.
     */
    suspend fun setFavorite(device: DeviceData, jellyfinId: String, favorite: Boolean): CardPlayState? {
        requireVisible(device, jellyfinId)
        val base = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvToken(base, device, configStore.current.apiKeys.jellyfinToken)
        val uid = device.jellyfinUserId
        if (favorite) jellyfinClient.markFavorite(base, token, uid, jellyfinId)
        else jellyfinClient.unmarkFavorite(base, token, uid, jellyfinId)
        PlaystateCache.noteMarkLanded(uid, listOf(jellyfinId))   // DEB-6307 (FR-230-9) — after the write, before the read-back
        val jf = jellyfinClient.getUserDataBulk(base, token, uid, listOf(jellyfinId)).firstOrNull() ?: return null
        val ud = jf.userData ?: return null
        val state = CardPlayState(
            resumeMs  = ud.playbackPositionTicks / TICKS_PER_MS,
            played    = ud.played && !(jf.type == "Series" && jf.recursiveItemCount == 0),
            playedPct = (ud.playedPercentage?.toFloat() ?: 0f) / 100f,
            favorite  = ud.isFavorite,
        )
        PlaystateCache.patch(uid, mapOf(jellyfinId to state))   // DEB-6307 (FR-230-7) — no invalidatePlaystate: a favourite moves nothing in Continue
        return state
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /**
     * Phase 161 / R209: [embedContainerSubs] (renamed from `embedTextSubs` by R209) — when true, a
     * subtitle stream the client can decode straight from the container (text via `MatroskaExtractor`'s
     * SRT/ASS/SSA parsing, *and* PGS via the same extractor's PGS parsing — R209) is declared `"embed"`
     * (`url = null`) instead of sideloaded/burned, because the caller has already confirmed BOTH that
     * the file is direct-playing (so the container the client receives genuinely still carries this
     * exact stream) AND that the client renders it natively from there (`ClientCapabilities.
     * supportsEmbeddedTextSubs` — one flag covers both codec families since Android's "yes" answer
     * comes from `MatroskaExtractor`, which decodes both the same way). Bug fix (R55 origin, text):
     * R55 originally sideloaded every text subtitle unconditionally — correct when the player had no
     * in-container text-track rendering at all, but once a client's `MatroskaExtractor` also parses the
     * same embedded stream, sideloading it too double-delivers it (visible in R195's picker as e.g. two
     * identical "English" rows; R183 also attributed a multi-minute Jellyfin ffmpeg VTT-extraction stall
     * to this on large titles). Bug fix (R209, PGS): the PGS branch below used to route to `"encode"`
     * (burn-in) unconditionally regardless of native in-container support, so a PGS track a client could
     * already render natively showed up TWICE (once native, once as a burn-in candidate) — picking the
     * duplicate forced a real transcode that permanently baked that subtitle into the video for the rest
     * of the session. Every branch below also now excludes `s.isExternal` streams (R209): an external
     * (sidecar-file) subtitle was never actually muxed into the container, so `MatroskaExtractor` can
     * never substitute for it — marking it "embed" silently dropped it (`RaviloPlayerAndroid.load()`'s
     * `subConfigs` drops any `SubTrack` with a `null` url), which is exactly how a live report ("Pinocchio")
     * lost its external English/Danish subtitles entirely while Italian/German (embedded PGS) still
     * showed up twice.
     */
    private suspend fun buildSubtracks(
        itemDetail: JellyfinItemDetail?,
        jellyfinId: String,
        jellyfinBase: String,
        token: String,
        embedContainerSubs: Boolean,
        // DEB-11353 (phase 161 amendment, FR-SUB1-3) — the client also renders an embedded WebVTT track; without it a WebVTT track is sideloaded.
        embedWebvttSubs: Boolean = false,
        // R265 (FR-R265-8) — text subtitles ride the HLS manifest (the client asked for them there, see
        // ClientCapabilities.hlsSubtitles); the same condition deviceProfile() uses to ask Jellyfin for it.
        hlsSubtitles: Boolean = false,
    ): List<SubTrack> {
        val streams = itemDetail?.mediaStreams ?: return emptyList()
        // DEB-2205 (FR-6) — an embedded text track is named by the CONTAINER's index (ffprobe's, from our scan), which a sidecar
        // cannot shift; Jellyfin's `index` below stays the track's identity on the wire (a burn-in restream asks for it).
        val local = if (embeddedSubtitles != null) localFileOf(jellyfinId) else null
        fun containerIndexOf(s: dev.jellystructure.auth.JellyfinMediaStream): Int? =
            if (s.isExternal || local == null) null else EmbeddedSubtitleCache.containerIndexOf(s, local.tracks, streams)
        return streams
            .filter { it.type.equals("Subtitle", ignoreCase = true) }
            // Phase 273 (FR-273-17) — a sidecar judged not to fit this video is not offered, and so never chosen by
            // default or remembered either (the client picks only from this list). Matched by file name: Jellyfin
            // sees the media under its own root.
            .filter { !it.isExternal || dev.jellystructure.subtitles.SubtitleVerdicts.isOffered(it.path) }
            .mapNotNull { s ->
                val codec = s.codec?.lowercase()
                when {
                    // Phase 161 / R209: this exact stream is already natively available in-container —
                    // never ALSO sideload it (see this function's own doc). Never true for an external
                    // (sidecar-file) stream — R209 — since it was never muxed in to begin with.
                    (s.isTextSubtitleStream || isTextSubCodec(s.codec)) && embedContainerSubs && !s.isExternal && (embedWebvttSubs || !isWebvttCodec(s.codec)) -> SubTrack(
                        index = s.index,
                        language = s.language,
                        label = s.displayTitle ?: s.title,
                        forced = s.isForced,
                        isDefault = s.isDefault,
                        url = null,
                        deliveryMethod = "embed",
                        containerIndex = containerIndexOf(s),
                    )
                    // R265 (FR-R265-8) — in the manifest, not sideloaded: no URL, the client selects the
                    // rendition itself. Same stream order as the manifest's renditions.
                    (s.isTextSubtitleStream || isTextSubCodec(s.codec)) && hlsSubtitles -> SubTrack(
                        index = s.index,
                        language = s.language,
                        label = s.displayTitle ?: s.title,
                        forced = s.isForced,
                        isDefault = s.isDefault,
                        url = null,
                        deliveryMethod = "hls",
                        containerIndex = containerIndexOf(s),
                    )
                    // R55: text subs (SRT/ASS/SSA/VTT/muxed, or external — R209) — sideloaded via
                    // Jellyfin's VTT extractor.
                    s.isTextSubtitleStream || isTextSubCodec(s.codec) -> {
                        val containerIndex = containerIndexOf(s)
                        SubTrack(
                            index = s.index,
                            language = s.language,
                            label = s.displayTitle ?: s.title,
                            forced = s.isForced,
                            isDefault = s.isDefault,
                            // FR-239-2 — fetched by the client itself. DEB-2205 (FR-6) — an embedded track comes from our own
                            // extraction, keyed by the container's index; a sidecar keeps Jellyfin's URL, which reads that file directly.
                            url = if (containerIndex != null) EmbeddedSubtitleCache.urlFor(jellyfinId, containerIndex)
                                else withJellyfinToken("$jellyfinBase/Videos/$jellyfinId/$jellyfinId/Subtitles/${s.index}/0/Stream.vtt", token),
                            deliveryMethod = "external",
                            containerIndex = containerIndex,
                        )
                    }
                    // R56: VobSub/DVDSub — native in-container rendering via MatroskaExtractor.
                    codec != null && isEmbedImageSubCodec(codec) -> SubTrack(
                        index = s.index,
                        language = s.language,
                        label = s.displayTitle ?: s.title,
                        forced = s.isForced,
                        isDefault = s.isDefault,
                        url = null,
                        deliveryMethod = "embed",
                    )
                    // R209: PGS a direct-playing, capability-confirmed, non-external client already
                    // decodes natively via MatroskaExtractor — same treatment as VobSub/DVDSub above,
                    // no burn-in candidate needed (was unconditional "encode" before this phase, causing
                    // the native track to be listed a second time as a redundant burn-in duplicate).
                    codec != null && isPgsSubCodec(codec) && embedContainerSubs && !s.isExternal -> SubTrack(
                        index = s.index,
                        language = s.language,
                        label = s.displayTitle ?: s.title,
                        forced = s.isForced,
                        isDefault = s.isDefault,
                        url = null,
                        deliveryMethod = "embed",
                    )
                    // R56: PGS — burn-in via Jellyfin HLS transcode (encode path). Reached whenever the
                    // client hasn't confirmed native in-container PGS support, the file is transcoding,
                    // or the stream is external.
                    codec != null && isPgsSubCodec(codec) -> SubTrack(
                        index = s.index,
                        language = s.language,
                        label = s.displayTitle ?: s.title,
                        forced = s.isForced,
                        isDefault = s.isDefault,
                        url = null,
                        deliveryMethod = "encode",
                    )
                    else -> null // unknown image sub type — skip
                }
            }
    }

    /**
     * R56 — Re-stream the item with a PGS subtitle burned in via Jellyfin HLS transcode.
     *
     * Phase 252 — a NEGATIVE [subtitleStreamIndex] is the inverse: the same item at [positionMs] with
     * no burn-in at all, negotiated the way [startPlayback] negotiates (see [restreamWithoutBurnIn]).
     * Until 252 this function could only ever add a burn-in, so once a subtitle was in the picture
     * neither "Off" nor another subtitle could take it out again for the rest of the session.
     */
    suspend fun restream(
        device: DeviceData,
        jellyfinId: String,
        subtitleStreamIndex: Int,
        positionMs: Long,
        capabilities: ClientCapabilities? = null,
        audioStreamIndex: Int? = null,
        /** Phase 314c — the picture version the viewer picked (or the one the stream already plays); null ⇒ the server's choice. */
        mediaSourceId: String? = null,
        /** 313 (found live 2026-10-09, evening) — the player could not play our encoder's stream: answer with Jellyfin's. */
        notOurEncoder: Boolean = false,
        /** DEB-2205 (FR-5.2) — a freeze recovery: our rungs whose BANDWIDTH is under this only (null: all). */
        belowBandwidthBps: Long? = null,
        /** DEB-2205 (FR-4) — a hand-over ahead of time: the playhead position the player will switch at (null: restream at [positionMs] now). */
        handoverAtMs: Long? = null,
        /** DEB-10059 (FR-4, FR-11) — the TV's Night sound switch, carried by every restream (one that forgot it would switch the filter off). */
        nightSound: Boolean = false,
    ): StreamTicket {
        // DEB-5506 (FR-46) — a null capabilities (the original session's, not on hand) stays null: the burn-in path below forces
        // a transcode whatever the client says, so there is nothing for the switch to turn off there.
        val capabilities = capabilities?.let { capabilitiesForPlatform(it, device.platform, configStore.current.ravilo.samsungDirectPlay) }
        if (subtitleStreamIndex < 0) return restreamWithoutBurnIn(device, jellyfinId, positionMs, capabilities ?: ClientCapabilities(), audioStreamIndex, mediaSourceId, notOurEncoder, belowBandwidthBps, handoverAtMs, nightSound)
        requireVisible(device, jellyfinId)
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvTokenForClient(jellyfinBase, device)
            ?: throw JellyfinReauthRequiredException("This device's Jellyfin sign-in has expired — re-pair it to continue watching.")
        val identity = JellyfinDeviceIdentity.forDevice(device)
        val itemDetail = jellyfinClient.getItemDetail(jellyfinBase, token, device.jellyfinUserId, jellyfinId)
        // Phase 161 / R209: always false here — restream() forces a transcode (directPlay = false
        // below), and a transcoded output doesn't carry the source's original embedded subtitle
        // streams (text or PGS), so there's nothing to double by sideloading/burning; this path's subs
        // were never affected by either bug.
        val subtitles = buildSubtracks(itemDetail, jellyfinId, jellyfinBase, token, embedContainerSubs = false, hlsSubtitles = capabilities?.let { it.hlsOnly && it.hlsSubtitles } ?: false)
        val chosenSource = chooseMediaSource(itemDetail?.mediaSources.orEmpty(), mediaSourceId, decodesDolbyVisionEl(capabilities))   // phase 314c
        val audio = ticketAudio(itemDetail, jellyfinId, needsTranscode = true, capabilities = capabilities, mediaSourceId = chosenSource)
        // R56: ask Jellyfin (PlaybackInfo + DeviceProfile, with the sub index for Encode burn-in) for the
        // real TranscodingUrl; fall back to a hand-built HLS burn-in URL if PlaybackInfo is unavailable.
        // Bug fix: this used to pass subtitleStreamIndex positionally into what is now the new
        // `capabilities` parameter slot — named args here since burn-in restream doesn't have the
        // original session's capabilities on hand; ClientCapabilities()'s conservative SDR-only default
        // is fine since this path already forces a transcode for the subtitle burn-in regardless.
        // R351 (FR-R351-11) — the burn-in still negotiates SDR-only as before, but with the client's own limits: the
        // channel count, the H.264 size and level, the bitrate ceiling and the audio it plays. Without them a Nest Hub
        // that picked a picture subtitle was sent 1080p and six channels again.
        // R379 — narrowed first, so a burn-in on a device without a platform AC-3 decoder never copies AC-3 either.
        val ghosts = ghostFactsOf(jellyfinId)   // DEB-3642 (FR-3, FR-4)
        val askedAudio = realAudioFor(jellyfinId, ghosts, audioStreamIndex) { audio }   // a burn-in always transcodes: the asked track is carried as it is, never the default's
        val limits = burnInLimits(capabilities?.let { forPlatformAudio(forAudioPick(it, device, itemDetail, chosenSource, ghosts, askedAudio).first) })   // DEB-5916 (FR-44)
        val measuredBps = measuredThroughputOf(device)   // 308 (FR-308-4)
        val take = takeOf(device)   // 309 (FR-309-1)
        val night = nightSoundFor(nightSound, "playback restream", device, jellyfinId, capabilities)   // DEB-10059 (FR-5) — a burn-in always transcodes
        val playbackInfo = jellyfinClient.getPlaybackInfo(jellyfinBase, token, device.jellyfinUserId, jellyfinId, capabilities = limits, subtitleStreamIndex = subtitleStreamIndex, identity = identity, mediaSourceId = chosenSource ?: jellyfinId, audioStreamIndex = askedAudio, throughputCapBps = negotiationCap(capabilities?.hlsAdaptive == true, take, device.isTvApp), noDirect = ghosts.noDirect)
        val negotiated = playbackInfo?.mediaSources?.firstOrNull()?.transcodingUrl
            ?.let { withChannelLimit(if (it.startsWith("http")) it else "$jellyfinBase$it", limits) }
        Logger.info("PlaybackInfo(restream, burn-in): item=$jellyfinId sub=$subtitleStreamIndex audio=${askedAudio ?: "default"} negotiated=${negotiated != null}", "tv")
        // FR-239-2/-5 — `negotiated` is Jellyfin's own URL and is passed through untouched (see the
        // note at [startPlayback]'s streamUrl). Only the hand-built FALLBACK, used when PlaybackInfo is
        // unavailable, is ours to spell — and it is the branch that runs least often, which is exactly
        // why the pre-239 grep would have looked clean while every real transcoded play still carried a
        // Jellyfin-spelled token. `withJellyfinToken` owns the separator too: this concatenation used
        // to start its last fragment with a hand-written `&`.
        val transcodingUrl = negotiated ?: withJellyfinToken(
            withChannelLimit(
                "$jellyfinBase/Videos/$jellyfinId/master.m3u8" +
                    "?DeviceId=${identity.deviceId}" +
                    "&MediaSourceId=${chosenSource ?: jellyfinId}" +
                    "&VideoCodec=h264" +
                    "&AudioCodec=aac" +
                    "&MaxWidth=${limits.maxH264Width.takeIf { it > 0 } ?: 1920}&MaxHeight=${limits.maxH264Height.takeIf { it > 0 } ?: 1080}" +
                    "&SubtitleMethod=Encode" +
                    "&SubtitleStreamIndex=$subtitleStreamIndex",
                limits,
            ),
            token,
        )

        // Phase 180 — found live 2026-08-29: this path forces a transcode on EVERY call (burn-in always
        // transcodes) yet never registered with playbackTracker at all, so its own real Jellyfin
        // playSessionId (playbackInfo?.playSessionId — same distinct-from-playSessionIdFor() namespace
        // as startPlayback's, see stopActiveEncoding's doc) was silently discarded and stopPlayback()
        // could never release it: confirmed with a real NVENC HDR tonemap transcode left running for
        // minutes after an explicit stop. restream() always supersedes whatever startPlayback() already
        // registered for this exact key (same device, same item — R56 restream is mid-session, not a
        // new item), so this is the FR-180-1 supersede path, not a fresh started() call conceptually;
        // reusing started() here is still correct — it releases the entry being replaced (the original
        // direct-play/transcode session's own encode, if it had one) exactly the same way a genuine new
        // session would.
        val startResult = playbackTracker.started(device, jellyfinId, positionMs, playbackInfo?.playSessionId)
        startResult.superseded?.let { old ->
            withContext(NonCancellable) {
                // Phase 312 — a restream replaces the stream of a play that goes on: no stop for Jellyfin.
                if (old.jellyfinPlaySessionId != playbackInfo?.playSessionId) deferSupersededRelease(device, jellyfinId, old.jellyfinPlaySessionId, playbackInfo?.playSessionId, "restream-supersede")
            }
        }
        if (startResult.stopAlreadyArrived) {
            withContext(NonCancellable) {
                playbackTracker.stopped(device, jellyfinId)
                releaseAbandoned(device, jellyfinId, playbackInfo?.playSessionId, startResult.stoppedAtMs, "restream-abandoned")
            }
        }

        return StreamTicket(
            jellyfinBaseUrl = jellyfinBase,
            // R271 — empty, never the token. See StreamTicket.accessToken's own doc for why the field
            // still exists at all.
            accessToken = "",
            itemId = jellyfinId,
            container = "mkv",
            directPlay = false,
            hlsUrl = transcodingUrl,
            startPositionMs = positionMs,
            subtitles = subtitles,
            audio = audio,
            trickplayUrl = null,
            expiresAt = nowMs() + TICKET_TTL_MS,
            // Phase 252 (FR-252-1) — the one fact the client cannot get anywhere else: this subtitle
            // is already in the pixels, so no text track may render beside it.
            burnedSubtitleIndex = subtitleStreamIndex,
            audioStreamIndex = carriedAudioIndex(transcodingUrl, askedAudio),
            versions = ticketVersions(itemDetail?.mediaSources.orEmpty(), chosenSource),   // phase 314c
            mediaSourceId = chosenSource,
            scrubPreviews = scrubPreviewsFor(itemDetail, jellyfinId, chosenSource, device),   // DEB-5849 (FR-2), DEB-8858 (FR-7)
        ).let { withRenditions(it, capabilities, jellyfinBase, jellyfinId, token, identity, playbackInfo?.playSessionId, abandoned = startResult.stopAlreadyArrived, device = device,
            sourceVideoBps = playbackInfo?.mediaSources?.firstOrNull()?.videoBitrate(), measuredBps = measuredBps, take = take,
            // 313d (FR-313-6) — the picked image subtitle's place among the file's own subtitle streams.
            burnSubtitleOrder = embeddedSubtitleOrder(itemDetail?.mediaStreams.orEmpty(), subtitleStreamIndex), burnRequested = true,
            notOurEncoder = notOurEncoder, belowBandwidthBps = belowBandwidthBps, audioBps = audioBitratesOf(itemDetail, chosenSource), nightSound = night) }
    }

    /**
     * Phase 252 (FR-252-2/-3/-4) — [restream]'s un-burn branch: a fresh ticket for the same item at
     * [positionMs], negotiated exactly as [startPlayback] does (so it may direct-play, and then
     * 161/R209's in-container rule applies to its subtitle list), minus everything that belongs to a
     * session's FIRST start: no resume-position read, no `Sessions/Playing` report — the session is
     * already running and its heartbeat continues. Goes through the same [PlaybackTracker.started]
     * supersede handling as the burn-in branch, which is what releases the burn-in encode it replaces.
     */
    private suspend fun restreamWithoutBurnIn(
        device: DeviceData,
        jellyfinId: String,
        positionMs: Long,
        capabilities: ClientCapabilities,
        audioStreamIndex: Int?,
        mediaSourceId: String? = null,
        notOurEncoder: Boolean = false,
        belowBandwidthBps: Long? = null,
        handoverAtMs: Long? = null,
        nightSound: Boolean = false,
    ): StreamTicket {
        requireVisible(device, jellyfinId)
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvTokenForClient(jellyfinBase, device)
            ?: throw JellyfinReauthRequiredException("This device's Jellyfin sign-in has expired — re-pair it to continue watching.")
        val identity = JellyfinDeviceIdentity.forDevice(device)
        val itemDetail = jellyfinClient.getItemDetail(jellyfinBase, token, device.jellyfinUserId, jellyfinId)
        // DEB-2205 (FR-4) — a hand-over ahead of time starts the new stream where the player will switch (H), not where it is now.
        val handoverAt = handoverAtMs?.takeIf { it >= positionMs }
        val startMs = handoverAt ?: positionMs
        val measuredBps = measuredThroughputOf(device)   // 308 (FR-308-4)
        val chosenSource = chooseMediaSource(itemDetail?.mediaSources.orEmpty(), mediaSourceId, decodesDolbyVisionEl(capabilities))   // phase 314c
        // R379 — an audio switch to (or on) an AC-3 track on a device without the platform decoder is re-encoded.
        val ghosts = ghostFactsOf(jellyfinId)   // DEB-3642 (FR-3, FR-4)
        val (capabilities, askedAudio) = forAudioPick(capabilities, device, itemDetail, chosenSource, ghosts,
            realAudioFor(jellyfinId, ghosts, audioStreamIndex) { buildAudioTracks(itemDetail, chosenSource) })   // DEB-5916, DEB-6101 (FR-44)
        val negotiatedCaps = forPlatformAudio(capabilities)
        val take = takeOf(device)   // 309 (FR-309-1)
        // DEB-2205 (FR-4) — a ladder that takes the place of a direct play starts within what the path measured, not at the file's own proof.
        val ladderTake = ladderTakeFor(servedByOf(device.deviceId, jellyfinId) == "direct", take, measuredBps)
        val night = nightSoundFor(nightSound, "playback restream", device, jellyfinId, negotiatedCaps)   // DEB-10059 (FR-5, FR-11)
        val playbackInfo = jellyfinClient.getPlaybackInfo(jellyfinBase, token, device.jellyfinUserId, jellyfinId, capabilities = negotiatedCaps, identity = identity, mediaSourceId = chosenSource ?: jellyfinId, audioStreamIndex = askedAudio, throughputCapBps = recoveryNegotiationCap(negotiationCap(capabilities.hlsAdaptive, take, device.isTvApp), belowBandwidthBps), decodeFailed = decodeFailedOf(device), noDirect = ghosts.noDirect || night)
        val source = playbackInfo?.mediaSources?.firstOrNull()
        val needsTranscode = source != null && !source.supportsDirectPlay && source.transcodingUrl != null
        // 2026-09-24 — this path serves an un-burn AND a plain audio switch (R284), and cannot tell them
        // apart; it used to log every one of them as "un-burn", which misread the soveværelse-TV sweep.
        Logger.info("PlaybackInfo(restream, no burn-in): item=$jellyfinId audio=${askedAudio ?: "default"} directPlay=${source?.supportsDirectPlay} transcode=$needsTranscode", "tv")
        val subtitles = buildSubtracks(itemDetail, jellyfinId, jellyfinBase, token, embedContainerSubs = !needsTranscode && negotiatedCaps.supportsEmbeddedTextSubs, embedWebvttSubs = negotiatedCaps.supportsEmbeddedWebvttSubs, hlsSubtitles = negotiatedCaps.hlsOnly && negotiatedCaps.hlsSubtitles)

        val startResult = playbackTracker.started(device, jellyfinId, positionMs, playbackInfo?.playSessionId)
        startResult.superseded?.let { old ->
            withContext(NonCancellable) {
                if (old.jellyfinPlaySessionId != playbackInfo?.playSessionId) deferSupersededRelease(device, jellyfinId, old.jellyfinPlaySessionId, playbackInfo?.playSessionId, "unburn-supersede")
            }
        }
        if (startResult.stopAlreadyArrived) {
            withContext(NonCancellable) {
                playbackTracker.stopped(device, jellyfinId)
                releaseAbandoned(device, jellyfinId, playbackInfo?.playSessionId, startResult.stoppedAtMs, "unburn-abandoned")
            }
        }

        return StreamTicket(
            jellyfinBaseUrl = jellyfinBase,
            accessToken = "", // R271 — see StreamTicket.accessToken
            itemId = jellyfinId,
            container = "mkv",
            directPlay = !needsTranscode,
            hlsUrl = streamUrlFor(jellyfinBase, jellyfinId, token, identity, source?.transcodingUrl?.takeIf { needsTranscode }, negotiatedCaps, chosenSource),
            startPositionMs = startMs,
            subtitles = subtitles,
            audio = ticketAudio(itemDetail, jellyfinId, needsTranscode, capabilities, chosenSource),
            trickplayUrl = null,
            expiresAt = nowMs() + TICKET_TTL_MS,
            audioStreamIndex = if (needsTranscode) carriedAudioIndex(source?.transcodingUrl, askedAudio) else null,
            versions = ticketVersions(itemDetail?.mediaSources.orEmpty(), chosenSource),   // phase 314c
            mediaSourceId = chosenSource,
            streamBps = if (!needsTranscode && capabilities.reportsDecodeHealth) fileStreamBpsOf(jellyfinId) else null,   // DEB-2205 (FR-4)
            scrubPreviews = scrubPreviewsFor(itemDetail, jellyfinId, chosenSource, device),   // DEB-5849 (FR-2), DEB-8858 (FR-7)
        ).let { withRenditions(it, negotiatedCaps, jellyfinBase, jellyfinId, token, identity, playbackInfo?.playSessionId, abandoned = startResult.stopAlreadyArrived, device = device,
            sourceVideoBps = source?.videoBitrate(), measuredBps = measuredBps, take = ladderTake,
            sourceVideoCodec = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.codec,
            sourceVideoRange = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.videoRangeType,
            sourceWidth = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.width,
            sourceHeight = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.height,
            sourceFrameRate = source?.mediaStreams?.firstOrNull { it.type.equals("Video", ignoreCase = true) }?.frameRate,
            notOurEncoder = notOurEncoder, belowBandwidthBps = belowBandwidthBps, handover = handoverAt != null,
            audioBps = audioBitratesOf(itemDetail, chosenSource), nightSound = night) }
    }

    /**
     * The stream URL for a negotiated session: Jellyfin's own `TranscodingUrl` verbatim when it is
     * transcoding (FR-239-5 — its credential spelling is Jellyfin's to get right, never rewritten
     * here), else our static direct-play URL (FR-239-2 — handed to a player, which cannot attach a
     * header). One spelling, shared by [startPlayback] and [restreamWithoutBurnIn].
     */
    private fun streamUrlFor(jellyfinBase: String, jellyfinId: String, token: String, identity: JellyfinDeviceIdentity, transcodingUrl: String?, capabilities: ClientCapabilities? = null, mediaSourceId: String? = null): String =
        if (transcodingUrl != null) {
            // R351 (FR-R351-10) — the client's channel limit rides the conversion URL even if Jellyfin left it out.
            withChannelLimit(if (transcodingUrl.startsWith("http")) transcodingUrl else "$jellyfinBase$transcodingUrl", capabilities)
        } else {
            // Phase 314c — a version's own file: Jellyfin serves the media source named here.
            withJellyfinToken("$jellyfinBase/Videos/$jellyfinId/stream?Static=true&MediaSourceId=${mediaSourceId ?: jellyfinId}&DeviceId=${identity.deviceId}", token)
        }

    /** The audio list before negotiation (the remembered-choice resolver): container tracks first, external last. */
    private fun buildAudioTracks(itemDetail: JellyfinItemDetail?, mediaSourceId: String? = null): List<AudioTrack> =
        ticketAudioTracks(streamsOf(itemDetail, mediaSourceId), includeExternal = true, externalUrls = emptyMap())

    /**
     * DEB-10765 (DEB-10754 FR-4) — [tracks] with the owner's edition labels, through R382's match of Jellyfin's list onto the file's
     * streams ([withEditions]). The list the remembered-choice resolver reads and the one the ticket carries, so a pick signs and
     * resolves the same on both sides. Unchanged when nothing is labelled, the file is not ours, or the lists do not match.
     */
    private suspend fun withEditionsOf(jellyfinId: String, tracks: List<AudioTrack>): List<AudioTrack> {
        val store = audioEditions?.takeIf { it.hasAny() } ?: return tracks
        val file = localFileOf(jellyfinId) ?: return tracks
        val served = store.served(file.mediaId ?: return tracks, file.episode, file.tracks)
        return withEditions(tracks, file.tracks, ghostFactsFor(file).empty, served)
    }

    /** The resolver's input for [track]: language, title and — DEB-10754 (FR-9) — its edition. */
    private fun AudioTrack.toVersionInput() = dev.jellystructure.shared.tv.VersionInput(language, label, forced = false, isDefault = isDefault, edition = edition)

    /** DEB-3101 (FR-313-5c) — Jellyfin's `BitRate` of each audio stream of the chosen version, by stream index (those it knows). */
    private fun audioBitratesOf(itemDetail: JellyfinItemDetail?, mediaSourceId: String?): Map<Int, Long> =
        streamsOf(itemDetail, mediaSourceId).filter { it.type.equals("Audio", ignoreCase = true) }
            .mapNotNull { s -> s.bitRate?.takeIf { it > 0 }?.let { s.index to it } }.toMap()

    /** Phase 314c — the chosen version's own streams (its sidecar subtitles may differ), else the item's. */
    private fun streamsOf(itemDetail: JellyfinItemDetail?, mediaSourceId: String?): List<dev.jellystructure.auth.JellyfinMediaStream> =
        itemDetail?.mediaSources?.firstOrNull { it.id != null && it.id == mediaSourceId }?.mediaStreams?.takeIf { it.isNotEmpty() }
            ?: itemDetail?.mediaStreams.orEmpty()

    /** Phase 314b — sidecar files a direct-playing client fetches (`/api/tv/stream/{id}/sidecar.mka`). */
    val sidecars = SidecarStreams(streamPlans)

    /** DEB-8494 (FR-3) — a film's sound as a Cast speaker plays it (`/api/tv/stream/{id}/sound/main.m3u8`). */
    val sounds = SoundStreams(streamPlans)

    /** What [openSound] could not do, as the route words it. */
    sealed interface SoundOutcome {
        data class Ready(val stream: dev.jellystructure.shared.tv.SoundStream) : SoundOutcome
        /** No file of ours behind the item (a live channel, a remote source). */
        data object NoFile : SoundOutcome
        /** The picked track is not an embedded one, or Jellyfin's tracks don't match the file's (R382's rule): no safe `-map`. */
        data object TrackNotMapped : SoundOutcome
    }

    /**
     * DEB-8494 (FR-3) — a stereo, audio-only copy of [jellyfinId]'s picked track for a speaker. It works for any playback (a direct play
     * holds no stream id, so the id is minted here, behind the device token and the same visibility gate as a start). The track is placed
     * among the FILE's own audio streams by R382's rule ([fileAudioOrder]); no confident match, or a sidecar track, is [SoundOutcome.TrackNotMapped].
     */
    suspend fun openSound(device: DeviceData, jellyfinId: String, audioStreamIndex: Int?): SoundOutcome {
        requireVisible(device, jellyfinId)
        val file = localFileOf(jellyfinId)?.takeIf { (it.second ?: 0L) > 0L } ?: return SoundOutcome.NoFile
        val jellyfinBase = configStore.current.apiKeys.jellyfinUrl.trimEnd('/')
        val token = jellyfinClient.tvTokenForClient(jellyfinBase, device)
            ?: throw JellyfinReauthRequiredException("This device's Jellyfin sign-in has expired — re-pair it to continue watching.")
        val itemDetail = jellyfinClient.getItemDetail(jellyfinBase, token, device.jellyfinUserId, jellyfinId)
        val ghosts = ghostFactsFor(file).empty
        val all = ticketAudioTracks(streamsOf(itemDetail, null), includeExternal = false, externalUrls = emptyMap())
        val tracks = all.filter { it.index !in ghosts }   // DEB-3642 — a stream that holds no packet is out of both lists, as in [AudioRenditions.register]
        val picked = (audioStreamIndex?.let { want -> tracks.firstOrNull { it.index == want } } ?: tracks.firstOrNull { it.isDefault } ?: tracks.firstOrNull())
            ?: return SoundOutcome.TrackNotMapped
        val order = fileAudioOrder(all, file.tracks, ghosts) ?: return SoundOutcome.TrackNotMapped
        val audioOrder = order.getOrNull(tracks.indexOf(picked)) ?: return SoundOutcome.TrackNotMapped
        val durationMs = file.encoderMs ?: file.second ?: return SoundOutcome.NoFile
        val now = nowMs()
        val id = sounds.register(SoundStreams.Source(file.first, audioOrder, picked.channels, durationMs),
            playbackTracker.playSessionOf(device.deviceId, jellyfinId).orEmpty(), now + TICKET_TTL_MS)
        Logger.info("SOUND: item=$jellyfinId stereo copy of audio ${picked.index} (file order $audioOrder, ${picked.channels ?: "?"} ch) for ${device.deviceId} (DEB-8494 FR-3)", "tv")
        return SoundOutcome.Ready(dev.jellystructure.shared.tv.SoundStream("/api/tv/stream/$id/sound/main.m3u8", durationMs, picked.index))
    }

    /**
     * Phase 314b (FR-314-6) — the ticket's audio list for a negotiated stream: container tracks first, then external ones
     * (a `.mka` sidecar). On a direct play an external track is listed only for a client that opens sidecars
     * ([ClientCapabilities.externalAudio]), with its URL; on a transcode Jellyfin's stream carries whichever track is
     * asked for, sidecar included, so every track is listed and none has a URL.
     */
    private suspend fun ticketAudio(itemDetail: JellyfinItemDetail?, jellyfinId: String, needsTranscode: Boolean, capabilities: ClientCapabilities?, mediaSourceId: String?): List<AudioTrack> {
        val streams = streamsOf(itemDetail, mediaSourceId)
        val canExternal = capabilities?.externalAudio == true
        val urls = mutableMapOf<Int, String>()
        if (!needsTranscode && canExternal && streams.any { it.isExternal && it.type.equals("Audio", ignoreCase = true) }) {
            val local = localFileOf(jellyfinId)?.first
            if (local != null) {
                val now = nowMs()
                for (s in streams.filter { it.isExternal && it.type.equals("Audio", ignoreCase = true) }) {
                    val path = localSidecarPath(local, s.path) ?: continue
                    if (!kotlinx.io.files.SystemFileSystem.exists(kotlinx.io.files.Path(path))) continue
                    urls[s.index] = "/api/tv/stream/${sidecars.register(path, now + TICKET_TTL_MS, now)}/sidecar.mka"
                }
            }
        }
        // A sidecar this client can't be handed (no file found) is left out of a direct play's list, like an older client.
        val tracks = withEditionsOf(jellyfinId, ticketAudioTracks(streams, includeExternal = needsTranscode || canExternal, externalUrls = urls))   // DEB-10765 (FR-4)
        return if (needsTranscode) tracks else tracks.filter { !it.external || it.externalUrl != null }
    }

    /** Phase 314c — a device that decodes dual-layer Dolby Vision itself plays the original; every other the 8.1 version. */
    private fun decodesDolbyVisionEl(c: ClientCapabilities?): Boolean = c != null && c.supportsDolbyVision && c.supportsDolbyVisionEl

    private fun isEmbedImageSubCodec(c: String): Boolean =
        c in setOf("dvd_subtitle", "dvdsub", "vobsub", "dvbsub", "dvb_subtitle")

    private fun isPgsSubCodec(c: String): Boolean =
        c in setOf("hdmv_pgs_subtitle", "pgssub", "pgs")
}

/** DEB-2205 (FR-4) — how long a hand-over's restream waits for our encoder's first segment at H before it answers anyway. */
internal const val HANDOVER_SEGMENT_WAIT_MS = 8_000L

/**
 * Phase 253 (FR-253-2) — the audio track a transcoded stream really carries: the `AudioStreamIndex`
 * Jellyfin wrote into its own `TranscodingUrl` (measured on 12.1.0: present whether or not one was
 * requested, and equal to the request when one was), else what was [requested], else unknown. What
 * Jellyfin DID outranks what it was asked — a ticket states facts.
 */
/**
 * R351 (FR-R351-11) — what a burn-in restream negotiates with: today's conservative default (SDR only, no direct-play
 * list of its own) plus the client's hard limits, so a converted stream never exceeds what the device said it plays.
 * Null (an old client that sends no capabilities) keeps the plain default.
 */
internal fun burnInLimits(capabilities: ClientCapabilities?): ClientCapabilities =
    capabilities?.let {
        ClientCapabilities(
            audioCodecs = it.audioCodecs,
            maxAudioChannels = it.maxAudioChannels,
            hlsOnly = it.hlsOnly,
            maxH264Width = it.maxH264Width,
            maxH264Height = it.maxH264Height,
            maxH264Level = it.maxH264Level,
            maxVideoBitrate = it.maxVideoBitrate,
            maxH264Bitrate = it.maxH264Bitrate,
        )
    } ?: ClientCapabilities()

internal fun carriedAudioIndex(transcodingUrl: String?, requested: Int?): Int? =
    transcodingUrl?.let { Regex("[?&]AudioStreamIndex=(\\d+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.toIntOrNull() }
        ?: requested

/**
 * Phase 179 — moved out of [PlaybackService] (was `private`) so [dev.jellystructure.media.PipelineStepOps]
 * can reuse the exact same text-subtitle predicate [buildSubtracks] uses, rather than a second,
 * possibly-diverging copy. `internal`: visible module-wide, not exported past this Gradle target.
 */
/**
 * 313d (FR-313-6) — a Jellyfin subtitle stream's place among the FILE's own subtitle streams (`-map 0:s:<n>`): its
 * order among the non-external subtitle streams (Jellyfin lists sidecars first and renumbers, R382). Null when it is
 * a sidecar (not in the file) or not found.
 */
/** 313 (FR-313-13) — who served a play: `ours` / `jellyfin` / `direct`, and for ours the words *Playing now* adds. */
data class ServedNow(val how: String, val detail: String? = null)

/** 313 (FR-313-13) — *4 qualities · HEVC HDR* (or *1 quality · H.264*, *… · burned-in subtitles*). */
internal fun encoderWords(plan: EncoderPlan): String = listOfNotNull(
    "${plan.rungs.size} ${if (plan.rungs.size == 1) "quality" else "qualities"}",
    (if (plan.codec == EncoderCodec.HEVC) "HEVC" else "H.264") + if (plan.keepsHdr) " HDR" else "",
    "burned-in subtitles".takeIf { plan.burnSubtitleOrder != null },
    "night sound".takeIf { plan.audio.any { it.nightSound } },   // DEB-10059 (FR-5)
).joinToString(" · ")

internal fun embeddedSubtitleOrder(streams: List<dev.jellystructure.auth.JellyfinMediaStream>, jellyfinIndex: Int): Int? {
    val embedded = streams.filter { it.type.equals("Subtitle", ignoreCase = true) && !it.isExternal }.sortedBy { it.index }
    return embedded.indexOfFirst { it.index == jellyfinIndex }.takeIf { it >= 0 }
}

internal fun isWebvttCodec(c: String?): Boolean = (c?.lowercase()) in setOf("webvtt", "vtt")

internal fun isTextSubCodec(c: String?): Boolean =
    (c?.lowercase()) in setOf("subrip", "srt", "ass", "ssa", "webvtt", "vtt", "mov_text", "text")

/**
 * The token the TV should use for Jellyfin reads/streaming: the paired user token when Jellyfin still
 * accepts it, else the long-lived **server** token. A stale paired token (captured at pairing, later
 * invalidated by Jellyfin) otherwise 401s every call — empty home feed, episodes falling back to a
 * file-path id, malformed stream URLs, black screen. The user's `userId` stays in each request URL,
 * so per-user data (resume/watched/next-up) is still correct under the server token.
 *
 * Validity is cached for [TOKEN_VALID_TTL_MS] so we don't pay a round-trip to Jellyfin on every
 * route handler. On a cache hit this returns instantly; on a miss we fall through to checkToken().
 *
 * Phase 194 — this returns the three-state [TokenCheck], not a `Boolean`. An unreachable Jellyfin and
 * a rejected credential are different facts, and only one of them is a reason to stop trusting the
 * credential. See FR-194-2 for what may be cached, and FR-194-3 for why the two callers below
 * diverge on [TokenCheck.UNKNOWN].
 */
private suspend fun JellyfinClient.cachedTokenCheck(baseUrl: String, device: DeviceData): TokenCheck {
    // Phase 224 (FR-224-4) — before this device's token goes anywhere (checkToken below, tvToken's
    // callers after it), the registry knows whose it is, so no call can send it under Device="Server".
    dev.jellystructure.auth.DeviceIdentityRegistry.remember(device)
    val userToken = device.jellyfinUserToken
    val now = nowMs()
    // FR-300-10 — the ticket is taken at the miss, under the same lock that read the cache.
    val probeTicket: Long = tokenCacheMutex.withLock {
        // Fast path: token was recently validated — skip the Jellyfin round-trip.
        tokenValidUntil[userToken]?.let { if (it > now) return TokenCheck.VALID }
        // Phase 110: negative-cached — known-dead as of a recent check, skip the round-trip too.
        tokenInvalidUntil[userToken]?.let { if (it > now) return TokenCheck.REJECTED }
        ++tokenTicket
    }
    // Slow path: check with Jellyfin. Phase 205 (FR-205-4) — bounded well under the client's own 120s
    // default; a timeout here is UNKNOWN (Jellyfin didn't answer), never REJECTED (that would escalate
    // "could not tell" into a ten-minute household-wide credential rejection).
    var result = dev.jellystructure.ops.boundedOrNull(TOKEN_CHECK_TIMEOUT_MS, "token check") { checkToken(baseUrl, userToken, device.jellyfinUserId) }
        ?: TokenCheckResult(TokenCheck.UNKNOWN, error = "timed out after ${TOKEN_CHECK_TIMEOUT_MS}ms")
    // FR-194-5 — believing a rejection costs the whole household ten minutes of playback, so it does
    // not get to rest on a single round trip. Re-probe once; only a second consecutive REJECTED is
    // believed. This runs only on the already-rare rejection path, never on the cache-served hot one.
    if (result.outcome == TokenCheck.REJECTED && userToken.isNotBlank()) {
        delay(500)
        result = dev.jellystructure.ops.boundedOrNull(TOKEN_CHECK_TIMEOUT_MS, "token check") { checkToken(baseUrl, userToken, device.jellyfinUserId) }
            ?: TokenCheckResult(TokenCheck.UNKNOWN, error = "timed out after ${TOKEN_CHECK_TIMEOUT_MS}ms")
    }
    when (result.outcome) {
        TokenCheck.VALID -> tokenCacheMutex.withLock {
            // FR-300-10 — a 200 that left before a forget, or before a rejection was recorded, is what Jellyfin said
            // for that request: it is returned below, but it does not outlive the event that came after it.
            if ((tokenEventTicket[userToken]?.first ?: 0L) <= probeTicket) {
                tokenValidUntil[userToken] = nowMs() + TOKEN_VALID_TTL_MS
                tokenInvalidUntil.remove(userToken)
                tokenRejectionLogged.remove(userToken)
            }
        }
        TokenCheck.REJECTED -> tokenCacheMutex.withLock {
            tokenValidUntil.remove(userToken)
            tokenInvalidUntil[userToken] = nowMs() + TOKEN_NEGATIVE_TTL_MS
            recordTokenEvent(userToken)
        }
        // FR-194-2 — cache nothing, clear nothing. The next call re-probes. Crucially this must not
        // drop an existing positive entry either: the old `else` branch did, so one blip also threw
        // away a validity we had already established and paid a round trip for.
        TokenCheck.UNKNOWN -> Unit
    }
    // FR-194-4 — say what actually happened. The rejection line is still logged once per transition
    // (Phase 110 FR E), but the UNKNOWN lines are deliberately NOT suppressed by tokenRejectionLogged:
    // a repeat means Jellyfin is flapping, which is exactly what an operator needs to see.
    when (result.outcome) {
        TokenCheck.REJECTED -> if (tokenRejectionLogged.add(userToken)) {
            Logger.warn(
                "TV: Jellyfin rejected this device's paired token " +
                    "(${result.httpStatus?.let { "HTTP $it" } ?: result.error}) for user ${device.jellyfinUserId} " +
                    "— negative-cached ${TOKEN_NEGATIVE_TTL_MS / 60_000}min; re-pair the device",
                "tv",
            )
        }
        TokenCheck.UNKNOWN -> Logger.warn(
            "TV: could not verify paired token for user ${device.jellyfinUserId} — " +
                (result.error?.let { "$it" } ?: "Jellyfin returned HTTP ${result.httpStatus}") +
                "; not cached, will retry",
            "tv",
        )
        TokenCheck.VALID -> Unit
    }
    return result.outcome
}

/**
 * Phase 300 (FR-300-4) — where a borrowing device's rejected token can be replaced from. [RaviloDeviceService] in
 * production (installed by Main.kt); a test installs its own. Null ⇒ no healing, the phase-110 behaviour.
 */
interface BorrowedTokenStore {
    /** The token stored on [device]'s row now; null when the row is gone. */
    fun storedJellyfinToken(deviceId: String, jellyfinUserId: String): String?
    /** Every row of [jellyfinUserId] (any kind; [ReceiverTokenPolicy.donors] filters). */
    fun listByUser(jellyfinUserId: String): List<DeviceData>
    /** Stores [token] (held by [fromDeviceId]) on [device]'s row. */
    fun adoptJellyfinToken(device: DeviceData, token: String, fromDeviceId: String): Boolean
}

private val borrowedTokenStoreLock = Mutex()
private var borrowedTokenStore: BorrowedTokenStore? = null

/** Phase 300 — Main.kt installs the device service; tests install a store and remove it (null) when done. */
suspend fun installBorrowedTokenStore(store: BorrowedTokenStore?) = borrowedTokenStoreLock.withLock { borrowedTokenStore = store }

/** Phase 300 (FR-300-2) — is [token] negative-cached right now (Jellyfin rejected it twice within ten minutes)? */
internal suspend fun isTokenKnownDead(token: String): Boolean =
    token.isNotBlank() && tokenCacheMutex.withLock { (tokenInvalidUntil[token] ?: 0L) > nowMs() }

/** Phase 300 (FR-300-5) — [token] was replaced on its device: check it again before it is trusted. The negative entry stays. */
suspend fun forgetTokenValidity(token: String) = tokenCacheMutex.withLock { tokenValidUntil.remove(token); recordTokenEvent(token) }

/** FR-300-10 — call under [tokenCacheMutex]: [token] was forgotten or rejected now; older probes may not store a VALID. */
private fun recordTokenEvent(token: String) {
    val now = nowMs()
    tokenEventTicket.entries.removeAll { now - it.value.second > TOKEN_EVENT_RETAIN_MS }
    tokenEventTicket[token] = ++tokenTicket to now
}

/**
 * Phase 300 (FR-300-4) — [device] borrows its token (a Cast receiver, a screen) and Jellyfin rejected it. First the
 * token now on its row (a hand-off or a re-sign-in may already have replaced the copy this request carried), then the
 * same user's own sign-ins, most recently seen first. The first one Jellyfin accepts is stored and returned; null when
 * none is. Only ever the same Jellyfin user's tokens. Never logs a token.
 */
private suspend fun JellyfinClient.healBorrowedToken(baseUrl: String, device: DeviceData): String? {
    val store = borrowedTokenStoreLock.withLock { borrowedTokenStore } ?: return null
    val stored = store.storedJellyfinToken(device.deviceId, device.jellyfinUserId) ?: return null
    if (stored.isNotBlank() && stored != device.jellyfinUserToken &&
        cachedTokenCheck(baseUrl, device.copy(jellyfinUserToken = stored)) == TokenCheck.VALID
    ) return stored
    val rows = store.listByUser(device.jellyfinUserId)
    val dead = rows.map { it.jellyfinUserToken }.filter { isTokenKnownDead(it) }.toSet()
    val receiver = device.copy(jellyfinUserToken = stored)
    for (donor in ReceiverTokenPolicy.donors(receiver, rows) { it in dead || it == device.jellyfinUserToken }) {
        if (cachedTokenCheck(baseUrl, donor) != TokenCheck.VALID) continue
        if (!store.adoptJellyfinToken(receiver, donor.jellyfinUserToken, donor.deviceId)) continue
        // The donor's identity was remembered for this token by its own check; this request goes out as the receiver.
        dev.jellystructure.auth.DeviceIdentityRegistry.remember(device.copy(jellyfinUserToken = donor.jellyfinUserToken))
        return donor.jellyfinUserToken
    }
    return null
}

/** Phase 300 — the paired-token check plus FR-300-4's heal: the outcome and the token to use with it. */
private suspend fun JellyfinClient.pairedToken(baseUrl: String, device: DeviceData): Pair<TokenCheck, String> {
    val check = cachedTokenCheck(baseUrl, device)
    if (check != TokenCheck.REJECTED || !ReceiverTokenPolicy.borrowsToken(device.kind)) return check to device.jellyfinUserToken
    val healed = healBorrowedToken(baseUrl, device) ?: return check to device.jellyfinUserToken
    return TokenCheck.VALID to healed
}

internal suspend fun JellyfinClient.tvToken(baseUrl: String, device: DeviceData, serverToken: String): String =
    pairedToken(baseUrl, device).let { (check, token) -> if (check == TokenCheck.VALID) token else serverToken }

/**
 * Security fix (2026-08-02 review, finding H2) — [tvToken] falls back to the long-lived **server**
 * token when the device's paired token has gone stale, which is fine for calls the server makes on
 * the device's behalf without ever showing the token to it. It is NOT fine for [startPlayback]/
 * [restream]: those embed the token directly into the stream URL the client is handed (see
 * `withJellyfinToken`) — so any signed-in device (including a Kids/library-restricted profile) would
 * receive full Jellyfin **admin** credentials the moment its own token went stale, which the
 * surrounding negative-cache logic treats as routine. (R271 stopped populating `StreamTicket.accessToken`,
 * which used to be a second copy of the same credential — the field itself survives, always empty,
 * for wire compatibility; the URL is still the mechanism, so this fix is unchanged either way.) This variant never falls back — it returns
 * null so the caller can surface a clear "re-pair this device" error instead of silently handing out
 * server-admin access.
 *
 * Phase 194 (FR-194-3) — that fix is about never *escalating* a stale device token to server-admin
 * credentials, and it is untouched here: [TokenCheck.REJECTED] still returns null. But on
 * [TokenCheck.UNKNOWN] we hand the device back *its own* token, the one it already holds. No
 * privilege is escalated and no token crosses a boundary it had not already crossed. If the token
 * really is dead the downstream Jellyfin call fails on its own and the client sees a real error —
 * one request later, instead of a ten-minute deterministic outage for every device of that user.
 */
internal suspend fun JellyfinClient.tvTokenForClient(baseUrl: String, device: DeviceData): String? =
    pairedToken(baseUrl, device).let { (check, token) -> if (check != TokenCheck.REJECTED) token else null }

/** Phase 110 (FR E.2) — is this device's paired token currently known-dead? Surfaced by the device
 *  list / health panel so "re-pair this user" is visible instead of a silent server-token fallback. */
fun isTokenNegativeCached(device: DeviceData): Boolean {
    val until = tokenInvalidUntil[device.jellyfinUserToken] ?: return false
    return until > nowMs()
}

@OptIn(ExperimentalForeignApi::class)
private fun nowMs(): Long = memScoped {
    val ts = alloc<timespec>()
    clock_gettime(CLOCK_REALTIME, ts.ptr)
    ts.tv_sec * 1000L + ts.tv_nsec / 1_000_000L
}

/** DEB-2205 (FR-7) — Jellyfin's own write of this client's stop is dated up to this much after the instant we saw it land. */
internal const val CLIENT_STOP_SLACK_MS = 5_000L

/**
 * DEB-2205 (FR-7, amends FR-R292-3) — true when Jellyfin's record for the item was written **after** this client's own
 * last stop of it, i.e. another app or device played it since. False when no stop of ours is known or Jellyfin holds
 * nothing newer: then the client's own position stands (R292: Jellyfin drops a short position under its minimum-resume
 * percentage, and that position is the one it was told).
 */
internal fun jellyfinIsNewerThanClientStop(saved: dev.jellystructure.auth.JellyfinUserData?, lastStopLandedMs: Long?): Boolean {
    val written = saved?.lastPlayedDate?.let { dev.jellystructure.util.isoToEpochTicks(it) }?.div(TICKS_PER_MS) ?: return false
    return lastStopLandedMs != null && written > lastStopLandedMs + CLIENT_STOP_SLACK_MS
}

/**
 * R306 (FR-R306-2) — where a start begins: the client's own position when it sends one (R292's return from
 * the background), else Jellyfin's saved position — except on a Played item, which starts at 0 (R185:
 * Played wins over a leaked position; the page says *Play Again*).
 */
internal fun resolveStartPositionTicks(overrideMs: Long?, saved: dev.jellystructure.auth.JellyfinUserData?): Long =
    overrideMs?.coerceAtLeast(0L)?.let { it * TICKS_PER_MS }
        ?: if (saved?.played == true) 0L else (saved?.playbackPositionTicks ?: 0L)
