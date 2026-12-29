package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.WaitIndicator
import dev.jellystructure.ravilo.ui.components.WaitSize
import androidx.compose.ui.focus.onFocusChanged
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import dev.jellystructure.ravilo.ui.seams.ScrubPreviewSheets
import dev.jellystructure.ravilo.ui.seams.decodeScrubSheet
import dev.jellystructure.shared.tv.ScrubPreviewFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.LocalPortrait
import dev.jellystructure.ravilo.ui.components.CastController
import dev.jellystructure.ravilo.ui.components.PlayPauseGlyph
import dev.jellystructure.ravilo.ui.i18n.LocalLang
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.seams.CastRemoteStatus
import dev.jellystructure.ravilo.ui.seams.PlayerAudioTrack
import dev.jellystructure.ravilo.ui.seams.PlayerSubtitleTrack
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import dev.jellystructure.ravilo.ui.theme.RaviloColors
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.Sora
import dev.jellystructure.ravilo.ui.theme.SpaceGrotesk
import kotlinx.coroutines.delay
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.testTag
import dev.jellystructure.ravilo.ui.components.DeskIcon
import dev.jellystructure.ravilo.ui.components.MusicGlyph
import dev.jellystructure.ravilo.ui.components.MusicIcon
import dev.jellystructure.ravilo.ui.components.placeIcon
import dev.jellystructure.ravilo.ui.remote.OneRemote
import dev.jellystructure.ravilo.ui.remote.RemoteActions
import dev.jellystructure.ravilo.ui.remote.RemoteOnScreen
import dev.jellystructure.ravilo.ui.remote.musicShape
import dev.jellystructure.ravilo.ui.remote.radioShape
import dev.jellystructure.ravilo.ui.remote.offers
import dev.jellystructure.ravilo.ui.remote.offersTracks
import dev.jellystructure.ravilo.ui.remote.viewOnly
import dev.jellystructure.ravilo.ui.sessions.CommandFeedback
import dev.jellystructure.ravilo.ui.sessions.PlayOnStore
import dev.jellystructure.ravilo.ui.sessions.moveTargets

/** The warning colour the remote's alerts and Stop share (the cast sheet's *Stop* row has used it since R265). */
internal val REMOTE_WARN = Color(0xFFFF9B8A)

/**
 * DEB-2185 (FR-1, FR-2) — the one remote: R245's Cast remote, direction 2 · "Now playing", for every film or episode
 * playing anywhere, whether this app cast it or only reaches it through the server. A 16:9 art card on a solid ground
 * (never ink on a picture — a title without art gets a wordmark tile, R243's rule), the place pill as the header AND
 * the way to *Move to…*, kicker + title, *Playing on {place}*, a draggable seek bar, −10 s · ▶/❚❚ · +30 s, the volume
 * (today's, until the volume slice), and a footer of Audio & Subs · Next episode · Stop. What it shows is read from
 * [RemoteModel]; a control the place cannot do is absent, one it cannot reach right now is greyed. Someone else's
 * playback, with the household switch off, is the same remote view-only (FR-8). Leaving never stops the playback.
 */
