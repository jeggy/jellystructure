package dev.jellystructure.monitor

import dev.jellystructure.log.Logger
import dev.jellystructure.model.AdminSessionRow
import dev.jellystructure.model.MonitorBatch
import dev.jellystructure.model.MonitorEvent
import dev.jellystructure.model.MonitorFrame
import dev.jellystructure.model.MonitorImage
import dev.jellystructure.model.MonitorScan
import dev.jellystructure.model.MonitorServer
import dev.jellystructure.model.MonitorSessions
import dev.jellystructure.model.MonitorSnapshot
import dev.jellystructure.model.MonitorSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// DEB-8533 (FR-7, FR-11–FR-14) — what the monitor routes answer from. One hub holds the last state it computed (the Ravilo plays
// and the summary), numbers every change with a `rev`, and hands each open socket the changes of one 1-second window as one frame.

/** FR-14 — close codes. 4401 and 4429 are the monitor's own; 1012 is RFC 6455's *service restart*. */
const val MONITOR_CLOSE_REVOKED: Short = 4401
const val MONITOR_CLOSE_TOO_MANY: Short = 4429
const val MONITOR_CLOSE_RESTART: Short = 1012

/** FR-5 — at most this many open sockets per token; the next is refused. */
const val MONITOR_MAX_SOCKETS_PER_TOKEN = 4

/** FR-14 — a client this many frames behind is sent a fresh `snapshot` instead of the backlog. */
const val MONITOR_MAX_FRAMES_BEHIND = 3

/** DEB-9226 (FR-33) — a picture of a play that ended is still served this long, for a fetch in flight as the play ends. */
const val MONITOR_IMAGE_GRACE_MS = 5 * 60_000L

/** FR-7 (2), FR-11 — what the Jellyfin watcher keeps of the other clients: counts, never a user, a device or a title. */
data class OtherPlays(val playing: Int = 0, val transcoding: Int = 0, val clients: Int = 0)

/** Everything the hub reads, as functions, so a test supplies its own. None of them may call back into the hub. */
class MonitorSources(
    /** Playing now's rows, QA out (FR-10): `SessionPublisher.adminList(includeQa = false).sessions`. Ended ones are dropped here. */
    val ravilo: suspend () -> List<AdminSessionRow>,
    /** The platform of the app a row's target is (`web`, `mac`, …), null when unknown. */
    val platformOf: (targetId: String) -> String? = { null },
    /** FR-7 (2) — the watcher's counts. */
    val other: () -> OtherPlays = { OtherPlays() },
    /** FR-11 — Ravilo devices with an open events socket or a recent Jellyfin session, QA out. */
    val raviloClients: suspend () -> Int = { 0 },
    val server: suspend () -> MonitorServer,
    val scan: suspend () -> MonitorScan,
    /** DEB-9226 (FR-32) — is there a picture behind this (a poster on disk, a cover, a logo)? A row whose picture is not there has `image` null. */
    val imageAvailable: suspend (MonitorImage) -> Boolean = { true },
)

