package dev.jellystructure.ravilo.ui.components

import dev.jellystructure.ravilo.ui.isTvPlatform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.ActiveCastSender
import dev.jellystructure.ravilo.ui.seams.platformAirPlay
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.screens.castMiniBarVisible
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.seams.safeAreaPadding
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.shared.tv.CastCardFacts
import dev.jellystructure.shared.tv.CastCommand
import dev.jellystructure.shared.tv.CastEpisode
import dev.jellystructure.shared.tv.CastLoadData
import dev.jellystructure.shared.tv.CastTrackItem
import dev.jellystructure.shared.tv.RemoteDevice
import dev.jellystructure.shared.tv.withFacts
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * R245 — one object the whole app reads through [LocalCast]: the sender (platform SDK), the server's
 * cast capability (218 FR-218-3 — present means a button exists; absent means NO button, never a
 * greyed one) and the hand-off (218 FR-218-9). Null in [LocalCast] when there is nothing to cast to on
 * this platform or from this server.
 */
class CastController(
    val sender: ActiveCastSender,
    private val api: TvApiClient,
    val serverUrl: String,
    /** The phone's own device name — the receiver's row is named after the Chromecast, not this. */
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = dev.jellystructure.shared.tv.RaviloWireJsonWithDefaults   // R318
    // Snapshot state, not plain fields: the sheet's route listener keys on [appId], and a plain field
    // set after the config loads never recomposed it — the passive listener then only registered once
    // the sheet was opened, so the SDK could not resume a session at start-up.
    private var appIdState by mutableStateOf<String?>(null)
    var appId: String?
        get() = appIdState
        // R266 — a debug build swaps in the development Cast application here, the one place the id enters: the sender
        // and the route discovery (rememberCastRoutes keys on this) then both use it. Release: the server's, unchanged.
        set(value) {
            val id = dev.jellystructure.ravilo.ui.seams.effectiveCastAppId(value, dev.jellystructure.ravilo.ui.seams.CastAppIdOverride.devAppId)
            appIdState = id; if (id != null) sender.setAppId(id)
        }
    /** R265 (dev review item 5) — the server's `RaviloConfig.screens.enabled`: the sheet lists screens
     *  and offers *Add a TV* only when this is true, exactly as [appId] gates the Chromecast rows. */
    var screensEnabled by mutableStateOf(false)
    /** R360 (dev review item 2) — `RaviloConfig.screens.paired`: this viewer has at least one paired screen, online or
     *  offline — exactly "the sheet has a TV row". The open sheet's own fetch is newer and overrides it (item 4) until the
     *  next config refresh writes it again. */
    var screensPaired by mutableStateOf(false)
    /** R360 (dev review item 5) — the Cast routes the platform's discovery sees, published by [CastSheetHost] (one
     *  discovery for the whole app) so the glyph's rule and the sheet read the same list. */
    val routes = MutableStateFlow<List<dev.jellystructure.ravilo.ui.seams.CastRoute>>(emptyList())
    /** R368 (amends FR-R360-1) — rows in *Playing everywhere*: they count toward the glyph like a device. */
    val sessionRowCount = MutableStateFlow(0)
    /** The active viewer's (Jellyfin) user id — what a screen's `session_user_id` is compared with to
     *  tell *mine* (Playing, tappable) from *someone else's* (Busy, not tappable) — FR-R270-3. */
    var userId by mutableStateOf<String?>(null)
    /** R324 (dev review 12) — `RaviloConfig.cast.music`: this server's receiver plays music queues (286). Against an
     *  older server the sheet stays R265's and no song is ever handed to a receiver that cannot play it. */
    var musicEnabled by mutableStateOf(false)
    /** R324 (FR-R324-3) — set when a route is tapped from the music-mode sheet: the moment the session connects,
     *  the music bridge hands the phone's queue over (or joins, with nothing playing here). */
    var pendingMusicHandoff: Boolean = false
        internal set

    val connected: Boolean get() = sender.link.value == CastLinkState.CONNECTED

    /** R329 (found live 2026-10-09) — connected to a place with a screen: Play casts a film or an episode only then. */
    val connectedForVideo: Boolean get() = connected && castsVideoTo(routes.value, sender.deviceName.value, speakersSeen)

    /**
     * DEB-6859 — the names of the places the route list has shown as speakers. While a session is up Google's provider can
     * list the linked place only as its group route (or not at all), and then no route says what the link is on: a station
     * went to the phone and *Play on…* lost the row's route. The name the list showed as a speaker is what the link is on.
     */
    private val speakersSeen = mutableSetOf<String>()

    /** The one way the discovery's list reaches [routes]: it also remembers which names were seen as speakers. */
    fun publishRoutes(list: List<dev.jellystructure.ravilo.ui.seams.CastRoute>) {
        rememberSpeakers(speakersSeen, list)
        routes.value = list
    }

    /**
     * FR-R245-4 — cast an item: mint a hand-off code under the phone's session and LOAD it with the
     * position (null = the server resolves the resume point, as for a TV). [lastReceiverId] rides
     * along so a receiver whose storage survived reuses its own device row (218 open question on
     * storage durability, handled both ways).
     *
     * R265 — when a SCREEN is already the connected device (not Chromecast), there is no hand-off code
     * to mint (FR-R265-6): the screen's socket is already open, so this just posts the new item to it
     * directly and returns. Every existing Chromecast call site (Detail/Player's "Play" while
     * `connected`) keeps working unchanged either way — it's this method that now looks at which side
     * is actually connected, not the caller.
     */
    fun cast(
        itemId: String, title: String, kicker: String?, artUrl: String?, positionMs: Long?,
        episodes: List<CastEpisode> = emptyList(), currentIndex: Int = -1, lang: String = "en", subSize: Char = 'M',
        onError: (Throwable) -> Unit = {},
        // R343 (FR-R343-8) — [episodes] is a series shuffle in play order (not a season in order), and/or this
        // play is a finished series' Start over. A screen gets the entries after [currentIndex] as its queue.
        episodesShuffled: Boolean = false,
        startOver: Boolean = false,
        // DEB-8622 (FR-5) — the series, the numbers, the year, the date and the poster of what is cast, for the card every Cast controller shows.
        facts: CastCardFacts = CastCardFacts(),
    ) {
        if (sender.screen.link.value == CastLinkState.CONNECTED) {
            val queue = if (episodesShuffled) episodes.drop(currentIndex + 1).map { it.id } else emptyList()
            sender.screen.playItem(itemId, positionMs ?: 0, shuffleQueue = queue, startOver = startOver)
            return
        }
        scope.launch {
            val code = runCatching { api.castHandoff(linkedDeviceKey()) }.getOrElse { onError(it); return@launch }
            load(CastLoadData(
                serverUrl = serverUrl,
                code = code.code,
                itemId = itemId, title = title, kicker = kicker, artUrl = artUrl,
                positionMs = positionMs,
                deviceName = sender.deviceName.value,
                receiverId = sender.status.value?.receiverId,
                episodes = episodes, currentIndex = currentIndex, lang = lang, subSize = subSize.toString(),
                episodesShuffled = episodesShuffled, startOver = startOver,   // R343 (FR-R343-8)
            ).withFacts(facts))
        }
    }

    /**
     * R324 (FR-R324-3) / 286 (FR-286-4) — hand a music queue to the receiver: one LOAD carrying every song, the one to
     * start and its position. The receiver negotiates each song itself; the phone becomes a remote. R359: the sender
     * splits a queue too long for one message into a window and parts ([dev.jellystructure.shared.tv.castLoadPlan]).
     */
    fun castMusic(
        tracks: List<CastTrackItem>, currentIndex: Int, positionMs: Long?, repeat: String, shuffle: Boolean, lang: String = "en",
        onError: (Throwable) -> Unit = {},
    ) {
        if (tracks.isEmpty()) return
        val t = tracks.getOrNull(currentIndex.coerceIn(0, tracks.lastIndex)) ?: return
        scope.launch {
            val code = runCatching { api.castHandoff(linkedDeviceKey()) }.getOrElse { onError(it); return@launch }
            load(CastLoadData(
                serverUrl = serverUrl, code = code.code,
                itemId = t.id, title = t.title, kicker = t.artist, artUrl = t.coverUrl?.let { if (it.startsWith("http")) it else serverUrl.trimEnd('/') + it },
                positionMs = positionMs, deviceName = sender.deviceName.value, receiverId = sender.status.value?.receiverId,
                lang = lang, tracks = tracks, currentIndex = currentIndex.coerceIn(0, tracks.lastIndex), repeat = repeat, shuffle = shuffle,
            ))
        }
    }

    /**
     * DEB-2660 (DEB-2628 FR-11) — a station on the connected speaker or group: one LOAD with no tracks, carrying the station. The
     * receiver tunes it itself and plays it live. The title is the programme at this moment (the station's name with none) and
     * the kicker the station, so the sender's own card reads right before the receiver says a word.
     */
    fun castRadio(radio: dev.jellystructure.shared.tv.CastRadioItem, lang: String = "en", onError: (Throwable) -> Unit = {}) {
        scope.launch {
            val code = runCatching { api.castHandoff(linkedDeviceKey()) }.getOrElse { onError(it); return@launch }
            val meta = dev.jellystructure.shared.tv.castRadioMeta(radio) { it?.let { u -> if (u.startsWith("http")) u else serverUrl.trimEnd('/') + u } }
            load(CastLoadData(
                serverUrl = serverUrl, code = code.code, itemId = radio.channelId, title = meta.title, kicker = meta.artist, artUrl = meta.imageUrl,
                deviceName = sender.deviceName.value, receiverId = sender.status.value?.receiverId, lang = lang, radio = radio,
            ))
        }
    }

    /** DEB-2660 (FR-11) — connected to a speaker or a speaker group: a station may go there. A display is never sent one. */
    val connectedToSpeaker: Boolean get() = connected && !connectedForVideo

    /** R324 (dev review 5) — a queue edit, a mode or the lyrics switch, sent to the receiver as one command. */
    fun musicCommand(type: String, index: Int? = null, to: Int? = null, track: CastTrackItem? = null, on: Boolean? = null, mode: String? = null) {
        sender.send(json.encodeToString(CastCommand.serializer(), CastCommand(type, index = index, to = to, track = track, on = on, mode = mode)))
    }

    /**
     * R265 (FR-R265-6) — starts [itemId] on a specific, not-yet-linked screen (a sheet row tapped with
     * something queued to play). Stops whichever side is currently connected first (dev review item 4's
     * "at most one linked at a time" — this covers the Chromecast-was-live direction; [cast] above covers
     * the reverse by checking [sender]'s own linked side before ever minting a hand-off code).
     */
    fun castOnScreen(device: RemoteDevice, itemId: String, startPositionMs: Long? = null) {
        if (sender.link.value == CastLinkState.CONNECTED) sender.stop()
        sender.screen.link(device)
        sender.screen.playItem(itemId, startPositionMs ?: 0)
    }

    /**
     * R265 (FR-R265-3) — a Chromecast row in Ravilo's own sheet. A linked screen is unlinked first (dev
     * review item 4: at most one linked at a time) — unlinked, not stopped: the phone stops watching
     * that TV, the TV keeps playing. The SDK then starts the session from the selected route exactly as
     * its own dialog would, and the in-player hand-off (FR-R245-4) fires on the connection as before.
     */
    fun castOnChromecast(route: dev.jellystructure.ravilo.ui.seams.CastRoute, music: Boolean = false) {
        dev.jellystructure.ravilo.ui.seams.sessionLog("cast: start on ${route.name} (${route.deviceKey}) music=$music, link ${sender.link.value}")
        if (sender.screen.link.value != CastLinkState.NONE) sender.screen.unlink()
        // R324 — music playing on one speaker and another is chosen: the music moves. Its queue comes back to this
        // device, the first speaker goes quiet, and the hand-off on connection sends it on from where it was. (It used
        // to play on where it was, with nothing attached to it, while the new device got an older queue.)
        if (music) dev.jellystructure.ravilo.ui.music.MusicCast.moveAway()
        pendingMusicHandoff = music
        route.select()
    }

    /**
     * R265 — the sheet is drawn ONCE, at the app's root ([dev.jellystructure.ravilo.ui.RaviloApp]), over
     * every screen; a glyph only asks for it. Found on the Pixel 9: drawn inside the glyph, as the first
     * build had it, the full-height sheet was laid out inside a 40 dp box in a 60 dp app bar, so tapping
     * the glyph never showed anything. Null = closed; otherwise what to start on a tapped screen.
     */
    val sheet = MutableStateFlow<SheetRequest?>(null)
    /** FR-R245-8 — the remote's audio & subtitles sheet; drawn at the root ([dev.jellystructure.ravilo.ui.screens.CastTrackSheetHost])
     *  so it sits above the bottom bar (owner, 2026-10-05: its foot was behind the bar since R278 put the bar on the remote). */
    val trackSheetOpen = MutableStateFlow(false)
    /** [music] — R324 (FR-R324-1): the music-mode sheet, titled *Play on…*, listing the audio routes first. */
    fun openSheet(playContext: ScreenPlayContext? = null, music: Boolean = false) {
        if (dev.jellystructure.ravilo.ui.isTvPlatform) return   // a TV never casts (owner, 2026-10-05; rememberCastIconShown)
        val inMusic = music && musicEnabled
        // FR-R265-7a — the app bar's glyph passes nothing: on a film's or a series' page the page's title is what a tap starts.
        sheet.value = SheetRequest(playContext ?: PagePlayTarget.current.value.takeIf { !music }, inMusic)
    }
    fun closeSheet() { sheet.value = null }

    /** FR-R245-10 — the sheet's *Stop casting*: explicit, ends the session on whichever side is linked. */
    fun stopCasting() { stoppedHere = true; dev.jellystructure.ravilo.ui.seams.sessionLog("cast: stop casting on ${sender.deviceName.value}"); sender.stop() }

    /** R371 — the last Cast session ended by this app's own *Stop* (not a relay leaving, not a switch): only then is a
     *  leftover routing session released ([dev.jellystructure.ravilo.ui.seams.GroupController.releaseLeftover]). */
    @kotlin.concurrent.Volatile var stoppedHere: Boolean = false

    /** R265 (FR-R265-2/3) — the sheet's own device list; `nearby` already resolved server-side. */
    suspend fun screenDevices() = runCatching { api.remoteDevices() }.getOrDefault(emptyList())

    /** R265 (FR-R265-7) — join an already-playing (or idle) screen without starting anything new: app
     *  start / a sheet row tapped with no item in mind. */
    fun joinScreen(device: RemoteDevice) {
        if (sender.link.value == CastLinkState.CONNECTED && sender.screen.link.value != CastLinkState.CONNECTED) sender.stop()
        sender.screen.link(device)
    }

    /**
     * R368 (FR-R368-9) — ⏯ on a *Playing everywhere* row, where control already works today: this device's own
     * playback, or the cast this app sent (its direct link). R369 sends every other press through the server.
     */
    var sessionPlayPause: (dev.jellystructure.shared.tv.SessionView) -> Unit = { v ->
        when {
            v.here -> dev.jellystructure.ravilo.ui.RemoteControl.dispatch(dev.jellystructure.shared.tv.RemoteCommand.Toggle)
            dev.jellystructure.ravilo.ui.music.MusicCast.linked.value -> dev.jellystructure.ravilo.ui.music.MusicPlayback.togglePlay()
            v.state == "playing" -> sender.pause()
            else -> sender.play()
        }
    }

    /** R370 (owner decision 1) — a relay launch waiting for its route to connect. */
    var pendingRelay: CastLoadData? = null
        private set
    /** R372 — a move onto a Cast device this app LOADs itself; it keeps the link afterwards (it is the mover). */
    private var pendingMoveLoad: CastLoadData? = null
    /** DEB-8055 — the pending move leaves this phone's own playback behind, so the server's Stop for the old place will reach this app. */
    private var pendingMoveFromHere = false

    /** DEB-8996 (FR-R372-2a) — the move whose LOAD is waiting for its connection, then the one whose LOAD went out: what a refusal ends. */
    private class MoveRef(val sessionId: String, val castDeviceId: String, val lang: String)
    private var pendingMoveRef: MoveRef? = null
    private var sentMoveRef: MoveRef? = null

    init { sender.setLoadRefusedListener { onLoadRefused(it) } }

    /** DEB-7939 (FR-R372-2) — every way out of a move says why and ends it where the person can see it. */
    private fun moveFailed(sessionId: String, castDeviceId: String, lang: String, cause: String, place: String? = null) {
        dev.jellystructure.ravilo.ui.seams.sessionLog("R372: move $sessionId onto $castDeviceId failed — $cause")
        dev.jellystructure.ravilo.ui.sessions.SessionRemote.moveCouldntLoad()
        dev.jellystructure.ravilo.ui.sessions.MoveFailedToast.show(sessionId,
            place ?: dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state.value.sessions.firstOrNull { it.id == sessionId }?.movingTo ?: castDeviceId, lang)
    }

    /** DEB-8996 (FR-R372-2a) — the receiver refused a LOAD: when it is the one a move sent, the move ends now, not at the server's 10 s. */
    internal fun onLoadRefused(data: CastLoadData) {
        val ref = sentMoveRef?.takeIf { it.sessionId == data.sessionId } ?: return
        sentMoveRef = null
        moveFailed(ref.sessionId, ref.castDeviceId, ref.lang, "the receiver refused the LOAD of ${data.itemId}")
    }

    /**
     * R372 (FR-R372-2) — move a session onto [castDeviceId] from this app: mint the hand-off naming the session (the
     * receiver then joins it), select the route, and LOAD the session's queue from its place on connection.
     */
    fun moveLoad(castDeviceId: String, sessionId: String, d: dev.jellystructure.shared.tv.SessionDetail?, startMs: Long, lang: String = "en") {
        dev.jellystructure.ravilo.ui.seams.sessionLog("R372: move $sessionId onto $castDeviceId at $startMs ms")
        scope.launch {
            // DEB-7939 (FR-R372-2) — every way out of here says why and ends the move where the person can see it: the old place
            // keeps playing and the line reads *Couldn't move to {place}*, never a tap that did nothing.
            fun failed(cause: String, place: String? = null) = moveFailed(sessionId, castDeviceId, lang, cause, place)
            // Play services republishes its route list while it connects, so the route may be missing for a moment between the
            // server's answer and this tap's turn: wait for it a little before giving up.
            val r = kotlinx.coroutines.withTimeoutOrNull(MOVE_ROUTE_WAIT_MS) { routes.first { l -> dev.jellystructure.ravilo.ui.seams.routeForKey(l, castDeviceId) != null } }
                ?.let { dev.jellystructure.ravilo.ui.seams.routeForKey(it, castDeviceId) }
            if (r == null) {
                failed("no route here has the key; this phone's routes are ${routes.value.joinToString { "${it.name}=${it.deviceKey}" }}")
                return@launch
            }
            // The open remote's detail, when it is this session's; the server's, when it is not (the sheet's *Move* opens it after).
            val detail = d?.takeIf { it.session.id == sessionId } ?: runCatching { api.playbackSessionDetail(sessionId) }.getOrNull()
            if (detail == null) { failed("no detail for the session", r.name); return@launch }
            val v = detail.session
            val code = runCatching { api.castHandoff(castDeviceId, sessionId) }.getOrNull()
            if (code == null) { failed("the hand-off call failed", r.name); return@launch }
            val music = v.kind == "music"
            val tracks = if (music) detail.queue.map { CastTrackItem(id = it.id, title = it.title ?: "", artist = it.subtitle) } else emptyList()
            val current = detail.queue.getOrNull(detail.queueIndex - detail.queueOffset)
            val itemId = current?.id ?: detail.queue.firstOrNull()?.id
            if (itemId == null) { failed("the session's queue is empty", r.name); return@launch }
            // DEB-8622 (FR-5) — an episode's own name, numbers and date come with the session (its title is the series').
            pendingMoveLoad = CastLoadData(
                serverUrl = serverUrl, code = code.code, itemId = itemId,
                title = castMoveTitleOf(v), kicker = v.subtitle, artUrl = v.artwork?.let { if (it.startsWith("http")) it else serverUrl.trimEnd('/') + it },
                positionMs = startMs, deviceName = sender.deviceName.value, tracks = tracks,
                currentIndex = if (music) (detail.queueIndex - detail.queueOffset).coerceAtLeast(0) else -1, lang = lang,
                shuffle = detail.shuffle, repeat = detail.repeat, sessionId = sessionId,
            ).withFacts(castFactsOfSession(v))
            if (music) dev.jellystructure.ravilo.ui.music.MusicCast.adoptMove(v.here, dev.jellystructure.ravilo.ui.music.MusicEngine.state.value)   // DEB-9374
            pendingMoveFromHere = v.here
            pendingMoveRef = MoveRef(sessionId, castDeviceId, lang)
            // Cast SDK and MediaRouter calls belong on the main thread (the hand-off above ran on Default).
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                if (sender.link.value != CastLinkState.NONE) sender.leave()
                r.select()
            }
        }
    }

    /**
     * R370 (FR-R370-4) — a new title onto a Cast device this app sees (the server answered `load_here`): the hand-off names
     * the session, then the route is selected and the LOAD goes out on connection, as a move's does.
     */
    fun startLoad(
        castDeviceId: String, sessionId: String, itemId: String, title: String, kicker: String?, artUrl: String?, positionMs: Long?, lang: String = "en",
        facts: CastCardFacts = CastCardFacts(),   // DEB-8622 (FR-5) — the kicker and the picture it lacked, and the parts of its card
    ) {
        dev.jellystructure.ravilo.ui.seams.sessionLog("R370: start on $castDeviceId for $sessionId at $positionMs ms")
        val r = dev.jellystructure.ravilo.ui.seams.routeForKey(routes.value, castDeviceId) ?: return
        scope.launch {
            val code = runCatching { api.castHandoff(castDeviceId, sessionId) }.getOrNull() ?: return@launch
            pendingMoveLoad = CastLoadData(serverUrl = serverUrl, code = code.code, itemId = itemId, title = title, kicker = kicker, artUrl = artUrl,
                positionMs = positionMs, deviceName = sender.deviceName.value, lang = lang, sessionId = sessionId).withFacts(facts)
            pendingMoveFromHere = false
            pendingMoveRef = null
            // Cast SDK and MediaRouter calls belong on the main thread (the hand-off above ran on Default).
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                if (sender.link.value != CastLinkState.NONE) sender.leave()
                r.select()
            }
        }
    }

    /** R372 — the move's LOAD, once the route connected. */
    fun moveLoaded(): CastLoadData? = pendingMoveLoad?.let { withSender(it) }.also {
        if (it != null && pendingMoveFromHere) dev.jellystructure.ravilo.ui.music.OwnMoveStop.current.arm()
        sentMoveRef = if (it != null) pendingMoveRef else null
        pendingMoveRef = null
        pendingMoveLoad = null; pendingMoveFromHere = false
    }

    /** R266 (dev review item 1) — every LOAD this viewer sends says who is casting, for the Android TV app (Cast
     *  Connect), which plays under that viewer only if it already holds their token. The web receiver ignores it.
     *  R380 (owner 2026-10-09) — and from which device, for the TV's *Playing from {device}*. */
    private fun load(data: CastLoadData) = sender.load(withSender(data))

    private fun withSender(data: CastLoadData): CastLoadData =
        castLoadFromSender(data, userId, runCatching { dev.jellystructure.ravilo.ui.deviceDisplayName() }.getOrNull())

    /**
     * R370 (owner decision 1) — the server asks this app to launch the receiver on [castDeviceId] for someone else's
     * session. Only when this app holds no link of its own (Android keeps one Cast session per app) and its discovery
     * sees the device. The app's root LOADs it on connection, then leaves ([dev.jellystructure.ravilo.ui.music.MusicCast.leaveRelay]).
     */
    fun relayLoad(castDeviceId: String, load: CastLoadData): Boolean {
        dev.jellystructure.ravilo.ui.seams.sessionLog("R370: relay launch on $castDeviceId for ${load.sessionId} at ${load.positionMs} ms (link ${sender.link.value})")
        if (sender.link.value != CastLinkState.NONE) return false
        val r = dev.jellystructure.ravilo.ui.seams.routeForKey(routes.value, castDeviceId) ?: return false
        pendingRelay = load
        pendingMusicHandoff = false
        dev.jellystructure.ravilo.ui.music.MusicCast.relaying = true
        r.select()
        return true
    }

    /** R371 — a room op waiting for this app to join the session's Cast device. */
    private var pendingRoomOp: (() -> Unit)? = null

    /** The Cast device this app's link is on, or null. */
    fun connectedDeviceKey(): String? = if (sender.link.value == CastLinkState.CONNECTED) linkedDeviceKey() else null

    /**
     * R370 (found with the Mac and the Pixel) — the Cast device the link is on, by the session's device name (Android
     * selects a group route for a Cast session, so `selected` alone is not the device), else the selected route. It rides
     * every hand-off, so the server knows which Cast device a receiver is and lists that place as busy, not free.
     */
    fun linkedDeviceKey(): String? = linkedDeviceKeyOf(routes.value, sender.deviceName.value)

    /**
     * R371 (review items 7 and 8) — the server sent a room op to this app as the relay: join the session's Cast device
     * (the receiver keeps playing; the app mirrors nothing — [dev.jellystructure.ravilo.ui.music.MusicCast.relaying]),
     * then act once the link is up.
     */
    fun joinForRooms(castDeviceId: String, act: () -> Unit, placeName: String? = null): Boolean {
        dev.jellystructure.ravilo.ui.seams.sessionLog("R371: join $castDeviceId for a room op (link ${sender.link.value})")
        if (sender.link.value != CastLinkState.NONE) return false
        val r = dev.jellystructure.ravilo.ui.seams.routeForKey(routes.value, castDeviceId, placeName) ?: return false
        pendingRoomOp = act
        pendingMusicHandoff = false
        dev.jellystructure.ravilo.ui.music.MusicCast.relaying = true
        r.select()
        return true
    }

    /**
     * DEB-8808 — a room op's place may be missing from the list for a moment (Play services republishes its Cast routes after a LOAD and while it
     * connects): wait a little for it, as a move does, before saying this app cannot reach it. Null = still not listed.
     */
    suspend fun awaitRoute(castDeviceId: String, placeName: String?): dev.jellystructure.ravilo.ui.seams.CastRoute? {
        dev.jellystructure.ravilo.ui.seams.routeForKey(routes.value, castDeviceId, placeName)?.let { return it }
        // DEB-11017 — Play services' passive discovery had listed the TVs and no speaker: ask it to scan while this waits, and wait longer for it.
        dev.jellystructure.ravilo.ui.seams.sessionLog("R371: $castDeviceId is not in this phone's routes; scanning for it")
        dev.jellystructure.ravilo.ui.seams.RouteScanBoost.acquire()
        try {
            return kotlinx.coroutines.withTimeoutOrNull(ROOM_ROUTE_SCAN_WAIT_MS) { routes.first { l -> dev.jellystructure.ravilo.ui.seams.routeForKey(l, castDeviceId, placeName) != null } }
                ?.let { dev.jellystructure.ravilo.ui.seams.routeForKey(it, castDeviceId, placeName) }
        } finally { dev.jellystructure.ravilo.ui.seams.RouteScanBoost.release() }
    }

    fun roomOpReady(): (() -> Unit)? = pendingRoomOp.also { pendingRoomOp = null }

    /** DEB-8494 (FR-10) — the TV film session this app is the gateway for: its link holds the speakers' group for that TV and nothing else (no music, no hand-back). */
    @kotlin.concurrent.Volatile var gatewaySessionId: String? = null

    /** R371 — when this app last acted on its group's rooms, and the Cast device its link was last on (for a rejoin). */
    @kotlin.concurrent.Volatile var lastRoomOpAtMs: Long? = null
    @kotlin.concurrent.Volatile var lastLinkedKey: String? = null
    /** The session's place (its group's leader) as the server named it with the last room op. */
    @kotlin.concurrent.Volatile var lastPlaceCastDeviceId: String? = null
    /** DEB-3253 (DEB-2628 FR-11) — the last room op was made on a station, which has no server session for the rejoin to look up. */
    @kotlin.concurrent.Volatile var lastRoomOpOnRadio: Boolean = false

    /**
     * R371 (found on the Pixel 9 Pro, 10:25:37) — select [castDeviceId] again after the session dropped under a room op:
     * the SDK joins the receiver that is still playing (no LOAD — nothing is handed off). False while the device is not
     * listed yet (Play services restarts its provider first).
     */
    fun rejoin(castDeviceId: String): Boolean {
        if (sender.link.value != CastLinkState.NONE) return true
        val r = dev.jellystructure.ravilo.ui.seams.routeForKey(routes.value.filter { it.kind != "group" }, castDeviceId) ?: return false
        pendingMusicHandoff = false
        dev.jellystructure.ravilo.ui.music.MusicCast.relaying = false
        dev.jellystructure.ravilo.ui.seams.sessionLog("R371: rejoining ${r.name} ($castDeviceId), still playing after the session dropped")
        r.select()   // Android re-posts to the main looper (selectRoute)
        return true
    }

    /** The relay's LOAD is out: nothing more is pending. */
    fun relayLoaded(): CastLoadData? = pendingRelay.also { pendingRelay = null }

    /** R368 (FR-R368-9) — next on the bar, where control already works today (the cast this app sent). */
    var sessionNext: ((dev.jellystructure.shared.tv.SessionView) -> Unit)? = { _ ->
        if (dev.jellystructure.ravilo.ui.music.MusicCast.linked.value) dev.jellystructure.ravilo.ui.music.MusicPlayback.next() else command("next")
    }

    /** DEB-2667 (one-remote FR-7) — Stop on the desktop capsule: the playback ends wherever it plays. R369's wiring sets this. */
    var sessionStop: ((dev.jellystructure.shared.tv.SessionView) -> Unit)? = null

    /** R368 — a *Playing everywhere* row opened (R369 sets this to open the session's remote). */
    var openSession: (dev.jellystructure.shared.tv.SessionView) -> Unit = {}

    fun command(type: String, index: Int? = null, size: String? = null) {
        sender.send(json.encodeToString(CastCommand.serializer(), CastCommand(type, index, size)))
    }
}

