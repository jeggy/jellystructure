package dev.jellystructure.tv

import dev.jellystructure.auth.DeviceData
import dev.jellystructure.auth.generateSecureToken
import dev.jellystructure.db.JellystructureDb
import dev.jellystructure.db.Playback_session
import dev.jellystructure.log.Logger
import dev.jellystructure.shared.tv.EVENTS_FEATURE_SESSIONS
import dev.jellystructure.shared.tv.EVENTS_FEATURE_SESSION_CONTROL
import dev.jellystructure.shared.tv.SessionOwner
import dev.jellystructure.shared.tv.SessionRoom
import dev.jellystructure.shared.tv.SessionTarget
import dev.jellystructure.shared.tv.SessionView
import dev.jellystructure.shared.tv.playbackFinished
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.time.Clock

// ── R368 — every playback is a session on the server ──────────────────────────────────────────────────────────────
//
// The session sits ABOVE PlaybackTracker (dev review item 4: fold nothing). The tracker stays per (device, item),
// because that is what Jellyfin, phase 180's encode release and 178's deferral need; a session is one per (target,
// lane) and survives song boundaries, episode auto-advance and a backend restart.

/** Kinds of a session (FR-R368-1). */
object SessionKind {
    const val FILM = "film"
    const val EPISODE = "episode"
    const val MUSIC = "music"
    const val AUDIOBOOK = "audiobook"
}

/** States (FR-R368-1). `reconnecting` and `offline` are flags beside these, never a state (dev review item 12). */
object SessionState {
    const val STARTING = "starting"
    const val PLAYING = "playing"
    const val PAUSED = "paused"
    const val BUFFERING = "buffering"
    const val FAILED = "failed"
    const val ENDED = "ended"
}

/** DEB-7047 (FR-3) — why a session ended `failed`: the three places that do it, as the log line and the timeline name them. */
internal object FailedCause {
    const val NEVER_REPORTED = "never reported"
    const val START_TIMED_OUT = "start timed out"
    const val CLIENT_REPORTED = "client reported failure"
}

/** Review item 5 — `video` for a film or an episode, `audio` for music and books. */
internal fun sessionLane(kind: String): String =
    if (kind == SessionKind.MUSIC || kind == SessionKind.AUDIOBOOK) "audio" else "video"

/** Review item 5 — what a start does to the live session on its (target, lane). */
internal sealed interface StartDecision {
    data object Create : StartDecision
    data class Join(val sessionId: String) : StartDecision
    data class Replace(val sessionId: String) : StartDecision
}

/**
 * FR-R372-16 — a screen that answers a load this server sent it (a `starting` row with a `load_deadline` whose current
 * item is [itemId]) joins that session whatever account it is signed in as; any other start by another account replaces.
 */
internal fun startDecision(live: SessionRec?, ownerUserId: String, itemId: String? = null): StartDecision = when {
    live == null || live.endedAt != null -> StartDecision.Create
    live.ownerUserId == ownerUserId -> StartDecision.Join(live.id)
    itemId != null && live.state == SessionState.STARTING && live.loadDeadline != null && live.itemId == itemId -> StartDecision.Join(live.id)
    else -> StartDecision.Replace(live.id)
}

/** Review item 9 — a report that is only the clock moving on is not a change (no revision bump, no push). */
internal fun isSessionChange(stored: SessionRec, itemId: String, positionMs: Long, paused: Boolean, nowMs: Long): Boolean {
    if (stored.itemId != itemId) return true
    val wasPlaying = stored.state == SessionState.PLAYING
    if (paused == wasPlaying) return true
    if (stored.state != SessionState.PLAYING && stored.state != SessionState.PAUSED) return true
    val expected = stored.positionMs + if (wasPlaying) (nowMs - stored.positionAt).coerceAtLeast(0L) else 0L
    return kotlin.math.abs(positionMs - expected) > SEEK_TOLERANCE_MS
}

private const val SEEK_TOLERANCE_MS = 3_000L

/** Review item 15 — the place's icon from what its device row knows. */
internal fun targetIcon(platform: String?, kind: String, smallScreen: Boolean = false): String = when {
    kind == "cast" && platform == CastService.AUDIO_PLATFORM -> "speaker"
    platform == CastService.AUDIO_PLATFORM -> "speaker"
    kind == "cast" -> if (smallScreen) "display" else "tv"
    kind == "cast_group" -> "group"
    platform == "phone" || platform == "android-phone" || platform == "ios" || kind == "phone" -> "phone"
    platform == "mac" || platform == "linux" || platform == "web" || kind == "web" -> "computer"
    else -> "tv"
}

/**
 * Review item 12 (a) — the watchdog's test: a reconnecting session is judged by heartbeat alone.
 *
 * R372 (FR-R372-12, amendment 2026-10-12) — so is one whose socket test is held ([socketGrace]): the heartbeat test
 * waits 90 s and the socket test used to wait for nothing, so a play started in the second before its events socket
 * came up was force-stopped on the next 30 s tick (one prod row 1.2 s after it started), and a flapping socket reaped a
 * place that was still reporting. [PlaybackTracker.inSocketGrace] decides which entries the hold covers.
 */
internal fun shouldForceStop(heartbeatStale: Boolean, needsSocket: Boolean, socketOpen: Boolean, reconnecting: Boolean,
                             socketGrace: Boolean = false): Boolean =
    heartbeatStale || (!reconnecting && !socketGrace && needsSocket && !socketOpen)

/** Review item 2 — the `features=` an events socket opted into; only the known ones are kept. */
internal fun parseEventFeatures(raw: String?): Set<String> =
    raw.orEmpty().split(',').map { it.trim().lowercase() }.filter { it in KNOWN_FEATURES }.toSet()

private val KNOWN_FEATURES = setOf(EVENTS_FEATURE_SESSIONS, EVENTS_FEATURE_SESSION_CONTROL,
    dev.jellystructure.shared.tv.EVENTS_FEATURE_GROUP_CONTROL,   // R371 — group_control
    dev.jellystructure.shared.tv.EVENTS_FEATURE_BOOK_SEEK,       // R369 (FR-R369-9) — a book-time seek
    dev.jellystructure.shared.tv.EVENTS_FEATURE_SUBTITLE_SIZE,   // DEB-2961 (one-remote FR-14) — set_subtitle_size
    dev.jellystructure.shared.tv.EVENTS_FEATURE_NEXT_UP,         // DEB-2667 (one-remote FR-14) — the next-up mirror and nextup_cancel
    dev.jellystructure.shared.tv.EVENTS_FEATURE_SUPPORT)         // 320 (FR-320-10) — support_changed

/** R380 (owner decision 2) — a TV's name as Cast shows it (`cast_name=`), kept beside its features as `castname:<name>`. */
internal fun parseCastName(raw: String?): Set<String> {
    val name = castNameOf(raw) ?: return emptySet()
    return setOf("$CAST_NAME_FEATURE$name")
}

/** DEB-5719 — the one cleaning rule for a `cast_name=`: [parseCastName]'s feature and a device's stored display name both come from it. */
internal fun castNameOf(raw: String?): String? =
    raw?.trim()?.filter { it >= ' ' }?.take(CAST_NAME_MAX)?.takeIf { it.isNotEmpty() }
internal const val CAST_NAME_FEATURE = "castname:"
private const val CAST_NAME_MAX = 64

/** R370 (review item 6) — what an app declares it plays (`plays=video,music,book`), kept beside its features. */
internal fun parsePlays(raw: String?): Set<String> =
    raw.orEmpty().split(',').map { it.trim().lowercase() }.filter { it in setOf("video", "music", "book") }.map { "plays:$it" }.toSet()

/** One item of a session's queue: facts the apps word, never a sentence. */
@Serializable
internal data class SessionItem(
    val id: String,
    val title: String? = null,
    val subtitle: String? = null,
    val artwork: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    /** DEB-2667 — an episode's series, for the remote's kicker; null for anything else. */
    @SerialName("series_name") val seriesName: String? = null,
    /** DEB-8622 (FR-5) — the parts of this film's or episode's Cast card; null for anything else and on a row stored before it. */
    val card: dev.jellystructure.shared.tv.SessionCard? = null,
)

/**
 * What a session keeps beside its queue (`options_json`): R343's plan (so Start over and a shuffle survive a restart,
 * review item 12 c), the tracker's direct-play flag (to rebuild it, 12 b), music's shuffle/repeat, R371's volume and
 * rooms, and the level each room had before a mute.
 */
@Serializable
internal data class StoredPlan(
    @SerialName("start_over_series_id") val startOverSeriesId: String? = null,
    @SerialName("duration_ms") val durationMs: Long = 0L,
    @SerialName("credits_start_ms") val creditsStartMs: Long? = null,
    val shuffle: Boolean = false,
    @SerialName("prior_position_ms") val priorPositionMs: Long = 0L,
    @SerialName("prior_last_played") val priorLastPlayed: String? = null,
    @SerialName("watched_at_start") val watchedAtStart: Boolean = false,
    @SerialName("anchor_last_played") val anchorLastPlayed: String? = null,
) {
    fun toPlan() = SessionPlan(startOverSeriesId, durationMs, creditsStartMs, shuffle, priorPositionMs, priorLastPlayed, watchedAtStart, anchorLastPlayed)
    companion object {
        fun of(p: SessionPlan) = StoredPlan(p.startOverSeriesId, p.durationMs, p.creditsStartMs, p.shuffle, p.priorPositionMs, p.priorLastPlayed, p.watchedAtStart, p.anchorLastPlayed)
    }
}

