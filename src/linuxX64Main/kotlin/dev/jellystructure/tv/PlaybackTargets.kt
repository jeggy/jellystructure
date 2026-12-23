package dev.jellystructure.tv

import dev.jellystructure.log.Logger
import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.currentRow
import dev.jellystructure.shared.tv.CastLoadData
import dev.jellystructure.shared.tv.CastRelayLoadEnvelope
import dev.jellystructure.shared.tv.CastSeenDevice
import dev.jellystructure.shared.tv.CastTrackItem
import dev.jellystructure.shared.tv.PlaybackTarget
import dev.jellystructure.shared.tv.SessionLoadEnvelope
import dev.jellystructure.shared.tv.SessionStartRequest
import dev.jellystructure.shared.tv.SessionView
import dev.jellystructure.shared.tv.TargetCapabilities
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.time.Clock

// ── R370 — one *Play on…* list, start anywhere ────────────────────────────────────────────────────────────────────

/** Review item 12, owner decision 3 — places seen this recently are listed *Not reachable* (TVs, displays, speakers). */
internal const val TARGET_UNREACHABLE_WINDOW_MS = 24L * 60 * 60_000

/**
 * Owner decision 1 — the apps that can relay a speaker launch: Android phones, the desktop apps and (owner, 2026-10-05:
 * *"TVs are a good candidate for being relays"* — on and on the household's network most of the day) Android TVs.
 * A TV shows no cast button (R360's amendment); relaying needs none.
 */
internal val RELAY_PLATFORMS = setOf("phone", "mac", "linux", "tv")

/** One Ravilo app holding its events socket. */
internal data class LiveApp(val device: DeviceData, val features: Set<String>)

/** One Cast device as an app reported seeing it. */
internal data class ReachEntry(val app: DeviceData, val device: CastSeenDevice, val reportedAt: Long)

/**
 * Owner decision 1 — *who can reach what*: each relay-capable app's last `cast_devices_seen` report. A report replaces
 * that app's list; a closed socket drops it.
 */
class CastReach(private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    private val mutex = Mutex()
    private val byApp = HashMap<String, Pair<DeviceData, Pair<List<CastSeenDevice>, Long>>>()

    suspend fun report(app: DeviceData, devices: List<CastSeenDevice>) = mutex.withLock {
        byApp[app.deviceId] = app to (devices.filter { it.kind != "group" } to clock())
    }

    suspend fun drop(appDeviceId: String) = mutex.withLock { byApp.remove(appDeviceId); Unit }

    internal suspend fun entries(): List<ReachEntry> = mutex.withLock {
        byApp.values.flatMap { (app, seen) -> seen.first.map { ReachEntry(app, it, seen.second) } }
    }
}

/**
 * DEB-8622 (FR-5) — the LOAD a relayed launch carries. An episode names itself by its own name under its series, numbers and date (the
 * session's own title is the series', the remote's line), a film by its year; the relay app and the receiver build the card from it.
 */
internal fun relayLoadOf(
    serverUrl: String, code: String, cur: SessionItem, place: String?, tracks: List<CastTrackItem>, currentIndex: Int,
    startMs: Long?, repeat: String, shuffle: Boolean, sessionId: String,
): CastLoadData {
    val card = cur.card
    return CastLoadData(
        serverUrl = serverUrl, code = code, itemId = cur.id, title = card?.episodeTitle ?: cur.title ?: "", kicker = cur.subtitle,
        deviceName = place,
        artUrl = cur.artwork?.let { if (it.startsWith("http")) it else serverUrl.trimEnd('/') + it },
        positionMs = startMs, tracks = tracks, currentIndex = currentIndex,
        repeat = repeat, shuffle = shuffle, sessionId = sessionId,
        seriesName = cur.seriesName, season = card?.season, episode = card?.episode, year = card?.year, airDate = card?.airDate, posterUrl = card?.posterUrl,
    )
}


/**
 * Owner decision 1 — which app relays a launch onto [castDeviceId]: only an Android or desktop app that reports the
 * device and shares the requester's public address; the most recently reporting one. Null = no relay (the place is
 * *Not reachable*). A launch passes over [busy] — apps already driving a cast (found 2026-10-05: the Mac's start on
 * the Køkken hub went to the Pixel while it cast Stue; an Android app holds one Cast session, so it refused and the
 * session ended as *Stopped on Køkken hub*). A room op joins the session's own device, so it passes nothing.
 */
