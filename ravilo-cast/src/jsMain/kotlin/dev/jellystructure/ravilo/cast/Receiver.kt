package dev.jellystructure.ravilo.cast

import dev.jellystructure.ravilo.receiver.ReceiverStrings
import dev.jellystructure.ravilo.receiver.audioTracksOf
import dev.jellystructure.ravilo.receiver.hms
import dev.jellystructure.ravilo.receiver.nowMs
import dev.jellystructure.ravilo.receiver.subtitleTracksOf
import dev.jellystructure.shared.tv.CAST_LOG_NAMESPACE
import dev.jellystructure.shared.tv.CastSoundRecovery
import dev.jellystructure.shared.tv.SoundForTvMark
import dev.jellystructure.shared.tv.CAST_NAMESPACE
import dev.jellystructure.shared.tv.CastCommand
import dev.jellystructure.shared.tv.CastQaClock
import dev.jellystructure.shared.tv.CastChannelMusic
import dev.jellystructure.shared.tv.CastChannelStep
import dev.jellystructure.shared.tv.castChannelStep
import dev.jellystructure.shared.tv.castCardOf
import dev.jellystructure.shared.tv.castEpisodePoster
import dev.jellystructure.shared.tv.CAST_METADATA_TV_SHOW
import dev.jellystructure.shared.tv.CastDecodeProbe
import dev.jellystructure.shared.tv.CastHeldKind
import dev.jellystructure.shared.tv.CastHeldPosts
import dev.jellystructure.shared.tv.castHeldStopDropped
import dev.jellystructure.shared.tv.CastHeldStep
import dev.jellystructure.shared.tv.CastRecovery
import dev.jellystructure.shared.tv.CastRecoveryStep
import dev.jellystructure.shared.tv.CastQoeCounters
import dev.jellystructure.shared.tv.castShouldAskForLadder
import dev.jellystructure.shared.tv.castUnstartedGiveUp
import dev.jellystructure.shared.tv.castStartFailureStatus
import dev.jellystructure.shared.tv.CastFrozenAction
import dev.jellystructure.shared.tv.castFrozenAction
import dev.jellystructure.shared.tv.castFrozenRecoveryStep
import dev.jellystructure.shared.tv.castFrozenVideoCap
import dev.jellystructure.shared.tv.castDrawsBuffering
import dev.jellystructure.shared.tv.castRecoveryRetryMs
import dev.jellystructure.shared.tv.castRecoveryStep
import dev.jellystructure.shared.tv.castRestreamBelowBps
import dev.jellystructure.shared.tv.castShouldRecover
import dev.jellystructure.shared.tv.QoeStall
import dev.jellystructure.shared.tv.VttCue
import dev.jellystructure.shared.tv.activeCueText
import dev.jellystructure.shared.tv.parseVtt
import dev.jellystructure.shared.tv.QoeStallCause
import dev.jellystructure.shared.tv.CastEpisode
import dev.jellystructure.shared.tv.CastLoadData
import dev.jellystructure.shared.tv.CastReceiverMessage
import dev.jellystructure.shared.tv.CAST_RADIO_COMMANDS
import dev.jellystructure.shared.tv.CastEpisodeQueueRoute
import dev.jellystructure.shared.tv.castEpisodeCommands
import dev.jellystructure.shared.tv.castEpisodeQueueRoute
import dev.jellystructure.shared.tv.CastRadioTune
import dev.jellystructure.shared.tv.asCastRadioApi
import dev.jellystructure.shared.tv.castRadioMayRetune
import dev.jellystructure.shared.tv.castRadioMeta
import dev.jellystructure.shared.tv.castRadioStatus
import dev.jellystructure.shared.tv.CastTrackItem
import dev.jellystructure.shared.tv.CastNext
import dev.jellystructure.shared.tv.castNextIndex
import dev.jellystructure.shared.tv.castResumedLoad
import dev.jellystructure.shared.tv.castTransferState
import dev.jellystructure.shared.tv.castPreviousWaits
import dev.jellystructure.shared.tv.castQueueAttachAll
import dev.jellystructure.shared.tv.castQueueIfFits
import dev.jellystructure.shared.tv.castQueueReply
import dev.jellystructure.shared.tv.TrackLyrics
import dev.jellystructure.shared.tv.ClientCapabilities
import dev.jellystructure.shared.tv.ReceiverAudioPick
import dev.jellystructure.shared.tv.ReceiverSubPick
import dev.jellystructure.shared.tv.receiverAudioPick
import dev.jellystructure.shared.tv.receiverSelectedAudio
import dev.jellystructure.shared.tv.renditionPosition
import dev.jellystructure.shared.tv.receiverSelectedSub
import dev.jellystructure.shared.tv.receiverSubPick
import dev.jellystructure.shared.tv.receiverSubtitles
import dev.jellystructure.shared.tv.nextUpStartMs
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.SkipMode
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.PlaybackQoeReport
import dev.jellystructure.shared.tv.TicketSubtitles
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvApiError
import dev.jellystructure.shared.tv.RECEIVER_PAUSED_BEAT_MS
import dev.jellystructure.shared.tv.ServerNotice
import dev.jellystructure.shared.tv.receiverRemoteDeclaration
import dev.jellystructure.shared.tv.serverNoticeOf
import dev.jellystructure.shared.tv.ReceiverRemoteAction
import dev.jellystructure.shared.tv.ReceiverRemoteState
import dev.jellystructure.shared.tv.RemoteCommand
import dev.jellystructure.shared.tv.RemoteVolume
import dev.jellystructure.shared.tv.VolumeReport
import dev.jellystructure.shared.tv.volumeReportOf
import dev.jellystructure.shared.tv.receiverRemoteAction
import dev.jellystructure.shared.tv.remoteCommandOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.promise
import kotlinx.serialization.json.Json
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLImageElement
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import kotlin.js.Promise

/**
 * R245 (FR-R245-13..17) — the Ravilo Chromecast receiver.
 *
 * It is a Ravilo DEVICE, not a screen: it enrols with the phone's hand-off code (218 FR-218-9), holds
 * its own device token (never a Jellyfin token — jellystructure makes every Jellyfin call for it),
 * negotiates its own StreamTicket through the same `/api/tv/playback/start` a TV uses, reports progress
 * and stop like any device, advances to the next episode and honours Skip Intro by itself
 * (FR-R245-14). The phone mirrors; it does not drive.
 *
 * CAF is reached through `dynamic` — the SDK is a global the page loads before this bundle.
 */
private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true }

private const val TOKEN_KEY = "ravilo.cast.token"
private const val RECEIVER_ID_KEY = "ravilo.cast.receiverId"
private const val PROGRESS_EVERY_MS = 10_000L
/** 286 (FR-286-6) — lyrics on THIS display, remembered beside the receiver id. */
private const val LYRICS_KEY = "ravilo.cast.lyrics"
/** FR-286-5 — how long the transport row stays after a key. */
private const val TRANSPORT_MS = 5_000L
/** R356 (FR-R356-14b) — after another controller's STOP, how long before the app closes (CAF tells the senders first). */
private const val SENDER_STOP_CLOSE_MS = 400L
/** DEB-2660 — what a film is offered again after a station narrowed the commands to pause and volume. */
/** DEB-4792 — how often the receiver looks at the player's time to draw a subtitle cue of its own. */
private const val CUE_TICK_MS = 250L

private val FILM_COMMANDS = listOf("PAUSE", "SEEK", "STREAM_VOLUME", "STREAM_MUTE", "EDIT_TRACKS")
/** R357 (FR-R357-4) — how long the device's volume must hold still before it is reported (a dragged slider is one report). */
private const val VOLUME_SETTLE_MS = 300L
/** R359 (FR-R359-4) — how long the rest of a long queue may take before the songs held are taken as the queue. */
private const val ASSEMBLY_GIVE_UP_MS = 15_000L
/** R359 — at most this many parts (and held edits) are kept; 5 000 songs are ~30 parts. */
private const val MAX_WAITING_PARTS = 400
/** DEB-4768 — a QA clock hold ends by itself this long after it began, so a forgotten one never leaves a picture stuck. */
private const val QA_HOLD_MAX_MS = 60_000L
/** DEB-8090 (FR-1) — the contentId of the song handed CAF's queue as the item after the current one: `ravilo-next:<place>:<song id>`. */
private const val NEXT_PREFIX = "ravilo-next:"
/** DEB-8090 (FR-7) — how long CAF, holding the armed item, has to take it (its LOAD through the interceptor) before the receiver loads the song itself. */
private const val ADVANCE_WAIT_MS = 1_000L
/** DEB-9449 (FR-13) — how long CAF has, after the receiver ended the song itself, to enter the armed item before the receiver gives up. */
private const val JUMP_END_WAIT_MS = 1_000L
private const val JUMP_RETRY_MS = 350L   // DEB-9422 — how long the receiver's own jump may take to reach its interceptor before the other request goes
/** DEB-8090 — how long after an in-session change the old song's own MEDIA_FINISHED is still the old song's. */
private const val ADVANCE_FINISH_MS = 3_000L
/** DEB-9130 — how long a jump waits for CAF to enter the item just armed (its insert lands a few tens of ms later), and how often it looks. */
private const val ARM_FIND_MS = 500L
private const val ARM_POLL_MS = 25L
/** DEB-9130 — an arm taken back before its insert had landed is swept from CAF's queue this long after. */
private const val ARM_SWEEP_MS = 200L
/** R359 (FR-R359-4) — what waits while a queue is still arriving: everything that names a place in it, or reorders it. */
private val DEFERRED_WHILE_ARRIVING = setOf("play_at", "queue_move", "queue_remove", "queue_add", "queue_play_next", "shuffle")

private class Receiver {
    private val cast: dynamic = js("window.cast")
    private val context: dynamic = cast.framework.CastReceiverContext.getInstance()
    private val playerManager: dynamic = context.getPlayerManager()
    /** DEB-8494 (FR-4) — the sync channel for a film's sound on this speaker; inert unless a LOAD armed it (see [interceptSoundForTv]). */
    private val sync = ReceiverSync(context, playerManager) { line -> note(line) }

    private var serverUrl: String = ""
    private var token: String? = localStorage.getItem(TOKEN_KEY)
    private var receiverId: String? = localStorage.getItem(RECEIVER_ID_KEY)
    private var api: TvApiClient? = null
    private var config: RaviloConfig? = null

    private var current: CastLoadData? = null
    private var ticket: StreamTicket? = null
    /** The server holds a playback session for [current]: true from a negotiated ticket until its stop is sent. */
    private var sessionOpen = false
    /** A LOAD is being prepared (enrolment, the ticket): the player has not been handed the new item yet. */
    private var loading = 0

    // ── 308 (FR-308-5): the receiver's own QoE — rebuffers, the variant playing and its switches ──
    private var qoeItem: String? = null
    private var qoeDirect = false
    private var qoePlayed = false
    private var qoeEverPlayed = false
    private var qoeSeeking = false
    // DEB-4768 (DEB-2205 FR-5, 2026-11-16 amendment) — the QA clock hold: armed by a film LOAD that asks, held by `qa_hold`.
    private var qaArmed = false
    private var qaHeld = false
    private var qaHeldAt = 0L
    private var qaPreviousRate = 1.0
    private var qaSender: String? = null
    private var qaElement: dynamic = null
    private var qaLoadListener: dynamic = null
    private val qoeCounts = CastQoeCounters()
    private var qoeRebufferFrom = -1L
    private var qoeRebufferByWatch = false  // DEB-5928 — the wait was opened by the frozen watch, not by CAF's BUFFERING
    private var qoeFrozenFrom = -1L
    private var qoeFrozenPosition = 0L
    private var qoeFrozenAhead = 0L
    private var qoeFrozenRung: Pair<Int?, Long?> = null to null
    private var frozenLastPosition = 0L
    private var frozenLastMoveAt = 0L
    private var frozenMasterRungs = emptyList<Long>()
    private var frozenCapVideo: Int? = null
    private var qoeVariantBps: Long? = null
    private var qoeLoadAt = 0L                       // 309a0 — when this item's load began
    private var qoeFirstFrameMs: Long? = null
    private var rungsUnreadSaidFor: String? = null   // DEB-4541 (FR-9) — the item whose unread master was said once
    private var qoeSegments = 0                       // 309 (FR-309-13) — segment fetches since the load
    private var qoeStartFailureStatus: Int? = null
    /** DEB-5929 (FR-6) — failed starts whose report or stop is still being sent again. */
    private val heldStarts = mutableMapOf<CastHeldPosts, String>()   // the held posts of a failed start, and the item they are about
    private var qoeStalledBps: Long? = null
    private var ladderAskedFor: String? = null
    private var qoeRebufferPosition = 0L
    private var qoeRebufferAhead = 0L
    private var qoeRebufferRung: Pair<Int?, Long?> = null to null
    // R285 (FR-R285-4) — a track change that needs a new stream: set by onCommand, consumed by the
    // very next LOAD the receiver issues to itself. (burn-in index or -1, audio index, then-show text position)
    private var pendingRestream: Triple<Int, Int?, Int>? = null
    // DEB-3105 (DEB-3093 FR-9, FR-6) — a stream that failed mid-play is asked for again before the error screen: the ticket the
    // receiver already fetched and warmed (consumed by the LOAD it issues to itself), the item our encoder / Jellyfin were asked
    // for, the job doing it, and the recovery entry waiting for the new stream's first picture (FR-8).
    private var recoveredTicket: StreamTicket? = null
    private var oursAskedAgainFor: String? = null
    private var jellyfinAskedFor: String? = null
    private var recoverJob: Job? = null
    // DEB-4692 (DEB-2205 FR-6) — this item's own subtitle paths (absolute), what CAF is handed for each of them (absolute URL →
    // the empty file's `blob:`, DEB-4994), and the item they belong to.
    private var ownSubtitleUrls: Set<String> = emptySet()
    private val subtitleCopies = mutableMapOf<String, String>()
    private var subtitleCopiesItem: String? = null
    // DEB-4994 (FR-R285-4) — the receiver draws every text subtitle itself: absolute URL → parsed cues, the fetches in
    // flight, the ones that ended without a file, the one empty file every CAF Track points at, and the drawing loop.
    private val subtitleCues = mutableMapOf<String, List<VttCue>>()
    private val subtitleLoading = mutableMapOf<String, Job>()
    private val subtitleGaveUp = mutableSetOf<String>()
    private var emptySubtitleUrl: String? = null
    private var cueJob: Job? = null
    /** DEB-4994 (FR-R285-4 b′) — the text position the receiver draws (-1 = none), and the last one it read from CAF's report. */
    private var textPosition = -1
    private var cafLastRead = -1
    private var recoveryFrom = -1L
    private var recoveryReason = ""
    private var recoveryRung: Pair<Int?, Long?> = null to null
    private var bufferingDrawJob: Job? = null
    private var notOursFor: String? = null
    private var recoveryAfterFirstFrameMs = 0L
    // R291 (FR-R291-4) — the audio rendition made active in place on this stream, as a position in the ticket's
    // audio list; -1 until one is (and after every load), when the stream's own carried track is what plays.
    // An in-place switch leaves the ticket's `audio_stream_index` on the muxed track, so this is the only record.
    private var activeRendition = -1
    private var lastProgressAt = 0L
    private var positionMs = 0L
    private var durationMs = 0L
    private var paused = false
    // DEB-2312 — a song CAF holds in BUFFERING while it plays: where the media time stood when BUFFERING began, the load
    // counter that tells one load of a song from the next, the key a play() was last pressed for, whether the load was direct.
    private var bufferingFromMs: Long? = null
    private var loadSeq = 0
    private var healedKey: String? = null
    private var loadDirect = false
    // DEB-2456 (FR-R330-7a) — a song's place on our own channel: where the load started, the load last reported for, and when
    // the last status of any kind went (CAF's media channel can go quiet after the receiver's own load of the next song).
    private var loadStartMs = 0L
    private var positionReportedKey: String? = null
    private var lastStatusAtMs = 0L
    private var nextUpJob: Job? = null
    /** R384 (FR-R384-3) — the countdown's seconds left while it runs (said in every status too). */
    private var nextUpLeft: Int? = null
    /** R384 (FR-R384-3) — the film played to its end while the countdown runs on over the finished picture. */
    private var finishedUnderNextUp = false
    /** R384 (FR-R384-3) — the item whose countdown a sender cancelled (*Watch credits*): it is not put up again, and
     *  the item's end is an end. Without it the next time update put the card straight back. */
    private var nextUpCancelledFor: String? = null
    // DEB-5843 (FR-1, FR-6) — "Are you still watching?": the shared rule on this TV-class receiver's clock, whether the ask is up
    // and the 30-minute close. A sender's LOAD (it carries a code) is a hand-start and so is input; the receiver's own loads are not.
    /** DEB-8758 — until this time a PAUSE reaching the interceptor is the receiver's own [pauseOwn], not a person's input. */
    private var ownPauseUntilMs = 0L
    private fun pauseOwn() { ownPauseUntilMs = nowMs() + 2_000; runCatching { playerManager.pause() } }
    /** DEB-9449 (FR-13) — until this time a SEEK reaching the interceptor is the receiver's own [endSongOwn], not a person's input. */
    private var ownSeekUntilMs = 0L
    private val stillWatching = dev.jellystructure.shared.tv.StillWatching(tvClass = true, startMs = nowMs())
    private var stillAsk = false
    private var stillAskJob: Job? = null
    private var busySinceMs: Long? = null
    private var introSkipped = false
    private var subSize = "M"

    // ── R354 — the Jellyfin dashboard (through 299's bridge) reaches the receiver on its own events socket ──
    /** Which server and token the events socket should be open for; null = closed (nothing loaded, or not enrolled). */
    private val eventsKey = MutableStateFlow<String?>(null)
    /** The device's own volume as a remote command moves it; synced from CAF before each command. */
    private val remoteVolume = RemoteVolume()
    private var pausedBeat: Job? = null
    /** R357 (FR-R357-4) — the volume the last at-once report said, so CAF's own event after a command is not a second one. */
    private var volumeSent: VolumeReport? = null
    private var volumeJob: Job? = null

    // ── 286 — music: the receiver owns the queue (FR-286-4) ──
    /** Null until the first LOAD asked; true on an audio-only device (FR-286-3), where no screen is ever built. */
    private var headless: Boolean? = null
    private val music: Boolean get() = current?.tracks?.isNotEmpty() == true

    // ── DEB-2660 (DEB-2628 FR-11) — a radio station on a speaker: the receiver tunes it itself and plays it as a live item ──
    /** The station playing, or null. A station is not [music] (it has no queue) and not a film (it has no session). */
    private val radio: dev.jellystructure.shared.tv.CastRadioItem? get() = current?.radio
    private val radioTune = CastRadioTune(GlobalScope, { api?.asCastRadioApi() }, { audioCapabilities() }, { serverUrl })
    /** When a finished station was tuned again (the upstream dropped a paused listener): three in a minute, then it has failed. */
    private val radioRetunes = mutableListOf<Long>()
    /** A station narrowed the commands this device offers (pause and volume): a film after it gets its own back. */
    private var commandsNarrowed = false
    private var lyricsOn = localStorage.getItem(LYRICS_KEY) == "1"
    private var lyrics: TrackLyrics? = null
    private var lyricsJob: Job? = null
    private var transportJob: Job? = null
    /** The order the phone sent, kept so Shuffle → off restores it. */
    private var unshuffled: List<CastTrackItem> = emptyList()

    // ── R356 (FR-R356-8) — the queue goes to the senders only when it changed ──
    /** Raised whenever the queue's songs or their order change (seen by [queueFingerprint] at each status). */
    private var queueRev = 0
    private var lastReportedIndex = -1
    private var queueFingerprint: Int? = null
    /** The revision last sent in full; -1 = never. */
    private var sentRev = -1
    /** A sender connected, or asked (`status` / `get_queue`): the next status carries the full queue. */
    private var fullDue = true
    /** FR-R356-11 — the size of the first status without the queue after a full one is noted once. */
    private var slimNoted = false

    // ── DEB-8090 — a song change inside one CAF media session ──
    /** The song (its place and id) handed CAF's queue as the item after the current one; null = none. */
    private var armedIndex: Int? = null
    private var armedNext: String? = null
    private var armedItemId: Int? = null
    /** DEB-9231 — the id of CAF's current item when the song was armed: CAF's current item reading another id with the armed contentId means it already entered it. */
    private var armedFromItemId: Int? = null
    /** A song the receiver asked CAF's queue to jump to (next, previous, a pick); its LOAD has not come through yet. */
    private var pendingJump: Int? = null
    private var jumpSeen = false            // DEB-9422 — the receiver's own local jump request reached its interceptor
    private var localNextSent = false       // DEB-9422 — the jump went out as a local QUEUE_NEXT
    /** CAF did not take an in-session change (or has no queue): every change of this cast is a new load, as before. */
    private var inSessionOff = false
    private var advanceWatch: Job? = null
    /** DEB-8090 (FR-7) — [loadSeq] of the song whose arm CAF's queue did not take: the next song (a new load) tries again. */
    private var armRefusedSeq = -1
    /** DEB-9371 — [loadSeq] of the load whose song card ([checkSongCard]) was last read. */
    private var cardCheckedSeq = -1
    /** DEB-8090 (FR-8) — the `mediaSessionId` of the last MEDIA_STATUS CAF raised, and the one an in-session or new-load change left behind. */
    private var lastMediaSession: dynamic = undefined
    private var sessionBeforeChange: dynamic = undefined
    private var sessionCheckPending = false
    /** When the last in-session change went through [advanceInSession]; the old song's MEDIA_FINISHED follows it. */
    private var advanceAtMs = 0L
    private var advanceTaken = false
    /** The song's MEDIA_FINISHED came while the next was armed, before CAF's move to it: that finish is spent. */
    private var finishSpent = false
    /** When the receiver took the road of a new load after an in-session one failed (the error that follows is not the song's). */
    private var fallbackAtMs = 0L

    // ── R359 (FR-R359-3/4) — a long queue arrives in parts ──
    /** `queue_part`s not joined yet: one that came before its LOAD, or one that came before the part next to it. */
    private val waitingParts = mutableListOf<CastCommand>()
    /** Queue edits (and shuffle, play-at) sent while the queue was still arriving: their places are the whole queue's. */
    private val deferred = mutableListOf<String>()
    /** +1: a next waits for the song after the run; -1: a previous waits for the one before it; 0: nothing waits. */
    private var waitingStep = 0
    private var waitingByViewer = true
    private var assemblyJob: Job? = null

    // ── screens ──
    /** FR-286-3 — on a headless device the body is empty, so every element lookup lands on this detached one. */
    private val nowhere: HTMLElement = document.createElement("div") as HTMLElement
    private fun el(id: String) = document.getElementById(id) as? HTMLElement ?: nowhere
    private fun show(vararg on: String) {
        for (id in listOf("idle", "loading", "buffering", "noserver", "busy", "nowplaying")) el(id).classList.toggle("on", id in on)
        if ("nowplaying" !in on) { el("np-ly").classList.remove("on"); el("np-tr").classList.remove("on") }
    }
    private fun idle() {
        // R354 (FR-R354-7) — back at the idle view: the events socket closes (`1000 idle`), the paused heartbeat stops.
        pausedBeat?.cancel(); pausedBeat = null
        radioTune.stopInBackground()   // DEB-2660 (FR-11) — an idle receiver holds no tune
        syncEvents()
        el("idle-sentence").textContent = ReceiverStrings.t("cast.ready")
        el("nextup").classList.remove("on"); el("overlay").classList.remove("on")
        show("idle")
        probeWhenIdle()
    }

    /**
     * 309 (FR-309-3) — the receiver measures its own path like any other player, at the idle view (never during a
     * start, where 4 MB would compete with the film): the server answers 204 when this receiver was measured within
     * 24 h, so this costs nothing most of the time. Its result is the next cast's start rung.
     */
    private fun probeWhenIdle() {
        if (music || isHeadless()) return
        val a = api ?: return
        GlobalScope.launch { a.probe()?.let { note("309 probe: ${it / 1000} kb/s") } }
    }