@Serializable
internal data class SessionOptions(
    val shuffle: Boolean = false,
    val repeat: String? = null,
    /** R343 / R375 — the current item's [SessionPlan], whole (review item 12 c). */
    val plan: StoredPlan? = null,
    @SerialName("direct_play") val directPlay: Boolean = false,
    val volume: Int? = null,
    val muted: Boolean? = null,
    /** R369 (dev review item 5) — the queue as the target reported it, ids only, and its revision. */
    @SerialName("queue_ids") val queueIds: List<String> = emptyList(),
    @SerialName("queue_rev") val queueRev: Int = 0,
    @SerialName("audio_tracks") val audioTracks: List<dev.jellystructure.shared.tv.CastTrack> = emptyList(),
    @SerialName("subtitle_tracks") val subtitleTracks: List<dev.jellystructure.shared.tv.CastTrack> = emptyList(),
    @SerialName("audio_index") val audioIndex: Int? = null,
    @SerialName("subtitle_index") val subtitleIndex: Int? = null,
    /** DEB-2961 — the caption size the target's film player reported (`S` · `M` · `L`); null = not reported. */
    @SerialName("sub_size") val subSize: String? = null,
    /** DEB-6646 — what the target's song queue came from, as it worded it; null = not reported. */
    @SerialName("playing_from") val playingFrom: String? = null,
    /** DEB-2667 — the next-up card the target's film player last reported, stamped on receipt; null = none showing. */
    @SerialName("next_up") val nextUp: dev.jellystructure.shared.tv.SessionNextUp? = null,
    /** Did the target report its queue (so `expect_index` / `queue_rev` mean something)? */
    @SerialName("queue_known") val queueKnown: Boolean = false,
    val rooms: List<SessionRoom> = emptyList(),
    @SerialName("room_levels_before_mute") val roomLevelsBeforeMute: Map<String, Int> = emptyMap(),
    /** R371 — the speakers the link holder's routing controller says can join (null = not reported). */
    val addable: List<SessionRoom>? = null,
    /**
     * A Cast session's device and the app holding its link, kept with the row so a restart keeps them (found on the
     * Pixel 9 Pro, 2026-10-05: after a backend deploy, *Add a speaker…* said no phone nearby could reach the speaker until
     * a new cast). Written by persist, read back by restore; the live values are [SessionRec.castDeviceId] and the
     * service's link-holder map.
     */
    @SerialName("cast_device_id") val castDeviceId: String? = null,
    @SerialName("link_holder") val linkHolder: String? = null,
    /** DEB-8494 (FR-11) — the Cast speaker (or a group's leader) a film's or an episode's sound plays on, as the TV reported it; null = on the TV. */
    val sound: dev.jellystructure.shared.tv.SessionSound? = null,
) {
    fun plan(): SessionPlan? = plan?.toPlan()
    fun withPlan(p: SessionPlan?): SessionOptions = if (p == null) this else copy(plan = StoredPlan.of(p))
}

/** One session, as the server holds it. The `memory only` fields are live state that a restart rebuilds. */
internal data class SessionRec(
    val id: String,
    val ownerUserId: String,
    val ownerName: String,
    val targetKind: String,
    val targetId: String,
    val targetName: String,
    val lane: String,
    val kind: String,
    val itemId: String,
    val bookId: String?,
    val queue: List<SessionItem>,
    val queueIndex: Int,
    val positionMs: Long,
    val positionAt: Long,
    val state: String,
    val options: SessionOptions,
    val revision: Long,
    val startedByDeviceId: String?,
    val jellyfinPlaySessionId: String?,
    val offline: Boolean,
    val endReason: String?,
    val endedBy: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val endedAt: Long?,
    // ── memory only ──
    val reconnecting: Boolean = false,
    /** Review item 6 — a stop holds the session this long for the next song / part / episode. */
    val stopHoldUntil: Long? = null,
    /** FR-R368-4 — a session restored at boot ends (or, with R372, goes offline) if its target is silent past this. */
    val reconnectDeadline: Long? = null,
    /** R372 — a move in flight / failed. */
    val movingTo: String? = null,
    val moveFailed: String? = null,
    /** R370 (review item 8) — a load that brings no report by this time ends `failed`. */
    val loadDeadline: Long? = null,
    /** R370 — a Cast place's stable key (the app's discovery id), when known. */
    val castDeviceId: String? = null,
    /** R371 (FR-R371-3) — a room that left on its own, and when. */
    val leftRoom: String? = null,
    val leftAt: Long? = null,
    /** R371 — a room that could not be added, and when (*Couldn't add {room}*). */
    val roomFailed: String? = null,
    val roomFailedAt: Long? = null,
    /**
     * R372 (FR-R372-8, amendment 2026-10-12) — when the current offline spell began: the clock the 10 min is measured
     * from, never [updatedAt]. Set by the first reap of a spell and by nothing else, so a re-reap, a queue report, a
     * revision bump or a restart cannot extend the window; cleared whenever a report clears [offline]. Not a column:
     * a restart reads it back from the timeline's last `offline` event (the spell writes exactly one).
     */
    val offlineSince: Long? = null,
    /**
     * R372 (FR-R372-13, amendment 2026-10-14) — has this session ever had a position report of its own, i.e. did it
     * ever leave `starting`? Only [PlaybackSessions.onProgress] sets it, and only a reap reads it: `failed` is for a
     * play that never reported, never for a position that happens to read 0. **Not the row's `state`**, because a
     * book's next part (and an episode's auto-advance) puts a session that has played for an hour back into
     * `starting`; and not a column, because a restart reads it back from the state it comes back in — a row restored
     * `playing` or `paused` has plainly reported.
     */
    val everReported: Boolean = false,
    /**
     * DEB-3034 (FR-4) — when the player's current wait for data was first reported (the clock of the `waited` event's
     * `<ms> ms`), or null when it is not waiting. Memory only: no column, no `revision`, no [SessionChange], so no
     * remote or receiver sees a wait; a restart during one writes a second `waiting` at the next report.
     */
    val waitingSince: Long? = null,
) {
    val live: Boolean get() = endedAt == null
    // The item that plays, by id: a queue report moves [queueIndex] into the app's whole queue while [queue] may hold only the
    // songs the server has seen, and an index alone then named nothing (no title after Play here or a song boundary).
    val current: SessionItem? get() = queue.getOrNull(queueIndex)?.takeIf { it.id == itemId } ?: queue.firstOrNull { it.id == itemId } ?: queue.getOrNull(queueIndex)
}

/** Who can be shown what: the per-socket projection's inputs (owner decisions 1, 2 and 4). */
internal data class SessionViewer(val device: DeviceData, val address: String?, val householdControl: Boolean = false)

/**
 * FR-R368-6, review items 10/11, owner decisions 1, 2, 4 — one session as one viewer sees it, or null when it is not
 * listed to them. A viewer's own sessions are always listed; another member's only when the playing device and the
 * viewer's device share a public address (236's `nearby` rule); a title the viewer may not see shows person, place
 * and state only. [castMintedBy] is the device that minted the hand-off the receiver redeemed (FR-R368-9).
 */
internal fun sessionViewFor(
    viewer: SessionViewer, s: SessionRec, targetAddress: String?, canSee: Boolean, castMintedBy: String?,
    targetPlatform: String? = null, targetDeviceKind: String? = null,
    /** R369 (FR-R369-3) — from R369 on, a viewer controls their own sessions anywhere, and with 304's household
     *  switch on, another member's; in R368 alone only `here` and the minting phone do (FR-R368-9). */
    widened: Boolean = false,
    /** FR-R368-13 — the book's parts (id to length, in our order), for the book time a book's session is drawn in. The
     *  one production caller is `SessionPublisher.viewOf`, which passes [PlaybackSessions.bookPartsOf]; a test's film or
     *  song needs none. */
    bookParts: (SessionRec) -> List<Pair<String, Long>> = { emptyList() },
    /** DEB-8865 (DEB-8849 FR-6) — the descriptor the playing place's own ticket carried, so the remote draws the scrubber's picture. */
    scrubPreviews: (SessionRec) -> dev.jellystructure.shared.tv.ScrubPreviews? = { null },
): SessionView? {
    val mine = s.ownerUserId == viewer.device.jellyfinUserId
    if (!mine && !isNearby(viewer.address, targetAddress)) return null
    // DEB-6565 (a-tag-filter-holds-on-every-ravilo-surface FR-2) — a viewer with a non-empty allowed list has no audiobooks, and (DEB-7166 FR-6)
    // only the songs `musicVisible` lets through, so another member's audiobook session, or a song they cannot play, is no row at all,
    // not the masked "{person} is listening" one. A library grant alone keeps the mask.
    if (!mine && viewer.device.allowedTags.isNotEmpty() && (s.kind == SessionKind.AUDIOBOOK || s.kind == SessionKind.MUSIC && !canSee)) return null
    val here = s.targetId == viewer.device.deviceId
    val visible = mine || canSee
    val controllable = visible && s.live && (here || (castMintedBy != null && castMintedBy == viewer.device.deviceId) ||
        widened && (mine || viewer.householdControl))
    // Only a film's or an episode's picture, only for a viewer who may see the title, and only while it is live (an ended row has no scrubber).
    val previews = if (visible && s.live && (s.kind == SessionKind.FILM || s.kind == SessionKind.EPISODE)) scrubPreviews(s) else null
    return toView(s, mine = mine, here = here, controllable = controllable, visible = visible, targetPlatform = targetPlatform,
        targetDeviceKind = targetDeviceKind, bookParts = bookParts, scrubPreviews = previews)
}

/**
 * R368 (FR-R368-13, amendment 2026-10-14, DEB-1099) — the position a session is **drawn** at. A book's row carries the
 * position in the **part** it is on (FR-R368-12 made `item_id` the part, and the seek tolerance, `moveStartMs` and the
 * `audiobook_progress` mirror all read it that way), while the queue entry carries the **book's** duration by design
 * (R380 FR-R380-12). Drawing the pair would print a part offset against a book's length — one view, two clocks — so the
 * conversion happens here, in the projection the per-viewer list and the admin's both pass through, and never on the
 * row. Not cached in `queue_json` either (amendment part 3): a session rebuilt from the DB would read part time again
 * until the next describe. A row with no book (DEB-1054's ghosts) or a part the book no longer has keeps the position
 * it has rather than failing.
 *
 * The arithmetic is [bookTimeOf] — the one a book's `session_load` already starts in (R380 FR-R380-11), so the server
 * has one book clock and not two.
 */
internal fun viewPositionMs(s: SessionRec, bookParts: (SessionRec) -> List<Pair<String, Long>>): Long {
    if (s.kind != SessionKind.AUDIOBOOK) return s.positionMs
    return bookTimeOf(bookParts(s), s.itemId, s.positionMs)
}