internal fun chooseRelayApp(reach: List<ReachEntry>, castDeviceId: String, callerAddress: String?, liveDeviceIds: Set<String>, busy: Set<String> = emptySet()): DeviceData? =
    reach.filter { it.device.castDeviceId == castDeviceId && (it.app.platform in RELAY_PLATFORMS) && it.app.deviceId in liveDeviceIds &&
        it.app.deviceId !in busy && isNearby(callerAddress, it.app.lastPublicAddress) }
        .maxByOrNull { it.reportedAt }?.app

/** Review item 6 — what an app plays, from its `plays=`; an app that declared nothing (an older build) plays video. */
internal fun appCapabilities(features: Set<String>, platform: String?): TargetCapabilities {
    val declared = features.filter { it.startsWith("plays:") }.map { it.removePrefix("plays:") }.toSet()
    val plays = if (declared.isEmpty()) setOf("video") else declared
    return TargetCapabilities(video = "video" in plays, audio = "music" in plays, display = "video" in plays, book = "book" in plays)
}

/**
 * R380 (FR-R380-11, DEB-919) — book time for [inPartMs] inside [partId]: the parts before it, end to end, plus the
 * place in it. A part the book does not list (a file gone since the session started) keeps its own position, which is
 * the closest honest answer and never a jump to the end of the book.
 */
internal fun bookTimeOf(parts: List<Pair<String, Long>>, partId: String, inPartMs: Long): Long {
    val here = inPartMs.coerceAtLeast(0L)
    if (parts.none { it.first == partId }) return here
    return parts.takeWhile { it.first != partId }.sumOf { it.second.coerceAtLeast(0L) } + here
}

/**
 * R380 (FR-R380-11, DEB-919) — the session kinds an app's `plays=` promises, as the apps' own handler reads them. The
 * capability and the handler are then one set on both sides of the wire: a place is never sent a kind it did not offer.
 */
internal fun appKinds(features: Set<String>): Set<String> = dev.jellystructure.shared.tv.kindsPlayed(
    features.filter { it.startsWith("plays:") }.map { it.removePrefix("plays:") }.joinToString(",").ifEmpty { null })

/**
 * FR-R370-1/-2, review items 6, 7, 12; owner decisions 1–3 — the places [viewer] may start on: Ravilo apps holding their
 * socket (own anywhere, other members' when nearby), Cast devices a relay app on the viewer's network sees, and *Not
 * reachable* receivers seen in the last 24 h. Never a group. [busyOf] gives what plays on a place (as the viewer sees it).
 */
internal fun buildTargets(
    viewer: DeviceData, apps: List<LiveApp>, reach: List<ReachEntry>, receivers: List<DeviceData>,
    receiverCastDevice: Map<String, String>, busyOf: (placeId: String, castDeviceId: String?) -> SessionView?, nowMs: Long,
): List<PlaybackTarget> {
    val out = mutableListOf<PlaybackTarget>()
    // Ravilo apps (a TV only while Ravilo is open on it: it holds a socket only on screen, R293).
    for (a in apps) {
        val d = a.device
        if (d.kind == "cast" || d.kind == "screen") continue
        if (d.jellyfinUserId != viewer.jellyfinUserId && !isNearby(viewer.lastPublicAddress, d.lastPublicAddress)) continue
        if (out.any { it.id == d.deviceId }) continue
        out += PlaybackTarget(
            id = d.deviceId, kind = "app", name = d.displayName.ifBlank { d.deviceId }, icon = targetIcon(d.platform, d.kind),
            capabilities = appCapabilities(a.features, d.platform), busy = busyOf(d.deviceId, null), here = d.deviceId == viewer.deviceId,
            signedInAs = if (d.jellyfinUserId != viewer.jellyfinUserId) firstName(d.jellyfinUsername) else null,
        )
    }
    // Cast devices a relay app on the viewer's network reports.
    val nearbyReach = reach.filter { isNearby(viewer.lastPublicAddress, it.app.lastPublicAddress) && it.app.platform in RELAY_PLATFORMS }
    for (e in nearbyReach.distinctBy { it.device.castDeviceId }) {
        val speaker = e.device.kind == "speaker"
        out += PlaybackTarget(
            id = "cast:${e.device.castDeviceId}", kind = "cast", name = e.device.name, icon = if (speaker) "speaker" else "tv",
            capabilities = TargetCapabilities(video = !speaker, audio = true, display = !speaker, book = false),
            busy = busyOf("cast:${e.device.castDeviceId}", e.device.castDeviceId), castDeviceId = e.device.castDeviceId,
        )
    }
    // Not reachable (owner decision 3): receivers seen in the last 24 h that no relay app on this network sees.
    val reachable = nearbyReach.map { it.device.castDeviceId }.toSet()
    for (r in receivers) {
        if (nowMs - r.lastSeen > TARGET_UNREACHABLE_WINDOW_MS) continue
        val castId = receiverCastDevice[r.deviceId]
        if (castId != null && castId in reachable) continue
        if (r.jellyfinUserId != viewer.jellyfinUserId && !isNearby(viewer.lastPublicAddress, r.lastPublicAddress)) continue
        val name = r.displayName.removePrefix("${CastService.DEVICE_PREFIX} · ").ifBlank { r.deviceId }
        if (out.any { it.name.equals(name, ignoreCase = true) }) continue
        val speaker = r.platform == CastService.AUDIO_PLATFORM
        out += PlaybackTarget(
            id = castId?.let { "cast:$it" } ?: r.deviceId, kind = "cast", name = name, icon = if (speaker) "speaker" else "tv",
            capabilities = TargetCapabilities(video = !speaker, audio = true, display = !speaker), reachable = false,
            busy = busyOf(r.deviceId, castId), castDeviceId = castId, reason = "no_relay", lastSeen = r.lastSeen,
        )
    }
    return mergeTvApps(out, apps)
}