    /** FR-286-3 — `display_supported` from CAF, asked once the context has started; false ⇒ the DOM is emptied. */
    private fun isHeadless(): Boolean {
        headless?.let { return it }
        val h = runCatching { (context.getDeviceCapabilities()?.display_supported as? Boolean) == false }.getOrDefault(false)
        headless = h
        // Our own screens go; the framework's player element stays. Emptying the whole body took `<cast-media-player>`
        // with it, and on a speaker (2026-09-30, read through the log channel) every load after the first then failed
        // with 905, and every converted song with Shaka's "Cannot read property 'insertRule' of null" (289 FR-289-5).
        if (h) runCatching {
            val own = document.querySelectorAll("body > section, body > div")
            for (i in 0 until own.length) own.item(i)?.let { it.parentNode?.removeChild(it) }
        }
        return h
    }

    fun start() {
        el("idle-sentence").textContent = ReceiverStrings.t("cast.ready")
        val messages = cast.framework.messages
        // FR-R245-13 — the LOAD interceptor: enrol if needed, negotiate our own ticket, then hand CAF the
        // real media. The phone never hands us a media URL.
        playerManager.setMessageInterceptor(messages.MessageType.LOAD) { request: dynamic ->
            GlobalScope.promise { loading++; try { intercept(request) } finally { loading-- } }
        }
        val et = cast.framework.events.EventType
        // 312/313 (2026-10-09) — an update with no media time (CAF sends one once the player stops) no longer reads as 0.
        playerManager.addEventListener(et.TIME_UPDATE) { ev: dynamic -> onTime((ev.currentMediaTime as Double?)?.times(1000)) }
        // DEB-4637 — TIME_UPDATE can stop entirely with a frozen picture; use a separate wall-clock watch.
        GlobalScope.launch { while (true) { delay(1_000L); runCatching { qaTick() }
            .onFailure { console.warn("ravilo-cast: qa hold: ${it.message}") }
            runCatching { watchFrozenPicture() }
            .onFailure { console.warn("ravilo-cast: frozen watch: ${it.message}") } } }
        // R245 amendment (2026-09-18) — there is no `PLAYER_STATE_CHANGED` in CAF's EventType (checked
        // against the live framework): the constant was `undefined`, `addEventListener(undefined)`
        // throws, and the whole receiver died in start() before `context.start()` — so a TV that had
        // accepted the launch showed nothing. The three state events CAF does define:
        for (type in listOf(et.PLAYING, et.PAUSE, et.BUFFERING)) {
            playerManager.addEventListener(type) { _: dynamic -> onPlayerState() }
        }
        // 308 (FR-308-5) — variant switches, and a seek's own buffering not counted as a stall. Each registered on its
        // own, like every event this framework build may not have.
        runCatching { playerManager.addEventListener(et.BITRATE_CHANGED) { ev: dynamic -> onBitrate((ev.totalBitrate as? Number)?.toDouble()) } }
        runCatching { playerManager.addEventListener(et.SEEKING) { _: dynamic -> qoeSeeking = true; qaEnd("seek") } }
        // DEB-8090 (FR-8) — the media session CAF reports, so a change can say whether it kept it.
        runCatching { playerManager.addEventListener(et.MEDIA_STATUS) { ev: dynamic -> val sid = ev.mediaStatus?.mediaSessionId; if (sid != null) lastMediaSession = sid; checkSongCard() } }
        playerManager.addEventListener(et.MEDIA_FINISHED) { ev: dynamic -> note("finished ${ev.endedReason} loading=$loading state=${playerManager.getPlayerState()}"); onFinished(ev.endedReason as String?) }
        // R297 (FR-R297-3) — record why a stream failed, so the next failure is read through DevTools, not guessed.
        playerManager.addEventListener(et.ERROR) { ev: dynamic ->
            console.error("ravilo-cast: media error", ev.detailedErrorCode, ev.reason, ev.error)
            note("error code=${ev.detailedErrorCode} reason=${ev.reason} loading=$loading state=${playerManager.getPlayerState()} ${runCatching { JSON.stringify(ev.error) as String? }.getOrNull()?.take(300) ?: ""}")
            // R299 (FR-R299-1) — a load that never reached a media session gets no MEDIA_FINISHED; CAF
            // reports it here with the player still IDLE. Say so once; a mid-play error is followed by
            // MEDIA_FINISHED(ERROR), which onFinished turns into the same message.
            // 289 — not while a LOAD is being prepared: whatever failed then is the item before, and `current` is the new one.
            // DEB-3105 (FR-9) — a stream that had played is asked for again first ([recover]); the rest end as before.
            // DEB-8090 — CAF moved to the item the receiver armed and played it as it stood (no LOAD came through): the road of
            // a new load takes the song, and the rest of this cast takes it too.
            if (loading == 0 && advanceWatch?.isActive == true && music) { inSessionFailed("the queue's next item failed to load"); return@addEventListener }
            if (loading == 0 && (playerManager.getPlayerState() as String) == "IDLE" && current != null) {
                if (castShouldRecover(music, radio != null, false, qoePlayed, true) && recover()) return@addEventListener
                // Shaka BAD_HTTP_STATUS (1001) carries the response status in data[1].
                val shaka: dynamic = ev.error
                val status = if (shaka != null && (shaka.code as? Number)?.toInt() == 1001 && shaka.data != null)
                    (shaka.data[1] as? Number)?.toInt() else null
                qoeStartFailureStatus = castStartFailureStatus(qoeEverPlayed, status)
                stopSession(); failed()
            }
        }
        // Owner, 2026-10-05: no overlay of our own on a seek or a pause — the framework's player shows its own (title,
        // progress, time), and the two were drawn on top of each other. The music screen keeps its transport.
        context.addCustomMessageListener(CAST_NAMESPACE) { ev: dynamic -> onCommand(JSON.stringify(ev.data) as String, ev.senderId as? String) }
        // 289 — registered so that the receiver may speak on it; nothing is ever said to it.
        runCatching { context.addCustomMessageListener(CAST_LOG_NAMESPACE) { _: dynamic -> } }
        context.addEventListener(cast.framework.system.EventType.SHUTDOWN) { _: dynamic -> stopSession() }
        // R357 (FR-R357-4) — the device's volume moved (a sender's slider, the TV's own remote, a dashboard command):
        // one progress report at once. Registered on its own, like every event this framework build may not have.
        runCatching {
            val changed: dynamic = cast.framework.system.EventType.SYSTEM_VOLUME_CHANGED
            if (changed != null) context.addEventListener(changed) { ev: dynamic ->
                val d: dynamic = ev?.data
                reportVolumeNow(volumeReportOf(d?.level as? Double, d?.muted as? Boolean) ?: systemVolume())
            }
        }.onFailure { console.warn("ravilo-cast: no SYSTEM_VOLUME_CHANGED on this framework (${it.message})") }
        // R356 (FR-R356-8/10) — a sender that connects (a phone that resumes, the Mac, an installed app older than R356)
        // gets the whole queue in the next status; the ones without it are only for senders that hold it already.
        runCatching {
            context.addEventListener(cast.framework.system.EventType.SENDER_CONNECTED) { _: dynamic ->
                fullDue = true
                if (current != null) sendStatus()
            }
        }.onFailure { console.warn("ravilo-cast: no SENDER_CONNECTED on this framework (${it.message})") }
        // DEB-4994 (FR-R285-4 b′) — a sender's pick (the phone's or the Mac's EDIT_TRACKS_INFO) sets the position the receiver
        // draws, then goes to CAF unchanged so the senders' status and the platform caption list stay as they are. A request
        // with no activeTrackIds (a style or language-only edit) leaves the position alone. Registered on its own and may fail,
        // like the QUEUE ones below: a framework build that refuses it costs this path, never the receiver.
        runCatching { playerManager.setMessageInterceptor(messages.MessageType.EDIT_TRACKS_INFO) { request: dynamic ->
            runCatching {
                val ids = request.activeTrackIds
                val count = receiverSubtitles(ticket).count { it.deliveryMethod != "encode" }
                TicketSubtitles.editedPosition(if (ids == null) null else idList(ids), count)?.let { setTextPosition(it) }
            }
            request
        } }.onFailure { console.warn("ravilo-cast: no interceptor for EDIT_TRACKS_INFO on this framework (${it.message})") }
        // 286 (dev review 4) — Google's own next/previous (the Home app, the Assistant, a display's remote) arrive
        // as queue messages; on a music LOAD they land on OUR list, never on CAF's (which holds one item).
        //
        // 2026-09-30 — each one is registered on its own and may fail: the live framework (CAF 3.0.0156) refuses an
        // interceptor for QUEUE_NEXT ("Unknown message type - QUEUE_NEXT") by throwing, which ended start() before
        // `context.start()`. The receiver's page showed its idle screen, the device never saw the app reach RUNNING,
        // aborted it after 60 s, and EVERY cast — films included — failed from the day 286 was deployed. The same
        // shape as R245's amendment above (`PLAYER_STATE_CHANGED`): a constant or a call this framework build does not
        // take must cost that one feature, never the receiver. QUEUE_UPDATE carries next/previous (`jump`) from every
        // sender SDK and is accepted.
        for (type in listOf(messages.MessageType.QUEUE_UPDATE, messages.MessageType.QUEUE_NEXT, messages.MessageType.QUEUE_PREV)) {
            if (type == null) continue
            runCatching { playerManager.setMessageInterceptor(type) { request: dynamic ->
                if (!music) {
                    // DEB-8622 (FR-7) — Google's ⏭/⏮ on an episode are the Ravilo remote's next and previous: the same loadEpisode,
                    // which ends a countdown or an ask. A person sent it (DEB-5843 FR-2). With no entry that way CAF has it as before.
                    val d = current
                    val jump = (request.jump as? Int) ?: (request.jump as? Double)?.toInt()
                    val route = if (d == null || radio != null || sync.armed) CastEpisodeQueueRoute.PassThrough else castEpisodeQueueRoute(
                        request.type as? String, jump,
                        hasNext = d.episodes.getOrNull(d.currentIndex + 1) != null, hasPrevious = d.currentIndex > 0 && d.episodes.getOrNull(d.currentIndex - 1) != null,
                    )
                    when (route) {
                        CastEpisodeQueueRoute.PassThrough -> request
                        CastEpisodeQueueRoute.Next -> { stillWatching.onInput(nowMs()); loadEpisode(+1); replyStatus(request); null }
                        CastEpisodeQueueRoute.Previous -> { stillWatching.onInput(nowMs()); loadEpisode(-1); replyStatus(request); null }
                    }
                }
                // DEB-8090 — the receiver's own jump to the song it armed (QUEUE_UPDATE with the item's id) is CAF's to carry out.
                else if (pendingJump != null && request.type == "QUEUE_UPDATE" && request.currentItemId != null) { jumpSeen = true; note("next: the jump to item ${request.currentItemId} reached the interceptor"); request }
                // DEB-9422 (FR-12) — the receiver's own local QUEUE_NEXT for the item armed right after CAF's current one: the same.
                else if (pendingJump != null && request.type == "QUEUE_NEXT" && localNextSent) { jumpSeen = true; note("next: the jump to item ${armedItemId ?: "?"} reached the interceptor (QUEUE_NEXT)"); request }
                // DEB-9351 (FR-10) — a sender's Next for the song already armed is CAF's own move, as at a natural end; CAF answers the sender.
                else if (senderNextToArmed(request)) request
                else {
                    val jump = (request.jump as? Int) ?: (request.jump as? Double)?.toInt()
                    when {
                        request.type == "QUEUE_PREV" || (request.type == "QUEUE_UPDATE" && jump != null && jump < 0) -> musicPrevious()
                        request.type == "QUEUE_NEXT" || (request.type == "QUEUE_UPDATE" && jump != null && jump > 0) -> musicNext(byViewer = true)
                        request.type == "QUEUE_UPDATE" && request.repeatMode != null -> setRepeat(when (request.repeatMode as String) { "REPEAT_ALL", "REPEAT_ALL_AND_SHUFFLE" -> "all"; "REPEAT_SINGLE" -> "one"; else -> "off" })
                        request.type == "QUEUE_UPDATE" && request.shuffle != null -> setShuffle(request.shuffle as Boolean)
                        request.type == "QUEUE_UPDATE" && request.currentItemId != null -> Unit
                    }
                    replyStatus(request)
                    null
                }
            } }.onFailure { console.warn("ravilo-cast: no interceptor for $type on this framework (${it.message})") }
        }
        // DEB-8090 (FR-3) — CAF may PRELOAD the item after the current one before the song ends. The armed item is a placeholder
        // (its song is asked for at the change, so the server never sees two songs at once): a preload of it is refused.
        runCatching {
            val types: dynamic = messages.MessageType
            val preload: dynamic = types["PRELOAD"]
            if (preload != null) playerManager.setMessageInterceptor(preload) { request: dynamic ->
                val cid = request.media?.contentId as? String
                if (cid != null && cid.startsWith(NEXT_PREFIX)) { note("next: the preload of the armed song was refused"); null } else request
            }
        }.onFailure { console.warn("ravilo-cast: no interceptor for PRELOAD on this framework (${it.message})") }
        // DEB-5843 (FR-2, FR-6) — a PLAY, PAUSE or SEEK the framework hands the receiver (the TV's own remote reaches it this
        // way over HDMI-CEC) is input; a PLAY while the ask is up is *continue*. Each registered on its own, like the others.
        for (name in listOf("PLAY", "PAUSE", "SEEK")) {
            runCatching {
                val types: dynamic = messages.MessageType
                val type: dynamic = types[name]
                if (type != null) playerManager.setMessageInterceptor(type) { request: dynamic ->
                    // DEB-8758 (DEB-5843 FR-6, FR-7) — a real CAF hands the receiver's own pause() to this interceptor too; counted as
                    // input it zeroed the count and the clock and the ask never showed. A PAUSE inside the own-pause window is skipped.
                    // DEB-9449 (FR-13) — and the same for the seek the receiver's own jump ends a song with.
                    val own = (name == "PAUSE" && nowMs() <= ownPauseUntilMs) || (name == "SEEK" && nowMs() <= ownSeekUntilMs)
                    if (own) note("input: $name skipped, the receiver's own")
                    else { stillWatching.onInput(nowMs()); note("input: $name counted for still-watching") }
                    if (own) return@setMessageInterceptor request
                    if (name != "PLAY") qaEnd(name.lowercase())   // DEB-4768 — a viewer's pause or seek ends a QA hold
                    if (name == "PLAY" && stillAsk) { loadNext(); null } else request
                }
            }.onFailure { console.warn("ravilo-cast: no interceptor for $name on this framework (${it.message})") }
        }
        // R356 (FR-R356-14b, 2026-10-02) — a STOP from a controller other than Ravilo's own (Play services' Cast card's
        // *Stop cast*, Google Home, the Assistant, a display's own Stop) ends the cast. It used to stop the player only:
        // MEDIA_FINISHED(STOPPED) read as a failure, the app kept running and the phone kept its session, so Play on the
        // phone sent the song back to the speaker. Ravilo's own *Stop casting* stops the app itself and never sends this.
        runCatching {
            val stop: dynamic = messages.MessageType.STOP
            if (stop != null) playerManager.setMessageInterceptor(stop) { request: dynamic -> onSenderStop(); request }
        }.onFailure { console.warn("ravilo-cast: no interceptor for STOP on this framework (${it.message})") }
        // R371 (found on the Pixel 9 Pro, 10:38:33) — a speaker group that shrinks moves the session to another endpoint
        // (Cast's stream transfer, "Endpoint switch"): this instance is asked for its state (SESSION_STATE) and a new one
        // resumes from it (RESUME_SESSION, then a LOAD through [intercept]). Ravilo's queue and place ride in the state's
        // customData; without them the resumed LOAD had no songs, failed, and the receiver went idle and closed on both
        // speakers. Each registered on its own: a framework build without them costs only the transfer.
        runCatching {
            val stateType: dynamic = messages.MessageType.SESSION_STATE
            if (stateType != null) playerManager.setMessageInterceptor(stateType) { sessionState: dynamic ->
                val d = current
                if (d != null) sessionState.customData = JSON.parse(json.encodeToString(CastLoadData.serializer(), castTransferState(d, positionMs)))
                note("session state for a transfer: ${d?.itemId} at $positionMs ms, ${d?.tracks?.size ?: 0} songs")
                sessionState
            }
        }.onFailure { console.warn("ravilo-cast: no interceptor for SESSION_STATE on this framework (${it.message})") }
        runCatching {
            val resumeType: dynamic = messages.MessageType.RESUME_SESSION
            if (resumeType != null) playerManager.setMessageInterceptor(resumeType) { request: dynamic ->
                val load: dynamic = request.sessionState?.loadRequestData
                val handed = runCatching { json.decodeFromString(CastLoadData.serializer(), JSON.stringify(request.sessionState?.customData) as String) }.getOrNull()
                val resumed = castResumedLoad(handed, load?.currentTime as? Double)
                if (resumed != null && load != null) {
                    val custom: dynamic = JSON.parse<dynamic>(json.encodeToString(CastLoadData.serializer(), resumed))
                    load.customData = custom
                    if (load.media != null) load.media.customData = custom
                }
                note("resume after a transfer: ${resumed?.itemId} at ${resumed?.positionMs} ms, ${resumed?.tracks?.size ?: 0} songs")
                request
            }
        }.onFailure { console.warn("ravilo-cast: no interceptor for RESUME_SESSION on this framework (${it.message})") }
        // FR-286-5 — the display's own remote: media keys come as commands (the interceptors above), the D-pad
        // as key events, and a tap on the hub as a click. None of it exists on a speaker (no DOM, no remote).
        document.addEventListener("keydown", { ev -> onKey(ev as KeyboardEvent) })
        document.addEventListener("keyup", { ev -> onKeyUp(ev as KeyboardEvent) })
        document.addEventListener("click", { _ -> if (music) toggle() })
        val opts: dynamic = js("({})")
        opts.disableIdleTimeout = false
        // 309a0 — CAF plays HLS with its own player (MPL) unless told otherwise, and MPL ignores the Shaka settings this
        // receiver hands it (startQoe: buffer goal, ABR targets). Found by the 2026-10-08 review: the 29 s stall with
        // zero step-downs fits MPL, not Shaka. With Shaka, the 308 tuning applies at last.
        opts.useShakaForHls = true
        runCatching { sync.install() }.onFailure { console.warn("ravilo-cast: sync channel: ${it.message}") }
        context.start(opts)
        eventLoop()
    }

    // ── R354 (FR-R354-7): the Jellyfin dashboard's commands ──

    /** Open while something is loaded and the receiver holds a token; recomputed on every status and on idle. */
    private fun syncEvents() {
        val t = token
        eventsKey.value = if (current != null && t != null && api != null) "$serverUrl|$t" else null
    }

    /**
     * The receiver's own `/api/tv/events` (299 FR-299-4): while it is open the server bridges a Jellyfin session under
     * the receiver's own identity, and the dashboard's commands arrive here. Closed (`1000 idle`) at the idle view or
     * when the token changes; reconnects 2 s → 30 s in between, like ravilo-screen's.
     */
    private fun eventLoop() = GlobalScope.launch {
        var backoff = 2_000L
        while (true) {
            val key = eventsKey.first { it != null }
            val a = api
            if (a == null) { delay(1_000L); continue }
            var opened = false
            val how = runCatching {
                a.connectEvents(
                    closeWhen = { eventsKey.first { it != key }; "idle" },
                    onOpen = { opened = true; backoff = 2_000L },
                    onEvent = {},
                    onPlaystateCommand = { env -> remoteCommandOf(env)?.let { onRemote(it) } },
                    onPlayerCommand = { env -> remoteCommandOf(env)?.let { onRemote(it) } },
                    // R354 (FR-R354-9e) — a screen takes the dashboard's messages; a speaker declares none and ignores one.
                    onServerMessage = { env -> if (!isHeadless()) serverNoticeOf(env)?.let { showNotice(it) } },
                    remote = receiverRemoteDeclaration(isHeadless()),
                    // R369 (dev review item 2) — this receiver obeys `session_command`; it never asks for the lists.
                    features = dev.jellystructure.shared.tv.EVENTS_FEATURE_SESSION_CONTROL,
                    onSessionCommand = { text -> onSessionCommand(text) },
                )
            }.getOrElse { "err:" + (it::class.simpleName ?: "Throwable") }
            note("events closed: $how")
            if (eventsKey.value != key) continue   // asked to close, or the token changed: no wait
            delay(backoff)
            if (!opened) backoff = (backoff * 2).coerceAtMost(30_000L)
        }
    }

    private var noticeJob: Job? = null

    /** R354 (FR-R354-9e) — a dashboard message over whatever the screen shows, for its time; a newer one replaces it. */
    private fun showNotice(n: ServerNotice) {
        el("msg-h").textContent = n.header ?: ""
        el("msg-t").textContent = n.text
        el("msg").classList.add("on")
        note("message (${n.text.length} chars) for ${n.durationMs} ms")
        noticeJob?.cancel()
        noticeJob = GlobalScope.launch { delay(n.durationMs); el("msg").classList.remove("on") }
    }

    /**
     * R369 (dev review items 3 and 4c) — a command for this receiver's session, from any app through the server. One
     * meant for a queue that has moved on is dropped and the receiver reports where it is; the rest go through the
     * very handlers the senders' own commands use ([onCommand]) or the dashboard's ([onRemote]).
     */
    private fun onSessionCommand(text: String) {
        val env = runCatching { json.decodeFromString(dev.jellystructure.shared.tv.SessionCommandEnvelope.serializer(), text) }.getOrNull() ?: return
        val d = current
        val index = d?.let { it.queueStart + it.currentIndex }
        if (dev.jellystructure.shared.tv.sessionCommandIsStale(env, d?.itemId, index?.takeIf { music }, queueRev.takeIf { music })) {
            note("session ${env.command.op} dropped: stale"); sendStatus(); reportQueueNow(); return
        }
        val cast = dev.jellystructure.shared.tv.castCommandForSession(env.command, music)
        if (cast != null) { onCommand(json.encodeToString(CastCommand.serializer(), cast)); return }
        dev.jellystructure.shared.tv.sessionRemoteCommand(env.command)?.let { onRemote(it) }
    }

    private var reportedQueueRev = -1

    /** R369 (dev review item 5) — the queue to the server on change only (ids), so every remote can show it. */
    private fun reportQueueNow() {
        val d = current ?: return
        val a = api ?: return
        if (!music || assembling) return
        reportedQueueRev = queueRev
        val report = dev.jellystructure.shared.tv.SessionQueueReport(
            itemId = d.itemId, queue = d.tracks.map { it.id }, queueRev = queueRev, queueIndex = d.queueStart + d.currentIndex,
            shuffle = d.shuffle, repeat = d.repeat,
        )
        GlobalScope.launch { runCatching { a.reportSessionQueue(report) } }
    }