/** The wire form of [s] — shared by the per-viewer projection and the admin's (which sees everything). */
internal fun toView(
    s: SessionRec, mine: Boolean, here: Boolean, controllable: Boolean, visible: Boolean,
    targetPlatform: String? = null, targetDeviceKind: String? = null,
    /** FR-R368-13 — the book's parts, for [viewPositionMs]. No default: both projections must pass the same resolver,
     *  or one of them silently draws part time again (the whole of DEB-1099). */
    bookParts: (SessionRec) -> List<Pair<String, Long>>,
    /** DEB-8865 (DEB-8849 FR-6) — already gated by the caller ([sessionViewFor]); the admin's whole-row view carries none. */
    scrubPreviews: dev.jellystructure.shared.tv.ScrubPreviews? = null,
): SessionView {
    val cur = s.current
    val targetKind = if (s.options.rooms.size > 1) "cast_group" else s.targetKind
    return SessionView(
        id = s.id, revision = s.revision,
        owner = SessionOwner(s.ownerUserId, s.ownerName),
        mine = mine, kind = s.kind,
        title = cur?.title?.takeIf { visible },
        subtitle = cur?.subtitle?.takeIf { visible },
        artwork = cur?.artwork?.takeIf { visible },
        seriesName = cur?.seriesName?.takeIf { visible && s.kind == SessionKind.EPISODE },
        card = cur?.card?.takeIf { visible },
        scrubPreviews = scrubPreviews.takeIf { visible },   // DEB-8865 (DEB-8849 FR-6)
        sound = s.options.sound.takeIf { visible },   // DEB-8494 (FR-11)
        target = SessionTarget(
            kind = targetKind, id = s.targetId,
            name = placeName(s),
            icon = if (targetKind == "cast_group") "group" else targetIcon(targetPlatform, targetDeviceKind ?: s.targetKind),
            castDeviceId = s.castDeviceId,
        ),
        state = s.state,
        // FR-R368-13 — a book's is book time against the book's duration; everything else is the position it has.
        positionMs = viewPositionMs(s, bookParts).takeIf { visible },
        positionAt = s.positionAt,
        durationMs = cur?.durationMs?.takeIf { visible },
        here = here, controllable = controllable,
        reconnecting = s.reconnecting, offline = s.offline,
        endReason = s.endReason, endedBy = s.endedBy,
        createdAt = s.createdAt, updatedAt = s.updatedAt,
        rooms = s.options.rooms,
        movingTo = s.movingTo, moveFailed = s.moveFailed,
        leftRoom = s.leftRoom, leftAt = s.leftAt, roomFailed = s.roomFailed, roomFailedAt = s.roomFailedAt,
    )
}

/**
 * DEB-2667 — the next-up card a target reported, as the server keeps it: a report has no stamp, and the server's own
 * clock on receipt is the one every remote counts down from. Every report is fresh evidence, so every one is stamped.
 */
internal fun nextUpStamped(reported: dev.jellystructure.shared.tv.SessionNextUp?, nowMs: Long): dev.jellystructure.shared.tv.SessionNextUp? =
    reported?.copy(secs = reported.secs.coerceIn(0, NEXT_UP_MAX_SECS), title = reported.title?.take(200), at = nowMs)

/** DEB-2667 — no card counts down longer than this; a report that says more is a broken one. */
internal const val NEXT_UP_MAX_SECS = 600

/** R371 (FR-R371-3) — the place line names the rooms in the order they joined: *A* · *A + B* · *A + 2*. */
internal fun placeName(s: SessionRec): String {
    val rooms = s.options.rooms
    return when {
        rooms.isEmpty() -> s.targetName
        // A Cast receiver can name itself after the group it launched in; the rooms the link holder reports are the truth.
        rooms.size == 1 -> rooms[0].name
        rooms.size == 2 -> "${rooms[0].name} + ${rooms[1].name}"
        else -> "${rooms[0].name} + ${rooms.size - 1}"
    }
}

/** What changed, for the fan-out: a start or an end goes out as the whole list, anything else as one state. */
internal sealed interface SessionChange {
    data object List : SessionChange
    data class State(val sessionId: String) : SessionChange
    /** R369 — only the remote's detail changed (a queue, the tracks, a level): pushed to the controllers only. */
    data class Detail(val sessionId: String) : SessionChange
}

/** The hold a stop keeps a session for (review item 6). */
internal const val SESSION_STOP_HOLD_MS = 15_000L
/**
 * R372 (FR-R372-8, owner decision 2026-10-12) — a session paused on a place that is still there ends this long after
 * its last change, `end_reason = idle`. It was 24 h until the amendment; prod's measurement (DEB-758) was that `idle`
 * had never once fired, because an offline row was re-armed by every re-reap.
 */
internal const val SESSION_PAUSED_KEEP_MS = 4L * 60 * 60_000

/**
 * R372 (FR-R372-14, amendment 2026-10-14) — a live session whose position has not moved for this long ends `idle`.
 *
 * Every other ending arm in [PlaybackSessions.tick] needs `offline`, or `paused` with no stop-hold, or `starting`
 * **with** a load deadline, or a stop-hold — so a session that is `playing`, not offline, with none of those matched
 * no arm at all and could never end from inside the service. Deliberately the same 4 h as
 * [SESSION_PAUSED_KEEP_MS] and deliberately far longer than any cadence this product has (10 s heartbeats, the 90 s
 * stop watchdog, a receiver that reports on change): this is a floor against an immortal row, not a second watchdog,
 * and nothing is exempt from it — `cast` and `screen` are exempt from the **socket** test (FR-218-11, FR-236-8)
 * because a quiet socket is not evidence there, but four hours without a single position report is not a cadence for
 * anything.
 */
internal const val SESSION_PLAYING_SILENT_MS = 4L * 60 * 60_000

/**
 * R372 (FR-R372-8) — a session whose place has gone away ends this long after the **first** `offline` of that offline
 * spell ([SessionRec.offlineSince]), `end_reason = offline`. So a quit app's row is gone within roughly 11½ minutes
 * (90 s of silence plus this) and a closed browser tab's within about 10.
 */
internal const val SESSION_OFFLINE_KEEP_MS = 10L * 60_000
/** R372 — *Couldn't move to {place}* is said for this long, then the place line goes back to the place (found
 *  2026-10-05: it stayed on the remote for good, minutes after the old place had carried on). */
internal const val MOVE_FAILED_SHOWN_MS = 8_000L
/** DEB-8109 — how long a queue report that beat its session's row waits for the start that makes it. */
internal const val EARLY_QUEUE_REPORT_MS = 30_000L
/** R372 (FR-R372-2, owner decision 2) — every move starts this far back, music included. */
internal const val MOVE_REWIND_MS = 2_000L

/** R372 — where a move's new place starts: 2 s back, never below 0. */
internal fun moveStartMs(positionMs: Long): Long = (positionMs - MOVE_REWIND_MS).coerceAtLeast(0L)

/** R372 — a move in flight: the place it goes to (a device id, or `cast:<id>` until the receiver redeems). */
internal data class PendingMove(
    val sessionId: String, val targetKey: String, val targetName: String, val deadline: Long, val fromTargetId: String,
    /** The Cast device a move onto `cast:<id>` goes to; [targetKey] becomes the receiver once it redeems. */
    val castDeviceId: String? = targetKey.takeIf { it.startsWith("cast:") }?.removePrefix("cast:"),
)

/** R370 (review item 8) — a load with no `starting` / `playing` report by then fails. */
internal const val SESSION_LOAD_TIMEOUT_MS = 10_000L
/** How long an ended row stays listed (review item 13: the 60 s fade comes from the server). */
internal const val SESSION_ENDED_LINGER_MS = 60_000L
/** FR-R368-4 — a restored session's target must report within this. */
internal const val SESSION_RECONNECT_MS = 2 * 60_000L
/** FR-304-3 — the timeline and ended rows are kept this long. */
internal const val SESSION_KEEP_MS = 7L * 24 * 60 * 60_000L

/**
 * 304 (FR-304-3) — *Ended today* starts at local midnight in the server's zone. [offsetMs] is that zone's offset from
 * UTC at [nowMs] (the caller reads it, so a daylight-saving day is handled by whoever knows the zone).
 */
internal fun endedTodaySince(nowMs: Long, offsetMs: Long): Long {
    val local = nowMs + offsetMs
    val day = 24L * 60 * 60_000L
    return (local - ((local % day) + day) % day) - offsetMs
}

/**
 * R368 — the service. Every mutation happens under [mutex]; the database is written on every change and every
 * position report (one UPDATE per 10 s per session, review item 9). [notify] fans a change out (Main wires it to the
 * events bus and the admin's `/ws`); it is called outside the lock.
 */