/**
 * R380 (owner decision 2) — a TV running Ravilo is ONE place: its app's row (named as Cast names it, from its socket's
 * `cast_name`) takes the Cast place of that name, which a relay lists from the TV's built-in Cast device. The app's row
 * keeps the app's id (a start goes to the app, R370's `session_load`) and gains the Cast device id.
 */
internal fun mergeTvApps(targets: List<PlaybackTarget>, apps: List<LiveApp>): List<PlaybackTarget> {
    val castNames = apps.mapNotNull { a ->
        a.features.firstOrNull { it.startsWith(CAST_NAME_FEATURE) }?.removePrefix(CAST_NAME_FEATURE)?.let { a.device.deviceId to it }
    }.toMap()
    if (castNames.isEmpty()) return targets
    val out = targets.toMutableList()
    for ((appId, castName) in castNames) {
        val i = out.indexOfFirst { it.id == appId && it.kind == "app" }
        if (i < 0) continue
        val cast = out.firstOrNull { it.kind == "cast" && it.name.equals(castName, ignoreCase = true) }
        out[i] = out[i].copy(name = castName, castDeviceId = cast?.castDeviceId ?: out[i].castDeviceId, busy = out[i].busy ?: cast?.busy)
        if (cast != null) out.remove(cast)
    }
    return out
}

/** R370 — the outcome of a start. */
internal sealed interface StartResult2 {
    data class Started(val session: SessionRec, val loadHere: Boolean, val castDeviceId: String?) : StartResult2
    data object Busy : StartResult2
    data object Forbidden : StartResult2
    data object Unreachable : StartResult2
    data object BadRequest : StartResult2
    /** DEB-2518 (FR-6) — an item the caller cannot see: answered 404, with nothing written. */
    data object NotFound : StartResult2
    /** R372 — a move on an old revision. */
    data class Stale(val session: SessionRec) : StartResult2
}

/**
 * R370 — the start route's work (FR-R370-3/-4/-5, review items 1, 8, 10): creates the `starting` session, then loads
 * it — `session_load` to an app, the caller's own LOAD (when its discovery sees the Cast device), or a relay launch.
 */
