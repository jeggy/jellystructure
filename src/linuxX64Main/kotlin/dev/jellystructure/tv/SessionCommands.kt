package dev.jellystructure.tv

import dev.jellystructure.log.Logger
import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.currentRow
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.shared.tv.EVENTS_FEATURE_SESSION_CONTROL
import dev.jellystructure.shared.tv.SESSION_OPS_CONTROL
import dev.jellystructure.shared.tv.SESSION_OPS_INDEX_MOVING
import dev.jellystructure.shared.tv.SESSION_OPS_LEGACY
import dev.jellystructure.shared.tv.SessionCommandEnvelope
import dev.jellystructure.shared.tv.SessionCommandRequest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.time.Clock

// ── R369 — any Ravilo app (and the admin, 304b) controls a session through the server ─────────────────────────────

/** Dev review item 4a — the ops checked against the session's revision: what moves the queue's place or the
 *  playhead, and every queue edit. Play, pause, stop, volume and mute never are (they cannot conflict). */
internal fun revisionChecked(op: String): Boolean =
    op in SESSION_OPS_INDEX_MOVING || op == "seek" || op.startsWith("queue_")

internal sealed interface CommandVerdict {
    data object Accept : CommandVerdict
    /** 409 `{ reason: stale, session }` — the app redraws and does nothing more. */
    data object Stale : CommandVerdict
}

/** FR-R369-1, review item 4a/b — a checked op on an old revision is stale; an unchecked one is applied anyway. */
internal fun sessionCommandVerdict(op: String, revision: Long?, s: SessionRec): CommandVerdict =
    if (revisionChecked(op) && revision != null && revision != s.revision) CommandVerdict.Stale else CommandVerdict.Accept

/** How a command reaches the session's target (FR-R369-2, review items 1, 2, 11). */
internal sealed interface CommandRoute {
    /** The target declared `session_control`: `session_command` on its socket. */
    data object SessionCommand : CommandRoute
    /** An older target: today's `playstate_command` ([command] in Jellyfin's Playstate names). */
    data class LegacyPlaystate(val command: String, val seekMs: Long? = null) : CommandRoute
    /** An older target: today's `player_command`. */
    data class LegacyPlayerCommand(val command: String, val argsJson: String? = null) : CommandRoute
    /** The receiver is in its reconnect gap: the phone that sent the cast relays it on its Cast link. */
    data object ViaSender : CommandRoute
    /** R370 — a cast session whose receiver closed: a relay app launches it again (only `play`). */
    data object RelayLoad : CommandRoute
    /** The op is not one this target obeys (absent from its `ops`). */
    data object NotOffered : CommandRoute
    /**
     * R372 (FR-R372-9, amendment 2026-10-12) — *End* on a place that cannot be reached: nothing is delivered and the
     * command still succeeds, because *End* is an instruction about **our own row**, not about the place. The place has
     * already been force-stopped by the 110 watchdog and its position written, so there is nothing left to say to it.
     */
    data object EndOurRow : CommandRoute
    /** No socket, no sender, no relay: `409 { reason: unreachable }`. */
    data object Unreachable : CommandRoute
}

/** The legacy carrier for [c], or null when the dashboard's commands have no word for it. */
internal fun legacyRoute(c: SessionCommandRequest): CommandRoute? = when (c.op) {
    "play" -> CommandRoute.LegacyPlaystate("Unpause")
    "pause" -> CommandRoute.LegacyPlaystate("Pause")
    "toggle" -> CommandRoute.LegacyPlaystate("PlayPause")
    "stop" -> CommandRoute.LegacyPlaystate("Stop")
    "seek" -> c.positionMs?.let { CommandRoute.LegacyPlaystate("Seek", it.coerceAtLeast(0)) }
    "next" -> CommandRoute.LegacyPlayerCommand("next")
    "previous" -> CommandRoute.LegacyPlayerCommand("previous")
    "set_volume" -> if (c.castDeviceId == null) c.level?.let { CommandRoute.LegacyPlayerCommand("set_volume", """{"volume":${it.coerceIn(0, 100)}}""") } else null
    "set_mute" -> if (c.castDeviceId == null) CommandRoute.LegacyPlayerCommand("mute", c.muted?.let { """{"muted":$it}""" }) else null
    else -> null
}