    /** One dashboard command, carried out as the receiver's own controls would, then a fresh status for the senders. */
    private fun onRemote(cmd: RemoteCommand) {
        val d = current
        val st = ReceiverRemoteState(
            loaded = d != null, music = music, playing = (playerManager.getPlayerState() as? String) == "PLAYING",
            positionMs = positionMs, durationMs = durationMs,
            hasNextEpisode = !music && nextEpisode() != null, hasPreviousEpisode = !music && d != null && d.episodes.getOrNull(d.currentIndex - 1) != null,
        )
        runCatching {
            val sv: dynamic = context.getSystemVolume()
            remoteVolume.sync((sv?.level as? Double)?.toFloat(), sv?.muted as? Boolean)
        }
        val action = receiverRemoteAction(cmd, st, remoteVolume)
        note("remote $cmd -> $action")
        when (action) {
            ReceiverRemoteAction.Nothing -> return
            ReceiverRemoteAction.Play -> { playerManager.play(); if (music) showTransport() }
            ReceiverRemoteAction.Pause -> { playerManager.pause(); if (music) showTransport() }
            ReceiverRemoteAction.Stop -> if (music) musicEnded() else stopFilm()
            is ReceiverRemoteAction.Seek -> if (radio == null) { playerManager.seek(action.positionMs / 1000.0); if (music) showTransport() }   // a station cannot seek
            ReceiverRemoteAction.MusicNext -> { showTransport(); musicNext(byViewer = true) }
            ReceiverRemoteAction.MusicPrevious -> { showTransport(); musicPrevious() }
            ReceiverRemoteAction.EpisodeNext -> loadNext()
            ReceiverRemoteAction.EpisodePrevious -> loadEpisode(-1)
            is ReceiverRemoteAction.Volume -> {
                runCatching {
                    context.setSystemVolumeLevel(action.level.toDouble())
                    context.setSystemVolumeMuted(action.muted)
                }
                reportVolumeNow(remoteVolume.report())   // R357 (FR-R357-4) — what the command set, at once
            }
        }
        sendStatus()
    }

    /**
     * R357 (FR-R357-3) — the device's own volume (CAF's system volume: level × 100 and muted), the one its senders'
     * sliders show and R354's commands move; every progress report says it. Null when CAF does not say (FR-R357-5).
     */
    private fun systemVolume(): VolumeReport? = runCatching {
        val sv: dynamic = context.getSystemVolume()
        volumeReportOf(sv?.level as? Double, sv?.muted as? Boolean)
    }.getOrNull()

    /**
     * R357 (FR-R357-4) — one progress report with [v] once the volume has held still, while an item is loaded; never the
     * same volume twice in a row.
     */
    private fun reportVolumeNow(v: VolumeReport?) {
        if (current == null || v == null) return
        volumeJob?.cancel()
        volumeJob = GlobalScope.launch {
            delay(VOLUME_SETTLE_MS)
            val d = current ?: return@launch
            if (v == volumeSent) return@launch
            volumeSent = v
            runCatching { api?.reportProgress(d.itemId, positionMs, paused, v) }
        }
    }

    /**
     * R356 (FR-R356-14b) — another controller's STOP: the server hears where it stopped, the item is forgotten (so CAF's
     * MEDIA_FINISHED(STOPPED) that follows is neither a failure nor a next song) and the app closes a moment later, once
     * CAF has told the senders the media stopped. Every sender's session ends; the phone takes the song back, paused.
     */
    private fun onSenderStop() {
        val d = current
        qaEnd("stop")
        note("stop from a sender (${d?.itemId}): the cast ends")
        endNextUp()
        stopSession()
        current = null
        pausedBeat?.cancel(); pausedBeat = null
        GlobalScope.launch {
            delay(SENDER_STOP_CLOSE_MS)
            runCatching { context.stop() }.onFailure { idle() }
        }
    }

    /** A film stopped from the dashboard: the idle view, and *ended* to the senders — never *failed*. */
    private fun stopFilm() {
        val d = current ?: return
        endNextUp()
        stopSession()
        current = null   // before the player's stop, so its MEDIA_FINISHED finds nothing to call a failure
        runCatching { playerManager.stop() }
        send(CastReceiverMessage(type = "ended", itemId = d.itemId, title = d.title, kicker = d.kicker, artUrl = d.artUrl, hasNext = false, receiverId = receiverId))
        idle()
    }

    /** R354 (FR-R354-7) — a paused receiver says so every 30 s, so the server's 90 s watchdog keeps its session. */
    private fun beatWhilePaused() {
        pausedBeat?.cancel()
        pausedBeat = GlobalScope.launch {
            while (true) {
                delay(RECEIVER_PAUSED_BEAT_MS)
                val d = current ?: break
                if (!paused) break
                runCatching { api?.reportProgress(d.itemId, positionMs, true, systemVolume()) }
            }
        }
    }

    private fun apiFor(base: String): TvApiClient {
        val a = api
        if (a != null && serverUrl == base) return a
        serverUrl = base.trimEnd('/')
        // 286 (dev review 1) — an audio-only device says so on every request (`cast-audio`): it is what flips the
        // admin card's speaker line and what Users & devices badges; the row's `kind` stays `cast`.
        return TvApiClient(client = HttpClient(Js) { install(WebSockets) /* R354 */ }, baseUrl = serverUrl, deviceToken = { token }, platform = if (isHeadless()) "cast-audio" else "cast" /* R252 */).also { api = it }
    }

    /**
     * DEB-8494 (FR-4) — the LOAD that marks its stream as the sound of a film playing on a TV. It plays as it stands, on the audio-only
     * path whatever the device: no session of ours, nothing reported to Jellyfin or the server (the TV owns the playback state and the
     * watched mark), no queue, no hand-back. What was playing on this receiver before is closed as any LOAD closes it.
     */
    private suspend fun interceptSoundForTv(request: dynamic, mark: SoundForTvMark.Mark): dynamic {
        if (sessionOpen) { stopSession(); sessionOpen = false }
        endNextUp(); qaEnd("load"); radioTune.stopInBackground()
        disarm(); current = null
        isHeadless()
        request.media.contentId = mark.url
        request.media.contentUrl = mark.url
        request.media.contentType = mark.contentType
        request.media.streamType = cast.framework.messages.StreamType.BUFFERED
        request.autoplay = true
        note("sound for a TV (session ${mark.sessionId})")
        soundPlaybackConfig()
        sync.arm(mark)
        return request
    }

    /**
     * DEB-11488 (FR-25) — a sound for a TV is not a film: it buffers two minutes ahead (192 kb/s, under 3 MB) and retries a segment or the
     * playlist for over a minute before Shaka calls it fatal, so a restart of the server is never heard. Without this Shaka's defaults
     * (10 s ahead, about 2 s of retries) left the speaker silent for any outage longer than that. A film's LOAD sets its own config over this.
     */
    private fun soundPlaybackConfig() {
        runCatching {
            val cfg: dynamic = playerManager.getPlaybackConfig() ?: js("new cast.framework.PlaybackConfig()")
            val sc: dynamic = js("({ streaming: {}, manifest: {} })")
            sc.streaming.bufferingGoal = CastSoundRecovery.BUFFERING_GOAL_SEC
            sc.streaming.bufferBehind = CastSoundRecovery.BUFFER_BEHIND_SEC
            val policy = CastSoundRecovery.shakaRetryParameters
            val retry: dynamic = js("({})")
            retry.maxAttempts = policy.maxAttempts; retry.baseDelay = policy.baseDelayMs
            retry.backoffFactor = policy.backoffFactor; retry.fuzzFactor = policy.fuzzFactor; retry.timeout = policy.timeoutMs
            sc.streaming.retryParameters = retry
            sc.manifest.retryParameters = retry
            cfg.shakaConfig = sc
            cfg.initialBandwidth = js("undefined")
            playerManager.setPlaybackConfig(cfg)
        }.onFailure { note("SOUND: no playback config on this framework: ${it.message}") }
    }

    private suspend fun intercept(request: dynamic): dynamic {
        // DEB-8494 (FR-4) — a LOAD marked as a film's sound for a TV is taken whole; every other LOAD ends that mode and goes on as before.
        // DEB-9678 — the TV's LOAD carries the mark on the request (castLoadBody), every other sender's on the media: both are read, or the sound plays unarmed and no ping is answered.
        SoundForTvMark.parseLoad(
            runCatching { JSON.stringify(request.media?.customData) as String? }.getOrNull(),
            runCatching { JSON.stringify(request.customData) as String? }.getOrNull(),
        )?.let { return interceptSoundForTv(request, it) }
        // DEB-11488 (FR-25) — the sound's player config is the sound's: what follows it starts from the framework's own.
        if (sync.armed) runCatching { val cfg: dynamic = playerManager.getPlaybackConfig(); if (cfg != null) { cfg.shakaConfig = js("undefined"); playerManager.setPlaybackConfig(cfg) } }
        sync.disarm()
        // DEB-8090 (FR-1, FR-3) — CAF moved on to the item the receiver armed: that is the next song, inside the same media session.
        (request.media?.contentId as? String)?.takeIf { it.startsWith(NEXT_PREFIX) }?.let { return advanceInSession(request, it) }
        // R359 (FR-R359-2) — the media's customData is the one read (and has been since R245); senders from R359 on send
        // it once, there. The request's is read only when the media carries none.
        val raw = request.media?.customData ?: request.customData
        val sent = runCatching { json.decodeFromString(CastLoadData.serializer(), JSON.stringify(raw) as String) }.getOrNull()
            ?: return request
        val data = withQueueNow(sent)
        // R359 (FR-R359-3) — a sender's LOAD is a new queue: what was waiting for the one before is dropped.
        if (data.code.isNotEmpty()) startQueue(data)
        if (data.code.isNotEmpty()) stillWatching.onInput(nowMs())   // DEB-5843 (FR-1) — a sender's play is a hand-start
        // R279 — the hand-off payload's `lang` is the CASTING USER's own configured uiLanguage
        // (the sender reads it off their config before minting the code), so it is the only thing
        // on this device that knows which of a household's viewers pressed play. Adopted first, and
        // remembered, so the idle screen after this cast stays in their language too.
        ReceiverStrings.adopt(data.lang)
        subSize = data.subSize
        // 289 (FR-289-2) — a sender's LOAD over something that is playing (an album started while another plays, a
        // second film): what it replaces is stopped and reported HERE, under its own id and position. The player's
        // own MEDIA_FINISHED for it arrives after `current` is the new item. The receiver's own loads (next song,
        // next episode, a restream) carry no code and have dealt with the item before themselves.
        note("load ${data.itemId} own=${data.code.isEmpty()} tracks=${data.tracks.size} state=${playerManager.getPlayerState()} before=${current?.itemId} open=$sessionOpen")
        // DEB-8090 (FR-5) — a sender's LOAD is a new session by its own right (289); what was armed for the queue it replaces goes.
        if (data.code.isNotEmpty() && music) note("next: new load (sender load)")
        if (data.code.isNotEmpty()) disarm()
        if (data.code.isNotEmpty()) { recoverJob?.cancel(); recoveredTicket = null; recoveryFrom = -1L; replaced(data.itemId) }
        // DEB-8778 (FR-6) — a LOAD of the item whose failed start still has a stop waiting is that item's new play, a restream (our own LOAD, no code) as much as a sender's:
        // the stop would reach the server after the new start and end it (FR-289-2), and its stream would be kept as a prewarm under the player still reading it.
        heldStarts.forEach { (held, item) -> if (castHeldStopDropped(data.code.isNotEmpty(), item, data.itemId)) held.dropStop() }
        // R384 (FR-R384-3) — a countdown belongs to the item it was for: a new load (a sender's, the next episode, a
        // restream) ends it, so one that runs on past a film's end cannot load "the next episode" over what came after.
        endNextUp()
        if (data.code.isNotEmpty()) nextUpCancelledFor = null   // a sender's play starts afresh; a restream keeps it
        current = data
        introSkipped = false
        isHeadless()
        // DEB-4768 — any load of the element ends a hold (a recovery restream included); a film LOAD that asks arms the next one. The
        // receiver's own loads carry `qaHold` forward in [CastLoadData]; a sender's without it, a transfer and a resume start disarmed.
        qaEnd("load")
        qaArmed = data.qaHold && data.tracks.isEmpty() && data.radio == null
        val api = apiFor(data.serverUrl)
        // DEB-2660 (FR-11) — a station is tuned by this device itself; any other load closes the tune of the station it replaces.
        if (data.radio != null) return interceptRadio(request, data, api)
        radioTune.stopInBackground()
        if (data.tracks.isNotEmpty()) { commandsNarrowed = false; return interceptMusic(request, data, api, withQueue = data.code.isNotEmpty()) }
        // DEB-8622 (FR-7) — every film and episode load says again what Google's card may offer: ⏭ while the list has an entry after
        // this one, ⏮ while it has one before. It also gives a film what a station or a song narrowed or widened.
        commandsNarrowed = false
        setCommands(castEpisodeCommands(FILM_COMMANDS, hasNext = data.episodes.getOrNull(data.currentIndex + 1) != null, hasPrevious = data.currentIndex > 0 && data.episodes.getOrNull(data.currentIndex - 1) != null))
        el("loading-kicker").textContent = data.kicker ?: ""
        el("loading-title").textContent = data.title
        el("loading-label").textContent = ReceiverStrings.t("loading")
        el("nextup").classList.remove("on")
        show("loading")
        // 218 FR-218-9 / 300 FR-300-1 — every sender's LOAD enrols: the server stores that sender's live sign-in.
        enrol(data, api)?.let { e -> return failLoad(e) }
        if (config == null) config = runCatching { api.getConfig() }.getOrNull()
        // …and the receiver's own config only as a fallback. It used to overwrite `lang` outright,
        // which was wrong twice over: `config` is fetched once and cached across casts, so a second
        // viewer casting to the same Chromecast was drawn in the FIRST viewer's language.
        ReceiverStrings.adopt(data.lang, config?.uiLanguage)
        // R285 (FR-R285-4) — a reload we asked for ourselves is a restream of the running session, not
        // a new negotiation. If it fails, keep what is playing: returning null cancels this LOAD only.
        val restream = pendingRestream.also { pendingRestream = null }
        val recovered = recoveredTicket.also { recoveredTicket = null }   // DEB-3105 — asked for and warmed by recover() already
        val t = if (restream != null) {
            recovered ?: runCatching { api.restream(data.itemId, restream.first, data.positionMs ?: positionMs, capabilities(), restream.second) }.getOrNull() ?: return null
        } else if (data.episodesShuffled || data.startOver) {
            // R343 (FR-R343-8) — a shuffled entry (every start of the list) and a Start over (the sender's first
            // load only) say so on the start, from 0:00 or the handed-over position. A plain load is unchanged.
            negotiate(api, data.itemId) {
                api.startPlayback(data.itemId, capabilities(), startPositionMs = data.positionMs ?: 0L, shuffle = data.episodesShuffled, startOver = data.startOver)
            } ?: return null
        } else negotiate(api, data.itemId) ?: return null   // busy/noserver screens already showing
        ticket = t
        // R291 (FR-R291-4) — a new stream's audio is the one it carries until a rendition is made active on it.
        activeRendition = -1
        sessionOpen = true
        startQoe(data.itemId, t)
        // R351 (FR-R351-5) — what this device was given, readable from the sender's log without a second test.
        note("ticket ${data.itemId} direct=${t.directPlay} caps=${decode.maxWidth}x${decode.maxHeight}/L${decode.maxLevel}/ch${decode.maxAudioChannels} ${CastDecodeProbe.streamSummary(t.hlsUrl ?: "")}")
        val messages = cast.framework.messages
        // 308 — a composed master (the ladder) is a path on this server, resolved like a song's URL is.
        request.media.contentId = absolute(t.hlsUrl)
        request.media.contentUrl = absolute(t.hlsUrl)
        request.media.contentType = "application/x-mpegURL"
        request.media.streamType = messages.StreamType.BUFFERED
        val tracks = js("[]")
        var defaultSub: Int? = null
        // DEB-4692 — a new item drops the copies of the last one's subtitles; a restream of the same item keeps them.
        if (subtitleCopiesItem != data.itemId) {
            subtitleLoading.values.forEach { it.cancel() }; subtitleLoading.clear()
            stopCues()
            subtitleCopies.clear(); subtitleCues.clear(); subtitleGaveUp.clear()
            subtitleCopiesItem = data.itemId
        }
        val textSubs = receiverSubtitles(t).filter { it.deliveryMethod != "encode" }
        // DEB-4692 (DEB-2205 FR-6) — a track on this server's `/api/tv/` needs the device token, which CAF cannot attach by
        // itself: it is absolute here (a bare path would be read against the receiver's own page), and the request handlers
        // installed in [startQoe] add the token, or hand CAF the empty file (DEB-4994: the receiver draws every track itself).
        ownSubtitleUrls = textSubs.mapNotNull { s -> absolute(s.url)?.takeIf { TicketSubtitles.bearer(it, serverUrl, token) != null } }.toSet()
        // receiverSubtitles() lists text first, so a text track's position — and its CAF id — is what
        // it always was; the appended burn-in candidates get no CAF Track (there is no file to load).
        val emptyUrl = emptySubtitleUrl ?: URL.createObjectURL(Blob(arrayOf(TicketSubtitles.EMPTY_VTT), BlobPropertyBag(type = "text/vtt"))).also { emptySubtitleUrl = it }
        ownSubtitleUrls.forEach { subtitleCopies[it] = emptyUrl }
        textSubs.forEachIndexed { i, sub ->
            val id = 100 + i
            val track = js("new cast.framework.messages.Track(0, 'TEXT')")
            track.trackId = id
            track.type = messages.TrackType.TEXT
            // DEB-4994 (FR-R285-4 c) — CAF keeps the Track (id, name, language) and is handed an empty file: the receiver draws.
            track.trackContentId = emptyUrl
            track.trackContentType = "text/vtt"
            track.subtype = if (sub.forced) messages.TextTrackType.FORCED else messages.TextTrackType.SUBTITLES
            track.language = sub.language
            // R279 — the CAF track name, which the platform's own caption list can surface.
            track.name = sub.label ?: sub.language ?: ReceiverStrings.t("pl.subtitles")
            tracks.push(track)
            if (sub.isDefault && defaultSub == null) defaultSub = id
        }
        // R282's invariant on a Chromecast: a burned-in subtitle is the only subtitle. And after an
        // un-burn (or an audio change) the text track the viewer had — or just picked — comes back.
        if (t.burnedSubtitleIndex != null) defaultSub = null
        else if (restream != null) defaultSub = restream.third.takeIf { it >= 0 }?.let { 100 + it }
        request.media.tracks = tracks
        request.media.textTrackStyle = textStyle()
        // DEB-8622 (FR-1) — every film or episode load reports the card the shared builder gives, whoever made the load: a sender's, the
        // next or previous episode, a restream, a recovery, a resumed session. Those the receiver makes itself carry an empty MediaInformation
        // and used to fall back to a bare generic record with no picture.
        val card = castCardOf(data)
        // DEB-8622 (FR-2, FR-3) — an episode is a TV_SHOW with its series and numbers, a film a MOVIE with its release date.
        val meta = if (card.metadataType == CAST_METADATA_TV_SHOW) js("new cast.framework.messages.TvShowMediaMetadata()") else js("new cast.framework.messages.MovieMediaMetadata()")
        meta.metadataType = card.metadataType
        meta.title = card.title
        card.subtitle?.let { meta.subtitle = it }
        card.seriesTitle?.let { meta.seriesTitle = it }
        card.season?.let { meta.season = it }
        card.episode?.let { meta.episode = it }
        card.originalAirdate?.let { meta.originalAirdate = it }
        card.releaseDate?.let { meta.releaseDate = it }
        if (card.images.isNotEmpty()) { val arr = js("[]"); card.images.forEach { u -> val img = js("({})"); img.url = u; arr.push(img) }; meta.images = arr }
        request.media.metadata = meta
        if (defaultSub != null) { val active = js("[]"); active.push(defaultSub); request.activeTrackIds = active }
        // DEB-4994 (FR-R285-4 b′) — a LOAD sets the position from the ticket: its shown text track, or none.
        setTextPosition(defaultSub?.let { it - 100 } ?: -1)
        request.currentTime = ((data.positionMs ?: t.startPositionMs) / 1000.0)
        // R285 — a track change made while paused stays paused; every other load autoplays, as before.
        val keepPaused = restream != null && paused
        request.autoplay = !keepPaused
        positionMs = data.positionMs ?: t.startPositionMs
        paused = keepPaused
        sendStatus()
        // DEB-4692 (DEB-2205 FR-6) — the track shown, from the start and after any pick, is fetched in the background; the picture never waits.
        startSubtitleLoop(data.itemId)
        return request
    }

    /**
     * 218 FR-218-9, amended by 300 FR-300-1 — every sender's LOAD enrols (it used to be once per receiver when storage
     * survived, which left a receiver on its first sender's sign-in for good). Only a sender's LOAD can enrol: it
     * carries the code. The receiver's own loads (the next song, the next episode, a restream) repeat the sender's
     * data without one — and a sender that had just come from another device sent that device's id along, so the
     * first *Next* on the TV asked to enrol with an empty code and showed the no-server screen (289 FR-289-7).
     */
    private fun mustEnrol(data: CastLoadData): Boolean = data.code.isNotEmpty()

    /**
     * Phase 300 (FR-300-1) — redeems a sender's code, every time one comes (it used to be only the first time, so a
     * receiver kept its first sender's Jellyfin sign-in after that sender signed in again, and a second user's cast
     * played under the first user's account). The server stores the sender's live sign-in on this receiver's row for
     * that user and answers with that row's device token. Returns the failure to show, or null to go on: a failed
     * redemption with a token already held goes on with it (a retried LOAD re-sends a used code).
     */
    private suspend fun enrol(data: CastLoadData, api: TvApiClient): Throwable? {
        if (!mustEnrol(data)) return null
        val pr = runCatching { api.castRedeem(data.code, data.deviceName, receiverId) }.getOrElse { e ->
            if (token != null && receiverId != null) { note("enrol failed, keeping this receiver's sign-in: ${e::class.simpleName}"); return null }
            return e
        }
        // Another user's device token: their config (language, theme) is fetched afresh. The events socket follows the
        // token by itself (its key holds it).
        if (pr.deviceToken != token) config = null
        token = pr.deviceToken; receiverId = pr.session.deviceId
        localStorage.setItem(TOKEN_KEY, pr.deviceToken); localStorage.setItem(RECEIVER_ID_KEY, pr.session.deviceId)
        return null
    }

    private fun failLoad(e: Throwable): dynamic {
        el("noserver-t").textContent = ReceiverStrings.t("cast.no_server"); el("noserver-s").textContent = ReceiverStrings.t("cast.no_server_sub")
        show("noserver")
        send(CastReceiverMessage(type = "noserver", itemId = current?.itemId, title = current?.title, kicker = current?.kicker, artUrl = current?.artUrl, receiverId = receiverId))
        return null
    }

    /** FR-R245-13 — the receiver's own capabilities, probed at runtime; an old stick gets H.264 1080p. */
    private fun capabilities(): ClientCapabilities {
        fun can(mime: String, codec: String, w: Int = 1920, h: Int = 1080): Boolean =
            runCatching { context.canDisplayType(mime, codec, w, h) as Boolean }.getOrDefault(false)
        val hevc = can("video/mp4", "hev1.1.6.L153.B0")
        val vp9 = can("video/webm", "vp09.00.10.08")
        // R297 (FR-R297-1) — audio is probed like video. The stue TV's built-in Chromecast answers no
        // to AC-3 and E-AC-3, yet this list claimed both, so Jellyfin copied AC-3 through and Shaka
        // rejected every variant (error 4032): every cast failed about two seconds in.
        val ac3 = can("audio/mp4", "ac-3")
        val eac3 = can("audio/mp4", "ec-3")
        val opus = can("audio/mp4", "opus")
        val hdr10 = can("video/mp4", "hev1.2.6.L153.B0", 3840, 2160)
        // R351 (FR-R351-1–4) — H.264's size, level and bitrate, and the channel count, asked as Shaka will ask them.
        // These used to be declared without asking (1080p, level 5.1, no ceiling, six channels), and a Nest Hub was
        // handed a 1080p copy its decoder refuses: every film cast to it failed with Shaka 4032.
        val d = decode
        return ClientCapabilities(
            containers = listOf("mp4", "ts"),
            videoCodecs = listOfNotNull("h264", "hevc".takeIf { hevc }, "vp9".takeIf { vp9 }),
            audioCodecs = listOfNotNull("aac", "mp3", "opus".takeIf { opus }, "ac3".takeIf { ac3 && multichannel("ac-3") }, "eac3".takeIf { eac3 && multichannel("ec-3") }),
            maxAudioChannels = d.maxAudioChannels,
            hlsOnly = true,
            // 308 (FR-308-2) — CAF's player (Shaka) chooses between a master's variants on its own.
            hlsAdaptive = true,
            // R285 (FR-R285-5) / 253 — CAF plays fMP4 HLS, and `hevc` here is this device's own answer
            // to canDisplayType('video/mp4', hev1…): fMP4-HEVC is exactly what was probed. Without this
            // every HEVC title was re-encoded to h264 for a stick that had just said it decodes HEVC.
            hlsHevc = hevc,
            supportsHdr10 = hdr10,
            supportsHlg = hdr10,
            supportsDolbyVision = false,
            supportsDolbyVisionEl = false,
            maxH264Width = d.maxWidth,
            maxH264Height = d.maxHeight,
            maxH264Level = d.maxLevel,
            maxVideoBitrate = d.maxBitrate,
            maxH264Bitrate = d.maxBitrate,
            // R291 (FR-R291-4) — `hlsAudioRenditions` is deliberately NOT declared here, although [onAudioPick] now
            // makes the switch. The receiver cannot know at negotiation time which master it will be handed, and on
            // the Jellyfin-path master (a variant carrying its own muxed audio beside the `aud` group) Shaka fails
            // the whole load with 3018 TRANSMUXING_FAILED before it fetches any rendition — measured on Stue TV's
            // Chromecast 2026-10-09 and again 2026-10-10 with fMP4 renditions. Our encoder's master (video-only
            // variants, every track a rendition) plays. So the offer has to be made by the server, which knows:
            // renditions for a receiver only on our own encoder's stream (the backend's `receiver_renditions`).
            linkKind = "unknown",
        )
    }

