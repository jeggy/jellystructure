package dev.jellystructure.ravilo.ui.seams

import dev.jellystructure.ravilo.ui.screens.failedAfter
import dev.jellystructure.shared.tv.CastReceiverMessage
import dev.jellystructure.shared.tv.castShownKicker
import dev.jellystructure.shared.tv.CastTrack
import dev.jellystructure.shared.tv.CastTrackItem

/*
 * R330 (FR-R330-3, dev review 5) — what the remote shows, rebuilt from the receiver's media status plus the
 * receiver's own last message, as ONE pure function both senders use: Android maps the Cast SDK's `MediaStatus`
 * into a [CastMediaSnapshot], the Mac maps `MEDIA_STATUS` JSON. It was `CastSenderAndroid.rebuildStatus`; the
 * rules are unchanged.
 */

/** The receiver's media, neutral of any SDK. */
data class CastMediaSnapshot(
    /** `IDLE` · `PLAYING` · `PAUSED` · `BUFFERING` · `LOADING`; null = no media status yet. */
    val playerState: String? = null,
    /** Idle because the item played to its end. */
    val idleFinished: Boolean = false,
    val positionMs: Long? = null,
    val durationMs: Long? = null,
    val activeTrackIds: Set<Long> = emptySet(),
    /** The media's own CAF tracks; null when no media is loaded (nothing can be a burn-in then). */
    val mediaTrackIds: Set<Long>? = null,
    val title: String? = null,
    val subtitle: String? = null,
    val imageUrl: String? = null,
)

/** The receiver's messages, folded: a `status` or `tracks` message replaces; anything else updates what it carries. */
fun foldReceiverMessage(prev: CastReceiverMessage?, msg: CastReceiverMessage): CastReceiverMessage = when (msg.type) {
    "status", "tracks" -> msg
    else -> (prev ?: msg).copy(
        type = msg.type, retryAfter = msg.retryAfter, sinceMs = msg.sinceMs, nextupSecs = msg.nextupSecs,
        nextTitle = msg.nextTitle, receiverId = msg.receiverId ?: prev?.receiverId,
    )
}

/** R285 — a listed subtitle with no CAF track behind it is a burn-in (PGS) candidate. */
fun isCastBurnIn(track: CastTrack?, media: CastMediaSnapshot): Boolean {
    val id = track?.trackId ?: return false
    return media.mediaTrackIds?.none { it == id } ?: false
}

/**
 * R356 (FR-R356-9) — a status that names a queue revision this sender does not hold, without the queue: the sender asks
 * `get_queue` (once for that revision). A receiver older than R356 sends no revision and the queue every time.
 * R359 (FR-R359-5): not when the status says the queue follows in parts ([CastReceiverMessage.queueParts]).
 */
fun castQueueGap(prev: CastRemoteStatus?, said: CastReceiverMessage): Boolean =
    said.type == "status" && said.queue == null && said.queueParts == null && said.queueRev != null && said.queueRev != prev?.queueRev

/**
 * R359 (FR-R359-5) — the receiver's queue of revision [rev], put back together from its parts: held from now on as if a
 * status had carried it, at the place the receiver last said ([index]).
 */
fun castStatusWithQueue(prev: CastRemoteStatus?, queue: List<CastTrackItem>, rev: Int?, index: Int?): CastRemoteStatus {
    val p = prev ?: CastRemoteStatus()
    return p.copy(queue = queue, queueRev = rev, music = queue.isNotEmpty(), queueIndex = index?.takeIf { it in queue.indices } ?: p.queueIndex)
}