/**
 * FR-R369-2 — where [c] goes. [targetSocket] / [targetControl]: the target holds its events socket / declared
 * `session_control`. [senderControl]: the phone that minted the cast's code holds a `session_control` socket.
 * [relayAvailable]: R370's relay app for this place is online.
 *
 * R372 (FR-R372-9) — `stop` on an unreachable, offline place is [CommandRoute.EndOurRow]: only the ops that genuinely
 * need the place (play, pause, seek, volume, *Move to…*) still answer 409 `unreachable`. Before the amendment the
 * admin's *End* did nothing on exactly the rows the owner wants cleared.
 */
internal fun commandRoute(
    c: SessionCommandRequest, targetSocket: Boolean, targetControl: Boolean, senderControl: Boolean,
    relayAvailable: Boolean = false, castTarget: Boolean = false, targetOffline: Boolean = false,
): CommandRoute = when {
    targetSocket && targetControl -> CommandRoute.SessionCommand
    targetSocket -> legacyRoute(c) ?: CommandRoute.NotOffered
    senderControl -> CommandRoute.ViaSender
    castTarget && targetOffline && c.op == "play" && relayAvailable -> CommandRoute.RelayLoad
    targetOffline && c.op == "stop" -> CommandRoute.EndOurRow
    else -> CommandRoute.Unreachable
}

/** R371 — where a room op goes (review item 8, owner decisions 1–2). */
internal sealed interface RoomRoute {
    /** The Android / desktop app holding the session's Cast link applies it. */
    data object LinkHolder : RoomRoute
    /** No link holder: a relay app on that network, which then holds the link. */
    data object Relay : RoomRoute
    /** Neither: `409 unreachable`; the room's slider is disabled with its reason (the master still works). */
    data object Unreachable : RoomRoute
}

/** A room's own op: adding or removing one, or one room's level or mute (`cast_device_id` set). */
internal fun isRoomOp(c: SessionCommandRequest): Boolean =
    c.op in dev.jellystructure.shared.tv.SESSION_OPS_ROOM || ((c.op == "set_volume" || c.op == "set_mute") && c.castDeviceId != null)

internal fun roomOpRoute(linkHolderControl: Boolean, relayControl: Boolean): RoomRoute = when {
    linkHolderControl -> RoomRoute.LinkHolder
    relayControl -> RoomRoute.Relay
    else -> RoomRoute.Unreachable
}

/**
 * R369 (FR-R369-9, amendment 2026-10-14, DEB-1099) — may this target be asked to seek on this session? A book's seek
 * is **book** time (the base FR-R368-13 projects and FR-R380-11 already starts a book in), and `MusicEngine.seekTo`
 * applies a position **inside the playing part**, so a build that does not declare [EVENTS_FEATURE_BOOK_SEEK] is not
 * offered the op at all: its remote draws the read-only bar and ±30 s keeps moving the book. One predicate for the
 * offer ([opsFor]) and for the command itself, so the two cannot disagree.
 */
internal fun bookSeekAllowed(kind: String, bookSeek: Boolean): Boolean = kind != SessionKind.AUDIOBOOK || bookSeek

/** The ops a target obeys — the remote shows a control for these only (absent, never greyed). Shuffle and repeat are a
 *  queue of songs' (2026-10-05: an episode's remote showed both). */