    /** R351 (FR-R351-2) — `cast.__platform__`, the call Shaka itself makes on a Cast device; null elsewhere (a desktop
     *  browser, the fake CAF in the receiver's e2e test). */
    private val platform: dynamic by lazy {
        js("(typeof cast !== 'undefined' && cast.__platform__ && typeof cast.__platform__.canDisplayType === 'function') ? cast.__platform__ : null")
    }

    /** One question in Shaka's extended MIME form; null when the platform cannot be asked that way. */
    private fun platformCan(type: String): Boolean? {
        val p = platform ?: return null
        return runCatching { p.canDisplayType(type) as Boolean }.getOrNull()
    }

    /** FR-R351-4 — a surround codec counts only if the device takes six channels of it (Shaka asks with `channels`). */
    private fun multichannel(codec: String): Boolean = platformCan(CastDecodeProbe.extendedType("audio/mp4", codec, channels = 6)) != false

    /** FR-R351-1–4 — asked once per receiver start; the log channel carries the answer (FR-R351-5). */
    private val decode: CastDecodeProbe.Answer by lazy {
        val fps = CastDecodeProbe.PROBE_FPS
        val a = CastDecodeProbe.decide(
            h264 = { r ->
                platformCan(CastDecodeProbe.extendedType("video/mp4", r.codecs, r.width, r.height, fps))
                    ?: (context.canDisplayType("video/mp4", r.codecs, r.width, r.height, fps) as Boolean)
            },
            bitrate = if (platform == null) null else { r, bps ->
                platformCan(CastDecodeProbe.extendedType("video/mp4", r.codecs, r.width, r.height, fps, bps)) == true
            },
            sixChannels = if (platform == null) null else { -> platformCan(CastDecodeProbe.extendedType("audio/mp4", "mp4a.40.2", channels = 6)) != false },
        )
        note("caps h264≤${a.maxWidth}x${a.maxHeight} L${a.maxLevel} ceiling=${if (a.maxBitrate > 0) "${a.maxBitrate / 1_000_000}Mbps" else "none"} ch=${a.maxAudioChannels} platform=${platform != null}")
        a
    }

    /** Busy (phase 182's 503 + Retry-After) waits and retries; unreachable shows the no-server screen. */
    private suspend fun negotiate(api: TvApiClient, itemId: String, start: suspend () -> StreamTicket = { api.startPlayback(itemId, capabilities()) }): StreamTicket? {
        while (true) {
            val r = runCatching { start() }
            val e = r.exceptionOrNull() ?: run { busySinceMs = null; return r.getOrNull() }
            val http = e as? TvApiError.Http
            if (http != null && http.status == 503) {
                val wait = http.retryAfterSeconds ?: 5
                if (busySinceMs == null) busySinceMs = nowMs()
                el("busy-t").textContent = ReceiverStrings.t("srv.busy"); el("busy-s").textContent = ReceiverStrings.t("srv.busy_sub")
                show("busy")
                send(CastReceiverMessage(type = "busy", itemId = itemId, title = current?.title, kicker = current?.kicker, artUrl = current?.artUrl, retryAfter = wait, sinceMs = busySinceMs, receiverId = receiverId))
                repeat(wait) { s ->
                    el("busy-wait").textContent = ReceiverStrings.t("cast.waiting", ((nowMs() - (busySinceMs ?: nowMs())) / 1000).toInt())
                    delay(1_000)
                }
                continue
            }
            if (http != null && http.status == 401) { token = null; localStorage.removeItem(TOKEN_KEY) }
            failLoad(e)
            return null
        }
    }


    // ── 286 — music ──

    /**
     * DEB-2660 (DEB-2628 FR-11) — a station: enrol as the casting viewer, tune it as this device (`POST /tv/livetv/channels/{id}/tune`),
     * load the relay as a LIVE item with the ticket's type and the programme as title, the station as artist and the logo as image,
     * and offer pause and volume only. No session opens: a station is not in `playback_session` (DEB-2627 FR-5.4).
     */
    private suspend fun interceptRadio(request: dynamic, data: CastLoadData, api: TvApiClient): dynamic {
        val r = data.radio ?: return request
        val meta = castRadioMeta(r, ::absolute)
        current = data.copy(itemId = r.channelId, title = meta.title, kicker = meta.artist, artUrl = meta.imageUrl, tracks = emptyList(), currentIndex = -1)
        ticket = null; sessionOpen = false; activeRendition = -1
        lyrics = null; lyricsJob?.cancel()
        el("nextup").classList.remove("on"); el("overlay").classList.remove("on")
        if (!isHeadless()) { paintRadio(); show("nowplaying", "buffering") }
        enrol(data, api)?.let { e -> return failLoad(e) }
        if (config == null) config = runCatching { api.getConfig() }.getOrNull()
        ReceiverStrings.adopt(data.lang, config?.uiLanguage)
        val stream = radioTune.start(r)
        if (stream == null) { note("radio ${r.channelId}: no tune"); failed(); return null }
        val messages = cast.framework.messages
        request.media.contentId = stream.url
        request.media.contentUrl = stream.url
        request.media.contentType = stream.contentType
        request.media.streamType = messages.StreamType.LIVE
        request.media.tracks = js("[]")
        val md = js("new cast.framework.messages.MusicTrackMediaMetadata()")
        md.title = meta.title
        md.artist = meta.artist
        meta.imageUrl?.let { c -> val img = js("({})"); img.url = c; val arr = js("[]"); arr.push(img); md.images = arr }
        request.media.metadata = md
        // CAF echoes the media's customData to every sender; the station rides in it as the sender sent it.
        request.media.customData = JSON.parse(json.encodeToString(CastLoadData.serializer(), current!!.copy(code = "")))
        request.autoplay = true
        positionMs = 0L; durationMs = 0L; paused = false
        loadSeq++; loadDirect = true; bufferingFromMs = 0L; loadStartMs = 0L
        setCommands(CAST_RADIO_COMMANDS); commandsNarrowed = true
        sendStatus()
        note("hand radio ${r.channelId} ${stream.contentType} live")
        return request
    }

    /** The station's own Now playing: the logo, *Live radio*, the programme, the station, and LIVE where the progress bar would be. */
    private fun paintRadio() {
        if (isHeadless()) return
        val d = current ?: return
        val r = d.radio ?: return
        val cover = el("np-cover")
        val c = d.artUrl
        if (c != null) { (cover as? HTMLImageElement)?.src = c; cover.classList.remove("none") } else { (cover as? HTMLImageElement)?.removeAttribute("src"); cover.classList.add("none") }
        el("np-k").textContent = ReceiverStrings.t("radio.live_radio")
        el("np-t").textContent = d.title
        el("np-a").textContent = r.name
        el("np-al").textContent = ""
        el("np-next").textContent = ""
        el("np-fill").style.width = "100%"
        el("np-pos").textContent = ""
        el("np-dur").textContent = ReceiverStrings.t("radio.live_badge")
        el("np-ly").classList.remove("on"); document.body?.classList?.remove("ly")
    }

    /** CAF's command flags for [names] (`cast.framework.messages.Command` constants), set and kept for this device. */
    private fun setCommands(names: List<String>) {
        runCatching {
            val cmds: dynamic = js("cast.framework.messages.Command")
            var flags = 0
            for (n in names) flags = flags or ((cmds[n] as? Number)?.toInt() ?: 0)
            playerManager.setSupportedMediaCommands(flags, true)
        }
    }

    /**
     * A station finished without anyone stopping it: the upstream dropped a listener that had paused (the relay is a pipe).
     * It is tuned again at the live edge — three times in a minute — and after that it has failed, like any item that could not play.
     */
    private fun radioFinished(reachedEnd: Boolean) {
        val d = current ?: return
        val r = d.radio ?: return
        val now = nowMs()
        if (reachedEnd && castRadioMayRetune(radioRetunes, now)) {
            radioRetunes += now
            radioRetunes.removeAll { now - it >= dev.jellystructure.shared.tv.CAST_RADIO_RETUNE_WINDOW_MS }
            note("radio ${r.channelId} finished; tuning it again")
            val req = js("new cast.framework.messages.LoadRequestData()")
            req.media = js("new cast.framework.messages.MediaInformation()")
            req.customData = JSON.parse(json.encodeToString(CastLoadData.serializer(), d.copy(code = "", positionMs = null)))
            req.media.customData = req.customData
            req.autoplay = true
            playerManager.load(req)
            return
        }
        radioTune.stopInBackground()
        failed()
    }

    /** FR-286-3 — a fixed audio set; `canDisplayType` means nothing on a speaker (dev review 2). */
    private fun audioCapabilities(): ClientCapabilities = ClientCapabilities(
        containers = listOf("mp3", "flac", "ogg", "opus", "m4a", "mp4", "aac", "webm"),
        videoCodecs = emptyList(),
        audioCodecs = listOf("mp3", "aac", "flac", "opus", "vorbis"),
        maxAudioChannels = 2,
        hlsOnly = false,
        linkKind = "unknown",
        // Phase 288 — a FLAC with no seek table is read from its start to find a time; a TV asked to begin at 2:40
        // reported the end of the song instead. The server converts such a file for a player that says this.
        seekNeedsIndex = true,
    )

    private fun absolute(url: String?): String? = url?.let { if (it.startsWith("http")) it else serverUrl + (if (it.startsWith("/")) it else "/$it") }

    private fun track(i: Int = current?.currentIndex ?: -1): CastTrackItem? = current?.tracks?.getOrNull(i)

    /** FR-286-4 — one song: its own ticket, its own session; reported per song through progress/stop as before. */
    private suspend fun interceptMusic(request: dynamic, data: CastLoadData, api: TvApiClient, withQueue: Boolean = false): dynamic {
        val i = data.currentIndex.coerceIn(0, data.tracks.lastIndex)
        val t = data.tracks[i]
        if (unshuffled.isEmpty() || unshuffled.map { it.id }.toSet() != data.tracks.map { it.id }.toSet()) unshuffled = data.tracks
        current = data.copy(itemId = t.id, title = t.title, kicker = t.artist, artUrl = absolute(t.coverUrl), currentIndex = i)
        attachParts()   // R359 — parts that came before the LOAD was taken up
        el("nextup").classList.remove("on"); el("overlay").classList.remove("on")
        if (!isHeadless()) { paintNow(); show("nowplaying", "buffering") }
        enrol(data, api)?.let { e -> return failLoad(e) }   // 300 FR-300-1
        if (config == null) config = runCatching { api.getConfig() }.getOrNull()
        ReceiverStrings.adopt(data.lang, config?.uiLanguage)
        val startAt = data.positionMs
        val ticket = negotiate(api, t.id) { api.playMusic(t.id, audioCapabilities(), startAt?.takeIf { it > 0 }) } ?: return null
        this.ticket = ticket
        activeRendition = -1   // R291 — a song's stream carries one track; nothing is active in place
        sessionOpen = true
        val messages = cast.framework.messages
        val url = absolute(ticket.hlsUrl) ?: ticket.hlsUrl.orEmpty()
        request.media.contentId = url
        request.media.contentUrl = url
        request.media.contentType = when {
            url.contains(".m3u8") -> "application/x-mpegURL"
            else -> when (ticket.container.lowercase()) {
                "flac" -> "audio/flac"; "ogg", "oga", "opus", "vorbis" -> "audio/ogg"; "m4a", "mp4", "aac", "alac" -> "audio/mp4"; "webm" -> "audio/webm"; "wav" -> "audio/wav"
                else -> "audio/mpeg"
            }
        }
        request.media.streamType = messages.StreamType.BUFFERED
        request.media.tracks = js("[]")
        // The song's length, said with the load: a speaker's player reports none for a FLAC, and every sender's bar
        // (the Home app's too) then reads 0:00 with no progress.
        t.durationMs?.takeIf { it > 0 }?.let { request.media.duration = it / 1000.0 }
        // FR-286-3 — the metadata block the Home app and the Assistant read: title · artist · album · album artist · cover.
        request.media.metadata = songMetadata(t)
        // R356 (FR-R356-8) — CAF echoes the media's customData in its media status to every sender: without the songs.
        // The queue lives in `current`; the receiver's own next load copies it from there, never from this.
        request.media.customData = JSON.parse(json.encodeToString(CastLoadData.serializer(), data.copy(tracks = emptyList(), code = "")))
        request.currentTime = ((startAt ?: ticket.startPositionMs) / 1000.0)
        request.autoplay = true
        // DEB-8090 (FR-6) — a sender's LOAD carries no queue, and CAF's queue manager has nothing to insert the armed song into
        // without one: the LOAD leaves CAF a queue of this one song. The receiver's own loads (a local PlayerManager#load) and the
        // item CAF enters itself (in session) already have theirs.
        // CAF assigns the item's id itself: an item handed to it carries none (DEB-9111).
        if (withQueue) {
            val item: dynamic = js("({})")
            item.media = request.media
            item.autoplay = true
            val items = js("[]"); items.push(item)
            val queueData: dynamic = js("({})")
            queueData.items = items
            queueData.startIndex = 0
            request.queueData = queueData
        }
        positionMs = startAt ?: ticket.startPositionMs
        durationMs = t.durationMs ?: 0L
        paused = false
        loadSeq++; loadDirect = ticket.directPlay; bufferingFromMs = positionMs; loadStartMs = positionMs
        // Dev review 4 — advertise next/previous, or the Home app hides its buttons.
        // `or` on a `dynamic` is a JS method call, not a bitwise or — the flags are combined in JS itself.
        runCatching {
            val flags: dynamic = js("cast.framework.messages.Command.PAUSE | cast.framework.messages.Command.SEEK | cast.framework.messages.Command.STREAM_VOLUME | cast.framework.messages.Command.STREAM_MUTE | cast.framework.messages.Command.QUEUE_NEXT | cast.framework.messages.Command.QUEUE_PREV")
            playerManager.setSupportedMediaCommands(flags, true)
        }
        lyrics = null; lyricsJob?.cancel()
        if (!isHeadless() && t.hasLyrics) lyricsJob = GlobalScope.launch { lyrics = runCatching { api.getLyrics(t.id) }.getOrNull()?.takeIf { !it.synced.isNullOrEmpty() }; paintLyrics() }
        sendStatus()
        note("hand ${t.id} ${request.media.contentType} direct=${ticket.directPlay} at=${request.currentTime} state=${playerManager.getPlayerState()}")
        return request
    }

    /** 286's repeat rule; R359 (FR-R359-4) adds [CastNext.Wait] — the next song is in a part still on its way. */
    private fun nextStep(byViewer: Boolean): CastNext {
        val d = current ?: return CastNext.End
        return castNextIndex(d.currentIndex, d.tracks.size, d.queueStart, d.queueTotal, d.repeat, byViewer)
    }

    private fun nextIndex(byViewer: Boolean): Int? = (nextStep(byViewer) as? CastNext.To)?.index

    /** The next song by repeat's rule; at the end of the queue the screen IS the idle view (FR-286-5). */
    private fun musicNext(byViewer: Boolean, why: String = "error") {
        when (val n = nextStep(byViewer)) {
            is CastNext.To -> if (byViewer) changeSong(n.index, why) else loadTrack(n.index, why = why)
            // R359 (FR-R359-4) — past the window while parts are arriving: the queue has not ended; go on when it comes.
            CastNext.Wait -> { waitingStep = +1; waitingByViewer = byViewer; note("next waits for the rest of the queue") }
            CastNext.End -> musicEnded()
        }
    }

    private fun musicPrevious() {
        val d = current ?: return
        if (positionMs <= 3_000L && castPreviousWaits(d.currentIndex, d.queueStart, d.queueTotal)) { waitingStep = -1; return }   // R359
        if (positionMs > 3_000L || d.currentIndex <= 0) { playerManager.seek(0.0); return }
        changeSong(d.currentIndex - 1, "error")
    }

    // ── R359 (FR-R359-3/4) — a long queue arrives as a window, then in parts ──

    /** A queue whose run is still arriving: [CastLoadData.queueTotal] set and more than the run holds. */
    private val assembling: Boolean get() = current?.let { d -> d.tracks.isNotEmpty() && d.queueTotal != null && d.tracks.size < d.queueTotal!! } == true

    /**
     * The receiver's own next loads carry the queue as it was when they were asked; parts (or an edit) that came in since
     * are in `current`. A load of the queue `current` holds takes the queue from there, the song found again by its place
     * (or, after an edit, by its id). A sender's LOAD (it carries a code) is taken as it comes.
     */
    private fun withQueueNow(data: CastLoadData): CastLoadData {
        val c = current ?: return data
        if (data.code.isNotEmpty() || data.tracks.isEmpty() || data.queueId == null || data.queueId != c.queueId || c.tracks.isEmpty()) return data
        val at = data.queueStart + data.currentIndex - c.queueStart
        val i = at.takeIf { c.tracks.getOrNull(it)?.id == data.itemId } ?: c.tracks.indexOfFirst { it.id == data.itemId }.takeIf { it >= 0 } ?: return data
        return data.copy(tracks = c.tracks, currentIndex = i, queueStart = c.queueStart, queueTotal = c.queueTotal)
    }

    /** A sender's LOAD: a new queue (or a film). Parts of any other queue, commands held for one, a waiting next: gone. */
    private fun startQueue(data: CastLoadData) {
        waitingParts.removeAll { it.queueId != data.queueId }
        deferred.clear(); waitingStep = 0
        assemblyJob?.cancel(); assemblyJob = null
        if (data.queueTotal != null && data.tracks.size < data.queueTotal!!) {
            note("queue: ${data.tracks.size} of ${data.queueTotal} songs in the LOAD (from ${data.queueStart}); the rest follows")
            watchAssembly()
        }
    }

    /** A `queue_part`: joined to the run when it is this queue's (now or once it joins), held when it comes before its LOAD. */
    private fun onQueuePart(cmd: CastCommand) {
        if (cmd.queueId == null || cmd.offset == null || cmd.tracks.isNullOrEmpty()) return
        if (cmd.queueId == current?.queueId && !assembling) return   // that queue is whole already (or was given up on)
        // Only the newest queue's parts are held: a part of another one means the sender moved on.
        waitingParts.removeAll { it.queueId != cmd.queueId && it.queueId != current?.queueId }
        if (waitingParts.size < MAX_WAITING_PARTS) waitingParts += cmd
        if (cmd.queueId == current?.queueId) attachParts()
    }

    /** Joins every waiting part of `current`'s queue to it; once the queue is whole, says so and catches up. */
    private fun attachParts() {
        val d = current ?: return
        if (!assembling) return
        val (run, start) = castQueueAttachAll(d.tracks, d.queueStart, d.queueId, waitingParts)
        if (start == d.queueStart && run.size == d.tracks.size) return
        val whole = start == 0 && run.size >= (d.queueTotal ?: 0)
        // Songs put in front move the current one along; its place in the whole queue does not change.
        current = d.copy(tracks = run, currentIndex = d.currentIndex + (d.queueStart - start), queueStart = start, queueTotal = if (whole) null else d.queueTotal)
        unshuffled = run   // in the sender's order: shuffle and the queue's edits wait until it is whole
        if (whole) {
            assemblyJob?.cancel(); assemblyJob = null
            note("queue: whole, ${run.size} songs")
            val held = deferred.toList(); deferred.clear()
            held.forEach { onCommand(it) }
        } else watchAssembly()
        catchUp()
        rearm()
        paintNow(); sendStatus()
    }

    /** A next or previous that waited for a part goes on once the song it wanted is here (or the queue stopped coming). */
    private fun catchUp() {
        val d = current ?: return
        when (waitingStep) {
            +1 -> if (nextStep(waitingByViewer) != CastNext.Wait) { waitingStep = 0; musicNext(waitingByViewer, why = "wait") }
            -1 -> if (!castPreviousWaits(d.currentIndex, d.queueStart, d.queueTotal)) { waitingStep = 0; if (d.currentIndex > 0) loadTrack(d.currentIndex - 1, why = "wait") else playerManager.seek(0.0) }
        }
    }

    /**
     * Parts follow the LOAD at once; if they stop coming (the sender went away part-way), the run the receiver holds
     * becomes the queue — reported as such, so every sender takes it — and whatever waited for the rest goes on.
     */
    private fun watchAssembly() {
        assemblyJob?.cancel()
        assemblyJob = GlobalScope.launch {
            delay(ASSEMBLY_GIVE_UP_MS)
            val d = current ?: return@launch
            if (!assembling) return@launch
            note("queue: the rest never came; playing the ${d.tracks.size} songs held")
            current = d.copy(queueTotal = null, queueStart = 0)
            deferred.clear()   // their places were the whole queue's
            catchUp(); rearm(); paintNow(); sendStatus()
        }
    }

    // ── DEB-8090 — a song change inside one CAF media session ──

    private fun queueManager(): dynamic = runCatching { playerManager.getQueueManager() }.getOrNull()

    /**
     * DEB-9130 (FR-5) — a queue request the receiver took instead of CAF (the interceptor answers null) leaves the sender with
     * no reply: pychromecast waited 10 s for QUEUE_NEXT. CAF's own reply is a media status carrying the request's `requestId`.
     * (Before DEB-8099 the receiver never sent one either: the interceptor has answered null since 286.)
     */
    private fun replyStatus(request: dynamic) {
        val requestId = request.requestId ?: return
        runCatching { playerManager.sendStatus(request.senderId, requestId, true) }.onFailure { note("next: no status reply to ${request.type} (${it.message})") }
    }

    /** The `contentId` of the song CAF's queue was asked to hold as the item after the current one; null = none armed. */
    private fun armedContentId(): String? {
        val i = armedIndex ?: return null
        val id = armedNext ?: return null
        return "$NEXT_PREFIX$i:$id"
    }

    /** Forgets what was armed (a new load, the queue's end): CAF's own queue is dropped with the session. */
    private fun disarm() {
        advanceWatch?.cancel(); advanceWatch = null
        armedIndex = null; armedNext = null; armedItemId = null; armedFromItemId = null; pendingJump = null; finishSpent = false
    }

    /** The next song as `nextStep(byViewer = false)` names it, or null (the queue's end, or the rest not here yet). */
    private fun wantedNext(): Int? = if (music && radio == null) nextIndex(false) else null