@Composable
fun OneRemoteScreen(
    remote: OneRemote,
    onBack: () -> Unit,
    /** Ended · "Play again" — the app re-casts the same item from the start. */
    onPlayAgain: (itemId: String) -> Unit,
    /** R299 (FR-R299-2) · Failed · "Play on this phone" — the app ends the cast and opens its own player. */
    onPlayHere: (itemId: String, title: String, kicker: String?) -> Unit,
    /** A computer's window (macOS, Linux): the desktop's failure line, and every control kept on screen (FR-R350-18). A
     *  parameter so a test can draw the computer's remote. */
    desktop: Boolean = dev.jellystructure.ravilo.ui.isDesktopPlatform,
    /** DEB-2225 (FR-4) — the music *Playing* tab shows the remote inside the tab, with the bottom nav under it: no back to draw. */
    embedded: Boolean = false,
) {
    // DEB-2225 (FR-3) — a song or a book is the same remote in its own shape; a station keeps the film's body, as DEB-2660 drew it.
    if (remote.model.musicShape && !remote.model.radioShape) { OneRemoteMusicScreen(remote, onBack, desktop, embedded); return }
    val colors = RaviloTheme.colors
    val portrait = LocalPortrait.current
    val m = remote.model
    val act = remote.actions
    val s = m.status
    val name = m.placeName
    val unreachable = m.unreachable
    // The tracks sheet is drawn at the root (OneRemoteTrackSheetHost), above the bottom bar; leaving the remote closes it.
    SideEffect { RemoteOnScreen.remote.value = remote }
    DisposableEffect(Unit) { onDispose { RemoteOnScreen.trackSheetOpen.value = false; RemoteOnScreen.remote.value = null } }
    var convertedOpen by remember { mutableStateOf(false) }
    var moveOpen by remember { mutableStateOf(false) }
    var confirmStop by remember(m.sessionId) { mutableStateOf(false) }
    LaunchedEffect(moveOpen) { if (moveOpen) PlayOnStore.changed() }
    // Optimistic on drag, resolved to the receiver's number on release (open question 3: it eases by
    // simply adopting the next report; nothing animates a snap).
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPos by remember { mutableLongStateOf(0L) }
    // DEB-8865 (DEB-8849 FR-6) — the picture of the moment on the phone that scrubs: the cast's own cut, read off the session's row, fetched through the
    // sheet route as this phone (FR-4's rule: nothing until the first step, one sheet in flight, two held). No descriptor or no way to fetch: the bubble alone.
    val previews = s.scrubPreviews.takeIf { !m.musicShape && !m.radioShape }
    val loadSheet = remote.extras.scrubSheet
    val sheetScope = rememberCoroutineScope()
    val sheets = remember(previews, loadSheet) {
        if (previews == null || loadSheet == null) null
        else ScrubPreviewSheets<ImageBitmap>(previews, sheetScope) { n -> withContext(Dispatchers.Default) { loadSheet(previews, n)?.let { b -> decodeScrubSheet(b) } } }
    }
    DisposableEffect(sheets) { onDispose { sheets?.release() } }
    LaunchedEffect(sheets, scrubbing, scrubPos) { if (scrubbing) sheets?.aim(scrubPos) }
    // FR-R245-9 · Server busy — the elapsed wait, the one number in the whole viewer half.
    var busyElapsed by remember { mutableIntStateOf(0) }
    LaunchedEffect(s.busySinceMs) {
        val since = s.busySinceMs ?: return@LaunchedEffect
        while (true) { busyElapsed = ((nowMillis() - since) / 1000).toInt().coerceAtLeast(0); delay(1_000) }
    }
    fun doStop() { confirmStop = false; act.stop(); if (m.leavesOnStop) onBack() }

    // R350 (FR-R350-18) — every control on screen on a computer's window, down to its minimum height (600 dp): the art
    // card takes what the controls leave (16:9, never larger than it was), and a short window tightens the spacing and
    // the transport. A phone keeps its own layout (and its scroll).
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.safeDrawing).testTag("one-remote")) {
        val fit = desktop
        val short = fit && maxHeight < REMOTE_SHORT_HEIGHT
        fun gap(d: androidx.compose.ui.unit.Dp) = if (short) d / 2 else d
        RemoteFitLayout(
            fitHeight = if (fit) maxHeight - 16.dp else null,
            artFraction = if (portrait) 1f else 0.6f,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            top = {
                RemoteHeader(remote, onBack, onMoveOpen = { moveOpen = true })
                Spacer(Modifier.height(gap(18.dp)))
            },
            art = {
                // ── Art card (16:9, solid ground) ──
                val artDim = !s.playing || unreachable || s.failed
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceVariant).alpha(if (artDim) 0.6f else 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    val art = s.artUrl
                    // DEB-2660 (FR-11) — a station's logo is a square on the station's own gradient, with the radio mark, as in FR-10's Playing.
                    if (m.radioShape) dev.jellystructure.ravilo.ui.music.StationSquare(
                        dev.jellystructure.ravilo.ui.music.castRadioLive(s).station, Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true), corner = 16.dp)
                    else if (art != null) RemoteImage(url = art, contentDescription = s.title, modifier = Modifier.fillMaxSize(), contentScale = if (m.musicShape) ContentScale.Fit else ContentScale.Crop, requestedWidth = 1280)
                    else Text(s.title ?: name, color = colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(24.dp))
                    if (s.buffering && !unreachable) WaitIndicator(WaitSize.Alone)
                }
            },
            bottom = {
                Spacer(Modifier.height(gap(16.dp)))

                // ── Kicker + title + state line ──
                // DEB-8865 (DEB-8849 FR-4, FR-6) — the title sits under FR-4's tile: it fades out for any drag of the bar (0.2 s, at once with reduced motion) and back on release.
                Column(Modifier.handsetStepAside(scrubbing, REMOTE_TITLE_TAG), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!m.musicShape) s.kicker?.let { Text(it.uppercase(), color = colors.accentSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, maxLines = 1) }
                Text(s.title ?: str("loading"), color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                // DEB-2611 — a song's artist, a book's chapter: under the title, not over it.
                if (m.musicShape) s.kicker?.let { Text(it, color = colors.textSecondary, fontSize = 15.sp, fontFamily = Sora, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("remote-artist")) }
                Spacer(Modifier.height(4.dp))
                val state = remoteState(s, unreachable)
                RemoteStateLines(remote, desktop, busyElapsed, onConverted = { convertedOpen = true })
                Spacer(Modifier.height(gap(18.dp)))

                // ── Next-up mirrored (the receiver owns the countdown; cancelling is SENT) ──
                val nextUp = s.nextUpSecs
                val asking = s.stillWatching   // DEB-5843 (FR-7) — the receiver asks *Are you still watching?*: one button in the countdown's place
                if ((nextUp != null || asking) && !unreachable && !m.viewOnly && m.canNextUp && !m.radioShape) {   // DEB-2660 — a station has no *Up next*
                    Column(
                        Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(14.dp)).padding(14.dp),
                    ) {
                        Text(str(if (asking) "player.still_watching" else "player.up_next"), color = colors.accentSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                        Text(s.nextTitle ?: str("detail.episode"), color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (asking) RemotePill(str("player.continue_watching"), primary = true) { act.nextUpPlay() }
                            else if (nextUp != null) {
                                RemotePill(str("player.play_in", mapOf("secs" to nextUp.toString())), primary = true) { act.nextUpPlay() }
                                RemotePill(str("player.watch_credits"), primary = false) { act.nextUpCancel() }
                            }
                        }
                    }
                    Spacer(Modifier.height(gap(18.dp)))
                }

                // ── Seek bar + times (read-only for someone else's, and where the place takes no seek) ──
                val seekOffered = m.offers("seek") && !m.viewOnly && !m.radioShape
                val transportEnabled = remoteTransportEnabled(s, unreachable)
                if (m.radioShape) {
                    // DEB-2660 (FR-11) — a station has no seek bar and no times: LIVE takes its place while it plays, and nothing does while it is stopped or failed.
                    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp).testTag("remote-live"), verticalAlignment = Alignment.CenterVertically) {
                        if (s.playing && !s.failed && !unreachable) dev.jellystructure.ravilo.ui.music.RadioLiveMark()
                        if (m.feedback == CommandFeedback.SPINNER) WaitIndicator(modifier = Modifier.padding(start = 10.dp).testTag("remote-spinner"))
                    }
                } else {
                RemoteSeekBar(
                    colors = colors, positionMs = if (scrubbing) scrubPos else s.positionMs, durationMs = s.durationMs, enabled = transportEnabled && seekOffered,
                    readOnly = !seekOffered,
                    onSeekStart = { ms -> scrubbing = true; scrubPos = ms },
                    onSeekDrag = { ms -> scrubPos = ms },
                    onSeekEnd = { scrubbing = false; act.seekTo(scrubPos) },
                    scrubbing = scrubbing, scrubPos = scrubPos, scrubPreview = sheets?.let { h -> { ms -> h.frameAt(ms) } },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(hmsLabel(if (scrubbing) scrubPos else s.positionMs), color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora)
                    if (m.feedback == CommandFeedback.SPINNER) WaitIndicator(modifier = Modifier.testTag("remote-spinner"))
                    Text(hmsLabel(s.durationMs), color = colors.textDim, fontSize = 13.sp, fontFamily = Sora)
                }
                }
                // DEB-2667 (FR-8, FR-15) — why there is nothing to press, under the read-only bar.
                ViewOnlyLine(m)

                // ── Transport (absent for someone else's; each control only where the place obeys its op) ──
                if (!m.viewOnly) {
                    Spacer(Modifier.height(gap(16.dp)))
                    val canToggle = m.offers("play") || m.offers("pause")
                    val skip = if (short) 44.dp else 54.dp
                    val playPause: @Composable () -> Unit = {
                        if (canToggle) RemotePlayCircle(if (short) 64.dp else 80.dp, 30, s.playing, s.buffering, transportEnabled) { if (s.playing) act.pause() else act.play() }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (short) 16.dp else 30.dp),
                        modifier = Modifier.alpha(if (!transportEnabled) 0.4f else if (m.feedback == CommandFeedback.DIM) 0.5f else 1f).testTag("remote-transport")) {
                        if (m.radioShape) {
                            // DEB-2660 (FR-11) — ⏯ alone: no shuffle, previous, next, repeat or skip.
                            playPause()
                        } else {
                            if (seekOffered) RemoteSkip(label = "10 s", back = true, enabled = transportEnabled, colors = colors, size = skip) { act.seekTo((s.positionMs - 10_000L).coerceAtLeast(0L)) }
                            playPause()
                            if (seekOffered) RemoteSkip(label = "30 s", back = false, enabled = transportEnabled, colors = colors, size = skip) { act.seekTo((s.positionMs + 30_000L).coerceAtMost(s.durationMs.coerceAtLeast(0L))) }
                        }
                    }
                    // DEB-2185 (FR-10) — the volume row: one slider over the link, or R371's master and rooms through the server.
                    if (!unreachable) {
                        remote.linkVolume?.let { vol -> Spacer(Modifier.height(gap(18.dp))); vol(Modifier.widthIn(max = 360.dp).fillMaxWidth()) }
                        remote.sessionVolume?.invoke()
                    }
                }
                Spacer(Modifier.height(gap(22.dp)))

                // ── FR-7 — Stopping someone else's asks first, every time, with one inline confirm ──
                if (confirmStop && m.confirmStop && !m.viewOnly) {
                    Column(Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(14.dp)).padding(14.dp).testTag("remote-stop-confirm")) {
                        Text(str("session.stop_person", mapOf("person" to m.ownerName.orEmpty(), "title" to (s.title ?: name))), color = colors.text, fontSize = 15.sp, fontFamily = Sora)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            RemotePill(str("cast.stop_room"), primary = true, modifier = Modifier.weight(1f).testTag("remote-stop-yes")) { doStop() }
                            RemotePill(str("action.cancel"), primary = false, modifier = Modifier.weight(1f).testTag("remote-stop-no")) { confirmStop = false }
                        }
                    }
                    Spacer(Modifier.height(gap(12.dp)))
                }

                // ── Footer / state actions (none for someone else's: FR-8) ──
                when {
                    m.viewOnly -> {}
                    state == RemoteState.FAILED -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // DEB-2660 (FR-11) — a station that could not play is sent to the speaker again; there is no *Play here* for it.
                        if (m.radioShape) RemotePill(str("music.try_again"), primary = true, modifier = Modifier.testTag("remote-retry-radio")) { dev.jellystructure.ravilo.ui.music.MusicCast.retryRadio() }
                        s.itemId?.takeIf { !m.radioShape }?.let { id -> RemotePill(str(dev.jellystructure.ravilo.ui.seams.CastPlatform.playHereKey), primary = true) { onPlayHere(id, s.title ?: "", s.kicker) } }
                        if (m.offers("stop")) RemotePill(str("cast.stop_room"), primary = false, modifier = Modifier.testTag("remote-stop")) { doStop() }
                    }
                    s.ended -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        s.itemId?.takeIf { !m.radioShape }?.let { id -> RemotePill(str("action.play_again"), primary = true) { onPlayAgain(id) } }
                        if (m.leavesOnStop) RemotePill(str("cast.stop_room"), primary = false, modifier = Modifier.testTag("remote-stop")) { doStop() }
                        else RemotePill(str("action.close"), primary = false, modifier = Modifier.testTag("remote-close"), onClick = onBack)
                    }
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        if (m.offersTracks()) RemotePill(str("player.audio_subs"), primary = false, modifier = Modifier.weight(1f).testTag("remote-tracks")) { RemoteOnScreen.trackSheetOpen.value = true }
                        if (s.hasNext && m.offers("next") && !m.radioShape) RemotePill(str("player.next"), primary = false, modifier = Modifier.weight(1f).testTag("remote-next")) { act.next() }
                        if (m.offers("stop")) RemotePill(str("cast.stop_room"), primary = false, modifier = Modifier.weight(1f).testTag("remote-stop")) {
                            if (m.confirmStop) confirmStop = true else doStop()
                        }
                    }
                }
                Spacer(Modifier.height(gap(24.dp)))
            },
        )
    }

    if (convertedOpen) ConvertedPopover(deviceName = name, colors = colors) { convertedOpen = false }
    if (moveOpen) MoveToSheet(remote, onClose = { moveOpen = false })
}