class MonitorHub(
    private val scope: CoroutineScope,
    private val sources: MonitorSources,
    private val nowMs: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
    /** FR-14 — the coalescing window. */
    private val windowMs: Long = 1_000L,
    /** A read inside this long of the last look reuses it: 60 requests a minute never means 60 looks a minute. */
    private val minRefreshMs: Long = 1_000L,
    /** How often the hub looks while it is wanted, for what no event announces (the server's health, the scan, a play's progress). */
    private val tickMs: Long = 10_000L,
    /** FR-8 — a GET keeps the watcher alive this long. */
    private val readDemandMs: Long = 5 * 60_000L,
) {
    private val mutex = Mutex()
    private var state: MonitorState? = null
    private var rev = 0L
    private var lastLookMs = Long.MIN_VALUE / 2
    private var lastReadMs = Long.MIN_VALUE / 2
    private val subs = ArrayList<MonitorSubscription>()
    private var loop: Job? = null
    private var trailing: Job? = null
    /** DEB-9226 (FR-33) — a picture that left the state, and when; dropped after [MONITOR_IMAGE_GRACE_MS]. */
    private val endedImages = HashMap<Pair<String, String>, Long>()
    @kotlin.concurrent.Volatile private var demanded = false

    /** FR-8 — told when the monitor becomes wanted (a socket is open or a GET came in the last 5 minutes) and when it stops being. */
    var onDemand: (Boolean) -> Unit = {}

    // ── reads ─────────────────────────────────────────────────────────────────────────────────────────────────────────

    /** FR-12. */
    suspend fun summary(): MonitorSummary {
        noteRead()
        look(minRefreshMs)
        return mutex.withLock { state!!.summary.copy(rev = rev) }
    }

    /** FR-13. */
    suspend fun sessions(): MonitorSessions {
        noteRead()
        look(minRefreshMs)
        return mutex.withLock {
            val s = state!!
            MonitorSessions(rev, s.sessions, s.summary.otherPlaying)
        }
    }

    /**
     * DEB-9226 (FR-33) — is `(type, id)` the `image` of a play the monitor shows, or showed within [MONITOR_IMAGE_GRACE_MS]? The
     * only question `GET /api/monitor/image` asks: anything else is `not_playing`, an unknown id included.
     */
    suspend fun imageServable(type: String, id: String): Boolean {
        look(minRefreshMs)
        return mutex.withLock {
            val key = type to id
            if (state!!.sessions.any { it.image?.let { i -> i.type == type && i.id == id } == true }) return@withLock true
            val now = nowMs()
            endedImages.entries.removeAll { now - it.value > MONITOR_IMAGE_GRACE_MS }
            key in endedImages
        }
    }

    /** FR-5 — would a new socket for [tokenId] be the 5th? The auth plugin asks before the upgrade and answers 429. */
    suspend fun socketsFull(tokenId: String): Boolean = mutex.withLock { subs.count { it.tokenId == tokenId } >= MONITOR_MAX_SOCKETS_PER_TOKEN }

    // ── sockets ───────────────────────────────────────────────────────────────────────────────────────────────────────

    /** An open socket's feed: the snapshot to send first, then [MonitorSubscription.nextFrame]. */
    class Opened(val subscription: MonitorSubscription, val snapshot: MonitorSnapshot)

    /** FR-14 — opens a feed for [tokenId], or null when it already holds the limit (the route closes that socket 4429). */
    suspend fun subscribe(tokenId: String): Opened? {
        ensureDemand()
        return mutex.withLock {
            if (subs.count { it.tokenId == tokenId } >= MONITOR_MAX_SOCKETS_PER_TOKEN) return@withLock null
            lookLocked(minRefreshMs)
            val sub = MonitorSubscription(tokenId, scope, windowMs) { snapshotNow() }
            subs += sub
            Opened(sub, snapshotLocked())
        }
    }

    suspend fun unsubscribe(sub: MonitorSubscription) {
        mutex.withLock { subs.remove(sub) }
        sub.close(0, "")
    }

    /** FR-2 — closes every open socket of [tokenId] now, with [code]. */
    suspend fun closeToken(tokenId: String, code: Short, reason: String) {
        val closing = mutex.withLock { subs.filter { it.tokenId == tokenId }.also { subs.removeAll(it.toSet()) } }
        for (s in closing) s.close(code, reason)
    }

    /** FR-14 — every open socket, on shutdown (1012). */
    suspend fun closeAll(code: Short, reason: String) {
        val closing = mutex.withLock { subs.toList().also { subs.clear() } }
        for (s in closing) s.close(code, reason)
    }

    suspend fun openSockets(): Int = mutex.withLock { subs.size }

    // ── looking ───────────────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * Something the monitor shows may have changed (a play started, paused or ended; the watcher's counts moved). A look follows
     * within [minRefreshMs] of the last one — a burst of pokes is one look, and the last poke is never lost to the throttle.
     * Does nothing while nobody is watching.
     */
    fun poke() {
        if (!demanded) return
        scope.launch {
            mutex.withLock {
                if (trailing?.isActive == true) return@withLock
                val wait = (lastLookMs + minRefreshMs - nowMs()).coerceAtLeast(0L)
                trailing = scope.launch {
                    delay(wait)
                    mutex.withLock { trailing = null }
                    runCatching { look(0L) }.onFailure { if (it is CancellationException && !currentCoroutineContext().isActive) throw it }   // only the caller's own
                }
            }
        }
    }

    private suspend fun look(maxAgeMs: Long) = mutex.withLock { lookLocked(maxAgeMs) }

    /** One look: reads every source, diffs against the last state and fans the changes out. A failed read keeps the last state. */
    private suspend fun lookLocked(maxAgeMs: Long) {
        val now = nowMs()
        if (state != null && now - lastLookMs < maxAgeMs) return
        val next = try {
            computeState()
        } catch (e: Throwable) {
            if (e is CancellationException && !currentCoroutineContext().isActive) throw e   // only the caller's own
            Logger.warn("Monitor: a look failed: ${e.message}", "monitor")
            if (state == null) throw e
            return
        }
        lastLookMs = now
        val old = state
        state = next
        old?.let { noteEndedImages(it, next, now) }
        if (old == null) return   // the first look is the baseline: there is nobody to tell yet
        val (events, last) = diffMonitor(old, next, rev)
        if (events.isEmpty()) return
        rev = last
        for (s in subs) s.offer(events)
    }

    /** DEB-9226 (FR-33) — what [old] showed and [next] does not stays servable for the grace; what [next] shows needs no entry. */
    private fun noteEndedImages(old: MonitorState, next: MonitorState, now: Long) {
        val shown = next.sessions.mapNotNullTo(HashSet()) { s -> s.image?.let { it.type to it.id } }
        for (s in old.sessions) {
            val i = s.image ?: continue
            if ((i.type to i.id) !in shown) endedImages[i.type to i.id] = now
        }
        endedImages.entries.removeAll { now - it.value > MONITOR_IMAGE_GRACE_MS }
        for (k in shown) endedImages.remove(k)
    }

    private suspend fun computeState(): MonitorState {
        val rows = sources.ravilo().filter { it.endedAt == null }
            .sortedByDescending { it.createdAt }
            .map { row ->
                // FR-32 — a row's picture, only when there is one behind it (a poster not on disk gives null).
                val image = row.monitorImage?.takeIf { sources.imageAvailable(it) }
                row.toMonitorDetail(sources.platformOf(row.targetId), image)
            }
        val other = sources.other()
        val raviloPaused = rows.count { it.state == "paused" }
        val raviloTranscoding = rows.count { it.transcoding }
        val summary = MonitorSummary(
            rev = 0L,
            server = sources.server(),
            playing = rows.size + other.playing,
            raviloPlaying = rows.size,
            raviloPaused = raviloPaused,
            otherPlaying = other.playing,
            transcoding = raviloTranscoding + other.transcoding,
            otherTranscoding = other.transcoding,
            clients = sources.raviloClients() + other.clients,
            scan = sources.scan(),
        )
        return MonitorState(summary, rows)
    }

    private suspend fun snapshotNow(): MonitorSnapshot = mutex.withLock { snapshotLocked() }

    private fun snapshotLocked(): MonitorSnapshot {
        val s = state!!
        return MonitorSnapshot(rev, s.summary.copy(rev = rev), s.sessions.map { it.toSession() })
    }

    // ── demand (FR-8) ─────────────────────────────────────────────────────────────────────────────────────────────────

    private suspend fun noteRead() {
        mutex.withLock { lastReadMs = nowMs() }
        ensureDemand()
    }

    private fun wantedLocked(): Boolean = subs.isNotEmpty() || nowMs() - lastReadMs < readDemandMs

    /** Starts the tick (and tells the watcher to run) when it is not running. */
    private suspend fun ensureDemand() {
        val start = mutex.withLock {
            if (loop?.isActive == true) return@withLock false
            demanded = true
            loop = scope.launch { tickLoop() }
            true
        }
        if (start) onDemand(true)
    }

    private suspend fun tickLoop() {
        while (currentCoroutineContext().isActive) {
            delay(tickMs)
            val stop = mutex.withLock {
                if (wantedLocked()) {
                    false
                } else {
                    // Decided under the lock a read takes, so a read that lands now starts a new loop instead of finding this one.
                    demanded = false
                    loop = null
                    true
                }
            }
            if (stop) {
                onDemand(false)
                return
            }
            runCatching { look(0L) }.onFailure { if (it is CancellationException && !currentCoroutineContext().isActive) throw it }   // only the caller's own
        }
    }
}