    /**
     * FR-2 — what CAF holds as the next item is the song [nextStep] names. Called whenever that answer may have changed
     * (a song began, repeat, shuffle, an edit of the queue, a part arriving); cheap when nothing changed.
     */
    private fun rearm() {
        if (inSessionOff || loading > 0 || pendingJump != null || armRefusedSeq == loadSeq) return
        val st = playerManager.getPlayerState() as String?
        if (st == "IDLE" || st == null) return
        val want = wantedNext()
        val d = current
        if (want == null || d == null) { unarm(); return }
        if (armedIndex == want && armedNext == d.tracks.getOrNull(want)?.id) return
        armSong(want)
    }

    private fun unarm() {
        val contentId = armedContentId() ?: return
        val qm = queueManager()
        // DEB-9130 — found by its contentId, now; the id read at the end of a change may be gone with the item that was played.
        val id = armedItemId ?: if (qm == null) null else queueHolds(qm, contentId, "unarm", log = false)
        if (id != null) runCatching { qm.removeItems(arrayOf(id)) }
        else GlobalScope.launch { delay(ARM_SWEEP_MS); sweepStaleArms() }   // the insert may not have landed yet
        armedIndex = null; armedNext = null; armedItemId = null; armedFromItemId = null
    }

    /** DEB-9130 — a placeholder CAF entered after it was taken back: of the armed items after the current one, only the current arm's stays. */
    private fun sweepStaleArms() {
        val qm = queueManager() ?: return
        runCatching {
            val items = (qm.getItems() as Array<dynamic>).toList()
            val cur = (qm.getCurrentItem()?.itemId as? Number)?.toInt()
            val curAt = items.indexOfFirst { (it.itemId as? Number)?.toInt() == cur }
            var kept = false
            val stale = items.withIndex().filter { (n, it) ->
                val cid = it.media?.contentId as? String
                if (n <= curAt || cid == null || !cid.startsWith(NEXT_PREFIX)) false
                else if (!kept && cid == armedContentId()) { kept = true; false }
                else true
            }.mapNotNull { (_, it) -> (it.itemId as? Number)?.toInt() }
            if (stale.isNotEmpty()) qm.removeItems(stale.toTypedArray())
        }
    }

    /**
     * DEB-8090 (FR-6, FR-8, DEB-9111) — CAF's own id for the armed item, read back from its queue: the item whose media is
     * [contentId], after the current one. Null when CAF's queue does not hold it. Noted as `next: queue items=… current=…
     * armed=… held=…` (and the [where] it was read at when it is not an arm), so a failed change names its cause.
     */
    private fun queueHolds(qm: dynamic, contentId: String, where: String, log: Boolean = true): Int? {
        val items = runCatching { (qm.getItems() as Array<dynamic>).toList() }.getOrNull().orEmpty()
        val ids = items.map { (it.itemId as? Number)?.toInt() }
        val cur = runCatching { (qm.getCurrentItem()?.itemId as? Number)?.toInt() }.getOrNull()
        val curAt = if (cur == null) -1 else ids.indexOf(cur)
        // After the current item only: a repeat arms the song that is playing, whose own item (entered as the same placeholder) has that contentId too.
        val at = items.indexOfFirst { (it.media?.contentId as? String) == contentId }.let { first ->
            if (first > curAt) first else items.withIndex().indexOfFirst { (n, it) -> n > curAt && (it.media?.contentId as? String) == contentId }
        }
        val id = if (at > 0) ids[at] else null
        if (log) note("next: queue items=${ids.size} current=${cur ?: "?"} armed=${id ?: "none"} held=${id != null}" + if (where == "arm") "" else " ($where)")
        return id
    }

    /**
     * DEB-9231 (FR-7) — at a natural end CAF may have entered the armed item already: its current item is then the placeholder (a
     * contentId of the armed song, an id other than the one it was armed after), and no item after the current one carries it.
     * That is a change CAF is making, the LOAD for it arrives in the same tick or just after. Its id, or null.
     */
    private fun queueEntered(qm: dynamic, contentId: String): Int? {
        val from = armedFromItemId ?: return null
        return runCatching {
            val item = qm.getCurrentItem()
            val id = (item?.itemId as? Number)?.toInt()
            if (id != null && id != from && (item.media?.contentId as? String) == contentId) id else null
        }.getOrNull()
    }

    /**
     * DEB-9130 (FR-6, FR-7) — the armed item's CAF id, found by its [contentId] when it is needed. CAF applies an insert on its own
     * time (QUEUE_CHANGE INSERT came 20–40 ms after the arm), so a read in the insert's own tick finds nothing. Looks for up to
     * [waitMs] (a jump, whose item was just inserted; a natural end passes 0), then says what the queue holds once.
     */
    private suspend fun findArmed(contentId: String, where: String, waitMs: Long): Int? {
        val qm = queueManager() ?: return null
        var waited = 0L
        while (waited < waitMs && queueHolds(qm, contentId, where, log = false) == null) { delay(ARM_POLL_MS); waited += ARM_POLL_MS }
        return queueHolds(qm, contentId, where)
    }

    /** DEB-8090 (FR-8) — a change begins: the media session CAF is in now, said again once the new song plays. */
    private fun sessionChangeBegins() { sessionBeforeChange = lastMediaSession; sessionCheckPending = true }

    private fun sessionChangeSettled() {
        if (!sessionCheckPending) return
        sessionCheckPending = false
        note("next: mediaSessionId before=${sessionBeforeChange ?: "?"} after=${lastMediaSession ?: "?"}")
    }

    /**
     * DEB-9351 (FR-10) — a sender's Next (QUEUE_NEXT, or QUEUE_UPDATE with `jump` 1 and no item) for the song already armed and held
     * after CAF's current item: CAF carries it out itself, so the interceptor hands the request back. The jump is marked pending and
     * watched like the receiver's own; a sender CAF left unanswered gets the status reply it was owed when the watch gives up.
     */
    private fun senderNextToArmed(request: dynamic): Boolean {
        val jump = (request.jump as? Int) ?: (request.jump as? Double)?.toInt()
        val isNext = request.type == "QUEUE_NEXT" || (request.type == "QUEUE_UPDATE" && jump == 1 && request.currentItemId == null)
        if (!isNext || inSessionOff || armRefusedSeq == loadSeq || loading != 0 || radio != null) return false
        val st = playerManager.getPlayerState() as String?
        val i = armedIndex ?: return false
        val contentId = armedContentId() ?: return false
        if (st == null || st == "IDLE" || nextIndex(true) != i) return false
        val qm = queueManager() ?: return false
        val itemId = queueHolds(qm, contentId, "sender next") ?: return false
        pendingJump = i
        armedItemId = itemId
        sessionChangeBegins()
        note("next: sender next to $itemId handed to CAF")
        advanceWatch?.cancel()
        advanceWatch = GlobalScope.launch {
            delay(ADVANCE_WAIT_MS)
            if (pendingJump != i) return@launch
            replyStatus(request)
            inSessionFailed("CAF did not move to the song asked for (${cafNow()})", i)
        }
        return true
    }

    /** FR-286-3 — the metadata block a sender's card reads for one song: title · artist · album · album artist · year · cover. */
    private fun songMetadata(t: CastTrackItem): dynamic {
        val meta = js("new cast.framework.messages.MusicTrackMediaMetadata()")
        meta.title = t.title
        meta.artist = t.artist ?: ""
        meta.albumName = t.album ?: ""
        meta.albumArtist = t.albumArtist ?: t.artist ?: ""
        t.year?.let { meta.releaseDate = "$it-01-01" }
        absolute(t.coverUrl)?.let { c -> val img = js("({})"); img.url = c; val arr = js("[]"); arr.push(img); meta.images = arr }
        return meta
    }

    /**
     * DEB-9371 (FR-286-3) — a phone's Cast card read "Ravilo / <speaker>" with no song, artist or cover while the LOAD the receiver
     * handed CAF carried all three. Which side lost them (CAF's status, Play services' mirror) was not measured, so the receiver
     * reads what CAF itself holds for the playing song at the first MEDIA_STATUS of each load, says it in the log (`card:`), and
     * when CAF's media information has another title (or none) puts the song's metadata back and broadcasts it. Once per load.
     */
    private fun checkSongCard() {
        val d = current ?: return
        if (d.tracks.isEmpty() || d.radio != null || cardCheckedSeq == loadSeq) return
        val t = d.tracks.getOrNull(d.currentIndex) ?: return
        val info: dynamic = runCatching { playerManager.getMediaInformation() }.getOrNull()
        if (info == null) { note("card: CAF holds no media information for ${t.id}"); cardCheckedSeq = loadSeq; return }
        val held = info.metadata?.title as? String
        val images = (info.metadata?.images as? Array<dynamic>)?.size ?: 0
        if (held == t.title && (images > 0) == (absolute(t.coverUrl) != null)) { note("card: CAF holds the song's title and ${images} cover(s)"); cardCheckedSeq = loadSeq; return }
        note("card: CAF holds title=${held ?: "none"} images=$images for ${t.id}; the song's metadata is set again")
        cardCheckedSeq = loadSeq
        runCatching { info.metadata = songMetadata(t); playerManager.setMediaInformation(info, true) }
            .onFailure { note("card: setMediaInformation failed (${it.message})") }
    }

    /** DEB-9422 (FR-12) — the receiver's own request to CAF to move to [itemId], local, with the media session CAF is in. */
    private fun sendLocalJump(itemId: Int, asNext: Boolean): Boolean = runCatching {
        val req: dynamic = js("({})")
        if (asNext) { req.type = "QUEUE_NEXT"; localNextSent = true } else { req.type = "QUEUE_UPDATE"; req.currentItemId = itemId }
        if (lastMediaSession != null) req.mediaSessionId = lastMediaSession   // DEB-9351 — a request for the session CAF is in
        playerManager.sendLocalMediaRequest(req)
    }.isSuccess

    /** DEB-9449 (FR-13) — the song ends where it is: a seek to its duration, which CAF finishes as it does a natural end. False: no duration, or no seek. */
    private fun endSongOwn(): Boolean = runCatching {
        val dur = (playerManager.getDurationSec() as Double?) ?: 0.0
        if (dur <= 0.0) return@runCatching false
        ownSeekUntilMs = nowMs() + 2_000
        playerManager.seek(dur)
        true
    }.getOrDefault(false)

    /** True when [itemId] is the item right after CAF's current one in its queue (what a QUEUE_NEXT moves to). */
    private fun armedIsAfterCurrent(itemId: Int): Boolean {
        val qm = queueManager() ?: return false
        val ids = runCatching { (qm.getItems() as Array<dynamic>).map { (it.itemId as? Number)?.toInt() } }.getOrNull() ?: return false
        val cur = runCatching { (qm.getCurrentItem()?.itemId as? Number)?.toInt() }.getOrNull() ?: return false
        val at = ids.indexOf(cur)
        return at >= 0 && ids.getOrNull(at + 1) == itemId
    }

    /** CAF is still on the item it was on when the jump began (the armed item has not been entered). */
    private fun cafIsStill(): Boolean = runCatching {
        val cur = queueManager()?.getCurrentItem()?.itemId
        cur == null || (cur as? Number)?.toInt() == armedFromItemId || armedFromItemId == null
    }.getOrDefault(true)

    /** DEB-9351 (FR-11) — what CAF says about itself when it did not move: its current item and its player state. */
    private fun cafNow(): String {
        val cur = runCatching { queueManager()?.getCurrentItem()?.itemId }.getOrNull()
        val st = runCatching { playerManager.getPlayerState() as String? }.getOrNull()
        return "current=${cur ?: "?"} state=${st ?: "?"}"
    }

    /** Puts song [i] in CAF's queue as the item after the current one, replacing what was armed. False: CAF would not take it. */
    private fun armSong(i: Int): Boolean {
        val d = current ?: return false
        val t = d.tracks.getOrNull(i) ?: return false
        val qm = queueManager()
        if (qm == null) { inSessionOff = true; note("next: in session is not available on this framework"); return false }
        return runCatching {
            unarm()
            val messages = cast.framework.messages
            val media = js("new cast.framework.messages.MediaInformation()")
            val contentId = "$NEXT_PREFIX$i:${t.id}"
            media.contentId = contentId
            media.contentType = "audio/mpeg"
            media.streamType = messages.StreamType.BUFFERED
            t.durationMs?.takeIf { it > 0 }?.let { media.duration = it / 1000.0 }
            media.metadata = songMetadata(t)
            val item = js("new cast.framework.messages.QueueItem()")
            item.media = media
            item.autoplay = true
            item.preloadTime = 0
            val items = js("[]")
            items.push(item)
            val taken: dynamic = qm.insertItems(items)
            // DEB-9130 (FR-6, FR-7) — CAF applies the insert on its own time, so the queue read in this tick does not hold the item
            // yet. The arm is refused only if the insert says no (or throws); whether CAF holds the item is read, by its contentId,
            // where it is needed: a natural end, a jump, an unarm. The item carries no id (CAF assigns it).
            if (taken === false) {
                queueHolds(qm, contentId, "arm")
                armRefusedSeq = loadSeq
                note("next: CAF's queue did not take the armed song; the next song is tried again")
                return@runCatching false
            }
            val held = runCatching { (qm.getItems() as Array<dynamic>).size }.getOrDefault(0)
            val cur = runCatching { qm.getCurrentItem()?.itemId }.getOrNull()
            note("next: queue items=$held current=${cur ?: "?"} armed=pending held=pending")
            armedIndex = i; armedNext = t.id; armedItemId = null; armedFromItemId = (cur as? Number)?.toInt()
            true
        }.getOrElse { inSessionFailedQuietly("the queue refused the next item (${it.message})"); false }
    }

    /**
     * A song change: [i] is the song to go to by the viewer's next, previous or a pick from the queue. Inside CAF's media
     * session when it can (the song is armed as the next item and CAF is asked to move to it), as a new load when not.
     */
    private fun changeSong(i: Int, why: String) {
        val d = current ?: return
        d.tracks.getOrNull(i) ?: return
        val st = playerManager.getPlayerState() as String?
        // DEB-9231 — a press for the song already armed uses that item: arming it again removes it and inserts another, both applied late,
        // and the id found meanwhile is the one being removed.
        val alreadyArmed = armedIndex == i && armedNext == d.tracks[i].id
        if (!inSessionOff && armRefusedSeq != loadSeq && loading == 0 && radio == null && st != null && st != "IDLE" && (alreadyArmed || armSong(i))) {
            pendingJump = i
            sessionChangeBegins()
            val contentId = armedContentId() ?: return
            advanceWatch?.cancel()
            advanceWatch = GlobalScope.launch {
                // DEB-9130 — the insert lands a few tens of ms after the arm: the item's CAF id is found now, by its contentId.
                val itemId = findArmed(contentId, "jump", ARM_FIND_MS)
                if (pendingJump != i || armedContentId() != contentId) return@launch   // another change took over meanwhile
                if (itemId == null) {
                    armRefusedSeq = loadSeq
                    note("next: CAF's queue did not take the armed song; the next song is tried again")
                    pendingJump = null
                    loadTrack(i, why = why)
                    return@launch
                }
                armedItemId = itemId
                jumpSeen = false; localNextSent = false
                // DEB-9422 (FR-12) — the request that moves CAF: a QUEUE_NEXT when the armed item is the one right after CAF's current
                // one (always, after an arm; it is the road a sender's Next took on the speaker), a QUEUE_UPDATE {currentItemId} otherwise.
                // The speaker's QUEUE_UPDATE never reached the receiver's own interceptor; whichever goes first, the other follows
                // when nothing was seen within JUMP_RETRY_MS and CAF has not moved.
                val firstIsNext = armedIsAfterCurrent(itemId)
                val ok = sendLocalJump(itemId, asNext = firstIsNext)
                if (!ok) { inSessionFailed("no local request on this framework", i); return@launch }
                delay(JUMP_RETRY_MS)
                if (pendingJump == i && !jumpSeen && cafIsStill()) {
                    note("next: the jump to item $itemId did not reach the interceptor in ${JUMP_RETRY_MS} ms; sent as ${if (firstIsNext) "QUEUE_UPDATE" else "QUEUE_NEXT"}")
                    if (!sendLocalJump(itemId, asNext = !firstIsNext)) { inSessionFailed("no local request on this framework", i); return@launch }
                }
                // DEB-9449 (FR-13) — a real speaker carried out neither local request. A song's natural end is a road seen to work, so the
                // song is ended: CAF finishes the item and enters the armed one itself. The limit of FR-7 counts from this request.
                delay(JUMP_RETRY_MS)
                if (pendingJump == i && !jumpSeen && cafIsStill() && endSongOwn()) {
                    note("next: the jump to item $itemId did not reach the interceptor; the song is ended to move CAF on")
                    delay(JUMP_END_WAIT_MS)
                } else delay(ADVANCE_WAIT_MS - 2 * JUMP_RETRY_MS)
                if (pendingJump != i) return@launch
                inSessionFailed("CAF did not move to the song asked for (${cafNow()}, interceptor ${if (jumpSeen) "saw" else "did not see"} the jump)", i)
            }
            return
        }
        loadTrack(i, why = why)
    }

    /**
     * CAF's queue did not take the song: a new load does, and every change after it in this cast is a new load too. [at] is
     * the song to go to (the armed one, or the one a press asked for).
     */
    private fun inSessionFailed(reason: String, at: Int? = armedIndex ?: pendingJump) {
        inSessionFailedQuietly(reason)
        fallbackAtMs = nowMs()
        val i = at ?: wantedNext()
        if (i == null) musicEnded() else loadTrack(i, why = "error")
    }

    private fun inSessionFailedQuietly(reason: String) {
        inSessionOff = true
        advanceWatch?.cancel(); advanceWatch = null
        pendingJump = null
        note("next: in session gave up: $reason")
    }

    /**
     * FR-1, FR-3 — CAF's queue moved to the item the receiver armed (the song's end, or a jump the receiver asked for). The
     * item is a placeholder: the song's own work is [interceptMusic]'s, here, at the change — the old song's stop first, then
     * its ticket, and the new song's start (CAF holds the session BUFFERING meanwhile). The server never sees two songs.
     */
    private suspend fun advanceInSession(request: dynamic, contentId: String): dynamic {
        // A preload of the placeholder (the PRELOAD interceptor refuses it; a framework that routes it here gets the same answer).
        if (request.type == "PRELOAD") { note("next: the preload of the armed song was refused"); return null }
        val d = current
        val parts = contentId.removePrefix(NEXT_PREFIX).split(':', limit = 2)
        val id = parts.getOrNull(1)
        val i = parts.getOrNull(0)?.toIntOrNull()?.takeIf { d?.tracks?.getOrNull(it)?.id == id } ?: d?.tracks?.indexOfFirst { it.id == id }?.takeIf { it >= 0 }
        if (d == null || !music || i == null) {
            // The queue changed under the armed song (a new load took the cast): what CAF holds is not ours any more.
            GlobalScope.launch { delay(0); if (current != null) inSessionFailed("the armed song ${id ?: "?"} is no longer in the queue", wantedNext()) }
            return null
        }
        // DEB-9130 (FR-5) — nothing is armed or asked for: the receiver already took the road of a new load for this change (the armed
        // item was absent at the end, or its jump failed), and CAF reaches the item late. The change is the new load's, not logged twice.
        if (armedIndex == null && pendingJump == null) { fallbackAtMs = nowMs(); note("next: the armed song was reached after a new load began; ignored"); return null }
        advanceWatch?.cancel(); advanceWatch = null
        armedIndex = null; armedNext = null; armedItemId = null; armedFromItemId = null; pendingJump = null
        note("next: in session ${d.itemId} → $id")
        if (!sessionCheckPending) sessionChangeBegins()
        advanceTaken = !finishSpent; finishSpent = false; advanceAtMs = nowMs()
        stopSession()   // the old song: its stop goes to the server before the new one's start
        endNextUp(); introSkipped = false; qaEnd("load"); qaArmed = false; commandsNarrowed = false
        val data = d.copy(positionMs = null, currentIndex = i, code = "")
        return interceptMusic(request, data, apiFor(d.serverUrl))
    }

    private fun musicEnded() {
        val d = current ?: return
        disarm()
        stopSession()
        runCatching { playerManager.stop() }
        // R359 (FR-R359-5) — the queue rides along only when it fits; the senders hold it from the statuses.
        send(castQueueIfFits(CastReceiverMessage(type = "ended", itemId = d.itemId, title = d.title, kicker = d.kicker, artUrl = d.artUrl, hasNext = false, receiverId = receiverId,
            queue = d.tracks.takeIf { !assembling }, queueIndex = d.queueStart + d.currentIndex, repeat = d.repeat, shuffle = d.shuffle, lyricsOn = if (isHeadless()) null else lyricsOn, headless = headless), json))
        current = null
        idle()
    }

    /** A LOAD the receiver issues to itself for song [i]; [interceptMusic] does the rest. */
    private fun loadTrack(i: Int, positionMs: Long? = null, why: String = "error") {
        val d = current ?: return
        val t = d.tracks.getOrNull(i) ?: return
        note("next: new load ($why)")   // DEB-8090 (FR-5)
        sessionChangeBegins()
        disarm()
        stopSession()
        val data = d.copy(itemId = t.id, title = t.title, kicker = t.artist, artUrl = absolute(t.coverUrl), positionMs = positionMs, currentIndex = i, code = "")
        val req = js("new cast.framework.messages.LoadRequestData()")
        req.media = js("new cast.framework.messages.MediaInformation()")
        req.customData = JSON.parse(json.encodeToString(CastLoadData.serializer(), data))
        req.media.customData = req.customData
        req.autoplay = true
        playerManager.load(req)
    }

    private fun setRepeat(mode: String) { current = current?.copy(repeat = mode); rearm(); sendStatus() }

    private fun setShuffle(on: Boolean) {
        val d = current ?: return
        if (assembling) return   // R359 (FR-R359-4) — the sender's order stands until the whole queue is here (a second at most)
        val cur = d.tracks.getOrNull(d.currentIndex)
        val list = if (on) {
            val rest = d.tracks.filterIndexed { i, _ -> i != d.currentIndex }.shuffled()
            listOfNotNull(cur) + rest
        } else unshuffled.ifEmpty { d.tracks }
        val idx = list.indexOfFirst { it.id == cur?.id }.coerceAtLeast(0)
        current = d.copy(tracks = list, currentIndex = idx, shuffle = on)
        rearm()
        paintNow(); sendStatus()
    }

    private fun toggle() {
        if (!music) return
        showTransport()
        if ((playerManager.getPlayerState() as String) == "PLAYING") playerManager.pause() else playerManager.play()
    }

    private var keyDownAt = 0L
    private var keyHeld = false
    private var lastSeekAt = 0L

    /** FR-286-5 — OK/Enter · Play/Pause toggle; Stop stops; ◀ ▶ previous/next, held = seek 10 s; ▼ lyrics; Back hides only. */
    private fun onKey(ev: KeyboardEvent) {
        if (!music || isHeadless()) return
        when (ev.key) {
            "Enter", " ", "MediaPlayPause", "MediaPlay", "MediaPause" -> { ev.preventDefault(); toggle() }
            "MediaStop" -> { ev.preventDefault(); musicEnded() }
            "MediaTrackNext" -> { ev.preventDefault(); showTransport(); musicNext(byViewer = true) }
            "MediaTrackPrevious" -> { ev.preventDefault(); showTransport(); musicPrevious() }
            "ArrowLeft", "ArrowRight" -> {
                ev.preventDefault()
                val now = nowMs()
                if (!ev.repeat) { keyDownAt = now; keyHeld = false; return }
                if (now - keyDownAt < 450) return
                keyHeld = true
                if (now - lastSeekAt < 250) return
                lastSeekAt = now
                val to = (positionMs + if (ev.key == "ArrowRight") 10_000L else -10_000L).coerceIn(0L, durationMs.coerceAtLeast(0L))
                playerManager.seek(to / 1000.0); showTransport()
            }
            "ArrowDown" -> { ev.preventDefault(); setLyrics(!lyricsOn) }
            "GoBack", "BrowserBack", "Escape", "Backspace" -> { ev.preventDefault(); ev.stopPropagation(); el("np-tr").classList.remove("on"); transportJob?.cancel() }
        }
    }