/**
 * The remote's state line and what hangs off it (FR-5.4): *Playing on {place}* / *Paused on {place}* or the server's own
 * words, *Lost contact* with *Try again*, a failed or ended playback, the busy wait and the quiet *converted* note. One
 * block for every kind, so a song's remote and a film's say the same thing the same way.
 * [start] aligns the lines to the start, as a song's remote draws them (revision 3); a film's are centred.
 * [lineOverride] is the words a song on this device says instead of *Playing on {place}* (*Playing here*, FR-4).
 */
@Composable
internal fun RemoteStateLines(remote: OneRemote, desktop: Boolean, busyElapsed: Int, onConverted: () -> Unit, lineOverride: String? = null, start: Boolean = false) {
    val colors = RaviloTheme.colors
    val m = remote.model
    val s = m.status
    val act = remote.actions
    val name = m.placeName
    val unreachable = m.unreachable
    val ta = if (start) TextAlign.Start else TextAlign.Center
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (start) Alignment.Start else Alignment.CenterHorizontally) {
                val state = remoteState(s, unreachable)
                val stateLine = m.line ?: lineOverride.takeIf { state == RemoteState.PLAYING || state == RemoteState.PAUSED } ?: when (state) {
                    RemoteState.FAILED -> if (m.here && m.musicShape) str("music.fail_t") else str("cast.failed", mapOf("device" to name))
                    RemoteState.UNREACHABLE -> str("cast.lost", mapOf("device" to name))
                    RemoteState.NO_SERVER -> str("cast.no_server")
                    RemoteState.BUSY -> str("srv.busy")
                    RemoteState.ENDED -> str("player.end_of_episode").takeIf { s.hasNext } ?: str("player.end_of_movie")
                    RemoteState.PLAYING -> str("cast.playing_on", mapOf("device" to name))
                    RemoteState.PAUSED -> str("cast.paused_on", mapOf("device" to name))
                }
                val alert = m.lineAlert || state == RemoteState.UNREACHABLE || state == RemoteState.FAILED
                // FR-5.4 — *Lost contact* (and *Can't reach*) carry *Try again* beside the line; an offline place has none.
                if (m.unreachable && m.retryable) Row(
                    Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(14.dp)).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).testTag("remote-lost"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stateLine, color = REMOTE_WARN, fontSize = 14.sp, fontFamily = Sora, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    RemotePill(str("action.retry"), primary = false, modifier = Modifier.testTag("remote-retry")) { act.retry() }
                } else Text(stateLine, color = if (alert) REMOTE_WARN else colors.textSecondary, fontSize = 14.sp, fontFamily = Sora, textAlign = ta, modifier = Modifier.testTag("remote-state-line"))
                m.subLine?.let { Text(it, color = colors.textDim, fontSize = 13.sp, fontFamily = Sora, textAlign = ta, modifier = Modifier.padding(top = 4.dp)) }
                // second line for the two "cannot" states + the busy wait
                if (m.line == null) when (state) {
                    RemoteState.FAILED -> Text(str(if (m.here && m.musicShape) "music.fail_p" else if (desktop) "cast.failed_sub_desk" else "cast.failed_sub"), color = colors.textDim, fontSize = 13.sp, fontFamily = Sora, textAlign = ta, modifier = Modifier.padding(top = 4.dp))
                    RemoteState.UNREACHABLE -> Text(str("cast.lost_sub"), color = colors.textDim, fontSize = 13.sp, fontFamily = Sora, textAlign = ta, modifier = Modifier.padding(top = 4.dp))
                    RemoteState.NO_SERVER -> Text(str("cast.no_server_sub"), color = colors.textDim, fontSize = 13.sp, fontFamily = Sora, textAlign = ta, modifier = Modifier.padding(top = 4.dp))
                    RemoteState.BUSY -> Text("${str("srv.busy_sub")} · ${str("cast.waiting", mapOf("n" to busyElapsed.toString()))}", color = colors.textDim, fontSize = 13.sp, fontFamily = Sora, textAlign = ta, modifier = Modifier.padding(top = 4.dp))
                    else -> {}
                }
                // ── FR-R245-19 — the stream is a conversion, not the file: say so, quietly, and explain on tap.
                // Shown only while the receiver has media and is reachable; never a codec, protocol or product name.
                if (s.transcoding && s.loaded && !unreachable && !s.noServer && !s.ended) {
                    Row(
                        Modifier.padding(top = 6.dp).clip(RoundedCornerShape(14.dp))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onConverted() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InfoGlyph(colors.textDim)
                        Spacer(Modifier.width(6.dp))
                        Text(str("cast.converted", mapOf("device" to name)), color = colors.textDim, fontSize = 13.sp, fontFamily = Sora)
                    }
                }
    }
}