/**
 * FR-14 — one open socket's pending frames. The hub [offer]s the changes of each look; a window of [windowMs] after the first
 * of them closes into one frame (the single event, or a `batch`). Frames wait in a short queue for the socket to take them: when
 * [MONITOR_MAX_FRAMES_BEHIND] are already waiting, the queue is dropped and the client is sent a fresh `snapshot` instead.
 */
class MonitorSubscription internal constructor(
    val tokenId: String,
    private val scope: CoroutineScope,
    private val windowMs: Long,
    private val snapshot: suspend () -> MonitorSnapshot,
) {
    private val lock = Mutex()
    private val pending = ArrayList<MonitorEvent>()
    /** A null entry is the *send a fresh snapshot* marker. */
    private val ready = ArrayDeque<MonitorFrame?>()
    private var window: Job? = null
    private var closed = false
    private var closeCode: Short = 0
    private var closeText = ""
    private val wake = Channel<Unit>(Channel.CONFLATED)

    internal suspend fun offer(events: List<MonitorEvent>) {
        lock.withLock {
            if (closed) return
            pending += events
            if (window == null) window = scope.launch { delay(windowMs); closeWindow() }
        }
    }

    private suspend fun closeWindow() {
        lock.withLock {
            window = null
            if (closed || pending.isEmpty()) return
            val frame: MonitorFrame = if (pending.size == 1) pending[0] else MonitorBatch(pending.last().rev, pending.toList())
            pending.clear()
            if (ready.size >= MONITOR_MAX_FRAMES_BEHIND) {
                ready.clear()
                ready.addLast(null)
            } else if (ready.none { it == null }) {
                ready.addLast(frame)
            }   // a snapshot already waits and will be built from newer state than this frame
        }
        wake.trySend(Unit)
    }

    /** The next frame to send, waiting for one; null once the feed is closed ([closeReason] says how). */
    suspend fun nextFrame(): MonitorFrame? {
        while (true) {
            val taken: Taken = lock.withLock {
                when {
                    closed -> Taken.Closed
                    ready.isEmpty() -> Taken.Empty
                    else -> {
                        val f = ready.removeFirst()
                        if (f == null) {
                            // The snapshot is built from the hub's newest state: what was queued behind it, and what is still in its window, is in it.
                            ready.clear()
                            pending.clear()
                            window?.cancel()
                            window = null
                            Taken.NeedsSnapshot
                        } else Taken.Frame(f)
                    }
                }
            }
            when (taken) {
                Taken.Closed -> return null
                Taken.NeedsSnapshot -> return snapshot()
                is Taken.Frame -> return taken.frame
                Taken.Empty -> if (wake.receiveCatching().isClosed) return null
            }
        }
    }

    private sealed interface Taken {
        data object Closed : Taken
        data object Empty : Taken
        data object NeedsSnapshot : Taken
        class Frame(val frame: MonitorFrame) : Taken
    }

    /** Ends the feed: [nextFrame] returns null at once, nothing queued is sent. */
    suspend fun close(code: Short, reason: String) {
        lock.withLock {
            if (closed) return
            closed = true
            closeCode = code
            closeText = reason
            ready.clear()
            pending.clear()
            window?.cancel()
            window = null
        }
        wake.close()
    }

    /** How the feed was closed: the code and reason the socket closes with. Code 0 = the socket's own end. */
    suspend fun closeReason(): Pair<Short, String> = lock.withLock { closeCode to closeText }
}