    private fun onKeyUp(ev: KeyboardEvent) {
        if (!music || isHeadless()) return
        if (ev.key != "ArrowLeft" && ev.key != "ArrowRight") return
        ev.preventDefault()
        if (keyHeld) { keyHeld = false; return }
        showTransport()
        if (ev.key == "ArrowRight") musicNext(byViewer = true) else musicPrevious()
    }

    private fun setLyrics(on: Boolean) {
        lyricsOn = on
        localStorage.setItem(LYRICS_KEY, if (on) "1" else "0")
        paintLyrics(); sendStatus()
    }

    private fun showTransport() {
        if (isHeadless()) return
        el("np-tr").classList.add("on")
        transportJob?.cancel()
        transportJob = GlobalScope.launch { delay(TRANSPORT_MS); el("np-tr").classList.remove("on") }
        paintTransport()
    }

    private fun paintTransport() {
        val playing = runCatching { (playerManager.getPlayerState() as String) == "PLAYING" }.getOrDefault(!paused)
        el("np-tr-g").classList.toggle("play", !playing)
        el("np-tr-t").textContent = "${hms(positionMs)} / ${hms(durationMs)}"
    }

    /** FR-286-5 — cover · Now playing · title · artist · album · year · Next. */
    private fun paintNow() {
        if (isHeadless()) return
        val d = current ?: return
        val t = track() ?: return
        val cover = el("np-cover")
        val c = absolute(t.coverUrl)
        if (c != null) { (cover as? HTMLImageElement)?.src = c; cover.classList.remove("none") } else { (cover as? HTMLImageElement)?.removeAttribute("src"); cover.classList.add("none") }
        el("np-k").textContent = ReceiverStrings.t("music.now_playing")
        el("np-t").textContent = t.title
        el("np-a").textContent = t.artist ?: ""
        el("np-al").textContent = listOfNotNull(t.album, t.year?.toString()).joinToString(" · ")
        val next = nextIndex(byViewer = false)?.takeIf { it != d.currentIndex }?.let { d.tracks.getOrNull(it) }
        el("np-next").textContent = next?.let { "${ReceiverStrings.t("music.up_next")} · ${it.title}" } ?: ""
        paintProgress(); paintLyrics()
    }

    private fun paintProgress() {
        if (isHeadless() || !music) return
        val frac = if (durationMs > 0) (positionMs.toDouble() / durationMs).coerceIn(0.0, 1.0) else 0.0
        el("np-fill").style.width = "${(frac * 1000).toInt() / 10.0}%"
        el("np-pos").textContent = hms(positionMs)
        el("np-dur").textContent = hms(durationMs)
        if (el("np-tr").classList.contains("on")) paintTransport()
    }

    /** FR-286-6 — the current line and two either side, following the receiver's own position. */
    private fun paintLyrics() {
        if (isHeadless() || !music) return
        val lines = lyrics?.synced
        val on = lyricsOn && !lines.isNullOrEmpty()
        el("np-ly").classList.toggle("on", on)
        document.body?.classList?.toggle("ly", on)
        if (!on || lines == null) return
        val cur = lines.indexOfLast { it.tMs <= positionMs + 200 }
        for (k in 0..4) el("ly-$k").textContent = lines.getOrNull(cur - 2 + k)?.line?.ifBlank { "·" } ?: ""
    }

    private fun textStyle(): dynamic {
        val style = js("new cast.framework.messages.TextTrackStyle()")
        style.fontScale = when (subSize) { "S" -> 0.85; "L" -> 1.25; else -> 1.0 }
        style.foregroundColor = "#FFFFFFFF"
        style.backgroundColor = "#00000000"
        style.edgeType = "OUTLINE"
        style.edgeColor = "#000000CC"
        style.fontFamily = "sans-serif"
        return style
    }

    // ── playback events ──
    private fun onTime(ms: Double?) {
        if (sync.armed) return   // DEB-8494 — a TV's sound has no place of ours to keep
        // 312/313 (2026-10-09) — the stop used to be reported at 0 ms: the idle player's last update overwrote the place.
        positionMs = dev.jellystructure.shared.tv.castPositionAfterUpdate(positionMs, ms?.toLong())
        // A speaker's player reports no length for a FLAC; the song's own, from the queue, stands in (289 FR-289-3).
        val said = ((playerManager.getDurationSec() as Double?) ?: 0.0).times(1000).toLong()
        durationMs = if (said > 0) said else track()?.durationMs ?: 0L
        val data = current ?: return
        if (data.radio != null) { durationMs = 0L; return }   // DEB-2660 (FR-11) — a live item: no place, no progress report, no next-up
        if (music) rearm()   // DEB-8090 (FR-2) — the first update of a song that CAF reached inside its session arms what follows
        // DEB-2312 — CAF can stay in BUFFERING after its own load of a direct song while the element plays on and the time
        // advances; no status goes out and the Mac's bar sits at 0:00. The press of play that settles it, once per load.
        val songKey = "${data.itemId}#$loadSeq"
        if (dev.jellystructure.shared.tv.castShouldPressPlay(music, paused, playerManager.getPlayerState() as String?, bufferingFromMs, positionMs, healedKey, songKey)) {
            healedKey = songKey
            note("heal ${data.itemId} play() after the time moved ${positionMs - (bufferingFromMs ?: 0L)}ms under BUFFERING ${stateNote()}")
            runCatching { playerManager.play() }
        }
        // DEB-2456 (FR-R330-7a) — the song's place, on our own channel: once when this load's time is 1 s on, then every 15 s.
        if (dev.jellystructure.shared.tv.castFirstPositionDue(music, loadStartMs, positionMs, positionReportedKey, songKey)) {
            positionReportedKey = songKey
            sendStatus(withQueue = false)
        } else if (dev.jellystructure.shared.tv.castPeriodicPositionDue(music, (playerManager.getPlayerState() as String?) == "PLAYING", lastStatusAtMs, nowMs())) {
            sendStatus(withQueue = false)
        }
        if (music) { if (el("buffering").classList.contains("on")) show("nowplaying"); paintProgress(); paintLyrics() }
        else if (el("loading").classList.contains("on")) show()
        // FR-R245-14 — Skip Intro on the receiver, when the household's setting is Auto.
        val ep = data.episodes.getOrNull(data.currentIndex)
        val iStart = ep?.introStartMs
        val iEnd = ep?.introEndMs
        if (!introSkipped && config?.skipIntro == SkipMode.AUTO && iStart != null && iEnd != null && positionMs in iStart until iEnd) {
            introSkipped = true
            playerManager.seek(iEnd / 1000.0)
        }
        val now = nowMs()
        if (now - lastProgressAt >= PROGRESS_EVERY_MS) {
            lastProgressAt = now
            val vol = systemVolume()   // R357 (FR-R357-3)
            GlobalScope.launch { runCatching { api?.reportProgress(data.itemId, positionMs, paused, vol) } }
        }
        // Next-up card near the end (the receiver owns the countdown; the phone mirrors it). R351 (FR-R351-13) — the
        // credits marker, but never so late that the countdown cannot finish before the end; R384 — with no trusted
        // marker, 1 s before the end (the countdown then runs on past it, onFinished).
        val nextUpAt = nextUpStartMs(durationMs, ep?.creditsStartMs, config?.skipSecs ?: 6)
        if (nextUpJob == null && nextUpCancelledFor != data.itemId && nextUpAt != null && positionMs >= nextUpAt && nextEpisode() != null && config?.autoplayNext != false && config?.skipCredits != SkipMode.OFF) {
            note("nextup at ${positionMs}ms of ${durationMs}ms (credits ${ep?.creditsStartMs ?: "none"})")
            startNextUp()
        }
    }

    private fun onPlayerState() {
        if (sync.armed) return   // DEB-8494 — a TV's sound draws none of our screens and keeps no QoE
        val st = playerManager.getPlayerState() as String
        // DEB-2312 — BUFFERING notes where it began (a real rebuffer starts a fresh count); a settled state clears it.
        if (st == "BUFFERING") { if (bufferingFromMs == null) bufferingFromMs = positionMs } else if (st == "PLAYING" || st == "PAUSED") bufferingFromMs = null
        note("state $st ${stateNote()}")
        qoeState(st)
        when (st) {
            // DEB-3105 (FR-5) — a film's stall draws nothing for its first 2 s (a start or a switch has its own loading view).
            "BUFFERING" -> if (music || radio != null) show("nowplaying", "buffering") else if (!el("loading").classList.contains("on")) drawBufferingLater()
            "PLAYING" -> { sessionChangeSettled(); rearm(); bufferingDrawJob?.cancel(); paused = false; pausedBeat?.cancel(); pausedBeat = null; if (radio != null) show("nowplaying") else if (music) { show("nowplaying"); paintTransport() } else show() }
            // A paused station keeps its tune and its heartbeat (the tune's own); it has no playback session to report progress to.
            "PAUSED" -> if (radio != null) { bufferingDrawJob?.cancel(); paused = true; show("nowplaying") } else { bufferingDrawJob?.cancel(); paused = true; if (music) { show("nowplaying"); showTransport() } else show(); val vol = systemVolume(); GlobalScope.launch { runCatching { api?.reportProgress(current?.itemId ?: return@launch, positionMs, true, vol) } }; beatWhilePaused() }
            "IDLE" -> {}
        }
        if (st == "PAUSED" || st == "IDLE") qaEnd(if (st == "PAUSED") "pause" else "idle")
        sendStatus()
    }

    /**
     * 308 (FR-308-3/-5) — a film's new stream: the counters start again, and an adaptive stream's first variant is
     * seeded with what this receiver measured on its recent plays (`PlaybackConfig.initialBandwidth`, which CAF hands to
     * its player's ABR); with nothing measured the player's own default stands.
     */
    private fun startQoe(itemId: String, t: StreamTicket) {
        finishFrozen(nowMs())
        // A same-item restream keeps the recovery attempt, but each LOAD has its own QoE counters.
        if (qoeItem != itemId) {
            ladderAskedFor = null; recoveryFrom = -1L; frozenCapVideo = null; qoeEverPlayed = false
        }
        if (qoeItem != null) postQoe()
        qoeCounts.reset()
        qoeFrozenFrom = -1L
        qoeItem = itemId; qoeDirect = t.directPlay; qoePlayed = false; qoeSeeking = false; qoeRebufferFrom = -1L; qoeVariantBps = null
        qoeStartFailureStatus = null; qoeStalledBps = null
        frozenLastPosition = positionMs; frozenLastMoveAt = nowMs(); frozenMasterRungs = emptyList()
        // DEB-4541 (FR-9, found on DEB-8639) — a read that fails or comes back empty is asked again at 1, 2, 4 and then every 8 s for a minute: FR-9
        // does nothing on a master it has not read, so one failed read on a cold receiver behind a thin path left the whole play unguarded.
        absolute(t.hlsUrl)?.let { url -> GlobalScope.launch {
            val until = nowMs() + 60_000L
            var wait = 1_000L
            while (ticket === t) {
                val rungs = runCatching { api?.hlsRungBandwidths(url) }.getOrNull().orEmpty()
                if (rungs.isNotEmpty()) { if (ticket === t) frozenMasterRungs = rungs; break }
                if (nowMs() + wait > until) break
                delay(wait); wait = minOf(wait * 2, 8_000L)
            }
        } }
        // 309a0 — this item's start time (load → first frame) and the segment fetches the estimate rests on.
        qoeLoadAt = nowMs(); qoeFirstFrameMs = null; qoeSegments = 0
        runCatching {
            val cfg: dynamic = playerManager.getPlaybackConfig() ?: js("new cast.framework.PlaybackConfig()")
            val seed = t.measuredBandwidthBps?.takeIf { t.adaptive && it > 0 }
            cfg.initialBandwidth = if (seed != null) seed.toDouble() else js("undefined")
            // A variant switch is a new Jellyfin encode (~17 s to its first segment): Shaka steps up only with real
            // headroom, stays down a while once down, and never flaps between rungs faster than an encode can start.
            // Shaka keeps only 10 s ahead by default, so on Stue TV (2026-10-06) a step up to a rung whose encode had not
            // started yet stalled 2.7 s. 40 s ahead covers that start; 10 s behind (not 30) pays for it in memory, and
            // Shaka lowers the goal itself when the device's buffer quota is hit.
            val sc: dynamic = js("({ streaming: {}, manifest: {} })")
            if (t.adaptive) {
                sc.abr = js("({ enabled: true, bandwidthUpgradeTarget: 0.6, bandwidthDowngradeTarget: 0.8, switchInterval: 20 })")
                sc.streaming.bufferingGoal = 40
                sc.streaming.bufferBehind = 10
                // 309 (FR-309-4/-5) — Shaka chooses within the ladder rule: one rung up at a time, down before the buffer
                // runs dry (ReceiverAbr; Shaka's own manager if this framework build won't take the factory).
                ReceiverAbr.oursEncoder = t.encoder == "ours"
                ReceiverAbr.segmentsFetched = { qoeSegments }
                runCatching { sc.abrFactory = ReceiverAbr.factory { line: String -> note(line) } }
                // DEB-8547 (FR-7) — Shaka keeps only the start rung of a TS master (a rung not yet loaded has a guessed mime type); keep the ladder.
                runCatching { val criteria: dynamic = ReceiverAbr.criteriaFactory { line: String -> note(line) }; if (criteria != null) sc.adaptationSetCriteriaFactory = criteria }
                // DEB-3105 (FR-5) — an adaptive play (re)starts at 4 s buffered.
                sc.streaming.rebufferingGoal = CastRecovery.RESUME_BUFFER_SEC
            }
            // DEB-3105 (DEB-3093 FR-3/FR-4) — every HLS load gets the same Shaka request policy,
            // including a single-stream load. Shaka reads timeout and baseDelay in milliseconds.
            val policy = CastRecovery.shakaRetryParameters
            val retry: dynamic = js("({})")
            retry.maxAttempts = policy.maxAttempts; retry.baseDelay = policy.baseDelayMs
            retry.backoffFactor = policy.backoffFactor; retry.fuzzFactor = policy.fuzzFactor; retry.timeout = policy.timeoutMs
            sc.streaming.retryParameters = retry
            sc.manifest.retryParameters = retry
            cfg.shakaConfig = sc
            // 309 (FR-309-13) — count segment fetches: an estimate resting on fewer than 3 is Shaka's own guess.
            // DEB-4692 — Shaka fetches a sideloaded text track through this handler too; that one is not a segment.
            cfg.segmentRequestHandler = { info: dynamic -> if (!authorizeSubtitle(info)) qoeSegments++ }
            playerManager.setPlaybackConfig(cfg)
        }.onFailure { note("no initialBandwidth on this framework: ${it.message}") }
        // DEB-4692 — CAF's own player (MPL) asks for a caption file through this one; Shaka ignores it (CAF's reference:
        // "Not supported by Shaka Player"), which is why the segment handler above does the same. Set on its own, so a
        // framework that refuses it costs only this.
        runCatching {
            val cfg: dynamic = playerManager.getPlaybackConfig() ?: js("new cast.framework.PlaybackConfig()")
            cfg.captionsRequestHandler = { info: dynamic -> authorizeSubtitle(info); Unit }
            playerManager.setPlaybackConfig(cfg)
        }.onFailure { note("DEB-4692: no captionsRequestHandler on this framework: ${it.message}") }
    }

    /**
     * DEB-4692 (DEB-2205 FR-6) — a CAF request for one of this item's own subtitle paths ([ownSubtitleUrls]): the copy this
     * receiver already fetched if there is one, else the server's file with the device token, as every other call of this
     * receiver sends it. True = it was one of them. Any other request is left exactly as it was.
     */
    private fun authorizeSubtitle(info: dynamic): Boolean {
        val url = info?.url as? String ?: return false
        val to = TicketSubtitles.castRequest(url, ownSubtitleUrls, subtitleCopies, serverUrl, token) ?: return false
        info.url = to.url
        if (to.bearer != null) {
            if (info.headers == null) info.headers = js("({})")
            info.headers["Authorization"] = "Bearer ${to.bearer}"
        }
        return true
    }

    /**
     * DEB-4994 (FR-R285-4) — the one place a text subtitle is drawn, whichever way the pick arrived: our `subtitle` command,
     * a phone's or a Mac's CAF `EDIT_TRACKS_INFO`, an older sender, the platform's caption control. Four times a second it
     * reads the track CAF's text-track manager says is active ([activeTextPosition]) and asks [TicketSubtitles.drawStep] what
     * to do: fetch its file ([fetchSubtitle]), draw the cue due at the player's clock, or draw nothing. A restream of the
     * same item starts the loop again and keeps the files already fetched; a new item, another load, or the end of the play
     * stops it and clears the layer.
     */
    private fun startSubtitleLoop(item: String) {
        cueJob?.cancel(); cueJob = null
        cueJob = GlobalScope.launch {
            var shown: Pair<String?, String>? = null
            var lastPosition = -2
            while (subtitleCopiesItem == item && current?.itemId == item) {
                val urls = receiverSubtitles(ticket).filter { it.deliveryMethod != "encode" }.map { absolute(it.url) }
                val position = activeTextPosition()
                // A pick that comes back to a track whose fetch gave up tries it again.
                if (position != lastPosition) { lastPosition = position; urls.getOrNull(position)?.let { subtitleGaveUp -= it } }
                var text: String? = null
                when (val step = TicketSubtitles.drawStep(position, ticket?.burnedSubtitleIndex != null, urls, subtitleCues.keys, subtitleLoading.keys, subtitleGaveUp)) {
                    is TicketSubtitles.DrawStep.Fetch -> fetchSubtitle(step.url, position, item)
                    is TicketSubtitles.DrawStep.Draw -> {
                        val sec = runCatching { (playerManager.getCurrentTimeSec() as Number).toDouble() }.getOrNull()
                        text = sec?.let { activeCueText(subtitleCues[step.url].orEmpty(), (it * 1000).toLong()) }
                    }
                    TicketSubtitles.DrawStep.Clear, TicketSubtitles.DrawStep.Wait -> Unit
                }
                if (text to subSize != shown) { shown = text to subSize; paintCue(text) }
                delay(CUE_TICK_MS)
            }
            paintCue(null)
        }
    }

    /**
     * DEB-4692 (DEB-2205 FR-6: "A request for a track not yet extracted … answers 202 with Retry-After. The client retries in
     * the background and shows the subtitle when it arrives. It never waits on it.") — the file at [url] (text track
     * [position] of [item]), fetched by the receiver itself with its token ([TicketSubtitles.fetch]) and parsed into
     * [subtitleCues]; the loop draws it from the next tick. A new item cancels it.
     */
    private fun fetchSubtitle(url: String, position: Int, item: String) {
        val a = api ?: return
        subtitleLoading[url] = GlobalScope.launch {
            val got = TicketSubtitles.fetch({ a.subtitleAttempt(url) }, { nowMs() }) { delay(it) }
            if (subtitleCopiesItem != item) return@launch
            subtitleLoading.remove(url)
            if (got == null) { subtitleGaveUp += url; note("DEB-4692: subtitle $position never arrived"); return@launch }
            val cues = parseVtt(got.text)
            note("DEB-4994: subtitle $position arrived (${got.text.length} chars${if (got.waited) ", after a wait" else ""}), drawn by the receiver (${cues.size} cues)")
            subtitleCues[url] = cues
        }
    }

    private fun stopCues() {
        cueJob?.cancel(); cueJob = null
        paintCue(null)
    }

    private fun paintCue(text: String?) {
        val box = el("subtitle")
        box.textContent = text ?: ""
        box.classList.toggle("on", !text.isNullOrEmpty())
        box.style.fontSize = when (subSize) { "S" -> "2.4vw"; "L" -> "3.6vw"; else -> "3vw" }
    }

    /** DEB-3105 (FR-5) — the buffering view, drawn only if the wait is still going after [CastRecovery.DRAW_AFTER_MS]. */
    private fun drawBufferingLater() {
        bufferingDrawJob?.cancel()
        bufferingDrawJob = GlobalScope.launch {
            delay(CastRecovery.DRAW_AFTER_MS)
            if ((playerManager.getPlayerState() as String) == "BUFFERING" && !el("loading").classList.contains("on")) show("buffering")
        }
    }

    /** DEB-4637 (DEB-2205 FR-1, FR-5) — wall-clock watch independent of CAF's TIME_UPDATE. */
    private fun watchFrozenPicture() {
        if (current == null || music || radio != null || qoeItem == null || loading > 0) return
        val now = nowMs()
        giveUpUnstartedLoad(now)
        val sampled = runCatching { ((playerManager.getCurrentTimeSec() as Number).toDouble() * 1_000).toLong() }.getOrNull()
            ?: return
        val pos = dev.jellystructure.shared.tv.castPositionAfterUpdate(positionMs, sampled)
        positionMs = pos
        val state = playerManager.getPlayerState() as String?
        val wantsPlay = !paused && state != "PAUSED" && state != "IDLE"
        val recovering = recoverJob?.isActive == true || recoveryFrom >= 0
        if (pos != frozenLastPosition || !wantsPlay || qoeSeeking || recovering || !qoePlayed) {
            finishFrozen(now)
            if (qoeRebufferByWatch && (pos != frozenLastPosition || recovering)) endRebuffer(now)
            frozenLastPosition = pos; frozenLastMoveAt = now
            return
        }
        val ahead = ReceiverAbr.bufferedAheadMs()
        val readyState = ReceiverAbr.readyState()
        val action = castFrozenAction(pos, frozenLastPosition, frozenLastMoveAt, now, ahead, wantsPlay, qoeSeeking, recovering, qoePlayed, readyState)
        if (action == CastFrozenAction.NONE) { finishFrozen(now); if (qoeRebufferByWatch) endRebuffer(now); return }
        if (action == CastFrozenAction.COUNT_DELIVERY) {
            // DEB-5928 — nothing to play past this frame: a delivery wait, whatever `buffered` reads. One wait, never two.
            finishFrozen(now)
            if (qoeRebufferFrom < 0) {
                openRebuffer(frozenLastMoveAt, byWatch = true)
                note("DEB-5928: delivery wait at ${pos}ms, readyState $readyState, ${ahead}ms buffered ahead")
            }
            askLadderOnOpenWait(now)
            return
        }
        if (qoeRebufferByWatch) endRebuffer(now)
        if (action == CastFrozenAction.COUNT_FROZEN || action == CastFrozenAction.RECOVER_FROZEN) {
            if (qoeFrozenFrom < 0) {
                val stats: dynamic = runCatching { playerManager.getStats() }.getOrNull()
                qoeFrozenFrom = frozenLastMoveAt; qoeFrozenPosition = pos; qoeFrozenAhead = ahead
                qoeFrozenRung = ((stats?.height as? Number)?.toInt()?.takeIf { it > 0 }) to
                    (qoeVariantBps ?: (stats?.streamBandwidth as? Number)?.toLong())
                qoeCounts.frozenCount++
                qoeRebufferFrom = -1L  // a picture with buffer is not a delivery rebuffer
            }
        }
        if (action == CastFrozenAction.RECOVER_FROZEN || action == CastFrozenAction.RECOVER_STUCK) {
            finishFrozen(now)
            if (action == CastFrozenAction.RECOVER_STUCK) qoeRebufferFrom = -1L
            if (!recover(if (action == CastFrozenAction.RECOVER_FROZEN) "frozen" else "encoder_stuck")) {
                if (!qoeEverPlayed && qoeStartFailureStatus == null) qoeStartFailureStatus = castStartFailureStatus(false, null)
                stopSession(); failed()
            }
        }
    }