class PlaybackSessions(
    private val db: JellystructureDb,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    companion object {
        /** The server's one instance (set by the wiring), for the admin's per-device *playing* line. */
        var current: PlaybackSessions? = null
    }

    /**
     * R368 shipped bug 1 — the admin's *▶ playing …* line for a device: the live session's own title on that place
     * (a song or a book by its title, not its Jellyfin id). Null when no session plays there.
     */
    suspend fun titleOn(deviceId: String): String? = mutex.withLock {
        sessions.values.lastOrNull { it.live && it.targetId == deviceId }?.current
            ?.let { c -> listOfNotNull(c.title, c.subtitle).joinToString(" · ").ifBlank { null } }
    }

    private val soundVotes = SoundDelayVotes(db, clock)

    private val mutex = Mutex()
    private val sessions = LinkedHashMap<String, SessionRec>()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val queueSer = ListSerializer(SessionItem.serializer())
    private var lastSweepMs = 0L

    /** Main: push a change (the list or one session) to every opted-in socket and to the admin's `/ws`. */
    internal var notify: (SessionChange) -> Unit = {}

    /** Main: resolve what an item is (kind + facts) — films and episodes from the library, songs from the music
     *  store, a book part from the audiobooks store. Null = unknown (the session still exists, untitled). */
    internal var describe: suspend (itemId: String, bookId: String?) -> Pair<String, SessionItem>? = { _, _ -> null }

    /**
     * R368 (FR-R368-12, DEB-1054) — the book a reported item belongs to, when it is a book's part. Wired to the
     * audiobooks store; the floor under every path that only ever gets a part id: the match finds the book's own
     * session whatever part it is on, and a session this path does create is an `audiobook` with its `book_id` set
     * rather than the nameless `film` row R380 FR-R380-12 forbids.
     */
    internal var bookOfPart: (itemId: String) -> String? = { null }

    /**
     * R368 (FR-R368-13, DEB-1099) — the parts of the book a session is on, each with its length, in our order, for the
     * book time its view is drawn in ([viewPositionMs]). Wired to the audiobooks store, by the row's `book_id` with
     * [bookOfPart] as the floor; empty for anything that is not a book, so a film or a song costs no store read. The
     * same shape (and the same store read) as `SessionStarter.bookParts`, which a book's `session_load` starts from.
     */
    internal var bookPartsOf: (SessionRec) -> List<Pair<String, Long>> = { emptyList() }

    /**
     * DEB-8865 (DEB-8849 FR-6) — the preview descriptor the ticket of the place a session plays on carried (the place's own media source),
     * for [SessionView.scrubPreviews]. Wired to the playback service, keyed by the place's device and the item; null for no ticket since a restart.
     */
    internal var scrubPreviewsOf: (SessionRec) -> dev.jellystructure.shared.tv.ScrubPreviews? = { null }

    /** Main: a device's display name for [SessionRec.targetName]; the receiver's name drops the *Chromecast via* prefix. */
    internal var placeNameOf: (DeviceData) -> String = { it.displayName.removePrefix("${CastService.DEVICE_PREFIX} · ").ifBlank { it.deviceId } }

    /** R372 — moves in flight, by session id. */
    private val pendingMoves = HashMap<String, PendingMove>()
    /** R372 — (device id) → until when a report from the place a session just left is ignored (it must not start one). */
    private val movedFrom = HashMap<String, Long>()

    /** Main: stop what plays on a place a session moved away from (the old place stops once the new one plays). */
    internal var stopPlace: suspend (SessionRec, String) -> Unit = { _, _ -> }

    /** FR-R368-9 / review item 11 — receiver device id → the device that minted its hand-off code, while its cast lives. */
    private val castMinter = HashMap<String, String>()

    fun recordCastRedeemed(receiverDeviceId: String, minterDeviceId: String) { castMinter[receiverDeviceId] = minterDeviceId }
    internal fun castMinterOf(receiverDeviceId: String): String? = castMinter[receiverDeviceId]

    /** The apps driving a live cast session right now (each holds its one Cast link); a launch is never relayed through one. */
    suspend fun linkHolders(): Set<String> = mutex.withLock {
        castMinter.filterKeys { r -> sessions.values.any { it.live && it.targetId == r } }.values.toSet()
    }

    /** R370 (review item 3) — receiver device id → the Cast device it runs on (from the hand-off's body). */
    private val receiverCastDevice = HashMap<String, String>()
    internal fun castDeviceOfReceiver(receiverDeviceId: String): String? = receiverCastDevice[receiverDeviceId]
    internal fun receiversByCastDevice(): Map<String, String> = receiverCastDevice.entries.associate { (r, c) -> c to r }

    /**
     * R370 (FR-R370-3, review item 1) — a redeemed hand-off that named its Cast device and the `starting` session it was
     * minted for: the receiver is that session's place from now on, so its first start joins the row.
     */
    suspend fun onReceiverRedeemed(receiver: DeviceData, minterDeviceId: String, castDeviceId: String?, sessionId: String?) {
        castMinter[receiver.deviceId] = minterDeviceId
        if (castDeviceId != null) receiverCastDevice[receiver.deviceId] = castDeviceId
        if (sessionId == null) return
        // R372 — a move onto this Cast device: the receiver is the move's new place from now on (its start joins).
        val isMove = mutex.withLock { pendingMoves[sessionId]?.let { m -> pendingMoves[sessionId] = m.copy(targetKey = receiver.deviceId); true } ?: false }
        if (isMove) return
        val moved = mutex.withLock {
            val cur = sessions[sessionId]?.takeIf { it.live && it.targetKind == "cast" } ?: return@withLock false
            val next = cur.copy(targetId = receiver.deviceId, targetName = placeNameOf(receiver), castDeviceId = castDeviceId ?: cur.castDeviceId,
                ownerUserId = receiver.jellyfinUserId, revision = cur.revision + 1, updatedAt = now())
            sessions[sessionId] = next
            next.persist()
            true
        }
        if (moved) notify(SessionChange.State(sessionId))
    }

    /**
     * R370 (FR-R370-3) — a session created by *Play on…* before its place reports: `starting`, with a 10 s load
     * deadline (review item 8). A Cast place's row is keyed on its device until the receiver redeems
     * ([onReceiverRedeemed]); an app place's is its device id.
     */
    internal suspend fun createStarting(
        owner: DeviceData, targetKind: String, targetId: String, targetName: String, kind: String,
        items: List<SessionItem>, index: Int, startMs: Long, options: SessionOptions, startedBy: DeviceData,
        castDeviceId: String? = null, bookId: String? = null,
    ): SessionRec {
        val rec = mutex.withLock {
            val t = now()
            val cur = items.getOrNull(index) ?: items.firstOrNull() ?: SessionItem("")
            val r = SessionRec(
                id = newId(), ownerUserId = owner.jellyfinUserId, ownerName = firstName(owner.jellyfinUsername), targetKind = targetKind,
                targetId = targetId, targetName = targetName, lane = sessionLane(kind), kind = kind, itemId = cur.id, bookId = bookId,
                queue = listOf(cur), queueIndex = index, positionMs = startMs, positionAt = t, state = SessionState.STARTING,
                options = options.copy(queueIds = items.map { it.id }, queueKnown = items.size > 1), revision = 1,
                startedByDeviceId = startedBy.deviceId, jellyfinPlaySessionId = null, offline = false, endReason = null, endedBy = null,
                createdAt = t, updatedAt = t, endedAt = null, loadDeadline = t + SESSION_LOAD_TIMEOUT_MS, castDeviceId = castDeviceId,
            )
            sessions[r.id] = r
            r.persist()
            event(r.id, "started", startedBy.deviceId, targetName)
            r
        }
        notify(SessionChange.List)
        return rec
    }

    private fun now() = clock()
    private fun newId(): String = "ps-" + generateSecureToken().take(16)

    // ── persistence ──

    private fun SessionRec.persist() {
        db.playbackSessionQueries.upsert(Playback_session(
            id = id, owner_user_id = ownerUserId, owner_name = ownerName, target_kind = targetKind, target_id = targetId,
            target_name = targetName, lane = lane, kind = kind, item_id = itemId, book_id = bookId,
            queue_json = json.encodeToString(queueSer, queue), queue_index = queueIndex.toLong(), position_ms = positionMs,
            position_at = positionAt, state = state,
            options_json = json.encodeToString(SessionOptions.serializer(), options.copy(castDeviceId = castDeviceId, linkHolder = castMinter[targetId])),
            revision = revision, started_by_device_id = startedByDeviceId, jellyfin_play_session_id = jellyfinPlaySessionId,
            offline = if (offline) 1L else 0L, end_reason = endReason, ended_by = endedBy, created_at = createdAt,
            updated_at = updatedAt, ended_at = endedAt,
        ))
    }

    private fun Playback_session.toRec(): SessionRec = SessionRec(
        id = id, ownerUserId = owner_user_id, ownerName = owner_name, targetKind = target_kind, targetId = target_id,
        targetName = target_name, lane = lane, kind = kind, itemId = item_id, bookId = book_id,
        queue = runCatching { json.decodeFromString(queueSer, queue_json) }.getOrDefault(emptyList()),
        queueIndex = queue_index.toInt(), positionMs = position_ms, positionAt = position_at, state = state,
        options = runCatching { json.decodeFromString(SessionOptions.serializer(), options_json) }.getOrDefault(SessionOptions()),
        revision = revision, startedByDeviceId = started_by_device_id, jellyfinPlaySessionId = jellyfin_play_session_id,
        offline = offline != 0L, endReason = end_reason, endedBy = ended_by, createdAt = created_at, updatedAt = updated_at,
        endedAt = ended_at,
    )

    /** 304 (FR-304-3) — one timeline entry. */
    private fun event(sessionId: String, what: String, source: String?, detail: String? = null) {
        runCatching { db.playbackSessionQueries.insertEvent(sessionId, now(), what, source, detail) }
            .onFailure { Logger.warnNow("Playback sessions: timeline write failed: ${it.message}", "tv") }
    }

    /**
     * DEB-3034 (FR-4) — the wait on [this] ends because the song was stopped or replaced (or the session ended) while
     * still waiting: one `waited` event with `<ms> ms abandoned`. Returns the row with the wait cleared; must hold [mutex].
     */
    private fun SessionRec.abandonWait(source: String?): SessionRec {
        val since = waitingSince ?: return this
        event(id, "waited", source, "${(now() - since).coerceAtLeast(0)} ms abandoned")
        return copy(waitingSince = null)
    }

    /** 304 — the timeline of one session, oldest first. */
    fun timeline(sessionId: String): List<Triple<Long, String, Pair<String?, String?>>> =
        db.playbackSessionQueries.eventsFor(sessionId).executeAsList().map { Triple(it.at, it.what, it.source to it.detail) }

    // ── boot ──

    /**
     * R372 (FR-R372-8) — when a restored row's offline spell began, read back from its timeline: the spell writes
     * exactly one `offline` event (a re-reap writes none), so its last one is the spell's start. `updatedAt` is the
     * fallback for a row whose events the 7-day sweep has taken — never a longer window than the 10 min, only a
     * shorter one measured from the row's last change.
     */
    private fun offlineSpellStart(r: SessionRec): Long =
        runCatching { db.playbackSessionQueries.eventsFor(r.id).executeAsList().lastOrNull { it.what == "offline" }?.at }
            .getOrNull() ?: r.updatedAt

    /**
     * FR-R368-4, review item 12 — loads every session that wasn't ended, marked *reconnecting* until its target reports
     * again. Returns them, so the caller rebuilds the tracker (with the current item's play-session id) and R343's
     * plans from `options_json`.
     *
     * R372 (FR-R372-8, amendment 2026-10-12) — **a restart does not revive a dead row.** A row that was already
     * `offline` comes back offline, with the clock of its own offline spell (read back from the timeline's one
     * `offline` event) and *not* as *reconnecting*; it is left out of the returned list, so the caller registers no
     * tracker entry for it. Prod's commonest re-arm was exactly this: a restored entry reaped again ~90 s later.
     */
    internal suspend fun restore(): List<SessionRec> = mutex.withLock {
        val t = now()
        val rows = db.playbackSessionQueries.liveOrEndedSince(t - SESSION_ENDED_LINGER_MS).executeAsList().map { it.toRec() }
        val restored = mutableListOf<SessionRec>()
        for (row in rows) {
            // FR-R372-13 — a row that comes back `playing` or `paused` reported while it was alive, so a reap after the
            // restart must not read it as a load that never did.
            val r = row.copy(everReported = row.state == SessionState.PLAYING || row.state == SessionState.PAUSED)
            val rec = when {
                !r.live -> r
                r.offline -> r.copy(offlineSince = offlineSpellStart(r), reconnecting = false, reconnectDeadline = null,
                    stopHoldUntil = null, castDeviceId = r.castDeviceId ?: r.options.castDeviceId)
                else -> r.copy(reconnecting = true, reconnectDeadline = t + SESSION_RECONNECT_MS, stopHoldUntil = null,
                    castDeviceId = r.castDeviceId ?: r.options.castDeviceId)
            }
            if (rec.live && rec.targetKind == "cast") {
                rec.options.linkHolder?.let { castMinter.getOrPut(rec.targetId) { it } }
                rec.castDeviceId?.let { receiverCastDevice.getOrPut(rec.targetId) { it } }
            }
            sessions[rec.id] = rec
            if (rec.live && !rec.offline) restored += rec
        }
        if (restored.isNotEmpty()) Logger.info("Playback sessions: ${restored.size} restored after a restart, reconnecting", "tv")
        // FR-R372-8 — worth a line of its own: these are the rows a restart used to re-arm, and they now end on the
        // clock they came back with.
        sessions.values.count { it.live && it.offline }.takeIf { it > 0 }?.let { n ->
            Logger.info("Playback sessions: $n offline restored, ending on their own offline clock, not re-tracked (R372)", "tv")
        }
        restored
    }

    // ── reads ──

    internal suspend fun all(): List<SessionRec> = mutex.withLock { sessions.values.toList() }
    internal suspend fun get(id: String): SessionRec? = mutex.withLock { sessions[id] }

    /** Review item 12 (a) — is [deviceId] the target of a session still waiting to reconnect? */
    suspend fun isReconnecting(deviceId: String): Boolean = mutex.withLock { sessions.values.any { it.live && it.reconnecting && it.targetId == deviceId } }

    /** 304 — every live session plus those that ended since [since], for the admin. */
    internal suspend fun adminRows(since: Long): List<SessionRec> = mutex.withLock {
        val inMemory = sessions.values.toList()
        val fromDb = db.playbackSessionQueries.liveOrEndedSince(since).executeAsList().map { it.toRec() }
        (inMemory + fromDb.filter { r -> inMemory.none { it.id == r.id } }).filter { it.live || (it.endedAt ?: 0) >= since }
    }

    // ── writes ──

    private fun liveOn(targetId: String, lane: String): SessionRec? =
        sessions.values.lastOrNull { it.live && it.targetId == targetId && it.lane == lane }

    /**
     * FR-R368-2, review items 5 and 6 — a start (`playback/start`, `music/play`, or a receiver's first report): joins
     * the live session on (target, lane) for the same owner (a song boundary, a book's next part, an episode's
     * auto-advance), replaces another owner's, or creates one. Returns the session id.
     */
    internal suspend fun onStart(
        device: DeviceData, itemId: String, positionMs: Long, jellyfinPlaySessionId: String? = null,
        bookId: String? = null, plan: SessionPlan? = null, directPlay: Boolean = false,
        startedBy: DeviceData? = null, kindHint: String? = null,
    ): String {
        // FR-R368-12 — a part id names its book even when the caller did not: a part is never a film.
        val book = bookId ?: bookOfPart(itemId)
        val described = runCatching { describe(itemId, book) }.getOrNull()
        val kind = when {
            book != null -> SessionKind.AUDIOBOOK
            kindHint != null -> kindHint
            else -> described?.first ?: SessionKind.FILM
        }
        val item = described?.second ?: SessionItem(itemId)
        val lane = sessionLane(kind)
        val changes = mutableListOf<SessionChange>()
        val stopOld = mutableListOf<Pair<SessionRec, String>>()
        val id = mutex.withLock {
            val t = now()
            // R372 (FR-R372-2) — the new place of a move reported: the session moves there (its id stays), the old
            // place is stopped once the new one plays.
            pendingMoves.values.firstOrNull { it.targetKey == device.deviceId }?.let { m ->
                val cur = sessions[m.sessionId]?.takeIf { it.live }
                pendingMoves.remove(m.sessionId)
                if (cur != null) {
                    // A move onto a speaker that was in the old place's group (found on the Pixel 9 Pro, 2026-10-05: remove
                    // the first room of Stue + Gæsteværelse): the receiver came up named after the group, and the row kept
                    // the old Cast device, so Play on… listed Stue as busy and Gæsteværelse as free. The new place is the Cast
                    // device the move named, under the name it was picked by, and the old group's rooms stay behind (the app
                    // holding the link reports the new place's rooms).
                    val cast = device.kind == "cast"
                    val next = cur.abandonWait(device.deviceId).copy(
                        ownerUserId = device.jellyfinUserId, ownerName = firstName(device.jellyfinUsername),
                        targetId = device.deviceId, targetKind = if (cast) "cast" else "app",
                        targetName = if (m.castDeviceId != null && m.targetName != m.castDeviceId) m.targetName else placeNameOf(device),
                        castDeviceId = if (cast) receiverCastDevice[device.deviceId] ?: m.castDeviceId ?: cur.castDeviceId else null,
                        itemId = itemId, positionMs = positionMs, positionAt = t, state = SessionState.STARTING, movingTo = null, moveFailed = null,
                        offline = false, offlineSince = null, reconnecting = false, stopHoldUntil = null, loadDeadline = null, jellyfinPlaySessionId = jellyfinPlaySessionId,
                        options = cur.options.withPlan(plan).copy(directPlay = directPlay, rooms = emptyList()), revision = cur.revision + 1, updatedAt = t,
                    )
                    sessions[next.id] = next
                    next.persist()
                    event(next.id, "moved", device.deviceId, next.targetName)
                    // A device plays one thing per lane (2026-10-05: Copper Static moved from the TV to the Pixel while the Pixel's
                    // own earlier Copper Static session was still live — the app had been reinstalled — and every progress report
                    // after the move went to that one, leaving the moved session *starting*). What else is live there ends.
                    sessions.values.filter { it.live && it.id != next.id && it.targetId == device.deviceId && it.lane == next.lane }.forEach { other ->
                        endLocked(other.id, "replaced")?.let { changes += SessionChange.List }
                    }
                    movedFrom[m.fromTargetId] = t + SESSION_ENDED_LINGER_MS
                    stopOld += cur to m.fromTargetId
                    changes += SessionChange.State(next.id)
                    return@withLock next.id
                }
            }
            val live = liveOn(device.deviceId, lane)
            when (val d = startDecision(live, device.jellyfinUserId, itemId)) {
                is StartDecision.Join -> {
                    val cur = sessions.getValue(d.sessionId)
                    val sameItem = cur.itemId == itemId
                    // A progress report can name the new song first (a skip on the receiver): its item may not be in the
                    // queue yet, and the row then had no title (the Mac, 2026-10-05).
                    val queue = if (sameItem && cur.queue.any { it.id == itemId && it.title != null }) cur.queue else listOf(item)
                    val next = cur.abandonWait(device.deviceId).copy(
                        ownerUserId = device.jellyfinUserId, ownerName = firstName(device.jellyfinUsername),
                        kind = kind, itemId = itemId, bookId = book ?: cur.bookId, queue = queue, queueIndex = if (cur.options.queueKnown) cur.queueIndex else 0,
                        loadDeadline = null,
                        positionMs = positionMs, positionAt = t, state = SessionState.STARTING,
                        options = cur.options.withPlan(plan).copy(directPlay = directPlay, nextUp = cur.options.nextUp.takeIf { sameItem }),
                        revision = cur.revision + 1, jellyfinPlaySessionId = jellyfinPlaySessionId,
                        reconnecting = false, reconnectDeadline = null, stopHoldUntil = null, offline = false, offlineSince = null,
                        updatedAt = t,
                    )
                    sessions[next.id] = next
                    next.persist()
                    if (cur.reconnecting) event(next.id, "reconnected", device.deviceId)
                    changes += SessionChange.State(next.id)
                    next.id
                }
                else -> {
                    if (d is StartDecision.Replace) {
                        endLocked(d.sessionId, "replaced", by = device)?.let { changes += SessionChange.List }
                    }
                    // DEB-9222 — the phone that holds the link reports its rooms on change only, to the row it started; a row the
                    // receiver makes a second later (the one a remote opens) would never hear it. It starts with the same rooms.
                    val heldRooms = if (device.kind == "cast") castMinter[device.deviceId]?.let { minter ->
                        sessions.values.lastOrNull { it.live && it.lane == lane && it.itemId == itemId && it.ownerUserId == device.jellyfinUserId &&
                            it.targetId == minter && (it.options.rooms.isNotEmpty() || it.options.addable != null) }
                    } else null
                    // R370 (found on the Pixel 9 Pro) — music cast from an app: what that app held in the same lane goes
                    // with it. A playing one ends by its own stop report; a paused one (restored after a relaunch, never
                    // opened, so nothing stops it) stayed beside the cast as the same song twice.
                    if (device.kind == "cast") castMinter[device.deviceId]?.let { minter ->
                        sessions.values.filter { it.live && it.targetId == minter && it.lane == lane && it.state != SessionState.PLAYING }.forEach { left ->
                            endLocked(left.id, "replaced")?.let { changes += SessionChange.List }
                        }
                    }
                    val starter = startedBy ?: device
                    val rec = SessionRec(
                        id = newId(), ownerUserId = device.jellyfinUserId, ownerName = firstName(device.jellyfinUsername),
                        targetKind = if (device.kind == "cast") "cast" else "app", targetId = device.deviceId,
                        targetName = placeNameOf(device), lane = lane, kind = kind, itemId = itemId, bookId = book,
                        queue = listOf(item), queueIndex = 0, positionMs = positionMs, positionAt = t,
                        state = SessionState.STARTING,
                        options = SessionOptions(directPlay = directPlay).withPlan(plan).let { o ->
                            if (heldRooms == null) o else o.copy(rooms = heldRooms.options.rooms, addable = heldRooms.options.addable)
                        },
                        revision = 1, startedByDeviceId = (if (device.kind == "cast") castMinter[device.deviceId] else null) ?: starter.deviceId,
                        jellyfinPlaySessionId = jellyfinPlaySessionId, offline = false, endReason = null, endedBy = null,
                        createdAt = t, updatedAt = t, endedAt = null,
                        castDeviceId = receiverCastDevice[device.deviceId],   // R370 — a receiver's Cast device, when a hand-off named it
                    )
                    sessions[rec.id] = rec
                    rec.persist()
                    event(rec.id, "started", rec.startedByDeviceId, rec.targetName)
                    changes += SessionChange.List
                    rec.id
                }
            }
        }
        changes.distinct().forEach { notify(it) }
        stopOld.forEach { (s, from) -> runCatching { stopPlace(s, from) } }
        // DEB-8109 — the queue report that came before this row existed (see [onQueueReport]), for this very song.
        val early = mutex.withLock { earlyQueueReports.remove(device.deviceId) }
        if (early != null && now() - early.first <= EARLY_QUEUE_REPORT_MS && early.second.itemId == itemId) {
            onQueueReport(device, early.second.copy(sessionId = id))
        }
        return id
    }

    /** DEB-8109 — a queue report that found no row yet, by the device that sent it, with when it came. */
    private val earlyQueueReports = HashMap<String, Pair<Long, dev.jellystructure.shared.tv.SessionQueueReport>>()

    /**
     * R372 (FR-R372-2) — a move begins: the place line reads *Moving to {place}…* until the new place reports (it then
     * joins this session in [onStart]); with no report in 10 s the line says *Couldn't move to {place}* and the old place
     * carries on.
     */
    internal suspend fun beginMove(sessionId: String, targetKey: String, targetName: String): SessionRec? {
        val next = mutex.withLock {
            val cur = sessions[sessionId]?.takeIf { it.live } ?: return null
            pendingMoves[sessionId] = PendingMove(sessionId, targetKey, targetName, now() + SESSION_LOAD_TIMEOUT_MS, cur.targetId)
            val n = cur.copy(movingTo = targetName, moveFailed = null, revision = cur.revision + 1, updatedAt = now())
            sessions[sessionId] = n
            n.persist()
            n
        }
        notify(SessionChange.State(sessionId))
        return next
    }

    /**
     * FR-R368-3, review items 8 and 9 — a progress report: the position is stored on every one, but only a change
     * (state, item, a seek past 3 s, reconnecting ending) bumps the revision and pushes `session_state`. A report with
     * no session (one that started before this server knew sessions, or a receiver's first report) creates one.
     */
    suspend fun onProgress(device: DeviceData, itemId: String, positionMs: Long, paused: Boolean, sessionId: String? = null,
                           volumePercent: Int? = null, muted: Boolean? = null,
                           /** R368 (FR-R368-12) — the book this report is for, carried from the audiobook route. */
                           bookId: String? = null,
                           /** DEB-3034 (FR-3/4, FR-7) — a song's wait ([waiting], with [waitDetail]) and what sent a pause. */
                           waiting: Boolean? = null, waitDetail: String? = null, pauseBy: String? = null) {
        var created = false
        var change: SessionChange? = null
        // FR-R368-12 — a part id names its book even when the caller did not.
        val book = bookId ?: bookOfPart(itemId)
        // A report that names another song than the session holds (the receiver skipped, and its progress came before its
        // start): what that song is, so the row and the remote keep a title (the Mac, 2026-10-05).
        val peek = mutex.withLock { findLocked(device, itemId, sessionId, book) }
        val newItem = if (peek != null && peek.itemId != itemId) runCatching { describe(itemId, book ?: peek.bookId)?.second }.getOrNull() else null
        mutex.withLock {
            val t = now()
            val cur = findLocked(device, itemId, sessionId, book)
            if (cur == null) {
                // A report racing a stop that already ended this session (a server-side *Stop*, R369 item 12) must not
                // start a new one: only a report with no recent end on this place and item does — nor one from the place
                // a session just moved away from (R372).
                //
                // FR-R368-12(5) (added 2026-10-14) — and not a **paused** report for a book's part that matches
                // nothing: that is a bookmark, not a playback. The documented way to put a book's resume point back is
                // one `PUT …/progress` with `paused: true` and no `session_id`, and it minted a row in the same
                // millisecond as its 200 — a place nobody was listening to, shown in *Playing now* and endable only by
                // hand (four prod rows, all from QA's own cleanup). The book's place is written by
                // `AudiobooksTvService.progress` before this mirror runs, so the 200 is unchanged. A **playing** report
                // with no match still mints by (2) — a book that is genuinely playing deserves a session — and the
                // general mint is untouched for everything else: it exists for a receiver whose skip outran its start
                // (the Mac, 2026-10-05), which is a playing report for a song.
                created = sessions.values.none { !it.live && it.targetId == device.deviceId && it.itemId == itemId } &&
                    (movedFrom[device.deviceId] ?: 0L) < t && !(paused && book != null)
                return@withLock
            }
            // R372 (found live 2026-10-09, evening) — a paused report of the same item that lands after the stop (it was
            // on the wire when the app cancelled its heartbeat) keeps the stop's hold: it used to clear it and leave the
            // film paused until the watchdog made it offline (for 24 h, as the keep then was). A start or a playing
            // report still joins.
            if (cur.stopHoldUntil != null && paused && cur.itemId == itemId) return@withLock
            val changed = isSessionChange(cur, itemId, positionMs, paused, t) || cur.reconnecting || cur.offline || cur.stopHoldUntil != null
            val state = if (paused) SessionState.PAUSED else SessionState.PLAYING
            val volumeChanged = volumePercent != null && (volumePercent != cur.options.volume || muted != cur.options.muted)
            val queue = if (cur.itemId != itemId && cur.queue.none { it.id == itemId }) listOf(newItem ?: SessionItem(itemId)) else cur.queue
            // DEB-3034 (FR-4) — another song than the one that waited: that wait was abandoned. Then the change of the
            // waiting state itself; a pause ends a wait, whatever the report says.
            val base = if (cur.itemId != itemId) cur.abandonWait(device.deviceId) else cur
            val nowWaiting = waiting == true && !paused
            val waitingSince = when {
                nowWaiting && base.waitingSince == null -> {
                    event(cur.id, "waiting", device.deviceId, sanitizeTimelineDetail(waitDetail))
                    t
                }
                !nowWaiting && base.waitingSince != null -> {
                    event(cur.id, "waited", device.deviceId, "${(t - base.waitingSince).coerceAtLeast(0)} ms")
                    null
                }
                else -> base.waitingSince
            }
            val next = cur.copy(
                itemId = itemId, bookId = book ?: cur.bookId, queue = queue, waitingSince = waitingSince,
                // FR-R372-13 — the row has reported for itself now, so a later reap may not read it as a failed load.
                everReported = true,
                positionMs = positionMs, positionAt = t, state = state, loadDeadline = null,
                // DEB-6803 (one-remote FR-2) — the next-up card belongs to the item that reported it: another item now plays, so it is gone.
                options = cur.options.let { o -> if (cur.itemId != itemId) o.copy(nextUp = null) else o }
                    .let { o -> if (volumePercent != null) o.copy(volume = volumePercent, muted = muted) else o },
                revision = if (changed) cur.revision + 1 else cur.revision,
                // R372 (FR-R372-8) — a report from the place clears `offline` and, with it, the 10 min clock: the
                // session is paused-with-a-place on the 4 h window, and a genuine later loss starts a new spell.
                reconnecting = false, reconnectDeadline = null, offline = false, offlineSince = null, stopHoldUntil = null,
                updatedAt = if (changed) t else cur.updatedAt,
            )
            sessions[next.id] = next
            next.persist()
            if (cur.reconnecting) event(next.id, "reconnected", device.deviceId)
            if (cur.offline) event(next.id, "back_online", device.deviceId)
            val wasPaused = cur.state == SessionState.PAUSED
            if (cur.state != SessionState.STARTING && wasPaused != paused) {
                // DEB-3034 (FR-7) — a pause carries what sent it, as the detail.
                event(next.id, if (paused) "paused" else "resumed", device.deviceId, if (paused) sanitizeTimelineDetail(pauseBy) else null)
            }
            if (changed) change = SessionChange.State(next.id)
            else if (volumeChanged) change = SessionChange.Detail(next.id)   // R371 — a level is not a revision
        }
        if (created) {
            // FR-R368-12 — a report that legitimately creates a session creates the one its item deserves: a book's
            // part makes an `audiobook` in the audio lane with the book's words and its `book_id`, never a bare film.
            onStart(device, itemId, positionMs, bookId = book, kindHint = null)
            onProgress(device, itemId, positionMs, paused, bookId = book, waiting = waiting, waitDetail = waitDetail, pauseBy = pauseBy)
            return
        }
        change?.let { notify(it) }
    }

    /**
     * R368 (FR-R368-12, DEB-1054) — which live session on this place a report is for, in a fixed order and nothing
     * else: the `session_id` the report gave, then the session on the reported item, then the session on the reported
     * item's **book** whatever part it holds, then the stop-hold fallback (review item 6's 15 s).
     *
     * The third arm is the fix: a book's parts are separate item ids, so before it a position reported for any part
     * but the one the row happened to hold missed every arm and minted a nameless `film` session beside the book
     * (four such rows measured on prod at `v1.51-174-g5b13710e`). The order is deterministic, so the ambiguity
     * R372's amendment asks about — two live rows on one place, `lastOrNull` landing on the wrong one — is narrowed
     * rather than widened: an exact item match always beats the book, and the book always beats a stop-hold.
     */
    private fun findLocked(device: DeviceData, itemId: String, sessionId: String?, bookId: String? = null): SessionRec? {
        sessionId?.let { id -> sessions[id]?.takeIf { it.live && it.targetId == device.deviceId }?.let { return it } }
        val here = sessions.values.filter { it.live && it.targetId == device.deviceId }
        here.lastOrNull { it.itemId == itemId }?.let { return it }
        (bookId ?: bookOfPart(itemId))?.let { book -> here.lastOrNull { it.bookId == book }?.let { return it } }
        return here.lastOrNull { it.ownerUserId == device.jellyfinUserId && it.stopHoldUntil != null }
    }

    /**
     * Review item 6 — a stop holds the session for [SESSION_STOP_HOLD_MS]: every song (and a book's next part, an
     * episode's auto-advance) is a stop then a start, and the start joins. With no start in time, [tick] ends it.
     */
    suspend fun onStop(device: DeviceData, itemId: String, positionMs: Long, sessionId: String? = null) {
        mutex.withLock {
            val cur = findLocked(device, itemId, sessionId) ?: return@withLock
            val t = now()
            val next = cur.abandonWait(device.deviceId).copy(positionMs = positionMs, positionAt = t, stopHoldUntil = t + SESSION_STOP_HOLD_MS)
            sessions[next.id] = next
            next.persist()
        }
    }

    /**
     * R372 (FR-R372-4, review item 5; amends FR-R368-2) — the 110 watchdog stopped Jellyfin's playback on a silent place:
     * the session is paused where it was and marked offline (*{place} is offline · paused at …*), kept
     * [SESSION_OFFLINE_KEEP_MS], with *Play here* and *Move to…* offered.
     *
     * R372 (FR-R372-8, amendment 2026-10-12) — a **re-reap** of a session that is already `offline` does nothing at
     * all: no second `offline` event, no revision bump, and above all no new clock. Prod re-armed 27 of 46 offline rows
     * this way, one of them for 122 h (DEB-758).
     *
     * R372 (FR-R372-13, amendment 2026-10-14) — and it picks its row through [findLocked], the one precedence every
     * path now uses. It used to take the last row matching `item_id == itemId` **or** holding any stop-hold, so with
     * two live rows on one place a reap could land on the newer row rather than the reported one. That was the
     * amendment's candidate for DEB-1054's book session taking the `failed`, and reading it back it is **not** what
     * happened: the watchdog's stop for the abandoned part matched the book's row correctly on `item_id`, and the
     * rule below is what killed it. The pick is unified anyway, so the ambiguity cannot be the next bug.
     */
    suspend fun onReaped(device: DeviceData, itemId: String) {
        val change: SessionChange? = mutex.withLock {
            val cur = findLocked(device, itemId, null) ?: return@withLock null
            if (cur.offline) return@withLock null
            // R372 (FR-R372-13, amendment 2026-10-14) — `failed` is for a play that never reported at all (DEB-919's
            // signal), not for a position that reads 0. The watchdog's own forced stop writes the tracker's position
            // into the row just before this, so a session that played and paused reached here holding a 0 it never
            // earned and was killed `failed` (measured on prod, 90 s to the millisecond after the last heartbeat). One
            // that has reported goes *paused · offline* and keeps its place on FR-R372-8's 10 min clock, at whatever
            // position it holds — a part-relative 0 is the head of a part, a legitimate place for a book.
            if (!cur.everReported) {
                noteFailed(cur, FailedCause.NEVER_REPORTED)
                return@withLock endLocked(cur.id, "failed")?.let { SessionChange.List }
            }
            event(cur.id, "offline", null, cur.targetName)
            val t = now()
            val next = cur.copy(state = SessionState.PAUSED, offline = true, offlineSince = t, stopHoldUntil = null,
                reconnecting = false, reconnectDeadline = null, revision = cur.revision + 1, updatedAt = t)
            sessions[next.id] = next
            next.persist()
            SessionChange.State(next.id)
        }
        change?.let { notify(it) }
    }

    /**
     * DEB-7047 (FR-3) — the one WARN a session ending `failed` writes, with the device, the item and which of the three
     * causes it was, and the same cause on the session's own timeline (`failed_cause`). The wire reason stays `failed`.
     * [source] is the device that said it, when one did.
     */
    internal suspend fun noteFailed(s: SessionRec, cause: String, source: String? = null) {
        Logger.warn("Playback sessions: ${s.id} ended failed — $cause device=${s.targetId} item=${s.itemId}", "tv")
        event(s.id, "failed_cause", source, cause)
    }

    /** Ends [id] (must hold [mutex]). Returns the ended row, or null when it was not live. */
    private fun endLocked(id: String, reason: String, by: DeviceData? = null, byName: String? = null): SessionRec? {
        val cur = sessions[id]?.takeIf { it.live }?.abandonWait(by?.deviceId) ?: return null
        val t = now()
        val ended = cur.copy(
            state = SessionState.ENDED, endReason = reason, endedAt = t, updatedAt = t, revision = cur.revision + 1,
            endedBy = byName ?: by?.takeIf { it.jellyfinUserId != cur.ownerUserId }?.let { firstName(it.jellyfinUsername) },
            stopHoldUntil = null, reconnecting = false, reconnectDeadline = null,
        )
        sessions[id] = ended
        ended.persist()
        event(id, "ended", by?.deviceId, reason)
        return ended
    }

    /** R369 — ends a session at once (a `stop` command, an admin *End*). */
    internal suspend fun end(id: String, reason: String, by: DeviceData? = null, byName: String? = null): Boolean {
        val ok = mutex.withLock { endLocked(id, reason, by, byName) != null }
        if (ok) notify(SessionChange.List)
        return ok
    }

    /** Mutates one live session under the lock and pushes `session_state` when [bump]. Used by R369–R372. */
    internal suspend fun update(id: String, bump: Boolean = true, list: Boolean = false, f: (SessionRec) -> SessionRec): SessionRec? {
        val next = mutex.withLock {
            val cur = sessions[id] ?: return null
            val n = f(cur).let { if (bump) it.copy(revision = cur.revision + 1, updatedAt = now()) else it }
            sessions[id] = n
            n.persist()
            n
        }
        notify(if (list) SessionChange.List else SessionChange.State(id))
        return next
    }

    /**
     * R369 (dev review item 5) — a target's queue report, on change only: ids, the revision, the place in it, the
     * modes and a film's tracks. A changed place or mode bumps the revision (it is a change); the queue alone goes to
     * the controllers as `session_detail`.
     */
    suspend fun onQueueReport(device: DeviceData, r: dev.jellystructure.shared.tv.SessionQueueReport) {
        // DEB-9814 (FR-17) — a settled fine-tune rides the report: kept as this device's vote for its pair of models, whatever the session's own state.
        r.soundDelayVote?.let { soundVotes.record(device.deviceId, it) }
        var change: SessionChange? = null
        mutex.withLock {
            val cur = findLocked(device, r.itemId, r.sessionId) ?: run {
                // DEB-8109 (FR-R372-2) — a queue report that beats the row it describes: Play all reports its queue the moment
                // the engine has it, and the row is made by the player's first start report a beat later. The app sends a
                // queue once per change, so the report was dropped and the row's queue stayed the one song — the first move
                // carried one song to the speaker. It waits here for that start ([onStart]), a little while.
                if (r.queue.isNotEmpty()) earlyQueueReports[device.deviceId] = now() to r
                return@withLock
            }
            // R266 (found live 2026-10-09) — a film player has no queue to report, only its tracks (an empty queue): the
            // session's own queue, index and revision stand. A report that changes nothing changes nothing (the TV app
            // re-sends its tracks now and then, in case its first report came before the session existed).
            val tracksOnly = r.queue.isEmpty()
            val queueIndex = if (tracksOnly) cur.queueIndex else r.queueIndex
            val placeMoved = cur.queueIndex != queueIndex || cur.options.shuffle != (r.shuffle ?: cur.options.shuffle) ||
                cur.options.repeat != (r.repeat ?: cur.options.repeat) ||
                // The first word of a track index (unknown before) is detail; a pick after it is a move.
                (cur.options.audioIndex != null && cur.options.audioIndex != r.audioIndex) ||
                (cur.options.subtitleIndex != null && cur.options.subtitleIndex != r.subtitleIndex)
            val o = cur.options.copy(
                queueIds = r.queue.ifEmpty { cur.options.queueIds },
                queueRev = if (tracksOnly) cur.options.queueRev else r.queueRev, queueKnown = if (tracksOnly) cur.options.queueKnown else true,
                shuffle = r.shuffle ?: cur.options.shuffle, repeat = r.repeat ?: cur.options.repeat,
                audioTracks = r.audioTracks, subtitleTracks = r.subtitleTracks, audioIndex = r.audioIndex, subtitleIndex = r.subtitleIndex,
                subSize = r.subSize?.takeIf { it in dev.jellystructure.shared.tv.SUBTITLE_SIZES } ?: cur.options.subSize,
                // DEB-2667 — a snapshot, not a sticky value: a report without one is the card gone. An unchanged card keeps its stamp.
                // DEB-6803 — and a card reported for an item the session has moved off (a late report of the old player) is not drawn.
                nextUp = nextUpStamped(r.nextUp.takeIf { r.itemId == cur.itemId }, now()),
                rooms = r.members ?: cur.options.rooms,
                // A snapshot like the next-up card: a report without one is a queue with no origin. A film's tracks-only report keeps it.
                playingFrom = if (tracksOnly) cur.options.playingFrom else r.playingFrom?.takeIf { it.isNotBlank() },
                // DEB-8494 (FR-11) — a snapshot of where a film's or an episode's sound plays; a report without one is the sound back on the TV.
                sound = r.sound?.takeIf { cur.kind == SessionKind.FILM || cur.kind == SessionKind.EPISODE },
            )
            if (!placeMoved && o == cur.options) return@withLock
            val next = cur.copy(queueIndex = queueIndex, options = o,
                revision = if (placeMoved) cur.revision + 1 else cur.revision, updatedAt = if (placeMoved) now() else cur.updatedAt)
            sessions[next.id] = next
            next.persist()
            change = if (placeMoved) SessionChange.State(next.id) else SessionChange.Detail(next.id)
        }
        change?.let { notify(it) }
    }

    /**
     * R371 (review item 5) — the rooms of a group as the app holding the session's Cast link reports them (on change).
     * The report replaces the server's room list; a room missing from it left (the place line says so for 5 s); the
     * session keeps its other rooms.
     */
    suspend fun onMembersReport(device: DeviceData, r: dev.jellystructure.shared.tv.SessionMembersReport) {
        var change: SessionChange? = null
        val siblingChanges = mutableListOf<SessionChange>()
        mutex.withLock {
            val cur = membersSessionLocked(device, r) ?: return@withLock
            val before = cur.options.rooms
            // A failed add from an app that could not read its controller says no members: the rooms stay as they were.
            val members = if (r.members.isEmpty() && r.failed != null) before else r.members
            val diff = roomsDiff(before, members)
            val t = now()
            diff.added.forEach { event(cur.id, "room_added", device.deviceId, it.name) }
            diff.left.forEach { event(cur.id, "room_removed", device.deviceId, it.name) }
            r.failed?.let { event(cur.id, "room_failed", device.deviceId, it) }
            val moved = diff.added.isNotEmpty() || diff.left.isNotEmpty() || r.failed != null
            Logger.info("Playback sessions: ${cur.id} rooms from ${device.deviceId}: ${members.joinToString { it.name }}" +
                (r.failed?.let { " · couldn't add $it" } ?: "") + (r.selectable?.let { " · can join: ${it.joinToString { s -> s.name }}" } ?: ""), "tv")
            val next = cur.copy(
                options = cur.options.copy(rooms = members, addable = r.selectable ?: cur.options.addable),
                leftRoom = diff.left.lastOrNull()?.name ?: cur.leftRoom, leftAt = if (diff.left.isNotEmpty()) t else cur.leftAt,
                roomFailed = r.failed ?: cur.roomFailed, roomFailedAt = if (r.failed != null) t else cur.roomFailedAt,
                revision = if (moved) cur.revision + 1 else cur.revision,
                updatedAt = if (moved) t else cur.updatedAt,
            )
            sessions[next.id] = next
            next.persist()
            change = if (next.revision != cur.revision) SessionChange.State(next.id) else SessionChange.Detail(next.id)
            // DEB-9222 — the same song may sit on two rows (the phone's own, and the one its Cast receiver made): a remote may open
            // either, and the phone reports once. Each live row of that song the app holds or minted takes the same rooms.
            sessions.values.filter { o -> o.id != cur.id && o.live && o.itemId == cur.itemId && o.lane == cur.lane && o.ownerUserId == cur.ownerUserId &&
                (o.targetId == device.deviceId || castMinter[o.targetId] == device.deviceId) }.toList().forEach { o ->
                val sib = o.copy(options = o.options.copy(rooms = members, addable = r.selectable ?: o.options.addable),
                    leftRoom = diff.left.lastOrNull()?.name ?: o.leftRoom, leftAt = if (diff.left.isNotEmpty()) t else o.leftAt,
                    roomFailed = r.failed ?: o.roomFailed, roomFailedAt = if (r.failed != null) t else o.roomFailedAt,
                    revision = if (moved) o.revision + 1 else o.revision, updatedAt = if (moved) t else o.updatedAt)
                sessions[sib.id] = sib
                sib.persist()
                siblingChanges += if (sib.revision != o.revision) SessionChange.State(sib.id) else SessionChange.Detail(sib.id)
            }
        }
        change?.let { notify(it) }
        siblingChanges.forEach { notify(it) }
    }

    /** The app each session's last room op went to as its relay: the one app whose members report may name the session by id (DEB-8494, FR-10). */
    private val roomRelays = HashMap<String, String>()
    internal suspend fun noteRoomRelay(sessionId: String, deviceId: String) { mutex.withLock { roomRelays[sessionId] = deviceId } }

    /** The session a members report is about: by id from the app the room op went to (a film's sound has no item to name), else by item as R371 always did. */
    private fun membersSessionLocked(device: DeviceData, r: dev.jellystructure.shared.tv.SessionMembersReport): SessionRec? {
        r.sessionId?.let { id ->
            sessions[id]?.takeIf { it.live && (roomRelays[id] == device.deviceId || castMinter[it.targetId] == device.deviceId || it.targetId == device.deviceId) }?.let { return it }
        }
        return sessions.values.lastOrNull { it.live && it.itemId == r.itemId && (castMinter[it.targetId] == device.deviceId || it.targetId == device.deviceId) }
            ?: sessions.values.lastOrNull { it.live && it.itemId == r.itemId && it.ownerUserId == device.jellyfinUserId }
    }

    /** R371 (review item 7) — a room muted: the level before it is kept on the server, so every app shows the same. */
    internal suspend fun rememberRoomLevel(sessionId: String, castDeviceId: String, level: Int?) {
        mutex.withLock {
            val cur = sessions[sessionId] ?: return@withLock
            val m = cur.options.roomLevelsBeforeMute.toMutableMap()
            if (level == null) m.remove(castDeviceId) else m[castDeviceId] = level
            val next = cur.copy(options = cur.options.copy(roomLevelsBeforeMute = m))
            sessions[sessionId] = next
            next.persist()
        }
    }

    /** 304 / R369–R372 — a timeline entry from outside the service (a command from the admin, a move). */
    internal fun record(sessionId: String, what: String, source: String?, detail: String? = null) = event(sessionId, what, source, detail)

    /**
     * The clock's work, every few seconds: holds that ran out end (`stopped`), restored sessions that never reported
     * end at their stored position (FR-R368-4), ended rows leave the list after 60 s (review item 13), and once an
     * hour the timeline and ended rows older than 7 days are deleted (304 FR-304-3).
     */
    suspend fun tick() {
        val changes = mutableListOf<SessionChange>()
        mutex.withLock {
            val t = now()
            for (s in sessions.values.toList()) {
                val move = pendingMoves[s.id]
                if (s.live && move != null && t >= move.deadline) {
                    // R372 — no report from the new place in 10 s: the old one carries on.
                    pendingMoves.remove(s.id)
                    val n = s.copy(movingTo = null, moveFailed = move.targetName, revision = s.revision + 1, updatedAt = t)
                    sessions[s.id] = n
                    n.persist()
                    changes += SessionChange.State(s.id)
                } else if (s.live && s.moveFailed != null && t - s.updatedAt >= MOVE_FAILED_SHOWN_MS) {
                    val n = s.copy(moveFailed = null, revision = s.revision + 1, updatedAt = t)
                    sessions[s.id] = n
                    n.persist()
                    changes += SessionChange.State(s.id)
                } else if (s.live && s.offline && s.stopHoldUntil == null && t - (s.offlineSince ?: s.updatedAt) >= SESSION_OFFLINE_KEEP_MS) {
                    // R372 (FR-R372-8) — the place has gone away: 10 min from the START of the offline spell, so a queue
                    // report, a revision bump or a restart cannot push it out (prod's max row lived 122 h this way).
                    endLocked(s.id, "offline")?.let { changes += SessionChange.List }
                } else if (s.live && !s.offline && s.state == SessionState.PAUSED && s.stopHoldUntil == null && t - s.updatedAt >= SESSION_PAUSED_KEEP_MS) {
                    // R372 (FR-R372-8) — paused on a place that is still there: 4 h after the last change.
                    endLocked(s.id, "idle")?.let { changes += SessionChange.List }
                } else if (s.live && !s.offline && !s.reconnecting && s.stopHoldUntil == null && t - s.positionAt >= SESSION_PLAYING_SILENT_MS) {
                    // R372 (FR-R372-14, amendment 2026-10-14) — the floor under every other arm: a session still
                    // `playing` whose position has not moved for 4 h matched nothing above and could never end. A row
                    // still *reconnecting* after a restart is left to its own 2 min deadline below (FR-R368-4): its
                    // stored position can be hours old through no fault of the place, so it has a clock already.
                    endLocked(s.id, "idle")?.let { changes += SessionChange.List }
                } else if (s.live && s.state == SessionState.STARTING && s.loadDeadline != null && t >= s.loadDeadline) {
                    // R370 (review item 8) — a load that brought no report within 10 s failed.
                    noteFailed(s, FailedCause.START_TIMED_OUT)
                    endLocked(s.id, "failed")?.let { changes += SessionChange.List }
                } else if (s.live && s.stopHoldUntil != null && t >= s.stopHoldUntil) {
                    // DEB-5706 — R347's one rule decides whether a stop was a play-out (*Finished*) or a stop midway.
                    // DEB-8111 (FR-R372-10) — a song carries no plan, so its play-out is read against the queue item's own length.
                    val finished = playbackFinished(s.positionMs, s.options.plan?.durationMs?.takeIf { it > 0 } ?: s.current?.durationMs ?: 0L, s.options.plan?.creditsStartMs)
                    endLocked(s.id, if (finished) "finished" else "stopped")?.let { changes += SessionChange.List }
                } else if (s.live && s.reconnecting && s.reconnectDeadline != null && t >= s.reconnectDeadline) {
                    onSilentAfterRestart(s, t)?.let { changes += it }
                } else if (!s.live && t - (s.endedAt ?: t) > SESSION_ENDED_LINGER_MS) {
                    sessions.remove(s.id)
                    roomRelays.remove(s.id)
                    changes += SessionChange.List
                }
            }
            if (t - lastSweepMs >= 60 * 60_000L) {
                lastSweepMs = t
                runCatching {
                    db.playbackSessionQueries.deleteEventsBefore(t - SESSION_KEEP_MS)
                    db.playbackSessionQueries.deleteEndedBefore(t - SESSION_KEEP_MS)
                }.onFailure { Logger.warn("Playback sessions: sweep failed: ${it.message}", "tv") }
            }
        }
        changes.distinct().forEach { notify(it) }
    }

    /**
     * FR-R368-4 as amended by R372 (owner decision 3): a restored session whose place never came back is *paused,
     * offline* at its stored position and kept like any silent place (it used to end after 2 minutes). FR-R372-8 is
     * what "kept" now means: this is the first `offline` of its spell, so the 10 min runs from here.
     */
    private fun onSilentAfterRestart(s: SessionRec, t: Long): SessionChange? {
        event(s.id, "offline", null, s.targetName)
        val n = s.copy(state = SessionState.PAUSED, offline = true, offlineSince = s.offlineSince ?: t,
            reconnecting = false, reconnectDeadline = null, revision = s.revision + 1, updatedAt = t)
        sessions[s.id] = n
        n.persist()
        return SessionChange.State(s.id)
    }
}