fun mergeCastStatus(prev: CastRemoteStatus?, said: CastReceiverMessage?, media: CastMediaSnapshot, event: String?, nowMs: Long): CastRemoteStatus {
    val p = prev ?: CastRemoteStatus()
    // DEB-2660 (DEB-2628 FR-11) — a status that says `radio`: the receiver plays a station, with no queue of any kind. What the
    // phone held of an earlier queue goes, and so does its revision, so a song after the station asks for its queue afresh.
    val station = said?.type == "status" && said.radio == true
    // R356 (FR-R356-7) — no media status at all (the SDK has not heard from the receiver yet, or lost it): what was last
    // known stands. It read as "not playing, at 0:00" — the loading dots and 0:00 / -0:00 while the speaker played on.
    val unknown = media.playerState == null
    val idle = media.playerState == null || media.playerState == "IDLE"
    // DEB-3265 (DEB-2628 FR-11 amendment 2026-11-01) — a station follows the receiver's word while the SDK has none, or is
    // loading or buffering: `playing = true` wins and shows no spinner; anything else leaves what was last known. A station's
    // load starts as playing with the spinner, so "Paused" is only ever the SDK's own PAUSED.
    val soft = station && (media.playerState == null || media.playerState == "LOADING" || media.playerState == "BUFFERING")
    val saidPlaying = soft && said?.playing == true
    val heldStation = prev?.radio == true
    val stationPlaying = if (saidPlaying) true else if (heldStation) p.playing else true
    val stationBuffering = if (saidPlaying) false else if (media.playerState == null) (if (heldStation) p.buffering else true) else true
    // R384 (FR-R384-3) — the receiver's countdown runs on over a finished film: while its last word is a countdown (a
    // `nextup`, or a status that carries the seconds), the finished media is not the end of the cast — the card, the
    // mini bar and the remote stay until the next episode loads or the receiver says *ended*.
    // DEB-5843 (FR-7) — and while the receiver asks *Are you still watching?* (a status that says so, no seconds in it): paused, and just as
    // much not the end of the cast. A receiver that does not know the field never sends it.
    val asking = said?.type == "status" && said.stillWatching == true && event != "ended"
    val counting = (said?.nextupSecs != null && (said.type == "nextup" || said.type == "status") && event != "ended") || asking
    val ended = !counting && (event == "ended" || media.idleFinished)
    val subs = said?.subtitleTracks ?: emptyList()
    // R285 — an active CAF text track is the selection; with none active, a burned-in subtitle (which has no CAF
    // track at all) is — and only the receiver can know that. Audio is never a CAF track on an HLS cast.
    val selectedSub = subs.indexOfFirst { it.trackId != null && it.trackId in media.activeTrackIds }
        .takeIf { it >= 0 } ?: said?.selectedSub?.takeIf { isCastBurnIn(subs.getOrNull(it), media) } ?: -1
    val audios = said?.audioTracks ?: emptyList()
    val selectedAudio = said?.selectedAudio ?: 0
    // A song's length: what the device reports, else what the queue says of the song. A speaker reports none for a
    // FLAC (the guest-room speaker, 2026-09-30: the bar read 2:17 of 0:00 and had no progress), and the last song's
    // length must not stand in for the next one's.
    // R356 (FR-R356-9) — a status may leave the queue out (unchanged since the receiver last sent it): the copy held stands.
    val queue = if (station) emptyList() else said?.queue ?: p.queue
    val queueRev = if (station) null else if (said?.queue != null) said.queueRev else p.queueRev
    val itemId = said?.itemId ?: p.itemId
    // A gap (a newer revision this sender has not got yet): the index belongs to a queue it does not hold, so the song
    // the receiver names is looked up in the queue held, until `get_queue` answers.
    val gap = said != null && said.queue == null && said.queueRev != null && said.queueRev != p.queueRev
    val saidIndex = said?.queueIndex
    val queueIndex = when {
        station -> -1
        saidIndex == null -> p.queueIndex
        gap && queue.getOrNull(saidIndex)?.id != itemId -> queue.indexOfFirst { it.id == itemId }.takeIf { it >= 0 } ?: p.queueIndex
        else -> saidIndex
    }
    val duration = media.durationMs?.takeIf { it > 0 }
        ?: queue.getOrNull(queueIndex)?.durationMs?.takeIf { it > 0 }
        ?: (if (queue.isNotEmpty() && itemId != p.itemId) 0L else p.durationMs)
    // DEB-8622 (FR-6) — the series a status names stands until the next status (a film after an episode names none); the second line the
    // phone's card draws is then *Series · S01E08*, the receiver's own kicker with its series in front.
    val series = said?.seriesName ?: if (said?.type == "status") null else p.seriesName
    return p.copy(
        itemId = itemId,
        title = said?.title ?: media.title ?: p.title,
        seriesName = series,
        kicker = castShownKicker(series, said?.kicker ?: media.subtitle ?: p.kicker),
        artUrl = said?.artUrl ?: media.imageUrl ?: p.artUrl,
        positionMs = media.positionMs?.coerceAtLeast(0) ?: p.positionMs,
        durationMs = if (station) 0L else duration,
        // 2026-10-05 — BUFFERING (after a seek, a stall) is neither: the last known stands. It read as *Paused* on
        // the phone's bar while the TV kept playing.
        playing = if (asking) false else if (soft) stationPlaying else if (unknown || media.playerState == "BUFFERING" || (counting && idle)) p.playing else media.playerState == "PLAYING",
        buffering = if (soft) stationBuffering else if (unknown) p.buffering else media.playerState == "BUFFERING" || media.playerState == "LOADING",
        loaded = (if (unknown) p.loaded else !idle) || said?.type == "status" || counting,
        ended = ended,
        // R299 — set by the receiver's own word, cleared by the next load's status.
        failed = failedAfter(event, p.failed),
        reported = p.reported || said?.type == "status",   // DEB-9167 — the sender's LOAD echo clears it; only the receiver's own status sets it
        hasNext = said?.hasNext ?: p.hasNext,
        nextUpSecs = if (event == "nextup" || (event == "status" && counting)) said?.nextupSecs else if (event == "status" || ended) null else p.nextUpSecs,
        nextTitle = said?.nextTitle ?: p.nextTitle,
        stillWatching = if (event == "status") asking else if (event == "nextup" || ended) false else p.stillWatching,
        busyRetryAfter = if (event == "busy") said?.retryAfter else if (event == "status" || event == "tracks") null else p.busyRetryAfter,
        busySinceMs = if (event == "busy") (said?.sinceMs ?: nowMs) else if (event == "status" || event == "tracks") null else p.busySinceMs,
        noServer = if (event == "noserver") true else if (event == "status" || event == "tracks") false else p.noServer,
        audioTracks = audios.ifEmpty { p.audioTracks },
        subtitleTracks = subs.ifEmpty { p.subtitleTracks },
        selectedAudio = if (audios.isNotEmpty()) selectedAudio else p.selectedAudio,
        selectedSub = if (subs.isNotEmpty()) selectedSub else p.selectedSub,
        transcoding = said?.transcoding ?: p.transcoding,
        subSize = said?.subSize?.firstOrNull() ?: p.subSize,
        receiverId = said?.receiverId ?: p.receiverId,
        // R324 (FR-R324-4/8) — the receiver's queue snapshot, rebuilt from its word (286 dev review 10).
        music = if (station) false else said?.queue?.isNotEmpty() ?: p.music,
        radio = if (said?.type == "status") station else p.radio,
        queue = queue,
        queueIndex = queueIndex,
        repeat = said?.repeat ?: p.repeat,
        shuffle = said?.shuffle ?: p.shuffle,
        lyricsOn = if (said != null) said.lyricsOn else p.lyricsOn,
        queueRev = queueRev,
    )
}