    /**
     * DEB-4541 (FR-9, DEB-8550) — a film LOAD that has no first frame and no media segment 20 s on, on a master with no lower rung, is
     * given up: its failure report (`-1`, which the server's FR-8 turns into a stall hold) goes first, then [recover] asks FR-4's
     * `stall_to_ladder`, once per item. The rest of Shaka's retries (107 s on a copy no cap lets through) is not waited out.
     */
    private fun giveUpUnstartedLoad(now: Long) {
        val item = qoeItem ?: return
        if (qoeLoadAt <= 0 || paused || recoverJob?.isActive == true || recoveryFrom >= 0) return
        val steps = castUnstartedGiveUp(frozenMasterRungs, qoeVariantBps ?: ticket?.startVariantBps, now - qoeLoadAt,
            qoeEverPlayed || qoePlayed || qoeFirstFrameMs != null, qoeSegments, ladderAskedFor == item)
        if (steps.isEmpty()) {
            // The one reason for silence a QA read cannot see from outside: the master's rungs were never read, so FR-9 had nothing to judge.
            if (frozenMasterRungs.isEmpty() && rungsUnreadSaidFor != item && !(qoeEverPlayed || qoePlayed || qoeFirstFrameMs != null) && qoeSegments == 0 &&
                now - qoeLoadAt >= CastRecovery.NO_START_GIVE_UP_MS) {
                rungsUnreadSaidFor = item
                note("DEB-4541 FR-9: ${now - qoeLoadAt} ms after the LOAD with no first frame and no segment, but the master's rungs are not read — nothing to judge yet")
            }
            return
        }
        note("DEB-4541 FR-9: no first frame and no segment ${now - qoeLoadAt} ms after the LOAD, no lower rung — failure report, then a ladder")
        qoeStartFailureStatus = castStartFailureStatus(false, null)
        // [recover] posts the report (with the failure) and waits for its answer before it asks.
        if (!recover("stall_to_ladder")) qoeStartFailureStatus = null
    }

    private fun finishFrozen(now: Long) {
        if (qoeFrozenFrom < 0) return
        val duration = (now - qoeFrozenFrom).coerceAtLeast(1_000L)
        qoeCounts.frozenMs += duration
        val after = (qoeFrozenFrom - qoeLoadAt - (qoeFirstFrameMs ?: 0L)).coerceAtLeast(0)
        qoeCounts.stalls += QoeStall(
            afterFirstFrameMs = after, positionMs = qoeFrozenPosition, bufferedMs = qoeFrozenAhead,
            durationMs = duration, phase = if (after < 10_000L) "start" else "mid", cause = QoeStallCause.FROZEN_WITH_BUFFER,
            bufferAheadMs = qoeFrozenAhead, variantBps = qoeFrozenRung.second,
            rungHeight = qoeFrozenRung.first, rungBps = qoeFrozenRung.second,
        )
        qoeFrozenFrom = -1L
        postQoe()
    }

    /**
     * DEB-3105 (DEB-3093 FR-9, FR-6) — the stream failed after its first picture: ask the server for it again at the place it stopped,
     * fetch the start of the new one, and only then LOAD it. Our encoder is asked first (FR-2 restarts its job), Jellyfin's stream second;
     * a failed call or fetch is asked again at 1, 2, 4 and 8 s. CAF resets its player on a LOAD, so unlike Android this cannot keep the
     * old stream playing behind the picture: the failed stream has nothing left to keep, and the view shows nothing for the first 2 s
     * (FR-5). True = a recovery is under way (or was started by the event that came first), so the caller does not end the cast.
     */
    private fun recover(reason: String = "encoder_failed"): Boolean {
        if (recoverJob?.isActive == true) return true
        val d = current ?: return false
        val t = ticket ?: return false
        val a = api ?: return false
        // A delivery stall asks for a new ladder even when the failed path was Jellyfin's single stream.
        val toLadder = reason == "stall_to_ladder"
        // DEB-5928, DEB-8651 — a freeze and an error after the first picture take the same steps per item on any stream.
        val froze = reason == "frozen" || reason == "encoder_stuck"
        val step = when {
            toLadder -> CastRecoveryStep.OURS_AGAIN
            froze -> castFrozenRecoveryStep(oursAskedAgainFor == d.itemId, jellyfinAskedFor == d.itemId)
            else -> castRecoveryStep(oursAskedAgainFor == d.itemId, jellyfinAskedFor == d.itemId)
        }
        if (step == CastRecoveryStep.GIVE_UP) return false
        if (toLadder) ladderAskedFor = d.itemId
        else if (step == CastRecoveryStep.JELLYFIN) { jellyfinAskedFor = d.itemId; notOursFor = d.itemId }
        else oursAskedAgainFor = d.itemId
        val at = positionMs
        val stats: dynamic = runCatching { playerManager.getStats() }.getOrNull()
        recoveryFrom = nowMs(); recoveryReason = reason
        recoveryRung = ((stats?.height as? Number)?.toInt()?.takeIf { it > 0 }) to qoeVariantBps
        if (froze) {
            val cap = castFrozenVideoCap(frozenMasterRungs, recoveryRung.second ?: t.startVariantBps, capabilities().maxVideoBitrate)
            frozenCapVideo = frozenCapVideo?.let { minOf(it, cap) } ?: cap
        }
        recoveryAfterFirstFrameMs = (recoveryFrom - qoeLoadAt - (qoeFirstFrameMs ?: 0L)).coerceAtLeast(0)
        // DEB-8651 — the first ask for a stream Jellyfin served names the bandwidth that failed, so the server answers with our ladder.
        val belowBps = if (toLadder) null else castRestreamBelowBps(step, t.encoder, recoveryRung.second ?: rebufferPlayingBps())
        note("DEB-4637 FR-5: recovery $reason at ${at}ms — asking ${if (step == CastRecoveryStep.JELLYFIN) "Jellyfin" else "our encoder"} for it again")
        // The QoE route writes stalledBps before it replies. The ladder ask waits for that write.
        val qoePost = postQoe()
        val sub = t.burnedSubtitleIndex ?: -1
        val audio = t.audioStreamIndex
        val then = activeTextPosition()
        recoverJob = GlobalScope.launch {
            if (toLadder) qoePost?.join()
            val draw = launch { delay(CastRecovery.DRAW_AFTER_MS); show("buffering") }
            var misses = 0
            while (true) {
                val got = try {
                    val caps = capabilities().let { c -> frozenCapVideo?.let { c.copy(maxVideoBitrate = it) } ?: c }
                    val nt = a.restream(d.itemId, sub, at, caps, audio, notOurEncoder = !toLadder && d.itemId == notOursFor, belowBandwidthBps = belowBps)
                    if (!nt.directPlay) absolute(nt.hlsUrl)?.let { a.warmHlsStart(it, nt.startVariantBps, at) }
                    nt
                } catch (e: CancellationException) { throw e } catch (e: Throwable) { note("DEB-3105 FR-9: the replacement failed (${e.message})"); null }
                if (got != null) {
                    note("DEB-4637 FR-5: the replacement's encoder is ${got.encoder ?: "unknown"}${belowBps?.let { " (asked below $it bps)" } ?: ""}")
                    recoveredTicket = got
                    pendingRestream = Triple(sub, audio, then)
                    val req = js("new cast.framework.messages.LoadRequestData()")
                    req.media = js("new cast.framework.messages.MediaInformation()")
                    req.customData = JSON.parse(json.encodeToString(CastLoadData.serializer(), d.copy(positionMs = at, code = "")))
                    req.media.customData = req.customData
                    req.autoplay = !paused
                    playerManager.load(req)
                    return@launch
                }
                misses++
                val wait = castRecoveryRetryMs(misses)
                if (wait == null) { draw.cancel(); recoveryFrom = -1L; if (!qoeEverPlayed && qoeStartFailureStatus == null) qoeStartFailureStatus = castStartFailureStatus(false, null); stopSession(); failed(); return@launch }
                delay(wait)
            }
        }
        return true
    }

    /** DEB-3105 (FR-8) — the recovered stream is moving: one `recovery` entry when the picture stopped for a second or more. */
    private fun finishRecovery() {
        if (recoveryFrom < 0 || recoverJob?.isActive == true) return
        val duration = (nowMs() - recoveryFrom).coerceAtLeast(0)
        recoveryFrom = -1L
        note("DEB-3105 FR-9: recovered ($recoveryReason) after $duration ms")
        if (duration < 1_000L) return
        qoeCounts.stalls += QoeStall(
            afterFirstFrameMs = recoveryAfterFirstFrameMs, positionMs = positionMs, bufferedMs = 0, durationMs = duration,
            phase = if (recoveryAfterFirstFrameMs < 10_000L) "start" else "mid", variantBps = qoeVariantBps, cause = QoeStallCause.RECOVERY,
            bufferAheadMs = 0, rungHeight = recoveryRung.first, rungBps = recoveryRung.second, reason = recoveryReason,
        )
        postQoe()
    }

    /** 308 (FR-308-5) — a delivery wait opens at [from]; [byWatch] = DEB-5928's frozen watch saw it before CAF said `BUFFERING`. */
    private fun openRebuffer(from: Long, byWatch: Boolean) {
        qoeRebufferFrom = from
        qoeRebufferByWatch = byWatch
        qoeRebufferPosition = positionMs
        qoeRebufferAhead = ReceiverAbr.bufferedAheadMs()
        val stats: dynamic = runCatching { playerManager.getStats() }.getOrNull()
        qoeRebufferRung = ((stats?.height as? Number)?.toInt()?.takeIf { it > 0 }) to
            (qoeVariantBps ?: (stats?.streamBandwidth as? Number)?.toLong())
    }

    /** The delivery wait open since [qoeRebufferFrom], closed at [now], as the stall it is. */
    private fun rebufferStall(now: Long): QoeStall {
        val after = (qoeRebufferFrom - qoeLoadAt - (qoeFirstFrameMs ?: 0L)).coerceAtLeast(0)
        return QoeStall(
            afterFirstFrameMs = after, positionMs = qoeRebufferPosition, bufferedMs = qoeRebufferAhead,
            durationMs = (now - qoeRebufferFrom).coerceAtLeast(0), phase = if (after < 10_000L) "start" else "mid",
            cause = QoeStallCause.BUFFER_EMPTY, bufferAheadMs = qoeRebufferAhead,
            variantBps = qoeRebufferRung.second, rungHeight = qoeRebufferRung.first, rungBps = qoeRebufferRung.second,
        )
    }

    private fun rebufferPlayingBps(): Long? = qoeRebufferRung.second ?: ticket?.startVariantBps ?: frozenMasterRungs.singleOrNull()

    /** 308 (FR-308-5) — the delivery wait, if one is open, ends at [now]: counted, recorded as a stall of a second or more, and asked about (DEB-4541 FR-4). */
    private fun endRebuffer(now: Long) {
        if (qoeRebufferFrom < 0) return
        val duration = (now - qoeRebufferFrom).coerceAtLeast(0)
        if (qoeFrozenFrom < 0) {
            qoeCounts.rebuffers++; qoeCounts.rebufferMs += duration
        }
        if (duration >= 1_000L && qoeFrozenFrom < 0) {
            qoeCounts.stalls += rebufferStall(now)
            val playingBps = rebufferPlayingBps()
            val ask = castShouldAskForLadder(frozenMasterRungs, playingBps, qoeCounts.stalls, ladderAskedFor == qoeItem)
            // The existing handover fact is written synchronously by the QoE route, including for a video copy.
            if (ask) qoeStalledBps = playingBps?.takeIf { it > 0 }
            // DEB-5927 (FR-7) — a delivery stall caps the play one rung down at once, when the master has a rung below.
            ReceiverAbr.onStall()
            qoeRebufferFrom = -1L; qoeRebufferByWatch = false
            postQoe()
            if (ask) recover("stall_to_ladder")
        }
        qoeRebufferFrom = -1L; qoeRebufferByWatch = false
    }

    /**
     * DEB-5928 (DEB-4541 FR-4) — a delivery wait still open at 4 s on a rung with no lower choice asks for a ladder now, as a stall of
     * the length it has reached; the rest of the wait is the recovery's own entry. Returns true when it asked.
     */
    private fun askLadderOnOpenWait(now: Long): Boolean {
        if (qoeRebufferFrom < 0 || qoeFrozenFrom >= 0) return false
        val open = rebufferStall(now)
        if (open.durationMs < 4_000L) return false
        if (!castShouldAskForLadder(frozenMasterRungs, rebufferPlayingBps(), qoeCounts.stalls + open, ladderAskedFor == qoeItem)) return false
        endRebuffer(now)
        return true
    }

    /** 308 (FR-308-5) — a stall after the first frame, not one a seek asked for, counts as a rebuffer. */
    private fun qoeState(st: String) {
        if (qoeItem == null || music) return
        when (st) {
            "BUFFERING" -> if (qoePlayed && !qoeSeeking && qoeRebufferFrom < 0 && qoeFrozenFrom < 0) openRebuffer(nowMs(), byWatch = false)
            "PLAYING" -> {
                endRebuffer(nowMs())
                if (!qoePlayed && qoeFirstFrameMs == null && qoeLoadAt > 0) qoeFirstFrameMs = (nowMs() - qoeLoadAt).coerceAtLeast(0)   // 309a0
                qoePlayed = true; qoeEverPlayed = true; qoeSeeking = false
                finishRecovery()
            }
            else -> if (st == "PAUSED") qoeRebufferFrom = -1L
        }
    }

    /** 308 (FR-308-5) — CAF's `BITRATE_CHANGED`: the player moved to another variant; reported at once. */
    private fun onBitrate(totalBitrate: Double?) {
        if (qoeItem == null || music) return
        val bps = totalBitrate?.toLong()?.takeIf { it > 0 } ?: return
        val was = qoeVariantBps
        if (was != null && bps != was) { if (bps < was) qoeCounts.down++ else qoeCounts.up++ }
        qoeVariantBps = bps
        if (was != null && bps != was) postQoe()
    }

    /** 308 (FR-308-5) — the receiver reports like every other player: at a switch and when its stream ends. */
    private fun postQoe(): Job? {
        val a = api ?: return null
        val report = buildQoeReport() ?: return null
        return GlobalScope.launch { runCatching { a.postPlaybackQoe(report) } }
    }

    private fun buildQoeReport(): PlaybackQoeReport? {
        val item = qoeItem ?: return null
        val stats: dynamic = runCatching { playerManager.getStats() }.getOrNull()
        fun num(v: dynamic): Double? = (v as? Number)?.toDouble()?.takeIf { !it.isNaN() && it > 0 }
        val report = PlaybackQoeReport(
            itemId = item,
            droppedFrames = num(stats?.droppedFrames)?.toInt() ?: 0,
            rebufferCount = qoeCounts.rebuffers,
            rebufferMs = qoeCounts.rebufferMs,
            frozenCount = qoeCounts.frozenCount,
            frozenMs = qoeCounts.frozenMs,
            // 309 (FR-309-13) — no estimate until it rests on 3 segment fetches (before that it is Shaka's default).
            bandwidthEstimateBps = num(stats?.estimatedBandwidth)?.toLong()?.takeIf { qoeSegments >= 3 },
            bandwidthSamples = qoeSegments,
            firstFrameMs = qoeFirstFrameMs,
            directPlay = qoeDirect,
            variantSwitchesDown = qoeCounts.down,
            variantSwitchesUp = qoeCounts.up,
            variantBandwidthBps = qoeVariantBps ?: num(stats?.streamBandwidth)?.toLong(),
            variantHeight = num(stats?.height)?.toInt(),
            stalls = qoeCounts.stalls.takeLast(20),
            perItem = true,
            startFailureStatus = qoeStartFailureStatus,
            stalledBps = qoeStalledBps,
        )
        return report
    }

    private fun nextEpisode(): CastEpisode? {
        val d = current ?: return null
        return d.episodes.getOrNull(d.currentIndex + 1)
    }

    /** DEB-8666 (FR-4) — the caster's own count, from the config loaded with the sender's device token; 10 until it is. */
    private fun stillWatchingEpisodes(): Int = config?.stillWatchingEpisodes ?: dev.jellystructure.shared.tv.STILL_WATCHING_EPISODES

    private fun startNextUp() {
        val next = nextEpisode() ?: return
        val secs = config?.skipSecs ?: 6
        // R343 (FR-R343-8) — in a shuffle the next entry is not the next in order, and the card says so.
        el("nu-k").textContent = ReceiverStrings.t(if (current?.episodesShuffled == true) "player.up_next_shuffled" else "player.up_next"); el("nu-t").textContent = next.title
        el("nextup").classList.add("on")
        // DEB-8650 (DEB-5843 FR-6) — an item with no credits marker ends under its countdown, and CAF drops the media session
        // of an ended item: the PLAY of an old phone or a TV remote then gets INVALID_MEDIA_SESSION_ID from CAF itself and never
        // reaches the interceptor. When the ask is due and the end is nearer than the countdown, the item is held paused short of
        // its end (the countdown runs on over it, the ask then finds a session); the item's stop is the one the answer sends.
        if (!finishedUnderNextUp && durationMs > 0 && durationMs - positionMs < secs * 1_000L && stillWatching.askIsDue(nowMs(), stillWatchingEpisodes())) {
            pauseOwn()
            note("held paused ${durationMs - positionMs}ms short of the end: the ask is due")
        }
        nextUpJob = GlobalScope.launch {
            var left = secs
            while (left > 0) {
                nextUpLeft = left
                el("nu-c").textContent = ReceiverStrings.t("receiver.starts_in", left)
                send(CastReceiverMessage(type = "nextup", nextupSecs = left, nextTitle = next.title, receiverId = receiverId))
                delay(1_000)
                left--
            }
            // DEB-5843 (FR-6) — three unattended episodes and 90 quiet minutes: ask instead of loading the next.
            if (stillWatching.decide(nowMs(), stillWatchingEpisodes())) { askStillWatching(next); return@launch }
            el("nextup").classList.remove("on")
            loadNext()
        }
    }

    /**
     * DEB-5843 (FR-6, FR-7) — pause the item if it still plays (one that ended under the countdown has nothing to pause), keep the
     * card with its words changed and no buttons, and tell the senders (`still_watching`). A PLAY or a sender's next continues,
     * [cancelNextUp] and 30 minutes unanswered end at the idle view.
     */
    private fun askStillWatching(next: CastEpisode) {
        if (!finishedUnderNextUp) pauseOwn()
        stillAsk = true
        nextUpLeft = null
        el("nu-k").textContent = ReceiverStrings.t("player.still_watching"); el("nu-t").textContent = next.title
        el("nu-c").textContent = ReceiverStrings.t("receiver.still_watching_hint")
        el("nextup").classList.add("on")
        note("still watching? asked (${current?.itemId})")
        sendStatus()
        stillAskJob = GlobalScope.launch {
            delay(dev.jellystructure.shared.tv.STILL_WATCHING_CLOSE_MS)
            if (!stillAsk) return@launch
            note("still watching? unanswered: the cast ends")
            val stopped = finishedUnderNextUp   // its stop went out at the end
            endNextUp()
            if (!stopped) stopSession()
            endedHere()
        }
    }

    /** The countdown, if one runs, is over: no card, no seconds, nothing left to finish. */
    private fun endNextUp() {
        nextUpJob?.cancel(); nextUpJob = null; nextUpLeft = null; finishedUnderNextUp = false
        stillAsk = false; stillAskJob?.cancel(); stillAskJob = null   // DEB-5843 — an answered or replaced ask is over
        el("nextup").classList.remove("on")
    }

    private fun cancelNextUp() {
        val finished = finishedUnderNextUp
        val asked = stillAsk
        if (nextUpJob != null) nextUpCancelledFor = current?.itemId
        endNextUp()
        // R384 (FR-R384-3) — cancelled after the film already ended: what its end would have done without a countdown.
        // DEB-5843 (FR-6) — and a cancel of the ask ends at the idle view too; a paused item's session is stopped where it is.
        if (finished || asked) { if (!finished) stopSession(); endedHere(); return }
        send(CastReceiverMessage(type = "status", itemId = current?.itemId, title = current?.title, kicker = current?.kicker, artUrl = current?.artUrl, seriesName = current?.seriesName, hasNext = nextEpisode() != null, receiverId = receiverId))
    }

    /** FR-R245-15 — a film's end with nothing to play after it: *ended* to the senders, and the idle view. */
    private fun endedHere() {
        send(CastReceiverMessage(type = "ended", itemId = current?.itemId, title = current?.title, kicker = current?.kicker, artUrl = current?.artUrl, seriesName = current?.seriesName, hasNext = nextEpisode() != null, receiverId = receiverId))
        idle()
    }

    private fun loadNext() = loadEpisode(+1)

    /** The episode [step] places from this one in the list the sender handed over (+1 next, −1 previous, R354). */
    private fun loadEpisode(step: Int) {
        val d = current ?: return
        val next = d.episodes.getOrNull(d.currentIndex + step) ?: return
        val stopped = finishedUnderNextUp   // R384 — its stop went out at the end; a second one would end the next start
        endNextUp()
        if (!stopped) stopSession()
        // R343 — Start over belongs to the sender's first load only; the next episode is an ordinary play.
        // DEB-8622 (FR-1, FR-4) — the item's own numbers, date and poster come with it; a part the entry does not know is not carried over from
        // the episode before, and the poster, like the still, is never lost while a previous one is known.
        val at = d.currentIndex + step
        val data = d.copy(
            itemId = next.id, title = next.title, kicker = next.kicker, artUrl = next.stillUrl ?: d.artUrl, positionMs = null, currentIndex = at, code = "", startOver = false,
            seriesName = next.seriesName ?: d.seriesName, season = next.season, episode = next.episode, year = next.year, airDate = next.airDate,
            posterUrl = castEpisodePoster(d.episodes, at, d.posterUrl),
        )
        val req = js("new cast.framework.messages.LoadRequestData()")
        req.media = js("new cast.framework.messages.MediaInformation()")
        req.customData = JSON.parse(json.encodeToString(CastLoadData.serializer(), data))
        req.media.customData = req.customData
        req.autoplay = true
        playerManager.load(req)
    }