/**
 * R266 / R380 — what every LOAD carries about who casts: the viewer ([userId], kept if the load already names one) and
 * the sender's own device name ([senderName], kept if already set; a blank name is left out).
 */
internal fun castLoadFromSender(data: CastLoadData, userId: String?, senderName: String?): CastLoadData =
    data.copy(userId = data.userId ?: userId, senderName = data.senderName ?: senderName?.trim()?.takeIf { it.isNotEmpty() })

/**
 * R265 (FR-R265-7) — the one screen the phone reconnects to on start or return: online, something loaded
 * and not finished, started by [userId]. Someone else's session is never adopted (236's 409 rule), and a
 * screen that does not say whose it is (`session_user_id` absent) is not assumed to be this viewer's.
 */
fun reconnectsTo(d: RemoteDevice, userId: String): Boolean {
    val np = d.nowPlaying ?: return false
    return d.online && np.loaded && !np.ended && np.sessionUserId == userId
}

/** R265 — an open "Play on a TV" sheet, and what it should start on a tapped screen (null: join only). */
data class SheetRequest(val playContext: ScreenPlayContext?, val music: Boolean = false)

val LocalCast = staticCompositionLocalOf<CastController?> { null }

/** R324 (FR-R324-1) — true while the app is in the listening mode, so the app bar's glyph opens the music-mode sheet. */
val LocalMusicMode = staticCompositionLocalOf { false }