class SessionStarter(
    private val sessions: PlaybackSessions,
    private val control: SessionControl,
    private val devices: RaviloDeviceService,
    private val bus: TvEventBus,
    private val castService: CastService,
    internal val reach: CastReach,
    private val serverUrl: () -> String,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val json = Json { encodeDefaults = true; explicitNulls = false }

    /**
     * DEB-2518 (FR-6) — whether [DeviceData] may see an item of [kind]: wired to the same `canSee` the session list uses, so
     * a start is held to the rule the item's own routes already apply (film and episode: the catalogue's `visibleTo`, as
     * `requireVisible` in playback; music and audiobook: the tag-aware `musicVisible`). Open until Main wires it.
     */
    internal var canSee: suspend (viewer: DeviceData, kind: String, itemId: String, bookId: String?) -> Boolean = { _, _, _, _ -> true }

    /** DEB-9339 (R370 FR-R370-13) — an episode's series' Jellyfin id, for the `session_load` of an episode; null when unknown. */
    internal var seriesOf: suspend (episodeId: String) -> String? = { null }

    /** DEB-10345 (R370 FR-R370-14) — a film's or an episode's intro/credits markers, for its `session_load`; null when none are known. */
    internal var segmentsOf: suspend (itemId: String) -> dev.jellystructure.shared.tv.TvSegmentMarkers? = { null }

    /** Main: the music queue's facts for a relay LOAD (title, artist, cover …). */
    internal var trackItem: suspend (String) -> CastTrackItem? = { null }

    /**
     * R380 (FR-R380-11, DEB-919) — one book's parts in our order, `(part item id, length)`. A live book session's own
     * position is the position in the **part** it plays (281's heartbeat), and a `session_load` carries book time, so
     * the move needs the parts before this one to convert between the two.
     */
    internal var bookParts: suspend (bookId: String) -> List<Pair<String, Long>> = { emptyList() }

    /**
     * R380 (FR-R380-17, DEB-1100) — one listener's stored place in one book, as `audiobook_progress` holds it. This is
     * the place of record for a book: a start that carries no place of its own resolves from here (see [start]), so a
     * *Play on… ▸ a TV* on a loaded-but-stopped book resumes where the listener really is rather than wherever the
     * tapping device's engine happens to be parked.
     */
    internal var bookPlace: suspend (userId: String, bookId: String) -> dev.jellystructure.model.AudiobookProgress? = { _, _ -> null }

    internal suspend fun liveApps(): List<LiveApp> = bus.liveSockets().mapNotNull { (u, d, f) ->
        devices.listSessions(d).firstOrNull { it.jellyfinUserId == u }?.let { LiveApp(it, f) }
    }

    /** `targets_changed` to every `features=sessions` socket (review item 11) — the open sheet re-reads. */
    fun targetsChanged() = bus.notifySessions { _, _ -> """{"type":"targets_changed"}""" }

    internal suspend fun start(caller: DeviceData, req: SessionStartRequest): StartResult2 {
        if (req.items.isEmpty()) return StartResult2.BadRequest
        // R380 (FR-R380-11, DEB-919) — one kind, or none: `book` is read as `audiobook` (it is the `plays=` token, and
        // QA's own repro used it), and an unknown kind is refused here rather than becoming a session in the video lane
        // that no app has an arm for and the load watchdog ends `failed` 10 s later.
        val kind = dev.jellystructure.shared.tv.sessionKindOf(req.kind) ?: return StartResult2.BadRequest
        // Owner decision 4 — books never cast.
        val castTarget = req.targetId.startsWith("cast:")
        if (castTarget && kind == SessionKind.AUDIOBOOK) return StartResult2.BadRequest
        // DEB-2518 (FR-6) — the caller must be able to see what it starts, and the place must be one it is offered. This runs
        // before anything is written: a replaced session ends, and `describe()` puts the title and still into the row.
        val bookIdOf = if (kind == SessionKind.AUDIOBOOK) req.items.getOrNull(req.index) ?: req.items.first() else null
        if (req.items.any { !canSee(caller, kind, it, bookIdOf) }) return StartResult2.NotFound
        if (targetsFor(caller) { null }.none { it.id == req.targetId }) return StartResult2.Unreachable
        // Review item 10 — replacing a busy place; across users only with 304's switch on.
        req.replace?.let { r ->
            val busy = sessions.get(r.sessionId)
            if (busy != null && busy.live) {
                if (!control.mayControl(caller, false, busy)) return StartResult2.Forbidden
                sessions.end(busy.id, "replaced", by = caller)
                if (bus.isConnected(busy.targetId)) bus.notifyPlaystateCommand(busy.ownerUserId, busy.targetId, "Stop", null)
            }
        }
        // R380 (FR-R380-12, DEB-919) — a book start's items ARE the book, so the book's own facts are asked for by its
        // id: without this every book session's queue row was `{"id": …}` alone and the book showed as nameless.
        val bookId = bookIdOf
        val items = req.items.map { id -> sessions.describe(id, id.takeIf { kind == SessionKind.AUDIOBOOK })?.second ?: SessionItem(id) }
        val options = SessionOptions(shuffle = req.shuffle, repeat = req.repeat)
        // R380 (FR-R380-17, DEB-1100) — a book's place of record is the server's, so a book start whose place is absent
        // **or zero** takes it from this listener's own `audiobook_progress`, in book time. Zero is read as absent
        // because the sheet is a book start's only road and never means *restart* there: a genuine *Start over* has
        // already written the stored place to 0 and resolves to 0 back through the store. A stored place marked
        // finished resolves to nothing, so a finished book starts at the beginning rather than at its end — the same
        // `!it.finished` rule the app's own book arm applies, moved to in front of the wire. A move is untouched: it
        // converts the live row's own position, which is authoritative by definition.
        val stored = if (bookId != null && (req.startMs ?: 0L) == 0L)
            bookPlace(caller.jellyfinUserId, bookId)?.takeIf { it.finishedAt == null }?.bookPositionMs else null
        val startMs = stored ?: req.startMs ?: 0L
        if (!castTarget) {
            val target = liveApps().firstOrNull { it.device.deviceId == req.targetId }?.device ?: return StartResult2.Unreachable
            val busy = sessions.all().firstOrNull { it.live && it.targetId == target.deviceId && it.lane == sessionLane(kind) }
            if (busy != null && req.replace == null && req.moveOf == null) return StartResult2.Busy
            val rec = sessions.createStarting(caller, "app", target.deviceId, sessions.placeNameOf(target), kind, items, req.index, startMs, options, caller, bookId = bookId)
            val tracks = if (kind == SessionKind.MUSIC) req.items.mapNotNull { trackItem(it) } else emptyList()
            val env = SessionLoadEnvelope(sessionId = rec.id, kind = kind, items = req.items, index = req.index, startMs = startMs,
                shuffle = req.shuffle, repeat = req.repeat, title = items.getOrNull(req.index)?.title, tracks = tracks,
                senderName = senderNameOf(caller),
                // FR-R380-11 — a book is named on the envelope, and its place is book time; FR-R380-17 — resolved from
                // the store when the start carried none, exactly where the request's own number would have gone.
                bookId = bookId, bookMs = (stored ?: req.startMs).takeIf { kind == SessionKind.AUDIOBOOK },
                seriesId = if (kind == SessionKind.EPISODE) req.items.getOrNull(req.index)?.let { seriesOf(it) } else null,
                segments = if (kind == SessionKind.EPISODE || kind == SessionKind.FILM) req.items.getOrNull(req.index)?.let { segmentsOf(it) } else null)
            bus.notifyDevice(target.jellyfinUserId, target.deviceId, json.encodeToString(SessionLoadEnvelope.serializer(), env))
            Logger.info("Playback sessions: ${rec.id} start $kind on ${target.deviceId} from ${caller.deviceId} → session_load", "tv")
            // R380 (found live 2026-10-09) — music the caller plays itself moves to the place it started it on: its own
            // session ends and its player stops, so *Playing everywhere* lists the song once (the server road used to
            // leave the phone's session — and its music — running beside the TV's).
            handedOver(sessions.all(), caller.deviceId, kind, rec.id).forEach { mine ->
                sessions.end(mine.id, "moved", by = caller)
                if (bus.isConnected(caller.deviceId)) bus.notifyPlaystateCommand(mine.ownerUserId, caller.deviceId, "Stop", null)
                Logger.info("Playback sessions: ${mine.id} on ${caller.deviceId} ended — its music went to ${target.deviceId} (${rec.id})", "tv")
            }
            return StartResult2.Started(rec, loadHere = false, castDeviceId = null)
        }
        val castId = req.targetId.removePrefix("cast:")
        val seen = reach.entries().filter { it.device.castDeviceId == castId }
        val name = seen.firstOrNull()?.device?.name ?: castId
        val callerSees = seen.any { it.app.deviceId == caller.deviceId }
        val rec = sessions.createStarting(caller, "cast", "cast:$castId", name, kind, items, req.index, startMs, options, caller, castDeviceId = castId)
        if (callerSees && caller.platform in RELAY_PLATFORMS) {
            Logger.info("Playback sessions: ${rec.id} start $kind on $name from ${caller.deviceId} → its own LOAD (it sees the device)", "tv")
            return StartResult2.Started(rec, loadHere = true, castDeviceId = castId)
        }
        val live = bus.liveSockets().map { it.second }.toSet()
        val relay = chooseRelayApp(seen, castId, caller.lastPublicAddress, live, busy = sessions.linkHolders())
        Logger.info("Playback sessions: ${rec.id} start $kind on $name from ${caller.deviceId} → ${relay?.let { "relay ${it.deviceId}" } ?: "no relay (seen by ${seen.joinToString { it.app.deviceId }.ifEmpty { "no app" }})"}", "tv")
        if (relay == null) { sessions.end(rec.id, "failed"); return StartResult2.Unreachable }
        if (!relayLaunch(caller, relay, rec, castId, items, req)) { sessions.end(rec.id, "failed"); return StartResult2.Unreachable }
        return StartResult2.Started(rec, loadHere = false, castDeviceId = castId)
    }

    /** Owner decision 1 — the relay launch: a hand-off minted for the person who started it, sent to the relay app. */
    internal suspend fun relayLaunch(owner: DeviceData, relay: DeviceData, rec: SessionRec, castId: String, items: List<SessionItem>, req: SessionStartRequest): Boolean {
        val code = runCatching { castService.mint(owner, castId, rec.id) }.getOrNull() ?: return false
        val cur = items.getOrNull(req.index) ?: items.first()
        val music = rec.kind == SessionKind.MUSIC
        val tracks = if (music) items.map { it.id }.mapNotNull { trackItem(it) } else emptyList()
        // FR-R378-3 — the receiver enrols under the name the LOAD gives it, and its redeem names the session's place: a
        // relayed launch carries the speaker's own name (a move's is `movingTo`, not yet the row's place), or the session
        // read *Chromecast* — the enrolment default — instead of the room.
        val place = (rec.movingTo ?: rec.targetName).trim().takeIf { it.isNotEmpty() && it != castId }
        val load = relayLoadOf(serverUrl(), code.code, cur, place, tracks, if (music) req.index else -1, req.startMs, req.repeat, req.shuffle, rec.id)
        val env = CastRelayLoadEnvelope(sessionId = rec.id, castDeviceId = castId, load = load)
        bus.notifyDevice(relay.jellyfinUserId, relay.deviceId, json.encodeToString(CastRelayLoadEnvelope.serializer(), env))
        sessions.record(rec.id, "relayed", relay.deviceId, castId)
        Logger.info("Playback sessions: ${rec.id} relay launch on $castId sent to ${relay.deviceId} (hand-off for ${owner.deviceId})", "tv")
        return true
    }

    /**
     * R372 (FR-R372-2/-3, review item 2, owner decisions 2 and 4) — move a session to another single place: a Ravilo app
     * gets `session_load` (the queue, the place 2 s back, the same session id); a Cast device the caller's own discovery
     * sees is the caller's own LOAD (`load_here`); any other Cast device is a relay launch. A film or an episode moves
     * only to a video place.
     */
    /**
     * 304b / R372 (FR-R372-2) — the admin's *Move to…*: the same move, made as the session's owner device (whose places
     * the list shows), never asked to load the Cast LOAD itself (the admin page has no Cast): a Cast place goes by relay.
     */
    internal suspend fun ownerDeviceOf(s: SessionRec): DeviceData? =
        (s.startedByDeviceId?.let { devices.listSessions(it) }.orEmpty() + devices.listSessions(s.targetId))
            .firstOrNull { it.jellyfinUserId == s.ownerUserId }

    internal suspend fun move(caller: DeviceData, sessionId: String, req: dev.jellystructure.shared.tv.SessionMoveRequest, admin: Boolean = false): StartResult2 {
        val s = sessions.get(sessionId)?.takeIf { it.live } ?: return StartResult2.BadRequest
        if (!admin && !control.mayControl(caller, false, s)) return StartResult2.Forbidden
        if (req.revision != null && req.revision != s.revision) return StartResult2.Stale(s)
        val targetId = if (req.targetId == "here") caller.deviceId else req.targetId
        if (targetId == s.targetId) return StartResult2.Started(s, loadHere = false, castDeviceId = null)
        val now = clock()
        val pos = s.positionMs + if (s.state == SessionState.PLAYING) (now - s.positionAt).coerceAtLeast(0L) else 0L
        val startMs = moveStartMs(pos)
        val ids = s.options.queueIds.ifEmpty { listOf(s.itemId) }
        val index = if (s.options.queueKnown) s.queueIndex.coerceIn(0, ids.lastIndex) else ids.indexOf(s.itemId).coerceAtLeast(0)
        val video = s.kind == SessionKind.FILM || s.kind == SessionKind.EPISODE
        if (!targetId.startsWith("cast:")) {
            val app = liveApps().firstOrNull { it.device.deviceId == targetId } ?: return StartResult2.Unreachable
            // R380 (FR-R380-11, DEB-919) — the kind this session is must be one the place says it plays, not merely
            // audio-ish: a move onto a place that does not play books is refused here instead of being dropped there.
            if (s.kind !in appKinds(app.features)) return StartResult2.BadRequest
            val moving = sessions.beginMove(s.id, targetId, sessions.placeNameOf(app.device)) ?: return StartResult2.BadRequest
            val tracks = if (s.kind == SessionKind.MUSIC) ids.mapNotNull { trackItem(it) } else emptyList()
            // FR-R380-11 — a book's place on the wire is book time; the row's own position is the part's.
            val bookMs = if (s.kind == SessionKind.AUDIOBOOK && s.bookId != null)
                moveStartMs(bookTimeOf(bookParts(s.bookId), s.itemId, pos)) else null
            val env = SessionLoadEnvelope(sessionId = s.id, kind = s.kind, items = ids, index = index, startMs = startMs,
                shuffle = s.options.shuffle, repeat = s.options.repeat ?: "off", title = s.current?.title, tracks = tracks,
                senderName = senderNameOf(caller).takeIf { !admin }, bookId = s.bookId, bookMs = bookMs,
                seriesId = if (s.kind == SessionKind.EPISODE) ids.getOrNull(index)?.let { seriesOf(it) } else null,
                segments = if (video) ids.getOrNull(index)?.let { segmentsOf(it) } else null)
            bus.notifyDevice(app.device.jellyfinUserId, app.device.deviceId, json.encodeToString(SessionLoadEnvelope.serializer(), env))
            sessions.record(s.id, "moving", caller.deviceId, app.device.displayName)
            Logger.info("Playback sessions: ${s.id} move to ${app.device.deviceId} from ${caller.deviceId} → session_load at $startMs ms", "tv")
            return StartResult2.Started(moving, loadHere = false, castDeviceId = null)
        }
        if (s.kind == SessionKind.AUDIOBOOK) return StartResult2.BadRequest   // owner decision 4 (R370) — books never cast
        val castId = targetId.removePrefix("cast:")
        val seen = reach.entries().filter { it.device.castDeviceId == castId }
        if (video && seen.any { it.device.kind == "speaker" }) return StartResult2.BadRequest
        val name = seen.firstOrNull()?.device?.name ?: castId
        val callerSees = !admin && seen.any { it.app.deviceId == caller.deviceId } && caller.platform in RELAY_PLATFORMS
        val moving = sessions.beginMove(s.id, targetId, name) ?: return StartResult2.BadRequest
        Logger.info("Playback sessions: ${s.id} move to $name from ${caller.deviceId}${if (admin) " (admin)" else ""} → ${if (callerSees) "its own LOAD" else "relay"}", "tv")
        if (callerSees) return StartResult2.Started(moving, loadHere = true, castDeviceId = castId)
        val relay = chooseRelayApp(seen, castId, caller.lastPublicAddress, bus.liveSockets().map { it.second }.toSet(), busy = sessions.linkHolders())
            ?: return StartResult2.Unreachable
        val owner = devices.listSessions(s.startedByDeviceId ?: caller.deviceId).firstOrNull { it.jellyfinUserId == s.ownerUserId } ?: caller
        val items = ids.map { id -> if (id == s.itemId) s.current ?: SessionItem(id) else sessions.describe(id, s.bookId)?.second ?: SessionItem(id) }
        if (!relayLaunch(owner, relay, moving, castId, items, SessionStartRequest(targetId = targetId, kind = s.kind, items = ids, index = index,
                startMs = startMs, shuffle = s.options.shuffle, repeat = s.options.repeat ?: "off"))) return StartResult2.Unreachable
        return StartResult2.Started(moving, loadHere = false, castDeviceId = castId)
    }

    /** R369/R372 — `play` on a paused, offline cast session from an app without Cast: the relay launches it again. */
    internal suspend fun relayResume(s: SessionRec): Boolean {
        val castId = s.castDeviceId ?: sessions.castDeviceOfReceiver(s.targetId) ?: return false
        val owner = devices.listSessions(s.startedByDeviceId ?: return false).firstOrNull { it.jellyfinUserId == s.ownerUserId } ?: return false
        val live = bus.liveSockets().map { it.second }.toSet()
        val relay = chooseRelayApp(reach.entries(), castId, owner.lastPublicAddress, live) ?: return false
        val ids = s.options.queueIds.ifEmpty { listOf(s.itemId) }
        val items = ids.map { id -> if (id == s.itemId) s.current ?: SessionItem(id) else sessions.describe(id, s.bookId)?.second ?: SessionItem(id) }
        return relayLaunch(owner, relay, s, castId, items,
            SessionStartRequest(targetId = "cast:$castId", kind = s.kind, items = ids, index = s.queueIndex.coerceIn(0, ids.lastIndex), startMs = s.positionMs,
                shuffle = s.options.shuffle, repeat = s.options.repeat ?: "off"))
    }

    /** R371 — the relay for a room op: an app on that network that sees the device and declared `group_control`. */
    internal suspend fun relayAppFor(s: SessionRec): DeviceData? {
        val castId = s.options.sound?.castDeviceId ?: s.castDeviceId ?: sessions.castDeviceOfReceiver(s.targetId) ?: return null
        val owner = devices.listSessions(s.startedByDeviceId ?: return null).firstOrNull() ?: return null
        val grouping = bus.liveSockets().filter { dev.jellystructure.shared.tv.EVENTS_FEATURE_GROUP_CONTROL in it.third && dev.jellystructure.shared.tv.EVENTS_FEATURE_SESSION_CONTROL in it.third }
        return chooseRelayApp(reach.entries(), castId, owner.lastPublicAddress, grouping.map { it.second }.toSet())
    }

    internal suspend fun relayAvailable(s: SessionRec): Boolean {
        val castId = s.castDeviceId ?: sessions.castDeviceOfReceiver(s.targetId) ?: return false
        val owner = devices.listSessions(s.startedByDeviceId ?: return false).firstOrNull() ?: return false
        return chooseRelayApp(reach.entries(), castId, owner.lastPublicAddress, bus.liveSockets().map { it.second }.toSet()) != null
    }

    /** `GET /api/tv/playback/targets` for [viewer]. */
    internal suspend fun targetsFor(viewer: DeviceData, viewOf: suspend (SessionRec) -> SessionView?): List<PlaybackTarget> {
        val all = sessions.all().filter { it.live }
        val byPlace = HashMap<String, SessionView?>()
        for (s in all) {
            val v = viewOf(s)
            byPlace[s.targetId] = v
            (s.castDeviceId ?: sessions.castDeviceOfReceiver(s.targetId))?.let { byPlace["cast:$it"] = v }
            // DEB-8494 (FR-11) — a speaker a TV's film sound plays on is busy, with that session as the reason (the speaker's own place wins when it has a session).
            s.options.sound?.let { if (!byPlace.containsKey("cast:${it.castDeviceId}")) byPlace["cast:${it.castDeviceId}"] = v }
        }
        val receivers = devices.allDevices().filter { it.kind == "cast" }.groupBy { it.deviceId }.map { (_, rows) -> rows.currentRow()!! }
        return buildTargets(viewer, liveApps(), reach.entries(), receivers, sessions.receiversByCastDevice().entries.associate { (c, r) -> r to c },
            { place, castId -> byPlace[place] ?: castId?.let { byPlace["cast:$it"] } }, clock())
    }

    /** The `cast_devices_seen` socket message (owner decision 1). */
    suspend fun onCastDevicesSeen(app: DeviceData, text: String) {
        val obj = runCatching { Json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject }.getOrNull() ?: return
        if ((obj["type"] as? kotlinx.serialization.json.JsonPrimitive)?.content != "cast_devices_seen") return
        val arr = obj["devices"] as? kotlinx.serialization.json.JsonArray ?: return
        val list = arr.mapNotNull { runCatching { Json { ignoreUnknownKeys = true }.decodeFromJsonElement(CastSeenDevice.serializer(), it) }.getOrNull() }
        Logger.info("Playback sessions: ${app.deviceId} sees ${list.size} Cast devices: ${list.joinToString { "${it.name} (${it.kind})" }}", "tv")
        // DEB-9167 — the `app` the events socket holds was read at its sign-in, before the socket's own address stamp
        // ([RaviloDeviceService.recordAddress]), so a freshly signed-in device carried none for as long as that socket lived and
        // [chooseRelayApp]'s `isNearby` skipped it. The report keeps the row as stored now.
        val current = devices.listSessions(app.deviceId).firstOrNull { it.jellyfinUserId == app.jellyfinUserId } ?: app
        reach.report(current, list)
        targetsChanged()
    }
}

/** R380 — the name a TV shows as *Playing from {device}*: the device row's own name, none when it has none. */
internal fun senderNameOf(caller: DeviceData): String? = caller.displayName.trim().takeIf { it.isNotEmpty() }

/**
 * R380 (found live 2026-10-09) — the caller's own live music sessions a start of music on another Ravilo app takes over
 * (the phone's *Play on… ▸ Stue TV* while the phone plays it): music, playing on the caller itself, not [newId].
 * Anything else (a film, a book, music on a speaker the caller drives) is left alone.
 */
internal fun handedOver(all: List<SessionRec>, callerDeviceId: String, kind: String, newId: String): List<SessionRec> =
    if (kind != SessionKind.MUSIC) emptyList()
    else all.filter { it.live && it.id != newId && it.targetId == callerDeviceId && it.kind == SessionKind.MUSIC }