internal fun opsFor(
    targetControl: Boolean, music: Boolean = true, kind: String = SessionKind.MUSIC, bookSeek: Boolean = false,
    subtitleSize: Boolean = false, nextUp: Boolean = false,
): List<String> =
    (if (targetControl) SESSION_OPS_LEGACY + SESSION_OPS_CONTROL else SESSION_OPS_LEGACY)
        .filter { music || (it != "set_shuffle" && it != "set_repeat") }
        .filter { it != "seek" || bookSeekAllowed(kind, bookSeek) }   // FR-R369-9
        // DEB-2961 (one-remote FR-5, FR-14) — only a picture has captions, and only a build that declared the op obeys it.
        .filter { it != "set_subtitle_size" || (subtitleSize && (kind == SessionKind.FILM || kind == SessionKind.EPISODE)) }
        // DEB-2667 (one-remote FR-2, FR-14) — a next-up card is an episode's, and only a build that declared it obeys the cancel.
        .filter { it != "nextup_cancel" || (nextUp && kind == SessionKind.EPISODE) }

/** R371 — a music session's room ops, offered while an app can reach the speakers (the link holder or a relay). */
internal fun roomOps(music: Boolean, reachable: Boolean): List<String> = if (music && reachable) listOf("add_room", "remove_room", "room_volume") else emptyList()

/** DEB-8494 (FR-10, FR-11) — a film or an episode whose sound is on a speaker has rooms like music's: the TV is the target, the speaker is where the rooms are. */
internal fun hasSpeakerSound(s: SessionRec): Boolean = (s.kind == SessionKind.FILM || s.kind == SessionKind.EPISODE) && s.options.sound != null

/**
 * FR-R369-3, review item 8, 304b — who may control a session: its owner, anyone in the household (same network,
 * allowed to see it) while the household switch is on, and the admin always. A session the viewer may not see is
 * never theirs to control.
 */
internal fun controllableBy(
    callerUserId: String?, admin: Boolean, s: SessionRec, householdControl: Boolean, nearby: Boolean, canSee: Boolean,
): Boolean = when {
    admin -> true
    callerUserId == null -> false
    s.ownerUserId == callerUserId -> true
    else -> householdControl && nearby && canSee
}

/** FR-R369-1 — the outcome of one command. */
internal sealed interface CommandResult {
    data object Accepted : CommandResult
    data class Stale(val session: SessionRec) : CommandResult
    data object Unreachable : CommandResult
    data object NotOffered : CommandResult
    data object Forbidden : CommandResult
    data object NotFound : CommandResult
    /** 400 — an op's argument is not one it takes (`set_subtitle_size` with a size other than S · M · L). */
    data object Invalid : CommandResult
}

/**
 * R369 — the command service: authorises against the session (never the caller's device list, review item 8),
 * checks the revision, routes to the target (or the sender, or the relay), and writes the timeline (*from the admin*).
 * It never edits the queue itself: it forwards, and stores what the target then reports (constitution).
 */