/** R371 — what changed between two members reports (by Cast device id, in the order they joined). */
internal data class RoomsDiff(val added: List<SessionRoom>, val left: List<SessionRoom>)

internal fun roomsDiff(before: List<SessionRoom>, after: List<SessionRoom>): RoomsDiff = RoomsDiff(
    added = after.filter { a -> before.none { it.castDeviceId == a.castDeviceId } },
    left = before.filter { b -> after.none { it.castDeviceId == b.castDeviceId } },
)

/** The first name a household knows someone by (FR-R368-6) — a Jellyfin user name's first word. */
/**
 * DEB-3034 (FR-4, FR-7) — a device-supplied timeline detail (a wait's `wait_detail`, a pause's `pause_by`) reduced to
 * `[A-Za-z0-9=._:() -]` (anything else becomes `_`) and 120 characters, as [sanitizeEventsPrev] does for its header.
 * Null for an absent or blank value.
 */
internal fun sanitizeTimelineDetail(raw: String?): String? =
    raw?.trim()?.take(120)?.replace(Regex("[^A-Za-z0-9=._:() -]"), "_")?.takeIf { it.isNotEmpty() }

internal fun firstName(username: String): String = username.trim().split(' ', '.', '_').firstOrNull { it.isNotBlank() }
    ?.replaceFirstChar { it.uppercase() } ?: username