    private fun onFinished(endedReason: String?) {
        if (sync.armed) return   // DEB-8494 — the TV is told (a FINISHED report) and decides; the receiver does not move on
        if (current == null) return   // R299 — already reported as failed
        // 289 (FR-289-1) — a new LOAD took the player. That is neither an end nor a failure: `current` is already
        // the new item, so a stop sent from here stopped THAT one on the server (which then ended the session the
        // load was about to play), and the "failed" that followed emptied the receiver. Next, Previous, a song
        // picked from the queue, an album started over another and a film's track change all ended in silence.
        // Compared as text: a constant this framework build lacks would be `undefined`, and equal to no reason.
        // The same while a LOAD is being prepared, whatever reason this framework build gives.
        if (endedReason == "INTERRUPTED") return
        // R297 (FR-R297-2) — only a real end moves on. An error used to walk the whole queue, ~2 s an episode.
        val reachedEnd = endedReason == null || endedReason == cast.framework.events.EndedReason.END_OF_STREAM
        if (music) {
            // DEB-8090 (FR-1) — the old song's own finish, arriving after CAF's queue moved on to the next (whatever the reason it
            // gives: a jump says SKIPPED): `current` is the new song already, and this is neither its end nor a failure.
            if (advanceTaken && nowMs() - advanceAtMs < ADVANCE_FINISH_MS) { advanceTaken = false; return }
            // …and the finish of an item that failed after the receiver took the road of a new load.
            if (!reachedEnd && nowMs() - fallbackAtMs < ADVANCE_FINISH_MS) return
            // The song reached its end with the next one armed in CAF's queue: CAF moves to it (the LOAD interceptor then takes
            // the song through [advanceInSession]). If it does not within a few seconds, the song is loaded as before.
            // A jump the receiver asked for: the song it leaves reports whatever reason CAF gives (SKIPPED, END_OF_STREAM in a race).
            if (pendingJump != null) return
            if (reachedEnd && loading == 0 && armedIndex != null && !inSessionOff && radio == null) {
                val at = armedIndex!!
                // DEB-8090 (FR-7, FR-8) — CAF's queue is read at once: an armed item it does not hold is a change it cannot make, and the
                // next song loads with no wait (the road stays on; the next song's arm is tried again). One it holds is waited for, 1 s.
                // DEB-9130 — held means an item after the current one carries the armed contentId; its CAF id is read here, not at the arm.
                val qm = queueManager()
                val heldId = if (qm == null) null else queueHolds(qm, armedContentId() ?: "", "natural end")
                    ?: queueEntered(qm, armedContentId() ?: "")?.also { note("next: queue current=$it is the armed song (natural end)") }
                if (heldId == null) { loadTrack(at, why = "error"); return }
                armedItemId = heldId
                sessionChangeBegins()
                finishSpent = true
                advanceWatch?.cancel()
                advanceWatch = GlobalScope.launch { delay(ADVANCE_WAIT_MS); inSessionFailed("no LOAD came for the armed song", at) }
                return
            }
        }
        if (loading > 0) return
        if (radio != null) { radioFinished(reachedEnd); return }   // DEB-2660 (FR-11)
        // R384 (FR-R384-3) — a film's end with the next episode to autoplay: the countdown runs its whole length over
        // the finished picture (started here when the last second was never seen), then the next episode. The end
        // used to cancel it and load the next one at once — with the card 1 s before the end, there was no countdown.
        if (!music && reachedEnd && nextEpisode() != null && nextUpCancelledFor != current?.itemId && config?.autoplayNext != false && config?.skipCredits != SkipMode.OFF) {
            if (!finishedUnderNextUp) stopSession()
            finishedUnderNextUp = true
            if (nextUpJob == null) startNextUp()
            note("finished under the countdown (${nextUpLeft ?: config?.skipSecs ?: 6} s left)")
            return
        }
        // DEB-3105 (DEB-3093 FR-9, FR-6) — a film's stream that failed after its first picture is asked for again, our encoder
        // first and Jellyfin second, before the cast ends on the error screen.
        if (castShouldRecover(music, radio != null, reachedEnd, qoePlayed, true) && recover()) return
        endNextUp()
        stopSession()
        // 286 (FR-286-4) — a song's end: the next by repeat's rule; the queue's end is the idle view.
        if (music) { if (reachedEnd) musicNext(byViewer = false) else failed(); return }
        // R299 (FR-R299-1) — a load that failed is not an end. The phone used to read "ended" with no
        // media session as R245's "Lost contact… it may still be playing", every clause of it false.
        if (!reachedEnd) { failed(); return }
        // FR-R245-15 — ended is literally the idle view.
        endedHere()
    }

    /** R299 (FR-R299-1) — the item could not be played here; the phone says so and offers itself. */
    private fun failed() {
        val d = current ?: return
        send(CastReceiverMessage(type = "failed", itemId = d.itemId, title = d.title, kicker = d.kicker, artUrl = d.artUrl, receiverId = receiverId))
        // Said once. CAF reports a failed load on ERROR and again on MEDIA_FINISHED(ERROR); with the
        // item forgotten here, the second path finds nothing to stop or report (seen live: two
        // "stopped at 0ms" on one failed cast).
        current = null
        disarm()
        idle()
    }

    private fun stopSession() {
        val d = current ?: return
        // DEB-2660 (FR-11) — a station has a tune, not a playback session: closing it is the stop.
        if (d.radio != null) { radioTune.stopInBackground(); return }
        val a = api ?: return
        val pos = positionMs
        sessionOpen = false
        finishFrozen(nowMs())
        // DEB-5929 (FR-6) — an item that never reached a first frame holds its report and stop until the backend answers.
        if (qoeStartFailureStatus != null) {
            val report = buildQoeReport()
            qoeItem = null
            if (report != null) { holdFailedStart(a, report, d.itemId, pos); return }
        }
        postQoe(); qoeItem = null
        GlobalScope.launch { runCatching { a.stopPlayback(d.itemId, pos) } }
    }

    /** DEB-5929 (FR-6) — the failed start's final report, then its stop, each sent again until answered ([CastHeldPosts]). */
    private fun holdFailedStart(a: TvApiClient, report: PlaybackQoeReport, itemId: String, pos: Long) {
        val held = CastHeldPosts(nowMs())
        heldStarts[held] = itemId
        if (recoverJob?.isActive == true && current?.itemId == itemId) held.dropStop()   // a restream of this item is already under way: its LOAD is the new play
        GlobalScope.launch {
            try {
                while (true) {
                    when (val step = held.step(nowMs())) {
                        CastHeldStep.Done -> break
                        is CastHeldStep.Wait -> delay(step.ms)
                        is CastHeldStep.Send -> {
                            val status = if (step.kind == CastHeldKind.REPORT) a.postPlaybackQoeStatus(report) else a.stopPlaybackStatus(itemId, pos)
                            held.sent(step.kind, status, nowMs())
                        }
                    }
                }
            } finally { heldStarts.remove(held) }
        }
    }

    /**
     * 289 (FR-289-2) — the item a sender's new LOAD replaces, reported as stopped where it was. When the new item is
     * the same one (a song started again), the stop is awaited: the server reads a stop that arrives after the new
     * start as the viewer having left, and ends the new session (180's FR-180-3). An item whose stop was already sent
     * (it ended, it failed) is not stopped twice — for the same reason.
     */
    private suspend fun replaced(byItemId: String) {
        val d = current ?: return
        val a = api ?: return
        if (!sessionOpen) return
        sessionOpen = false
        finishFrozen(nowMs())
        postQoe(); qoeItem = null
        val pos = positionMs
        if (d.itemId == byItemId) runCatching { a.stopPlayback(d.itemId, pos) }
        else GlobalScope.launch { runCatching { a.stopPlayback(d.itemId, pos) } }
    }

    // ── phone → receiver ──
    private fun onCommand(raw: String, senderId: String? = null) {
        if (sync.armed) return   // DEB-8494 — no music or film command applies to a TV's sound
        val cmd = runCatching { json.decodeFromString(CastCommand.serializer(), raw) }.getOrNull() ?: return
        stillWatching.onInput(nowMs())   // DEB-5843 (FR-2) — a person sent it
        // R359 (FR-R359-3) — the rest of a long queue; it may come before its LOAD has been taken up.
        if (cmd.type == "queue_part") { onQueuePart(cmd); return }
        // R359 (FR-R359-4) — an edit's places are the whole queue's: while it is still arriving, the edit waits for it.
        if (music && assembling && cmd.type in DEFERRED_WHILE_ARRIVING) { if (deferred.size < MAX_WAITING_PARTS) deferred += raw; return }
        // R380 (FR-R380-7) — what the command means is :shared's castChannelStep, the same reading the Android TV app
        // uses; this receiver only carries it out.
        val d = current
        val musicNow = if (music && d != null) CastChannelMusic(d.tracks, d.currentIndex, d.itemId, d.queueStart) else null
        when (val step = castChannelStep(cmd, musicNow, qaArmed)) {
            CastChannelStep.Ignore -> Unit
            CastChannelStep.QaHold -> qaHold(senderId)
            CastChannelStep.QaRelease -> { qaEnd("release"); qaReply(senderId) }
            CastChannelStep.QaProbe -> qaReply(senderId)
            is CastChannelStep.QueuePart -> onQueuePart(step.command)
            // R369 (dev review item 4c) — a sender's next/prev/play_at for a song that is no longer playing is dropped
            // (two nexts on two paths skip once); the status that follows says where the queue is.
            CastChannelStep.Stale -> { note("${cmd.type} dropped: stale"); sendStatus() }
            // R356 (FR-R356-8) — asked: for music the answer carries the whole queue (an installed sender older than
            // R356 asks `status` on every resume; a newer one asks `get_queue` when it missed a revision).
            is CastChannelStep.Status -> { if (step.full) fullDue = true; sendStatus() }
            CastChannelStep.MusicNext -> musicNext(byViewer = true)
            CastChannelStep.MusicPrevious -> musicPrevious()
            is CastChannelStep.PlayAt -> changeSong(step.index, "error")
            is CastChannelStep.QueueEdited -> { current = d?.copy(tracks = step.tracks, currentIndex = step.currentIndex); rearm(); paintNow(); sendStatus() }
            is CastChannelStep.Repeat -> { setRepeat(step.mode); paintNow() }
            is CastChannelStep.Shuffle -> setShuffle(step.on)
            is CastChannelStep.Lyrics -> setLyrics(step.on)
            is CastChannelStep.SubSize -> { subSize = step.size; playerManager.setTextTrackStyle(textStyle()); sendStatus() }
            CastChannelStep.EpisodeNext -> loadNext()
            CastChannelStep.NextUpCancel -> cancelNextUp()
            CastChannelStep.NextUpPlay -> loadNext()   // loadEpisode ends the countdown (R384: and knows a finished film's stop went out)
            // R285 (FR-R285-4) / R291 (FR-R291-4) — a stream whose master lists every track as a rendition switches
            // in place; one that does not (and every picture subtitle) is still a restream.
            is CastChannelStep.Audio -> onAudioPick(step.index)
            is CastChannelStep.Subtitle -> when (val pick = receiverSubPick(ticket, step.index)) {
                ReceiverSubPick.Nothing -> Unit
                is ReceiverSubPick.Burn -> reload(pick.streamIndex, ticket?.audioStreamIndex, thenShow = -1)
                is ReceiverSubPick.Text ->
                    if (pick.unburnFirst) reload(-1, ticket?.audioStreamIndex, thenShow = step.index)
                    else { setActiveText(step.index); sendStatus() }
            }
        }
    }

    /**
     * R291 (FR-R291-4) — "audio [index]" from a sender. On a stream whose master lists every track as a rendition
     * (`audio_renditions`, this server's own `composeMaster`) the pick is a rendition selection: the picture keeps
     * playing, nothing is negotiated, and a burned-in subtitle stays burned in (FR-R291-5) because nothing reloads.
     * On every other stream it is R285's restream, exactly as before.
     *
     * FR-R291-4's rule — a platform that cannot falls back to the restream and says so, never silently: a rendition
     * this framework build does not list (no `AudioTracksManager`, or Shaka parsed no `EXT-X-MEDIA` for it) is
     * reloaded instead, with the reason on the log channel.
     */
    private fun onAudioPick(index: Int) {
        val t = ticket
        when (val pick = receiverAudioPick(t, index, selectedAudioPosition())) {
            ReceiverAudioPick.Nothing -> Unit
            is ReceiverAudioPick.Rendition ->
                if (selectRendition(pick.position)) { activeRendition = pick.position; sendStatus() }
                else t?.audio?.getOrNull(index)?.let { reload(t.burnedSubtitleIndex ?: -1, it.index, thenShow = activeTextPosition()) }
            is ReceiverAudioPick.Restream -> reload(t?.burnedSubtitleIndex ?: -1, pick.streamIndex, thenShow = activeTextPosition())
        }
    }

    /**
     * R291 (FR-R291-2) — make the rendition named `a{position}` (or `a{position} {label}`) active through CAF's own
     * `AudioTracksManager`, which lists what Shaka parsed from the composed master. False when there is no such
     * track, so [onAudioPick] restreams instead.
     */
    private fun selectRendition(position: Int): Boolean = runCatching {
        val manager = playerManager.getAudioTracksManager()
        val tracks = manager?.getTracks()
        val names = mutableListOf<String>()
        var hit: dynamic = null
        for (i in 0 until ((tracks?.length as? Int) ?: 0)) {
            val track = tracks[i]
            val name = track.name as? String
            names += name ?: ""
            if (hit == null && renditionPosition(name) == position) hit = track
        }
        if (hit == null) {
            note("R291 no rendition a$position among [${names.joinToString(", ")}]: restreaming")
            false
        } else {
            manager.setActiveById(hit.trackId)
            note("R291 rendition a$position active (${hit.name})")
            true
        }
    }.getOrElse { note("R291 no AudioTracksManager here (${it.message}): restreaming"); false }

    /** R291 (FR-R291-4) — the position in the ticket's audio list that is playing: the rendition made active in
     *  place if there is one, else the track this stream carries muxed (R285). */
    private fun selectedAudioPosition(): Int = activeRendition.takeIf { it >= 0 } ?: receiverSelectedAudio(ticket)

    /**
     * Position (in receiverSubtitles) of the text track showing now; -1 = none. Ids are 100 + position.
     *
     * DEB-4994 (FR-R285-4 b′) — the receiver keeps this itself ([textPosition]: set by a LOAD, our `subtitle` command and an
     * `EDIT_TRACKS_INFO`), so a track CAF dropped (it was handed an empty `blob:` file) cannot take the layer with it.
     * CAF's own report is only the fallback for the platform's caption control: a text id that differs from the last one
     * read from it becomes the position. A report that stays empty never clears what the receiver set.
     */
    private fun activeTextPosition(): Int {
        val reported = cafTextPosition()
        TicketSubtitles.cafChange(reported, cafLastRead)?.let {
            note("DEB-4994: the platform's caption control picked text track $it")
            textPosition = it
        }
        if (reported != null) cafLastRead = reported
        return textPosition
    }

    /** The text position CAF's text-track manager reports active, or null when it reports none (or no text id). */
    private fun cafTextPosition(): Int? = runCatching {
        val ids = playerManager.getTextTracksManager().getActiveIds()
        TicketSubtitles.reportedPosition(idList(ids), receiverSubtitles(ticket).count { it.deliveryMethod != "encode" })
    }.getOrNull()

    private fun idList(ids: dynamic): List<Int> =
        if (ids == null) emptyList() else (0 until (ids.length as Int)).mapNotNull { (ids[it] as? Number)?.toInt() }

    /** DEB-4994 — the receiver's own pick (a LOAD, our command, an edit): what CAF answers right now is not a change by the platform. */
    private fun setTextPosition(position: Int) {
        textPosition = position
        cafTextPosition()?.let { cafLastRead = it }
    }

    private fun setActiveText(position: Int) {
        setTextPosition(position)
        runCatching {
            val ids = js("[]"); if (position >= 0) ids.push(100 + position)
            playerManager.getTextTracksManager().setActiveByIds(ids)
        }
    }

    /** R285 (FR-R285-4) — re-LOAD the running item at the current position; [intercept] turns it into a restream. */
    private fun reload(subIndex: Int, audioIndex: Int?, thenShow: Int) {
        val d = current ?: return
        pendingRestream = Triple(subIndex, audioIndex, thenShow)
        val pos = runCatching { ((playerManager.getCurrentTimeSec() as Double) * 1000).toLong() }.getOrDefault(positionMs)
        val req = js("new cast.framework.messages.LoadRequestData()")
        req.media = js("new cast.framework.messages.MediaInformation()")
        req.customData = JSON.parse(json.encodeToString(CastLoadData.serializer(), d.copy(positionMs = pos, code = "")))
        req.media.customData = req.customData
        req.autoplay = !paused
        playerManager.load(req)
    }

    // ── receiver → phone ──
    /** [withQueue] false = a position report (FR-R330-7a (b), (c)): never carries the queue, and does not use up its turn. */
    private fun sendStatus(withQueue: Boolean = true) {
        syncEvents()   // R354 — the events socket follows what is loaded
        val d = current ?: return
        // DEB-2660 (FR-11) — a station: the programme, the station, the logo and whether it plays; no queue, no tracks.
        d.radio?.let { r ->
            lastStatusAtMs = nowMs()
            send(castRadioStatus(r, d.artUrl, playing = (playerManager.getPlayerState() as String?) == "PLAYING", receiverId = receiverId, headless = headless))
            return
        }
        val t = ticket
        val subs = subtitleTracksOf(t, trackIdBase = 100)
        val audios = audioTracksOf(t, trackIdBase = 200)   // R285 — a handle for the sender, not a CAF id
        val active: dynamic = runCatching { playerManager.getMediaInformation()?.let { playerManager.getPlayerState(); playerManager.getStats() } }.getOrNull()
        // R356 (FR-R356-8) — the queue only when it changed since it was last sent, after a sender connected, or when
        // asked. It went out whole on every play, pause, buffer and song change: ~280 B a song, 55 KB for 199 songs,
        // which filled a frozen phone's binder buffer until Play services dropped the app.
        //
        // R359 (FR-R359-3/5) — while a long queue is still arriving its revision is not raised and the queue is not sent:
        // the senders hold the whole of it already, and the index said is the song's place in the whole queue. Once it
        // is whole, it goes out like any changed queue — in parts when it does not fit one message.
        val arriving = assembling
        if (!arriving) {
            val fp = d.tracks.hashCode()
            if (fp != queueFingerprint) { queueFingerprint = fp; queueRev++ }
        }
        val full = withQueue && music && !arriving && (fullDue || sentRev != queueRev)
        if (full) { sentRev = queueRev; fullDue = false }
        val msg = CastReceiverMessage(
            type = "status", itemId = d.itemId, title = d.title, kicker = d.kicker, artUrl = d.artUrl, seriesName = d.seriesName.takeIf { !music },   // DEB-8622 (FR-6)
            // R384 (FR-R384-3) — a status during the countdown says it runs (the player's IDLE after a film's end sends
            // one): the senders keep the card and do not read the finished media as the end of the cast.
            nextupSecs = nextUpLeft.takeIf { nextUpJob != null && !music && !stillAsk }, nextTitle = nextEpisode()?.title.takeIf { nextUpJob != null && !music },
            stillWatching = true.takeIf { stillAsk },   // DEB-5843 (FR-7) — additive: an old phone ignores it and shows a paused episode
            hasNext = if (music) nextStep(byViewer = true) != CastNext.End else nextEpisode() != null, audioTracks = audios, subtitleTracks = subs,
            // R285 — facts, not constants: these were `0` and "whichever track is flagged default",
            // whatever was actually playing. The burned-in track IS the selection while one is burned in.
            // R291 (FR-R291-4) — on a stream with renditions what plays is the rendition made active, which the
            // ticket's own `audio_stream_index` (the muxed track) cannot say.
            selectedAudio = selectedAudioPosition(), selectedSub = receiverSelectedSub(t, activeTextPosition()), subSize = subSize, receiverId = receiverId,
            transcoding = t?.let { !it.directPlay },
            // 286 (dev review 10) — the music snapshot the phone mirrors (R324 FR-R324-4).
            queue = d.tracks.takeIf { full }, queueIndex = (d.queueStart + d.currentIndex).takeIf { music }, repeat = d.repeat.takeIf { music }, shuffle = d.shuffle.takeIf { music },
            lyricsOn = if (music && !isHeadless()) lyricsOn else null, headless = headless,
            queueRev = queueRev.takeIf { music && !arriving }, queueSize = (d.queueTotal ?: d.tracks.size).takeIf { music },
            // DEB-2456 (FR-R330-7a) — music's place and play state; a film leaves both out.
            positionMs = positionMs.takeIf { music }, playing = ((playerManager.getPlayerState() as String?) == "PLAYING").takeIf { music },
        )
        lastStatusAtMs = nowMs()
        // R369 — the server hears the queue when it changed (a song change moves the index: that is reported too).
        if (music && !arriving && (reportedQueueRev != queueRev || lastReportedIndex != d.queueStart + d.currentIndex)) {
            lastReportedIndex = d.queueStart + d.currentIndex
            reportQueueNow()
        }
        // FR-R359-5 — a queue too long for one message follows the status in parts.
        val out = castQueueReply(msg, json)
        val bytes = out.sumOf { send(it) }
        // FR-R356-11 — the size, once per full send and once for the first status without the queue after it.
        if (music && full) { slimNoted = false; note("status ${bytes} B with the queue (${d.tracks.size} songs, rev $queueRev${if (out.size > 1) ", in ${out.size - 1} parts" else ""})") }
        else if (music && !slimNoted) { slimNoted = true; note("status ${bytes} B without the queue (${d.tracks.size} songs, rev $queueRev)") }
    }

    /** DEB-2312 — what a state line carries besides the state: CAF's media session id if it can be read, `loading`, `direct`. */
    private fun stateNote(): String {
        val sid = runCatching { if (jsTypeOf(playerManager.getMediaStatus) == "function") playerManager.getMediaStatus().mediaSessionId else null }.getOrNull()
        return "media=${sid ?: "?"} loading=$loading direct=$loadDirect"
    }

    // ── DEB-4768 (DEB-2205 FR-5, 2026-11-16 amendment) — the QA clock hold ──

    /** `qa_hold`: the video element's `playbackRate` goes to 0, and nothing else moves (no `pause()`, no seek, no CAF message). */
    private fun qaHold(senderId: String?) {
        qaSender = senderId ?: qaSender
        if (!qaHeld) {
            val v = ReceiverQaClock.element()
            qaPreviousRate = ReceiverQaClock.rate(v)?.takeIf { it > 0.0 } ?: 1.0
            qaHeld = true; qaHeldAt = nowMs()
            qaAdopt(v)
            ReceiverQaClock.setRate(v, 0.0)
            note("qa_hold at ${ReceiverQaClock.currentTimeMs(v) ?: positionMs} ms, ${ReceiverAbr.bufferedAheadMs()} ms ahead")
        } else ReceiverQaClock.setRate(ReceiverQaClock.element(), 0.0)
        qaReply(senderId)
    }

    /** The element is the hold's own once it has a resource; its next `loadstart` is then "the next load of the element". */
    private fun qaAdopt(v: dynamic) {
        if (qaElement != null || !ReceiverQaClock.loaded(v)) return
        qaElement = v
        qaLoadListener = ReceiverQaClock.onNextLoad(v) { qaEnd("load") }
    }

    /** Ends a hold, if one is on. A load resets the rate by itself, so the rate is written back only for the other reasons. */
    private fun qaEnd(why: String) {
        if (!qaHeld) return
        qaHeld = false
        val v = ReceiverQaClock.element()
        ReceiverQaClock.forget(qaElement, qaLoadListener)
        qaElement = null; qaLoadListener = null
        if (why != "load") ReceiverQaClock.setRate(v, qaPreviousRate)
        note("qa_release ($why)")
    }

    /** Once a second: ends a hold that is 60 s old or whose element was replaced; otherwise writes the rate again. */
    private fun qaTick() {
        if (!qaHeld) return
        val v = ReceiverQaClock.element()
        if (nowMs() - qaHeldAt >= QA_HOLD_MAX_MS) { qaEnd("60 s"); return }
        if (qaElement != null && v !== qaElement) { qaEnd("load"); return }
        qaAdopt(v)
        ReceiverQaClock.setRate(v, 0.0)
        qaReply(qaSender)
    }

    /** The reading, to the one sender that asked; with no sender id there is nobody to answer. */
    private fun qaReply(senderId: String?) {
        if (senderId == null) return
        val v = ReceiverQaClock.element()
        val clock = CastQaClock(
            held = qaHeld, paused = paused, seeking = qoeSeeking,
            playerState = playerManager.getPlayerState() as String? ?: "",
            currentTimeMs = ReceiverQaClock.currentTimeMs(v) ?: positionMs,
            bufferedAheadMs = ReceiverAbr.bufferedAheadMs(),
            playbackRate = ReceiverQaClock.rate(v) ?: 0.0,
            at = nowMs(),
        )
        runCatching { context.sendCustomMessage(CAST_NAMESPACE, senderId, JSON.parse(json.encodeToString(CastQaClock.serializer(), clock))) }
    }

    /** 289 — one line on the log channel ([CAST_LOG_NAMESPACE]); never anything a sender's state depends on. */
    private fun note(text: String) {
        runCatching { val m: dynamic = js("({})"); m.at = nowMs().toDouble(); m.note = text; context.sendCustomMessage(CAST_LOG_NAMESPACE, undefined, m) }
    }

    /** Broadcast to every sender; returns the message's size in characters of JSON (R356's log line). */
    private fun send(msg: CastReceiverMessage): Int {
        val text = json.encodeToString(CastReceiverMessage.serializer(), msg)
        runCatching { context.sendCustomMessage(CAST_NAMESPACE, undefined, JSON.parse(text)) }
        return text.length
    }
}

fun main() {
    window.addEventListener("load", { runCatching { Receiver().start() }.onFailure { console.error("Ravilo receiver failed to start: ${it.message}") } })
}