/** R245 (FR-R245-4) — set by the app while the local player is on screen: called with the live position
 *  the instant a cast session connects, so the player stops and the remote takes over — one act. */
val LocalCastHandoff = staticCompositionLocalOf<((positionMs: Long) -> Unit)?> { null }

/**
 * FR-R245-1 / R265 FR-R265-1 — the cast button, on every app bar, present when EITHER capability exists
 * ([LocalCast] is non-null exactly then — see [dev.jellystructure.ravilo.ui.RaviloApp]'s `castActive`).
 *
 * One glyph, one sheet, on every platform: the Cast mark in its two forms (idle · connected, with a pulse
 * while connecting), opening Ravilo's own "Play on a TV" sheet — never the platform's dialog. On Android
 * the SDK's Chromecasts are rows inside that sheet ([rememberCastRoutes]); a TV running R264's receiver
 * and (on Safari) AirPlay are rows beside them. The owner accepted that the mark is a little misleading
 * for a TV that is not a Chromecast; the sheet's first line, *Play on a TV*, is what makes it plain.
 */
@Composable
fun CastButton(modifier: Modifier = Modifier, playContext: ScreenPlayContext? = null) {
    // R286 (FR-R286-1) — never on a TV. Casting sends playback *to* a screen and the TV is the screen
    // (236/R264 make it a receiver), so the glyph was backwards there; it was also unreachable, because
    // the TV app bar's D-pad chain hops nav -> search -> avatar and never through it. The gate lives
    // here rather than at the three call sites so a fourth inherits it — which is how it reached the
    // player's chrome to begin with. `isTvPlatform`, not a width: R256 is why (a 540dp TV is a TV).
    if (isTvPlatform) return
    val musicMode = LocalMusicMode.current
    // R360 (FR-R360-1/-6) — present only when the sheet would list something (or a cast is on): one rule, here.
    val cast = LocalCast.current
    if (!rememberCastIconShown(cast, musicMode) || cast == null) return
    val link by cast.sender.link.collectAsState()
    // R265 (FR-R265-4) — AirPlay has no sender and no session here, only the <video>'s own state; while
    // the picture is on an AirPlay TV the glyph takes its connected form (WebKit names no TV to show).
    val airplaying by (platformAirPlay?.wireless ?: remember { MutableStateFlow(false) }).collectAsState()
    Box(
        modifier.size(40.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { cast.openSheet(playContext, music = musicMode) },
        contentAlignment = Alignment.Center,
    ) {
        CastMarkGlyph(tint = RaviloTheme.colors.text, link = if (airplaying) CastLinkState.CONNECTED else link)
        SessionCountBadge(Modifier.align(Alignment.TopEnd))   // R368 — outside any clip, so it overhangs the corner
    }
}

/** R368 (FR-R368-7) — the glyph's count of sessions playing NOT on this device; absent at 0. */
@Composable
internal fun SessionCountBadge(modifier: Modifier = Modifier) {
    val n = dev.jellystructure.ravilo.ui.sessions.sessionsElsewhereCount(rememberSessionsState().sessions) ?: return
    val colors = RaviloTheme.colors
    Box(
        modifier.padding(top = 1.dp, end = 0.dp).height(17.dp).background(colors.accent, RoundedCornerShape(9.dp)).padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) { Text(n.toString(), color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = Sora) }
}

/** R265 — the root-level host for [CastController.sheet]; RaviloApp draws it once, above every screen. */
@Composable
fun CastSheetHost(cast: CastController) {
    val request by cast.sheet.collectAsState()
    // R360 (dev review item 5) — discovery moved up from the sheet: one scan for the whole app while it is on screen
    // (R293), published on the controller so every glyph's rule reads it (desktop's acquire() keeps one acquirer).
    val routes = dev.jellystructure.ravilo.ui.seams.rememberCastRoutes(cast.appId, discovering = dev.jellystructure.ravilo.ui.seams.rememberAppOnScreen())
    SideEffect { cast.publishRoutes(routes) }
    val airplay = platformAirPlay
    val airplayAvailable by (airplay?.available ?: remember { MutableStateFlow(false) }).collectAsState()
    ScreensSheet(
        cast = cast, open = request != null, onClose = cast::closeSheet, playContext = request?.playContext, music = request?.music == true,
        // R265 (FR-R265-4) / R270 (FR-R270-1) — the footnote row, only where WebKit reported a target.
        airplayAvailable = airplayAvailable, onAirplay = { airplay?.showPicker() },
        onOpenSession = { v -> cast.openSession(v) },
        onSessionPlayPause = { v -> cast.sessionPlayPause(v) },
    )
}

/**
 * R270 (FR-R270-2) — the full caveat, shown once, at the moment it becomes true: when the picture moves
 * to an AirPlay TV, *"Your phone has to stay on and in Ravilo — the TV stops when you close the app."*
 * for ~2.5 s, then gone. The spec's *"Playing on {TV} · keep Ravilo open"* needs the TV's name, which
 * WebKit never gives a page (it reports only that the target is wireless), so the bar says the sentence
 * the footnote compresses instead — never a line with a hole where a name should be. Drawn over every
 * screen, the player included: that is where an AirPlay session starts.
 */
@Composable
fun AirPlayNoticeBar() {
    val airplay = platformAirPlay ?: return
    val wireless by airplay.wireless.collectAsState()
    var shown by remember { mutableStateOf(false) }
    var was by remember { mutableStateOf(wireless) }
    LaunchedEffect(wireless) {
        val started = wireless && !was
        was = wireless
        if (started) { shown = true; delay(2_500); shown = false } else if (!wireless) shown = false
    }
    AnimatedVisibility(visible = shown, enter = slideInVertically { -it } + fadeIn(tween(160)), exit = slideOutVertically { -it } + fadeOut(tween(200))) {
        Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 60.dp).padding(horizontal = 12.dp)) {
            Text(
                str("screens.airplay_notice"), color = Color.White, fontSize = 13.sp, fontFamily = Sora, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().background(RaviloTheme.colors.accent.copy(alpha = 0.92f), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}

/**
 * FR-R245-1's two forms of the Cast mark, drawn rather than borrowed from the SDK's `MediaRouteButton`
 * (which opens the SDK's dialog and exists only on Android): a frame open at its lower-left corner with
 * three waves; **connected** fills the frame. While connecting or reconnecting the waves pulse.
 */
@Composable
internal fun CastMarkGlyph(tint: Color, link: CastLinkState, sizeDp: Int = 24) {
    val pulsing = link == CastLinkState.CONNECTING || link == CastLinkState.RECONNECTING
    val castPhase = rememberSteppedPhase(pulsing, 1400)   // R383 — stepped; 0.35 → 1 → 0.35 over 1.4 s, as the reversing 700 ms tween was
    val pulse = if (pulsing) 0.35f + 0.65f * (if (castPhase < 0.5f) castPhase * 2f else (1f - castPhase) * 2f) else 1f
    val connected = link == CastLinkState.CONNECTED
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width; val h = size.height
        val stroke = w * 0.085f
        val l = w * 0.08f; val t = h * 0.17f; val r = w * 0.92f; val b = h * 0.83f
        val frame = Path().apply {
            moveTo(l, t + h * 0.20f); lineTo(l, t); lineTo(r, t); lineTo(r, b); lineTo(l + w * 0.40f, b)
        }
        drawPath(frame, tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (connected) {
            val hole = Path().apply { addOval(Rect(center = Offset(l, b), radius = w * 0.50f)) }
            clipPath(hole, clipOp = ClipOp.Difference) {
                drawRect(tint, topLeft = Offset(l + w * 0.13f, t + h * 0.13f), size = Size(r - l - w * 0.26f, b - t - h * 0.26f))
            }
        }
        val waves = tint.copy(alpha = tint.alpha * pulse)
        drawArc(waves, startAngle = -90f, sweepAngle = 90f, useCenter = true,
            topLeft = Offset(l - w * 0.13f, b - w * 0.13f), size = Size(w * 0.26f, w * 0.26f))
        for (radius in listOf(w * 0.27f, w * 0.41f)) {
            drawArc(waves, startAngle = -90f, sweepAngle = 90f, useCenter = false,
                topLeft = Offset(l - radius, b - radius), size = Size(radius * 2, radius * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round))
        }
    }
}

/** A plain TV-outline mark — screens have no brand glyph of their own the way Chromecast does. */
@Composable
internal fun ScreenCastGlyph(tint: Color, on: Boolean, sizeDp: Int = 22) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width; val h = size.height
        val bodyH = h * 0.72f
        drawRoundRect(if (on) tint else tint.copy(alpha = 0.85f), topLeft = Offset(w * 0.06f, 0f), size = Size(w * 0.88f, bodyH), cornerRadius = CornerRadius(w * 0.08f), style = Stroke(width = h * 0.09f))
        drawLine(tint, Offset(w * 0.36f, h * 0.94f), Offset(w * 0.64f, h * 0.94f), strokeWidth = h * 0.09f, cap = StrokeCap.Round)
    }
}

/** FR-R245-3 — connecting is a bar, not a screen: "Connecting to {device}…" → "Casting to {device}",
 *  retiring ~2 s after it connects; "Reconnecting to {device}…" on app start (FR-R245-5). */
@Composable
fun CastConnectingBar() {
    val cast = LocalCast.current ?: return
    val colors = RaviloTheme.colors
    val link by cast.sender.link.collectAsState()
    val device by cast.sender.deviceName.collectAsState()
    var shownConnectedUntil by remember { mutableStateOf(false) }
    LaunchedEffect(link) {
        shownConnectedUntil = link == CastLinkState.CONNECTED
        if (link == CastLinkState.CONNECTED) { delay(2_000); shownConnectedUntil = false }
    }
    // Nothing without a name: "Casting to" with a hole where the TV should be (seen on the Pixel 9 during
    // a resume, before the SDK had the device again) is worse than no bar — R270 FR-R270-5's rule.
    // The last name seen, for the bar's exit animation, which outlives the name itself.
    val lastName = remember { mutableStateOf<String?>(null) }
    SideEffect { device?.let { lastName.value = it } }
    val visible = device != null &&
        (link == CastLinkState.CONNECTING || link == CastLinkState.RECONNECTING || (link == CastLinkState.CONNECTED && shownConnectedUntil))
    AnimatedVisibility(visible = visible, enter = slideInVertically { -it } + fadeIn(tween(160)), exit = slideOutVertically { -it } + fadeOut(tween(200))) {
        val name = device ?: lastName.value.orEmpty()
        val text = when (link) {
            CastLinkState.CONNECTING -> str("cast.connecting", mapOf("device" to name))
            CastLinkState.RECONNECTING -> str("cast.reconnecting", mapOf("device" to name))
            else -> str("cast.connected", mapOf("device" to name))
        }
        // R337 — in a computer's window the same sentence is a small glass pill at the head of the page, not a bar
        // across the sidebar and the title area.
        if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) Box(Modifier.fillMaxWidth().padding(top = 58.dp), contentAlignment = Alignment.Center) {
            Row(
                Modifier.deskGlass(RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DeskIcon(DeskIcon.CAST, colors.accentSecondary, 15.dp)
                Text(text, color = colors.text, fontSize = 12.5.sp, fontFamily = dev.jellystructure.ravilo.ui.theme.SystemUiFont, fontWeight = FontWeight.SemiBold)
            }
        } else Box(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 60.dp).padding(horizontal = 12.dp),
        ) {
            Text(
                text, color = Color.White, fontSize = 13.sp, fontFamily = Sora, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().background(colors.accent.copy(alpha = 0.92f), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
internal fun PlayPauseGlyph(playing: Boolean, tint: Color, sizeDp: Int) {
    Canvas(Modifier.size(sizeDp.dp)) {
        if (playing) {
            val bw = size.width * 0.28f; val gap = size.width * 0.16f
            drawRect(tint, Offset(size.width / 2 - gap / 2 - bw, 0f), Size(bw, size.height))
            drawRect(tint, Offset(size.width / 2 + gap / 2, 0f), Size(bw, size.height))
        } else {
            val p = Path().apply { moveTo(size.width * 0.18f, 0f); lineTo(size.width, size.height / 2); lineTo(size.width * 0.18f, size.height); close() }
            drawPath(p, tint)
        }
    }
}

/** The landscape art a cast carries (notification + remote card): a still or a backdrop, never a poster. */
fun castArtFor(backdropUrl: String?, stillUrl: String?): String? = stillUrl ?: backdropUrl

/**
 * Builds the receiver's episode list from the player's own entries (ids + the markers it needs). DEB-8622 (FR-5): each entry carries
 * its season, episode number and air date for the card the receiver reports when it advances to it, and its poster (the season's, else
 * [seriesPosterUrl]) only where it changes along the list — a season's episodes share one, so a long series stays inside the message.
 */
fun castEpisodes(entries: List<dev.jellystructure.ravilo.ui.screens.PlayerEpisodeEntry>?, seriesPosterUrl: String? = null): List<CastEpisode> {
    var posterBefore: String? = null
    return entries?.map { e ->
        val poster = castPosterOf(e, seriesPosterUrl)
        CastEpisode(
            id = e.id, title = e.title, kicker = e.kicker, stillUrl = e.stillUrls.firstOrNull { it != null },
            introStartMs = e.segments.introStartMs, introEndMs = e.segments.introEndMs, creditsStartMs = e.segments.creditsStartMs,
            season = e.seasonNumber, episode = e.episodeNumber, airDate = e.airDate,
            posterUrl = poster?.takeIf { it != posterBefore },
        ).also { if (poster != null) posterBefore = poster }
    } ?: emptyList()
}

/** DEB-8622 (FR-5) — what a move's LOAD titles the item: an episode's own name (a session's title is its series'), else the session's. */
internal fun castMoveTitleOf(v: dev.jellystructure.shared.tv.SessionView): String = v.card?.episodeTitle ?: v.title ?: ""

/** DEB-8622 (FR-5) — the parts of the card of the film or episode session [v] plays: its series, numbers, year, date and poster. */
internal fun castFactsOfSession(v: dev.jellystructure.shared.tv.SessionView): CastCardFacts =
    CastCardFacts(v.seriesName, v.card?.season, v.card?.episode, v.card?.year, v.card?.airDate, v.card?.posterUrl)

/** DEB-8622 (FR-4) — an entry's portrait poster: its season's own (R194), else the series'. */
private fun castPosterOf(e: dev.jellystructure.ravilo.ui.screens.PlayerEpisodeEntry, seriesPosterUrl: String?): String? =
    (e.seasonPosterUrl ?: seriesPosterUrl)?.takeIf { it.isNotBlank() }

/**
 * DEB-8622 (FR-5) — the parts of the card of the episode [entry] plays in [seriesName]: the numbers and date of the entry, and the
 * poster R194 chose (the season's, else [seriesPosterUrl]). A group's entry has no episode number, and its kicker stands for the code.
 */
fun castFactsOf(entry: dev.jellystructure.ravilo.ui.screens.PlayerEpisodeEntry?, seriesName: String?, seriesPosterUrl: String?): CastCardFacts =
    CastCardFacts(
        seriesName = seriesName, season = entry?.seasonNumber, episode = entry?.episodeNumber, airDate = entry?.airDate,
        posterUrl = entry?.let { castPosterOf(it, seriesPosterUrl) } ?: seriesPosterUrl,
    )

/**
 * DEB-2939 (FR-14) — what the app sends the receiver as the queue of a series episode: the player's whole season rail and
 * the place in it, except that an episode with nothing after it (a newest-first series) goes alone — the receiver then has
 * nothing to advance to. The receiver is unchanged.
 */
fun castQueueFor(
    entries: List<dev.jellystructure.ravilo.ui.screens.PlayerEpisodeEntry>?,
    currentIndex: Int,
    nothingFollows: Boolean,
    seriesPosterUrl: String? = null,
): Pair<List<CastEpisode>, Int> {
    val all = castEpisodes(entries, seriesPosterUrl)
    return if (nothingFollows) all.getOrNull(currentIndex)?.let { listOf(it) to 0 } ?: (all to currentIndex) else all to currentIndex
}

/** The connected Chromecast's name, or null when nothing is connected — for "Play on {device}" (FR-R245-4). */
@Composable
fun castConnectedDeviceName(): String? {
    val cast = LocalCast.current ?: return null
    val link by cast.sender.link.collectAsState()
    val device by cast.sender.deviceName.collectAsState()
    val routes by cast.routes.collectAsState()
    // R329 (found live 2026-10-09) — the film detail's Play never says *Play on* an audio-only speaker.
    return if (link == CastLinkState.CONNECTED && castsVideoTo(routes, device)) device else null
}

/** DEB-7939 — how long a move waits for the Cast route it was told to LOAD on to be listed (Play services republishes its list while it connects). */
private const val MOVE_ROUTE_WAIT_MS = 3_000L
/** DEB-11017 — a room op's wait for a route while it scans actively. */
private const val ROOM_ROUTE_SCAN_WAIT_MS = 6_000L