/**
 * FR-6 — the remote's header: back (or its held-open slot), the place pill that names the place and opens *Move to…*, and
 * [trailing] in the right slot (a song's ⋯; the film's slot stays empty so the pill sits in the same place).
 * [back] false is the Playing tab's, a page with no way back to draw (revision 3's `-a-music-here`).
 */
@Composable
internal fun RemoteHeader(remote: OneRemote, onBack: () -> Unit, back: Boolean = true, trailing: (@Composable () -> Unit)? = null, onMoveOpen: () -> Unit) {
    val colors = RaviloTheme.colors
    val m = remote.model
    val name = m.placeName
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (back) Box(
            Modifier.size(46.dp).clip(CircleShape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(20.dp)) {
                val p = Path().apply { moveTo(size.width * 0.62f, size.height * 0.12f); lineTo(size.width * 0.28f, size.height * 0.5f); lineTo(size.width * 0.62f, size.height * 0.88f) }
                drawPath(p, colors.text, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
            }
        } else Spacer(Modifier.size(46.dp))
        Spacer(Modifier.weight(1f))
        val pillTint = if (m.viewOnly) colors.textSecondary else colors.accentSecondary
        Row(
            Modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(23.dp)).background(colors.surfaceVariant)
                .then(if (m.viewOnly) Modifier else Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    // FR-6 — *Move to…* when the server lists the playback; the platform's own sheet where it does not.
                    if (m.view != null && remote.extras.onMoveTo != null) onMoveOpen() else remote.extras.openCastSheet()
                })
                .padding(horizontal = 16.dp).testTag("remote-place-pill"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeskIcon(placeIcon(m.placeIcon ?: "tv"), pillTint, 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(name, color = pillTint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
            if (!m.viewOnly) Text("  →", color = pillTint, fontSize = 14.sp, fontFamily = Sora)
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) { trailing?.invoke() }
    }
}

/** FR-6 (R372 FR-R372-2/3, `one-remote-a-move-to.png`) — the places, the current one ticked, *Play here* last. */
@Composable
internal fun MoveToSheet(remote: OneRemote, onClose: () -> Unit) {
    val m = remote.model
    val view = m.view ?: return
    val colors = RaviloTheme.colors
    val targets by PlayOnStore.targets.collectAsState()
    HandsetSheet(visible = true, onDismiss = onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("remote-move-sheet")) {
            Text(str("session.move_to"), color = colors.fg, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk, modifier = Modifier.padding(bottom = 8.dp))
            moveTargets(targets.orEmpty(), view).forEach { (t, current) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .then(if (!current) Modifier.clickable { onClose(); remote.extras.onMoveTo?.invoke(view, t) } else Modifier)
                        .testTag("remote-move-${t.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DeskIcon(placeIcon(t.icon), colors.fg, 18.dp)
                    Spacer(Modifier.width(12.dp))
                    val thisDevice = if (dev.jellystructure.ravilo.ui.isDesktopPlatform) str("mode.label_desk") else str("mode.label")
                    Text(if (t.here) thisDevice else t.name, color = colors.fg, fontSize = 15.sp, fontFamily = Sora, modifier = Modifier.weight(1f))
                    if (current) Text("✓", color = colors.fg, fontSize = 16.sp)
                }
            }
            if (remote.extras.onPlayHere != null && !m.here) {
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onClose(); remote.extras.onPlayHere.invoke(view) }.testTag("remote-play-here"),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text(remote.extras.playHereLabel ?: str("cast.play_here"), color = colors.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** FR-R245-19 — a small ⓘ: a ring with a dot and a stem, drawn, so it needs no icon asset on any platform. */
@Composable
internal fun InfoGlyph(color: Color) {
    Canvas(Modifier.size(15.dp)) {
        val r = size.minDimension / 2
        drawCircle(color, radius = r - 1.dp.toPx(), style = Stroke(width = 1.6.dp.toPx()))
        drawCircle(color, radius = 1.1.dp.toPx(), center = Offset(size.width / 2, size.height * 0.30f))
        drawLine(color, Offset(size.width / 2, size.height * 0.45f), Offset(size.width / 2, size.height * 0.74f), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** FR-R245-19 — the explanation, one card over a scrim; tap anywhere to dismiss. */
@Composable
internal fun ConvertedPopover(deviceName: String, colors: RaviloColors, onClose: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).background(colors.surfaceVariant, RoundedCornerShape(20.dp)).padding(22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InfoGlyph(colors.text)
                Spacer(Modifier.width(8.dp))
                Text(str("cast.converted", mapOf("device" to deviceName)), color = colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = SpaceGrotesk)
            }
            Spacer(Modifier.height(10.dp))
            Text(str("cast.converted_body", mapOf("device" to deviceName)), color = colors.textSecondary, fontSize = 14.sp, fontFamily = Sora, lineHeight = 20.sp)
            Spacer(Modifier.height(16.dp))
            RemotePill(str("action.close"), primary = true, modifier = Modifier.fillMaxWidth(), onClick = onClose)
        }
    }
}

/** FR-R245-8 — the remote's audio & subtitles sheet, drawn by RaviloApp at the root (over the bottom bar) while the remote shows. */
@Composable
fun OneRemoteTrackSheetHost() {
    val open by RemoteOnScreen.trackSheetOpen.collectAsState()
    val remote by RemoteOnScreen.remote.collectAsState()
    val r = remote ?: return
    CastTrackSheet(
        actions = r.actions, status = r.model.status, deviceName = r.model.placeName, canSubtitleSize = r.model.canSubtitleSize,
        open = open, onClose = { RemoteOnScreen.trackSheetOpen.value = false },
    )
}

/** The same sheet as R244's local one — one component, two destinations; the only difference is the line naming the place. */
@Composable
private fun CastTrackSheet(actions: RemoteActions, status: CastRemoteStatus, deviceName: String, canSubtitleSize: Boolean, open: Boolean, onClose: () -> Unit) {
    val colors = RaviloTheme.colors
    val lang = LocalLang.current
    var tab by remember { mutableIntStateOf(1) }
    var level by remember { mutableIntStateOf(0) }
    var idx by remember { mutableIntStateOf(0) }
    var vIdx by remember { mutableIntStateOf(0) }
    val audioGroups = remember(status.audioTracks, lang) {
        val effective = status.audioTracks.ifEmpty { listOf(dev.jellystructure.shared.tv.CastTrack(0, "Default", null)) }
        buildLanguageGroups(effective.mapIndexed { i, t ->
            PickerEntryInput(t.language, t.label, forced = false, isDefault = t.isDefault, badges = audioBadges(PlayerAudioTrack(i, t.label ?: "", t.language, isDefault = t.isDefault), null, lang), edition = t.edition)   // DEB-10754 (FR-11)
        })
    }
    val subGroups = remember(status.subtitleTracks, lang) {
        buildLanguageGroups(status.subtitleTracks.mapIndexed { i, t ->
            PickerEntryInput(t.language, t.label, forced = t.forced, isDefault = t.isDefault, badges = subtitleBadges(PlayerSubtitleTrack(i, t.label ?: "", t.language, forced = t.forced, isDefault = t.isDefault), lang))
        })
    }
    val offVersion = PickerVersion(flatIndex = -1, kind = VariantKind.PLAIN, region = null, badges = emptyList(), forced = false, isDefault = false, hadTitleText = false, ordinal = 0, clusterSize = 1)
    val subGroupsWithOff = listOf(PickerLanguage(language = null, isOff = true, versions = listOf(offVersion), isUnnamed = false)) + subGroups
    val groups = if (tab == 0) audioGroups else subGroupsWithOff
    fun retarget(newTab: Int) {
        tab = newTab; level = 0
        val g = if (newTab == 0) audioGroups else subGroupsWithOff
        val sel = if (newTab == 0) status.selectedAudio else status.selectedSub
        idx = g.indexOfFirst { grp -> grp.versions.any { it.flatIndex == sel } }.coerceAtLeast(0)
    }
    LaunchedEffect(open) { if (open) retarget(1) }
    fun choose(flat: Int) {
        if (tab == 0) actions.selectAudio(status.audioTracks.getOrNull(flat)?.trackId)
        else actions.selectSubtitle(if (flat < 0) null else status.subtitleTracks.getOrNull(flat)?.trackId)
        onClose()
    }
    HandsetSheet(visible = open, onDismiss = { if (level == 1) level = 0 else onClose() }) {
        TrackPicker(
            colors = colors, pickerTab = tab, pickerLevel = level,
            audioGroups = audioGroups, subGroups = subGroupsWithOff,
            pickerIdx = idx, pickerVersionIdx = vIdx,
            selectedAudio = status.selectedAudio, selectedSub = status.selectedSub,
            onTapLanguage = { i ->
                idx = i
                val g = groups.getOrNull(i) ?: return@TrackPicker
                if (g.versions.size > 1) { level = 1; vIdx = 0 } else choose(g.versions.first().flatIndex)
            },
            onTapVersion = { i -> vIdx = i; groups.getOrNull(idx)?.versions?.getOrNull(i)?.let { choose(it.flatIndex) } },
            onTapBack = { if (level == 1) level = 0 else onClose() },
            onTapTab = { t -> retarget(t) },
            handset = true,
            extraRow = {
                Column {
                    if (tab == 1 && level == 0 && canSubtitleSize) SubtitleSizeRow(colors, status.subSize, str("cast.applies_on", mapOf("device" to deviceName))) { actions.subtitleSize(it) }
                    else Text(str("cast.applies_on", mapOf("device" to deviceName)), color = Color.White.copy(0.5f), fontSize = 13.sp, fontFamily = Sora, modifier = Modifier.padding(top = 10.dp))
                }
            },
        )
    }
}

/** FR-R350-18 — below this a computer's remote tightens its spacing and its transport. */
private val REMOTE_SHORT_HEIGHT = 760.dp
/** FR-R350-18 — an art card that would be smaller than this is left out rather than drawn as a sliver. */
private val REMOTE_ART_MIN_HEIGHT = 72.dp

/**
 * R350 (FR-R350-18) — the remote's column: [top] (the header), the 16:9 [art] card, then [bottom] (titles, next-up,
 * seek, transport, volume, the footer). The art card is [artFraction] of the width at 16:9, as before; with a
 * [fitHeight] it is no taller than what [top] and [bottom] leave of it (narrower to keep 16:9), and left out below
 * [REMOTE_ART_MIN_HEIGHT]. Without one (a phone) nothing changes: the page scrolls.
 */
@Composable
internal fun RemoteFitLayout(
    fitHeight: androidx.compose.ui.unit.Dp?,
    artFraction: Float,
    modifier: Modifier,
    top: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
    art: @Composable () -> Unit,
    bottom: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
    /** DEB-2225 — a song's cover is a square, and its lyrics fill the room the controls leave; a film's card is 16:9. */
    artShape: RemoteArtShape = RemoteArtShape.WIDE,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val fitPx = fitHeight?.let { with(density) { it.roundToPx() } }
    val minArtPx = with(density) { REMOTE_ART_MIN_HEIGHT.roundToPx() }
    androidx.compose.ui.layout.Layout(
        contents = listOf(
            { Column(horizontalAlignment = Alignment.CenterHorizontally, content = top) },
            art,
            { Column(horizontalAlignment = Alignment.CenterHorizontally, content = bottom) },
        ),
        modifier = modifier,
    ) { (topM, artM, bottomM), constraints ->
        val w = constraints.maxWidth
        val loose = androidx.compose.ui.unit.Constraints(maxWidth = w)
        val t = topM.map { it.measure(loose) }
        val b = bottomM.map { it.measure(loose) }
        val used = t.sumOf { it.height } + b.sumOf { it.height }
        val room = fitPx?.let { it - used }
        val size = when (artShape) {
            RemoteArtShape.WIDE -> remoteArtSize(w, artFraction, room, minArtPx)
            RemoteArtShape.SQUARE -> remoteSquareArtSize(w, artFraction, room, minArtPx)
            RemoteArtShape.FILL -> remoteFillArtSize(w, room, minArtPx)
        }
        val a = if (size == null) emptyList() else artM.map { it.measure(androidx.compose.ui.unit.Constraints.fixed(size.first, size.second)) }
        val height = maxOf(used + (size?.second ?: 0), constraints.minHeight)
        layout(w, height) {
            var y = 0
            for (p in t + a + b) { p.place((w - p.width) / 2, y); y += p.height }
        }
    }
}

/** What the layout's middle slot is: the film's 16:9 card, a song's square cover, or lyrics filling what is left. */
internal enum class RemoteArtShape { WIDE, SQUARE, FILL }

/** DEB-2225 — a song's cover: [fraction] of [width] square, no taller than [room]; left out below [minHeight]. */
internal fun remoteSquareArtSize(width: Int, fraction: Float, room: Int?, minHeight: Int): Pair<Int, Int>? {
    val natural = (width * fraction).toInt().coerceAtLeast(0)
    if (room == null || room >= natural) return if (natural > 0) natural to natural else null
    if (room < minHeight) return null
    return room to room
}

/** DEB-2225 — the lyrics' room: the whole width and what the controls leave, left out below [minHeight]. */
internal fun remoteFillArtSize(width: Int, room: Int?, minHeight: Int): Pair<Int, Int>? =
    if (room == null || room < minHeight || width <= 0) null else width to room

/**
 * FR-R350-18 — the art card's (width, height) in px: [fraction] of [width] at 16:9, no taller than [room] when there is
 * a limit; null (left out) when that leaves less than [minHeight].
 */
internal fun remoteArtSize(width: Int, fraction: Float, room: Int?, minHeight: Int): Pair<Int, Int>? {
    val naturalW = (width * fraction).toInt().coerceAtLeast(0)
    val naturalH = naturalW * 9 / 16
    if (room == null || room >= naturalH) return if (naturalH > 0) naturalW to naturalH else null
    if (room < minHeight) return null
    return room * 16 / 9 to room
}

@Composable
internal fun RemotePill(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    Box(
        modifier
            .heightIn(min = 46.dp)
            .background(if (primary) colors.text else colors.surfaceVariant, RoundedCornerShape(23.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (primary) colors.background else colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Sora, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** DEB-2611 — a song's or a book's transport glyph (shuffle, previous, next, repeat, ∓30 s), on the music glyph set. */
@Composable
internal fun RemoteGlyphButton(icon: MusicIcon, tint: Color, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape)
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) { MusicGlyph(icon, tint, 26.dp) }
}

@Composable
internal fun RemoteSkip(label: String, back: Boolean, enabled: Boolean, colors: RaviloColors, size: androidx.compose.ui.unit.Dp = 54.dp, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(size).clip(CircleShape).background(colors.surfaceVariant)
                .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
                .testTag(if (back) "remote-skip-back" else "remote-skip-fwd"),
            contentAlignment = Alignment.Center,
        ) {
            // R301 — the local player's glyph (R257 FR-R257-6), not a second copy of it.
            SkipGlyph(back = back, tint = colors.text)
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = colors.textSecondary, fontSize = 13.sp, fontFamily = Sora)
    }
}

@Composable
internal fun RemoteSeekBar(
    colors: RaviloColors, positionMs: Long, durationMs: Long, enabled: Boolean, readOnly: Boolean = false, onSeekStart: (Long) -> Unit, onSeekDrag: (Long) -> Unit, onSeekEnd: () -> Unit,
    /** DEB-8865 (DEB-8849 FR-6) — a finger is down; while it is, the time bubble (and, with [scrubPreview], the picture of [scrubPos]) shows above the thumb. */
    scrubbing: Boolean = false, scrubPos: Long = 0L, scrubPreview: ((Long) -> ScrubPreviewFrame<ImageBitmap>)? = null,
) {
    val frac = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    fun posAt(x: Float, w: Int): Long = if (durationMs <= 0 || w <= 0) 0L else ((x / w) * durationMs).toLong().coerceIn(0L, durationMs)
    val accent = colors.accent; val accentS = colors.accentSecondary; val track = colors.surfaceVariant; val thumb = colors.text
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (scrubbing) HandsetScrubTile(colors, scrubPreview, scrubPos, durationMs, frac, maxWidth)
    Canvas(
        Modifier.fillMaxWidth().height(HANDSET_TARGET).testTag(REMOTE_SEEK_TAG)
            .pointerInput(durationMs, enabled) { if (enabled) detectTapGestures(onTap = { o -> onSeekStart(posAt(o.x, size.width)); onSeekEnd() }) }
            .pointerInput(durationMs, enabled) {
                if (enabled) detectDragGestures(
                    onDragStart = { o -> onSeekStart(posAt(o.x, size.width)) },
                    onDrag = { ch, _ -> ch.consume(); onSeekDrag(posAt(ch.position.x, size.width)) },
                    onDragEnd = { onSeekEnd() }, onDragCancel = { onSeekEnd() },
                )
            },
    ) {
        val barH = 5.dp.toPx(); val y = center.y; val w = size.width
        drawRoundRect(track, Offset(0f, y - barH / 2), Size(w, barH), CornerRadius(barH / 2))
        if (frac > 0f) drawRoundRect(Brush.linearGradient(listOf(accent, accentS), Offset.Zero, Offset(w, 0f)), Offset(0f, y - barH / 2), Size(w * frac, barH), CornerRadius(barH / 2))
        if (!readOnly) drawCircle(thumb, 9.dp.toPx(), Offset(w * frac, y))
    }
    }
}

internal const val REMOTE_TITLE_TAG = "remote-title"
internal const val REMOTE_SEEK_TAG = "remote-seek"

internal fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/**
 * DEB-2667 (one-remote FR-8, FR-15) — someone else's playback with the household switch off: one line, under the read-only
 * progress bar, with the person glyph, saying why there is nothing to press (`one-remote-a-someone-else.png`).
 * *{person} is watching* / *is listening* stays under the title.
 */
@Composable
internal fun ViewOnlyLine(m: dev.jellystructure.ravilo.ui.remote.RemoteModel) {
    val who = m.viewOnlyOwner ?: return
    val colors = RaviloTheme.colors
    Row(
        Modifier.padding(top = 18.dp).fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 14.dp).testTag("remote-view-only"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DeskIcon(DeskIcon.PERSON, colors.textSecondary, 20.dp)
        Text(str("session.view_only", mapOf("person" to who)), color = colors.textSecondary, fontSize = 13.5.sp, lineHeight = 19.sp, fontFamily = Sora)
    }
}

/**
 * DEB-11424 (DEB-11324 FR-8) — the remote's play/pause circle, shared by the music and film remotes. On the TV layout it rests on `primaryRest` with an
 * `onAccentDim` glyph and takes FR-1's white face (`faceInk` glyph, 1.05, no shadow) in focus; the phone and the desktop keep the `text` circle.
 */
@Composable
internal fun RemotePlayCircle(size: androidx.compose.ui.unit.Dp, glyphDp: Int, playing: Boolean, buffering: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    val tv = LocalLayoutFamily.current == LayoutFamily.TV
    val click = Modifier.clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    if (!tv) {
        Box(Modifier.size(size).clip(CircleShape).background(colors.text).then(click).testTag("remote-play-pause"), contentAlignment = Alignment.Center) {
            if (buffering && enabled) WaitIndicator(WaitSize.Alone, color = colors.background)
            else PlayPauseGlyph(playing = playing, tint = colors.background, sizeDp = glyphDp)
        }
        return
    }
    var focused by rememberFocusVisual()
    val face = rememberFocusFace(focused, CircleShape, colors.primaryRest, colors.focusRing, GROW_CONTROL)
    Box(face.modifier.size(size).clip(CircleShape).onFocusChanged { focused = it.isFocused }.then(click).testTag("remote-play-pause"), contentAlignment = Alignment.Center) {
        Box(face.inkedBy(colors.onAccentDim, colors.faceInk), contentAlignment = Alignment.Center) {
            if (buffering && enabled) WaitIndicator(WaitSize.Alone, color = colors.onAccentDim)
            else PlayPauseGlyph(playing = playing, tint = colors.onAccentDim, sizeDp = glyphDp)
        }
    }
}