class SessionControl(
    private val db: JellystructureDb,
    private val sessions: PlaybackSessions,
    private val devices: RaviloDeviceService,
    private val bus: TvEventBus,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val mutex = Mutex()
    private val controllers = HashMap<String, MutableSet<String>>()   // sessionId → device ids
    // encodeDefaults: the envelope's `type` is a default, and an app routes the frame by it (without it a `session_command`
    // read as an unknown event, i.e. a config change — found by the loopback test).
    private val json = Json { encodeDefaults = true; explicitNulls = false }

    /** 304b (FR-304-4) — the household switch. */
    var householdControl: () -> Boolean = { false }
    /** Owner decision 1 — may this viewer see what plays (the playback rules). */
    internal var canSee: suspend (DeviceData, SessionRec) -> Boolean = { _, _ -> true }
    /** R370 — is a relay app online for this cast place (wired once R370 exists). */
    internal var relayAvailable: suspend (SessionRec) -> Boolean = { false }
    /** R370 — ask the relay app to launch the receiver again for this session (only `play` on a closed one). */
    internal var relayLoad: suspend (SessionRec) -> Boolean = { false }
    /** R372 — the Play here / Move to… / a paused speaker's Play on an offline session. */
    internal var onCommandSent: (SessionRec, SessionCommandRequest, String) -> Unit = { _, _, _ -> }

    /** Review item 7 — boot clears the table (rows are live state). */
    fun clearOnBoot() { runCatching { db.playbackSessionQueries.clearControllers() } }

    suspend fun attach(sessionId: String, device: DeviceData) {
        mutex.withLock { controllers.getOrPut(sessionId) { mutableSetOf() }.add(device.deviceId) }
        runCatching { db.playbackSessionQueries.attachController(sessionId, device.deviceId, "device", clock()) }
    }

    suspend fun detach(sessionId: String, deviceId: String) {
        mutex.withLock { controllers[sessionId]?.remove(deviceId); controllers.entries.removeAll { it.value.isEmpty() } }
        runCatching { db.playbackSessionQueries.detachController(sessionId, deviceId) }
    }

    /** A closed socket detaches everything it held (review item 7: a killed app leaves no row). */
    suspend fun detachDevice(deviceId: String) {
        mutex.withLock { controllers.values.forEach { it.remove(deviceId) }; controllers.entries.removeAll { it.value.isEmpty() } }
        runCatching { db.playbackSessionQueries.detachDevice(deviceId) }
    }

    suspend fun controllerDevices(sessionId: String): List<String> = mutex.withLock { controllers[sessionId]?.toList().orEmpty() }

    suspend fun isController(sessionId: String, deviceId: String): Boolean = mutex.withLock { controllers[sessionId]?.contains(deviceId) == true }

    /** Who may command [s]: [caller] (a device) or the admin. */
    internal suspend fun mayControl(caller: DeviceData?, admin: Boolean, s: SessionRec): Boolean {
        if (admin) return true
        val c = caller ?: return false
        val target = devices.listSessions(s.targetId).currentRow()
        return controllableBy(c.jellyfinUserId, false, s, householdControl(), isNearby(c.lastPublicAddress, target?.lastPublicAddress), canSee(c, s))
    }

    /** The ops [s]'s target obeys now. */
    internal suspend fun opsOf(s: SessionRec): List<String> {
        val minter = sessions.castMinterOf(s.targetId)
        val reach = (minter != null && holdsGroupControl(minter)) || relayAppFor(s) != null
        return opsFor(bus.hasFeature(s.targetId, EVENTS_FEATURE_SESSION_CONTROL), music = s.kind == SessionKind.MUSIC,
            kind = s.kind, bookSeek = bookSeekTarget(s),
            subtitleSize = bus.hasFeature(s.targetId, dev.jellystructure.shared.tv.EVENTS_FEATURE_SUBTITLE_SIZE),
            nextUp = bus.hasFeature(s.targetId, dev.jellystructure.shared.tv.EVENTS_FEATURE_NEXT_UP)) + roomOps((s.kind == SessionKind.MUSIC && s.targetKind != "app") || hasSpeakerSound(s), reach)
    }

    /** FR-R369-9 — does the place this session plays at obey a book-time seek? A book never casts (R380 owner decision
     *  4), so the target's own socket is the only one that can answer. */
    private suspend fun bookSeekTarget(s: SessionRec): Boolean =
        bus.hasFeature(s.targetId, dev.jellystructure.shared.tv.EVENTS_FEATURE_BOOK_SEEK)

    /** R371 — the app that can act on a room: the one holding the Cast link, else a relay app on that network. */
    internal var relayAppFor: suspend (SessionRec) -> DeviceData? = { null }
    /** R371 — the session service's room-level memory (for a room's mute). */
    internal var rememberRoomLevel: suspend (String, String, Int?) -> Unit = { _, _, _ -> }

    /** R371 (FR-R371-5, review items 7 and 8) — a room op goes to the link holder, else to a relay app. */
    private suspend fun roomCommand(s: SessionRec, c0: SessionCommandRequest, source: String?): CommandResult {
        if (s.kind != SessionKind.MUSIC && !hasSpeakerSound(s)) return CommandResult.NotOffered   // review item 4 — Cast groups carry audio only; DEB-8494 FR-10: a film's sound on a speaker is audio only too
        var c = c0
        // Review item 7 — a room's mute is a level of 0, with the level before it kept on the server.
        val room = c.castDeviceId?.let { id -> s.options.rooms.firstOrNull { it.castDeviceId == id } }
        if (c.op == "set_mute" && c.castDeviceId != null) {
            val plan = roomMutePlan(c.muted == true, room?.volume, s.options.roomLevelsBeforeMute[c.castDeviceId])
            if (plan.remember != null) rememberRoomLevel(s.id, c.castDeviceId!!, plan.remember)
            if (plan.forget) rememberRoomLevel(s.id, c.castDeviceId!!, null)
            c = SessionCommandRequest(op = "set_volume", castDeviceId = c.castDeviceId, level = plan.level)
        } else if (c.op == "set_volume" && c.castDeviceId != null && c.level == 0 && (room?.volume ?: 0) > 0) {
            // DEB-8110 — a slider dragged to 0 is a mute too: keep the level it left, so the room's mute glyph can bring it back.
            rememberRoomLevel(s.id, c.castDeviceId!!, room?.volume)
        }
        val minter = sessions.castMinterOf(s.targetId)
        val holderControl = minter != null && holdsGroupControl(minter)
        val relay = if (holderControl) null else relayAppFor(s)
        val route = roomOpRoute(holderControl, relay != null)
        val to = when (route) {
            RoomRoute.LinkHolder -> devices.listSessions(minter!!).maxByOrNull { it.lastSeen }
            RoomRoute.Relay -> relay!!
            RoomRoute.Unreachable -> null
        }
        Logger.info("Playback sessions: ${s.id} room op ${c.op} ${c.castDeviceId ?: ""}${c.level?.let { " level=$it" } ?: ""} from ${source ?: "?"} → " +
            (to?.let { "${route::class.simpleName} ${it.deviceId}" } ?: "unreachable (link holder ${minter ?: "none"}${if (minter != null) " without group_control" else ""}, no relay)"), "tv")
        if (to == null) return CommandResult.Unreachable
        // A relay joins the session's Cast device before it acts (it holds no link yet), so the envelope names it.
        val env = SessionCommandEnvelope(sessionId = s.id, command = c, source = source,
            placeCastDeviceId = s.options.sound?.castDeviceId ?: s.castDeviceId ?: sessions.castDeviceOfReceiver(s.targetId))
        bus.notifySessionCommand(to.jellyfinUserId, to.deviceId, json.encodeToString(SessionCommandEnvelope.serializer(), env))
        sessions.noteRoomRelay(s.id, to.deviceId)
        sessions.record(s.id, "command", source, c.op)
        return CommandResult.Accepted
    }

    /** R371 — an app that obeys session commands and can act on a Cast group (it declared `group_control`). */
    private suspend fun holdsGroupControl(deviceId: String): Boolean =
        bus.hasFeature(deviceId, EVENTS_FEATURE_SESSION_CONTROL) && bus.hasFeature(deviceId, dev.jellystructure.shared.tv.EVENTS_FEATURE_GROUP_CONTROL)

    /** FR-R369-1/-2 — one command. [source] is `admin` or the caller's device id (the timeline's *from*). */
    internal suspend fun command(sessionId: String, c: SessionCommandRequest, caller: DeviceData?, admin: Boolean): CommandResult {
        val s = sessions.get(sessionId)?.takeIf { it.live } ?: return CommandResult.NotFound
        if (c.op == "set_subtitle_size" && c.size !in dev.jellystructure.shared.tv.SUBTITLE_SIZES) return CommandResult.Invalid
        if (!mayControl(caller, admin, s)) return CommandResult.Forbidden
        if (sessionCommandVerdict(c.op, c.revision, s) == CommandVerdict.Stale) return CommandResult.Stale(s)
        // FR-R369-9 — the op was never offered on this session (the same predicate `opsOf` uses); a sender that asks
        // anyway is refused rather than obeyed in the wrong time base.
        if (c.op == "seek" && !bookSeekAllowed(s.kind, bookSeekTarget(s))) return CommandResult.NotOffered
        // DEB-2961 — likewise a caption size for a place that never declared the op, or for a song.
        if (c.op == "set_subtitle_size" && "set_subtitle_size" !in opsOf(s)) return CommandResult.NotOffered
        // DEB-2667 — likewise a next-up cancel for a place that never declared it, or for anything but an episode.
        if (c.op == "nextup_cancel" && "nextup_cancel" !in opsOf(s)) return CommandResult.NotOffered
        val source = if (admin) "admin" else caller?.deviceId
        if (isRoomOp(c)) return roomCommand(s, c, source)
        val targetSocket = bus.isConnected(s.targetId)
        val targetControl = targetSocket && bus.hasFeature(s.targetId, EVENTS_FEATURE_SESSION_CONTROL)
        val minter = sessions.castMinterOf(s.targetId)
        val senderControl = !targetSocket && minter != null && bus.hasFeature(minter, EVENTS_FEATURE_SESSION_CONTROL)
        val route = commandRoute(c, targetSocket, targetControl, senderControl, relayAvailable(s), s.targetKind == "cast", s.offline)
        val env = SessionCommandEnvelope(
            sessionId = s.id, command = c, source = source,
            expectItem = s.itemId.takeIf { c.op in SESSION_OPS_INDEX_MOVING },
            expectIndex = s.queueIndex.takeIf { c.op in SESSION_OPS_INDEX_MOVING && s.options.queueKnown },
            queueRev = s.options.queueRev.takeIf { c.op.startsWith("queue_") && s.options.queueKnown },
        )
        val text = json.encodeToString(SessionCommandEnvelope.serializer(), env)
        Logger.info("Playback sessions: ${s.id} ${c.op} from ${source ?: "?"} → ${route::class.simpleName} (${s.targetId})", "tv")
        when (route) {
            CommandRoute.SessionCommand -> bus.notifySessionCommand(s.ownerUserId, s.targetId, text)
            is CommandRoute.LegacyPlaystate -> bus.notifyPlaystateCommand(s.ownerUserId, s.targetId, route.command, route.seekMs)
            is CommandRoute.LegacyPlayerCommand -> bus.notifyPlayerCommand(s.ownerUserId, s.targetId, route.command, route.argsJson)
            CommandRoute.ViaSender -> bus.notifySessionCommand(s.ownerUserId, minter!!, text)
            CommandRoute.RelayLoad -> if (!relayLoad(s)) return CommandResult.Unreachable
            // R372 (FR-R372-9) — nothing to deliver: the row itself ends below, and the caller is told it worked.
            CommandRoute.EndOurRow -> Unit
            CommandRoute.NotOffered -> return CommandResult.NotOffered
            CommandRoute.Unreachable -> return CommandResult.Unreachable
        }
        sessions.record(s.id, "command", source, c.op)
        onCommandSent(s, c, source ?: "")
        // Review item 12 — a stop ends the session at once, with the stopper's name (*{person} stopped it*).
        if (c.op == "stop") sessions.end(s.id, "stopped", by = caller, byName = if (admin) "admin" else null)
        return CommandResult.Accepted
    }
}

/** DEB-8110 (FR-R371-4/5) — what a room's mute does: the [level] to send, the level to [remember] before a mute, and whether to [forget] one. */
internal data class RoomMutePlan(val level: Int, val remember: Int?, val forget: Boolean)

/** The level an un-mute falls back to when the server holds none: the room was muted by its slider with no level before it. */
internal const val ROOM_UNMUTE_DEFAULT = 50

/**
 * FR-R371-5 — *a room's mute sets the level to 0; unmute restores that level.* Muting a room already at 0 keeps the level
 * held before (it has nothing new to remember); an un-mute with nothing held, or only a held 0, goes to [ROOM_UNMUTE_DEFAULT]
 * rather than re-sending `0` (the room that could not be un-muted).
 */
internal fun roomMutePlan(muted: Boolean, current: Int?, before: Int?): RoomMutePlan =
    if (muted) RoomMutePlan(0, remember = current?.takeIf { it > 0 }, forget = false)
    else RoomMutePlan(before?.takeIf { it > 0 } ?: current?.takeIf { it > 0 } ?: ROOM_UNMUTE_DEFAULT, remember = null, forget = true)
